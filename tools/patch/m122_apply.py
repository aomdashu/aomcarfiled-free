# -*- coding: utf-8 -*-
"""m122: 缩小时间卡右上角 iconOnly 天气图标，修正 0.54 系数造成的越界裁剪。"""
import io

def load(p):
    return io.open(p, encoding="utf-8", newline="").read()

def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)

def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")

report = []

# 1) WeatherWidget.iconOnly：换用纯函数，同步注释
p = "app/src/main/java/cn/wayecai/leghome/widget/WeatherWidget.java"
s = load(p)
old = crlf('''            // 和风字形在 16×16 视框里画满，位图边长就是 2r：
            // 0.54 时正好占满方格，晴与云同一基准不再分档。
            float side = Math.min(w, h);
            float rr = side * 0.54f;
''')
new = crlf('''            // m122：半径必须严格小于短边的一半。旧 0.54 → 边长 1.08×方格，
            // 每边越出 4% 被父容器 clip，就是用户看到的「图标裁剪」。
            // 新口径 0.42 → 边长 0.84×方格，四周各留 8% 边距（见 WeatherIconSizing）。
            float side = Math.min(w, h);
            float rr = cn.wayecai.leghome.data.WeatherIconSizing.iconOnlyRadius(side);
''')
if "WeatherIconSizing.iconOnlyRadius" in s:
    report.append((p, "skip"))
else:
    assert old in s, "iconOnly 锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "iconOnly 半径改走纯函数"))

# 2) 自检：+1
p = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
if "天气图标完整落在方格内" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('        ok("无数据画官方的「未知」字形", "999 槽位有墨迹（不是留空）", unknown, null);')
    add = crlf('''
        boolean iconFit = cn.wayecai.leghome.data.WeatherIconSizing.ICON_ONLY_RATIO < 0.5f
                && cn.wayecai.leghome.data.WeatherIconSizing.fits(60f)
                && cn.wayecai.leghome.data.WeatherIconSizing.fits(260f);
        ok("天气图标完整落在方格内", "0.54 越界已改 0.42，每边留 8%", iconFit, null);
''')
    assert anchor in s, "自检锚点没找到"
    s = s.replace(anchor, anchor + "\r\n" + add.rstrip("\r\n"), 1)
    save(p, s)
    report.append((p, "+1 尺寸断言"))

# 3) 离线检查套挂进 run.sh
p = "tools/checks/run.sh"
s = load(p)
if "WeatherIconSizingCheck" in s:
    report.append((p, "skip"))
else:
    old = "WeatherIconCodeCheck MusicLaunchCheck; do"
    new = "WeatherIconCodeCheck MusicLaunchCheck WeatherIconSizingCheck; do"
    assert old in s, "run.sh 套列表锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "挂第 20 套"))

# 4) 版本号
p = "app/build.gradle"
s = load(p)
o = s
s = s.replace("versionCode 113\r\n", "versionCode 114\r\n", 1)
s = s.replace('versionName "0.4.0-m121"\r\n', 'versionName "0.4.0-m122"\r\n', 1)
assert s != o and "114" in s and "m122" in s
save(p, s)
report.append((p, "code 114 / 0.4.0-m122"))

for f, what in report:
    print("%-72s %s" % (f, what))
