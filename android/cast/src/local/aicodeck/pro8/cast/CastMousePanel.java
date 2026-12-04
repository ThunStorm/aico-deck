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

    private static final int LEFT=1, RIGHT=2, WHEEL=3, MOVE_FLOAT=4;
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
        setContentDescription("虚拟鼠标，左键拖拽，滚轮四向滚动，下半部分移动浮窗");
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
            else if (zone == MOVE_FLOAT) c.drawRect(0, split, w, h, paint);
        }
        paint.setStrokeWidth(1f);
        paint.setColor(0xad9dc2cb);
        c.drawLine(0, split, w, split, paint);
        c.drawLine(w/2, 0, w/2, split, paint);
        paint.setColor(zone == WHEEL && pointer >= 0 ? 0xf4407b86 : 0xe629515f);
        c.drawRoundRect(w*.35f, h*.05f, w*.65f, h*.39f, w*.06f, w*.06f, paint);
        label(c, "左", w*.24f, h*.31f, w*.10f);
        label(c, "右", w*.76f, h*.31f, w*.10f);
        label(c, "↕↔", w*.50f, h*.25f, w*.11f);
        label(c, "═", w*.50f, h*.53f, w*.11f);
        label(c, "移浮窗", w*.50f, h*.79f, w*.085f);
        c.restoreToCount(save);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xe498bac6);
        c.drawPath(outline, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void label(Canvas canvas, String text, float x, float y, float size) {
        paint.setColor(0xffeff7fa);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, x, y, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancel();
                pointer = event.getPointerId(0);
                float px = event.getX()/getWidth(), py = event.getY()/getHeight();
                if (px >= .35f && px < .65f && py < .39f) zone = WHEEL;
                else if (py >= .55f || (px >= .35f && px < .65f && py >= .39f)) zone = MOVE_FLOAT;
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
                if (zone == LEFT || zone == MOVE_FLOAT) {
                    actions.relocate(floatX+nowX-originX,floatY+nowY-originY);
                }
                if (zone == LEFT && !holding) {
                    holding = true;
                    actions.relative(TouchControls.REL_DOWN, 0, 0);
                }
                if (zone == LEFT || zone == WHEEL) {
                    float factor = zone == LEFT ? pointerSpeed : scrollSpeed * scrollDirection;
                    pendingX += (nowX-x)*factor;
                    pendingY += (nowY-y)*factor;
                    int dx = (int) pendingX, dy = (int) pendingY;
                    if (dx != 0 || dy != 0) actions.relative(zone == LEFT ? TouchControls.REL_MOVE : TouchControls.REL_SCROLL, dx, dy);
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
