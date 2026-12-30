package cn.aomcarfiled.data;

/** 车速只认带速度且十秒内的定位；无速度字段不能解释成静止。 */
public final class SpeedFixPolicy {
    public static final long MAX_AGE_MS = 10_000L;

    /**
     * 2026-11-25（用户「车速低于20不显示」）：负一屏数字车速默认低于 20km/h 不画。
     *
     * 为什么是 20：车机 GPS 在静止或低速时给的 0~19km/h 抖个不停（卫星漂移、
     * 停车怠速），这个区间的数字既不准也没用；到 20 才认为「真在开」。
     * 2026-11-25 起门槛可在设置页调（Prefs.gardenSpeedMin），这里只是默认值，
     * 也是自检脚本 checkGardenGpsGlyph 的基准口径。
     * 只作用于负一屏 drawSpeed —— 桌面导航卡的车速走 SpeedWidget 自己的口径，
     * 不受这个门槛影响（用户明确只要求负一屏）。
     */
    public static final int MIN_VISIBLE_KMH = 20;

    private SpeedFixPolicy() {}

    public static boolean fresh(long fixElapsed, long nowElapsed) {
        return fixElapsed >= 0 && nowElapsed >= fixElapsed && nowElapsed - fixElapsed <= MAX_AGE_MS;
    }

    public static int speedKmh(boolean hasSpeed, float metersPerSecond, long fixElapsed, long nowElapsed) {
        if (!hasSpeed || Float.isNaN(metersPerSecond) || Float.isInfinite(metersPerSecond)
                || metersPerSecond < 0 || !fresh(fixElapsed, nowElapsed)) return -1;
        return Math.round(metersPerSecond * 3.6f);
    }

    /**
     * 2026-11-25（用户「车速增加速度补偿」）：在测得车速上叠加一个可调偏移并夹到 [0, 300]。
     * 车机 GPS 读数整体偏高或偏低时，用户可给一个补偿值（如 -5 或 +3），显示值 = 测得车速 + 偏移。
     * 夹到 0 下限很重要：-1/-2 是「无定位/无权限」的哨兵值，不能被负偏移伪造出来；
     * 300 上限只是防止误设天文数字（车速表再快也不可能到 300）。
     * -1/-2 原样透传，交给 hasFix/gardenGlyphVisible 判空。
     */
    public static int compensate(int speedKmh, int offset) {
        if (speedKmh < 0) return speedKmh;
        int out = speedKmh + offset;
        if (out < 0) return 0;
        if (out > 300) return 300;
        return out;
    }

    /**
     * m129：负一屏无有效定位时不再画那张斜杠卫星占位图。
     * -1 = 无信号/搜星无结果，-2 = 无权限，两者都整块留空。
     * 2026-11-25 起门槛可调：无参版用默认值 {@link #MIN_VISIBLE_KMH}（自检脚本基准），
     * 实际绘制走 gardenGlyphVisible(int, int) 读 Prefs 的用户设定。
     */
    public static boolean gardenGlyphVisible(int speedKmh) {
        return gardenGlyphVisible(speedKmh, MIN_VISIBLE_KMH);
    }

    /** 2026-11-25：按用户设定的低速门槛判断负一屏车速是否绘制。 */
    public static boolean gardenGlyphVisible(int speedKmh, int minVisible) {
        return speedKmh >= minVisible;
    }

    /** m129 原口径：有有效定位就算（含真实静止 0）。保留给「是否定位成功」的语义。 */
    public static boolean hasFix(int speedKmh) {
        return speedKmh >= 0;
    }
}
