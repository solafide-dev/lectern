package com.lectern.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads a zipped SWORD Bible module. Messages in its exceptions are shown to the reader. */
public final class Sword {
    private final Map<String, byte[]> files = new HashMap<>();
    private final Map<String, String> conf = new HashMap<>();
    private String id = "";

    private Sword() {}

    public static BibleFile read(InputStream zip, String versifications) throws IOException {
        Sword s = new Sword();
        long total = 0;
        try (ZipInputStream in = new ZipInputStream(zip)) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                byte[] data = bytes(in);
                if ((total += data.length) > 80_000_000) throw new IOException("This file is too big to be a Bible.");
                s.files.put(e.getName().replace('\\', '/').toLowerCase(Locale.US), data);
            }
        }
        return s.convert(versifications);
    }

    private BibleFile convert(String versifications) throws IOException {
        byte[] confBytes = null;
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            if (f.getKey().contains("mods.d/") && f.getKey().endsWith(".conf")) confBytes = f.getValue();
        }
        if (confBytes == null) throw new IOException("This is not a SWORD Bible module.");
        String confText = new String(confBytes, StandardCharsets.UTF_8);
        if (confText.indexOf(0xfffd) >= 0) confText = new String(confBytes, Charset.forName("windows-1252"));
        readConf(confText);
        if (conf.containsKey("cipherkey")) throw new IOException("This Bible is locked by its publisher, so Lectern can't open it.");
        String driver = get("moddrv", "").toLowerCase(Locale.US);
        boolean z = driver.startsWith("ztext"), wide = driver.endsWith("4");
        if (!z && !driver.startsWith("rawtext")) throw new IOException("This SWORD module is not a Bible.");
        Charset charset = get("encoding", "").equalsIgnoreCase("UTF-8") ? StandardCharsets.UTF_8 : Charset.forName("windows-1252");

        BibleFile bible = new BibleFile();
        bible.abbreviation = id;
        bible.name = get("description", id);
        bible.notice = get("shortcopyright", get("copyright", "")).replaceAll("\\\\par\\b", " ").trim();
        for (String testament : new String[] {"ot", "nt"}) {
            byte[] index = file(testament + (z ? ".bzv" : ".vss"));
            if (index == null) index = z ? file(testament + ".czv") : null;
            if (index == null) continue;
            byte[] data = file(testament + (z ? ".bzz" : ""));
            byte[] blocks = z ? file(testament + ".bzs") : null;
            if (data == null || z && blocks == null) throw new IOException("Part of this Bible file is missing.");
            Slots slots = new Slots(index, data, blocks, wide, get("compresstype", "LZSS").equalsIgnoreCase("ZIP"));
            String layout = layout(versifications, get("versification", "KJV"), testament);
            int slot = 2; // the module's and the testament's own introductions
            for (String line : layout.split("\n")) {
                String[] p = line.trim().split(" ");
                if (p[0].startsWith("?")) { slot += Integer.parseInt(p[0].substring(1)); continue; }
                int book = Books.fromOsis(p[0]);
                BookText out = new BookText();
                boolean any = false;
                slot++;
                for (int c = 1; c < p.length; c++) {
                    out.chapter(c);
                    String intro = slots.text(slot++, charset);
                    if (book > 0 && intro.contains("<title")) Markup.verse(intro, null, out);
                    int count = Integer.parseInt(p[c]);
                    for (int v = 1; v <= count; v++) {
                        String raw = slots.text(slot++, charset);
                        if (book == 0 || raw.trim().isEmpty()) continue;
                        if (System.getProperty("raw", "").equals(book + "." + c)) System.out.println("RAW " + v + " " + raw);
                        Markup.verse(raw, "" + v, out);
                        any = true;
                    }
                }
                if (any) bible.books[book] = out.finish();
            }
        }
        if (bible.bookCount() == 0) throw new IOException("No Bible text was found in this file.");
        return bible;
    }

    private static String layout(String all, String name, String testament) throws IOException {
        StringBuilder out = new StringBuilder();
        boolean in = false, found = false;
        for (String line : all.split("\n")) {
            line = line.trim();
            if (line.startsWith("#") || line.isEmpty()) continue;
            if (line.startsWith("[")) {
                String[] h = line.substring(1).split(" ");
                in = h[0].equalsIgnoreCase(name) && h[1].equals(testament);
                found |= in;
            } else if (in) {
                String[] p = line.split(" ");
                if (p.length > 1 && p[1].startsWith("=")) {
                    for (String other : layout(all, p[1].substring(1), testament).split("\n")) {
                        if (other.startsWith(p[0] + " ")) line = other;
                    }
                }
                out.append(line).append('\n');
            }
        }
        if (!found) throw new IOException("Lectern doesn't know this Bible's verse numbering (" + name + ").");
        return out.toString();
    }

    private void readConf(String text) {
        for (String line : text.split("\r?\n")) {
            if (line.startsWith("[")) id = line.replaceAll("[\\[\\]]", "").trim();
            int eq = line.indexOf('=');
            if (eq > 0 && !line.startsWith("#")) conf.putIfAbsent(line.substring(0, eq).trim().toLowerCase(Locale.US), line.substring(eq + 1).trim());
        }
    }

    private String get(String key, String otherwise) {
        String v = conf.get(key);
        return v == null || v.isEmpty() ? otherwise : v;
    }

    private byte[] file(String name) {
        for (Map.Entry<String, byte[]> f : files.entrySet()) if (f.getKey().endsWith("/" + name)) return f.getValue();
        return null;
    }

    static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        return out.toByteArray();
    }

    /** Finds a verse's bytes from the module's index. */
    private static final class Slots {
        final ByteBuffer index, blocks;
        final byte[] data;
        final boolean wide, zlib;
        int current = -1;
        byte[] block;

        Slots(byte[] index, byte[] data, byte[] blocks, boolean wide, boolean zlib) {
            this.index = ByteBuffer.wrap(index).order(ByteOrder.LITTLE_ENDIAN);
            this.blocks = blocks == null ? null : ByteBuffer.wrap(blocks).order(ByteOrder.LITTLE_ENDIAN);
            this.data = data;
            this.wide = wide;
            this.zlib = zlib;
        }

        String text(int slot, Charset charset) throws IOException {
            int width = (blocks == null ? 4 : 8) + (wide ? 4 : 2), at = slot * width;
            if (at + width > index.capacity()) return "";
            int number = blocks == null ? 0 : index.getInt(at);
            int offset = index.getInt(at + (blocks == null ? 0 : 4));
            int sizeAt = at + (blocks == null ? 4 : 8);
            int size = wide ? index.getInt(sizeAt) : index.getShort(sizeAt) & 0xffff;
            if (size == 0) return "";
            byte[] from = data;
            if (blocks != null) {
                if (number != current) { block = unpack(number); current = number; }
                from = block;
            }
            if (offset < 0 || size < 0 || offset + size > from.length) throw new IOException("This Bible file is damaged.");
            return new String(from, offset, size, charset);
        }

        private byte[] unpack(int number) throws IOException {
            int offset = blocks.getInt(number * 12), size = blocks.getInt(number * 12 + 4), full = blocks.getInt(number * 12 + 8);
            if (offset < 0 || size < 0 || offset + size > data.length || full < 0 || full > 60_000_000) throw new IOException("This Bible file is damaged.");
            byte[] out = new byte[full];
            if (!zlib) return lzss(data, offset, offset + size, out);
            Inflater inflater = new Inflater();
            try {
                inflater.setInput(data, offset, size);
                int n = 0;
                while (n < full && !inflater.finished()) {
                    int got = inflater.inflate(out, n, full - n);
                    if (got == 0) break;
                    n += got;
                }
            } catch (java.util.zip.DataFormatException e) {
                throw new IOException("This Bible is locked or damaged.");
            } finally {
                inflater.end();
            }
            return out;
        }

        /** Okumura's LZSS, SWORD's older compression: a 4096-byte window and matches of 3 to 18. */
        private static byte[] lzss(byte[] in, int at, int end, byte[] out) {
            byte[] window = new byte[4096];
            java.util.Arrays.fill(window, (byte) ' ');
            int w = 4096 - 18, n = 0, flags = 0;
            while (at < end && n < out.length) {
                if (((flags >>>= 1) & 0x100) == 0) {
                    flags = in[at++] & 0xff | 0xff00;
                    if (at >= end) break;
                }
                if ((flags & 1) != 0) {
                    out[n++] = window[w] = in[at++];
                    w = w + 1 & 4095;
                } else {
                    if (at + 1 >= end) break;
                    int lo = in[at++] & 0xff, hi = in[at++] & 0xff;
                    int from = lo | (hi & 0xf0) << 4, length = (hi & 15) + 3;
                    for (int k = 0; k < length && n < out.length; k++) {
                        out[n++] = window[w] = window[from + k & 4095];
                        w = w + 1 & 4095;
                    }
                }
            }
            return out;
        }
    }
}
