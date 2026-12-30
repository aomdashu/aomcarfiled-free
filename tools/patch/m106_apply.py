# -*- coding: utf-8 -*-
"""m106：红绿灯 1s 相位补偿 + 2s 主动重取。幂等补丁，可复跑。

用法：python tools/patch/m106_apply.py
二进制读写：归一 CRLF→LF 后替换，再按原文件多数行尾写回；绝不覆盖式写文档。
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def path(rel):
    return os.path.join(ROOT, rel)


def load(rel):
    raw = open(path(rel), 'rb').read()
    crlf = raw.count(b'\r\n') * 2 >= raw.count(b'\n')
    return raw.replace(b'\r\n', b'\n').decode('utf-8'), crlf


def save(rel, s, crlf):
    data = s.encode('utf-8')
    if crlf:
        data = data.replace(b'\n', b'\r\n')
    open(path(rel), 'wb').write(data)


def patch(rel, old, new, tag):
    s, crlf = load(rel)
    if new in s:
        print('SKIP  %-22s %s' % (tag, rel))
        return 0
    n = s.count(old)
    if n != 1:
        raise RuntimeError('%s: anchor count=%d in %s' % (tag, n, rel))
    save(rel, s.replace(old, new, 1), crlf)
    print('APPLY %-22s %s' % (tag, rel))
    return 1


def slice_patch(rel, start, end, new, tag):
    s, crlf = load(rel)
    if new in s:
        print('SKIP  %-22s %s' % (tag, rel))
        return 0
    i = s.find(start)
    j = s.find(end, i + 1) if i >= 0 else -1
    if i < 0 or j < 0:
        raise RuntimeError('%s: anchors missing in %s (i=%d j=%d)' % (tag, rel, i, j))
    save(rel, s[:i] + new + s[j:], crlf)
    print('APPLY %-22s %s' % (tag, rel))
    return 1


NS = 'app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java'
CW = 'app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java'
SC = 'app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java'
RUN = 'tools/checks/run.sh'
GRADLE = 'app/build.gradle'

applied = 0

applied += patch(NS,
'''import org.json.JSONObject;

import java.lang.ref.WeakReference;''',
'''import org.json.JSONObject;

import cn.wayecai.leghome.compat.AmapNavRefresh;

import java.lang.ref.WeakReference;''', 'import')

applied += patch(NS,
''' * 5s 无更新即视为导航结束（m87 起；active() 转 false，时钟自动恢复）；解析全部容错，''',
''' * m106（用户：「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」）：
 * 高德 60073 广播比它自己的红绿灯浮窗恒定滞后一拍（真车截图 桌面 16 /
 * 浮窗 15），读秒统一走 NavLightPolicy 的 1s 相位补偿；每 2s 由 AmapNavRefresh
 * 发一次 RECV=12404 查询主动重取导航状态，并强制本地校准一次。高德不回 60073
 * 时仍以最近权威值逐秒递减，读完 0 后 1.5s 回落中性环，不造假值。
 *
 * 5s 无更新即视为导航结束（m87 起；active() 转 false，时钟自动恢复）；解析全部容错，''', 'class-doc')

applied += patch(NS,
'''    /**
     * m100（用户：「更加激进的同步高德红绿灯信息」）：灯态**同步保持窗口**。
     * 高德 60073 是 1 条/秒、读秒逐秒递减，所以「刚收到广播」的这段时间里
     * 直接显示广播给的秒数（权威值），不参与本地递减取整 —— 旧实现是
     * 「初值 + elapsed/1000」取整，广播到达那一刻 elapsed 可能已过 900ms，
     * 数字就会慢半拍到一秒。窗口设在 900ms：一条广播的有效期刚好覆盖到
     * 下一条到达，本地递减只在广播停顿时（隧道 / 卡顿 / 高德限流）兜底。
     */
    private static final long LIGHT_SYNC_MS = 900L;''',
'''    /**
     * m106：链路相位补偿量。高德广播值比它自己的浮窗领先一秒生成（真车
     * 截图 桌面 16 / 浮窗 15），所以「收到广播」要当成「拿到 1s 前的权威值」。
     * 口径在 NavLightPolicy.LAG_MS，绘制与自检共用，不再有 m100 的 900ms
     * 权威窗口（那个窗口只能让读数紧跟广播，消不掉广播自身的滞后）。
     */
    public static final long LIGHT_LAG_MS = NavLightPolicy.LAG_MS;

    /** m106：每 2s 主动向高德重新获取一次导航状态（RECV=12404）。 */
    public static final long LIGHT_REFRESH_MS = NavLightPolicy.REFRESH_MS;''', 'constants')

applied += patch(NS,
'''    private static final long LIGHT_GRACE_MS = 1500L;''',
'''    private static final long LIGHT_GRACE_MS = NavLightPolicy.GRACE_MS;''', 'grace')

applied += slice_patch(NS,
'''    /**
     * m84/m100：本地读秒——广播给一次初值，按到达时刻递减。''',
'''    /** 绘制方订阅：广播到达时主线程回调（弱引用，remove 时顺带清已回收项）。 */''',
'''    /**
     * m84/m100/m106：本地读秒。m100 的 900ms 权威窗口在 m106 被 1s 相位
     * 补偿取代：广播值对应的时刻比到达时刻早一秒，所以读数统一走
     * NavLightPolicy.countdownAt，广播刚到就显示 sec-1（与高德浮窗同拍）。
     * 广播停顿（隧道 / 卡顿 / 高德限流）时仍按本地时钟逐秒递减；超过
     * 「初值 + 1.5s」没有新广播返回 -1，圈退回中性限速环，不显示假读秒。
     */
    public static int countdownSeconds() {
        NavState s = sState;
        long elapsed = SystemClock.elapsedRealtime() - s.lightAt;
        return NavLightPolicy.countdownAt(s.lightStatus, s.lightSec, elapsed);
    }

    /** m100/m106：纯函数口径，委托 NavLightPolicy 供离线/装机自检共用。 */
    public static int countdownAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.countdownAt(status, sec, elapsedMs);
    }

    /** m100/m106：距下一次「数字真的要变」还有多少毫秒，无有效读秒 -1。 */
    public static long nextTickMs() {
        NavState s = sState;
        if (s.lightStatus <= 0 || s.lightSec < 0) return -1L;
        return NavLightPolicy.nextTickAt(s.lightStatus, s.lightSec,
                SystemClock.elapsedRealtime() - s.lightAt);
    }

    /** m100/m106：{@link #nextTickMs()} 的纯函数口径。 */
    public static long nextTickAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.nextTickAt(status, sec, elapsedMs);
    }

''', 'clock-functions')

applied += patch(NS,
'''    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static BroadcastReceiver sReceiver;''',
'''    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static BroadcastReceiver sReceiver;
    /** m106：应用上下文，供 2s 重取发 RECV；unregister 时清空。 */
    private static volatile Context sApp;
    /** m106：2s 周期只排一次，避免每秒 60073 把定时器无限后推。 */
    private static boolean sRefreshScheduled;
    private static long sLastRefreshAt;''', 'fields')

applied += patch(NS,
'''    private static final Runnable EXPIRE_PING = new Runnable() {
        @Override public void run() { notifyUi(); }
    };''',
'''    private static final Runnable EXPIRE_PING = new Runnable() {
        @Override public void run() { notifyUi(); }
    };

    /**
     * m106：读秒期间每 2s 主动向高德重新获取一次导航状态，并强制本地校准。
     * 高德持续 1Hz 推 60073 时这条只是保活；广播中断时它负责把链路唤醒，
     * 同时 notifyUi() 让绘制侧重读「最近一条权威值 + 相位补偿」，避免数字
     * 卡在旧值上。读秒过期即自行停表，不在非导航期间空转。
     */
    private static final Runnable LIGHT_REFRESH = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            NavState s = sState;
            boolean counting = NavLightPolicy.countdownAt(s.lightStatus, s.lightSec,
                    now - s.lightAt) >= 0;
            if (!counting) {
                sRefreshScheduled = false;
                sLastRefreshAt = 0L;
                return;
            }
            long since = sLastRefreshAt > 0L ? now - sLastRefreshAt
                    : NavLightPolicy.REFRESH_MS;
            if (NavLightPolicy.refreshDue(since)) {
                sLastRefreshAt = now;
                Context c = sApp;
                if (c != null) AmapNavRefresh.request(c);
                notifyUi();
            }
            long wait = Math.max(16L,
                    NavLightPolicy.REFRESH_MS - (now - sLastRefreshAt));
            MAIN.postDelayed(this, wait);
        }
    };

    /** 收到带灯态/读秒的广播时启动 2s 周期；已在跑就不重复排程。 */
    private static void ensureRefresh() {
        if (sRefreshScheduled) return;
        sRefreshScheduled = true;
        sLastRefreshAt = SystemClock.elapsedRealtime();
        MAIN.postDelayed(LIGHT_REFRESH, NavLightPolicy.REFRESH_MS);
    }''', 'refresh-task')

applied += patch(NS,
'''    public static void register(Context c) {
        if (sReceiver != null) return;
        BroadcastReceiver r = new BroadcastReceiver() {''',
'''    public static void register(Context c) {
        if (sReceiver != null) return;
        sApp = c.getApplicationContext();
        BroadcastReceiver r = new BroadcastReceiver() {''', 'register')

applied += patch(NS,
'''        sReceiver = null;
    }

    private static void apply(Intent intent) {''',
'''        sReceiver = null;
        MAIN.removeCallbacks(LIGHT_REFRESH);
        sRefreshScheduled = false;
        sLastRefreshAt = 0L;
        sApp = null;
    }

    private static void apply(Intent intent) {''', 'unregister')

applied += patch(NS,
'''                        + " light=" + lightStatus + "/" + lightSec
                        + " icon=" + (icon != null));''',
'''                        + " light=" + lightStatus + "/" + lightSec
                        + " cd=" + NavLightPolicy.countdownAt(lightStatus, lightSec, 0L)
                        + " icon=" + (icon != null));''', 'log-cd')

applied += patch(NS,
'''        if (!sState.sameContent(old) || (navPayload && wasExpired)
                || (lightPayload && lightSec >= 0)) {
            // m63：心跳同值广播不重绘；m87：过期后重新导航必重绘；
            // m100：带灯态的广播每条都重绘，读数永远跟着最新一条广播走。
            notifyUi();
        }
    }''',
'''        if (!sState.sameContent(old) || (navPayload && wasExpired)
                || (lightPayload && lightSec >= 0)) {
            // m63：心跳同值广播不重绘；m87：过期后重新导航必重绘；
            // m100：带灯态的广播每条都重绘，读数永远跟着最新一条广播走。
            notifyUi();
        }
        // m106：读秒期间维持 2s 主动重取；1Hz 60073 不会把周期无限后推。
        if (lightPayload && lightSec >= 0) ensureRefresh();
    }''', 'ensure-refresh')

applied += patch(CW,
'''     * 中性环；④ 灯态换色 400ms → 240ms。数字与语义全程即时，渐变只染颜色。''',
'''     * 中性环；④ 灯态换色 400ms → 240ms。数字与语义全程即时，渐变只染颜色。
     *
     * m106（用户「红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」）：
     * 广播值比高德浮窗滞后一拍，countdownSeconds() 改走 NavLightPolicy 的
     * 1s 相位补偿（广播 16 → 显示 15）；NavCardStore 每 2s 发 RECV=12404
     * 主动重取并强制校准。本类的重绘节拍与灯态渐变口径一字未动。''', 'clock-doc')

applied += slice_patch(SC,
'''    /**
     * m100：用户「更加激进的同步高德红绿灯信息」的口径断言。''',
'''    /** m101/m102：主副导航接续映射与翻页交叉淡化曲线的纯函数断言。 */''',
'''    /**
     * m106：用户「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。
     * 全部走 NavCardStore / NavLightPolicy 的纯函数：不读全局快照、不发广播、
     * 不写偏好 —— 自检页「全程只读」的约束不破。口径五组：1s 相位补偿
     * （真车 16/15）、补偿后逐秒递减、读完 +1.5s 回落、重绘对齐整秒边界、
     * 2s 主动重取的周期与命令号。
     */
    private void checkNavLightSync() {
        group("红绿灯同步 · 相位补偿与 2s 重取");

        // ① 用户截图口径：高德浮窗 15 / 桌面 16 —— 广播 16 到达即显示 15。
        int h0 = NavCardStore.countdownAt(1, 16, 0L);
        int h9 = NavCardStore.countdownAt(1, 16, 900L);
        int h10 = NavCardStore.countdownAt(1, 16, 1000L);
        ok("广播 16 到桌面对齐高德浮窗 15", "0/900/1000ms → " + h0 + "/" + h9 + "/" + h10,
                h0 == 15 && h9 == 15 && h10 == 14, null);

        // ② 补偿后仍逐秒递减；整条时间线每 250ms 采样，只能持平或 -1。
        boolean step = NavCardStore.countdownAt(1, 30, 0L) == 29
                && NavCardStore.countdownAt(1, 30, 1000L) == 28
                && NavCardStore.countdownAt(1, 30, 30000L) == 0;
        int prev = NavCardStore.countdownAt(1, 30, 0L);
        int bad = 0;
        for (long ms = 250L; ms <= 32000L; ms += 250L) {
            int cur = NavCardStore.countdownAt(1, 30, ms);
            if (cur > prev || prev - cur > 1) bad++;
            prev = cur;
        }
        ok("补偿后逐秒递减且全时间线不跳变", "0/1s/30s → 29/28/0；异常采样 " + bad + " 处",
                step && bad == 0, null);

        // ③ 补偿后过期提前 1s：30.5s 仍显示 0，30.501s 立刻回落。
        boolean expire = NavCardStore.countdownAt(1, 30, 30500L) == 0
                && NavCardStore.countdownAt(1, 30, 30501L) == -1
                && NavCardStore.countdownAt(0, 30, 0L) == -1
                && NavCardStore.countdownAt(1, -1, 0L) == -1
                && NavCardStore.countdownAt(1, 30, -500L) == 29;
        ok("读完 + 1.5s 即过期回落中性环", "30.5s→0 · 30.501s→-1（补偿后提前 1s）",
                expire, null);

        // ④ 重绘等待对齐整秒边界，无读秒 -1。
        boolean edge = NavCardStore.nextTickAt(1, 30, 0L) == 1000L
                && NavCardStore.nextTickAt(1, 30, 950L) == 50L
                && NavCardStore.nextTickAt(1, 30, 1500L) == 500L
                && NavCardStore.nextTickAt(1, 30, 30501L) == -1L
                && NavCardStore.nextTickAt(0, 30, 0L) == -1L;
        ok("读秒重绘等待对齐整秒边界", "0/950/1500ms → 1000/50/500ms", edge, null);

        // ⑤ 2s 主动重取：周期、命令号、相位补偿量与到期判定。
        boolean refresh = cn.wayecai.leghome.data.NavLightPolicy.REFRESH_MS == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.LAG_MS == 1000L
                && cn.wayecai.leghome.data.NavLightPolicy.QUERY_TYPE == 12404
                && cn.wayecai.leghome.data.NavLightPolicy.QUERY_STATE == 1
                && !cn.wayecai.leghome.data.NavLightPolicy.refreshDue(1999L)
                && cn.wayecai.leghome.data.NavLightPolicy.refreshDue(2000L);
        ok("2s 主动重取周期与命令号固定", "2000ms / 1000ms / RECV=12404 state=1", refresh, null);
    }

''', 'selfcheck')

applied += patch(RUN,
'''for SUITE in LunarCheck GuardPolicyCheck RegistryMigrateCheck LrcCheck CardPairSizingCheck SegmentSizingCheck WeatherCacheCheck SpeedFixPolicyCheck MediaLyricsCheck LyricLineLayoutCheck TimeCardSizingCheck PageMotionPolicyCheck DayNightPolicyCheck RuntimeLogCoreCheck; do''',
'''for SUITE in LunarCheck GuardPolicyCheck RegistryMigrateCheck LrcCheck CardPairSizingCheck SegmentSizingCheck WeatherCacheCheck SpeedFixPolicyCheck MediaLyricsCheck LyricLineLayoutCheck TimeCardSizingCheck PageMotionPolicyCheck DayNightPolicyCheck RuntimeLogCoreCheck NavLightPolicyCheck; do''', 'run-suite')

applied += patch(GRADLE,
'''        versionCode 97
        versionName "0.4.0-m105"''',
'''        versionCode 98
        versionName "0.4.0-m106"''', 'version')

print('TOTAL applied=%d (rerun should print 0/0)' % applied)
