package com.multigame.launcher.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku

/**
 * Shizuku is a free app that runs a small helper with the shell user's rights
 * once it's started through wireless debugging. This class checks where the
 * user is in that setup and connects [PowerService] when everything is ready.
 * All callbacks arrive on the main thread.
 */
class ShizukuBridge(private val context: Context, private val onChange: () -> Unit) {

    enum class State { NOT_INSTALLED, NOT_RUNNING, TOO_OLD, NEEDS_PERMISSION, DENIED, CONNECTING, READY }

    companion object {
        const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 7301
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile var client: PowerClient? = null
        private set
    var lastError: String? = null
        private set

    private var bound = false
    private var listening = false

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, PowerService::class.java.name))
            .daemon(false)
            .processNameSuffix("power")
            .debuggable(false)
            // A new app version restarts the helper with the new code.
            .version(appVersionCode())
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        connectIfReady()
        notifyChange()
    }

    private val binderDead = Shizuku.OnBinderDeadListener {
        client = null
        bound = false
        notifyChange()
    }

    private val permissionResult = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQUEST_CODE) {
            connectIfReady()
            notifyChange()
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            main.post {
                if (binder != null && binder.pingBinder()) {
                    client = PowerClient(binder)
                    lastError = null
                } else {
                    lastError = "helper did not answer"
                }
                notifyChange()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            main.post {
                client = null
                bound = false
                notifyChange()
            }
        }
    }

    private fun notifyChange() {
        if (listening) onChange()
    }

    fun start() {
        if (listening) return
        listening = true
        Shizuku.addBinderReceivedListenerSticky(binderReceived, main)
        Shizuku.addBinderDeadListener(binderDead, main)
        Shizuku.addRequestPermissionResultListener(permissionResult, main)
    }

    /** No more [onChange] calls. The helper stays connected until [disconnect]. */
    fun stopListening() {
        if (!listening) return
        listening = false
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
    }

    /** [removeHelper] stops the helper process too (its displays go with it). */
    fun disconnect(removeHelper: Boolean) {
        if (bound) {
            bound = false
            runCatching { Shizuku.unbindUserService(args, connection, removeHelper) }
        }
        client = null
    }

    fun state(): State {
        if (!binderAlive()) return if (installed()) State.NOT_RUNNING else State.NOT_INSTALLED
        val version = runCatching { Shizuku.getVersion() }.getOrDefault(0)
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true) || version < 11) return State.TOO_OLD
        if (!hasPermission()) {
            val denied = runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)
            return if (denied) State.DENIED else State.NEEDS_PERMISSION
        }
        if (client?.alive != true) return State.CONNECTING
        return State.READY
    }

    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }.onFailure { lastError = it.message }
    }

    /** Starts the helper once Shizuku runs and allowed us. Safe to call often. */
    fun connectIfReady() {
        if (bound || !binderAlive() || !hasPermission()) return
        runCatching {
            Shizuku.bindUserService(args, connection)
            bound = true
        }.onFailure { lastError = "${it.javaClass.simpleName}: ${it.message}" }
    }

    /** Throws away the current helper and starts a fresh one. */
    fun reconnect() {
        if (bound) {
            bound = false
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
        client = null
        connectIfReady()
    }

    fun binderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun installed(): Boolean = managerVersion() != null

    fun managerVersion(): String? = try {
        context.packageManager.getPackageInfo(MANAGER_PACKAGE, 0).versionName ?: "?"
    } catch (_: Throwable) {
        null
    }

    /** One line for the diagnostics text. */
    fun describe(): String = buildString {
        append("앱 ").append(managerVersion() ?: "없음")
        append(", 실행 ").append(if (binderAlive()) "예" else "아니오")
        if (binderAlive()) {
            append(", 서버 v").append(runCatching { Shizuku.getVersion() }.getOrDefault(-1))
            append(" uid ").append(runCatching { Shizuku.getUid() }.getOrDefault(-1))
            append(", 권한 ").append(if (hasPermission()) "있음" else "없음")
        }
        append(", 도우미 ").append(if (client?.alive == true) "연결됨" else if (bound) "연결 중" else "꺼짐")
        lastError?.let { append(", 오류 ").append(it) }
    }

    private fun appVersionCode(): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    } catch (_: Throwable) {
        1
    }
}
