package com.winlator.unity;

import java.io.File;

/** The log file in which a Unity game explains why it could not start. */
public abstract class UnityPlayerLog {
    private static final String[] NAMES = {"Player.log", "output_log.txt"};

    /** Returns the newest log file that has been written since the time in milliseconds, or null. */
    public static File find(File userDir, long since) {
        File result = null;
        for (File companyDir : listDirs(new File(userDir, "AppData/LocalLow"))) {
            for (File productDir : listDirs(companyDir)) {
                for (String name : NAMES) {
                    File file = new File(productDir, name);
                    if (file.lastModified() >= since && (result == null || file.lastModified() > result.lastModified())) result = file;
                }
            }
        }
        return result;
    }

    private static File[] listDirs(File dir) {
        File[] files = dir.listFiles(File::isDirectory);
        return files != null ? files : new File[0];
    }
}
