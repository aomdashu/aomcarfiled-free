package cn.aomcarfiled.compat;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

/**
 * 同步昼夜模式到高德车机版（2026-11-14 m75 修复）。
 *
 * 协议由两端 APK 反查实证，不是猜测：
 *  · 原版野菜桌面 cn.wayecai.launcher 的 AmapThemeSync 发
 *    AUTONAVI_STANDARD_BROADCAST_RECV，按包名投递，
 *    KEY_TYPE=10048、EXTRA_DAY_NIGHT_MODE=0/1/2、SOURCE_APP，
 *    FLAG_INCLUDE_STOPPED_PACKAGES(32)；关开关时发 0（自动）。
 *  · 高德 base.apk：floatapp.daynight.DayNight 常量
 *    TYPE_DAY_NIGHT=10048 / AUTO=0 / MODE_NIGHT=2；
 *    DayNightModeAction 从 Intent 读 EXTRA_DAY_NIGHT_MODE，
 *    0..2 校验后 setDayNightMode → nativeDayNightMode。
 *  · 历史误读：TYPE_10019 只是 dex 里相邻的字段名，不是昼夜命令号。
 *    10019 + is_day / day_night_mode / EXTRA_EXTERNAL_DAY_NIGHT_MODE
 *    等变体高德一律不处理，这就是「同步昼夜给高德没有生效」的根因。
 *  · MuMu 实测（2026-11-14）：mode=1 画面保持日间，mode=2 后整屏
 *    均值 187.7→50.8、95% 像素翻成深色夜间地图，协议有效。
 */
public final class AmapDayNight {

    private static final String TAG = "leghome.AmapDayNight";
    private static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";
    private static final String EXTRA_MODE = "EXTRA_DAY_NIGHT_MODE";
    /** 高德昼夜命令号：DayNight.TYPE_DAY_NIGHT（10019 是误读）。 */
    private static final int TYPE_DAY_NIGHT = 10048;

    public static final int MODE_AUTO = 0;
    public static final int MODE_DAY = 1;
    public static final int MODE_NIGHT = 2;

    /** 车机版 + 悬浮版，原版桌面同口径按包分别发送。 */
    private static final String[] TARGETS = {
            "com.autonavi.amapauto",
            "com.autonavi.amapautolite"
    };

    /**
     * m278：把目标包名表开成只读出口，供 {@link AmapDayNightState} 主动查询复用。
     *
     * 复制一份会漂 —— 高德将来换包名时只改一处，两处（我方推送 / 我方查询）都跟着变。
     */
    public static final String[] TARGETS_PUBLIC = TARGETS;

    /**
     * m287：某个进程名是否属于高德（含子进程，如 com.autonavi.amapauto:remote）。
     *
     * 为什么不用 equals：高德是多进程应用，主进程之外还有 :remote / :push 等，
     * 只比 equals 会漏掉真正承载地图的那个进程。用「包名」或「包名:」前缀匹配。
     */
    public static boolean isTargetPackage(String processName) {
        if (processName == null) return false;
        for (String pkg : TARGETS) {
            if (processName.equals(pkg) || processName.startsWith(pkg + ":")) return true;
        }
        return false;
    }

    private AmapDayNight() {}

    /** 高德车机版/悬浮版在不在。不在就不发广播。 */
    public static boolean installed(Context c) {
        for (String pkg : TARGETS) {
            if (packageInstalled(c, pkg)) return true;
        }
        return false;
    }

    private static boolean packageInstalled(Context c, String pkg) {
        if (c == null) return false;
        try {
            c.getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException t) {
            return false;
        }
    }

    /** night=true 同步夜间(2)、false 同步日间(1)。返回是否至少发出一条广播。 */
    public static boolean sync(Context c, boolean night) {
        return send(c, night ? MODE_NIGHT : MODE_DAY);
    }

    /** 关闭同步开关时让高德回到它自己的自动模式(0)，对齐原版桌面语义。 */
    public static boolean resetToAuto(Context c) {
        return send(c, MODE_AUTO);
    }

    private static boolean send(Context c, int mode) {
        if (c == null) return false;
        boolean sent = false;
        for (String pkg : TARGETS) {
            if (!packageInstalled(c, pkg)) continue;
            try {
                Intent i = new Intent(ACTION_RECV);
                // 按包名投递，不钉死组件：高德由接收器按 KEY_TYPE 分发，
                // 显式 setComponent(AutoWidgetReceiver) 会漏掉其它接收器。
                i.setPackage(pkg);
                i.putExtra("KEY_TYPE", TYPE_DAY_NIGHT);
                i.putExtra(EXTRA_MODE, mode);
                i.putExtra("SOURCE_APP", c.getPackageName());
                i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                c.sendBroadcast(i);
                sent = true;
                Log.i(TAG, "send pkg=" + pkg + " KEY_TYPE=10048 mode=" + mode);
            } catch (Throwable t) {
                Log.w(TAG, "send failed pkg=" + pkg, t);
            }
        }
        if (!sent) Log.i(TAG, "skip: amap not installed");
        return sent;
    }
}
