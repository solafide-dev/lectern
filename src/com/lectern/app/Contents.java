package com.lectern.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * The books of one Testament, with the chosen book open to its chapters. One view draws it
 * all, so the list appears at once however many rows it has.
 */
@SuppressLint("ViewConstructor")
final class Contents extends View {
    interface Picked { void chapter(int book, int chapter); }
    interface Count { int of(int book); }

    private final Style style;
    private final int first, last, row, cell, side;
    private final int hereBook, hereChapter;
    private final Count count;
    private final Picked picked;
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG), number = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int open, chapters, columns = 7;
    private float downX, downY;

    Contents(Context context, Style style, int first, int last, int hereBook, int hereChapter, Count count, Picked picked) {
        super(context);
        this.style = style;
        this.first = first;
        this.last = last;
        this.hereBook = hereBook;
        this.hereChapter = hereChapter;
        this.count = count;
        this.picked = picked;
        row = style.dp(60);
        cell = style.dp(62);
        side = style.dp(24);
        name.setTypeface(style.serif());
        name.setTextSize(23 * style.density);
        number.setTypeface(Typeface.SANS_SERIF);
        number.setTextSize(20 * style.density);
        number.setTextAlign(Paint.Align.CENTER);
        if (hereBook >= first && hereBook <= last) { open = hereBook; chapters = count.of(open); }
        setOnClickListener(v -> tap());
    }

    private int gridHeight() { return open == 0 ? 0 : (chapters + columns - 1) / columns * cell + style.dp(14); }

    /** Where a book's row begins. */
    int top(int book) { return (book - first) * row + (open != 0 && book > open ? gridHeight() : 0); }

    int open() { return open; }

    @Override protected void onMeasure(int w, int h) {
        int wide = MeasureSpec.getSize(w);
        columns = Math.max(4, Math.min(10, (wide - side) / style.dp(84)));
        setMeasuredDimension(wide, (last - first + 1) * row + gridHeight());
    }

    @Override protected void onDraw(Canvas c) {
        float drop = (name.descent() + name.ascent()) / 2, small = (number.descent() + number.ascent()) / 2;
        for (int b = first; b <= last; b++) {
            int y = top(b);
            if (b == open) {
                fill.setColor(style.card);
                box.set(0, y, getWidth(), y + row + gridHeight() - style.dp(2));
                c.drawRoundRect(box, style.dp(16), style.dp(16), fill);
            }
            name.setColor(b == open ? style.accent : style.ink);
            c.drawText(com.lectern.core.Books.name(b), side, y + row / 2f - drop, name);
        }
        if (open == 0) return;
        float wide = (getWidth() - side) / (float) columns;
        for (int i = 0; i < chapters; i++) {
            float x = side / 2f + (i % columns + .5f) * wide, y = top(open) + row + (i / columns + .5f) * cell;
            boolean here = open == hereBook && i + 1 == hereChapter;
            if (here) {
                fill.setColor(style.accent);
                c.drawCircle(x, y, cell * .43f, fill);
            }
            number.setColor(here ? style.paper : style.ink);
            c.drawText("" + (i + 1), x, y - small, number);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        downX = e.getX();
        downY = e.getY();
        return super.onTouchEvent(e);
    }

    private void tap() {
        if (open != 0) {
            float y = downY - top(open) - row;
            if (y >= 0 && y < gridHeight()) {
                int i = (int) (y / cell) * columns + Math.max(0, Math.min(columns - 1, (int) ((downX - side / 2f) * columns / (getWidth() - side))));
                if (i < chapters) picked.chapter(open, i + 1);
                return;
            }
        }
        for (int b = first; b <= last; b++) {
            if (downY < top(b) || downY >= top(b) + row) continue;
            int before = top(b);
            if (b == open) { open = 0; }
            else {
                int n = count.of(b);
                if (n <= 1) { picked.chapter(b, 1); return; }
                open = b;
                chapters = n;
            }
            requestLayout();
            invalidate();
            // Closing a book above moves this one; keep it under the finger.
            int moved = top(b) - before;
            if (moved != 0 && getParent() instanceof View) post(() -> ((View) getParent()).scrollBy(0, moved));
            return;
        }
    }
}
