package com.winlator.container;

/**
 * If a program does not start or crashes, it is started again with settings that are less likely to fail. Every level
 * includes the ones before. A single failure can have other reasons, and the safe settings make a game slower, so only
 * a game that has needed them twice in a row keeps them.
 */
public abstract class SafeStart {
    /** The settings that the user has chosen. */
    public static final int NORMAL = 0;
    /** Careful settings for the translation of the program and for Windows. */
    public static final int CAREFUL = 1;
    /** Also another graphics driver. */
    public static final int OTHER_GRAPHICS = 2;
    private static final String EXTRA_FAILED = "startFailed";
    private static final String EXTRA_LEVEL = "safeStart";

    /** Returns the level that the program needs according to its earlier starts. */
    public static int getLevel(Shortcut shortcut) {
        switch (shortcut != null ? shortcut.getExtra(EXTRA_LEVEL) : "") {
            case "1": return CAREFUL;
            case "2": return OTHER_GRAPHICS;
            default: return NORMAL;
        }
    }

    /** The program works with this level. */
    public static void onProgramStarted(Shortcut shortcut, int level) {
        if (shortcut == null) return;
        boolean neededMore = level > getLevel(shortcut);
        boolean neededMoreBefore = !shortcut.getExtra(EXTRA_FAILED).isEmpty();
        if (!neededMore && !neededMoreBefore) return;

        shortcut.putExtra(EXTRA_FAILED, neededMore && !neededMoreBefore ? "1" : null);
        if (neededMore && neededMoreBefore) shortcut.putExtra(EXTRA_LEVEL, String.valueOf(level));
        shortcut.saveData();
    }

    /** The user wants to try the graphics driver again that has failed before. The caller saves the shortcut. */
    public static void allowSameGraphics(Shortcut shortcut) {
        shortcut.putExtra(EXTRA_FAILED, null);
        if (getLevel(shortcut) >= OTHER_GRAPHICS) shortcut.putExtra(EXTRA_LEVEL, String.valueOf(CAREFUL));
    }

    /** The settings have changed, so that the earlier starts do not count any more. The caller saves the shortcut. */
    public static void reset(Shortcut shortcut) {
        shortcut.putExtra(EXTRA_FAILED, null);
        shortcut.putExtra(EXTRA_LEVEL, null);
    }
}
