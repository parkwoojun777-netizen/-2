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
