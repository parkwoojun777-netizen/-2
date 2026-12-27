package app.seethrough.mobile.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.R
import app.seethrough.mobile.data.Work
import app.seethrough.mobile.job.JobState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(model: AppViewModel) {
    val works by model.works.collectAsStateWithLifecycle()
    val job by model.job.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<Work?>(null) }

    val picturePicker = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(model::choosePicture) }
    val psdPicker = rememberLauncherForActivityResult(OpenDocument()) { it?.let(model::importPsd) }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = insets.calculateStartPadding(direction) + 20.dp,
            end = insets.calculateEndPadding(direction) + 20.dp,
            top = insets.calculateTopPadding(),
            bottom = insets.calculateBottomPadding() + 24.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                // Nudged so the icon, not its larger touch area, lines up with the margin.
                IconAction(R.drawable.ic_settings, R.string.settings, { model.open(Screen.Settings) }, Modifier.offset(x = 12.dp))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Hero(compact = works.isNotEmpty() || isShortWindow()) }
        (job as? JobState.Running)?.let { running ->
            item(span = { GridItemSpan(maxLineSpan) }) { RunningCard(running) { model.open(Screen.Progress) } }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    R.string.pick_picture,
                    { picturePicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                    Modifier.weight(1.35f),
                    icon = R.drawable.ic_picture,
                )
                SecondaryButton(R.string.open_psd, { psdPicker.launch(PSD_TYPES) }, Modifier.weight(1f))
            }
        }
        if (works.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.works),
                    Modifier.padding(top = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            items(works, key = { it.id }) { work ->
                WorkCard(work, onOpen = { model.openWork(work) }, onDelete = { deleting = work })
            }
        }
    }

    deleting?.let { work ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.delete_text, work.title)) },
            confirmButton = {
                TextButton({
                    model.deleteWork(work)
                    deleting = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Fills the first visit with an explanation; steps back once there are works to show. */
@Composable
private fun Hero(compact: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!compact) SheetStack({ 0.75f }, Modifier.fillMaxWidth().height(264.dp))
        Text(stringResource(R.string.home_headline), style = MaterialTheme.typography.displaySmall)
        if (!compact) {
            Text(
                stringResource(R.string.home_intro),
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RunningCard(job: JobState.Running, onClick: () -> Unit) {
    Surface(onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(job.stage.headline), style = MaterialTheme.typography.titleMedium)
            JobProgressBar(job)
        }
    }
}

@Composable
fun JobProgressBar(job: JobState.Running) {
    val color = MaterialTheme.colorScheme.onSurface
    val track = color.copy(alpha = 0.14f)
    val fraction = job.fraction
    if (fraction == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color, track)
    } else {
        LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth(), color, track, drawStopIndicator = {})
    }
}

@Composable
private fun WorkCard(work: Work, onOpen: () -> Unit, onDelete: () -> Unit) {
    val thumbnail by produceState<ImageBitmap?>(null, work) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(work.thumbnail.path)?.asImageBitmap() }
    }
    Column(Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.86f).clip(MaterialTheme.shapes.large).checkerboard()) {
            thumbnail?.let { Image(it, null, Modifier.fillMaxSize().padding(6.dp)) }
        }
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    work.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.work_summary, work.layerCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconAction(R.drawable.ic_delete, R.string.delete, onDelete)
        }
    }
}

/** Android has no agreed type for PSD, so file managers label it in any of these ways. */
private val PSD_TYPES = arrayOf(
    "image/vnd.adobe.photoshop",
    "image/x-photoshop",
    "application/x-photoshop",
    "application/photoshop",
    "image/psd",
    "application/octet-stream",
)
