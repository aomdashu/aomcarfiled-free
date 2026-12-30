# -*- coding: utf-8 -*-
"""m115：导航卡片与最小模式（数字档）时间卡的冲突。

用户：「导航卡片和最小模式时间卡片冲突，最小模式左边尽可能保留导航卡片，
右边看情况保留天气图标」。

旧口径：数字档不论有没有导航，恒按「时钟 0.68 宽 + 整体缩到 0.5」测量，
导航卡于是被塞进左侧三分之一并缩成小字；右侧还固定占着天气图标位；
摘要行（日期 · 天气）又贴在卡底与导航下段叠字。

新口径：
  ① 导航进行中且是数字档 → clock 吃满卡片高度（height - navSpace）、按真实
     像素绘制（不缩 0.5）；宽度按 TimeCardSizing.navLane 分配：能留出图标列
     才留，留不出就整宽给导航卡；
  ② 同一状态下摘要行撤走（导航下段已有时间与预计到达）；
  ③ 进出导航各触发一次重排（广播每秒一条，只在状态翻转时 requestLayout）。

跑法：python tools/patch/m115_apply.py
"""
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

SIZING = "app/src/main/java/cn/wayecai/leghome/data/TimeCardSizing.java"
CARD = "app/src/main/java/cn/wayecai/leghome/card/TimeCard.java"
CHECK = "tools/checks/TimeCardSizingCheck.java"
SELF = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
GRADLE = "app/build.gradle"


def read(rel):
    with io.open(os.path.join(ROOT, rel), "r", encoding="utf-8", newline="") as f:
        return f.read()


def write(rel, s, eol="\r\n"):
    """写回时统一行尾：每段新码都按 LF 写，落盘前折成文件本来的行尾。"""
    s = s.replace("\r\n", "\n").replace("\n", eol)
    with io.open(os.path.join(ROOT, rel), "w", encoding="utf-8", newline="") as f:
        f.write(s)


def sub(s, old, new, tag, probe=None):
    """幂等：插入类给 probe（插过就跳过），替换类判 old 是否还在。"""
    eol = "\r\n" if "\r\n" in s else "\n"
    old = old.replace("\r\n", "\n").replace("\n", eol)
    new = new.replace("\r\n", "\n").replace("\n", eol)
    if probe is not None:
        if probe.replace("\r\n", "\n").replace("\n", eol) in s:
            print("skip  %s" % tag)
            return s
    elif old not in s:
        print("skip  %s" % tag)
        return s
    print("apply %s" % tag)
    return s.replace(old, new, 1)


# ---------------------------------------------------------------- TimeCardSizing
LANE = '''    /*
     * m115（用户：「导航卡片和最小模式时间卡片冲突」）：数字档被导航卡接管时
     * 的横向分配。
     *
     * 最小模式原本是「左时钟 0.68 宽、右天气图标」的一行排法，导航一来这块
     * 地方就不够用了：导航卡是三段式（转向 / 当前道路 / 时间预计到达），
     * 塞进三分之二宽再缩一半，字全糊;右边还硬占着图标位。所以导航态先保
     * 导航卡 —— 宽度够才给图标列，不够就整宽让出去（用户：「右边看情况
     * 保留天气图标」）。
     *
     * 190dp 是导航卡的可读下限：中段「当前道路胶囊 + 全程剩余」和下段
     * 「时间 + 预计到达」左右两端撑开，再窄就互相截断。图标列上限 48dp、
     * 比例 0.18 —— 都是 720p 车机上量出来的观感值，不是功能阈值。
     */
    public static final float NAV_MIN_CLOCK_DP = 190f;
    public static final float NAV_ICON_MAX_DP = 48f;
    public static final float NAV_ICON_RATIO = 0.18f;
    public static final float NAV_ICON_GAP_DP = 8f;

    /** 导航态横向分配结果；复用实例，测量期零分配。 */
    public static final class Lane {
        public float clockWidth, iconWidth;
        public boolean icon;

        private void clear() {
            clockWidth = iconWidth = 0f;
            icon = false;
        }
    }

    /**
     * 数字档导航态的宽度分配：能留出图标列就留，留不出就把整宽给导航卡。
     * iconWidth 已含图标列与导航卡之间的缝，调用方直接 layout 右边即可。
     */
    public static Lane navLane(float width, float density, Lane out) {
        if (out == null) out = new Lane();
        out.clear();
        if (Float.isNaN(density) || Float.isInfinite(density) || density <= 0) density = 1f;
        width = nonnegative(width);
        if (width <= 0f) return out;
        float icon = Math.min(NAV_ICON_MAX_DP * density, width * NAV_ICON_RATIO);
        float gap = NAV_ICON_GAP_DP * density;
        if (width - icon - gap >= NAV_MIN_CLOCK_DP * density) {
            out.icon = true;
            out.iconWidth = icon + gap;
            out.clockWidth = width - out.iconWidth;
        } else {
            out.clockWidth = width;
        }
        return out;
    }

    private TimeCardSizing() {}'''

s = read(SIZING)
s = sub(s, "    private TimeCardSizing() {}", LANE, "TimeCardSizing.navLane",
        probe="public static Lane navLane")
write(SIZING, s)

# ---------------------------------------------------------------- TimeCard
s = read(CARD)
s = sub(s,
        "import cn.wayecai.leghome.data.TimeCardSizing;",
        "import cn.wayecai.leghome.data.NavCardStore;\n"
        "import cn.wayecai.leghome.data.TimeCardSizing;",
        "TimeCard.import", probe="import cn.wayecai.leghome.data.NavCardStore;")

s = sub(s,
        "        WeatherRepository.addListener(weatherListener);\n"
        "        clock.setAlpha(1f);",
        "        WeatherRepository.addListener(weatherListener);\n"
        "        // m115：导航进出会改变时间卡的几何（数字档要让位给导航卡），\n"
        "        // 广播每秒一条，只在状态翻转时才重排。\n"
        "        NavCardStore.addListener(stage.navPing);\n"
        "        clock.setAlpha(1f);",
        "TimeCard.attach")

s = sub(s,
        "        WeatherRepository.removeListener(weatherListener);\n"
        "        clock.animate().cancel();",
        "        WeatherRepository.removeListener(weatherListener);\n"
        "        NavCardStore.removeListener(stage.navPing);\n"
        "        clock.animate().cancel();",
        "TimeCard.detach")

s = sub(s,
        "    private final class TimeStage extends ViewGroup {\n"
        "        private final TimeCardSizing.Result geometry = new TimeCardSizing.Result();\n"
        "        private boolean wasVisible, wasDial;",
        "    private final class TimeStage extends ViewGroup {\n"
        "        private final TimeCardSizing.Result geometry = new TimeCardSizing.Result();\n"
        "        /** m115：导航态横向分配（导航卡 / 天气图标列）。 */\n"
        "        private final TimeCardSizing.Lane lane = new TimeCardSizing.Lane();\n"
        "        private boolean wasVisible, wasDial;\n"
        "        /** 本次测量采用了「数字档 + 导航」几何，见 onMeasure。 */\n"
        "        private boolean navCompact;\n"
        "        /** 本次测量给出的时钟盒（导航卡按它排），-1 = 尚未测量。 */\n"
        "        private int clockBoxW = -1, clockBoxH = -1;\n"
        "        /** 导航进出各触发一次重排；广播每秒一条，状态没翻转就不动几何。 */\n"
        "        final Runnable navPing = new Runnable() {\n"
        "            @Override public void run() {\n"
        "                if (NavCardStore.active(getContext()) != navCompact) requestLayout();\n"
        "            }\n"
        "        };",
        "TimeCard.stageFields")

s = sub(s,
        "            int exactWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);\n"
        "            int clockWidth = geometry.dial ? width : Math.round(width * 0.68f);\n"
        "            clock.measure(MeasureSpec.makeMeasureSpec(clockWidth, MeasureSpec.EXACTLY), exact(geometry.clockHeight));\n"
        "            weather.measure(MeasureSpec.makeMeasureSpec(width - clockWidth, MeasureSpec.EXACTLY),\n"
        "                    exact(geometry.clockHeight));",
        "            /*\n"
        "             * m115（用户：「导航卡片和最小模式时间卡片冲突」）：数字档一进导航，\n"
        "             * 这张卡的主角就是导航卡，「左时钟 0.68 宽 + 右天气图标」的排法必须\n"
        "             * 让位。旧口径在这里恒按 0.68 宽量时钟、再整体缩到 0.5 —— 导航卡\n"
        "             * 被塞进左侧三分之一还缩成小字，右边白占着图标位，摘要行又贴在卡底\n"
        "             * 与导航下段叠成一团。现在：宽度按 navLane 分配（留得出图标列才留），\n"
        "             * 高度吃满整卡（navSpace 之外），绘制按真实像素不缩。\n"
        "             */\n"
        "            boolean navOn = NavCardStore.active(getContext());\n"
        "            navCompact = navOn && !geometry.dial;\n"
        "            int clockWidth, clockHeight;\n"
        "            if (geometry.dial) {\n"
        "                clockWidth = width;\n"
        "                clockHeight = Math.round(geometry.clockHeight);\n"
        "            } else if (navCompact) {\n"
        "                TimeCardSizing.navLane(width, density, lane);\n"
        "                clockWidth = Math.round(lane.clockWidth);\n"
        "                clockHeight = Math.max(0, Math.round(height - geometry.navSpace));\n"
        "            } else {\n"
        "                clockWidth = Math.round(width * 0.68f);\n"
        "                clockHeight = Math.round(geometry.clockHeight);\n"
        "            }\n"
        "            clockBoxW = clockWidth;\n"
        "            clockBoxH = clockHeight;\n"
        "            int exactWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);\n"
        "            clock.measure(MeasureSpec.makeMeasureSpec(clockWidth, MeasureSpec.EXACTLY), exact(clockHeight));\n"
        "            weather.measure(MeasureSpec.makeMeasureSpec(width - clockWidth, MeasureSpec.EXACTLY),\n"
        "                    exact(clockHeight));",
        "TimeCard.measure")

s = sub(s,
        "            int width = right - left;\n"
        "            int clockWidth = geometry.dial ? width : Math.round(width * 0.68f);\n"
        "            clock.layout(0, 0, clockWidth, Math.round(geometry.clockHeight));\n"
        "            weather.layout(clockWidth, 0, width, Math.round(geometry.clockHeight));\n"
        "            float contentScale = geometry.dial ? 1f : 0.5f;",
        "            int width = right - left;\n"
        "            int clockWidth = clockBoxW >= 0 ? clockBoxW : width;\n"
        "            int clockHeight = clockBoxH >= 0 ? clockBoxH : Math.round(geometry.clockHeight);\n"
        "            clock.layout(0, 0, clockWidth, clockHeight);\n"
        "            weather.layout(clockWidth, 0, width, clockHeight);\n"
        "            // 导航卡按真实像素排（数字档也不缩），只有数字档的时钟才走半尺寸。\n"
        "            float contentScale = (geometry.dial || navCompact) ? 1f : 0.5f;",
        "TimeCard.layoutBox")

s = sub(s,
        "            if (geometry.dial) {\n"
        "                clock.setTranslationY(0f);\n"
        "                weather.setTranslationX(0f);\n"
        "                weather.setTranslationY(0f);\n"
        "            } else {",
        "            if (geometry.dial || navCompact) {\n"
        "                clock.setTranslationY(0f);\n"
        "                weather.setTranslationX(0f);\n"
        "                weather.setTranslationY(0f);\n"
        "            } else {",
        "TimeCard.layoutTrans")

s = sub(s,
        "            weather.setAlpha(geometry.visible && !geometry.dial ? 1f : 0f);",
        "            // 导航态只有在真给得出图标列时才画天气：navLane 把整宽让给导航卡时\n"
        "            // clockWidth == width，这里自然归零（用户：「右边看情况保留」）。\n"
        "            weather.setAlpha(geometry.visible && !geometry.dial && clockWidth < width ? 1f : 0f);",
        "TimeCard.weatherAlpha")

s = sub(s,
        "            summary.setAlpha(geometry.summaryAlpha);",
        "            // 导航卡吃满整卡高度时，摘要行（日期 · 天气）会压在导航下段上，\n"
        "            // 这正是「最小模式时间卡片和导航卡片冲突」的另一半 —— 导航态撤走。\n"
        "            summary.setAlpha(navCompact ? 0f : geometry.summaryAlpha);",
        "TimeCard.summaryAlpha")

write(CARD, s)

# ---------------------------------------------------------------- 离线断言
s = read(CHECK)
CHECKS = '''
        /* m115：数字档被导航卡接管时的横向分配（用户：「最小模式左边尽可能
         * 保留导航卡片，右边看情况保留天气图标」）。 */
        TimeCardSizing.Lane lane = new TimeCardSizing.Lane();
        TimeCardSizing.navLane(396, 1.75f, lane);
        check(!lane.icon && near(lane.clockWidth, 396) && lane.iconWidth == 0,
                "最小档 226dp 整宽留给导航卡，天气图标让位");
        TimeCardSizing.navLane(800, 1.75f, lane);
        check(lane.icon && near(lane.iconWidth, 98) && near(lane.clockWidth, 702),
                "宽卡留 56dp 图标列（48+8），其余给导航卡");
        check(near(lane.clockWidth + lane.iconWidth, 800), "图标列与导航卡正好铺满，不溢出");
        TimeCardSizing.navLane(242, 1f, lane);
        check(lane.icon && lane.clockWidth >= 190f && lane.clockWidth < 192f,
                "242dp 正好压线留出 190dp 导航卡 + 图标列");
        TimeCardSizing.navLane(241, 1f, lane);
        check(!lane.icon && near(lane.clockWidth, 241), "窄 1dp 就整宽让给导航卡，不留半截图标位");
        TimeCardSizing.navLane(0, 1.75f, lane);
        check(!lane.icon && lane.clockWidth == 0 && lane.iconWidth == 0, "零宽不出负宽度");
        TimeCardSizing.navLane(400, 0, lane);
        check(near(lane.clockWidth + lane.iconWidth, 400), "密度非法按 1 兜底且铺满");
'''
s = sub(s,
        "        TimeCardSizing.compute(600, 0, 1, out);",
        CHECKS + "\n        TimeCardSizing.compute(600, 0, 1, out);",
        "TimeCardSizingCheck.navLane", probe="TimeCardSizing.navLane(396")
write(CHECK, s)

# ---------------------------------------------------------------- 装机自检
s = read(SELF)
SELF_CHECKS = '''    /** m115：数字档导航态的横向分配（与 TimeCard 的测量口径同一个纯函数）。 */
    private void checkTimeCardNavLane() {
        group("时间卡 · 最小模式导航接管");
        float d = Math.max(1.75f, getResources().getDisplayMetrics().density);
        cn.wayecai.leghome.data.TimeCardSizing.Lane lane =
                new cn.wayecai.leghome.data.TimeCardSizing.Lane();
        float cardW = getResources().getDisplayMetrics().widthPixels * 0.30f;   // 一主2卡右栏的典型宽度
        cn.wayecai.leghome.data.TimeCardSizing.navLane(cardW, d, lane);
        float clockW = lane.clockWidth;
        ok("最小档导航优先占宽", "卡宽=" + Math.round(cardW) + " 导航卡=" + Math.round(clockW)
                        + " 图标列=" + Math.round(lane.iconWidth),
                clockW >= cardW * 0.55f && clockW + lane.iconWidth <= cardW + 0.5f, null);
        cn.wayecai.leghome.data.TimeCardSizing.navLane(1280, d, lane);
        ok("宽卡才留天气图标列", "导航卡=" + Math.round(lane.clockWidth)
                        + " 图标列=" + Math.round(lane.iconWidth),
                lane.icon && lane.clockWidth + lane.iconWidth <= 1280.5f, null);
        cn.wayecai.leghome.data.TimeCardSizing.navLane(Ui.dp(this, 320), d, lane);
        ok("宽卡留图标且导航卡达可读下限", "320dp 卡宽导航卡="
                        + Math.round(lane.clockWidth / d) + "dp",
                lane.icon && lane.clockWidth >= Ui.dp(this,
                        cn.wayecai.leghome.data.TimeCardSizing.NAV_MIN_CLOCK_DP) - 0.5f, null);
        cn.wayecai.leghome.data.TimeCardSizing.navLane(Ui.dp(this, 200), d, lane);
        ok("窄卡整宽让给导航卡", "200dp 卡宽导航卡=" + Math.round(lane.clockWidth / d) + "dp",
                !lane.icon && lane.clockWidth >= Ui.dp(this, 199f), null);
    }

'''
s = sub(s,
        "    private void checkTimeCardViews() {",
        SELF_CHECKS + "    private void checkTimeCardViews() {",
        "SelfCheck.checkTimeCardNavLane", probe="private void checkTimeCardNavLane")
s = sub(s,
        "        checkTimeCardViews();",
        "        checkTimeCardViews();\n        checkTimeCardNavLane();",
        "SelfCheck.call", probe="checkTimeCardNavLane();")
write(SELF, s)

# ---------------------------------------------------------------- 版本号
s = read(GRADLE)
if "0.4.0-m115" in s:
    print("skip  build.gradle.version")
else:
    s = s.replace("0.4.0-m114", "0.4.0-m115").replace("versionCode 106", "versionCode 107")
    write(GRADLE, s)
    print("apply build.gradle.version")

print("done")
