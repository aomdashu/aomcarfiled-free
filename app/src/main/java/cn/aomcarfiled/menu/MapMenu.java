package cn.aomcarfiled.menu;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.AppDrawerActivity;
import cn.aomcarfiled.HomeActivity;
import cn.aomcarfiled.compat.MapFloat;
import cn.aomcarfiled.compat.MapLauncher;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * m153：地图菜单家族（自 HomeActivity 外迁，纯搬零行为变化）。
 * 宿主入口：openMap()（地图位轻点/没装地图的说明弹窗）与
 * showMapMenu(pkg)（地图位长按菜单）各一行委托到本类；
 * 偏移补偿两面板（offsetSheet/offsetAdjust）只被 show 的菜单项调用，
 * 宿主侧旧私有方法已删。
 * 贴位回传走宿主新增的 postMapSync()（mapSlotView 就绪后补发一次贴位）。
 */
public final class MapMenu {

    private MapMenu() {}

    /**
     * 地图位轻点 / 菜单「打开」都走这里。
     *
     * m218：新装（尚未关联地图）时第一次点地图区，先弹面板引导用户把要用的地图
     * 应用关联上——这样桌面才知道该拉起谁、贴位广播该发给谁。关联一次后记住，
     * 之后点地图区直接打开；用户也可以选「暂不关联」先直接打开，不把它变成死路。
     */
    public static void open(final HomeActivity a) {
        if (Prefs.mapPackage(a).isEmpty()) {
            Sheet.show(a, "关联地图应用", "点地图区前先选一个要用的地图（推荐高德车机版），之后直接打开",
                    new Sheet.Item("选择地图应用", "选中后记住，下次点这里直接打开", Ui.ACCENT, new Runnable() {
                        @Override public void run() {
                            Intent pick = new Intent(a, AppDrawerActivity.class);
                            pick.putExtra(AppDrawerActivity.EXTRA_PICK, true);
                            pick.putExtra(AppDrawerActivity.EXTRA_PICK_ASSOCIATION, true);
                            pick.putExtra(AppDrawerActivity.EXTRA_PICK_TITLE, "关联地图应用");
                            a.startActivityForResult(pick, HomeActivity.REQ_MAP_BIND);
                        }
                    }),
                    new Sheet.Item("暂不关联，直接打开", "本次仍按自动选择拉起地图", Ui.TEXT, new Runnable() {
                        @Override public void run() {
                            openDirect(a);
                        }
                    }));
            return;
        }
        openDirect(a);
    }

    /**
     * 关联已就绪（或用户选择暂不关联）：真正拉起地图，没装则给说明。
     *
     * <p>m308（用户「地图没开启时，点击地图后需要补一个自动返回桌面的」）：
     * 走 {@link MapLauncher#openWithReturnHome} —— 拉起后会延时把桌面带回前台，
     * 地图以自己的悬浮窗留在原地图位上。地图位这块区域的用途就是「显示地图」，
     * 不是「跳到地图应用里去操作」。
     */
    private static void openDirect(HomeActivity a) {
        if (MapLauncher.openWithReturnHome(a)) return;
        Sheet.show(a, "没找到地图应用", "地图位只是留个空位，真正的地图要你自己装",
                new Sheet.Item("高德地图车机版", "装好后地图会浮在这块位置上", Ui.ACCENT, null));
    }

    /** 从应用选择页回传的地图包名落盘（校验可启动、排除自己）。返回 true 表示已消费。 */
    public static boolean onBindResult(Activity a, int req, int res, Intent data) {
        if (req != HomeActivity.REQ_MAP_BIND) return false;
        if (res == Activity.RESULT_OK && data != null) {
            String pkg = data.getStringExtra(AppDrawerActivity.EXTRA_PICK_PKG);
            if (pkg != null && !pkg.equals(a.getPackageName())
                    && a.getPackageManager().getLaunchIntentForPackage(pkg) != null) {
                Prefs.setMapPackage(a, pkg);
                Toast.makeText(a, "已关联 " + MapLauncher.label(a, pkg) + "，点地图区直接打开",
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(a, "请选择可启动的其他应用", Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }

    /**
     * 地图位的长按菜单。
     *
     * 起因是"悬浮高德不显示"这条反馈：地图的悬浮窗是地图应用**自己**画的，
     * 6.0 起它要悬浮窗权限，侧载装上默认没有，浮不出来还不报错。
     * 桌面能做的是把这件事显性化——查 AppOps，没授权就提醒，并直达授权页；
     * 查不了（老 ROM、反射失败）就当已授权，宁可少提醒不误报。
     */
    public static void show(HomeActivity a, final String pkg) {
        if (pkg == null) {
            open(a);      // 没装地图，长按和轻点说一样的话
            return;
        }
        String name = MapLauncher.label(a, pkg);
        boolean overlayOk = MapLauncher.overlayGranted(a, pkg);
        List<Sheet.Item> items = new ArrayList<>();
        items.add(new Sheet.Item("打开 " + name, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                open(a);
            }
        }));
        if (!overlayOk) {
            items.add(new Sheet.Item("悬浮没显示？去开悬浮窗权限",
                    name + "还没有「显示在其他应用上层」的授权，悬浮版地图也浮不出来",
                    Ui.ACCENT, new Runnable() {
                @Override
                public void run() {
                    MapLauncher.openOverlaySettings(a, pkg);
                }
            }));
        }
        /*
         * 贴位方式留一个手动挡。
         *
         * 实测高德把 w/h 当右/下边界（见 compat/MapFloat 的注释），但这不是公开契约，
         * 换个高德版本就可能反过来。出错的表现很好认：地图缩在左上角一小块（我们发右/下
         * 边界、它当宽高用）或溢出地图位（反过来）。车机上没法调试，给个开关比让用户重装强。
         */
        final int rectMode = Prefs.mapRectMode(a);
        boolean precise = rectMode == MapFloat.MODE_RIGHT_BOTTOM;
        items.add(new Sheet.Item(
                precise ? "地图贴位：精确（默认）" : "地图贴位：兼容",
                precise ? "地图铺满整块地图位；若某版高德只缩在左上角，点这里换兼容"
                        : "按宽高解释；若地图溢出地图位，点这里换回精确",
                Ui.TEXT_DIM, new Runnable() {
            @Override
            public void run() {
                int m = Prefs.mapRectMode(a);
                Prefs.setMapRectMode(a,
                        m == MapFloat.MODE_RIGHT_BOTTOM
                                ? MapFloat.MODE_WIDTH_HEIGHT
                                : MapFloat.MODE_RIGHT_BOTTOM);
                a.postMapSync();
            }
        }));
        /*
         * m26 偏移补偿入口：某些机型/高德版本上地图窗口整体偏离地图位——
         * 贴位方式换档解决不了方向性的偏，给 X/Y 平移补偿由用户按实观感调。
         */
        items.add(new Sheet.Item("悬浮地图偏移补偿",
                "地图窗口整体偏出地图位时使用（X/Y 平移）",
                (Prefs.mapOffsetX(a) != 0 || Prefs.mapOffsetY(a) != 0)
                        ? Ui.ACCENT : Ui.TEXT_DIM, new Runnable() {
            @Override
            public void run() {
                offsetSheet(a);
            }
        }));
        items.add(new Sheet.Item("应用信息", "清理数据、卸载都在这里", Ui.TEXT_DIM, new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + pkg));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    a.startActivity(i);
                } catch (Throwable ignore) {
                }
            }
        }));
        Sheet.show(a, name, overlayOk
                        ? "轻点打开地图；拖分隔条上的小白条改地图区域"
                        : "悬浮窗权限没给：地图浮不出来大多是这个原因",
                items.toArray(new Sheet.Item[items.size()]));
    }

    /**
     * 悬浮地图偏移补偿主面板（m26，参考图同款结构：标题 + X/Y 行 + 重置）。
     *
     * 改动即时落盘，但地图要在面板关闭后才会重新贴位（菜单开着时地图本来
     * 就在避让）——onSheetHidden 的 mapSync 会带上新偏移。
     */
    private static void offsetSheet(HomeActivity a) {
        int x = Prefs.mapOffsetX(a), y = Prefs.mapOffsetY(a);
        List<Sheet.Item> items = new ArrayList<>();
        items.add(new Sheet.Item("补偿X坐标：" + x + " px",
                "正值右移、负值左移；点击进单轴面板逐档调",
                x == 0 ? Ui.TEXT : Ui.ACCENT, new Runnable() {
            @Override public void run() { offsetAdjust(a, true); }
        }));
        items.add(new Sheet.Item("补偿Y坐标：" + y + " px",
                "正值下移、负值上移；点击进单轴面板逐档调",
                y == 0 ? Ui.TEXT : Ui.ACCENT, new Runnable() {
            @Override public void run() { offsetAdjust(a, false); }
        }));
        items.add(new Sheet.Item("重置", "X/Y 全部归零，回到默认贴合地图位",
                Ui.TEXT_DIM, new Runnable() {
            @Override public void run() {
                Prefs.setMapOffsetX(a, 0);
                Prefs.setMapOffsetY(a, 0);
                a.postMapSync();
                offsetSheet(a);
            }
        }));
        Sheet.show(a, "悬浮地图偏移补偿", "悬浮地图有出现位置偏移时使用；关闭面板后地图重新贴位",
                items.toArray(new Sheet.Item[items.size()]));
    }

    /**
     * 单轴调整面板（m28 起走 Sheet.showStepper 通用步进面板）。
     * 落盘仍在本类：步进累加 ±500 封顶，改完 mapSync 重新贴位。
     */
    private static void offsetAdjust(HomeActivity a, final boolean xAxis) {
        // m716：用 Sheet 的自定义接口，不用 java.util.function（API 24 才有，车机是 23）
        Sheet.IntSrc current = () -> xAxis
                ? Prefs.mapOffsetX(a) : Prefs.mapOffsetY(a);
        Sheet.IntAct apply = step -> {
            int next = Math.max(-500, Math.min(500, current.get() + step));
            if (xAxis) Prefs.setMapOffsetX(a, next);
            else Prefs.setMapOffsetY(a, next);
            a.postMapSync();
        };
        Sheet.showStepper(a, "补偿" + (xAxis ? "X" : "Y") + "坐标", " px",
                current, new int[]{-50, -10, -2, 2, 10, 50}, apply,
                () -> apply.accept(-current.get()));
    }
}
