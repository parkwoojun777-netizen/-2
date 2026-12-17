package com.multigame.launcher.profile

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import com.multigame.launcher.MainActivity

/**
 * Runs INSIDE the clone (work) profile, where this app is the profile owner.
 *
 * Android only lets one copy of a package run per user, so a second Roblox
 * needs a second user space. A work profile is exactly that: the system
 * shares the already-installed Roblox APK into it (unmodified, it keeps
 * updating from the Play Store) and it gets its own data, so it can be logged
 * in to a different account.
 */
object ProfileSetup {

    const val ACTION_CLONE = "com.multigame.launcher.action.CLONE"
    const val EXTRA_PACKAGES = "com.multigame.launcher.extra.PACKAGES"
    const val ROBLOX_PACKAGE = "com.roblox.client"

    private const val PREFS = "profile_setup"

    fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)

    fun isProfileOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isProfileOwnerApp(context.packageName)

    /** Packages the main app asked to clone, passed through provisioning. */
    fun packagesFrom(intent: Intent?): Array<String> {
        @Suppress("DEPRECATION")
        val extras = intent?.getParcelableExtra<PersistableBundle>(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
        return extras?.getStringArray(EXTRA_PACKAGES) ?: arrayOf(ROBLOX_PACKAGE)
    }

    /** Finishes profile setup. Safe to call more than once. */
    fun finishSetup(context: Context, packages: Array<String>) {
        if (!isProfileOwner(context)) return
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = admin(context)
        val pm = context.packageManager
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.getBoolean("done", false)) {
            try { dpm.setProfileName(admin, "멀티게임 복제") } catch (_: Throwable) {}

            // Let the main profile ask this profile to clone more games later.
            pm.setComponentEnabledSetting(
                ComponentName(context, CloneActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            dpm.addCrossProfileIntentFilter(
                admin,
                IntentFilter(ACTION_CLONE),
                DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED,
            )
            // No second launcher icon for this app inside the profile.
            pm.setComponentEnabledSetting(
                ComponentName(context, MainActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            prefs.edit().putBoolean("done", true).apply()
        }

        clonePackages(context, packages)
        dpm.setProfileEnabled(admin)
    }

    /** Shares already-installed apps from the main user into this profile. Returns the ones that failed. */
    fun clonePackages(context: Context, packages: Array<String>): List<String> {
        if (!isProfileOwner(context)) return packages.toList()
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = admin(context)
        val failed = ArrayList<String>()
        for (pkg in packages) {
            val ok = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dpm.installExistingPackage(admin, pkg).also {
                        if (it) dpm.setApplicationHidden(admin, pkg, false)
                    }
                } else {
                    // Android 8: only apps that came with the system can be enabled.
                    dpm.enableSystemApp(admin, pkg); true
                }
            } catch (_: Throwable) {
                false
            }
            if (!ok) failed += pkg
        }
        return failed
    }
}

class AdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        ProfileSetup.finishSetup(context, ProfileSetup.packagesFrom(intent))
    }
}
