package cn.aomcarfiled.compat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import cn.aomcarfiled.data.DayNightPolicy;
import cn.aomcarfiled.data.NightMode;

/**
 * 哈弗远峰（IHU01）大灯信号 —— 屏幕亮度方案（m358 简化）。
 *
 * <h4>为什么只剩屏幕亮度这一条</h4>
 *
 * 目标机是<b>远峰 IHU01</b>，不是德赛西威（DSXW）机型。m107~m357 曾按
 * 「嘟嘟桌面 PRO-哈弗专享」反编译复刻了两条车况信号：
 *   · 广播 {@code xy.xygala.lamplet} + extra {@code lamplet_state}；
 *   · AIDL {@code com.desay.svcarinfo.CarInfoService}（bind + transact 7 注册 /
 *     transact 3 查询 func=21,cmd=1）。
 *
 * 真车 IHU01 实测（2026-11-30，m306）：这台车<b>既没有</b> lamplet 广播
 * （开关大灯多次 logcat 零条），<b>也没有</b> com.desay.svcarinfo 包
 * （pm list packages 无此包）。也就是这两条来源在目标机上恒为"无信号"，
 * 那一整套 AIDL Parcel / 重绑退避 / 2s 延时注册的机制是永远走不到的死代码。
 * m358 据用户「移除德赛西威服务，车机是远峰」把它整段删除。
 *
 * <h4>远峰真车真正可靠的信号：屏幕亮度</h4>
 *
 * 开灯时车机自己把屏幕亮度压低（settings 175 → 50、sysfs 14/20 → 4/20），
 * 关灯恢复；四次开关四次同步，无一次例外；车上无光感器件
 * （sensorservice 无 type=5）、亮度模式为手动（screen_brightness_mode=0），
 * 排除环境光与用户手调干扰。这是真车验证过的唯一大灯信号，予以保留。
 *
 * 判据不是"亮度低 = 夜间"，而是绝对阈值 + 迟滞（m348，见
 * {@link DayNightPolicy#lampStateHysteresis}）：≤{@link DayNightPolicy#LAMP_ON_MAX}
 * 判夜间、≥{@link DayNightPolicy#LAMP_OFF_MIN} 判日间、中间保持上一状态。
 * 该方案免疫渐变、用户手调、关灯没回到原值三个缺陷（详见 DayNightPolicy 长注释）。
 *
 * <h4>其他来源</h4>
 *
 * 通用三合一车机的 lamplet 广播仍保留 —— 非远峰机型可能发它，注册成本极低
 * （一个 BroadcastReceiver），且是真车之外的通用兜底。远峰机上它恒无信号，
 * 不影响亮度方案。
 *
 * 无信号时 get() 恒为 null；m285 起昼夜判定一律取<b>日间</b>（不降级跟随系统），
 * 绝不伪造大灯状态。
 */
public final class HavalHeadlights {

    private static final String TAG = "leghome.HavalHeadlights";

    private static volatile Boolean sOn = null;
    private static volatile String sSource = "无信号";
    private static volatile long sAt = 0L;
    private static Context sApp;
    private static boolean sStarted;
    private static BroadcastReceiver sReceiver;

    /** 主线程 Handler：ContentObserver / 亮度轮询都注册在它上面。 */
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private HavalHeadlights() { }

    /** 三态：null = 无信号（m285 起判日间），TRUE = 大灯开，FALSE = 大灯关。 */
    public static Boolean get() { return sOn; }

    public static long updatedAt() { return sAt; }

    public static String source() { return sSource; }

    /** 设置页如实显示接入状态，不把「无信号」写成「大灯关」。 */
    public static String statusText() {
        Boolean v = sOn;
        if (v == null) {
            return "无信号（远峰 IHU01 未检测到开灯引起的屏幕亮度变化）；此档判为日间，不伪造大灯状态"
                    + diagnoseSuffix();
        }
        return "已接入：" + sSource + " · 大灯" + (v ? "开 → 夜间" : "关 → 日间")
                + diagnoseSuffix();
    }

    /** 把"走到哪一步"摊在设置页：只写真实计数，不做推断。 */
    private static String diagnoseSuffix() {
        return " · 亮度阈值≤" + DayNightPolicy.LAMP_ON_MAX
                + "/≥" + DayNightPolicy.LAMP_OFF_MIN
                + " · 亮度事件" + sBrightnessEvents + "次";
    }

    /** 由 NightMode.start() 调用；与 stop() 成对。重复调用不会重复注册。 */
    public static synchronized void start(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        if (sStarted && sApp == app) return;
        if (sStarted) stop(app);
        sApp = app;
        sStarted = true;
        registerBroadcast(app);
        registerBrightness(app);
    }

    /** 注销广播与亮度监听；保留最近一次真实读数，避免 Activity 切换时主题闪跳。 */
    public static synchronized void stop(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        if (sApp != null && sReceiver != null) {
            try { sApp.unregisterReceiver(sReceiver); }
            catch (Throwable t) { Log.w(TAG, "unregister receiver failed", t); }
        }
        sReceiver = null;
        if (sApp != null && sBrightness != null) {
            try { sApp.getContentResolver().unregisterContentObserver(sBrightness); }
            catch (Throwable t) { Log.w(TAG, "unregister brightness failed", t); }
        }
        sBrightness = null;
        MAIN.removeCallbacks(POLL);
        sStarted = false;
    }

    /** 通用三合一车机的灯光广播；远峰 IHU01 上恒无信号，不影响亮度方案。 */
    private static void registerBroadcast(Context app) {
        sReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null || !DayNightPolicy.LAMPLET_ACTION.equals(intent.getAction())) return;
                int raw = intent.getIntExtra(DayNightPolicy.LAMPLET_EXTRA, -1);
                apply(DayNightPolicy.headlightFromValue(raw),
                        "灯光广播 " + DayNightPolicy.LAMPLET_ACTION + "=" + raw);
            }
        };
        try {
            app.registerReceiver(sReceiver, new IntentFilter(DayNightPolicy.LAMPLET_ACTION));
            Log.i(TAG, "registered " + DayNightPolicy.LAMPLET_ACTION);
        } catch (Throwable t) {
            Log.w(TAG, "register receiver failed", t);
            sReceiver = null;
        }
    }

    /*
     * ========================================================================
     * 屏幕亮度来源（远峰 IHU01 唯一可靠的大灯信号）。
     *
     * 为什么还要一条低频轮询：ContentObserver 在这台 Android 6.0.1 车机上
     * 不可靠 —— 即使两个 onChange 重载都实现（见下），部分亮度变化仍不回调
     * （开发者选项拖动、车机压低亮度都抓不到）。补一条 2 秒轮询兜底：
     *   · 开灯到桌面变暗，用户可感知的延迟上限就是一次轮询周期，2 秒可接受；
     *   · 一次轮询只做一次 Settings.System.getInt，比任何传感器监听都便宜，
     *     对 2G 车机不构成负担。
     * 只在 start() 后运行、stop() 时移除，不常驻。
     * ========================================================================
     */
    private static final long POLL_MS = 2000L;
    private static final Runnable POLL = new Runnable() {
        @Override public void run() {
            if (!sStarted) return;
            onBrightnessChanged();
            MAIN.postDelayed(this, POLL_MS);
        }
    };

    private static ContentObserver sBrightness;
    private static volatile int sBrightnessEvents = 0;

    private static void registerBrightness(Context app) {
        sBrightness = new ContentObserver(MAIN) {
            @Override public void onChange(boolean selfChange) {
                onBrightnessChanged();
            }

            /*
             * 必须同时实现带 Uri 的新签名（m306 修正三）。
             * 实测：只实现 onChange(boolean) 时，这台 Android 6.0.1 上亮度变化
             * 大部分情况不回调；API 16 起框架优先调用带 Uri 的重载，两个都实现才稳。
             */
            @Override public void onChange(boolean selfChange, Uri uri) {
                onBrightnessChanged();
            }
        };
        try {
            app.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false, sBrightness);
            /*
             * 绝对阈值方案不需要"基准"，注册时立刻判一次当前值即可：
             * 进程启动时若灯已经开着（亮度 50），这一次就能直接判出夜间，
             * 不用等事件。
             */
            Boolean atStartup = DayNightPolicy.lampStateHysteresis(readBrightness(app), sOn);
            if (atStartup != sOn && atStartup != null) {
                apply(atStartup, "启动时亮度 " + readBrightness(app));
            }
            Log.i(TAG, "brightness source registered clearance=" + DayNightPolicy.LAMP_ON_MAX
                    + "/" + DayNightPolicy.LAMP_OFF_MIN + " startup=" + sOn);
            MAIN.removeCallbacks(POLL);
            MAIN.postDelayed(POLL, POLL_MS);
        } catch (Throwable t) {
            Log.w(TAG, "register brightness observer failed", t);
            sBrightness = null;
        }
    }

    private static int readBrightness(Context c) {
        try {
            int v = Settings.System.getInt(c.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS);
            return (v >= 0 && v <= 255) ? v : -1;
        } catch (Settings.SettingNotFoundException | SecurityException e) {
            return -1;
        }
    }

    /** 亮度变了：绝对阈值 + 迟滞折成三态大灯（见 DayNightPolicy 长注释）。 */
    private static void onBrightnessChanged() {
        Context c = sApp;
        if (c == null) return;
        int now = readBrightness(c);
        if (now < 0) return;
        sBrightnessEvents++;
        Boolean was = sOn;
        Boolean next = DayNightPolicy.lampStateHysteresis(now, was);
        if (next != was) {
            apply(next, "屏幕亮度 " + now + "（阈值 ≤" + DayNightPolicy.LAMP_ON_MAX
                    + " 夜 / ≥" + DayNightPolicy.LAMP_OFF_MIN + " 日，事件#" + sBrightnessEvents + "）");
        }
    }

    private static void apply(Boolean value, String from) {
        if (value == null) {
            Log.i(TAG, "ignore unknown headlight value from " + from);
            return;
        }
        sOn = value;
        sSource = from;
        sAt = SystemClock.elapsedRealtime();
        Log.i(TAG, "headlights=" + (value ? "ON" : "OFF") + " src=" + from);
        Context c = sApp;
        if (c != null) NightMode.vehicleSignalChanged(c);
    }
}
