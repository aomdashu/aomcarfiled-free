# -*- coding: utf-8 -*-
"""m87 终包（22:16 / 457031B）装机复核：夜间态导航卡 + 场景过渡 + 收起时机。"""
import os
import subprocess
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = "emulator-5554"
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3")


def adb(*args, timeout=40):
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

print("== launch ==")
adb("shell", "am force-stop cn.wayecai.leghome")
adb("logcat", "-c")
rc, out, _ = adb("shell", "am start -n cn.wayecai.leghome/.HomeActivity", timeout=30)
print(out.strip().splitlines()[-1] if out.strip() else "start rc=%d" % rc)
time.sleep(2.5)
shot("m87_final_dial.png")

print("== inject nav ==")
t0 = time.time()
adb("shell", NAV, timeout=40)
time.sleep(0.10)
shot("m87_final_fade.png")
time.sleep(1.6)
shot("m87_final_nav.png")

print("== wait close ==")
end = time.time() + 9
while time.time() < end:
    time.sleep(1.0)
shot("m87_final_closed.png")
print("elapsed %.1fs" % (time.time() - t0))

print("== logcat ClockScene ==")
rc, out, _ = adb("logcat", "-d", "-s", "leghome.ClockScene", timeout=40)
print(out.strip())

print("== crash buffer ==")
rc, out, _ = adb("logcat", "-d", "-b", "crash", timeout=40)
print("crash lines:", len([l for l in out.splitlines() if "leghome" in l]))
