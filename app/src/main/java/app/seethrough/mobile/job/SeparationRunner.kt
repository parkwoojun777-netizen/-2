package app.seethrough.mobile.job

import app.seethrough.mobile.data.Picture
import app.seethrough.mobile.data.Settings
import app.seethrough.mobile.data.Work
import app.seethrough.mobile.data.WorkStore
import app.seethrough.mobile.net.GradioClient
import app.seethrough.mobile.net.GradioEvent
import app.seethrough.mobile.net.RemoteFile
import app.seethrough.mobile.net.SeparationApi
import app.seethrough.mobile.net.SeparationFiles
import app.seethrough.mobile.net.ServerException
import java.io.File
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** Runs one separation at a time, independently of whether any screen is showing. */
class SeparationRunner(
    private val scope: CoroutineScope,
    private val http: OkHttpClient,
    private val works: WorkStore,
    private val scratch: File,
    private val wakeUpPause: Duration = 5.seconds,
) {
    private val _state = MutableStateFlow<JobState>(JobState.Idle)
    val state: StateFlow<JobState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(picture: Picture, settings: Settings, chosen: Map<String, JsonElement>) {
        if (_state.value is JobState.Running) return
        _state.value = JobState.Running(picture.title, picture.file, System.currentTimeMillis())
        job = scope.launch {
            _state.value = try {
                // A stuck server must not keep the phone awake for ever.
                JobState.Done(withTimeout(60.minutes) { separate(picture, settings, chosen) })
            } catch (e: TimeoutCancellationException) {
                JobState.Failed(picture.title, problemOf(e, settings))
            } catch (e: CancellationException) {
                _state.value = JobState.Idle
                throw e
            } catch (e: Exception) {
                JobState.Failed(picture.title, problemOf(e, settings))
            } catch (e: OutOfMemoryError) { // a result too big for this phone
                JobState.Failed(picture.title, problemOf(e, settings))
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Forgets a finished job once the user has seen how it ended. */
    fun acknowledge() {
        _state.update { if (it is JobState.Running) it else JobState.Idle }
    }

    /** Asks the server which settings it offers. */
    suspend fun probe(settings: Settings): Result<SeparationApi> = try {
        val client = GradioClient(requireAddress(settings), settings.hfToken, http)
        Result.success(findApi(client, onWaking = {}))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun separate(picture: Picture, settings: Settings, chosen: Map<String, JsonElement>): Work {
        val client = GradioClient(requireAddress(settings), settings.hfToken, http)
        val api = findApi(client, onWaking = { report { it.copy(stage = Stage.WAKING) } })

        report { it.copy(stage = Stage.UPLOADING) }
        val extension = picture.mimeType.substringAfter('/')
        val uploaded = client.upload(api.app, picture.file, "picture.$extension", picture.mimeType)

        report { it.copy(stage = Stage.QUEUED) }
        val output = client.run(api.app, api.endpoint, api.inputs(uploaded, chosen)) { event ->
            report { running ->
                when (event) {
                    is GradioEvent.Queued -> running.copy(stage = Stage.QUEUED, ahead = event.ahead)
                    is GradioEvent.Started -> running.copy(
                        stage = Stage.SEPARATING,
                        fraction = null,
                        usualSeconds = event.etaSeconds?.roundToInt() ?: running.usualSeconds,
                    )
                    is GradioEvent.Progress -> running.copy(stage = Stage.SEPARATING, fraction = event.fraction)
                }
            }
        }

        report { it.copy(stage = Stage.DOWNLOADING, fraction = null) }
        val files = SeparationFiles.pick(client.files(api.app, output))
        val dir = withContext(Dispatchers.IO) {
            scratch.apply {
                deleteRecursively()
                mkdirs()
            }
        }
        try {
            suspend fun fetch(file: RemoteFile, name: String) = File(dir, name).also { target ->
                client.download(file, target) { f -> report { it.copy(fraction = f) } }
            }
            val layers = files.layers?.let { fetch(it, "layers.psd") }
            val depth = files.depth?.let { fetch(it, "depth.psd") }
            val archive = if (layers == null) files.archive?.let { fetch(it, "result.zip") } else null
            report { it.copy(stage = Stage.OPENING, fraction = null) }
            return when {
                layers != null -> works.add(picture.title, layers, depth)
                archive != null -> works.import(picture.title, archive)
                else -> throw NoPsdInResultException()
            }
        } finally {
            withContext(Dispatchers.IO) { dir.deleteRecursively() }
        }
    }

    /** Connects, waiting out the few minutes a sleeping Hugging Face Space takes to start. */
    private suspend fun findApi(client: GradioClient, onWaking: () -> Unit): SeparationApi {
        val giveUpAt = System.nanoTime() + 5.minutes.inWholeNanoseconds
        while (true) {
            try {
                val api = SeparationApi.find(client.connect()) ?: throw ServerException.NotGradio()
                client.checkToken()
                return api
            } catch (e: ServerException.Http) {
                if (e.code !in STARTING_UP || System.nanoTime() > giveUpAt) throw e
            }
            onWaking()
            delay(wakeUpPause)
        }
    }

    private fun report(change: (JobState.Running) -> JobState.Running) =
        _state.update { if (it is JobState.Running) change(it) else it }

    private fun requireAddress(settings: Settings): HttpUrl = settings.serverUrl ?: throw NoAddressException()

    private companion object {
        val STARTING_UP = 502..504
    }
}

class NoAddressException : IllegalStateException("no server address")
