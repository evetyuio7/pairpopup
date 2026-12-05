#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
adb install -r Caustic.apk
adb logcat -c
adb shell am start -W -n com.caustic.launcher/.Home
sleep 4
adb shell uiautomator dump /sdcard/welcome.xml
adb pull /sdcard/welcome.xml /tmp/welcome.xml
explore=$(python3 - <<'PY'
import xml.etree.ElementTree as E,re
for n in E.parse('/tmp/welcome.xml').getroot().iter('node'):
    if (n.get('text') or '').lower()=='explore':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
PY
)
if [ -n "$explore" ]; then adb shell input tap $explore; sleep 1; fi
adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | grep -F 'com.caustic.launcher/.Home'
adb exec-out screencap -p > caustic-home.png
adb shell uiautomator dump /sdcard/settings-entry.xml
adb pull /sdcard/settings-entry.xml /tmp/settings-entry.xml
gear=$(python3 - <<'PY'
import xml.etree.ElementTree as E,re
for n in E.parse('/tmp/settings-entry.xml').getroot().iter('node'):
    if n.get('content-desc')=='⚙ Customize':
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
else: raise SystemExit('Customize button missing')
PY
)
adb shell input tap $gear
sleep 1
adb shell uiautomator dump /sdcard/customize.xml
adb pull /sdcard/customize.xml /tmp/customize.xml
grep -F 'Set default launcher' /tmp/customize.xml
grep -F 'Appearance' /tmp/customize.xml
adb shell input keyevent 4
sleep 1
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
