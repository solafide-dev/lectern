package com.lectern.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects one book as lines, the form Lectern stores and draws. The first
 * character of a line is its kind:
 *   C chapter number, H heading, D psalm title, P paragraph, M paragraph with no
 *   indent, 1 2 3 poetry or list by depth, - gap.
 * Inside a line, control characters mark verse numbers and styles.
 */
public final class BookText {
    public static final char VERSE = '\u0001', VERSE_END = '\u0002';
    public static final char ITALIC = '\u0003', ITALIC_END = '\u0004';
    public static final char RED = '\u0005', RED_END = '\u0006';

    private final List<String> lines = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private char kind = 'P';
    private String pendingVerse;
    private boolean italic, red, broken;
    private int chapterStart, verses, breaks;

    public void chapter(int n) {
        endChapter();
        lines.add("C" + n);
        chapterStart = lines.size();
        verses = breaks = 0;
        kind = 'P';
    }

    /** Starts a new paragraph of the given kind. */
    public void para(char newKind) {
        flush();
        broken = false;
        if (verses > 0) breaks++;
        kind = newKind;
        if (newKind == '-') {
            if (lines.size() > chapterStart && !lines.get(lines.size() - 1).equals("-")) lines.add("-");
            kind = 'M';
        }
    }

    /** A bare line break. Two together are how some modules mark a new paragraph. */
    public void lineBreak() {
        boolean second = broken;
        para(second ? 'P' : '1');
        broken = true;
    }

    public void heading(char headingKind, String words) {
        flush();
        String clean = words.replaceAll("[\\u0001-\\u0006]", "").replaceAll("\\s+", " ").trim();
        if (clean.isEmpty() || clean.matches("(?i)(chapter|psalm) [0-9]+[.]?")) return;
        lines.add(headingKind + clean);
        if (kind != 'P') kind = 'M';
    }

    public void verse(String number) { pendingVerse = number; }

    public void italic(boolean on) { if (on != italic) { italic = on; mark(on ? ITALIC : ITALIC_END); } }
    public void red(boolean on) { if (on != red) { red = on; mark(on ? RED : RED_END); } }

    private void mark(char c) { if (text.length() > 0 || pendingVerse == null) text.append(c); }

    public void text(String words) {
        for (int i = 0; i < words.length(); i++) {
            char c = words.charAt(i);
            if (c < ' ' || c == '\u00a0' || c == '\u00b6') c = ' ';
            if (c == ' ') {
                if (text.length() > 0 && !endsWithSpace()) text.append(' ');
                continue;
            }
            if (pendingVerse != null) {
                if (text.length() > 0 && !endsWithSpace()) text.append(' ');
                boolean fresh = text.length() == 0;
                text.append(VERSE).append(pendingVerse).append(VERSE_END);
                if (fresh && italic) text.append(ITALIC);
                if (fresh && red) text.append(RED);
                pendingVerse = null;
                verses++;
            }
            text.append(c);
            broken = false;
        }
    }

    private boolean endsWithSpace() {
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == ' ') return true;
            if (c > '\u0006' || c == VERSE_END) return false;
        }
        return true;
    }

    private void flush() {
        String line = strip(text.toString());
        text.setLength(0);
        if (empty(line)) return;
        lines.add(kind + line);
        if (italic) text.append(ITALIC);
        if (red) text.append(RED);
    }

    /** A chapter with no paragraphs in its source reads better one verse to a line. */
    private void endChapter() {
        italic = red = false;
        flush();
        pendingVerse = null;
        if (verses > 8 && breaks == 0) {
            List<String> old = new ArrayList<>(lines.subList(chapterStart, lines.size()));
            lines.subList(chapterStart, lines.size()).clear();
            for (String line : old) {
                if ("HD-".indexOf(line.charAt(0)) >= 0) { lines.add(line); continue; }
                for (String part : line.substring(1).split("(?=\\u0001)")) {
                    if (!strip(part).isEmpty()) lines.add("M" + strip(part));
                }
            }
        }
    }

    private static boolean empty(String line) {
        for (int i = 0; i < line.length(); i++) if (line.charAt(i) != ' ' && (line.charAt(i) < ITALIC || line.charAt(i) > RED_END)) return false;
        return true;
    }

    /** Spaces only: trim() would also take the control characters. */
    private static String strip(String s) { 
        int a = 0, b = s.length();
        while (a < b && s.charAt(a) == ' ') a++;
        while (b > a && s.charAt(b - 1) == ' ') b--;
        return s.substring(a, b);
    }

    public String finish() {
        endChapter();
        while (!lines.isEmpty() && lines.get(lines.size() - 1).equals("-")) lines.remove(lines.size() - 1);
        return String.join("\n", lines);
    }

    public static String plain(String line) {
        StringBuilder out = new StringBuilder(line.length());
        boolean number = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == VERSE) number = true;
            else if (c == VERSE_END) number = false;
            else if (!number && c > '\u0006') out.append(c);
        }
        return out.toString();
    }
}
