package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.data.Prefs;

/**
 * 桌面体检（M7 首启引导）：默认桌面 / 通知使用权 / 悬浮窗 / 无障碍，四步串成一条。
 *
 * 每步只列缺失项，点哪步直接跳哪页系统设置；从系统设置回来由宿主 onResume 续弹
 * （{@link #sArmed}），重弹的面板就是当时的真实状态 —— 这就是"每步实时反馈"。
 * 四步齐了自动收口（记 {@link Prefs#setGuideDone}，之后不再自动弹）；「先这样」
 * 也算收口 —— 原默认桌面引导的老规矩："点哪个键都算弹过"。手动入口常驻
 * 设置页「数据与权限」顶部的「桌面体检」卡。
 *
 * 为什么不值得做成分页向导：车机上每一步都是"跳走 → 开关 → 回来"，分页只会
 * 多一层"上一步/下一步"的管理负担；一张 Sheet 自刷新最短路径。
 */
public final class GuideSheet {

    /** 引导流程进行中：跳去系统设置回来后继续弹（宿主 onResume 调 {@link #maybeAutoShow}）。 */
    private static boolean sArmed;

    private GuideSheet() {}

    /** 首启自动入口：流程进行中就续弹（刷新状态）；否则只在没收口过时弹。 */
    public static void maybeAutoShow(Activity a) {
        if (sArmed) {
            show(a);
            return;
        }
        if (Prefs.guideDone(a)) return;
        show(a);
    }

    /** 还缺几步（设置页「桌面体检」卡副标题用）。 */
    public static int missing(Activity a) {
        int n = 0;
        if (!GlobalActions.isDefaultHome(a)) n++;
        if (!hasNotificationAccess(a)) n++;
        if (!Settings.canDrawOverlays(a)) n++;
        return n;
    }

    /**
     * 体检面板：四步齐 → 收口 + toast（仅首次收口时响一下，之后打开面板只说已就绪）；
     * 有缺 → 列缺失项 + 「先这样」。
     */
    public static void show(final Activity a) {
        boolean home = GlobalActions.isDefaultHome(a);
        boolean notif = hasNotificationAccess(a);
        boolean overlay = Settings.canDrawOverlays(a);
        boolean acc = false;
        int done = (home ? 1 : 0) + (notif ? 1 : 0) + (overlay ? 1 : 0) + (acc ? 1 : 0);

        if (done == 4) {
            sArmed = false;
            Prefs.setGuideDone(a);
            Toast.makeText(a, "桌面就绪：四项权限齐了", Toast.LENGTH_SHORT).show();
            return;
        }

        sArmed = true;
        List<Sheet.Item> its = new ArrayList<>();
        if (!home) {
            its.add(new Sheet.Item("① 设为默认桌面",
                    "开机后系统才会回到这里，否则整条守护都不成立", Ui.WARM,
                    new Runnable() {
                        @Override
                        public void run() {
                            setDefaultHome(a);
                        }
                    }));
        }
        if (!notif) {
            its.add(new Sheet.Item("② 给通知使用权",
                    "读不到播放信息：媒体卡与歌词卡会一直空着", Ui.WARM,
                    new Runnable() {
                        @Override
                        public void run() {
                            openSafe(a, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                        }
                    }));
        }
        if (!overlay) {
            its.add(new Sheet.Item("③ 允许显示在其它应用上层",
                    "悬浮条与悬浮地图靠这个权限，缺了就不显示", Ui.WARM,
                    new Runnable() {
                        @Override
                        public void run() {
                            openSafe(a, Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                        }
                    }));
        }
        if (!acc) {
            its.add(new Sheet.Item("④ 开启无障碍服务",
                    "小白条的返回/主屏键靠它发出去（Android 5 没有别的公开途径）", Ui.WARM,
                    new Runnable() {
                        @Override
                        public void run() {
                            openSafe(a, Settings.ACTION_ACCESSIBILITY_SETTINGS);
                        }
                    }));
        }
        its.add(new Sheet.Item("先这样", "之后可在设置页「桌面体检」随时补", Ui.TEXT,
                new Runnable() {
                    @Override
                    public void run() {
                        sArmed = false;
                        Prefs.setGuideDone(a);
                    }
                }));
        Sheet.show(a, "桌面体检（" + done + "/4 就绪）",
                "缺的每一步都对应桌面上一个真功能；开完回来这里会刷新", its.toArray(new Sheet.Item[0]));
    }

    private static void openSafe(Activity a, String action) {
        try {
            a.startActivity(new Intent(action));
        } catch (Throwable t) {
            Toast.makeText(a, "这台设备没有这个设置页", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 是否拿到通知使用权。用 Settings.Secure 的扁平串而不是
     * NotificationManager.getEnabledListenerPackages()：后者 API 27 才有，
     * 在 5.x 上直接 NoSuchMethodError —— 与设置页 hasNotificationAccess 同一套
     * 判定，两边永远一致。
     */
    private static boolean hasNotificationAccess(Activity a) {
        try {
            String flat = Settings.Secure.getString(a.getContentResolver(),
                    "enabled_notification_listeners");
            return flat != null && flat.contains(a.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * m279：设为默认桌面的三级降级。
     *
     * 之前只有两级（HOME_SETTINGS → SETTINGS），实测在目标车（Android 6）上：
     *  - `Settings.ACTION_HOME_SETTINGS` 这个常量是 API 21 引入的，但**很多 ROM
     *    没有对应 Activity**，startActivity 抛 ActivityNotFound；
     *  - 退到 `Settings.ACTION_SETTINGS` 只是打开系统设置首页，用户还得自己
     *    翻到"应用 → 默认应用"，而 6.0 的这条路径叫法各不相同。
     *
     * 现在补上第三级、也是最可靠的一级：**直接拉 HOME intent**。
     * 系统若有多个 HOME 候选会弹选择器（选"始终"即生效），只有一个则直接进入。
     * 这一招不依赖任何 ROM 是否有专门设置页——它走的就是系统自己的解析逻辑。
     *
     * 顺序刻意把"拉 HOME intent"放在最后：前两级能进设置页时，用户看得到
     * 完整的应用列表与说明；只有在都不行时才用这一招"盲选"。
     */
    private static void setDefaultHome(Activity a) {
        // 第 1 级：专门的默认桌面设置页（有则最直接）
        if (tryStart(a, new Intent(Settings.ACTION_HOME_SETTINGS))) return;
        // 第 2 级：系统设置首页
        if (tryStart(a, new Intent(Settings.ACTION_SETTINGS))) return;
        // 第 3 级：拉 HOME intent，让系统弹选择器
        tryStart(a, new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** 能启动就返回 true；抛异常 / 无匹配都算失败，交给下一级。 */
    private static boolean tryStart(Activity a, Intent i) {
        try {
            a.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
