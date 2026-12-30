import cn.aomcarfiled.svc.GuardPolicy;

/**
 * 开机守护决策（svc/GuardPolicy）的用例 —— M5.5 ⑥ 的第 2 套。
 *
 * GuardPolicy 是纯 Java（import android 一行都没有），所以能在 JDK 上直跑。
 * 这里钉死的是 M5.5 验收的三个语义：窗口到期即停、重试有上限、用户取消最高优先。
 * 判定规则一改，先跑 bash tools/checks/run.sh。
 */
public final class GuardPolicyCheck {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        // 用户取消最高优先：即使已经成功到过前台，userLeft 一票否决
        report(GuardPolicy.decide(0, 0, false, true) == GuardPolicy.Outcome.CANCELLED,
                "用户取消优先于一切（还没成功）", "CANCELLED");
        report(GuardPolicy.decide(0, 0, true, true) == GuardPolicy.Outcome.CANCELLED,
                "用户取消优先于已成功", "CANCELLED");

        // 成功即收队
        report(GuardPolicy.decide(0, 0, true, false) == GuardPolicy.Outcome.WON,
                "到过前台立即 WON", "WON");

        // 拉起节拍：0s / 4s / 8s
        report(GuardPolicy.decide(0, 0, false, false) == GuardPolicy.Outcome.LAUNCH,
                "第 1 次拉起在窗口起点", "LAUNCH");
        report(GuardPolicy.decide(GuardPolicy.attemptAt(1) - 1, 1, false, false)
                        == GuardPolicy.Outcome.WAIT,
                "第 2 次拉起前是 WAIT", "WAIT");
        report(GuardPolicy.decide(GuardPolicy.attemptAt(1), 1, false, false)
                        == GuardPolicy.Outcome.LAUNCH,
                "第 2 次拉起按点触发", "LAUNCH");
        report(GuardPolicy.decide(GuardPolicy.attemptAt(2), 2, false, false)
                        == GuardPolicy.Outcome.LAUNCH,
                "第 3 次拉起按点触发", "LAUNCH");

        // 重试上限：3 次用完只能等窗口到期
        report(GuardPolicy.decide(GuardPolicy.attemptAt(2) + 1, 3, false, false)
                        == GuardPolicy.Outcome.WAIT,
                "次数用尽不再拉起", "WAIT");
        report(GuardPolicy.decide(GuardPolicy.WINDOW_MS, 3, false, false)
                        == GuardPolicy.Outcome.GAVE_UP,
                "窗口到期 GAVE_UP", "GAVE_UP");
        report(GuardPolicy.decide(GuardPolicy.WINDOW_MS - 1, 3, false, false)
                        == GuardPolicy.Outcome.WAIT,
                "到期前一刻、次数已用尽：还没到终态", "WAIT");

        // 常量自洽：最后一次拉起之后要留出观察时间，不能窗口比尝试先结束
        report(GuardPolicy.WINDOW_MS >= GuardPolicy.attemptAt(GuardPolicy.MAX_ATTEMPTS - 1)
                        + GuardPolicy.RETRY_DELAY_MS,
                "窗口给最后一次拉起留了观察期",
                "WINDOW_MS=" + GuardPolicy.WINDOW_MS
                        + " >= last+retry=" + (GuardPolicy.attemptAt(GuardPolicy.MAX_ATTEMPTS - 1)
                        + GuardPolicy.RETRY_DELAY_MS));

        // ---- UI85：开机标识口径 / 贴位事件保留 / 主地图优先 ----
        report("kernel:abc".equals(GuardPolicy.bootId("  abc  ", "61")),
                "内核 boot_id 优先于 boot_count 且去空白", "kernel:abc");
        report("count:61".equals(GuardPolicy.bootId(null, "61")),
                "无内核标识时退回 boot_count", "count:61");
        report("count:61".equals(GuardPolicy.bootId("  ", " 61 ")),
                "空白内核标识不占位", "count:61");
        report("".equals(GuardPolicy.bootId(null, null)),
                "两者都没有时返回空串（宁可不补发）", "");
        report(GuardPolicy.bootId("k1", "61").equals(GuardPolicy.bootId("k1", "99")),
                "boot_count 变化不影响同一轮内核开机的判重", "kernel:k1");
        report(GuardPolicy.keepBootMapPending(false, 0L, 120000L),
                "程序性抢占在窗口起点保留 pending", "true");
        report(GuardPolicy.keepBootMapPending(false, 120000L, 120000L),
                "窗口边界仍保留 pending", "true");
        report(!GuardPolicy.keepBootMapPending(true, 10L, 120000L),
                "用户主动离开立即作废", "false");
        report(!GuardPolicy.keepBootMapPending(false, 120001L, 120000L),
                "窗口过期不再保留", "false");
        report(!GuardPolicy.keepBootMapPending(false, -1L, 120000L),
                "事件时间来自未来（校时回拨）不保留", "false");
        report(GuardPolicy.preferMainMap("com.autonavi.amapauto")
                        && !GuardPolicy.preferMainMap("com.baidu.naviauto")
                        && !GuardPolicy.preferMainMap(null),
                "只对高德车机版启用主地图直连", "true/false/false");

        System.out.println("SUMMARY guard_policy " + pass + " " + fail);
        System.out.println("守护决策检查：" + pass + " 通过 / " + fail + " 失败");
        if (fail > 0) System.exit(1);
    }

    private static void report(boolean ok, String name, String expect) {
        if (ok) {
            pass++;
            System.out.println("PASS  " + name + "  [" + expect + "]");
        } else {
            fail++;
            System.out.println("FAIL  " + name + "  需要 " + expect);
        }
    }
}
