package com.multigame.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect

/** Launch modes offered in the UI. */
enum class LaunchMode {
    /** Each app in its own floating (freeform / pop-up) window at a computed position. */
    FREEFORM,

    /** Android split-screen: the next app opens next to the current one. */
    SPLIT,
}

object WindowLauncher {

    private const val WINDOWING_MODE_FREEFORM = 5

    private fun optionsFor(bounds: Rect?): ActivityOptions {
        val options = ActivityOptions.makeBasic()
        if (bounds != null) {
            options.setLaunchBounds(bounds)
            // Hidden API: asks the system for a freeform window explicitly.
            // Blocked on some builds; launch bounds alone still work on
            // devices where freeform / pop-up view is enabled.
            try {
                ActivityOptions::class.java
                    .getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                    .invoke(options, WINDOWING_MODE_FREEFORM)
            } catch (_: Throwable) {
            }
        }
        return options
    }

    private fun mainIntent(entry: AppEntry) = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(entry.component)

    /** Opens [entry] in split screen next to the calling activity. */
    fun launchAdjacent(context: Context, entry: AppEntry) {
        if (!entry.isMainProfile) {
            launchHere(context, entry); return
        }
        context.startActivity(
            mainIntent(entry).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT,
            ),
        )
    }

    /** Opens [entry] normally; in split screen it takes the caller's side. */
    fun launchHere(context: Context, entry: AppEntry) {
        if (entry.isMainProfile) {
            context.startActivity(mainIntent(entry).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            context.getSystemService(LauncherApps::class.java).startMainActivity(entry.component, entry.user, null, null)
        }
    }

    /** Throws if the system refuses the launch so the caller can report it. */
    fun launch(context: Context, entry: AppEntry, bounds: Rect?, mode: LaunchMode, index: Int) {
        val launcherApps = context.getSystemService(LauncherApps::class.java)

        if (mode == LaunchMode.SPLIT && entry.isMainProfile) {
            var flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            if (index > 0) flags = flags or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(entry.component)
                .addFlags(flags)
            context.startActivity(intent, ActivityOptions.makeBasic().toBundle())
            return
        }

        val options = if (mode == LaunchMode.FREEFORM) optionsFor(bounds) else ActivityOptions.makeBasic()
        // LauncherApps can also start apps in other profiles (work profile clones).
        launcherApps.startMainActivity(entry.component, entry.user, bounds, options.toBundle())
    }
}
