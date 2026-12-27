package app.seethrough.mobile.data

import app.seethrough.mobile.data.Settings.Companion.parseAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsTest {
    @Test
    fun understandsAddressesTheWayPeopleTypeThem() {
        val cases = mapOf(
            "192.168.0.5:7860" to "http://192.168.0.5:7860/",
            " 192.168.0.5 " to "http://192.168.0.5/",
            "localhost:7860" to "http://localhost:7860/",
            "mypc.local" to "http://mypc.local/",
            "http://192.168.0.5:7860" to "http://192.168.0.5:7860/",
            "0123456789abcdef.gradio.live" to "https://0123456789abcdef.gradio.live/",
            "https://example.com/see-through/?__theme=dark#top" to "https://example.com/see-through/",
        )
        for ((typed, url) in cases) assertEquals(typed, url, parseAddress(typed)?.toString())
    }

    @Test
    fun rejectsWhatIsNotAnAddress() {
        for (typed in listOf("", "   ", "내 컴퓨터", "http://", "ftp://192.168.0.5", "192.168.0.5:99999")) {
            assertNull(typed, parseAddress(typed))
        }
    }

    @Test
    fun usesTheServerThatIsSelected() {
        assertEquals(Settings.DEMO_URL, Settings(ServerKind.DEMO, ownServer = "192.168.0.5:7860").serverUrl)
        assertEquals("http://192.168.0.5:7860/", Settings(ServerKind.OWN, ownServer = "192.168.0.5:7860").serverUrl?.toString())
        assertNull(Settings(ServerKind.OWN).serverUrl)
    }
}
