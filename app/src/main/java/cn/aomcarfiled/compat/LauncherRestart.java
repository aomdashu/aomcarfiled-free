package cn.aomcarfiled.compat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import cn.aomcarfiled.HomeActivity;

/**
 * 彻底重启桌面进程（应用抽屉里的「重启桌面」图标）。
 *
 * 为什么不用 recreate()：用户要的是「彻底重启」，布局错乱、卡片卡死、状态粘滞
 * 这类问题只有把进程整个杀掉重来才能清干净；recreate() 只重建 Activity，
 * 进程里的 static 标志（比如 m210 的 BootMapLaunch.sConsumed）还在，治不了根。
 *
 * 为什么用 AlarmManager 而不是直接 startActivity：进程自杀之后必须有人把它
 * 拉回来。先挂一个 300ms 的系统闹钟（系统服务持有，进程死了照样响），再杀自己，
 * 闹钟到点显式拉起 HomeActivity。直接 startActivity 再 kill 会竞态——Activity 还没
 * 起来进程就没了。
 *
 * 目标机 API23 / targetSdk33：PendingIntent 从 Android 12 起必须显式声明
 * immutable 或 mutable，故按版本加 FLAG_IMMUTABLE。
 *
 * m223（2026-11-25）：修掉「重启桌面→拉高德」的多次切换/闪退。雷电9 抓到的铁证：
 * 闹钟用 CLEAR_TASK 且 FLAG_UPDATE_CURRENT，进程被杀后同一 PendingIntent 约 5s 后
 * 被再次投递（flg=0x10008000），把已经稳定的桌面 + 高德浮窗整个推倒重来
 * （closemap×4 + showmap×2）。三处修法：
 *  ① 去掉 CLEAR_TASK：HomeActivity 本来就是 singleTask，NEW_TASK|SINGLE_TOP 带到
 *     前台即可；进程都杀了，栈本来就是干净的，不需要再清一次。
 *  ② FLAG_CANCEL_CURRENT + setExact：同一求情闹钟不再残留/重复对齐。
 *  ③ HomeActivity.onCreate 调 cancelPending() 兜底，把可能残留的旧闹钟取消掉。
 */
public final class LauncherRestart {
    /** 重启闹钟的请求码；cancelPending 用它重建同一个 PendingIntent 来取消。 */
    private static final int RESTART_REQ = 0x4c52;

    private LauncherRestart() { }

    /** 返回 true 表示已受理（调用方据此消费这次点击）。 */
    public static boolean restart(Context c) {
        if (c == null) return false;
        final Context app = c.getApplicationContext();
        android.util.Log.i("leghome.LauncherRestart", "restart requested (kill + relaunch)");
        Toast.makeText(c, "正在重启桌面…", Toast.LENGTH_SHORT).show();
        // 留一帧给 Toast 上屏，也让点击态先落下去，避免「点了没反应」的观感。
        new Handler(Looper.getMainLooper()).postDelayed(() -> killAndRelaunch(app), 180L);
        return true;
    }

    private static void killAndRelaunch(Context app) {
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        try {
            Intent i = new Intent(app, HomeActivity.class);
            /*
             * m382：必须是 NEW_TASK | CLEAR_TOP | SINGLE_TOP。
             *
             * <h4>用户报的「重启桌面后负一屏/应用页依旧遮挡」的根因</h4>
             *
             * m223 当年去掉 CLEAR_TASK 时的注释写着「进程都杀了，栈本来就是干净的」——
             * **这个前提是错的**。Activity 记录存在 system_server 里，进程死亡不会
             * 清栈。实测（root 后 kill -9 + dumpsys）：
             *
             *   杀进程后任务栈：[GardenActivity, HomeActivity]   ← Garden 还在！
             *
             * 而原来的 NEW_TASK | SINGLE_TOP 对 singleTask 的 HomeActivity 只做
             * 「deliver 到已存在实例」，**叠在它上面的页面不会自动关掉**。于是桌面
             * 起来了，负一屏/应用页那层还压在上面 —— 用户看到的就是「遮挡，需要滑出」。
             *
             * CLEAR_TOP 让 HomeActivity 之上的所有 Activity 全部结束，并**复用**已有
             * 实例（实测 ActivityRecord 不变：c18fd65）。这一点很关键：
             *
             *   · NEW_TASK|SINGLE_TOP             → 实例复用，但上层不清   （旧行为，遮挡）
             *   · NEW_TASK|CLEAR_TASK             → 上层清了，但**换新实例**（m223 的坑：
             *                                        桌面被推倒重建、高德浮窗跟着重来）
             *   · NEW_TASK|CLEAR_TOP|SINGLE_TOP   → 上层清了 + 实例复用   （本行，两者兼得）
             *
             * <h4>为什么还留 SINGLE_TOP</h4>
             *
             * HomeActivity 是 singleTask，栈顶复用本已隐含；显式写上是为了让意图在
             * 代码里可读 —— 万一以后改了 launchMode，这条拉起仍不会重建。
             */
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            // m223③：CANCEL_CURRENT 先撤掉同请求码可能残留的旧闹钟，再挂新的。
            int flags = PendingIntent.FLAG_CANCEL_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(app, RESTART_REQ, i, flags);
            if (am != null) {
                // setExact 而非 set：不给系统对齐窗口，避免被延迟到 5s 后再投。
                if (Build.VERSION.SDK_INT >= 23) {
                    am.setExact(AlarmManager.RTC, System.currentTimeMillis() + 320L, pi);
                } else {
                    am.set(AlarmManager.RTC, System.currentTimeMillis() + 320L, pi);
                }
            }
        } catch (Throwable ignore) {
            // 闹钟挂不上就不能自杀，否则桌面再也起不来；直接放弃这次重启。
            return;
        }
        try {
            android.os.Process.killProcess(android.os.Process.myPid());
        } catch (Throwable ignore) {
        }
        System.exit(0);
    }

    /**
     * m223③：桌面起来后取消可能残留的重启闹钟。
     *
     * 正常路径下闹钟响过一次就消费掉了；但雷电9 实测同一 PendingIntent 会在约 5s 后
     * 再投一次（CLEAR_TASK 推倒桌面）。这里在 onCreate 兜底 cancel，同请求码重建
     * PendingIntent（FLAG_UPDATE_CURRENT 用于"取到同一个"），把残留一并撤掉。
     * 注意：必须在闹钟已经把桌面拉起来之后调，不能在 killAndRelaunch 之前调，
     * 否则会把刚挂的闹钟也取消掉、桌面再也起不来。
     */
    public static void cancelPending(Context c) {
        if (c == null) return;
        try {
            Intent i = new Intent(c, HomeActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(c, RESTART_REQ, i, flags);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi);
        } catch (Throwable ignore) {
        }
    }
}
