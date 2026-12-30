# -*- coding: utf-8 -*-
"""m87 终包（含 ETA 时刻修正）装机复核。"""
import os
import subprocess
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = "emulator-5554"
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"
APK = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home/app/build/outputs/apk/release/app-release.apk"

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--ei ROUTE_REMAIN_TIME_AUTO 960")
LIGHT = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 60073 "
         "--ei trafficLightStatus 1 --ei redLightCountDownSeconds 12")


def adb(*args, timeout=60):
    p = subprocess.run([ADB, "-s", SER] + list(args), capture_output=True, timeout=timeout)
    return p.returncode, p.stdout.decode("utf-8", "replace"), p.stderr.decode("utf-8", "replace")


def shot(name):
    path = os.path.join(OUT, name)
    subprocess.run('%s -s %s exec-out screencap -p > "%s"' % (ADB, SER, path), shell=True)
    return path


for i in range(6):
    rc, out, _ = adb("shell", "echo", "ok", timeout=20)
    if rc == 0 and "ok" in out:
        break
    time.sleep(2)

print(adb("install", "-r", "-d", APK)[1].strip().splitlines()[-1])
adb("shell", "am force-stop cn.wayecai.leghome")
adb("logcat", "-c")
adb("shell", "am start -n cn.wayecai.leghome/.HomeActivity")
time.sleep(2.5)
adb("shell", NAV)
adb("shell", LIGHT)
time.sleep(1.0)
shot("m87_final_light.png")
print("nav shot ok")
time.sleep(7)
shot("m87_final_closed.png")
rc, out, _ = adb("logcat", "-d", "-s", "leghome.ClockScene")
print(out.strip())
rc, out, _ = adb("logcat", "-d", "-b", "crash")
print("crash leghome lines:", len([l for l in out.splitlines() if "leghome" in l]))
