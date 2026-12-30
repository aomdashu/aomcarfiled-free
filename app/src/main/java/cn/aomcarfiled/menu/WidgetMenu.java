package cn.aomcarfiled.menu;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.HomeActivity;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.LyricMenu;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.WidgetRegistry;
import cn.aomcarfiled.widget.WidgetView;

/**
 * m151：组件长按菜单（自 HomeActivity 外迁，P2.2 收口，纯搬零行为变化）。
 * 宿主入口：HomeActivity.showWidgetMenu(wv) 一行委托到 {@link #show}。
 * 「歌词…」二级面板本体在 ui.LyricMenu；透明度面板在 {@link #perAlphaSheet}；
 * 「设置家/公司」目的地编辑在 {@link #editDest}（SlotGrid 白条菜单也调它）。
 */
public final class WidgetMenu {

    private WidgetMenu() {}

    /**
     * 长按组件的操作浮层。
     *
     * <h3>m304：卡片菜单里不再有「添加组件 / 移除这个组件」</h3>
     *
     * 用户「长按不显示添加组件和删除组件按钮，避免误触」。
     *
     * 起因是实的：m303 做白条时，一次拖动误触弹出媒体卡菜单，顺手点了「移除这个组件」，
     * 音乐卡就消失了 —— 而当时以为只是菜单弹出来。
     *
     * 为什么删而不是加二次确认：卡片菜单的场景是「调整这张卡」（透明度、目的地、歌词版本），
     * 而增删卡是**桌面级**动作，混在单卡菜单里天然容易被当成"这张卡的设置"。
     * 现在把它们收到桌面级入口，层级清楚：
     *
     *   · 添加组件 → 桌面长按菜单（HomeMenu.addSheet）与空槽的「+」格（EmptySlotView）
     *   · 移除组件 → 桌面长按菜单里的「收起一张」（只藏不删，随时可恢复）
     *
     * 于是「移除即丢失」这条路径在 UI 上彻底没有了，误触最多是收起，点一下就能回来。
     */
    public static void show(HomeActivity a, final WidgetView wv) {
        if (wv == null) return;
        /*
         * 导航卡（nav）里装着常用目的地，所以"设置家/公司"要挂在它身上。
         * 合并前这是 DestWidget 自己一张卡；合并后它只是导航卡里的一块，
         * 但用户想改目的地的路径没变 —— 还是长按那张卡。
         */
        if ("nav".equals(wv.id())) {
            // 目的地卡的专属操作排在最前：这是它长按菜单存在的意义
            /*
             * m304：原来这里还有「移除这个组件」与「添加组件」两项，已按用户要求删除
             * （见 {@link #show} 类注释）。导航卡只剩目的地编辑 + 样式。
             */
            Sheet.show(a, "导航卡", "轻点家/公司直接导航；在这里改目的地",
                    new Sheet.Item("设置「家」",
                            Prefs.destHome(a).length() == 0 ? "还没设置" : Prefs.destHome(a),
                            Ui.TEXT, new Runnable() {
                        @Override
                        public void run() {
                            editDest(a, true);
                        }
                    }),
                    new Sheet.Item("设置「公司」",
                            Prefs.destWork(a).length() == 0 ? "还没设置" : Prefs.destWork(a),
                            Ui.TEXT, new Runnable() {
                        @Override
                        public void run() {
                            editDest(a, false);
                        }
                    }),
                    new Sheet.Item("这张卡的样式", "透明度，当前：" + perAlphaLabel(a, wv.id()), Ui.TEXT,
                            new Runnable() {
                        @Override
                        public void run() {
                            perAlphaSheet(a, wv.id());
                        }
                    }));
            return;
        }
        /*
         * m434（用户「长按时间卡片可以选择表盘样式」）：时间卡长按**直接**弹
         * 样式面板，不再先弹通用菜单。
         *
         * 为什么不挂在通用菜单里当一项：用户明确要的是"长按就能选样式"，
         * 多一层点击等于把最常用的操作藏起来。通用菜单里那两类（透明度、
         * 移除）对时间卡的优先级远低于换样式。
         *
         * 样式面板之外仍保留"这张卡的样式（透明度）"入口 —— 通过面板内
         * 不给，它留在设置页里（组件设置 → 时间卡片），不会丢失。
         */
        if ("time".equals(wv.id())) {
            ClockStyleMenu.show(a, new Runnable() {
                @Override public void run() {
                    /*
                     * 样式改了必须整卡重建：几何随 dial/mini 变（时钟盒高、
                     * 摘要行位置、天气缩放），只 invalidate() 会按旧几何画新样式。
                     *
                     * 走 populate() 而不是 applyLayout()：前者是本类其它入口
                     * （perAlphaSheet / editDest）已在用的公开重建口，
                     * applyLayout 是 HomeActivity 的私有实现。
                     */
                    a.populate();
                }
            });
            return;
        }
        List<Sheet.Item> wIts = new ArrayList<>();
        if ("lyric".equals(wv.id()) || "media".equals(wv.id())) {
            /*
             * 歌词卡的专属入口（M5）：换版本/对时/这首不显示收进 LyricMenu 一层，
             * 这里只留一个门。media 组合卡里的歌词区也走这个门——桌面上词
             * 大多长在组合卡里，入口只挂独立卡等于没有入口。
             */
            wIts.add(new Sheet.Item("歌词…", "换版本 · 对时 · 这首不显示", Ui.ACCENT,
                    new Runnable() {
                        @Override
                        public void run() {
                            LyricMenu.show(a);
                        }
                    }));
        }
        /*
         * m304：这里原来有「移除这个组件」与「添加组件」，已按用户要求删除。
         *
         * 误触代价太高：删掉之后卡就不在 widgets 里了，只能去「添加组件」手动加回来，
         * 而且顺序会跑到末尾。把它收到桌面级入口（收起一张 / 空槽的 +）之后，
         * 最坏情况只是"这张卡被收起来了"，点一下就能恢复。
         */
        wIts.add(new Sheet.Item("这张卡的样式", "透明度，当前：" + perAlphaLabel(a, wv.id()), Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                perAlphaSheet(a, wv.id());
            }
        }));
        Sheet.show(a, WidgetRegistry.labelOf(wv.id()), "只影响当前桌面，不会删除数据",
                wIts.toArray(new Sheet.Item[0]));
    }

    /** 每格透明度的菜单文案。 */
    private static String perAlphaLabel(HomeActivity a, String id) {
        int per = Prefs.perWidgetAlpha(a, id);
        return per >= 0 ? per + "%" : "跟随全局 " + Prefs.widgetAlpha(a) + "%";
    }

    /** 这一张卡的透明度：跟随全局 / 每10%一档。落盘后重建桌面生效。 */
    public static void perAlphaSheet(HomeActivity a, final String id) {
        int[] vals = {-1, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
        Sheet.Item[] items = new Sheet.Item[vals.length];
        for (int i = 0; i < vals.length; i++) {
            final int v = vals[i];
            String label = v < 0 ? "跟随全局" : v + "%";
            if (Prefs.perWidgetAlpha(a, id) == v) {
                label = "✓ " + label;
            }
            items[i] = new Sheet.Item(label, "", Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    Prefs.setPerWidgetAlpha(a, id, v);
                    a.populate();
                }
            });
        }
        Sheet.show(a, "这张卡的透明度", "只影响这一张；选择跟随全局可恢复统一透明度", items);
    }

    // ------------------------------------------------------------ 目的地编辑

    /** 目的地编辑：一个单行输入框。名称既是显示也是 geo: 查询词。 */
    public static void editDest(HomeActivity a, final boolean home) {
        String cur = home ? Prefs.destHome(a) : Prefs.destWork(a);
        cn.aomcarfiled.ui.InputSheet.show(a, home ? "设置「家」" : "设置「公司」",
                "输入地点名称，如：绿城广场", cur, new cn.aomcarfiled.ui.InputSheet.Callback() {
                    @Override
                    public void onDone(String text) {
                        if (home) Prefs.setDestHome(a, text);
                        else Prefs.setDestWork(a, text);
                        a.populate();   // 重建 dest 卡，新名称立刻可见
                    }
                });
    }
}
