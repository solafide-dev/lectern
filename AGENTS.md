# AGENTS.md

Start with `README.md`, then read:

- `docs/status.md`: where the work stands, what is tested, what is open, what the owner has said.
- `docs/design.md`: how the code is laid out, the file format, import formats, and what was learned the hard way.

## Rules

- **Never commit a copyrighted Bible** (ESV, LSB, NASB and so on), an APK or a signing key. `.gitignore` blocks `*.zip` and `*.apk`; keep it that way. The app may point people to CrossWire's ESV page but not carry the file.
- Do not try to open locked or encrypted modules.
- It has to stay fast on the slowest tablet. Measure with `tools/measure.sh` before and after changing how text is drawn. No WebView, no animations.
- No network permission.
- Update the app on a tablet with `adb install -r`. Uninstalling erases Bibles the reader added.
- Text code goes in `core/` (plain Java, no Android) so it can be checked on a computer with `tools/make-bibles.sh`.
