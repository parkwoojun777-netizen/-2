package com.multigame.launcher

import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.os.UserHandle

/**
 * One launchable app. The same package can appear more than once when it is
 * installed in another profile (for example a work-profile clone of Roblox),
 * which is how two copies of the same game can run side by side.
 */
data class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val userSerial: Long,
    val isMainProfile: Boolean,
    val isGame: Boolean,
    val icon: Drawable?,
) {
    val key: String get() = "${component.flattenToString()}|$userSerial"
}
