package com.multigame.launcher

import com.multigame.launcher.cloud.CompatResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatResultTest {
    private val tablet = CompatResult(
        wasm = true, jspi = true, webgl2 = "Adreno (TM) 740", webTransport = true, webgpu = null,
        sharedMemory = true, memoryGb = 8.0, cores = 8,
        webViewVersion = "Android System WebView 143.0.7499.34", brands = "Android WebView 143, Chromium 143",
    )

    @Test fun nothingMissingWithoutWebGpu() {
        assertEquals(emptyList<String>(), tablet.missing())
    }

    @Test fun listsMissingFeaturesInOrder() {
        assertEquals(listOf("JSPI", "WebTransport"), tablet.copy(jspi = false, webTransport = false).missing())
        assertEquals(listOf("WebAssembly", "JSPI", "WebGL 2", "WebTransport"),
            tablet.copy(wasm = false, jspi = false, webgl2 = null, webTransport = false).missing())
    }

    @Test fun knowsWhenPagesSeeWebView() {
        assertTrue(tablet.looksLikeWebView)
        assertFalse(tablet.copy(brands = "Google Chrome 143, Chromium 143").looksLikeWebView)
        assertFalse(tablet.copy(brands = null).looksLikeWebView)
    }
}
