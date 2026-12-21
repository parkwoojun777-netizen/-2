package com.multigame.launcher.cloud

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.multigame.launcher.LayoutPreviewView
import com.multigame.launcher.R

/**
 * One cell of the Roblox split screen: a WebView with its own WebView profile,
 * so its cookies and storage (and therefore its logins) are separate from the
 * other cells. Each cell can be signed in to a different Roblox account, and
 * runs games in Roblox's own browser client (Web Play).
 */
@SuppressLint("SetJavaScriptEnabled")
class Pane(private val activity: CloudSplitActivity, val index: Int, soundOn: Boolean) {

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private val ALL_ORIGINS = setOf("*")
    }

    val root = FrameLayout(activity)
    private val color = LayoutPreviewView.SLOT_COLORS[index % LayoutPreviewView.SLOT_COLORS.size]
    private val prefs = activity.getSharedPreferences(CloudSplitActivity.PREFS, Context.MODE_PRIVATE)
    private val profileName = "multirun_pane_${index + 1}"

    /** False on old WebView versions: then all cells share one login. */
    var separateProfile = false
        private set

    private lateinit var web: WebView
    private var webAlive = false
    private var destroyed = false

    private val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val errorView = TextView(activity)
    private val handle = TextView(activity)
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var startScript: ScriptHandler? = null
    private val replyProxies = ArrayList<JavaScriptReplyProxy>()
    private var lastWebPlayStart = 0L

    var soundOn: Boolean = soundOn
        set(value) {
            if (field == value) return
            field = value
            applySound()
            updateHandle()
        }

    /** UserAgents.MODE_*: Chrome-compatible by default; v3.0's desktop switch carries over. */
    var browserMode: Int = prefs.getInt(
        "ua_mode_$index",
        if (prefs.getBoolean("desktop_$index", false)) UserAgents.MODE_DESKTOP else UserAgents.MODE_CHROME,
    )
        private set

    val hasCustomView get() = customView != null

    init {
        root.setBackgroundColor(Color.BLACK)
        createWebView()

        progress.max = 100
        progress.progressTintList = ColorStateList.valueOf(color)
        progress.visibility = View.GONE
        root.addView(progress, FrameLayout.LayoutParams(MATCH, dp(3), Gravity.TOP))

        errorView.apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 15f
            setBackgroundColor(0xF00E0F14.toInt())
            setPadding(dp(24), dp(24), dp(24), dp(24))
            visibility = View.GONE
            setOnClickListener { reload() }
        }
        root.addView(errorView, FrameLayout.LayoutParams(MATCH, MATCH))

        handle.apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            minWidth = dp(32)
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(color)
            }
            alpha = 0.75f
            elevation = dp(4).toFloat()
            contentDescription = activity.getString(R.string.pane_title, index + 1)
            setOnClickListener { activity.showPaneMenu(this@Pane) }
        }
        root.addView(handle, FrameLayout.LayoutParams(WRAP, dp(32), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(6)
        })
        updateHandle()
        loadHome()
    }

    // ------------------------------------------------------------------ WebView

    private fun createWebView() {
        val w = WebView(activity)
        separateProfile = false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                // Must happen before the WebView is used for anything else.
                ProfileStore.getInstance().getOrCreateProfile(profileName)
                WebViewCompat.setProfile(w, profileName)
                separateProfile = true
            } catch (_: Throwable) {
            }
        }
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false) // window.open / target=_blank stay in this cell
            userAgentString = UserAgents.forMode(browserMode, defaultUserAgent())
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.setBackgroundColor(Color.BLACK)
        w.webViewClient = Client()
        w.webChromeClient = Chrome()
        installSoundBridge(w)
        web = w
        webAlive = true
        root.addView(w, 0, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun installSoundBridge(w: WebView) {
        replyProxies.clear()
        startScript = null
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            try {
                WebViewCompat.addWebMessageListener(w, SoundScript.BRIDGE, ALL_ORIGINS) { _, message, _, _, reply ->
                    if (message.data == "hello") {
                        if (replyProxies.size >= 64) replyProxies.removeAt(0)
                        replyProxies += reply
                        runCatching { reply.postMessage(if (soundOn) "unmute" else "mute") }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        refreshStartScript(w)
    }

    /** Every new document (and iframe) starts muted or unmuted as this cell should be. */
    private fun refreshStartScript(w: WebView) {
        startScript?.let { runCatching { it.remove() } }
        startScript = null
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            startScript = try {
                WebViewCompat.addDocumentStartJavaScript(w, SoundScript.build(muted = !soundOn), ALL_ORIGINS)
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun applySound() {
        if (!webAlive) return
        refreshStartScript(web)
        val msg = if (soundOn) "unmute" else "mute"
        replyProxies.toList().forEach { runCatching { it.postMessage(msg) } }
        // Main frame; also the only path on WebViews without document-start scripts.
        web.evaluateJavascript(SoundScript.build(muted = !soundOn), null)
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            RobloxLinks.appLaunchToWebPlay(url)?.let { target ->
                return startWebPlay(view, target, request.hasGesture())
            }
            // Keep web pages in the cell; other app links (market:, intent: ...) can't open here.
            val scheme = request.url.scheme?.lowercase() ?: return true
            val blocked = scheme != "http" && scheme != "https" && scheme != "file" && scheme != "about"
            if (blocked) activity.onAppLinkBlocked()
            return blocked
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            hideError()
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (CloudUrls.isWebPage(url)) prefs.edit().putString("last_url_$index", url).apply()
            if (startScript == null) view.evaluateJavascript(SoundScript.build(muted = !soundOn), null)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) showError(error.description?.toString().orEmpty())
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // The page engine crashed or was killed for memory. Without handling
            // this the whole app would close; instead rebuild this cell.
            if (destroyed || view !== web) return true
            webAlive = false
            hideCustomView()
            root.removeView(view)
            view.destroy()
            root.post {
                if (destroyed) return@post
                createWebView()
                loadHome() // a game that was running comes back as its page, not rejoined
                activity.onPaneRestarted()
            }
            return true
        }
    }

    /**
     * Roblox's "Play" asked for the Roblox app, which can't run inside a cell:
     * start the same game here in Roblox's browser client instead.
     */
    private fun startWebPlay(view: WebView, target: String, userTapped: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        // Web Play itself handing over to the app means it isn't available here (beta not
        // open for this account, or this browser not accepted): don't bounce back and forth.
        val bouncing = RobloxLinks.isWebPlay(view.url) || (!userTapped && now - lastWebPlayStart < 60_000)
        if (bouncing) {
            activity.onWebPlayUnavailable()
            return true
        }
        lastWebPlayStart = now
        RobloxLinks.placeIdIn(target)?.let { id ->
            val onPage = RobloxLinks.gameOnPage(view.url, view.title)?.takeIf { it.placeId == id }
            activity.rememberGame(onPage ?: RobloxLinks.Game(id, null))
        }
        activity.onWebPlayStarting()
        view.loadUrl(target)
        return true
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            progress.progress = newProgress
            progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
        }

        // Page fullscreen (e.g. a game's fullscreen button) fills this cell only.
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            hideCustomView()
            customView = view
            customCallback = callback
            root.addView(view, 1, FrameLayout.LayoutParams(MATCH, MATCH))
        }

        override fun onHideCustomView() = hideCustomView()

        override fun onPermissionRequest(request: PermissionRequest) {
            request.deny() // no camera / microphone for cells
        }
    }

    private fun hideCustomView() {
        val v = customView ?: return
        customView = null
        root.removeView(v)
        customCallback?.let { runCatching { it.onCustomViewHidden() } }
        customCallback = null
    }

    fun exitCustomView() = hideCustomView()

    // ------------------------------------------------------------------ actions

    private fun startUrl() = CloudUrls.startPage(index + 1)

    fun loadHome() {
        if (!webAlive) return
        web.loadUrl(restoreUrl() ?: startUrl())
    }

    /**
     * The cell's last Roblox page. A game that was running reopens on its game page
     * (one tap on Play to rejoin) instead of every cell joining again at once.
     */
    private fun restoreUrl(): String? {
        val last = prefs.getString("last_url_$index", null) ?: return null
        if (!RobloxLinks.isRobloxLink(last)) return null // e.g. a cloud service from v3.0/3.1
        if (RobloxLinks.isWebPlay(last)) return RobloxLinks.placeIdIn(last)?.let(RobloxLinks::gamePage) ?: RobloxLinks.HOME
        return last
    }

    /** Opens [url] in this cell as it is. */
    fun openUrl(url: String) {
        if (!webAlive) return
        hideError()
        hideCustomView()
        web.loadUrl(url)
    }

    fun goStart() {
        if (!webAlive) return
        prefs.edit().remove("last_url_$index").apply()
        web.loadUrl(startUrl())
    }

    fun reload() {
        if (!webAlive) return
        hideError()
        web.reload()
    }

    fun goBack() {
        if (!webAlive) return
        if (web.canGoBack()) web.goBack() else goStart()
    }

    fun open(input: String) {
        if (!webAlive) return
        CloudUrls.normalize(input)?.let { web.loadUrl(it) }
    }

    fun currentUrl(): String = if (webAlive && CloudUrls.isWebPage(web.url)) web.url.orEmpty() else ""

    fun currentTitle(): String? = if (webAlive) web.title else null

    fun setBrowserMode(mode: Int) {
        browserMode = mode
        prefs.edit().putInt("ua_mode_$index", mode).remove("desktop_$index").apply()
        if (!webAlive) return
        web.settings.userAgentString = UserAgents.forMode(mode, defaultUserAgent())
        web.reload()
    }

    /** Forgets this cell's login (cookies and site storage). */
    fun clearLogin() {
        if (separateProfile && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileStore.getInstance().getProfile(profileName)?.let { profile ->
                profile.cookieManager.removeAllCookies(null)
                profile.webStorage.deleteAllData()
            }
        } else {
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
        goStart()
        if (webAlive) web.clearHistory()
    }

    fun pause() {
        if (webAlive) web.onPause()
    }

    fun resume() {
        if (webAlive) web.onResume()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        hideCustomView()
        root.removeAllViews()
        if (webAlive) {
            webAlive = false
            web.stopLoading()
            web.destroy()
        }
    }

    // ------------------------------------------------------------------ UI bits

    private fun updateHandle() {
        handle.text = if (soundOn) "${index + 1}  ♪" else "${index + 1}"
    }

    private fun showError(description: String) {
        errorView.text = activity.getString(R.string.load_error, description)
        errorView.visibility = View.VISIBLE
    }

    private fun hideError() {
        errorView.visibility = View.GONE
    }

    private fun defaultUserAgent(): String =
        runCatching { WebSettings.getDefaultUserAgent(activity) }.getOrDefault("")

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()
}
