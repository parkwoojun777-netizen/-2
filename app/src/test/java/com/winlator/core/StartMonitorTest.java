package com.winlator.core;

import org.junit.Test;

import static org.junit.Assert.*;

public class StartMonitorTest {
    private final StartMonitor monitor = new StartMonitor((reason) -> fail("not called by addInterval()"));
    private long cpuTicks = 0;

    /** Returns the number of the interval that has noticed the end, or 0. */
    private int run(int intervals, int ticksPerInterval) {
        for (int i = 1; i <= intervals; i++) {
            if (monitor.addInterval(cpuTicks += ticksPerInterval) != null) return i;
        }
        return 0;
    }

    @Test public void programsThatWorkAreNotDisturbed() {
        assertEquals(0, run(60, 200));
        monitor.onWindowsStarted();
        // The first start of a big game can take very long on a slow device.
        assertEquals(0, run(5000, 190));
    }

    @Test public void waitingForAMinuteIsNormal() {
        assertEquals(0, run(10, 100));
        assertEquals(0, run(31, 1));
        assertEquals(0, run(10, 100));
        monitor.onWindowsStarted();
        assertEquals(0, run(31, 1));
        assertEquals(0, run(100, 50));
    }

    /** The idle processes of Wine still use a little of the CPU. */
    @Test public void stoppedStartIsNoticed() {
        assertEquals(0, run(12, 200));
        int interval = run(StartMonitor.MAX_WINDOWS_INTERVALS, 5);
        assertTrue(interval > 31 && interval <= StartMonitor.MAX_IDLE_INTERVALS);

        monitor.onWindowsStarted();
        assertEquals(StartMonitor.MAX_IDLE_INTERVALS, run(1000, 5));
    }

    @Test public void shortWorkDoesNotHideAStop() {
        int interval = 0;
        for (int i = 0; i < 10 && interval == 0; i++) {
            interval = run(14, 2);
            if (interval == 0) interval = run(1, 48);
            else interval += i * 15;
        }
        assertEquals(StartMonitor.MAX_IDLE_INTERVALS, interval);
    }

    @Test public void endOfAProcessIsWork() {
        assertEquals(0, run(20, 100));
        assertEquals(0, run(StartMonitor.MAX_IDLE_INTERVALS - 5, 1));
        cpuTicks -= 900;
        assertEquals(0, run(StartMonitor.MAX_IDLE_INTERVALS, 1));
        assertEquals(1, run(1, 1));
    }

    /** Preparing the files is done by the app itself. */
    @Test public void idleTimeStartsWithTheFirstProcess() {
        assertEquals(0, run(StartMonitor.MAX_WINDOWS_INTERVALS - 1, 0));
        assertEquals(1, run(1, 0));
    }

    @Test public void windowsMustStartInTime() {
        assertEquals(StartMonitor.MAX_WINDOWS_INTERVALS, run(1000, 200));
    }

    @Test public void slowSettingsGetMoreTime() {
        monitor.setSlow(true);
        assertEquals(StartMonitor.MAX_WINDOWS_INTERVALS * 2, run(1000, 200));
    }
}
