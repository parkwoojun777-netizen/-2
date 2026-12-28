package app.seethrough.mobile.job

import android.graphics.Bitmap
import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.assertSameLayers
import app.seethrough.mobile.data.Picture
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.data.Settings
import app.seethrough.mobile.data.WorkStore
import app.seethrough.mobile.job.Problem.Kind
import app.seethrough.mobile.net.FakeServer
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SeparationRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = FakeServer()
    private val works by lazy { WorkStore(folder.newFolder("works")) }
    private val scratch by lazy { File(folder.root, "scratch") }
    private val runner by lazy { SeparationRunner(scope, OkHttpClient(), works, scratch, wakeUpPause = 5.milliseconds) }
    private val settings by lazy { Settings(ServerKind.OWN, ownServer = server.url().toString()) }

    private val picture by lazy {
        Picture(folder.newFile("p.png").apply { writeText("pixels") }, "image/png", "소녀", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    }

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    /** Runs a job and returns how it ended. */
    private fun run(settings: Settings = this.settings): JobState = runBlocking {
        runner.start(picture, settings, emptyMap())
        withTimeout(10.seconds) { runner.state.first { it !is JobState.Running } }
    }

    private fun problem(settings: Settings = this.settings) = (run(settings) as JobState.Failed).problem

    @Test
    fun turnsAPictureIntoAWork() = runBlocking {
        server.successfulJob()
        val stages = ConcurrentLinkedQueue<JobState>()
        val watching = launch(Dispatchers.Unconfined) { runner.state.collect(stages::add) }
        val done = run() as JobState.Done
        watching.cancel()

        assertEquals("소녀", done.work.title)
        assertEquals(listOf(done.work), works.works.value)
        assertSameLayers(Fixtures.expected("pipeline"), works.load(done.work).layers)
        assertTrue(done.work.depthPsd.exists())
        assertFalse("downloads are cleaned up", scratch.exists())
        // The state may skip a stage that lasts no time, but never goes backwards.
        val seen = stages.filterIsInstance<JobState.Running>().map { it.stage }
        assertEquals(seen.sorted(), seen)

        runner.acknowledge()
        assertEquals(JobState.Idle, runner.state.value)
    }

    @Test
    fun waitsForASleepingServer() {
        server.successfulJob()
        val awake = server.replies.getValue("/config")
        server.replies["/config"] = MockResponse(code = 503, body = "Your space is starting")
        var calls = 0
        server.onRequest = { path -> if (path == "/config" && ++calls == 3) server.replies["/config"] = awake }
        assertTrue(run() is JobState.Done)
        assertEquals(3, calls)
    }

    @Test
    fun explainsWhatWentWrong() {
        assertEquals(Kind.NO_ADDRESS, problem(Settings(ServerKind.OWN)).kind)
        assertEquals(Kind.UNREACHABLE, problem(Settings(ServerKind.OWN, ownServer = "127.0.0.1:1")).kind)

        // The wording of Hugging Face's `spaces` package 0.51.
        for ((title, text, kind) in listOf(
            Triple("ZeroGPU quota exceeded", "You have exceeded your ZeroGPU runs limit", Kind.GUEST_QUOTA),
            Triple("ZeroGPU quota exceeded", "Space app has reached its GPU limit.", Kind.GUEST_QUOTA),
            Triple("ZeroGPU illegal duration", "The requested GPU duration (300s) is larger than the maximum allowed", Kind.GUEST_QUOTA),
            Triple("ZeroGPU queue timeout", "No GPU was available after 60s. Retry later", Kind.BUSY),
            Triple("ZeroGPU client error", "No GPU was available", Kind.BUSY),
            Triple("ZeroGPU worker error", "GPU task aborted", Kind.CUT_OFF),
            Triple("ZeroGPU worker error", "OutOfMemoryError", Kind.TASK_FAILED),
        )) {
            server.job("""{"msg": "process_completed", "success": false, "output": {"error": "$text", "title": "$title"}}""")
            assertEquals(Problem(kind, text), problem())
        }
        val account = settings.copy(hfToken = "hf_mine")
        for ((wait, duration) in mapOf("3:20:11" to 3.hours + 20.minutes + 11.seconds, "1 day, 0:00:05" to 1.days + 5.seconds)) {
            val text = "You have exceeded your free ZeroGPU quota (120s requested vs. 60s left). Try again in $wait. Subscribe"
            server.job("""{"msg": "process_completed", "success": false, "output": {"error": "$text", "title": "ZeroGPU quota exceeded"}}""")
            assertEquals(Problem(Kind.QUOTA, text, duration), problem(account))
        }

        server.job("""{"msg": "process_completed", "success": false, "output": {"error": "CUDA out of memory"}}""")
        assertEquals(Problem(Kind.TASK_FAILED, "CUDA out of memory"), problem())

        server.job("""{"msg": "process_completed", "success": true, "output": {"data": [null, null]}}""")
        assertEquals(Kind.BAD_RESULT, problem().kind)

        server.job("""{"msg": "process_starts"}""")
        assertEquals(Kind.CONNECTION_LOST, problem().kind)

        server.successfulJob()
        server.replies["/gradio_api/file=/out/picture.psd"] = MockResponse(body = "8BPS but broken")
        assertEquals(Kind.BAD_RESULT, problem().kind)
        assertTrue(works.works.value.isEmpty())

        for ((code, kind) in mapOf(401 to Kind.ACCESS_DENIED, 429 to Kind.BUSY, 500 to Kind.SERVER_DOWN, 404 to Kind.NOT_SEE_THROUGH)) {
            server.replies["/config"] = MockResponse(code = code)
            assertEquals(kind, problem().kind)
        }
        server.replies["/config"] = MockResponse(body = "<html>router</html>")
        assertEquals(Kind.NOT_SEE_THROUGH, problem().kind)
    }

    @Test
    fun cancellingLeavesNoTrace() = runBlocking {
        server.replies["/gradio_api/queue/data"] = MockResponse.Builder()
            .body("data: {\"msg\": \"process_starts\"}\n\n" + "data: {\"msg\": \"heartbeat\"}\n\n".repeat(1000))
            .throttleBody(32, 50, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        runner.start(picture, settings, emptyMap())
        withTimeout(5.seconds) { runner.state.first { (it as? JobState.Running)?.stage == Stage.SEPARATING } }
        runner.cancel()
        withTimeout(2.seconds) { runner.state.first { it == JobState.Idle } }
        assertTrue(works.works.value.isEmpty())

        server.successfulJob()
        assertTrue("ready for the next one", run() is JobState.Done)
    }
}
