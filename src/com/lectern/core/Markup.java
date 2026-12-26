package com.lectern.core;

import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Feeds one verse of OSIS, GBF, ThML or MySword markup to a BookText. */
public final class Markup {
    private final ArrayDeque<String> open = new ArrayDeque<>();
    private final BookText out;
    private StringBuilder title;
    private char titleKind = 'H';
    private int skip, upper;

    public Markup(BookText out) { this.out = out; }

    /** Feeds one self-contained verse, as SWORD and MySword store them. */
    public static void verse(String raw, String number, BookText out) {
        if (number != null) out.verse(number);
        Markup markup = new Markup(out);
        int at = 0;
        for (int open; (open = raw.indexOf('<', at)) >= 0; ) {
            int end = raw.indexOf('>', open);
            if (end < 0) break;
            markup.text(raw.substring(at, open));
            markup.tag(raw.substring(open, end + 1));
            at = end + 1;
        }
        markup.text(raw.substring(at));
        markup.finish();
        out.text(" ");
    }

    public void finish() {
        if (title != null) out.heading(titleKind, title.toString());
        title = null;
        out.italic(false);
    }

    public void text(String text) {
        if (skip > 0 || text.isEmpty()) return;
        text = entities(text);
        if (upper > 0) text = text.toUpperCase(java.util.Locale.US);
        if (title != null) title.append(text); else out.text(text);
    }

    /** The name in a tag, without its "<" or "</". */
    static String name(String whole) {
        int from = whole.startsWith("</") ? 2 : 1, to = from;
        while (to < whole.length() && Character.isLetterOrDigit(whole.charAt(to))) to++;
        return whole.substring(from, to);
    }

    /** Takes a whole tag, from "<" to ">". */
    public void tag(String whole) {
        String tag = name(whole);
        // Word tags (Strong's numbers) are most of a study Bible's file, and only their words are kept.
        if (tag.equals("w") || tag.isEmpty()) return;
        boolean close = whole.startsWith("</"), single = whole.endsWith("/>");
        String attrs = whole.substring(whole.indexOf(tag) + tag.length(), whole.length() - (single ? 2 : 1));
        switch (tag) {
            case "note": case "RF": case "Rf": case "reference":
                if (tag.equals("reference")) break;
                if (single) break;
                if (close || tag.equals("Rf")) skip = Math.max(0, skip - 1); else skip++;
                break;
            case "title": case "TS": case "Ts": case "h3": case "h2":
                if (single) break;
                if (close || tag.equals("Ts")) {
                    if (title != null && skip == 0 && titleKind != 'X') out.heading(titleKind, title.toString());
                    title = null;
                } else {
                    title = new StringBuilder();
                    titleKind = attrs.contains("parallel") ? 'X' : attrs.contains("psalm") || attrs.contains("canonical=\"true\"") ? 'D' : 'H';
                }
                break;
            case "transChange": case "FI": case "Fi": case "i":
                if (single) break;
                if (title == null && skip == 0) out.italic(!(close || tag.equals("Fi")));
                break;
            case "FR": out.red(true); break;
            case "Fr": out.red(false); break;
            case "q":
                if (close) { if ("red".equals(open.poll())) out.red(false); break; }
                Matcher mark = Pattern.compile("marker=\"([^\"]*)\"").matcher(attrs);
                if (mark.find() && skip == 0 && title == null) out.text(entities(mark.group(1)));
                boolean jesus = attrs.contains("who=\"Jesus\"");
                if (single) {
                    if (jesus) out.red(attrs.contains("sID"));
                } else {
                    open.push(jesus ? "red" : "");
                    if (jesus) out.red(true);
                }
                break;
            case "divineName": if (!single) upper = close ? 0 : 1; break;
            case "p": case "CM": if (!close && skip == 0 && title == null) out.para('P'); break;
            case "div":
                if (!close && !attrs.contains("eID") && (attrs.contains("\"x-p\"") || attrs.contains("\"paragraph\""))) out.para('P');
                break;
            case "milestone": if (attrs.contains("\"x-p\"")) out.para('P'); else if (attrs.contains("\"line\"")) out.para('1'); break;
            case "lb": if (attrs.contains("paragraph") && !attrs.contains("end")) out.para('P'); else if (!attrs.contains("paragraph")) out.lineBreak(); break;
            case "br": case "CL": if (skip == 0 && title == null) out.lineBreak(); break;
            case "lg": if (!close && !attrs.contains("eID")) out.para('-'); break;
            case "l":
                if (close || attrs.contains("eID")) break;
                out.para(attrs.contains("level=\"2\"") || attrs.contains("x-indent") ? '2' : attrs.contains("level=\"3\"") ? '3' : '1');
                break;
            default: // Strong's numbers, morphology and the like: keep only the words.
        }
    }

    static String entities(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher n = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (n.find()) n.appendReplacement(b, Matcher.quoteReplacement(new String(Character.toChars(Integer.parseInt(n.group(1))))));
        n.appendTail(b);
        return b.toString().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
}
