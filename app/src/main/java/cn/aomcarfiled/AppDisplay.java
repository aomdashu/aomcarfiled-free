package cn.aomcarfiled;

import android.app.Activity;
import android.app.Application;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.view.WindowManager;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.FloatingBall;
import cn.aomcarfiled.ui.FloatingStrip;
import cn.aomcarfiled.ui.FullGestureBar;

/** 页面恢复时统一应用显示偏好，避免各页开关状态不一致。 */
public final class AppDisplay extends Application implements Application.ActivityLifecycleCallbacks {
    private final java.util.WeakHashMap<Activity, Boolean> renderedNight = new java.util.WeakHashMap<>();

    /*
     * m254：三键导航条「自家界面不显示」统一收口。
     *
     * 旧做法是每个自家 Activity 各写 onResume hide / onPause show（桌面/设置/抽屉/
     * 负一屏四处），漏一个就会让条子浮在自家页面上——文件选择器 FilePickerActivity
     * 就是漏的那个，从桌面进去时桌面的 onPause 已经 postDelayed(show,260ms)，
     * 选择器不隐藏，三键条就压在选图页上。
     *
     * 改成全局计数：只要本应用还有任一 Activity 处于 resumed，就算「在自家界面」，
     * 收起条子；计数归零（用户去了第三方应用）才延后亮出。resume++/pause-- 天然
     * 配对，Activity 切换的 pause(A)→resume(B) 交叠期间计数短暂归零也会立刻被
     * resume(B) 拉回，配合 FloatingStrip.show() 自带的 260ms 延迟不会闪。
     * 新增页面无需再写任何 hide/show。
     */
    private int ownActivityVisible = 0;

    @Override public void onCreate() {
        super.onCreate();
        // UI108：运行记录器——crash 堆栈、翻页卡帧耗时批次、内存心跳。
        // 上车跑一段时间导出报告，就是「真车优化」的第一手数据。
        // m528：去掉 m526 的「启动时无条件自动恢复无障碍」——实测它导致用户在系统里
        // 关掉权限后，桌面一启动又被加回，等于关不掉。无障碍改回只在系统设置手动开/关，
        // App 不再插手。返回键依赖的服务本身保留（Manifest 声明与设置页入口都在）。
        /*
         * m592：偏好文件抢救必须抢在任何 Prefs 读取之前 —— SharedPreferences 一旦
         * 解析失败（老版本把 0x01 写进 XML），框架就会把整份表重建为空，
         * 之后再怎么修文件也救不回用户设置。
         */
        try {
            java.io.File dir = new java.io.File(getFilesDir().getParentFile(), "shared_prefs");
            if (cn.aomcarfiled.data.PrefsFileHeal.heal(new java.io.File(dir, "legacy_home.xml"))) {
                android.util.Log.w("leghome.Prefs", "偏好文件含 XML 非法字符，启动时已抢救");
            }
        } catch (Throwable ignore) { }
        cn.aomcarfiled.data.RuntimeLog.init(this);
        // m582：首启只落「默认 = 动画壁纸」。内置山峦夜空已按用户要求删除，
        // 这里不再复制任何图，只保证没选过壁纸的机器落在 SCENE 上。
        cn.aomcarfiled.data.WallpaperStore.seedDefaultModeIfNeeded(this);
        registerActivityLifecycleCallbacks(this);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        cn.aomcarfiled.data.NightMode.refresh(this);
    }

    /** 设置落盘后可立即调用，无需系统显示权限。 */
    public static void apply(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        int orientation = Prefs.forceLandscape(activity)
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        // Android8.0禁止透明Activity固定方向；这两页继承已横屏的下层桌面。
        if (android.os.Build.VERSION.SDK_INT == 26 && Prefs.forceLandscape(activity)
                && (activity instanceof GardenActivity || activity instanceof AppDrawerActivity
                || activity instanceof SettingsActivity)) {
            orientation = ActivityInfo.SCREEN_ORIENTATION_BEHIND;
        }
        if (activity.getRequestedOrientation() != orientation) {
            activity.setRequestedOrientation(orientation);
        }
        if (Prefs.stayOn(activity)) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        cn.aomcarfiled.ui.Ui.applyTheme(activity);
        renderedNight.put(activity, cn.aomcarfiled.data.NightMode.isNight(activity));
        apply(activity);
        // UI108：页面时间线（行数少——每个 Activity 只在创建时记一条）。
        cn.aomcarfiled.data.RuntimeLog.event("ac",
                activity.getClass().getSimpleName());
    }
    @Override public void onActivityResumed(Activity activity) {
        apply(activity);
        FloatingBall.sync(activity, activity instanceof HomeActivity);
        // m254：自家任一页面可见就收起三键条（统一收口，各 Activity 不再各写 hide/show）。
        ownActivityVisible++;
        FloatingStrip.get(activity).hide();
        // m507：可触摸的全屏手势条只在第三方应用出现；m513 桌面先显示仅示意浮窗，
        // m514 用户要求设置内也能看见示意——因此所有自家页面统一走纯展示态
        // （FLAG_NOT_TOUCHABLE，不抢按钮/卡片触摸），第三方应用仍由 onPause 的 show() 切回可触摸条。
        FullGestureBar.get(activity).showHintOverlay();
        cn.aomcarfiled.data.NightMode.start(activity, new Runnable() {
            @Override public void run() {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                renderedNight.put(activity, cn.aomcarfiled.data.NightMode.isNight(activity));
                cn.aomcarfiled.ui.Ui.applyTheme(activity);
                // Paint 在构造时缓存颜色，切昼夜必须重建，单纯 invalidate 会残留旧配色。
                activity.recreate();
            }
        });
        boolean current = cn.aomcarfiled.data.NightMode.isNight(activity);
        Boolean rendered = renderedNight.get(activity);
        if (rendered != null && rendered.booleanValue() != current) {
            // 其它页切换过模式后，返回的旧页面也要刷新自身缓存，不能只看全局状态。
            cn.aomcarfiled.data.NightMode.stop(activity);
            renderedNight.put(activity, current);
            cn.aomcarfiled.ui.Ui.applyTheme(activity);
            activity.recreate();
        }
    }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) {
        cn.aomcarfiled.data.NightMode.stop(activity);
        FloatingBall.sync(activity, false);
        // m254：自家页面计数归零（用户离开本应用去第三方）才亮三键条。
        // 页面间切换的 pause→resume 交叠会让计数短暂归零又立刻恢复，show() 自带 260ms
        // 延迟正好覆盖这段交叠，不会闪。
        if (ownActivityVisible > 0) ownActivityVisible--;
        if (ownActivityVisible == 0) {
            FloatingStrip.get(activity).show();
            // m507：与三键条同节奏亮出，两者不互斥（用户明确要求）。
            FullGestureBar.get(activity).show();
        }
    }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) {
        cn.aomcarfiled.data.NightMode.stop(activity);
        renderedNight.remove(activity);
    }
}
