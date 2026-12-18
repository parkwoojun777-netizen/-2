package com.multigame.launcher.cloud

import java.net.URLEncoder

object CloudUrls {

    const val START_PAGE = "file:///android_asset/start.html"

    fun startPage(paneNumber: Int) = "$START_PAGE#$paneNumber"

    /** Turns what the user typed into a URL: adds https://, or searches for plain words. */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*").matches(text)) return text
        val looksLikeHost = !text.contains(' ') && (text.contains('.') || text.startsWith("localhost"))
        return if (looksLikeHost) "https://$text"
        else "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
    }

    /** Only real web pages are remembered as the cell's last page. */
    fun isWebPage(url: String?) = url != null && (url.startsWith("https://") || url.startsWith("http://"))
}

/** User-agent strings for a cell's browser mode. */
object UserAgents {
    const val MODE_WEBVIEW = 0
    const val MODE_CHROME = 1
    const val MODE_DESKTOP = 2

    /**
     * Android Chrome's form of the WebView default: drops the "; wv" marker and the
     * "Version/4.0" token. Some sites (Roblox Web Play beta) offer browser play
     * only to Chrome.
     */
    fun chrome(webViewDefault: String): String =
        webViewDefault.replace("; wv)", ")").replace(Regex("Version/\\d+(\\.\\d+)* "), "")

    /** Like Chrome's "Desktop site". */
    fun desktop(webViewDefault: String): String {
        val major = Regex("Chrome/(\\d+)").find(webViewDefault)?.groupValues?.get(1) ?: "131"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
    }

    /** null means "use the WebView default". */
    fun forMode(mode: Int, webViewDefault: String): String? = when (mode) {
        MODE_CHROME -> chrome(webViewDefault)
        MODE_DESKTOP -> desktop(webViewDefault)
        else -> null
    }
}
