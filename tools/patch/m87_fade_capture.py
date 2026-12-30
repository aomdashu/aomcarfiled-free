# -*- coding: utf-8 -*-
"""m87 证据：导航卡 ↔ 表盘 切换的交叉淡化抓帧。

做法：设备端一次 shell 里「注入导航广播 → sleep 到收窗前 → 连拍 N 张 raw」，
再把显式文件列表 cat 成一个文件拉回（输出名与帧名不同前缀，避免自我追加）。
解析：raw = 16 字节头 + 1280*720*4。
"""
import os
import subprocess
import sys

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = os.environ.get("ADB_SERIAL", "emulator-5554")
OUT = r"C:/Users/AOMMASTER/WorkBuddy/2026-11-11-08-22-42/gelv-probe/frames"
MODE = sys.argv[1] if len(sys.argv) > 1 else "close"   # close | open
N = int(sys.argv[2]) if len(sys.argv) > 2 else 14

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 9 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--es ETA_TEXT \"预计09:55到达\"")


def adb(*args, timeout=90):
    p = subprocess.run([ADB, "-s", SER] + list(args), capture_output=True, timeout=timeout)
    return p.returncode, p.stdout, p.stderr


def ensure():
    for _ in range(6):
        rc, out, _ = adb("shell", "echo", "ok", timeout=30)
        if rc == 0 and b"ok" in out:
            return True
        adb("connect", SER, timeout=15)
    return False


ensure()
delay = "0.2" if MODE == "open" else "4.3"
script = (
    "rm -rf /sdcard/m87f; mkdir -p /sdcard/m87f; %s >/dev/null; sleep %s; "
    "for i in $(seq 1 %d); do screencap /sdcard/m87f/f$i.raw; done; "
    "cat /sdcard/m87f/f*.raw > /sdcard/m87seq.raw; ls -l /sdcard/m87seq.raw"
    % (NAV, delay, N)
)
rc, out, err = adb("shell", script, timeout=180)
print("capture rc=%d %s" % (rc, out.decode(errors="replace").strip()[:120]))

raw = os.path.join(OUT, "m87_fade_%s.raw" % MODE)
with open(raw, "wb") as f:
    subprocess.run([ADB, "-s", SER, "exec-out", "cat", "/sdcard/m87seq.raw"],
                   stdout=f, timeout=300)
adb("shell", "rm -rf /sdcard/m87f /sdcard/m87seq.raw", timeout=60)

size = os.path.getsize(raw)
W, H = 1280, 720
fb = size // N
hdr = fb - W * H * 4
print("raw=%d bytes per-frame=%d header=%d frames=%d" % (size, fb, hdr, N))
assert hdr == 16, "unexpected header"

data = open(raw, "rb").read()
navpx, dialpx, rows = [], [], []
for i in range(N):
    base = i * fb + hdr
    # 导航卡特征：中段胶囊区亮像素
    n = 0
    for y in range(140, 182):
        o = base + (y * W + 790) * 4
        for x in range(790, 1015):
            R, G, B = data[o], data[o + 1], data[o + 2]
            if R > 150 and G > 150 and B > 150:
                n += 1
            o += 4
    # 表盘特征：大字区（x 830..1050, y 55..140）亮像素
    d = 0
    for y in range(55, 140):
        o = base + (y * W + 830) * 4
        for x in range(830, 1050):
            R, G, B = data[o], data[o + 1], data[o + 2]
            if R > 140 and G > 140 and B > 140:
                d += 1
            o += 4
    navpx.append(n)
    dialpx.append(d)
    print("f%02d nav_pill=%4d dial_digits=%5d" % (i + 1, n, d))

print("nav max=%d dial max=%d" % (max(navpx), max(dialpx)))
