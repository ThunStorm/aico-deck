package local.vibeconsole.pro8;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

final class RailIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String symbol;

    RailIcon(Context context, String symbol, int color) {
        super(context);
        this.symbol = symbol;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / 28f, getHeight() / 28f);
        switch (symbol) {
            case "home":
            case "mijia":
                path(canvas, 4, 13, 14, 4, 24, 13, 24, 24, 17, 24, 17, 17, 11, 17, 11, 24, 4, 24, 4, 13);
                break;
            case "music":
                path(canvas, 11, 21, 11, 7, 23, 4, 23, 18);
                path(canvas, 11, 10, 23, 7);
                canvas.drawOval(new RectF(4, 18, 11, 24), paint);
                canvas.drawOval(new RectF(16, 15, 23, 21), paint);
                break;
            case "files":
                path(canvas, 3, 8, 12, 8, 15, 11, 25, 11, 25, 23, 3, 23, 3, 8);
                break;
            case "settings":
                canvas.drawCircle(14, 14, 7, paint);
                canvas.drawCircle(14, 14, 2.4f, paint);
                for (int point = 0; point < 8; point++) {
                    canvas.save();
                    canvas.rotate(point * 45, 14, 14);
                    canvas.drawLine(14, 4, 14, 7, paint);
                    canvas.restore();
                }
                break;
            case "apps":
                for (int x : new int[]{4, 16}) {
                    for (int y : new int[]{4, 16}) {
                        canvas.drawRoundRect(x, y, x + 8, y + 8, 2, 2, paint);
                    }
                }
                break;
            default:
                canvas.drawLine(6, 14, 22, 14, paint);
                canvas.drawLine(14, 6, 14, 22, paint);
        }
        canvas.restore();
    }

    private void path(Canvas canvas, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int index = 2; index < points.length; index += 2) {
            path.lineTo(points[index], points[index + 1]);
        }
        canvas.drawPath(path, paint);
    }
}
