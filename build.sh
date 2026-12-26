#!/bin/bash
# Builds build/lectern.apk with only the Android SDK and a JDK.
set -e
cd "$(dirname "$0")"; . ./tools.sh; build_tools
JAR=$(ls "$SDK"/platforms/*/android.jar 2>/dev/null | sort -V | tail -1)
[ -n "$JAR" ] || die "no Android platform installed"
JAR=$(toolpath "$JAR")
O=build/app; rm -rf $O; mkdir -p $O/classes
"$J/javac" -nowarn -Xlint:-deprecation -encoding UTF-8 --release 11 -cp "$JAR" -d $O/classes $(find src -name '*.java')
"$J/java" -cp "$(toolpath "$BT/lib/d8.jar")" com.android.tools.r8.D8 --release --min-api 26 --lib "$JAR" --output $O $(find $O/classes -name '*.class')
"$BT/aapt2" compile --dir res -o $O/res.zip
"$BT/aapt2" link -o $O/u.apk -I "$JAR" --manifest AndroidManifest.xml -A assets -0 bible $O/res.zip
"$J/jar" uf $O/u.apk -C $O classes.dex
sign $O/u.apk build/lectern.apk
echo "built build/lectern.apk"
