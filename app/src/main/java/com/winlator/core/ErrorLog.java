package com.winlator.core;

import android.util.Log;

import java.util.ArrayDeque;

/** Remembers the last unexpected errors, so that the user can send them if a game does not start. */
public abstract class ErrorLog {
    private static final int MAX_ENTRIES = 8;
    private static final int MAX_STACK_DEPTH = 6;
    private static final ArrayDeque<String> entries = new ArrayDeque<>();

    public static void add(String context, Throwable error) {
        Log.w("UniRun", context, error);

        StringBuilder entry = new StringBuilder(context);
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            entry.append(": ").append(cause);
            StackTraceElement[] stackTrace = cause.getStackTrace();
            for (int i = 0; i < Math.min(stackTrace.length, MAX_STACK_DEPTH); i++) {
                entry.append(" < ").append(stackTrace[i].getFileName()).append(':').append(stackTrace[i].getLineNumber());
            }
        }
        add(entry.toString());
    }

    public static void add(String entry) {
        synchronized (entries) {
            // The same error can happen again and again.
            if (entry.equals(entries.peekLast())) return;
            if (entries.size() == MAX_ENTRIES) entries.removeFirst();
            entries.addLast(entry);
        }
    }

    public static String[] getEntries() {
        synchronized (entries) {
            return entries.toArray(new String[0]);
        }
    }

    public static void clear() {
        synchronized (entries) {
            entries.clear();
        }
    }
}
