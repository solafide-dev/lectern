package com.lectern.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The Sola Fide mark: five rays in a diamond, one of them lit. Drawn here so it follows the page's colours. */
@SuppressLint("ViewConstructor")
final class SolaFide extends View {
    private static final float[][] DIM = {{41.3f, 67, 20.6f, 55}, {45, 63.3f, 32, 40.8f}, {55, 63.3f, 68, 40.8f}, {58.7f, 67, 79.4f, 55}};
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Style style;

    SolaFide(Context context, Style style) {
        super(context);
        this.style = style;
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onDraw(Canvas c) {
        c.scale(getWidth() / 100f, getHeight() / 100f);
        pen.setColor(style.ink);
        diamond(c, 4, 2);
        diamond(c, 14, .8f);
        pen.setStrokeWidth(2.6f);
        pen.setColor(style.quiet);
        pen.setAlpha(130);
        for (float[] r : DIM) c.drawLine(r[0], r[1], r[2], r[3], pen);
        pen.setColor(style.accent);
        c.drawLine(50, 62, 50, 24, pen);
    }

    private void diamond(Canvas c, float in, float wide) {
        Path p = new Path();
        p.moveTo(50, in);
        p.lineTo(100 - in, 50);
        p.lineTo(50, 100 - in);
        p.lineTo(in, 50);
        p.close();
        pen.setStrokeWidth(wide);
        c.drawPath(p, pen);
    }
}
