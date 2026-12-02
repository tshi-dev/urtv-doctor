#!/usr/bin/env bash
# The emulator test (CI, one Android TV image per job): installs the debug APK, runs the automatic checks, drives the key test
# with adb key presses, then checks the report from logcat against the schema and the hash (tools/check_report.js), and the
# key test's results. Usage: tools/emu_check.sh <apk> <out-dir>
set -uo pipefail
trap 'rc=$?; if [ $rc -ne 0 ]; then echo "[emu] failed, the doctor log:"; adb logcat -d -s UrTVDoctor:I 2>/dev/null | grep -v report-part | tail -120; echo "[emu] crashes and the activity manager:"; adb logcat -d 2>/dev/null | grep -E "AndroidRuntime|FATAL|sa.urtv.doctor" | tail -60; adb shell pidof sa.urtv.doctor; fi' EXIT
APK="$1"
OUT="${2:-emu-out}"
mkdir -p "$OUT"
log() { echo "[emu] $*"; }
L() { adb logcat -d -s UrTVDoctor:I 2>/dev/null; }
wait_for() {   # wait_for <grep pattern> <seconds>
  local i
  for i in $(seq 1 "$2"); do
    if L | grep -q -- "$1"; then return 0; fi
    sleep 1
  done
  return 1
}
count() { L | grep -c -- "$1" || true; }

adb wait-for-device
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
log "sdk $SDK"
# a 1080p TV at 320 dpi, as the shots job sets it (the API 34 TV image's SystemUI crash-loops at its own default density)
adb shell wm size 1920x1080 || true
adb shell wm density 320 || true
sleep 5
adb install -r "$APK" || { log "install failed"; exit 1; }
adb logcat -c
adb shell input keyevent KEYCODE_WAKEUP || true
START="am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false --ez keys true --es usb no"
# a slow image may still be settling after boot: wait for the package manager, then start, and start again if nothing runs
for i in $(seq 1 60); do adb shell pm path sa.urtv.doctor 2>/dev/null | grep -q package: && break; sleep 2; done
adb shell $START
log "automatic checks running"
if ! wait_for "run start" 60; then
  log "no run start yet, starting again"
  adb shell am force-stop sa.urtv.doctor
  adb shell $START
fi
# the doctor's process can be killed under it on a broken image (API 34's Play services crash-loop takes every app that
# used its font provider, which the WebView check does): start the run again, at most twice
started=no
for attempt in 1 2 3; do
  for i in $(seq 1 240); do
    if L | grep -q "keys start"; then started=yes; break; fi
    if [ $i -gt 20 ] && [ -z "$(adb shell pidof sa.urtv.doctor | tr -d '\r')" ]; then log "the doctor's process died (attempt $attempt)"; break; fi
    sleep 2
  done
  [ $started = yes ] && break
  adb logcat -c
  adb shell $START
done
if [ $started != yes ]; then
  log "the key test never started"; L | tail -60; exit 1
fi
sleep 2

press() {   # press <keycode name> [expect a new key line]
  local before; before=$(count "] key {")
  before=$(count "key {")
  adb shell input keyevent "$1"
  local i
  for i in $(seq 1 20); do
    sleep 0.5
    if [ "$(count "key {")" -gt "$before" ]; then return 0; fi
  done
  log "no answer to $1"
  return 1
}

press KEYCODE_DPAD_UP
press KEYCODE_DPAD_DOWN
press KEYCODE_DPAD_RIGHT
press KEYCODE_DPAD_LEFT
press KEYCODE_DPAD_CENTER
press KEYCODE_BACK
press KEYCODE_PROG_RED || true
# the app, settings and voice keys may be taken by the system on some images: Back skips each, as a person would
for k in 190 KEYCODE_SETTINGS KEYCODE_SEARCH; do
  adb shell dumpsys activity activities 2>/dev/null | grep -q "mResumedActivity.*sa.urtv.doctor\|ResumedActivity.*sa.urtv.doctor" || { adb shell $START; sleep 2; }
  press "$k" || press KEYCODE_BACK || true
done
# K2: right then left, 15 times
for i in $(seq 1 15); do
  adb shell input keyevent KEYCODE_DPAD_RIGHT
  adb shell input keyevent KEYCODE_DPAD_LEFT
done
if ! wait_for "report-end" 360; then
  log "no report"; L | tail -80; exit 1
fi
L > "$OUT/logcat-$SDK.txt"
# the report from its parts
grep "report-part" "$OUT/logcat-$SDK.txt" | sed -E 's/.*report-part [0-9]+ //' | tr -d '\n\r' > "$OUT/report-$SDK.json"
node tools/check_report.js "$OUT/report-$SDK.json" || exit 1
node -e '
const r = JSON.parse(require("fs").readFileSync(process.argv[1], "utf8"));
const k1 = r.checks.find((c) => c.id === "K1"), k2 = r.checks.find((c) => c.id === "K2");
const keys = k1.raw.keys;
let bad = [];
for (const k of ["up", "down", "left", "right", "ok", "back"]) if (keys[k] !== "got") bad.push(k + "=" + keys[k]);
// no Home step: the system keeps Home from every app
if (keys.home !== "skipped") bad.push("home=" + keys.home);
if (!k2.raw || k2.raw.n !== 30) bad.push("K2 n=" + (k2.raw && k2.raw.n));
console.log("K1 " + k1.verdict + " " + JSON.stringify(keys) + " K2 " + k2.verdict + " " + JSON.stringify(k2.raw));
for (const c of r.checks) console.log("  " + c.id + " " + c.verdict + " " + c.why);
if (bad.length) { console.error("key test: " + bad.join(", ")); process.exit(1); }
' "$OUT/report-$SDK.json" || exit 1
# 1010b: the check after a restart through its persisted job alone (the boot broadcast ignored, as TCL's boot manager holds it
# back): a debug test arming (no report sent, looks only logged), the job listed, a reboot, the job listed again, both looks
if [ "$SDK" -ge 24 ]; then
  adb logcat -c
  # 1010c: first what 1009 left on the tester's TCL (armed, no look, no job): the next arming must arm again and schedule the job
  adb shell am start -n sa.urtv.doctor/.MainActivity --ez after_leftover true
  wait_for "after leftover 1009 written" 30 || { log "after: no leftover"; exit 1; }
  adb shell am start -n sa.urtv.doctor/.MainActivity --es after_test D-TEST-0000 --ez after_job_only true
  wait_for "after arm arm (was armed true" 30 || { log "after: the leftover was not armed again"; exit 1; }
  wait_for "after armed D-TEST-0000" 30 || { log "after: not armed"; exit 1; }
  wait_for "after job scheduled in .* ok" 30 || { log "after: no job scheduled at arming"; exit 1; }
  sleep 2
  adb shell content call --uri content://sa.urtv.doctor.after --method after_boot >/dev/null 2>&1 || true
  adb shell am broadcast -n sa.urtv.doctor/.AfterBoot -a sa.urtv.doctor.AFTER_BOOT >/dev/null 2>&1 || true
  wait_for "after entry poke after_boot" 20 || { log "after: the provider poke never came in"; exit 1; }
  wait_for "after entry receiver sa.urtv.doctor.AFTER_BOOT" 20 || { log "after: the broadcast poke never came in"; exit 1; }
  L | grep -q "after look 1" && { log "after: a look before any restart"; exit 1; }
  adb shell dumpsys jobscheduler 2>/dev/null | grep -q "sa.urtv.doctor/.AfterJob" || { log "after: no job before the reboot"; exit 1; }
  log "after: job listed, rebooting"
  # a TV in use is awake: keep the emulator out of Doze after the reboot (a sleeping image defers jobs past this test's wait)
  adb shell svc power stayon true || true
  adb reboot
  sleep 10
  adb wait-for-device
  for i in $(seq 1 150); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
  adb shell dumpsys jobscheduler 2>/dev/null | grep -q "sa.urtv.doctor/.AfterJob" || { log "after: the job was not kept across the reboot"; exit 1; }
  log "after: job kept across the reboot"
  adb shell input keyevent KEYCODE_WAKEUP || true
  adb shell dumpsys deviceidle disable >/dev/null 2>&1 || true
  jobs() { adb shell dumpsys jobscheduler 2>/dev/null | grep -A25 "sa.urtv.doctor/.AfterJob" | head -40; }
  wait_for "after look 1 via job" 240 || { log "after: no look 1 from the job"; jobs; exit 1; }
  wait_for "after look 2 via job" 240 || { log "after: no look 2 from the job"; jobs; exit 1; }
  wait_for "after done" 120 || { log "after: not done"; exit 1; }
  L | grep -E "after (entry|look|dry|done|next|boot)" | cut -c1-220
  L > "$OUT/after-$SDK.txt"
fi
log "passed on sdk $SDK"
