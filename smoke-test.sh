#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -r PulseStack.apk
adb logcat -c
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.pulsestack.app/.OpenShade
sleep 4
adb shell dumpsys activity activities | tee /tmp/stack-activities.txt
grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' /tmp/stack-activities.txt | grep -F 'com.pulsestack.app/.OpenShade'
adb shell uiautomator dump /sdcard/pulsestack-ui.xml
adb pull /sdcard/pulsestack-ui.xml /tmp/pulsestack-ui.xml
grep -F 'Notification Centre' /tmp/pulsestack-ui.xml
! grep -F 'The shade could not start' /tmp/pulsestack-ui.xml
adb shell input keyevent KEYCODE_BACK
sleep 2
if adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.pulsestack.app/.OpenShade'; then echo 'Shade did not close'; exit 1; fi
adb logcat -d -b crash | tee /tmp/pulsestack-crash.txt
if grep -F 'com.pulsestack.app' /tmp/pulsestack-crash.txt; then exit 1; fi
echo 'PASS: shade launcher opens, stays foreground, renders UI and closes via Back.'
