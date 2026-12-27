package app.seethrough.mobile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.seethrough.mobile.R
import app.seethrough.mobile.SeeThroughApp
import app.seethrough.mobile.data.Work
import app.seethrough.mobile.data.flattenToBitmap
import app.seethrough.mobile.layers.LeftRightSplit
import app.seethrough.mobile.layers.PartNames
import app.seethrough.mobile.psd.PsdDocument
import app.seethrough.mobile.psd.PsdException
import app.seethrough.mobile.psd.PsdException.Reason
import app.seethrough.mobile.psd.RasterLayer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A layer as the viewer draws it. */
class LayerItem(
    val tag: String,
    val left: Int,
    val top: Int,
    val opacity: Float,
    val visible: Boolean,
    val bitmap: Bitmap,
    val thumbnail: ImageBitmap,
) {
    val image: ImageBitmap = bitmap.asImageBitmap()
    val name: String = PartNames.korean(tag)
    val region = PartNames.region(tag)

    fun with(visible: Boolean) = LayerItem(tag, left, top, opacity, visible, bitmap, thumbnail)

    /** Whether the layer has something to show at this canvas position. */
    fun covers(x: Int, y: Int) = x - left in 0 until bitmap.width && y - top in 0 until bitmap.height &&
        bitmap.getPixel(x - left, y - top) ushr 24 > 40
}

data class ViewerState(
    val work: Work,
    val width: Int = 0,
    val height: Int = 0,
    /** Bottom of the stack first. */
    val layers: List<LayerItem> = emptyList(),
    val selected: Int? = null,
    val busy: Boolean = true,
)

/** One opened work. Lives as long as the viewer screen shows it. */
class ViewerModel(
    private val app: SeeThroughApp,
    work: Work,
    private val parent: CoroutineScope,
    private val show: (Message) -> Unit,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))
    private val _state = MutableStateFlow(ViewerState(work))
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private var savingHidden: Job? = null
    private val oneAtATime = Mutex()

    init {
        busily { reload(work) }
    }

    fun close() = scope.cancel()

    fun select(index: Int?) = _state.update { it.copy(selected = if (it.selected == index) null else index) }

    fun toggle(index: Int) = setVisible { i, layer -> if (i == index) !layer.visible else layer.visible }

    fun setAllVisible(visible: Boolean) = setVisible { _, _ -> visible }

    private fun setVisible(rule: (Int, LayerItem) -> Boolean) {
        val state = _state.updateAndGetState { s ->
            s.copy(layers = s.layers.mapIndexed { i, layer -> layer.with(visible = rule(i, layer)) })
        }
        val hidden = state.layers.indices.filterNot { state.layers[it].visible }.toSet()
        val previous = savingHidden
        // On the parent scope: leaving the viewer must not lose the last tap.
        savingHidden = parent.launch {
            previous?.join()
            app.works.setHidden(state.work, hidden)
        }
    }

    fun splitSelected() {
        val index = _state.value.selected ?: return
        busily {
            val work = _state.value.work
            val doc = currentDocument()
            val sides = withContext(Dispatchers.Default) { LeftRightSplit.split(doc.layers[index]) }
            if (sides == null) {
                show(Message(R.string.split_single))
                return@busily
            }
            val layers = doc.layers.toMutableList().apply {
                removeAt(index)
                addAll(index, listOf(sides.right, sides.left))
            }
            reload(app.works.save(work, PsdDocument(doc.width, doc.height, layers)))
            show(Message(R.string.split_done, R.string.undo, ::undo))
        }
    }

    private fun undo() = busily { reload(app.works.undo(_state.value.work)) }

    // Export

    fun fileName(suffix: String): String {
        val safe = _state.value.work.title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().ifEmpty { "see-through" }
        return safe + suffix
    }

    fun savePsd(target: Uri) = saveTo(target) { app.works.exportPsd(_state.value.work, it) }

    fun saveDepthPsd(target: Uri) = saveTo(target) { out ->
        _state.value.work.depthPsd.inputStream().use { it.copyTo(out) }
    }

    fun savePicture(target: Uri) = saveTo(target) { out ->
        flattenToBitmap(currentDocument()).compress(Bitmap.CompressFormat.PNG, 100, out)
    }

    fun saveLayer(index: Int, target: Uri) = saveTo(target) { out ->
        val state = _state.value
        val layer = state.layers.getOrNull(index) ?: throw IOException("no layer $index")
        val page = Bitmap.createBitmap(state.width, state.height, Bitmap.Config.ARGB_8888)
        drawAlone(layer, page)
        page.compress(Bitmap.CompressFormat.PNG, 100, out)
    }

    /** One canvas-sized PNG per layer, numbered from the bottom, so they line up when stacked again. */
    fun saveZip(target: Uri) = saveTo(target) { out ->
        val state = _state.value
        if (state.layers.isEmpty()) throw IOException("nothing loaded")
        val page = Bitmap.createBitmap(state.width, state.height, Bitmap.Config.ARGB_8888)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(0) // PNG is already compressed
            state.layers.forEachIndexed { i, layer ->
                drawAlone(layer, page)
                val tag = layer.tag.replace(Regex("""[\\/:*?"<>|]"""), "_")
                zip.putNextEntry(ZipEntry("%02d_%s.png".format(i + 1, tag)))
                page.compress(Bitmap.CompressFormat.PNG, 100, zip)
                zip.closeEntry()
            }
        }
    }

    /** Puts the PSD where another app may read it, then hands it to [then]. */
    fun sharePsd(then: (File) -> Unit) = busily {
        val file = withContext(Dispatchers.IO) {
            val dir = File(app.cacheDir, "shared").apply {
                deleteRecursively()
                mkdirs()
            }
            File(dir, fileName(".psd")).also { file ->
                file.outputStream().use { app.works.exportPsd(_state.value.work, it) }
            }
        }
        then(file)
    }

    private fun drawAlone(layer: LayerItem, page: Bitmap) {
        page.eraseColor(0)
        val paint = Paint().apply { alpha = (layer.opacity * 255).toInt() }
        Canvas(page).drawBitmap(layer.bitmap, layer.left.toFloat(), layer.top.toFloat(), paint)
    }

    // On the parent scope: leaving the viewer must not cut a file short.
    private fun saveTo(target: Uri, write: suspend (OutputStream) -> Unit) = busily(parent) {
        withContext(Dispatchers.IO) {
            savingHidden?.join()
            // "wt" truncates: the user may be replacing a longer file.
            val out = app.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no stream for $target")
            out.use { write(it) }
        }
        show(Message(R.string.saved))
    }

    /** The layers with full-precision pixels, which the on-screen bitmaps do not keep. */
    private suspend fun currentDocument(): PsdDocument {
        savingHidden?.join()
        return app.works.load(_state.value.work)
    }

    private suspend fun reload(work: Work) {
        val doc = app.works.load(work)
        val items = withContext(Dispatchers.Default) { doc.layers.map(::toItem) }
        _state.update { ViewerState(work, doc.width, doc.height, items, selected = null, busy = it.busy) }
    }

    private fun toItem(layer: RasterLayer): LayerItem {
        val bitmap = Bitmap.createBitmap(layer.pixels, layer.width, layer.height, Bitmap.Config.ARGB_8888)
        val scale = THUMBNAIL_SIDE.toFloat() / maxOf(layer.width, layer.height)
        val thumbnail = if (scale < 1) {
            Bitmap.createScaledBitmap(
                bitmap,
                (layer.width * scale).toInt().coerceAtLeast(1),
                (layer.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        return LayerItem(
            layer.name, layer.left, layer.top, layer.opacity / 255f, layer.visible, bitmap, thumbnail.asImageBitmap(),
        )
    }

    private fun busily(on: CoroutineScope = scope, work: suspend () -> Unit) {
        on.launch {
            oneAtATime.withLock {
                _state.update { it.copy(busy = true) }
                try {
                    work()
                } catch (e: PsdException) {
                    show(Message(e.reason.message))
                } catch (_: IOException) {
                    show(Message(R.string.error_save))
                } catch (_: OutOfMemoryError) {
                    show(Message(Reason.TOO_LARGE.message))
                } finally {
                    _state.update { it.copy(busy = false) }
                }
            }
        }
    }

    private inline fun MutableStateFlow<ViewerState>.updateAndGetState(change: (ViewerState) -> ViewerState): ViewerState {
        update(change)
        return value
    }

    private companion object {
        const val THUMBNAIL_SIDE = 160
    }
}
