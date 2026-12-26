package com.lectern.app;

import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.StyleSpan;
import com.lectern.core.BookText;
import com.lectern.core.Books;

/**
 * One book, ready to draw. Measuring text is the slow part of showing it, so a
 * background thread lays lines out ahead of the reader, nearest first.
 */
final class Page {
    final int book;
    final String[] lines;
    final int[] chapters;
    final Style style;
    final int width;
    private final StaticLayout[] layouts;
    private volatile boolean stopped;

    Page(int book, String text, Style style, int width) {
        this.book = book;
        this.style = style;
        this.width = width;
        lines = text.split("\n");
        chapters = new int[lines.length];
        layouts = new StaticLayout[lines.length];
        int c = 1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].charAt(0) == 'C') c = Integer.parseInt(lines[i].substring(1));
            chapters[i] = c;
        }
    }

    void prepare(int from) {
        Thread t = new Thread(() -> {
            for (int d = 0; d < lines.length && !stopped; d++) {
                if (from + d < lines.length) layout(from + d);
                if (d > 0 && from - d >= 0) layout(from - d);
            }
        }, "layout");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    void stop() { stopped = true; }

    int lastChapter() { return chapters[chapters.length - 1]; }

    /** The line where a chapter starts, or the nearest one that exists. */
    int lineOf(int chapter) {
        for (int i = 0; i < chapters.length; i++) if (chapters[i] >= chapter) return i;
        return 0;
    }

    /** {line, pixels down to the verse}. */
    int[] find(int chapter, int verse) {
        int start = lineOf(chapter);
        if (verse <= 1) return new int[] {start, 0};
        int best = start, at = 0;
        for (int i = start; i < lines.length && chapters[i] == chapters[start]; i++) {
            String l = lines[i];
            for (int v = l.indexOf(BookText.VERSE); v >= 0; v = l.indexOf(BookText.VERSE, v + 1)) {
                if (number(l, v) > verse) return new int[] {best, at};
                best = i;
                at = v;
            }
        }
        return new int[] {best, at};
    }

    static int number(String line, int mark) {
        int n = 0;
        for (int i = mark + 1; i < line.length() && Character.isDigit(line.charAt(i)); i++) n = n * 10 + line.charAt(i) - '0';
        return n;
    }

    /** Turns a character position in a stored line into pixels from the top of its layout. */
    int offset(int line, int stored) {
        if (stored <= 1) return 0;
        int shown = 0;
        String l = lines[line];
        for (int i = 1; i < stored; i++) {
            char c = l.charAt(i);
            if (c == BookText.VERSE_END || c > '\u0006') shown++;
        }
        StaticLayout s = layout(line);
        return s.getLineTop(s.getLineForOffset(Math.min(shown, s.getText().length())));
    }

    int left(int i) {
        char k = lines[i].charAt(0);
        return k == '1' ? style.dp(20) : k == '2' ? style.dp(44) : k == '3' ? style.dp(64) : 0;
    }

    int above(int i) {
        switch (lines[i].charAt(0)) {
            case 'C': return style.dp(i == 0 ? 20 : 44);
            case 'H': return style.dp(20);
            case 'D': return style.dp(6);
            case 'P': case 'M': return style.dp(5);
            case '-': return 0;
            default: return style.dp(1);
        }
    }

    int below(int i) {
        char k = lines[i].charAt(0);
        return style.dp(k == 'C' ? 8 : k == 'H' ? 5 : k == 'D' ? 6 : k == 'P' || k == 'M' ? 5 : 1);
    }

    StaticLayout layout(int i) {
        synchronized (layouts) {
            if (layouts[i] != null) return layouts[i];
        }
        StaticLayout made = make(i);
        synchronized (layouts) {
            if (layouts[i] == null) layouts[i] = made;
            return layouts[i];
        }
    }

    private StaticLayout make(int i) {
        String line = lines[i];
        char kind = line.charAt(0);
        CharSequence text;
        TextPaint paint = style.body;
        if (kind == 'C') {
            paint = style.chapter;
            text = i == 0 || chapters[i] == 1 ? Books.chapter(book, chapters[i]) : "" + chapters[i];
        } else if (kind == 'H') {
            paint = style.heading;
            text = line.substring(1);
        } else if (kind == 'D') {
            paint = style.title;
            text = line.substring(1);
        } else if (kind == '-') {
            text = "";
        } else {
            text = body(line, kind == 'P');
        }
        int w = Math.max(1, width - left(i));
        // Layouts keep the paint they are given, and spans write to a scratch copy, so sharing it is safe.
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, w)
            .setLineSpacing(0, kind == 'C' || kind == 'H' ? 1f : 1.22f)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build();
    }

    private CharSequence body(String line, boolean paragraph) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        int number = 0, italic = -1, red = -1;
        int run = 1;
        for (int i = 1; i <= line.length(); i++) {
            char c = i < line.length() ? line.charAt(i) : BookText.RED_END;
            if (c > '\u0006') continue;
            b.append(line, run, i);
            run = i + 1;
            boolean end = i == line.length();
            if (c == BookText.VERSE) number = b.length();
            else if (c == BookText.VERSE_END) {
                b.append('\u00a0');
                b.setSpan(new Number(style.accent), number, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (c == BookText.ITALIC) italic = b.length();
            else if (c == BookText.RED) red = b.length();
            if ((c == BookText.ITALIC_END || end) && italic >= 0) {
                if (b.length() > italic) b.setSpan(new StyleSpan(Typeface.ITALIC), italic, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                italic = -1;
            }
            if ((c == BookText.RED_END || end) && red >= 0) {
                if (b.length() > red) b.setSpan(new ForegroundColorSpan(style.red), red, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                red = -1;
            }
        }
        return b;
    }

    /** A verse number: small and raised, without pushing its line taller. */
    private static final class Number extends MetricAffectingSpan {
        private final int color;
        Number(int color) { this.color = color; }
        @Override public void updateMeasureState(TextPaint p) { set(p); }
        @Override public void updateDrawState(TextPaint p) { set(p); p.setColor(color); }
        private void set(TextPaint p) {
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.baselineShift -= (int) (p.getTextSize() * .3f);
            p.setTextSize(p.getTextSize() * .58f);
        }
    }
}
