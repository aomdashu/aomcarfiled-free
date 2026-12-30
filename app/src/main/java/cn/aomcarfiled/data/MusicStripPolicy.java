package cn.aomcarfiled.data;

/**
 * m150→m152→m155：底栏音乐区纯策略——三键（上一曲 / 播放暂停（1.25 倍主键，
 * 与 GardenMusicCard 口径一致）/ 下一曲）在 Dock 底片**右端音乐区**内居中横排。
 * m155 增强：键区左侧加**歌名区**（当前曲目一行省略显示，点击拉起音乐应用）；
 * 命中下标 0/1/2 对齐 MediaBridge.PREV/TOGGLE/NEXT，HIT_TITLE = 3 对齐歌名区。
 * 可离线断言。
 */
public final class MusicStripPolicy {

    /** 键上下内衬（dp）：键半径 = (区高 − 2×内衬) / 2。 */
    public static final int PAD_DP = 8;
    /** 触摸余量（dp）：命中半径 = 键半径 + 这个数。 */
    public static final int TOUCH_SLACK_DP = 6;
    /** 播放/暂停主键放大倍数（与 GardenMusicCard 的 midSize 一致）。 */
    public static final float MID_SCALE = 1.25f;
    /** m155：歌名区宽（dp）——一行省略显示当前曲目。m159 由 120 提到 176：左段让给封面缩略图。 */
    public static final int TITLE_DP = 176;
    /** m159：封面缩略图边长（dp）——画在歌名区左段，与三键等高量级。 */
    public static final int ART_DP = 56;
    /** m159：封面到歌名的缝（dp）。 */
    public static final int ART_GAP_DP = 8;
    /** m155：歌名区命中标识（> 2 即非三键）。 */
    public static final int HIT_TITLE = 3;
    /** m155/m754：进度线厚（dp），加厚到 3dp 与圆角底片更协调。 */
    public static final int PROG_DP = 3;

    private MusicStripPolicy() {}

    /** 键半径（px）：音乐区内容高的一半（区高 = Dock 底片高）。 */
    public static float keyHalf(int zoneHeightPx, float densityScale) {
        int pad = Math.round(PAD_DP * densityScale);
        return Math.max(1f, (zoneHeightPx - pad * 2) / 2f);
    }

    /** 键区宽（px）：键直径的 4 倍——三键各占一档，键间距 ≈ 1.33 倍直径。 */
    public static float keysWidth(float keyHalfPx) {
        return keyHalfPx * 8f;
    }

    /** 歌名区宽（px）：固定 dp 值 × 密度。 */
    public static float titleWidth(float densityScale) {
        return TITLE_DP * densityScale;
    }

    /** m159：封面缩略图边长（px）——不高于区高扣上下各 4dp，薄档也不溢出。 */
    public static float artSide(int zoneHeightPx, float densityScale) {
        return Math.max(1f, Math.min(ART_DP * densityScale,
                zoneHeightPx - 8f * densityScale));
    }

    /** m159：封面左缘（px）——歌名区左缘内缩 4dp。 */
    public static float artLeft(float zoneLeftPx, float densityScale) {
        return zoneLeftPx + 4f * densityScale;
    }

    /** m159：封面右缘（px）。 */
    public static float artRight(float zoneLeftPx, int zoneHeightPx, float densityScale) {
        return artLeft(zoneLeftPx, densityScale) + artSide(zoneHeightPx, densityScale);
    }

    /** m159：歌名文字可用宽（px）：歌名区右缘减封面与缝。 */
    public static float titleTextWidth(float densityScale) {
        return Math.max(0f, (TITLE_DP - ART_DP - ART_GAP_DP - 4f) * densityScale);
    }

    /** m159：歌名文字中线 x（px）：封面右缘+缝 到 歌名区右缘 的中点。 */
    public static float titleTextCenterX(float zoneLeftPx, int zoneHeightPx, float densityScale) {
        float textLeft = artRight(zoneLeftPx, zoneHeightPx, densityScale)
                + ART_GAP_DP * densityScale;
        return (textLeft + zoneLeftPx + titleWidth(densityScale)) / 2f;
    }

    /** 音乐区总宽（px）：歌名区 + 键区。 */
    public static float zoneWidth(float keyHalfPx, float densityScale) {
        return keysWidth(keyHalfPx) + titleWidth(densityScale);
    }

    /** 键区左缘（px）= 音乐区左缘 + 歌名区宽。 */
    public static float keysLeft(float zoneLeftPx, float densityScale) {
        return zoneLeftPx + titleWidth(densityScale);
    }

    /** 三键中心 x（px）：键区内均分（1/6、3/6、5/6 处）。 */
    public static float[] keyX(float keysLeftPx, float keysWidthPx) {
        return new float[]{keysLeftPx + keysWidthPx / 6f,
                keysLeftPx + keysWidthPx / 2f,
                keysLeftPx + keysWidthPx * 5f / 6f};
    }

    /** 歌名区命中。 */
    public static boolean hitTitle(float x, float zoneLeftPx, float densityScale) {
        return x >= zoneLeftPx && x < zoneLeftPx + titleWidth(densityScale);
    }

    /** 命中：返回 0/1/2（对齐 MediaBridge.PREV/TOGGLE/NEXT）、HIT_TITLE（歌名区）、-1（区外）。 */
    public static int hit(float x, float y, float zoneLeftPx, float zoneWidthPx,
                          int zoneHeightPx, float densityScale) {
        float keyHalf = keyHalf(zoneHeightPx, densityScale);
        float cy = zoneHeightPx / 2f;
        float slack = keyHalf + TOUCH_SLACK_DP * densityScale;
        if (Math.abs(y - cy) > slack) return -1;
        float kLeft = keysLeft(zoneLeftPx, densityScale);
        float kWidth = keysWidth(keyHalf);
        if (hitTitle(x, zoneLeftPx, densityScale) && kLeft >= zoneLeftPx) return HIT_TITLE;
        // m754：键区内按三等分命中（消除键间死区与半径重叠）。
        if (x >= kLeft && x < kLeft + kWidth && kWidth > 0f) {
            int idx = (int) ((x - kLeft) * 3f / kWidth);
            return idx < 0 ? 0 : (idx > 2 ? 2 : idx);
        }
        return -1;
    }
}
