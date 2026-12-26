package com.lectern.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.LeadingMarginSpan;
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
    /** Characters taken off the front of a line to make its large first letter. */
    private final int[] taken;
    private volatile boolean stopped;

    Page(int book, String text, Style style, int width) {
        this.book = book;
        this.style = style;
        this.width = width;
        // The last line leads on to the next book.
        if (book < Books.COUNT) text += "\nN" + Books.name(book + 1);
        lines = text.split("\n");
        chapters = new int[lines.length];
        layouts = new StaticLayout[lines.length];
        taken = new int[lines.length];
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
        shown = Math.max(0, shown - taken[line]);
        return s.getLineTop(s.getLineForOffset(Math.min(shown, s.getText().length())));
    }

    private boolean prose(int i) { return i >= 0 && (lines[i].charAt(0) == 'P' || lines[i].charAt(0) == 'M'); }

    int left(int i) {
        char k = lines[i].charAt(0);
        return k == '1' ? style.dp(20) : k == '2' ? style.dp(44) : k == '3' ? style.dp(64) : 0;
    }

    int above(int i) {
        switch (lines[i].charAt(0)) {
            case 'C': return style.dp(i == 0 ? style.print ? 44 : 28 : style.print ? 60 : 52);
            case 'H': return style.dp(style.print ? 22 : 24);
            case 'D': return style.dp(6);
            case 'P': case 'M': return style.dp(style.print ? prose(i - 1) ? 0 : 6 : 8);
            case 'N': return style.dp(56);
            case '-': return 0;
            default: return style.dp(1);
        }
    }

    int below(int i) {
        switch (lines[i].charAt(0)) {
            case 'C': return style.dp(style.print ? bookTitle(i) ? 44 : 12 : 14);
            case 'H': return style.dp(style.print ? 14 : 8);
            case 'D': return style.dp(10);
            // A layout leaves the room between lines off its last one.
            case 'P': case 'M': return style.between + style.dp(style.print ? 0 : 6);
            case 'N': return style.dp(72);
            default: return style.between;
        }
    }

    /** The first line of a book in the Printed style: its name alone, with a rule beneath. */
    boolean bookTitle(int i) { return i == 0 && style.print && lines[0].charAt(0) == 'C' && chapters[0] == 1 && book != 19; }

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
        boolean centred = false;
        float leading = 1.1f;
        if (kind == 'C') {
            centred = style.print;
            paint = i == 0 ? style.title : style.chapter;
            text = bookTitle(i) ? Books.name(book) : i == 0 || !style.print ? Books.chapter(book, chapters[i]) : "" + chapters[i];
            leading = 1f;
        } else if (kind == 'H') {
            centred = style.print;
            paint = style.heading;
            text = line.substring(1);
        } else if (kind == 'D') {
            centred = style.print;
            paint = style.psalm;
            text = line.substring(1);
        } else if (kind == 'N') {
            centred = style.print;
            paint = style.next;
            text = "Continue to " + line.substring(1) + " \u203a";
        } else if (kind == '-') {
            text = "";
        } else {
            SpannableStringBuilder b = body(line);
            if (style.print) {
                if (opens(i)) large(b, i);
                else if (kind == 'P' && prose(i - 1)) b.setSpan(new LeadingMarginSpan.Standard((int) (paint.getTextSize() * 1.2f), 0), 0, b.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            }
            text = b;
            leading = style.leading;
        }
        int w = Math.max(1, width - left(i));
        // Layouts keep the paint they are given, and spans write to a scratch copy, so sharing it is safe.
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, w)
            .setAlignment(centred ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0, leading)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build();
    }

    /** Whether a line is the first prose of its chapter, and long enough for a large letter. */
    private boolean opens(int i) {
        if (!prose(i) || lines[i].length() * style.body.getTextSize() * .42f < width * 3.4f) return false;
        for (int k = i - 1; k >= 0; k--) {
            char c = lines[k].charAt(0);
            if (c == 'C') return true;
            if (c != 'H' && c != 'D' && c != '-') return false;
        }
        return false;
    }

    /** Takes verse 1's number and first letter off the text and sets the letter three lines tall. */
    private void large(SpannableStringBuilder b, int line) {
        int at = 0;
        if (b.length() > 2 && b.charAt(0) == '1' && b.charAt(1) == '\u00a0') at = 2;
        int end = at;
        while (end < b.length() && end < at + 3 && !Character.isLetter(b.charAt(end))) end++;
        if (at == 0 || !Character.isLetter(b.charAt(end))) return;
        String letter = b.subSequence(at, end + 1).toString();
        b.delete(0, end + 1);
        taken[line] = end + 1;
        b.setSpan(new Large(letter, style), 0, b.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
    }

    private static final class Large implements LeadingMarginSpan.LeadingMarginSpan2 {
        private static final int LINES = 3;
        private final String letter;
        private final TextPaint pen;
        private final int wide;

        Large(String letter, Style style) {
            this.letter = letter;
            pen = new TextPaint(style.drop);
            // From the top of the first line's small letters' capitals to the third line's foot.
            float line = style.body.getFontSpacing() * style.leading, capital = style.body.getTextSize() * .65f;
            pen.setTextSize(((LINES - 1) * line + capital) / .63f);
            wide = Math.round(pen.measureText(letter) + style.dp(7));
            drop = (LINES - 1) * line;
        }

        private final float drop;

        @Override public int getLeadingMarginLineCount() { return LINES; }
        @Override public int getLeadingMargin(boolean first) { return first ? wide : 0; }
        @Override public void drawLeadingMargin(Canvas c, Paint p, int x, int dir, int top, int baseline, int bottom,
                CharSequence text, int start, int end, boolean first, Layout layout) {
            if (start == 0) c.drawText(letter, x, baseline + drop, pen);
        }
    }

    private SpannableStringBuilder body(String line) {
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
                if (b.length() > italic) b.setSpan(new Face(style.italic), italic, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                italic = -1;
            }
            if ((c == BookText.RED_END || end) && red >= 0) {
                if (b.length() > red) b.setSpan(new ForegroundColorSpan(style.red), red, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                red = -1;
            }
        }
        return b;
    }

    private static final class Face extends MetricAffectingSpan {
        private final Typeface face;
        Face(Typeface face) { this.face = face; }
        @Override public void updateMeasureState(TextPaint p) { p.setTypeface(face); }
        @Override public void updateDrawState(TextPaint p) { p.setTypeface(face); }
    }

    /** A verse number: small and raised, without pushing its line taller. */
    private static final class Number extends MetricAffectingSpan {
        private static final Typeface NUMBERS = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final int color;
        Number(int color) { this.color = color; }
        @Override public void updateMeasureState(TextPaint p) { set(p); }
        @Override public void updateDrawState(TextPaint p) { set(p); p.setColor(color); }
        private void set(TextPaint p) {
            p.setTypeface(NUMBERS);
            p.baselineShift -= (int) (p.getTextSize() * .33f);
            p.setTextSize(p.getTextSize() * .52f);
        }
    }
}
