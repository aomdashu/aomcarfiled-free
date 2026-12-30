package cn.aomcarfiled.data;

/**
 * m434：时间卡的**显示样式**（用户自选，不随卡高自动切换）。
 *
 * <h4>为什么要这个类（用户「取消自适应切换卡片，把当前三个样式改为自选」）</h4>
 *
 * 改之前时间卡的样子由**卡高**自动决定：
 *
 * <pre>
 *   净高 &gt;= 106dp  → 表盘档（dial=true），再按 clock_flip_style 分数字/表盘
 *   净高 &lt;  106dp  → 小卡档（mini=true），一行数字 + 天气图标
 * </pre>
 *
 * 所以同一张卡在不同高度会"变形"，用户没法让它在所有尺寸下都保持自己喜欢的
 * 样子。这一版把"长什么样"从尺寸里拿出来，交给用户选；尺寸只决定**同一套画法
 * 按多大比例画**。
 *
 * <h4>为什么放 data 包且不引用 Android 类</h4>
 *
 * 纯 javac 离线断言要求类里不能出现 Android 类型（否则运行时抛 {@code Stub!}，
 * 整套检查会静默失败 —— 本工程踩过：表现为套数少一套却"全绿"）。
 *
 * <h4>编号为什么从 0 起且必须稳定</h4>
 *
 * 这个值会写进 SharedPreferences。重排编号会让老用户的选择整体错位一档，
 * 且不会抛任何异常 —— 是最难查的那类 bug。断言里锁了编号。
 */
public final class ClockStyle {

    private ClockStyle() {
    }

    /** 数字大时间：细体大数字按卡高撑满，绘制最省（默认）。 */
    public static final int DIGITAL = 0;

    /** 表盘 + 半透明大数字 + 指针：刻度圈是最费绘制的一套。 */
    public static final int DIAL_DIGITS = 1;

    /** 时间小卡：一行数字 + 天气图标，不画日期行。 */
    public static final int MINI = 2;

    public static final int COUNT = 3;

    /** 默认值：数字大时间。与 m434 之前的默认（clock_flip_style=true）一致。 */
    public static final int DEFAULT = DIGITAL;

    /** 名字（设置页/长按面板直接用，避免两处各写一份中文）。 */
    public static String nameOf(int style) {
        switch (style) {
            case DIAL_DIGITS:
                return "表盘时钟";
            case MINI:
                return "时间小卡";
            case DIGITAL:
            default:
                return "数字大时间";
        }
    }

    /** 副标题：说明这套样式的画法特征与代价。 */
    public static String detailOf(int style) {
        switch (style) {
            case DIAL_DIGITS:
                return "刻度圈 + 半透明大数字 + 模拟指针";
            case MINI:
                return "一行数字 + 天气图标，不显示日期";
            case DIGITAL:
            default:
                return "细体大数字按卡高撑满，绘制最省";
        }
    }

    /** 是否是表盘系（要画刻度圈）。小卡与数字都不画。 */
    public static boolean isDial(int style) {
        return style == DIAL_DIGITS;
    }

    /**
     * 是否是小卡档（不画日期行、字号折半）。
     *
     * <p>注意这是**样式**层面的判定，与卡高无关：选了小卡样式，卡再高也是小卡
     * 排法（内容居中、不铺日期行）。
     */
    public static boolean isMini(int style) {
        return style == MINI;
    }

    /**
     * 老键 {@code clock_flip_style}（boolean）迁移成三值。
     *
     * <p>为什么不写"迁移代码"而是每次读都算：老键在首次写入新键之后就废弃了，
     * 但用户可能从没进过设置页 —— 那时只存在老键。读时兼容比一次性迁移更简单，
     * 也不会出现"迁移漏了半边"的状态。
     *
     * @param legacyDigital 老键的值（true=数字，false=表盘）
     * @param hasNewKey     新键是否存在
     * @param newValue      新键的值（hasNewKey=false 时无意义）
     */
    public static int resolve(boolean legacyDigital, boolean hasNewKey, int newValue) {
        if (hasNewKey) return sanitize(newValue);
        return legacyDigital ? DIGITAL : DIAL_DIGITS;
    }

    /** 越界值归到默认，避免手改 prefs 或版本降级把卡片画成空白。 */
    public static int sanitize(int style) {
        if (style < 0 || style >= COUNT) return DEFAULT;
        return style;
    }

    /**
     * 该样式下，给定卡高能否真的画出**完整**的表盘。
     *
     * <p>用途：提醒/日志，不参与分支。画法是用户选的，永远按选的来；
     * 高度只决定盘径缩放多少（见 {@code ClockWidget.drawBigDial} 的
     * {@code halfH} 计算——它已经按可用高度夹过了）。
     */
    public static boolean dialFitsIn(int style, float heightDp) {
        return isDial(style) && heightDp >= TimeCardSizing.DIAL_MIN_DP;
    }
}
