import cn.aomcarfiled.data.MediaTransportPolicy;

/**
 * m126：播放下发失败后的分支判定。
 *
 * 桌面 MusicControls 与负一屏 GardenMusicCard / GardenView 三处入口共用
 * MediaWidget.transportOrLaunch，而它的分支来自这个纯函数。这里把三条分支
 * 钉死，避免以后某处改动又把「没会话点播放」变成静默失败。
 */
public class MediaTransportPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        int H = MediaTransportPolicy.HANDLED;
        int S = MediaTransportPolicy.LAUNCH_SOURCE;
        int M = MediaTransportPolicy.LAUNCH_MUSIC;
        String pkg = "com.netease.cloudmusic.iot";

        // ---- 分支 1：下发成功 ----
        check("下发成功即收手（有会话）", MediaTransportPolicy.fallback(true, true, pkg) == H);
        check("下发成功即收手（无会话也不越权拉起）",
                MediaTransportPolicy.fallback(true, false, "") == H);
        check("下发成功忽略陈旧包名", MediaTransportPolicy.fallback(true, false, pkg) == H);

        // ---- 分支 2：有会话却下发失败 ----
        check("有会话下发失败 → 拉来源应用",
                MediaTransportPolicy.fallback(false, true, pkg) == S);
        check("任意包名都能拉（不写死白名单）",
                MediaTransportPolicy.fallback(false, true, "any.other.player") == S);

        // ---- 分支 3：真没会话 ----
        check("没会话 → 走音乐卡三级兜底",
                MediaTransportPolicy.fallback(false, false, "") == M);
        check("有包名但会话已失效 → 仍走三级兜底",
                MediaTransportPolicy.fallback(false, false, pkg) == M);
        check("会话在但包名为空 → 走三级兜底",
                MediaTransportPolicy.fallback(false, true, "") == M);
        check("包名为 null 不崩且走三级兜底",
                MediaTransportPolicy.fallback(false, true, null) == M);

        // ---- 常量与纯度 ----
        check("三个分支常量互不相同", H != S && S != M && H != M);
        check("分支编号稳定为 0/1/2", H == 0 && S == 1 && M == 2);
        check("同一入参多次调用结果一致（无内部状态）",
                MediaTransportPolicy.fallback(false, true, pkg) == S
                        && MediaTransportPolicy.fallback(false, true, pkg) == S
                        && MediaTransportPolicy.fallback(false, false, "") == M);

        // ---- m426 口径，m645 按用户新需求改：有会话只提示，没会话拉起音乐 ----
        /*
         * m645（用户「没有启动音乐时，点击播放没有反应」）：
         * m426 原本要求「失败一律 NOTIFY_ONLY」。但没会话时用户点播放就是
         * 「开始放」，只弹一句提示等于没反应 —— 所以拆成两档：
         *   · 有会话（播放器在，只是这条指令没进去）→ NOTIFY_ONLY，不抢前台；
         *   · 没会话 → LAUNCH_MUSIC，把音乐应用拉起来由它自己播。
         * 断言据此重写，不再用旧口径否定新需求。
         */
        check("m645 · 下发成功仍返回 HANDLED",
                MediaTransportPolicy.fallbackStay(true, false, "") == H);
        check("m645 · 下发成功且有会话仍是 HANDLED",
                MediaTransportPolicy.fallbackStay(true, true, pkg) == H);
        check("m645 · 有会话但下发失败 → 只提示，不拉来源",
                MediaTransportPolicy.fallbackStay(false, true, pkg)
                        == MediaTransportPolicy.NOTIFY_ONLY
                        && MediaTransportPolicy.fallbackStay(false, true, pkg) != S);
        // 注意 M 就是 LAUNCH_MUSIC —— 这里要断的是「等于拉起、不等于只提示」。
        check("m645 · 没会话 → 拉起音乐应用（不再是静默/只提示）",
                MediaTransportPolicy.fallbackStay(false, false, "") == M
                        && MediaTransportPolicy.fallbackStay(false, false, "")
                        != MediaTransportPolicy.NOTIFY_ONLY);
        check("m645 · LAUNCH_MUSIC(2) 与 NOTIFY_ONLY(3) 不撞号",
                MediaTransportPolicy.LAUNCH_MUSIC != MediaTransportPolicy.NOTIFY_ONLY);
        check("m426 · NOTIFY_ONLY 与三条旧分支互不相同",
                MediaTransportPolicy.NOTIFY_ONLY != H
                        && MediaTransportPolicy.NOTIFY_ONLY != S
                        && MediaTransportPolicy.NOTIFY_ONLY != M);
        /*
         * 旧 fallback 保持原样 —— 负一屏「关联音乐应用」入口仍靠它，
         * 那条路径是用户主动打开应用，不能被这次改动波及。
         */
        check("m426 · 旧 fallback 未被改动（仍会拉应用）",
                MediaTransportPolicy.fallback(false, true, pkg) == S
                        && MediaTransportPolicy.fallback(false, false, "") == M);

        System.out.println("SUMMARY mediatransportpolicy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
