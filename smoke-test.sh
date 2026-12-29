#!/usr/bin/env bash
set -euo pipefail
adb wait-for-device
measure_returns() {
  local version="$1"
  adb logcat -c
  for attempt in 1 2 3; do
    adb shell am start -W -a android.settings.SETTINGS
    sleep 1
    adb shell am start -W -n com.caustic.launcher/.Home -a android.intent.action.MAIN -c android.intent.category.HOME
    sleep 1
  done
  adb logcat -d -s CausticPerf:I > "/tmp/returns-$version.txt"
  sed "s/^/$version /" "/tmp/returns-$version.txt" | tee -a caustic-timings.txt
}

adb install Caustic-previous-test.apk
adb shell am start -W -n com.caustic.launcher/.Home
sleep 2
adb shell am force-stop com.caustic.launcher
# Seed ordinary launcher preferences in the isolated debug emulator, not on a real user's phone.
cat > /tmp/old-layout.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
 <boolean name="initialized" value="true" />
 <boolean name="welcome" value="true" />
 <boolean name="auto_add" value="false" />
 <int name="refraction" value="117" />
 <string name="mode">Tinted</string>
 <string name="pages">[[],[],[]]</string>
 <string name="dock">[]</string>
 <string name="folders">[]</string>
 <string name="widgets">[]</string>
</map>
XML
adb shell run-as com.caustic.launcher mkdir -p shared_prefs
adb shell 'run-as com.caustic.launcher sh -c "cat > shared_prefs/caustic.xml"' < /tmp/old-layout.xml
sed -e 's/name="initialized" value="true"/name="initialized" value="false"/' /tmp/old-layout.xml >/tmp/cold-layout.xml
adb shell 'run-as com.caustic.launcher sh -c "cat > shared_prefs/caustic.xml"' </tmp/cold-layout.xml
adb shell am start -W -n com.caustic.launcher/.Home
sleep 3
measure_returns 2.2
adb shell am force-stop com.caustic.launcher
adb shell 'run-as com.caustic.launcher sh -c "cat > shared_prefs/caustic.xml"' < /tmp/old-layout.xml
adb install -r Caustic.apk
adb shell run-as com.caustic.launcher cat shared_prefs/caustic.xml | grep -F 'name="refraction" value="117"'
echo 'PASS: previous source upgraded using same certificate; stored settings survive.'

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
grep -F 'Backup / restore' /tmp/customize.xml
grep -F 'Manage pages' /tmp/customize.xml
adb exec-out screencap -p > caustic-customize.png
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

# Only for the CI emulator. Exercise singleTask Home with a populated layout in a fresh process.
adb shell input keyevent 4
adb shell am force-stop com.caustic.launcher
sed -e 's/name="initialized" value="true"/name="initialized" value="false"/' /tmp/old-layout.xml >/tmp/cold-layout.xml
adb shell 'run-as com.caustic.launcher sh -c "cat > shared_prefs/caustic.xml"' </tmp/cold-layout.xml
adb shell am start -W -n com.caustic.launcher/.Home
sleep 3
adb shell run-as com.caustic.launcher cat shared_prefs/caustic.xml >/tmp/before.xml
grep -q 'com.android.settings' /tmp/before.xml
measure_returns 2.3
if grep -Eq 'app_list_full|shader_setup' /tmp/returns-2.3.txt; then exit 1; fi
test "$(grep -c 'interactive ms=' /tmp/returns-2.3.txt)" -ge 3
for attempt in 1 2 3; do adb shell am start -W -n com.caustic.launcher/.Home; done
adb shell am force-stop com.caustic.launcher
adb shell am start -W -n com.caustic.launcher/.Home
sleep 3
adb shell run-as com.caustic.launcher cat shared_prefs/caustic.xml >/tmp/after.xml
python3 - <<'PY'
import xml.etree.ElementTree as ET
def layout(path):
    return {n.get('name'):n.text for n in ET.parse(path).getroot() if n.get('name') in ('pages','dock','folders')}
before=layout('/tmp/before.xml')
assert len(before)==3 and before==layout('/tmp/after.xml')
PY
python3 tools/emulator_checks.py
adb logcat -d -s CausticOptics:E AndroidRuntime:E >> caustic-runtime.txt
if grep -E 'AGSL unavailable|FATAL EXCEPTION' caustic-runtime.txt; then exit 1; fi
echo 'PASS: three Settings returns, repeated Home intents and saved layout after process restart'
