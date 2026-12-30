# -*- coding: utf-8 -*-
"""m112：昼夜模式瘦身（删固定时间家族 / 改名 / 重排分组）。

幂等口径（沿用 m105 起的规矩）：只要「新片段整体已出现」就跳过，
不靠 `old` 计数判断——否则 new 含 old 的片段重复跑会重复插入。
"""
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def load(rel):
    b = open(os.path.join(ROOT, rel), "rb").read()
    bom = b.startswith(b"\xef\xbb\xbf")
    if bom:
        b = b[3:]
    return b.decode("utf-8").replace("\r\n", "\n"), bom


def save(rel, s, bom):
    data = ("\ufeff" if bom else "") + s.replace("\r\n", "\n").replace("\n", "\r\n")
    open(os.path.join(ROOT, rel), "wb").write(data.encode("utf-8"))


def patch(rel, pairs):
    s, bom = load(rel)
    for old, new in pairs:
        if new and new in s:
            print("SKIP  %s  %s" % (rel, new.splitlines()[0][:46]))
            continue
        if not new and old not in s:
            # 纯删除片段：旧文本已不在 = 已经删过了。
            print("SKIP  %s  (delete)" % rel)
            continue
        n = s.count(old)
        if n != 1:
            print("ABORT %s  count=%d  %r" % (rel, n, old[:70]))
            sys.exit(1)
        s = s.replace(old, new)
        print("APPLY %s  %s" % (rel, new.splitlines()[0][:46] if new else "-"))
    save(rel, s, bom)


# ---------------------------------------------------------------- DayNightPolicy
POLICY = "app/src/main/java/cn/wayecai/leghome/data/DayNightPolicy.java"
patch(POLICY, [
    (
        "public final class DayNightPolicy {\n"
        "    public static final int DAY = 0, NIGHT = 1, SYSTEM = 2, TIME = 3, BRIGHTNESS = 4, SUN = 5;\n",
        "public final class DayNightPolicy {\n"
        "    /*\n"
        "     * m112（用户「昼夜切换删除无用选项……模式删除固定时间……优化分组设置」）：\n"
        "     * 删除「固定时间」与「固定时间+屏幕亮度」两个模式后重新编号，编号与设置页\n"
        "     * 的展示顺序逐位对应。旧编号经 migratedMode(int) 一次性迁移（见\n"
        "     * NightMode.mode() 的 night_mode_v2 标记），不做静默猜测。\n"
        "     */\n"
        "    public static final int DAY = 0, NIGHT = 1, SYSTEM = 2, BRIGHTNESS = 3, SUN = 4;\n",
    ),
    (
        "    public static final int HEADLIGHTS = 6;\n"
        "    /** 固定时间 + 屏幕亮度（OR）。 */\n"
        "    public static final int TIME_BRIGHTNESS = 7;\n"
        "    /** 日出日落 + 屏幕亮度（OR）。 */\n"
        "    public static final int SUN_BRIGHTNESS = 8;\n",
        "    public static final int HEADLIGHTS = 5;\n"
        "    /** 日出日落 + 屏幕亮度（OR）。 */\n"
        "    public static final int SUN_BRIGHTNESS = 6;\n",
    ),
    (
        "    /** 该模式是否需要读取 SCREEN_BRIGHTNESS（组合模式也必须读）。 */\n"
        "    public static boolean usesBrightness(int mode) {\n"
        "        return mode == BRIGHTNESS || mode == TIME_BRIGHTNESS || mode == SUN_BRIGHTNESS;\n"
        "    }\n"
        "\n"
        "    /** 该模式是否需要本地分钟数（组合模式也必须算）。 */\n"
        "    public static boolean usesClock(int mode) {\n"
        "        return mode == TIME || mode == TIME_BRIGHTNESS;\n"
        "    }\n",
        "    /** 该模式是否需要读取 SCREEN_BRIGHTNESS（组合模式也必须读）。 */\n"
        "    public static boolean usesBrightness(int mode) {\n"
        "        return mode == BRIGHTNESS || mode == SUN_BRIGHTNESS;\n"
        "    }\n"
        "\n"
        "    /**\n"
        "     * m112 旧模式编号 → 新编号。只对历史版本写下的 night_mode 生效一次：\n"
        "     * 旧 3「固定时间」→ 日出日落（同样是按天时判夜，且不用手填两个时刻），\n"
        "     * 旧 7「固定时间+屏幕亮度」→ 日出日落+屏幕亮度（保留 OR 口径），\n"
        "     * 其余按下表直迁；越界值兜底到夜间模式，不猜用户意图。\n"
        "     */\n"
        "    public static int migratedMode(int legacy) {\n"
        "        switch (legacy) {\n"
        "            case 0: return DAY;\n"
        "            case 1: return NIGHT;\n"
        "            case 2: return SYSTEM;\n"
        "            case 3: return SUN;\n"
        "            case 4: return BRIGHTNESS;\n"
        "            case 5: return SUN;\n"
        "            case 6: return HEADLIGHTS;\n"
        "            case 7: return SUN_BRIGHTNESS;\n"
        "            case 8: return SUN_BRIGHTNESS;\n"
        "            default: return NIGHT;\n"
        "        }\n"
        "    }\n",
    ),
    (
        "    /** Day begins inclusively; night begins inclusively. Equal endpoints mean no day interval. */\n"
        "    public static boolean timeNight(int minute, int dayStart, int nightStart) {\n"
        "        minute = (minute % 1440 + 1440) % 1440;\n"
        "        dayStart = (dayStart % 1440 + 1440) % 1440;\n"
        "        nightStart = (nightStart % 1440 + 1440) % 1440;\n"
        "        if (dayStart == nightStart) return true;\n"
        "        boolean day = dayStart < nightStart ? minute >= dayStart && minute < nightStart\n"
        "                : minute >= dayStart || minute < nightStart;\n"
        "        return !day;\n"
        "    }\n"
        "\n",
        "",
    ),
    (
        "    public static boolean desiredNight(int mode, boolean systemNight, int minute,\n"
        "                                       int dayStart, int nightStart, int brightness, int threshold,\n"
        "                                       long utcMillis, double latitude, double longitude) {\n"
        "        return desiredNight(mode, systemNight, minute, dayStart, nightStart,\n"
        "                brightness, threshold, utcMillis, latitude, longitude, null);\n"
        "    }\n"
        "\n"
        "    /** 带原车大灯信号的版本：headlights = null（无信号）时哈弗大灯模式降级跟随系统。 */\n"
        "    public static boolean desiredNight(int mode, boolean systemNight, int minute,\n"
        "                                       int dayStart, int nightStart, int brightness, int threshold,\n"
        "                                       long utcMillis, double latitude, double longitude,\n"
        "                                       Boolean headlights) {\n"
        "        switch (mode) {\n"
        "            case DAY: return false;\n"
        "            case NIGHT: return true;\n"
        "            case TIME: return timeNight(minute, dayStart, nightStart);\n"
        "            case BRIGHTNESS: return brightnessNight(brightness, threshold, systemNight);\n"
        "            case SUN: return solarNight(utcMillis, latitude, longitude, systemNight);\n"
        "            case HEADLIGHTS: return headlightsNight(headlights, systemNight);\n"
        "            case TIME_BRIGHTNESS:\n"
        "                return combinedNight(mode, timeNight(minute, dayStart, nightStart),\n"
        "                        brightness, threshold, systemNight);\n"
        "            case SUN_BRIGHTNESS:\n"
        "                return combinedNight(mode, solarNight(utcMillis, latitude, longitude, systemNight),\n"
        "                        brightness, threshold, systemNight);\n"
        "            default: return systemNight;\n"
        "        }\n"
        "    }\n",
        "    public static boolean desiredNight(int mode, boolean systemNight, int brightness, int threshold,\n"
        "                                       long utcMillis, double latitude, double longitude) {\n"
        "        return desiredNight(mode, systemNight, brightness, threshold,\n"
        "                utcMillis, latitude, longitude, null);\n"
        "    }\n"
        "\n"
        "    /** 带原车大灯信号的版本：headlights = null（无信号）时哈弗大灯模式降级跟随系统。 */\n"
        "    public static boolean desiredNight(int mode, boolean systemNight, int brightness, int threshold,\n"
        "                                       long utcMillis, double latitude, double longitude,\n"
        "                                       Boolean headlights) {\n"
        "        switch (mode) {\n"
        "            case DAY: return false;\n"
        "            case NIGHT: return true;\n"
        "            case BRIGHTNESS: return brightnessNight(brightness, threshold, systemNight);\n"
        "            case SUN: return solarNight(utcMillis, latitude, longitude, systemNight);\n"
        "            case HEADLIGHTS: return headlightsNight(headlights, systemNight);\n"
        "            case SUN_BRIGHTNESS:\n"
        "                return combinedNight(mode, solarNight(utcMillis, latitude, longitude, systemNight),\n"
        "                        brightness, threshold, systemNight);\n"
        "            default: return systemNight;\n"
        "        }\n"
        "    }\n",
    ),
    (
        "    /**\n"
        "     * 组合模式：主来源 OR 屏幕亮度（用户 2026-11-15 明确选「任一满足即夜间」）。\n"
        "     * brightness &lt; 0 / &gt; 255 表示读取失败或越界，此时亮度条件不参与，\n"
        "     * 只按主来源判定 —— 不把「读不到」当成夜间，也不拿 systemNight 补位。\n"
        "     */\n"
        "    public static boolean combinedNight(int mode, boolean primaryNight, int brightness,\n"
        "                                        int threshold, boolean systemNight) {\n"
        "        if (mode != TIME_BRIGHTNESS && mode != SUN_BRIGHTNESS) return primaryNight;\n",
        "    /**\n"
        "     * 组合模式：主来源 OR 屏幕亮度（用户 2026-11-15 明确选「任一满足即夜间」）。\n"
        "     * brightness &lt; 0 / &gt; 255 表示读取失败或越界，此时亮度条件不参与，\n"
        "     * 只按主来源判定 —— 不把「读不到」当成夜间，也不拿 systemNight 补位。\n"
        "     * m112 起只剩「日出日落+屏幕亮度」一个组合模式，时间窗版本随固定时间一起删除。\n"
        "     */\n"
        "    public static boolean combinedNight(int mode, boolean primaryNight, int brightness,\n"
        "                                        int threshold, boolean systemNight) {\n"
        "        if (mode != SUN_BRIGHTNESS) return primaryNight;\n",
    ),
])

# ---------------------------------------------------------------- NightMode
NIGHTMODE = "app/src/main/java/cn/wayecai/leghome/data/NightMode.java"
patch(NIGHTMODE, [
    ("import java.lang.ref.WeakReference;\nimport java.util.Calendar;\n",
     "import java.lang.ref.WeakReference;\n"),
    (
        '    public static final String[] MODE_NAMES = {\n'
        '            "总是日间", "总是夜间", "跟随安卓系统", "固定时间", "跟随系统亮度", "日出日落",\n'
        '            "哈弗 H6 大灯", "固定时间+屏幕亮度", "日出日落+屏幕亮度"\n'
        '    };\n'
        '    private static final String FILE = "legacy_home"; // Same file as Prefs, included in its snapshot.\n',
        '    /**\n'
        '     * m112：模式名与 `DayNightPolicy` 编号逐位对应，设置页按「手动指定 / 自动判断」\n'
        '     * 两组铺开。「总是日间 / 总是夜间 / 跟随安卓系统」改为「日间模式 / 夜间模式 /\n'
        '     * 跟随系统」；「固定时间」家族整体删除（要手填两个时刻，与日出日落重复）。\n'
        '     */\n'
        '    public static final String[] MODE_NAMES = {\n'
        '            "日间模式", "夜间模式", "跟随系统", "跟随系统亮度", "日出日落",\n'
        '            "哈弗 H6 大灯", "日出日落+屏幕亮度"\n'
        '    };\n'
        '    private static final String FILE = "legacy_home"; // Same file as Prefs, included in its snapshot.\n'
        '    /** 模式编号 m112 改版一次性迁移标记（旧值 → 新值见 DayNightPolicy.migratedMode）。 */\n'
        '    private static final String KEY_MODE_MIGRATED = "night_mode_v2";\n',
    ),
    (
        '    public static int mode(Context c) {\n'
        '        return clampMode(prefs(c).getInt("night_mode", DayNightPolicy.NIGHT));\n'
        '    }\n'
        '    private static int clampMode(int mode) {\n'
        '        return Math.max(0, Math.min(MODE_NAMES.length - 1, mode));\n'
        '    }\n'
        '    public static int dayStart(Context c) {\n'
        '        return Math.max(0, Math.min(1439, prefs(c).getInt("night_day_start", 7 * 60)));\n'
        '    }\n'
        '    public static int nightStart(Context c) {\n'
        '        return Math.max(0, Math.min(1439, prefs(c).getInt("night_night_start", 19 * 60)));\n'
        '    }\n',
        '    /**\n'
        '     * m112：编号前移后必须先迁移一次历史值——新旧在 3~6 段语义不同，没标记时\n'
        '     * 直接 clamp 会把旧的「跟随系统亮度(4)」读成新的「日出日落(4)」。迁移与标记\n'
        '     * 在同一次 edit 里落盘，PREFERENCE 监听重入时读到的已是新值和已置标记。\n'
        '     */\n'
        '    public static int mode(Context c) {\n'
        '        SharedPreferences p = prefs(c);\n'
        '        int raw = p.getInt("night_mode", DayNightPolicy.NIGHT);\n'
        '        if (!p.getBoolean(KEY_MODE_MIGRATED, false)) {\n'
        '            raw = DayNightPolicy.migratedMode(raw);\n'
        '            p.edit().putInt("night_mode", raw).putBoolean(KEY_MODE_MIGRATED, true).apply();\n'
        '        }\n'
        '        return clampMode(raw);\n'
        '    }\n'
        '    private static int clampMode(int mode) {\n'
        '        return Math.max(0, Math.min(MODE_NAMES.length - 1, mode));\n'
        '    }\n',
    ),
    (
        '    public static void setMode(Context c, int mode) {\n'
        '        prefs(c).edit().putInt("night_mode", clampMode(mode)).apply();\n'
        '        settingsChanged(c);\n'
        '    }\n'
        '    public static void setSchedule(Context c, int dayStart, int nightStart) {\n'
        '        prefs(c).edit().putInt("night_day_start", Math.max(0, Math.min(1439, dayStart)))\n'
        '                .putInt("night_night_start", Math.max(0, Math.min(1439, nightStart))).apply();\n'
        '        settingsChanged(c);\n'
        '    }\n',
        '    public static void setMode(Context c, int mode) {\n'
        '        prefs(c).edit().putInt("night_mode", clampMode(mode))\n'
        '                .putBoolean(KEY_MODE_MIGRATED, true).apply();\n'
        '        settingsChanged(c);\n'
        '    }\n',
    ),
    (
        '        long now = System.currentTimeMillis();\n'
        '        int minute = 0;\n'
        '        if (DayNightPolicy.usesClock(selected)) {\n'
        '            Calendar local = Calendar.getInstance();\n'
        '            local.setTimeInMillis(now);\n'
        '            minute = local.get(Calendar.HOUR_OF_DAY) * 60 + local.get(Calendar.MINUTE);\n'
        '        }\n',
        '        long now = System.currentTimeMillis();\n',
    ),
    (
        '        boolean desired = DayNightPolicy.desiredNight(selected, systemNight,\n'
        '                minute,\n'
        '                dayStart(c), nightStart(c), brightness, brightnessThreshold(c), now,\n'
        '                Prefs.weatherLat(c), Prefs.weatherLon(c), headlights);\n',
        '        boolean desired = DayNightPolicy.desiredNight(selected, systemNight,\n'
        '                brightness, brightnessThreshold(c), now,\n'
        '                Prefs.weatherLat(c), Prefs.weatherLon(c), headlights);\n',
    ),
])

print("done")
