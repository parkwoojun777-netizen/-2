package app.seethrough.mobile.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.MainActivity
import app.seethrough.mobile.R
import java.io.File
import kotlin.math.floor

private const val TYPE_PSD = "image/vnd.adobe.photoshop"

@Composable
fun ViewerScreen(model: AppViewModel) {
    val viewer = model.viewer.collectAsStateWithLifecycle().value ?: return
    val state by viewer.state.collectAsStateWithLifecycle()
    var exporting by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(state.work.title, model::back) {
            TextButton({ exporting = true }, enabled = state.layers.isNotEmpty() && !state.busy) {
                Text(stringResource(R.string.export), style = MaterialTheme.typography.labelLarge)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row {
                    LayerCanvas(state, viewer::select, Modifier.weight(1f).fillMaxHeight())
                    LayerPanel(state, viewer, Modifier.width(360.dp).fillMaxHeight())
                }
            } else {
                Column {
                    LayerCanvas(state, viewer::select, Modifier.weight(1.15f).fillMaxWidth())
                    LayerPanel(state, viewer, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
    if (exporting) ExportSheet(viewer, state) { exporting = false }
}

/** The stacked layers. Pinch and drag to look closer, tap a part to pick it, double-tap to reset. */
@Composable
private fun LayerCanvas(state: ViewerState, onPick: (Int?) -> Unit, modifier: Modifier) {
    val checkerboard = rememberCheckerboard()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val current by rememberUpdatedState(state)
    val pick by rememberUpdatedState(onPick)

    /** Scale and top-left corner of the picture inside a view of this size. */
    fun placement(view: Size): Pair<Float, Offset> {
        val picture = Size(current.width.toFloat(), current.height.toFloat())
        val scale = minOf(view.width / picture.width, view.height / picture.height) * 0.94f * zoom
        return scale to view.center + pan - Offset(picture.width, picture.height) * scale / 2f
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, drag, zoomBy, _ ->
                        val next = (zoom * zoomBy).coerceIn(1f, 16f)
                        // Zoom around the fingers rather than the middle of the view.
                        val anchor = centroid - size.toSize().center
                        pan = (pan - anchor) * (next / zoom) + anchor + drag
                        zoom = next
                        val limit = size.toSize() * (0.5f * zoom)
                        pan = Offset(pan.x.coerceIn(-limit.width, limit.width), pan.y.coerceIn(-limit.height, limit.height))
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            zoom = 1f
                            pan = Offset.Zero
                        },
                        onTap = { at ->
                            val layers = current.layers
                            if (layers.isNotEmpty()) {
                                val (scale, origin) = placement(size.toSize())
                                val x = floor((at.x - origin.x) / scale).toInt()
                                val y = floor((at.y - origin.y) / scale).toInt()
                                val hit = layers.indices.reversed().find { layers[it].visible && layers[it].covers(x, y) }
                                if (hit != null || current.selected != null) pick(hit ?: current.selected)
                            }
                        },
                    )
                },
        ) {
            if (state.layers.isEmpty()) return@Canvas
            val (scale, origin) = placement(size)
            val area = Size(state.width * scale, state.height * scale)
            drawRect(checkerboard, origin, area)
            clipRect(origin.x, origin.y, origin.x + area.width, origin.y + area.height) {
                withTransform({
                    translate(origin.x, origin.y)
                    scale(scale, scale, Offset.Zero)
                }) {
                    val dimming = if (state.selected == null) 1f else 0.14f
                    for (layer in state.layers) {
                        if (!layer.visible) continue
                        val corner = Offset(layer.left.toFloat(), layer.top.toFloat())
                        drawImage(layer.image, corner, alpha = layer.opacity * dimming)
                    }
                    // The picked part on top, whole, even where others cover it.
                    state.selected?.let { state.layers.getOrNull(it) }?.let { layer ->
                        drawImage(layer.image, Offset(layer.left.toFloat(), layer.top.toFloat()), alpha = layer.opacity)
                    }
                }
            }
        }
        if (state.busy) CircularProgressIndicator()
    }
}

@Composable
private fun LayerPanel(state: ViewerState, viewer: ViewerModel, modifier: Modifier) {
    val list = rememberLazyListState()
    var pngIndex by rememberSaveable { mutableIntStateOf(-1) }
    val savePng = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        if (uri != null && pngIndex >= 0) viewer.saveLayer(pngIndex, uri)
    }
    // Shown like every paint program does: topmost layer first.
    val rows = state.layers.withIndex().reversed()

    LaunchedEffect(state.selected) {
        val row = rows.indexOfFirst { it.index == state.selected }
        if (row >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == row }) list.animateScrollToItem(row)
    }

    Surface(modifier, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            val shown = state.layers.count { it.visible }
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (state.layers.isEmpty()) { // still loading
                        stringResource(R.string.work_summary, state.work.layerCount)
                    } else {
                        stringResource(R.string.layers_shown, state.layers.size, shown)
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                val showAll = shown < state.layers.size
                TextButton({ viewer.setAllVisible(showAll) }, enabled = state.layers.isNotEmpty()) {
                    Text(stringResource(if (showAll) R.string.show_all else R.string.hide_all))
                }
            }
            LazyColumn(Modifier.fillMaxSize(), list) {
                itemsIndexed(rows) { _, (index, layer) ->
                    LayerRow(
                        layer,
                        selected = state.selected == index,
                        enabled = !state.busy,
                        onSelect = { viewer.select(index) },
                        onToggle = { viewer.toggle(index) },
                        onSplit = viewer::splitSelected,
                        onSave = {
                            pngIndex = index
                            savePng.launch(viewer.fileName("_${layer.tag}.png"))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerRow(
    layer: LayerItem,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onToggle: () -> Unit,
    onSplit: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .background(if (selected) colors.surfaceVariant else colors.surfaceContainer)
            .clickable(onClick = onSelect)
            .semantics { this.selected = selected }
            .animateContentSize(),
    ) {
        Row(
            Modifier.heightIn(min = 60.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(46.dp).clip(MaterialTheme.shapes.small).checkerboard(),
                contentAlignment = Alignment.Center,
            ) {
                Image(layer.thumbnail, null, Modifier.fillMaxSize().padding(3.dp), alpha = if (layer.visible) 1f else 0.3f)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(Sheets.of(layer.region)))
                    Text(
                        layer.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (layer.visible) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (layer.name != layer.tag) {
                    Text(layer.tag, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            IconButton(onToggle, Modifier.size(48.dp)) {
                Icon(
                    painterResource(if (layer.visible) R.drawable.ic_eye else R.drawable.ic_eye_off),
                    stringResource(if (layer.visible) R.string.hide_layer else R.string.show_layer, layer.name),
                    tint = if (layer.visible) colors.onSurface else colors.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            FlowRow(Modifier.padding(start = 66.dp, bottom = 6.dp)) {
                TextButton(onSplit, enabled = enabled) { Text(stringResource(R.string.split_left_right)) }
                TextButton(onSave, enabled = enabled) { Text(stringResource(R.string.save_layer)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(viewer: ViewerModel, state: ViewerState, onClose: () -> Unit) {
    val context = LocalContext.current
    val savePsd = rememberLauncherForActivityResult(CreateDocument(TYPE_PSD)) { uri ->
        uri?.let(viewer::savePsd)
        onClose()
    }
    val saveDepth = rememberLauncherForActivityResult(CreateDocument(TYPE_PSD)) { uri ->
        uri?.let(viewer::saveDepthPsd)
        onClose()
    }
    val saveZip = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        uri?.let(viewer::saveZip)
        onClose()
    }
    val savePng = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        uri?.let(viewer::savePicture)
        onClose()
    }
    ModalBottomSheet(
        onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ExportRow(R.drawable.ic_layers, R.string.export_psd, R.string.export_psd_note) {
                savePsd.launch(viewer.fileName(".psd"))
            }
            if (state.work.depthPsd.exists()) {
                ExportRow(R.drawable.ic_layers, R.string.export_depth, R.string.export_depth_note) {
                    saveDepth.launch(viewer.fileName("_depth.psd"))
                }
            }
            ExportRow(R.drawable.ic_folder, R.string.export_zip, R.string.export_zip_note) {
                saveZip.launch(viewer.fileName("_layers.zip"))
            }
            ExportRow(R.drawable.ic_picture, R.string.export_png, R.string.export_png_note) {
                savePng.launch(viewer.fileName(".png"))
            }
            ExportRow(R.drawable.ic_share, R.string.share_psd, R.string.share_psd_note) {
                viewer.sharePsd { sharePsd(context, it) }
                onClose()
            }
        }
    }
}

@Composable
private fun ExportRow(icon: Int, title: Int, note: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Icon(painterResource(icon), null)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun sharePsd(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(TYPE_PSD)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val itself = arrayOf(ComponentName(context, MainActivity::class.java))
    context.startActivity(Intent.createChooser(send, file.name).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, itself))
}
