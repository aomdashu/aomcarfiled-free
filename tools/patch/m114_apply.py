# -*- coding: utf-8 -*-
"""m114：日间模式改用黑字，保证浅底可见性。

幂等：每处替换前先判「原文还在不在」，原文不在就跳过；命中必须恰好一次。
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def load(rel):
    p = os.path.join(ROOT, rel)
    b = open(p, 'rb').read()
    bom = b.startswith(b'\xef\xbb\xbf')
    if bom:
        b = b[3:]
    return p, b.decode('utf-8').replace('\r\n', '\n'), bom


def save(p, s, bom):
    open(p, 'wb').write((('\ufeff' if bom else '') + s.replace('\n', '\r\n')).encode('utf-8'))


def patch(rel, pairs):
    p, s, bom = load(rel)
    for old, new in pairs:
        if old not in s:
            print("SKIP  %s  %s" % (rel, (new or old).splitlines()[0][:48]))
            continue
        n = s.count(old)
        if n != 1:
            raise SystemExit("ABORT %s count=%d %r" % (rel, n, old[:70]))
        s = s.replace(old, new)
        print("APPLY %s  %s" % (rel, (new or old).splitlines()[0][:48]))
    save(p, s, bom)


U = "app/src/main/java/cn/wayecai/leghome/ui/Ui.java"
CW = "app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java"
LW = "app/src/main/java/cn/wayecai/leghome/widget/LyricWidget.java"
TAS = "app/src/main/java/cn/wayecai/leghome/widget/TimeAppSlots.java"
ES = "app/src/main/java/cn/wayecai/leghome/widget/EmptySlotView.java"
MC = "app/src/main/java/cn/wayecai/leghome/widget/MediaControls.java"
SC = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
GR = "app/build.gradle"

patch(U, [
    # ---- 调色板说明 ----
    ("    // 中性色为运行时昼/夜palette；宿主在模式变化后重建缓存Paint/View。\n",
     "    // 中性色为运行时昼/夜palette；宿主在模式变化后重建缓存Paint/View。\n"
     "    // m114：日间是**黑字**（见 DAY_TEXT 三档）——浅底上黑 + alpha 只会洗成灰。\n"),

    # ---- 日间三档常量 + 运行时夜间标志 ----
    ("    private static void applyNightPalette(boolean night) {\n",
     "    /**\n"
     "     * m114（用户「日间模式使用黑色字体，保证可见性」）：日间三档文字全部收到黑，\n"
     "     * 层级只靠 alpha 与字号。原来的 #181818 / #555555 / #777777 在 40% 透明卡片、\n"
     "     * 浅色壁纸上叠出来是「灰字压白底」——日期行、歌词下一句、地图位提示先化开，\n"
     "     * 时钟大数字也只剩中灰。夜间三档不动：黑底白话的原比例成立，压深反而糊成一片。\n"
     "     */\n"
     "    public static final int DAY_TEXT = 0xFF000000;\n"
     "    public static final int DAY_TEXT_DIM = 0xFF3A3A3A;\n"
     "    public static final int DAY_TEXT_FAINT = 0xFF5C5C5C;\n"
     "\n"
     "    /** applyNightPalette 的产物标记：组件据此决定弱化字还能不能靠 alpha 洗淡。 */\n"
     "    private static boolean nightPalette = true;\n"
     "\n"
     "    /** 当前 Palette 是否夜间（在 {@link #applyTheme} 之后有效）。 */\n"
     "    public static boolean nightPalette() {\n"
     "        return nightPalette;\n"
     "    }\n"
     "\n"
     "    /**\n"
     "     * 文本墨色的日间加固：夜间原样保留调用方的 alpha；日间换成给定的不透明度档。\n"
     "     * 浅底上的「黑 + 低 alpha」只是灰，读不出来 —— 日间这一侧要的是实色。\n"
     "     */\n"
     "    public static int ink(int color, float nightAlpha, float dayAlpha) {\n"
     "        return alpha(color, nightPalette ? nightAlpha : dayAlpha);\n"
     "    }\n"
     "\n"
     "    private static void applyNightPalette(boolean night) {\n"
     "        nightPalette = night;\n"),

    ("        TEXT = night ? NIGHT_TEXT : 0xFF181818;\n"
     "        TEXT_DIM = night ? NIGHT_TEXT_DIM : 0xFF555555;\n"
     "        TEXT_FAINT = night ? 0xFF777777 : 0xFF777777;\n",
     "        TEXT = night ? NIGHT_TEXT : DAY_TEXT;\n"
     "        TEXT_DIM = night ? NIGHT_TEXT_DIM : DAY_TEXT_DIM;\n"
     "        TEXT_FAINT = night ? 0xFF777777 : DAY_TEXT_FAINT;\n"),

    # ---- 用户自选文字色的日间兜底 ----
    ("    /** 文字色按层级映射到用户选的主色：主色原样、次级七成、弱化四成半。 */\n"
     "    private static int applyTextOverride(Context c, int color) {\n"
     "        int o = cn.wayecai.leghome.data.Prefs.widgetTextColor(c);\n"
     "        if (o == 0 || color == o) return color;\n",
     "    /** 文字色按层级映射到用户选的主色：主色原样、次级七成、弱化四成半。 */\n"
     "    private static int applyTextOverride(Context c, int color) {\n"
     "        int o = cn.wayecai.leghome.data.Prefs.widgetTextColor(c);\n"
     "        if (o == 0 || color == o) return color;\n"
     "        if (!nightPalette) o = ensureDayInk(o);\n"),

    ("    public static Typeface typeface(int weight) {\n",
     "    /**\n"
     "     * m114：日间兜底。用户把「组件样式 → 文字颜色」调成白色或浅色后切到日间模式，\n"
     "     * 白字压浅卡片等于没字。亮度过头的一律回到黑，其余（深色/强调色）原样保留 ——\n"
     "     * 只挡「读不出来」，不改用户真的能看见的选择。\n"
     "     */\n"
     "    private static int ensureDayInk(int color) {\n"
     "        int lum = (Color.red(color) * 299 + Color.green(color) * 587\n"
     "                + Color.blue(color) * 114) / 1000;\n"
     "        return lum > 140 ? DAY_TEXT : color;\n"
     "    }\n"
     "\n"
     "    public static Typeface typeface(int weight) {\n"),
])

patch(CW, [
    ("            pTime.setColor(Ui.alpha(Ui.TEXT, dayTheme ? 0.70f : 0.40f));\n",
     "            // m114：日间改满不透明黑。0.70 在 40% 透明卡片上叠出来是中灰，\n"
     "            // 用户要求「日间黑字」；盘面层级改由字号与指针粗细承担。\n"
     "            pTime.setColor(Ui.ink(Ui.TEXT, 0.40f, 1f));\n"),

    ("            pDate.setColor(Ui.alpha(Ui.TEXT, 0.62f));\n",
     "            pDate.setColor(Ui.ink(Ui.TEXT, 0.62f, 0.88f));\n"),

    ("            pDate.setColor(microMode ? Ui.alpha(Ui.TEXT, 0.86f) : Ui.TEXT_DIM);\n",
     "            pDate.setColor(microMode ? Ui.ink(Ui.TEXT, 0.86f, 1f) : Ui.TEXT_DIM);\n"),
])

patch(LW, [
    ("            pNext.setColor(Ui.alpha(pLyric.getColor(), 0.45f));\n",
     "            // m114：日间 0.45 → 0.78。前后句压在浅卡片上只剩一道水印，\n"
     "            // 用户要的是「黑字、看得见」，弱化改成字号小一号 + 略微压低即可。\n"
     "            pNext.setColor(Ui.ink(pLyric.getColor(), 0.45f, 0.78f));\n"),
])

patch(TAS, [
    ("        pPlus.setColor(Ui.alpha(Ui.TEXT, 0.34f));\n",
     "        pPlus.setColor(Ui.ink(Ui.TEXT, 0.34f, 0.55f));\n"),
])

patch(ES, [
    ("        plus.setColor(Ui.alpha(Ui.TEXT_DIM, 0.7f));\n",
     "        plus.setColor(Ui.ink(Ui.TEXT_DIM, 0.7f, 0.85f));\n"),
])

patch(MC, [
    ("        pIconOff.setColor(Ui.alpha(Ui.TEXT_FAINT, 0.55f));\n",
     "        pIconOff.setColor(Ui.ink(Ui.TEXT_FAINT, 0.55f, 0.80f));\n"),
])

patch(SC, [
    ("        checkDayNightCombo();\n",
     "        checkDayNightCombo();\n"
     "        checkDayInk();\n"),

    ("    private void checkDayNightCombo() {\n",
     "    /**\n"
     "     * m114（用户「日间模式使用黑色字体，保证可见性」）：把模式真的切成日间，\n"
     "     * 走一遍 Ui.applyTheme，断言三档文字落到黑、ink() 不再洗淡；跑完原样还原。\n"
     "     */\n"
     "    private void checkDayInk() {\n"
     "        group(\"日间黑字 · 调色板与弱化字\");\n"
     "        int saved = cn.wayecai.leghome.data.NightMode.mode(this);\n"
     "        boolean black = false, levels = false, ink = false;\n"
     "        try {\n"
     "            cn.wayecai.leghome.data.NightMode.setMode(this, cn.wayecai.leghome.data.DayNightPolicy.DAY);\n"
     "            Ui.applyTheme(this);\n"
     "            black = !Ui.nightPalette() && Ui.TEXT == Ui.DAY_TEXT && Ui.TEXT == 0xFF000000;\n"
     "            levels = Ui.TEXT_DIM == Ui.DAY_TEXT_DIM && Ui.TEXT_FAINT == Ui.DAY_TEXT_FAINT\n"
     "                    && luma(Ui.TEXT_DIM) < luma(Ui.TEXT_FAINT) && luma(Ui.TEXT_FAINT) < 0x80;\n"
     "            ink = Ui.ink(Ui.TEXT, 0.40f, 1f) == 0xFF000000\n"
     "                    && Ui.ink(Ui.TEXT, 0.40f, 1f) != Ui.alpha(Ui.TEXT, 0.40f);\n"
     "        } catch (Throwable t) {\n"
     "            black = levels = ink = false;\n"
     "        } finally {\n"
     "            cn.wayecai.leghome.data.NightMode.setMode(this, saved);\n"
     "            Ui.applyTheme(this);\n"
     "        }\n"
     "        ok(\"日间主文字是纯黑\", \"TEXT 日间 = DAY_TEXT = #000000\", black, null);\n"
     "        ok(\"日间次级/弱化仍是可读的深灰\", \"DIM < FAINT < #808080\", levels, null);\n"
     "        ok(\"日间弱化字不吃 alpha 洗淡\", \"ink(TEXT,0.40,1.0) = 纯黑\", ink, null);\n"
     "    }\n"
     "\n"
     "    /** 0~255 亮度（检查用，纯整数）。 */\n"
     "    private static int luma(int c) {\n"
     "        return (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587\n"
     "                + android.graphics.Color.blue(c) * 114) / 1000;\n"
     "    }\n"
     "\n"
     "    private void checkDayNightCombo() {\n"),
])

patch(GR, [
    ("        versionCode 105\n", "        versionCode 106\n"),
    ('        versionName "0.4.0-m113"\n', '        versionName "0.4.0-m114"\n'),
])

print("done")
