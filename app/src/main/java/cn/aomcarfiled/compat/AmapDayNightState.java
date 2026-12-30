package cn.aomcarfiled.compat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;
import android.util.Log;

import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.DayNightPolicy;

/**
 * m231：跟随高德地图昼夜——监听高德主动发出的全局昼夜广播，把高德当前昼/夜状态
 * 作为「跟随高德地图」模式的判据来源。
 *
 * 协议由高德车机版 classes.dex 反汇编实证（floatapp.daynight.DayNight）：
 *  · DayNight.sendNightModeBroadcast(I)：
 *      new Intent("com.autonavi.amapauto.receiver_test")
 *        .putExtra("KEY_TYPE", 10048)
 *        .putExtra("EXTRA_DAY_NIGHT_MODE", mode)；
 *      context.sendBroadcast(intent) —— 无 setPackage，是全局广播，本 renderer 可收。
 *  · mode 取值：AUTO=0 / （日间=1）/ MODE_NIGHT=2；高德只在 mode 变化时发（lastSentMode 去重）。
 *  · 触发时机：DayNight 初始化、系统 uiMode 变化、屏幕亮度变化及其周期检查。
 *
 * 与 AmapDayNight（我方 → 高德，单向设置）方向相反，本类是 高德 → 我方。
 * m285 起口径：get() 为 null（无信号）时，NightMode/desiredNight 的 AMAP 分支判**日间**，
 * 既不再降级跟随系统，也不再沿用上次高德结论；有推断值时推断也算信号。
 *
 * 取证边界：车机版 DayNight 模块在雷电9 模拟器未初始化（dumpsys 无该广播记录），
 * 真车行为上线抓包校准；设置页「高德昼夜状态」行实时显示是否收到信号，便于排查。
 */
public final class AmapDayNightState {

    private static final String TAG = "leghome.AmapDayNightState";
    /** 高德主动广播的 action（全局，无 setPackage）。 */
    public static final String ACTION = "com.autonavi.amapauto.receiver_test";
    public static final String EXTRA_KEY_TYPE = "KEY_TYPE";
    public static final String EXTRA_MODE = "EXTRA_DAY_NIGHT_MODE";
    public static final int TYPE_DAY_NIGHT = 10048;

    private static volatile Boolean sNight = null;
    private static volatile String sSource = "无信号";
    private static volatile long sAt = 0L;
    /** m363：wall 时刻，供 30 分钟时效判断（sAt 是 elapsedRealtime，重启会归零）。 */
    private static volatile long sAtWall = 0L;
    private static Context sApp;
    private static boolean sStarted;
    private static BroadcastReceiver sReceiver;

    private AmapDayNightState() { }

    /** 三态：null = 无信号（m285 起判日间），TRUE = 高德夜间，FALSE = 高德日间。 */
    public static Boolean get() { return sNight; }

    /**
     * m288：从高德 10019 广播的 EXTRA_STATE 读昼夜（37 = 日间 / 38 = 夜间）。
     *
     * <h4>为什么需要这条路</h4>
     *
     * 我们原来只监听 `receiver_test` + EXTRA_DAY_NIGHT_MODE，那是**我们发给高德的**
     * 协议；高德**回传**给我们用的是另一条：`AUTONAVI_STANDARD_BROADCAST_SEND` +
     * KEY_TYPE=10019 + EXTRA_STATE。
     *
     * 实测（logcat 实证，不是推断）：在高德内点「白天」「黑夜」，`receiver_test`
     * 一条都没有；而 NavCardStore 立刻打出 `nav state=38`。也就是说高德一直在把
     * 昼夜告诉我们，只是这条路被 m239 当成"与导航无关的状态"丢掉了。
     *
     * 反编译野菜 2.1.7 的接收器 `Lm/a;->onReceive` 印证取值：37 日间 / 38 夜间。
     *
     * @param night true = state 38（夜间）
     */
    public static void acceptStateExtra(boolean night) {
        apply(night, "高德 10019 EXTRA_STATE=" + (night ? 38 : 37));
    }

    public static long updatedAt() { return sAt; }

    /** m363：距离上次高德昼夜信号的墙上时钟间隔（ms），无信号返回 -1。 */
    public static long freshAgeMs() {
        return sAtWall <= 0 ? -1 : System.currentTimeMillis() - sAtWall;
    }

    /** 设置页如实显示接入状态，不把「无信号」写成「高德日间」。 */
    public static String statusText() {
        Boolean v = sNight;
        if (v == null) {
            /*
             * m278：区分「刚查过、还在等回包」与「压根没信号」。
             *
             * 不区分的话，用户点进设置看到的永远是同一句"无信号"，分不清是
             * 高德不回、还是我们没查 —— 排查时最需要这个区分。
             */
            long since = SystemClock.elapsedRealtime() - sRequestedAt;
            if (sRequestedAt > 0 && since >= 0 && since < QUERY_WAIT_MS) {
                return "正在向高德查询当前昼夜状态…（已发出查询 "
                        + since + "ms）";
            }
            if (sRequestedAt > 0) {
                return "已查询但高德未回报（" + QUERY_WAIT_MS
                        + "ms 内无回包）；当前按日间处理。可确认高德已启动过"
                        + "（未启动时其昼夜模块不初始化）";
            }
            return "无信号（尚未查询）；当前按日间处理，不卡死主题";
        }
        return "已接入：" + sSource + " · 高德" + (v ? "夜间" : "日间");
    }

    /** 由 NightMode.start() 调用；与 stop() 成对。重复调用不会重复注册。 */
    public static synchronized void start(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        if (sStarted && sApp == app) return;
        if (sStarted) stop(app);
        sApp = app;
        sStarted = true;
        // m363：进程重启后先接上上次的高德昼夜结论，防进桌面闪一下。
        try {
            long t0 = Prefs.amapNightAt(app);
            if (t0 > 0 && System.currentTimeMillis() - t0 < DayNightPolicy.AMAP_FRESH_MS) {
                sNight = Boolean.valueOf(Prefs.amapNight(app));
                sAtWall = t0;
                sSource = "高德昼夜（上次会话）";
            }
        } catch (Throwable ignore) {
        }
        sReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null || !ACTION.equals(intent.getAction())) return;
                int keyType = intent.getIntExtra(EXTRA_KEY_TYPE, -1);
                if (keyType != TYPE_DAY_NIGHT) return;
                int raw = intent.getIntExtra(EXTRA_MODE, -1);
                /*
                 * m279 反编译实证（androguard 拆 floatapp.daynight.DayNight）：
                 *
                 *   checkAndSendModeBroadcast() 的真实逻辑是
                 *     if (getCurrentNightMode() == 32 /*UI_MODE_NIGHT_YES*\/) mode = 2;
                 *     else if (getCurrentBrightnessMode() == 2)                mode = 2;
                 *     else                                                     mode = 0;
                 *     if (mode != lastSentMode) { lastSentMode = mode; send(mode); }
                 *
                 * 两个关键事实，直接推翻我们之前的理解：
                 *
                 * ① **高德从不发 1**。它只有两个输出：2（夜间）和 0（非夜间）。
                 *    所以 0 必须读成**日间**，不能读成"自动/无信号"。
                 *    原实现把 0 归为 null（降级跟随系统），于是"夜间→白天"这一跳
                 *    永远不生效 —— 用户说的"不会读取高德当前状态"正是这个。
                 *
                 * ② **lastSentMode 初值是 0**，所以高德在日间启动时算出 0 与初值相等，
                 *    一声不吭。这就是"白天完全收不到信号"的原因，也是必须主动查询
                 *    （见 requestCurrentState）的理由。
                 *
                 * 真值是 1 的情况仍然保留（万一某个版本真的发 1），当日间处理。
                 */
                Boolean night;
                String label;
                if (raw == AmapDayNight.MODE_NIGHT) {
                    night = Boolean.TRUE;
                    label = "夜间";
                } else if (raw == AmapDayNight.MODE_DAY || raw == 0) {
                    // 0 = 高德的"非夜间"（反编译确证），不是"自动"
                    night = Boolean.FALSE;
                    label = "日间";
                } else {
                    night = null;
                    label = "未知(" + raw + ")";
                }
                apply(night, "高德广播 " + ACTION + " KEY_TYPE=" + keyType + " mode=" + raw + "(" + label + ")");
            }
        };
        try {
            app.registerReceiver(sReceiver, new IntentFilter(ACTION));
            Log.i(TAG, "registered " + ACTION);
        } catch (Throwable t) {
            Log.w(TAG, "register receiver failed", t);
            sReceiver = null;
        }
        /*
         * m278 用户「昼夜跟随高德失败，不会读取高德当前状态」。
         *
         * 根因：本类原来**只被动等**高德主动广播，而高德在
         * floatapp.daynight.DayNight 里用 lastSentMode 去重 —— 只在自己状态
         * **变化**时才发。于是只要「高德先变成夜间 → 我们再启动/注册接收器」，
         * 这一发就永久错过，get() 恒为 null，主题落不到高德的真实状态。
         *
         * 修法：注册完接收器立刻主动查询一次。高德标准广播协议里查询请求走
         * 同一条 RECV 通道（KEY_TYPE=10048 + EXTRA_REQUEST_AUTO_STATE），
         * 与 AmapNavRefresh 用 12404 查询导航状态是同一个套路。
         *
         * 请求之后高德应回发 ACTION 广播，走上面那个 onReceive 落地；
         * 若它不回（版本差异/未初始化），保持 null → m285 起按日间处理，
         * 不会把主题卡死在错误状态。
         */
        requestCurrentState(app);
    }

    /**
     * m278：主动向高德索取当前昼夜状态。
     *
     * 为什么需要额外加一个"过期"概念：请求发出去后，高德的回包可能在几百毫秒后
     * 才到，也可能永远不来。夜间评估每 2s 跑一次，这段时间里 get() 仍返回上上次
     * 的值（或 null）——这正是用户看到"读了但没读到"的原因。
     *
     * 用 sRequestedAt 记录最近一次查询时刻，statusText() 据此区分
     * 「查询中」与「无信号」；评估逻辑本身不变（null 就按日间）。
     */
    private static void requestCurrentState(Context c) {
        if (c == null) return;
        sRequestedAt = SystemClock.elapsedRealtime();
        /*
         * m290 用户「高德地图点击白天模式会自动切回自动时什么问题」。
         *
         * <h4>根因：主动查询会打乱高德自己的档位</h4>
         *
         * 这里原来会发 `EXTRA_REQUEST_AUTO_STATE=1` 去"问"高德当前状态。
         * 实测（截图 + 日志双证）：在**高德自己界面里点「黑夜」，它立刻变白天**。
         *
         *   点黑夜 → 收到 38（夜）
         *   52ms 后 → 收到 37（日）    ← 这一条是我们自己问出来的
         *
         * 参数名里那个 AUTO 不是装饰：它让高德**重走一遍自动判定**
         * （uiMode 或亮度），自动判定的结果通常是白天，于是用户刚点的
         * 手动档被覆盖。表现就是"点白天/黑夜，自动切回自动"。
         *
         * <h4>为什么直接删而不是加节流</h4>
         *
         * 原本加这套查询是为了解决"高德白天不主动广播"（m278）。但现在
         * 我们已经从 10019 的 EXTRA_STATE 拿到了昼夜（m288），而 10019 是
         * 高德**持续在发**的导航状态广播（1Hz 巡航心跳），根本不需要我们问。
         *
         * 也就是说：查询这条路的历史理由已经消失，而它的副作用会直接破坏
         * 用户在高德里的手动选择。留着只有害处。
         *
         * 保留本地推断：万一高德一次 10019 都没发（没启动过），至少还有
         * 系统 uiMode 的近似值可用，且它**不会碰高德**，没有副作用。
         */
        applyLocalInference(c);
    }

    /**
     * m279：高德沉默时，用它自己的判据本地推断一次。
     *
     * 只在还没有任何高德回包时生效 —— 一旦收到过真广播，就以广播为准，
     * 不再用推断覆盖（推断只是"高德不说话时的近似"，不能反客为主）。
     *
     * m280 修正：判据必须**完整复刻**高德的 `checkAndSendModeBroadcast()`，
     * 而不是只看 uiMode。反编译确证它有两路输入：
     *
     *   getCurrentNightMode()      = (uiMode & 48) == 32   → UI_MODE_NIGHT_YES
     *   getCurrentBrightnessMode() = screen_brightness 换算成百分比后 < 13 则为夜间
     *                                （读不到时按 128 兜底：128*100/255 = 50，即日间）
     *
     *   if (nightMode == 32)     mode = 2;
     *   else if (brightness == 2) mode = 2;
     *   else                      mode = 0;
     *
     * 关键：**车机上高德变夜多半靠亮度**（过隧道、夜间行车调暗屏幕会改
     * SCREEN_BRIGHTNESS），只读 uiMode 会一直判日间 —— 这就是用户说的
     * "跟随高德没生效"。两道判据都要有。
     */
    private static void applyLocalInference(Context c) {
        if (sFromBroadcast) return;   // m280：只有真广播才压制推断，推断自身可反复更新
        try {
            boolean uiNight = (c.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            boolean dimNight = isBrightnessNight(c);
            boolean night = uiNight || dimNight;
            apply(night, "系统推断（高德未回报 · uiMode=" + (uiNight ? "夜" : "日")
                    + " 亮度=" + (dimNight ? "夜" : "日") + "）");
        } catch (Throwable t) {
            Log.w(TAG, "local inference failed", t);
        }
    }

    /**
     * m280：复刻高德 `getCurrentBrightnessMode()` 的判定。
     *
     * 原始字节码的换算顺序是：
     *   raw = Settings.System.getInt("screen_brightness")   // 0..255
     *   if (raw == 0) raw = 128                             // 读不到时兜底
     *   pct = raw * 100 / 255
     *   return pct < 13 ? 2(夜间) : 1(日间)
     *
     * 按 bytecode 逐句复刻，不做"看起来更合理"的改动 —— 与高德判据一致才有意义。
     */
    private static boolean isBrightnessNight(Context c) {
        int raw = 0;
        try {
            raw = android.provider.Settings.System.getInt(
                    c.getContentResolver(), "screen_brightness");
        } catch (Throwable ignore) {
            // 与高德一致：读失败就保持 0，走下面的兜底
        }
        if (raw == 0) raw = 128;
        int pct = raw * 100 / 255;
        return pct < 13;
    }

    /** m278：高德标准广播的接收通道（与 AmapDayNight 同一个 action）。 */
    private static final String AMAP_RECV_ACTION = "AUTONAVI_STANDARD_BROADCAST_RECV";

    /**
     * m278：手动重查入口，供设置页「高德昼夜状态」行点击调用。
     *
     * m290 语义变更：**不再向高德发查询广播**，只在本应用侧重算一次本地推断。
     *
     * 原来这里会发 `EXTRA_REQUEST_AUTO_STATE=1`，实测会让高德重走自动判定、
     * 把它自己的手动档（用户点的白天/黑夜）覆盖掉——这正是用户报的
     * "点白天会自动切回自动"。所以这条路径被切断。
     *
     * 现在它只做两件事：刷新本地推断值 + 给 UI 一个可点的动作。
     * 真正的高德状态仍然靠它持续发的 10019 广播进来（m288）。
     *
     * @return 恒为 true（有 Context 就算成功；不再表示"发出了查询"）
     */
    public static boolean requestNow(Context c) {
        if (c == null) return false;
        Context app = c.getApplicationContext();
        if (app == null) return false;
        sApp = app;
        requestCurrentState(app);
        return true;
    }

    /** m278：最近一次主动查询的时刻；0 = 从未查询。 */
    private static volatile long sRequestedAt = 0L;

    /**
     * m280：上次"亮度推断"的结果，用于在高德沉默期间持续跟随亮度变化。
     *
     * 为什么必须周期重算：m279 只在 start() 推断一次，那时读到的是启动瞬间的亮度。
     * 车机上"过隧道变暗"是运行中发生的，只推断一次就永远停在启动时的结论。
     *
     * 复刻高德的节拍：它用 `startBrightnessCheckTask()` 挂了一个循环 Runnable
     * （见 DayNight$2），周期性地重算并按 lastSentMode 去重后广播。
     * 我们不需要自己起线程——借助现有的 Ticker（1s 心跳）在
     * {@link #tickBrightness(Context)} 里做同样的事，且同样去重。
     */
    private static Boolean sLastInferred;

    /**
     * 值是不是来自高德真广播（而非本地推断）。
     *
     * m280：这个区分是必须的 —— 推断值也会写进 sNight，若用 `sNight != null`
     * 判断"已收到广播"，第一次推断成功后就会永久停止重算，
     * 车机上"过隧道变暗"再也跟不动（这正是本次踩到的 bug）。
     */
    private static volatile boolean sFromBroadcast;

    /**
     * m280：周期性用高德的判据重算一次。由 NightMode 的 evaluate 驱动。
     *
     * 三重早退，保证常态下只是一次 boolean 比较：
     *  ① 已经收到过**高德真广播** → 不再推断（以广播为准；推断值不算）；
     *  ② 结论与上次相同 → 不动（避免每秒刷主题）；
     *  ③ 未注册（没 start 过）→ 不做事。
     */
    public static void tickBrightness(Context c) {
        if (c == null || !sStarted) return;
        if (sFromBroadcast) return;          // ① 只有真广播才压制推断
        try {
            boolean uiNight = (c.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            boolean dimNight = isBrightnessNight(c);
            boolean night = uiNight || dimNight;
            Boolean last = sLastInferred;
            if (last != null && last.booleanValue() == night) return;   // ② 去重
            sLastInferred = Boolean.valueOf(night);
            apply(night, "系统推断（高德未回报 · uiMode=" + (uiNight ? "夜" : "日")
                    + " 亮度=" + (dimNight ? "夜" : "日") + "）");
        } catch (Throwable t) {
            Log.w(TAG, "tick inference failed", t);
        }
    }

    /** m278：查询过但还没收到回包的时间窗（毫秒）。 */
    private static final long QUERY_WAIT_MS = 4000L;

    /** 注销广播；保留最近一次真实读数，避免 Activity 切换时主题闪跳。 */
    public static synchronized void stop(Context c) {
        if (sApp != null && sReceiver != null) {
            try { sApp.unregisterReceiver(sReceiver); }
            catch (Throwable t) { Log.w(TAG, "unregister receiver failed", t); }
        }
        sReceiver = null;
        sStarted = false;
    }

    private static void apply(Boolean value, String from) {
        /*
         * m280：按来源标记 sFromBroadcast。
         *
         * 只有高德真广播才置 true —— 推断值写进来时必须保持 false，
         * 否则第一次推断成功后就会永久压制后续重算（本次踩到的 bug）。
         * 判断依据用来源字符串前缀：广播那一路固定以 "高德广播" 开头。
         */
        sFromBroadcast = from != null
                && (from.startsWith("高德广播") || from.startsWith("高德 10019"));
        sNight = value;
        sSource = from;
        sAt = SystemClock.elapsedRealtime();
        // m363：落盘供下次启动恢复；只存有效的昼/夜结论，null 不覆盖。
        if (value != null) {
            sAtWall = System.currentTimeMillis();
            try {
                Prefs.setAmapNight(sApp, value, sAtWall);
            } catch (Throwable ignore) {
            }
        }
        Log.i(TAG, "amapNight=" + (value == null ? "AUTO" : (value ? "NIGHT" : "DAY")) + " src=" + from);
        Context c = sApp;
        if (c != null) NightMode.vehicleSignalChanged(c);
    }
}
