# -*- coding: utf-8 -*-
"""m97 昼夜着色取证：箭头改素材贴图后，白/黑两套是否仍然只靠色滤切换。

流程与原字节完全一致：备份 legacy_home.xml -> 只改 night_mode -> kill -9 到
pidof 为空（守护会立刻拉起，必须循环杀）-> 冷启动 -> 停高德 -> 注入 -> 截图
-> 整文件写回原始字节 -> 再冷启动 -> 复核夜间。
"""
import hashlib
import os
import re
import subprocess
import time

ADB = r"C:/Users/AOMMASTER/Downloads/File/adb.exe"
SER = "emulator-5554"
ROOT = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"
OUT = os.path.join(ROOT, "tmp-reset", "m98")
P = "/data/data/cn.wayecai.leghome/shared_prefs/legacy_home.xml"
TMP = "/data/local/tmp/legacy_home.xml"
PKG = "cn.wayecai.leghome"

NAV = ("am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 "
       "--ei ICON 2 --es SEG_REMAIN_DIS_AUTO 16米 --es NEXT_ROAD_NAME 无名道路 "
       "--es CUR_ROAD_NAME 非机动车道 --es ROUTE_REMAIN_DIS_AUTO 1.5公里 "
       "--ei CUR_SPEED 32 --ei LIMITED_SPEED 60 --ei routeRemainTrafficLightNum 3 "
       "--ei ROUTE_REMAIN_TIME_AUTO 960")


def adb(*a, timeout=90):
    return subprocess.run([ADB, "-s", SER] + list(a), capture_output=True, timeout=timeout)


def sh(cmd, timeout=90):
    return adb("shell", cmd, timeout=timeout)


def pid():
    return sh("pidof " + PKG).stdout.decode().strip()


def cold_start():
    for _ in range(20):
        if not pid():
            break
        sh("kill -9 " + pid())
        time.sleep(0.4)
    sh("am start -n %s/.HomeActivity" % PKG)
    time.sleep(2.5)


def write_prefs(data):
    adb("push", os.path.join(OUT, "_new.xml"), TMP)
    sh("cat %s > %s" % (TMP, P))
    sh("chmod 660 " + P)


def main():
    os.makedirs(OUT, exist_ok=True)
    adb("connect", "127.0.0.1:16384")
    adb("wait-for-device")

    raw = adb("exec-out", "cat", P).stdout
    print("backup", len(raw), "B sha", hashlib.sha256(raw).hexdigest()[:16])
    with open(os.path.join(OUT, "_orig.xml"), "wb") as f:
        f.write(raw)

    text = raw.decode("utf-8")
    m = re.search(r'<int name="night_mode" value="(\d+)"', text)
    print("night_mode now =", m.group(1) if m else "missing")

    for mode, tag in ((0, "day"), (1, "night")):
        t = re.sub(r'(<int name="night_mode" value=")\d+(")', r"\g<1>%d\g<2>" % mode, text)
        with open(os.path.join(OUT, "_new.xml"), "wb") as f:
            f.write(t.encode("utf-8"))
        write_prefs(None)
        sh("am force-stop com.autonavi.amapauto")
        sh("am force-stop " + PKG)
        time.sleep(0.8)
        cold_start()
        sh(NAV)
        time.sleep(0.8)
        p = os.path.join(OUT, "mode_%s.png" % tag)
        data = adb("exec-out", "screencap", "-p").stdout
        with open(p, "wb") as f:
            f.write(data)
        print("shot", tag, len(data))

    # 还原：整文件写回备份的原始字节
    with open(os.path.join(OUT, "_orig.xml"), "wb") as f:
        f.write(raw)
    write_prefs(None)
    sh("am force-stop " + PKG)
    time.sleep(0.8)
    cold_start()
    now = adb("exec-out", "cat", P).stdout
    print("restored bytes", len(now), "match", hashlib.sha256(now).hexdigest() == hashlib.sha256(raw).hexdigest())


if __name__ == "__main__":
    main()
