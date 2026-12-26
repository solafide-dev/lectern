#!/bin/bash
# Scrolls the open Lectern text on the connected tablet and prints frame times.
set -e
cd "$(dirname "$0")/.."; . ./tools.sh; export MSYS_NO_PATHCONV=1
"$ADB" shell <<'S'
am start -W -n com.lectern/.app.MainActivity | grep TotalTime; sleep 1
for r in 1 2; do
  dumpsys gfxinfo com.lectern reset >/dev/null
  for i in 1 2 3; do input swipe 400 1000 400 300 200; sleep 0.5; done
  for i in 1 2 3; do input swipe 400 300 400 1000 200; sleep 0.5; done
  dumpsys gfxinfo com.lectern | grep -E '^(Total frames|Janky frames:|50th percentile|95th percentile)' | tr '\n' ' '; echo
done
S
