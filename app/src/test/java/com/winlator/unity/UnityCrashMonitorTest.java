package com.winlator.unity;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

import static org.junit.Assert.*;

public class UnityCrashMonitorTest {
    private static final long START_TIME = 2000000;
    @Rule public final TemporaryFolder userDir = new TemporaryFolder();
    private final StringBuilder longText = new StringBuilder();
    private File logFile;
    private UnityCrashMonitor monitor;

    @Before public void setUp() {
        logFile = getLogFile("게임");
        monitor = new UnityCrashMonitor(userDir.getRoot(), START_TIME, () -> {});
        for (int i = 0; i < 30000; i++) longText.append("Loaded scene 1 of the game, a line of a very long log.\n");
    }

    private File getLogFile(String product) {
        File file = new File(userDir.getRoot(), "AppData/LocalLow/회사/"+product+"/Player.log");
        file.getParentFile().mkdirs();
        return file;
    }

    private void append(String text) throws IOException {
        Files.write(logFile.toPath(), text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    @Test public void crash() throws IOException {
        assertFalse(monitor.hasCrashed());
        append("Mono path[0] = 'C:/game'\nInitialize engine version: 6000.6.9f1\n");
        assertFalse(monitor.hasCrashed());
        append("Crash!!!\n");
        assertFalse(monitor.hasCrashed());
        append("  ERROR: SymGetSearchPath, GetLastError: 'Invalid handle.'\nSymInit: Symbol-SearchPath: ''\n");
        assertTrue(monitor.hasCrashed());
        assertTrue(monitor.hasCrashed());
    }

    @Test public void crashInLongLogWithWindowsLineEnds() throws IOException {
        append("start\n"+longText);
        assertFalse(monitor.hasCrashed());
        append(longText+"\r\nCrash!!!\r\nSymInit: Symbol-SearchPath: ''\r\n"+longText);
        assertTrue(monitor.hasCrashed());
    }

    @Test public void linesThatAreWrittenInParts() throws IOException {
        for (char letter : "start\nCrash!!!\nSymInit".toCharArray()) {
            append(String.valueOf(letter));
            assertFalse(monitor.hasCrashed());
        }
        append(":");
        assertTrue(monitor.hasCrashed());
    }

    @Test public void messagesOfTheGame() throws IOException {
        append("start\nThe car says: Crash!!!\nCrash!!!\nSymInitialize\n SymInit: ok\nSymInit\n");
        assertFalse(monitor.hasCrashed());
        // The lines count only in this order.
        logFile.delete();
        append("start\nSymInit: ok\n");
        assertFalse(monitor.hasCrashed());
        append("Crash!!!\nend\n");
        assertFalse(monitor.hasCrashed());
    }

    @Test public void gameThatStartsItselfAgain() throws IOException {
        append("start\n"+longText+"Crash!!!\n");
        assertFalse(monitor.hasCrashed());
        logFile.delete();
        append("start\nSymInit: this is not behind the other line\n");
        assertFalse(monitor.hasCrashed());
        append("Crash!!!\nSymInit:\n");
        assertTrue(monitor.hasCrashed());
    }

    @Test public void logsOfOtherGames() throws IOException {
        append("start\nCrash!!!\nSymInit:\n");
        assertTrue(logFile.setLastModified(START_TIME - 1000));
        assertFalse(monitor.hasCrashed());
        logFile = getLogFile("Other");
        append("start\n");
        assertFalse(monitor.hasCrashed());
        append("Crash!!!\nSymInit:\n");
        assertTrue(monitor.hasCrashed());
    }
}
