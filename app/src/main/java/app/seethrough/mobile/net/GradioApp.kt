package app.seethrough.mobile.net

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl

/** What a Gradio server says about itself in `/config`: its components and callable functions. */
class GradioApp(
    /** Base for every API call, already including the `/gradio_api` prefix newer versions use. */
    val api: HttpUrl,
    val endpoints: List<GradioEndpoint>,
) {
    companion object {
        /** Returns null when [config] does not look like a Gradio config. */
        fun parse(base: HttpUrl, config: JsonObject): GradioApp? {
            val components = (config["components"] as? JsonArray ?: return null)
                .filterIsInstance<JsonObject>()
                .mapNotNull { c ->
                    val id = c["id"].int() ?: return@mapNotNull null
                    id to GradioComponent(id, c["type"].text().orEmpty(), c["props"] as? JsonObject ?: JsonObject(emptyMap()))
                }.toMap()
            val endpoints = (config["dependencies"] as? JsonArray ?: return null)
                .filterIsInstance<JsonObject>()
                .mapIndexed { position, d ->
                    fun resolve(key: String) =
                        (d[key] as? JsonArray).orEmpty().mapNotNull { components[it.int()] }
                    GradioEndpoint(
                        index = d["id"].int() ?: position, // absent before Gradio 4.32
                        apiName = d["api_name"].text(),
                        hasBackend = (d["backend_fn"] as? JsonPrimitive)?.contentOrNull != "false",
                        inputs = resolve("inputs"),
                        outputs = resolve("outputs"),
                    )
                }
            val prefix = config["api_prefix"].text().orEmpty().trim('/')
            val api = if (prefix.isEmpty()) base else base.newBuilder().addPathSegments(prefix).build()
            return GradioApp(api, endpoints)
        }
    }
}

class GradioEndpoint(
    val index: Int,
    val apiName: String?,
    val hasBackend: Boolean,
    val inputs: List<GradioComponent>,
    val outputs: List<GradioComponent>,
)

class GradioComponent(val id: Int, val type: String, private val props: JsonObject) {
    val label: String get() = props["label"].text().orEmpty()
    val value: JsonElement get() = props["value"] ?: JsonNull
    val isVisible: Boolean get() = (props["visible"] as? JsonPrimitive)?.contentOrNull != "false"

    fun number(key: String): Double? = (props[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
    fun text(key: String): String? = props[key].text()
    fun list(key: String): List<JsonElement> = (props[key] as? JsonArray).orEmpty()
}

internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull
internal fun JsonElement?.double(): Double? = (this as? JsonPrimitive)?.doubleOrNull
