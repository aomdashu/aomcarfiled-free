# -*- coding: utf-8 -*-
"""m84：参考格律桌面 v0.34 红绿灯卡片，修复「红绿灯不会计数」。

静态反查结论（gelv-probe/dexdump.txt）：
  · 高德 KEY_TYPE=60073 分片专发红绿灯：trafficLightStatus /
    redLightCountDownSeconds / greenLightLastSecond / dir / waitRound；
    10001 分片顶层直发 routeRemainTrafficLightNum。
  · 格律 Wb.a(II)V 只在「灯态或初值变化」时记 SystemClock 基准，
    onDraw 用 sec - (now-base)/1000 本地递减，且 postInvalidateDelayed(250)
    自刷新；超过 (sec+5)s 无新广播就不再显示数字（不造假值）。

本工程 4 处断点：顶层读秒只在 redSec<0 时读一次、不认 60073/灯态、
routeRemainTrafficLightNum 只读 TMC JSON、无本地基准与每秒重绘。
"""
import io
import os
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))


def patch(rel, blocks):
    path = os.path.join(ROOT, rel)
    raw = open(path, 'rb').read()
    crlf = b'\r\n' in raw
    text = raw.decode('utf-8').replace('\r\n', '\n')
    for old, new in blocks:
        n = text.count(old)
        if n != 1:
            raise SystemExit('BLOCK MISMATCH %s count=%d\n---\n%s' % (rel, n, old[:200]))
        text = text.replace(old, new, 1)
    if crlf:
        text = text.replace('\n', '\r\n')
    open(path, 'wb').write(text.encode('utf-8'))
    print('patched', rel, 'crlf=', crlf, 'bytes=', len(text.encode('utf-8')))


NAV = 'app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java'
CLOCK = 'app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java'
GRADLE = 'app/build.gradle'

patch(NAV, [
    # 1) 类注释：补 m84 协议实证
    (""" * 12s 无更新即视为导航结束（active() 转 false，时钟自动恢复）；解析全部容错，
 * 键缺失/类型不对只留空字段，绝不让广播把桌面炸掉。
 */""",
     """ * m84：KEY_TYPE=60073 是**红绿灯分片**（trafficLightStatus 1红/2黄/4绿、
 * redLightCountDownSeconds 统一倒计时初值、greenLightLastSecond 绿灯总时长）；
 * 10001 分片顶层直发 routeRemainTrafficLightNum。读秒按「一次初值 + 本地
 * 时钟递减」实现，见 countdownSeconds()（对齐格律桌面 v0.34 的 Wb）。
 *
 * 12s 无更新即视为导航结束（active() 转 false，时钟自动恢复）；解析全部容错，
 * 键缺失/类型不对只留空字段，绝不让广播把桌面炸掉。
 */"""),
    # 2) NavState 字段
    ("""        /** m71：红绿灯倒计时（秒，-1 = 无数据）——TMC JSON 的
         *  greenLightLastSecond / redLightCountDownSeconds。 */
        public final int greenSec, redSec;
""",
     """        /** m71：红绿灯倒计时（秒，-1 = 无数据）——TMC JSON 的
         *  greenLightLastSecond / redLightCountDownSeconds。 */
        public final int greenSec, redSec;
        /** m84：灯态（0 无 / 1 红 / 2 黄 / 3 绿）、读秒初值与到达时刻。
         *  高德只在灯态开始时给一次初值，之后由本地时钟逐秒递减。 */
        public final int lightStatus, lightSec;
        public final long lightAt;
"""),
    # 3) 构造签名 + 赋值
    ("""                 int limitSpeed, int lights, int greenSec, int redSec) {""",
     """                 int limitSpeed, int lights, int greenSec, int redSec,
                 int lightStatus, int lightSec, long lightAt) {"""),
    ("""            this.greenSec = greenSec;
            this.redSec = redSec;
        }""",
     """            this.greenSec = greenSec;
            this.redSec = redSec;
            this.lightStatus = lightStatus;
            this.lightSec = lightSec;
            this.lightAt = lightAt;
        }"""),
    # 4) sameContent
    ("""                    && limitSpeed == o.limitSpeed && lights == o.lights
                    && greenSec == o.greenSec && redSec == o.redSec;""",
     """                    && limitSpeed == o.limitSpeed && lights == o.lights
                    && greenSec == o.greenSec && redSec == o.redSec
                    && lightStatus == o.lightStatus && lightSec == o.lightSec;"""),
    # 5) 初始状态
    ("""    private static volatile NavState sState = new NavState(
            0L, null, -1, "", "", "", "", "", 0, 0, -1, -1, -1);""",
     """    private static volatile NavState sState = new NavState(
            0L, null, -1, "", "", "", "", "", 0, 0, -1, -1, -1, 0, -1, 0L);"""),
    # 6) 新增静态查询
    ("""    public static NavState state() {
        return sState;
    }
""",
     """    public static NavState state() {
        return sState;
    }

    /** m84：灯态（0 无 / 1 红 / 2 黄 / 3 绿）；与 countdownSeconds() 配套。 */
    public static int lightStatus() {
        return sState.lightStatus;
    }

    /**
     * m84：本地读秒——广播只给一次初值，按到达时刻逐秒递减。
     *
     * 与格律桌面 v0.34 的 Wb.onDraw 同口径：超过「初值 + 5s」仍没有
     * 新广播就返回 -1，圈退回中性限速环，不再显示任何数字（不造假值）。
     * 心跳同值广播不重置基准，所以 15s 才刷一次的高德也能连续计数。
     */
    public static int countdownSeconds() {
        NavState s = sState;
        if (s.lightStatus <= 0 || s.lightSec < 0) return -1;
        long elapsed = SystemClock.elapsedRealtime() - s.lightAt;
        if (elapsed < 0L) elapsed = 0L;
        if (elapsed > (s.lightSec + 5L) * 1000L) return -1;
        long left = s.lightSec - elapsed / 1000L;
        if (left < 0L) left = 0L;
        return (int) left;
    }
"""),
    # 7) apply() 读秒解析整块
    ("""        int lights = old.lights;
        int greenSec = old.greenSec, redSec = old.redSec;
        String tmc = intent.getStringExtra("EXTRA_TMC_SEGMENT");
        if (tmc != null && tmc.length() > 0) {
            try {
                JSONObject json = new JSONObject(tmc.trim());
                lights = json.optInt("routeRemainTrafficLightNum", lights);
                // m71：红绿灯倒计时（出灯数据源）
                greenSec = json.optInt("greenLightLastSecond", greenSec);
                redSec = json.optInt("redLightCountDownSeconds", redSec);
            } catch (Throwable notObject) {
                try {
                    JSONArray arr = new JSONArray(tmc.trim());
                    lights = arr.length();
                } catch (Throwable ignored) {
                }
            }
        } else if (hasAny(intent, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM")) {
            lights = intOr(intent, old.lights, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                    "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM");
        }
        // m71：红绿灯倒计时的独立 extra 直读（部分高德版本不打包进 TMC JSON）
        if (redSec < 0) {
            redSec = anyInt(intent, -1, "redLightCountDownSeconds",
                    "RED_LIGHT_COUNTDOWN_SECONDS");
        }
        if (greenSec < 0) {
            greenSec = anyInt(intent, -1, "greenLightLastSecond",
                    "GREEN_LIGHT_LAST_SECOND");
        }
""",
     """        int lights = old.lights;
        int greenSec = old.greenSec, redSec = old.redSec;
        int lightStatus = old.lightStatus, lightSec = old.lightSec;
        long lightAt = old.lightAt;
        // m84：10001 分片把「还有 N 个红绿灯」放在**顶层 extra**，旧实现
        // 只在 EXTRA_TMC_SEGMENT 的 JSON 里找，真车上永远拿不到。
        if (hasAny(intent, "routeRemainTrafficLightNum")) {
            int n = anyInt(intent, lights, "routeRemainTrafficLightNum");
            if (n >= 0) lights = n;
        }
        String tmc = intent.getStringExtra("EXTRA_TMC_SEGMENT");
        if (tmc != null && tmc.length() > 0) {
            try {
                JSONObject json = new JSONObject(tmc.trim());
                lights = json.optInt("routeRemainTrafficLightNum", lights);
                // m71：红绿灯倒计时（出灯数据源）
                greenSec = json.optInt("greenLightLastSecond", greenSec);
                redSec = json.optInt("redLightCountDownSeconds", redSec);
                if (json.has("trafficLightStatus")) {
                    lightStatus = normalizeLightStatus(
                            json.optInt("trafficLightStatus", 0));
                }
            } catch (Throwable notObject) {
                try {
                    JSONArray arr = new JSONArray(tmc.trim());
                    lights = arr.length();
                } catch (Throwable ignored) {
                }
            }
        } else if (hasAny(intent, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM")) {
            lights = intOr(intent, old.lights, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                    "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM");
        }
        // m84：60073 红绿灯分片是**顶层 extra**，而且每条都要读。m71 旧代码
        // 只在 redSec<0 时读一次，第一次拿到 30 之后所有 30→29→28 的后续
        // 分片全被吞掉 —— 这就是用户说的「红绿灯不会计数」的直接代码根因。
        if (hasAny(intent, "trafficLightStatus", "TRAFFIC_LIGHT_STATUS")) {
            lightStatus = normalizeLightStatus(anyInt(intent, lightStatus,
                    "trafficLightStatus", "TRAFFIC_LIGHT_STATUS"));
        }
        boolean hasRed = hasAny(intent, "redLightCountDownSeconds",
                "RED_LIGHT_COUNTDOWN_SECONDS");
        boolean hasGreen = hasAny(intent, "greenLightLastSecond",
                "GREEN_LIGHT_LAST_SECOND");
        // -2 = 本条没带这个键，-1 = 带了但明确无读秒。
        int redVal = hasRed ? anyInt(intent, -1, "redLightCountDownSeconds",
                "RED_LIGHT_COUNTDOWN_SECONDS") : -2;
        int greenVal = hasGreen ? anyInt(intent, -1, "greenLightLastSecond",
                "GREEN_LIGHT_LAST_SECOND") : -2;
        if (redVal >= 0) redSec = redVal;
        if (greenVal >= 0) greenSec = greenVal;
        if (redVal >= 0) {
            lightSec = redVal;      // 格律桌面：红绿灯共用这一个倒计时字段
        } else if (greenVal >= 0) {
            lightSec = greenVal;
        } else if (hasRed || hasGreen) {
            // 明确下发「无读秒」：清掉旧基准，圈回落中性限速环，不残留假数字。
            lightSec = -1;
            lightStatus = 0;
        }
        // 兼容不下发灯态的旧版高德：只读秒字段时按字段名判红 / 绿。
        if (lightStatus <= 0 && lightSec >= 0) {
            if (redSec > 0) lightStatus = 1;
            else if (greenSec > 0) lightStatus = 3;
        }
        // m84：与格律 Wb.a(II)V 同口径——只有「灯态或初值变了」才重置
        // 本地计时基准；心跳同值广播不重置，读秒继续按本地时钟走。
        if (lightStatus != old.lightStatus || lightSec != old.lightSec) {
            lightAt = SystemClock.elapsedRealtime();
        }
"""),
    # 8) 新状态构造 + 日志
    ("""        sState = new NavState(at, icon, turn,
                seg, next, cur, route, eta, curSpeed, limit, lights, greenSec, redSec);""",
     """        sState = new NavState(at, icon, turn,
                seg, next, cur, route, eta, curSpeed, limit, lights, greenSec, redSec,
                lightStatus, lightSec, lightAt);"""),
    ("""                        + " lights=" + lights + " turn=" + turn
                        + " icon=" + (icon != null));""",
     """                        + " lights=" + lights + " turn=" + turn
                        + " light=" + lightStatus + "/" + lightSec
                        + " icon=" + (icon != null));"""),
    # 8b) 旧注释：60073 不再是「无关分片」
    ("""        // GPS 定位 / 状态类同 action 广播（KEY_TYPE 10019、12205、60073 等），""",
     """        // GPS 定位 / 状态类同 action 广播（KEY_TYPE 10019、12205 等；
        // 60073 是 m84 实证的红绿灯分片，已纳入 hasNavPayload），"""),
    # 9) hasNavPayload 增加红绿灯字段
    ("""                "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM", "REMAIN_TRAFFIC_LIGHT_NUM",
                "EXTRA_TMC_SEGMENT");""",
     """                "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM", "REMAIN_TRAFFIC_LIGHT_NUM",
                "routeRemainTrafficLightNum", "EXTRA_TMC_SEGMENT",
                "trafficLightStatus", "TRAFFIC_LIGHT_STATUS",
                "redLightCountDownSeconds", "RED_LIGHT_COUNTDOWN_SECONDS",
                "greenLightLastSecond", "GREEN_LIGHT_LAST_SECOND");"""),
    # 10) 灯态归一化
    ("""    /** m63：键组里任一键存在即真（区分「没带」与「带了空值」）。 */""",
     """    /** m84：格律桌面 Wb.a(II)V 的原始 trafficLightStatus 归一化：
     *  1 = 红、4 = 绿、其它正数 = 黄 / 过渡、<=0 = 无灯。 */
    private static int normalizeLightStatus(int raw) {
        if (raw <= 0) return 0;
        if (raw == 1) return 1;
        if (raw == 4) return 3;
        return 2;
    }

    /** m63：键组里任一键存在即真（区分「没带」与「带了空值」）。 */"""),
])

patch(CLOCK, [
    # 1) Paint 字段
    ("""            pNavRingRed, pNavRingGreen, pNavGlowRed, pNavGlowGreen,
            pNavDiscRed, pNavDiscGreen, pNavRingSpeedNight, pNavRingSpeedDay;""",
     """            pNavRingRed, pNavRingGreen, pNavRingYellow,
            pNavGlowRed, pNavGlowGreen, pNavGlowYellow,
            pNavDiscRed, pNavDiscGreen, pNavDiscYellow,
            pNavRingSpeedNight, pNavRingSpeedDay;"""),
    # 2) 构造期黄色 Paint
    ("""        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
""",
     """        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
        // m84：黄灯态（格律 0xFFF6C02B）。三色盘 Paint 全部构造期定型，
        // 运行期只按灯态选对象，不改颜色、不分配。
        pNavRingYellow = ringPaint(c, 0xFFF6C02B);
        pNavGlowYellow = glowPaint(c, 0xFFF6C02B);
        pNavDiscYellow = discPaint(c, 0xFFF6C02B);
"""),
    # 3) 注释
    ("""     * 红绿灯读秒（redSec / greenSec）优先占据右上角大圈；真车高德并不
     * 下发读秒，此时只画中性细环 + 限速 / 车速数字，不再画成红灯读秒圈，
     * 不丢信息、也不造假值。
     */""",
     """     * 红绿灯读秒优先占据右上角大圈；m84 起读的是 NavCardStore 的
     * 「一次初值 + 本地时钟递减」countdownSeconds()，并在读秒期间 250ms
     * 自刷新，数字会逐秒跳动（对齐格律桌面 v0.34 的 Wb）。无读秒 / 数据
     * 过期时仍回落到中性细环 + 限速数字（m83 口径），不造假值。
     */"""),
    # 4) 圈逻辑
    ("""        boolean red = s.redSec > 0;
        boolean green = !red && s.greenSec > 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = red ? s.redSec : (green ? s.greenSec : limit);
        if (num > 0) {
            if (red || green) {
                // 只有真拿到红 / 绿灯读秒才画灯态圆盘、发光与彩环。
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavDiscGreen : pNavDiscRed);
                cv.drawCircle(ringCx, ringCy, ringR * 0.88f,
                        green ? pNavGlowGreen : pNavGlowRed);
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavRingGreen : pNavRingRed);
            } else {
                // m83：无读秒 = 限速 / 车速，只留一圈中性细环，不伪装成红绿灯。
                cv.drawCircle(ringCx, ringCy, ringR,
                        night ? pNavRingSpeedNight : pNavRingSpeedDay);
            }
            drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.05f);
        }
""",
     """        // m84：灯态 + 本地倒计时（高德给一次初值，本地逐秒递减；
        // 初值 + 5s 内没有新广播就返回 -1，不显示假读秒）。
        int light = NavCardStore.lightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean counting = light > 0 && cd >= 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = counting ? cd : limit;
        if (counting || num > 0) {
            if (counting) {
                boolean green = light == 3;
                boolean yellow = light == 2;
                // 只有真拿到灯态 + 有效读秒才画彩色圆盘、发光与彩环。
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavDiscGreen : (yellow ? pNavDiscYellow : pNavDiscRed));
                cv.drawCircle(ringCx, ringCy, ringR * 0.88f,
                        green ? pNavGlowGreen : (yellow ? pNavGlowYellow : pNavGlowRed));
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavRingGreen : (yellow ? pNavRingYellow : pNavRingRed));
            } else {
                // m83：无读秒 = 限速 / 车速，只留一圈中性细环，不伪装成红绿灯。
                cv.drawCircle(ringCx, ringCy, ringR,
                        night ? pNavRingSpeedNight : pNavRingSpeedDay);
            }
            if (num > 0) drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.05f);
        }
"""),
    # 5) 自刷新（drawNavCard 末尾）
    ("""        String eta = s.eta;
        if (eta.length() > 0) {
            float etaW = pNavDim.measureText(eta);
            cv.drawText(Ui.ellipsize(pNavDim, eta, Math.max(1f, colR - colL)),
                    colR - Math.min(etaW, colR - colL), baseB, pNavDim);
        }
    }
""",
     """        String eta = s.eta;
        if (eta.length() > 0) {
            float etaW = pNavDim.measureText(eta);
            cv.drawText(Ui.ellipsize(pNavDim, eta, Math.max(1f, colR - colL)),
                    colR - Math.min(etaW, colR - colL), baseB, pNavDim);
        }

        // m84：读秒期间自刷新（格律 Wb 用 250ms）。ClockWidget 的 onTick
        // 是分钟级，导航卡模式下不会重绘，本地倒计时再准也看不见。
        // 只在有效读秒时排队，超时后 countdownSeconds() 返回 -1 自动停。
        if (counting) postInvalidateDelayed(250L);
    }
"""),
])

patch(GRADLE, [
    ('        versionCode 77\n        versionName "0.4.0-m83"',
     '        versionCode 78\n        versionName "0.4.0-m84"'),
])

print('m84 apply done')
