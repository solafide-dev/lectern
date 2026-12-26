package com.lectern.core;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Works out what kind of Bible file this is and reads it. */
public final class Importer {
    private Importer() {}

    public static boolean isSqlite(File file) throws IOException { return start(file).startsWith("SQLite format 3"); }

    public static BibleFile read(File file, String fileName, String versifications) throws IOException {
        String start = start(file);
        BibleFile bible = null;
        if (start.startsWith("PK")) {
            try (ZipFile zip = new ZipFile(file)) {
                boolean sword = false;
                for (ZipEntry e : Collections.list(zip.entries())) sword |= e.getName().toLowerCase(Locale.US).contains("mods.d/");
                if (sword) {
                    try (InputStream in = new FileInputStream(file)) { return Sword.read(in, versifications); }
                }
                BibleFile usfm = new BibleFile();
                for (ZipEntry e : Collections.list(zip.entries())) {
                    String name = e.getName().toLowerCase(Locale.US);
                    if (e.isDirectory()) continue;
                    if (name.endsWith(".xml") || name.endsWith(".osis")) {
                        try (InputStream in = new BufferedInputStream(zip.getInputStream(e))) {
                            if (!peek(in).contains("<osis")) continue;
                            bible = Osis.read(in);
                            break;
                        }
                    }
                    if (name.endsWith(".usfm") || name.endsWith(".sfm") || name.endsWith(".usfm.txt")) {
                        try (InputStream in = zip.getInputStream(e)) { Usfm.read(new String(Sword.bytes(in), StandardCharsets.UTF_8), usfm); }
                    }
                }
                if (bible == null && usfm.bookCount() > 0) bible = usfm;
            }
        } else if (start.contains("<osis")) {
            try (InputStream in = new FileInputStream(file)) { bible = Osis.read(in); }
        } else if (start.contains("\\id ")) {
            bible = new BibleFile();
            try (InputStream in = new FileInputStream(file)) { Usfm.read(new String(Sword.bytes(in), StandardCharsets.UTF_8), bible); }
        }
        if (bible == null || bible.bookCount() == 0) {
            throw new IOException("Lectern can't read this file. It opens SWORD modules (.zip), OSIS (.xml), USFM and MySword Bibles.");
        }
        String plain = fileName.replaceAll("(?i)(\\.(osis|usfm|sfm|xml|zip|txt))+$", "");
        if (bible.abbreviation.isEmpty()) bible.abbreviation = plain.length() > 10 ? plain.substring(0, 10) : plain;
        if (bible.name.isEmpty()) bible.name = plain;
        return bible;
    }

    private static String start(File file) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) { return peek(in); }
    }

    private static String peek(InputStream in) throws IOException {
        byte[] b = new byte[4096];
        in.mark(b.length + 1);
        int n = 0;
        for (int got; n < b.length && (got = in.read(b, n, b.length - n)) > 0; ) n += got;
        in.reset();
        return new String(b, 0, n, StandardCharsets.UTF_8);
    }
}
