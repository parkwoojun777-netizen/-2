package app.seethrough.mobile.data

import android.graphics.Bitmap
import app.seethrough.mobile.psd.Compositor
import app.seethrough.mobile.psd.PsdDocument
import app.seethrough.mobile.psd.PsdException
import app.seethrough.mobile.psd.PsdException.Reason
import app.seethrough.mobile.psd.PsdReader
import app.seethrough.mobile.psd.PsdWriter
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** One separated picture. Everything about it lives in [dir]. */
data class Work(val id: String, val title: String, val createdAt: Long, val layerCount: Int, val dir: File) {
    val psd get() = File(dir, "layers.psd")
    val depthPsd get() = File(dir, "layers_depth.psd")
    val thumbnail get() = File(dir, "thumbnail.png")
    internal val meta get() = File(dir, "work.json")
    internal val hidden get() = File(dir, "hidden.txt")
    internal val previousPsd get() = File(dir, "layers.psd.previous")
    internal val previousHidden get() = File(dir, "hidden.txt.previous")
}

class WorkStore(private val root: File) {
    private val _works = MutableStateFlow<List<Work>>(emptyList())

    /** Newest first. */
    val works: StateFlow<List<Work>> = _works.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _works.value = root.listFiles().orEmpty().mapNotNull(::readMeta).sortedByDescending { it.createdAt }
    }

    /**
     * Files away a finished PSD (and its depth companion, if any). Throws a `PsdException` if the
     * PSD cannot be read, leaving nothing behind.
     */
    suspend fun add(title: String, psd: File, depthPsd: File?): Work = withContext(Dispatchers.IO) {
        val doc = read(psd)
        val id = UUID.randomUUID().toString()
        val dir = File(root, id).apply { mkdirs() }
        val work = Work(id, title, System.currentTimeMillis(), doc.layers.size, dir)
        try {
            psd.copyTo(work.psd)
            depthPsd?.copyTo(work.depthPsd)
            finish(work, doc)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        work
    }

    /** Files away [file], which may be a PSD or a ZIP archive holding See-through's PSDs. */
    suspend fun import(title: String, file: File): Work = withContext(Dispatchers.IO) {
        val isZip = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
        if (!isZip) return@withContext add(title, file, depthPsd = null)

        val dir = File(file.path + ".unpacked").apply { mkdirs() }
        try {
            val (layers, depth) = unpackPsds(file, dir)
            add(title, layers ?: throw PsdException(Reason.NOT_A_PSD), depth)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** The layers of [work], with whatever the user has hidden since marked invisible. */
    suspend fun load(work: Work): PsdDocument = withContext(Dispatchers.IO) {
        val doc = read(work.psd)
        val hidden = readHidden(work) ?: return@withContext doc
        PsdDocument(doc.width, doc.height, doc.layers.mapIndexed { i, layer -> layer.copy(visible = i !in hidden) })
    }

    /** Remembers which layers, counted from the bottom, are hidden. The PSD itself stays untouched. */
    suspend fun setHidden(work: Work, hidden: Set<Int>) = withContext(Dispatchers.IO) {
        work.hidden.writeText(hidden.sorted().joinToString(","))
    }

    /** Replaces the layers of [work] after an edit, keeping the old ones for [undo]. */
    suspend fun save(work: Work, doc: PsdDocument): Work = withContext(Dispatchers.IO) {
        val fresh = File(work.dir, "layers.psd.new")
        fresh.outputStream().use { PsdWriter.write(doc, it) }
        work.psd.replaceTo(work.previousPsd)
        fresh.replaceTo(work.psd)
        work.previousHidden.delete()
        if (work.hidden.exists()) work.hidden.replaceTo(work.previousHidden)
        work.copy(layerCount = doc.layers.size).also { finish(it, doc) }
    }

    /** Takes back the last [save]. */
    suspend fun undo(work: Work): Work = withContext(Dispatchers.IO) {
        work.previousPsd.replaceTo(work.psd)
        work.hidden.delete()
        if (work.previousHidden.exists()) work.previousHidden.replaceTo(work.hidden)
        val doc = load(work)
        work.copy(layerCount = doc.layers.size).also { finish(it, doc) }
    }

    /** Writes the PSD as it stands. Untouched results are passed on byte for byte. */
    suspend fun exportPsd(work: Work, out: OutputStream) = withContext(Dispatchers.IO) {
        if (work.hidden.exists()) {
            PsdWriter.write(load(work), out)
        } else {
            work.psd.inputStream().use { it.copyTo(out) }
        }
    }

    suspend fun delete(work: Work) = withContext(Dispatchers.IO) {
        work.dir.deleteRecursively()
        _works.update { all -> all.filterNot { it.id == work.id } }
    }

    private fun finish(work: Work, doc: PsdDocument) {
        writeThumbnail(doc, work.thumbnail)
        work.meta.writeText(
            buildJsonObject {
                put("title", work.title)
                put("createdAt", work.createdAt)
                put("layerCount", work.layerCount)
            }.toString(),
        )
        _works.update { all -> (all.filterNot { it.id == work.id } + work).sortedByDescending { it.createdAt } }
    }

    private fun readMeta(dir: File): Work? = runCatching {
        val meta = Json.parseToJsonElement(File(dir, "work.json").readText()).jsonObject
        Work(
            id = dir.name,
            title = meta.getValue("title").jsonPrimitive.content,
            createdAt = meta.getValue("createdAt").jsonPrimitive.long,
            layerCount = meta.getValue("layerCount").jsonPrimitive.int,
            dir = dir,
        )
    }.getOrNull()

    private fun unpackPsds(archive: File, dir: File): Pair<File?, File?> {
        var layers: File? = null
        var depth: File? = null
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                if (entry.isDirectory || !name.endsWith(".psd", ignoreCase = true)) continue
                // Fixed target names: nothing inside the archive gets to choose a path.
                val target = if (isDepthName(name)) {
                    File(dir, "depth.psd").also { depth = it }
                } else {
                    File(dir, "layers.psd").also { layers = it }
                }
                target.outputStream().use { zip.copyTo(it) }
            }
        }
        return layers to depth
    }

    private fun readHidden(work: Work): Set<Int>? = work.hidden.takeIf { it.exists() }
        ?.readText()?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet()

    private fun File.replaceTo(target: File) {
        if (!renameTo(target)) throw IOException("could not move $this to $target")
    }

    private fun read(file: File): PsdDocument = RandomAccessFile(file, "r").use {
        PsdReader.read(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()))
    }

    private fun writeThumbnail(doc: PsdDocument, target: File) {
        val full = flattenToBitmap(doc)
        val scale = THUMBNAIL_SIDE.toFloat() / maxOf(doc.width, doc.height)
        val small = if (scale < 1) {
            Bitmap.createScaledBitmap(
                full,
                (doc.width * scale).toInt().coerceAtLeast(1),
                (doc.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            full
        }
        target.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val THUMBNAIL_SIDE = 480
    }
}

/** See-through writes `<name>.psd` and `<name>_depth.psd` side by side. */
fun isDepthName(name: String) = name.substringBeforeLast('.').endsWith("_depth", ignoreCase = true)

/** The visible layers as one picture. */
fun flattenToBitmap(doc: PsdDocument): Bitmap {
    val pixels = Compositor.flatten(doc.width, doc.height, doc.layers.filter { it.visible })
    return Bitmap.createBitmap(pixels, doc.width, doc.height, Bitmap.Config.ARGB_8888)
}
