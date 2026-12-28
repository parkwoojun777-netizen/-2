package com.winlator.container;

/**
 * How the graphics driver draws the picture of a game. A driver can be wrong about a chip, which nobody but the user can
 * see. So the user can go on to the next way while the game runs.
 */
public abstract class PictureMode {
    /** The settings that fit the chip as far as the app knows. */
    public static final int AUTOMATIC = 0;
    /** One step after the other, without the features that a driver can be wrong about. */
    public static final int CAREFUL = 1;
    /** The driver of the device itself instead of the one of the app. */
    public static final int DEVICE_DRIVER = 2;
    private static final int COUNT = 3;
    private static final String EXTRA_MODE = "pictureMode";

    public static int get(Shortcut shortcut) {
        switch (shortcut != null ? shortcut.getExtra(EXTRA_MODE) : "") {
            case "1": return CAREFUL;
            case "2": return DEVICE_DRIVER;
            default: return AUTOMATIC;
        }
    }

    /** The caller saves the shortcut. */
    public static void set(Shortcut shortcut, int mode) {
        shortcut.putExtra(EXTRA_MODE, mode != AUTOMATIC ? String.valueOf(mode) : null);
    }

    public static int getNext(int mode) {
        return (mode + 1) % COUNT;
    }
}
