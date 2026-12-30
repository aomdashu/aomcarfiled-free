import cn.aomcarfiled.data.NavLightPolicy;

/**
 * m106：红绿灯读秒的「2s 相位补偿 + 2s 主动重取」纯函数断言。
 * 不依赖 Android、不读全局状态，离线直跑即可复现 8 帧连拍口径（广播 20 / 高德 18）。
 */
public class NavLightPolicyCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        check("相位2s宽限1.5s重取2s",
                NavLightPolicy.LAG_MS == 2000L
                        && NavLightPolicy.GRACE_MS == 1500L
                        && NavLightPolicy.REFRESH_MS == 2000L);
        check("重取命令12404查询导航状态1",
                NavLightPolicy.QUERY_TYPE == 12404 && NavLightPolicy.QUERY_STATE == 1);

        // m499 同屏实证：广播 20 / 高德浮窗 22 → 桌面必须显示 22（加 2s）。
        check("广播20到桌面对齐高德浮窗22",
                NavLightPolicy.countdownAt(1, 20, 0L) == 22
                        && NavLightPolicy.countdownAt(3, 20, 0L) == 22);
        check("同秒内保持22",
                NavLightPolicy.countdownAt(1, 20, 900L) == 22
                        && NavLightPolicy.countdownAt(1, 20, 999L) == 22);
        check("下一整秒变21再下一秒20",
                NavLightPolicy.countdownAt(1, 20, 1000L) == 21
                        && NavLightPolicy.countdownAt(1, 20, 2000L) == 20);

        check("30秒逐秒递减",
                NavLightPolicy.countdownAt(1, 30, 0L) == 32
                        && NavLightPolicy.countdownAt(1, 30, 1000L) == 31
                        && NavLightPolicy.countdownAt(1, 30, 2000L) == 30
                        && NavLightPolicy.countdownAt(1, 30, 29000L) == 3);
        boolean monotone = true;
        int prev = NavLightPolicy.countdownAt(1, 30, 0L);
        for (long ms = 250L; ms <= 32000L; ms += 250L) {
            int cur = NavLightPolicy.countdownAt(1, 30, ms);
            if (cur > prev || prev - cur > 1) monotone = false;
            prev = cur;
        }
        check("全时间线单调不跳变", monotone);

        // m499 加 2s：sec=30 读到 0 在 32000ms，33501ms 之后回落。
        check("读完0后1.5s回落中性环",
                NavLightPolicy.countdownAt(1, 30, 32000L) == 0
                        && NavLightPolicy.countdownAt(1, 30, 33500L) == 0
                        && NavLightPolicy.countdownAt(1, 30, 33501L) == -1);
        check("无灯态无读秒与负elapsed安全",
                NavLightPolicy.countdownAt(0, 30, 0L) == -1
                        && NavLightPolicy.countdownAt(1, -1, 0L) == -1
                        && NavLightPolicy.countdownAt(1, 30, -500L) == 32);

        // m676：巡航三灯位与高德浮窗同源同相位，不加 2s。实测同帧双方 countDown=12 → 显示 12。
        check("m676 三灯位无补偿读秒与高德同拍",
                NavLightPolicy.countdownAtNoLag(1, 12, 0L) == 12
                        && NavLightPolicy.countdownAtNoLag(1, 12, 1000L) == 11
                        && NavLightPolicy.countdownAtNoLag(1, 12, 11000L) == 1
                        && NavLightPolicy.countdownAtNoLag(1, 12, 12000L) == 0);
        check("m676 三灯位过期回落+可见性",
                NavLightPolicy.countdownAtNoLag(1, 12, 13501L) == -1
                        && NavLightPolicy.visibleStatusNoLag(1, 12, 0L) == 1
                        && NavLightPolicy.visibleStatusNoLag(1, 12, 13501L) == 0);

        check("重绘等待对齐整秒边界",
                NavLightPolicy.nextTickAt(1, 30, 0L) == 1000L
                        && NavLightPolicy.nextTickAt(1, 30, 950L) == 50L
                        && NavLightPolicy.nextTickAt(1, 30, 1500L) == 500L
                        && NavLightPolicy.nextTickAt(1, 30, 1000L) == 1000L);
        check("过期与无效态不再排队重绘",
                NavLightPolicy.nextTickAt(1, 30, 33501L) == -1L
                        && NavLightPolicy.nextTickAt(0, 30, 0L) == -1L
                        && NavLightPolicy.nextTickAt(1, -1, 0L) == -1L);

        check("2s重取到点才发不过量",
                !NavLightPolicy.refreshDue(-1L)
                        && !NavLightPolicy.refreshDue(1999L)
                        && NavLightPolicy.refreshDue(2000L)
                        && NavLightPolicy.refreshDue(5000L));
        check("负elapsed归一不再加减补偿",
                NavLightPolicy.effectiveElapsed(-500L) == 0L
                        && NavLightPolicy.effectiveElapsed(0L) == 0L
                        && NavLightPolicy.effectiveElapsed(250L) == 250L);
        check("大初值不溢出不提前回落",
                NavLightPolicy.countdownAt(1, 300, 0L) == 302
                        && NavLightPolicy.countdownAt(1, 300, 302000L) == 0
                        && NavLightPolicy.countdownAt(1, 300, 303501L) == -1);

        // ---- m108：黄灯保底（实机 6 场景注入复现的三条丢失路径）----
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
        check("黄灯同样加2s且保底续命",
                NavLightPolicy.countdownAt(2, 3, 0L) == 5
                        && NavLightPolicy.countdownAt(2, 3, 2501L) == 3
                        && NavLightPolicy.visibleStatus(2, 3, 5000L) == 2
                        && NavLightPolicy.visibleStatus(2, 3, 6500L) == 2
                        && NavLightPolicy.visibleStatus(2, 3, 6501L) == 0);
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
        check("黄灯也加2s（m499起统一）",
                NavLightPolicy.countdownAt(2, 4, 0L) == 6
                        && NavLightPolicy.countdownAt(2, 4, 1000L) == 5
                        && NavLightPolicy.countdownAt(2, 3, 0L) == 5
                        && NavLightPolicy.visibleStatus(2, 4, 0L) == 2);
        check("红绿黄统一加2s补偿",
                NavLightPolicy.countdownAt(1, 20, 0L) == 22
                        && NavLightPolicy.countdownAt(3, 20, 0L) == 22
                        && NavLightPolicy.lagFor(2) == NavLightPolicy.LAG_MS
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
                        && NavLightPolicy.RING_BLANK == -2);
        boolean holdMono = true;
        long prevHold = NavLightPolicy.yellowHoldRemaining(0L);
        for (long ms = 100L; ms <= 4000L; ms += 100L) {
            long cur = NavLightPolicy.yellowHoldRemaining(ms);
            if (cur > prevHold) holdMono = false;
            prevHold = cur;
        }
        check("保底剩余全时间线不回升", holdMono);

        System.out.println("SUMMARY navlightpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
