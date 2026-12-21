package com.multigame.launcher.cloud

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.multigame.launcher.Arrangement
import com.multigame.launcher.LayoutCalculator
import com.multigame.launcher.R

/**
 * MultiRun's own Roblox split screen. The screen is divided into 2-4 cells by
 * this app (no system split screen, pop-up view or work profile involved), and
 * each cell runs Roblox in Roblox's own browser client (Web Play) in its own
 * WebView profile, so each cell can be signed in to a different Roblox account.
 */
class CloudSplitActivity : Activity() {

    companion object {
        const val PREFS = "cloud_split"
        const val MAX_PANES = 4
        private val COUNTS = intArrayOf(2, 3, 4)
        private const val RECENT_GAMES = "recent_games"

        /** Cells start a game one after another, so they don't all load at once. */
        private const val STAGGER_MS = 3000L
    }

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private lateinit var stage: FrameLayout
    private val panes = ArrayList<Pane>()
    private var maximized = -1
    private val pendingLoads = ArrayList<Runnable>()
    private var compatCheck: CompatCheck? = null
    private val lastNotice = HashMap<Int, Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        stage = FrameLayout(this).apply { setBackgroundColor(0xFF1A1B22.toInt()) }
        stage.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) stage.post { layoutPanes() }
        }
        setContentView(stage)
        hideSystemBars()

        setPaneCount(prefs.getInt("count", 2), save = false)
        if (panes.isNotEmpty() && !panes[0].separateProfile) toast(getString(R.string.cloud_shared_login))
        if (!prefs.getBoolean("intro_shown_32", false)) {
            prefs.edit().putBoolean("intro_shown_32", true).apply()
            showIntro()
        }
    }

    // ------------------------------------------------------------------ cells

    private fun soundPane() = prefs.getInt("sound_pane", 0)

    private fun arrangement() = Arrangement.entries.getOrElse(prefs.getInt("arrange", 0)) { Arrangement.AUTO }

    private fun setPaneCount(n: Int, save: Boolean = true) {
        val count = n.coerceIn(1, MAX_PANES)
        while (panes.size > count) {
            val p = panes.removeAt(panes.lastIndex)
            stage.removeView(p.root)
            p.destroy()
        }
        while (panes.size < count) {
            val p = Pane(this, panes.size, soundOn = panes.size == soundPane())
            panes += p
            stage.addView(p.root, FrameLayout.LayoutParams(0, 0))
        }
        if (maximized >= count) maximized = -1
        if (save) prefs.edit().putInt("count", count).apply()
        layoutPanes()
    }

    /** Places the cells ourselves, using the same tiling as the launcher's preview. */
    private fun layoutPanes() {
        val w = stage.width
        val h = stage.height
        if (w == 0 || h == 0) return
        val tiles = LayoutCalculator.tiles(panes.size, w, h, arrangement(), gap = dp(2))
        panes.forEachIndexed { i, p ->
            val lp = p.root.layoutParams as FrameLayout.LayoutParams
            if (i == maximized) {
                lp.width = w; lp.height = h; lp.leftMargin = 0; lp.topMargin = 0
            } else {
                val t = tiles[i]
                lp.width = t.width; lp.height = t.height; lp.leftMargin = t.left; lp.topMargin = t.top
            }
            lp.gravity = Gravity.TOP or Gravity.START
            p.root.layoutParams = lp
        }
        // The enlarged cell covers the others, which keep running underneath.
        if (maximized in panes.indices) panes[maximized].root.bringToFront()
    }

    private fun setSoundPane(i: Int) {
        prefs.edit().putInt("sound_pane", i).apply()
        panes.forEachIndexed { j, p -> p.soundOn = j == i }
    }

    private fun toggleMaximized(i: Int) {
        maximized = if (maximized == i) -1 else i
        layoutPanes()
    }

    /** Opens [url] in every cell (but [except]), one cell after another. */
    private fun openEverywhere(url: String, except: Pane? = null, stagger: Long = STAGGER_MS) {
        cancelPendingLoads()
        var delay = 0L
        panes.filter { it !== except }.forEach { p ->
            val load = Runnable { p.openUrl(url) }
            pendingLoads += load
            stage.postDelayed(load, delay)
            delay += stagger
        }
    }

    private fun cancelPendingLoads() {
        pendingLoads.forEach { stage.removeCallbacks(it) }
        pendingLoads.clear()
    }

    // ------------------------------------------------------------------ games

    private fun recentGames() = RobloxLinks.decode(prefs.getString(RECENT_GAMES, null))

    fun rememberGame(game: RobloxLinks.Game) {
        prefs.edit().putString(RECENT_GAMES, RobloxLinks.encode(RobloxLinks.remember(recentGames(), game))).apply()
    }

    /** Starts [game] in [target], or in every cell when [target] is null. */
    private fun startGame(game: RobloxLinks.Game, target: Pane?, asPage: Boolean = false) {
        rememberGame(game)
        val url = if (asPage) RobloxLinks.gamePage(game.placeId) else RobloxLinks.webPlay(game.placeId)
        if (target != null) {
            target.openUrl(url)
        } else {
            openEverywhere(url)
            if (panes.size > 1) toast(getString(R.string.game_starting_all, panes.size))
        }
    }

    /** What the user typed in the game box. False (and a hint) if it isn't a Roblox game. */
    private fun submitGame(text: String, target: Pane?, asPage: Boolean): Boolean {
        val input = text.trim()
        val game = RobloxLinks.parseGame(input)
        val link = CloudUrls.normalize(input)
        when {
            // Private-server and share links go to Roblox's page, which knows what they mean.
            link != null && RobloxLinks.isRobloxLink(link) && (game == null || RobloxLinks.isPrivateServerLink(input)) -> {
                game?.let(::rememberGame)
                if (target != null) target.openUrl(link) else openEverywhere(link)
            }
            game != null -> startGame(game, target, asPage)
            else -> {
                toast(getString(R.string.game_invalid))
                return false
            }
        }
        return true
    }

    /** "This game in every cell", from a cell showing a game page or a running game. */
    private fun playEverywhereFrom(p: Pane, placeId: Long) {
        val game = RobloxLinks.gameOnPage(p.currentUrl(), p.currentTitle())?.takeIf { it.placeId == placeId }
            ?: RobloxLinks.Game(placeId, null)
        rememberGame(game)
        // A cell already playing it keeps playing.
        val playingHere = RobloxLinks.isWebPlay(p.currentUrl())
        openEverywhere(RobloxLinks.webPlay(placeId), except = if (playingHere) p else null)
        toast(getString(R.string.game_starting_all, panes.size))
    }

    private fun showGameDialog(target: Pane?) {
        val builder = AlertDialog.Builder(this)
        val ctx = builder.context
        val input = EditText(ctx).apply {
            hint = getString(R.string.game_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(6), dp(22), dp(4))
            addView(input)
            addView(smallText(ctx, getString(R.string.game_help)))
        }
        lateinit var dialog: AlertDialog
        val recent = recentGames()
        if (recent.isNotEmpty()) {
            column.addView(smallText(ctx, getString(R.string.game_recent)).apply {
                setPadding(0, dp(14), 0, dp(2))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            recent.forEach { g ->
                column.addView(TextView(ctx).apply {
                    text = g.name?.let { getString(R.string.game_recent_item, it, g.placeId) }
                        ?: getString(R.string.game_number, g.placeId)
                    textSize = 16f
                    setPadding(dp(4), dp(11), dp(4), dp(11))
                    background = themeDrawable(ctx, android.R.attr.selectableItemBackground)
                    setOnClickListener {
                        dialog.dismiss()
                        startGame(g, target)
                    }
                })
            }
        }
        dialog = builder
            .setTitle(if (target == null) getString(R.string.game_title_all) else getString(R.string.game_title_pane, target.index + 1))
            .setView(ScrollView(ctx).apply { addView(column) })
            .setPositiveButton(R.string.game_play, null)
            .setNeutralButton(R.string.game_page, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Set here so a wrong entry keeps the dialog open.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (submitGame(input.text.toString(), target, asPage = false)) dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                if (submitGame(input.text.toString(), target, asPage = true)) dialog.dismiss()
            }
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
            if (submitGame(input.text.toString(), target, asPage = false)) dialog.dismiss()
            true
        }
        dialog.show()
    }

    // ------------------------------------------------------------------ notices from cells

    /** Shows [msg] unless the same notice was shown in the last [gapMs]. */
    private fun notice(id: Int, msg: String, gapMs: Long = 4000) {
        val now = SystemClock.elapsedRealtime()
        if (now - (lastNotice[id] ?: -gapMs - 1) <= gapMs) return
        lastNotice[id] = now
        toast(msg)
    }

    fun onPaneRestarted() = notice(R.string.cloud_renderer_restart, getString(R.string.cloud_renderer_restart), 5000)

    /** A page tried to open an app that has no browser version (market:, intent: ...). */
    fun onAppLinkBlocked() = notice(R.string.app_link_blocked, getString(R.string.app_link_blocked))

    /** Roblox's Play button: the game starts in this cell's browser client instead of the app. */
    fun onWebPlayStarting() = notice(R.string.web_play_starting, getString(R.string.web_play_starting), 8000)

    fun onWebPlayUnavailable() = notice(R.string.web_play_unavailable, getString(R.string.web_play_unavailable), 8000)

    // ------------------------------------------------------------------ menus

    /** A list dialog of labelled actions. */
    private inner class ActionMenu(private val title: String) {
        private val labels = ArrayList<String>()
        private val actions = ArrayList<() -> Unit>()

        fun item(label: String, action: () -> Unit) {
            labels += label
            actions += action
        }

        fun show() {
            AlertDialog.Builder(this@CloudSplitActivity)
                .setTitle(title)
                .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
                .show()
        }
    }

    fun showPaneMenu(p: Pane) {
        val i = p.index
        val menu = ActionMenu(getString(R.string.pane_title, i + 1))
        menu.item(getString(R.string.pane_play_game)) { showGameDialog(p) }
        RobloxLinks.placeIdIn(p.currentUrl())?.let { id ->
            menu.item(getString(R.string.pane_game_everywhere)) { playEverywhereFrom(p, id) }
        }
        menu.item(getString(R.string.pane_reload)) { p.reload() }
        menu.item(getString(R.string.pane_back)) { p.goBack() }
        menu.item(getString(if (p.soundOn) R.string.pane_sound_off else R.string.pane_sound_on)) {
            setSoundPane(if (p.soundOn) -1 else i)
        }
        menu.item(getString(if (maximized == i) R.string.pane_restore else R.string.pane_maximize)) { toggleMaximized(i) }
        menu.item(getString(R.string.pane_roblox_home)) { p.openUrl(RobloxLinks.HOME) }
        menu.item(getString(R.string.pane_address)) { askAddress(p) }
        menu.item(getString(R.string.pane_start)) { p.goStart() }
        menu.item(getString(R.string.pane_browser_mode, browserModeNames()[p.browserMode])) { chooseBrowserMode(p) }
        menu.item(getString(R.string.pane_logout)) { confirmLogout(p) }
        menu.item(getString(R.string.pane_all_menu)) { showGlobalMenu() }
        menu.show()
    }

    private fun showGlobalMenu() {
        val menu = ActionMenu(getString(R.string.cloud_title))
        menu.item(getString(R.string.cloud_menu_game_all)) { showGameDialog(null) }
        menu.item(getString(R.string.cloud_menu_count, panes.size)) { chooseCount() }
        menu.item(getString(R.string.cloud_menu_arrange, arrangementNames()[arrangement().ordinal])) { chooseArrangement() }
        menu.item(getString(R.string.cloud_menu_mute_all)) { setSoundPane(-1) }
        menu.item(getString(R.string.cloud_menu_reload_all)) { panes.forEach { it.reload() } }
        menu.item(getString(R.string.cloud_menu_home_all)) { openEverywhere(RobloxLinks.HOME, stagger = 300) }
        menu.item(getString(R.string.cloud_menu_check)) { runCompatCheck() }
        menu.item(getString(R.string.cloud_menu_help)) { showIntro() }
        menu.item(getString(R.string.cloud_menu_exit)) { finish() }
        menu.show()
    }

    private fun arrangementNames() = arrayOf(
        getString(R.string.arrange_auto),
        getString(R.string.arrange_cols),
        getString(R.string.arrange_rows),
    )

    private fun chooseCount() {
        val labels = COUNTS.map { getString(R.string.cloud_count_n, it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.cloud_count_title)
            .setSingleChoiceItems(labels, COUNTS.indexOf(panes.size)) { d, which ->
                d.dismiss()
                setPaneCount(COUNTS[which])
            }
            .show()
    }

    private fun chooseArrangement() {
        AlertDialog.Builder(this)
            .setTitle(R.string.arrangement)
            .setSingleChoiceItems(arrangementNames(), arrangement().ordinal) { d, which ->
                d.dismiss()
                prefs.edit().putInt("arrange", which).apply()
                layoutPanes()
            }
            .show()
    }

    private fun browserModeNames() = arrayOf(
        getString(R.string.browser_mode_webview),
        getString(R.string.browser_mode_chrome),
        getString(R.string.browser_mode_desktop),
    )

    private fun chooseBrowserMode(p: Pane) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.pane_title, p.index + 1))
            .setSingleChoiceItems(browserModeNames(), p.browserMode) { d, which ->
                d.dismiss()
                p.setBrowserMode(which)
            }
            .show()
    }

    private fun askAddress(p: Pane) {
        val builder = AlertDialog.Builder(this)
        val input = EditText(builder.context).apply {
            setText(p.currentUrl())
            hint = getString(R.string.address_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSelectAllOnFocus(true)
        }
        val box = FrameLayout(builder.context).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
        }
        builder
            .setTitle(getString(R.string.pane_title, p.index + 1))
            .setView(box)
            .setPositiveButton(R.string.open) { _, _ -> p.open(input.text.toString()) }
            .setNeutralButton(R.string.start_page_short) { _, _ -> p.goStart() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmLogout(p: Pane) {
        val msg = if (p.separateProfile) getString(R.string.logout_confirm, p.index + 1)
        else getString(R.string.logout_confirm_shared)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.pane_title, p.index + 1))
            .setMessage(msg)
            .setPositiveButton(R.string.logout_go) { _, _ ->
                p.clearLogin()
                toast(getString(R.string.logout_done))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showIntro() {
        AlertDialog.Builder(this)
            .setTitle(R.string.cloud_title)
            .setMessage(R.string.cloud_intro)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ------------------------------------------------------------------ compatibility check

    private fun runCompatCheck() {
        if (compatCheck != null) return
        toast(getString(R.string.compat_running))
        val mode = panes.firstOrNull()?.browserMode ?: UserAgents.MODE_CHROME
        compatCheck = CompatCheck(this, stage, mode) { result ->
            compatCheck = null
            if (!isFinishing) showCompatResult(result)
        }.also { it.start() }
    }

    private fun showCompatResult(result: CompatResult?) {
        val text = if (result == null) getString(R.string.compat_failed) else compatText(result)
        AlertDialog.Builder(this)
            .setTitle(R.string.compat_title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.compat_copy) { _, _ ->
                val clip = getSystemService(ClipboardManager::class.java)
                clip?.setPrimaryClip(ClipData.newPlainText(getString(R.string.compat_title), text))
                toast(getString(R.string.compat_copied))
            }
            .show()
    }

    private fun compatText(r: CompatResult): String {
        fun mark(ok: Boolean) = if (ok) "✅" else "❌"
        val missing = r.missing()
        return buildString {
            append(if (missing.isEmpty()) getString(R.string.compat_ok) else getString(R.string.compat_missing, missing.joinToString(", ")))
            append("\n\n")
            append("• ").append(getString(R.string.compat_wasm)).append(": ").append(mark(r.wasm)).append('\n')
            append("• ").append(getString(R.string.compat_jspi)).append(": ").append(mark(r.jspi)).append('\n')
            append("• ").append(getString(R.string.compat_webgl2)).append(": ").append(mark(r.webgl2 != null))
            r.webgl2?.takeIf { it != "yes" }?.let { append(" (").append(it).append(')') }
            append('\n')
            append("• ").append(getString(R.string.compat_webtransport)).append(": ").append(mark(r.webTransport)).append('\n')
            append("• ").append(getString(R.string.compat_webgpu)).append(": ").append(mark(r.webgpu != null)).append('\n')
            append("• ").append(getString(R.string.compat_threads)).append(": ").append(mark(r.sharedMemory)).append('\n')
            if (r.memoryGb != null && r.cores != null) {
                append("• ").append(getString(R.string.compat_device, formatGb(r.memoryGb), r.cores)).append('\n')
            }
            r.webViewVersion?.let { append("• ").append(getString(R.string.compat_engine, it)).append('\n') }
            r.brands?.let { append("• ").append(getString(R.string.compat_brands, it)).append('\n') }
            if (r.looksLikeWebView) append('\n').append(getString(R.string.compat_webview_note))
            append("\n\n").append(getString(R.string.compat_local))
        }
    }

    private fun formatGb(gb: Double) = if (gb % 1.0 == 0.0) gb.toInt().toString() else gb.toString()

    // ------------------------------------------------------------------ system

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        panes.firstOrNull { it.hasCustomView }?.let { it.exitCustomView(); return }
        if (maximized >= 0) {
            toggleMaximized(maximized)
            return
        }
        showGlobalMenu()
    }

    override fun onResume() {
        super.onResume()
        panes.forEach { it.resume() }
        hideSystemBars()
    }

    override fun onPause() {
        super.onPause()
        panes.forEach { it.pause() }
    }

    override fun onDestroy() {
        cancelPendingLoads()
        compatCheck?.cancel()
        compatCheck = null
        panes.forEach { it.destroy() }
        panes.clear()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars() // dialogs bring the bars back
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun smallText(ctx: Context, s: String) = TextView(ctx).apply {
        text = s
        textSize = 13f
        alpha = 0.75f
        setPadding(0, dp(6), 0, 0)
    }

    private fun themeDrawable(ctx: Context, attr: Int) = TypedValue().let { tv ->
        if (ctx.theme.resolveAttribute(attr, tv, true) && tv.resourceId != 0) ctx.getDrawable(tv.resourceId) else null
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
