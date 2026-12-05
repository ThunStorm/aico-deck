package local.aicodeck.pro8.cast;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** An independently owned pointer gesture in the mouse-shaped overlay. */
final class CastMousePanel extends View {
    interface Actions {
        void relative(int action, int dx, int dy);
        void relocate(float x, float y);
    }

    private static final int LEFT=1, RIGHT=2, WHEEL=3, MOVE_FLOAT=4, POINTER=5;
    private final Actions actions;
    private final int slop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final RectF bounds = new RectF();
    private int pointer = -1, zone;
    private boolean moved, holding;
    private float x, y, originX, originY, floatX, floatY, pendingX, pendingY;
    private float pointerSpeed = 1, scrollSpeed = 1;
    private int scrollDirection = 1;

    CastMousePanel(Context context, Actions actions) {
        super(context);
        this.actions = actions;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription("虚拟鼠标，左键拖拽，滚轮四向滚动，中央把手移动浮窗，下半部分同步移动指针和浮窗");
        setFocusable(true);
    }

    void speeds(float pointerSpeed, float scrollSpeed, boolean reverse) {
        this.pointerSpeed = pointerSpeed;
        this.scrollSpeed = scrollSpeed;
        scrollDirection = reverse ? -1 : 1;
    }

    boolean gesturing() { return pointer >= 0; }

    void cancel() {
        if (holding) actions.relative(TouchControls.REL_UP, 0, 0);
        if (pointer >= 0) invalidate();
        pointer = -1;
        zone = 0;
        holding = false;
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        bounds.set(0.5f, 0.5f, w-0.5f, h-0.5f);
        outline.reset();
        outline.addRoundRect(bounds, w*.28f, w*.28f, Path.Direction.CW);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), split = h * .55f;
        int save = c.save();
        c.clipPath(outline);
        paint.setColor(0xbf153744);
        c.drawRect(bounds, paint);
        if (pointer >= 0) {
            paint.setColor(0xe630777f);
            if (zone == LEFT) c.drawRect(0, 0, w/2, split, paint);
            else if (zone == RIGHT) c.drawRect(w/2, 0, w, split, paint);
            else if (zone == POINTER) c.drawRect(0, split, w, h, paint);
        }
        paint.setStrokeWidth(1f);
        paint.setColor(0xad9dc2cb);
        c.drawLine(0, split, w, split, paint);
        c.drawLine(w/2, 0, w/2, split, paint);
        paint.setColor(zone == WHEEL && pointer >= 0 ? 0xf4407b86 : 0xe629515f);
        c.drawRoundRect(w*.35f, h*.05f, w*.65f, h*.39f, w*.06f, w*.06f, paint);
        paint.setColor(zone == MOVE_FLOAT && pointer >= 0 ? 0xf4407b86 : 0xe629515f);
        c.drawRoundRect(w*.35f, h*.42f, w*.65f, h*.70f, w*.06f, w*.06f, paint);
        paint.setColor(0xad9dc2cb);
        c.drawLine(w*.44f, h*.54f, w*.56f, h*.54f, paint);
        c.drawLine(w*.44f, h*.59f, w*.56f, h*.59f, paint);
        c.restoreToCount(save);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xe498bac6);
        c.drawPath(outline, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancel();
                pointer = event.getPointerId(0);
                float px = event.getX()/getWidth(), py = event.getY()/getHeight();
                boolean center = px >= .35f && px < .65f;
                if (center && py < .40f) zone = WHEEL;
                else if (center && py < .70f) zone = MOVE_FLOAT;
                else if (py >= .55f) zone = POINTER;
                else zone = px < .5f ? LEFT : RIGHT;
                originX = x = event.getRawX(); originY = y = event.getRawY();
                floatX = getX(); floatY = getY();
                pendingX = pendingY = 0;
                moved = false;
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (pointer < 0) break;
                if (event.getPointerCount() != 1 || event.getPointerId(0) != pointer) { cancel(); break; }
                float nowX = event.getRawX(), nowY = event.getRawY();
                if (!moved && Math.hypot(nowX-originX,nowY-originY) < slop) break;
                moved = true;
                if (zone == LEFT || zone == MOVE_FLOAT || zone == POINTER) {
                    actions.relocate(floatX+nowX-originX,floatY+nowY-originY);
                }
                if (zone == LEFT && !holding) {
                    holding = true;
                    actions.relative(TouchControls.REL_DOWN, 0, 0);
                }
                if (zone == LEFT || zone == WHEEL || zone == POINTER) {
                    float factor = zone == WHEEL ? scrollSpeed * scrollDirection : pointerSpeed;
                    pendingX += (nowX-x)*factor;
                    pendingY += (nowY-y)*factor;
                    int dx = (int) pendingX, dy = (int) pendingY;
                    if (dx != 0 || dy != 0) actions.relative(zone == WHEEL ? TouchControls.REL_SCROLL : TouchControls.REL_MOVE, dx, dy);
                    pendingX -= dx;
                    pendingY -= dy;
                }
                x=nowX; y=nowY;
                break;
            case MotionEvent.ACTION_UP:
                if (pointer >= 0 && !moved) {
                    if (zone == LEFT) performClick();
                    if (zone == RIGHT) actions.relative(TouchControls.REL_RIGHT, 0, 0);
                }
                cancel();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancel();
                break;
            default:
                break;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        actions.relative(TouchControls.REL_TAP, 0, 0);
        return true;
    }
}
