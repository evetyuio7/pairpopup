#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb install -r Caustic.apk
adb logcat -c
adb shell am start -W -n com.caustic.launcher/.Home
sleep 4
adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.caustic.launcher/.Home'
adb exec-out screencap -p > caustic-home.png
adb shell uiautomator dump /sdcard/caustic.xml
adb pull /sdcard/caustic.xml /tmp/caustic.xml
coords=$(python3 - <<'PY'
import xml.etree.ElementTree as E,re
for n in E.parse('/tmp/caustic.xml').getroot().iter('node'):
    if n.get('content-desc')=='⌕ Search' or n.get('text')=='⌕ Search':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
else: raise SystemExit('Search button missing')
PY
)
adb shell input tap $coords
sleep 2
adb shell input text Settings
sleep 1
adb exec-out screencap -p > caustic-search.png
adb shell uiautomator dump /sdcard/caustic-search.xml
adb pull /sdcard/caustic-search.xml /tmp/caustic-search.xml
grep -F 'Settings' /tmp/caustic-search.xml
adb logcat -d -s CausticOptics:E AndroidRuntime:E > caustic-runtime.txt
if grep -E 'AGSL unavailable|FATAL EXCEPTION' caustic-runtime.txt; then exit 1; fi
echo 'PASS: launcher starts, search accepts input, no logged shader error.'
