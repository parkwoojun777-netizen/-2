package com.multigame.launcher.profile

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.multigame.launcher.R
import java.io.File
import java.util.concurrent.Executors

/**
 * Runs in the clone profile when the main app asks it to clone games.
 *
 * 1. Share the already-installed app into this profile (installExistingPackage).
 * 2. If the system refuses that, install the same, unmodified APK files
 *    (base + splits, paths sent by the main app) with PackageInstaller.
 *    Android may show its usual "install this app?" confirmation.
 */
class CloneActivity : Activity() {

    companion object {
        private const val ACTION_STATUS = "com.multirun.app.action.INSTALL_STATUS"
        private const val EXTRA_PKG = "pkg"
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val queue = ArrayDeque<String>()
    private val failed = ArrayList<String>()
    private var paths: Bundle? = null
    private var total = 0
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lets MultiRun's Shizuku helper reach this profile too.
        ProfileSetup.allowShell(this)
        if (intent.getBooleanExtra(ProfileSetup.EXTRA_FIX_ONLY, false)) {
            setResult(RESULT_OK)
            finish()
            return
        }
        setFinishOnTouchOutside(false)
        buildUi()
        if (savedInstanceState != null) return

        // Make sure setup (cross-profile filter etc.) is complete.
        val packages = intent.getStringArrayExtra(ProfileSetup.EXTRA_PACKAGES) ?: emptyArray()
        paths = intent.getBundleExtra(ProfileSetup.EXTRA_APK_PATHS)
        total = packages.size
        val notShared = ProfileSetup.clonePackages(this, packages)
        queue.addAll(notShared)
        next()
    }

    private fun buildUi() {
        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 16f; setPadding(pad / 2, 0, 0, 0) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(ProgressBar(this@CloneActivity))
            addView(status)
        })
        status.setText(R.string.cloning)
    }

    private fun next() {
        val pkg = queue.firstOrNull() ?: return finishAll()
        val files = paths?.getStringArray(pkg)
        if (files.isNullOrEmpty()) {
            fail(pkg, getString(R.string.clone_err_no_files))
            return
        }
        status.text = getString(R.string.cloning_install, pkg)
        io.execute {
            try {
                installFromFiles(pkg, files)
            } catch (t: Throwable) {
                main.post { fail(pkg, t.message ?: t.javaClass.simpleName) }
            }
        }
    }

    private fun installFromFiles(pkg: String, files: Array<String>) {
        val installer = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(pkg)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            files.forEachIndexed { i, path ->
                val f = File(path)
                f.inputStream().use { input ->
                    session.openWrite("${i}_${f.name}", 0, f.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
            }
            val callback = Intent(this, CloneActivity::class.java)
                .setAction(ACTION_STATUS)
                .putExtra(EXTRA_PKG, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or PendingIntent.FLAG_MUTABLE
            val pi = PendingIntent.getActivity(this, sessionId, callback, flags)
            session.commit(pi.intentSender)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action != ACTION_STATUS) return
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    status.setText(R.string.cloning_confirm)
                    startActivity(confirm)
                } else {
                    fail(pkg, "confirm")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                queue.removeFirstOrNull()
                next()
            }
            else -> fail(pkg, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $code")
        }
    }

    private fun fail(pkg: String, why: String) {
        failed += "$pkg ($why)"
        queue.removeFirstOrNull()
        next()
    }

    private fun finishAll() {
        val msg = if (failed.isEmpty()) getString(R.string.clone_done, total)
        else getString(R.string.clone_failed, failed.joinToString())
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        setResult(if (failed.isEmpty()) RESULT_OK else RESULT_CANCELED)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }
}
