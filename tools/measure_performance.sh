#!/usr/bin/env bash
# Measures cold startup and item-list scrolling of the installed app on the
# connected phone or emulator. See README, "Performance".
#
#   tools/measure_performance.sh [runs]     (default 10 runs of each)
#
# Install a benchmark build first; debug builds are several times slower:
#   ./gradlew installBenchmark
#
# Startup: the app is force-stopped and started again `runs` times.
#   first frame  = "Displayed" in logcat (Android draws the first frame)
#   fully drawn  = "Fully drawn" in logcat (the item list is on screen)
# Scrolling: the home list is flung up and down 20 times per run, and
# `dumpsys gfxinfo` counts frames that missed their deadline (janky).
set -euo pipefail

RUNS=${1:-10}
PKG=com.umair.storeroom
ACT=$PKG/.MainActivity
ADB=${ADB:-adb}

median() { sort -n | awk '{a[NR]=$1} END {if (NR%2) print a[(NR+1)/2]; else print int((a[NR/2]+a[NR/2+1])/2)}'; }
ms() {  # "+1s23ms" or "+812ms" -> 1023 / 812
  sed -E 's/.*\+//; s/ms.*//' | awk -F's' '{ if (NF == 2) print $1 * 1000 + $2; else print $1 }'
}

"$ADB" shell getprop ro.product.model >/dev/null
size=$("$ADB" shell wm size | awk '{print $NF}')
density=$("$ADB" shell wm density | awk '{print $NF}')
ram=$("$ADB" shell grep MemTotal /proc/meminfo | awk '{printf "%d MB", $2/1024}')
cores=$("$ADB" shell nproc)
echo "Device: $size @ ${density}dpi, $ram RAM, $cores cores, API $("$ADB" shell getprop ro.build.version.sdk)"
echo "Build:  $("$ADB" shell dumpsys package $PKG | grep -m1 versionName | xargs), debuggable: $("$ADB" shell dumpsys package $PKG | grep -c 'flags=.*DEBUGGABLE' || true)"

# Android compiles apps in the background over time, which would change the
# numbers between runs. Pin the state a freshly installed APK has ("verify":
# no ahead-of-time compiled code). COMPILE=speed-profile shows a phone that
# has compiled the app's hot code.
COMPILE=${COMPILE:-verify}
"$ADB" shell cmd package compile -f -m "$COMPILE" $PKG >/dev/null
echo "Compiled as: $COMPILE"

# --- Cold startup ---
first=(); full=()
for i in $(seq "$RUNS"); do
  "$ADB" shell am force-stop $PKG
  sleep 2
  "$ADB" logcat -c
  "$ADB" shell am start -n $ACT >/dev/null
  line=""
  for _ in $(seq 40); do
    line=$("$ADB" logcat -d -s ActivityTaskManager:I | grep "Fully drawn $ACT" || true)
    [ -n "$line" ] && break
    sleep 0.5
  done
  d=$("$ADB" logcat -d -s ActivityTaskManager:I | grep -m1 "Displayed $ACT" | ms)
  f=$(echo "$line" | head -1 | ms)
  echo "  run $i: first frame ${d} ms, fully drawn ${f} ms"
  first+=("$d"); full+=("$f")
done
echo "Startup (median of $RUNS): first frame $(printf '%s\n' "${first[@]}" | median) ms," \
     "fully drawn $(printf '%s\n' "${full[@]}" | median) ms"

[ "${SKIP_SCROLL:-0}" = 1 ] && exit 0

# --- Scrolling the home list ---
read -r w h < <(echo "$size" | tr 'x' ' ')
x=$((w / 2)); top=$((h * 3 / 10)); bottom=$((h * 8 / 10))
jank=(); p50=(); p90=(); frames=()
for i in $(seq "$RUNS"); do
  "$ADB" shell am force-stop $PKG
  "$ADB" shell am start -W -n $ACT >/dev/null
  sleep 3
  "$ADB" shell dumpsys gfxinfo $PKG reset >/dev/null
  for _ in $(seq 10); do "$ADB" shell input swipe $x $bottom $x $top 100; sleep 0.3; done
  for _ in $(seq 10); do "$ADB" shell input swipe $x $top $x $bottom 100; sleep 0.3; done
  sleep 1
  stats=$("$ADB" shell dumpsys gfxinfo $PKG)
  t=$(echo "$stats" | awk '/Total frames rendered/ {print $4; exit}')
  j=$(echo "$stats" | awk '/^Janky frames:/ {gsub(/[()%]/, "", $4); print $4; exit}')
  a=$(echo "$stats" | awk '/^50th percentile:/ {sub(/ms/, "", $3); print $3; exit}')
  b=$(echo "$stats" | awk '/^90th percentile:/ {sub(/ms/, "", $3); print $3; exit}')
  echo "  run $i: $t frames, janky $j%, p50 ${a} ms, p90 ${b} ms"
  jank+=("$j"); p50+=("$a"); p90+=("$b"); frames+=("$t")
done
echo "Scrolling (median of $RUNS): janky $(printf '%s\n' "${jank[@]}" | sort -n | awk '{a[NR]=$1} END {print a[int((NR+1)/2)]}')%," \
     "p50 $(printf '%s\n' "${p50[@]}" | median) ms, p90 $(printf '%s\n' "${p90[@]}" | median) ms"
