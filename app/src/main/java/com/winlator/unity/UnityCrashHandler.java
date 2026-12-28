package com.winlator.unity;

import java.io.File;
import java.util.Locale;

/** The program that Unity starts together with a game. It shows a window and saves some files when the game crashes. */
public abstract class UnityCrashHandler {
    /** The name does not have to be complete, because there is one for 64-bit and one for 32-bit games. */
    private static final String WINDOW_CLASS = "unitycrashhandler";

    public static boolean isWindowClass(String className) {
        return className.toLowerCase(Locale.ENGLISH).startsWith(WINDOW_CLASS);
    }

    /** Returns the newest dump that has been saved since the time in milliseconds, or null. */
    public static File findDump(File userDir, long since) {
        File result = null;
        for (File companyDir : UnityPlayerLog.listDirs(new File(userDir, "AppData/Local/Temp"))) {
            for (File productDir : UnityPlayerLog.listDirs(companyDir)) {
                for (File crashDir : UnityPlayerLog.listDirs(new File(productDir, "Crashes"))) {
                    File file = new File(crashDir, "crash.dmp");
                    if (file.lastModified() >= since && (result == null || file.lastModified() > result.lastModified())) result = file;
                }
            }
        }
        return result;
    }
}
