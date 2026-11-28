#!/usr/bin/env bash
# Screenshots of every screen (debug build's demo mode, made-up values) for the UI review: 1920x1080, and 1280x720 with the
# TV's font size at 1.3. Usage: tools/shots.sh <debug apk> <out dir>
set -uo pipefail
APK="$1"; OUT="$2"
SCREENS="start running keys results results-ok probing consent sent phone privacy"
mkdir -p "$OUT"
adb wait-for-device
adb install -r "$APK" >/dev/null
shoot() {   # shoot <suffix>
  for s in $SCREENS; do
    adb shell am force-stop sa.urtv.doctor
    if [ "$s" = running ]; then
      adb shell am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false --ez quick true >/dev/null
      sleep 6
    else
      adb shell am start -n sa.urtv.doctor/.MainActivity --es demo "$s" >/dev/null
      sleep 3
    fi
    adb exec-out screencap -p > "$OUT/$s-$1.png"
    echo "$s-$1.png $(stat -c %s "$OUT/$s-$1.png")"
  done
}
adb shell wm size 1920x1080; adb shell wm density 320; adb shell settings put system font_scale 1.0
sleep 3; shoot 1080
adb shell wm size 1280x720; adb shell wm density 213; adb shell settings put system font_scale 1.3
sleep 3; shoot 720-large
adb shell wm size reset; adb shell wm density reset; adb shell settings put system font_scale 1.0
