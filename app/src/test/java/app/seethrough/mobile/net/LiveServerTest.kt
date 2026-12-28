package app.seethrough.mobile.net

import app.seethrough.mobile.data.Settings.Companion.parseAddress
import app.seethrough.mobile.psd.PsdReader
import java.io.File
import java.nio.ByteBuffer
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Runs a whole separation on real servers, skipped unless told where they are:
 *
 *     SEE_THROUGH_SERVERS="http://127.0.0.1:7860 ..." ./gradlew :app:testDebugUnitTest --tests '*LiveServerTest'
 *
 * SEE_THROUGH_PICTURE names the picture to send; without it a tiny one goes out, which suits
 * stand-in servers but not the real model.
 */
class LiveServerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun separatesAPicture() {
        val servers = System.getenv("SEE_THROUGH_SERVERS").orEmpty().split(' ').filter { it.isNotBlank() }
        assumeTrue("no servers given", servers.isNotEmpty())
        for (server in servers) runBlocking { separate(server) }
    }

    private suspend fun separate(server: String) {
        val client = GradioClient(checkNotNull(parseAddress(server)), System.getenv("HF_TOKEN"))
        val api = checkNotNull(SeparationApi.find(client.connect())) { "$server: nothing here takes a picture and returns files" }
        println("$server: calling ${api.endpoint.apiName} with ${api.options}")

        val uploaded = client.upload(api.app, picture, "picture.png", "image/png")
        val events = mutableListOf<GradioEvent>()
        val output = client.run(api.app, api.endpoint, api.inputs(uploaded, emptyMap<String, JsonElement>())) { events += it }
        println("$server: ${events.size} events, first ${events.take(3)}, last ${events.lastOrNull()}")
        println("$server: returned $output")

        val files = SeparationFiles.pick(client.files(api.app, output))
        val target = folder.newFile()
        client.download(checkNotNull(files.layers ?: files.archive), target)
        if (files.layers != null) {
            val doc = PsdReader.read(ByteBuffer.wrap(target.readBytes()))
            println("$server: ${doc.width}x${doc.height}, ${doc.layers.map { it.name }}, depth ${files.depth?.name}")
            assertTrue(doc.layers.size > 1)
        }
        assertTrue(events.any { it is GradioEvent.Started })
    }

    private val picture by lazy {
        System.getenv("SEE_THROUGH_PICTURE")?.let(::File)
            ?: folder.newFile("picture.png").apply { writeBytes(Base64.getDecoder().decode(TINY_PNG)) }
    }

    private companion object {
        const val TINY_PNG = "iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFklEQVR42mP8//8/AwMDEwMDAwMDAwAkBgMB/umWrAAAAABJRU5ErkJggg=="
    }
}
