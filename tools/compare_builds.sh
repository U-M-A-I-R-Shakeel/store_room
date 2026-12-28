#!/usr/bin/env bash
# Compares two builds of the app fairly on a connected phone or emulator.
#
#   tools/compare_builds.sh before.apk after.apk [rounds] [runs]
#
# An emulator's speed drifts with whatever else the computer is doing, so
# measuring one build and then the other later is not a fair test. This
# installs the two APKs in turn (A, B, A, B, ...), runs
# tools/measure_performance.sh on each, and gives the median of all runs per
# build. Installing with -r keeps the app's data, so both see the same list.
set -euo pipefail

BEFORE=$1; AFTER=$2; ROUNDS=${3:-3}; RUNS=${4:-5}
ADB=${ADB:-adb}
here=$(dirname "$0")
out=$(mktemp -d)

for r in $(seq "$ROUNDS"); do
  for build in before after; do
    apk=$BEFORE; [ "$build" = after ] && apk=$AFTER
    "$ADB" install -r "$apk" >/dev/null
    echo "== round $r: $build"
    "$here/measure_performance.sh" "$RUNS" | tee -a "$out/$build.txt" | grep -E "^(Startup|Scrolling)"
  done
done

median() { sort -n | awk '{a[NR]=$1} END {if (NR%2) print a[(NR+1)/2]; else print (a[NR/2]+a[NR/2+1])/2}'; }
echo
echo "Medians over $ROUNDS rounds x $RUNS runs:"
printf '%-7s %12s %12s %8s %8s %8s\n' build "first frame" "fully drawn" janky p50 p90
for build in before after; do
  f=$out/$build.txt
  ff=$(grep -E "run [0-9]+: first frame" "$f" | sed -E 's/.*first frame ([0-9]+) ms.*/\1/' | median)
  fd=$(grep -E "run [0-9]+: first frame" "$f" | sed -E 's/.*fully drawn ([0-9]+) ms.*/\1/' | median)
  jk=$(grep -E "run [0-9]+: [0-9]+ frames" "$f" | sed -E 's/.*janky ([0-9.]+)%.*/\1/' | median)
  p5=$(grep -E "run [0-9]+: [0-9]+ frames" "$f" | sed -E 's/.*p50 ([0-9]+) ms.*/\1/' | median)
  p9=$(grep -E "run [0-9]+: [0-9]+ frames" "$f" | sed -E 's/.*p90 ([0-9]+) ms.*/\1/' | median)
  printf '%-7s %9s ms %9s ms %7s%% %5s ms %5s ms\n' "$build" "$ff" "$fd" "$jk" "$p5" "$p9"
done
echo "Every run: $out/before.txt, $out/after.txt"
