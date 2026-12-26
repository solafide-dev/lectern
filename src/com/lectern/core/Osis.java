package com.lectern.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads an OSIS XML Bible as a stream, one tag at a time, because the files can be very large. */
public final class Osis {
    private static final Pattern ID = Pattern.compile("(osisID|sID|eID|type)\\s*=\\s*[\"']([^\"']*)[\"']");

    private Osis() {}

    public static BibleFile read(InputStream in) throws IOException {
        BibleFile bible = new BibleFile();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
        StringBuilder b = new StringBuilder();
        BookText out = null;
        Markup markup = null;
        int book = 0, chapter = 0;
        boolean header = false, inTag = false;
        String headerTag = "";
        for (int c; (c = r.read()) >= 0; ) {
            if (!inTag) {
                if (c != '<') { b.append((char) c); continue; }
                if (header) {
                    String words = Markup.entities(b.toString()).replaceAll("\\s+", " ").trim();
                    if (headerTag.equals("title") && bible.name.isEmpty()) bible.name = words;
                    if (headerTag.equals("rights") && bible.notice.isEmpty()) bible.notice = words;
                } else if (chapter > 0) markup.text(b.toString());
                b.setLength(0);
                b.append('<');
                inTag = true;
                continue;
            }
            b.append((char) c);
            if (c != '>') continue;
            if (b.length() > 3 && b.charAt(1) == '!' && b.charAt(2) == '-' && b.lastIndexOf("-->") != b.length() - 3) continue;
            String tag = b.toString();
            b.setLength(0);
            inTag = false;
            if (tag.startsWith("<!") || tag.startsWith("<?")) continue;
            boolean close = tag.startsWith("</");
            String name = Markup.name(tag);
            headerTag = close ? "" : name;
            if (name.equals("w")) continue;
            if (name.equals("header")) { header = !close; continue; }
            if (header) continue;
            if (name.equals("osisText") && !close) {
                Matcher w = Pattern.compile("osisIDWork=[\"']([^\"']+)").matcher(tag);
                if (w.find()) bible.abbreviation = w.group(1).replaceAll("^Bible\\.", "");
            }
            boolean structural = name.equals("div") || name.equals("chapter") || name.equals("verse");
            if (!structural) { if (chapter > 0) markup.tag(tag); continue; }
            String id = "", type = "";
            boolean end = close;
            Matcher m = ID.matcher(tag);
            while (m.find()) {
                if (m.group(1).equals("eID")) end = true;
                else if (m.group(1).equals("type")) type = m.group(2);
                else if (id.isEmpty() || m.group(1).equals("osisID")) id = m.group(2);
            }
            if (name.equals("div") && !type.equals("book")) { if (chapter > 0) markup.tag(tag); continue; }
            if (end) continue;
            String[] p = id.trim().split(" ")[0].replaceAll("^[^:]*:", "").split("[.!]");
            if (name.equals("div")) {
                save(bible, book, out, markup);
                book = Books.fromOsis(p[0]);
                out = new BookText();
                markup = new Markup(out);
                chapter = 0;
            } else if (out != null && p.length > 1) {
                int n = number(p[1]);
                if (n > 0 && n != chapter) { chapter = n; out.chapter(n); }
                if (name.equals("verse") && p.length > 2) {
                    String[] all = id.trim().split(" ");
                    String last = all[all.length - 1].replaceAll("!.*", "").replaceAll("^.*\\.", "");
                    out.verse(all.length > 1 && !last.equals(p[2]) ? p[2] + "-" + last : p[2]);
                }
            }
        }
        save(bible, book, out, markup);
        if (bible.bookCount() == 0) throw new IOException("No Bible text was found in this file.");
        return bible;
    }

    private static void save(BibleFile bible, int book, BookText out, Markup markup) {
        if (book == 0 || out == null) return;
        markup.finish();
        String text = out.finish();
        if (text.indexOf(BookText.VERSE) >= 0) bible.books[book] = text;
    }

    private static int number(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }
}
