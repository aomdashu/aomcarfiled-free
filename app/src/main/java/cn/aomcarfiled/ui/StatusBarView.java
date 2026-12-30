package cn.aomcarfiled.ui;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cn.aomcarfiled.data.Prefs;

/**
 * 顶部信息条。
 *
 * 对照原桌面「顶部信息栏」：时间 / 日期 / 电量 / 网速 / WiFi / GPS，逐项可勾选。
 *
 * 默认只开两项：电量与网速。
 *
 * 理由不是"少做"，是"不重复"：桌面正中已经有一块大时钟（时间 + 日期 + 星期都在里面），
 * 顶上再挂一条时间，用户在同一个屏幕上会看到两个 08:21，而且秒级不同步时看着像坏了。
 * 电量和网速则是桌面别处没有的信息。谁把时钟组件删了、又想在顶部看时间，
 * 到设置里勾上就行 —— 六项全都能开。
 *
 * 空间不够时按声明顺序从尾部裁。
 *
 * 车机横屏排满之后这条只有 900dp 宽，硬塞六项会挤成一团糊字。这个类一律不换行、
 * 不截断、不缩字号 —— 宁可少显示两项，也不显示半截。被裁掉的项在设置里仍然勾着，
 * 换到竖屏（更宽）或者关掉几项，它自己会回来。
 */
public class StatusBarView extends View implements Ticker.Listener {

    /** 可选项，顺序即优先级（也即从右往左的显示顺序）。 */
    public static final String[] ALL = {"battery", "net", "wifi", "gps", "time", "date"};

    public static final String LABEL_BATTERY = "电量";
    public static final String LABEL_NET     = "网速";
    public static final String LABEL_WIFI    = "WiFi";
    public static final String LABEL_GPS     = "GPS";
    public static final String LABEL_TIME    = "时间";
    public static final String LABEL_DATE    = "日期";

    /**
     * 信息栏高度（2026-11-03 用户确认 30 → 22）。
     *
     * 11sp 的字行高约 15dp，居中放进去上下各剩 3.5dp —— 不贴边，也不会显得挤。
     * 30dp 是"按最坏情况留白"算出来的：那时担心开启状态小圆点会顶到边框，
     * 实际圆点跟着基线走，从来没碰到过边。
     *
     * 省下来的 8dp 直接给了格子区：在 720p 竖屏上，一张卡的高度只有 100dp 出头，
     * 8dp 足够让时钟卡从"紧凑档"跳回"常规档"（问候语那一行就是靠这点高度回来的）。
     * 全站只有 heightPx() 一个出口，改这里就够了。
     */
    private static final int BAR_H_DP = 22;
    private static final int GAP_DP   = 14;

    private final Paint pText;
    private final Paint pFaint;
    private final List<String> on = new ArrayList<>();

    // 性能（2026-11-18）：onDraw 每帧复用的临时容器，提为字段，避免每次
    // new boolean[1] + 3 个 ArrayList 制造垃圾（2G 车机 GC 抖动）。
    private final boolean[] faintTmp = new boolean[1];
    private final List<String> drawTexts = new ArrayList<>();
    private final List<Boolean> drawFaints = new ArrayList<>();
    private final List<Float> drawWidths = new ArrayList<>();

    private int battery = -1;
    private boolean charging;
    private long lastRx = -1;
    private long lastTx = -1;
    private String netText = "";
    private boolean wifiOn;
    private boolean gpsOn;
    private String timeText = "";
    private String dateText = "";

    /** 上一次画出来的内容。值没变就不重绘，省掉每秒一次的无谓 invalidate。 */
    private String signature = "";

    public StatusBarView(Context c) {
        super(c);
        pText = Ui.paint(c, 11, Ui.TEXT_DIM, 1);
        pText.setTextAlign(Paint.Align.RIGHT);
        pFaint = Ui.paint(c, 11, Ui.TEXT_FAINT, 1);
        pFaint.setTextAlign(Paint.Align.RIGHT);
        reload();
    }

    public static String labelOf(String id) {
        switch (id) {
            case "battery": return LABEL_BATTERY;
            case "net":     return LABEL_NET;
            case "wifi":    return LABEL_WIFI;
            case "gps":     return LABEL_GPS;
            case "time":    return LABEL_TIME;
            case "date":    return LABEL_DATE;
            default:        return id;
        }
    }

    /** 从 Prefs 重新读勾选项。设置页改完回来、或者重建视图时调用。 */
    public void reload() {
        on.clear();
        on.addAll(Prefs.statusItems(getContext()));
        requestLayout();
        invalidate();
    }

    /** 没有任何勾选项时整条不占高度 —— 否则桌面顶上会永远挂着一条空带。 */
    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = on.isEmpty() ? 0 : heightPx(getContext());
        setMeasuredDimension(w, h);
    }

    /** 信息栏占的高度。宿主在测量之前要按它预估格子可用区。
     *  随全局字号抬（M6：200% 字号下 22dp 高装不下字）， otherwise 文字被裁半。 */
    public static int heightPx(Context c) {
        if (Prefs.statusItems(c).isEmpty()) return 0;
        return Math.round(Ui.dp(c, BAR_H_DP) * cn.aomcarfiled.data.Prefs.fontScalePct(c) / 100f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Ticker.add(this);
        sample();
    }

    @Override
    protected void onDetachedFromWindow() {
        Ticker.remove(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onTick(long nowElapsed) {
        sample();
        String sig = signature();
        if (!sig.equals(signature)) {
            signature = sig;
            invalidate();
        }
    }

    // ------------------------------------------------------------ 采样

    private void sample() {
        Context c = getContext();
        if (on.contains("battery")) readBattery(c);
        if (on.contains("net")) readSpeed();
        if (on.contains("wifi")) readWifi(c);
        if (on.contains("gps")) readGps(c);

        if (on.contains("time")) {
            /*
             * 用 Calendar 取时分，不用 millis 除算（2026-11-03 修）。
             *
             * 除算得到的是 UTC：在中国时区下顶栏会比真实时间早 8 小时，而且它长得
             * 就像一个正常时间，不看表根本发现不了。原来那行写的是
             * `(now / 60000 / 60) % 24`。
             */
            java.util.Calendar cal = java.util.Calendar.getInstance();
            timeText = String.format(Locale.US, "%02d:%02d",
                    cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));
        }
        if (on.contains("date")) {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            String[] wk = {"", "周日", "周一", "周二", "周三", "周四", "周五", "周六"};
            dateText = (cal.get(java.util.Calendar.MONTH) + 1) + "月"
                    + cal.get(java.util.Calendar.DAY_OF_MONTH) + "日 "
                    + wk[cal.get(java.util.Calendar.DAY_OF_WEEK)];
        }
    }

    private void readBattery(Context c) {
        try {
            // 传 null 的 registerReceiver 直接拿最后一次粘性广播，不产生接收者
            Intent it = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (it == null) return;
            int lv = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int sc = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (lv >= 0 && sc > 0) battery = Math.round(lv * 100f / sc);
            int st = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING
                    || st == BatteryManager.BATTERY_STATUS_FULL;
        } catch (Throwable ignore) {
        }
    }

    /**
     * 网速。
     *
     * 用整机的收发字节差算，而不是按 uid 算自己的：车机上"有没有网、网快不快"
     * 是整机的事，用户关心的是音乐在不在缓冲，不是本应用收了多少。
     * 首次采样没有基准，先记下来不算 —— 否则第一次会显示整个开机以来的总流量。
     */
    private void readSpeed() {
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastRx < 0 || now <= 0) {
            lastRx = rx;
            lastTx = tx;
            netText = "";
            return;
        }
        long dt = now - lastAt;
        if (dt <= 0) dt = 1000;
        long bytes = Math.max(0, (rx - lastRx) + (tx - lastTx));
        lastRx = rx;
        lastTx = tx;
        lastAt = now;
        netText = speedText(bytes * 1000 / dt);
    }

    private long lastAt = android.os.SystemClock.elapsedRealtime();

    private static String speedText(long bps) {
        if (bps <= 0) return "0 B/s";
        if (bps < 1024) return bps + " B/s";
        if (bps < 1024 * 1024) return String.format(Locale.US, "%.0f K/s", bps / 1024f);
        return String.format(Locale.US, "%.1f M/s", bps / 1048576f);
    }

    private void readWifi(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                wifiOn = false;
                return;
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            wifiOn = ni != null && ni.isConnected()
                    && ni.getType() == ConnectivityManager.TYPE_WIFI;
        } catch (Throwable t) {
            wifiOn = false;
        }
    }

    private void readGps(Context c) {
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            gpsOn = lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (Throwable t) {
            // 部分车机 ROM 直接没有 GMS 定位提供者，isProviderEnabled 会抛 IllegalArgumentException
            gpsOn = false;
        }
    }

    private String signature() {
        return battery + "/" + charging + "/" + netText + "/" + wifiOn + "/" + gpsOn
                + "/" + timeText + "/" + dateText + "/" + on.size();
    }

    // ------------------------------------------------------------ 绘制

    /** 一项的文本与是否"暗着"（未连接/未开启）。 */
    private String textOf(String id, boolean[] faint) {
        faint[0] = false;
        switch (id) {
            case "battery":
                faint[0] = battery < 0;
                if (battery < 0) return "电量 --";
                return (charging ? "充电 " : "电量 ") + battery + "%";
            case "net":
                faint[0] = netText.length() == 0;
                return netText.length() == 0 ? "网速 --" : netText;
            case "wifi":
                faint[0] = !wifiOn;
                return wifiOn ? "WiFi 已连" : "WiFi 未连";
            case "gps":
                faint[0] = !gpsOn;
                return gpsOn ? "GPS 已开" : "GPS 未开";
            case "time":
                return timeText;
            case "date":
                return dateText;
            default:
                return "";
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        int h = getHeight();
        if (h <= 0 || on.isEmpty()) return;
        Context c = getContext();

        // 基线：整条垂直居中
        float base = h / 2f - (pText.ascent() + pText.descent()) / 2f;
        float right = getWidth() - getPaddingRight();
        float leftLimit = getPaddingLeft();
        float gap = Ui.dpf(c, GAP_DP);

        // 复用字段容器，每帧先清空（原为每帧新建，2G 车机GC抖动）。
        boolean[] faint = faintTmp;
        List<String> texts = drawTexts;
        List<Boolean> faints = drawFaints;
        List<Float> widths = drawWidths;
        texts.clear();
        faints.clear();
        widths.clear();

        /*
         * 先量再画：从右往左累加宽度，装不下的项直接跳过（而不是画一半）。
         * 跳过时不动后面项的位置 —— 保持右侧对齐，左边留白，看起来是"少了一项"
         * 而不是"排版错了"。
         */
        float x = right;
        for (String id : on) {
            String t = textOf(id, faint);
            if (t.length() == 0) continue;
            float w = pText.measureText(t);
            float need = texts.isEmpty() ? w : w + gap;
            if (x - need < leftLimit) continue;   // 装不下，跳过这一项，继续试更短的
            texts.add(t);
            faints.add(faint[0]);
            widths.add(w);
            x -= need;
        }

        // 从右往左画（texts 是右起顺序）
        float cursor = right;
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i);
            Paint p = faints.get(i) ? pFaint : pText;
            cv.drawText(t, cursor, base, p);
            cursor -= widths.get(i) + gap;
        }
    }
}
