package app.seethrough.mobile.net

import app.seethrough.mobile.Fixtures
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SeparationApiTest {
    private val picture = buildJsonObject { put("path", "/tmp/picture.png") }

    /** Configs of the same stand-in server, taken from Gradio 4.44 and 6.34. */
    private fun recorded(version: Int) = parse(Fixtures.bytes("config-gradio$version.json").decodeToString())

    private fun parse(config: String) =
        GradioApp.parse("http://pc:7860/".toHttpUrl(), Json.parseToJsonElement(config).jsonObject)!!

    @Test
    fun findsTheFunctionAndItsSettings() {
        for (version in listOf(4, 6)) {
            val api = SeparationApi.find(recorded(version))!!
            assertEquals("separate", api.endpoint.apiName)
            assertEquals(
                listOf(
                    ServerOption.Slider("Resolution", 768.0, 1536.0, 64.0, 1280.0),
                    ServerOption.Number("Seed", 42.0),
                    ServerOption.Toggle("Left-right split", true),
                ),
                api.options,
            )
        }
    }

    /** The official demo's config as it was in December 2026, less what the app never reads. */
    @Test
    fun understandsTheOfficialDemo() {
        val api = SeparationApi.find(parse(Fixtures.bytes("config-demo.json").decodeToString()))!!
        assertEquals("inference", api.endpoint.apiName)
        assertEquals(
            listOf(
                ServerOption.Slider("Resolution", 768.0, 1280.0, 64.0, 768.0),
                ServerOption.Slider("Seed", 0.0, 9999.0, 1.0, 42.0),
                ServerOption.Toggle("Split arms, eyes and ears into left/right layers", false),
            ),
            api.options,
        )
        assertEquals(
            listOf(picture, JsonPrimitive(768), JsonPrimitive(42), JsonPrimitive(false)),
            api.inputs(picture, emptyMap()),
        )
    }

    @Test
    fun knowsWhereEachVersionKeepsItsApi() {
        assertEquals("http://pc:7860/", recorded(4).api.toString())
        assertEquals("http://pc:7860/gradio_api", recorded(6).api.toString())
    }

    @Test
    fun sendsDefaultsExceptWhereTheUserChose() {
        val api = SeparationApi.find(recorded(6))!!
        assertEquals(
            listOf(picture, JsonPrimitive(1280), JsonPrimitive(42), JsonPrimitive(true)),
            api.inputs(picture, emptyMap()),
        )
        assertEquals(
            listOf(picture, JsonPrimitive(1024), JsonPrimitive(42), JsonPrimitive(false)),
            api.inputs(
                picture,
                mapOf(
                    "Resolution" to SeparationApi.numberValue(1024.0),
                    "Left-right split" to JsonPrimitive(false),
                    "Something this server lacks" to JsonPrimitive(1),
                ),
            ),
        )
    }

    @Test
    fun copesWithOtherInputs() {
        val api = SeparationApi.find(
            parse(
                """
                {"components": [
                  {"id": 1, "type": "imageeditor", "props": {"label": "Input"}},
                  {"id": 2, "type": "state", "props": {}},
                  {"id": 3, "type": "dropdown", "props": {"label": "Mode", "choices": [["Fast", "f"], ["Best", "b"]], "value": "b"}},
                  {"id": 4, "type": "textbox", "props": {"label": "Prompt", "value": ""}},
                  {"id": 5, "type": "slider", "props": {"label": "Secret", "minimum": 0, "maximum": 9, "value": 3, "visible": false}},
                  {"id": 6, "type": "downloadbutton", "props": {}},
                  {"id": 7, "type": "image", "props": {}}],
                 "dependencies": [
                  {"id": 0, "inputs": [1], "outputs": [7], "backend_fn": true, "api_name": "preview"},
                  {"id": 3, "inputs": [1, 2, 3, 4, 5], "outputs": [7, 6], "backend_fn": true, "api_name": false},
                  {"id": 4, "inputs": [1], "outputs": [6], "backend_fn": false, "api_name": "browser_only"}]}
                """,
            ),
        )!!
        assertEquals(3, api.endpoint.index)
        assertEquals(
            listOf(ServerOption.Choice("Mode", listOf("Fast" to JsonPrimitive("f"), "Best" to JsonPrimitive("b")), JsonPrimitive("b"))),
            api.options,
        )
        val sent = api.inputs(picture, emptyMap())
        assertEquals(picture, sent[0].jsonObject["background"])
        assertEquals(picture, sent[0].jsonObject["composite"])
        assertEquals(listOf(JsonNull, JsonPrimitive("b"), JsonPrimitive(""), JsonPrimitive(3)), sent.drop(1))
    }

    @Test
    fun turnsDownServersThatDoSomethingElse() {
        assertNull(GradioApp.parse("http://pc/".toHttpUrl(), Json.parseToJsonElement("""{"detail": "Not Found"}""").jsonObject))
        val translator = parse(
            """{"components": [{"id": 1, "type": "textbox", "props": {}}], "dependencies": [{"id": 0, "inputs": [1], "outputs": [1]}]}""",
        )
        assertNull(SeparationApi.find(translator))
    }

    @Test
    fun tellsTheResultFilesApart() {
        fun file(name: String) = RemoteFile("http://pc/file=$name".toHttpUrl(), name)
        val both = SeparationFiles.pick(listOf(file("a_depth.psd"), file("preview.png"), file("a.psd")))
        assertEquals("a.psd" to "a_depth.psd", both.layers?.name to both.depth?.name)
        val zipped = SeparationFiles.pick(listOf(file("result.ZIP")))
        assertNull(zipped.layers)
        assertNotNull(zipped.archive)
    }

    @Test
    fun keepsWholeNumbersWhole() {
        assertEquals("1280", SeparationApi.numberValue(1280.0).toString())
        assertEquals("0.35", SeparationApi.numberValue(0.35).toString())
        assertEquals("-1", SeparationApi.numberValue(-1.0).toString())
    }
}
