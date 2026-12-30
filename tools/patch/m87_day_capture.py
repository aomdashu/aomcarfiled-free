# -*- coding: utf-8 -*-
"""m87 日间主题取证：临时 night_mode=0 抓图，随后按原始字节整文件写回。"""
import hashlib
import os
import subprocess
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = "emulator-5554"
P = "/data/data/cn.wayecai.leghome/shared_prefs/legacy_home.xml"
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--ei ROUTE_REMAIN_TIME_AUTO 960")
LIGHT = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 60073 "
         "--ei trafficLightStatus 1 --ei redLightCountDownSeconds 12")


def adb(*args, timeout=60):
    p = subprocess.run([ADB, "-s", SER] + list(args), capture_output=True, timeout=timeout)
    return p.returncode, p.stdout, p.stderr


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


for i in range(6):
    rc, out, _ = sh("echo ok", timeout=20)
    if rc == 0 and b"ok" in out:
        break
    time.sleep(2)

# 1) 备份当前（night_mode=1）原始字节
sh("am force-stop cn.wayecai.leghome")
rc, raw, _ = adb("exec-out", "cat", P)
print("backup bytes", len(raw), hashlib.sha256(raw).hexdigest()[:20])
open(os.path.join(OUT, "prefs_m87_night.xml"), "wb").write(raw)

if b'name="night_mode" value="1"' not in raw:
    raise SystemExit("当前 night_mode 不是 1，先人工确认后再取证")

# 2) 改为日间
day = raw.replace(b'name="night_mode" value="1"', b'name="night_mode" value="0"')
tmp = os.path.join(OUT, "prefs_m87_day.xml")
open(tmp, "wb").write(day)
adb("push", tmp, "/data/local/tmp/lh_day.xml")
sh("cp /data/local/tmp/lh_day.xml %s; chown u0_a59:u0_a59 %s; chmod 660 %s" % (P, P, P))
print("day grep:", sh("grep -o 'night_mode. value=.0.' %s" % P)[1].decode().strip())

# 3) 抓日间图
sh("am start -n cn.wayecai.leghome/.HomeActivity")
time.sleep(2.5)
sh(NAV)
sh(LIGHT)
time.sleep(1.0)
subprocess.run('%s -s %s exec-out screencap -p > "%s"'
               % (ADB, SER, os.path.join(OUT, "m87_final_day.png")), shell=True)
print("day shot ok")

# 4) 还原原始字节
sh("am force-stop cn.wayecai.leghome")
adb("push", os.path.join(OUT, "prefs_m87_night.xml"), "/data/local/tmp/lh_night.xml")
sh("cp /data/local/tmp/lh_night.xml %s; chown u0_a59:u0_a59 %s; chmod 660 %s" % (P, P, P))
rc, back, _ = adb("exec-out", "cat", P)
print("restored bytes", len(back), hashlib.sha256(back).hexdigest()[:20],
      "identical", back == raw)
sh("am start -n cn.wayecai.leghome/.HomeActivity")
