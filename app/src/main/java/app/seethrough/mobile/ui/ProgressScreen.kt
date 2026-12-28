package app.seethrough.mobile.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.R
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.job.JobState
import app.seethrough.mobile.job.Problem.Kind
import app.seethrough.mobile.job.Stage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun ProgressScreen(model: AppViewModel) {
    val job by model.job.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (val state = job) {
            is JobState.Running -> Running(state, onBack = model::back, onCancel = model::cancelJob)
            is JobState.Failed -> Failed(state, model)
            is JobState.Done -> LaunchedEffect(state.work.id) { model.openResult(state.work) }
            JobState.Idle -> LaunchedEffect(Unit) { model.leaveProgress() }
        }
    }
}

@Composable
private fun Running(job: JobState.Running, onBack: () -> Unit, onCancel: () -> Unit) {
    val picture by produceState<ImageBitmap?>(null, job.picture) { value = decodeSmall(job.picture) }
    val elapsed by produceState(0L, job.startedAt) {
        while (true) {
            value = (System.currentTimeMillis() - job.startedAt) / 1000
            delay(1000)
        }
    }

    TopBar(job.title, onBack)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SheetStack(rememberSpread(job), Modifier.fillMaxWidth().height(if (isShortWindow()) 140.dp else 360.dp), picture)
        Headline(stringResource(job.stage.headline) + job.fraction?.let { " ${(it * 100).toInt()}%" }.orEmpty())
        JobProgressBar(job)
        when (job.stage) {
            Stage.WAKING -> stringResource(R.string.stage_waking_note)
            Stage.QUEUED -> if (job.ahead > 0) stringResource(R.string.stage_queued_note, job.ahead) else null
            else -> null
        }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            if (elapsed < 60) {
                stringResource(R.string.progress_seconds, elapsed)
            } else {
                stringResource(R.string.progress_minutes, elapsed / 60, elapsed % 60)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        job.usualSeconds?.takeIf { job.stage == Stage.SEPARATING }?.let {
            Text(
                stringResource(R.string.progress_usual, (it + 59) / 60),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.progress_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        SecondaryButton(R.string.cancel, onCancel, Modifier.fillMaxWidth())
    }
}

/** The sheets lift apart as the work advances, or breathe gently while its progress is unknown. */
@Composable
private fun rememberSpread(job: JobState.Running): () -> Float {
    val breathing = rememberInfiniteTransition(label = "breathing")
        .animateFloat(0.12f, 0.3f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "spread")
    val fraction = job.fraction.takeIf { job.stage == Stage.SEPARATING }
    val lifted = animateFloatAsState(0.3f + 0.7f * (fraction ?: 0f), tween(600), label = "lifted")
    return { if (fraction == null) breathing.value else lifted.value }
}

@Composable
private fun Failed(state: JobState.Failed, model: AppViewModel) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val problem = state.problem
    TopBar(state.title, model::leaveProgress)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!isShortWindow()) SheetStack({ 0f }, Modifier.fillMaxWidth().height(220.dp))
        Headline(stringResource(problem.title))
        Text(problem.advice(settings.server), style = MaterialTheme.typography.bodyLarge)
        problem.detail?.takeIf { it.isNotBlank() }?.let {
            SelectionContainer {
                Text(
                    stringResource(R.string.problem_details, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val openSettings = { model.open(Screen.Settings) }
        if (problem.kind == Kind.BAD_TOKEN || problem.kind == Kind.GUEST_QUOTA && settings.hfToken.isEmpty()) {
            PrimaryButton(R.string.enter_token, openSettings, Modifier.fillMaxWidth())
            SecondaryButton(R.string.retry, model::retry, Modifier.fillMaxWidth())
        } else {
            PrimaryButton(R.string.retry, model::retry, Modifier.fillMaxWidth())
        }
        if (problem.kind in NEEDS_SETTINGS) {
            SecondaryButton(R.string.open_settings, openSettings, Modifier.fillMaxWidth())
        }
        if (problem.kind == Kind.CUT_OFF) {
            SecondaryButton(R.string.change_options, { model.open(Screen.Prepare) }, Modifier.fillMaxWidth())
        }
        if (settings.server == ServerKind.DEMO && problem.kind != Kind.OFFLINE) {
            SecondaryButton(R.string.open_web_demo, { model.open(Screen.WebDemo) }, Modifier.fillMaxWidth())
        }
    }
}

private val NEEDS_SETTINGS = setOf(Kind.NO_ADDRESS, Kind.UNREACHABLE, Kind.ACCESS_DENIED, Kind.NOT_SEE_THROUGH)

private suspend fun decodeSmall(file: File): ImageBitmap? = withContext(Dispatchers.IO) {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / (options.inSampleSize.coerceAtLeast(1) * 2) >= 640) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
}
