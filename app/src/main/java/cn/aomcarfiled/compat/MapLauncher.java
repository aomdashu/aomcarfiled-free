package cn.aomcarfiled.compat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.util.List;

/**
 * 地图位的「拉起」。
 *
 * 这里必须说清一件事，免得后面自己骗自己：**我们没法把第三方的地图窗口渲染进
 * 自己的格子里**。跨进程的 Activity 不能作为别人的子窗口存在。
 *
 * 原桌面普通版说的"地图会自己浮到地图那一格上"，是地图应用**自己**有悬浮窗能力
 * （高德车机版悬浮版、百度悬浮版），野菜只做三件事：留出一块空位、把地图拉起来、
 * 记住位子并允许微调。我们照这个语义实现，所以这个类只负责"找地图 + 拉起来"。
 */
public final class MapLauncher {

    /**
     * 按"车机优先"的顺序找。
     *
     * 装在高性能设备上的车机往往同时有车机版和手机版，车机版才是给这块屏幕设计的；
     * 手机版投上来字会小到看不清。
     */
    private static final String[] CANDIDATES = {
            "com.autonavi.amapauto",     // 高德地图车机版
            "com.baidu.naviauto",        // 百度地图车机版
            "com.autonavi.minimap",      // 高德地图手机版
            "com.baidu.BaiduMap",        // 百度地图手机版
            "com.tencent.map",           // 腾讯地图
            "com.google.android.apps.maps",
    };

    private MapLauncher() {
    }

    /** 找到可用的地图包名，没有则 null。 */
    public static String resolve(Context c) {
        if (c == null) return null;
        PackageManager pm = c.getPackageManager();
        String chosen = cn.aomcarfiled.data.Prefs.mapPackage(c);
        // 明确关联失效时保留配置等用户重新选择，不能暗中打开另一张地图。
        if (!chosen.isEmpty()) return launchIntent(pm, chosen) != null ? chosen : null;
        for (String pkg : CANDIDATES) {
            if (launchIntent(pm, pkg) != null) return pkg;
        }
        // 兜底：扫一遍能启动的应用，按名字认。改装车机上常见自绘包名的地图。
        List<ResolveInfo> all = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        for (ResolveInfo ri : all) {
            if (ri.activityInfo == null) continue;
            String label = String.valueOf(ri.loadLabel(pm));
            String pkg = ri.activityInfo.packageName;
            if (label.contains("地图") || label.contains("导航")
                    || label.toLowerCase().contains("map") || label.toLowerCase().contains("navi")) {
                return pkg;
            }
        }
        return null;
    }

    /** 显示用的名字，取不到就退回包名。 */
    public static String label(Context c, String pkg) {
        if (c == null || pkg == null) return "";
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable t) {
            return pkg;
        }
    }

    /**
     * 目标地图有没有悬浮窗权限。
     *
     * 5.x 上 SYSTEM_ALERT_WINDOW 安装即授予；6.0 起对 targetSdk>=23 的应用变成
     * must-ask——而高德车机版恰好 targetSdk 23，侧载装上后**默认就是没授权**。
     * 没授权时连真正的悬浮版地图也浮不出来：它的 addView 会被系统静默吞掉，
     * 不弹窗、不报错，用户看到的就是"悬浮高德不显示"。
     *
     * 判断走 AppOps（op 24 = SYSTEM_ALERT_WINDOW，6.0~12 编号没变过；常量是
     * @hide 的，反射拿）。返回值故意偏宽：
     *  · 没查到 op 记录（MODE_DEFAULT）→ 当作已授权。记录往往是地图第一次试着
     *    浮窗之后才落下的，装完就问会误报；
     *  · 反射失败 → 当作已授权。宁可少提醒，不能把能用的地图说成坏的。
     * 只有明确拿到 MODE_IGNORED / MODE_ERRORED 才报"未授权"。
     */
    public static boolean overlayGranted(Context c, String pkg) {
        if (c == null || pkg == null) return true;
        if (Build.VERSION.SDK_INT < 23) return true;   // 5.x 安装即授予
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager)
                    c.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return true;
            int uid = c.getPackageManager().getApplicationInfo(pkg, 0).uid;
            java.lang.reflect.Method m = android.app.AppOpsManager.class.getMethod(
                    "checkOpNoThrow", int.class, int.class, String.class);
            int mode = (Integer) m.invoke(ops, 24, uid, pkg);
            return mode != android.app.AppOpsManager.MODE_IGNORED
                    && mode != android.app.AppOpsManager.MODE_ERRORED;
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * 跳到目标应用的悬浮窗授权页。
     *
     * ACTION_MANAGE_OVERLAY_PERMISSION 带 package: URI 对任意包都有效（不止自己），
     * 6.0 起可用；个别 ROM 没这页，回落到应用详情——悬浮窗开关就在详情页里。
     */
    public static boolean openOverlaySettings(Context c, String pkg) {
        if (c == null || pkg == null) return false;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable ignore) {
        }
        try {
            Intent d = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg));
            d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(d);
            return true;
        } catch (Throwable ignore) {
        }
        return false;
    }

    /**
     * m308：拉起地图，并在成功后把桌面**带回前台**（地图靠自己的悬浮窗留在原位）。
     *
     * <h4>用户需求</h4>
     *
     * 「地图没开启时，点击地图后需要补一个自动返回桌面的」。
     *
     * <h4>为什么必须带回</h4>
     *
     * 地图位点下去时，高德是**冷启动**（进程不在），它自己的前台 Activity 会顶到
     * 最前，桌面整屏让位。而车机用户的诉求是「桌面上那块地图区域开始显示地图」，
     * 不是「跳到地图应用里去操作」—— 真要看全屏地图，高德自己就在那儿。
     *
     * 腾讯/高德的悬浮窗在获得焦点后本来就会自己浮出来，桌面只要回到前台就行。
     *
     * <h4>为什么不新写一套延时</h4>
     *
     * `svc/BootMapLaunch` 的开机自启链路已经有一模一样的动作（拉起 → 延时 →
     * `ACTION_MAIN + CATEGORY_HOME` 带回 → onResume 里 post 一次 mapSync 贴位），
     * 并且踩过「onPause 里无条件 closemap 把刚贴好的浮窗收掉」这个坑（m279 的
     * sLaunching 窗口）。这里复用同一套语义：调 {@link #openWithReturnHome} 时
     * 让 BootMapLaunch 进入自启窗口并挂 restoreHome，返回桌面后贴位照旧走
     * onResume 那条唯一路径，不额外补第二发 showmap。
     *
     * @return false = 没找到可用地图，调用方照旧给提示
     */
    public static boolean openWithReturnHome(final android.app.Activity activity) {
        if (activity == null) return false;
        if (!open(activity)) return false;
        /*
         * 复用自启窗口：它做三件事 ——
         *   ① 标记 sLaunching，让 onPause 跳过 closemap（否则浮窗刚贴上就被收）
         *   ② 延时（bootMapRestoreDelayMs）后把桌面带回前台
         *   ③ 带回后清标记，贴位交给 onResume 的 mapSync
         *
         * 传 null 当 gate：点击是用户主动动作，不存在「引导面板还挡着」的就绪门。
         */
        cn.aomcarfiled.svc.BootMapLaunch.onClickMapLaunch(activity);
        return true;
    }

    /** 拉起地图。返回 false 表示没找到可用地图。 */
    public static boolean open(Context c) {
        if (c == null) return false;
        PackageManager pm = c.getPackageManager();
        String pkg = resolve(c);
        if (pkg == null) return false;
        Intent i = launchIntent(pm, pkg);
        if (i == null) return false;
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            // 主地图直连被版本差异挡住时，退回系统认定的默认 LAUNCHER，
            // 不能让「指向主地图」这个优化反而变成打不开地图。
            Intent fallback = pm.getLaunchIntentForPackage(pkg);
            if (fallback != null && (i.getComponent() == null
                    || !i.getComponent().equals(fallback.getComponent()))) {
                try {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(fallback);
                    return true;
                } catch (Throwable ignored) { }
            }
            return false;
        }
    }

    private static Intent launchIntent(PackageManager pm, String pkg) {
        // 高德车机版 9.1.0.600087 的默认 LAUNCHER 是 U 盘填充页
        // (com.autonavi.auto.remote.fill.UsbFillActivity)，它内部才自跳主地图。
        // 实测 cmd package resolve-activity 只会返回填充页；开机/点地图位都
        // 不该赌这层自跳，能解析到主地图就直连，解析不到再走通用逻辑。
        if (cn.aomcarfiled.svc.GuardPolicy.preferMainMap(pkg)) {
            try {
                ComponentName main = new ComponentName(pkg, pkg + ".MainMapActivity");
                pm.getActivityInfo(main, 0);
                return new Intent(Intent.ACTION_MAIN).setComponent(main);
            } catch (Throwable ignored) { }
        }
        try {
            Intent probe = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(pkg);
            List<ResolveInfo> list = pm.queryIntentActivities(probe, 0);
            if (list == null || list.isEmpty()) return null;
            ResolveInfo ri = list.get(0);
            Intent i = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
            return i;
        } catch (Throwable t) {
            return null;
        }
    }
}
