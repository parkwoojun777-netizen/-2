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

    /** Every other profile visible to us (work profile, Samsung spaces, private space...). */
    fun otherProfiles(context: Context): List<UserHandle> {
        val me = Process.myUserHandle()
        return context.getSystemService(LauncherApps::class.java).profiles.filter { it != me }
    }

    /** "managed", "clone", "private"... on Android 15+, else null (unknown). */
    fun profileType(context: Context, user: UserHandle): String? {
        if (Build.VERSION.SDK_INT < 35) return null
        return try {
            context.getSystemService(LauncherApps::class.java).getLauncherUserInfo(user)
                ?.userType?.substringAfterLast('.')
        } catch (_: Throwable) {
            null
        }
    }

    /** Another profile that already has [pkg] in it: that copy can be used as the clone. */
    fun profileWith(context: Context, pkg: String): UserHandle? {
        val la = context.getSystemService(LauncherApps::class.java)
        return otherProfiles(context).firstOrNull {
            try { la.getActivityList(pkg, it).isNotEmpty() } catch (_: Throwable) { false }
        }
    }

    fun provisioningAllowed(context: Context): Boolean = try {
        context.getSystemService(DevicePolicyManager::class.java)
            .isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
    } catch (_: Throwable) {
        false
    }

    /** Facts for the error dialog, so the user can tell us what the tablet reports. */
    fun diagnostics(context: Context): String {
        val la = context.getSystemService(LauncherApps::class.java)
        val um = context.getSystemService(UserManager::class.java)
        val sb = StringBuilder()
        sb.append("기기: ${Build.MANUFACTURER} ${Build.MODEL}\n")
        sb.append("안드로이드: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        sb.append("업무 프로필 생성 허용: ${if (provisioningAllowed(context)) "예" else "아니오"}\n")
        sb.append("앱 버전: ${try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (_: Throwable) { "?" }}\n")
        val others = otherProfiles(context)
        sb.append("다른 프로필: ${others.size}개")
        others.forEach { u ->
            val serial = um.getSerialNumberForUser(u)
            val type = profileType(context, u) ?: "종류 모름"
            val ours = try { la.isPackageEnabled(context.packageName, u) } catch (_: Throwable) { false }
            val roblox = try { la.getActivityList(ProfileSetup.ROBLOX_PACKAGE, u).isNotEmpty() } catch (_: Throwable) { false }
            sb.append("\n • #$serial $type, 멀티런 ${if (ours) "있음" else "없음"}, 로블록스 ${if (roblox) "있음" else "없음"}, ${if (isPaused(context, u)) "꺼짐" else "켜짐"}")
        }
        return sb.toString()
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
    /**
     * Asks our profile to clone [packages]. Also sends where the APK files are, so
     * the profile can install from them when sharing the installed app is refused.
     * Returns false if the profile isn't reachable yet (setup was interrupted); in
     * that case the profile's copy of this app is started to finish setup.
     */
    fun cloneInto(activity: Activity, packages: Array<String>): Boolean {
        val profile = ours(activity)
        profile?.let { wake(activity, it) }
        val paths = android.os.Bundle()
        for (pkg in packages) {
            try {
                val ai = activity.packageManager.getApplicationInfo(pkg, 0)
                paths.putStringArray(pkg, arrayOf(ai.sourceDir) + (ai.splitSourceDirs ?: emptyArray()))
            } catch (_: Throwable) {
            }
        }
        val intent = Intent(ProfileSetup.ACTION_CLONE)
            .putExtra(ProfileSetup.EXTRA_PACKAGES, packages)
            .putExtra(ProfileSetup.EXTRA_APK_PATHS, paths)
        // Send directly: on Android 11+ queryIntentActivities can hide the
        // cross-profile forwarder, so asking first gave false "not reachable".
        try {
            activity.startActivity(intent)
            return true
        } catch (_: android.content.ActivityNotFoundException) {
        }
        // Setup in the profile never finished: run it by opening our app there.
        if (profile != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                activity.getSystemService(android.content.pm.CrossProfileApps::class.java).startMainActivity(
                    android.content.ComponentName(activity, com.multigame.launcher.MainActivity::class.java),
                    profile,
                )
            }
        }
        return false
    }

    /**
     * Asks our profile to let the shell (Shizuku) in. Opens this app's copy in the
     * profile, which (as the profile's owner) finishes setup, lifts the restriction
     * and closes at once; if that can't be opened, sends the request through the
     * profile's cross-profile filter. Returns which way was used, for the log.
     */
    fun allowShell(activity: Activity): String {
        val profile = ours(activity)
        profile?.let { wake(activity, it) }
        var why = if (profile == null) "no profile" else ""
        if (profile != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                activity.getSystemService(android.content.pm.CrossProfileApps::class.java).startMainActivity(
                    android.content.ComponentName(activity, com.multigame.launcher.MainActivity::class.java),
                    profile,
                )
                return "profile app"
            } catch (t: Throwable) {
                why = "${t.javaClass.simpleName}: ${t.message}"
            }
        }
        return try {
            activity.startActivity(Intent(ProfileSetup.ACTION_CLONE).putExtra(ProfileSetup.EXTRA_FIX_ONLY, true))
            "forward ($why)"
        } catch (t: Throwable) {
            "failed ($why; ${t.javaClass.simpleName})"
        }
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
