package com.winlator.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.core.AppUtils;
import com.winlator.inputcontrols.InputSender;
import com.winlator.math.Mathf;
import com.winlator.math.XForm;
import com.winlator.renderer.ViewTransformation;
import com.winlator.winhandler.MouseEventFlags;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XServer;

/**
 * Turns touches into the mouse of the programs. A finger either clicks right where it touches the picture, or moves the
 * cursor like on the touchpad of a laptop, which is also what happens while a game holds the cursor to turn the view.
 */
public class TouchpadView extends View implements View.OnCapturedPointerListener {
    private static final byte MAX_FINGERS = 10;
    private static final short MAX_TWO_FINGERS_SCROLL_DISTANCE = 350;
    /** A step of the mouse wheel on the screen of the programs. */
    private static final byte SCROLL_STEP = 50;
    public static final byte MAX_TAP_TRAVEL_DISTANCE = 10;
    public static final short MAX_TAP_MILLISECONDS = 200;
    private static final short MAX_FINGER_TAP_MILLISECONDS = 300;
    /** Until then a second finger can still follow, and the game can see the cursor over a button before it is pressed. */
    private static final short PRESS_DELAY_MILLISECONDS = 70;
    private static final short DOUBLE_TAP_MILLISECONDS = 500;
    public static final float CURSOR_ACCELERATION = 1.5f;
    public static final byte CURSOR_ACCELERATION_THRESHOLD = 6;
    /** The pen of Samsung devices sends these instead of the four actions from ACTION_DOWN on while its button is held. */
    private static final short PEN_BUTTON_ACTION_DOWN = 211;
    private static final short PEN_BUTTON_ACTION_CANCEL = 214;
    private enum Gesture {NONE, MOVE_CURSOR, TOUCH, IGNORE}
    private final Finger[] fingers = new Finger[MAX_FINGERS];
    private byte numFingers = 0;
    private byte maxFingers = 0;
    private Gesture gesture = Gesture.NONE;
    private float sensitivity = 1.0f;
    private boolean mouseAcceleration = false;
    private float mouseAccelerationAmount = CURSOR_ACCELERATION;
    private Finger mouseMoveFinger = null;
    private boolean directTouch = false;
    /** Will press the button in a moment, or has pressed it. */
    private Finger buttonFinger;
    private boolean buttonPressed = false;
    private Pointer.Button button = Pointer.Button.BUTTON_LEFT;
    private final Runnable delayedPress = this::pressButton;
    private long eventTime;
    private Finger lastTap;
    private long lastTapTime;
    private short lastTapPointerX;
    private short lastTapPointerY;
    private float scrollAccum = 0;
    private float zoomAccum = 0;
    private float wheelAccum = 0;
    private float swipeY = 0;
    private boolean scrolling = false;
    private float remainderX = 0;
    private float remainderY = 0;
    private boolean usesAndroidCursor = false;
    private final XServer xServer;
    private final InputSender inputSender;
    /** A finger never stays completely still. */
    private final float tapTravelDistance;
    private Runnable fourFingersTapCallback;
    private final float[] xform = XForm.getInstance();
    private boolean xformFullscreen;
    private final float[] viewOffset = {0, 0, 1};

    public TouchpadView(Context context, XServer xServer, boolean capturePointerOnExternalMouse) {
        super(context);
        this.xServer = xServer;
        inputSender = new InputSender(xServer);
        tapTravelDistance = ViewConfiguration.get(context).getScaledTouchSlop();
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setBackground(createTransparentBackground());
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(capturePointerOnExternalMouse);
        updateXform(AppUtils.getScreenWidth(), AppUtils.getScreenHeight());

        if (capturePointerOnExternalMouse) {
            setOnCapturedPointerListener(this);
            setOnClickListener(view -> {
                if (requestFocus()) requestPointerCapture();
            });
        }
    }

    private static StateListDrawable createTransparentBackground() {
        StateListDrawable stateListDrawable = new StateListDrawable();
        ColorDrawable focusedDrawable = new ColorDrawable(Color.TRANSPARENT);
        ColorDrawable defaultDrawable = new ColorDrawable(Color.TRANSPARENT);

        stateListDrawable.addState(new int[]{android.R.attr.state_focused}, focusedDrawable);
        stateListDrawable.addState(new int[0], defaultDrawable);
        return stateListDrawable;
    }

    public InputSender getInputSender() {
        return inputSender;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateXform(w, h);
    }

    private void updateXform(int outerWidth, int outerHeight) {
        int innerWidth = xServer.screenInfo.width;
        int innerHeight = xServer.screenInfo.height;

        xformFullscreen = xServer.getRenderer().isFullscreen();
        if (!xformFullscreen) {
            ViewTransformation viewTransformation = new ViewTransformation();
            viewTransformation.update(outerWidth, outerHeight, innerWidth, innerHeight);

            float invAspect = 1.0f / viewTransformation.aspect;
            XForm.makeTranslation(xform, -viewTransformation.viewOffsetX, -viewTransformation.viewOffsetY);
            XForm.scale(xform, invAspect, invAspect);
        }
        else XForm.makeScale(xform, (float)innerWidth / outerWidth, (float)innerHeight / outerHeight);
    }

    /** From a place on this view to the one on the screen of the programs. */
    private float[] toScreenPoint(float x, float y) {
        if (xformFullscreen != xServer.getRenderer().isFullscreen()) updateXform(getWidth(), getHeight());
        return XForm.transformPoint(xform, x, y);
    }

    private class Finger {
        private final float startX;
        private final float startY;
        private final float touchX;
        private final float touchY;
        private float x;
        private float y;
        private float lastX;
        private float lastY;
        private boolean moved = false;
        private final long touchTime = eventTime;

        public Finger(float x, float y) {
            touchX = x;
            touchY = y;
            float[] point = toScreenPoint(x, y);
            this.x = startX = lastX = point[0];
            this.y = startY = lastY = point[1];
        }

        public void update(float x, float y) {
            lastX = this.x;
            lastY = this.y;
            float[] point = toScreenPoint(x, y);
            this.x = point[0];
            this.y = point[1];
            if (Mathf.distance(touchX, touchY, x, y) >= tapTravelDistance) moved = true;
        }

        private float deltaX() {
            float dx = (x - lastX) * sensitivity;
            return Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD ? dx * CURSOR_ACCELERATION : dx;
        }

        private float deltaY() {
            float dy = (y - lastY) * sensitivity;
            return Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD ? dy * CURSOR_ACCELERATION : dy;
        }

        private boolean isTap() {
            return !moved && eventTime - touchTime < MAX_FINGER_TAP_MILLISECONDS;
        }
    }

    /** The action of a touch, also for the pen of Samsung devices. */
    public static int getTouchAction(MotionEvent event) {
        int action = event.getActionMasked();
        return isPenButtonAction(action) ? action - PEN_BUTTON_ACTION_DOWN : action;
    }

    private static boolean isPenButtonAction(int action) {
        return action >= PEN_BUTTON_ACTION_DOWN && action <= PEN_BUTTON_ACTION_CANCEL;
    }

    private static boolean isPenButtonPressed(MotionEvent event) {
        return isPenButtonAction(event.getActionMasked()) || (event.getButtonState() & (MotionEvent.BUTTON_STYLUS_PRIMARY | MotionEvent.BUTTON_SECONDARY)) != 0;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = getTouchAction(event);
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            onMouseMove(event);
            return true;
        }
        eventTime = event.getEventTime();

        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                cancelGesture();
                // Continues like for the other fingers.
            case MotionEvent.ACTION_POINTER_DOWN:
                if (pointerId >= MAX_FINGERS || fingers[pointerId] != null) break;
                fingers[pointerId] = new Finger(event.getX(actionIndex), event.getY(actionIndex));
                numFingers++;
                if (numFingers > maxFingers) maxFingers = numFingers;
                handleFingerDown(fingers[pointerId], isPenButtonPressed(event));
                break;
            case MotionEvent.ACTION_MOVE:
                for (byte i = 0; i < MAX_FINGERS; i++) {
                    if (fingers[i] == null) continue;
                    int pointerIndex = event.findPointerIndex(i);
                    if (pointerIndex >= 0) {
                        fingers[i].update(event.getX(pointerIndex), event.getY(pointerIndex));
                    }
                    else removeFinger(i);
                }
                handleFingersMove();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (pointerId >= MAX_FINGERS || fingers[pointerId] == null) break;
                fingers[pointerId].update(event.getX(actionIndex), event.getY(actionIndex));
                handleFingerUp(fingers[pointerId]);
                removeFinger(pointerId);
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                break;
        }

        return true;
    }

    private void removeFinger(int pointerId) {
        if (fingers[pointerId] == buttonFinger) releaseButton();
        fingers[pointerId] = null;
        numFingers--;
        if (numFingers == 0) resetGesture();
    }

    private void cancelGesture() {
        releaseButton();
        for (byte i = 0; i < MAX_FINGERS; i++) fingers[i] = null;
        numFingers = 0;
        resetGesture();
    }

    private void resetGesture() {
        gesture = Gesture.NONE;
        maxFingers = 0;
        scrolling = false;
        scrollAccum = 0;
        zoomAccum = 0;
    }

    private Gesture chooseGesture(Finger finger) {
        // With one finger on a button for the mouse, the other one moves the mouse meanwhile.
        if (!directTouch || isPointerLocked() || inputSender.isHeld(Pointer.Button.BUTTON_LEFT) ||
            inputSender.isHeld(Pointer.Button.BUTTON_RIGHT) || inputSender.isHeld(Pointer.Button.BUTTON_MIDDLE)) return Gesture.MOVE_CURSOR;

        // The bars next to the picture do not belong to the game.
        float tolerance = xServer.screenInfo.width * 0.02f;
        boolean insidePicture = finger.x >= -tolerance && finger.x < xServer.screenInfo.width + tolerance &&
                                finger.y >= -tolerance && finger.y < xServer.screenInfo.height + tolerance;
        return insidePicture ? Gesture.TOUCH : Gesture.IGNORE;
    }

    private void handleFingerDown(Finger finger, boolean penButtonPressed) {
        if (numFingers == 1) {
            if (gesture == Gesture.NONE) gesture = chooseGesture(finger);
            if (gesture == Gesture.TOUCH && maxFingers == 1) {
                xServer.getRenderer().getViewOffset(viewOffset);
                if (!isDoubleTap(finger)) {
                    inputSender.finishReleases();
                    movePointerTo(finger);
                }

                button = penButtonPressed ? Pointer.Button.BUTTON_RIGHT : Pointer.Button.BUTTON_LEFT;
                buttonFinger = finger;
                postDelayed(delayedPress, PRESS_DELAY_MILLISECONDS);
            }
        }
        else if (gesture == Gesture.TOUCH && buttonFinger != null && buttonFinger.isTap()) releaseButton();
    }

    /** The second one of two quick taps never hits exactly the same place, which a double click needs. */
    private boolean isDoubleTap(Finger finger) {
        return lastTap != null && eventTime - lastTapTime < DOUBLE_TAP_MILLISECONDS &&
               Mathf.distance(lastTap.touchX, lastTap.touchY, finger.touchX, finger.touchY) < tapTravelDistance * 2 &&
               xServer.pointer.getX() == lastTapPointerX && xServer.pointer.getY() == lastTapPointerY;
    }

    private void handleFingersMove() {
        if (gesture == Gesture.TOUCH && buttonFinger != null) {
            if (!buttonPressed && buttonFinger.moved) pressButton();
            if (buttonPressed) {
                // Many games hold the cursor only while a button is pressed.
                if (isPointerLocked()) {
                    movePointerBy(buttonFinger);
                }
                else if (buttonFinger.moved) movePointerTo(buttonFinger);
            }
        }
        else if (numFingers == 2 && gesture != Gesture.IGNORE) {
            handleTwoFingersMove();
        }
        else if (numFingers == 1 && gesture == Gesture.MOVE_CURSOR && !scrolling) movePointerBy(findFinger(null));
    }

    private void handleTwoFingersMove() {
        Finger finger1 = findFinger(null);
        Finger finger2 = findFinger(finger1);

        if (!scrolling && buttonFinger == null) {
            if (gesture == Gesture.MOVE_CURSOR) {
                final float resolutionScale = 1000.0f / Math.min(xServer.screenInfo.width, xServer.screenInfo.height);
                scrolling = Mathf.distance(finger1.x, finger1.y, finger2.x, finger2.y) * resolutionScale < MAX_TWO_FINGERS_SCROLL_DISTANCE;

                // One finger holds the button, the other one moves the cursor.
                if (!scrolling && finger1.moved != finger2.moved) {
                    button = Pointer.Button.BUTTON_LEFT;
                    buttonFinger = finger1.moved ? finger1 : finger2;
                    pressButton();
                }
            }
            else scrolling = finger1.moved || finger2.moved;
        }

        if (scrolling) {
            scrollAccum += ((finger1.y - finger1.lastY) + (finger2.y - finger2.lastY)) * 0.5f;
            if (gesture == Gesture.TOUCH) {
                zoomAccum += Mathf.distance(finger1.x, finger1.y, finger2.x, finger2.y) -
                             Mathf.distance(finger1.lastX, finger1.lastY, finger2.lastX, finger2.lastY);
            }
            scrollAccum = scroll(scrollAccum, SCROLL_STEP);
            zoomAccum = scroll(zoomAccum, SCROLL_STEP);
        }
        else if (buttonFinger != null) {
            movePointerBy(finger1);
            movePointerBy(finger2);
        }
    }

    private void handleFingerUp(Finger finger) {
        switch (numFingers) {
            case 1:
                if (gesture == Gesture.TOUCH && finger == buttonFinger) {
                    if (!finger.moved) {
                        lastTap = finger;
                        lastTapTime = eventTime;
                        lastTapPointerX = xServer.pointer.getX();
                        lastTapPointerY = xServer.pointer.getY();
                    }
                    if (!buttonPressed) pressButton();
                }
                else if (gesture == Gesture.MOVE_CURSOR && maxFingers == 1 && finger.isTap()) click(Pointer.Button.BUTTON_LEFT);
                break;
            case 2:
                // On a touchpad, one finger can also stay where it is while the other one taps.
                boolean tapped = finger.isTap() && (gesture == Gesture.MOVE_CURSOR || findFinger(finger).isTap());
                if (tapped && maxFingers == 2 && gesture != Gesture.IGNORE && !scrolling && !buttonPressed) click(Pointer.Button.BUTTON_RIGHT);
                break;
            case 4:
                if (fourFingersTapCallback != null) {
                    for (Finger other : fingers) if (other != null && !other.isTap()) return;
                    fourFingersTapCallback.run();
                }
                break;
        }
    }

    public void mouseMove(float x, float y, int action) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mouseMoveFinger = new Finger(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mouseMoveFinger != null) {
                    mouseMoveFinger.update(x, y);
                    movePointerBy(mouseMoveFinger);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mouseMoveFinger = null;
                break;
        }
    }

    private Finger findFinger(Finger except) {
        for (Finger finger : fingers) if (finger != null && finger != except) return finger;
        return null;
    }

    private boolean isPointerLocked() {
        return xServer.isRelativeMouseMovement() || xServer.isPointerLocked();
    }

    private void movePointerTo(Finger finger) {
        if (!isEnabled()) return;
        // The magnifier and the keyboard move the picture.
        int x = Mathf.clamp((int)((finger.x + viewOffset[0]) / viewOffset[2]), 0, xServer.screenInfo.width - 1);
        int y = Mathf.clamp((int)((finger.y + viewOffset[1]) / viewOffset[2]), 0, xServer.screenInfo.height - 1);
        if (x != xServer.pointer.getX() || y != xServer.pointer.getY()) xServer.injectPointerMove(x, y);
    }

    private void movePointerBy(Finger finger) {
        movePointerBy(finger.deltaX(), finger.deltaY());
    }

    private void movePointerBy(float deltaX, float deltaY) {
        if (!isEnabled()) return;
        remainderX += deltaX;
        remainderY += deltaY;
        int dx = (int)remainderX;
        int dy = (int)remainderY;
        if (dx == 0 && dy == 0) return;
        remainderX -= dx;
        remainderY -= dy;

        if (xServer.isRelativeMouseMovement()) {
            xServer.getWinHandler().mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
        }
        else xServer.injectPointerMoveDelta(dx, dy);
    }

    /** Turns the wheel by as many steps as the value contains, and returns what is left of it. */
    private float scroll(float value, float step) {
        for (; value >= step; value -= step) if (isEnabled()) inputSender.click(Pointer.Button.BUTTON_SCROLL_UP);
        for (; value <= -step; value += step) if (isEnabled()) inputSender.click(Pointer.Button.BUTTON_SCROLL_DOWN);
        return value;
    }

    private void click(Pointer.Button button) {
        // It would let go of the button that another finger holds on the screen.
        if (!isEnabled() || inputSender.isHeld(button)) return;
        inputSender.press(button);
        inputSender.release(button);
    }

    private void pressButton() {
        removeCallbacks(delayedPress);
        if (buttonFinger == null || buttonPressed || !isEnabled()) return;
        buttonPressed = true;
        inputSender.press(button);
    }

    private void releaseButton() {
        removeCallbacks(delayedPress);
        if (buttonPressed) inputSender.release(button);
        buttonPressed = false;
        buttonFinger = null;
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    public void setMouseAcceleration(boolean mouseAcceleration) {
        this.mouseAcceleration = mouseAcceleration;
    }

    public void setMouseAccelerationAmount(float mouseAccelerationAmount) {
        this.mouseAccelerationAmount = mouseAccelerationAmount;
    }

    public void setFourFingersTapCallback(Runnable fourFingersTapCallback) {
        this.fourFingersTapCallback = fourFingersTapCallback;
    }

    public boolean isDirectTouch() {
        return directTouch;
    }

    /** Whether a finger clicks where it touches the picture, or moves the cursor like on the touchpad of a laptop. */
    public void setDirectTouch(boolean directTouch) {
        this.directTouch = directTouch;
    }

    /** False if Android moves the cursor of a touchpad, see {@link #onCapturedPointer}. */
    public boolean isPointerCaptureUseful() {
        return !usesAndroidCursor;
    }

    private static Pointer.Button getPointerButton(int actionButton) {
        switch (actionButton) {
            case MotionEvent.BUTTON_PRIMARY:
                return Pointer.Button.BUTTON_LEFT;
            case MotionEvent.BUTTON_SECONDARY:
                return Pointer.Button.BUTTON_RIGHT;
            case MotionEvent.BUTTON_TERTIARY:
                return Pointer.Button.BUTTON_MIDDLE;
            default:
                return null;
        }
    }

    public boolean onExternalMouseEvent(MotionEvent event) {
        boolean isMouse = event.isFromSource(InputDevice.SOURCE_MOUSE);
        boolean isPen = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS;
        if (!isEnabled() || !(isMouse || isPen)) return false;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                Pointer.Button button = getPointerButton(event.getActionButton());
                if (!isMouse || button == null) return isMouse;
                if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) {
                    inputSender.press(button);
                }
                else inputSender.release(button);
                return true;
            case MotionEvent.ACTION_HOVER_MOVE:
                moveByMouse(event);
                return true;
            case MotionEvent.ACTION_SCROLL:
                wheelAccum = scroll(wheelAccum + event.getAxisValue(MotionEvent.AXIS_VSCROLL), 1.0f);
                return true;
            default:
                return false;
        }
    }

    /** The movement while a button of the mouse is pressed. The buttons themselves are handled by {@link #onExternalMouseEvent}. */
    private void onMouseMove(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeY = event.getY();
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && isEnabled()) {
            // Android passes two fingers on a touchpad on like one that moves over the screen.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.getClassification() == MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE) {
                wheelAccum = scroll(wheelAccum + computeDeltaPoint(0, swipeY, 0, event.getY())[1] / SCROLL_STEP, 1.0f);
                swipeY = event.getY();
            }
            else moveByMouse(event);
        }
    }

    private void moveByMouse(MotionEvent event) {
        if (isPointerLocked()) {
            // The arrow of Android stops at the edge of the screen, but this still tells how far the mouse has moved.
            float dx = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X);
            float dy = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y);
            for (int i = 0; i < event.getHistorySize(); i++) {
                dx += event.getHistoricalAxisValue(MotionEvent.AXIS_RELATIVE_X, i);
                dy += event.getHistoricalAxisValue(MotionEvent.AXIS_RELATIVE_Y, i);
            }

            float[] delta = computeDeltaPoint(0, 0, dx, dy);
            movePointerBy(delta[0], delta[1]);
        }
        else {
            float[] point = toScreenPoint(event.getX(), event.getY());
            xServer.injectPointerMove((int)point[0], (int)point[1]);
        }
    }

    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) {
        final float[] result = {0, 0};

        XForm.transformPoint(xform, lastX, lastY, result);
        lastX = result[0];
        lastY = result[1];

        XForm.transformPoint(xform, x, y, result);
        x = result[0];
        y = result[1];

        result[0] = x - lastX;
        result[1] = y - lastY;
        return result;
    }

    @Override
    public boolean onCapturedPointer(View view, MotionEvent event) {
        if (event.isFromSource(InputDevice.SOURCE_TOUCHPAD)) {
            // The app would get the bare fingers on a touchpad. Android turns them into movements and clicks by itself.
            usesAndroidCursor = true;
            view.releasePointerCapture();
            setPointerIcon(PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_NULL));
            return true;
        }

        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            float dx = event.getX();
            for (int i = 0; i < event.getHistorySize(); i++) dx += event.getHistoricalX(i);
            dx *= sensitivity;
            if (mouseAcceleration && Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) dx *= mouseAccelerationAmount;

            float dy = event.getY();
            for (int i = 0; i < event.getHistorySize(); i++) dy += event.getHistoricalY(i);
            dy *= sensitivity;
            if (mouseAcceleration && Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) dy *= mouseAccelerationAmount;

            xServer.injectPointerMoveDelta(Mathf.roundPoint(dx), Mathf.roundPoint(dy));
            return true;
        }
        else {
            event.setSource(event.getSource() | InputDevice.SOURCE_MOUSE);
            return onExternalMouseEvent(event);
        }
    }
}
