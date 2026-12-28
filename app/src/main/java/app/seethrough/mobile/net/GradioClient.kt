package app.seethrough.mobile.net

import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

sealed class ServerException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    /** The server answered with an error status. [detail] is its own explanation, if it gave one. */
    class Http(val code: Int, val detail: String?) : ServerException("HTTP $code ${detail.orEmpty()}")

    /** The server answered, but not the way a Gradio app does. */
    class NotGradio(cause: Throwable? = null) : ServerException("not a Gradio server", cause)

    /** The function ran and failed; [title] and [detail] are what the server shows its own users. */
    class TaskFailed(val detail: String?, val title: String? = null) : ServerException("task failed: $title: $detail")

    /** Hugging Face does not know the token. */
    class BadToken : ServerException("Hugging Face refused the token")
}

sealed interface GradioEvent {
    /** [ahead] is the number of jobs in front of ours. */
    data class Queued(val ahead: Int, val etaSeconds: Double?) : GradioEvent
    /** [etaSeconds] is how long the server's recent jobs took. */
    data class Started(val etaSeconds: Double? = null) : GradioEvent
    data class Progress(val fraction: Float?, val description: String?) : GradioEvent
}

/** A file the server holds. */
data class RemoteFile(val url: HttpUrl, val name: String)

/** Speaks the queue protocol Gradio's own web page uses (Gradio 4, 5 and 6). */
class GradioClient(
    private val base: HttpUrl,
    hfToken: String? = null,
    http: OkHttpClient = OkHttpClient(),
) {
    // A Hugging Face token is only ever attached to Hugging Face's own hosts, over TLS.
    private val token = hfToken?.takeIf { it.isNotBlank() && base.isHttps && base.isHuggingFace() }

    private val http = http.newBuilder()
        .cookieJar(SessionCookies()) // load balancers pin a session to one replica with a cookie
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // Gradio sends a heartbeat every 15 s, so a longer silence means the line is dead.
        .readTimeout(75, TimeUnit.SECONDS)
        .build()

    suspend fun connect(): GradioApp {
        val config = fetchJson(request(base.newBuilder().addPathSegment("config").build()))
        return (config as? JsonObject)?.let { GradioApp.parse(base, it) } ?: throw ServerException.NotGradio()
    }

    /** The demo ignores a wrong token and quietly treats its owner as a guest, so ask Hugging Face itself. */
    suspend fun checkToken() {
        if (token == null) return
        val request = Request.Builder().url(WHO_AM_I).header("Authorization", "Bearer $token").build()
        val code = try {
            http.newCall(request).await { it.code }
        } catch (_: IOException) {
            return // says nothing about the token
        }
        if (code == 401) throw ServerException.BadToken()
    }

    /** Uploads [file] and returns the reference to pass as the value of an image or file input. */
    suspend fun upload(app: GradioApp, file: File, name: String, mimeType: String): JsonObject {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("files", name, file.asRequestBody(mimeType.toMediaType()))
            .build()
        val reply = fetchJson(request(app.api.at("upload"), body))
        val path = (reply as? JsonArray)?.firstOrNull().text() ?: throw ServerException.NotGradio()
        return buildJsonObject {
            put("path", path)
            put("orig_name", name)
            put("mime_type", mimeType)
            put("size", file.length())
            putJsonObject("meta") { put("_type", "gradio.FileData") }
        }
    }

    /**
     * Queues [endpoint] and follows it to the end, returning its output values. The server drops the
     * job as soon as this connection closes, so cancelling the coroutine cancels the job too.
     */
    suspend fun run(
        app: GradioApp,
        endpoint: GradioEndpoint,
        inputs: List<JsonElement>,
        onEvent: (GradioEvent) -> Unit,
    ): JsonArray {
        val session = UUID.randomUUID().toString().replace("-", "").take(12)
        val job = buildJsonObject {
            put("data", JsonArray(inputs))
            put("event_data", JsonNull)
            put("fn_index", endpoint.index)
            put("trigger_id", JsonNull)
            put("session_hash", session)
        }
        fetchJson(request(app.api.at("queue/join"), job.toString().toRequestBody(JSON_TYPE)))

        val stream = app.api.at("queue/data").newBuilder().addQueryParameter("session_hash", session).build()
        return http.newCall(request(stream)).await { response ->
            response.requireSuccess()
            followJob(response, onEvent)
        }
    }

    suspend fun download(file: RemoteFile, target: File, onProgress: (Float?) -> Unit = {}) {
        // The token goes along only if the file lives on the server it was issued for.
        val sameServer = file.url.host == base.host
        http.newCall(request(file.url, withToken = sameServer)).await { response ->
            response.requireSuccess()
            val total = response.body.contentLength()
            target.outputStream().use { out ->
                val input = response.body.byteStream()
                val chunk = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    out.write(chunk, 0, n)
                    done += n
                    onProgress(if (total > 0) done.toFloat() / total else null)
                }
            }
        }
    }

    /** Every file mentioned anywhere in [output], in order. */
    fun files(app: GradioApp, output: JsonElement): List<RemoteFile> = when (output) {
        is JsonArray -> output.flatMap { files(app, it) }
        is JsonObject -> asFile(app, output)?.let(::listOf) ?: output.values.flatMap { files(app, it) }
        else -> emptyList()
    }

    private fun asFile(app: GradioApp, value: JsonObject): RemoteFile? {
        val path = value["path"].text() ?: return null
        val url = value["url"].text()?.let { base.resolve(it) }
            // Gradio serves its cache at `file=<server path>`; the path must stay unescaped.
            ?: "${app.api.at("")}file=$path".let { base.resolve(it) }
            ?: return null
        val name = value["orig_name"].text() ?: path.replace('\\', '/').substringAfterLast('/')
        return RemoteFile(url, name)
    }

    private fun followJob(response: Response, onEvent: (GradioEvent) -> Unit): JsonArray {
        val source = response.body.source()
        while (true) {
            val line = source.readUtf8Line() ?: throw IOException("stream ended before the job did")
            if (!line.startsWith("data:")) continue
            val message = parseJson(line.removePrefix("data:")) as? JsonObject ?: continue
            when (message["msg"].text()) {
                "estimation" ->
                    onEvent(GradioEvent.Queued(ahead = message["rank"].int() ?: 0, etaSeconds = message["rank_eta"].double()))
                "process_starts" -> onEvent(GradioEvent.Started(message["eta"].double()))
                "progress" -> readProgress(message)?.let(onEvent)
                // On Hugging Face's shared GPUs a job that has started may still wait for its turn.
                "log" -> if (message["title"].text() == "ZeroGPU queue") {
                    onEvent(if (message["level"].text() == "success") GradioEvent.Started() else GradioEvent.Queued(0, null))
                }
                "process_completed" -> {
                    val output = message["output"] as? JsonObject ?: JsonObject(emptyMap())
                    if ((message["success"] as? JsonPrimitive)?.booleanOrNull != true) {
                        throw ServerException.TaskFailed(output["error"].text(), output["title"].text())
                    }
                    return output["data"] as? JsonArray ?: throw ServerException.NotGradio()
                }
                "unexpected_error", "server_stopped" ->
                    throw ServerException.TaskFailed(message["message"].text())
            }
        }
    }

    private fun readProgress(message: JsonObject): GradioEvent.Progress? {
        // Nested progress bars arrive outermost first; the innermost one is what is moving.
        val bar = (message["progress_data"] as? JsonArray)?.lastOrNull() as? JsonObject ?: return null
        val length = bar["length"].double()
        val fraction = bar["progress"].double() ?: bar["index"].double()?.let { i -> length?.takeIf { it > 0 }?.let { i / it } }
        return GradioEvent.Progress(fraction?.toFloat()?.coerceIn(0f, 1f), bar["desc"].text()?.ifBlank { null })
    }

    private fun request(url: HttpUrl, body: RequestBody? = null, withToken: Boolean = true) =
        Request.Builder().url(url).apply {
            if (body != null) post(body)
            if (withToken && token != null) {
                // Hangul typed by mistake, say: no token, and nothing a header can hold.
                if (token.any { it !in '!'..'~' }) throw ServerException.BadToken()
                // The header Gradio's official client uses, so apps can keep Authorization for themselves.
                header("x-hf-authorization", "Bearer $token")
            }
        }.build()

    private suspend fun fetchJson(request: Request): JsonElement = http.newCall(request).await { response ->
        response.requireSuccess()
        parseJson(response.body.string())
    }

    private fun parseJson(text: String): JsonElement = try {
        Json.parseToJsonElement(text)
    } catch (e: SerializationException) {
        throw ServerException.NotGradio(e)
    }

    private fun Response.requireSuccess() {
        if (isSuccessful) return
        val detail = runCatching { (parseJson(body.string()) as? JsonObject)?.get("detail").text() }.getOrNull()
        throw ServerException.Http(code, detail)
    }

    private class SessionCookies : CookieJar {
        private val cookies = LinkedHashMap<String, Cookie>()

        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) =
            cookies.forEach { this.cookies["${it.domain}|${it.path}|${it.name}"] = it }

        @Synchronized
        override fun loadForRequest(url: HttpUrl) = cookies.values.filter { it.matches(url) }
    }

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()
        private const val WHO_AM_I = "https://huggingface.co/api/whoami-v2"
    }
}

/** Fetches [url] the way the web page that offered it would. */
suspend fun OkHttpClient.download(url: HttpUrl, userAgent: String, cookies: String?, target: File) {
    val request = Request.Builder().url(url).header("User-Agent", userAgent)
        .apply { if (!cookies.isNullOrEmpty()) header("Cookie", cookies) }
        .build()
    newCall(request).await { response ->
        if (!response.isSuccessful) throw ServerException.Http(response.code, null)
        target.outputStream().use { response.body.byteStream().copyTo(it) }
    }
}

internal fun HttpUrl.isHuggingFace() = host == "huggingface.co" || host.endsWith(".hf.space")

private fun HttpUrl.at(path: String) = newBuilder().addPathSegments(path).build()

/** Runs the call, reading the response in [read], and cancels it when the coroutine is cancelled. */
private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (waiting.isActive) waiting.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use(read) }
            if (!waiting.isActive) return
            result.fold(waiting::resume, waiting::resumeWithException)
        }
    })
}
