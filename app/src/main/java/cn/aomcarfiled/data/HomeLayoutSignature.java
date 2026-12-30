package cn.aomcarfiled.data;

import android.content.Context;

import java.util.List;

/**
 * m697：桌面组件树的「布局输入指纹」。
 *
 * <h4>为什么要指纹，而不是「监听偏好任何变化」</h4>
 *
 * 第一版用 {@code OnSharedPreferenceChangeListener} 记脏，实测每次回桌面都判成「脏」——
 * 因为桌面自己在 onResume 里就会写偏好（无障碍自愈的 a11y_readd_pending、开机守护的
 * guard_won_boot…）。这些键跟布局毫无关系，却让整棵树白重建 64~108ms。
 *
 * 所以判据改成「重建真正依赖的那些值有没有变」：把 {@code applyChrome/applyLayout/
 * populate/refreshHomeDockPlate} 会读的偏好挨个取出来拼成一个短串，和上次建完时比对。
 * 它们全都命中 SharedPreferences 的内存缓存，一次拼接几十个字符，代价远小于重建。
 *
 * <h4>漏键的后果与纪律</h4>
 *
 * 漏一个键 = 「设置里改了它，回桌面不生效，要再进一次才正常」——正是这套裁剪最怕的
 * 回归。所以任何新增「影响桌面组件树结构/几何/配色」的偏好，都必须同时加进这里，
 * 或在 {@code HomeActivity} 里对相应改动显式置脏。只影响运行时数据的键（天气、歌词、
 * 守护计数…）不要加：加了就退回「每次都重建」。
 */
public final class HomeLayoutSignature {

    private HomeLayoutSignature() {
    }

    /** 取当前布局输入指纹。调用方只做字符串相等比较。 */
    public static String capture(Context c) {
        StringBuilder sb = new StringBuilder(160);
        /*
         * 底栏：总开关决定有没有栏；**方位/档位/格数只在有栏时**才影响几何。
         *
         * m701 两处修正：
         *  1. 门控。原来无论开关都拼进方位与档位 —— 实测「Dock 栏关着时改一次
         *     宽度档位」也会让整棵树重建（cost=69ms），改的是一个根本不参与
         *     布局的值，纯属白花。
         *  2. 补漏 dockCount。{@code DockView.populate} 在 L363 读它决定格子数，
         *     却一直不在指纹里 —— 与 m697 修 fontScalePct 同类的漏键：
         *     「设置里改应用数量，回桌面不生效，要再进一次才对」。
         */
        boolean dockOn = Prefs.homeDockEnabled(c);
        sb.append(dockOn).append('|');
        if (dockOn) {
            sb.append(Prefs.dockSide(c)).append('|')
                    .append(Prefs.dockGear(c)).append('|')
                    .append(Prefs.dockCount(c)).append('|');
        }
        // 版式：预设 + 组件顺序 + 比例/翻转/裁边/合并/地图位
        sb.append(Prefs.preset(c)).append('|');
        List<String> widgets = Prefs.widgets(c);
        for (int i = 0; i < widgets.size(); i++) {
            sb.append(widgets.get(i)).append(',');
            // 单个组件的透明度覆盖值，改了就影响底板与描边
            sb.append(Prefs.perWidgetAlpha(c, widgets.get(i))).append(';');
        }
        sb.append('|').append(Prefs.flip(c))
                .append('|').append(Prefs.ratio(c))
                .append('|').append(Prefs.slotTrim(c))
                .append('|').append(Prefs.merged(c))
                .append('|').append(Prefs.thirdsMapSlot(c))
                .append('|').append(Prefs.navBelowFirst(c)).append('|');
        float[] w = Prefs.splitRowWeights(c);
        if (w != null) {
            for (int i = 0; i < w.length; i++) sb.append(w[i]).append(',');
        }
        sb.append('|');
        // 地图位补偿与宿主模式
        sb.append(Prefs.mapRectMode(c)).append('|')
                .append(Prefs.mapOffsetX(c)).append('|')
                .append(Prefs.mapOffsetY(c)).append('|');
        // 底栏三段开关：控制中心 / 三键 / 音乐卡，缺一段就是另一套几何
        sb.append(Prefs.homeControlCenter(c)).append('|')
                .append(Prefs.homeNavButtons(c)).append('|')
                .append(Prefs.homeMusicCard(c)).append('|');
        // 配色/圆角/字号：卡片 Paint 在 populate 时一次性取色取字号，这三样变了必须重画。
        // m697 自查补漏：fontScalePct 原先进不了指纹，改字号后会「回桌面文字没变、再进一次才对」。
        sb.append(Prefs.fontScalePct(c)).append('|')
                .append(Prefs.clockStyle(c)).append('|')
                .append(Prefs.timeNavEnabled(c)).append('|')
                .append(Prefs.timeAppsEnabled(c)).append('|')
                .append(Prefs.widgetAlpha(c)).append('|')
                .append(Prefs.cornerRadiusDp(c)).append('|')
                .append(Prefs.themeAccent(c)).append('|')
                .append(Prefs.themeAccentHex(c)).append('|')
                .append(NightMode.isNight(c));
        return sb.toString();
    }
}
