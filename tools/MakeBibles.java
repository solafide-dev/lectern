import com.lectern.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Enumeration;
import java.util.zip.*;

/** Makes the built-in Bibles: MakeBibles bsb.usfm.gz kjv_usfm.zip outDir. With "check file versifications.txt" it prints a check instead. */
public class MakeBibles {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("check")) {
            long t = System.nanoTime();
            File f = new File(a[1]);
            BibleFile b = Importer.read(f, f.getName(), new String(Files.readAllBytes(Paths.get(a[2])), StandardCharsets.UTF_8));
            System.out.println((System.nanoTime() - t) / 1000000 + " ms");
            show(b);
            return;
        }
        BibleFile bsb = new BibleFile();
        bsb.abbreviation = "BSB"; bsb.name = "Berean Standard Bible"; bsb.notice = "Public domain. berean.bible";
        try (InputStream in = new GZIPInputStream(new FileInputStream(a[0]))) { Usfm.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), bsb); }
        // The BSB marks words its translators supplied; printed editions do not set them in italics.
        for (int i = 1; i <= Books.COUNT; i++) bsb.books[i] = bsb.books[i].replaceAll("[\\u0003\\u0004]", "");
        BibleFile kjv = new BibleFile();
        kjv.abbreviation = "KJV"; kjv.name = "King James Version"; kjv.notice = "Public domain in the United States.";
        try (ZipFile z = new ZipFile(a[1])) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry f = e.nextElement();
                if (f.getName().endsWith(".usfm")) Usfm.read(new String(z.getInputStream(f).readAllBytes(), StandardCharsets.UTF_8), kjv);
            }
        }
        for (BibleFile b : new BibleFile[] {bsb, kjv}) {
            show(b);
            b.write(new FileOutputStream(a[2] + "/" + b.abbreviation.toLowerCase() + ".bible"));
        }
    }

    static void show(BibleFile b) {
        int verses = 0, longest = 0; long chars = 0;
        for (String s : b.books) if (s != null) for (String l : s.split("\n")) {
            for (char c : l.toCharArray()) if (c == BookText.VERSE) verses++;
            longest = Math.max(longest, l.length()); chars += l.length();
        }
        System.out.println("== " + b.abbreviation + " | " + b.name + " | " + b.notice);
        System.out.println(b.bookCount() + " books, " + verses + " verses, " + chars + " chars, longest line " + longest);
        for (int[] at : new int[][] {{1, 1, 6}, {19, 23, 9}, {40, 5, 8}, {43, 3, 14}}) {
            if (b.books[at[0]] == null) continue;
            String[] l = b.books[at[0]].split("\n");
            for (int i = 0; i < l.length; i++) if (l[i].equals("C" + at[1])) {
                for (int k = i; k < Math.min(l.length, i + at[2]); k++) System.out.println("  " + l[k].replace('\1', '[').replace('\2', ']').replace('\3', '{').replace('\4', '}').replace('\5', '<').replace('\6', '>').replaceAll("(.{150}).*", "$1..."));
            }
        }
    }
}
