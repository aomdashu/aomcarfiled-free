package cn.aomcarfiled.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.RuntimeLog;

/**
 * 开机广播 → 有限启动窗口。
 *
 * m236 起不再要求「必须先被设为默认桌面」才动手 —— 这是实测出来的结论：
 * 车机上默认桌面关联会被 ROM 在重启后还原成别的桌面，而我们恰恰要在那种时候
 * 把自己弹回来让用户重新选。原来的 isDefaultHome() 门控在这台车上等于永久放弃。
 * 代价是「没被选过也会在开机时出现一次」，用有限窗口（15s / 最多 3 次）兜住，
 * 并且每次开机只覆盖第一个真正需要它的时机。
 *
 * 另一个 m236 结论来自嘟嘟桌面 PRO 的反编译：它把 BOOT_COMPLETED、
 * QUICKBOOT_POWERON、USER_PRESENT、SCREEN_ON、POWER_CONNECTED 等一长串广播
 * 全挂在一个不看 action 的接收器上。车机 ROM 常常不发 BOOT_COMPLETED（快启、
 * 休眠唤醒、直接进桌面），只认标准开机广播就永远等不到。这里照它的思路扩展
 * 时机，但保留我们自己的两条纪律：只在本轮开机第一次真正拉起、成功过就不再抢。
 *
 * 窗口仍交给 BootGuardService（GuardPolicy 决定何时收队），这里绝不自己循环重试
 * —— onReceive 里做长活本来就会被系统掐掉。
 */
public final class BootReceiver extends BroadcastReceiver {

    /** 标准开机。命中它就算「新一轮开机」开始。 */
    private static final String ACTION_QUICKBOOT = "android.intent.action.QUICKBOOT_POWERON";

    /*
     * 唤醒类时机：车机快启 / 休眠唤醒后 ROM 往往只发这些，不发 BOOT_COMPLETED。
     * 它们只在「本轮开机还没成功过」时才有意义，具体判断在 onReceive 里做。
     */
    private static final String[] WAKE_ACTIONS = {
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_POWER_CONNECTED,
    };

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(a) || ACTION_QUICKBOOT.equals(a);
        boolean wake = false;
        if (!boot && a != null) {
            for (String w : WAKE_ACTIONS) {
                if (w.equals(a)) {
                    wake = true;
                    break;
                }
            }
        }
        if (!boot && !wake) return;

        String bootId = currentBootId(c);
        boolean autoStart = Prefs.bootAutoStart(c);

        // 诊断日志先行：车机上「没自启」只能靠这份记录判断到底卡在哪一环。
        RuntimeLog.event("boot", "rx action=" + a + " boot=" + bootId
                + " auto=" + autoStart + " default=" + GlobalActions.isDefaultHome(c)
                + " round=" + Prefs.guardRoundCount(c, bootId)
                + " won=" + Prefs.guardWonThisBoot(c, bootId));

        if (boot) {
            // 用户关闭后连开机宽限期也不新建，避免稍后的onPause重新发起守护。
            if (!autoStart) {
                BootGuardService.stop(c);
                return;
            }

            // 记下开机时刻：被抢回复检只认开机后 DISPLACED_GRACE_MS 内的 onPause
            Prefs.stampBootAt(c);
            // 新的一轮开机重新给机会：上一轮开机的连续失败不背到这一轮
            Prefs.resetGuardStreak(c);

            /*
             * m236：本轮开机已经成功过就不再抢。
             *
             * 标准的 BOOT_COMPLETED 一次开机只来一条，但车机上 QUICKBOOT_POWERON
             * 可能被 ROM / 第三方车机管家重复发，实测连发两次就会把已经稳定的
             * 桌面又推一遍（观感=桌面反复跳）。自动任务登记必须在上面照常做，
             * 只有「抢前台」这一步按 won 收手。
             */
            if (Prefs.guardWonThisBoot(c, bootId)) return;
            if (Prefs.guardRoundCount(c, bootId) >= GUARD_ROUND_LIMIT) return;
        } else {
            /*
             * m654：唤醒类时机也要补一次无障碍自愈。车机快启/休眠唤醒常常只发
             * SCREEN_ON/USER_PRESENT/POWER_CONNECTED、不发 BOOT_COMPLETED，原来只在
             * boot 分支调 tryHeal，唤醒路径就错过。受同一开关门控；tryHeal 自带冷却。
             */
            if (Prefs.accessibilityAutoHeal(c)) {
                // accessibility heal removed
            }
            /*
             * 唤醒类时机：只做补拉，不登记自动任务、不动开机时刻。
             * 关掉自启动、没开过桌面（体检没过）、本轮已经成功过、或这一轮
             * 已经把次数用完 —— 都不再打扰用户。
             */
            if (!autoStart) return;
            if (Prefs.guardWonThisBoot(c, bootId)) return;
            if (Prefs.guardRoundCount(c, bootId) >= GUARD_ROUND_LIMIT) return;
        }

        /*
         * m237：先自己直接把桌面拉起来，不依赖 Service。
         *
         * 实测 API28 从 Receiver 里 startService 会被系统拒绝 ——
         * `Background start not allowed: service Intent { cmp=…/BootGuardService }`。
         * 于是「窗口」链路在 Android 8+ 从未真正运行，m236 那次改造等于无效。
         * 嘟嘟桌面 PRO 的做法就是 Receiver 里直接 PendingIntent.send()，
         * 这里改为同一条路：这里先拉一次（主路径），Service 只在能起来时补做
         * 「API23 车机多试几次」的增强（次路径，失败不影响主路径）。
         */
        boolean launched = BootGuardService.launchNow(c, 1);

        /*
         * 原来这里是 isDefaultHome 门控，不满足就直接 SKIPPED 返回。
         * m236 改成只记录不拦截：车机上默认桌面会被 ROM 还原，恰恰需要我们把
         * 自己弹回来让用户重选。真正的节制靠上面的自动任务登记 + 有限窗口。
         *
         * m237：直接拉起成功就不再开窗口 —— 否则窗口的第一个 tick 会在
         * HomeActivity.onResume 写下「本轮已成功」之前再拉一次，观感就是桌面跳两下。
         * 只有 PendingIntent 抛异常（旧系统/被限制）时才交给窗口重试。
         */
        if (!launched) BootGuardService.start(c);
    }

    /**
     * 一次开机内最多为守护窗口付出几轮。窗口本身最多拉起 3 次，这里限制的是
     * 「被唤醒事件反复激活窗口」的次数，防止车机频繁插拔电源时一直抢前台。
     */
    private static final int GUARD_ROUND_LIMIT = 3;

    public static String currentBootId(Context c) {
        // m236：统一走 BootTaskRunner.public bootId()，避免与本类各写一份实现
        // 在快启场景（boot_count 不变、只有内核 id 变）下判断分叉。
        return "boot_" + (android.os.SystemClock.elapsedRealtime() > 0 ? String.valueOf(System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) : "0");
    }
}
