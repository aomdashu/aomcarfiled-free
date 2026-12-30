# -*- coding: utf-8 -*-
"""m124：负一屏长按 dock 栏修改底板透明度（独立覆盖，默认跟随全局）。"""
import io


def load(p):
    return io.open(p, encoding="utf-8", newline="").read()


def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)


def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")


report = []

# 1) Prefs：新增独立覆盖偏好，-1 = 跟随全局
p = "app/src/main/java/cn/wayecai/leghome/data/Prefs.java"
s = load(p)
if "gardenDockAlpha" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('''    public static void setGardenTimeAlpha(Context c, int alpha) {
        sp(c).edit().putInt("garden_time_alpha", Math.max(0, Math.min(100, alpha))).apply();
    }
''')
    add = crlf('''
    // m124：负一屏 dock 底板透明度独立覆盖（长按 dock 栏修改）。
    // -1 = 跟随全局组件透明度；0~100 = 用户明确指定的底板不透明度。
    public static int gardenDockAlpha(Context c) {
        return cn.wayecai.leghome.data.GardenDockAlpha.clampOverride(
                sp(c).getInt("garden_dock_alpha",
                        cn.wayecai.leghome.data.GardenDockAlpha.FOLLOW));
    }

    public static void setGardenDockAlpha(Context c, int alpha) {
        sp(c).edit().putInt("garden_dock_alpha",
                cn.wayecai.leghome.data.GardenDockAlpha.clampOverride(alpha)).apply();
    }
''')
    assert anchor in s, "gardenTimeAlpha 锚点没找到"
    s = s.replace(anchor, anchor + add.rstrip("\r\n"), 1)
    save(p, s)
    report.append((p, "+garden_dock_alpha 偏好"))

# 2) dock 底板颜色走纯函数（其它负一屏卡片仍走 GardenTone.plate）
p = "app/src/main/java/cn/wayecai/leghome/garden/GardenSystemToggles.java"
s = load(p)
if "GardenDockAlpha" in s:
    report.append((p, "skip"))
else:
    old = crlf('''    public static int dockPlateColor(Context c) {
        return Ui.alpha(GardenTone.CARD, GardenTone.plate(c));
    }
''')
    new = crlf('''    public static int dockPlateColor(Context c) {
        // m124：dock 底板可以长按单独调；未覆盖时仍是原来的 GardenTone.plate。
        float a = cn.wayecai.leghome.data.GardenDockAlpha.plate(
                cn.wayecai.leghome.data.Prefs.widgetAlpha(c),
                cn.wayecai.leghome.data.Prefs.gardenDockAlpha(c),
                cn.wayecai.leghome.data.NightMode.isNight(c), Ui.WALL_PLATE_MIN);
        return Ui.alpha(GardenTone.CARD, a);
    }
''')
    assert old in s, "dockPlateColor 锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "底板颜色走纯函数"))

# 3) GardenDockSlots：格子长按菜单加一项（覆盖 dock 栏上带图标的位置）
p = "app/src/main/java/cn/wayecai/leghome/garden/GardenDockSlots.java"
s = load(p)
if "onDockAlpha" in s:
    report.append((p, "skip"))
else:
    old = crlf('''    public interface Host {
        void onGardenDockPick(int index, String title);
    }
''')
    new = crlf('''    public interface Host {
        void onGardenDockPick(int index, String title);

        /** m124：从格子长按菜单进入 dock 底板透明度面板。 */
        void onDockAlpha();
    }
''')
    assert old in s, "Host 接口锚点没找到"
    s = s.replace(old, new, 1)

    old = crlf('''                new Sheet.Item("清空这一格", "恢复加号占位", Ui.WARN, new Runnable() {
                    @Override public void run() {
                        GardenDockStore.setAt(getContext(), index, "");
                        invalidate();
                    }
                }));
''')
    new = crlf('''                new Sheet.Item("清空这一格", "恢复加号占位", Ui.WARN, new Runnable() {
                    @Override public void run() {
                        GardenDockStore.setAt(getContext(), index, "");
                        invalidate();
                    }
                }),
                new Sheet.Item("Dock 透明度", "长按 dock 栏可单独调底板", Ui.TEXT,
                        new Runnable() {
                            @Override public void run() { host.onDockAlpha(); }
                        }));
''')
    assert old in s, "格子菜单锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "格子菜单接入透明度"))

# 4) GardenActivity：底板长按 + 面板 + Host 实现 + onResume 重刷
p = "app/src/main/java/cn/wayecai/leghome/GardenActivity.java"
s = load(p)
if "showDockAlphaSheet" in s:
    report.append((p, "skip"))
else:
    # 4a) 底板长按入口（底板缝隙/音乐卡空白处落到这里）
    anchor = crlf('''        page.addView(dockPlate, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.BOTTOM));
''')
    add = crlf('''
        // m124：长按 dock 栏（底板）打开底板透明度面板。底板只在子组件的空白处
        // 收到触摸；带图标的位置由 GardenDockSlots 的长按菜单提供同一入口。
        dockPlate.setLongClickable(true);
        dockPlate.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (closing) return true;
                showDockAlphaSheet();
                return true;
            }
        });
''')
    assert anchor in s, "dockPlate addView 锚点没找到"
    s = s.replace(anchor, anchor + add.rstrip("\r\n"), 1)

    # 4b) Host 实现
    old = crlf('''                    @Override public void onGardenDockPick(int index, String title) {
                        if (closing) return;
                        cn.wayecai.leghome.data.GardenDockStore.openPicker(
                                GardenActivity.this, index, title);
                    }
''')
    new = old + crlf('''                    @Override public void onDockAlpha() {
                        if (closing) return;
                        showDockAlphaSheet();
                    }
''')
    assert old in s, "Host 实现锚点没找到"
    s = s.replace(old, new, 1)

    # 4c) onResume 重刷（设置页改全局透明度后返回也同步）
    old = crlf('''        applyBottomRowLayout();
        if (gardenMusicCard != null) {
''')
    new = crlf('''        applyBottomRowLayout();
        applyDockPlateAlpha();
        if (gardenMusicCard != null) {
''')
    assert old in s, "onResume 锚点没找到"
    s = s.replace(old, new, 1)

    # 4d) 方法体：刷新底板 + 面板
    anchor = crlf('''    private void shiftBottomRow(float tx, float alpha) {
''')
    add = crlf('''    /**
     * m124：把当前透明度口径落到 dock 底板。只改底板填充色，描边、圆角、几何
     * 与子组件的图标文字都不动 —— 这正是「只调底板」的验收口径。
     */
    private void applyDockPlateAlpha() {
        if (dockPlate == null) return;
        Drawable bg = dockPlate.getBackground();
        if (bg instanceof android.graphics.drawable.GradientDrawable) {
            ((android.graphics.drawable.GradientDrawable) bg).setColor(
                    cn.wayecai.leghome.garden.GardenSystemToggles.dockPlateColor(this));
        }
    }

    /** 面板里的一档步进；改完立刻落盘、重刷底板并留在本面板连调。 */
    private Sheet.Item dockAlphaStep(String label, final int delta, int shown) {
        return new Sheet.Item(label, "当前 " + shown + "%", Ui.ACCENT, new Runnable() {
            @Override public void run() {
                int now = cn.wayecai.leghome.data.GardenDockAlpha.effective(
                        Prefs.widgetAlpha(GardenActivity.this),
                        Prefs.gardenDockAlpha(GardenActivity.this));
                Prefs.setGardenDockAlpha(GardenActivity.this, now + delta);
                applyDockPlateAlpha();
                showDockAlphaSheet();
            }
        });
    }

    /** 长按 dock 栏弹出的透明度面板：按档步进 + 一键 100% + 恢复跟随全局。 */
    private void showDockAlphaSheet() {
        int global = Prefs.widgetAlpha(this);
        int override = Prefs.gardenDockAlpha(this);
        int shown = cn.wayecai.leghome.data.GardenDockAlpha.effective(global, override);
        String sub = override == cn.wayecai.leghome.data.GardenDockAlpha.FOLLOW
                ? "跟随组件透明度 " + global + "% · 只改 dock 底板"
                : "独立覆盖 · 只改 dock 底板，图标文字不变";
        Sheet.show(this, "Dock 透明度", sub,
                dockAlphaStep("更透明 −10%", -10, shown),
                dockAlphaStep("更实 +10%", +10, shown),
                new Sheet.Item("100% 不透明", "底板全实，当前 " + shown + "%", Ui.ACCENT,
                        new Runnable() {
                            @Override public void run() {
                                Prefs.setGardenDockAlpha(GardenActivity.this, 100);
                                applyDockPlateAlpha();
                                showDockAlphaSheet();
                            }
                        }),
                new Sheet.Item("跟随全局", "恢复默认 · 组件透明度 "
                        + global + "%", Ui.TEXT_DIM, new Runnable() {
                            @Override public void run() {
                                Prefs.setGardenDockAlpha(GardenActivity.this,
                                        cn.wayecai.leghome.data.GardenDockAlpha.FOLLOW);
                                applyDockPlateAlpha();
                                showDockAlphaSheet();
                            }
                        }));
    }

''')
    assert anchor in s, "方法插入锚点没找到"
    s = s.replace(anchor, add.rstrip("\r\n") + "\r\n" + anchor, 1)
    save(p, s)
    report.append((p, "长按入口 + 面板 + 刷新"))

# 5) 自检 +1
p = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
if "Dock 透明度独立覆盖" in s:
    report.append((p, "skip"))
else:
    anchor = crlf('''                smallOk && dialOk, null);''')
    add = crlf('''
        int dockGlobal = 40;
        boolean dockFollow = cn.wayecai.leghome.data.GardenDockAlpha.effective(
                dockGlobal, cn.wayecai.leghome.data.GardenDockAlpha.FOLLOW) == 40
                && Math.abs(cn.wayecai.leghome.data.GardenDockAlpha.plate(
                        dockGlobal, -1, true, 0.62f) - 0.40f) < 0.001f;
        boolean dockOverride = cn.wayecai.leghome.data.GardenDockAlpha.effective(
                dockGlobal, 20) == 20
                && Math.abs(cn.wayecai.leghome.data.GardenDockAlpha.plate(
                        dockGlobal, 20, false, 0.62f) - 0.20f) < 0.001f;
        ok("Dock 透明度独立覆盖", "默认跟随全局 / 覆盖立即生效",
                dockFollow && dockOverride, null);
''')
    assert anchor in s, "自检锚点没找到"
    s = s.replace(anchor, anchor + add, 1)
    save(p, s)
    report.append((p, "+1 透明度断言"))

# 6) 离线检查套
p = "tools/checks/run.sh"
s = load(p)
if "GardenDockAlphaCheck" in s:
    report.append((p, "skip"))
else:
    old = "NavCardBandsCheck; do"
    new = "NavCardBandsCheck GardenDockAlphaCheck; do"
    assert old in s, "run.sh 套列表锚点没找到"
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "挂第 22 套"))

# 7) 版本号
p = "app/build.gradle"
s = load(p)
o = s
s = s.replace("versionCode 115\r\n", "versionCode 116\r\n", 1)
s = s.replace('versionName "0.4.0-m123"\r\n', 'versionName "0.4.0-m124"\r\n', 1)
assert s != o and "versionCode 116" in s and "0.4.0-m124" in s
save(p, s)
report.append((p, "code 116 / 0.4.0-m124"))

for f, what in report:
    print("%-72s %s" % (f, what))
