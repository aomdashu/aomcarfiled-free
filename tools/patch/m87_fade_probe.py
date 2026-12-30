# -*- coding: utf-8 -*-
"""m87 证据：抓「导航卡 → 表盘」交叉淡化的中间帧。

本机 screencap 一帧约 0.5s，而过渡只有 300ms —— 单次抓帧很可能整段跳过，
所以按「注入 → 到点连拍」重复多次，直到抓到同时含两套场景的中间帧：
导航卡特征（中段胶囊亮像素）在淡出过程中下降，同时表盘大字特征在上升。
"""
import os
import subprocess
import sys

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = os.environ.get("ADB_SERIAL", "emulator-5554")
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"
ATTEMPTS = int(sys.argv[1]) if len(sys.argv) > 1 else 6

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--es ETA_TEXT \"预计09:55到达\"")

W, H = 1280, 720


def adb(*args, timeout=120):
    p = subprocess.run([ADB, "-s", SER] + list(args), capture_output=True, timeout=timeout)
    return p.returncode, p.stdout, p.stderr


def metrics(data, base):
    navp = 0
    for y in range(140, 182):
        o = base + (y * W + 790) * 4
        for x in range(790, 1015):
            if data[o] > 150 and data[o + 1] > 150 and data[o + 2] > 150:
                navp += 1
            o += 4
    dialp = 0
    for y in range(55, 140):
        o = base + (y * W + 830) * 4
        for x in range(830, 1050):
            if data[o] > 140 and data[o + 1] > 140 and data[o + 2] > 140:
                dialp += 1
            o += 4
    return navp, dialp


best = None
for attempt in range(1, ATTEMPTS + 1):
    script = ("rm -rf /sdcard/m87g; mkdir -p /sdcard/m87g; %s >/dev/null; sleep 4.55; "
              "for i in $(seq 1 9); do screencap /sdcard/m87g/f$i.raw; done; "
              "cat /sdcard/m87g/f*.raw > /sdcard/m87go.raw" % NAV)
    adb("shell", script, timeout=180)
    raw = os.path.join(OUT, "m87_fade_try%d.raw" % attempt)
    with open(raw, "wb") as f:
        subprocess.run([ADB, "-s", SER, "exec-out", "cat", "/sdcard/m87go.raw"],
                       stdout=f, timeout=300)
    adb("shell", "rm -rf /sdcard/m87g /sdcard/m87go.raw", timeout=60)
    data = open(raw, "rb").read()
    n = len(data) // (16 + W * H * 4)
    fb = 16 + W * H * 4
    print("--- attempt %d frames=%d" % (attempt, n))
    for i in range(n):
        navp, dialp = metrics(data, i * fb + 16)
        print("   f%d nav_pill=%4d dial_digits=%5d" % (i + 1, navp, dialp))
        # 中间帧：导航卡正在淡出（不是 301 满值也不是 0），且表盘已出现
        if 8 < navp < 260 and dialp > 250:
            best = (attempt, i + 1, navp, dialp, raw)
    if best:
        break

print("BEST:", best)
