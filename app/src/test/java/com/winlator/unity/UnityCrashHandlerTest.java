package com.winlator.unity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;

import static org.junit.Assert.*;

public class UnityCrashHandlerTest {
    @Rule public final TemporaryFolder userDir = new TemporaryFolder();

    private File create(String path, long time) throws IOException {
        File file = new File(userDir.getRoot(), "AppData/Local/Temp/"+path);
        file.getParentFile().mkdirs();
        assertTrue(file.createNewFile() && file.setLastModified(time));
        return file;
    }

    @Test public void window() {
        assertTrue(UnityCrashHandler.isWindowClass("unitycrashhandler64.exe"));
        assertTrue(UnityCrashHandler.isWindowClass("UnityCrashHandler32.exe"));
        assertFalse(UnityCrashHandler.isWindowClass("unity game.exe"));
        assertFalse(UnityCrashHandler.isWindowClass(""));
    }

    @Test public void newestDumpOfThisStart() throws IOException {
        assertNull(UnityCrashHandler.findDump(userDir.getRoot(), 0));
        create("Company/Game/Crashes/Crash_2026-12-28_062458898/error.log", 9000000);
        create("Company/Game/Crashes/Crash_2026-12-28_062458898/crash.dmp", 1000000);
        assertNull(UnityCrashHandler.findDump(userDir.getRoot(), 2000000));
        File first = create("Company/Game/Crashes/Crash_2026-12-28_062459000/crash.dmp", 3000000);
        assertEquals(first, UnityCrashHandler.findDump(userDir.getRoot(), 2000000));
        File second = create("Company/Other Game/Crashes/Crash_2026-12-28_062459111/crash.dmp", 4000000);
        assertEquals(second, UnityCrashHandler.findDump(userDir.getRoot(), 2000000));
    }
}
