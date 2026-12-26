#!/bin/bash
# Rebuilds assets/*.bible, then reads every test file in build/ and prints its book and verse counts.
# Expected: 66 books each; BSB 31086 verses, KJV 31102, ESV (if you put liteESV.zip there) 31085.
set -e
cd "$(dirname "$0")/.."; . ./tools.sh; build_tools
mkdir -p build/tools
"$J/javac" -encoding UTF-8 -d build/tools src/com/lectern/core/*.java tools/MakeBibles.java
RUN() { "$J/java" -Xmx192m -Dstdout.encoding=UTF-8 -cp build/tools MakeBibles "$@"; }
RUN build/bsb.usfm.gz build/eng-kjv2006_usfm.zip assets | grep -A1 '^=='
for f in build/*.zip build/*.osis.xml; do [ -f "$f" ] && echo "$f: $(RUN check "$f" assets/versifications.txt | sed -n '1p;3p' | tr '\n' ' ')"; done
