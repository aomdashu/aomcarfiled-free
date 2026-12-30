# -*- coding: utf-8 -*-
"""m87 证据：结束导航（广播静默）后导航卡收起的耗时测量。

判定特征：中段胶囊区域（x 790..1015, y 140..182）的亮像素数。
导航卡在该区有胶囊描边 + 白色路名（实测 >=300），表盘态为 0。
"""
import os
import subprocess
import sys
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = os.environ.get("ADB_SERIAL", "emulator-5554")
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"
LABEL = sys.argv[1] if len(sys.argv) > 1 else "m87"

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3")


def adb(*args, timeout=40):
    p = subprocess.run([ADB, "-s", SER] + list(args),
                       capture_output=True, timeout=timeout)
    return p.returncode, p.stdout, p.stderr


def ensure():
    for _ in range(6):
        rc, out, _e = adb("shell", "echo", "ok", timeout=30)
        if rc == 0 and b"ok" in out:
            return True
        adb("connect", SER, timeout=15)
        time.sleep(2)
    return False


def score(path):
    from PIL import Image
    im = Image.open(path).convert("RGB")
    n = 0
    for y in range(140, 182):
        for x in range(790, 1015):
            r, g, b = im.getpixel((x, y))
            if r > 150 and g > 150 and b > 150:
                n += 1
    return n


ensure()
shot = os.path.join(OUT, "timing_tmp.png")

# 先确认当前是表盘态
adb("shell", "screencap", "-p", timeout=30)
subprocess.run("%s -s %s exec-out screencap -p > \"%s\"" % (ADB, SER, shot),
               shell=True)
print("pre  score", score(shot))

t0 = time.time()
rc, out, err = adb("shell", NAV, timeout=40)
t_inject = time.time() - t0
print("inject rc=%d dt=%.2fs" % (rc, t_inject))

rows = []
seen = False
last_positive = None
end = time.time() + 18
while time.time() < end:
    subprocess.run("%s -s %s exec-out screencap -p > \"%s\"" % (ADB, SER, shot),
                   shell=True)
    el = time.time() - t0
    s = score(shot)
    rows.append((el, s))
    if s > 120:
        seen = True
        last_positive = el
    elif seen:
        rows.append((el, s))
        break
    time.sleep(0.05)

for el, s in rows:
    print("  t=%.2fs score=%d" % (el, s))
print("%s: nav seen=%s, last nav frame t=%.2fs, closed t=%.2fs"
      % (LABEL, seen, last_positive or -1, rows[-1][0]))
