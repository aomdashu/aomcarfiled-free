package cn.aomcarfiled.compat;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import cn.aomcarfiled.data.Prefs;

/**
 * 点「回家 / 上班」导航按钮后，启动导航并**延迟把桌面带回前台**（m650）。
 *
 * <h4>为什么不直接复用 BootMapLaunch.onClickMapLaunch</h4>
 *
 * 那个方法虽然也是「拉起地图 → 延时回桌面」，但它同时把
 * {@code BootMapLaunch.sLaunching} 置 true、并接管 pause 语义（m223/m279 的开机地图状态机）。
 * 导航按钮是用户任意时刻的点击，走那条链会把开机流程的状态机带脏。所以这里只取
 * 「延时回桌面」这一件事，做成无状态机副作用的独立工具。
 *
 * <h4>为什么延时时长读 bootMapRestoreDelayMs</h4>
 *
 * 两处语义相同：拉起高德后等它真正 resume、注册好贴位接收器，再把桌面带回来。
 * 共用一个键（默认 1600ms），用户调「开机地图带回桌面节奏」时这里同步跟随，
 * 不另造一个会因漂移而两种节奏的时长。
 *
 * <h4>为什么用静态 Handler + 静态 Runnable</h4>
 *
 * 2G 车机红线：点击不常在，但也不能每次点击都 new 一个 Handler/Runnable 常驻。
 * 主线程 Handler 只有一个；回桌面 Runnable 也只有一个——多次连点先 removeCallbacks
 * 再 postDelayed，只留最后一个，既不重复回桌面也不堆积对象（onDraw 全程零分配不受影响）。
 */
public final class NavReturnHome {

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static Context appCtx;
    private static final Runnable BACK = new Runnable() {
        @Override public void run() {
            if (appCtx != null) {
                GlobalActions.home(appCtx);
                appCtx = null;
            }
        }
    };

    private NavReturnHome() {
    }

    /**
     * 启动导航（回家/上班），成功后延时回桌面。
     *
     * @return 导航是否成功拉起；false 时调用方照旧弹「未设置地址」提示，且不回桌面
     *         ——没真正发起导航就没有回桌面的必要。
     */
    public static boolean goThenHome(Context c, boolean home) {
        if (c == null) return false;
        boolean launched = AmapShortcut.go(c, home) || AmapShortcut.fallback(c, home);
        if (launched) {
            appCtx = c.getApplicationContext();
            H.removeCallbacks(BACK);
            long delay = Prefs.bootMapRestoreDelayMs(c);
            H.postDelayed(BACK, delay);
        }
        return launched;
    }
}
