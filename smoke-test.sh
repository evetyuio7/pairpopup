#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb install -r GlassHome.apk
adb logcat -c
adb shell am start -W -n com.glasshome.launcher/.HomeActivity
sleep 3
adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.glasshome.launcher/.HomeActivity'
adb shell uiautomator dump /sdcard/glass.xml
adb pull /sdcard/glass.xml /tmp/glass.xml
grep -F 'Search apps' /tmp/glass.xml
coords=$(python3 - <<'PY'
import xml.etree.ElementTree as ET,re
for n in ET.parse('/tmp/glass.xml').getroot().iter('node'):
    if n.get('content-desc')=='Search apps':
        x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
        print((x1+x2)//2,(y1+y2)//2)
        break
else: raise SystemExit('Search button missing')
PY
)
adb shell input tap $coords
sleep 2
adb shell uiautomator dump /sdcard/glass-search.xml
adb pull /sdcard/glass-search.xml /tmp/glass-search.xml
grep -F 'Search apps and categories' /tmp/glass-search.xml
adb shell input text Settings
sleep 1
adb shell uiautomator dump /sdcard/glass-results.xml
adb pull /sdcard/glass-results.xml /tmp/glass-results.xml
grep -F 'Settings' /tmp/glass-results.xml
adb logcat -d -b crash | tee /tmp/glass-crash.txt
if grep -F 'com.glasshome.launcher' /tmp/glass-crash.txt; then exit 1; fi
echo 'PASS: launcher starts, search opens, search accepts input, no crash.'
