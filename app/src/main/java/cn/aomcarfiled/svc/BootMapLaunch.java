package cn.aomcarfiled.svc;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;

import cn.aomcarfiled.compat.MapLauncher;
import cn.aomcarfiled.data.Prefs;

/**
 * 桌面启动时自动拉起悬浮高德并贴到地图位（默认功能，设置里没有开关）。
 *
 * 语义（2026-11-24 改）：桌面进程第一次进入前台 → 拉起高德 MainMapActivity 完成
 * 初始化（贴位接收器此刻才注册，只发 showmap 而进程没起来会被丢）→ 短延时把桌面
 * 带回前台 → 再补发一次 showmap 让浮窗贴进地图位。最终前台恒为桌面，高德以悬浮窗
 * 形式贴在地图位上。
 *
 * 防循环（关键）：用进程内一次性标志，只在桌面"首次启动"拉起一次。从高德或别的
 * 应用返回桌面（onResume 会再次触发）绝不再拉，否则就成了"回桌面→又拉高德"的死
 * 循环。标志是 static，Activity 因 recreate 重建也不会重置；桌面进程被系统回收后
 * 重新启动视作新的一次桌面启动，标志随之归零。
 *
 * 两个延时集中到 Prefs（bootMapRestoreDelayMs / bootMapShowmapDelayMs），默认
 * 1600ms / 2600ms，便于后期用自动任务调整启动节奏，不必改代码。
 *
 * m218（2026-11-25）：必须"等桌面启动完成"再拉高德。首次安装的桌面体检引导
 * 是叠在桌面上的浮层，高德浮窗一旦先浮起来就会和引导互相遮挡；所以加了一道
 * 就绪门（gate）：门没开（还有面板挡着）时绝不拉起、也不消费一次性标志，等面板
 * 关掉由宿主再调一次 ready() 重试。宿主传进来的是 Sheet.isShowing() 的反面，
 * 这样"引导没弹 / 已收口"的情况不会被误挡。
 *
 * m223（2026-11-25）：合并启动流程，减少"重启桌面→拉高德"的切换次数。原实现
 * 两段补发：restoreHome(1.6s) 把桌面带回前台 + showmapAgain(2.6s) 再补一发贴位，
 * 而 HomeActivity.onResume 末尾本身就会 post mapSync。实测一次重启 showmap 发 4 次、
 * closemap×2，观感就是"多次切换、不稳定"。现在把两段合并成一次 restoreAndShow：
 * 带回桌面后顺带触发一次贴位（onResume 的 mapSync 与它同矩形会被 MapFloat 节流掉），
 * 只保留一个延时（bootMapRestoreDelayMs）。showmapAgain 对应的 Prefs 键保留兼容不再用。
 */
public final class BootMapLaunch {
    private static BootMapLaunch foreground;
    /** 进程内一次性：桌面首次启动只拉起一次。static 保证 Activity recreate 后依然有效。 */
    private static boolean sConsumed;
    /**
     * m279：自启流程进行中（已拉起高德、尚未把桌面带回前台）。
     *
     * 为什么需要：这段窗口里 HomeActivity 会因为"高德到前台"而走 onPause，
     * 而 onPause 里有一句无条件的 {@code MapFloat.close(this, mapPkg)}。
     * 结果是：showmap 刚贴好 → onPause 又 closemap → 回桌面再 showmap，
     * 实测日志出现连续三次 closemap，观感就是"地图闪一下"。
     *
     * 置位期间 onPause 跳过收起；回到前台（restoreHome 执行后）立刻清掉，
     * 之后的正常 onPause 照旧收地图（去别的应用时浮窗该收还是要收）。
     */
    private static volatile boolean sLaunching;
    private final Activity activity;
    /** 就绪门回调：true 才允许拉起，false=桌面还在启动（有面板挡着），等下次 ready() 重试。 */
    public interface ReadyGate { boolean open(); }
    private final ReadyGate gate;
    private boolean resumed;

    public BootMapLaunch(Activity activity, ReadyGate gate) {
        this.activity = activity;
        this.gate = gate;
    }

    /** m279：给 HomeActivity.onPause 用——自启窗口内不要收浮窗。 */
    public static boolean launchingNow() { return sLaunching; }

    /**
     * m308：**用户点地图位**拉起地图后走同一套「延时带回桌面」。
     *
     * <h4>为什么要单独一个静态入口</h4>
     *
     * 点击路径没有 {@code BootMapLaunch} 实例可依赖（那个实例是 buildUi 时建的，
     * 而且它的 {@code launch} 是一次性自启任务，语义完全不同）。但点击需要的
     * 恰恰是同一个 {@code restoreHome} 动作和同一个 {@code sLaunching} 窗口：
     *
     * <ul>
     *   <li>{@code sLaunching} 置位 → HomeActivity.onPause 跳过 closemap，
     *       否则浮窗刚贴上就被收（m279 踩过的坑，观感是地图闪一下）；</li>
     *   <li>延时后 {@code ACTION_MAIN+CATEGORY_HOME} 把桌面带回前台；</li>
     *   <li>带回后清标记，贴位交给 onResume 里那一次 mapSync。</li>
     * </ul>
     *
     * <h4>为什么复用实例的 restoreHome 而不是复制一段</h4>
     *
     * 「带回桌面」只有一处实现（这个类的 restoreHome），复制一份意味着以后改
     * 延时/标志顺序要改两处 —— AGENTS.md 的「唯一出口」原则正是防这个。
     * 这里借 {@code foreground}（onResume 时总会指向当前实例）取到它。
     */
    public static void onClickMapLaunch(Activity activity) {
        if (activity == null) return;
        sLaunching = true;
        android.view.View decor = activity.getWindow().getDecorView();
        BootMapLaunch host = foreground;
        Runnable restore = host != null ? host.restoreHome : null;
        if (restore == null) {
            // 没有实例在岗（极端时序）：用本地一份等价动作，保证「点了就回得来」。
            final Activity act = activity;
            restore = new Runnable() {
                @Override public void run() {
                    try {
                        Intent home = new Intent(Intent.ACTION_MAIN)
                                .addCategory(Intent.CATEGORY_HOME)
                                .setClassName(act.getPackageName(),
                                        "cn.aomcarfiled.HomeActivity")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(home);
                    } catch (Throwable t) {
                        Log.i("BootMapLaunch", "click restore rejected: " + t);
                    } finally {
                        sLaunching = false;
                    }
                }
            };
        }
        decor.removeCallbacks(restore);
        decor.postDelayed(restore, cn.aomcarfiled.data.Prefs.bootMapRestoreDelayMs(activity));
        cn.aomcarfiled.data.RuntimeLog.event("map", "tap on map slot; home restore scheduled");
        Log.i("BootMapLaunch", "map slot tap: home restore scheduled");
    }

    public void resume() {
        resumed = true;
        foreground = this;
        ready();
    }

    /** onResume 后和窗口获焦点后各投递一次，等待布局与焦点，不依赖定时器轮询。 */
    public void ready() {
        if (!resumed) return;
        View decor = activity.getWindow().getDecorView();
        decor.removeCallbacks(launch);
        decor.post(launch);
    }

    public void pause(boolean userLeft) {
        resumed = false;
        if (foreground == this) foreground = null;
        activity.getWindow().getDecorView().removeCallbacks(launch);
        // m223：不取消 restoreHome——拉起高德后桌面必然 onPause，这个延时回调正是
        // 要在高德到前台之后把桌面带回来（贴位由 onResume 的 mapSync 唯一负责）。
    }

    /**
     * m223：把原来的 restoreHome + showmapAgain 两段补发合并成一次。
     * 带回桌面的那一下 startActivity 必走 HomeActivity.onResume，而 onResume 末尾
     * 本身就会 post 一次 mapSync（贴位）——所以这里只负责"带桌面回前台"，贴位交给
     * onResume 那条唯一的路径，不再额外补第二发。实测一次重启从 showmap×4 降到 ×1。
     */
    private final Runnable restoreHome = new Runnable() {
        @Override public void run() {
            try {
                Intent home = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .setClassName(activity.getPackageName(),
                                "cn.aomcarfiled.HomeActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(home);
                // m279：桌面已带回前台，自启窗口结束——之后的 onPause 恢复"收地图"语义。
                sLaunching = false;
                cn.aomcarfiled.data.RuntimeLog.event("bootmap", "home restored (mapSync via onResume)");
                Log.i("BootMapLaunch", "home restored; map float via onResume mapSync");
            } catch (Throwable t) {
                sLaunching = false;
                Log.i("BootMapLaunch", "home restore rejected: " + t);
            }
        }
    };

    private final Runnable launch = new Runnable() {
        @Override public void run() {
            if (!resumed || activity.isFinishing() || !activity.hasWindowFocus()) return;
            // 仅桌面首次启动：拉过一次就不再拉，杜绝"回桌面→又拉高德"的循环。
            if (sConsumed) return;
            // m218 就绪门：桌面还在启动（体检引导等面板挡着）时不拉高德，也**不消费**
            // 一次性标志。等面板关掉宿主会再调 ready() 重试（见 HomeActivity
            // sheetObserver.onSheetHidden）。这样引导浮层和高德浮窗不会互相遮挡。
            if (gate != null && !gate.open()) {
                cn.aomcarfiled.data.RuntimeLog.event("bootmap", "deferred: home not ready (panel open)");
                Log.i("BootMapLaunch", "launch deferred: home not ready, retry after panel closed");
                return;
            }
            sConsumed = true;
            boolean requested = MapLauncher.open(activity);
            // 没拉起成功（例如当时还没装地图）就归还机会，下次桌面启动再试。
            if (!requested) sConsumed = false;
            if (requested) {
                /*
                 * m279：从这里开始进入"自启窗口"——直到 restoreHome 把桌面带回前台。
                 * 期间 HomeActivity.onPause 会因高德到前台而触发，它的 closemap
                 * 必须被跳过，否则贴好的浮窗立刻又被收掉（实测三次 closemap 的观感是闪动）。
                 */
                sLaunching = true;
                View decor = activity.getWindow().getDecorView();
                decor.removeCallbacks(restoreHome);
                decor.postDelayed(restoreHome, Prefs.bootMapRestoreDelayMs(activity));
            }
            cn.aomcarfiled.data.RuntimeLog.event("bootmap", requested
                    ? "launched on home start; home restore scheduled (mapSync via onResume)"
                    : "map unavailable or launch rejected");
            Log.i("BootMapLaunch", requested
                    ? "map launched on home start; home restore scheduled (mapSync via onResume)"
                    : "map unavailable or launch rejected");
        }
    };
}
