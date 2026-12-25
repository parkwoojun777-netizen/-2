package com.winlator.unity;

import com.winlator.container.Drive;

/** Conversions between Android paths, Wine drives and the Exec line of a shortcut. */
abstract class UnityPaths {
    private static final String DRIVE_LETTERS = "DEFGHIJKLMNOPQRSTUVW";

    /** Returns null when no drive contains the path. The deepest matching drive wins. */
    static String toDOSPath(String unixPath, Iterable<Drive> drives) {
        String letter = null;
        String basePath = "";
        for (Drive drive : drives) {
            String path = drive.path.endsWith("/") ? drive.path : drive.path+"/";
            if (unixPath.startsWith(path) && path.length() > basePath.length()) {
                letter = drive.letter;
                basePath = path;
            }
        }
        return letter != null ? letter+":\\"+unixPath.substring(basePath.length()).replace("/", "\\") : null;
    }

    /** Returns null when every letter is taken. */
    static String findFreeLetter(Iterable<Drive> drives) {
        String usedLetters = "";
        for (Drive drive : drives) usedLetters += drive.letter;
        for (char letter : DRIVE_LETTERS.toCharArray()) {
            if (usedLetters.indexOf(letter) == -1) return String.valueOf(letter);
        }
        return null;
    }

    /** Inverse of StringUtils.unescapeDOSPath(), which Shortcut applies to the Exec line. */
    static String escapeForExec(String dosPath) {
        return dosPath.replace("\\", "\\\\\\\\").replace(" ", "\\\\ ");
    }
}
