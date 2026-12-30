package cn.aomcarfiled.data;

/**
 * 音乐播放特效的纯策略：漂飞光点的漂移、横向摆动、卡片内边界映射与启停门槛。
 *
 * m110 起只保留漂飞粒子（撤掉 m109 的 20 柱仿真频谱带与峰值帽）：粒子在整张
 * 音乐卡内部飞，不再局限于卡底 26dp 窄带。不依赖 Android，可离线断言。
 * 运行期零分配、零 sin、零 Random：初始分布与速度由构造时的整数取模给出，
 * 横摆是纯整数三角波。
 */
public final class MusicFxPolicy {

    /** 铺满整卡后 24 个太稀，略增到 28；每帧固定 56 次 drawCircle。 */
    public static final int PARTICLES = 28;
    /** 20fps：车机上比 60fps 省三倍重绘，肉眼已足够顺滑。 */
    public static final int FRAME_MS = 50;
    /** 粒子活动区相对卡片四边的内缩（dp），保证光点不贴边、不越出卡片。 */
    public static final int INSET_DP = 10;
    /** 横摆周期（帧）与单帧最大横移（归一化坐标）。 */
    public static final int SWAY_PERIOD = 40;
    /** m142：横摆略放大（0.0024 → 0.0034），配合纵向脉冲更像萤火虫游走。 */
    public static final float SWAY_AMPLITUDE = 0.0034f;
    /** m142：萤火脉冲周期（帧）与包络下限——亮/暗、快/慢共用同一条包络。 */
    public static final int PULSE_PERIOD = 56;
    public static final float PULSE_MIN = 0.25f;

    // m217：卡内粒子亮度档位。柔弱/标准/明亮/很亮——默认「明亮」（用户选"明显更亮"）。
    // 每档四个参数：基础 alpha 起点、按粒子错开的 alpha 步进、脉冲包络下限、光晕系数。
    // 标准档(1)保持 m142 原值，老用户若手动选回标准观感不变。
    public static final int LEVEL_SOFT = 0;
    public static final int LEVEL_NORMAL = 1;
    public static final int LEVEL_BRIGHT = 2;
    public static final int LEVEL_VIVID = 3;
    public static final int LEVEL_DEFAULT = LEVEL_BRIGHT;

    // m560：律动样式。0=漂飞粒子（原样），1=六芒星（对标乐酷 HexagramView）。
    public static final int FX_PARTICLES = 0;
    public static final int FX_HEXAGRAM = 1;
    /** 六芒星几何：6 顶点、整体每帧旋转角度、内圈能量伸缩幅度（0..1 比例）。 */
    public static final int HEX_VERTICES = 6;
    public static final float HEX_ROTATE_DEG = 0.8f;
    public static final float HEX_PULSE_SCALE = 0.28f;

    private static final float[] BASE_ALPHA = {0.12f, 0.18f, 0.35f, 0.50f};
    private static final float[] ALPHA_STEP = {0.04f, 0.06f, 0.075f, 0.0875f};
    private static final float[] PULSE_FLOOR = {0.15f, 0.25f, 0.45f, 0.55f};
    private static final float[] GLOW_FACTOR = {0.22f, 0.30f, 0.42f, 0.55f};

    private MusicFxPolicy() {}

    /** 亮度档位钳制到 0..3，越界值不影响绘制。 */
    public static int clampLevel(int level) {
        return level < LEVEL_SOFT ? LEVEL_SOFT : (level > LEVEL_VIVID ? LEVEL_VIVID : level);
    }

    /** m560：律动样式钳制到 0..1，越界回落粒子（老观感）。 */
    public static int clampStyle(int style) {
        return (style == FX_HEXAGRAM) ? FX_HEXAGRAM : FX_PARTICLES;
    }

    /**
     * m560：正 n 边形第 i 个顶点相对圆心的坐标（0..1 半径比例）。
     * 只在 onSizeChanged 预建顶点时调用，不在 onDraw 里跑；离线可断言首顶点在正右方、
     * 顶点模长恒为 ratio。六芒星 = 两组各 6 顶点错开 60°。
     */
    public static float polyX(int i, int n, float ratio) {
        double ang = 2.0 * Math.PI * i / n;
        return (float) (Math.cos(ang) * ratio);
    }
    public static float polyY(int i, int n, float ratio) {
        double ang = 2.0 * Math.PI * i / n;
        return (float) (Math.sin(ang) * ratio);
    }

    /** 档位显示名，供设置页值行与弹窗回显。 */
    public static String levelLabel(int level) {
        switch (clampLevel(level)) {
            case LEVEL_SOFT: return "柔弱";
            case LEVEL_NORMAL: return "标准";
            case LEVEL_BRIGHT: return "明亮";
            default: return "很亮";
        }
    }

    public static float baseAlpha(int level) { return BASE_ALPHA[clampLevel(level)]; }
    public static float alphaStep(int level) { return ALPHA_STEP[clampLevel(level)]; }
    public static float pulseMin(int level) { return PULSE_FLOOR[clampLevel(level)]; }
    public static float glowFactor(int level) { return GLOW_FACTOR[clampLevel(level)]; }

    /** 粒子双向漂飞，越界回绕到另一端；不分配、不调用 sin。 */
    public static float driftY(float y, float vy) {
        float n = y - vy;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    public static float driftX(float x, float vx) {
        float n = x + vx;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    /** 确定性三角波横摆：每个粒子相位不同，但零 sin、零 Random、零分配。 */
    public static float sway(long frame, int phase) {
        long n = (frame + (long) phase * 5L) % SWAY_PERIOD;
        if (n < 0L) n += SWAY_PERIOD;
        float half = (SWAY_PERIOD - 1) * 0.5f;
        return ((float) n - half) / half * SWAY_AMPLITUDE;
    }

    /**
     * 把 0..1 的归一化粒子坐标映射到卡片内缩 insetPx 后的可用区域。
     * 返回值恒在 [insetPx, size-insetPx]：这是「粒子只在卡片内部飞」的硬边界。
     * 尺寸不足以容纳两侧内缩时退化到卡片中心，不会出现负坐标或越界。
     */
    public static float inside(float n, float insetPx, float size) {
        if (size <= insetPx * 2f) return size * 0.5f;
        float v = n < 0f ? 0f : (n > 1f ? 1f : n);
        return insetPx + v * (size - insetPx * 2f);
    }

    /**
     * m142：确定性萤火脉冲（PULSE_MIN..1 三角包络），亮暗与快慢同源同相——
     * 光点最亮时窜得最快、最暗时近乎悬停，即「卡片内如萤火虫飞」的观感。
     * 相位按粒子错开（×3 与周期 56 互质，28 档全不同相）；零 sin、零 Random、零分配。
     */
    public static float pulse(long frame, int phase) {
        return pulse(frame, phase, LEVEL_NORMAL);
    }

    /**
     * m217：按亮度档位的萤火脉冲。包络下限随档位抬升——档位越高，最暗时也越亮。
     * 无参版保留 m142 口径（标准档），供自检与旧调用使用。
     */
    public static float pulse(long frame, int phase, int level) {
        long n = (frame + (long) phase * 3L) % PULSE_PERIOD;
        if (n < 0L) n += PULSE_PERIOD;
        float half = (PULSE_PERIOD - 1) * 0.5f;
        float tri = 1f - Math.abs(((float) n - half) / half);
        float lo = pulseMin(level);
        return lo + (1f - lo) * tri;
    }

    /** 只有播放中、可见、有窗口焦点才排帧。 */
    public static boolean running(boolean playing, boolean shown, boolean focused) {
        return playing && shown && focused;
    }
}
