package cz.smoker.diary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** An engraved landscape, clipped to the upper-right corner of the daily card. */
final class DayArtwork extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ridge = new Path();

    DayArtwork(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth() / 140f, getHeight() / 120f);
        canvas.save();
        canvas.translate(getWidth() - 140 * s, 0);
        canvas.scale(s, s);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(Ui.SURFACE);
        canvas.drawCircle(104, 32, 14, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.05f);
        for (int i = 0; i < 11; i++) {
            ridge.reset();
            float y = 48 + i * 4.6f;
            ridge.moveTo(6 - i * 2.7f, y + 44 + i * 1.7f);
            ridge.cubicTo(32, y + 40, 30 + i * 0.7f, y + 6, 63, y + 7);
            ridge.cubicTo(96, y + 7, 111, y + 21, 149, y - 22);
            ink.setColor(0xff987746);
            canvas.drawPath(ridge, ink);
        }
        canvas.restore();
    }
}
