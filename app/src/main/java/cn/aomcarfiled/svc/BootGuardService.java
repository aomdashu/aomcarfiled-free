package cn.aomcarfiled.svc;

import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;

import cn.aomcarfiled.HomeActivity;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.RuntimeLog;

/**
 * 开机守护的执行体：一个到点必死的有限启动窗口。
 *
 * 为什么是个 Service 而不是在 Receiver 里干完：onReceive 只有 ~10s 预算，
 * 而「拉起 → 观察 → 最多重试 2 次」的窗口要 15s。
 *
 * 为什么敢不开前台服务、不发通知：窗口最长 15s，到点 stopSelf，
 * 系统即使杀它也只是提前结束一场已经该结束的博弈（前台服务+通知那条路
 * 在这台车上是禁区，见 DEVICE.md §3.2 —— heads-up 通知会崩 SystemUI）。
 *
 * 判定全部在 GuardPolicy（纯逻辑，有 checks 用例）；本类只做三件事：
 * 按 tick 调 decide()、执行 LAUNCH、在终态写 Prefs 并自杀。
 */
public final class BootGuardService extends Service {

    /** PendingIntent 的请求码：固定值才能让同一轮开机里的多次拉起复用一个 PendingIntent。 */
    private static final int REQ_LAUNCH_HOME = 0x4c53;

    private final Handler h = new Handler();
    private long startAt;
    private int attempts;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            step();
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // startService后到真正执行前仍可能关开关，旧Intent不能重开已取消的窗口。
        if (!Prefs.bootAutoStart(this)) {
            finishDisabled();
            return START_NOT_STICKY;
        }
        /*
         * 旗标复位必须在第一次拉起之前：HomeActivity 的 onResume 只在窗口
         * 活跃期间才往 sGuardResumed 写，否则平时正常用桌面的 resume 会被
         * 误当成"守护成功"。
         */
        HomeActivity.beginGuardWindow();
        startAt = SystemClock.elapsedRealtime();
        attempts = 0;
        running = true;
        h.removeCallbacks(tick);
        h.post(tick);
        return START_NOT_STICKY;   // 被杀就到此为止 —— 有限窗口的一部分
    }

    private void step() {
        if (!running) return;
        // stopService的销毁回调可能排在本tick后；先查偏好，禁止再拉起一次桌面。
        if (!Prefs.bootAutoStart(this)) {
            finishDisabled();
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - startAt;
        GuardPolicy.Outcome o = GuardPolicy.decide(
                elapsed, attempts, HomeActivity.sGuardResumed, HomeActivity.sGuardUserLeft);
        switch (o) {
            case LAUNCH:
                attempts++;
                launchHome();
                h.postDelayed(tick, GuardPolicy.TICK_MS);
                break;
            case WAIT:
                h.postDelayed(tick, GuardPolicy.TICK_MS);
                break;
            default:
                finish(o);
        }
    }

    private void launchHome() {
        launchNow(this, attempts);
    }

    /**
     * 立即拉起桌面（m237）。
     *
     * 为什么必须能脱离 Service 调用：实测 API28 上从 BroadcastReceiver 里
     * `startService` 会被系统直接拒绝 ——
     * `Background start not allowed: service Intent { cmp=…/BootGuardService }`。
     * 也就是说「窗口」这条链路在 Android 8+ 上根本没跑起来，PendingIntent 那段
     * 代码自然也没机会执行，整条开机自启等于失效。
     *
     * 嘟嘟桌面 PRO 之所以能自启，是因为它根本不进 Service：Receiver 里直接
     * `PendingIntent.getActivity(...).send()`（反编译 common/e1/e0.f）。
     * 这里照做：接收器自己拉起一次，Service 窗口只作为「API23 车机上多试几次」
     * 的增强，拉不起来也不影响主路径。
     *
     * PendingIntent 由系统代发、携带创建方身份，不受「后台进程 startActivity」
     * 的同一条限制。FLAG_IMMUTABLE 在新系统强制，旧系统没这个常量时走兼容分支。
     *
     * @return true 表示已通过 PendingIntent 发出（不代表桌面真的起来了）
     */
    public static boolean launchNow(Context c, int attempt) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_HOME);
        i.setClassName(c, "cn.aomcarfiled.HomeActivity");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        boolean sent = false;
        try {
            int piFlags = Build.VERSION.SDK_INT >= 23
                    ? PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* FLAG_IMMUTABLE */
                    : PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent pi = PendingIntent.getActivity(c, REQ_LAUNCH_HOME, i, piFlags);
            if (pi != null) {
                pi.send();
                sent = true;
            }
        } catch (Throwable t) {
            RuntimeLog.event("boot", "pi.send failed: " + t);
        }
        if (!sent) {
            try {
                c.startActivity(i);
            } catch (Throwable ignore) {
                // 拉不起来就当这次没发：窗口照走，终态会如实记 GAVE_UP
            }
        }
        RuntimeLog.event("boot", "launch via " + (sent ? "pendingintent" : "startactivity")
                + " attempt=" + attempt);
        // m236：落盘记一次「本轮开机已拉起的次数」，进程被 ROM 杀掉后不会归零重来。
        Prefs.bumpGuardRoundCount(c, BootReceiver.currentBootId(c));
        return sent;
    }

    private void finish(GuardPolicy.Outcome o) {
        running = false;
        h.removeCallbacks(tick);
        Prefs.recordGuardResult(this, o.name(),
                "attempts=" + attempts + (o == GuardPolicy.Outcome.CANCELLED ? " user-left" : ""));
        HomeActivity.endGuardWindow();
        stopSelf();
    }

    private void finishDisabled() {
        running = false;
        h.removeCallbacks(tick);
        HomeActivity.endGuardWindow();
        Prefs.recordGuardResult(this, "SKIPPED", "boot auto-start disabled");
        stopSelf();
    }

    @Override
    public void onDestroy() {
        running = false;
        h.removeCallbacks(tick);
        HomeActivity.endGuardWindow();
        super.onDestroy();
    }

    /** BootReceiver / HomeActivity（被抢回复检）的统一入口。 */
    public static void start(Context c) {
        if (!Prefs.bootAutoStart(c)) {
            stop(c);
            return;
        }
        try {
            c.startService(new Intent(c, BootGuardService.class));
        } catch (Throwable ignore) {
        }
    }

    /** 设置先保存关闭偏好，再调用本接口；不关闭桌面，也不干涉亮屏/蓝牙自动化。 */
    public static void stop(Context c) {
        HomeActivity.endGuardWindow();
        Prefs.recordGuardResult(c, "SKIPPED", "boot auto-start disabled");
        try {
            c.stopService(new Intent(c, BootGuardService.class));
        } catch (Throwable ignore) {
            // 即使ROM拒绝停止服务，下一次tick也会按已关闭的偏好自杀。
        }
    }
}
