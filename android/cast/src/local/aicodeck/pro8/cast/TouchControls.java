package local.aicodeck.pro8.cast;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

final class TouchControls implements View.OnTouchListener {
    interface Sender { void send(int action, float x, float y, int dx, int dy); }

    static final int TAP = 1, RIGHT = 2, DOWN = 3, MOVE = 4, UP = 5, SCROLL = 6, CANCEL = 7;
    private static final int IDLE = 0, PENDING = 1, DRAG = 2, WHEEL = 3, CONSUMED = 4;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CastViewport viewport;
    private final Sender sender;
    private final int slop;
    private final Runnable longPress;

    private boolean enabled;
    private int mode;
    private float startX, startY, x, y, midpointX, midpointY, scrollX, scrollY;

    TouchControls(View view, CastViewport viewport, Sender sender) {
        this.viewport = viewport;
        this.sender = sender;
        slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        longPress = () -> {
            if (mode == PENDING && enabled) {
                send(RIGHT, startX, startY);
                mode = CONSUMED;
            }
        };
    }

    void setEnabled(boolean next) {
        if (enabled && !next) reset(true);
        enabled = next;
    }

    void reset(boolean notify) {
        handler.removeCallbacks(longPress);
        if (notify && mode == DRAG) send(CANCEL, x, y);
        mode = IDLE;
    }

    @Override public boolean onTouch(View ignored, MotionEvent event) {
        if (!enabled) return false;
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
                reset(true);
                startX = x;
                startY = y;
                mode = PENDING;
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (mode == IDLE || mode == CONSUMED) break;
                if (event.getPointerCount() != 2) {
                    reset(true);
                    mode = CONSUMED;
                    break;
                }
                reset(true);
                mode = WHEEL;
                midpointX = (event.getX(0) + event.getX(1)) / 2;
                midpointY = (event.getY(0) + event.getY(1)) / 2;
                scrollX = scrollY = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                if (mode == PENDING && Math.hypot(x - startX, y - startY) > slop) {
                    handler.removeCallbacks(longPress);
                    send(DOWN, startX, startY);
                    mode = DRAG;
                }
                if (mode == DRAG) send(MOVE, x, y);
                if (mode == WHEEL && event.getPointerCount() == 2) {
                    float mx = (event.getX(0) + event.getX(1)) / 2;
                    float my = (event.getY(0) + event.getY(1)) / 2;
                    scrollX += mx - midpointX;
                    scrollY += my - midpointY;
                    int dx = (int) scrollX, dy = (int) scrollY;
                    if (dx != 0 || dy != 0) {
                        sender.send(SCROLL, viewport.x(mx), viewport.y(my), dx, dy);
                        scrollX -= dx;
                        scrollY -= dy;
                    }
                    midpointX = mx;
                    midpointY = my;
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                reset(true);
                mode = CONSUMED;
                break;
            case MotionEvent.ACTION_UP:
                if (mode == PENDING) send(TAP, x, y);
                if (mode == DRAG) send(UP, x, y);
                reset(false);
                break;
            case MotionEvent.ACTION_CANCEL:
                reset(true);
                break;
            default:
                break;
        }
        return true;
    }

    private void send(int action, float px, float py) {
        sender.send(action, viewport.x(px), viewport.y(py), 0, 0);
    }
}
