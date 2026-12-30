package cn.aomcarfiled.data;

/**
 * 桌面启动封面的纯策略——揭幕时序的钳制口径，可离线断言。
 *
 * 冷启动给一层「图标启动」封面（深色底 + 居中 logo）接住壁纸 / 组件 /
 * 天气的首屏空档：首帧到达后至少补足 MIN_HOLD（避免一闪而过），但封面
 * 总停留不超过 MAX_HOLD（车机启动再慢也不能一直遮着桌面）。2026-11-18
 * 按用户「减少启动压力」把节拍整体收紧（原 320/600/1500 → 240/300/800），
 * 更快放进桌面、缩短等待感。
 */
public final class LaunchCoverPolicy {

    /** 封面淡出时长（ms），壁纸交叉渐变同族缩短一档。 */
    public static final int FADE_MS = 240;
    /** 封面最短停留（ms）：从挂载算起，首帧早到也再等这么久。 */
    public static final int MIN_HOLD_MS = 300;
    /** 封面兜底上限（ms）：无论首帧多慢，总停留不超过它。 */
    public static final int MAX_HOLD_MS = 800;

    private LaunchCoverPolicy() {}

    /**
     * 封面已展示 elapsedMs 时首帧到达：揭幕还需等待
     * max(0, MIN_HOLD − elapsed)，且总停留不超过 MAX_HOLD。
     * 负入参按 0 处理，不会出现负延时或超上限。
     */
    public static int revealDelayMs(long elapsedMs) {
        long e = Math.max(0L, elapsedMs);
        long floor = Math.max(0L, MIN_HOLD_MS - e);
        long cap = Math.max(0L, MAX_HOLD_MS - e);
        return (int) Math.min(floor, cap);
    }
}
