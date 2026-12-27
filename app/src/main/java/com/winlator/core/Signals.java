package com.winlator.core;

/** What android.os.Process does not offer for signals. */
abstract class Signals {
    static {
        System.loadLibrary("winlator");
    }

    /**
     * Sets if the current thread and the processes that it starts from now on ignore the signal for the moment.
     * Returns the old state.
     */
    static native boolean setBlocked(int signal, boolean blocked);

    /** If a signal is sent to a process, any of its threads can receive it. */
    static native void sendToMainThread(int pid, int signal);
}
