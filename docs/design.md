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
| `app/Contents` | The list of books with its chapters, drawn as a single view |
| `app/Style` | Colours, type and spacing for one combination of settings |
| `app/MainActivity` | The four buttons and what they open |
| `app/Setup` | Turns the Home entry on or off for a setup script |

## The .bible file

A zip with `meta` (abbreviation, name, notice, one per line) and entries `1` to `66`. Each book is lines whose first character is the kind: `C` chapter number, `H` heading, `D` psalm title, `P` paragraph, `M` paragraph without a new thought, `1` `2` `3` poetry or list depth, `-` gap. Inside a line, U+0001 and U+0002 surround a verse number, U+0003/4 turn italics on and off, U+0005/6 words of Christ.

`String.trim()` removes those control characters. Use the space-only `strip` in `BookText`.

## The look

- Colours, names and the mark follow solafide.dev: near-black, bone and gold, Cormorant Garamond. `branding/` has the icon and banner masters.
- Two text styles. **Printed** is EB Garamond with centred headings, a large first letter and indented paragraphs. **Modern** is Literata with headings at the left and space between paragraphs.
- The large first letter is a span (`Page.Large`). It takes verse 1's number and letter off the text, so `Page.offset` has to allow for them.
- Settings is a sheet, so the text above it shows each change.

## Home screen

The Home entry is an alias that is off in the manifest, so Lectern never offers itself unasked. The reader turns it on in Settings, or a script does through `app/Setup`: Android refuses to let the shell switch it directly. `Setup` asks for the DUMP permission, which the shell holds and ordinary apps do not. Whether Lectern is Home is asked of `RoleManager`; resolving the Home intent gives a wrong answer on Android 11 and later, where other apps are hidden.

## Imports

- **SWORD:** zText, zText4, rawText and rawText4, zlib or LZSS. No LZSS module has been tested. Verse positions come from `assets/versifications.txt`, taken from Scriptorium (MIT). A `CipherKey` line in the .conf means locked.
- **OSIS:** read as a stream, because files reach 28 MB. Regular expressions per tag were far too slow on the tablet; tags are scanned by hand and `<w>` tags are skipped.
- **MySword:** SQLite, tables `Details` and `Bible`. Tested only with a two-verse file made for the purpose.
- Two line breaks in a row are a paragraph (the ESV module does this); one is a line of poetry.
- Footnotes, cross-references and Strong's numbers are dropped on import.
- Imports are saved as `my-<abbreviation>.bible`; importing the same abbreviation again replaces it.
- BSB supplied-word italics are removed on purpose; the KJV's are kept.

## Android lessons

- The list must not take focus and its rows must not be marked disabled, or jumping to a verse fails after a hardware Enter key.
- The file picker opens on recent pictures unless given a starting folder.
- Changing a setting rebuilds the screen and saves at once: a Home screen on a tablet that loses power is never paused.
- Tried on a tablet with Android 13 and an emulated phone with Android 17. Not checked: Android 8 to 12, and screen readers in the list of books, which is one drawn view and is not readable by TalkBack.

## Measured on the Azpen E800

| | Lectern | Literal Word 4.4.9 |
|---|---|---|
| Cold start | 0.8 to 1 s | 8 to 9 s |
| Late frames while scrolling | 0 to 1 of about 300 | 67 to 91% |
| Median frame | 12 to 19 ms | 31 to 42 ms |

Twice on 2026-12-25 nearly every frame of a run was late (27 to 28 ms, slow draw commands) in Numbers 5 to 7. It was not seen again in some 50 runs, half of them after sub-pixel text was turned off; the cause was not found. Whole-Bible search: 0.7 to 1 s. The 28 MB KJV OSIS file imports in 22 s; the ESV in a few seconds (not timed exactly).
