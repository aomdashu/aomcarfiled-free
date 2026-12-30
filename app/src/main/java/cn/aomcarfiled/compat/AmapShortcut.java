package cn.aomcarfiled.compat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import cn.aomcarfiled.data.Prefs;

/**
 * 高德车机版的「回家 / 上班」。
 *
 * 2026-11-04 在车机上实测出来的通道：高德车机版把自家桌面部件的按钮做成了
 * 几个广播动作，挂在 {@code com.autonavi.amapauto.widget.framework.AutoWidgetReceiver}
 * 上，其中两个正是我们要的：
 * <pre>
 *   AUTO_WIDGET_GO_HOME     点一下 = 高德自己的「回家」
 *   AUTO_WIDGET_GO_COMPANY  点一下 = 高德自己的「上班」
 * </pre>
 * 两个都实测过：**高德里设过家/公司就直接规划路线，没设过它会自己弹出
 * 「请输入家的地址」的设置页** —— 也就是说这两个键不会出现"点了没反应"，
 * 而且"家/公司"这份数据完全由高德维护，我们一份都不用存。
 *
 * 为什么用广播而不是 deeplink：车机版注册的 scheme 只有 {@code androidauto}
 * 一条，没有任何文档化的导航 URI；而这组 window 广播是它自己的桌面部件的
 * 正式接口，比猜 scheme 稳。
 *
 * Android 8 起，"清单里注册的隐式广播"会被系统丢进黑洞（发送端不报错、
 * 接收端收不到）。这里优先带上**显式组件**绕开这条限制；组件名在别的版本上
 * 万一变了，再退回 setPackage（限定包名的广播不受那条限制影响）。
 */
public final class AmapShortcut {

    private static final String PKG = "com.autonavi.amapauto";
    private static final String RECEIVER = PKG + ".widget.framework.AutoWidgetReceiver";
    private static final String ACT_HOME = PKG + ".AUTO_WIDGET_GO_HOME";
    private static final String ACT_WORK = PKG + ".AUTO_WIDGET_GO_COMPANY";

    private AmapShortcut() {
    }

    /** 高德车机版在不在。不在就别发广播了，直接走兜底。 */
    public static boolean installed(Context c) {
        if (c == null) return false;
        try {
            c.getPackageManager().getApplicationInfo(PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 让高德去「回家 / 上班」。返回 true 表示已经把命令交给高德了。
     *
     * 注意 sendBroadcast 本身不会告诉你"有没有人接"，所以先用 {@link #installed}
     * 判一次，别让"高德没装"被当成"发送成功"。
     */
    public static boolean go(Context c, boolean home) {
        if (c == null) return false;
        String chosen = Prefs.mapPackage(c);
        // 只有自动选择或明确关联到可启动的高德车机版，才能使用它专有的家/公司广播。
        if (!chosen.isEmpty() && (!PKG.equals(chosen) || !PKG.equals(MapLauncher.resolve(c)))) return false;
        if (!installed(c)) return false;
        String act = home ? ACT_HOME : ACT_WORK;
        Intent explicit = new Intent(act);
        explicit.setComponent(new ComponentName(PKG, RECEIVER));
        if (send(c, explicit)) return true;
        Intent byPkg = new Intent(act);
        byPkg.setPackage(PKG);
        return send(c, byPkg);
    }

    private static boolean send(Context c, Intent i) {
        try {
            // 高德被杀掉（stopped 状态）时也要能收：车机上它是常被清后台的那个
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            c.sendBroadcast(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 兜底：高德没装、或不吃广播时，按名称发一次 geo: 查询。
     *
     * 沿用 DestWidget 那套语义 —— 名称取自用户自己设的「家 / 公司」，没设过就
     * 什么都不做（返回 false，调用方给一句提示）。宁可什么都不发生，也不要
     * 拉起一个空地图让用户以为导航已经开始了。
     */
    public static boolean fallback(Context c, boolean home) {
        if (c == null) return false;
        String name = home ? Prefs.destHome(c) : Prefs.destWork(c);
        if (name == null || name.length() == 0) return false;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(name)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            String map = MapLauncher.resolve(c);
            // 关联失效也保留用户选择，不能让无包名 geo 请求绕去默认地图或系统选择器。
            if (!Prefs.mapPackage(c).isEmpty() && map == null) return false;
            if (map != null) i.setPackage(map);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
