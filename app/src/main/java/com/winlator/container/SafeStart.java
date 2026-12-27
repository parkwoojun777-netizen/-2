package com.winlator.container;

/**
 * Remembers which games only start with the safe settings. A single failure can have other reasons, and the safe
 * settings make a game slower, so only a game that has failed twice in a row keeps them.
 */
public abstract class SafeStart {
    private static final String EXTRA_FAILED = "startFailed";
    private static final String EXTRA_NEEDED = "safeStart";

    public static boolean isNeeded(Shortcut shortcut) {
        return shortcut != null && shortcut.getExtra(EXTRA_NEEDED).equals("1");
    }

    /** The program has started, either at once or after a failure with the safe settings. */
    public static void onProgramStarted(Shortcut shortcut, boolean afterFailure) {
        if (shortcut == null || isNeeded(shortcut)) return;
        boolean failedBefore = shortcut.getExtra(EXTRA_FAILED).equals("1");
        if (!afterFailure && !failedBefore) return;

        shortcut.putExtra(EXTRA_FAILED, afterFailure && !failedBefore ? "1" : null);
        if (afterFailure && failedBefore) shortcut.putExtra(EXTRA_NEEDED, "1");
        shortcut.saveData();
    }

    /** The user has changed the settings of the program and wants to use them. The caller saves the shortcut. */
    public static void reset(Shortcut shortcut) {
        shortcut.putExtra(EXTRA_FAILED, null);
        shortcut.putExtra(EXTRA_NEEDED, null);
    }
}
