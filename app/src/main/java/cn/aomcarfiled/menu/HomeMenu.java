package cn.aomcarfiled.menu;

import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.HomeActivity;
import cn.aomcarfiled.SettingsActivity;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.dock.DockMenu;
import cn.aomcarfiled.ui.PresetPicker;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.LayoutPreset;
import cn.aomcarfiled.widget.WidgetRegistry;

/**
 * m151：桌面空白长按菜单（自 HomeActivity 外迁，P2.2 收口，纯搬零行为变化）。
 * 宿主入口：HomeActivity.showDesktopMenu() 一行委托到 {@link #show}。
 * 附属面板（presetSheet/addSheet/dockSheet/openMapFromDesktop/killBackgrounds）
 * 全部只被本类菜单项调用，宿主侧旧私有方法已删。
 * 约定：宿主成员经 public 化直读直写（m31 同款），本类不持有状态。
 */
public final class HomeMenu {

    private HomeMenu() {}

    /** 长按桌面空白：全部应用 / 负一屏 / 组件增删 / 版式 / Dock / 地图 / 清理 / 设置。 */
    public static void show(HomeActivity a) {
        List<String> ids = Prefs.widgets(a);
        String sub = "当前布局：" + a.preset.name
                + (a.hiddenCount > 0 ? "，收起 " + a.hiddenCount + " 个组件" : "");

        /*
         * 卡数平时是自动算的，但有两种情况自动值不合心意：
         *   · 组件明明还有，版式却因为"每列至少两张"这类取舍没开新格；
         *   · 用户想给某一列留白（三张卡摆成上二下空）。
         * 所以给两个手动口子，同时守住两条线：不超过物理容量（每张至少 84dp 高）、
         * 不少于一张（桌面不能空成一整块）。
         *
         * 不满足条件的项**不出现**，而不是置灰：车机上灰字和正常字看着一样，
         * 点下去没反应比压根没有这一项更让人困惑。
         */
        int cap = a.preset.capacity(a, a.contentWidth(), a.contentHeight());
        int maxCards = Math.max(1, Math.min(ids.size() > 0 ? ids.size() : 1, cap));
        List<Sheet.Item> its = new ArrayList<>();

        /*
         * 「全部应用」放在第一位，而且不管 Dock 栏显不显示都在。
         *
         * Dock 栏藏起来时桌面右下角会有一个兜底圆钮，但圆钮是自绘的、没有文字，
         * 用户不一定认得出它是入口。长按空白叫出这个菜单是同样可达的第二条路，
         * 里面写着字，就一定有人能找到。两条路都留着，比只有一条稳。
         */
        its.add(new Sheet.Item("全部应用", "打开应用抽屉", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                a.openDrawer();
            }
        }));
        // m149：统一叫「负一屏」（旧名「菜园」只是代码里的内部代号，不再示人）。
        if (Prefs.gardenEnabled(a)) its.add(new Sheet.Item("负一屏", "壁纸 + 大时钟 + 歌词，底部带天气与系统状态", Ui.TEXT,
                new Runnable() {
            @Override
            public void run() {
                a.openGarden();
            }
        }));
        its.add(new Sheet.Item("添加组件", "放到下一个空格子", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                addSheet(a);
            }
        }));
        if (a.slotCount < maxCards) {
            its.add(new Sheet.Item("多摆一张",
                    "还有 " + (maxCards - a.slotCount) + " 张可以摆出来", Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    a.stepCardCount(1);
                }
            }));
        }
        if (a.slotCount > 1) {
            final String lastCard = (a.slotCount - 1) < ids.size()
                    ? WidgetRegistry.labelOf(ids.get(a.slotCount - 1)) : "最后一张";
            its.add(new Sheet.Item("收起一张", "把「" + lastCard + "」收起来，组件不会丢", Ui.TEXT,
                    new Runnable() {
                @Override
                public void run() {
                    a.stepCardCount(-1);
                }
            }));
        }
        its.add(new Sheet.Item("换一个布局", "主副 / 一主2卡 / 三卡布局 / 仪表盘 / 竖屏", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                presetSheet(a);
            }
        }));
        its.add(new Sheet.Item("Dock 栏", "当前位置：" + DockMenu.sideLabel(Prefs.dockSide(a))
                + " · " + Prefs.dockCount(a) + " 个应用，可调方位 / 格数 / 宽窄", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                dockSheet(a);
            }
        }));
        /*
         * 地图的入口必须留在这里。
         *
         * 贴位精确之后（见 compat/MapFloat：w/h 其实装右/下边界），悬浮地图会
         * **铺满整块地图位** —— 那块区域完全属于高德的悬浮窗，点、长按都被它
         * 吃掉，我们连"长按地图位出菜单"这条路都没有了。所以地图相关的设置
         * （贴位方式、悬浮窗权限、打开地图）只能从这个菜单进。
         */
        its.add(new Sheet.Item("地图", mapHint(a), Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                openMapFromDesktop(a);
            }
        }));
        its.add(new Sheet.Item("一键清理后台", "请求结束后台应用；系统可能拒绝部分请求，以实际为准",
                Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                killBackgrounds(a);
            }
        }));
        its.add(new Sheet.Item("桌面设置", "默认桌面、返回键、三键导航", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                SettingsActivity.open(a);
            }
        }));
        Sheet.show(a, "桌面", sub, its.toArray(new Sheet.Item[0]));
    }

    /** 布局预设选择。用缩略图而不是文字列表 —— 理由见 PresetPicker。 */
    public static void presetSheet(HomeActivity a) {
        PresetPicker.show(a, Prefs.widgets(a).size(), a.contentWidth(), a.contentHeight(),
                new PresetPicker.OnPick() {
                    @Override
                    public void onPick(String presetId) {
                        // 面板已按目标方向落盘；这里仅刷新当前方向，不能覆盖另一套配置。
                        a.populate();
                    }
                });
    }

    /** 添加组件：列出还没放上桌面的。 */
    public static void addSheet(HomeActivity a) {
        List<String> cur = Prefs.widgets(a);
        List<Sheet.Item> acts = new ArrayList<>();
        for (final WidgetRegistry.Entry e : WidgetRegistry.catalog()) {
            if (cur.contains(e.id)) continue;
            acts.add(new Sheet.Item(e.label, e.desc, Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    Prefs.addWidget(a, e.id);
                    a.populate();
                }
            }));
        }
        String hint = acts.size() == 1
                ? "所有组件都已经在桌面上了"
                : "选一个放到桌面上";
        Sheet.show(a, "添加组件", hint, acts.toArray(new Sheet.Item[0]));
    }

    /** Dock 栏的方位与宽窄。面板本体在 dock.DockMenu，桌面和设置页共用一份文案。 */
    public static void dockSheet(HomeActivity a) {
        DockMenu.showAppearance(a, new Runnable() {
            @Override
            public void run() {
                a.applyChrome();
                a.populate();
            }
        });
    }

    /** 桌面菜单里「地图」那一项的副标题：如实说出当前是什么状态。 */
    private static String mapHint(HomeActivity a) {
        if (a.mapPkg == null) return "没装地图应用：装了才能浮在地图位里";
        if (!a.preset.hasMap) return "当前布局没有地图位，换「主副 / 一主2卡」才有";
        return "拖小白条改地图区域；这里管贴位方式和悬浮窗权限";
    }

    /** 桌面菜单 → 地图：有地图位就直接进地图菜单，没有就说清怎么才有。 */
    public static void openMapFromDesktop(HomeActivity a) {
        if (a.mapPkg == null) {
            a.openMap();
            return;
        }
        if (!a.preset.hasMap) {
            Sheet.show(a, "当前布局没有地图位",
                    "地图位在「主副 / 一主2卡 / 三卡布局」里有",
                    new Sheet.Item("换到一主2卡", "左边留出地图区域", Ui.ACCENT, new Runnable() {
                        @Override
                        public void run() {
                            Prefs.setPreset(a, LayoutPreset.DEFAULT);
                            Prefs.resetSlotTrim(a);
                            a.preset = LayoutPreset.byId(Prefs.preset(a));
                            a.populate();
                        }
                    }),
                    new Sheet.Item("打开地图", "全屏打开，不进地图位", Ui.TEXT, new Runnable() {
                        @Override
                        public void run() {
                            a.openMap();
                        }
                    }));
            return;
        }
        a.showMapMenu(a.mapPkg);
    }

    /**
     * 一键清理后台（M6）：逐包请求 killBackgroundProcesses。平台语义就是
     * "请求"——系统对前台/系统/常驻进程会直接拒绝，所以文案与返回提示都
     * 说"已请求"，不假装"已清理"。保留本应用与系统包（android / systemui /
     * 原厂桌面 com.mcar.auto / com.yftech.launcher），杀它们的下场是黑屏或
     * 守护打架。
     */
    public static void killBackgrounds(HomeActivity a) {
        android.app.ActivityManager am =
                (android.app.ActivityManager) a.getSystemService(a.ACTIVITY_SERVICE);
        java.util.Set<String> keep = new java.util.HashSet<>(java.util.Arrays.asList(
                a.getPackageName(), "android", "com.android.systemui",
                "com.mcar.auto", "com.yftech.launcher"));
        int asked = 0;
        try {
            List<android.app.ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
            if (ps != null) {
                for (android.app.ActivityManager.RunningAppProcessInfo p : ps) {
                    if (p == null || p.pkgList == null) continue;
                    for (String pkg : p.pkgList) {
                        if (keep.contains(pkg)) continue;
                        try {
                            am.killBackgroundProcesses(pkg);
                            asked++;
                        } catch (Throwable ignore) { }
                    }
                }
            }
        } catch (Throwable ignore) { }
        Sheet.show(a, "一键清理", "已请求结束 " + asked + " 个后台进程（系统可能拒绝部分，不保证全清）",
                new Sheet.Item("知道了", Ui.TEXT, null));
    }
}
