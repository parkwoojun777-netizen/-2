package com.multigame.launcher

import com.multigame.launcher.cloud.CloudUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudUrlsTest {

    @Test fun addsHttpsToBareHost() {
        assertEquals("https://roblox.com", CloudUrls.normalize("roblox.com"))
        assertEquals("https://www.roblox.com/games/1", CloudUrls.normalize("  www.roblox.com/games/1 "))
    }

    @Test fun keepsFullUrls() {
        assertEquals("https://play.roblox.com/", CloudUrls.normalize("https://play.roblox.com/"))
        assertEquals("http://192.168.0.2:8080", CloudUrls.normalize("http://192.168.0.2:8080"))
    }

    @Test fun searchesPlainWords() {
        assertEquals("https://www.google.com/search?q=roblox+cloud", CloudUrls.normalize("roblox cloud"))
        assertEquals("https://www.google.com/search?q=roblox", CloudUrls.normalize("roblox"))
    }

    @Test fun emptyIsNull() {
        assertNull(CloudUrls.normalize("   "))
    }

    @Test fun onlyWebPagesAreRemembered() {
        assertTrue(CloudUrls.isWebPage("https://www.roblox.com/home"))
        assertFalse(CloudUrls.isWebPage("file:///android_asset/start.html#1"))
        assertFalse(CloudUrls.isWebPage(null))
    }

    @Test fun startPageCarriesPaneNumber() {
        assertEquals("file:///android_asset/start.html#3", CloudUrls.startPage(3))
    }
}

class UserAgentsTest {
    private val webView =
        "Mozilla/5.0 (Linux; Android 16; SM-X810 Build/BP2A.250605.031; wv) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Version/4.0 Chrome/143.0.7499.34 Safari/537.36"

    @Test fun chromeDropsWebViewMarkers() {
        assertEquals(
            "Mozilla/5.0 (Linux; Android 16; SM-X810 Build/BP2A.250605.031) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/143.0.7499.34 Safari/537.36",
            com.multigame.launcher.cloud.UserAgents.chrome(webView),
        )
    }

    @Test fun desktopKeepsChromeMajorVersion() {
        val ua = com.multigame.launcher.cloud.UserAgents.desktop(webView)
        assertTrue(ua.contains("Chrome/143.0.0.0"))
        assertTrue(ua.contains("X11; Linux x86_64"))
    }

    @Test fun webViewModeUsesDefault() {
        assertNull(com.multigame.launcher.cloud.UserAgents.forMode(com.multigame.launcher.cloud.UserAgents.MODE_WEBVIEW, webView))
    }
}
