#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb install -r ThumbArc.apk
adb logcat -c
adb shell am start -W -n com.thumbarc.app/.MainActivity
sleep 3
adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.thumbarc.app/.MainActivity'
adb shell uiautomator dump /sdcard/thumb.xml
adb pull /sdcard/thumb.xml /tmp/thumb.xml
grep -F 'ThumbArc' /tmp/thumb.xml
grep -F 'Turn overlay OFF' /tmp/thumb.xml
adb logcat -d -b crash | tee /tmp/thumb-crash.txt
if grep -F 'com.thumbarc.app' /tmp/thumb-crash.txt; then exit 1; fi
echo 'PASS: ThumbArc dashboard opens without accessibility access.'
