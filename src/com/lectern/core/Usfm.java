package com.lectern.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads USFM, for the Bibles that are built in. */
public final class Usfm {
    private static final Pattern MARKER = Pattern.compile("\\\\\\+?([a-z]+)(\\d*)(?:(\\*)|[ \\n]?)");

    private Usfm() {}

    /** Adds every 66-book book found in the text, which may hold one or many. */
    public static void read(String usfm, BibleFile into) {
        for (String part : usfm.replace("\r", "").split("(?=\\\\id )")) {
            if (!part.startsWith("\\id ")) continue;
            int book = Books.fromUsfm(part.substring(4, 7));
            if (book > 0) into.books[book] = book(part);
        }
    }

    private static String book(String s) {
        s = s.replaceAll("(?s)\\\\(f|x|fe)\\s.*?\\\\\\1\\*", "")
            .replaceAll("(?s)\\\\fig .*?\\\\fig\\*", "")
            .replaceAll("\\\\ref ([^|\\\\]*)\\|[^\\\\]*\\\\ref\\*", "$1")
            .replaceAll("\\\\\\+?w ([^|\\\\]*)(\\|[^\\\\]*)?\\\\\\+?w\\*", "$1");
        BookText out = new BookText();
        Matcher m = MARKER.matcher(s);
        boolean skip = true;
        StringBuilder heading = null;
        char headingKind = 'H';
        int at = 0;
        boolean more = m.find();
        while (more) {
            String name = m.group(1);
            boolean close = m.group(3) != null;
            at = m.end();
            more = m.find();
            String text = s.substring(at, more ? m.start() : s.length());
            String depth = "";
            boolean character = false;
            switch (name) {
                case "add": out.italic(!close); character = true; break;
                case "wj": out.red(!close); character = true; break;
                case "nd": case "qs": case "tl": case "bk": case "sc": case "it": case "bd": case "k": case "pn":
                case "qt": case "sig": case "sls": case "em": case "no": case "ord": case "rq": case "fv":
                    character = true; break;
                default:
            }
            boolean inTitle = name.equals("v") && heading != null && headingKind == 'D';
            if (!character && !inTitle && heading != null) { out.heading(headingKind, heading.toString()); heading = null; }
            if (!character) {
                skip = false;
                Matcher num = Pattern.compile("^\\s*(\\d+)(-\\d+)?[a-z]?\\s*").matcher(text);
                switch (name) {
                    case "c": if (num.find()) out.chapter(Integer.parseInt(num.group(1))); skip = true; break;
                    case "v":
                        if (num.find()) {
                            out.verse(num.group(1) + (num.group(2) == null ? "" : num.group(2)));
                            text = text.substring(num.end());
                        }
                        break;
                    case "p": case "pi": case "pm": case "ph": out.para('P'); break;
                    case "m": case "mi": case "nb": case "pc": case "pmo": case "lf": case "cls": out.para('M'); break;
                    case "q": case "li": case "qm": out.para(level(s, m, at, name)); break;
                    case "qr": case "qc": out.para('2'); break;
                    case "b": out.para('-'); break;
                    case "s": case "ms": case "qa": case "sp": heading = new StringBuilder(); headingKind = 'H'; break;
                    case "d": heading = new StringBuilder(); headingKind = 'D'; break;
                    default: skip = true;
                }
            }
            if (heading != null) heading.append(text);
            else if (!skip) out.text(text);
        }
        if (heading != null) out.heading(headingKind, heading.toString());
        return out.finish();
    }

    /** The digit just before the text at `at`: \q1 gives '1'. */
    private static char level(String s, Matcher m, int at, String name) {
        for (int i = at - 1; i >= Math.max(0, at - 3); i--) {
            char c = s.charAt(i);
            if (c >= '1' && c <= '9') return c > '3' ? '3' : c;
            if (Character.isLetter(c)) break;
        }
        return '1';
    }
}
