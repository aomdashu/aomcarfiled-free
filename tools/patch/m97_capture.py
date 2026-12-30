# -*- coding: utf-8 -*-
"""导航箭头取证：逐个 ICON 抓导航卡截图，做两版逐像素比对。

  python tools/patch/m97_capture.py m97 dist/legacy-home-m97-release.apk 9,2,3,4,5,8,19,11,15
  python tools/patch/m97_capture.py m98 dist/legacy-home-m98-release.apk 9,2,3,4,5,8,19,11,15

输出到 tmp-reset/m98/<tag>_iconNN.png。第三个参数是 ICON 列表（默认全量）。
"""
import os
import subprocess
import sys
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = "emulator-5554"
ROOT = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"
OUT = os.path.join(ROOT, "tmp-reset", "m98")

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON {icon} --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--ei ROUTE_REMAIN_TIME_AUTO 960")
LIGHT = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 60073 "
         "--ei trafficLightStatus 1 --ei redLightCountDownSeconds 12")

ICONS = [int(x) for x in (sys.argv[3].split(",") if len(sys.argv) > 3 else "9,2,3,4,5,8,19,11,15")]


def adb(*a, timeout=90):
    return subprocess.run([ADB, "-s", SER] + list(a), capture_output=True, timeout=timeout)


def sh(cmd, timeout=90):
    return adb("shell", cmd, timeout=timeout)


def shot(path):
    p = adb("exec-out", "screencap", "-p")
    with open(path, "wb") as f:
        f.write(p.stdout)
    return len(p.stdout)


def main():
    tag = sys.argv[1]
    apk = sys.argv[2]
    os.makedirs(OUT, exist_ok=True)
    adb("connect", "127.0.0.1:16384")
    adb("wait-for-device")
    r = adb("install", "-r", "-d", apk)
    print("install:", r.stdout.decode("utf-8", "replace").strip()[-60:])
    sh("settings put system accelerometer_rotation 0")
    sh("settings put system user_rotation 1")
    sh("cmd window user-rotation lock 1")
    sh("wm size reset")
    sh("wm density 280")
    # 高德在导航时每秒发自己的 10001，会把注入的 ICON 盖掉（m84 同一条教训），
    # 取证前必须先把它停掉，否则抓到的箭头是真实路况的、跟注入对不上。
    sh("am force-stop com.autonavi.amapauto")
    sh("am force-stop cn.wayecai.leghome")
    time.sleep(1)
    sh("am start -n cn.wayecai.leghome/.HomeActivity")
    time.sleep(3)
    d = sh("dumpsys window displays").stdout.decode("utf-8", "replace")
    for line in d.splitlines():
        if "cur=" in line:
            print(line.strip()[:120])
            break
    for icon in ICONS:
        sh(LIGHT)
        sh(NAV.format(icon=icon))
        time.sleep(0.8)
        n = shot(os.path.join(OUT, "%s_icon%02d.png" % (tag, icon)))
        print("icon", icon, "shot", n)


if __name__ == "__main__":
    main()
