package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

import java.io.InputStream;

import cn.aomcarfiled.data.RuntimeLog;
import cn.aomcarfiled.data.WeatherIconCode;

/**
 * m113：和风天气官方图标位图（取代 {@code WeatherGlyph} 的 Canvas 手绘）。
 *
 * 用户「天气图标放弃绘制，直接下载使用和风天气图标」：图标是官方 SVG 栅格化的
 * 192×192 无损 WebP，放在 {@code assets/weather/<码>.webp}，来源与许可见同目录
 * LICENSE.txt。字形是单色的（原 SVG 用 fill=currentColor），所以这里用
 * PorterDuff SRC_IN 着色 —— 日间上深色、夜间上浅色，一套资源吃两套配色，
 * 也顺带解决了手绘版「浅蓝雨丝压在浅色卡上发糊」的老毛病。
 *
 * 为什么是位图而不是图标字体：车机 ROM 里没这个字体，随包带 ttf 再走 drawText
 * 会引入字形回退与行距口径（本工程已在中文行距上踩过），位图所见即所得。
 *
 * onDraw 零分配：dst 是本实例的复用的 RectF，画笔常驻，着色器按颜色缓存 ——
 * 只有主题色变化时才新建一次 ColorFilter。位图按槽位惰性解码一次并进程内常驻，
 * 单张 192×192 约 147KB，实际只会解到当前天气那一两张（车机内存红线）。
 */
public final class WeatherIcons {

    private static final String DIR = "weather/";
    /** 槽位 → 位图。只在主线程写（onDraw/attach），因此不加锁。 */
    private static final Bitmap[] CACHE = new Bitmap[WeatherIconCode.CODES.length];

    private final RectF dst = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** 投在壁纸上的暗影：位图着色不支持 shadowLayer，另画一层放大偏移的暗色副本。 */
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private int tint = 0;
    private ColorFilter filter;

    public WeatherIcons() {
        shadow.setColorFilter(new PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN));
    }

    /**
     * 以 (cx, cy) 为中心、边长 2*half 画一个天气图标。
     *
     * @param slot    {@link WeatherIconCode#slotOfWmo} 给出的槽位
     * @param color   ARGB 着色（含 alpha）；通常取当前文字色
     * @param onWallpaper true 时先垫一层半透明黑影（负一屏直接画在壁纸上用）
     */
    public void draw(Canvas cv, Context c, float cx, float cy, float half,
                     int slot, int color, boolean onWallpaper) {
        Bitmap bmp = bitmap(c, slot);
        if (bmp == null || half <= 0f) return;
        if (filter == null || color != tint) {
            tint = color;
            filter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            paint.setColorFilter(filter);
        }
        if (onWallpaper) {
            float dy = Math.max(1f, half * 0.07f);
            dst.set(cx - half, cy - half + dy, cx + half, cy + half + dy);
            cv.drawBitmap(bmp, null, dst, shadow);
        }
        dst.set(cx - half, cy - half, cx + half, cy + half);
        cv.drawBitmap(bmp, null, dst, paint);
    }

    /** 槽位对应的位图；缺资源返回 null 并记一条事件（不抛、不占位成别的天气）。 */
    private static Bitmap bitmap(Context c, int slot) {
        if (slot < 0 || slot >= CACHE.length) {
            slot = WeatherIconCode.slotOf(WeatherIconCode.UNKNOWN);
        }
        Bitmap cached = CACHE[slot];
        if (cached != null) return cached;
        String name = WeatherIconCode.fileName(WeatherIconCode.CODES[slot]);
        Bitmap decoded = null;
        InputStream in = null;
        try {
            in = c.getAssets().open(DIR + name);
            decoded = BitmapFactory.decodeStream(in);
        } catch (Throwable t) {
            decoded = null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Throwable ignored) { }
            }
        }
        if (decoded == null) {
            RuntimeLog.event("weather_icon", "缺少图标资源 " + name);
            return null;
        }
        CACHE[slot] = decoded;
        return decoded;
    }
}
