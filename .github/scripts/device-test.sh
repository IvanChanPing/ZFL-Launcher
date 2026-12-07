#!/usr/bin/env bash
# Drives the preview launcher on the emulator: install, make it Home, open/close apps from Home
# with a screen recording of each, and save screenshots, UI dumps and logs into out/.
set -x
OUT=out; mkdir -p "$OUT"
PKG=com.zfl.launcher.preview
APK=$(ls app/build/outputs/apk/debug/*.apk | head -1)
adb install -r -g "$APK"
adb shell cmd package set-home-activity "$PKG/com.zfl.launcher.MainActivity"
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb logcat -c

shot() { adb exec-out screencap -p > "$OUT/$1.png"; adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null; }

adb shell input keyevent KEYCODE_HOME; sleep 8; shot 01-home
# Some first runs show a setup screen; record what is there, press back/home and look again.
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input keyevent KEYCODE_HOME; sleep 5; shot 02-home-again

# Centres of app icons on Home, found by their label or description in the UI dump.
python3 - "$OUT/02-home-again.xml" > "$OUT/targets.txt" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = ["Settings", "Chrome", "Clock", "Contacts", "Camera", "Calendar", "Files", "Messages", "Phone", "Photos", "Gallery", "Maps", "YouTube", "Gmail"]
found = {}
for n in ET.parse(sys.argv[1]).iter("node"):
    label = (n.get("text") or "") or (n.get("content-desc") or "")
    if label in want and label not in found:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        found[label] = ((x1 + x2) // 2, (y1 + y2) // 2)
for k, (x, y) in found.items():
    print(k, x, y)
PY
cat "$OUT/targets.txt"

# One pass per theme. adb reads stdin, so the target list goes in on fd 3 (a plain `while read`
# loop stopped after the first app because adb swallowed the rest of the list).
run_apps() {
  mode=$1
  i=0
  while read -r name x y <&3; do
    i=$((i + 1)); [ "$i" -gt 4 ] && break
    adb shell screenrecord --time-limit 8 "/sdcard/rec-$mode-$i.mp4" </dev/null &
    rec=$!
    sleep 1
    adb shell input tap "$x" "$y" </dev/null
    sleep 3.5
    adb exec-out screencap -p > "$OUT/app-$mode-$i-$name-open.png" </dev/null
    adb shell input keyevent KEYCODE_HOME </dev/null
    wait "$rec"
    adb pull "/sdcard/rec-$mode-$i.mp4" "$OUT/rec-$mode-$i-$name.mp4" </dev/null
    sleep 2
  done 3< "$OUT/targets.txt"
}
run_apps light
adb shell cmd uimode night yes </dev/null
sleep 6; shot 03-home-dark
run_apps dark
adb shell cmd uimode night no </dev/null

adb logcat -d -s ZFLSPLASH:I > "$OUT/zflsplash.log"
adb logcat -d > "$OUT/logcat.txt"
adb shell dumpsys activity activities > "$OUT/activities.txt"
ls -l "$OUT"
