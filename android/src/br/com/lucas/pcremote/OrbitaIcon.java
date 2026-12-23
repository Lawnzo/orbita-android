package br.com.lucas.pcremote;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Small, consistent line icons without font or network dependencies. */
final class OrbitaIcon extends Drawable {
    private final String kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    OrbitaIcon(String kind, int color) {
        this.kind = kind;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        if (kind.equals("orbit")) {
            canvas.drawCircle(12, 12, 7, paint);
            canvas.rotate(-35, 12, 12);
            canvas.drawOval(new RectF(1, 8, 23, 16), paint);
        } else if (kind.equals("tools")) {
            Path path = new Path();
            path.moveTo(14, 3); path.lineTo(13, 7); path.lineTo(17, 10);
            path.lineTo(21, 8); path.cubicTo(23, 14, 17, 17, 14, 14);
            path.lineTo(6, 22); path.lineTo(2, 18); path.lineTo(10, 10);
            path.cubicTo(7, 5, 11, 1, 14, 3);
            canvas.drawPath(path, paint);
        } else if (kind.equals("log")) {
            for (int y = 5; y <= 19; y += 7) {
                canvas.drawPoint(3, y, paint);
                canvas.drawLine(8, y, 21, y, paint);
            }
        } else if (kind.equals("settings")) {
            canvas.drawCircle(12, 12, 6, paint);
            canvas.drawCircle(12, 12, 2, paint);
            for (int i = 0; i < 8; i++) {
                canvas.drawLine(12, 3, 12, 5, paint);
                canvas.rotate(45, 12, 12);
            }
        } else if (kind.equals("connection")) {
            canvas.drawCircle(12, 4, 2, paint);
            canvas.drawCircle(4, 19, 2, paint);
            canvas.drawCircle(20, 19, 2, paint);
            canvas.drawLine(12, 6, 12, 12, paint);
            canvas.drawLine(12, 12, 5, 17, paint);
            canvas.drawLine(12, 12, 19, 17, paint);
        } else {
            canvas.drawRoundRect(new RectF(2, 3, 22, 17), 1.5f, 1.5f, paint);
            canvas.drawLine(12, 17, 12, 21, paint);
            canvas.drawLine(7, 21, 17, 21, paint);
            if (kind.equals("displays")) {
                canvas.drawLine(6, 1, 23, 1, paint);
                canvas.drawLine(23, 1, 23, 13, paint);
            }
        }
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
