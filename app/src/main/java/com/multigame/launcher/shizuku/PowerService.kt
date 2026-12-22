package com.multigame.launcher.shizuku

import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs INSIDE Shizuku's process with the shell user's rights (uid 2000), not
 * in the app. Shizuku loads this class from MultiRun's APK and calls the
 * (Context) constructor; the app talks to it through [PowerClient].
 *
 * The shell may create "trusted" virtual displays, start apps on them and
 * inject touches into them (scrcpy's --new-display works the same way). That
 * is all MultiRun needs to show the real, unmodified Roblox app in each cell:
 * nothing in Roblox is changed or hooked.
 */
class PowerService() : Binder() {

    private var appContext: Context? = null

    /** Shizuku prefers this constructor when it exists. */
    constructor(context: Context) : this() {
        appContext = context
    }

    private val lock = Any()
    private val displays = HashMap<Int, VirtualDisplay>()
    private val surfaces = HashMap<Int, Surface>()
    private val flagsUsed = HashMap<Int, Int>()

    @Volatile private var lastInputError: String? = null
    @Volatile private var injected = 0L

    init {
        attachInterface(null, PowerProtocol.DESCRIPTOR)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // app_process normally runs without hidden-API checks; this only matters if it doesn't.
            runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
        }
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == PowerProtocol.DESTROY) {
            releaseAll()
            exitProcess(0)
        }
        if (code < PowerProtocol.INFO || code > PowerProtocol.LAST) {
            return super.onTransact(code, data, reply, flags)
        }
        data.enforceInterface(PowerProtocol.DESCRIPTOR)
        when (code) {
            PowerProtocol.MOTION -> { injectMotion(data); return true }
            PowerProtocol.KEY -> { injectKey(data); return true }
        }
        val out = reply ?: return true
        try {
            when (code) {
                PowerProtocol.INFO -> {
                    val text = info()
                    out.writeInt(PowerProtocol.OK)
                    out.writeString(text)
                }
                PowerProtocol.EXEC -> {
                    val command = data.readString() ?: ""
                    val timeout = data.readLong()
                    val (exit, text) = exec(command, timeout)
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(exit)
                    out.writeString(text)
                }
                PowerProtocol.CREATE_DISPLAY -> {
                    val name = data.readString() ?: "MultiRun"
                    val width = data.readInt()
                    val height = data.readInt()
                    val dpi = data.readInt()
                    val surface = PowerProtocol.readSurface(data)
                    val created = createDisplay(name, width, height, dpi, surface)
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(created.id)
                    out.writeInt(created.flags)
                    out.writeString(created.notes)
                }
                PowerProtocol.SET_SURFACE -> {
                    val id = data.readInt()
                    val surface = PowerProtocol.readSurface(data)
                    val found = setSurface(id, surface)
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(if (found) 1 else 0)
                }
                PowerProtocol.RELEASE_DISPLAY -> {
                    val found = release(data.readInt())
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(if (found) 1 else 0)
                }
                PowerProtocol.RELEASE_ALL -> {
                    val count = releaseAll()
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(count)
                }
                PowerProtocol.USER_RESTRICTION -> {
                    val key = data.readString() ?: ""
                    val userId = data.readInt()
                    val clearBase = data.readInt() == 1
                    val state = userRestriction(key, userId, clearBase)
                    out.writeInt(PowerProtocol.OK)
                    out.writeInt(state.effective)
                    out.writeInt(state.base)
                    out.writeInt(state.source)
                    out.writeString(state.notes)
                }
            }
        } catch (t: Throwable) {
            out.setDataSize(0)
            out.setDataPosition(0)
            out.writeInt(PowerProtocol.FAIL)
            out.writeString(describe(t))
        }
        return true
    }

    // ------------------------------------------------------------------ shell

    private fun exec(command: String, timeoutMs: Long): Pair<Int, String> {
        val builder = ProcessBuilder("/system/bin/sh", "-c", command).redirectErrorStream(true)
        // Shizuku's process may not have a PATH; pm, am, appops and dumpsys live here.
        val env = builder.environment()
        if (env["PATH"].isNullOrBlank()) env["PATH"] = DEFAULT_PATH
        val process = builder.start()
        runCatching { process.outputStream.close() }
        val out = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        synchronized(out) { if (out.length < MAX_OUTPUT) out.append(buf, 0, n) }
                    }
                }
            }
        }
        reader.start()
        val finished = process.waitFor(timeoutMs.coerceIn(1_000L, 120_000L), TimeUnit.MILLISECONDS)
        if (!finished) process.destroy()
        reader.join(2_000)
        val text = synchronized(out) { out.toString() }
        return if (finished) process.exitValue() to text else -1 to "$text\n(timed out)"
    }

    // ------------------------------------------------------------------ displays

    private class Created(val id: Int, val flags: Int, val notes: String)

    private fun createDisplay(name: String, width: Int, height: Int, dpi: Int, surface: Surface?): Created {
        require(width > 0 && height > 0 && dpi > 0) { "bad size ${width}x$height@$dpi" }
        val dm = displayManager()
        val failures = StringBuilder()
        for (flags in flagChoices()) {
            try {
                val vd = dm.createVirtualDisplay(name, width, height, dpi, surface, flags)
                    ?: throw IllegalStateException("no display")
                val id = vd.display.displayId
                synchronized(lock) {
                    displays[id] = vd
                    flagsUsed[id] = flags
                    if (surface != null) surfaces[id] = surface
                }
                return Created(id, flags, failures.toString().trim())
            } catch (t: Throwable) {
                failures.append("0x").append(Integer.toHexString(flags)).append(": ").append(describe(t)).append('\n')
            }
        }
        throw IllegalStateException(failures.toString().trim())
    }

    /**
     * Best first. Apps can only be started on a TRUSTED display (unless they opt in
     * to being embedded), and OWN_FOCUS lets every cell keep its own focused window,
     * so a game doesn't pause when another cell is touched.
     */
    private fun flagChoices(): List<Int> {
        val base = FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL
        val sdk = Build.VERSION.SDK_INT
        val list = ArrayList<Int>()
        if (sdk >= 34) list += base or FLAG_TRUSTED or FLAG_TOUCH_FEEDBACK_DISABLED or FLAG_OWN_FOCUS
        if (sdk >= 33) list += base or FLAG_TRUSTED or FLAG_TOUCH_FEEDBACK_DISABLED
        if (sdk >= 30) list += base or FLAG_TRUSTED
        list += base // untrusted: kept so the diagnostics show what the tablet allows
        return list
    }

    private fun displayManager(): DisplayManager {
        // DisplayManager tells the system which package asks; it must be the shell's.
        val ctor = DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
        ctor.isAccessible = true
        return ctor.newInstance(ShellContext(baseContext()))
    }

    private fun baseContext(): Context {
        appContext?.let { return it }
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null)
            ?: at.getMethod("systemMain").invoke(null)
        return at.getMethod("getSystemContext").invoke(thread) as Context
    }

    private fun setSurface(id: Int, surface: Surface?): Boolean {
        val vd = synchronized(lock) { displays[id] } ?: return false
        vd.surface = surface
        val old = synchronized(lock) {
            if (surface != null) surfaces.put(id, surface) else surfaces.remove(id)
        }
        if (old != null && old !== surface) runCatching { old.release() }
        return true
    }

    private fun release(id: Int): Boolean {
        val (vd, surface) = synchronized(lock) {
            flagsUsed.remove(id)
            displays.remove(id) to surfaces.remove(id)
        }
        vd?.let { runCatching { it.release() } }
        surface?.let { runCatching { it.release() } }
        return vd != null
    }

    private fun releaseAll(): Int {
        val ids = synchronized(lock) { displays.keys.toList() }
        ids.forEach { release(it) }
        return ids.size
    }

    // ------------------------------------------------------------------ user restrictions

    /** effective / base: 1 yes, 0 no, -1 unknown. source: UserManager.RESTRICTION_SOURCE_* bits, -1 unknown. */
    private class RestrictionState(val effective: Int, val base: Int, val source: Int, val notes: String)

    /** The system's IUserManager; the shell holds MANAGE_USERS, which these calls need. */
    private val userManager: Any by lazy {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "user") as? IBinder
            ?: throw IllegalStateException("no user service")
        Class.forName("android.os.IUserManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            ?: throw IllegalStateException("no IUserManager")
    }

    private fun userManagerMethod(name: String, vararg types: Class<*>): Method =
        Class.forName("android.os.IUserManager").getMethod(name, *types)

    private fun readRestriction(key: String, userId: Int, notes: StringBuilder): RestrictionState {
        val types = arrayOf(String::class.java, Int::class.javaPrimitiveType!!)
        fun flag(name: String): Int = try {
            if (userManagerMethod(name, *types).invoke(userManager, key, userId) == true) 1 else 0
        } catch (t: Throwable) {
            notes.append(name).append(": ").append(describe(t)).append("; ")
            -1
        }
        val effective = flag("hasUserRestriction")
        val base = flag("hasBaseUserRestriction")
        val source = try {
            userManagerMethod("getUserRestrictionSource", *types).invoke(userManager, key, userId) as Int
        } catch (t: Throwable) {
            notes.append("source: ").append(describe(t)).append("; ")
            -1
        }
        return RestrictionState(effective, base, source, notes.toString().trim())
    }

    /**
     * Android keeps the shell out of a user with "no debugging features" set
     * (new work profiles get it by default). The system's own copy of a
     * restriction may be changed with MANAGE_USERS; one set by the profile's
     * owner can only be cleared by that owner (MultiRun inside the profile).
     */
    private fun userRestriction(key: String, userId: Int, clearBase: Boolean): RestrictionState {
        val notes = StringBuilder()
        val before = readRestriction(key, userId, notes)
        if (!clearBase || before.base == 0) return before
        try {
            userManagerMethod("setUserRestriction", String::class.java, Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
                .invoke(userManager, key, false, userId)
            notes.append("system copy cleared; ")
        } catch (t: Throwable) {
            notes.append("clear: ").append(describe(t)).append("; ")
        }
        return readRestriction(key, userId, StringBuilder(notes))
    }

    // ------------------------------------------------------------------ input

    private val input by lazy { InputSender() }

    private fun injectMotion(data: Parcel) {
        try {
            val displayId = data.readInt()
            val downTime = data.readLong()
            val eventTime = data.readLong()
            val action = data.readInt()
            val count = data.readInt()
            require(count in 1..PowerProtocol.MAX_POINTERS) { "pointers $count" }
            val props = ArrayList<MotionEvent.PointerProperties>(count)
            val coords = ArrayList<MotionEvent.PointerCoords>(count)
            repeat(count) {
                props += MotionEvent.PointerProperties().apply {
                    id = data.readInt()
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
                coords += MotionEvent.PointerCoords().apply {
                    x = data.readFloat()
                    y = data.readFloat()
                    pressure = data.readFloat()
                    size = data.readFloat()
                }
            }
            val event = MotionEvent.obtain(
                downTime, eventTime, action, count,
                props.toTypedArray(), coords.toTypedArray(),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            try {
                input.send(event, displayId)
            } finally {
                event.recycle()
            }
        } catch (t: Throwable) {
            lastInputError = describe(t)
        }
    }

    private fun injectKey(data: Parcel) {
        try {
            val displayId = data.readInt()
            val keyCode = data.readInt()
            val now = SystemClock.uptimeMillis()
            for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val event = KeyEvent(
                    now, now, action, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_FROM_SYSTEM or KeyEvent.FLAG_VIRTUAL_HARD_KEY,
                    InputDevice.SOURCE_KEYBOARD,
                )
                input.send(event, displayId)
            }
        } catch (t: Throwable) {
            lastInputError = describe(t)
        }
    }

    /** InputManager(Global).injectInputEvent with the event moved to the cell's display. */
    private inner class InputSender {
        private val target: Any
        private val inject: Method
        private val setDisplayId: Method =
            InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)

        init {
            var t: Any? = null
            var m: Method? = null
            try {
                val cls = Class.forName("android.hardware.input.InputManagerGlobal") // Android 14+
                t = cls.getMethod("getInstance").invoke(null)
                m = cls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            } catch (_: Throwable) {
            }
            if (t == null || m == null) {
                val cls = android.hardware.input.InputManager::class.java
                t = cls.getMethod("getInstance").invoke(null)
                m = cls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            }
            target = t ?: throw IllegalStateException("no InputManager")
            inject = m ?: throw IllegalStateException("no injectInputEvent")
        }

        fun send(event: InputEvent, displayId: Int) {
            setDisplayId.invoke(event, displayId)
            val ok = inject.invoke(target, event, INJECT_ASYNC) as? Boolean ?: false
            injected++
            if (!ok) lastInputError = "injectInputEvent: false (display $displayId)"
        }
    }

    // ------------------------------------------------------------------ info

    private fun info(): String = buildString {
        append("uid=").append(Process.myUid())
        append(" pid=").append(Process.myPid())
        append(" sdk=").append(Build.VERSION.SDK_INT)
        append(" ctx=").append(appContext?.packageName ?: "none")
        val list = synchronized(lock) {
            displays.keys.joinToString(",") { "$it(0x${Integer.toHexString(flagsUsed[it] ?: 0)})" }
        }
        append(" displays=[").append(list).append(']')
        append(" input=").append(runCatching { input; "ok" }.getOrElse { describe(it) })
        append(" injected=").append(injected)
        lastInputError?.let { append(" lastInputError=").append(it) }
    }

    private fun describe(t: Throwable): String {
        var e: Throwable = t
        while (e is InvocationTargetException && e.cause != null) e = e.cause!!
        val msg = e.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim() ?: ""
        return "${e.javaClass.simpleName}: $msg"
    }

    /** DisplayManager reads the caller's package from its Context. */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL_PACKAGE
        override fun getOpPackageName(): String = SHELL_PACKAGE
        override fun getApplicationContext(): Context = this
    }

    private companion object {
        const val SHELL_PACKAGE = "com.android.shell"
        const val MAX_OUTPUT = 64 * 1024
        const val DEFAULT_PATH =
            "/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/system_ext/bin:/system/bin:/system/xbin:/odm/bin:/vendor/bin:/vendor/xbin"
        const val INJECT_ASYNC = 0

        // DisplayManager.VIRTUAL_DISPLAY_FLAG_* (several are hidden in the SDK).
        const val FLAG_PUBLIC = 1
        const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
        const val FLAG_SUPPORTS_TOUCH = 1 shl 6
        const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        const val FLAG_TRUSTED = 1 shl 10
        const val FLAG_TOUCH_FEEDBACK_DISABLED = 1 shl 13
        const val FLAG_OWN_FOCUS = 1 shl 14
    }
}
