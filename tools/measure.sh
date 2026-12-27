#!/bin/sh
# Opens limited apps over and over on a connected phone and reports how fast each was blocked.
# Usage: tools/measure.sh [launches]   (30 takes about a minute; use 200 for a real verdict)
# Choose other apps with APPS="pkg.one pkg.two". Pick ones that open without a sign-in or permission prompt.
# Needs the debug build installed with usage access and overlay permission granted.
# This replaces the rules currently set in the app.
set -e
N=${1:-30}; P=io.github.ashzero2.doorkeep; OUT=$(mktemp)
APPS=${APPS:-"com.google.android.deskclock com.google.android.documentsui com.android.camera2 com.google.android.apps.messaging"}
adb shell am broadcast -n $P/.TestReceiver --es apps "$(echo $APPS | tr ' ' ,)" --ei opens 3 --ei minutes 1 >/dev/null
FROM=$(adb shell run-as $P cat files/events.log | wc -l)
SCREENS=$(for a in $APPS; do adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $a | tail -1; done | tr -d '\r' | tr '\n' ' ')
# Runs on the phone so adb's own delay is not part of the timing. Every other round is a cold start.
adb shell "i=0; while [ \$i -lt $N ]; do for c in $SCREENS; do [ \$i -lt $N ] || break
  [ \$((i / 4 % 2)) = 0 ] && am force-stop \${c%%/*}
  am start -n \$c >/dev/null 2>&1; sleep 1
  echo \"\${c%%/*} \$(dumpsys window displays 2>/dev/null | grep mCurrentFocus | tail -1)\"
  input keyevent HOME; sleep 0.4; i=\$((i+1)); done; done" >| "$OUT"
adb shell run-as $P cat files/events.log | tail -n +$((FROM + 1)) | python3 -c '
import re, sys
n = int(sys.argv[1]); tops = open(sys.argv[2]).read().splitlines()
hits = [h for h in (re.search(r"BLOCKED (\S+) detected=(-?\d+) drawn=(-?\d+) via=(\w+)", l) for l in sys.stdin) if h]
def show(name, v):
    v = sorted(v); print(f"{name}: median {v[len(v)//2]} ms, 95th percentile {v[min(len(v)-1, int(len(v)*.95))]} ms, max {v[-1]} ms")
bad = [t for t in tops if "BlockActivity" not in t and "BlockOverlay" not in t]
print(f"launches {n}, blocks recorded {len(hits)}, covered when checked 1 s later {len(tops)-len(bad)}/{len(tops)}")
if hits:
    show("noticed", [int(h[2]) for h in hits]); show("covered", [int(h[3]) for h in hits])
for t in bad: print("NOT COVERED:", t)
' "$N" "$OUT"
rm -f "$OUT"
