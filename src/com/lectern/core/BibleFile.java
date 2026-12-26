package com.lectern.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Lectern's own file: a zip with "meta" (abbreviation, name, notice) and one entry per book, "1" to "66". */
public final class BibleFile {
    public String abbreviation = "", name = "", notice = "";
    public final String[] books = new String[Books.COUNT + 1];

    public int bookCount() {
        int n = 0;
        for (String b : books) if (b != null) n++;
        return n;
    }

    public void write(OutputStream to) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(to)) {
            put(zip, "meta", abbreviation + "\n" + name + "\n" + notice.replace('\n', ' '));
            for (int i = 1; i <= Books.COUNT; i++) if (books[i] != null) put(zip, "" + i, books[i]);
        }
    }

    private static void put(ZipOutputStream zip, String entry, String text) throws IOException {
        ZipEntry e = new ZipEntry(entry);
        e.setTime(315576000000L);
        zip.putNextEntry(e);
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
