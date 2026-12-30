package cn.aomcarfiled.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import cn.aomcarfiled.data.IconGrid;

/**
 * 设置行的行内图标（m608）：按 Apple 24 网格画，线条语言统一。
 *
 * <h3>为什么要"从 label 自动选图标"</h3>
 * 设置页有 65 处 {@code valueRow/switchRow} 调用。如果逐个加参数，一是改动面大、
 * 二是以后新加的行很容易忘配 —— 于是排版又会参差。这里做成表驱动：
 * 行组件拿不到图标时问 {@link #forLabel(String)}，按关键字命中一套图标；
 * 一个都没命中就给中性 {@link #G_INFO}，**保证每行都有图标槽**，左侧永远对齐。
 *
 * <h3>口径</h3>
 * `apple-design › icons.md › Best practices`：同一界面内 size / detail / stroke /
 * perspective 一致；本类全部走 {@link IconGrid} 的 24 网格 + 2 单位线宽，
 * 并各自带一点光学居中偏移（非对称图形不几何居中）。
 */
public final class RowGlyph {

    // id 唯一定义在 data/RowIconPolicy（纯 Java，离线套件可断言），这里转发。
    public static final int G_INFO = cn.aomcarfiled.data.RowIconPolicy.G_INFO;
    public static final int G_GEAR = cn.aomcarfiled.data.RowIconPolicy.G_GEAR;
    public static final int G_CLOCK = cn.aomcarfiled.data.RowIconPolicy.G_CLOCK;
    public static final int G_SUN = cn.aomcarfiled.data.RowIconPolicy.G_SUN;
    public static final int G_VOLUME = cn.aomcarfiled.data.RowIconPolicy.G_VOLUME;
    public static final int G_IMAGE = cn.aomcarfiled.data.RowIconPolicy.G_IMAGE;
    public static final int G_LAYOUT = cn.aomcarfiled.data.RowIconPolicy.G_LAYOUT;
    public static final int G_KEYBOARD = cn.aomcarfiled.data.RowIconPolicy.G_KEYBOARD;
    public static final int G_CLOUD = cn.aomcarfiled.data.RowIconPolicy.G_CLOUD;
    public static final int G_LOCATION = cn.aomcarfiled.data.RowIconPolicy.G_LOCATION;
    public static final int G_LOCK = cn.aomcarfiled.data.RowIconPolicy.G_LOCK;
    public static final int G_WIFI = cn.aomcarfiled.data.RowIconPolicy.G_WIFI;
    public static final int G_BLUETOOTH = cn.aomcarfiled.data.RowIconPolicy.G_BLUETOOTH;
    public static final int G_BATTERY = cn.aomcarfiled.data.RowIconPolicy.G_BATTERY;
    public static final int G_STORAGE = cn.aomcarfiled.data.RowIconPolicy.G_STORAGE;
    public static final int G_APPS = cn.aomcarfiled.data.RowIconPolicy.G_APPS;
    public static final int G_MUSIC = cn.aomcarfiled.data.RowIconPolicy.G_MUSIC;
    public static final int G_GESTURE = cn.aomcarfiled.data.RowIconPolicy.G_GESTURE;
    public static final int G_CHEVRON = cn.aomcarfiled.data.RowIconPolicy.G_CHEVRON;
    public static final int G_COUNT = cn.aomcarfiled.data.RowIconPolicy.G_COUNT;

    private RowGlyph() {}

    /** 关键字 → 图标；规则在 data/RowIconPolicy（那里可被离线断言）。 */
    public static int forLabel(String label) {
        return cn.aomcarfiled.data.RowIconPolicy.forLabel(label);
    }

    /**
     * 画一个行内图标。调用方必须传入复用的 Path/Paint（onDraw 零分配）。
     *
     * @param size 图标外框边长 px（24 网格等比缩放到它）
     */
    public static void draw(Canvas cv, Path p, Paint stroke, Paint fill,
                            int glyph, float cx, float cy, float size) {
        float k = IconGrid.scale(size);
        float lw = Math.max(1f, IconGrid.STROKE * k);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(lw);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);

        switch (glyph) {
            case G_GEAR: drawGear(cv, stroke, cx, cy, k); break;
            case G_CLOCK: drawClock(cv, p, stroke, cx, cy, k); break;
            case G_SUN: drawSun(cv, p, stroke, cx, cy, k); break;
            case G_VOLUME: drawVolume(cv, p, stroke, fill, cx, cy, k); break;
            case G_IMAGE: drawImage(cv, p, stroke, fill, cx, cy, k); break;
            case G_LAYOUT: drawLayout(cv, p, stroke, cx, cy, k); break;
            case G_KEYBOARD: drawKeyboard(cv, p, stroke, cx, cy, k); break;
            case G_CLOUD: drawCloud(cv, p, stroke, cx, cy, k); break;
            case G_LOCATION: drawLocation(cv, p, stroke, cx, cy, k); break;
            case G_LOCK: drawLock(cv, p, stroke, fill, cx, cy, k); break;
            case G_WIFI: drawWifi(cv, p, stroke, fill, cx, cy, k); break;
            case G_BLUETOOTH: drawBluetooth(cv, p, stroke, cx, cy, k); break;
            case G_BATTERY: drawBattery(cv, p, stroke, fill, cx, cy, k); break;
            case G_STORAGE: drawStorage(cv, p, stroke, cx, cy, k); break;
            case G_APPS: drawApps(cv, p, stroke, fill, cx, cy, k); break;
            case G_MUSIC: drawMusic(cv, p, stroke, fill, cx, cy, k); break;
            case G_GESTURE: drawGesture(cv, p, stroke, cx, cy, k); break;
            case G_CHEVRON: drawChevron(cv, p, stroke, cx, cy, k); break;
            default: drawInfo(cv, p, stroke, cx, cy, k); break;
        }
    }

    // ---- 各图标（坐标一律 24 网格单位，中心为 0,0）----

    private static void drawGear(Canvas cv, Paint s, float cx, float cy, float k) {
        float ro = 8.4f * k, ri = 3.2f * k;
        s.setStyle(Paint.Style.STROKE);
        cv.drawCircle(cx, cy, ro, s);
        cv.drawCircle(cx, cy, ri, s);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            float x1 = cx + (float) Math.cos(a) * ro, y1 = cy + (float) Math.sin(a) * ro;
            float x2 = cx + (float) Math.cos(a) * (ro + 1.8f * k);
            float y2 = cy + (float) Math.sin(a) * (ro + 1.8f * k);
            cv.drawLine(x1, y1, x2, y2, s);
        }
    }

    private static void drawClock(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        float r = 8.6f * k;
        s.setStyle(Paint.Style.STROKE);
        cv.drawCircle(cx, cy, r, s);
        p.reset();
        p.moveTo(cx, cy - r * 0.55f);
        p.lineTo(cx, cy);
        p.lineTo(cx + r * 0.52f, cy);
        cv.drawPath(p, s);
    }

    private static void drawSun(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        cv.drawCircle(cx, cy, 4.4f * k, s);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            float x1 = cx + (float) Math.cos(a) * 6.6f * k;
            float y1 = cy + (float) Math.sin(a) * 6.6f * k;
            float x2 = cx + (float) Math.cos(a) * 9.0f * k;
            float y2 = cy + (float) Math.sin(a) * 9.0f * k;
            cv.drawLine(x1, y1, x2, y2, s);
        }
    }

    private static void drawVolume(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        // 视觉重心偏左（锥体在右），右移 0.4 网格做光学居中
        float ox = cx + 0.4f * k;
        s.setStyle(Paint.Style.STROKE);
        p.reset();
        p.moveTo(ox - 8.6f * k, cy - 2.6f * k);
        p.lineTo(ox - 4.6f * k, cy - 2.6f * k);
        p.lineTo(ox - 0.4f * k, cy - 6.4f * k);
        p.lineTo(ox - 0.4f * k, cy + 6.4f * k);
        p.lineTo(ox - 4.6f * k, cy + 2.6f * k);
        p.lineTo(ox - 8.6f * k, cy + 2.6f * k);
        p.close();
        cv.drawPath(p, s);
        p.reset();
        for (int i = 0; i < 2; i++) {
            float r = (3.6f + 3.0f * i) * k;
            p.addArc(ox - 0.4f * k - r, cy - r, ox - 0.4f * k + r, cy + r, -46f, 92f);
        }
        cv.drawPath(p, s);
    }

    private static void drawImage(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float w = 16.4f * k, h = 13.0f * k, r = 2.4f * k;
        p.reset();
        p.addRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, r, r, Path.Direction.CW);
        cv.drawPath(p, s);
        p.reset();
        p.moveTo(cx - w * 0.36f, cy + h * 0.30f);
        p.lineTo(cx - w * 0.06f, cy - h * 0.06f);
        p.lineTo(cx + w * 0.16f, cy + h * 0.22f);
        p.lineTo(cx + w * 0.30f, cy + h * 0.04f);
        p.lineTo(cx + w * 0.42f, cy + h * 0.30f);
        cv.drawPath(p, s);
        f.setColor(s.getColor());
        cv.drawCircle(cx + w * 0.26f, cy - h * 0.28f, 1.5f * k, f);
    }

    private static void drawLayout(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float r = 1.8f * k;
        p.reset();
        p.addRoundRect(cx - 8.6f * k, cy - 7.4f * k, cx + 1.4f * k, cy + 7.4f * k, r, r, Path.Direction.CW);
        p.addRoundRect(cx + 3.4f * k, cy - 7.4f * k, cx + 8.6f * k, cy - 1.0f * k, r, r, Path.Direction.CW);
        p.addRoundRect(cx + 3.4f * k, cy + 1.0f * k, cx + 8.6f * k, cy + 7.4f * k, r, r, Path.Direction.CW);
        cv.drawPath(p, s);
    }

    private static void drawKeyboard(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float w = 17.6f * k, h = 11.6f * k, r = 2.2f * k;
        p.reset();
        p.addRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, r, r, Path.Direction.CW);
        cv.drawPath(p, s);
        p.reset();
        for (int row = 0; row < 2; row++) {
            float y = cy - h * 0.14f + row * h * 0.30f;
            for (int i = 0; i < 4; i++) {
                float x = cx - w * 0.30f + i * w * 0.20f;
                p.moveTo(x, y);
                p.lineTo(x + w * 0.09f, y);
            }
        }
        p.moveTo(cx - w * 0.14f, cy + h * 0.32f);
        p.lineTo(cx + w * 0.14f, cy + h * 0.32f);
        cv.drawPath(p, s);
    }

    private static void drawCloud(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        p.reset();
        p.moveTo(cx - 6.6f * k, cy + 4.2f * k);
        p.lineTo(cx + 6.2f * k, cy + 4.2f * k);
        p.addArc(cx + 1.2f * k, cy - 3.4f * k, cx + 9.0f * k, cy + 4.4f * k, -60f, 200f);
        p.addArc(cx - 2.0f * k, cy - 8.6f * k, cx + 5.6f * k, cy + 1.0f * k, 200f, 160f);
        p.addArc(cx - 9.0f * k, cy - 4.6f * k, cx - 1.4f * k, cy + 3.2f * k, 180f, 150f);
        cv.drawPath(p, s);
    }

    private static void drawLocation(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        // 图钉：上圆 + 下方收尖
        p.reset();
        float r = 5.4f * k;
        p.addCircle(cx, cy - 3.0f * k, r, Path.Direction.CW);
        p.moveTo(cx - r * 0.62f, cy + 0.6f * k);
        p.lineTo(cx, cy + 9.0f * k);
        p.lineTo(cx + r * 0.62f, cy + 0.6f * k);
        cv.drawPath(p, s);
        cv.drawCircle(cx, cy - 3.0f * k, 1.8f * k, s);
    }

    private static void drawLock(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float w = 13.0f * k, h = 9.6f * k, r = 2.4f * k;
        p.reset();
        p.addRoundRect(cx - w / 2f, cy - 0.6f * k, cx + w / 2f, cy + h - 0.6f * k, r, r, Path.Direction.CW);
        cv.drawPath(p, s);
        p.reset();
        p.addArc(cx - w * 0.30f, cy - h * 0.92f, cx + w * 0.30f, cy + 0.4f * k, 180f, 180f);
        cv.drawPath(p, s);
        f.setColor(s.getColor());
        cv.drawCircle(cx, cy + h * 0.34f, 1.5f * k, f);
    }

    private static void drawWifi(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float oy = cy + 5.4f * k;
        p.reset();
        for (int i = 0; i < 3; i++) {
            float r = (9.0f - 3.0f * i) * k;
            p.addArc(cx - r, oy - r, cx + r, oy + r, 222f, 96f);
        }
        cv.drawPath(p, s);
        f.setColor(s.getColor());
        cv.drawCircle(cx, oy, 1.5f * k, f);
    }

    private static void drawBluetooth(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float hw = 6.0f * k, top = cy - 9.0f * k, bot = cy + 9.0f * k, waist = cy + 4.6f * k;
        p.reset();
        p.moveTo(cx, top);
        p.lineTo(cx, bot);
        p.moveTo(cx, top);
        p.lineTo(cx + hw, cy - 2.1f * k);
        p.lineTo(cx - hw, waist);
        p.moveTo(cx, bot);
        p.lineTo(cx + hw, cy + 2.1f * k);
        p.lineTo(cx - hw, waist);
        cv.drawPath(p, s);
    }

    private static void drawBattery(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float w = 17.0f * k, h = 10.4f * k, r = 2.4f * k;
        p.reset();
        p.addRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, r, r, Path.Direction.CW);
        cv.drawPath(p, s);
        // 正极触点
        f.setColor(s.getColor());
        p.reset();
        p.addRoundRect(cx + w / 2f + 0.6f * k, cy - h * 0.26f,
                cx + w / 2f + 2.4f * k, cy + h * 0.26f, 0.8f * k, 0.8f * k, Path.Direction.CW);
        cv.drawPath(p, f);
        // 电量填充
        p.reset();
        p.addRoundRect(cx - w / 2f + 2.0f * k, cy - h / 2f + 2.0f * k,
                cx - w / 2f + 8.4f * k, cy + h / 2f - 2.0f * k, 1.0f * k, 1.0f * k, Path.Direction.CW);
        cv.drawPath(p, f);
    }

    private static void drawStorage(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float w = 16.0f * k, h = 13.0f * k, r = 2.4f * k;
        p.reset();
        p.addRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, r, r, Path.Direction.CW);
        p.moveTo(cx - w / 2f, cy);
        p.lineTo(cx + w / 2f, cy);
        cv.drawPath(p, s);
        cv.drawCircle(cx - w * 0.30f, cy - h * 0.26f, 1.2f * k, s);
        cv.drawCircle(cx - w * 0.30f, cy + h * 0.26f, 1.2f * k, s);
    }

    private static void drawApps(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        f.setStyle(Paint.Style.FILL);
        f.setColor(s.getColor());
        float d = 3.4f * k, gap = 6.4f * k, r = 1.4f * k;
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                float x = cx + (col == 0 ? -gap : gap * 0.28f);
                float y = cy + (row == 0 ? -gap : gap * 0.28f);
                p.reset();
                p.addRoundRect(x - d / 2f, y - d / 2f, x + d / 2f, y + d / 2f, r, r, Path.Direction.CW);
                cv.drawPath(p, f);
            }
        }
    }

    private static void drawMusic(Canvas cv, Path p, Paint s, Paint f, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        p.reset();
        p.moveTo(cx - 2.0f * k, cy + 5.4f * k);
        p.lineTo(cx - 2.0f * k, cy - 6.4f * k);
        p.lineTo(cx + 6.4f * k, cy - 8.0f * k);
        p.lineTo(cx + 6.4f * k, cy + 3.8f * k);
        cv.drawPath(p, s);
        f.setColor(s.getColor());
        cv.drawCircle(cx - 4.2f * k, cy + 6.2f * k, 2.4f * k, f);
        cv.drawCircle(cx + 4.2f * k, cy + 4.6f * k, 2.4f * k, f);
    }

    private static void drawGesture(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        p.reset();
        // 左右两段弧 + 中间竖线：表示"上下/左右滑动"
        p.addArc(cx - 9.0f * k, cy - 9.0f * k, cx + 9.0f * k, cy + 9.0f * k, 130f, 100f);
        p.addArc(cx - 9.0f * k, cy - 9.0f * k, cx + 9.0f * k, cy + 9.0f * k, -50f, 100f);
        cv.drawPath(p, s);
        p.reset();
        p.moveTo(cx, cy - 5.0f * k);
        p.lineTo(cx, cy + 5.0f * k);
        cv.drawPath(p, s);
    }

    private static void drawChevron(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        p.reset();
        p.moveTo(cx - 2.6f * k, cy - 5.0f * k);
        p.lineTo(cx + 2.4f * k, cy);
        p.lineTo(cx - 2.6f * k, cy + 5.0f * k);
        cv.drawPath(p, s);
    }

    private static void drawInfo(Canvas cv, Path p, Paint s, float cx, float cy, float k) {
        s.setStyle(Paint.Style.STROKE);
        float r = 8.6f * k;
        cv.drawCircle(cx, cy, r, s);
        p.reset();
        p.moveTo(cx, cy - 4.6f * k);
        p.lineTo(cx, cy + 4.8f * k);
        cv.drawPath(p, s);
        s.setStyle(Paint.Style.FILL);
        cv.drawCircle(cx, cy - 4.6f * k, Math.max(1f, 1.2f * k), s);
    }
}
