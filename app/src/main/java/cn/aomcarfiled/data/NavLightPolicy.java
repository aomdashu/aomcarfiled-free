package cn.aomcarfiled.data;

/**
 * m106（用户：「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」）：
 * 导航卡红绿灯读秒的**相位与重取口径**。纯 Java、不依赖 Android，离线检查与
 * 装机自检共用同一份断言，避免「绘制一套、自检一套」。
 *
 * 实证（2026-11-15）：
 *  · 用户截图：高德红绿灯浮窗 15 / 下轮 29，桌面导航卡 16 —— 肉眼差一拍。
 *  · 装机 8 帧连拍（先按 1s 补偿）：桌面 19/19/18/18/17/17/16/16，
 *    高德浮窗 18/18/17/17/16/16/15/15，仍恒差 1；同帧日志 light=1/20
 *    cd=19 证明广播值 20、浮窗 18 —— 链路实为**滞后 2 秒**，补 1 秒只走完一半。
 *  · MuMu logcat：高德 60073 严格 1 条/秒、逐秒递减
 *    （17:52:17.006→51、18.007→50、19.009→49），广播本身并不慢，
 *    慢的是「广播里的值」比「高德浮窗」早一秒生成。
 *  · RECV 探测：12404 → 高德立刻回 10001；10061 → 回 10019；
 *    10062 / 13030 / 60073 / 60021 / 10001 / 13012 都不额外触发 60073。
 *
 * 因此 m106 不是改广播频率，而是把「收到广播」当成「拿到一秒前的权威值」：
 * 所有读秒统一先加 LAG_MS 再按秒取整；并每 REFRESH_MS 主动向高德发一次
 * 12404 查询重新获取导航状态（唤醒/保活推送链路），同时强制本地校准一次。
 * 高德不回 60073 时，仍以最近一条权威值逐秒递减并在 GRACE_MS 后回落中性环，
 * 绝不外推或编造新数字。
 *
 * m108（「导航卡片增加黄灯，避免丢失」）：黄灯是三态里最容易被吞掉的一态。
 * 实机 6 场景注入复现（0.4.0-m107）：黄灯 3s 经 2s 补偿只剩 1s；黄灯不带读秒
 * 时 lightSec=-1 让绘制侧回落中性环；明确无读秒的广播直接把灯态清 0。
 * 因此黄灯改为「灯态黏住 + 最短保底窗口」：高德报过黄灯后，从最近一条黄灯
 * 广播起 YELLOW_HOLD_MS 内始终画黄盘，无读秒 / 读秒读完都不清灯态；圈内没有
 * 权威读秒就留空，绝不拿限速数字冒充黄灯倒计时。红/绿与 m106 相位补偿不动。
 *
 * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：m108 只保住了
 * 「黄盘」，没解决「圈内空」和「黄盘 3s 就被收走」——
 *  · 圈内：黄灯没有权威读秒时整块留白，用户看不出这块是「黄灯等新灯态」还是
 *    「坏了」，改画两道短横（项目惯例「无数据用 --」）；
 *  · 时长：高德多数版本黄灯不带读秒，lightSec=-1 进不了续约分支，本地 lightAt
 *    停在第一条上，3s 到点必回落 —— 现在黄灯同值心跳按 YELLOW_MAX_SAME 续约；
 *  · 相位：2s 补偿让「黄 3s」只剩 1s，黄灯改为不补偿（红/绿口径不动）。
 *
 * m499（用户「桌面数字和高德浮窗对不上、桌面更小」）：
 * 实证（2026-12-14 同屏截图）桌面红圈 13 / 高德浮窗 17 —— 桌面恒小 4s。
 * 推导：桌面显示 = 广播值 − 2（m106 旧补偿），13 ⇒ 广播值 15；浮窗 17 ⇒
 * 广播值比浮窗**小 2s**（晚 2s 生成），与 m106 旧机「广播早 2s」正好相反。
 * 本机（IHU01 + 现高德）链路相位反转，故读秒改为「广播值 + 2s」：
 * shown = sec + 2 − elapsed/1000，红绿黄统一（同样晚 2s 生成，同样要补）。
 * 补偿加在**初值**而非 elapsed 上，避免负 elapsed 取模破坏整秒边界重绘。
 */
public final class NavLightPolicy {

    /**
     * 链路相位补偿（读秒提前量）：广播值比高德浮窗小 LAG_MS，桌面须往前补这么多。
     * m106 旧机测定「广播早 2s、要减 2s」；m499 本机实测相反「广播晚 2s、要加 2s」，
     * 值的绝对值仍是 2000ms，只是方向由减改加（见 countdownAt）。
     */
    public static final long LAG_MS = 2000L;

    /** 读完 0 之后的过期宽限（沿用 m100 的 1.5s 口径）。 */
    public static final long GRACE_MS = 1500L;

    /** 每 2s 主动向高德重新获取一次导航状态。 */
    public static final long REFRESH_MS = 2000L;

    /** 高德标准广播 RECV：2.5.1「请求查询地图状态」。实测会立刻回 10001。 */
    public static final int QUERY_TYPE = 12404;

    /** EXTRA_REQUEST_AUTO_STATE：1 = 查询导航状态（0 前后台 / 2 路线信息）。 */
    public static final int QUERY_STATE = 1;

    /**
     * 已走过的毫秒（负值归零）。m499 起补偿加在读秒初值上，elapsed 本身不再加减，
     * 保持非负，供整秒取模与过期判断共用。
     */
    public static long effectiveElapsed(long elapsedMs) {
        return elapsedMs < 0L ? 0L : elapsedMs;
    }

    /**
     * m499：红绿黄统一补偿，不再有黄灯例外。旧机黄灯不吃补偿是因为「减 2s」会把
     * 3~5s 黄灯压成一闪；本机改为「加 2s」，补偿只会延长显示、不会压短，黄灯同样
     * 需要追平浮窗，故三种灯态一视同仁。保留方法签名供自检/外部引用，恒返回 LAG_MS。
     */
    public static long lagFor(int status) {
        return LAG_MS;
    }

    /** 兼容旧签名：返回已走过的毫秒（m499 起与灯态无关）。 */
    public static long effectiveElapsedFor(int status, long elapsedMs) {
        return effectiveElapsed(elapsedMs);
    }

    /**
     * 剩余读秒 = (sec + 补偿秒) − 已走过秒。status<=0 / sec<0 返回 -1；
     * 读到 0 后再过 GRACE_MS 回落 -1。广播刚到（elapsed=0）返回 sec+2 ——
     * 与高德浮窗同拍（本机广播值比浮窗小 2s）。
     */
    public static int countdownAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1;
        long e = effectiveElapsed(elapsedMs);
        /*
         * 整数除法只能作用在 e 上：ceilSec = sec + 2 是恒定初值，
         * left = ceilSec − e/1000，这样 e=0..999 都显示 sec+2，整秒边界才跳。
         * 若写成 (sec*1000+LAG−e)/1000，LAG 与 e 先减后除会把边界错开，
         * 广播刚到 1ms 就从 sec+2 掉到 sec+1（实测踩过）。
         */
        long ceilSec = sec + LAG_MS / 1000L;
        if (e > ceilSec * 1000L + GRACE_MS) return -1;
        long left = ceilSec - e / 1000L;
        return left > 0L ? (int) left : 0;
    }

    /**
     * 距下一次「数字真的会变」还有多少毫秒，供绘制侧对齐整秒边界。
     * 初值前移 LAG_MS 是整千毫秒，变化点仍在真实整秒边界（elapsed=0 → 1000ms）。
     */
    /**
     * m676（用户「巡航红绿灯计时比高德慢2s」）：三灯位专用读秒 —— 不加 LAG_MS。
     * 注入的 lightsData 广播与高德浮窗同源同相位（实测同一帧双方 countDown 都是 12），
     * 标准链路的 +2s 补偿在这里会把 12 显示成 14（慢 2s），故三灯位走无补偿口径。
     * 读秒仍按本地时钟逐秒递减，GRACE_MS 后回落，绝不外推。
     */
    public static int countdownAtNoLag(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1;
        long e = effectiveElapsed(elapsedMs);
        if (e > sec * 1000L + GRACE_MS) return -1;
        long left = sec - e / 1000L;
        return left > 0L ? (int) left : 0;
    }

    /** 三灯位可见性：用无补偿读秒判断，红/绿读完即回落，黄灯仍吃保底窗口。 */
    public static boolean lightVisibleNoLag(int status, int sec, long elapsedMs) {
        if (status <= 0) return false;
        if (countdownAtNoLag(status, sec, elapsedMs) >= 0) return true;
        return isYellow(status) && yellowHoldRemaining(elapsedMs) > 0L;
    }

    /** 三灯位绘制侧可见灯态。 */
    public static int visibleStatusNoLag(int status, int sec, long elapsedMs) {
        return lightVisibleNoLag(status, sec, elapsedMs) ? status : 0;
    }

    public static long nextTickAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1L;
        long e = effectiveElapsed(elapsedMs);
        long ceilSec = sec + LAG_MS / 1000L;
        if (e > ceilSec * 1000L + GRACE_MS) return -1L;
        return 1000L - (e % 1000L);
    }

    /** 2s 重取是否到期：系统定时器提前唤醒时不许超频发请求。 */
    public static boolean refreshDue(long sinceLastMs) {
        return sinceLastMs >= REFRESH_MS;
    }

    // ---- m108：黄灯保底（纯函数，离线检查与装机自检共用同一份口径）----

    /** 灯态编号，与 NavCardStore.normalizeLightStatus / ClockWidget 三色盘共用。 */
    public static final int LIGHT_RED = 1;
    public static final int LIGHT_YELLOW = 2;
    public static final int LIGHT_GREEN = 3;

    /** 黄灯最短保底窗口：覆盖常见 3s 黄灯，抵消 2s 相位补偿造成的「一闪而过」。 */
    public static final long YELLOW_HOLD_MS = 3000L;

    /**
     * m116：黄灯无读秒时，同值心跳最多续 8 条（≈8s）。高德对黄灯基本不发读秒，
     * 而 1Hz 的 60073 仍在持续报到；原来 lightSec=-1 让这些心跳全被挡在续约
     * 分支外，3s 保底一到就把黄盘收走。黄灯没有数字可钉，不存在「定格」风险，
     * 所以给足配额，让灯态跟着高德走到改灯那一帧。
     */
    public static final int YELLOW_MAX_SAME = 8;

    public static boolean isYellow(int status) {
        return status == LIGHT_YELLOW;
    }

    /** 黄灯保底剩余毫秒；已超窗口返回 0，负 elapsed 归零。 */
    public static long yellowHoldRemaining(long elapsedMs) {
        if (elapsedMs >= YELLOW_HOLD_MS) return 0L;
        long e = elapsedMs < 0L ? 0L : elapsedMs;
        return YELLOW_HOLD_MS - e;
    }

    /**
     * 灯态此刻是否仍应画彩色盘。红/绿沿用原口径（读秒有效才画）；
     * 黄灯额外吃保底窗口 —— 读秒缺失或读完 0 之后仍保留黄盘，直到下一条
     * 权威广播改灯态，或窗口到期回落中性环。
     */
    public static boolean lightVisible(int status, int sec, long elapsedMs) {
        if (status <= 0) return false;
        if (countdownAt(status, sec, elapsedMs) >= 0) return true;
        return isYellow(status) && yellowHoldRemaining(elapsedMs) > 0L;
    }

    /** 绘制侧可见灯态：不可见时归 0（中性限速环），与渐变状态机共用口径。 */
    public static int visibleStatus(int status, int sec, long elapsedMs) {
        return lightVisible(status, sec, elapsedMs) ? status : 0;
    }

    /**
     * 广播明确下发「无读秒」时灯态怎么处置：黄灯保留（避免丢失），
     * 红/绿/无灯按 m84 原口径清 0。
     */
    public static int statusOnNoCountdown(int status) {
        return isYellow(status) ? LIGHT_YELLOW : 0;
    }

    /** 灯态切换且本条不带新读秒时，不许沿用上一盏灯的初值（否则黄灯会显示绿 28）。 */
    public static boolean dropStaleCountdown(int status, int oldStatus,
                                             boolean hasNewCountdown) {
        return !hasNewCountdown && status > 0 && status != oldStatus;
    }

    // ---- m116：圈内内容口径（绘制与自检共用，避免「画一套、断一套」）----

    /** 圈内没有任何可画的内容（既无灯态又无限速）。 */
    public static final int RING_BLANK = -2;

    /** 有灯态但没有权威读秒：画两道短横，绝不拿限速冒充倒计时。 */
    public static final int RING_DASH = -1;

    /**
     * 圈内数字统一口径：
     *   有灯 + 有读秒（含 0）→ 秒数（0 也要画，读完那一秒不能留白）
     *   有灯 + 无读秒        → RING_DASH（黄灯保底期）
     *   无灯 + 有限速        → 限速
     *   无灯 + 无限速        → RING_BLANK（仍画中性细环，圈位不留洞）
     */
    public static int ringNumber(int status, int cd, int limit) {
        if (status > 0) return cd >= 0 ? cd : RING_DASH;
        return limit > 0 ? limit : RING_BLANK;
    }

    private NavLightPolicy() {}
}
