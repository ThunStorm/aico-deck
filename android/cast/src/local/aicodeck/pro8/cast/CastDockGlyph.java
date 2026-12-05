package local.aicodeck.pro8.cast;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class CastDockGlyph extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private final String key;

    CastDockGlyph(int size, String key) {
        this.size=size;
        this.key=key;
        paint.setColor(0xffedf4f6);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.65f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds=getBounds();
        int save=canvas.save();
        canvas.translate(bounds.left,bounds.top);
        canvas.scale(bounds.width()/24f,bounds.height()/24f);
        switch (key) {
            case "mouse":
                canvas.drawRoundRect(6,3,18,21,6,6,paint);
                canvas.drawLine(12,4,12,10,paint);
                canvas.drawLine(6,10,18,10,paint);
                break;
            case "keyboard":
                canvas.drawRoundRect(2,5,22,19,2,2,paint);
                for (int y=9;y<=13;y+=4) for(int x=6;x<=18;x+=4) canvas.drawPoint(x,y,paint);
                canvas.drawLine(8,16,16,16,paint);
                break;
            case "fit":
                line(canvas,4,9,4,4,9,4);
                line(canvas,15,4,20,4,20,9);
                line(canvas,4,15,4,20,9,20);
                line(canvas,15,20,20,20,20,15);
                break;
            case "mode":
                canvas.drawRoundRect(2,4,16,15,2,2,paint);
                line(canvas,18,8,22,8,22,21,9,21,9,18);
                break;
            case "sound":
            case "sound-off":
                line(canvas,3,9,7,9,12,5,12,19,7,15,3,15,3,9);
                if ("sound-off".equals(key)) {
                    line(canvas, 16, 9, 22, 15);
                    line(canvas, 22, 9, 16, 15);
                } else canvas.drawArc(10,7,20,17,-54,108,false,paint);
                break;
            case "watch":
                canvas.drawOval(3,7,21,17,paint);
                canvas.drawCircle(12,12,2,paint);
                break;
            case "diagnostics":
                line(canvas,2,13,6,13,9,6,13,19,17,13,22,13);
                break;
            case "deck":
                for (int y=4;y<18;y+=10) for(int x=4;x<18;x+=10) {
                    canvas.drawRoundRect(x,y,x+6,y+6,1,1,paint);
                }
                break;
            case "more":
                for (int x=5;x<=19;x+=7) canvas.drawCircle(x,12,.65f,paint);
                break;
            case "hide":
                line(canvas,5,14,12,7,19,14);
                break;
            case "quality":
                canvas.drawRoundRect(3,6,21,18,2,2,paint);
                line(canvas,6,10,6,14);line(canvas,6,12,9,12);line(canvas,9,10,9,14);
                line(canvas,13,10,16,10,18,12,16,14,13,14,13,10);
                break;
            default:
                canvas.drawRoundRect(3,4,21,16,2,2,paint);
                line(canvas,9,20,15,20);line(canvas,12,16,12,20);
        }
        canvas.restoreToCount(save);
    }

    private void line(Canvas canvas, float... xy) {
        Path path=new Path();
        path.moveTo(xy[0],xy[1]);
        for (int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]);
        canvas.drawPath(path,paint);
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int value) { paint.setAlpha(value); }
    @Override public void setColorFilter(ColorFilter value) { paint.setColorFilter(value); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
