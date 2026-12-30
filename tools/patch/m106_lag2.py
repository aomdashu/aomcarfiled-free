# -*- coding: utf-8 -*-
"""m106 二调：实证把链路相位补偿从 1s 修正为 2s（幂等）。

取证：装机后 8 帧连拍，桌面恒比高德浮窗大 1；同帧日志 light=1/20 cd=19，
即广播 20 / 桌面 19 / 浮窗 18 —— 补 1s 只走完一半，真实滞后是 2s。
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
        print('SKIP  %-20s %s' % (tag, rel))
        return 0
    n = s.count(old)
    if n != 1:
        raise RuntimeError('%s: anchor count=%d in %s' % (tag, n, rel))
    save(rel, s.replace(old, new, 1), crlf)
    print('APPLY %-20s %s' % (tag, rel))
    return 1


def slice_patch(rel, start, end, new, tag):
    s, crlf = load(rel)
    if new in s:
        print('SKIP  %-20s %s' % (tag, rel))
        return 0
    i = s.find(start)
    j = len(s) if (end is None and i >= 0) else (s.find(end, i + 1) if i >= 0 else -1)
    if i < 0 or j < 0:
        raise RuntimeError('%s: anchors missing in %s' % (tag, rel))
    save(rel, s[:i] + new + s[j:], crlf)
    print('APPLY %-20s %s' % (tag, rel))
    return 1


POLICY = 'app/src/main/java/cn/wayecai/leghome/data/NavLightPolicy.java'
CHECK = 'tools/checks/NavLightPolicyCheck.java'
NS = 'app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java'
CW = 'app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java'
SC = 'app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java'

applied = 0

applied += patch(POLICY,
''' * 实证（2026-11-15）：
 *  · 用户真车截图：高德自己的红绿灯浮窗显示 15 / 下轮 29，桌面导航卡显示 16，
 *    即高德 60073 广播相对它自己的 UI 恒定滞后一拍。''',
''' * 实证（2026-11-15）：
 *  · 用户截图：高德红绿灯浮窗 15 / 下轮 29，桌面导航卡 16 —— 肉眼差一拍。
 *  · 装机 8 帧连拍（先按 1s 补偿）：桌面 19/19/18/18/17/17/16/16，
 *    高德浮窗 18/18/17/17/16/16/15/15，仍恒差 1；同帧日志 light=1/20
 *    cd=19 证明广播值 20、浮窗 18 —— 链路实为**滞后 2 秒**，补 1 秒只走完一半。''', 'policy-evidence')

applied += patch(POLICY,
'''    /** 链路相位补偿：广播值对应的时刻比到达时刻早整整一秒。 */
    public static final long LAG_MS = 1000L;''',
'''    /** 链路相位补偿：广播值对应的时刻比高德浮窗早整整两秒（8 帧连拍实证）。 */
    public static final long LAG_MS = 2000L;''', 'policy-lag')

applied += patch(POLICY,
'''     * 剩余读秒。status<=0 / sec<0 返回 -1；补偿后超过「初值 + 宽限」返回 -1。
     * 广播刚到（elapsed=0）时返回 sec-1 —— 与高德浮窗同拍，而不是慢一拍。''',
'''     * 剩余读秒。status<=0 / sec<0 返回 -1；补偿后超过「初值 + 宽限」返回 -1。
     * 广播刚到（elapsed=0）时返回 sec-2 —— 与高德浮窗同拍，而不是慢两拍。''', 'policy-doc')

applied += patch(NS,
''' * 高德 60073 广播比它自己的红绿灯浮窗恒定滞后一拍（真车截图 桌面 16 /
 * 浮窗 15），读秒统一走 NavLightPolicy 的 1s 相位补偿；每 2s 由 AmapNavRefresh''',
''' * 高德 60073 广播比它自己的红绿灯浮窗恒定滞后两秒（8 帧连拍实证：
 * 广播 20 / 桌面 19 / 浮窗 18），读秒统一走 NavLightPolicy 的 2s 相位补偿；每 2s 由 AmapNavRefresh''', 'ns-class')

applied += patch(NS,
'''     * m106：链路相位补偿量。高德广播值比它自己的浮窗领先一秒生成（真车
     * 截图 桌面 16 / 浮窗 15），所以「收到广播」要当成「拿到 1s 前的权威值」。''',
'''     * m106：链路相位补偿量。高德广播值比它自己的浮窗领先两秒生成（8 帧
     * 连拍实证），所以「收到广播」要当成「拿到 2s 前的权威值」。''', 'ns-const')

applied += patch(NS,
'''     * m84/m100/m106：本地读秒。m100 的 900ms 权威窗口在 m106 被 1s 相位
     * 补偿取代：广播值对应的时刻比到达时刻早一秒，所以读数统一走
     * NavLightPolicy.countdownAt，广播刚到就显示 sec-1（与高德浮窗同拍）。''',
'''     * m84/m100/m106：本地读秒。m100 的 900ms 权威窗口在 m106 被 2s 相位
     * 补偿取代：广播值对应的时刻比到达时刻早两秒，所以读数统一走
     * NavLightPolicy.countdownAt，广播刚到就显示 sec-2（与高德浮窗同拍）。''', 'ns-func')

applied += patch(CW,
'''     * 广播值比高德浮窗滞后一拍，countdownSeconds() 改走 NavLightPolicy 的
     * 1s 相位补偿（广播 16 → 显示 15）；NavCardStore 每 2s 发 RECV=12404''',
'''     * 广播值比高德浮窗滞后两拍，countdownSeconds() 改走 NavLightPolicy 的
     * 2s 相位补偿（广播 16 → 显示 14）；NavCardStore 每 2s 发 RECV=12404''', 'cw-doc')

# ---- 离线检查：整块重写 main 的 2s 口径 ----
applied += patch(CHECK,
''' * 不依赖 Android、不读全局状态，离线直跑即可复现真车截图口径（广播 16 / 高德 15）。''',
''' * 不依赖 Android、不读全局状态，离线直跑即可复现 8 帧连拍口径（广播 20 / 高德 18）。''', 'check-doc')

applied += slice_patch(CHECK,
'''    public static void main(String[] args) {''',
None,
'''    public static void main(String[] args) {
        check("相位2s宽限1.5s重取2s",
                NavLightPolicy.LAG_MS == 2000L
                        && NavLightPolicy.GRACE_MS == 1500L
                        && NavLightPolicy.REFRESH_MS == 2000L);
        check("重取命令12404查询导航状态1",
                NavLightPolicy.QUERY_TYPE == 12404 && NavLightPolicy.QUERY_STATE == 1);

        // 8 帧连拍实证：广播 20 / 高德浮窗 18 → 桌面必须显示 18（补 2s）。
        check("广播20到桌面对齐高德浮窗18",
                NavLightPolicy.countdownAt(1, 20, 0L) == 18
                        && NavLightPolicy.countdownAt(3, 20, 0L) == 18);
        check("同秒内保持18",
                NavLightPolicy.countdownAt(1, 20, 900L) == 18
                        && NavLightPolicy.countdownAt(1, 20, 999L) == 18);
        check("下一整秒变17再下一秒16",
                NavLightPolicy.countdownAt(1, 20, 1000L) == 17
                        && NavLightPolicy.countdownAt(1, 20, 2000L) == 16);

        check("30秒逐秒递减",
                NavLightPolicy.countdownAt(1, 30, 0L) == 28
                        && NavLightPolicy.countdownAt(1, 30, 1000L) == 27
                        && NavLightPolicy.countdownAt(1, 30, 2000L) == 26
                        && NavLightPolicy.countdownAt(1, 30, 29000L) == 0);
        boolean monotone = true;
        int prev = NavLightPolicy.countdownAt(1, 30, 0L);
        for (long ms = 250L; ms <= 32000L; ms += 250L) {
            int cur = NavLightPolicy.countdownAt(1, 30, ms);
            if (cur > prev || prev - cur > 1) monotone = false;
            prev = cur;
        }
        check("全时间线单调不跳变", monotone);

        // 补偿 2s 后过期再提前 1s：sec=30 时 29500 仍为 0，29501 回落。
        check("读完0后1.5s回落中性环",
                NavLightPolicy.countdownAt(1, 30, 29500L) == 0
                        && NavLightPolicy.countdownAt(1, 30, 29501L) == -1
                        && NavLightPolicy.countdownAt(1, 30, 32000L) == -1);
        check("无灯态无读秒与负elapsed安全",
                NavLightPolicy.countdownAt(0, 30, 0L) == -1
                        && NavLightPolicy.countdownAt(1, -1, 0L) == -1
                        && NavLightPolicy.countdownAt(1, 30, -500L) == 28);

        check("重绘等待对齐整秒边界",
                NavLightPolicy.nextTickAt(1, 30, 0L) == 1000L
                        && NavLightPolicy.nextTickAt(1, 30, 950L) == 50L
                        && NavLightPolicy.nextTickAt(1, 30, 1500L) == 500L
                        && NavLightPolicy.nextTickAt(1, 30, 1000L) == 1000L);
        check("过期与无效态不再排队重绘",
                NavLightPolicy.nextTickAt(1, 30, 29501L) == -1L
                        && NavLightPolicy.nextTickAt(0, 30, 0L) == -1L
                        && NavLightPolicy.nextTickAt(1, -1, 0L) == -1L);

        check("2s重取到点才发不过量",
                !NavLightPolicy.refreshDue(-1L)
                        && !NavLightPolicy.refreshDue(1999L)
                        && NavLightPolicy.refreshDue(2000L)
                        && NavLightPolicy.refreshDue(5000L));
        check("负elapsed归一且恒加2s",
                NavLightPolicy.effectiveElapsed(-500L) == 2000L
                        && NavLightPolicy.effectiveElapsed(0L) == 2000L
                        && NavLightPolicy.effectiveElapsed(250L) == 2250L);
        check("大初值不溢出不提前回落",
                NavLightPolicy.countdownAt(1, 300, 0L) == 298
                        && NavLightPolicy.countdownAt(1, 300, 298000L) == 0
                        && NavLightPolicy.countdownAt(1, 300, 299501L) == -1);

        System.out.println("SUMMARY navlightpolicy " + passed + " " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
''', 'check-main')

# ---- 装机自检：整块重写断言组 ----
applied += slice_patch(SC,
'''    /**
     * m106：用户「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。''',
'''    /** m101/m102：主副导航接续映射与翻页交叉淡化曲线的纯函数断言。 */''',
'''    /**
     * m106：用户「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。
     * 全部走 NavCardStore / NavLightPolicy 的纯函数：不读全局快照、不发广播、
     * 不写偏好 —— 自检页「全程只读」的约束不破。口径五组：2s 相位补偿
     * （8 帧连拍 广播 20 / 浮窗 18）、补偿后逐秒递减、读完 +1.5s 回落、
     * 重绘对齐整秒边界、2s 主动重取的周期与命令号。
     */
    private void checkNavLightSync() {
        group("红绿灯同步 · 相位补偿与 2s 重取");

        // ① 8 帧连拍实证：广播 20 / 高德浮窗 18 → 桌面必须显示 18。
        int h0 = NavCardStore.countdownAt(1, 20, 0L);
        int h9 = NavCardStore.countdownAt(1, 20, 900L);
        int h10 = NavCardStore.countdownAt(1, 20, 1000L);
        ok("广播 20 到桌面对齐高德浮窗 18", "0/900/1000ms → " + h0 + "/" + h9 + "/" + h10,
                h0 == 18 && h9 == 18 && h10 == 17, null);

        // ② 补偿后仍逐秒递减；整条时间线每 250ms 采样，只能持平或 -1。
        boolean step = NavCardStore.countdownAt(1, 30, 0L) == 28
                && NavCardStore.countdownAt(1, 30, 1000L) == 27
                && NavCardStore.countdownAt(1, 30, 29000L) == 0;
        int prev = NavCardStore.countdownAt(1, 30, 0L);
        int bad = 0;
        for (long ms = 250L; ms <= 32000L; ms += 250L) {
            int cur = NavCardStore.countdownAt(1, 30, ms);
            if (cur > prev || prev - cur > 1) bad++;
            prev = cur;
        }
        ok("补偿后逐秒递减且全时间线不跳变", "0/1s/29s → 28/27/0；异常采样 " + bad + " 处",
                step && bad == 0, null);

        // ③ 补偿 2s 后过期再提前 1s：29.5s 仍显示 0，29.501s 立刻回落。
        boolean expire = NavCardStore.countdownAt(1, 30, 29500L) == 0
                && NavCardStore.countdownAt(1, 30, 29501L) == -1
                && NavCardStore.countdownAt(0, 30, 0L) == -1
                && NavCardStore.countdownAt(1, -1, 0L) == -1
                && NavCardStore.countdownAt(1, 30, -500L) == 28;
        ok("读完 + 1.5s 即过期回落中性环", "29.5s→0 · 29.501s→-1（补偿后提前 2s）",
                expire, null);

        // ④ 重绘等待对齐整秒边界，无读秒 -1。
        boolean edge = NavCardStore.nextTickAt(1, 30, 0L) == 1000L
                && NavCardStore.nextTickAt(1, 30, 950L) == 50L
                && NavCardStore.nextTickAt(1, 30, 1500L) == 500L
                && NavCardStore.nextTickAt(1, 30, 29501L) == -1L
                && NavCardStore.nextTickAt(0, 30, 0L) == -1L;
        ok("读秒重绘等待对齐整秒边界", "0/950/1500ms → 1000/50/500ms", edge, null);

        // ⑤ 2s 主动重取：周期、命令号、相位补偿量与到期判定。
        boolean refresh = cn.wayecai.leghome.data.NavLightPolicy.REFRESH_MS == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.LAG_MS == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.QUERY_TYPE == 12404
                && cn.wayecai.leghome.data.NavLightPolicy.QUERY_STATE == 1
                && !cn.wayecai.leghome.data.NavLightPolicy.refreshDue(1999L)
                && cn.wayecai.leghome.data.NavLightPolicy.refreshDue(2000L);
        ok("2s 主动重取周期与命令号固定", "2000ms / 2000ms / RECV=12404 state=1", refresh, null);
    }

''', 'selfcheck-2s')

print('TOTAL applied=%d (rerun should print 0/0)' % applied)
