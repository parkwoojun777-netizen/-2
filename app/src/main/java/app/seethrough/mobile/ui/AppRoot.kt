package app.seethrough.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.R
import app.seethrough.mobile.job.JobState
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AppRoot(model: AppViewModel) {
    val screens by model.screens.collectAsStateWithLifecycle()
    val job by model.job.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    suspend fun show(message: Message) {
        val result = snackbar.showSnackbar(
            resources.getString(message.text),
            message.action?.let(resources::getString),
            duration = if (message.action == null) SnackbarDuration.Short else SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) message.onAction()
    }

    LaunchedEffect(Unit) { model.messages.collectLatest(::show) }

    // The progress screen shows how a job ended. Anywhere else a line does, until the user follows it.
    val ended = job.takeIf { Screen.Progress !in screens }
    LaunchedEffect(ended) {
        when (ended) {
            is JobState.Done -> show(Message(R.string.notify_done, R.string.open_result) { model.openResult(ended.work) })
            is JobState.Failed -> show(Message(R.string.notify_failed, R.string.open_problem) { model.open(Screen.Progress) })
            is JobState.Running, JobState.Idle, null -> Unit
        }
    }

    BackHandler(enabled = screens.size > 1) { model.back() }

    // A Surface rather than a plain background: it also sets the matching text colour.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = screens.last(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { screen ->
            when (screen) {
                Screen.Home -> HomeScreen(model)
                Screen.Prepare -> PrepareScreen(model)
                Screen.Progress -> ProgressScreen(model)
                Screen.Viewer -> ViewerScreen(model)
                Screen.Settings -> SettingsScreen(model)
                Screen.WebDemo -> WebDemoScreen(model)
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(snackbar)
        }
    }
}
