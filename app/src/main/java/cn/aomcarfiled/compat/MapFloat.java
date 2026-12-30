package cn.aomcarfiled.compat;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;

/**
 * 高德悬浮地图的「贴位」协议。
 *
 * 这是反编译嘟嘟桌面（com.dudu.autoui 的 DevPluginPopupAMapService）还原出来的契约，
 * 回答的是"悬浮高德为什么不显示"：悬浮版高德**不会自己挑地方浮**，它等桌面发广播——
 *
 *   showmap : "把悬浮窗贴到 (x, y, w, h) 这个矩形上"
 *   closemap: "收起来"
 *
 *   Intent(ACTION).putExtra("x",…).putExtra("y",…).putExtra("w",…).putExtra("h",…)
 *                  .setPackage("com.autonavi.amapauto")
 *   sendBroadcast(intent)
 *
 * 所以野菜要做的第四件事（前三件：留位、拉起、微调）就是：**进桌面、布局变动时
 * 把地图位的矩形报给高德；离开桌面时让它收起来**。普通版高德没有这个接收器，
 * 收到广播只会静默忽略——发是无害的，不用先判断装的是哪个版本。
 *
 * ## 名字骗人：w/h 装的是右/下边界，不是宽/高
 *
 * 这是实测出来的（高德车机版 9.1.0.600087 / Android 12 / 1280×720）：
 * 高德收到 extras 后走的是 `new Rect(x, y, w, h)`——也就是 (left, top, right, bottom)，
 * 而嘟嘟把 w/h 这两个**键名**用来装右/下边界。我们一开始按键名理解成宽高，
 * 于是窗口总是比预期小一截：
 *
 *   上报 w=507,h=611 → 窗口 [175,81][332,530]
 *   上报 w=591,h=611 → 窗口 [175,81][416,530]
 *   上报 w=676,h=611 → 窗口 [175,81][501,530]
 *
 * 三行里宽度差恰好等于 x(175)、高度差恰好等于 y(81)，铁证。
 * 之前把它误判成"高德有自己的最大尺寸"，于是去算补偿系数——方向就错了。
 * 现在按右/下边界发，地图精确铺满整块地图位。
 *
 * 万一某个高德版本真的按宽高解释（反过来也一样成立），会表现为地图缩到左上角
 * 一小块或溢出——所以留了 {@link #MODE_WIDTH_HEIGHT} 作兼容档，由用户在
 * 「长按地图位 → 地图贴位方式」里一键切换，不用重装。
 */
public final class MapFloat {

    /** 精确档：w/h 装右/下边界，高德视作 Rect(l,t,r,b)。实测正确行为。 */
    public static final int MODE_RIGHT_BOTTOM = 0;
    /** 兼容档：w/h 装宽/高，给"真的按宽高解释"的版本用。 */
    public static final int MODE_WIDTH_HEIGHT = 1;

    private static final String ACTION_SHOW = "com.autonavi.plus.showmap";
    private static final String ACTION_CLOSE = "com.autonavi.plus.closemap";
    private static final String DEFAULT_PKG = "com.autonavi.amapauto";

    /**
     * 最近一次贴位用的包名。
     *
     * 高德的浮窗是**别人家的系统级窗口**，不跟着我们的 Activity 生死走：
     * 桌面进程被系统杀掉、或者走了一条没经过 HomeActivity.onPause 的路径进来，
     * 地图就会一直浮在那儿。负一屏是全屏内容页，被一块地图盖住就什么都看不见了，
     * 所以它进来时用这个记住的包名补一次 closemap。
     */
    private static String lastPkg;

    /**
     * m223：同一矩形贴位节流。一次"重启桌面→拉高德"会在多个时机触发 refreshMapFloat
     * （onLayoutChange / onResume 末尾 mapSync / BootMapLaunch 补发），实测 showmap 发
     * 4 次。高德对重复 showmap 会重建浮窗，表现为"地图闪一下"。这里对 400ms 内
     * 完全相同的矩形去重；close()/closeAny() 会清掉记忆，保证收起后下一次贴位不被吞。
     */
    private static final long SHOW_THROTTLE_MS = 400L;
    private static Rect lastShowRect;
    private static long lastShowAt;

    private MapFloat() {}

    /** 让悬浮地图贴到 rect（屏幕绝对坐标）。pkg 为空时按高德车机版处理。 */
    public static boolean show(Context c, String pkg, Rect rect, int mode) {
        if (rect == null || rect.width() <= 0 || rect.height() <= 0) return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (lastShowRect != null && now - lastShowAt < SHOW_THROTTLE_MS
                && lastShowRect.equals(rect)) {
            android.util.Log.i("leghome.MapFloat", "showmap skipped (same rect within "
                    + SHOW_THROTTLE_MS + "ms) " + rect);
            return false;
        }
        lastShowRect = new Rect(rect);
        lastShowAt = now;
        lastPkg = pkg;
        return send(c, pkg, ACTION_SHOW, rect, mode);
    }

    /** 收起悬浮地图。 */
    public static boolean close(Context c, String pkg) {
        // 清掉贴位记忆：收起后如果再贴同一矩形，必须真的发一发，不能被节流吞掉。
        lastShowRect = null;
        return send(c, pkg, ACTION_CLOSE, null, MODE_RIGHT_BOTTOM);
    }

    /**
     * 收起最近贴过位的地图。
     *
     * 原实现"没贴过就什么都不做"有个盲区：lastPkg 是进程内的静态记忆，桌面进程被
     * 系统杀掉重启后它归零，而高德的浮窗是系统级窗口、不跟进程生死走——这时负一屏
     * 进来补收的那一发就落空了。收起这个动作对没挂浮窗的高德只是被忽略的广播，
     * 没有副作用，所以失忆时兜底发给默认包名（com.autonavi.amapauto）。
     */
    public static boolean closeLast(Context c) {
        return closeAny(c);
    }

    /**
     * m30：避让补收——弹层开着的那段时间里高德可能自己把浮窗重新挂上来
     * （导航启动、它的服务重启都干得出来），一发 close 只管当下。这里
     * closeAny 之后在 500ms / 1000ms 各补一发，把「弹层开着」的整个窗口期
     * 大致罩住；多发的 closemap 对没挂浮窗的高德同样只是被忽略的广播。
     */
    public static void closeAnySustained(Context c) {
        closeAny(c);
        // 性能（2026-11-18）：延时 Runnable 捕获的若是 Activity，会在 1 秒窗口内
        // 强持有 Activity；closeAny 只发广播，用 applicationContext 完全等价。
        final Context app = c.getApplicationContext();
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.postDelayed(() -> closeAny(app), 500);
        h.postDelayed(() -> closeAny(app), 1000);
    }

    /**
     * 无条件收起悬浮地图（记忆包名 + 默认包名各发一发 closemap）。
     *
     * 弹层避让要用这个而不是 close(mapPkg)：浮窗会"自恢复"——导航启动、地图自己的
     * 服务重启都可能把它重新挂上来，而此时桌面可能既没有地图位（mapPkg 为 null）
     * 也丢了记忆（lastPkg 随进程走）。想让面板不被盖住，就不能赌这两个值都在。
     */
    public static boolean closeAny(Context c) {
        boolean sent = false;
        if (lastPkg != null && !DEFAULT_PKG.equals(lastPkg)) sent = close(c, lastPkg) || sent;
        return close(c, DEFAULT_PKG) || sent;
    }

    private static boolean send(Context c, String pkg, String action, Rect rect, int mode) {
        if (c == null) return false;
        try {
            Intent i = new Intent(action);
            if (rect != null) {
                int w = mode == MODE_WIDTH_HEIGHT ? rect.width() : rect.right;
                int h = mode == MODE_WIDTH_HEIGHT ? rect.height() : rect.bottom;
                i.putExtra("x", rect.left)
                        .putExtra("y", rect.top)
                        .putExtra("w", w)
                        .putExtra("h", h);
            }
            i.setPackage(pkg == null || pkg.length() == 0 ? DEFAULT_PKG : pkg);
            // 车机上地图常被清后台；被 stopped 的包默认收不到广播，
            // 开机贴位这一发必须带上 INCLUDE_STOPPED_PACKAGES（同 AmapShortcut）。
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            c.sendBroadcast(i);
            android.util.Log.i("leghome.MapFloat", action + " " + rect + " -> " + pkg);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
