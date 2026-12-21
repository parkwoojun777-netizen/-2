package com.multigame.launcher.shizuku

import android.os.IBinder
import android.os.Parcel
import android.view.MotionEvent
import android.view.Surface

class PowerException(message: String) : Exception(message)

/** The app's side of [PowerService]: plain Binder calls, see [PowerProtocol]. */
class PowerClient(private val binder: IBinder) {

    data class ExecResult(val exitCode: Int, val output: String)
    data class Display(val id: Int, val flags: Int, val notes: String)

    val alive: Boolean get() = binder.isBinderAlive

    fun info(): String = call(PowerProtocol.INFO, {}) { it.readString() ?: "" }

    fun exec(command: String, timeoutMs: Long = 20_000): ExecResult =
        call(PowerProtocol.EXEC, { it.writeString(command); it.writeLong(timeoutMs) }) {
            ExecResult(it.readInt(), it.readString() ?: "")
        }

    fun createDisplay(name: String, width: Int, height: Int, dpi: Int, surface: Surface?): Display =
        call(PowerProtocol.CREATE_DISPLAY, {
            it.writeString(name)
            it.writeInt(width)
            it.writeInt(height)
            it.writeInt(dpi)
            PowerProtocol.writeSurface(it, surface)
        }) { Display(it.readInt(), it.readInt(), it.readString() ?: "") }

    /** Null detaches the display from the screen; the apps on it keep running. */
    fun setSurface(displayId: Int, surface: Surface?): Boolean =
        call(PowerProtocol.SET_SURFACE, { it.writeInt(displayId); PowerProtocol.writeSurface(it, surface) }) {
            it.readInt() != 0
        }

    fun releaseDisplay(displayId: Int): Boolean =
        call(PowerProtocol.RELEASE_DISPLAY, { it.writeInt(displayId) }) { it.readInt() != 0 }

    fun releaseAll(): Int = call(PowerProtocol.RELEASE_ALL, {}) { it.readInt() }

    /**
     * Sends [event] to [displayId] with coordinates scaled by [scaleX]/[scaleY]
     * (view pixels -> display pixels) and clamped to [maxX]/[maxY]. One-way:
     * events stay in order and the UI thread never waits.
     */
    fun injectTouch(displayId: Int, event: MotionEvent, scaleX: Float, scaleY: Float, maxX: Float, maxY: Float) {
        val count = event.pointerCount
        if (count < 1 || count > PowerProtocol.MAX_POINTERS) return
        oneway(PowerProtocol.MOTION) { p ->
            p.writeInt(displayId)
            p.writeLong(event.downTime)
            p.writeLong(event.eventTime)
            p.writeInt(event.action)
            p.writeInt(count)
            for (i in 0 until count) {
                p.writeInt(event.getPointerId(i))
                p.writeFloat((event.getX(i) * scaleX).coerceIn(0f, maxX))
                p.writeFloat((event.getY(i) * scaleY).coerceIn(0f, maxY))
                p.writeFloat(event.getPressure(i).coerceIn(0f, 1f))
                p.writeFloat(event.getSize(i).coerceIn(0f, 1f))
            }
        }
    }

    fun injectKey(displayId: Int, keyCode: Int) = oneway(PowerProtocol.KEY) { p ->
        p.writeInt(displayId)
        p.writeInt(keyCode)
    }

    private fun <T> call(code: Int, write: (Parcel) -> Unit, read: (Parcel) -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(PowerProtocol.DESCRIPTOR)
            write(data)
            if (!binder.transact(code, data, reply, 0)) throw PowerException("transaction $code refused")
            if (reply.readInt() != PowerProtocol.OK) throw PowerException(reply.readString() ?: "error")
            return read(reply)
        } catch (e: PowerException) {
            throw e
        } catch (e: Exception) {
            // DeadObjectException etc.: Shizuku stopped or the service was restarted.
            throw PowerException("${e.javaClass.simpleName}: ${e.message ?: ""}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun oneway(code: Int, write: (Parcel) -> Unit) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(PowerProtocol.DESCRIPTOR)
            write(data)
            binder.transact(code, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: Exception) {
        } finally {
            data.recycle()
        }
    }
}
