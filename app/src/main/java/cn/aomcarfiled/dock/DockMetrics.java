package cn.aomcarfiled.dock;

import android.content.Context;

import cn.aomcarfiled.ui.Ui;

/**
 * Dock 栏的尺寸口径 —— 全局唯一一份。
 *
 * 这些数字以前散在三处：{@code DockView} 里的绘制、{@code SettingsActivity} 里
 * 换布局预览要扣掉的侧栏宽、面板里给用户看的那句尺寸说明（当时写的是"图标 50dp，
 * Dock 厚 84dp"）。前两处至少还能编译报错逼着一起改，第三处是硬编码文案 —— 图标从
 * 48 提到 52、厚度从 84 收到 78 之后，面板上还写着 50/84，用户看到的是三组
 * 互相对不上的数字，只能全都不信。
 *
 * 所以这里同时提供**数值**和**描述文案**，谁要展示尺寸就来取，别再手写。
 *
 * 2026-11-12 用户要求「宽度增加可调节档位和快捷档位」：布尔两档（标准/窄）升级为
 * 多档等比梯（{@link #GEARS}），图标按 ~0.82 比例跟缩（{@link #GEAR_ICONS}）。
 * 档 1（52）与档 2（64）沿用旧「窄档/标准」的实测值。
 *
 * 2026-11-21 用户「删除宽档及以上」：原先的 5 档梯（44/52/64/76/88）砍掉最宽两档
 * 76/88，只留 44/52/64。原因是宽档下底栏左侧那些固定段（应用格 / 地图钮 /
 * 控制中心 / 回家上班）随档位线性放大，音乐卡被挤到只剩三百来 px，三键再怎么
 * 自适应也舒展不开（m193 只是让它们别飞出卡片，治标）。砍掉后「标准」就是
 * 最宽档，原来给 88dp 用的 GEAR_WIDE 常量一并退役。
 * 旧布尔键的迁移在 Prefs.dockGear（dock_size 0→档2 / 1→档1）。
 */
public final class DockMetrics {

    private DockMetrics() {}

    /** 栏厚档位表（dp）：底栏取高，侧栏取宽。 */
    public static final int[] GEARS = {44, 52, 64};
    /** 与档位配套的图标边长（dp）：约 0.82×栏厚，档 1/2 与旧实测值一致。 */
    public static final int[] GEAR_ICONS = {36, 44, 52};

    /**
     * 快捷档位下标：小 / 中 / 大。
     *
     * m195 用户「删除宽档及以上」：档梯从 5 档砍到 3 档（44/52/64）。
     * m196 用户「只剩 3 档，无需全部档位二级页面，直接在设置内选择」+「小 / 中 / 大」：
     * 三档平铺之后每个都要有名字，于是从「窄档 / 标准」这种相对旧档梯的名字
     * 改成尺寸导向的小 / 中 / 大 —— 只留两项会有一个没名字，并列时看着偏。
     */
    public static final int GEAR_SMALL = 0;
    public static final int GEAR_NARROW = 1;
    public static final int GEAR_STD = 2;

    public static int gearCount() {
        return GEARS.length;
    }

    public static int clampGear(int gear) {
        return Math.max(0, Math.min(GEARS.length - 1, gear));
    }

    public static int thickDp(int gear) {
        return GEARS[clampGear(gear)];
    }

    public static int iconDp(int gear) {
        return GEAR_ICONS[clampGear(gear)];
    }

    /** 档位名（m196）：小 / 中 / 大，三档一一对应，不再有「档位 N」这种兜底。 */
    public static String gearLabel(int gear) {
        gear = clampGear(gear);
        if (gear == GEAR_SMALL) return "小";
        if (gear == GEAR_NARROW) return "中";
        return "大";
    }

    /**
     * 首末两项与栏两端的留白：贴边的图标看起来像被切了一半。
     *
     * 2026-11-03 从 14 收到 8。竖栏一共只有 323dp 可分配，两端各 14dp 就是 28dp ——
     * 相当于白扔掉大半个图标位，换来的是首末两项离胶囊端头 14dp。收到 8 后胶囊端头
     * 仍是圆的、不会贴脸，但每个格多出 6dp 给图标。
     */
    public static final int RUN_PAD = 3;

    /**
     * 应用页入口（九点圆钮）的落点：insets 之外留 6dp 进框，贴屏底。
     *
     * m135 用户「负一屏应用按钮的位置和主页位置一致」：桌面那颗兜底圆钮一直是
     * 「左缘 = 左 insets、底距 = 4dp + 底 insets」，负一屏却各自加了 14dp 内缩 ——
     * 720p/1.75x 下就是右移 24.5px、上移 17.5px，两页同一个钮落在两个角上。
     * 现在两页都从这里取数，改一处两页同步；圆钮直径照旧走 {@link #thickDp}。
     *
     * m139 用户「应用页按钮向右移动几个像素至于框内」：0dp 时圆钮左缘正压在
     * 左侧壁纸卡的边框线上、外圈还出框；6dp（1.75 密度地板约 10px）让整颗
     * 钮落进卡内。两页共用同一常量，负一屏底排锚点一起走，仍是同一条竖轴。
     */
    public static final int APPS_BUTTON_LEFT_DP = 6;
    public static final int APPS_BUTTON_BOTTOM_DP = 4;
    /**
     * 侧栏胶囊顶与组件壳顶对齐：SlotGrid 外侧留白是 3dp（HomeActivity.buildUi 里
     * grid.setPadding(pad, pad, pad, pad)），这里若留 8dp，Dock 板顶就比组件壳顶
     * 低 5dp —— 按 Ui.dp 的 1.75 密度地板换算约 9px，720p 上两条顶缘一眼能看出错开。
     * 2026-11-10 从 8 收到 3：只改整列下移量，图标各格仍由 DockView 在剩余高度内
     * 均分（plateBounds 与命中同源，不用跟着改）。这推翻台账第 55/56 项「侧栏独立
     * 下移 8dp / 保留顶部 8dp」的旧结论 —— 当时只看了 Dock 自身，没和组件壳顶比。
     * DIVIDER_INSET_DP 是分隔线的水平内缩，与顶缘无关，不要跟着一起改。
     */
    public static final int SIDE_TOP_DP = 3;
    public static final int DIVIDER_INSET_DP = 8;

    /**
     * 底栏格距上限（A1，2026-11-04）：底栏整宽平分在 5~6 格时格距 ~146dp、图标 52dp，
     * 相邻空 94dp，一排孤岛。改为固定格距 + 整组居中：格距 = 图标 + 缝，放不下才
     * 回落平分。缝取 18dp —— 底栏没有竖栏的胶囊端头问题，但 60cm 外两个图标
     * 之间至少要留一条可辨认的缝。
     */
    public static int pitchDp(int gear) {
        return iconDp(gear) + (gear <= GEAR_NARROW ? 6 : 8);
    }

    /** [已退役 2026-11-03] 图标与标签之间的缝，标签随应用名一起撤出 dock。 */
    public static final int ICON_LABEL_GAP = 4;

    /** [已退役 2026-11-03] 标签字号，标签撤出后不再使用。 */
    public static final int LABEL_SP = 11;

    /*
     * 竖栏顶部那一段（时间 + 短分隔线）。全部按栏厚取比例，参照参考图实测：
     * 时间中心在 0.41×栏宽处、分隔线在 0.72×栏宽处、第一格从 1.04×栏宽处开始。
     *
     * 0.84 改成 0.80：栏厚收到 70 之后，这块如果还按 0.84 算就是 59dp，五格分到的
     * 高度只剩 47dp/格，52 的图标会被自适应压到 35 —— 整个栏看着像"图标都缩水了"。
     * 压掉 3dp（时间少半号字、分隔线上移 2dp）换回来的是每格 3dp。
     *
     * 用比例而不是固定 dp：窄档栏厚 56dp 时若还用 20sp 的字，时间会顶到胶囊的
     * 半圆里被裁掉一截。
     */
    public static int headDp(int gear) {
        return Math.round(thickDp(gear) * 0.70f);
    }

    public static int headTextDp(int gear) {
        return Math.round(thickDp(gear) * 0.26f);
    }

    public static int timeBaselineDp(int gear) {
        return Math.round(thickDp(gear) * 0.48f);
    }

    public static int dividerDp(int gear) {
        return Math.round(thickDp(gear) * 0.64f);
    }

    /**
     * 给用户看的尺寸描述，例如"图标 52dp · 栏厚 64dp"。
     *
     * 面板里那一行说明文字就吃这个返回值，别再手写数字 —— 手写的那一版已经
     * 落后了两轮改动。
     */
    public static String sizeLabel(int gear) {
        return "图标 " + iconDp(gear) + "dp · 栏厚 " + thickDp(gear) + "dp";
    }

    /**
     * 底栏四类可见物件的统一边长（px）—— 应用图标 / 格位直径 / 功能钮底板 / 音乐卡封面。
     *
     * m263 用户「负一屏底部栏的功能按钮和主页底部栏的按钮大小不统一」。
     *
     * 实测差异（density 1.75 地板 / 中档 52dp）：
     *   主页控制中心、导航钮高 **81px**；负一屏同样的两颗钮高 **63px**，差 18px。
     *
     * 根因不是"一个公式算错"，而是**两条不同的公式各自算了一遍**：
     *   · 主页 {@code BottomDockSlots.slotDiameter} = min(rowH − 6dp, 52dp)
     *   · 负一屏 {@code GardenMusicCard.artSizePx}  = rowH − 16dp（上下各 8dp 内衬）
     * 后者才是对的 —— 底排所有可见物件（应用图标、功能钮底板、音乐卡封面）都落在
     * 同一行高里，音乐卡的封面必然要扣掉自己的内衬才不顶格，其它物件要与它对齐
     * 就得用同一个减数。主页那版少扣了 10dp，所以它自己内部也对不齐：
     * 主页应用图标 81px vs 主页音乐卡封面 63px，同一排里差 18px。
     *
     * 现在这条**唯一出口**由两页共用：GardenActivity 的 plateH、
     * GardenDockSlots 的格位直径、HomeActivity 的 plateH、BottomDockSlots 的
     * 图标直径全部改吃它。任何一页再自己写减数，自检会红。
     *
     * 为什么放 DockMetrics 而不是 GardenMusicCard：这个类不 import 任何 View/包内
     * 实现，只做 dp→px 换算，放这里两页都能取而不产生「主页依赖 garden 包」的倒挂
     * （BottomDockSlots 的注释一直强调"不引用 garden 包的 artSizePx"）。
     */
    public static float itemSidePx(Context c, float rowHeightPx) {
        // 上下各 8dp 内衬 = 合计 16dp；与 GardenMusicCard.ART_PAD_DP 同值。
        return Math.max(0f, rowHeightPx - Ui.dpf(c, 8f) * 2f);
    }
}
