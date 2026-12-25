package com.winlator.unity;

import com.winlator.container.Drive;
import com.winlator.core.StringUtils;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class UnityPathsTest {
    private static final String STORAGE = "/storage/emulated/0";
    private final Drive downloads = new Drive("D", STORAGE+"/Download");
    private final Drive storage = new Drive("F", STORAGE);

    @Test public void deepestDriveWins() {
        String path = STORAGE+"/Download/My Game/Game.exe";
        assertEquals("D:\\My Game\\Game.exe", UnityPaths.toDOSPath(path, Arrays.asList(downloads, storage)));
        assertEquals("D:\\My Game\\Game.exe", UnityPaths.toDOSPath(path, Arrays.asList(storage, downloads)));
    }

    @Test public void folderWithTheSamePrefixIsNotInsideTheDrive() {
        String path = STORAGE+"/Download2/Game.exe";
        assertNull(UnityPaths.toDOSPath(path, Arrays.asList(downloads)));
        assertEquals("F:\\Download2\\Game.exe", UnityPaths.toDOSPath(path, Arrays.asList(downloads, storage)));
    }

    @Test public void freeLetterSkipsUsedAndSystemDrives() {
        assertEquals("E", UnityPaths.findFreeLetter(Arrays.asList(downloads, storage)));
        List<Drive> drives = new ArrayList<>();
        for (char letter = 'D'; letter <= 'W'; letter++) drives.add(new Drive(String.valueOf(letter), "/"));
        assertNull(UnityPaths.findFreeLetter(drives));
    }

    /** Applies the same parsing as the Shortcut constructor. */
    @Test public void execLineRoundTrip() {
        for (String path : new String[]{"D:\\Game.exe", "D:\\My Game\\My Game.exe", "F:\\내 게임\\a  b\\게임.exe", "D:\\Red wine Game\\new.exe", "D:\\[v1.0] A=B\\1.exe"}) {
            String exec = "wine "+UnityPaths.escapeForExec(path);
            assertEquals(path, StringUtils.unescapeDOSPath(exec.substring(exec.lastIndexOf("wine ") + 4)));
        }
    }
}
