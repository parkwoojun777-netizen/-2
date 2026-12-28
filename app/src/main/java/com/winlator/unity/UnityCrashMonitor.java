package com.winlator.unity;

import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Notices from its log that a Unity game has crashed. After that, the crash handler of the engine should show a window,
 * save a dump and end the game, but it can also hang before it has done any of this.
 */
public class UnityCrashMonitor {
    private static final int INTERVAL = 2000;
    private static final int BUFFER_SIZE = 1 << 20;
    /** The beginnings of two lines that the engine writes one after the other. A game could write the first one by itself. */
    private static final String[] MARKERS = {"\n"+UnityPlayerLog.CRASH_LINE, "\nSymInit:"};
    private static final int MAX_MARKER_LENGTH = 9;
    private final File userDir;
    private final long startTime;
    private final Runnable onCrash;
    private File logFile;
    private long position;
    private int foundMarkers;
    private volatile boolean running = false;

    /** Files that are older than the start time in milliseconds do not count. The callback is not called on the main thread. */
    public UnityCrashMonitor(File userDir, long startTime, Runnable onCrash) {
        this.userDir = userDir;
        this.startTime = startTime;
        this.onCrash = onCrash;
    }

    public void start() {
        running = true;
        Thread thread = new Thread(this::run, "UnityCrashMonitor");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
    }

    private void run() {
        while (running) {
            SystemClock.sleep(INTERVAL);
            if (running && hasCrashed()) {
                running = false;
                onCrash.run();
            }
        }
    }

    /** Reads only what the game has written since the last call, because a log can become very long. */
    public synchronized boolean hasCrashed() {
        if (foundMarkers == MARKERS.length) return true;
        File newestFile = UnityPlayerLog.find(userDir, startTime);
        if (newestFile == null) return false;

        try (RandomAccessFile input = new RandomAccessFile(newestFile, "r")) {
            long length = input.length();
            // The game has started itself again, or it is another one.
            if (!newestFile.equals(logFile) || length < position) {
                logFile = newestFile;
                position = 0;
                foundMarkers = 0;
            }

            while (length - position >= MAX_MARKER_LENGTH && foundMarkers < MARKERS.length) {
                byte[] data = new byte[(int)Math.min(length - position, BUFFER_SIZE)];
                input.seek(position);
                input.readFully(data);
                String text = new String(data, StandardCharsets.ISO_8859_1);

                int end = 0;
                for (int index; foundMarkers < MARKERS.length && (index = text.indexOf(MARKERS[foundMarkers], end)) != -1; foundMarkers++) {
                    end = index + MARKERS[foundMarkers].length();
                }
                // The last characters can be the beginning of a marker.
                position += Math.max(end, data.length - MAX_MARKER_LENGTH + 1);
            }
        }
        catch (IOException e) {
            // The game can be replacing the file.
        }
        return foundMarkers == MARKERS.length;
    }
}
