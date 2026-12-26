package com.lectern.app;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.OpenableColumns;
import com.lectern.core.BibleFile;
import com.lectern.core.BookText;
import com.lectern.core.Books;
import com.lectern.core.Importer;
import com.lectern.core.Markup;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The Bibles on this device. All of them are files in Lectern's own format. */
final class Library {
    static final class Entry {
        File file;
        String abbreviation, name, notice;
        boolean builtIn;
    }

    private static final List<String> BUILT_IN = Arrays.asList("bsb.bible", "kjv.bible");
    private final Context context;
    private final File folder;

    Library(Context context) {
        this.context = context;
        folder = new File(context.getFilesDir(), "bibles");
        folder.mkdirs();
    }

    /** Copies the built-in Bibles out of the app once per app update. */
    void unpack(long appUpdated) throws IOException {
        for (String name : BUILT_IN) {
            File to = new File(folder, name);
            if (to.exists() && to.lastModified() >= appUpdated) continue;
            File part = new File(folder, name + ".part");
            try (InputStream in = context.getAssets().open(name); OutputStream out = new FileOutputStream(part)) { copy(in, out); }
            if (!part.renameTo(to)) throw new IOException("Couldn't store " + name);
        }
    }

    List<Entry> list() {
        List<Entry> all = new ArrayList<>();
        File[] files = folder.listFiles((d, n) -> n.endsWith(".bible"));
        if (files == null) return all;
        Arrays.sort(files, (a, b) -> order(a) != order(b) ? order(a) - order(b) : a.getName().compareTo(b.getName()));
        for (File f : files) {
            try (ZipFile zip = new ZipFile(f)) {
                String[] meta = (text(zip, "meta") + "\n\n\n").split("\n", -1);
                Entry e = new Entry();
                e.file = f;
                e.abbreviation = meta[0];
                e.name = meta[1];
                e.notice = meta[2];
                e.builtIn = BUILT_IN.contains(f.getName());
                all.add(e);
            } catch (IOException ignored) {
                // A file that can't be read is left out of the list.
            }
        }
        return all;
    }

    private static int order(File f) {
        int i = BUILT_IN.indexOf(f.getName());
        return i < 0 ? BUILT_IN.size() : i;
    }

    static String book(Entry bible, int book) throws IOException {
        try (ZipFile zip = new ZipFile(bible.file)) { return text(zip, "" + book); }
    }

    /** Null if there is no such entry. */
    static String text(ZipFile zip, String entry) throws IOException {
        ZipEntry e = zip.getEntry(entry);
        if (e == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(1024, e.getSize()));
        try (InputStream in = zip.getInputStream(e)) { copy(in, out); }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Reads a file the reader picked and keeps it. Its messages are shown on screen. */
    Entry add(Uri uri) throws IOException {
        String name = "Bible";
        try (Cursor c = context.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
        }
        File copy = new File(context.getCacheDir(), "import");
        try {
            try (InputStream in = context.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(copy)) {
                if (in == null) throw new IOException("That file couldn't be opened.");
                copy(in, out);
            }
            long began = System.nanoTime();
            BibleFile bible;
            if (Importer.isSqlite(copy)) bible = mySword(copy, name);
            else {
                ByteArrayOutputStream table = new ByteArrayOutputStream();
                try (InputStream in = context.getAssets().open("versifications.txt")) { copy(in, table); }
                bible = Importer.read(copy, name, new String(table.toByteArray(), StandardCharsets.UTF_8));
            }
            android.util.Log.i("Lectern", "read " + name + " in " + (System.nanoTime() - began) / 1000000 + " ms");
            String base = bible.abbreviation.toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9]+", "");
            if (base.isEmpty()) base = "bible";
            // An import never replaces a built-in Bible.
            String file = "my-" + base + ".bible";
            File part = new File(folder, file + ".part"), to = new File(folder, file);
            bible.write(new FileOutputStream(part));
            if (!part.renameTo(to)) throw new IOException("There wasn't room to store this Bible.");
            for (Entry e : list()) if (e.file.equals(to)) return e;
            throw new IOException("This Bible couldn't be stored.");
        } finally {
            copy.delete();
        }
    }

    private static BibleFile mySword(File file, String name) throws IOException {
        BibleFile bible = new BibleFile();
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            try (Cursor c = db.rawQuery("select * from Details", null)) {
                if (c.moveToFirst()) {
                    bible.abbreviation = column(c, "Abbreviation");
                    bible.name = column(c, "Description");
                    if (column(c, "Encryption").equals("1")) throw new IOException("This Bible is locked by its publisher, so Lectern can't open it.");
                }
            } catch (android.database.SQLException ignored) {
                // Details are optional; the file name will do.
            }
            try (Cursor c = db.rawQuery("select Book, Chapter, Verse, Scripture from Bible order by Book, Chapter, Verse", null)) {
                BookText out = null;
                int book = 0, chapter = 0;
                while (c.moveToNext()) {
                    int b = c.getInt(0);
                    if (b < 1 || b > Books.COUNT || c.getString(3) == null) continue;
                    if (b != book) {
                        if (out != null) bible.books[book] = out.finish();
                        out = new BookText();
                        book = b;
                        chapter = 0;
                    }
                    if (c.getInt(1) != chapter) out.chapter(chapter = c.getInt(1));
                    Markup.verse(c.getString(3), "" + c.getInt(2), out);
                }
                if (out != null) bible.books[book] = out.finish();
            }
        } catch (android.database.SQLException e) {
            throw new IOException("This isn't a MySword Bible, or it is locked.");
        }
        if (bible.bookCount() == 0) throw new IOException("No Bible text was found in this file.");
        String plain = name.replaceAll("\\..*$", "");
        if (bible.abbreviation.isEmpty()) bible.abbreviation = plain;
        if (bible.name.isEmpty()) bible.name = plain;
        return bible;
    }

    private static String column(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        String s = i < 0 ? null : c.getString(i);
        return s == null ? "" : s;
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[32768];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }
}
