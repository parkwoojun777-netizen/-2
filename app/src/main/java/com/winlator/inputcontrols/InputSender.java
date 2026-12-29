package com.winlator.inputcontrols;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.winlator.xserver.Pointer;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Passes the presses of buttons on the screen on to the programs. A game which draws only a few pictures per second does
 * not notice a key that is let go before it has looked at it, so every press lasts for a minimum time.
 */
public class InputSender {
    public static final short MIN_PRESS_MILLISECONDS = 100;
    private final XServer xServer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Mouse buttons and keys that are pressed, with the time of the press. */
    private final HashMap<Enum<?>, Long> pressTimes = new HashMap<>();
    private final HashMap<Enum<?>, Runnable> pendingReleases = new HashMap<>();

    public InputSender(XServer xServer) {
        this.xServer = xServer;
    }

    public void press(Pointer.Button button) {
        pressInput(button);
    }

    public void press(XKeycode keycode) {
        pressInput(keycode);
    }

    public void release(Pointer.Button button) {
        releaseInput(button);
    }

    public void release(XKeycode keycode) {
        releaseInput(keycode);
    }

    /** The mouse wheel has no state, each step is one press. */
    public void click(Pointer.Button button) {
        xServer.injectPointerButtonPress(button);
        xServer.injectPointerButtonRelease(button);
    }

    /** Lets go of all buttons and keys at once, for example before the buttons on the screen are exchanged. */
    public void releaseAll() {
        for (Enum<?> input : new ArrayList<>(pressTimes.keySet())) {
            releaseInput(input);
            finishRelease(input);
        }
    }

    /** The cursor must not move on while the program still thinks that the button is pressed. */
    public void finishReleases() {
        for (Enum<?> input : new ArrayList<>(pendingReleases.keySet())) finishRelease(input);
    }

    private void finishRelease(Enum<?> input) {
        Runnable pendingRelease = pendingReleases.get(input);
        if (pendingRelease == null) return;
        handler.removeCallbacks(pendingRelease);
        pendingRelease.run();
    }

    /** False as soon as the user has let go of the button, also if the program does not know it yet. */
    public boolean isHeld(Pointer.Button button) {
        return pressTimes.containsKey(button) && !pendingReleases.containsKey(button);
    }

    private void pressInput(Enum<?> input) {
        // Two quick presses have to stay two.
        finishRelease(input);
        if (pressTimes.containsKey(input)) return;
        pressTimes.put(input, SystemClock.uptimeMillis());
        inject(input, true);
    }

    private void releaseInput(final Enum<?> input) {
        Long pressTime = pressTimes.get(input);
        if (pressTime == null || pendingReleases.containsKey(input)) return;

        Runnable release = () -> {
            pendingReleases.remove(input);
            pressTimes.remove(input);
            inject(input, false);
        };

        long remainingTime = pressTime + MIN_PRESS_MILLISECONDS - SystemClock.uptimeMillis();
        if (remainingTime > 0) {
            pendingReleases.put(input, release);
            handler.postDelayed(release, remainingTime);
        }
        else release.run();
    }

    private void inject(Enum<?> input, boolean pressed) {
        if (input instanceof Pointer.Button) {
            if (pressed) {
                xServer.injectPointerButtonPress((Pointer.Button)input);
            }
            else xServer.injectPointerButtonRelease((Pointer.Button)input);
        }
        else if (pressed) {
            xServer.injectKeyPress((XKeycode)input);
        }
        else xServer.injectKeyRelease((XKeycode)input);
    }
}
