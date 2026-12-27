package app.seethrough.mobile.net

import app.seethrough.mobile.data.isDepthName
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A setting the server offers next to the picture, reduced to what the app can draw. */
sealed interface ServerOption {
    val label: String

    data class Slider(
        override val label: String,
        val min: Double,
        val max: Double,
        val step: Double,
        val default: Double,
    ) : ServerOption

    data class Number(override val label: String, val default: Double?) : ServerOption

    data class Toggle(override val label: String, val default: Boolean) : ServerOption

    data class Choice(
        override val label: String,
        val choices: List<Pair<String, JsonElement>>,
        val default: JsonElement,
    ) : ServerOption
}

/**
 * The picture-to-PSD function of a See-through server.
 *
 * The app asks the server what it offers instead of assuming it, so one code path covers the public
 * demo and a server on the user's own PC, and survives either of them adding or renaming a setting.
 */
class SeparationApi private constructor(val app: GradioApp, val endpoint: GradioEndpoint) {

    val options: List<ServerOption> = endpoint.inputs.filter { it.isVisible }.mapNotNull(::asOption)

    /** Input values in the server's order. [chosen] maps an option's label to the picked value. */
    fun inputs(picture: JsonObject, chosen: Map<String, JsonElement>): List<JsonElement> {
        val pictureInput = endpoint.inputs.first(::takesPicture)
        return endpoint.inputs.map { input ->
            when {
                input === pictureInput -> if (input.type == "imageeditor") asEditorValue(picture) else picture
                input.type == "state" -> JsonNull // the server fills in session state itself
                else -> chosen[input.label] ?: input.value
            }
        }
    }

    private fun asEditorValue(picture: JsonObject) = JsonObject(
        mapOf("background" to picture, "layers" to JsonArray(emptyList()), "composite" to picture),
    )

    private fun asOption(input: GradioComponent): ServerOption? = when (input.type) {
        "slider" -> {
            val min = input.number("minimum") ?: 0.0
            val max = input.number("maximum") ?: 100.0
            ServerOption.Slider(
                input.label, min, max,
                step = input.number("step") ?: 1.0,
                default = ((input.value as? JsonPrimitive)?.doubleOrNull ?: min).coerceIn(min, max),
            ).takeIf { min < max }
        }
        "number" -> ServerOption.Number(input.label, (input.value as? JsonPrimitive)?.doubleOrNull)
        "checkbox" -> ServerOption.Toggle(input.label, (input.value as? JsonPrimitive)?.booleanOrNull ?: false)
        "radio", "dropdown" -> input.list("choices").mapNotNull(::asChoice)
            .takeIf { it.size > 1 && input.value is JsonPrimitive }
            ?.let { ServerOption.Choice(input.label, it, input.value) }
        else -> null
    }

    /** Gradio sends choices as [shown, value] pairs. */
    private fun asChoice(choice: JsonElement): Pair<String, JsonElement>? = when (choice) {
        is JsonArray -> (choice.firstOrNull() as? JsonPrimitive)?.contentOrNull?.let { it to choice.last() }
        is JsonPrimitive -> choice.contentOrNull?.let { it to choice }
        else -> null
    }

    companion object {
        /** Null when nothing on this server takes a picture and gives back files. */
        fun find(app: GradioApp): SeparationApi? = app.endpoints
            .filter { it.hasBackend && it.inputs.any(::takesPicture) && score(it) > 0 }
            .maxByOrNull(::score)
            ?.let { SeparationApi(app, it) }

        private fun takesPicture(c: GradioComponent) = c.type == "image" || c.type == "imageeditor"

        private fun score(endpoint: GradioEndpoint) = endpoint.outputs.sumOf {
            val worth: Int = when (it.type) {
                "file", "downloadbutton" -> 10
                "gallery" -> 1
                else -> 0
            }
            worth
        }

        /** JSON for a numeric setting: whole numbers stay whole, as Python's `int` arguments need. */
        fun numberValue(value: Double): JsonPrimitive =
            if (value == Math.rint(value)) JsonPrimitive(value.roundToLong()) else JsonPrimitive(value)
    }
}

/** The files worth keeping out of everything a job returned. */
class SeparationFiles private constructor(val layers: RemoteFile?, val depth: RemoteFile?, val archive: RemoteFile?) {
    companion object {
        fun pick(files: List<RemoteFile>): SeparationFiles {
            val (depth, layers) = files.filter { it.name.endsWith(".psd", ignoreCase = true) }
                .partition { isDepthName(it.name) }
            return SeparationFiles(
                layers = layers.firstOrNull(),
                depth = depth.firstOrNull(),
                archive = files.firstOrNull { it.name.endsWith(".zip", ignoreCase = true) },
            )
        }
    }
}
