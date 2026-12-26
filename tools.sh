# Finds the Android SDK and Java. Sourced by the other scripts.
# Override with ANDROID_HOME and JAVA_HOME.
die() { echo "error: $*" >&2; exit 1; }
unixpath() { if command -v cygpath >/dev/null; then cygpath -u "$1"; else printf '%s' "$1"; fi; }
toolpath() { if command -v cygpath >/dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

if [ -n "$ANDROID_HOME" ]; then SDK=$(unixpath "$ANDROID_HOME")
elif [ -n "$LOCALAPPDATA" ]; then SDK=$(unixpath "$LOCALAPPDATA")/Android/Sdk
elif [ -d "$HOME/Library/Android/sdk" ]; then SDK=$HOME/Library/Android/sdk
else SDK=$HOME/Android/Sdk; fi
[ -d "$SDK" ] || die "Android SDK not found; set ANDROID_HOME"

ADB=$SDK/platform-tools/adb
KEY=${KEYSTORE:-$HOME/.android/debug.keystore}
export KEYSTORE_PASS=${KEYSTORE_PASS:-android}

build_tools() {
  BT=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)
  [ -n "$BT" ] || die "no Android build-tools installed"
  if [ -n "$JAVA_HOME" ]; then J=$(unixpath "$JAVA_HOME")/bin
  elif [ -d "/c/Program Files/Android/Android Studio/jbr" ]; then J="/c/Program Files/Android/Android Studio/jbr/bin"
  else J=$(dirname "$(command -v javac)") || die "no JDK found; set JAVA_HOME"; fi
  [ -f "$KEY" ] || die "no signing key at $KEY; set KEYSTORE"
}
sign() { # in out
  "$BT/zipalign" -f -p 4 "$1" "$2"
  "$J/java" -jar "$(toolpath "$BT/lib/apksigner.jar")" sign \
    --ks "$(toolpath "$KEY")" --ks-pass env:KEYSTORE_PASS "$2" 2>&1 | grep -v '^WARNING' || true
  "$J/java" -jar "$(toolpath "$BT/lib/apksigner.jar")" verify "$2" >/dev/null 2>&1 || die "signing $2 failed"
}
