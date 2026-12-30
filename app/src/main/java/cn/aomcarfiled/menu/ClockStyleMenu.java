package cn.aomcarfiled.menu;

import cn.aomcarfiled.HomeActivity;

/**
 * m434：长按时间卡弹出的**表盘样式自选**面板。
 *
 * <h4>为什么单独一个类</h4>
 *
 * {@link WidgetMenu} 是"所有卡通用"的菜单（透明度、移除等），而这份是三选一的
 * 样式切换，语义完全不同。塞进 WidgetMenu 会让那个类同时承担"通用操作"和
 * "时间卡特有配置"两件事，以后加别的卡专属配置还会再塞一次。
 *
 * <h4>为什么选完要整卡重建而不是只重绘</h4>
 *
 * 样式决定的是**几何**（时钟盒高度、摘要行位置、天气缩放），不只是画法 ——
 * 见 {@code TimeCardSizing.compute} 里 dial/mini 两个分支。只调
 * {@code invalidate()} 的话，卡片还按旧几何排，会出现"选了表盘但布局仍是
 * 数字档"的错位。所以走宿主的重建路径（{@code Prefs} 落盘 + 重排）。
 */
public final class ClockStyleMenu {

    private ClockStyleMenu() {
    }

    /**
     * 弹出样式面板。
     *
     * @param rebuild 选完后要执行的重建动作（通常是宿主 applyLayout）。
     */
    public static void show(HomeActivity a, final Runnable rebuild) {
        /*
         * m443（用户「时间卡样式改为缩略图，不用文字」）：整面板换成三张自绘图。
         *
         * 原来这里是「名称 + 副标题」的文字列表，用户得先读"细体大数字按卡高撑满"
         * 才知道选完长什么样 —— 那句话本身是准确的，但读文字想象画面这一步是多余的。
         * 现在直接画一张小卡，选择成本从"读两行字"降到"看一眼"。
         *
         * 逻辑全部搬到 ClockStyleThumbMenu：那边要自建浮层（宽 560dp、三列并排），
         * 与本类的 Sheet 条目模型不兼容。本类保留为长按菜单的稳定入口。
         */
        ClockStyleThumbMenu.show(a, rebuild);
    }
}
