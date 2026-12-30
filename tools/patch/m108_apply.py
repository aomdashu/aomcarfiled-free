# -*- coding: utf-8 -*-
"""
m108（用户：「导航卡片增加黄灯，避免丢失」）：黄灯态黏住 + 最短保底窗口。

实机取证（0.4.0-m107 / MuMu 1280x720 / HomeActivity 前台 / 先 force-stop amapauto）：
  黄 3s 带读秒   → light=2/3  cd=1  黄盘只剩 1 秒（m106 的 2s 相位补偿削掉大半）
  黄灯不带读秒   → light=2/-1 cd=-1  counting=false → 中性环 + 限速 60
  黄灯 + 明确 -1 → light=0/-1 cd=-1  灯态被清 0 → 中性环 + 限速 60
  黄 4s 后 3.6s  → 已回落中性环，整段黄灯只活约 2 秒
三条吞黄灯路径全在「数据层清灯态 / 绘制层只认读秒」，绘制侧三色盘本来就支持黄灯。

改法：明确无读秒只清读秒基准、保留黄灯态；灯态切换且本条无读秒时丢掉上一盏灯的
旧初值；新增 visibleLightStatus() 让黄灯在 3s 保底窗口内即使无读秒/读秒耗尽仍画黄盘；
圈内没有权威读秒就留空，绝不拿限速数字冒充黄灯倒计时；m106 的 2s 相位补偿不改。

幂等：每个 op 只要 new 整体出现就跳过（m104 踩坑：new 含 old 时不能只判 n==0）。
行尾：逐文件探测 CRLF / LF，写前归一 LF、写后还原（m99 的 \\r\\r\\n 事故红线）。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"


def patch(rel, ops):
    path = P + '/' + rel
    b = io.open(path, 'rb').read()
    crlf = b.count(b'\r\n') > (b.count(b'\n') - b.count(b'\r\n'))
    s = b.decode('utf-8').replace('\r\n', '\n')
    applied = 0
    for old, new in ops:
        if new in s:
            print('  SKIP (already applied):', old.split('\n')[0][:62])
            continue
        if old not in s:
            raise SystemExit('ANCHOR MISSING in %s :: %r' % (rel, old[:90]))
        s = s.replace(old, new, 1)
        applied += 1
    if applied:
        out = s.replace('\n', '\r\n') if crlf else s
        io.open(path, 'wb').write(out.encode('utf-8'))
    print('PATCH %-42s applied=%d CRLF=%s' % (rel, applied, crlf))


# ---------------------------------------------------------------- NavLightPolicy
patch('app/src/main/java/cn/wayecai/leghome/data/NavLightPolicy.java', [
    (
        ''' * 绝不外推或编造新数字。
 */
public final class NavLightPolicy {''',
        ''' * 绝不外推或编造新数字。
 *
 * m108（「导航卡片增加黄灯，避免丢失」）：黄灯是三态里最容易被吞掉的一态。
 * 实机 6 场景注入复现（0.4.0-m107）：黄灯 3s 经 2s 补偿只剩 1s；黄灯不带读秒
 * 时 lightSec=-1 让绘制侧回落中性环；明确无读秒的广播直接把灯态清 0。
 * 因此黄灯改为「灯态黏住 + 最短保底窗口」：高德报过黄灯后，从最近一条黄灯
 * 广播起 YELLOW_HOLD_MS 内始终画黄盘，无读秒 / 读秒读完都不清灯态；圈内没有
 * 权威读秒就留空，绝不拿限速数字冒充黄灯倒计时。红/绿与 m106 相位补偿不动。
 */
public final class NavLightPolicy {'''
    ),
    (
        '''    private NavLightPolicy() {}
}''',
        '''    // ---- m108：黄灯保底（纯函数，离线检查与装机自检共用同一份口径）----

    /** 灯态编号，与 NavCardStore.normalizeLightStatus / ClockWidget 三色盘共用。 */
    public static final int LIGHT_RED = 1;
    public static final int LIGHT_YELLOW = 2;
    public static final int LIGHT_GREEN = 3;

    /** 黄灯最短保底窗口：覆盖常见 3s 黄灯，抵消 2s 相位补偿造成的「一闪而过」。 */
    public static final long YELLOW_HOLD_MS = 3000L;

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

    private NavLightPolicy() {}
}'''
    ),
])


# ---------------------------------------------------------------- NavCardStore
patch('app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java', [
    (
        ''' * 5s 无更新即视为导航结束（m87 起；active() 转 false，时钟自动恢复）；解析全部容错，''',
        ''' * m108（用户：「导航卡片增加黄灯，避免丢失」）：实机 6 场景注入复现三条吞黄灯
 * 路径 —— ① 黄 3s 经 m106 的 2s 相位补偿只剩 1s；② 黄灯不带读秒时 lightSec=-1，
 * 绘制侧 counting=false 回落中性限速环；③ 明确无读秒的广播把 lightStatus 清 0。
 * 现改为「灯态黏住 + 黄灯 3s 保底窗口」：明确无读秒只清读秒、黄灯态留住；灯态
 * 切换且本条无读秒时丢掉上一盏灯的初值；新增 visibleLightStatus() 让绘制侧在
 * 保底窗口内即使无读秒仍画黄盘。m106 的 2s 相位补偿与 2s 主动重取一律不动。
 *
 * 5s 无更新即视为导航结束（m87 起；active() 转 false，时钟自动恢复）；解析全部容错，'''
    ),
    (
        '''        } else if (hasRed || hasGreen) {
            // 明确下发「无读秒」：清掉旧基准，圈回落中性限速环，不残留假数字。
            lightSec = -1;
            lightStatus = 0;
        }''',
        '''        } else if (hasRed || hasGreen) {
            // m108：明确下发「无读秒」时只清读秒基准，黄灯态必须留住。
            // 实机复现：黄灯 + redLightCountDownSeconds=-1 会把 lightStatus 清 0，
            // 桌面直接回落中性限速环，整段黄灯丢失。红/绿/无灯沿用 m84 口径清 0。
            lightSec = -1;
            lightStatus = NavLightPolicy.statusOnNoCountdown(lightStatus);
        } else if (NavLightPolicy.dropStaleCountdown(
                lightStatus, old.lightStatus, false)) {
            // m108：灯态变了而本条没带自己的读秒，不许沿用上一盏灯的初值
            //（绿 30 → 黄却不带读秒时会显示 28 这种假数字）。黄灯改由保底窗口
            // 维持黄盘，圈内留空，不造假值。
            lightSec = -1;
        }'''
    ),
    (
        '''    /** m100/m106：纯函数口径，委托 NavLightPolicy 供离线/装机自检共用。 */
    public static int countdownAt(int status, int sec, long elapsedMs) {''',
        '''    /**
     * m108：绘制侧可见灯态。黄灯即使无读秒 / 读秒读完，从最近一条黄灯广播起
     * YELLOW_HOLD_MS 内仍返回 2，避免「高德报了黄灯、桌面却显示中性限速环」。
     * 红/绿与过期回落口径不变；纯函数见 NavLightPolicy.visibleStatus。
     */
    public static int visibleLightStatus() {
        NavState s = sState;
        return NavLightPolicy.visibleStatus(s.lightStatus, s.lightSec,
                SystemClock.elapsedRealtime() - s.lightAt);
    }

    /** m108：纯函数口径，供离线/装机自检直接断言。 */
    public static int visibleLightAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.visibleStatus(status, sec, elapsedMs);
    }

    /** m108：当前黄灯保底剩余毫秒（其它灯态恒 0），供绘制侧排「到期回落」那一帧。 */
    public static long lightHoldMs() {
        NavState s = sState;
        return NavLightPolicy.isYellow(s.lightStatus)
                ? NavLightPolicy.yellowHoldRemaining(
                        SystemClock.elapsedRealtime() - s.lightAt) : 0L;
    }

    /** m100/m106：纯函数口径，委托 NavLightPolicy 供离线/装机自检共用。 */
    public static int countdownAt(int status, int sec, long elapsedMs) {'''
    ),
])


# ---------------------------------------------------------------- ClockWidget
patch('app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java', [
    (
        '''        int light = NavCardStore.lightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean counting = light > 0 && cd >= 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = counting ? cd : limit;''',
        '''        // m108：灯态只要黏住就画彩盘；读秒是另一回事 —— 没有权威读秒时
        // 圈内留空，绝不把限速数字塞进彩色灯盘冒充黄灯倒计时。
        int light = NavCardStore.visibleLightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean hasLight = light > 0;
        boolean hasCd = hasLight && cd >= 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = hasLight ? (hasCd ? cd : -1) : limit;'''
    ),
    (
        '''        int visual = counting ? light : 0;''',
        '''        int visual = hasLight ? light : 0;'''
    ),
    (
        '''        if (counting || num > 0) {
            if (fading) {
                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);
            } else if (counting) {''',
        '''        if (hasLight || num > 0) {
            if (fading) {
                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);
            } else if (hasLight) {'''
    ),
    (
        '''        else if (counting) postInvalidateDelayed(nextLightFrameMs());''',
        '''        else if (hasLight) postInvalidateDelayed(nextLightFrameMs());'''
    ),
    (
        '''    private long nextLightFrameMs() {
        long ms = cn.wayecai.leghome.data.NavCardStore.nextTickMs();
        if (ms < 16L) return 16L;
        if (ms > 250L) return 250L;
        return ms;
    }''',
        '''    private long nextLightFrameMs() {
        long ms = cn.wayecai.leghome.data.NavCardStore.nextTickMs();
        if (ms < 0L) {
            // m108：黄灯保底窗口内没有权威读秒（或读秒刚耗尽）时，
            // 直接排到窗口结束那一帧回落中性环，不做 16ms 空转轮询。
            long hold = cn.wayecai.leghome.data.NavCardStore.lightHoldMs();
            return hold > 0L ? Math.max(16L, hold) : 16L;
        }
        if (ms < 16L) return 16L;
        if (ms > 250L) return 250L;
        return ms;
    }'''
    ),
])


# ---------------------------------------------------------------- version
patch('app/build.gradle', [
    (
        '''        versionCode 99
        versionName "0.4.0-m107"''',
        '''        versionCode 100
        versionName "0.4.0-m108"'''
    ),
])


# ---------------------------------------------------------------- offline check
patch('tools/checks/NavLightPolicyCheck.java', [
    (
        '''        System.out.println("SUMMARY navlightpolicy " + passed + " " + failed);''',
        '''        // ---- m108：黄灯保底（实机 6 场景注入复现的三条丢失路径）----
        check("黄灯常量与3s保底窗口",
                NavLightPolicy.LIGHT_RED == 1 && NavLightPolicy.LIGHT_YELLOW == 2
                        && NavLightPolicy.LIGHT_GREEN == 3
                        && NavLightPolicy.YELLOW_HOLD_MS == 3000L
                        && NavLightPolicy.isYellow(2) && !NavLightPolicy.isYellow(1));
        check("明确无读秒只留黄灯态",
                NavLightPolicy.statusOnNoCountdown(2) == 2
                        && NavLightPolicy.statusOnNoCountdown(1) == 0
                        && NavLightPolicy.statusOnNoCountdown(3) == 0
                        && NavLightPolicy.statusOnNoCountdown(0) == 0);
        check("换灯不带新读秒必须丢旧基准",
                NavLightPolicy.dropStaleCountdown(2, 3, false)
                        && !NavLightPolicy.dropStaleCountdown(2, 3, true)
                        && !NavLightPolicy.dropStaleCountdown(2, 2, false)
                        && !NavLightPolicy.dropStaleCountdown(0, 3, false));
        check("黄灯无读秒在保底窗口内仍可见",
                NavLightPolicy.visibleStatus(2, -1, 0L) == 2
                        && NavLightPolicy.visibleStatus(2, -1, 2999L) == 2
                        && NavLightPolicy.visibleStatus(2, -1, 3000L) == 0);
        check("黄灯读秒耗尽后保底续命",
                NavLightPolicy.countdownAt(2, 3, 0L) == 1
                        && NavLightPolicy.countdownAt(2, 3, 2501L) == -1
                        && NavLightPolicy.visibleStatus(2, 3, 2501L) == 2
                        && NavLightPolicy.visibleStatus(2, 3, 3000L) == 0);
        check("红绿不享受保底且无读秒立刻回落",
                NavLightPolicy.visibleStatus(1, -1, 0L) == 0
                        && NavLightPolicy.visibleStatus(3, -1, 0L) == 0
                        && NavLightPolicy.visibleStatus(0, 3, 0L) == 0);
        check("保底剩余单调收敛且不溢出",
                NavLightPolicy.yellowHoldRemaining(-500L) == 3000L
                        && NavLightPolicy.yellowHoldRemaining(1000L) == 2000L
                        && NavLightPolicy.yellowHoldRemaining(2999L) == 1L
                        && NavLightPolicy.yellowHoldRemaining(3000L) == 0L
                        && NavLightPolicy.yellowHoldRemaining(99999L) == 0L);
        check("保底不改m106的2s相位补偿",
                NavLightPolicy.countdownAt(2, 4, 0L) == 2
                        && NavLightPolicy.countdownAt(2, 4, 1000L) == 1
                        && NavLightPolicy.visibleStatus(2, 4, 0L) == 2);
        boolean holdMono = true;
        long prevHold = NavLightPolicy.yellowHoldRemaining(0L);
        for (long ms = 100L; ms <= 4000L; ms += 100L) {
            long cur = NavLightPolicy.yellowHoldRemaining(ms);
            if (cur > prevHold) holdMono = false;
            prevHold = cur;
        }
        check("保底剩余全时间线不回升", holdMono);

        System.out.println("SUMMARY navlightpolicy " + passed + " " + failed);'''
    ),
])


# ---------------------------------------------------------------- self check
patch('app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java', [
    (
        '''        checkNavLightSync();
        checkDayNightCombo();''',
        '''        checkNavLightSync();
        checkDayNightCombo();
        checkYellowHold();'''
    ),
    (
        '''    /** m107：昼夜组合模式（OR）、页内展开选项与嘟嘟哈弗大灯协议常量。 */
    private void checkDayNightCombo() {''',
        '''    /**
     * m108：「导航卡片增加黄灯，避免丢失」。实机 6 场景注入复现三条丢失路径，
     * 这里把修复口径全部走纯函数断言：自检页不读全局快照、不发广播、不写偏好。
     */
    private void checkYellowHold() {
        group("红绿灯 · 黄灯保底不丢失");

        boolean c1 = cn.wayecai.leghome.data.NavLightPolicy.LIGHT_YELLOW == 2
                && cn.wayecai.leghome.data.NavLightPolicy.LIGHT_RED == 1
                && cn.wayecai.leghome.data.NavLightPolicy.LIGHT_GREEN == 3
                && cn.wayecai.leghome.data.NavLightPolicy.YELLOW_HOLD_MS == 3000L
                && cn.wayecai.leghome.data.NavLightPolicy.isYellow(2);
        ok("黄灯编号与 3s 保底窗口固定", "1红 / 2黄 / 3绿 · 3000ms", c1, null);

        boolean c2 = cn.wayecai.leghome.data.NavLightPolicy.statusOnNoCountdown(2) == 2
                && cn.wayecai.leghome.data.NavLightPolicy.statusOnNoCountdown(1) == 0
                && cn.wayecai.leghome.data.NavLightPolicy.statusOnNoCountdown(3) == 0
                && cn.wayecai.leghome.data.NavLightPolicy.statusOnNoCountdown(0) == 0;
        ok("明确无读秒只留黄灯态", "黄→2 / 红绿无灯→0", c2, null);

        boolean c3 = cn.wayecai.leghome.data.NavLightPolicy.dropStaleCountdown(2, 3, false)
                && !cn.wayecai.leghome.data.NavLightPolicy.dropStaleCountdown(2, 3, true)
                && !cn.wayecai.leghome.data.NavLightPolicy.dropStaleCountdown(2, 2, false);
        ok("换灯不带读秒时丢掉旧基准", "绿→黄 丢 / 带新读秒 留 / 同态 留", c3, null);

        boolean c4 = cn.wayecai.leghome.data.NavLightPolicy.visibleStatus(2, -1, 0L) == 2
                && cn.wayecai.leghome.data.NavLightPolicy.visibleStatus(2, -1, 2999L) == 2
                && cn.wayecai.leghome.data.NavLightPolicy.visibleStatus(2, -1, 3000L) == 0
                && cn.wayecai.leghome.data.NavLightPolicy.visibleStatus(1, -1, 0L) == 0
                && cn.wayecai.leghome.data.NavLightPolicy.visibleStatus(3, -1, 0L) == 0;
        ok("黄灯无读秒仍显示黄盘且到期回落", "0/2999ms→2 · 3000ms→0 · 红绿→0", c4, null);

        boolean c5 = NavCardStore.visibleLightAt(2, 3, 2501L) == 2
                && NavCardStore.visibleLightAt(2, 3, 3000L) == 0
                && NavCardStore.visibleLightAt(1, 30, 0L) == 1
                && NavCardStore.visibleLightAt(3, 30, 0L) == 3;
        ok("读秒耗尽后黄灯保底续命", "2501ms→2 · 3000ms→0 · 红绿照旧", c5, null);

        boolean c6 = cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(1000L) == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(3000L) == 0L
                && NavCardStore.countdownAt(2, 4, 0L) == 2;
        ok("保底不改 m106 的 2s 相位补偿", "黄 4s 广播→2 · 保底 1s→2s", c6, null);
    }

    /** m107：昼夜组合模式（OR）、页内展开选项与嘟嘟哈弗大灯协议常量。 */
    private void checkDayNightCombo() {'''
    ),
])

print('m108_apply done')
