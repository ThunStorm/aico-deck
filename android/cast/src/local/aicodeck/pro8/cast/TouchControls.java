package local.aicodeck.pro8.cast;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

final class TouchControls implements View.OnTouchListener {
    interface Sender { void send(int action, float x, float y, int dx, int dy); }

    static final int TAP = 1, RIGHT = 2, DOWN = 3, MOVE = 4, UP = 5, SCROLL = 6, CANCEL = 7;
    static final int RELEASE_ALL = 8, REL_MOVE = 9, REL_TAP = 10, REL_RIGHT = 11,
        REL_MIDDLE = 12, REL_DOUBLE = 13, REL_DOWN = 14, REL_UP = 15, REL_SCROLL = 16;
    static final int DIRECT = 0, TRACKPAD = 1, MOUSE = 2;
    private static final int IDLE = 0, PENDING = 1, DRAG = 2, WHEEL = 3, CONSUMED = 4, TWO = 5, VIEW = 6;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CastViewport viewport;
    private final Sender sender;
    private final int slop;
    private final Runnable longPress, viewportChanged;

    private boolean enabled;
    private int mode, inputMode;
    private float sensitivity = 1, wheelSpeed = 1;
    private int wheelDirection = 1;
    private boolean locked;
    private float distance;
    private int firstPointer, secondPointer;
    private float travelX, travelY, moveX, moveY;
    private float startX, startY, x, y, midpointX, midpointY, scrollX, scrollY;

    TouchControls(View view, CastViewport viewport, Sender sender, Runnable viewportChanged) {
        this.viewport = viewport;
        this.sender = sender;
        this.viewportChanged = viewportChanged;
        slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        longPress = () -> {
            if (mode == PENDING && enabled) {
                if (inputMode == DIRECT) send(RIGHT, startX, startY);
                if (inputMode == TRACKPAD) relative(REL_RIGHT, 0, 0);
                mode = CONSUMED;
            }
        };
    }

    void settings(int nextMode, float speed, float scrollSpeed, boolean reverse) {
        reset(true);
        inputMode = nextMode;
        sensitivity = speed;
        wheelSpeed = scrollSpeed;
        wheelDirection = reverse ? -1 : 1;
    }

    boolean locked() { return locked; }
    boolean gesturing() { return mode != IDLE; }

    void mouseButton(int action) {
        if (!enabled || inputMode != MOUSE) return;
        if (action == REL_DOWN || action == REL_UP) locked = action == REL_DOWN;
        relative(action, 0, 0);
    }

    private void relative(int action, int dx, int dy) { sender.send(action, 0, 0, dx, dy); }

    void setEnabled(boolean next) {
        if (enabled && !next) reset(true);
        enabled = next;
    }

    void reset(boolean notify) {
        handler.removeCallbacks(longPress);
        if (notify && mode == DRAG && inputMode == DIRECT) send(CANCEL, x, y);
        if (locked) {
            if (notify) relative(REL_UP, 0, 0);
            locked = false;
        }
        mode = IDLE;
    }

    @Override public boolean onTouch(View ignored, MotionEvent event) {

        x = event.getX();
        y = event.getY();
        if (!viewport.contains(x, y) || (event.getPointerCount() == 2 &&
            !viewport.contains(event.getX(1), event.getY(1)))) {
            reset(true);
            mode = CONSUMED;
            return event.getActionMasked() != MotionEvent.ACTION_DOWN;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handler.removeCallbacks(longPress);
                startX = moveX = x;
                startY = moveY = y;
                travelX = travelY = 0;
                mode = PENDING;
                if (enabled && inputMode != MOUSE) handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (mode == IDLE || mode == CONSUMED) break;
                if (event.getPointerCount() != 2) {
                    reset(true);
                    mode = CONSUMED;
                    break;
                }
                boolean wasLocked = locked;
                reset(true);
                if (wasLocked) {
                    mode = CONSUMED;
                    break;
                }
                mode = TWO;
                firstPointer = event.getPointerId(0);
                secondPointer = event.getPointerId(1);
                distance = distance(event, 0, 1);
                midpointX = (event.getX(0) + event.getX(1)) / 2;
                midpointY = (event.getY(0) + event.getY(1)) / 2;
                scrollX = scrollY = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                if (enabled && mode == PENDING && Math.hypot(x - startX, y - startY) > slop) {
                    handler.removeCallbacks(longPress);
                    if (inputMode == DIRECT) send(DOWN, startX, startY);
                    mode = DRAG;
                }
                if (mode == DRAG) {
                    if (inputMode == DIRECT) {
                        send(MOVE, x, y);
                    } else {
                        travelX += (x - moveX) * sensitivity;
                        travelY += (y - moveY) * sensitivity;
                        int dx = (int) travelX, dy = (int) travelY;
                        if (dx != 0 || dy != 0) relative(REL_MOVE, dx, dy);
                        travelX -= dx;
                        travelY -= dy;
                        moveX = x;
                        moveY = y;
                    }
                }
                if (mode == TWO || mode == WHEEL || mode == VIEW) moveTwo(event);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                reset(true);
                mode = CONSUMED;
                break;
            case MotionEvent.ACTION_UP:
                if (enabled && mode == PENDING && inputMode == DIRECT) send(TAP, x, y);
                if (enabled && mode == PENDING && inputMode == TRACKPAD) relative(REL_TAP, 0, 0);
                if (mode == DRAG && inputMode == DIRECT) send(UP, x, y);
                handler.removeCallbacks(longPress);
                mode = IDLE;
                break;
            case MotionEvent.ACTION_CANCEL:
                reset(true);
                break;
            default:
                break;
        }
        return true;
    }

    private static float distance(MotionEvent event, int a, int b) {
        return (float) Math.hypot(event.getX(a)-event.getX(b), event.getY(a)-event.getY(b));
    }

    private void moveTwo(MotionEvent event) {
        int a = event.findPointerIndex(firstPointer), b = event.findPointerIndex(secondPointer);
        if (a < 0 || b < 0 || event.getPointerCount() != 2) {
            reset(true);
            mode = CONSUMED;
            return;
        }
        float mx = (event.getX(a) + event.getX(b)) / 2;
        float my = (event.getY(a) + event.getY(b)) / 2;
        float spread = distance(event, a, b);
        if (mode == TWO) {
            float scaleDelta = Math.abs(spread-distance);
            float translation = (float) Math.hypot(mx-midpointX, my-midpointY);
            if (Math.max(scaleDelta, translation) < slop) return;
            mode = scaleDelta >= translation || viewport.zoomed() ? VIEW : WHEEL;
        }
        if (mode == VIEW) {
            viewport.move(midpointX, midpointY, mx, my, distance < 1 ? 1 : spread/distance);
            viewportChanged.run();
        } else if (enabled) {
            scrollX += (mx - midpointX) * wheelSpeed * wheelDirection;
            scrollY += (my - midpointY) * wheelSpeed * wheelDirection;
            int dx = (int) scrollX, dy = (int) scrollY;
            if (dx != 0 || dy != 0) {
                if (inputMode == DIRECT) sender.send(SCROLL, viewport.x(mx), viewport.y(my), dx, dy);
                else relative(REL_SCROLL, dx, dy);
                scrollX -= dx;
                scrollY -= dy;
            }
        }
        distance = spread;
        midpointX = mx;
        midpointY = my;
    }

    private void send(int action, float px, float py) {
        sender.send(action, viewport.x(px), viewport.y(py), 0, 0);
    }
}
