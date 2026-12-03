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

# Cross-package notification content test, on the CI emulator only.
adb install -r fixture-debug.apk
adb shell pm grant com.pulsestack.fixture android.permission.POST_NOTIFICATIONS
adb shell cmd notification allow_listener com.pulsestack.app/com.pulsestack.app.StackListener
sleep 2
adb shell am start -W -n com.pulsestack.fixture/.Post
sleep 2
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.pulsestack.app/.OpenShade
sleep 3
adb shell uiautomator dump /sdcard/pulsestack-ui.xml
adb pull /sdcard/pulsestack-ui.xml /tmp/pulsestack-ui.xml
coords=$(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
root=ET.parse('/tmp/pulsestack-ui.xml').getroot()
for n in root.iter('node'):
    if n.get('text')=='PulseStack fixture message':
        x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
        print((x1+x2)//2,(y1+y2)//2)
        break
else:
    raise SystemExit('Fixture notification title not found')
PY
)
adb shell input tap $coords
sleep 4
adb shell dumpsys activity activities | tee /tmp/stack-destination.txt
grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' /tmp/stack-destination.txt | grep -F 'com.pulsestack.fixture/.Destination'
adb shell uiautomator dump /sdcard/pulsestack-destination.xml
adb pull /sdcard/pulsestack-destination.xml /tmp/pulsestack-destination.xml
grep -F 'Exact notification destination' /tmp/pulsestack-destination.xml
echo 'PASS: tap opened the exact notification destination in a different app.'
