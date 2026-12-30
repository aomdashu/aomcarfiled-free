# -*- coding: utf-8 -*-
"""m125：数字大时间同步表盘大时间透明度，新增可调偏好 + 设置面板。"""
import io


def load(p):
    return io.open(p, encoding="utf-8", newline="").read()


def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)


def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")


report = []

# 1) Prefs：新增 big_time_alpha 偏好，紧接 dock alpha 之后
p = "app/src/main/java/cn/wayecai/leghome/data/Prefs.java"
s = load(p)
if "bigTimeAlpha" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('''    public static void setGardenDockAlpha(Context c, int alpha) {
        sp(c).edit().putInt("garden_dock_alpha",
                cn.wayecai.leghome.data.GardenDockAlpha.clampOverride(alpha)).apply();
    }
''')
    add = crlf('''
    // m125：大时间透明度（数字大时间 + 表盘大时间共用）。
    // -1 = 跟随昼夜默认（日 0.70 / 夜 0.40）；0~100 = 用户明确指定的不透明度。
    public static int bigTimeAlpha(Context c) {
        return cn.wayecai.leghome.data.BigTimeAlpha.clamp(
                sp(c).getInt("big_time_alpha", cn.wayecai.leghome.data.BigTimeAlpha.FOLLOW));
    }

    public static void setBigTimeAlpha(Context c, int alpha) {
        sp(c).edit().putInt("big_time_alpha",
                cn.wayecai.leghome.data.BigTimeAlpha.clamp(alpha)).apply();
    }
''')
    assert s.count(anchor) == 1, ("prefs anchor", s.count(anchor))
    s = s.replace(anchor, anchor + add, 1)
    save(p, s)
    report.append((p, "+bigTimeAlpha pref"))

# 2) ClockWidget：两档大时间共用 bigTimeColor；新增 bigTimeColor()；dialTimeColor 改为委托纯函数
p = "app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java"
s = load(p)
if "bigTimeColor" in s:
    report.append((p, "skip"))
else:
    # 2a) 表盘分支：用 bigTimeColor 取代 dialTimeColor
    old = crlf('''            pTime.setColor(dialTimeColor(dayTheme));
''')
    new = crlf('''            pTime.setColor(bigTimeColor(c, dayTheme));
''')
    assert s.count(old) == 1, ("dial setColor", s.count(old))
    s = s.replace(old, new, 1)

    # 2b) else 分支：仅数字大时间(bigMode)吃透明度，压缩档小字仍实色
    old = crlf('''        } else {
            pTime.setFakeBoldText(false);
            pTime.setTextScaleX(CLOCK_SCALE_X);
            pTime.setColor(Ui.TEXT);
''')
    new = crlf('''        } else {
            pTime.setFakeBoldText(false);
            pTime.setTextScaleX(CLOCK_SCALE_X);
            // m125：数字大时间同步表盘大时间透明度；压缩档小字仍用实色保可读。
            pTime.setColor(bigMode ? bigTimeColor(c, dayTheme) : Ui.TEXT);
''')
    assert s.count(old) == 1, ("else setColor", s.count(old))
    s = s.replace(old, new, 1)

    # 2c) dialTimeColor 委托纯函数，并新增 bigTimeColor（读偏好）
    old = crlf('''    public static int dialTimeColor(boolean day) {
        return Ui.alpha(Ui.TEXT, day ? 0.70f : 0.40f);
    }
''')
    new = crlf('''    public static int dialTimeColor(boolean day) {
        return Ui.alpha(Ui.TEXT,
                cn.wayecai.leghome.data.BigTimeAlpha.alpha(
                        cn.wayecai.leghome.data.BigTimeAlpha.FOLLOW, !day));
    }

    /**
     * m125：大时间墨色（数字大时间 / 表盘大时间共用）。读偏好交给 BigTimeAlpha：
     * FOLLOW = 日 0.70 / 夜 0.40（与 m117 口径一致），0~100 = 昼夜同值的显式覆盖。
     */
    public static int bigTimeColor(android.content.Context c, boolean day) {
        int override = cn.wayecai.leghome.data.Prefs.bigTimeAlpha(c);
        return Ui.alpha(Ui.TEXT,
                cn.wayecai.leghome.data.BigTimeAlpha.alpha(override, !day));
    }
''')
    assert s.count(old) == 1, ("dialTimeColor body", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "+bigTimeColor / two-branch"))

# 3) Pages：设置页时间卡片组加入「大时间透明度」行 + 面板
p = "app/src/main/java/cn/wayecai/leghome/settings/Pages.java"
s = load(p)
if "showBigTimeAlphaSheet" in s:
    report.append((p, "skip"))
else:
    # 3a) 在 rStyle 行后插入新行
    old = crlf('''        View rStyle = a.valueRow("时间样式",
                Prefs.clockDigitalTime(a) ? "数字大时间（默认）" : "表盘时钟（刻度 + 指针）", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showClockStyleSheet(a, rebuild); }
                });
''')
    new = old + crlf('''        // m125：数字大时间与表盘大时间共用这一档透明度，独立面板调节。
        View rBigAlpha = a.valueRow("大时间透明度", bigTimeAlphaLabel(a), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showBigTimeAlphaSheet(a, rebuild); }
                });
''')
    assert s.count(old) == 1, ("rStyle", s.count(old))
    s = s.replace(old, new, 1)

    # 3b) 加入时间卡片分组
    old = crlf('''        cn.wayecai.leghome.ui.SettingsGroup.group(list, "时间卡片",
                rNav, rNavClock, rApps, rCount, rStyle);
''')
    new = crlf('''        cn.wayecai.leghome.ui.SettingsGroup.group(list, "时间卡片",
                rNav, rNavClock, rApps, rCount, rStyle, rBigAlpha);
''')
    assert s.count(old) == 1, ("group", s.count(old))
    s = s.replace(old, new, 1)

    # 3c) 在 showClockStyleSheet 之前插入面板与辅助方法
    anchor = crlf('''public static void showClockStyleSheet(SettingsActivity a, Runnable rebuild) {
''')
    add = crlf('''/** m125：大时间透明度行的当前值文案。 */
private static String bigTimeAlphaLabel(SettingsActivity a) {
    int override = Prefs.bigTimeAlpha(a);
    boolean night = cn.wayecai.leghome.data.NightMode.isNight(a);
    int shown = cn.wayecai.leghome.data.BigTimeAlpha.display(override, night);
    return override == cn.wayecai.leghome.data.BigTimeAlpha.FOLLOW
            ? "跟随昼夜（日 70% / 夜 40%）"
            : "独立覆盖 · " + shown + "%";
}

/** m125：大时间透明度面板 —— 步进 + 100% + 跟随昼夜，四项一屏可见。 */
public static void showBigTimeAlphaSheet(final SettingsActivity a, final Runnable rebuild) {
    int override = Prefs.bigTimeAlpha(a);
    boolean night = cn.wayecai.leghome.data.NightMode.isNight(a);
    int shown = cn.wayecai.leghome.data.BigTimeAlpha.display(override, night);
    String sub = override == cn.wayecai.leghome.data.BigTimeAlpha.FOLLOW
            ? "跟随昼夜 · 当前 " + (night ? "夜 40%" : "日 70%") + " · 数字/表盘同步"
            : "数字大时间与表盘大时间同为 " + shown + "%";
    Sheet.show(a, "大时间透明度", sub,
            bigAlphaStep(a, rebuild, "更透明 −10%", -10, shown),
            bigAlphaStep(a, rebuild, "更实 +10%", +10, shown),
            new Sheet.Item("100% 不透明", "两档大时间都实心，当前 " + shown + "%", Ui.ACCENT,
                    new Runnable() {
                        @Override public void run() {
                            Prefs.setBigTimeAlpha(a, 100);
                            rebuild.run();
                            showBigTimeAlphaSheet(a, rebuild);
                        }
                    }),
            new Sheet.Item("跟随昼夜（默认）", "日 70% / 夜 40%，老观感", Ui.TEXT_DIM,
                    new Runnable() {
                        @Override public void run() {
                            Prefs.setBigTimeAlpha(a, cn.wayecai.leghome.data.BigTimeAlpha.FOLLOW);
                            rebuild.run();
                            showBigTimeAlphaSheet(a, rebuild);
                        }
                    }));
}

private static Sheet.Item bigAlphaStep(final SettingsActivity a, final Runnable rebuild,
                                       String label, final int delta, int shown) {
    return new Sheet.Item(label, "当前 " + shown + "%", Ui.ACCENT, new Runnable() {
        @Override public void run() {
            boolean night = cn.wayecai.leghome.data.NightMode.isNight(a);
            Prefs.setBigTimeAlpha(a, cn.wayecai.leghome.data.BigTimeAlpha.step(
                    Prefs.bigTimeAlpha(a), delta, night));
            rebuild.run();
            showBigTimeAlphaSheet(a, rebuild);
        }
    });
}

''')
    assert s.count(anchor) == 1, ("showClockStyleSheet anchor", s.count(anchor))
    s = s.replace(anchor, add + anchor, 1)
    save(p, s)
    report.append((p, "+big alpha row / sheet"))

# 4) SelfCheck：追加一条大时间透明度断言
p = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
if "大时间透明度两档共用" in s:
    report.append((p, "skip"))
else:
    old = crlf('''        ok("表盘大时间两档都半透明", "日 0.70 / 夜 0.40，不吃实色", dial, null);
''')
    new = old + crlf('''
        // m125：数字大时间与表盘大时间共用一套透明度口径（纯函数不依赖偏好）
        boolean bigAlpha = cn.wayecai.leghome.data.BigTimeAlpha.alpha(-1, false) == 0.70f
                && cn.wayecai.leghome.data.BigTimeAlpha.alpha(-1, true) == 0.40f
                && cn.wayecai.leghome.data.BigTimeAlpha.alpha(55, false) == 0.55f
                && cn.wayecai.leghome.data.BigTimeAlpha.alpha(55, true) == 0.55f;
        ok("大时间透明度两档共用", "FOLLOW 日70/夜40，覆盖昼夜同值", bigAlpha, null);
''')
    assert s.count(old) == 1, ("selfcheck anchor", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "+1 大时间透明度断言"))

# 5) run.sh：登记第 23 套检查
p = "tools/checks/run.sh"
s = load(p)
if "BigTimeAlphaCheck" in s:
    report.append((p, "skip"))
else:
    old = "GardenDockAlphaCheck; do"
    new = "GardenDockAlphaCheck BigTimeAlphaCheck; do"
    assert s.count(old) == 1, ("run.sh anchor", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "+BigTimeAlphaCheck"))

# 6) build.gradle：版本 117 / m125
p = "app/build.gradle"
s = load(p)
if "0.4.0-m125" in s:
    report.append((p, "skip"))
else:
    assert s.count("versionCode 116") == 1
    assert s.count('versionName "0.4.0-m124"') == 1
    s = s.replace("versionCode 116", "versionCode 117", 1)
    s = s.replace('versionName "0.4.0-m124"', 'versionName "0.4.0-m125"', 1)
    save(p, s)
    report.append((p, "117 / 0.4.0-m125"))

for path, what in report:
    print(path, "->", what)
