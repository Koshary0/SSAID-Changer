#!/usr/bin/env bash
set -uo pipefail
APK="${1:?Usage: emulator-smoke.sh <apk>}"
PACKAGE="com.ssaid.changer"
ACTIVITY="$PACKAGE/.ui.MainActivity"
DEADLINE_SECONDS=300

log() {
  echo "[smoke] $*"
}

dump_ui() {
  adb shell uiautomator dump /sdcard/window_dump.xml > /dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml window_dump.xml > /dev/null 2>&1 || return 1
  [ -s window_dump.xml ]
}

dialog_button_center() {
  python3 - "$1" <<'PYEOF'
import re
import sys

label = sys.argv[1]
try:
    xml = open("window_dump.xml", encoding="utf-8", errors="ignore").read()
except OSError:
    sys.exit(1)
for node in re.findall(r"<node [^>]*>", xml):
    text = re.search(r'text="([^"]*)"', node)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if text and bounds and text.group(1).strip().lower() == label:
        x1, y1, x2, y2 = (int(value) for value in bounds.groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        sys.exit(0)
sys.exit(1)
PYEOF
}

dismiss_system_dialog() {
  grep -q 'package="android"' window_dump.xml || return 1
  grep -qE 'resource-id="android:id/(parentPanel|alertTitle|button1|button2)"' \
    window_dump.xml || return 1
  log "System dialog is covering the UI; its texts are:"
  grep -o 'text="[^"]*"' window_dump.xml | grep -v 'text=""' | head -20 || true
  adb exec-out screencap -p > emulator-dialog.png 2>/dev/null || true
  local center
  if center="$(dialog_button_center wait)"; then
    log "Tapping the dialog Wait button at $center"
    adb shell input tap $center || true
  elif center="$(dialog_button_center ok)"; then
    log "Tapping the dialog OK button at $center"
    adb shell input tap $center || true
  else
    log "Dismissing the dialog with Back"
    adb shell input keyevent 4 || true
  fi
  sleep 2
  return 0
}

app_is_top_resumed() {
  adb shell dumpsys activity activities 2>/dev/null \
    | grep -q "topResumedActivity=.*$PACKAGE/.ui.MainActivity"
}

launch_app() {
  adb shell input keyevent 82 > /dev/null 2>&1 || true
  adb shell wm dismiss-keyguard > /dev/null 2>&1 || true
  adb shell am start -n "$ACTIVITY" > /dev/null 2>&1 || true
}

fail() {
  echo "Emulator smoke test failed: $1" >&2
  adb exec-out screencap -p > emulator-main.png 2>/dev/null || true
  dump_ui || true
  adb shell dumpsys activity activities > activities.txt 2>/dev/null || true
  adb logcat -d -t 400 > logcat.txt 2>/dev/null || true
  grep -i -E "ssaid|AndroidRuntime|FATAL" logcat.txt 2>/dev/null | tail -40 || true
  head -c 4000 window_dump.xml 2>/dev/null || true
  echo >&2
  exit 1
}

adb wait-for-device || fail "adb wait-for-device timed out"
booted=""
for attempt in $(seq 1 60); do
  booted="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  [ "$booted" = "1" ] && break
  sleep 2
done
[ "$booted" = "1" ] || fail "emulator did not finish booting"
log "Emulator booted; installing $APK"
adb install -r "$APK" || fail "adb install failed"
launch_app

found=0
dialog_taps=0
started="$(date +%s)"
last_launch="$started"
attempt=0
while [ $(( $(date +%s) - started )) -lt "$DEADLINE_SECONDS" ]; do
  attempt=$((attempt + 1))
  sleep 2
  if ! dump_ui; then
    log "Attempt $attempt: UI dump unavailable, retrying"
    continue
  fi
  if grep -q 'text="SSAID Changer"' window_dump.xml \
      && grep -q "package=\"$PACKAGE\"" window_dump.xml; then
    found=1
    log "Attempt $attempt: main screen title found in UI dump"
    break
  fi
  if dismiss_system_dialog; then
    dialog_taps=$((dialog_taps + 1))
    if [ "$dialog_taps" -ge 3 ]; then
      log "System dialog persists; force-stopping and relaunching app"
      adb shell am force-stop "$PACKAGE" > /dev/null 2>&1 || true
      sleep 2
      dialog_taps=0
    fi
    launch_app
    last_launch="$(date +%s)"
    continue
  fi
  now="$(date +%s)"
  if [ $((now - last_launch)) -ge 20 ]; then
    if app_is_top_resumed; then
      log "Attempt $attempt: app is top-resumed but title not in dump yet"
    else
      log "Attempt $attempt: app is not top-resumed, relaunching"
      launch_app
    fi
    last_launch="$now"
  fi
done

[ "$found" = "1" ] || fail "main screen title not found in UI dump"
adb exec-out screencap -p > emulator-main.png 2>/dev/null || true
app_is_top_resumed || fail "MainActivity is not the top resumed activity"
adb shell pidof "$PACKAGE" > /dev/null || fail "app process is not running"
log "Emulator smoke test passed"
