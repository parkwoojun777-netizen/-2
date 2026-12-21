package com.multigame.launcher.cloud

/** What [CompatCheck] found. */
data class CompatResult(
    val wasm: Boolean,
    val jspi: Boolean,
    /** GPU name (or "yes"); null when WebGL 2 is missing. */
    val webgl2: String?,
    val webTransport: Boolean,
    /** Adapter description (or "yes"); null when WebGPU is missing. */
    val webgpu: String?,
    /** SharedArrayBuffer and shared WebAssembly memory in an isolated page (threads). */
    val sharedMemory: Boolean,
    val memoryGb: Double?,
    val cores: Int?,
    val webViewVersion: String?,
    val brands: String?,
) {
    /** Browser features Roblox's Web Play uses that this WebView lacks. */
    fun missing(): List<String> = buildList {
        if (!wasm) add("WebAssembly")
        if (!jspi) add("JSPI")
        if (webgl2 == null) add("WebGL 2")
        if (!webTransport) add("WebTransport")
    }

    /** Pages see an Android WebView here, not the Chrome app. */
    val looksLikeWebView get() = brands?.contains("WebView", ignoreCase = true) == true
}
