package cn.aomcarfiled.compat;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

import cn.aomcarfiled.data.NavLightPolicy;

/**
 * m106：每 2s 主动向高德车机版「重新获取一次」导航状态。
 *
 * 通道与 m75 的昼夜同步同为 AUTONAVI_STANDARD_BROADCAST_RECV，按包名投递，
 * 命令号换成本次实证过的查询命令：
 *  · KEY_TYPE=12404（2.5.1 请求查询地图状态）+ EXTRA_REQUEST_AUTO_STATE=1
 *    （导航状态）+ SOURCE_APP + FLAG_INCLUDE_STOPPED_PACKAGES。
 *  · 协议来源：高德车机版 AmapAuto 标准广播协议（20180813）与设备上实测
 *    —— 发 12404 后 logcat 立刻多出一条 10001 引导信息透出；发 10061 多出
 *    10019 地图状态；10062 / 13030 / 60073 / 60021 / 10001 / 13012 均无额外 60073。
 *
 * 取证边界（如实记录）：**没有发现能让高德重发 60073 红绿灯分片的 RECV 命令**，
 * 60073 是新版扩展、由高德自己 1Hz 推送。所以这里发出的请求用于唤醒/保活
 * 推送链路并触发 NavCardStore 每 2s 的强制校准；红绿灯权威读数仍来自 60073，
 * 相位由 NavLightPolicy.LAG_MS 补偿。高德不响应时不会拿到任何假数据。
 */
public final class AmapNavRefresh {

    private static final String TAG = "leghome.AmapNavRefresh";
    private static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";

    /** 车机版 + 悬浮版，与 AmapDayNight 同口径按包分别发送。 */
    private static final String[] TARGETS = {
            "com.autonavi.amapauto",
            "com.autonavi.amapautolite"
    };

    private AmapNavRefresh() {}

    /** 高德车机版/悬浮版在不在。不在就一条广播都不发。 */
    public static boolean installed(Context c) {
        for (String pkg : TARGETS) {
            if (packageInstalled(c, pkg)) return true;
        }
        return false;
    }

    /** 发一次「重新获取导航状态」查询；返回是否至少发出一条。 */
    public static boolean request(Context c) {
        if (c == null) return false;
        boolean sent = false;
        for (String pkg : TARGETS) {
            if (!packageInstalled(c, pkg)) continue;
            try {
                Intent i = new Intent(ACTION_RECV);
                // 按包名投递，不钉死组件：高德由接收器按 KEY_TYPE 分发。
                i.setPackage(pkg);
                i.putExtra("KEY_TYPE", NavLightPolicy.QUERY_TYPE);
                i.putExtra("EXTRA_REQUEST_AUTO_STATE", NavLightPolicy.QUERY_STATE);
                i.putExtra("SOURCE_APP", c.getPackageName());
                i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                c.sendBroadcast(i);
                sent = true;
                Log.i(TAG, "req pkg=" + pkg
                        + " KEY_TYPE=" + NavLightPolicy.QUERY_TYPE
                        + " state=" + NavLightPolicy.QUERY_STATE);
            } catch (Throwable t) {
                Log.w(TAG, "req failed pkg=" + pkg, t);
            }
        }
        return sent;
    }

    /**
     * m363（P7）：导航卡可见时周期性向高德拉分片（车道/红绿灯/路况/城市）。
     * 覆盖 m221 的纯被动口径——悬浮导航退后台时高德广播会被系统拉长，主动问一次
     * 能让卡片及时拿到数据。四个 KEY_TYPE 见参考件 AmapNav.requestLane/Light/Tmc/City。
     */
    public static final int[] SLICE_TYPES = {10062, 60073, 13011, 10030};

    public static boolean requestSlices(Context c) {
        if (c == null) return false;
        boolean sent = false;
        for (String pkg : TARGETS) {
            if (!packageInstalled(c, pkg)) continue;
            for (int type : SLICE_TYPES) {
                try {
                    Intent i = new Intent(ACTION_RECV);
                    i.setPackage(pkg);
                    i.putExtra("KEY_TYPE", type);
                    i.putExtra("SOURCE_APP", c.getPackageName());
                    i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                    c.sendBroadcast(i);
                    sent = true;
                } catch (Throwable t) {
                    Log.w(TAG, "slice failed pkg=" + pkg + " type=" + type, t);
                }
            }
        }
        return sent;
    }

    private static boolean packageInstalled(Context c, String pkg) {
        if (c == null) return false;
        try {
            c.getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException t) {
            return false;
        }
    }
}
