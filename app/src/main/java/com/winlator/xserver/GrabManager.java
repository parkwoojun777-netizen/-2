package com.winlator.xserver;

import com.winlator.core.Bitmask;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.PointerWindowEvent;

public class GrabManager implements WindowManager.OnWindowModificationListener {
    private Window window;
    private Window confineWindow;
    private boolean ownerEvents;
    private boolean releaseWithButtons;
    private EventListener eventListener;
    private final XServer xServer;

    public GrabManager(XServer xServer) {
        this.xServer = xServer;
        xServer.windowManager.addOnWindowModificationListener(this);
    }

    @Override
    public void onUnmapWindow(Window unmappedWindow) {
        // It can also be another window, for example a tooltip, which has nothing to do with the grab.
        if (isHidden(window) || isHidden(confineWindow)) deactivatePointerGrab();
    }

    private static boolean isHidden(Window window) {
        return window != null && window.getMapState() != Window.MapState.VIEWABLE;
    }

    public Window getWindow() {
        return window;
    }

    /** The pointer cannot leave this window during the grab. Programs lock the pointer with a window of a single pixel. */
    public Window getConfineWindow() {
        return confineWindow;
    }

    public boolean isOwnerEvents() {
        return ownerEvents;
    }

    public boolean isReleaseWithButtons() {
        return releaseWithButtons;
    }

    public EventListener getEventListener() {
        return eventListener;
    }

    public XClient getClient() {
        return eventListener != null ? eventListener.client : null;
    }

    public void deactivatePointerGrab() {
        if (window != null) {
            xServer.inputDeviceManager.sendEnterLeaveNotify(window, xServer.inputDeviceManager.getPointWindow(), PointerWindowEvent.Mode.UNGRAB);
            window = null;
            eventListener = null;
            if (confineWindow != null) xServer.resetWarpCount();
            confineWindow = null;
        }
    }

    private void activatePointerGrab(Window window, Window confineWindow, EventListener eventListener, boolean ownerEvents, boolean releaseWithButtons) {
        this.confineWindow = confineWindow;
        if (confineWindow != null) xServer.pointer.confineTo(confineWindow);
        if (this.window == null) {
            xServer.inputDeviceManager.sendEnterLeaveNotify(xServer.inputDeviceManager.getPointWindow(), window, PointerWindowEvent.Mode.GRAB);
        }
        this.window = window;
        this.releaseWithButtons = releaseWithButtons;
        this.ownerEvents = ownerEvents;
        this.eventListener = eventListener;
    }

    public void activatePointerGrab(Window window, Window confineWindow, boolean ownerEvents, Bitmask eventMask, XClient client) {
        activatePointerGrab(window, confineWindow, new EventListener(client, eventMask), ownerEvents, false);
    }

    public void activatePointerGrab(Window window) {
        EventListener eventListener = window.getButtonPressListener();
        activatePointerGrab(window, null, eventListener, eventListener.isInterestedIn(Event.OWNER_GRAB_BUTTON), true);
    }
}
