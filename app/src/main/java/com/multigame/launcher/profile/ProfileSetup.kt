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
import android.os.UserManager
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

    const val ACTION_CLONE = "com.multirun.app.action.CLONE"
    const val EXTRA_PACKAGES = "com.multirun.app.extra.PACKAGES"
    /** Bundle: package name -> String[] of APK file paths (base + splits) in the main user. */
    const val EXTRA_APK_PATHS = "com.multirun.app.extra.APK_PATHS"
    /** Boolean: only run [allowShell] and close (sent by the Shizuku screen). */
    const val EXTRA_FIX_ONLY = "com.multirun.app.extra.FIX_ONLY"
    const val ROBLOX_PACKAGE = "com.roblox.client"

    fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)

    fun isProfileOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isProfileOwnerApp(context.packageName)

    /** Packages the main app asked to clone, passed through provisioning. */
    fun packagesFrom(intent: Intent?): Array<String> {
        @Suppress("DEPRECATION")
        val extras = intent?.getParcelableExtra<PersistableBundle>(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
        return extras?.getStringArray(EXTRA_PACKAGES) ?: arrayOf(ROBLOX_PACKAGE)
    }

    /** Finishes profile setup. Every step is idempotent and runs on its own, so a
     *  failure in one (seen on some Samsung builds) doesn't skip the rest. */
    fun finishSetup(context: Context, packages: Array<String>) {
        if (!isProfileOwner(context)) return
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = admin(context)
        val pm = context.packageManager

        runCatching { dpm.setProfileName(admin, "멀티런 복제") }
        // Let the main profile ask this profile to clone games.
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(context, CloneActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        runCatching {
            dpm.clearCrossProfileIntentFilters(admin)
            dpm.addCrossProfileIntentFilter(admin, IntentFilter(ACTION_CLONE), DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED)
        }
        // Installing the copied APKs may need the user's OK; make sure it's allowed here.
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS) }
        allowShell(context)
        runCatching { clonePackages(context, packages) }
        runCatching { dpm.setProfileEnabled(admin) }
        // Keep this app's icon in the profile: opening it there re-runs this setup,
        // which is the way back if the main app can't reach the profile.
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(context, MainActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    /**
     * Lets the shell user (what Shizuku runs as) reach this profile, so MultiRun's
     * Shizuku helper can share Roblox into it and start it here. Android refuses
     * the shell any user that has DISALLOW_DEBUGGING_FEATURES set.
     */
    fun allowShell(context: Context) {
        if (!isProfileOwner(context)) return
        runCatching {
            context.getSystemService(DevicePolicyManager::class.java)
                .clearUserRestriction(admin(context), UserManager.DISALLOW_DEBUGGING_FEATURES)
        }
    }

    /** Shares already-installed apps from the main user into this profile. Returns the ones that failed. */
    fun clonePackages(context: Context, packages: Array<String>): List<String> {
        if (!isProfileOwner(context)) return packages.toList()
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = admin(context)
        val failed = ArrayList<String>()
        for (pkg in packages) {
            val ok = isInstalledHere(context, pkg) || try {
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

    fun isInstalledHere(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0).enabled
    } catch (_: Throwable) {
        false
    }
}

class AdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        ProfileSetup.finishSetup(context, ProfileSetup.packagesFrom(intent))
    }
}
