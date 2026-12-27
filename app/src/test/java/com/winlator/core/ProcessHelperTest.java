package com.winlator.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Scanner;

public class ProcessHelperTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private int ownPid;

    @Before
    public void setUp() throws Exception {
        assumeTrue((new File("/proc/self/stat")).isFile());
        try (Scanner scanner = new Scanner(new File("/proc/self/stat"))) {
            ownPid = scanner.nextInt();
        }
    }

    /** Starts "sleep" under another name and returns its process ID. */
    private Process startAs(String name) throws Exception {
        File link = new File(folder.getRoot(), name);
        Files.createSymbolicLink(link.toPath(), Paths.get("/bin/sleep"));
        return (new ProcessBuilder(link.getPath(), "60")).start();
    }

    private static int getPid(Process process) throws Exception {
        return ((Number)Process.class.getMethod("pid").invoke(process)).intValue();
    }

    private static void waitForState(int pid, ProcessHelper.PState state) throws Exception {
        for (int i = 0; i < 100 && ProcessHelper.getProcess(pid).state != state; i++) Thread.sleep(20);
        assertEquals(state, ProcessHelper.getProcess(pid).state);
    }

    @Test
    public void readsNamesWithSpacesAndParentheses() throws Exception {
        Process child = startAs("My Game (x).exe");
        try {
            waitForState(getPid(child), ProcessHelper.PState.SLEEPING);
            ProcessHelper.PStat process = ProcessHelper.getProcess(getPid(child));
            assertEquals(getPid(child), process.pid);
            assertEquals(ownPid, process.parentPID);
            assertEquals("My Game (x).ex", process.shortName.substring(0, 14));
            assertEquals("My Game (x).exe", process.name);
            assertTrue(process.guestProcess);
        }
        finally {
            child.destroyForcibly().waitFor();
        }
    }

    @Test
    public void findsProcessesOfWine() throws Exception {
        Process server = startAs("wineserver");
        Process other = startAs("box");
        try {
            waitForState(getPid(server), ProcessHelper.PState.SLEEPING);
            waitForState(getPid(other), ProcessHelper.PState.SLEEPING);
            boolean serverFound = false;
            for (ProcessHelper.PStat process : ProcessHelper.getGuestProcesses()) {
                serverFound |= process.pid == getPid(server) && process.name.equals("wineserver");
                assertFalse(process.pid == getPid(other));
            }
            assertTrue(serverFound);
        }
        finally {
            server.destroyForcibly().waitFor();
            other.destroyForcibly().waitFor();
        }
    }

    @Test
    public void tellsWhetherAProcessIsRunning() throws Exception {
        Process child = startAs("wine");
        int pid = getPid(child);
        assertTrue(ProcessHelper.isRunning(pid));
        child.destroyForcibly().waitFor();
        assertFalse(ProcessHelper.isRunning(pid));
        assertNull(ProcessHelper.getProcess(pid));
    }
}
