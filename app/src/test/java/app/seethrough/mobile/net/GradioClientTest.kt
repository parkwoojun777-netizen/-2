package app.seethrough.mobile.net

import java.io.IOException
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GradioClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = FakeServer()
    private val client by lazy { GradioClient(server.url()) }

    @After
    fun stop() = server.close()

    private suspend fun runJob(onEvent: (GradioEvent) -> Unit = {}) = client.connect().let { app ->
        val picture = folder.newFile().apply { writeText("pixels") }
        val api = SeparationApi.find(app)!!
        client.run(app, api.endpoint, api.inputs(client.upload(app, picture, "picture.png", "image/png"), emptyMap()), onEvent)
    }

    @Test
    fun followsAJobToItsEnd() = runBlocking {
        server.job(
            """{"msg": "estimation", "event_id": "e1", "rank": 2, "queue_size": 3, "rank_eta": 95.5}""",
            """{"msg": "heartbeat"}""",
            """{"msg": "process_starts", "event_id": "e1", "eta": 40.1}""",
            """{"msg": "log", "level": "info", "title": "ZeroGPU queue", "log": "Waiting for a GPU to become available"}""",
            """{"msg": "log", "level": "success", "title": "ZeroGPU queue", "log": "Successfully acquired a GPU"}""",
            """{"msg": "log", "level": "warning", "title": "Warning", "log": "Something else"}""",
            """{"msg": "progress", "progress_data": [{"index": 0, "length": 2}, {"index": 15, "length": 30, "desc": "Body"}]}""",
            """{"msg": "progress", "progress_data": [{"index": 3, "length": null, "progress": 0.75, "desc": ""}]}""",
            """{"msg": "process_completed", "success": true, "output": {"data": [{"path": "/tmp/a.psd"}, null]}}""",
            """{"msg": "close_stream"}""",
        )
        val events = mutableListOf<GradioEvent>()
        val output = runJob { events += it }
        assertEquals(
            listOf(
                GradioEvent.Queued(2, 95.5),
                GradioEvent.Started(40.1),
                GradioEvent.Queued(0, null),
                GradioEvent.Started(),
                GradioEvent.Progress(0.5f, "Body"),
                GradioEvent.Progress(0.75f, null),
            ),
            events,
        )
        val file = client.files(client.connect(), output).single()
        assertEquals("a.psd", file.name)
        assertEquals(server.url("/gradio_api/file=/tmp/a.psd"), file.url)
    }

    @Test
    fun speaksTheQueueProtocol() = runBlocking<Unit> {
        server.job("""{"msg": "process_completed", "success": true, "output": {"data": []}}""")
        runJob()
        assertEquals("/config", server.takeRequest().target)

        val upload = server.takeRequest()
        assertEquals("/gradio_api/upload", upload.target)
        val form = upload.body!!.utf8()
        assertTrue(form, """name="files"; filename="picture.png"""" in form && "pixels" in form)

        val join = server.takeRequest()
        val job = Json.parseToJsonElement(join.body!!.utf8()).jsonObject
        val picture = job.getValue("data").jsonArray.first().jsonObject
        assertEquals("/gradio_api/queue/join", join.target)
        assertEquals("replica=7", join.headers["Cookie"])
        assertEquals(JsonPrimitive("/tmp/gradio/abc/picture.png"), picture["path"])
        assertEquals(JsonPrimitive("gradio.FileData"), picture.getValue("meta").jsonObject["_type"])
        assertEquals(JsonPrimitive(0), job["fn_index"])

        val session = (job.getValue("session_hash") as JsonPrimitive).content
        assertEquals("/gradio_api/queue/data?session_hash=$session", server.takeRequest().target)
    }

    @Test
    fun passesOnWhatTheServerSaysWentWrong() {
        server.job("""{"msg": "process_completed", "success": false, "output": {"error": "You have exceeded your GPU quota"}}""")
        assertEquals("You have exceeded your GPU quota", failure<ServerException.TaskFailed> { runJob() }.detail)
        server.job("""{"msg": "process_completed", "success": false, "output": {"error": "Try later", "title": "Too busy"}}""")
        assertEquals("Too busy", failure<ServerException.TaskFailed> { runJob() }.title)
        server.job("""{"msg": "process_completed", "success": false, "output": {"error": null}}""")
        assertNull(failure<ServerException.TaskFailed> { runJob() }.detail)
        server.job("""{"msg": "unexpected_error", "message": "Session not found"}""")
        assertEquals("Session not found", failure<ServerException.TaskFailed> { runJob() }.detail)
    }

    @Test
    fun noticesABrokenConnection() {
        server.job("""{"msg": "process_starts"}""")
        assertEquals("stream ended before the job did", failure<IOException> { runJob() }.message)
    }

    @Test
    fun tellsServersThatAreDownFromOnesThatAreNotGradio() {
        server.replies["/config"] = MockResponse(code = 503, body = "<html>Space is starting</html>")
        assertEquals(503, failure<ServerException.Http> { client.connect() }.code)
        server.replies["/config"] = MockResponse(code = 401, body = """{"detail": "Not authenticated"}""")
        assertEquals("Not authenticated", failure<ServerException.Http> { client.connect() }.detail)
        for (page in listOf("<html>My router</html>", "[]", """{"title": "Some other API"}""")) {
            server.replies["/config"] = MockResponse(body = page)
            assertNotNull(failure<ServerException.NotGradio> { client.connect() })
        }
    }

    /** The server cancels a job when its stream closes, so stopping must close it, and at once. */
    @Test
    fun cancellingHangsUp() = runBlocking {
        server.replies["/gradio_api/queue/data"] = MockResponse.Builder()
            .body("data: {\"msg\": \"process_starts\"}\n\n" + "data: {\"msg\": \"heartbeat\"}\n\n".repeat(1000))
            .throttleBody(32, 50, MILLISECONDS)
            .build()
        val started = CompletableDeferred<Unit>()
        val job = async(Dispatchers.IO) { runJob { started.complete(Unit) } }
        started.await()
        val before = System.nanoTime()
        job.cancelAndJoin()
        assertTrue(SECONDS.toNanos(2) > System.nanoTime() - before)
    }

    @Test
    fun downloadsAndReportsHowFarItIs() = runBlocking {
        server.replies["/gradio_api/file"] = MockResponse(body = "x".repeat(200_000))
        val target = folder.newFile()
        val steps = mutableListOf<Float?>()
        client.download(RemoteFile(server.url("/gradio_api/file"), "a.psd"), target) { steps += it }
        assertEquals(200_000, target.length())
        assertEquals(1f, steps.last())
    }

    @Test
    fun theTokenOnlyGoesToHuggingFace() {
        val space = "https://someone-see-through.hf.space/"
        assertEquals("Bearer hf_secret", tokenSentTo(space))
        assertNull(tokenSentTo("http://someone-see-through.hf.space/")) // readable on the way
        assertNull(tokenSentTo("http://192.168.0.5:7860/"))
        assertNull(tokenSentTo("https://hf.space.example.com/"))
        assertNull(tokenSentTo("https://evil-hf.space/"))
        // A result stored elsewhere is fetched without it, too.
        assertNull(tokenSentTo(space, file = "https://bucket.example.com/a.psd".toHttpUrl()))
    }

    @Test
    fun asksHuggingFaceAboutTheToken() = runBlocking {
        fun client(base: String, answer: () -> Int) = GradioClient(
            base.toHttpUrl(), "hf_secret",
            OkHttpClient.Builder().addInterceptor { chain ->
                assertEquals("https://huggingface.co/api/whoami-v2", chain.request().url.toString())
                assertEquals("Bearer hf_secret", chain.request().header("Authorization"))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(answer()).message("")
                    .body("{}".toResponseBody()).build()
            }.build(),
        )
        val space = "https://someone-see-through.hf.space/"
        assertNotNull(failure<ServerException.BadToken> { client(space) { 401 }.checkToken() })
        // Only a clear no counts.
        client(space) { 200 }.checkToken()
        client(space) { 429 }.checkToken()
        client(space) { throw IOException("offline") }.checkToken()
        client("http://192.168.0.5:7860/") { error("no reason to ask") }.checkToken()
        assertNotNull(failure<ServerException.BadToken> { GradioClient(space.toHttpUrl(), "ㅗㄹ_토큰").connect() })
    }

    private fun tokenSentTo(base: String, file: HttpUrl? = null): String? = runBlocking {
        var last: Request? = null
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            last = chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"components": [], "dependencies": []}""".toResponseBody()).build()
        }.build()
        val client = GradioClient(base.toHttpUrl(), "hf_secret", http)
        if (file == null) client.connect() else client.download(RemoteFile(file, "a.psd"), folder.newFile())
        last!!.header("x-hf-authorization")
    }

    private inline fun <reified T : Throwable> failure(crossinline block: suspend () -> Any?): T =
        assertThrows(T::class.java) { runBlocking { block() } }
}
