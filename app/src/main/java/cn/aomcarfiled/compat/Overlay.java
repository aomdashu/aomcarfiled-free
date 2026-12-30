package cn.aomcarfiled.compat;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/**
 * 悬浮窗权限。
 *
 * 两个 API 时代完全不同，不能用同一个判断：
 *  · 5.x~5.1：SYSTEM_ALERT_WINDOW 是安装即授予的普通权限，用户没有开关可点；
 *  · 6.0 起：变成 must-ask 权限，必须走 Settings.ACTION_MANAGE_OVERLAY_PERMISSION，
 *    且 canDrawOverlays 只在 23+ 存在。
 *
 * 直接调 Settings.canDrawOverlays 在 21 上会抛 NoSuchMethodError（不是编译错误，
 * 是运行时），所以必须按 SDK_INT 分支，而不是靠 try/catch 兜。
 */
public final class Overlay {

    private Overlay() {}

    public static boolean canDraw(Context c) {
        if (c == null) return false;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                return Settings.canDrawOverlays(c);
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    /** 跳到本应用的悬浮窗授权页。个别 ROM 没有这个页面，回落到应用详情。 */
    public static void request(Context c) {
        if (c == null) return;
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return;
        } catch (Throwable ignore) {
        }
        try {
            Intent d = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + c.getPackageName()));
            d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(d);
        } catch (Throwable ignore) {
        }
    }
}
