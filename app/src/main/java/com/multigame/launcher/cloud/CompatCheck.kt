package com.multigame.launcher.cloud

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * Checks, in a hidden WebView set up like a cell, whether this tablet's WebView has
 * the browser features Roblox's Web Play uses. Everything stays on the tablet: the
 * test page comes from the app (appassets.androidplatform.net is answered here and
 * never fetched from the network).
 */
@SuppressLint("SetJavaScriptEnabled")
class CompatCheck(
    private val activity: Activity,
    private val host: ViewGroup,
    private val browserMode: Int,
    private val done: (CompatResult?) -> Unit,
) {
    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val PATH = "/multirun/check.html"
        private const val TIMEOUT_MS = 12_000L
        private const val POLL_MS = 300L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var polling = false
    private var finished = false

    fun start() {
        val w = WebView(activity)
        web = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        val defaultUa = runCatching { WebSettings.getDefaultUserAgent(activity) }.getOrDefault("")
        UserAgents.forMode(browserMode, defaultUa)?.let { w.settings.userAgentString = it }
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.url.host != HOST) return null
                if (request.url.path != PATH) {
                    return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
                return WebResourceResponse(
                    "text/html", "utf-8", 200, "OK",
                    mapOf(
                        // Cross-origin isolated, like a game page that uses threads.
                        "Cross-Origin-Opener-Policy" to "same-origin",
                        "Cross-Origin-Embedder-Policy" to "require-corp",
                        "Cache-Control" to "no-store",
                    ),
                    activity.assets.open("check.html"),
                )
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onPageFinished(view: WebView, url: String?) = poll()

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish(null)
                return true
            }
        }
        // Attached (1 px, under the cells) so graphics contexts can be created.
        host.addView(w, 0, FrameLayout.LayoutParams(1, 1))
        w.loadUrl("https://$HOST$PATH")
        handler.postDelayed({ finish(null) }, TIMEOUT_MS)
    }

    fun cancel() = finish(null, notify = false)

    private fun poll() {
        if (finished || polling) return
        polling = true
        pollOnce()
    }

    private fun pollOnce() {
        val w = web ?: return
        w.evaluateJavascript("window.__mrResult || null") { value ->
            if (finished) return@evaluateJavascript
            if (value == null || value == "null") handler.postDelayed({ pollOnce() }, POLL_MS)
            else handler.post { finish(parse(value)) }
        }
    }

    private fun parse(json: String): CompatResult? = runCatching {
        val o = JSONObject(json)
        fun str(name: String) = if (o.isNull(name)) null else o.optString(name).takeIf { it.isNotEmpty() }
        CompatResult(
            wasm = o.optBoolean("wasm"),
            jspi = o.optBoolean("jspi"),
            webgl2 = str("webgl2"),
            webTransport = o.optBoolean("webtransport"),
            webgpu = str("webgpu"),
            sharedMemory = o.optBoolean("sharedMemory"),
            memoryGb = if (o.isNull("memory")) null else o.optDouble("memory").takeIf { !it.isNaN() && it > 0 },
            cores = if (o.isNull("cores")) null else o.optInt("cores").takeIf { it > 0 },
            webViewVersion = webViewVersion(),
            brands = str("brands"),
        )
    }.getOrNull()

    private fun webViewVersion(): String? {
        val pkg = runCatching { WebViewCompat.getCurrentWebViewPackage(activity) }.getOrNull() ?: return null
        val name = when (pkg.packageName) {
            "com.google.android.webview" -> "Android System WebView"
            "com.android.chrome" -> "Chrome"
            else -> pkg.packageName
        }
        return "$name ${pkg.versionName.orEmpty()}".trim()
    }

    private fun finish(result: CompatResult?, notify: Boolean = true) {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        web?.let { w ->
            host.removeView(w)
            w.stopLoading()
            handler.post { w.destroy() } // not inside the WebView's own callback
        }
        web = null
        if (notify) done(result)
    }
}
