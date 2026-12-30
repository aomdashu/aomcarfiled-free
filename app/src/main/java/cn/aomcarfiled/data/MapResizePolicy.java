package cn.aomcarfiled.data;

/**
 * 拖动地图主分隔条时，悬浮高德的显隐策略（m127）。
 *
 * 旧行为是拖动中每 90ms 重发一次 showmap，让高德浮窗跟手。代价是每帧都让
 * 高德重排自己的系统级窗口，白条一拖就掉帧。用户要的是"拖的时候先藏起来，
 * 松手再贴回来"，所以这里把判定收成纯函数：
 *
 *   开始拖 → 隐藏（closemap）
 *   拖动中 → 只按 500ms 节流补发 closemap，绝不发 showmap
 *   松手   → 只恢复一次 showmap（最终矩形）
 *
 * 补发 closemap 是必要的：高德浮窗会自恢复（导航启动、地图服务重启），
 * 一发 closemap 管不住整段拖动；但发 showmap 会让它重新量窗、重新排版，
 * 正是要省掉的那部分开销。
 *
 * 本类不碰 Android API，离线 check 可直接断言状态机。
 */
public final class MapResizePolicy {

    /** 拖动中补收 closemap 的间隔。比原来的 90ms showmap 稀疏 5 倍多。 */
    public static final long CLOSE_INTERVAL_MS = 500L;
    /** 还没有发过 closemap 的时间戳。 */
    public static final long NO_CLOSE = -1L;

    private MapResizePolicy() {}

    /** 开始拖动：有地图位且桌面在前台才值得隐藏。 */
    public static boolean shouldHideOnStart(boolean hasMap, boolean homeVisible) {
        return hasMap && homeVisible;
    }

    /** 隐藏期间任何来源的贴位请求（拖动回调 / 布局变化）都要吞掉。 */
    public static boolean suppressShow(boolean hiding) {
        return hiding;
    }

    /**
     * 隐藏期间是否该补发一发 closemap。
     *
     * 时间戳回退（uptimeMillis 跨实现有差异）按"该发"处理，宁可多发一次
     * 被忽略的广播，也不能让浮窗在拖动中途冒出来。
     */
    public static boolean shouldCloseAgain(boolean hiding, long now,
                                            long lastClose, long intervalMs) {
        if (!hiding) return false;
        if (intervalMs <= 0 || lastClose == NO_CLOSE) return true;
        long dt = now - lastClose;
        return dt < 0 || dt >= intervalMs;
    }

    /** 松手：只有真的隐藏过、且桌面仍可见、没有面板盖着，才恢复贴位。 */
    public static boolean shouldRestore(boolean hiding, boolean homeVisible, boolean sheetOpen) {
        return hiding && homeVisible && !sheetOpen;
    }
}
