package cn.aomcarfiled.ui;

import android.graphics.Canvas;
import android.graphics.Paint;

/** 桌面与负一屏共用卫星状态图形；直接画线，不使用图像或新增定位监听。 */
public final class GpsGlyph {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GpsGlyph() {
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeWidth(1.6f);
    }

    public void draw(Canvas canvas, float cx, float cy, float size, int speed) {
        ink.setColor(speed >= 0 ? Ui.TEXT : speed == -2 ? Ui.WARN : Ui.TEXT_DIM);
        int save = canvas.save();
        canvas.translate(cx - size / 2f, cy - size / 2f);
        canvas.scale(size / 24f, size / 24f);
        int satellite = canvas.save();
        canvas.rotate(-35, 12, 11);
        canvas.drawRoundRect(9, 7, 15, 15, 1, 1, ink);
        canvas.drawRect(1, 7, 6, 15, ink);
        canvas.drawRect(18, 7, 23, 15, ink);
        canvas.drawLine(6, 11, 9, 11, ink);
        canvas.drawLine(15, 11, 18, 11, ink);
        canvas.drawLine(12, 15, 12, 18, ink);
        canvas.restoreToCount(satellite);
        if (speed < 0) canvas.drawLine(3, 3, 21, 21, ink);
        else {
            canvas.drawArc(3, 14, 10, 21, -90, 90, false, ink);
            canvas.drawArc(1, 12, 12, 23, -90, 90, false, ink);
        }
        canvas.restoreToCount(save);
    }

    public static String description(int speed, int satellites) {
        if (speed == -2) return "定位权限未开启";
        if (speed >= 0) return "GPS已定位";
        return satellites > 0 ? "GPS正在搜星" : "GPS无信号";
    }
}
