# AGENTS.md

Start with `README.md`, then `docs/design.md`: how the code is laid out, the file format, the imports, and what was learned the hard way. A Sola Fide project; notes and decisions for maintainers are in the private `solafide-dev/agents`.

## Rules

- **Never commit a copyrighted Bible** (ESV, LSB, NASB and so on), an APK or a signing key. `.gitignore` blocks `*.zip`, `*.apk` and keys; keep it that way. The app may point people to CrossWire's ESV page but not carry the file.
- Do not try to open locked or encrypted modules.
- It has to stay fast on the slowest tablet. Measure with `tools/measure.sh`, in a long book, before and after changing how text is drawn. No WebView, no animations.
- No permissions, and above all not the internet.
- Raise `targetSdkVersion` when a new Android comes out: Play Protect blocks an app built for a version a few years old. `minSdkVersion` is separate and stays low. Read what each new target changes, and try it on an emulator of that version.
- Update the app on a tablet with `adb install -r`. Uninstalling erases Bibles the reader added.
- Text code goes in `core/` (plain Java, no Android) so it can be checked on a computer with `tools/make-bibles.sh`.
- Keep `assets/` flat: on Windows, aapt2 stores subfolders with a backslash and Android can't find the files.

## Releasing

1. Raise `versionCode` and `versionName` in `AndroidManifest.xml`, and add a `## <version>` entry to `CHANGELOG.md`.
2. Push to `main`, then push the tag `v<version>`. The release workflow builds, signs and publishes it.

The release key is in the repository's secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASS`) and with the maintainer. An app signed with another key can't update an installed one.
