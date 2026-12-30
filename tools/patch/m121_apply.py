# -*- coding: utf-8 -*-
"""m121: 「跟随系统亮度」改名为「跟随屏幕亮度」（仅文案 + 断言，不动判夜逻辑）。"""
import io

ROOT = "."

def load(p):
    return io.open(p, encoding="utf-8", newline="").read()

def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)

def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")

report = []

# 1) NightMode.MODE_NAMES[3]：设置页上真正显示的那一行
p = ROOT + "/app/src/main/java/cn/wayecai/leghome/data/NightMode.java"
s = load(p)
old = crlf('"日间模式", "夜间模式", "跟随系统", "跟随系统亮度", "日出日落",')
new = crlf('"日间模式", "夜间模式", "跟随系统", "跟随屏幕亮度", "日出日落",')
if new in s:
    report.append((p, "skip"))
else:
    assert old in s, "MODE_NAMES 锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "MODE_NAMES[3] 改名"))

# 2) NightSettings：模式清单注释 + 亮度阈值参数行说明
p = ROOT + "/app/src/main/java/cn/wayecai/leghome/ui/NightSettings.java"
s = load(p)
if "跟随屏幕亮度 / 日出日落" in s and '"屏幕亮度 ≤ "' in s:
    report.append((p, "skip"))
else:
    pairs = [
        ("跟随系统 / 跟随系统亮度 / 日出日落",
         "跟随系统 / 跟随屏幕亮度（m121 由「跟随系统亮度」改名）/ 日出日落"),
        ('"系统亮度 ≤ " + NightMode.brightnessThreshold(activity)',
         '"屏幕亮度 ≤ " + NightMode.brightnessThreshold(activity)'),
    ]
    for old, new in pairs:
        old, new = crlf(old), crlf(new)
        if old in s:
            s = s.replace(old, new, 1)
        elif new not in s:
            raise AssertionError("NightSettings 锚点没找到: " + old[:40])
    save(p, s)
    report.append((p, "注释与参数行同步改屏幕亮度"))

# 3) 离线检查：名字本身也可断言
p = ROOT + "/tools/checks/DayNightPolicyCheck.java"
s = load(p)
if "亮度模式名称跟随屏幕亮度" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('        check("亮度阈值包含等号", desired(DayNightPolicy.BRIGHTNESS, false, 60, 39.9));')
    add = crlf('''
        check("亮度模式名称跟随屏幕亮度", cn.wayecai.leghome.data.NightMode.MODE_NAMES[
                cn.wayecai.leghome.data.DayNightPolicy.BRIGHTNESS].equals("跟随屏幕亮度"));
''')
    assert anchor in s, "DayNightPolicyCheck 锚点没找到"
    s = s.replace(anchor, anchor + "\r\n" + add.rstrip("\r\n"), 1)
    save(p, s)
    report.append((p, "+1 名称断言"))

# 4) 装机自检：+1 条
p = ROOT + "/app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
if "亮度模式改名为跟随屏幕亮度" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('        ok("七种模式与组合谓词齐备", "MODE_NAMES=7 / 0,1 改名 / 6 组合只读亮度", modes, null);')
    add = crlf('''
        boolean brightnessName = "跟随屏幕亮度".equals(cn.wayecai.leghome.data.NightMode.MODE_NAMES[
                cn.wayecai.leghome.data.DayNightPolicy.BRIGHTNESS]);
        ok("亮度模式改名为跟随屏幕亮度", "MODE_NAMES[3] 不再写「跟随系统亮度」", brightnessName, null);
''')
    assert anchor in s, "SelfCheck 锚点没找到"
    s = s.replace(anchor, anchor + "\r\n" + add.rstrip("\r\n"), 1)
    save(p, s)
    report.append((p, "+1 名称断言"))

# 5) 版本号
p = ROOT + "/app/build.gradle"
s = load(p)
o = s
s = s.replace("versionCode 112\r\n", "versionCode 113\r\n", 1)
s = s.replace('versionName "0.4.0-m120"\r\n', 'versionName "0.4.0-m121"\r\n', 1)
assert s != o and "113" in s and "m121" in s
save(p, s)
report.append((p, "code 113 / 0.4.0-m121"))

for f, what in report:
    print("%-72s %s" % (f, what))
