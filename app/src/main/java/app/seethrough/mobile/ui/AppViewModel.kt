package app.seethrough.mobile.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.seethrough.mobile.R
import app.seethrough.mobile.SeeThroughApp
import app.seethrough.mobile.data.Picture
import app.seethrough.mobile.data.PictureImporter
import app.seethrough.mobile.data.Settings
import app.seethrough.mobile.data.Work
import app.seethrough.mobile.job.JobState
import app.seethrough.mobile.job.Problem
import app.seethrough.mobile.job.SeparationService
import app.seethrough.mobile.job.problemOf
import app.seethrough.mobile.net.SeparationApi
import app.seethrough.mobile.net.download
import app.seethrough.mobile.psd.PsdException
import app.seethrough.mobile.psd.PsdException.Reason
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface Screen {
    data object Home : Screen
    data object Prepare : Screen
    data object Progress : Screen
    data object Viewer : Screen
    data object Settings : Screen
    data object WebDemo : Screen
}

/** Whether the chosen server is there, and which settings it offers. */
sealed interface ServerCheck {
    data object Checking : ServerCheck
    data class Ready(val api: SeparationApi) : ServerCheck
    data class Failed(val problem: Problem) : ServerCheck
}

/** A one-off line at the bottom of the screen. */
data class Message(@param:StringRes val text: Int, @param:StringRes val action: Int? = null, val onAction: () -> Unit = {})

class AppViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val app = application as SeeThroughApp

    val works = app.works.works
    val job = app.runner.state
    val settings = app.settings.settings

    private val _screens = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val screens: StateFlow<List<Screen>> = _screens.asStateFlow()

    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _picture = MutableStateFlow<Picture?>(null)
    val picture: StateFlow<Picture?> = _picture.asStateFlow()

    private val _serverCheck = MutableStateFlow<ServerCheck>(ServerCheck.Checking)
    val serverCheck: StateFlow<ServerCheck> = _serverCheck.asStateFlow()
    private var checking: Job? = null

    private val _chosen = MutableStateFlow<Map<String, JsonElement>>(emptyMap())
    val chosen: StateFlow<Map<String, JsonElement>> = _chosen.asStateFlow()

    private val _viewer = MutableStateFlow<ViewerModel?>(null)
    val viewer: StateFlow<ViewerModel?> = _viewer.asStateFlow()

    private val _receiving = MutableStateFlow(false)
    val receiving: StateFlow<Boolean> = _receiving.asStateFlow()

    init {
        // Android may drop the app while a file picker covers it. Come back to the same work, so
        // that the file the user just named there still gets written.
        saved.get<String>(VIEWED_WORK)?.let { id ->
            viewModelScope.launch {
                openWork(works.mapNotNull { all -> all.find { it.id == id } }.first())
            }
        }
        viewModelScope.launch { job.collect(::announce) }
    }

    /** Tells the user how a job ended when they are on a screen that does not show it. */
    private fun announce(state: JobState) {
        if (_screens.value.last() == Screen.Progress) return
        when (state) {
            is JobState.Done -> show(Message(R.string.notify_done, R.string.open_result) { openResult(state.work) })
            is JobState.Failed -> show(Message(R.string.notify_failed, R.string.open_problem) { open(Screen.Progress) })
            is JobState.Running, JobState.Idle -> Unit
        }
    }

    // Navigation

    fun open(screen: Screen) = _screens.update { stack -> stack.filterNot { it == screen } + screen }

    fun back() {
        if (_screens.value.last() == Screen.Viewer) closeViewer()
        _screens.update { if (it.size > 1) it.dropLast(1) else it }
    }

    fun show(message: Message) {
        _messages.trySend(message)
    }

    // Choosing a picture and a server

    fun choosePicture(uri: Uri) {
        viewModelScope.launch {
            try {
                if (PictureImporter.isPsd(app, uri)) return@launch importPsd(uri)
                if (job.value is JobState.Running) return@launch show(Message(R.string.error_job_running))
                _picture.value = PictureImporter.import(app, uri)
                open(Screen.Prepare)
                checkServer()
            } catch (_: IOException) {
                show(Message(R.string.error_picture))
            } catch (_: SecurityException) { // the sharing app withdrew access
                show(Message(R.string.error_picture))
            }
        }
    }

    fun changeSettings(change: (Settings) -> Settings) {
        val before = settings.value
        app.settings.update(change)
        if (settings.value != before) {
            _chosen.value = emptyMap()
            checking?.cancel()
            _serverCheck.value = ServerCheck.Checking
        }
    }

    fun checkServer() {
        checking?.cancel()
        _serverCheck.value = ServerCheck.Checking
        checking = viewModelScope.launch {
            _serverCheck.value = app.runner.probe(settings.value).fold(
                onSuccess = { ServerCheck.Ready(it) },
                onFailure = { ServerCheck.Failed(problemOf(it)) },
            )
        }
    }

    fun choose(label: String, value: JsonElement) = _chosen.update { it + (label to value) }

    // The job

    fun start() {
        val picture = _picture.value ?: return
        app.runner.start(picture, settings.value, _chosen.value)
        SeparationService.start(app)
        _screens.value = listOf(Screen.Home, Screen.Progress)
    }

    fun cancelJob() {
        app.runner.cancel()
        leaveProgress()
    }

    fun retry() {
        app.runner.acknowledge()
        if (_picture.value != null) start() else leaveProgress()
    }

    fun leaveProgress() {
        app.runner.acknowledge()
        _screens.update { stack -> stack.filterNot { it == Screen.Progress }.ifEmpty { listOf(Screen.Home) } }
    }

    /** Swaps the progress screen for the finished result. */
    fun openResult(work: Work) {
        leaveProgress()
        openWork(work)
    }

    // Works

    fun openWork(work: Work) {
        closeViewer()
        saved[VIEWED_WORK] = work.id
        _viewer.value = ViewerModel(app, work, viewModelScope, ::show)
        open(Screen.Viewer)
    }

    fun deleteWork(work: Work) {
        viewModelScope.launch { app.works.delete(work) }
    }

    fun importPsd(uri: Uri) {
        importWork({ PictureImporter.titleOf(app, uri) }, R.string.error_psd_corrupt) { target ->
            val input = app.contentResolver.openInputStream(uri) ?: throw IOException("no stream for $uri")
            input.use { from -> target.outputStream().use { from.copyTo(it) } }
        }
    }

    /** Takes over a download the demo page started. */
    fun receiveFromWeb(url: String, userAgent: String, cookies: String?) {
        val address = url.toHttpUrlOrNull() ?: return show(Message(R.string.web_demo_failed))
        if (_receiving.value) return
        _receiving.value = true
        importWork({ _picture.value?.title ?: PictureImporter.defaultTitle() }, R.string.web_demo_failed) { target ->
            try {
                app.http.download(address, userAgent, cookies, target)
            } finally {
                _receiving.value = false
            }
        }
    }

    private fun importWork(title: () -> String, @StringRes onFailure: Int, fetch: suspend (File) -> Unit) {
        viewModelScope.launch {
            val copy = File(app.cacheDir, "import-${UUID.randomUUID()}")
            try {
                val name = withContext(Dispatchers.IO) {
                    fetch(copy)
                    title()
                }
                openWork(app.works.import(name, copy))
            } catch (e: PsdException) {
                show(Message(e.reason.message))
            } catch (_: OutOfMemoryError) {
                show(Message(Reason.TOO_LARGE.message))
            } catch (_: IOException) {
                show(Message(onFailure))
            } catch (_: SecurityException) { // the sharing app withdrew access
                show(Message(onFailure))
            } finally {
                copy.delete()
            }
        }
    }

    private fun closeViewer() {
        _viewer.value?.close()
        _viewer.value = null
        saved.remove<String>(VIEWED_WORK)
    }

    private companion object {
        const val VIEWED_WORK = "viewed_work"
    }
}
