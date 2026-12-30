# -*- coding: utf-8 -*-
"""
m116：导航卡红绿灯「切换过程中空白 / 黄灯只闪一下」修复。

实机复现（0.4.0-m115，1280x720，注入 60073 status=4 green=15 → status=2 无读秒）：
  · 黄灯期间圆盘是黄的，但圈内**完全空白**（无数字、无符号）；
  · 3s 保底窗口一到，黄灯盘直接回落中性限速环显示 60，用户看到的是
    「黄灯闪一下就没了」；
  · 黄灯带读秒 4s 时被 m106 的 2s 相位补偿吃掉，只剩 2。

三条根因分别在 NavLightPolicy / NavCardStore / ClockWidget，本脚本一次改完。
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def rd(rel):
    with io.open(os.path.join(ROOT, rel), "r", encoding="utf-8", newline="") as f:
        return f.read()


def wr(rel, s):
    with io.open(os.path.join(ROOT, rel), "w", encoding="utf-8", newline="") as f:
        f.write(s)


def norm(s):
    return s.replace("\r\n", "\n")


def sub(s, old, new, tag, probe=None):
    """幂等：插入类给 probe（已插过就跳过），替换类判 old 是否还在。"""
    eol = "\r\n" if "\r\n" in s else "\n"
    o = norm(old).replace("\n", eol)
    n = norm(new).replace("\n", eol)
    if probe is not None:
        if norm(probe).replace("\n", eol) in s:
            print("skip  %s" % tag)
            return s
    elif o not in s:
        print("skip  %s" % tag)
        return s
    print("apply %s" % tag)
    return s.replace(o, n, 1)


# ---------------------------------------------------------------- 1. NavLightPolicy
P = "app/src/main/java/cn/wayecai/leghome/data/NavLightPolicy.java"
s = rd(P)

s = sub(s, """ * 广播起 YELLOW_HOLD_MS 内始终画黄盘，无读秒 / 读秒读完都不清灯态；圈内没有
 * 权威读秒就留空，绝不拿限速数字冒充黄灯倒计时。红/绿与 m106 相位补偿不动。
 */""", """ * 广播起 YELLOW_HOLD_MS 内始终画黄盘，无读秒 / 读秒读完都不清灯态；圈内没有
 * 权威读秒就留空，绝不拿限速数字冒充黄灯倒计时。红/绿与 m106 相位补偿不动。
 *
 * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：m108 只保住了
 * 「黄盘」，没解决「圈内空」和「黄盘 3s 就被收走」——
 *  · 圈内：黄灯没有权威读秒时整块留白，用户看不出这块是「黄灯等新灯态」还是
 *    「坏了」，改画两道短横（项目惯例「无数据用 --」）；
 *  · 时长：高德多数版本黄灯不带读秒，lightSec=-1 进不了续约分支，本地 lightAt
 *    停在第一条上，3s 到点必回落 —— 现在黄灯同值心跳按 YELLOW_MAX_SAME 续约；
 *  · 相位：2s 补偿让「黄 3s」只剩 1s，黄灯改为不补偿（红/绿口径不动）。
 */""", "Policy.header")

s = sub(s, """    /** 黄灯最短保底窗口：覆盖常见 3s 黄灯，抵消 2s 相位补偿造成的「一闪而过」。 */
    public static final long YELLOW_HOLD_MS = 3000L;""",
        """    /** 黄灯最短保底窗口：覆盖常见 3s 黄灯，抵消 2s 相位补偿造成的「一闪而过」。 */
    public static final long YELLOW_HOLD_MS = 3000L;

    /**
     * m116：黄灯无读秒时，同值心跳最多续 8 条（≈8s）。高德对黄灯基本不发读秒，
     * 而 1Hz 的 60073 仍在持续报到；原来 lightSec=-1 让这些心跳全被挡在续约
     * 分支外，3s 保底一到就把黄盘收走。黄灯没有数字可钉，不存在「定格」风险，
     * 所以给足配额，让灯态跟着高德走到改灯那一帧。
     */
    public static final int YELLOW_MAX_SAME = 8;""", "Policy.YELLOW_MAX_SAME", probe="YELLOW_MAX_SAME = 8")

s = sub(s, """    /** 负的 elapsed 归零；输出恒为「已补偿后的毫秒数」。 */
    public static long effectiveElapsed(long elapsedMs) {
        return (elapsedMs < 0L ? 0L : elapsedMs) + LAG_MS;
    }""",
        """    /** 负的 elapsed 归零；输出恒为「已补偿后的毫秒数」。 */
    public static long effectiveElapsed(long elapsedMs) {
        return (elapsedMs < 0L ? 0L : elapsedMs) + LAG_MS;
    }

    /**
     * m116：按灯态取相位补偿量。红 / 绿沿用 m106 的 2s（8 帧连拍实证广播比
     * 浮窗早两秒生成）；**黄灯不补偿** —— 黄灯本身只有 3~5s，2s 补偿直接把
     * 「黄 3s」压成 1s，观感就是一闪而过。黄灯短且提前提醒无害（减速本来就
     * 该早），所以黄灯直接用广播原值，宁可早、不能晚。
     */
    public static long lagFor(int status) {
        return isYellow(status) ? 0L : LAG_MS;
    }

    /** 按灯态补偿后的 elapsed；负值归零。 */
    public static long effectiveElapsedFor(int status, long elapsedMs) {
        return (elapsedMs < 0L ? 0L : elapsedMs) + lagFor(status);
    }""", "Policy.lagFor", probe="public static long lagFor")

s = sub(s, """    public static int countdownAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1;
        long e = effectiveElapsed(elapsedMs);""",
        """    public static int countdownAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1;
        long e = effectiveElapsedFor(status, elapsedMs);""", "Policy.countdownAt")

s = sub(s, """    public static long nextTickAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1L;
        long e = effectiveElapsed(elapsedMs);""",
        """    public static long nextTickAt(int status, int sec, long elapsedMs) {
        if (status <= 0 || sec < 0) return -1L;
        long e = effectiveElapsedFor(status, elapsedMs);""", "Policy.nextTickAt")

s = sub(s, """    /** 灯态切换且本条不带新读秒时，不许沿用上一盏灯的初值（否则黄灯会显示绿 28）。 */
    public static boolean dropStaleCountdown(int status, int oldStatus,
                                             boolean hasNewCountdown) {
        return !hasNewCountdown && status > 0 && status != oldStatus;
    }""",
        """    /** 灯态切换且本条不带新读秒时，不许沿用上一盏灯的初值（否则黄灯会显示绿 28）。 */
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
    }""", "Policy.ringNumber", probe="public static int ringNumber(int status")

wr(P, s)

# ---------------------------------------------------------------- 2. NavCardStore
P = "app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java"
s = rd(P)

s = sub(s, """ * 切换且本条无读秒时丢掉上一盏灯的初值；新增 visibleLightStatus() 让绘制侧在
 * 保底窗口内即使无读秒仍画黄盘。m106 的 2s 相位补偿与 2s 主动重取一律不动。""",
        """ * 切换且本条无读秒时丢掉上一盏灯的初值；新增 visibleLightStatus() 让绘制侧在
 * 保底窗口内即使无读秒仍画黄盘。m106 的 2s 相位补偿与 2s 主动重取一律不动。
 *
 * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：m108 只保住了
 * 黄盘本身，实机注入仍能看到两处 —— ① 黄盘中间空着（无读秒，圈内什么都不画）；
 * ② 高德每秒仍在报黄灯，但 lightSec=-1 进不了续约分支，3s 保底到点就把黄盘
 * 换成限速 60。现在黄灯同值心跳也续 lightAt（YELLOW_MAX_SAME 条配额），并把
 * 「圈内画什么」收口到 ringNumber()，绘制侧不再各算一套。""", "Store.header", probe="绘制侧不再各算一套")

s = sub(s, """        boolean lightChanged = lightStatus != old.lightStatus || lightSec != old.lightSec;
        long now = SystemClock.elapsedRealtime();""",
        """        boolean lightChanged = lightStatus != old.lightStatus || lightSec != old.lightSec;
        /*
         * m116：黄灯「黏住」的判据。高德多数版本黄灯不带读秒（lightSec=-1），
         * 原来这个组合被续约分支的门槛 `lightSec >= 0` 挡在外面 —— 高德每秒
         * 仍在报黄，本地 lightAt 却停在第一条上，YELLOW_HOLD_MS 一到就回落
         * 中性限速环。黄灯没有数字可钉，不存在 m100「数据卡住数字定格」的
         * 风险，所以单独给配额。
         */
        boolean yellowSticky = NavLightPolicy.isYellow(lightStatus) && lightSec < 0;
        long now = SystemClock.elapsedRealtime();""", "Store.yellowSticky")

s = sub(s, """        } else if (lightPayload && lightSec >= 0) {
            // 同值心跳：也算「高德此刻仍在报这个数」，续基准；但同一对
            // (灯态, 秒数) 最多续 LIGHT_MAX_SAME 条，防止数据卡住时数字定格。
            // 已经过期又被同值广播叫醒的，按新一轮算（否则永远回不来）。
            boolean expired = countdownAt(old.lightStatus, old.lightSec,
                    now - old.lightAt) < 0;
            lightHits = expired ? 1 : lightHits + 1;
            if (lightHits <= LIGHT_MAX_SAME) lightAt = now;
        }""",
        """        } else if (lightPayload && (lightSec >= 0 || yellowSticky)) {
            // 同值心跳：也算「高德此刻仍在报这个数」，续基准；但同一对
            // (灯态, 秒数) 最多续 LIGHT_MAX_SAME 条，防止数据卡住时数字定格。
            // 已经过期又被同值广播叫醒的，按新一轮算（否则永远回不来）。
            // m116：黄灯无读秒走 YELLOW_MAX_SAME 配额 —— 黄灯没有数字可定格，
            // 让它跟着高德的心跳一直黏到改灯态那一帧。
            boolean expired = countdownAt(old.lightStatus, old.lightSec,
                    now - old.lightAt) < 0;
            int quota = yellowSticky ? NavLightPolicy.YELLOW_MAX_SAME : LIGHT_MAX_SAME;
            lightHits = yellowSticky ? Math.min(lightHits + 1, quota + 1)
                    : (expired ? 1 : lightHits + 1);
            if (lightHits <= quota) lightAt = now;
        }""", "Store.stickyRenew")

s = sub(s, """        if (!sState.sameContent(old) || (navPayload && wasExpired)
                || (lightPayload && lightSec >= 0)) {""",
        """        if (!sState.sameContent(old) || (navPayload && wasExpired)
                || (lightPayload && (lightSec >= 0 || yellowSticky))) {""",
        "Store.notify")

s = sub(s, """    /** m108：纯函数口径，供离线/装机自检直接断言。 */
    public static int visibleLightAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.visibleStatus(status, sec, elapsedMs);
    }""",
        """    /** m108：纯函数口径，供离线/装机自检直接断言。 */
    public static int visibleLightAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.visibleStatus(status, sec, elapsedMs);
    }

    /** m116：圈内内容哨兵值（绘制侧直接用，与 NavLightPolicy 同一份口径）。 */
    public static final int RING_DASH = NavLightPolicy.RING_DASH;
    public static final int RING_BLANK = NavLightPolicy.RING_BLANK;

    /**
     * m116：圈内数字口径 —— 有灯有读秒给秒数、有灯无读秒给 RING_DASH(-1)、
     * 无灯给限速、什么都没有给 RING_BLANK(-2)。纯函数，绘制与自检共用。
     */
    public static int ringNumber(int light, int cd, int limit) {
        return NavLightPolicy.ringNumber(light, cd, limit);
    }

    /** m116：当前圈内数字（内部按可见灯态与本地读秒取）。 */
    public static int ringNumberNow() {
        NavState s = sState;
        int light = visibleLightStatus();
        int cd = countdownSeconds();
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        return NavLightPolicy.ringNumber(light, cd, limit);
    }""", "Store.ringNumber", probe="ringNumberNow")

wr(P, s)

# ---------------------------------------------------------------- 3. ClockWidget
P = "app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java"
s = rd(P)

s = sub(s, """            pNavUnit, pNavHair, pNavPillFill, pNavPillStroke, pNavDot;""",
        """            pNavUnit, pNavHair, pNavPillFill, pNavPillStroke, pNavDot,
            pNavDash;""", "Widget.field")

s = sub(s, """        pNavNum = Ui.paint(c, 13, 0xFFFFFFFF, 3);
        pNavNum.setTextAlign(Paint.Align.CENTER);""",
        """        pNavNum = Ui.paint(c, 13, 0xFFFFFFFF, 3);
        pNavNum.setTextAlign(Paint.Align.CENTER);
        // m116：黄灯没有权威读秒时圈内画两道圆头短横（项目惯例「无数据写 --」）。
        // 线宽随圈半径在绘制期给，这里只定型 style / 颜色 / 端点。
        pNavDash = navStroke(0xFFFFFFFF, 2f);
        pNavDash.setStrokeCap(Paint.Cap.ROUND);""", "Widget.paint", probe="pNavDash = navStroke")

s = sub(s, """        int light = NavCardStore.visibleLightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean hasLight = light > 0;
        boolean hasCd = hasLight && cd >= 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = hasLight ? (hasCd ? cd : -1) : limit;""",
        """        int light = NavCardStore.visibleLightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean hasLight = light > 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        /*
         * m116：圈内内容收口到 NavCardStore.ringNumber 一套口径 ——
         * 有灯有读秒给秒数（0 也画）、有灯无读秒给 RING_DASH（画两道短横）、
         * 无灯给限速、什么都没有给 RING_BLANK。原来「hasLight ? (hasCd ? cd : -1)
         * : limit」在黄灯无读秒时 num=-1，被 `if (num > 0)` 挡掉，黄盘中间就是
         * 一块空白 —— 用户说的「切换过程中空白」。
         */
        int num = NavCardStore.ringNumber(light, cd, limit);""", "Widget.num")

s = sub(s, """        if (hasLight || num > 0) {
            if (fading) {
                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);
            } else if (hasLight) {""",
        """        // m116：圈位恒定 —— 即使既无灯态又无限速也画一圈中性细环。原来的
        // `if (hasLight || num > 0)` 会在红绿灯切换空档把整块圈抹掉，卡片上
        // 留一个洞；现在最差也是一圈细环，不会出现「什么都没有」的空白。
        {
            if (fading) {
                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);
            } else if (hasLight) {""", "Widget.ringGuard")

s = sub(s, """            if (num > 0) drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.10f);
        }""",
        """            if (num >= 0) {
                drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.10f);
            } else if (num == NavCardStore.RING_DASH) {
                drawNavDash(cv, ringCx, ringCy, ringR);
            }
        }""", "Widget.numDraw")

s = sub(s, """    /** 圈内数字：秒数/限速只在值变化时拼串，绘制帧零分配。 */""",
        """    /**
     * m116：黄灯没有权威读秒时的圈内内容 —— 两道圆头短横。
     * 留白会让人分不清「黄灯等新灯态」和「这块坏了」；按项目惯例「没有真实
     * 数据就写 --」，既说明有内容、又不编造秒数。零分配，只用一条 Paint。
     */
    private void drawNavDash(Canvas cv, float cx, float cy, float r) {
        float len = r * 0.30f;
        float gap = r * 0.17f;
        pNavDash.setStrokeWidth(Math.max(2f, r * 0.115f));
        cv.drawLine(cx - gap - len, cy, cx - gap, cy, pNavDash);
        cv.drawLine(cx + gap, cy, cx + gap + len, cy, pNavDash);
    }

    /** 圈内数字：秒数/限速只在值变化时拼串，绘制帧零分配。 */""", "Widget.drawDash", probe="private void drawNavDash")

wr(P, s)

# ---------------------------------------------------------------- 4. 离线检查
P = "tools/checks/NavLightPolicyCheck.java"
s = rd(P)

s = sub(s, """        check("保底不改m106的2s相位补偿",
                NavLightPolicy.countdownAt(2, 4, 0L) == 2
                        && NavLightPolicy.countdownAt(2, 4, 1000L) == 1
                        && NavLightPolicy.visibleStatus(2, 4, 0L) == 2);""",
        """        check("黄灯不吃2s相位补偿",
                NavLightPolicy.countdownAt(2, 4, 0L) == 4
                        && NavLightPolicy.countdownAt(2, 4, 1000L) == 3
                        && NavLightPolicy.countdownAt(2, 3, 0L) == 3
                        && NavLightPolicy.visibleStatus(2, 4, 0L) == 2);
        check("红绿仍按2s相位补偿",
                NavLightPolicy.countdownAt(1, 20, 0L) == 18
                        && NavLightPolicy.countdownAt(3, 20, 0L) == 18
                        && NavLightPolicy.lagFor(2) == 0L
                        && NavLightPolicy.lagFor(1) == NavLightPolicy.LAG_MS);
        check("黄灯无读秒的续约配额覆盖长黄灯",
                NavLightPolicy.YELLOW_MAX_SAME >= 5
                        && NavLightPolicy.YELLOW_MAX_SAME <= 12);
        check("圈内数字口径四态收口",
                NavLightPolicy.ringNumber(2, -1, 60) == NavLightPolicy.RING_DASH
                        && NavLightPolicy.ringNumber(2, 0, 60) == 0
                        && NavLightPolicy.ringNumber(1, 3, 60) == 3
                        && NavLightPolicy.ringNumber(3, 12, 0) == 12
                        && NavLightPolicy.ringNumber(0, -1, 60) == 60
                        && NavLightPolicy.ringNumber(0, -1, 0) == NavLightPolicy.RING_BLANK
                        && NavLightPolicy.RING_DASH == -1
                        && NavLightPolicy.RING_BLANK == -2);""", "Check.m116")

wr(P, s)

# ---------------------------------------------------------------- 5. 装机自检
P = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = rd(P)

s = sub(s, """        boolean c6 = cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(1000L) == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(3000L) == 0L
                && NavCardStore.countdownAt(2, 4, 0L) == 2;
        ok("保底不改 m106 的 2s 相位补偿", "黄 4s 广播→2 · 保底 1s→2s", c6, null);""",
        """        boolean c6 = cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(1000L) == 2000L
                && cn.wayecai.leghome.data.NavLightPolicy.yellowHoldRemaining(3000L) == 0L
                && NavCardStore.countdownAt(2, 4, 0L) == 4;
        ok("黄灯不吃 2s 相位补偿", "黄 4s 广播→4 · 保底 1s→2s", c6, null);""",
        "Self.c6")

s = sub(s, """    /** m107：昼夜组合模式（OR）、页内展开选项与嘟嘟哈弗大灯协议常量；m112 删固定时间家族。 */""",
        """    /**
     * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：
     * 实机注入看到两件事 —— 黄盘中间是空的、黄盘 3s 就被收走换成限速 60。
     * 这里断言收口后的口径：黄灯不补偿、无读秒画「--」不画限速、圈位恒定。
     */
    private void checkYellowRing() {
        group("红绿灯 · 切换不再留白");

        boolean r1 = cn.wayecai.leghome.data.NavLightPolicy.ringNumber(2, -1, 60)
                == cn.wayecai.leghome.data.NavLightPolicy.RING_DASH
                && cn.wayecai.leghome.data.NavLightPolicy.ringNumber(2, 0, 60) == 0
                && cn.wayecai.leghome.data.NavLightPolicy.ringNumber(0, -1, 60) == 60
                && cn.wayecai.leghome.data.NavLightPolicy.ringNumber(0, -1, 0)
                == cn.wayecai.leghome.data.NavLightPolicy.RING_BLANK
                && NavCardStore.ringNumber(1, 3, 60) == 3;
        ok("圈内四态：秒数 / -- / 限速 / 空", "黄无读秒→-1 · 黄0→0 · 无灯→60/空", r1, null);

        boolean r2 = NavCardStore.countdownAt(2, 3, 0L) == 3
                && NavCardStore.countdownAt(2, 3, 1000L) == 2
                && NavCardStore.countdownAt(2, 3, 2900L) == 1
                && NavCardStore.countdownAt(1, 20, 0L) == 18;
        ok("黄灯读秒用原值、红绿仍补 2s", "黄 3s → 3/2/1 · 红 20 → 18", r2, null);

        boolean r3 = cn.wayecai.leghome.data.NavLightPolicy.YELLOW_MAX_SAME >= 5
                && NavCardStore.visibleLightAt(2, -1, 2999L) == 2
                && NavCardStore.visibleLightAt(2, -1, 3000L) == 0;
        ok("黄灯无读秒黏住且到点回落", "配额 "
                + cn.wayecai.leghome.data.NavLightPolicy.YELLOW_MAX_SAME
                + " 条 · 2999ms→2 · 3000ms→0", r3, null);
    }

    /** m107：昼夜组合模式（OR）、页内展开选项与嘟嘟哈弗大灯协议常量；m112 删固定时间家族。 */""",
        "Self.checkYellowRing", probe="private void checkYellowRing")

s = sub(s, """        checkYellowHold();""",
        """        checkYellowHold();
        checkYellowRing();""", "Self.call", probe="checkYellowRing();")

wr(P, s)

print("done")
