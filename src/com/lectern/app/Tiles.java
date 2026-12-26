package com.lectern.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** A grid of labels drawn by one view, so that 66 books or 150 chapters open at once. */
@SuppressLint("ViewConstructor")
final class Tiles extends View {
    interface Picked { void tile(int index); }

    private final String[] labels;
    private final int columns, rowHeight, current;
    private final Style style;
    private final Picked picked;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), box = new Paint();
    private int pressed = -1;

    Tiles(Context context, Style style, String[] labels, int columns, int rowDp, float textDp, int current, Picked picked) {
        super(context);
        this.style = style;
        this.labels = labels;
        this.columns = columns;
        this.rowHeight = style.dp(rowDp);
        this.current = current;
        this.picked = picked;
        text.setTextSize(textDp * style.density);
        text.setTextAlign(Paint.Align.CENTER);
        setOnClickListener(v -> { if (pressed >= 0) picked.tile(pressed); });
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (labels.length + columns - 1) / columns * rowHeight);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth() / (float) columns, gap = style.dp(3), edge = Math.max(1, style.dp(1)), drop = (text.descent() + text.ascent()) / 2;
        for (int i = 0; i < labels.length; i++) {
            float x = i % columns * w, y = i / columns * rowHeight;
            boolean here = i == current, down = i == pressed && isPressed();
            box.setColor(here ? style.accent : style.line);
            c.drawRect(x + gap, y + gap, x + w - gap, y + rowHeight - gap, box);
            box.setColor(down ? style.press : style.bar);
            c.drawRect(x + gap + edge, y + gap + edge, x + w - gap - edge, y + rowHeight - gap - edge, box);
            text.setColor(here ? style.accent : style.ink);
            text.setTextScaleX(1);
            float wide = text.measureText(labels[i]), room = w - gap * 4;
            if (wide > room) text.setTextScaleX(room / wide);
            c.drawText(labels[i], x + w / 2, y + rowHeight / 2f - drop, text);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            int i = (int) (e.getY() / rowHeight) * columns + Math.min(columns - 1, (int) (e.getX() * columns / getWidth()));
            pressed = i >= 0 && i < labels.length ? i : -1;
        }
        boolean handled = super.onTouchEvent(e);
        invalidate();
        return handled;
    }
}
