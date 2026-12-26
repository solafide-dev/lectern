#!/bin/bash
# Downloads the public-domain texts the built-in Bibles are made from, and the test files, into build/. Needs gh.
set -e
cd "$(dirname "$0")/.."; mkdir -p build
raw() { gh api "repos/solafide-dev/$1" -H 'Accept: application/vnd.github.raw' > "build/$2"; }
raw scriptorium/contents/data/bsb.usfm.gz bsb.usfm.gz &
T=scriptorium-test-bibles
raw $T/contents/kjv/usfm/eng-kjv2006_usfm.zip eng-kjv2006_usfm.zip &
raw $T/contents/kjv/sword/KJV.zip KJV.zip &
raw $T/contents/bsb/sword/BSB.zip BSB.zip &
raw $T/contents/bsb/osis/bsb_osis.zip bsb_osis.zip &
SHA=$(gh api "repos/solafide-dev/$T/git/trees/HEAD?recursive=1" --jq '.tree[]|select(.path=="kjv/osis/kjv.osis.xml")|.sha')
raw $T/git/blobs/$SHA kjv.osis.xml &
wait; ls -l build
