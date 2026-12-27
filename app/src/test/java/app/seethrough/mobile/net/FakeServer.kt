package app.seethrough.mobile.net

import app.seethrough.mobile.Fixtures
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
import okio.Buffer

/** A See-through server with everything but the model: real recorded config, scripted job. */
class FakeServer : AutoCloseable {
    private val server = MockWebServer()

    /** What each path answers. Replace an entry to make the server misbehave. */
    val replies = mutableMapOf(
        "/config" to MockResponse(body = Fixtures.bytes("config-gradio6.json").decodeToString()),
        "/gradio_api/upload" to
            MockResponse(headers = headersOf("Set-Cookie", "replica=7; Path=/"), body = """["/tmp/gradio/abc/picture.png"]"""),
        "/gradio_api/queue/join" to MockResponse(body = """{"event_id": "e1"}"""),
        "/gradio_api/file=/out/picture.psd" to psd("pipeline.psd"),
        "/gradio_api/file=/out/picture_depth.psd" to psd("pipeline_depth.psd"),
    )

    /** Called for every request before it is answered. */
    var onRequest: (path: String) -> Unit = {}

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                onRequest(request.url.encodedPath)
                return replies[request.url.encodedPath] ?: MockResponse(code = 404)
            }
        }
        server.start()
    }

    fun url(path: String = "/") = server.url(path)

    fun takeRequest() = server.takeRequest()

    /** Scripts the job as a series of event-stream messages. */
    fun job(vararg messages: String) {
        replies["/gradio_api/queue/data"] = MockResponse(body = messages.joinToString("") { "data: $it\n\n" })
    }

    fun successfulJob() = job(
        """{"msg": "estimation", "rank": 1}""",
        """{"msg": "process_starts"}""",
        """{"msg": "progress", "progress_data": [{"index": 15, "length": 30}]}""",
        """{"msg": "process_completed", "success": true, "output": {"data": [{"path": "/out/picture.psd"}, {"path": "/out/picture_depth.psd"}]}}""",
    )

    override fun close() = server.close()

    private fun psd(name: String) =
        MockResponse.Builder().body(Buffer().write(Fixtures.bytes(name))).build()
}
