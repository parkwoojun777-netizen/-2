package com.multigame.launcher.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import com.multigame.launcher.R
import com.multigame.launcher.profile.CloneProfile
import com.multigame.launcher.profile.ProfileSetup

/**
 * One place where Roblox can run. Android runs one copy of an app per user, so
 * every Roblox needs its own user space: the main one, MultiRun's clone
 * (work) profile, or another profile that already has Roblox in it.
 */
data class RobloxInstance(
    val userId: Int,
    /** Null when only the shell can see this user (hidden profiles). */
    val user: UserHandle?,
    val kind: Kind,
    val label: String,
    val installed: Boolean,
    val component: ComponentName?,
    val paused: Boolean,
) {
    enum class Kind { MAIN, CLONE_SPACE, PROFILE, HIDDEN_USER }
}

object RobloxInstances {

    const val PACKAGE = ProfileSetup.ROBLOX_PACKAGE

    fun userId(user: UserHandle): Int = ShellOutput.userIdFrom(user.toString()) ?: user.hashCode()

    /** Blocking (shell calls): run off the main thread. */
    fun find(context: Context, client: PowerClient?): List<RobloxInstance> {
        val la = context.getSystemService(LauncherApps::class.java)
        val me = Process.myUserHandle()
        val list = ArrayList<RobloxInstance>()

        fun component(user: UserHandle): ComponentName? = try {
            la.getActivityList(PACKAGE, user).firstOrNull()?.componentName
        } catch (_: Throwable) {
            null
        }

        component(me).let { c ->
            list += RobloxInstance(userId(me), me, RobloxInstance.Kind.MAIN,
                context.getString(R.string.native_space_main), c != null, c, false)
        }
        for (user in la.profiles) {
            if (user == me) continue
            val c = component(user)
            val ours = try { la.isPackageEnabled(context.packageName, user) } catch (_: Throwable) { false }
            if (c == null && !ours) continue
            val id = userId(user)
            val label = if (ours) {
                context.getString(R.string.native_space_clone, id)
            } else {
                context.getString(R.string.native_space_profile, profileName(context, user), id)
            }
            list += RobloxInstance(id, user, if (ours) RobloxInstance.Kind.CLONE_SPACE else RobloxInstance.Kind.PROFILE,
                label, c != null, c, CloneProfile.isPaused(context, user))
        }

        // Users this app can't see (e.g. a hidden private space), found through the shell.
        if (client != null) {
            val known = list.map { it.userId }.toHashSet()
            val users = runCatching { ShellOutput.users(client.exec("pm list users", 10_000).output) }.getOrDefault(emptyList())
            for (u in users) {
                if (u.id in known) continue
                val out = runCatching { client.exec("pm list packages --user ${u.id} $PACKAGE", 10_000).output }.getOrDefault("")
                if (!ShellOutput.hasPackage(out, PACKAGE)) continue
                list += RobloxInstance(u.id, null, RobloxInstance.Kind.HIDDEN_USER,
                    context.getString(R.string.native_space_profile, u.name, u.id), true, null, !u.running)
            }
        }
        return list
    }

    private fun profileName(context: Context, user: UserHandle): String =
        when (CloneProfile.profileType(context, user)) {
            "MANAGED", "managed" -> context.getString(R.string.native_profile_work)
            "PRIVATE", "private" -> context.getString(R.string.native_profile_private)
            "CLONE", "clone" -> context.getString(R.string.native_profile_clone)
            else -> context.getString(R.string.native_profile_other)
        }
}
