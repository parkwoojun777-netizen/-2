package com.multigame.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import com.multigame.launcher.profile.CloneProfile
import com.multigame.launcher.shizuku.NativeSplitActivity
import com.multigame.launcher.profile.ProfileSetup
import java.util.concurrent.Executors

class MainActivity : Activity() {

    companion object {
        const val MAX_WINDOWS = 6
        private const val PREFS = "multigame"
        private const val KEY_LAST = "last_selection"
        private const val KEY_MODE = "mode"
        private const val KEY_ARRANGE = "arrangement"
        private const val KEY_DELAY = "delay_ms"
        private const val KEY_GAMES_ONLY = "games_only"
        private const val REQUEST_NATIVE = 4310
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var allApps: List<AppEntry> = emptyList()
    private var shown: List<AppEntry> = emptyList()

    /** Selected keys in the order they were tapped; that order decides window position. */
    private val selected = LinkedHashSet<String>()

    private lateinit var listView: ListView
    private lateinit var progress: ProgressBar
    private lateinit var search: EditText
    private lateinit var gamesOnly: CheckBox
    private lateinit var summary: TextView
    private lateinit var modeGroup: RadioGroup
    private lateinit var arrangeGroup: RadioGroup
    private lateinit var preview: LayoutPreviewView
    private lateinit var delaySeek: SeekBar
    private lateinit var delayLabel: TextView
    private lateinit var launchButton: Button

    private val adapter = AppAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Started inside the clone profile (to finish an interrupted setup): do that and leave.
        if (ProfileSetup.isProfileOwner(this)) {
            ProfileSetup.finishSetup(this, arrayOf(ProfileSetup.ROBLOX_PACKAGE))
            Toast.makeText(this, R.string.profile_setup_done, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        setContentView(R.layout.activity_main)

        listView = findViewById(R.id.app_list)
        progress = findViewById(R.id.progress)
        search = findViewById(R.id.search)
        gamesOnly = findViewById(R.id.games_only)
        summary = findViewById(R.id.summary)
        modeGroup = findViewById(R.id.mode_group)
        arrangeGroup = findViewById(R.id.arrange_group)
        preview = findViewById(R.id.preview)
        delaySeek = findViewById(R.id.delay_seek)
        delayLabel = findViewById(R.id.delay_label)
        launchButton = findViewById(R.id.launch_button)

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        listView.adapter = adapter
        listView.onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
            toggle(shown[pos])
        }

        modeGroup.check(if (prefs.getInt(KEY_MODE, 0) == 1) R.id.mode_split else R.id.mode_freeform)
        arrangeGroup.check(ARRANGE_IDS.getOrElse(prefs.getInt(KEY_ARRANGE, 0)) { R.id.arrange_auto })
        modeGroup.setOnCheckedChangeListener { _, _ -> refreshPreview() }
        arrangeGroup.setOnCheckedChangeListener { _, _ -> refreshPreview() }

        delaySeek.max = 10 // 0.5s steps: 0s .. 5s
        delaySeek.progress = prefs.getInt(KEY_DELAY, 1500) / 500
        updateDelayLabel()
        delaySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) = updateDelayLabel()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        gamesOnly.isChecked = prefs.getBoolean(KEY_GAMES_ONLY, false)
        gamesOnly.setOnCheckedChangeListener { _, _ -> applyFilter() }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })

        launchButton.setOnClickListener { launchSelected() }
        findViewById<Button>(R.id.clear_button).setOnClickListener {
            selected.clear(); refreshSelection()
        }
        findViewById<Button>(R.id.restore_button).setOnClickListener {
            val last = prefs.getString(KEY_LAST, null)
            if (last.isNullOrEmpty()) {
                toast(getString(R.string.no_saved))
            } else {
                selected.clear()
                val known = allApps.map { it.key }.toSet()
                last.split("\n").filter { it in known }.forEach { selected.add(it) }
                refreshSelection()
            }
        }
        findViewById<Button>(R.id.help_button).setOnClickListener { showHelp() }
        findViewById<Button>(R.id.clone_button).setOnClickListener { onCloneClicked(null) }
        findViewById<View>(R.id.native_button).setOnClickListener {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, NativeSplitActivity::class.java), REQUEST_NATIVE)
        }
        findViewById<View>(R.id.cloud_button).setOnClickListener {
            startActivity(Intent(this, com.multigame.launcher.cloud.CloudSplitActivity::class.java))
        }
        listView.onItemLongClickListener = AdapterView.OnItemLongClickListener { _, _, pos, _ ->
            onCloneClicked(shown[pos]); true
        }
    }

    override fun onResume() {
        super.onResume()
        // Picks up games cloned into the profile while we were away.
        loadApps()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_NATIVE && resultCode == NativeSplitActivity.RESULT_MAKE_CLONE_SPACE) {
            onCloneClicked(null)
            return
        }
        if (requestCode == CloneProfile.REQUEST_PROVISION) {
            // Some Samsung builds report "cancelled" even though the profile was made.
            if (resultCode == RESULT_OK || CloneProfile.ours(this) != null) {
                toast(getString(R.string.profile_ready))
                mainHandler.postDelayed({
                    if (!CloneProfile.cloneInto(this, pendingCloneTargets)) toast(getString(R.string.setup_resuming))
                }, 1500)
            } else {
                showCloneProblem(getString(R.string.profile_cancelled), arrayOf(ProfileSetup.ROBLOX_PACKAGE), allowTry = false)
            }
            mainHandler.postDelayed({ loadApps() }, 2000)
        }
    }

    // ---------------------------------------------------------------- cloning

    /** Games to clone: the long-pressed one, else the selected main-profile games, else Roblox. */
    private fun cloneTargets(pressed: AppEntry?): Array<String> {
        if (pressed != null) return arrayOf(pressed.component.packageName)
        val byKey = allApps.associateBy { it.key }
        val picked = selected.mapNotNull { byKey[it] }.filter { it.isMainProfile }.map { it.component.packageName }.distinct()
        if (picked.isNotEmpty()) return picked.toTypedArray()
        return if (allApps.any { it.component.packageName == ProfileSetup.ROBLOX_PACKAGE }) arrayOf(ProfileSetup.ROBLOX_PACKAGE) else emptyArray()
    }

    private fun onCloneClicked(pressed: AppEntry?) {
        if (pressed != null && !pressed.isMainProfile) {
            toast(getString(R.string.already_clone)); return
        }
        val targets = cloneTargets(pressed)
        if (targets.isEmpty()) {
            toast(getString(R.string.pick_game_to_clone)); return
        }
        val names = targets.joinToString { pkg -> allApps.firstOrNull { it.component.packageName == pkg }?.label ?: pkg }

        val ours = CloneProfile.ours(this)
        val existing = targets.mapNotNull { CloneProfile.profileWith(this, it) }.firstOrNull()

        when {
            ours != null -> AlertDialog.Builder(this)
                .setTitle(R.string.clone_title)
                .setMessage(getString(R.string.clone_confirm, names))
                .setPositiveButton(R.string.clone_go) { _, _ ->
                    try {
                        if (!CloneProfile.cloneInto(this, targets)) toast(getString(R.string.setup_resuming))
                    } catch (t: Throwable) {
                        showCloneProblem(getString(R.string.clone_request_failed, t.javaClass.simpleName), targets)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()

            // A copy already lives in another profile (Secure Folder, Shelter...): just use it.
            existing != null && targets.size == 1 -> AlertDialog.Builder(this)
                .setTitle(R.string.clone_title)
                .setMessage(getString(R.string.copy_already_exists, names))
                .setPositiveButton(android.R.string.ok) { _, _ -> gamesOnly.isChecked = false; search.setText(""); loadApps() }
                .show()

            Build.VERSION.SDK_INT < Build.VERSION_CODES.P ->
                showCloneProblem(getString(R.string.need_android_9), targets, allowTry = false)

            CloneProfile.provisioningAllowed(this) -> AlertDialog.Builder(this)
                .setTitle(R.string.clone_title)
                .setMessage(getString(R.string.create_profile_confirm, names))
                .setPositiveButton(R.string.create_profile_go) { _, _ -> tryCreateProfile(targets) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()

            CloneProfile.otherProfiles(this).isNotEmpty() ->
                showCloneProblem(getString(R.string.other_profile_exists), targets)

            else -> showCloneProblem(getString(R.string.cannot_create_profile), targets)
        }
    }

    /** What to clone once the profile exists (provisioning returns asynchronously). */
    private var pendingCloneTargets = arrayOf(ProfileSetup.ROBLOX_PACKAGE)

    private fun tryCreateProfile(targets: Array<String>) {
        pendingCloneTargets = targets
        try {
            CloneProfile.create(this, targets)
        } catch (t: Throwable) {
            showCloneProblem(getString(R.string.provision_start_failed, t.javaClass.simpleName), targets, allowTry = false)
        }
    }

    /** Explains why cloning can't go ahead, with device facts and a way to try anyway. */
    private fun showCloneProblem(reason: String, targets: Array<String>, allowTry: Boolean = true) {
        val diag = CloneProfile.diagnostics(this)
        val b = AlertDialog.Builder(this)
            .setTitle(R.string.clone_title)
            .setMessage("$reason\n\n— ${getString(R.string.diag_header)} —\n$diag")
            .setNegativeButton(R.string.copy_diag) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("MultiRun", "$reason\n\n$diag"))
                toast(getString(R.string.diag_copied))
            }
            .setNeutralButton(android.R.string.cancel, null)
        if (allowTry) b.setPositiveButton(R.string.try_anyway) { _, _ -> tryCreateProfile(targets) }
        b.show()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdownNow()
    }

    private val ARRANGE_IDS = listOf(R.id.arrange_auto, R.id.arrange_cols, R.id.arrange_rows)

    private fun modeIndex() = if (modeGroup.checkedRadioButtonId == R.id.mode_split) 1 else 0

    private fun arrangeIndex() = ARRANGE_IDS.indexOf(arrangeGroup.checkedRadioButtonId).coerceAtLeast(0)

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshPreview() // screen rotated: preview follows the new aspect ratio
    }

    private fun updateDelayLabel() {
        delayLabel.text = getString(R.string.delay_label, delaySeek.progress * 0.5)
    }

    // ---------------------------------------------------------------- app list

    private fun loadApps() {
        progress.visibility = View.VISIBLE
        io.execute {
            val apps = queryApps()
            mainHandler.post {
                allApps = apps
                progress.visibility = View.GONE
                applyFilter()
            }
        }
    }

    private fun queryApps(): List<AppEntry> {
        val launcherApps = getSystemService(LauncherApps::class.java)
        val userManager = getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val result = ArrayList<AppEntry>()
        // All profiles visible to us: the main user plus a work profile, if any.
        for (user in launcherApps.profiles) {
            val serial = userManager.getSerialNumberForUser(user)
            for (info in launcherApps.getActivityList(null, user)) {
                if (info.componentName.packageName == packageName) continue
                val appInfo = info.applicationInfo
                @Suppress("DEPRECATION")
                val isGame = appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                    (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                result += AppEntry(
                    label = info.label.toString(),
                    component = info.componentName,
                    user = user,
                    userSerial = serial,
                    isMainProfile = user == me,
                    isGame = isGame,
                    icon = try { info.getBadgedIcon(0) } catch (_: Throwable) { null },
                )
            }
        }
        // Games first, then alphabetical.
        return result.sortedWith(compareBy<AppEntry>({ !it.isGame }, { it.label.lowercase() }, { it.userSerial }))
    }

    private fun applyFilter() {
        val q = search.text.toString().trim().lowercase()
        val onlyGames = gamesOnly.isChecked
        shown = allApps.filter { e ->
            (!onlyGames || e.isGame || e.key in selected) &&
                (q.isEmpty() || e.label.lowercase().contains(q) || e.component.packageName.contains(q))
        }
        adapter.notifyDataSetChanged()
        refreshSelection()
    }

    private fun toggle(entry: AppEntry) {
        if (!selected.remove(entry.key)) {
            if (selected.size >= MAX_WINDOWS) {
                toast(getString(R.string.max_reached, MAX_WINDOWS))
                return
            }
            selected.add(entry.key)
        }
        refreshSelection()
    }

    private fun refreshSelection() {
        val byKey = allApps.associateBy { it.key }
        val picked = selected.mapNotNull { byKey[it] }
        if (picked.isEmpty()) {
            summary.text = getString(R.string.nothing_selected)
        } else {
            val sb = SpannableStringBuilder()
            picked.forEachIndexed { i, e ->
                if (i > 0) sb.append('\n')
                val start = sb.length
                sb.append("● ${i + 1}  ")
                sb.setSpan(ForegroundColorSpan(slotColor(i)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append(displayName(e))
            }
            summary.text = sb
        }
        launchButton.isEnabled = picked.isNotEmpty()
        launchButton.text = getString(R.string.launch_n, picked.size)
        adapter.notifyDataSetChanged()
        refreshPreview()
    }

    private fun slotColor(i: Int) = LayoutPreviewView.SLOT_COLORS[i % LayoutPreviewView.SLOT_COLORS.size]

    private fun refreshPreview() {
        if (!::preview.isInitialized) return
        val byKey = allApps.associateBy { it.key }
        val slots = selected.mapNotNull { byKey[it] }.map { LayoutPreviewView.Slot(
                it.label,
                // Own copy: the list's ImageView sets bounds on the shared drawable.
                it.icon?.constantState?.newDrawable(resources)?.mutate() ?: it.icon,
                !it.isMainProfile,
            ) }
        val (w, h) = screenSize()
        // Split screen is decided by the system; show it as plain side-by-side.
        val arrangement = if (modeIndex() == 1) {
            if (w >= h) Arrangement.COLUMNS else Arrangement.ROWS
        } else {
            Arrangement.entries[arrangeIndex()]
        }
        preview.update(slots, w, h, arrangement, getString(R.string.preview_empty))
        arrangeGroup.alpha = if (modeIndex() == 1) 0.4f else 1f
        for (i in 0 until arrangeGroup.childCount) arrangeGroup.getChildAt(i).isEnabled = modeIndex() == 0
    }

    private fun displayName(e: AppEntry) =
        if (e.isMainProfile) e.label else "${e.label} (${getString(R.string.other_profile)})"

    // ---------------------------------------------------------------- launching

    private fun launchSelected() {
        val byKey = allApps.associateBy { it.key }
        val entries = selected.mapNotNull { byKey[it] }
        if (entries.isEmpty()) return

        val mode = if (modeIndex() == 1) LaunchMode.SPLIT else LaunchMode.FREEFORM
        val arrangement = Arrangement.entries[arrangeIndex()]
        val delayMs = delaySeek.progress * 500L

        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST, selected.joinToString("\n"))
            .putInt(KEY_MODE, modeIndex())
            .putInt(KEY_ARRANGE, arrangeIndex())
            .putInt(KEY_DELAY, delayMs.toInt())
            .putBoolean(KEY_GAMES_ONLY, gamesOnly.isChecked)
            .apply()

        if (mode == LaunchMode.SPLIT && entries.size > 2) {
            toast(getString(R.string.split_limit))
        }

        // A paused work profile can't start apps: switch it back on first.
        entries.filter { !it.isMainProfile }.map { it.user }.distinct().forEach { CloneProfile.wake(this, it) }

        val (w, h) = screenSize()
        val tiles = LayoutCalculator.tiles(entries.size, w, h, arrangement, gap = dp(6), topInset = statusBarHeight())
            .map { Rect(it.left, it.top, it.right, it.bottom) }

        if (mode == LaunchMode.SPLIT && entries.size >= 2) {
            launchSplit(entries, delayMs)
            return
        }

        // Launch one after another; games need a moment to create their window.
        entries.forEachIndexed { i, entry ->
            mainHandler.postDelayed({
                try {
                    WindowLauncher.launch(this, entry, tiles[i], mode, i)
                } catch (t: Throwable) {
                    toast(getString(R.string.launch_failed, displayName(entry), t.message ?: t.javaClass.simpleName))
                }
            }, i * delayMs)
        }
    }

    /**
     * Split screen: game A opens next to MultiRun (LAUNCH_ADJACENT works only while
     * the launching app is on screen), then game B opens on MultiRun's side,
     * replacing it, so the result is [B | A].
     */
    private fun launchSplit(entries: List<AppEntry>, delayMs: Long) {
        var (adjacent, second) = entries[0] to entries[1]
        // Only a main-profile app can take the adjacent flag.
        if (!adjacent.isMainProfile && second.isMainProfile) {
            adjacent = entries[1]; second = entries[0]
        }
        try {
            WindowLauncher.launchAdjacent(this, adjacent)
        } catch (t: Throwable) {
            toast(getString(R.string.launch_failed, displayName(adjacent), t.message ?: t.javaClass.simpleName))
            return
        }
        mainHandler.postDelayed({
            try {
                WindowLauncher.launchHere(this, second)
            } catch (t: Throwable) {
                toast(getString(R.string.launch_failed, displayName(second), t.message ?: t.javaClass.simpleName))
            }
        }, delayMs.coerceAtLeast(1500))
    }

    private fun screenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            @Suppress("DEPRECATION")
            val dm = android.util.DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle(R.string.help_title)
            .setMessage(R.string.help_body)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.open_dev_options) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (_: Throwable) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNegativeButton(R.string.app_info) { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            .show()
    }

    // ---------------------------------------------------------------- adapter

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            val e = shown[position]
            view.findViewById<ImageView>(R.id.icon).setImageDrawable(e.icon)
            view.findViewById<TextView>(R.id.label).text = e.label
            view.findViewById<View>(R.id.tag_game).visibility = if (e.isGame) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.tag_clone).visibility = if (e.isMainProfile) View.GONE else View.VISIBLE
            view.findViewById<TextView>(R.id.sub).text = e.component.packageName
            val order = selected.indexOf(e.key)
            val badge = view.findViewById<TextView>(R.id.order)
            if (order >= 0) {
                badge.visibility = View.VISIBLE
                badge.text = (order + 1).toString()
                badge.backgroundTintList = ColorStateList.valueOf(slotColor(order))
                view.setBackgroundResource(R.drawable.selected_bg)
            } else {
                badge.visibility = View.INVISIBLE
                view.setBackgroundResource(R.drawable.item_bg)
            }
            return view
        }
    }
}
