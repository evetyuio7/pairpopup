#!/usr/bin/env bash
set -euo pipefail
device() {
  timeout --kill-after=5s 40s adb -s emulator-5554 "$@"
}
diagnose() {
  local rc=$?
  if [[ -n "${log_pid:-}" ]]; then kill "$log_pid" 2>/dev/null || true; fi
  if (( rc != 0 )) && [[ -s /tmp/milo-ui.log ]]; then
    tail -n 60 /tmp/milo-ui.log
  fi
  timeout 8s adb devices -l || true
  timeout 8s adb -s emulator-5554 logcat -b crash -d || true
}
trap diagnose EXIT
device wait-for-device
device shell input keyevent KEYCODE_WAKEUP
device shell wm dismiss-keyguard
device install -r MiniMilo.apk
device install -r checks.apk
mkdir -p screenshots
# Retain lifecycle and renderer diagnostics even if the emulator disconnects.
adb -s emulator-5554 logcat -T 1 -v brief 'ActivityTaskManager:I' 'AndroidRuntime:E' 'OpenGLRenderer:W' 'SurfaceFlinger:W' '*:S' > /tmp/milo-ui.log 2>&1 &
log_pid=$!
echo 'Running Mini Milo device checks'
timeout --kill-after=5s 120s adb -s emulator-5554 shell am instrument -w com.minimilo.app.test/com.minimilo.app.MiloChecks | tee /tmp/checks.log
grep -q 'MINI_MILO_PASS' /tmp/checks.log
echo 'Saving test face'
device exec-out run-as com.minimilo.app cat files/toy.png > screenshots/toy.png
test -s screenshots/toy.png
echo 'Checking fresh launch'
device shell am start -W -n com.minimilo.app/.MainActivity
sleep 2
device shell uiautomator dump /sdcard/modes.xml
device shell cat /sdcard/modes.xml | grep -F 'Toy mode'
device shell dumpsys activity activities | grep -F 'com.minimilo.app/.MainActivity'
device logcat -b crash -d > /tmp/crash.log
if grep -F 'com.minimilo.app' /tmp/crash.log; then exit 1; fi
