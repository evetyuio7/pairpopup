"""Measure real Home button returns. Does not change roles, permissions, app data or log buffers."""
import argparse
import re
import statistics
import subprocess
import time

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=25).strip()

parser=argparse.ArgumentParser()
parser.add_argument("--home",default="com.caustic.launcher.preview")
parser.add_argument("--camera",required=True,help="camera package")
parser.add_argument("--game",required=True,help="game package")
parser.add_argument("--runs",type=int,default=5)
parser.add_argument("--settle",type=float,default=4)
opts=parser.parse_args()
home=adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.MAIN","-c","android.intent.category.HOME")
if not home.splitlines() or not home.splitlines()[-1].startswith(opts.home+"/"):
    raise SystemExit("Select "+opts.home+" as default Home and dismiss first-run prompts first.")
adb("shell","input","keyevent","KEYCODE_HOME")
time.sleep(2)
print("Values are milliseconds from onResume. Process restarts are excluded.")
failed=False
for package in ["com.android.chrome","com.whatsapp","com.instagram.android",opts.camera,opts.game]:
    if not re.fullmatch(r"[\w.]+",package): raise SystemExit("Invalid package name")
    data=[]
    for i in range(opts.runs):
        pid=adb("shell","pidof",opts.home)
        start=adb("shell","am","start","-W","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-p",package)
        if "Status: ok" not in start:
            print(package,"unavailable")
            break
        time.sleep(opts.settle)
        if not any(package+"/" in s and "ResumedActivity" in s for s in adb("shell","dumpsys","activity","activities").splitlines()):
            print(package,"did not reach foreground")
            break
        stamp=adb("shell","date","+%s.%3N")
        adb("shell","input","keyevent","KEYCODE_HOME")
        time.sleep(1.5)
        if adb("shell","pidof",opts.home)!=pid:
            print(package,i+1,"process restart")
            continue
        logs=adb("logcat","-d","-T",stamp,"--pid="+pid,"-s","CausticPerf:I")
        values={k:float(v) for k,v in re.findall(r"(activity_resume|first_frame|interactive) ms=([0-9.]+)",logs)}
        if len(values)<3 or "app_list_full" in logs or "shader_setup" in logs:
            print(package,i+1,"missing markers or unexpected full rebuild",values)
            continue
        data.append(values["interactive"])
        print(package,i+1,values)
    if data:
        print(package,"warm samples",len(data),"median",statistics.median(data),"worst",max(data))
    if len(data)!=opts.runs or any(x>=300 for x in data): failed=True
raise SystemExit(1 if failed else 0)
