# How Lectern works

Plain Java, no libraries, no Gradle. `build.sh` calls the SDK tools directly.

## Layout

| Where | What |
|---|---|
| `core/BookText` | Collects one book as lines, the form everything is stored and drawn in |
| `core/BibleFile` | Lectern's own `.bible` file |
| `core/Usfm`, `Osis`, `Sword`, `Markup` | Readers. `Markup` handles OSIS, GBF, ThML and MySword tags inside verses |
| `core/Importer` | Works out what a file is |
| `app/Library` | Bibles on the device; also reads MySword (SQLite) |
| `app/Page` | One book laid out for drawing, measured ahead by a background thread |
| `app/Reader` | The scrolling list, one row per line |
| `app/Tiles` | Book and chapter grids drawn as a single view |
| `app/MainActivity` | The bar and the panels |

## The .bible file

A zip with `meta` (abbreviation, name, notice, one per line) and entries `1` to `66`. Each book is lines whose first character is the kind: `C` chapter number, `H` heading, `D` psalm title, `P` paragraph, `M` paragraph without a new thought, `1` `2` `3` poetry or list depth, `-` gap. Inside a line, U+0001 and U+0002 surround a verse number, U+0003/4 turn italics on and off, U+0005/6 words of Christ.

`String.trim()` removes those control characters. Use the space-only `strip` in `BookText`.

## Imports

- **SWORD:** zText, zText4, rawText and rawText4, zlib or LZSS. No LZSS module has been tested. Verse positions come from `assets/versifications.txt`, taken from Scriptorium (MIT). A `CipherKey` line in the .conf means locked.
- **OSIS:** read as a stream, because files reach 28 MB. Regular expressions per tag were far too slow on the tablet; tags are scanned by hand and `<w>` tags are skipped.
- **MySword:** SQLite, tables `Details` and `Bible`. Tested only with a two-verse file made for the purpose.
- Footnotes, cross-references and Strong's numbers are dropped on import.
- Imports are saved as `my-<abbreviation>.bible`; importing the same abbreviation again replaces it.
- BSB supplied-word italics are removed on purpose; the KJV's are kept.

## Android lessons

- The list must not take focus and its rows must not be marked disabled, or jumping to a verse fails after a hardware Enter key.
- The file picker opens on recent pictures unless given a starting folder.
- Changing size or night mode rebuilds the screen; the settings panel returns once the new text has a width.

## Measured on the Azpen E800

| | Lectern | Literal Word 4.4.9 |
|---|---|---|
| Cold start | 0.8 s | 8 to 9 s |
| Late frames while scrolling | 0 to 1 of about 300 | 67 to 91% |
| Median frame | 12 to 19 ms | 31 to 42 ms |

KJV Numbers 7, with the longest paragraph: 1 late frame of 240. Whole-Bible search: 0.7 to 1 s. The 28 MB KJV OSIS file imports in 22 s; the ESV in a few seconds (not timed exactly).
