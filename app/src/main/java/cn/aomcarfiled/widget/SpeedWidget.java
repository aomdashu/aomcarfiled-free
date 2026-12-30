package cn.aomcarfiled.widget;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.location.GpsSatellite;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationProvider;
import android.os.Bundle;
import android.os.SystemClock;

import cn.aomcarfiled.data.NavCardStore;
import cn.aomcarfiled.data.SpeedFixPolicy;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.ui.GpsGlyph;

/**
 * 车速卡（1x1）。
 *
 * 数据来自 GPS 的 speed —— 车机上有真实天线时这就是仪表盘的速度。
 * 三种空态必须分开说人话：没授权、授权了没信号、信号丢失，用户处置方式完全不同。
 * 无信号时仅显示带斜杠卫星，不显示速度；有效定位的静止状态仍显示0。
 */
public class SpeedWidget extends WidgetView implements LocationListener, GpsStatus.Listener {

    private final Paint pBig;
    private final Paint pUnit;
    private final GpsGlyph gps = new GpsGlyph();

    /** -1 = 无信号/未定位；-2 = 无权限。只有 >= 0 才画速度。 */
    private int speedKmh = -1;
    private int sats = -1;
    private LocationManager lm;
    private long lastFixElapsed = -1;

    /*
     * 速度数字及其宽度的缓存（2G 内存车机零分配红线）。
     * onDraw 里原本每帧 String.valueOf(speedKmh) 会 new String、
     * pBig.measureText(num) 每帧重新测量。速度只在 acceptFix/loseFix/无权限分支
     * 变化，而这几处都会调 updateStatusDescription() —— 把重建挂在那里，
     * 只在速度真的变了才算一次，onDraw 只读缓存、每帧零分配。
     * pBig 是构造时 new 出的一次性 Paint、字号固定，主题切换只改颜色不改字号，
     * 故 measureText 结果可安全缓存。
     */
    private String cachedNum = "";
    private float cachedNumWidth = 0f;

    public SpeedWidget(Context c) {
        super(c);
        pBig = Ui.paint(c, 34, Ui.TEXT, 0);
        pUnit = Ui.paint(c, 12, Ui.TEXT_DIM, 1);
        updateStatusDescription();
    }

    @Override
    public String id() {
        return "speed";
    }

    private boolean permitted() {
        return getContext().checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * 2026-11-24（用户「非导航状态导航卡不应该联动车速唤醒 GPS」）：
     * 这张 SpeedWidget 是导航卡里的车速，只在真正导航时才该取 GPS。
     * active 由 NavCardStore.active()（高德导航广播 + 开关门控）决定，
     * 状态翻转才启停监听；非导航一律不注册 500ms 轮询，省电也消掉异常调用。
     * 判据与桌面时间卡的导航态同源，避免两处对「是否在导航」理解不一致。
     */
    private int navOn = -1;

    private void syncNavGate() {
        boolean on = NavCardStore.active(getContext());
        if (on == (navOn > 0)) return;   // 状态没翻转，广播每秒一条也不动
        navOn = on ? 1 : 0;
        if (on) {
            startGps();
        } else {
            stopGps();
            loseFix();
        }
    }

    /** 导航进出各触发一次门控重算，弱引用挂在 NavCardStore（同 ClockWidget）。 */
    private final Runnable navGate = new Runnable() {
        @Override public void run() { syncNavGate(); }
    };

    private void startGps() {
        if (!permitted()) {
            stopGps();
            speedKmh = -2;
            updateStatusDescription();
            lastFixElapsed = -1;
            invalidate();
            return;
        }
        try {
            lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                loseFix();
                return;
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this);
            // API31+ 的 addGpsStatusListener 直接抛 UnsupportedOperationException，
            // 会把上面刚注册的定位一起带进 catch 被撤掉（GPS 永远起不来）。
            // API24 起改走 GnssStatus；车机 API23 仍走旧接口，不受影响。
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                if (gnssBridge == null) gnssBridge = GnssBridge.create(this);
                GnssBridge.register(lm, gnssBridge);
            } else {
                lm.addGpsStatusListener(this);
            }
            android.util.Log.i("leghome.SpeedWidget", "gps started (nav active)");
            // 缓存位置也按十秒时效检查，不能把一分钟前的行驶速度当现在的速度。
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) acceptFix(last);
            else loseFix();
        } catch (Throwable t) {
            android.util.Log.w("leghome.SpeedWidget", "gps start failed", t);
            stopGps();
            loseFix();
        }
    }

    private void stopGps() {
        if (lm != null) {
            try { lm.removeUpdates(this); } catch (Throwable ignore) { }
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                GnssBridge.unregister(lm, gnssBridge);
            } else {
                try { lm.removeGpsStatusListener(this); } catch (Throwable ignore) { }
            }
            lm = null;
            android.util.Log.i("leghome.SpeedWidget", "gps stopped (nav inactive)");
        }
    }

    /**
     * API24+ 的 GnssStatus 桥接实例。类型声明成 Object 是刻意的：
     * android.location.GnssStatus 是 API24 才有的类，若把字段直接声明成
     * GnssStatus.Callback，车机 API23 在构造 SpeedWidget 时就会解析这个类而
     * 抛 NoClassDefFoundError，导致桌面崩溃。真正引用 GnssStatus 的代码隔离在
     * 静态内部类 GnssBridge 里，只有 API>=24 调用 create() 时才加载。
     */
    private Object gnssBridge;

    /** 只在 API>=24 时被加载：把 GnssStatus 的类引用挡在这一层。 */
    private static final class GnssBridge {
        private final android.location.GnssStatus.Callback cb;

        private GnssBridge(final SpeedWidget host) {
            cb = new android.location.GnssStatus.Callback() {
                @Override public void onSatelliteStatusChanged(android.location.GnssStatus status) {
                    int n = 0;
                    for (int i = 0; i < status.getSatelliteCount(); i++) {
                        if (status.usedInFix(i)) n++;
                    }
                    host.applySatCount(n);
                }
                @Override public void onStopped() { host.loseFix(); }
            };
        }

        static Object create(SpeedWidget host) { return new GnssBridge(host); }

        @SuppressWarnings("unchecked")
        static void register(LocationManager lm, Object bridge) {
            if (bridge == null) return;
            try {
                lm.registerGnssStatusCallback((android.location.GnssStatus.Callback) bridge, null);
            } catch (Throwable ignore) { }
        }

        @SuppressWarnings("unchecked")
        static void unregister(LocationManager lm, Object bridge) {
            if (bridge == null) return;
            try {
                lm.unregisterGnssStatusCallback((android.location.GnssStatus.Callback) bridge);
            } catch (Throwable ignore) { }
        }
    }

    private void applySatCount(int n) {
        if (n == 0 && speedKmh >= 0) loseFix();
        if (n != sats) {
            sats = n;
            updateStatusDescription();
            invalidate();
        }
    }

    private void loseFix() {
        boolean changed = speedKmh != -1 || sats != -1;
        speedKmh = -1;
        sats = -1;
        lastFixElapsed = -1;
        if (changed) { updateStatusDescription(); invalidate(); }
    }

    private void acceptFix(Location location) {
        long fixElapsed = location.getElapsedRealtimeNanos() / 1_000_000L;
        int speed = SpeedFixPolicy.speedKmh(location.hasSpeed(), location.getSpeed(),
                fixElapsed, SystemClock.elapsedRealtime());
        lastFixElapsed = speed < 0 ? -1 : fixElapsed;
        if (speed != speedKmh) {
            speedKmh = speed;
            updateStatusDescription();
            invalidate();
        }
    }

    @Override
    public void onTick(long nowElapsed) {
        if (speedKmh >= 0 && !SpeedFixPolicy.fresh(lastFixElapsed, nowElapsed)) loseFix();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NavCardStore.addListener(navGate);
        navOn = -1;   // 强制下次 syncNavGate 必然重算一次
        if (!permitted()) {
            speedKmh = -2;
            updateStatusDescription();
            return;
        }
        syncNavGate();
    }

    @Override
    protected void onDetachedFromWindow() {
        NavCardStore.removeListener(navGate);
        navOn = -1;
        stopGps();
        loseFix();
        super.onDetachedFromWindow();
    }

    @Override
    public void onLocationChanged(Location l) {
        if (navOn > 0 && lm != null) acceptFix(l);
    }

    @Override
    public void onStatusChanged(String p, int status, Bundle extras) {
        if (LocationManager.GPS_PROVIDER.equals(p) && status != LocationProvider.AVAILABLE) loseFix();
    }

    @Override
    public void onProviderEnabled(String p) {
    }

    @Override
    public void onProviderDisabled(String p) {
        if (LocationManager.GPS_PROVIDER.equals(p)) loseFix();
    }

    @Override
    public void onGpsStatusChanged(int event) {
        if (event == GpsStatus.GPS_EVENT_STOPPED) {
            loseFix();
            return;
        }
        if (event != GpsStatus.GPS_EVENT_SATELLITE_STATUS || lm == null) return;
        try {
            GpsStatus st = lm.getGpsStatus(null);
            int n = 0;
            for (GpsSatellite s : st.getSatellites()) {
                if (s.usedInFix()) n++;
            }
            if (n == 0 && speedKmh >= 0) loseFix();
            if (n != sats) {
                sats = n;
                updateStatusDescription();
                invalidate();
            }
        } catch (Throwable ignore) {
        }
    }

    private void updateStatusDescription() {
        setContentDescription(GpsGlyph.description(speedKmh, sats));
        // 速度变化是低速事件（定位 500ms 一次、且仅在数值改变时进来），
        // 这里重建字符串与宽度，onDraw 只读缓存，避免每帧分配/测量。
        if (speedKmh >= 0) {
            cachedNum = String.valueOf(speedKmh);
            cachedNumWidth = pBig.measureText(cachedNum);
        } else {
            cachedNum = "";
            cachedNumWidth = 0f;
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        float iconSize = Math.min(Ui.dpf(c, 24), Math.min(w, h) * 0.8f);
        float centerY = h * 0.5f;
        gps.draw(cv, iconSize / 2f, centerY, iconSize, speedKmh);
        if (speedKmh < 0 || cachedNum.length() == 0) return;
        float left = iconSize + Ui.dpf(c, 6);
        float baseline = centerY - (pBig.ascent() + pBig.descent()) / 2f;
        cv.drawText(cachedNum, left, baseline, pBig);
        cv.drawText("km/h", left + cachedNumWidth + Ui.dpf(c, 3),
                baseline - Ui.dpf(c, 1), pUnit);
    }
}
