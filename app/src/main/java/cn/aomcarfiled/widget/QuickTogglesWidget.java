package cn.aomcarfiled.widget;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;

import cn.aomcarfiled.ui.Ui;

/**
 * 快捷开关（2x1）：WiFi / 蓝牙 / 音量 / 亮度。
 *
 * 四个开关的行为不是一套逻辑，各有各的"最后一公里"：
 *  · WiFi   —— API 29 起普通应用不再被允许直接 setWifiEnabled，只能跳系统面板；
 *              5.x/6.x 车机上直接生效（这正是本项目目标设备，等于白赚）。
 *  · 蓝牙   —— 同理，API 33 起 enable() 对第三方失效，回落到系统设置页。
 *  · 音量   —— 三态循环：静音 → 50% → 100%。媒体流是车机的主音量。
 *  · 亮度   —— 需要 WRITE_SETTINGS（6.0 起要用户手动授），没授权就跳系统亮度页，
 *              不能点一下没反应 —— 每个 cell 都必须有去处。
 *
 * 图标沿用项目约定：Canvas 手绘，不用字体字形（车机 ROM 缺字形会画豆腐块）。
 */
public class QuickTogglesWidget extends WidgetView {

    private static final int COUNT = 4;

    private final Paint pIcon;
    private final Paint pIconOff;
    private final Paint pState;
    private final Paint pHi;
    private final Path tmpPath = new Path();
    private final RectF tmpRect = new RectF();

    private int pressed = -1;
    private long lastPoll;
    private final boolean[] on = new boolean[COUNT];
    private final String[] stateText = {"--", "--", "--", "--"};

    public QuickTogglesWidget(Context c) {
        super(c);
        pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIcon.setStyle(Paint.Style.STROKE);
        pIcon.setStrokeCap(Paint.Cap.ROUND);
        pIcon.setStrokeJoin(Paint.Join.ROUND);
        pIcon.setColor(Ui.ACCENT);
        pIconOff = new Paint(pIcon);
        pIconOff.setColor(Ui.TEXT_DIM);
        pState = Ui.paint(c, 10, Ui.TEXT_DIM, 1);
        pState.setTextAlign(Paint.Align.CENTER);
        pHi = new Paint(Paint.ANTI_ALIAS_FLAG);
        pHi.setColor(Ui.alpha(Ui.TEXT, 0.07f));
    }

    @Override
    public String id() {
        return "toggles";
    }

    @Override
    public int spanX() {
        return 2;
    }

    @Override
    public void onTick(long nowElapsed) {
        if (nowElapsed - lastPoll < 2000L) return;
        lastPoll = nowElapsed;
        boolean changed = poll();
        if (changed) invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        poll();
    }

    /** 读四个开关的当前状态。返回"画面内容"是否有变化。 */
    private boolean poll() {
        boolean[] oldOn = on.clone();
        String[] oldText = stateText.clone();

        Context c = getContext();

        WifiManager wm = (WifiManager) c.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        on[0] = wm != null && wm.isWifiEnabled();

        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        on[1] = bt != null && bt.isEnabled();

        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int vol = -1;
        if (am != null) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            on[2] = vol > 0;
            stateText[2] = vol == 0 ? "静音" : Math.round(vol * 100f / Math.max(1, max)) + "%";
        } else {
            stateText[2] = "--";
        }

        if (Settings.System.canWrite(c)) {
            try {
                int b = Settings.System.getInt(c.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, -1);
                int max = 255;
                int pct = Math.round(b * 100f / max);
                on[3] = pct >= 40;
                stateText[3] = pct + "%";
            } catch (Throwable t) {
                on[3] = false;
                stateText[3] = "--";
            }
        } else {
            on[3] = false;
            stateText[3] = "授权";
        }

        stateText[0] = wm == null ? "无" : (on[0] ? "开" : "关");
        stateText[1] = bt == null ? "无" : (on[1] ? "开" : "关");
        /*
         * 变化检测必须把文字也算进去：音量从 50 到 51，on[2] 都是 true（开关量没变），
         * 只比 on[] 会漏掉这次变化 —— 卡片永远停在上一次"开关量翻转"时的文字。
         * 这里曾经卡死在 50%，就是音量键把音量调到 51 后卡片拒不重画。
         */
        for (int i = 0; i < COUNT; i++) {
            if (oldOn[i] != on[i] || !oldText[i].equals(stateText[i])) return true;
        }
        return false;
    }

    // ---- 点击 ----

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                pressed = hit(x, y);
                invalidate();
                return pressed >= 0;
            case android.view.MotionEvent.ACTION_UP: {
                int i = hit(x, y);
                int old = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && i == old) act(i);
                return true;
            }
            case android.view.MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private int hit(float x, float y) {
        if (y < 0 || y > h) return -1;
        int i = (int) (x / (w / (float) COUNT));
        return (i >= 0 && i < COUNT) ? i : -1;
    }

    private void act(int i) {
        Context c = getContext();
        try {
            switch (i) {
                case 0: {   // WiFi
                    WifiManager wm = (WifiManager) c.getApplicationContext()
                            .getSystemService(Context.WIFI_SERVICE);
                    if (wm == null) return;
                    if (Build.VERSION.SDK_INT >= 29) {
                        // 系统收走了直接开关的权限，跳面板是唯一正确出路
                        Intent p = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
                        p.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        c.startActivity(p);
                    } else {
                        wm.setWifiEnabled(!wm.isWifiEnabled());
                        poll();
                        invalidate();
                    }
                    return;
                }
                case 1: {   // 蓝牙
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) return;
                    if (Build.VERSION.SDK_INT >= 33) {
                        // 13 起 enable() 对第三方一律返回 false，直接送系统设置
                        c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } else {
                        if (bt.isEnabled()) bt.disable();
                        else {
                            if (!bt.enable()) {
                                c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            }
                        }
                        poll();
                        invalidate();
                    }
                    return;
                }
                case 2: {   // 音量三态：静音 → 50% → 100%
                    AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                    if (am == null) return;
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int next;
                    if (cur == 0) next = Math.max(1, max / 2);
                    else if (cur < max) next = max;
                    else next = 0;
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                    poll();
                    invalidate();
                    return;
                }
                default: {  // 亮度
                    if (!Settings.System.canWrite(c)) {
                        // 没授权不能"点了没反应"：送系统亮度页，同时提示用户可以回来授权
                        c.startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        return;
                    }
                    int b = Settings.System.getInt(c.getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS, 128);
                    // 25% → 50% → 100% 循环，最后一档跳回最暗
                    int next = b < 64 ? 128 : (b < 160 ? 255 : 64);
                    Settings.System.putInt(c.getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS, next);
                    poll();
                    invalidate();
                }
            }
        } catch (Throwable ignore) {
            // 单个开关的异常不能崩整张桌面
        }
    }

    // ---- 绘制 ----

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        float cell = w / (float) COUNT;

        /*
         * 尺寸全按卡高算，不写死 —— 系统卡撤掉内存/存储/电量之后只剩这一行
         * （2026-11-03），卡片高矮差很大：矮格（净高 50dp 左右）里要收得住，
         * 大方格里就该把图标和字放大。状态字 10sp 起、14sp 封顶（20% 卡高），
         * 图标吃满状态字上方剩下的整块。
         */
        float hd = h / Ui.density(c);
        float stateSp = Math.max(10f, Math.min(14f, hd * 0.20f));
        pState.setTextSize(Ui.sp(c, stateSp));

        float stateBase = h - Ui.dpf(c, 4) - pState.descent();
        float stateTop = stateBase + pState.ascent();
        float iconTop = Ui.dpf(c, 2);
        float iconBot = Math.max(iconTop + Ui.dpf(c, 8), stateTop - Ui.dpf(c, 4));
        float cy = (iconTop + iconBot) / 2f;
        float iconR = Math.min(cell * 0.30f, (iconBot - iconTop) * 0.42f);

        for (int i = 0; i < COUNT; i++) {
            float cx = cell * i + cell / 2f;
            if (i == pressed) {
                tmpRect.set(cell * i + Ui.dp(c, 2), Ui.dp(c, 2),
                        cell * (i + 1) - Ui.dp(c, 2), h - Ui.dp(c, 2));
                cv.drawRoundRect(tmpRect, Ui.dp(c, 10), Ui.dp(c, 10), pHi);
            }
            Paint p = on[i] ? pIcon : pIconOff;
            p.setStrokeWidth(Math.max(1.5f, Math.min(iconR * 0.16f, Ui.dpf(c, 2.2f))));
            drawIcon(cv, i, cx, cy, iconR, p);
            cv.drawText(stateText[i], cx, stateBase, pState);
        }
    }

    /** 四个图标全是基础图元：弧、线、圆、三角。 */
    private void drawIcon(Canvas cv, int which, float cx, float cy, float r, Paint p) {
        switch (which) {
            case 0:     // WiFi：三层弧 + 底点
                for (int k = 1; k <= 3; k++) {
                    float rr = r * 0.30f * k + r * 0.12f;
                    tmpRect.set(cx - rr, cy - rr * 1.15f, cx + rr, cy + rr * 0.85f);
                    cv.drawArc(tmpRect, 210, 120, false, p);
                }
                tmpPath.reset();
                tmpPath.moveTo(cx, cy + r * 0.30f);
                cv.drawCircle(cx, cy + r * 0.30f, r * 0.11f, p);
                break;
            case 1:     // 蓝牙：经典的折线符
                tmpPath.reset();
                tmpPath.moveTo(cx - r * 0.45f, cy - r * 0.55f);
                tmpPath.lineTo(cx + r * 0.45f, cy + r * 0.55f);
                tmpPath.moveTo(cx + r * 0.45f, cy - r * 0.55f);
                tmpPath.lineTo(cx - r * 0.45f, cy + r * 0.55f);
                tmpPath.moveTo(cx, cy - r * 0.85f);
                tmpPath.lineTo(cx, cy + r * 0.85f);
                tmpPath.moveTo(cx, cy - r * 0.85f);
                tmpPath.lineTo(cx + r * 0.45f, cy - r * 0.55f);
                tmpPath.moveTo(cx, cy + r * 0.85f);
                tmpPath.lineTo(cx - r * 0.45f, cy + r * 0.55f);
                cv.drawPath(tmpPath, p);
                break;
            case 2:     // 音量：喇叭 + 两道弧
                tmpPath.reset();
                tmpPath.moveTo(cx - r * 0.75f, cy - r * 0.35f);
                tmpPath.lineTo(cx - r * 0.25f, cy - r * 0.35f);
                tmpPath.lineTo(cx + r * 0.25f, cy - r * 0.75f);
                tmpPath.lineTo(cx + r * 0.25f, cy + r * 0.75f);
                tmpPath.lineTo(cx - r * 0.25f, cy + r * 0.35f);
                tmpPath.lineTo(cx - r * 0.75f, cy + r * 0.35f);
                tmpPath.close();
                cv.drawPath(tmpPath, p);
                float a1 = r * 0.45f;
                tmpRect.set(cx + r * 0.25f - a1, cy - a1, cx + r * 0.25f + a1, cy + a1);
                cv.drawArc(tmpRect, -55, 110, false, p);
                float a2 = r * 0.75f;
                tmpRect.set(cx + r * 0.25f - a2, cy - a2, cx + r * 0.25f + a2, cy + a2);
                cv.drawArc(tmpRect, -55, 110, false, p);
                break;
            default:    // 亮度：太阳
                cv.drawCircle(cx, cy, r * 0.42f, p);
                for (int k = 0; k < 8; k++) {
                    double ang = Math.PI * 2 * k / 8;
                    float x1 = cx + (float) Math.cos(ang) * r * 0.58f;
                    float y1 = cy + (float) Math.sin(ang) * r * 0.58f;
                    float x2 = cx + (float) Math.cos(ang) * r * 0.82f;
                    float y2 = cy + (float) Math.sin(ang) * r * 0.82f;
                    cv.drawLine(x1, y1, x2, y2, p);
                }
                break;
        }
    }
}
