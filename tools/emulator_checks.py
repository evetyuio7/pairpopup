"""Isolated emulator checks. Changes the test launcher's preferences and test system settings."""
import re
import subprocess
import time
from pathlib import Path
import xml.etree.ElementTree as XML

def adb(*args):
    return subprocess.check_output(["adb",*args],timeout=30,text=True).strip()

def shell(*args):
    return adb("shell",*args)

assert shell("getprop","ro.kernel.qemu")=="1", "Use a disposable emulator"
app="com.caustic.launcher"
def prefs():
    return shell("run-as",app,"cat","shared_prefs/caustic.xml")

def click(prefix,scrolls=0):
    time.sleep(.6)
    shell("uiautomator","dump","/sdcard/check.xml")
    nodes=list(XML.fromstring(adb("exec-out","cat","/sdcard/check.xml")).iter("node"))
    for n in nodes:
        if n.get("text","").startswith(prefix) or n.get("content-desc","").startswith(prefix) or n.get("class")==prefix:
            x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
            shell("input","tap",str((x+r)//2),str((y+b)//2))
            return
    if scrolls>0:
        for n in nodes:
            if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true":
                x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
                shell("input","swipe",str((x+r)//2),str(b-35),str((x+r)//2),str((y+b)//2),"500")
                return click(prefix,scrolls-1)
    raise AssertionError("Missing control "+prefix)

def until(test):
    for _ in range(20):
        if test():return
        time.sleep(.25)
    raise AssertionError("Expected updated launcher state")

adb("install","fixture.apk")
until(lambda:"com.caustic.emulatorfixture/" in prefs())
adb("uninstall","com.caustic.emulatorfixture")
until(lambda:"com.caustic.emulatorfixture/" not in prefs())
print("PASS: package addition and removal")
click("⚙ Customize")
click("Unlock Pro")
click("android.widget.EditText")
shell("input","text",Path("test-license.txt").read_text().strip())
time.sleep(.6)
# Hide the keyboard if showing. Back without an IME would close the license panel.
if "mInputShown=true" in shell("dumpsys","input_method"):
    shell("input","keyevent","4")
click("Activate Pro")
until(lambda:'name="pro_license"' in prefs())
shell("am","force-stop",app)
shell("am","start","-W","-n",app+"/.Home")
time.sleep(2)
click("⚙ Customize")
click("Dynamic Island · Off",2)
until(lambda:'name="island" value="true"' in prefs())
print("PASS: offline Pro entry, verification after restart and island toggle")
shell("cmd","notification","allow_listener",app+"/.Badges")
time.sleep(2)
shell("cmd","notification","post","-t","Caustic","caustic-count","Count")
time.sleep(1)
until(lambda:"badge_refresh" in adb("logcat","-d","-s","CausticPerf:I"))
click("Open Notification Center")
click("Done")
print("PASS: notification listener refresh and island opens center")
shell("cmd","notification","disallow_listener",app+"/.Badges")
# The display change also checks that controls stay reachable after a new wallpaper source.
click("⚙ Customize")
click("Wallpaper",3)
click("Lagoon")
until(lambda:'name="wall" value="2"' in prefs())
print("PASS: wallpaper preset change")
shell("wm","size","900x1700")
time.sleep(2)
shell("wm","size","reset")
time.sleep(2)
click("⚙ Customize")
click("Done")
print("PASS: resize and restore")
