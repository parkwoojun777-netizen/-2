package com.multigame.launcher.shizuku

import android.os.IBinder
import android.os.Parcel
import android.view.Surface
import rikka.shizuku.ShizukuApiConstants

/**
 * Transaction codes shared by [PowerService] (runs inside Shizuku with the
 * shell user's rights) and [PowerClient] (runs in the app).
 *
 * Every two-way reply starts with [OK] followed by the result, or [FAIL]
 * followed by an error message, so no exception types cross processes.
 */
internal object PowerProtocol {
    const val DESCRIPTOR = "com.multigame.launcher.shizuku.IPowerService"

    /** Shizuku stops a user service with this code. */
    const val DESTROY = ShizukuApiConstants.USER_SERVICE_TRANSACTION_destroy

    const val INFO = IBinder.FIRST_CALL_TRANSACTION
    const val EXEC = IBinder.FIRST_CALL_TRANSACTION + 1
    const val CREATE_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 2
    const val SET_SURFACE = IBinder.FIRST_CALL_TRANSACTION + 3
    const val RELEASE_DISPLAY = IBinder.FIRST_CALL_TRANSACTION + 4
    const val RELEASE_ALL = IBinder.FIRST_CALL_TRANSACTION + 5
    /** One-way: a touch event for one virtual display. */
    const val MOTION = IBinder.FIRST_CALL_TRANSACTION + 6
    /** One-way: a key press (down + up) for one virtual display. */
    const val KEY = IBinder.FIRST_CALL_TRANSACTION + 7
    /** Reads (and optionally clears the system's own copy of) a user restriction. */
    const val USER_RESTRICTION = IBinder.FIRST_CALL_TRANSACTION + 8

    /** Highest code above; anything else goes to Binder's default handling. */
    const val LAST = USER_RESTRICTION

    const val OK = 0
    const val FAIL = 1

    /** Most fingers forwarded at once. */
    const val MAX_POINTERS = 10

    fun writeSurface(p: Parcel, surface: Surface?) {
        if (surface == null) {
            p.writeInt(0)
        } else {
            p.writeInt(1)
            surface.writeToParcel(p, 0)
        }
    }

    fun readSurface(p: Parcel): Surface? =
        if (p.readInt() != 0) Surface.CREATOR.createFromParcel(p) else null
}
