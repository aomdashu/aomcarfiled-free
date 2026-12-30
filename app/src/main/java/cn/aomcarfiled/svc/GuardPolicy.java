package cn.aomcarfiled.svc;

/**
 * 开机守护的决策核心 —— 纯 Java，零 Android 依赖。
 *
 * 「纯」不是洁癖：tools/checks 里有一套它的用例（GuardPolicyCheck），那些用例
 * 是 JDK 直编直跑的，本类一旦 import android.* 就编译不过。改判定规则之前
 * 先跑 bash tools/checks/run.sh。
 *
 * M5.5 的三条规则全部落在 decide() 里：
 *  · 有限启动窗口：总时长 WINDOW_MS，到点即收、服务自杀，绝不常驻巡检 ——
 *    跟 OEM 打消耗战只会把 2G 内存和电量一起烧掉；
 *  · 重试上限：一个窗口内最多拉起 MAX_ATTEMPTS 次（含开机那一次）；
 *  · 用户取消：用户主动离开桌面（onUserLeaveHint）→ 本轮立即作废。
 *    用户意向的优先级高于一切 —— 他明明想开导航，桌面反复抢回前台是恶意行为。
 */
public final class GuardPolicy {

    /** 一个窗口内最多拉起次数（含第一次）。 */
    public static final int MAX_ATTEMPTS = 3;
    /** 窗口总长。到点无论结果如何都收队、写状态、自杀。 */
    public static final long WINDOW_MS = 15000L;
    /** 服务检查决策的节拍。 */
    public static final long TICK_MS = 500L;
    /** 相邻两次拉起的间隔。3 次 = 0s / 4s / 8s，每次留 4s 观察是否成功。 */
    public static final long RETRY_DELAY_MS = 4000L;
    /**
     * 「被抢回后复检」只在开机后这段宽限期内生效（见 BootReceiver 落的 boot 时刻）。
     * OEM 的抢占发生在开机/唤醒后的头一两分钟；超过宽限期的 onPause 大概率是
     * 来电、语音这类不该跟它抢的场景。不做常驻监听，就是查一次时间戳。
     */
    public static final long DISPLACED_GRACE_MS = 120000L;
    /** 同一次开机内，连续失败到这个数的窗口数就不再发起「被抢回复检」。 */
    public static final int MAX_FAIL_WINDOWS = 3;

    public enum Outcome { LAUNCH, WAIT, WON, GAVE_UP, CANCELLED }

    private GuardPolicy() {}

    /**
     * 开机事件标识：内核 boot_id 优先，Settings.Global boot_count 兜底。
     *
     * 车机快启 / 快照恢复时 boot_count 可能不变，只认它会把新一轮开机误判成
     * 同一轮，BootMapLaunch 的 pending 就不会重新登记 —— 下一轮开机不再启动。
     * BootMapLaunch 与 BootTaskRunner 共用本方法，两条链路不再各判各的。
     */
    public static String bootId(String kernelId, String bootCount) {
        if (kernelId != null && !kernelId.trim().isEmpty()) return "kernel:" + kernelId.trim();
        if (bootCount != null && !bootCount.trim().isEmpty()) return "count:" + bootCount.trim();
        return "";
    }

    /**
     * 开机贴位事件要不要留到桌面下一次就绪：
     * 用户主动离开立即作废；程序性顶掉（OEM 抢前台、系统弹窗）在本轮开机
     * 窗口内保留，否则桌面一 onPause 就丢掉本轮唯一一次机会。
     */
    public static boolean keepBootMapPending(boolean userLeft, long ageMs, long windowMs) {
        return !userLeft && ageMs >= 0L && ageMs <= windowMs;
    }

    /** 高德车机版有可直连的主地图 Activity 时优先指过去，别赌 U 盘填充页自跳。 */
    public static boolean preferMainMap(String pkg) {
        return "com.autonavi.amapauto".equals(pkg);
    }

    /** 第 attemptIndex 次拉起应该在窗口开始后多少毫秒发生。 */
    public static long attemptAt(int attemptIndex) {
        return attemptIndex * RETRY_DELAY_MS;
    }

    /**
     * @param elapsed     窗口开始到现在（ms）
     * @param attempts    已执行的拉起次数
     * @param everResumed 本轮窗口内桌面是否成功到过前台
     * @param userLeft    用户是否主动离开了桌面
     */
    public static Outcome decide(long elapsed, int attempts, boolean everResumed, boolean userLeft) {
        if (userLeft) return Outcome.CANCELLED;
        if (everResumed) return Outcome.WON;
        if (elapsed >= WINDOW_MS) return Outcome.GAVE_UP;
        if (attempts < MAX_ATTEMPTS && elapsed >= attemptAt(attempts)) return Outcome.LAUNCH;
        return Outcome.WAIT;
    }
}
