#!/usr/bin/env bash
# How evenly the landscape reaches the display of a connected phone, at rest and while scrolling.
# The app has to be installed. An emulator says little: it is late by itself, the more the longer it runs.
#
# usage: scripts/smoothness.sh [seconds]
set -euo pipefail
PKG=com.sevenstudio.klok
SECONDS_EACH="${1:-6}"
adb shell am start -n "$PKG/.MainActivity" >/dev/null
sleep 6
SIZE="$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+')"
X=$((${SIZE%x*} / 2)); H=${SIZE#*x}
LAYER="$(adb shell dumpsys SurfaceFlinger --list | grep -oE '[0-9a-f]+ SurfaceView\[[^]]*klok[^]]*\]\(BLAST\)#[0-9]+' | tail -1)"
[ -n "$LAYER" ] || { echo "No landscape on screen"; exit 1; }

measure() {
  local file; file="$(mktemp)"
  adb shell "dumpsys SurfaceFlinger --latency-clear '$LAYER'"
  local end=$((SECONDS + SECONDS_EACH))
  while [ $SECONDS -lt $end ]; do adb shell "dumpsys SurfaceFlinger --latency '$LAYER'" >> "$file"; sleep 0.2; done
  # The first line is the length of one refresh, the second column when a frame was really shown.
  awk -v what="$1" 'NF == 1 && $1 > 0 {refresh = $1} NF == 3 && $2 > 0 && $2 < 9e18 {print $2 > "/dev/stderr"} END {print refresh > "/dev/stdout"}' "$file" 2> "$file.t" > "$file.r"
  sort -un "$file.t" | awk -v what="$1" -v refresh="$(cat "$file.r")" '
    NR > 1 {gap = int(($1 - last) / refresh + 0.5); n++; if (gap <= 1) even++; else if (gap > worst) worst = gap} {last = $1}
    END {printf "%-8s %d frames at %.0f Hz, %.1f %% on time, longest gap %d refreshes\n", what, n, 1e9 / refresh, 100 * even / n, worst}'
  rm -f "$file" "$file.t" "$file.r"
}

measure "rest"
(for _ in 1 2 3; do
  adb shell input swipe $X $((H * 3 / 4)) $X $((H / 3)) 200; sleep 0.8
  adb shell input swipe $X $((H / 3)) $X $((H * 3 / 4)) 200; sleep 0.8
done) & measure "scroll"; wait
adb logcat -d -s KlokWeather | grep "120 frames" | tail -3 | sed 's/.*KlokWeather: /  /'
