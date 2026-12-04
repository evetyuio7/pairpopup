#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -r MiloCall.apk
adb logcat -c
adb shell am start -W -n com.milocall.app/.MainActivity
sleep 3
adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.milocall.app/.MainActivity'
adb shell uiautomator dump /sdcard/milo.xml
adb pull /sdcard/milo.xml /tmp/milo.xml
grep -F 'Milo Call' /tmp/milo.xml
grep -F 'Grant notification access' /tmp/milo.xml
adb logcat -d -b crash | tee /tmp/milo-crash.txt
if grep -F 'com.milocall.app' /tmp/milo-crash.txt; then exit 1; fi
echo 'PASS: dashboard starts without an account or special permissions.'
