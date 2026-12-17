package com.multigame.launcher.profile

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.PersistableBundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager

/** Main-profile side: create the clone profile and ask it to clone games. */
object CloneProfile {

    const val REQUEST_PROVISION = 4201

    /** The work profile this app created, if any. */
    fun ours(context: Context): UserHandle? {
        val la = context.getSystemService(LauncherApps::class.java)
        val me = Process.myUserHandle()
        return la.profiles.firstOrNull { it != me && la.isPackageEnabled(context.packageName, it) }
    }

    /** A work profile made by another app (e.g. Shelter). Android allows only one. */
    fun someoneElses(context: Context): UserHandle? {
        val la = context.getSystemService(LauncherApps::class.java)
        val me = Process.myUserHandle()
        return la.profiles.firstOrNull { it != me && !la.isPackageEnabled(context.packageName, it) }
    }

    fun canCreate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false // installExistingPackage needs Android 9
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        return dpm.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
    }

    fun create(activity: Activity, packages: Array<String>) {
        val extras = PersistableBundle().apply { putStringArray(ProfileSetup.EXTRA_PACKAGES, packages) }
        val intent = Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, ProfileSetup.admin(activity))
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, extras)
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true)
            // Keep WebView, Play services etc. available to the cloned games.
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED, true)
        activity.startActivityForResult(intent, REQUEST_PROVISION)
    }

    /** Asks our profile to clone [packages]; the profile shows a toast with the result. */
    fun cloneInto(activity: Activity, packages: Array<String>) {
        ours(activity)?.let { wake(activity, it) }
        activity.startActivity(Intent(ProfileSetup.ACTION_CLONE).putExtra(ProfileSetup.EXTRA_PACKAGES, packages))
    }

    /** Turns a paused work profile back on so its games can start. */
    fun wake(context: Context, user: UserHandle) {
        val um = context.getSystemService(UserManager::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && um.isQuietModeEnabled(user)) {
                um.requestQuietModeEnabled(false, user)
            }
        } catch (_: Throwable) {
        }
    }

    fun isPaused(context: Context, user: UserHandle): Boolean =
        try { context.getSystemService(UserManager::class.java).isQuietModeEnabled(user) } catch (_: Throwable) { false }
}
