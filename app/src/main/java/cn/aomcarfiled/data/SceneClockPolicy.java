package cn.aomcarfiled.data;

/**
 * m668：动画壁纸的「可暂停逻辑时钟」纯规则（不依赖 Android，可离线断言）。
 *
 * <p>为什么需要它：列车与雨的位置由绝对时间（uptimeMillis）取模算。换页时帧循环
 * 被主动暂停（m654/m660 省 GPU），但绝对时间照走 —— 回来首帧按新时间取位置，
 * 就会出现火车前进一跳 / 跨 30s 周期回绕成倒退 / 落进空档期像暂停一瞬。
 * 根治办法是把时间源换成「扣掉暂停区间」的逻辑时钟：暂停期间时钟冻结，
 * 恢复后从冻结那一刻继续走，视觉完全连续。
 *
 * <p>用法（宿主传绝对毫秒 now）：
 * <pre>
 *   clock.pause(now);    // 停帧时记冻结起点
 *   long t = clock.now(now);   // 绘制用这个，而非 now
 *   clock.resume(now);   // 恢复帧循环时把冻结区间累加进 closed
 * </pre>
 * 全部为 long 毫秒运算，取模前的差值不会溢出（uptime 量级远小于 Long.MAX）。
 */
public final class SceneClockPolicy {

    private long closedMs;      // 累计暂停时长
    private long pauseStartMs;  // 本次暂停起点；= 0 表示当前未暂停
    private boolean paused;
    /*
     * m671：主页与负一屏共享同一个 scene 实例，却各有一个 SceneBackdropView 各自
     * 调 pause/resume。切页时两个 view 的 stop/start 会交错：若新页 start() 先于旧页
     * stop()，新页已在跑、时钟却被随后的 stop() 冻结 —— 火车停住/回跳。
     * 用持有者计数：只有最后一个持有者停时才真正冻结；还有一个在跑就不冻结。
     */
    private int holders;

    /** 当前逻辑时间 = 绝对时间 − 累计暂停时长（暂停中则扣到冻结起点）。 */
    public long now(long absoluteMs) {
        if (paused) return pauseStartMs - closedMs;
        return absoluteMs - closedMs;
    }

    /** 一个持有者开始跑：计数 +1；从冻结态恢复时把 [pauseStart, now] 累加进 closed。 */
    public void resume(long absoluteMs) {
        if (holders == 0 && paused) {
            closedMs += Math.max(0L, absoluteMs - pauseStartMs);
            paused = false;
            pauseStartMs = 0L;
        }
        holders++;
    }

    /** 一个持有者停：计数 −1；降到 0 才冻结时钟。 */
    public void pause(long absoluteMs) {
        if (holders > 0) holders--;
        if (holders == 0 && !paused) {
            paused = true;
            pauseStartMs = absoluteMs;
        }
    }

    public boolean isPaused() { return paused; }
    public long closedMs() { return closedMs; }
    public int holders() { return holders; }

    /** 复位（壁纸重建/测试用）。 */
    public void reset() {
        closedMs = 0L;
        pauseStartMs = 0L;
        paused = false;
        holders = 0;
    }
}
