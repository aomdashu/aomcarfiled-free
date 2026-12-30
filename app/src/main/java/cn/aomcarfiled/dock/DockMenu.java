package cn.aomcarfiled.dock;

import android.app.Activity;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.AppDrawerActivity;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * Dock 栏的两个面板：长按一格的菜单、以及外观（方位 / 宽窄）设置。
 *
 * 从 {@code HomeActivity} 和 {@code ui/ShellMenu} 搬过来的。原来这两半分别在
 * 两个包里：长按菜单写在 1100 行的 HomeActivity 里，外观面板写在通用菜单工具类里，
 * 一个做 Dock 的人要翻两个文件才能知道"这一格能干什么"。
 *
 * 搬出来之后 HomeActivity 那边只剩三行接线，Dock 相关的文案、动作、落盘规则全在
 * 同一个包里，改名和改行为不会漏掉另一处。
 */
public final class DockMenu {

    private DockMenu() {}

    /**
     * 打开应用选择页的请求码。
     *
     * 由本类自己持有、自己解析：宿主只需要把 {@code onActivityResult} 原样交回
     * {@link #applyPick}，不用再记一个常量、也不用知道回传的字段叫什么。
     */
    public static final int REQ_PICK = 0x0D0C;

    /**
     * 长按 Dock 栏某一格。
     *
     * 只有两个动作，故意不给"添加/排序"之类的批量管理 —— 批量管理属于设置页，
     * 长按是"我就要改这一个"的即时操作，选项一多就变成另一个设置页。
     *
     * @param index    这一格在 {@link Prefs#dock} 里的下标
     * @param key      落盘键（内置项是 __dial 这类，应用是包名）
     * @param label    人看的名字，用作面板标题
     * @param onChange 改完之后的回调，宿主负责重画
     */
    public static void showItemMenu(final Activity a, final int index, final String key,
                                    String label, final Runnable onChange) {
        // 标题三级兜底：图标自己的标签 → 内置项的中文名 → "这一格"。
        // 内置项（__dial 之类）在任何地方都不该以键名示人。
        String name = label;
        if (name == null || name.length() == 0) name = DockStore.builtinLabel(key);
        if (name == null) name = "这一格";
        final String shown = name;
        Sheet.show(a, shown, "长按的图标",
                new Sheet.Item("更换应用", "另选一个应用放进这一格", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        Intent i = new Intent(a, AppDrawerActivity.class);
                        i.putExtra(AppDrawerActivity.EXTRA_PICK, true);
                        i.putExtra(AppDrawerActivity.EXTRA_PICK_INDEX, index);
                        i.putExtra(AppDrawerActivity.EXTRA_PICK_TITLE, shown);
                        a.startActivityForResult(i, REQ_PICK);
                    }
                }),
                new Sheet.Item("从 Dock 栏移除", "这一格不再出现", Ui.WARN, new Runnable() {
                    @Override
                    public void run() {
                        if (DockStore.removeKey(a, key) >= 0 && onChange != null) onChange.run();
                    }
                }));
    }

    /**
     * 打开选择页，给 Dock 栏末尾加一格（虚线「+」那一格的动作）。
     *
     * 和「更换应用」共用同一个选择页与同一个请求码，区别只在回传的
     * {@code pick_index = -1}：选择页靠它区分"换掉某一格"和"加到末尾"，
     * {@link #applyPick} 靠它分流。再加一个请求码就要在宿主里多一条 if，
     * 而这两件事本来就是同一个动作的两个方向。
     */
    public static void openPickerForAdd(Activity a) {
        Intent i = new Intent(a, AppDrawerActivity.class);
        i.putExtra(AppDrawerActivity.EXTRA_PICK, true);
        i.putExtra(AppDrawerActivity.EXTRA_PICK_INDEX, -1);
        a.startActivityForResult(i, REQ_PICK);
    }

    /**
     * 应用选择页回来的结果。
     *
     * @return 配置是否变了。没变（用户按了返回、或下标越界）就不该触发重画。
     */
    public static boolean applyPick(Activity a, int req, int res, Intent data) {
        if (req != REQ_PICK || res != Activity.RESULT_OK || data == null) return false;
        String pkg = data.getStringExtra(AppDrawerActivity.EXTRA_PICK_PKG);
        int index = data.getIntExtra(AppDrawerActivity.EXTRA_PICK_INDEX, -1);
        if (index < 0) {
            boolean added = DockStore.addAtEnd(a, pkg);
            /*
             * 已经在栏里时给一句说明。
             *
             * 不加提示的话，用户点完应用回来什么都没变 —— 分不清是"没点中"还是
             * "加了但位置没动"，通常的下一步是再点一次。一句话比一次重试便宜。
             */
            if (!added) {
                android.widget.Toast.makeText(a, "这个应用已经在 Dock 栏里了",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
            return added;
        }
        return DockStore.replaceAt(a, index, pkg);
    }

    /**
     * 外观面板：方位 + 宽窄。
     *
     * 每一项点完都重新 pop 一次自己（而不是关掉）：这两项都是"调参数"，用户经常
     * 连着改两下（先换方位再换宽窄），每改一次就得重新长按进来一次很烦。
     *
     * @param onChange 参数改了之后的回调，宿主负责重排 + 重建。
     */
    public static void showAppearance(final Activity a, final Runnable onChange) {
        Sheet.show(a, "Dock 栏", "位置与宽度分别设置",
                new Sheet.Item("位置：" + sideLabel(Prefs.dockSide(a)), Ui.TEXT, new Runnable() {
                    @Override public void run() { showPositionSheet(a, onChange); }
                }),
                new Sheet.Item("宽度：" + DockMetrics.gearLabel(Prefs.dockGear(a)), Ui.TEXT,
                        new Runnable() {
                            @Override public void run() { showWidthSheet(a, onChange); }
                        }));
    }

    /**
     * 位置选择只修改方位，宽度与应用数量保持各自独立。
     *
     * m259 用户「主页 dock 栏只能左侧和底栏」：位置档位收敛为**左侧 / 底部**两项，
     * 「隐藏」从本面板撤掉。
     *
     * 为什么撤「隐藏」而不是留着：m255 起已有独立的「主页启用 Dock 栏」总开关，
     * 而 hidden 会把用户选过的方位冲掉（下次打开回不到 left/bottom），
     * 两个入口干同一件事却只有开关是可逆的 —— 留 hidden 等于留一条会丢配置的旧路。
     * 注意这里只改**暴露面**：dock_side=hidden 的读侧兼容一律保留
     * （HomeActivity.dockVisible / placeDot 的 hidden 兜底分支不动），
     * 存量用户的旧值照样被当成「没有栏」处理，不会出现栏挂在半空。
     *
     * 右侧同理：底层 right 分支完整（HomeActivity.applyChrome 的 vertical 两向、
     * Pages 布局预览的扣宽都在），只是不给入口——将来做右舵模式加回一个 Item 即可。
     */
    public static void showPositionSheet(final Activity a, final Runnable onChange) {
        final String cur = Prefs.dockSide(a);
        final int thick = DockMetrics.thickDp(Prefs.dockGear(a));

        List<Sheet.Item> acts = new ArrayList<>();
        acts.add(new Sheet.Item("左侧",
                "竖向排列，组件区多出 " + thick + "dp 高",
                "left".equals(cur) ? Ui.ACCENT : Ui.TEXT, pick(a, "left", onChange)));
        acts.add(new Sheet.Item("底部",
                "横排贴底；左边应用图标、右边控制中心（与侧栏互斥）",
                "bottom".equals(cur) ? Ui.ACCENT : Ui.TEXT, pick(a, "bottom", onChange)));

        Sheet.show(a, "Dock 位置", "当前位置：" + sideLabel(cur), acts.toArray(new Sheet.Item[0]));
    }

    /**
     * Dock 宽度：三档平铺，一击直达，选完仍留在本面板方便连调。
     *
     * m195 用户「删除宽档及以上」：宽档（88dp）与 76dp 两档已删。
     * m196 用户「只剩 3 档，无需全部档位二级页面，直接在设置内选择」：
     * 三档本来就一屏放得下，「全部档位…」那个二级页面纯属多一跳，连同
     * showWidthGearsSheet 一并删掉。档位名同时改成小 / 中 / 大（DockMetrics.gearLabel）。
     */
    public static void showWidthSheet(final Activity a, final Runnable onChange) {
        final int cur = Prefs.dockGear(a);
        /*
         * m701：档位选择"点了不落盘"的可观测点（debug 包）。
         * 只在打开面板时打一行当前值 —— 之后每条 item 的回调各打一行，
         * 一次点击就能分辨是「没回调」还是「回调了没写进去」。
         */
        if (cn.aomcarfiled.BuildConfig.DEBUG) {
            android.util.Log.d("aomcarfiled.DockGear", "open sheet cur=" + cur);
        }
        String[] names = {"小", "中", "大"};
        List<Sheet.Item> acts = new ArrayList<>();
        for (int gear = 0; gear < DockMetrics.gearCount(); gear++) {
            final int g = gear;
            acts.add(new Sheet.Item(names[gear],
                    DockMetrics.sizeLabel(gear),
                    cur == gear ? Ui.ACCENT : Ui.TEXT,
                    new Runnable() {
                        @Override public void run() {
                            if (cn.aomcarfiled.BuildConfig.DEBUG) {
                                android.util.Log.d("aomcarfiled.DockGear",
                                        "item tap gear=" + g + " before=" + Prefs.dockGear(a));
                            }
                            Prefs.setDockGear(a, g);
                            if (cn.aomcarfiled.BuildConfig.DEBUG) {
                                android.util.Log.d("aomcarfiled.DockGear",
                                        "after write=" + Prefs.dockGear(a));
                            }
                            if (onChange != null) onChange.run();
                            showWidthSheet(a, onChange);
                        }
                    }));
        }
        Sheet.show(a, "Dock 宽度",
                "当前：" + DockMetrics.gearLabel(cur) + " · "
                        + DockMetrics.thickDp(cur) + "dp",
                acts.toArray(new Sheet.Item[0]));
    }

    /**
     * 应用数量：一次点中，不循环。
     *
     * 第一版做成了"点一下换下一档"的循环项，和上面那条宽窄一样。宽窄只有两档、
     * 点错了再点一下就回来；格数有 3~6 四档，多点一下要连点三次才绕回原值 ——
     * 用户直接说"循环不好用"。所以单独弹一层列表：当前值高亮，点哪个是哪个，
     * 不确定的时候还能看清每档的后果。
     *
     * 桌面菜单、设置页的 Dock 卡、设置页的「Dock 应用数量」卡都走这一个入口，
     * 三处文案和落盘规则只有一份。
     */
    public static void showCountSheet(final Activity a, final Runnable onChange) {
        final int cur = Prefs.dockCount(a);
        final int have = Prefs.dock(a).size();

        List<Sheet.Item> acts = new ArrayList<>();
        for (int n = Prefs.DOCK_COUNT_MIN; n <= Prefs.DOCK_COUNT_MAX; n++) {
            final int v = n;
            /*
             * 一行说完，不给两行的 hint。
             *
             * 四档 + 取消在 720p 上正好一屏；一旦每项多一行说明，整组就被顶出
             * 可视区，最后那一档又要靠滚动才看得见。后果写进同一行的括号里、
             * 用颜色区分（要删应用的档标红），信息一点没少，高度省了一半。
             */
            String label;
            int color;
            if (v == cur) {
                label = v + " 个应用 · 当前";
                color = Ui.ACCENT;
            } else if (v < have) {
                label = v + " 个应用 · 会移除末尾 " + (have - v) + " 个";
                color = Ui.WARN;
            } else if (v > have) {
                label = v + " 个应用 · 空 " + (v - have) + " 格放加号";
                color = Ui.TEXT;
            } else {
                label = v + " 个应用 · 刚好放满";
                color = Ui.TEXT;
            }
            acts.add(new Sheet.Item(label, color, new Runnable() {
                @Override
                public void run() {
                    int cut = DockStore.setCount(a, v);
                    if (cut > 0) {
                        android.widget.Toast.makeText(a, "已移除末尾 " + cut + " 个应用",
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                    if (onChange != null) onChange.run();
                    showCountSheet(a, onChange);
                }
            }));
        }
        Sheet.show(a, "应用数量",
                "Dock 栏固定几格（" + Prefs.DOCK_COUNT_MIN + "~" + Prefs.DOCK_COUNT_MAX + "）",
                acts.toArray(new Sheet.Item[0]));
    }

    /**
     * m229：底部栏（独立配置）的应用数量面板。与侧栏 Dock 的
     * {@link #showCountSheet} 分开——两套各自记忆，互不影响。
     */
    public static void showBottomCountSheet(final Activity a, final Runnable onChange) {
        int cur = cn.aomcarfiled.data.BottomDockStore.count(a);
        int max = cn.aomcarfiled.data.BottomDockStore.maxCount();
        List<Sheet.Item> acts = new ArrayList<>();
        for (int n = 1; n <= max; n++) {
            final int v = n;
            acts.add(new Sheet.Item(v + " 个应用" + (v == cur ? " · 当前" : ""),
                    v == cur ? Ui.ACCENT : Ui.TEXT, new Runnable() {
                        @Override public void run() {
                            cn.aomcarfiled.data.BottomDockStore.setCount(a, v);
                            if (onChange != null) onChange.run();
                            showBottomCountSheet(a, onChange);
                        }
                    }));
        }
        Sheet.show(a, "底部栏应用数量", "独立配置（1~" + max + "）",
                acts.toArray(new Sheet.Item[0]));
    }

    private static Runnable pick(final Activity a, final String side, final Runnable onChange) {
        return new Runnable() {
            @Override
            public void run() {
                Prefs.setDockSide(a, side);
                if (onChange != null) onChange.run();
                showPositionSheet(a, onChange);
            }
        };
    }

    public static String sideLabel(String side) {
        switch (side) {
            case "left":   return "左侧";
            case "right":  return "右侧";
            case "bottom": return "底部";
            case "hidden": return "已隐藏";
            default:       return "左侧";
        }
    }
}
