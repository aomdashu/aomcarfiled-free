package cn.aomcarfiled.data;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.lang.ref.WeakReference;

/** App-local coordinator. Only the foreground Activity observes changes; no background service. */
public final class NightMode {
    /**
     * m112：模式名与 `DayNightPolicy` 编号逐位对应，设置页按「手动指定 / 自动判断」
     * 两组铺开。「总是日间 / 总是夜间 / 跟随安卓系统」改为「日间模式 / 夜间模式 /
     * 跟随系统」；「固定时间」家族整体删除（要手填两个时刻，与日出日落重复）。
     */
    public static final String[] MODE_NAMES = {
            "日间模式", "夜间模式", "跟随系统", "跟随屏幕亮度", "日出日落",
            "哈弗 H6 大灯", "日出日落+屏幕亮度", "跟随高德地图"
    };
    private static final String FILE = "legacy_home"; // Same file as Prefs, included in its snapshot.
    /** 模式编号 m112 改版一次性迁移标记（旧值 → 新值见 DayNightPolicy.migratedMode）。 */
    private static final String KEY_MODE_MIGRATED = "night_mode_v2";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final DayNightPolicy.Debouncer STATE = new DayNightPolicy.Debouncer();
    private static WeakReference<Activity> owner;
    private static Context observingContext;
    private static Runnable changed;
    private static int evaluatedMode = -1;

    /*
     * m357：日出日落结果的 2 分钟缓存（对齐嘟嘟 ZDATA_LAST_DAN_RICHURILUO_TEMP）。
     * 用 elapsedRealtime 单调时钟，避免系统时间校正让缓存提前失效/永不刷新。
     * 只在 SUN / SUN_BRIGHTNESS 模式下使用。
     */
    private static long solarCachedAt = 0L;
    private static Boolean solarCachedNight = null;
    private static double solarCachedLat = Double.NaN;
    private static double solarCachedLon = Double.NaN;

    private NightMode() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /**
     * m112：编号前移后必须先迁移一次历史值——新旧在 3~6 段语义不同，没标记时
     * 直接 clamp 会把旧的「跟随系统亮度(4)」读成新的「日出日落(4)」。迁移与标记
     * 在同一次 edit 里落盘，PREFERENCE 监听重入时读到的已是新值和已置标记。
     */
    public static int mode(Context c) {
        SharedPreferences p = prefs(c);
        int raw = p.getInt("night_mode", DayNightPolicy.NIGHT);
        if (!p.getBoolean(KEY_MODE_MIGRATED, false)) {
            raw = DayNightPolicy.migratedMode(raw);
            p.edit().putInt("night_mode", raw).putBoolean(KEY_MODE_MIGRATED, true).apply();
        }
        return clampMode(raw);
    }
    private static int clampMode(int mode) {
        return Math.max(0, Math.min(MODE_NAMES.length - 1, mode));
    }
    public static int brightnessThreshold(Context c) {
        return Math.max(0, Math.min(255, prefs(c).getInt("night_brightness", 60)));
    }
    public static int delaySeconds(Context c) {
        return Math.max(0, Math.min(300, prefs(c).getInt("night_delay", 0)));
    }
    public static boolean darkenWallpaper(Context c) {
        return prefs(c).getBoolean("night_wall_darker", false);
    }
    /** Additional black coverage, leaving each page's existing readability mask independent. */
    public static float wallpaperDim(Context c) {
        return darkenWallpaper(c) && isNight(c) ? .35f : 0f;
    }

    public static void setMode(Context c, int mode) {
        prefs(c).edit().putInt("night_mode", clampMode(mode))
                .putBoolean(KEY_MODE_MIGRATED, true).apply();
        settingsChanged(c);
    }
    public static void setBrightnessThreshold(Context c, int value) {
        prefs(c).edit().putInt("night_brightness", Math.max(0, Math.min(255, value))).apply();
        settingsChanged(c);
    }

    /**
     * m357（对齐嘟嘟 SDATA_CHANGE_SKIN_LIANGDU_FANZHUAN）：亮度判据反翻转。
     * 正常=亮度≤阈值判夜；翻转=亮度>阈值判夜。默认 false 保持既有行为。
     */
    public static boolean brightnessInverted(Context c) {
        return prefs(c).getBoolean("night_brightness_inverted", false);
    }

    public static void setBrightnessInverted(Context c, boolean on) {
        prefs(c).edit().putBoolean("night_brightness_inverted", on).apply();
        settingsChanged(c);
    }
    public static void setDelaySeconds(Context c, int seconds) {
        prefs(c).edit().putInt("night_delay", Math.max(0, Math.min(300, seconds))).apply();
        settingsChanged(c);
    }
    public static void setDarkenWallpaper(Context c, boolean on) {
        prefs(c).edit().putBoolean("night_wall_darker", on).apply();
        /*
         * m281 用户「夜间壁纸压暗功能未生效」。
         *
         * 根因：只调 notifyChanged() 的话，通知只到"注册了 Listener 的组件"，
         * 而壁纸层（WallpaperController）不是 Listener —— 它在自己的
         * update()/refreshNow() 里读 wallpaperDim()。所以开关改了、
         * 主题色刷新了，壁纸的 dim 却一直停在旧值。
         *
         * 实测：夜间把 night_wall_darker 从 true 改 false，画面亮度
         * 36.0 → 35.9（等于没变）。必须显式让壁纸层重算。
         */
        // m548：壁纸层刷新统一收口到 notifyChanged()（它覆盖自动日夜切换与手动设置），
        // 这里不再单独调一次，避免双重 refresh。
        notifyChanged();
    }

    public static boolean isNight(Context c) {
        if (!STATE.initialized()) evaluate(c, true);
        return STATE.current();
    }

    /** Re-evaluate after uiMode/configuration changes or importing preferences. */
    public static boolean refresh(Context c) {
        boolean didChange = evaluate(c, false);
        if (didChange) notifyChanged();
        /*
         * m272：无论值变没变都走一次幂等对齐。
         *
         * 原来只在 didChange 时调 syncAmap，固定模式下值永远不变，
         * 于是高德永远收不到同步。syncAmap 内部自带「与上次相同就跳过」，
         * 所以放在外面无条件调用不会产生多余广播。
         */
        syncAmap(c);
        /*
         * m287：先补发欠的那一发，再走常规对齐。
         *
         * 顺序有讲究：flush 负责"上次因高德在后台而没送到"的那一发，
         * 它成功后会更新 sLastAmapNight，紧接着的 syncAmap 就会因"值相同"直接跳过，
         * 不会变成连发两条。反过来先 syncAmap 的话，它会把 pending 误判成新变化。
         */
        flushAmapPending(c);
        schedulePending();
        return didChange;
    }

    private static void settingsChanged(Context c) {
        boolean before = STATE.initialized() && STATE.current();
        evaluate(c, true); // Explicit user changes take effect immediately.
        boolean after = STATE.current();
        // m272：同上，条件从「值翻转」放宽到「幂等对齐」（内部自判是否要发）。
        syncAmap(c);
        schedulePending();
        notifyChanged();
    }

    /**
     * m272 用户「主题昼夜跟随高德日夜模式的功能失效」。
     *
     * 根因不在广播实现（AmapDayNight 的 10048 协议经实机验证有效，日志能看到
     * `send pkg=com.autonavi.amapauto mode=2`），而在**触发条件太窄**：
     *
     * 两处调用点都要求「昼夜值真的翻转」（`before != after` / `didChange`）。
     * 于是这些情况一条广播都不会发：
     *  · 固定日间 / 固定夜间模式（DayNightPolicy.NIGHT 恒返回 true）——
     *    值永远不变，自然的翻转永远不会发生；
     *  · 用户打开开关那一刻（旧实现只在开关的 onClick 里补发一次，
     *    换设备/清数据/从别的入口写入时就没有这一发）；
     *  · 进程重启后高德被重装/清数据，桌面这一侧状态一致但高德那边丢了口径。
     *
     * 修法：在「没有变」的分支里补一次 **幂等对齐** —— 只要开关开着、
     * 且当前值与上次广播给高德的值不一致，就再发一次。用一个静态字段记住
     * 上次发出去的值，避免每次 onResume 都白发一条广播（那会让高德侧
     * 反复 setDayNightMode，观感是地图闪一下）。
     *
     * 为什么不对固定模式特判：固定模式只是"不翻转"的一种，秒同步/亮度/HUD 等
     * 模式同样可能在长时间里保持同一值；用"上次发送值与当前值不同"作为判据
     * 对所有模式一致成立，也不需要知道哪个模式会翻转。
     */
    private static void syncAmap(Context c) {
        // m231：跟随高德地图模式下不再回写高德，避免「高德→桌面→高德」广播回环。
        if (mode(c) == DayNightPolicy.AMAP) return;
        if (!Prefs.syncAmapNight(c)) return;
        boolean now = STATE.current();
        /*
         * m272：与上次已广播的值相同就不重复发（幂等 + 不打扰高德）。
         *
         * 注意必须显式判 null：`sLastAmapNight == now` 在 sLastAmapNight 为 null 时
         * 会被编译器改写成自动拆箱（`sLastAmapNight.booleanValue() == now`），
         * 首帧直接 NPE —— 这正是本批第一次实现时在 buildUi:775 崩掉的原因。
         */
        /*
         * m287 用户「当前手动切换高德地图为黑夜失败」——实测根因在这里。
         *
         * 高德 9.1.0.600087 的 AmapAutoBroadcastReceiver 能收到这条广播（manifest
         * 里注册了 AUTONAVI_STANDARD_BROADCAST_RECV + receiver_test），**但它只在
         * 自己的 Activity 处于前台时才把 mode 应用到地图上**。实测：
         *
         *   高德在前台 → 发 mode=2 → 屏幕均值 231.0 → 16.8（变黑，生效）
         *   高德在后台 → 发 mode=2 → 231.0 → 231.0（广播被丢弃）
         *
         * 而用户在**桌面设置页**切昼夜时，高德必然是后台的。所以那一发永远无效，
         * 这就是"手动切换黑夜失败"的真相 —— 协议没写错，时机错了。
         *
         * <h4>为什么这里不判断"高德是否在前台"</h4>
         *
         * 试过 getRunningAppProcesses()，在这台 Android 7 上**判不准**：
         * 高德的多进程里只有 :locationservice 可见、importance 恒为 SERVICE，
         * 主进程根本不在返回的列表里（7.0 起对第三方裁剪），于是永远判成"不在前台"，
         * 补发一次都不会发生（实测日志 flush tick, amapFg=false × 8）。
         *
         * 改用**重复发**：广播本身廉价（一条 Intent，高德在后台会自己丢掉），
         * 所以欠着的那一发每 3 秒重发、持续 30 秒。高德哪一次恰好在前后台切换的
         * 缝隙里就会接受它。代价：30 秒内最多 10 条，后台全部丢弃，几乎零成本。
         */
        /*
         * m289：判据收敛为**只看 attempted**。
         *
         * 原来的两个条件都带 `!sAmapPending`，而第一次发送后 pending 立刻变 true，
         * 于是第二次调用时两个 `if` 都不成立 → 又发一遍。实测切一次夜间连发 4 条
         * （日志 17:39:50.144 / .146 / .204 / .209）。
         *
         * 正确语义：**值没变就不要重新发起一轮**，补发交给 FLUSH_TICK 去做。
         * 所以只要 attempted 已经是这个值就直接 return，pending 状态由窗口负责。
         */
        Boolean attempted = sAmapAttempted;
        if (attempted != null && attempted.booleanValue() == now) return;
        Boolean delivered = sAmapDelivered;
        if (delivered != null && delivered.booleanValue() == now) return;
        sAmapAttempted = Boolean.valueOf(now);
        /*
         * 发一条，然后标记"欠着一发"等窗口补送。
         *
         * 为什么不在这就认定送达：高德此刻多半在后台，这一发会被丢弃。
         * 补发窗口（startAmapFlushWindow / FLUSH_TICK）负责在随后 30 秒内重发，
         * 直到窗口到点才放弃。
         */
        sAmapPending = true;
        cn.aomcarfiled.compat.AmapDayNight.sync(c, now);
        }

    /**
     * m287：这里原来有 isAmapForeground()（用 getRunningAppProcesses 判高德是否前台）。
     *
     * **实测在目标环境不可用，已删**：Android 7 起对第三方应用裁剪进程列表，
     * 高德的多进程里只看得到 :locationservice（importance 恒为 SERVICE），
     * 主进程根本不在返回结果里 —— 于是永远判成"不在前台"，补发一次都不会发生
     * （日志 `flush tick, amapFg=false` 连续 8 条，画面始终 231.0）。
     *
     * 结论：这个平台拿不到可靠的"某应用是否在前台"信号（没有 usagestats 授权、
     * getRunningTasks 已废弃且被裁剪、无障碍服务不走事件流）。所以改成不判、
     * 直接短时重复发——见 syncAmap 与 FLUSH_TICK 的注释。
     */

    /**
     * m287：补发一次待送达的高德昼夜。
     *
     * 调用点：补发窗口的 FLUSH_TICK（每 3s 一次，最多 30s）。
     * 语义：**不再判断高德是否在前台**，直接重发——后台发的会被高德丢弃，
     * 代价只是一条 Intent；恰在前后台切换窗口里发的就能生效。
     *
     * @return 是否发出
     */
    public static boolean flushAmapPending(Context c) {
        if (c == null || !sAmapPending) return false;
        if (mode(c) == DayNightPolicy.AMAP || !Prefs.syncAmapNight(c)) {
            sAmapPending = false;
            cancelPendingFlush();
            return false;
        }
        /*
         * m287 三改：这里**不再判 isAmapForeground**。
         *
         * 那个判据在 Android 7 上恒为 false（高德主进程不在 getRunningAppProcesses
         * 的返回里），留着它等于"永远不补发"。改为无条件重发——后台发的会被高德
         * 自己丢弃，代价只是一条 Intent；而一旦它恰好在前后台切换的窗口里，
         * 这一发就能生效。宁多发几条，不要功能失效。
         *
         * ---
         *
         * m289 修正：**清 pending 并停窗口**。
         *
         * 上一版这里只写了 sAmapDelivered/sAmapAttempted 就 return true，
         * 却没清 sAmapPending、也没 cancelPendingFlush()，于是 FLUSH_TICK 看完
         * 返回值后照样 `postDelayed(this, 3s)` —— 实测每 3 秒一条，一直到 30 秒
         * 窗口耗尽才停（日志 17:41:33 / :36 / :39 / :42 …）。
         *
         * 语义定为「补发成功即收手」：我们没有能力验证高德是否真的应用了
         * （它不回执），但"已经在这个窗口里发过一轮了"就是这套机制的设计上限。
         * 值若后续再变，syncAmap 会重新把 pending 置起、重新开窗口，兜底仍然在。
         */
        boolean now = STATE.initialized() ? STATE.current() : isNight(c);
        sAmapDelivered = Boolean.valueOf(now);
        sAmapAttempted = Boolean.valueOf(now);
        sAmapPending = false;
        cancelPendingFlush();
        cn.aomcarfiled.compat.AmapDayNight.sync(c, now);
        return true;
    }

    /**
     * 上次**确认送达**高德的昼夜值；null 表示本进程还没送达过。
     *
     * 用 Boolean 而非 boolean：需要一个"未初始化"态，否则默认 false 会让
     * 首次夜间同步被误判成"已经发过 false 了"而跳过。
     */
    private static Boolean sAmapDelivered = null;

    /**
     * m287：上次**尝试发**的昼夜值（不保证高德应用了，只表示"试过这个值"）。
     *
     * 与 sAmapDelivered 分开的理由见 syncAmap 内的长注释：合成一个值时，
     * 待补发期间每次 refresh 都会重发一遍，实测连发 6 条。
     */
    private static Boolean sAmapAttempted = null;

    /**
     * m287：还有一发昼夜没送到高德（因为当时它在后台，广播会被丢弃）。
     *
     * 为什么用独立标志而不是把 sLastAmapNight 置 null：置 null 会让下一次
     * onResume 无条件重发，高德在前台时反复 setDayNightMode 会让地图闪一下。
     * 只有真正送达后才更新 sLastAmapNight，pending 单独表达"欠一发"。
     */
    private static boolean sAmapPending = false;

    /**
     * m272：把「确保高德跟上当前昼夜」做成公开入口，供 onResume 等处调用。
     *
     * 与 {@link #refresh} 的区别：refresh 只在值变化时做事，而这里**无条件**
     * 走一次幂等对齐——固定模式下 refresh 的判据永远不成立，只有靠它才能
     * 让高德在开机/回桌面/改完设置后回到正确口径。
     *
     * 成本：通常是一次 boolean 比较（sLastAmapNight 已等于当前值），
     * 不产生广播、不唤醒高德。
     */
    public static void syncAmapNow(Context c) {
        if (c == null) return;
        syncAmap(c);
    }

    /**
     * m272：开关被关掉时清掉"上次已广播值"。
     *
     * 不清的话会有一个隐蔽 bug：用户关掉同步 → 高德被 resetToAuto 回到自动 →
     * 用户再打开同步 → 此时 sLastAmapNight 仍等于当前值 → syncAmap 判定
     * "已经发过了"直接跳过 → 高德停在自动模式不再跟随。必须让重开时能重发一次。
     */
    public static void resetAmapSyncMemo() {
        sAmapDelivered = null;
        sAmapAttempted = null;
        sAmapPending = false;
        cancelPendingFlush();
    }

    // ================= m287：高德昼夜补发窗口 =================

    /**
     * 桌面失去焦点时启动一个**有限时长**的补发窗口。
     *
     * <h4>为什么需要它</h4>
     *
     * 实测：高德只在**自己在前台**时应用这一刻的昼夜广播，在后台收到的直接丢弃。
     * 用户在桌面设置页切昼夜 → 高德在后台 → 那一发无效。而「切到高德」这个动作
     * 我们收不到任何回调（没有 startActivity 过场、也没有通知事件）。
     *
     * 所以在桌面 onPause 时开一个窗口，每隔几秒探一次"高德是不是到前台了"，
     * 是就补发，发成功即停。这是唯一不依赖无障碍、不轮询过久、也不改产品属性的办法。
     *
     * <h4>为什么是 30 秒 / 3 秒</h4>
     *
     * 30 秒覆盖"退出设置 → 找高德图标 → 点开"的正常路径；3 秒一次对 2G 车机
     * 只是一次 getRunningAppProcesses 的代价（几十 KB，无 IO）。
     * 超时就放弃——用户早就去了别处，再探下去纯浪费电。
     *
     * 只在**确实欠着一发**时启动，常态下（无 pending）这个方法是空转。
     */
    private static final long FLUSH_INTERVAL_MS = 3000L;
    private static final long FLUSH_WINDOW_MS = 30000L;
    private static long flushDeadline;
    /**
     * m287 二改：窗口自己持有 Application Context，**不读 observingContext**。
     *
     * 第一版读 observingContext，实测补发一次都没发生：桌面 onPause 时
     * {@link #stop(Activity)} 会把它置 null，而 FLUSH_TICK 第一句就是
     * `if (c == null) return;` —— 窗口刚开就自己熄火。
     * 用 Application Context 与 Activity 生命周期彻底解耦。
     */
    private static Context flushContext;
    private static final Runnable FLUSH_TICK = new Runnable() {
        @Override public void run() {
            Context c = flushContext;
            if (c == null || !sAmapPending) return;
            if (SystemClock.elapsedRealtime() > flushDeadline) {
                cancelPendingFlush();   // 窗口到点，放弃
                return;
            }
            /*
             * m289：按返回值决定是否继续。
             *
             * 上一版无论 flushAmapPending 返回什么都重排下一次，而且
             * flushAmapPending 自己也不清 pending —— 两个问题叠起来就是
             * "每 3 秒一直发到 30 秒窗口耗尽"。现在 send 成功即收手。
             */
            if (flushAmapPending(c)) return;
            MAIN.postDelayed(this, FLUSH_INTERVAL_MS);
        }
    };

    private static void cancelPendingFlush() {
        MAIN.removeCallbacks(FLUSH_TICK);
        flushDeadline = 0L;
        flushContext = null;
    }

    /**
     * m287：桌面丢失焦点时调用（HomeActivity/GardenActivity onPause）。
     *
     * 只有欠着一发、且窗口没在跑才启动，避免每次 onPause 都重新挂一个 tick。
     */
    public static void startAmapFlushWindow(Context c) {
        if (c == null || !sAmapPending) return;
        if (mode(c) == DayNightPolicy.AMAP || !Prefs.syncAmapNight(c)) return;
        if (flushDeadline > 0L) return;   // 已经在跑
        android.util.Log.i("leghome.NightMode", "flush window start, pending=" + sAmapPending);
        flushContext = c.getApplicationContext();
        flushDeadline = SystemClock.elapsedRealtime() + FLUSH_WINDOW_MS;
        MAIN.removeCallbacks(FLUSH_TICK);
        MAIN.postDelayed(FLUSH_TICK, FLUSH_INTERVAL_MS);
    }

    private static boolean evaluate(Context c, boolean immediate) {
        int selected = mode(c);
        boolean systemNight = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int brightness = -1;
        if (DayNightPolicy.usesBrightness(selected)) {
            try {
                brightness = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
            } catch (Settings.SettingNotFoundException | SecurityException ignored) { }
        }
        long now = System.currentTimeMillis();
        // m107：哈弗大灯来自嘟嘟哈弗专享协议（德赛西威车况服务 / 灯光广播）。
        // 无信号时 get() 为 null，m285 起判日间（不降级跟系统、不伪造状态）。
        Boolean headlights = selected == DayNightPolicy.HEADLIGHTS
                ? cn.aomcarfiled.compat.HavalHeadlights.get() : null;
        // m231：跟随高德地图模式读高德昼夜广播状态；m285 起无信号判日间。
        /*
         * m280：取值前先让 AmapDayNightState 用高德的判据重算一次。
         *
         * 反编译实证高德的夜间来自两路输入：uiMode 或 屏幕亮度 < 13%。
         * 而 m279 只在 start() 推断一次，读到的是启动瞬间的亮度——车机上
         * "过隧道变暗"是运行中发生的，只推一次就永远停在启动结论。
         *
         * 这里借 evaluate() 这个既有心跳（每 2s / 每次事件都会跑）驱动重算，
         * 不新起线程；tickBrightness 内部三重早退（有真广播则不推断、
         * 结论未变则不动），常态下成本是一次 boolean 比较。
         */
        if (selected == DayNightPolicy.AMAP) {
            cn.aomcarfiled.compat.AmapDayNightState.tickBrightness(c);
        }
        // m363：AMAP 模式补 30min 时效 + 钟点兜底（防高德停发后闪回日间）。
        // 预处理后仍传进 desiredNight，其它模式的口径与全部断言不变。
        Boolean amapNight = null;
        if (selected == DayNightPolicy.AMAP) {
            amapNight = Boolean.valueOf(DayNightPolicy.amapNightEffective(
                    cn.aomcarfiled.compat.AmapDayNightState.get(),
                    cn.aomcarfiled.compat.AmapDayNightState.freshAgeMs(), now));
        }
        /*
         * m357：太阳位置 2 分钟缓存（对齐嘟嘟 k/c.g() 模式2）。
         * m380：BRIGHTNESS / HEADLIGHTS 也需要太阳结论做"下限约束"——
         * 太阳夜恒夜（晚上关灯/高亮度不切白），太阳昼才允许灯/亮度判日。
         * 只在用到太阳的四个模式算；坐标变化（用户改城市）立即失效；
         * evaluate 每 2s 跑一次，缓存后 98% 的心跳只是一次长整型比较。
         */
        boolean needSolar = selected == DayNightPolicy.SUN
                || selected == DayNightPolicy.SUN_BRIGHTNESS
                || selected == DayNightPolicy.BRIGHTNESS
                || selected == DayNightPolicy.HEADLIGHTS;
        Boolean solarCached = null;
        if (needSolar) {
            double lat = Prefs.weatherLat(c), lon = Prefs.weatherLon(c);
            long elapsed = SystemClock.elapsedRealtime();
            if (solarCachedNight == null || lat != solarCachedLat || lon != solarCachedLon
                    || DayNightPolicy.solarComputeDue(elapsed, solarCachedAt)) {
                solarCachedNight = DayNightPolicy.solarNight(now, lat, lon);
                solarCachedAt = elapsed;
                solarCachedLat = lat;
                solarCachedLon = lon;
            }
            solarCached = solarCachedNight;
        }
        boolean desired = DayNightPolicy.desiredNight(selected, systemNight,
                brightness, brightnessThreshold(c), now,
                Prefs.weatherLat(c), Prefs.weatherLon(c), headlights, amapNight,
                brightnessInverted(c), solarCached);
        boolean initialized = STATE.initialized();
        boolean previous = STATE.current();
        STATE.update(desired, SystemClock.elapsedRealtime(), delaySeconds(c),
                immediate || selected != evaluatedMode || selected <= DayNightPolicy.NIGHT);
        evaluatedMode = selected;
        return initialized && previous != STATE.current();
    }

    /** Pair with stop(Activity) in onPause; the callback should refresh cached Paints/Views. */
    public static void start(Activity activity, Runnable onChanged) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        stopObserving();
        owner = new WeakReference<>(activity);
        changed = onChanged;
        observingContext = activity.getApplicationContext();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        observingContext.registerReceiver(CLOCK, filter);
        observingContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, BRIGHTNESS);
        prefs(observingContext).registerOnSharedPreferenceChangeListener(PREFERENCE);
        cn.aomcarfiled.compat.HavalHeadlights.start(observingContext);
        cn.aomcarfiled.compat.AmapDayNightState.start(observingContext);
        refresh(activity);
    }

    public static void stop(Activity activity) {
        if (owner != null && owner.get() == activity) stopObserving();
    }

    private static void stopObserving() {
        MAIN.removeCallbacks(CHECK);
        MAIN.removeCallbacks(DELIVER);
        if (observingContext != null) {
            observingContext.unregisterReceiver(CLOCK);
            observingContext.getContentResolver().unregisterContentObserver(BRIGHTNESS);
            prefs(observingContext).unregisterOnSharedPreferenceChangeListener(PREFERENCE);
            cn.aomcarfiled.compat.HavalHeadlights.stop(observingContext);
            cn.aomcarfiled.compat.AmapDayNightState.stop(observingContext);
        }
        observingContext = null;
        owner = null;
        changed = null;
        STATE.cancelPending(); // Only continuous foreground observations count toward debounce.
    }

    private static final Runnable CHECK = () -> {
        Activity activity = owner == null ? null : owner.get();
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) refresh(activity);
    };
    private static final Runnable DELIVER = () -> {
        Activity activity = owner == null ? null : owner.get();
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed() && changed != null) {
            changed.run();
        }
    };

    /** 大灯信号变化（德赛西威 AIDL 回调 / 灯光广播）后重算昼夜；可在 Binder 线程调用。 */
    public static void vehicleSignalChanged(Context c) {
        if (observingContext == null) return;
        MAIN.removeCallbacks(CHECK);
        MAIN.post(CHECK);
    }

    private static void notifyChanged() {
        // m548：日夜双壁纸——日夜状态变化时壁纸层必须重新按组取图。
        // 壁纸层不是 Listener（m281 已确立的口径），只在 setDarkenWallpaper 里刷一次不够，
        // 自动日夜切换走的是这里；放在早退判断之前，observingContext 空也能重算
        // （refreshGlobal 内部对无实例有守卫）。幂等：未换组时 update 会跳过 load。
        cn.aomcarfiled.ui.WallpaperController.refreshGlobal();
        if (observingContext == null) return;
        MAIN.removeCallbacks(DELIVER);
        MAIN.post(DELIVER);
    }

    private static void schedulePending() {
        MAIN.removeCallbacks(CHECK);
        if (observingContext == null) return;
        long remaining = STATE.remainingMillis(SystemClock.elapsedRealtime(), delaySeconds(observingContext));
        if (remaining > 0) MAIN.postDelayed(CHECK, remaining);
    }

    private static final BroadcastReceiver CLOCK = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { CHECK.run(); }
    };
    private static final ContentObserver BRIGHTNESS = new ContentObserver(MAIN) {
        @Override public void onChange(boolean selfChange) {
            if (observingContext == null) return;
            /*
             * m280：AMAP 模式也必须监听亮度。
             *
             * 反编译实证高德自己的判据是 uiMode **或** 屏幕亮度 < 13%
             * （getCurrentBrightnessMode），而车机上"过隧道/夜间行车变暗"
             * 正是靠亮度那一支。原来这里只放行 usesBrightness() 的两种模式，
             * AMAP 不在内 → 亮度变了不重算 → 跟随高德永远停在启动时的结论。
             */
            int m = mode(observingContext);
            if (DayNightPolicy.usesBrightness(m) || m == DayNightPolicy.AMAP
                    // m306：大灯模式也吃亮度——见 HavalHeadlights 的亮度来源说明。
                    || m == DayNightPolicy.HEADLIGHTS) {
                CHECK.run();
            }
        }
    };
    private static final SharedPreferences.OnSharedPreferenceChangeListener PREFERENCE = (sp, key) -> {
        if (key == null || key.startsWith("night_") || key.equals("weather_lat") || key.equals("weather_lon")) {
            CHECK.run();
        }
    };
}
