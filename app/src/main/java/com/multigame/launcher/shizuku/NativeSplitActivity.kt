package com.multigame.launcher.shizuku

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.CrossProfileApps
import android.content.pm.LauncherApps
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.multigame.launcher.Arrangement
import com.multigame.launcher.Box
import com.multigame.launcher.LayoutCalculator
import com.multigame.launcher.R
import com.multigame.launcher.profile.CloneProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Real Roblox apps inside MultiRun's own window, without Galaxy split screen.
 *
 * With Shizuku's help (shell rights) MultiRun creates one virtual display per
 * cell, draws it into the cell, starts Roblox on it (one copy per user space:
 * main + clone profile) and forwards the cell's touches to it. Roblox itself is
 * the normal Play Store app and is not modified.
 */
class NativeSplitActivity : Activity() {

    companion object {
        /** Result for MainActivity: the user wants to create the clone space first. */
        const val RESULT_MAKE_CLONE_SPACE = RESULT_FIRST_USER + 1

        private const val PREFS = "native_split"
        private const val KEY_LAYOUT = "layout"
        private const val KEY_QUALITY = "quality"
        private const val KEY_SOUND = "sound"
        private const val KEY_MUTED = "muted_users"
        private const val KEY_SKIPPED = "skipped_users"
        private const val KEY_INTRO = "intro_shown_40"

        private const val MAX_CELLS = 4
        /** Cells start Roblox one after another so they don't all load at once. */
        private const val LAUNCH_GAP_MS = 2500L
        private val QUALITIES = intArrayOf(100, 75, 50)
        private const val FLAG_TRUSTED = 1 shl 10
        /** UserManager.DISALLOW_DEBUGGING_FEATURES: while set, Android refuses the shell that user. */
        private const val NO_DEBUGGING = "no_debugging_features"
    }

    private val main = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private lateinit var bridge: ShizukuBridge

    private var instances: List<RobloxInstance> = emptyList()
    private var scanning = false
    private var scannedWithHelper = false
    private var restoredSound = false
    private var askedPermission = false
    private val events = ArrayDeque<String>()

    // Setup screen (null while the cells are shown).
    private var shizukuText: TextView? = null
    private var shizukuButton: Button? = null
    private var instanceBox: LinearLayout? = null
    private var startButton: Button? = null

    // Cells.
    private var stage: FrameLayout? = null
    private val cells = ArrayList<GameCell>()
    private var chosen: List<RobloxInstance> = emptyList()
    private var helperLost = false
    @Volatile private var closing = false
    @Volatile private var lastLaunchAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        bridge = ShizukuBridge(this) { onShizukuChanged() }
        showSetup()
        hideSystemBars()
        bridge.start()
        scan()
        if (!prefs.getBoolean(KEY_INTRO, false)) {
            prefs.edit().putBoolean(KEY_INTRO, true).apply()
            showIntro()
        }
    }

    fun client(): PowerClient? = bridge.client

    // ------------------------------------------------------------------ Shizuku state

    private fun onShizukuChanged() {
        if (isFinishing || isDestroyed) return
        val state = bridge.state()
        if (state == ShizukuBridge.State.CONNECTING) bridge.connectIfReady()
        if (state == ShizukuBridge.State.NEEDS_PERMISSION && !askedPermission && stage == null) {
            askedPermission = true
            bridge.requestPermission()
        }
        if (state == ShizukuBridge.State.READY) {
            if (!restoredSound) {
                restoredSound = true
                io.execute { restoreSound() }
            }
            if (!scannedWithHelper && stage == null) scan()
        }
        if (stage != null) onHelperChangedDuringStage(state) else refreshSetup()
    }

    private fun onHelperChangedDuringStage(state: ShizukuBridge.State) {
        if (state != ShizukuBridge.State.READY) {
            if (cells.any { it.displayId >= 0 }) log("도우미 연결 끊김 ($state)")
            helperLost = true
            cells.forEach {
                it.displayId = -1
                it.showStatus(getString(R.string.native_helper_lost), error = true)
            }
        } else if (helperLost) {
            // A new helper has no displays: make them again and restart the games.
            helperLost = false
            log("도우미 다시 연결됨")
            cells.forEach { c -> c.surfaceIfReady()?.let { onCellSurface(c, it) } }
        }
    }

    // ------------------------------------------------------------------ setup screen

    private fun showSetup() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(32))
        }
        column.addView(text(getString(R.string.native_title), 24f, R.color.text, bold = true))
        column.addView(text(getString(R.string.native_subtitle), 14f, R.color.text_dim).apply {
            setPadding(0, dp(6), 0, dp(4))
        })

        // 1. Shizuku
        val c1 = card()
        column.addView(c1, cardParams())
        c1.addView(text(getString(R.string.native_step_shizuku), 16f, R.color.text, bold = true))
        val status = text("", 14f, R.color.text_dim).apply { setPadding(0, dp(6), 0, dp(10)) }
        c1.addView(status)
        val row1 = row()
        c1.addView(row1)
        val action = Button(this, null, 0, R.style.GhostButton)
        row1.addView(action, LinearLayout.LayoutParams(0, dp(44), 1f))
        row1.addView(ghostButton(getString(R.string.native_how_to)) { showGuide() }, sideParams())

        // 2. Roblox spaces
        val c2 = card()
        column.addView(c2, cardParams())
        val head = row()
        c2.addView(head)
        head.addView(text(getString(R.string.native_step_roblox), 16f, R.color.text, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(ghostButton(getString(R.string.native_refresh)) { scan() })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        c2.addView(box)

        // 3. Options
        val c3 = card()
        column.addView(c3, cardParams())
        c3.addView(text(getString(R.string.native_step_options), 16f, R.color.text, bold = true))
        c3.addView(segments(R.string.native_layout,
            listOf(R.string.native_layout_auto, R.string.native_layout_rows, R.string.native_layout_columns, R.string.native_layout_grid),
            prefs.getInt(KEY_LAYOUT, 0)) { prefs.edit().putInt(KEY_LAYOUT, it).apply() })
        c3.addView(segments(R.string.native_quality,
            listOf(R.string.native_quality_high, R.string.native_quality_mid, R.string.native_quality_low),
            QUALITIES.indexOf(prefs.getInt(KEY_QUALITY, 100)).coerceAtLeast(0)) {
            prefs.edit().putInt(KEY_QUALITY, QUALITIES[it]).apply()
        })
        c3.addView(segments(R.string.native_sound,
            listOf(R.string.native_sound_first, R.string.native_sound_all),
            prefs.getInt(KEY_SOUND, 0)) { prefs.edit().putInt(KEY_SOUND, it).apply() })
        c3.addView(text(getString(R.string.native_options_hint), 12f, R.color.text_dim).apply {
            setPadding(0, dp(10), 0, 0)
        })

        val start = Button(this).apply {
            background = getDrawable(R.drawable.launch_button_bg)
            setTextColor(Color.WHITE)
            textSize = 17f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            stateListAnimator = null
            setOnClickListener { startStage() }
        }
        column.addView(start, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)).apply {
            topMargin = dp(18)
        })

        val foot = row()
        column.addView(foot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10)
        })
        foot.addView(ghostButton(getString(R.string.native_diagnostics)) { copyDiagnostics() },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        foot.addView(ghostButton(getString(R.string.native_help)) { showHelp() },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(8) })

        val holder = FrameLayout(this)
        val width = minOf(dp(760), resources.displayMetrics.widthPixels)
        holder.addView(column, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(color(R.color.bg))
            addView(holder)
        }
        setContentView(scroll)

        shizukuText = status
        shizukuButton = action
        instanceBox = box
        startButton = start
        refreshSetup()
    }

    private fun refreshSetup() {
        if (stage != null) return
        renderShizuku()
        renderInstances()
    }

    private fun renderShizuku() {
        val status = shizukuText ?: return
        val action = shizukuButton ?: return
        val state = bridge.state()
        val (message, label) = when (state) {
            ShizukuBridge.State.NOT_INSTALLED -> R.string.native_shizuku_not_installed to R.string.native_install_shizuku
            ShizukuBridge.State.NOT_RUNNING -> R.string.native_shizuku_not_running to R.string.native_open_shizuku
            ShizukuBridge.State.TOO_OLD -> R.string.native_shizuku_too_old to R.string.native_update_shizuku
            ShizukuBridge.State.NEEDS_PERMISSION -> R.string.native_shizuku_needs_permission to R.string.native_allow
            ShizukuBridge.State.DENIED -> R.string.native_shizuku_denied to R.string.native_open_shizuku
            ShizukuBridge.State.CONNECTING -> R.string.native_shizuku_connecting to R.string.native_reconnect
            ShizukuBridge.State.READY -> R.string.native_shizuku_ready to R.string.native_reconnect
        }
        var line = getString(message)
        if (state == ShizukuBridge.State.CONNECTING) bridge.lastError?.let { line += "\n$it" }
        status.text = line
        status.setTextColor(color(if (state == ShizukuBridge.State.READY) R.color.accent_2 else R.color.text_dim))
        action.text = getString(label)
        val urgent = state != ShizukuBridge.State.READY && state != ShizukuBridge.State.CONNECTING
        action.background = getDrawable(if (urgent) R.drawable.launch_button_bg else R.drawable.ghost_button_bg)
        action.setTextColor(if (urgent) Color.WHITE else color(R.color.text))
        action.setOnClickListener {
            when (state) {
                ShizukuBridge.State.NOT_INSTALLED, ShizukuBridge.State.TOO_OLD -> openStore(ShizukuBridge.MANAGER_PACKAGE)
                ShizukuBridge.State.NOT_RUNNING, ShizukuBridge.State.DENIED -> openShizuku()
                ShizukuBridge.State.NEEDS_PERMISSION -> bridge.requestPermission()
                ShizukuBridge.State.CONNECTING, ShizukuBridge.State.READY -> {
                    bridge.reconnect()
                    refreshSetup()
                }
            }
        }
    }

    private fun renderInstances() {
        val box = instanceBox ?: return
        box.removeAllViews()
        val ready = bridge.state() == ShizukuBridge.State.READY
        val skipped = skippedUsers()
        for (inst in instances) {
            val line = row().apply { setPadding(0, dp(4), 0, dp(4)) }
            val check = CheckBox(this).apply {
                text = describe(inst)
                textSize = 14f
                setTextColor(color(if (inst.installed) R.color.text else R.color.text_dim))
                buttonTintList = ColorStateList.valueOf(color(R.color.accent))
                isEnabled = inst.installed
                isChecked = inst.installed && inst.userId !in skipped
                setOnCheckedChangeListener { _, on ->
                    setSkipped(inst.userId, !on)
                    updateStartButton()
                }
            }
            line.addView(check, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!inst.installed) {
                when (inst.kind) {
                    RobloxInstance.Kind.MAIN ->
                        line.addView(ghostButton(getString(R.string.native_get_roblox)) { openStore(RobloxInstances.PACKAGE) })
                    RobloxInstance.Kind.CLONE_SPACE, RobloxInstance.Kind.PROFILE ->
                        line.addView(ghostButton(getString(R.string.native_clone)) { cloneInto(inst) }.apply { isEnabled = ready })
                    RobloxInstance.Kind.HIDDEN_USER -> {}
                }
            }
            box.addView(line)
        }
        if (!scanning && instances.none { it.kind == RobloxInstance.Kind.CLONE_SPACE }) {
            box.addView(text(getString(R.string.native_no_clone_space), 13f, R.color.text_dim).apply {
                setPadding(0, dp(8), 0, dp(8))
            })
            box.addView(ghostButton(getString(R.string.native_make_clone_space)) {
                setResult(RESULT_MAKE_CLONE_SPACE)
                finish()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        }
        if (scanning) box.addView(text(getString(R.string.native_scanning), 13f, R.color.text_dim).apply {
            setPadding(0, dp(6), 0, 0)
        })
        updateStartButton()
    }

    private fun describe(inst: RobloxInstance): String = buildString {
        append(inst.label)
        append('\n')
        append(getString(if (inst.installed) R.string.native_installed else R.string.native_not_installed))
        if (inst.paused) append(getString(R.string.native_paused))
        if (inst.user == null) append(getString(R.string.native_shell_only))
    }

    private fun selected(): List<RobloxInstance> {
        val skipped = skippedUsers()
        return instances.filter { it.installed && it.userId !in skipped }.take(MAX_CELLS)
    }

    private fun updateStartButton() {
        val button = startButton ?: return
        val n = selected().size
        button.text = if (n > 0) getString(R.string.native_start, n) else getString(R.string.native_start_none)
        button.isEnabled = n > 0 && bridge.state() == ShizukuBridge.State.READY
    }

    private fun skippedUsers(): Set<Int> =
        prefs.getStringSet(KEY_SKIPPED, emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet()

    private fun setSkipped(userId: Int, skip: Boolean) {
        val set = prefs.getStringSet(KEY_SKIPPED, emptySet())!!.toMutableSet()
        if (skip) set += userId.toString() else set -= userId.toString()
        prefs.edit().putStringSet(KEY_SKIPPED, set).apply()
    }

    private fun scan() {
        if (scanning) return
        scanning = true
        val helper = bridge.client
        renderInstances()
        io.execute {
            val found = try {
                RobloxInstances.find(this, helper)
            } catch (t: Throwable) {
                log("로블록스 찾기 실패: ${t.javaClass.simpleName} ${t.message}")
                emptyList()
            }
            main.post {
                scanning = false
                if (helper != null) scannedWithHelper = true
                instances = found
                refreshSetup()
                if (!scannedWithHelper && bridge.client != null && stage == null) scan()
            }
        }
    }

    // ------------------------------------------------------------------ cloning

    private fun cloneInto(inst: RobloxInstance) {
        val helper = bridge.client ?: return
        toast(getString(R.string.native_cloning))
        io.execute {
            inst.user?.let { CloneProfile.wake(this, it) }
            val command = "pm install-existing --user ${inst.userId} ${RobloxInstances.PACKAGE}"
            var out = shell(helper, command, 60_000)
            log("복제 #${inst.userId}: ${ShellOutput.headline(out)}")
            if (!ShellOutput.installOk(out) && ShellOutput.shellBlocked(out) && unlockShell(inst, helper)) {
                out = shell(helper, command, 60_000)
                log("복제 다시 #${inst.userId}: ${ShellOutput.headline(out)}")
            }
            val ok = ShellOutput.installOk(out)
            val blocked = !ok && ShellOutput.shellBlocked(out)
            main.post {
                if (isDestroyed) return@post
                when {
                    ok -> toast(getString(R.string.native_clone_done))
                    // The shell still may not enter: MultiRun inside the clone space installs it instead.
                    blocked && inst.kind == RobloxInstance.Kind.CLONE_SPACE -> offerInstallInProfile()
                    else -> AlertDialog.Builder(this)
                        .setTitle(R.string.native_clone_failed_title)
                        .setMessage(getString(R.string.native_clone_failed, ShellOutput.headline(out)))
                        .setPositiveButton(R.string.native_ok, null)
                        .setNeutralButton(R.string.native_diagnostics) { _, _ -> copyDiagnostics() }
                        .show()
                }
                scannedWithHelper = false
                scan()
            }
        }
    }

    private fun shell(helper: PowerClient, command: String, timeoutMs: Long = 20_000): String =
        runCatching { helper.exec(command, timeoutMs).output }.getOrElse { it.message ?: "?" }

    /**
     * Runs on [io]. Android keeps the shell (Shizuku) out of a user that has
     * "no debugging features" set, and newer Android versions set it on new
     * work profiles.
     * Lifts it both ways there are: the system's own copy (the helper may clear
     * it) and the copy set for the profile's owner (only MultiRun inside the
     * profile may clear that). Returns true once the shell may enter.
     */
    private fun unlockShell(inst: RobloxInstance, helper: PowerClient): Boolean {
        var readFailed = false
        fun read(clearBase: Boolean = false): PowerClient.Restriction? = runCatching {
            helper.userRestriction(NO_DEBUGGING, inst.userId, clearBase)
        }.onFailure {
            if (!readFailed) log("셸 제한 확인 실패: ${it.message}")
            readFailed = true
        }.getOrNull()

        val first = read()
        if (first != null) {
            log("셸 제한 #${inst.userId}: ${first.describe()}")
            if (!first.blocked) return true
            if (first.base != 0) {
                val after = read(clearBase = true)
                log("시스템 쪽 제한 풀기: ${after?.describe() ?: "확인 불가"}")
                if (after != null && !after.blocked) return true
            }
        }
        if (inst.kind != RobloxInstance.Kind.CLONE_SPACE) return false
        // MultiRun owns the clone space: its copy there clears the owner's restriction.
        main.post {
            if (isDestroyed) return@post
            toast(getString(R.string.native_unlocking))
            log("복제 공간에 요청: ${CloneProfile.allowShell(this)}")
        }
        var last = first
        repeat(24) {
            Thread.sleep(500)
            val now = read()
            if (now != null) {
                if (!now.blocked) {
                    log("복제 공간이 셸을 허용했어요")
                    return true
                }
                last = now
            }
        }
        log("복제 공간에 요청한 뒤에도 막힘: ${last?.describe() ?: "확인 불가"}")
        // If the state can't be read at all, simply let the caller try once more.
        return first == null
    }

    private fun offerInstallInProfile() {
        AlertDialog.Builder(this)
            .setTitle(R.string.native_profile_install_title)
            .setMessage(R.string.native_profile_install_body)
            .setPositiveButton(R.string.native_profile_install) { _, _ -> installInProfile() }
            .setNegativeButton(R.string.native_cancel, null)
            .setNeutralButton(R.string.native_diagnostics) { _, _ -> copyDiagnostics() }
            .show()
    }

    /** MultiRun inside the clone space installs the same Roblox files; Android asks to confirm. */
    private fun installInProfile() {
        log("복제 공간 안에서 설치 요청")
        if (!CloneProfile.cloneInto(this, arrayOf(RobloxInstances.PACKAGE))) {
            log("복제 공간이 아직 준비 안 됨: 준비부터 시작")
            toast(getString(R.string.native_profile_preparing))
        }
    }

    // ------------------------------------------------------------------ cells

    private fun startStage() {
        val list = selected()
        if (list.isEmpty() || bridge.client == null) return
        chosen = list
        closing = false
        shizukuText = null
        shizukuButton = null
        instanceBox = null
        startButton = null
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val st = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        stage = st
        var built = false
        st.addOnLayoutChangeListener { v, l, t, r, b, oldL, oldT, oldR, oldB ->
            val w = r - l
            val h = b - t
            if (w <= 0 || h <= 0) return@addOnLayoutChangeListener
            if (!built) {
                built = true
                v.post { buildCells(st, w, h) }
            } else if (w != oldR - oldL || h != oldB - oldT) {
                v.post { placeCells(st.width, st.height) }
            }
        }
        setContentView(st)
        hideSystemBars()
        log("시작: " + list.joinToString { "#${it.userId}" })
    }

    private fun buildCells(st: FrameLayout, w: Int, h: Int) {
        if (stage !== st || closing) return
        val tiles = tilesFor(chosen.size, w, h)
        val quality = prefs.getInt(KEY_QUALITY, 100).coerceIn(25, 100) / 100f
        val dpi = (resources.displayMetrics.densityDpi * quality).roundToInt().coerceAtLeast(120)
        chosen.forEachIndexed { i, inst ->
            val t = tiles[i]
            val cell = GameCell(this, i, inst, even(t.width * quality), even(t.height * quality), dpi)
            cells += cell
            st.addView(cell.root, FrameLayout.LayoutParams(t.width, t.height).apply {
                leftMargin = t.left
                topMargin = t.top
                gravity = Gravity.TOP or Gravity.START
            })
        }
    }

    /** The views follow the window; the displays keep their size (a resize would restart Roblox). */
    private fun placeCells(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val tiles = tilesFor(cells.size, w, h)
        cells.forEachIndexed { i, cell ->
            val t = tiles[i]
            val lp = cell.root.layoutParams as FrameLayout.LayoutParams
            lp.width = t.width
            lp.height = t.height
            lp.leftMargin = t.left
            lp.topMargin = t.top
            cell.root.layoutParams = lp
        }
    }

    /** Roblox runs in landscape, so cells should be wide: 2 games stack, 3-4 make a grid. */
    private fun tilesFor(n: Int, w: Int, h: Int): List<Box> {
        val gap = dp(3)
        return when (prefs.getInt(KEY_LAYOUT, 0)) {
            1 -> LayoutCalculator.tiles(n, w, h, Arrangement.ROWS, gap)
            2 -> LayoutCalculator.tiles(n, w, h, Arrangement.COLUMNS, gap)
            3 -> LayoutCalculator.tiles(maxOf(n, 4), w, h, Arrangement.AUTO, gap).take(n)
            else -> when (n) {
                1 -> LayoutCalculator.tiles(1, w, h, Arrangement.AUTO, gap)
                2 -> LayoutCalculator.tiles(2, w, h, Arrangement.ROWS, gap)
                else -> LayoutCalculator.tiles(maxOf(n, 4), w, h, Arrangement.AUTO, gap).take(n)
            }
        }
    }

    private fun even(v: Float) = (v.roundToInt() / 2 * 2).coerceAtLeast(2)

    /** The cell's surface is ready: make its display (first time) or show it again. */
    fun onCellSurface(cell: GameCell, surface: Surface) {
        if (closing) return
        val helper = bridge.client
        if (helper == null) {
            cell.showStatus(getString(R.string.native_err_no_helper), error = true)
            return
        }
        if (cell.displayId >= 0) {
            runCatching { helper.setSurface(cell.displayId, surface) }
                .onFailure { log("칸 ${cell.index + 1}: 화면 다시 붙이기 실패 ${it.message}") }
            return
        }
        try {
            val d = helper.createDisplay("MultiRun ${cell.index + 1}", cell.displayWidth, cell.displayHeight, cell.densityDpi, surface)
            cell.displayId = d.id
            cell.displayFlags = d.flags
            cell.displayNotes = d.notes
            log("칸 ${cell.index + 1}: 가상 화면 #${d.id} ${cell.displayWidth}x${cell.displayHeight}@${cell.densityDpi} " +
                "0x${Integer.toHexString(d.flags)}" + if (d.notes.isNotEmpty()) " (${d.notes})" else "")
            queueLaunch(cell)
        } catch (e: PowerException) {
            log("칸 ${cell.index + 1}: 가상 화면 실패 ${e.message}")
            cell.showStatus(getString(R.string.native_err_display, ShellOutput.brief(e.message ?: "", 600)), error = true)
        }
    }

    /** The cell went off screen (home, recents): Roblox keeps running without a picture. */
    fun onCellSurfaceGone(cell: GameCell) {
        if (cell.displayId < 0) return
        runCatching { bridge.client?.setSurface(cell.displayId, null) }
    }

    private class Launch(val ok: Boolean, val how: String, val detail: String)

    private fun queueLaunch(cell: GameCell) {
        val displayId = cell.displayId
        if (displayId < 0) return
        cell.showStatus(getString(R.string.native_opening))
        io.execute {
            val wait = lastLaunchAt + LAUNCH_GAP_MS - SystemClock.uptimeMillis()
            if (wait > 0) Thread.sleep(wait)
            if (closing || cell.displayId != displayId) return@execute
            val result = launchOn(cell, displayId)
            lastLaunchAt = SystemClock.uptimeMillis()
            main.post {
                if (closing || cell.displayId != displayId) return@post
                cell.launchInfo = result.how
                if (result.ok) {
                    cell.showStatus(getString(R.string.native_opening), hideAfterMs = 8000)
                } else {
                    var msg = getString(R.string.native_err_launch, result.detail)
                    if (cell.displayFlags and FLAG_TRUSTED == 0) msg += "\n\n" + getString(R.string.native_warn_untrusted)
                    cell.showStatus(msg, error = true)
                }
            }
        }
    }

    /** Runs on [io]. The shell first; MultiRun itself if the shell may not enter that user. */
    private fun launchOn(cell: GameCell, displayId: Int): Launch {
        val inst = cell.instance
        val helper = bridge.client ?: return Launch(false, "-", getString(R.string.native_err_no_helper))
        inst.user?.let { user ->
            if (CloneProfile.isPaused(this, user)) {
                CloneProfile.wake(this, user)
                Thread.sleep(2000)
            }
        }
        applySound(cell, helper)
        val target = inst.component?.let { "-n '${it.flattenToString()}'" } ?: "-p ${RobloxInstances.PACKAGE}"
        fun command(windowingMode: Boolean) = buildString {
            append("am start --user ").append(inst.userId)
            append(" --display ").append(displayId)
            if (windowingMode) append(" --windowingMode 1")
            append(" -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 ")
            append(target)
        }
        var out = runCatching { helper.exec(command(true)).output }.getOrElse { it.message ?: "?" }
        if (ShellOutput.unknownOption(out)) {
            out = runCatching { helper.exec(command(false)).output }.getOrElse { it.message ?: "?" }
        }
        log("칸 ${cell.index + 1}: am start → ${ShellOutput.headline(out, 200)}")
        if (ShellOutput.startOk(out)) return Launch(true, "shell", "")

        val appError = launchFromApp(inst, displayId)
        if (appError == null) {
            log("칸 ${cell.index + 1}: 멀티런이 직접 실행")
            return Launch(true, "app", "")
        }
        log("칸 ${cell.index + 1}: 직접 실행 실패 $appError")
        return Launch(false, "-", ShellOutput.headline(out, 240) + "\n" + appError)
    }

    private fun launchFromApp(inst: RobloxInstance, displayId: Int): String? {
        val user = inst.user ?: return "no user handle"
        val component = inst.component ?: return "no launcher activity"
        return try {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
            getSystemService(LauncherApps::class.java).startMainActivity(component, user, null, options)
            null
        } catch (t: Throwable) {
            "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    // ------------------------------------------------------------------ sound

    /** Runs on [io]. By default only the first cell plays sound. */
    private fun applySound(cell: GameCell, helper: PowerClient) {
        val mute = prefs.getInt(KEY_SOUND, 0) == 0 && cell.index > 0
        if (mute || cell.muted) setMuted(cell, mute, helper)
    }

    /** Runs on [io]. Mutes one Roblox copy through Android's own "play audio" switch. */
    private fun setMuted(cell: GameCell, mute: Boolean, helper: PowerClient) {
        val userId = cell.instance.userId
        val mode = if (mute) "ignore" else "default"
        val out = runCatching {
            helper.exec("appops set --user $userId ${RobloxInstances.PACKAGE} PLAY_AUDIO $mode", 15_000)
        }.getOrNull()
        val ok = out != null && out.exitCode == 0 && !out.output.contains("Exception") && !out.output.contains("Error")
        log("소리 #$userId ${if (mute) "끔" else "켬"}: ${if (ok) "ok" else ShellOutput.headline(out?.output ?: "?", 160)}")
        if (!ok) return
        cell.muted = mute
        // Remembered so a crash can't leave Roblox muted for good.
        val set = prefs.getStringSet(KEY_MUTED, emptySet())!!.toMutableSet()
        if (mute) set += userId.toString() else set -= userId.toString()
        prefs.edit().putStringSet(KEY_MUTED, set).commit()
    }

    /** Runs on [io]. Turns sound back on for every Roblox copy MultiRun muted. */
    private fun restoreSound() {
        val helper = bridge.client ?: return
        val ids = prefs.getStringSet(KEY_MUTED, emptySet())!!.toList()
        if (ids.isEmpty()) return
        for (id in ids) {
            runCatching { helper.exec("appops set --user $id ${RobloxInstances.PACKAGE} PLAY_AUDIO default", 15_000) }
        }
        prefs.edit().remove(KEY_MUTED).commit()
        log("소리 되돌림: ${ids.joinToString()}")
    }

    private fun toggleMute(cell: GameCell) {
        val helper = bridge.client ?: return
        io.execute { setMuted(cell, !cell.muted, helper) }
    }

    private fun setSoundForAll(all: Boolean) {
        val helper = bridge.client ?: return
        val list = cells.toList()
        io.execute { list.forEach { setMuted(it, !all && it.index > 0, helper) } }
    }

    // ------------------------------------------------------------------ menus

    fun showCellMenu(cell: GameCell) {
        val items = arrayOf(
            getString(R.string.native_cell_back),
            getString(if (cell.muted) R.string.native_cell_unmute else R.string.native_cell_mute),
            getString(R.string.native_cell_relaunch),
            getString(R.string.native_cell_menu_all),
        )
        AlertDialog.Builder(this)
            .setTitle("${cell.index + 1} · ${cell.instance.label}")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> if (cell.displayId >= 0) bridge.client?.injectKey(cell.displayId, KeyEvent.KEYCODE_BACK)
                    1 -> toggleMute(cell)
                    2 -> if (cell.displayId >= 0) queueLaunch(cell) else cell.surfaceIfReady()?.let { onCellSurface(cell, it) }
                    3 -> showMenu()
                }
            }
            .show()
    }

    private fun showMenu() {
        val items = arrayOf(
            getString(R.string.native_menu_sound_all),
            getString(R.string.native_menu_sound_first),
            getString(R.string.native_diagnostics),
            getString(R.string.native_help),
            getString(R.string.native_menu_exit),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.native_menu_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> setSoundForAll(true)
                    1 -> setSoundForAll(false)
                    2 -> copyDiagnostics()
                    3 -> showHelp()
                    4 -> confirmExit()
                }
            }
            .show()
    }

    private fun confirmExit() {
        AlertDialog.Builder(this)
            .setTitle(R.string.native_exit_title)
            .setMessage(R.string.native_exit_body)
            .setPositiveButton(R.string.native_exit) { _, _ -> closeStage() }
            .setNegativeButton(R.string.native_cancel, null)
            .show()
    }

    private fun closeStage() {
        closing = true
        releaseAll { finish() }
    }

    /** Closes every display (the Roblox copies on them close too) and restores sound. */
    private fun releaseAll(then: (() -> Unit)?) {
        val ids = cells.map { it.displayId }.filter { it >= 0 }
        cells.forEach { it.displayId = -1 }
        val helper = bridge.client
        io.execute {
            ids.forEach { id -> runCatching { helper?.releaseDisplay(id) } }
            restoreSound()
            then?.let { main.post(it) }
        }
    }

    private fun showIntro() = AlertDialog.Builder(this)
        .setTitle(R.string.native_intro_title)
        .setMessage(R.string.native_intro_body)
        .setPositiveButton(R.string.native_ok, null)
        .show()

    private fun showGuide() = AlertDialog.Builder(this)
        .setTitle(R.string.native_guide_title)
        .setMessage(R.string.native_guide_body)
        .setPositiveButton(R.string.native_open_dev_settings) { _, _ -> openDeveloperSettings() }
        .setNeutralButton(R.string.native_open_shizuku) { _, _ ->
            if (bridge.installed()) openShizuku() else openStore(ShizukuBridge.MANAGER_PACKAGE)
        }
        .setNegativeButton(R.string.native_ok, null)
        .show()

    private fun showHelp() = AlertDialog.Builder(this)
        .setTitle(R.string.native_help)
        .setMessage(R.string.native_help_body)
        .setPositiveButton(R.string.native_ok, null)
        .show()

    // ------------------------------------------------------------------ diagnostics

    private fun copyDiagnostics() {
        toast(getString(R.string.native_collecting))
        val cellLines = cells.map {
            "${it.index + 1}: 사용자 ${it.instance.userId}, 화면 #${it.displayId} 0x${Integer.toHexString(it.displayFlags)} " +
                "${it.displayWidth}x${it.displayHeight}@${it.densityDpi}, 실행 ${it.launchInfo.ifEmpty { "-" }}, " +
                "소리 ${if (it.muted) "끔" else "켬"}" + if (it.displayNotes.isNotEmpty()) " [${it.displayNotes}]" else ""
        }
        val spaces = instances.toList()
        val shizuku = bridge.describe()
        val helper = bridge.client
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Throwable) { "?" }
        // Profiles MultiRun itself may open (its copy there must be the profile's owner).
        val targets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) runCatching {
            getSystemService(CrossProfileApps::class.java).targetUserProfiles
                .joinToString { "#" + RobloxInstances.userId(it) }.ifEmpty { "없음" }
        }.getOrElse { "? (${it.javaClass.simpleName})" } else "-"
        io.execute {
            val text = buildString {
                appendLine("[멀티런 진단 · 로블록스 동시 실행]")
                appendLine("앱 $version · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Shizuku: $shizuku")
                if (helper != null) appendLine("도우미: " + runCatching { helper.info() }.getOrElse { it.message })
                appendLine("로블록스 공간:")
                spaces.forEach {
                    appendLine(" • #${it.userId} ${it.kind} ${if (it.installed) "있음" else "없음"}" +
                        (if (it.paused) " 일시중지" else "") + " ${it.component?.flattenToShortString() ?: ""}")
                }
                appendLine("멀티런이 열 수 있는 프로필: $targets")
                if (helper != null) {
                    spaces.filter { it.userId != 0 }.forEach { space ->
                        val state = runCatching { helper.userRestriction(NO_DEBUGGING, space.userId).describe() }
                            .getOrElse { "확인 실패: ${it.message}" }
                        appendLine("셸 출입 제한 #${space.userId}: $state")
                    }
                    appendLine("관리 앱: " + ShellOutput.headline(shell(helper, "dpm list-owners", 10_000), 400).ifEmpty { "-" })
                }
                if (cellLines.isNotEmpty()) {
                    appendLine("칸:")
                    cellLines.forEach { appendLine(" • $it") }
                }
                if (helper != null) {
                    val activities = runCatching {
                        helper.exec("dumpsys activity activities | grep -E 'Display #|Task\\{.*roblox|ActivityRecord\\{.*roblox' | head -n 30", 15_000).output
                    }.getOrDefault("")
                    if (activities.isNotBlank()) {
                        appendLine("화면 상태:")
                        appendLine(ShellOutput.brief(activities, 2500))
                    }
                }
                appendLine("기록:")
                synchronized(events) { events.forEach { appendLine(it) } }
            }
            main.post {
                if (isDestroyed) return@post
                runCatching {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MultiRun", text))
                }
                val view = TextView(this).apply {
                    this.text = text
                    textSize = 12f
                    setTextIsSelectable(true)
                    setPadding(dp(20), dp(12), dp(20), dp(12))
                }
                AlertDialog.Builder(this)
                    .setTitle(R.string.native_copied)
                    .setView(ScrollView(this).apply { addView(view) })
                    .setPositiveButton(R.string.native_ok, null)
                    .show()
            }
        }
    }

    private fun log(message: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + message
        synchronized(events) {
            events.addLast(line)
            while (events.size > 40) events.removeFirst()
        }
    }

    // ------------------------------------------------------------------ outside apps

    private fun openStore(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: Exception) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
            }
        }
    }

    private fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(ShizukuBridge.MANAGER_PACKAGE)
        if (intent != null) runCatching { startActivity(intent) } else openStore(ShizukuBridge.MANAGER_PACKAGE)
    }

    private fun openDeveloperSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Exception) {
            runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stage != null) showMenu() else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (stage == null) {
            bridge.connectIfReady()
            refreshSetup()
            scan()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        closing = true
        bridge.stopListening()
        releaseAll(null)
        val b = bridge
        io.execute { main.post { b.disconnect(removeHelper = true) } }
        io.shutdown()
        super.onDestroy()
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

    // ------------------------------------------------------------------ small UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun color(res: Int) = getColor(res)

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun text(s: String, size: Float, colorRes: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color(colorRes))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.panel_bg)
        setPadding(dp(18), dp(16), dp(18), dp(16))
    }

    private fun cardParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(14) }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun sideParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, dp(44),
    ).apply { marginStart = dp(8) }

    private fun ghostButton(label: String, onClick: () -> Unit) = Button(this, null, 0, R.style.GhostButton).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun segments(labelRes: Int, options: List<Int>, selected: Int, onPick: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        box.addView(text(getString(labelRes), 12f, R.color.text_dim, bold = true))
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val ids = options.mapIndexed { i, res ->
            val button = RadioButton(this, null, 0, R.style.Segment).apply {
                id = View.generateViewId()
                text = getString(res)
            }
            group.addView(button, RadioGroup.LayoutParams(0, dp(40), 1f).apply {
                if (i < options.lastIndex) marginEnd = dp(6)
            })
            button.id
        }
        group.check(ids.getOrElse(selected) { ids.first() })
        group.setOnCheckedChangeListener { _, checkedId ->
            val i = ids.indexOf(checkedId)
            if (i >= 0) onPick(i)
        }
        box.addView(group)
        return box
    }
}
