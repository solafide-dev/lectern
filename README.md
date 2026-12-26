# Lectern

A fast, plain Bible reader for slow Android tablets. No internet, no accounts, no animations. ("Lectern" is a working name.)

- The Berean Standard Bible and the King James Version are built in.
- Continuous scrolling, a book and chapter picker, word search, jumping to a place ("John 3:16"), text sizes and a night page.
- Add your own Bibles from a file: OSIS (.xml, or zipped), SWORD modules (.zip), USFM (.usfm, or zipped) and MySword (.bbl.mybible). Locked files can't be opened.

## The ESV

It can't be included here, but CrossWire has permission to share it as a SWORD module: <https://www.crosswire.org/~dmsmith/esv/>. Download the .zip, copy it to the tablet's Download folder over USB, then tap the Bible's name in the bar and choose "Add a Bible…".

## Build

Needs the Android SDK, a JDK and `bash` (Git Bash on Windows). `./build.sh` makes `build/lectern.apk`; install it with `adb install -r build/lectern.apk`.

The built-in texts are in `assets/`. To remake them: `tools/fetch-sources.sh`, then `tools/make-bibles.sh`.

## Texts

The BSB is in the public domain ([berean.bible](https://berean.bible/terms.htm)). The KJV is in the public domain in the United States; in the United Kingdom its printing is restricted by Crown patent.
