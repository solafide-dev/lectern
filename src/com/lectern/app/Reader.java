package com.lectern.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ListView;

/** The scrolling text of one book. */
final class Reader extends ListView {
    interface Moved { void to(int chapter); }
    interface Next { void book(); }

    private Page page;
    private int shownChapter;
    private final Lines lines = new Lines();

    Reader(Context context, Moved moved, Next next) {
        super(context);
        setDivider(null);
        setSelector(new ColorDrawable(0));
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        // With focus, a list picks its own position after a key press.
        setFocusable(false);
        setAdapter(lines);
        setOnItemClickListener((l, v, i, id) -> { if (page.lines[i].charAt(0) == 'N') next.book(); });
        setOnScrollListener(new OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) {}
            @Override public void onScroll(AbsListView v, int first, int count, int total) {
                if (page == null || count == 0) return;
                int c = chapter();
                if (c != shownChapter) moved.to(shownChapter = c);
            }
        });
    }

    void show(Page next, int chapter, int verse) {
        if (page != null) page.stop();
        page = next;
        shownChapter = 0;
        setBackgroundColor(next.style.paper);
        setCacheColorHint(0);
        setAdapter(lines);
        go(chapter, verse);
        next.prepare(next.lineOf(chapter));
    }

    void go(int chapter, int verse) {
        int[] at = page.find(chapter, verse);
        int down = at[1] == 0 ? 0 : page.offset(at[0], at[1]) + page.above(at[0]) - page.style.dp(12);
        smoothScrollBy(0, 0);
        setSelectionFromTop(at[0], -down);
    }

    Page page() { return page; }

    int chapter() {
        int i = getFirstVisiblePosition();
        View v = getChildAt(0);
        // A chapter counts as current once it reaches the top of the screen.
        if (v != null && v.getBottom() < page.style.dp(40) && i + 1 < page.lines.length) i++;
        return page.chapters[Math.min(i, page.chapters.length - 1)];
    }

    /** The first verse on the screen, for coming back to the same place. */
    int verse() {
        int first = getFirstVisiblePosition(), chapter = chapter(), best = 1;
        for (int i = page.lineOf(chapter); i < page.lines.length && page.chapters[i] == chapter; i++) {
            String l = page.lines[i];
            for (int v = l.indexOf(1); v >= 0; v = l.indexOf(1, v + 1)) {
                View row = getChildAt(i - first);
                if (i >= first && (row == null || row.getTop() + page.above(i) + page.offset(i, v) >= 0)) return i == first || best == 1 && i > first ? Page.number(l, v) : best;
                best = Page.number(l, v);
            }
        }
        return best;
    }

    private final class Lines extends BaseAdapter {
        @Override public int getCount() { return page == null ? 0 : page.lines.length; }
        @Override public Object getItem(int i) { return page.lines[i]; }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            Line line = old == null ? new Line(getContext()) : (Line) old;
            line.set(page, i);
            return line;
        }
    }

    private static final class Line extends View {
        private Page page;
        private int index;
        private final android.graphics.Paint rule = new android.graphics.Paint();

        Line(Context context) { super(context); }

        void set(Page page, int index) {
            this.page = page;
            this.index = index;
            setContentDescription(com.lectern.core.BookText.plain(page.lines[index].substring(1)));
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), page.above(index) + page.layout(index).getHeight() + page.below(index));
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.translate((getWidth() - page.width) / 2f + page.left(index), page.above(index));
            page.layout(index).draw(canvas);
            if (page.bookTitle(index)) {
                Style s = page.style;
                rule.setColor(s.accent);
                float y = page.layout(index).getHeight() + s.dp(20);
                canvas.drawRect(page.width / 2f - s.dp(20), y, page.width / 2f + s.dp(20), y + Math.max(1, s.dp(1.5f)), rule);
            }
        }
    }
}
