package com.winlator.core;

import android.os.SystemClock;

/**
 * Notices when the start of a program does not go on. The Windows programs and the servers of the app wait for each
 * other without a time limit, so otherwise the user would wait forever.
 */
public class StartMonitor {
    private static final int INTERVAL = 2000;
    /** Some parts of Wine give up after 60 seconds without an answer and then go on, so this must be longer. */
    static final int MAX_IDLE_INTERVALS = 35;
    /** The programs may have just stopped waiting for something. */
    private static final int RECENT_INTERVALS = 5;
    /**
     * In units of 10 ms and on average, because even the programs of a start that hangs do a little now and then. They
     * use about one percent of a CPU, but at least one whole CPU as long as the start goes on.
     */
    private static final int MIN_CPU_TICKS = 10;
    /** Windows itself starts in less than a minute, even on slow devices. */
    static final int MAX_WINDOWS_INTERVALS = 120;
    private final Callback<String> onStartHangs;
    private final long[] workDone = new long[MAX_IDLE_INTERVALS];
    private int workIntervals = 0;
    private int windowsIntervals = 0;
    private long lastCpuTicks = 0;
    private boolean windowsStarted = false;
    private volatile int maxWindowsIntervals = MAX_WINDOWS_INTERVALS;
    private volatile boolean running = false;
    private volatile boolean suspended = false;

    /** The callback gets the reason. It is called only once, and not on the main thread. */
    public StartMonitor(Callback<String> onStartHangs) {
        this.onStartHangs = onStartHangs;
    }

    /** Slow settings need more time. */
    public void setSlow(boolean slow) {
        maxWindowsIntervals = slow ? MAX_WINDOWS_INTERVALS * 2 : MAX_WINDOWS_INTERVALS;
    }

    public void start() {
        running = true;
        Thread thread = new Thread(this::run, "StartMonitor");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
    }

    /** The time does not count while the programs are suspended. */
    public void setSuspended(boolean suspended) {
        this.suspended = suspended;
    }

    /** From now on the user waits for the first window of the program. */
    public synchronized void onWindowsStarted() {
        windowsStarted = true;
        workIntervals = 0;
    }

    private void run() {
        while (running) {
            // The time that the device sleeps or that Android freezes the app does not count, because it only makes
            // this interval longer.
            SystemClock.sleep(INTERVAL);
            if (!running || suspended) continue;

            String reason = addInterval(ProcessHelper.getGuestCpuTicks());
            if (reason != null && running) {
                running = false;
                onStartHangs.call(reason);
            }
        }
    }

    /** Returns null as long as the start goes on. */
    synchronized String addInterval(long cpuTicks) {
        // The app can still be preparing files as long as there is no process.
        if (cpuTicks > 0 || lastCpuTicks > 0) {
            // The sum gets smaller when a process has ended, which is a sign of life as well.
            workDone[workIntervals++ % MAX_IDLE_INTERVALS] = Math.abs(cpuTicks - lastCpuTicks);
            lastCpuTicks = cpuTicks;

            if (isIdle(MAX_IDLE_INTERVALS) && isIdle(RECENT_INTERVALS)) {
                return "idle for "+MAX_IDLE_INTERVALS * INTERVAL / 1000+" s";
            }
        }

        if (!windowsStarted && ++windowsIntervals >= maxWindowsIntervals) {
            return "no Windows after "+maxWindowsIntervals * INTERVAL / 1000+" s";
        }
        return null;
    }

    private boolean isIdle(int intervals) {
        if (workIntervals < intervals) return false;
        long sum = 0;
        for (int i = 1; i <= intervals; i++) sum += workDone[(workIntervals - i) % MAX_IDLE_INTERVALS];
        return sum < (long)intervals * MIN_CPU_TICKS;
    }
}
