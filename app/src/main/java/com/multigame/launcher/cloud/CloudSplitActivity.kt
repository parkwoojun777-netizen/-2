package com.multigame.launcher.cloud

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import com.multigame.launcher.Arrangement
import com.multigame.launcher.LayoutCalculator
import com.multigame.launcher.R

/**
 * MultiRun's own split screen. The screen is divided into 2-4 cells by this
 * app (no system split screen, pop-up view or work profile involved), and each
 * cell runs a cloud game service in its own WebView profile, so each cell can
 * be signed in to a different Roblox account.
 */
class CloudSplitActivity : Activity() {

    companion object {
        const val PREFS = "cloud_split"
        const val MAX_PANES = 4
        private val COUNTS = intArrayOf(2, 3, 4)
    }

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private lateinit var stage: FrameLayout
    private val panes = ArrayList<Pane>()
    private var maximized = -1
    private var lastRestartNotice = 0L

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
        if (!prefs.getBoolean("intro_shown", false)) {
            prefs.edit().putBoolean("intro_shown", true).apply()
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

    fun onPaneRestarted() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRestartNotice > 5000) {
            lastRestartNotice = now
            toast(getString(R.string.cloud_renderer_restart))
        }
    }

    // ------------------------------------------------------------------ menus

    fun showPaneMenu(p: Pane) {
        val i = p.index
        val items = arrayOf(
            getString(R.string.pane_reload),
            getString(R.string.pane_back),
            getString(if (p.soundOn) R.string.pane_sound_off else R.string.pane_sound_on),
            getString(if (maximized == i) R.string.pane_restore else R.string.pane_maximize),
            getString(R.string.pane_address),
            getString(R.string.pane_start),
            getString(R.string.pane_browser_mode, browserModeNames()[p.browserMode]),
            getString(R.string.pane_logout),
            getString(R.string.pane_all_menu),
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.pane_title, i + 1))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> p.reload()
                    1 -> p.goBack()
                    2 -> setSoundPane(if (p.soundOn) -1 else i)
                    3 -> {
                        maximized = if (maximized == i) -1 else i
                        layoutPanes()
                    }
                    4 -> askAddress(p)
                    5 -> p.goStart()
                    6 -> chooseBrowserMode(p)
                    7 -> confirmLogout(p)
                    8 -> showGlobalMenu()
                }
            }
            .show()
    }

    private fun showGlobalMenu() {
        val arrangeNames = arrangementNames()
        val items = arrayOf(
            getString(R.string.cloud_menu_count, panes.size),
            getString(R.string.cloud_menu_arrange, arrangeNames[arrangement().ordinal]),
            getString(R.string.cloud_menu_mute_all),
            getString(R.string.cloud_menu_reload_all),
            getString(R.string.cloud_menu_help),
            getString(R.string.cloud_menu_exit),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.cloud_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseCount()
                    1 -> chooseArrangement()
                    2 -> setSoundPane(-1)
                    3 -> panes.forEach { it.reload() }
                    4 -> showIntro()
                    5 -> finish()
                }
            }
            .show()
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

    private var lastAppLinkNotice = 0L

    /** A page tried to open an app (e.g. the Roblox app via roblox: or intent:). */
    fun onAppLinkBlocked() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAppLinkNotice > 4000) {
            lastAppLinkNotice = now
            toast(getString(R.string.app_link_blocked))
        }
    }

    private fun askAddress(p: Pane) {
        val input = EditText(this).apply {
            setText(p.currentUrl())
            hint = getString(R.string.address_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSelectAllOnFocus(true)
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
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

    // ------------------------------------------------------------------ system

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        panes.firstOrNull { it.hasCustomView }?.let { it.exitCustomView(); return }
        if (maximized >= 0) {
            maximized = -1
            layoutPanes()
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
