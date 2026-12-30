package cn.aomcarfiled.garden;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioManager;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import cn.aomcarfiled.ui.Ui;

/**
 * 负一屏底部 · 「控制中心」长条圆角钮（m163 改造）。
 *
 * 2026-11-21 用户「负一屏系统快捷开关修改，dock 栏上显示控制中心长条圆角矩形按钮，
 * 点击向上弹出二级菜单显示具体功能」：原来这里把 WiFi / 蓝牙 / 热点 / 音量四颗方钮
 * 直接平铺在 dock 底板上，占了一整段。现在四颗收进这一颗长条钮——底栏只留一枚
 * 带滑杆图标 + 状态小点的圆角钮，点它回调宿主 {@link Host#onOpenControlCenter()}，
 * 由宿主打开**原车控制中心界面**（m446 起；此前是弹自绘宫格二级菜单）。
 *
 * 读态 / 切换逻辑（WiFi / 蓝牙 / 热点 / 音量）一字未改，只是从「自己画四颗钮并
 * 就地响应点击」变成「维护状态供菜单读写」：{@link #tick} 仍 2s 节流轮询，菜单
 * 每次弹出前从 getters 取当前态，菜单行的点击动作回调 actToggle / volumeStep。
 *
 * 底板色 / 几何静态函数（{@link #dockPlateColor} / {@link #contentWidth} /
 * {@link #contentPad}）签名保留——GardenActivity 与离线自检都依赖它们；contentWidth
 * 改成一颗长条钮的宽，contentPad 归零（长条钮自带圆角、视觉边缘即 View 边界）。
 *
 * 红线：全 Canvas 自绘、onDraw 不分配对象（几何走 tmpRect/tmpPath）、
 * 零 AndroidX / 第三方依赖；字符串只在读态与动作时生成，不进 onDraw。
 */
public final class GardenSystemToggles extends View {

    private static final int TG_WIFI = 0;
    private static final int TG_BT = 1;
    private static final int TG_AP = 2;
    private static final int TG_VOL = 3;
    private static final int TOGGLE_COUNT = 3;   // WiFi/蓝牙/热点三路布尔态
    private static final int COUNT = 4;

    /** 设计基准行高：64dp（Dock 标准档）。其它档按此等比缩放。 */
    private static final float BASE_ROW_DP = 64f;
    /**
     * 长条钮宽（dp，基准档）：一个滑杆图标 + 右侧状态点阵列，比原四颗方钮窄一截。
     *
     * m185：状态点由「4 颗横排」改成「2×2 田字」（用户「4个横点改为田字排布」），
     * 横向占用从 3 个点距缩到 1 个点距，104dp 会空出一大块，故同步收窄到 88dp。
     */
    /*
     * m608（用户「控制中心加回胶囊图标重新设计」）：条宽 96 → 122dp。
     *
     * 加回的不是 m179 那个占 34dp 的大装饰块，而是缩到 18dp 宽的**标识**：
     * 两枚横胶囊（上实心下描边），用中性墨色，不跟"开态设备图标"的主题色抢；
     * 后面接 8dp 间距再排四个设备图标。多出来的 26dp 是从音乐卡借的 ——
     * 用户要这个标识，宽度就得给。
     */
    /*
     * m611（用户「左胶囊右 4 点的版本」）：回到 m163~m605 那一版长条钮 ——
     * 左边一枚双胶囊开关图标、右边 2×2 田字四颗状态点，整条一个点击区。
     *
     * 宽度取 m185 收窄后的 **88dp**：田字横向只占 1 个点距，104dp 会空出一大块。
     * 尺寸：胶囊 20×7dp 两枚（缝 4dp）、状态点径 3.6dp、点距 6dp（横竖同距才方正）。
     * 编号顺序沿用 m185：左上 WiFi、右上蓝牙、左下热点、右下音量。
     */
    private static final float PILL_W_DP = 88f;
    /** 双胶囊图标：每枚宽 20dp、高 7dp、两枚缝 4dp。 */
    private static final float CAP_W_DP = 20f;
    private static final float CAP_H_DP = 7f;
    private static final float CAP_GAP_DP = 4f;
    /** 胶囊与状态点阵之间的间距。 */
    private static final float CAP_TO_DOTS_DP = 14f;
    /** 状态点：径 3.6dp、点距 6dp。 */
    private static final float DOT_R_DP = 3.6f;
    private static final float DOT_GAP_DP = 6f;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 图标内实心点/中心圆专用（m606）：与描边笔分开，否则 FILL 会串到下一个图标。 */
    private final Paint pDotFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDotOn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDotOff = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final Path tmpPath = new Path();

    private final boolean[] tgOn = new boolean[COUNT];
    private long lastTgPoll;
    private int rowHeightPx;
    private boolean pressed;
    private float downX, downY;
    private boolean moved;
    private float slopPx;

    /** 音量状态：静音态 + 当前档位，2s 节流读一次。 */
    private boolean volMuted;
    private int volLevel, volMax = 1;
    private Host host;

    public GardenSystemToggles(Context c) {
        super(c);
        pIcon.setStyle(Paint.Style.STROKE);
        pIcon.setStrokeCap(Paint.Cap.ROUND);
        pIcon.setStrokeJoin(Paint.Join.ROUND);
        pIcon.setColor(GardenTone.text(c));
        pBg.setStyle(Paint.Style.FILL);
        pEdge.setStyle(Paint.Style.STROKE);
        // m171：未激活态近白；m184 日间换近黑，同一档 alpha 分别给。
        pDotOff.setColor(GardenTone.ink(c, 0.55f, 0.55f));
        slopPx = ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
        setContentDescription("控制中心");
        pollTogglesNow();
    }

    /** 宿主把底部行高（Dock 竖栏厚度）传进来，切档位后重传一次。 */
    public void setRowHeightPx(int pixels) {
        int v = Math.max(0, pixels);
        if (rowHeightPx == v) return;
        rowHeightPx = v;
        requestLayout();
        invalidate();
    }

    private float rowHeight() {
        return rowHeightPx > 0 ? rowHeightPx : Math.max(1f, getHeight());
    }

    private static float scale(Context c, float rowH) {
        return rowH / Math.max(1f, Ui.dpf(c, BASE_ROW_DP));
    }

    /** dock 栏底板色（GardenTone 材质），宿主 GardenActivity 取用。 */
    public static int dockPlateColor(Context c) {
        float a = cn.aomcarfiled.data.GardenDockAlpha.plate(
                cn.aomcarfiled.data.Prefs.widgetAlpha(c),
                cn.aomcarfiled.data.Prefs.gardenDockAlpha(c),
                cn.aomcarfiled.data.NightMode.isNight(c), Ui.WALL_PLATE_MIN);
        // m184：卡面颜色随昼夜翻转（夜间纯黑、日间浅灰 #EDEDED），透明度口径不变。
        return Ui.alpha(GardenTone.card(c), a);
    }

    /** dock 栏底板描边色（m184 抽出来，宿主 GardenActivity 建底板时要用同一档）。 */
    public static int dockPlateEdge(Context c) {
        return GardenTone.edge(c);
    }

    /** 长条钮实宽（px）：随行高等比缩放；宿主排音乐卡左边距用同一函数。 */
    public static float contentWidth(Context c, float rowHeightPx) {
        float rh = rowHeightPx > 0 ? rowHeightPx : Ui.dpf(c, BASE_ROW_DP);
        return Ui.dpf(c, PILL_W_DP) * scale(c, rh);
    }

    /** 长条钮自带圆角，视觉边缘即 View 边界，单侧卡内衬为 0。 */
    public static float contentPad(Context c, float rowHeightPx) {
        return 0f;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float rh = rowHeight();
        int wantW = Math.round(contentWidth(getContext(), rh));
        int wantH = Math.round(rh);
        setMeasuredDimension(resolveSize(wantW, wSpec), resolveSize(wantH, hSpec));
    }

    // ------------------------------------------------------------ 绘制

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        Context c = getContext();

        /*
         * m611 用户点名的版本：**左胶囊 + 右 4 点**（= m163 引入、m185 定型的形态）。
         *
         * 完整来回（写进代码免得再来一轮）：
         *   m163  四颗方钮收进一条长条（滑杆/胶囊图标 + 状态点）
         *   m179  胶囊换成"双胶囊开关"厚 icon（35dp tile）
         *   m185  状态点 4 颗横排 → 2×2 田字，宽度 104 → 88dp
         *   m446  整条点击 → 直接打开原车控制中心
         *   m606  胶囊删掉，改 4 个真设备图标 + 状态点
         *   m608  加回 18dp 胶囊标识
         *   m609  只画图标（无壳）
         *   m610  四颗独立方钮
         *   m611  **回到左胶囊 + 右 4 点**（本条）
         *
         * 形态：一条 88dp 圆角长条（底板 surface@86% + 1dp 描边），左侧双胶囊开关图标
         * （上枚实心 track + 靠右滑块，下枚描边 track + 靠左滑块，中性墨色 —— 它只表示
         * "这里是控制中心"，不承担状态），右侧 2×2 田字四颗状态点（开 = 主题色、
         * 关 = 55% ink），编号左上 WiFi / 右上蓝牙 / 左下热点 / 右下音量。
         * 交互：整条一个点击区 → 宿主开原车控制中心（m446 语义不变），按下整条 0.97。
         */
        float sc = scale(c, rowHeight());
        float radius = Ui.dpf(c, cn.aomcarfiled.ui.ButtonTokens.RADIUS_DP);
        float press = cn.aomcarfiled.ui.ButtonTokens.pressScale(pressed);

        cv.save();
        cv.scale(press, press, w / 2f, h / 2f);

        // 底板 + 描边
        tmpRect.set(0, 0, w, h);
        pBg.setStyle(Paint.Style.FILL);
        // m675：常态底色与导航按钮同口径 dockPlateColor（吃透明度档 + 昼夜地板）；
        // 按下态仍用 ButtonTokens.pressed 保持按压反馈强度。
        pBg.setColor(pressed ? cn.aomcarfiled.ui.ButtonTokens.pressed(c)
                : dockPlateColor(c));
        cv.drawRoundRect(tmpRect, radius, radius, pBg);
        pEdge.setStyle(Paint.Style.STROKE);
        pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
        pEdge.setColor(cn.aomcarfiled.ui.ButtonTokens.outline(c));
        cv.drawRoundRect(tmpRect, radius, radius, pEdge);

        float capW = Ui.dpf(c, CAP_W_DP) * sc;
        float capH = Ui.dpf(c, CAP_H_DP) * sc;
        float capGap = Ui.dpf(c, CAP_GAP_DP) * sc;
        float midGap = Ui.dpf(c, CAP_TO_DOTS_DP) * sc;
        float dotR = Ui.dpf(c, DOT_R_DP) * sc * 0.5f;
        float dotGap = Ui.dpf(c, DOT_GAP_DP) * sc;

        // 内容整体居中：胶囊块 + 间距 + 点阵块
        float dotsW = dotR * 2f * 2f + dotGap;
        float total = capW + midGap + dotsW;
        float left = (w - total) / 2f;
        float cy = h / 2f;

        // ---- 左侧：双胶囊开关图标 ----
        float capMidY = cy;
        float topY = capMidY - capGap / 2f - capH / 2f;
        float botY = capMidY + capGap / 2f + capH / 2f;
        float trackR = capH / 2f;
        int inkColor = cn.aomcarfiled.ui.ButtonTokens.fg(c);

        // 上枚：实心 track + 靠右的圆点滑块（用底板色挖空，才看得出是"滑块"）
        pBg.setStyle(Paint.Style.FILL);
        pBg.setColor(inkColor);
        tmpRect.set(left, topY - capH / 2f, left + capW, topY + capH / 2f);
        cv.drawRoundRect(tmpRect, trackR, trackR, pBg);
        // m675：滑块挖空色与主底板同口径（底板已改 dockPlateColor），否则挖空颜色不符。
        pBg.setColor(dockPlateColor(c));
        cv.drawCircle(left + capW - trackR, topY, Math.max(0.8f, trackR * 0.62f), pBg);
        // 下枚：描边 track + 靠左的实心圆点
        pIcon.setStyle(Paint.Style.STROKE);
        /*
         * m645（用户选方案 1「三处都走 IconGrid.strokePx」）：
         * 线宽不再各自定值，统一 = IconGrid.strokePx(图形边长, 下限)。
         * 下限取 1.2dp（正是本处原来的值）—— 于是这个最小的图形尺寸不变，
         * 更大的图标按 size/12 自动加粗，同一个视觉粗细。
         */
        pIcon.setStrokeWidth(cn.aomcarfiled.data.IconGrid.strokePx(capH, Ui.dpf(c, 1.2f)));
        pIcon.setColor(inkColor);
        tmpRect.set(left, botY - capH / 2f, left + capW, botY + capH / 2f);
        cv.drawRoundRect(tmpRect, trackR, trackR, pIcon);
        pIcon.setStyle(Paint.Style.FILL);
        cv.drawCircle(left + trackR, botY, Math.max(0.8f, trackR * 0.62f), pIcon);

        // ---- 右侧：2×2 田字四颗状态点 ----
        float dotsLeft = left + capW + midGap;
        float rightCx = dotsLeft + dotsW - dotR;
        float leftCx = rightCx - dotGap;
        float topCy = cy - dotGap / 2f;
        float botCy = cy + dotGap / 2f;
        for (int i = 0; i < COUNT; i++) {
            boolean on = stateAt(i);
            pDotOn.setStyle(Paint.Style.FILL);
            pDotOn.setColor(on ? cn.aomcarfiled.ui.ButtonTokens.accent()
                    : GardenTone.ink(c, 0.55f, 0.55f));
            float x = (i % 2 == 0) ? leftCx : rightCx;   // 偶左奇右（m185 顺序）
            float y = (i / 2 == 0) ? topCy : botCy;      // 0 上行、1 下行
            cv.drawCircle(x, y, dotR, pDotOn);
        }
        cv.restore();
    }

    // ------------------------------------------------------------ 触摸（点整条钮弹菜单）

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                moved = false;
                pressed = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > slopPx
                        || Math.abs(e.getY() - downY) > slopPx) {
                    moved = true;
                    if (pressed) { pressed = false; invalidate(); }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                // m611：整条一个点击区（回到 m446 语义：点它打开原车控制中心）。
                if (!moved && pressed && host != null) host.onOpenControlCenter();
                pressed = false;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    // ------------------------------------------------------------ 读态（供菜单填数据）

    /** 心跳入口：宿主每秒调一次，2s 节流读一次状态。 */
    public void tick(long nowElapsed) {
        if (getVisibility() != VISIBLE) return;
        if (nowElapsed - lastTgPoll >= 2000L) {
            lastTgPoll = nowElapsed;
            if (pollToggles(getContext())) invalidate();
        }
    }

    private boolean pollToggles(Context c) {
        boolean changed = false;
        boolean[] oldOn = tgOn.clone();

        WifiManager wm = (WifiManager) c.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        tgOn[TG_WIFI] = wm != null && wm.isWifiEnabled();

        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        tgOn[TG_BT] = bt != null && bt.isEnabled();

        int ap = -1;
        try {
            ap = Settings.Global.getInt(c.getContentResolver(), "wifi_ap_state", -1);
        } catch (Throwable ignore) {
        }
        tgOn[TG_AP] = ap == 12 || ap == 13;

        for (int i = 0; i < TOGGLE_COUNT; i++) {
            if (oldOn[i] != tgOn[i]) changed = true;
        }

        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            volMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int lvl = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            boolean m = am.isStreamMute(AudioManager.STREAM_MUSIC);
            if (lvl != volLevel || m != volMuted) changed = true;
            volLevel = lvl;
            volMuted = m;
        }
        return changed;
    }

    /** 菜单每项当前是否"开"：音量行以非静音且音量 > 1 为开。 */
    public boolean stateAt(int i) {
        if (i == TG_VOL) return !volMuted && volLevel > 1;
        return i >= 0 && i < COUNT && tgOn[i];
    }

    /**
     * 菜单每格右侧副提示文字。
     *
     * m292 起四格都是"跳系统设置页"，不再是开关，所以提示统一为入口语义。
     * 原来这里返回「开 / 关 / 63%」——那是切换语义的产物，留着会误导
     * （用户会以为点一下就关掉 WiFi）。
     *
     * 为什么保留 stateAt/get 那套读态：自检与将来改回直接切换要用，删了会
     * 变成一次不可逆的功能削减。
     */
    public String hintAt(int i) {
        return i >= 0 && i < COUNT ? "进入设置" : "";
    }

    /**
     * 菜单行点击：走原来的切换逻辑（WiFi/蓝牙/热点/音量），异常不外抛。
     *
     * m292 起 UI 已改为调用 {@link #openPageAt(int)}（跳系统页），本方法保留
     * 供自检与"将来想改回直接切换"时复用——两个动作语义不同，不合并。
     */
    public void actAt(int i) {
        actToggle(i);
    }

    /**
     * m292 用户「控制中心按钮不是快捷开关而是打开功能页面」。
     *
     * 宫格四格不再就地切换开关，而是**跳到对应的系统设置页**。
     *
     * <h4>为什么改成跳页而不是继续切换</h4>
     *
     * 直接切换在目标机（Android 6.0.1 / 9）上本来就有一半路走不通：
     *  · `WifiManager.setWifiEnabled` 从 Android 10 起对第三方应用失效；
     *  · `setWifiApEnabled` 一直是隐藏 API，靠反射、随时可能被裁；
     *  · 蓝牙 `enable()/disable()` 从 Android 13 起需要特权。
     * 结果是点下去有时变、有时静默失败，用户看到的是"这个开关不灵"。
     * 跳系统页则是**永远有效**的——那是系统自己的 UI，权限在它手上。
     *
     * <h4>四路的入口与降级</h4>
     *
     * 每一路都先试"最精确的那个页"，失败再退到上一级，最后退到无线设置总页。
     * 用 try/catch 而不是 `queryIntentActivities` 预判：本工程既有结论是
     * 探测与真正 startActivity 在车机上不一致（见 ui/ImagePicker 的注释）。
     */
    public void openPageAt(int i) {
        Context c = getContext();
        try {
            switch (i) {
                case TG_WIFI:
                    /*
                     * Android 10+ 有官方 Panel（半屏浮层，最接近"快捷开关"的观感）；
                     * 更早的版本没有 Panel，退到 WIFI_SETTINGS 整页。
                     */
                    if (Build.VERSION.SDK_INT >= 29) {
                        startOr(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, c,
                                Settings.ACTION_WIFI_SETTINGS);
                    } else {
                        startOr(Settings.ACTION_WIFI_SETTINGS, c,
                                Settings.ACTION_WIRELESS_SETTINGS);
                    }
                    return;
                case TG_BT:
                    startOr(Settings.ACTION_BLUETOOTH_SETTINGS, c,
                            Settings.ACTION_WIRELESS_SETTINGS);
                    return;
                case TG_AP:
                    openTetherSettings(c);
                    return;
                case TG_VOL:
                    startOr(Settings.ACTION_SOUND_SETTINGS, c,
                            Settings.ACTION_SETTINGS);
                    return;
                default:
                    return;
            }
        } catch (Throwable ignore) {
            // 全部入口都不可用时静默——不弹 Toast 打断用户，也不伪造已打开。
        }
    }

    /**
     * 先试 primary，抛了再试 fallback。
     *
     * 为什么不用 `queryIntentActivities` 预判：本工程在 ImagePicker 上已经踩过
     * ——探测说没有、实际能起；探测说有、startActivity 抛。直接 try 更准。
     */
    private void startOr(String primary, Context c, String fallback) {
        try {
            c.startActivity(new Intent(primary).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Throwable ignored) {
        }
        c.startActivity(new Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void actToggle(int i) {
        Context c = getContext();
        try {
            switch (i) {
                case TG_WIFI: {
                    WifiManager wm = (WifiManager) c.getApplicationContext()
                            .getSystemService(Context.WIFI_SERVICE);
                    if (wm == null) return;
                    if (Build.VERSION.SDK_INT >= 29) {
                        c.startActivity(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } else {
                        wm.setWifiEnabled(!wm.isWifiEnabled());
                    }
                    return;
                }
                case TG_BT: {
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) return;
                    if (Build.VERSION.SDK_INT >= 33) {
                        c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } else if (bt.isEnabled()) {
                        bt.disable();
                    } else if (!bt.enable()) {
                        c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                    return;
                }
                case TG_AP: {
                    WifiManager wm = (WifiManager) c.getApplicationContext()
                            .getSystemService(Context.WIFI_SERVICE);
                    if (wm == null) return;
                    try {
                        java.lang.reflect.Method m = wm.getClass().getMethod(
                                "setWifiApEnabled", WifiConfiguration.class, boolean.class);
                        m.invoke(wm, new WifiConfiguration(), !tgOn[TG_AP]);
                    } catch (Throwable t) {
                        openTetherSettings(c);
                    }
                    return;
                }
                case TG_VOL: {
                    volumeStep();
                    return;
                }
            }
        } catch (Throwable ignore) {
        } finally {
            pollTogglesNow();
            invalidate();
        }
    }

    private void openTetherSettings(Context c) {
        try {
            c.startActivity(new Intent().setClassName("com.android.settings",
                    "com.android.settings.TetherSettings")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            try {
                c.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignore) {
            }
        }
    }

    /** 音量行点击 = 媒体音量 25% 循环（原单击音量钮逻辑原样保留）。 */
    public void volumeStep() {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (max <= 0) return;
            boolean muted = am.isStreamMute(AudioManager.STREAM_MUSIC);
            int level = muted ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int idx = Math.round(level * 4f / max);
            idx = (idx + 1) % 5;
            int next = Math.round(max * idx / 4f);
            if (next <= 0) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE, 0);
            } else {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE, 0);
            }
            android.widget.Toast.makeText(getContext(),
                    "媒体音量 " + Math.round(next * 100f / max) + "%",
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignore) {
        }
        pollVolumeNow();
        invalidate();
    }

    private void pollTogglesNow() {
        lastTgPoll = android.os.SystemClock.elapsedRealtime();
        pollToggles(getContext());
    }

    /** 宿主回调：点击长条钮 → 弹控制中心二级菜单。 */
    public interface Host {
        void onOpenControlCenter();
    }

    public void setHost(Host h) { host = h; }

    /**
     * 兼容旧音量滑条定位：返回长条钮自身的矩形（page 坐标系）。m163 后音量改由
     * 控制中心菜单的 25% 循环行承担，这条路径不再触发；留着仅为旧 showVolumePopup
     * 编译通过，避免大范围删改宿主。
     */
    public RectF volumePillRectInParent() {
        return new RectF(getLeft(), getTop(), getLeft() + getWidth(), getTop() + getHeight());
    }

    /** 即时刷新音量态（菜单音量动作后同步，不必等 2s tick）。 */
    public void pollVolumeNow() {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        volMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volLevel = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        volMuted = am.isStreamMute(AudioManager.STREAM_MUSIC);
    }
}
