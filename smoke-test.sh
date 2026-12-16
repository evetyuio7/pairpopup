#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -r MiniMilo.apk
adb install -r checks.apk
adb logcat -c
mkdir -p screenshots
trap 'adb logcat -b crash -d' EXIT
adb shell am instrument -w com.minimilo.app.test/com.minimilo.app.MiloChecks | tee /tmp/checks.log
grep -q 'MINI_MILO_PASS' /tmp/checks.log
adb exec-out run-as com.minimilo.app cat files/toy.png > screenshots/toy.png
adb shell am start -W -n com.minimilo.app/.MainActivity
sleep 2
adb shell uiautomator dump /sdcard/modes.xml
adb shell cat /sdcard/modes.xml | grep -F 'Toy mode'
adb exec-out screencap -p > screenshots/choose.png
adb shell dumpsys activity activities | grep -F 'com.minimilo.app/.MainActivity'
if adb logcat -b crash -d | grep -F 'com.minimilo.app'; then exit 1; fi
