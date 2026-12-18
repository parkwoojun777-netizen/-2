package com.multigame.launcher

import com.multigame.launcher.cloud.CloudUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudUrlsTest {

    @Test fun addsHttpsToBareHost() {
        assertEquals("https://now.gg", CloudUrls.normalize("now.gg"))
        assertEquals("https://now.gg/apps/x", CloudUrls.normalize("  now.gg/apps/x "))
    }

    @Test fun keepsFullUrls() {
        assertEquals("https://easyfun.gg/", CloudUrls.normalize("https://easyfun.gg/"))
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
        assertTrue(CloudUrls.isWebPage("https://now.gg/"))
        assertFalse(CloudUrls.isWebPage("file:///android_asset/start.html#1"))
        assertFalse(CloudUrls.isWebPage(null))
    }

    @Test fun startPageCarriesPaneNumber() {
        assertEquals("file:///android_asset/start.html#3", CloudUrls.startPage(3))
    }
}
