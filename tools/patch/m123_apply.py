# -*- coding: utf-8 -*-
"""m123：导航小卡隐藏中段「非机动车道」行；表盘档保持三段不变。"""
import io


def load(p):
    return io.open(p, encoding="utf-8", newline="").read()


def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)


def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")


report = []

# 1) ClockWidget：分段几何走纯函数 + 小卡标志 + 退场帧快照
p = "app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java"
s = load(p)
if "NavCardBands" in s and "setNavCompact" in s:
    report.append((p, "skip"))
else:
    # 1a) 字段
    anchor = crlf("    private boolean ghostPass;\n")
    add = crlf('''
    /** m123：TimeCard 下发「数字档导航 = 小卡」，隐藏中段道路行。 */
    private boolean navCompact, sceneCompact;
    private final cn.wayecai.leghome.data.NavCardBands.Result navBands =
            new cn.wayecai.leghome.data.NavCardBands.Result();
''')
    assert anchor in s, "字段锚点没找到"
    s = s.replace(anchor, anchor + add.rstrip("\r\n"), 1)

    # 1b) setter
    anchor = crlf("    private void applyMetrics() {\n")
    add = crlf('''
    /**
     * m123：小卡档（数字档导航）由 TimeCard 在测量时下发。只影响导航卡绘制，
     * 不改布局参数 —— 布局翻转本身会触发绘制，这里不再 requestLayout。
     */
    public void setNavCompact(boolean on) {
        navCompact = on;
    }
''')
    assert anchor in s, "applyMetrics 锚点没找到"
    s = s.replace(anchor, add.rstrip("\r\n") + "\r\n" + anchor, 1)

    # 1c) 场景切换：退场帧沿用旧档位，进出导航各打一次日志的口径不变
    old = crlf('''        if (!sceneReady) {
            sceneReady = true;
            sceneNav = navNow;
        } else if (navNow != sceneNav) {
            captureScene(sceneNav);
            sceneNav = navNow;
            sceneAt = now;
''')
    new = crlf('''        if (!sceneReady) {
            sceneReady = true;
            sceneNav = navNow;
            sceneCompact = navCompact;
        } else if (navNow != sceneNav) {
            // 先抓退场帧（仍用旧档位），再提交新档位，淡出的卡不会突然少一段。
            captureScene(sceneNav);
            sceneNav = navNow;
            sceneCompact = navCompact;
            sceneAt = now;
''')
    assert old in s, "场景切换锚点没找到"
    s = s.replace(old, new, 1)

    # 1d) 分段几何
    old = crlf('''        float topPad = Math.max(Ui.dpf(c, 7f), h * 0.052f);
        float headBottom = h * 0.500f;
        float midBottom = h * 0.738f;
        float footBottom = h - Math.max(Ui.dpf(c, 5f), h * 0.042f);
        float headH = headBottom - topPad;
''')
    new = crlf('''        /*
         * m123（用户：「导航卡片在小卡模式下隐藏非机动车道一行」）：
         * 两档共用一套分段纯函数。小卡档 midBottom == headBottom，绘制侧跳过
         * 整条中段，下段从 headBottom 起算重新居中；表盘档数值与 m122 完全相同。
         * 退场帧用 sceneCompact，避免淡出中的卡中途换版。
         */
        boolean compact = cn.wayecai.leghome.data.NavCardBands.hidesMiddle(
                ghostPass ? sceneCompact : navCompact);
        cn.wayecai.leghome.data.NavCardBands.compute(h, Ui.density(c), compact, navBands);
        float topPad = navBands.topPad;
        float headBottom = navBands.headBottom;
        float midBottom = navBands.midBottom;
        float footBottom = navBands.footBottom;
        float headH = headBottom - topPad;
''')
    assert old in s, "分段几何锚点没找到"
    s = s.replace(old, new, 1)

    # 1e) 第二条分隔线跟着中段一起收起
    old = crlf('''        cv.drawLine(pad, headBottom, w - pad, headBottom, pNavHair);
        cv.drawLine(pad, midBottom, w - pad, midBottom, pNavHair);
''')
    new = crlf('''        cv.drawLine(pad, headBottom, w - pad, headBottom, pNavHair);
        if (!compact) cv.drawLine(pad, midBottom, w - pad, midBottom, pNavHair);
''')
    assert old in s, "分隔线锚点没找到"
    s = s.replace(old, new, 1)

    # 1f) 整条中段：胶囊 + 路名 + 全程剩余 + 还有N个
    old = crlf('''        // ---- 中段：当前道路胶囊（左）+ 全程剩余（右）----
        float midTop = headBottom;
''')
    new = crlf('''        // m123：小卡档整条中段不画 —— 非机动车道路名胶囊、全程剩余、还有N个
        // 一起收起（数据仍在 NavCardStore 里，表盘档照常显示）。
        if (!compact) {
        // ---- 中段：当前道路胶囊（左）+ 全程剩余（右）----
        float midTop = headBottom;
''')
    assert old in s, "中段起点锚点没找到"
    s = s.replace(old, new, 1)

    old = crlf('''        // ---- 下段：当前时间（左）+ 预计到达（右）· 日期 ----
        float footH = footBottom - midBottom;
''')
    new = crlf('''        }
        // ---- 下段：当前时间（左）+ 预计到达（右）· 日期 ----
        // 小卡档 midBottom == headBottom，下段自动吃回中段高度并重新居中。
        float footH = footBottom - midBottom;
''')
    assert old in s, "中段终点锚点没找到"
    s = s.replace(old, new, 1)

    save(p, s)
    report.append((p, "两档分段 + 中段收起 + 退场快照"))

# 2) TimeCard：下发小卡标志
p = "app/src/main/java/cn/wayecai/leghome/card/TimeCard.java"
s = load(p)
if "setNavCompact" in s:
    report.append((p, "skip"))
else:
    old = crlf("            navCompact = navOn && !geometry.dial;\n")
    new = crlf('''            navCompact = navOn && !geometry.dial;
            clock.setNavCompact(navCompact);
''')
    assert old in s, "navCompact 锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "下发小卡标志"))

# 3) 自检：+1（两档分段断言）
p = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
if "导航小卡隐藏中段道路行" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('''        ok("窄卡整宽让给导航卡", "200dp 卡宽导航卡=" + Math.round(lane.clockWidth / d) + "dp",
                !lane.icon && lane.clockWidth >= Ui.dp(this, 199f), null);
''')
    add = crlf('''
        cn.wayecai.leghome.data.NavCardBands.Result bands =
                new cn.wayecai.leghome.data.NavCardBands.Result();
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, true, bands);
        boolean smallOk = !bands.middle && bands.midBottom == bands.headBottom;
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, false, bands);
        boolean dialOk = bands.middle && bands.midBottom > bands.headBottom
                && bands.footBottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航小卡隐藏中段道路行", "小卡两带 / 表盘档三段不变",
                smallOk && dialOk, null);
''')
    assert anchor in s, "自检锚点没找到"
    s = s.replace(anchor, anchor + add.rstrip("\r\n"), 1)
    save(p, s)
    report.append((p, "+1 分段断言"))

# 4) 离线检查套
p = "tools/checks/run.sh"
s = load(p)
if "NavCardBandsCheck" in s:
    report.append((p, "skip"))
else:
    old = "WeatherIconSizingCheck; do"
    new = "WeatherIconSizingCheck NavCardBandsCheck; do"
    assert old in s, "run.sh 套列表锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "挂第 21 套"))

# 5) 版本号
p = "app/build.gradle"
s = load(p)
o = s
s = s.replace("versionCode 114\r\n", "versionCode 115\r\n", 1)
s = s.replace('versionName "0.4.0-m122"\r\n', 'versionName "0.4.0-m123"\r\n', 1)
assert s != o and "versionCode 115" in s and "0.4.0-m123" in s
save(p, s)
report.append((p, "code 115 / 0.4.0-m123"))

for f, what in report:
    print("%-72s %s" % (f, what))
