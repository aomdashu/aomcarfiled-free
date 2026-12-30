package cn.aomcarfiled.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * m157：时间卡摘要行的天气图标改「自闭Z桌面」那种**实心扁平矢量风**。
 *
 * 为什么不用和风位图：用户要的是 Z 桌面（com.zibi.desktop）那种实心云+横线的
 * 观感，而和风 192×192 线稿是细描边，放到摘要行里只有一小撮线，放大也发虚；
 * 更关键的是 2G 内存红线——位图要解码、要 192×192 常驻缓存，矢量 Path 只占
 * 几把 Paint 和一个可复用的 Path，一套代码吃所有天气码，零位图、零解码。
 *
 * 为什么全集手绘而不是「常用手绘+罕见回落 webp」：天气码只有 19 个且多数是
 * 同一族（雨/雪只差线条数），全部画出来比维护一条回落分支更省事，也不会出现
 * 罕见码突然变回细线稿的风格断裂。WeatherIcons 绘制器仍留在 WeatherWidget
 * 其他档位用（自检也据此确认桌面持绘制器）。
 *
 * onDraw 零分配：两把 Paint、两条 Path 全是字段，绘制只做 reset + 累加路径，
 * 不 new 任何对象；太阳光芒用 Math 三角函数算端点，不建点数组。
 */
public final class WeatherGlyph {

    // m733：受控语义点缀色（日间/夜间都清晰可读），云体/雪/雾/月牙仍跟随调用方主色。
    private static final int COL_SUN = 0xFFF2A93B;
    private static final int COL_RAIN = 0xFF4EA1E8;
    private static final int COL_BOLT = 0xFFF5B82E;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path aux = new Path();

    public WeatherGlyph() {
        fill.setStyle(Paint.Style.FILL);
        fill.setTextAlign(Paint.Align.CENTER);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * 以 (cx, cy) 为中心、半边长 half 画实心天气图形。
     *
     * @param slot {@link cn.aomcarfiled.data.WeatherIconCode} 的槽位（0..18）
     * @param color ARGB 着色，通常取当前文字色
     */
    public void draw(Canvas cv, float cx, float cy, float half, int slot, int color) {
        if (half <= 0f) return;
        fill.setColor(color);
        line.setColor(color);
        switch (slot) {
            case 0:  drawSun(cv, cx, cy, half); break;              // 晴
            case 1:  drawMoon(cv, cx, cy, half); break;             // 晴（夜）
            case 2:  drawPartly(cv, cx, cy, half, false); break;    // 多云
            case 3:  drawPartly(cv, cx, cy, half, true); break;     // 多云（夜）
            case 4:  drawCloud(cv, cx, cy, half, color); break;     // 阴
            case 5:  drawRain(cv, cx, cy, half, 2, color); break;   // 毛毛雨
            case 6:  drawRain(cv, cx, cy, half, 2, color); break;   // 小雨
            case 7:  drawRain(cv, cx, cy, half, 3, color); break;   // 中雨
            case 8:  drawRain(cv, cx, cy, half, 4, color); break;   // 大雨
            case 9:  drawRain(cv, cx, cy, half, 3, color); break;   // 阵雨
            case 10: drawThunder(cv, cx, cy, half, color); break;   // 雷阵雨
            case 11: drawHail(cv, cx, cy, half, color); break;      // 冰雹
            case 12: drawRain(cv, cx, cy, half, 2, color); break;   // 冻雨
            case 13: drawSnow(cv, cx, cy, half, 3); break;          // 小雪
            case 14: drawSnow(cv, cx, cy, half, 4); break;          // 中雪
            case 15: drawSnow(cv, cx, cy, half, 5); break;          // 大雪
            case 16: drawSnow(cv, cx, cy, half, 3); break;          // 阵雪
            case 17: drawFog(cv, cx, cy, half, color); break;       // 雾
            default: drawUnknown(cv, cx, cy, half); break;           // 未知
        }
    }

    /** 晴：实心圆盘 + 八道放射光芒（暖琥珀点缀）。 */
    private void drawSun(Canvas cv, float cx, float cy, float half) {
        int prevFill = fill.getColor();
        int prevLine = line.getColor();
        fill.setColor(COL_SUN);
        line.setColor(COL_SUN);
        cv.drawCircle(cx, cy, half * 0.39f, fill);
        line.setStrokeWidth(Math.max(1f, half * 0.135f));
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4.0;
            float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
            cv.drawLine(cx + dx * half * 0.60f, cy + dy * half * 0.60f,
                    cx + dx * half * 0.92f, cy + dy * half * 0.92f, line);
        }
        fill.setColor(prevFill);
        line.setColor(prevLine);
    }

    /**
     * 晴（夜）：月牙。
     *
     * m190：原实现是「同一个 Path 里加一个 CW 外圆 + 一个 CCW 内圆」指望 NON_ZERO
     * 绕向抵消，但两圆半径太接近（0.72 / 0.60）、圆心只错开 0.40 倍，抵消后剩下
     * 一圈薄边 —— 放到 36dp 的时间卡上就是个空心圆环，完全不像月亮。
     * 改用 Path.op(DIFFERENCE) 精确求差集：外圆 0.92、内圆 0.80、圆心偏移 0.34，
     * 月牙腰部厚度约 0.46 倍半径，两角自然收尖，形状稳定不依赖绕向语义。
     * op 只复用两个成员 Path，不额外分配（2G 红线）。
     */
    private void drawMoon(Canvas cv, float cx, float cy, float half) {
        aux.reset();
        aux.addCircle(cx, cy, half * 0.92f, Path.Direction.CW);
        path.reset();
        path.addCircle(cx + half * 0.34f, cy - half * 0.10f,
                half * 0.80f, Path.Direction.CW);
        if (aux.op(path, Path.Op.DIFFERENCE)) {
            cv.drawPath(aux, fill);
        } else {
            // op 失败（极窄尺寸等边界情况）兜底画实心圆，至少不出现空洞。
            cv.drawCircle(cx, cy, half * 0.80f, fill);
        }
    }

    /** 多云：一颗暖色小太阳（或 Path.Op 精确月牙）从实心云后露出半边。 */
    private void drawPartly(Canvas cv, float cx, float cy, float half, boolean night) {
        float sx = cx + half * 0.34f, sy = cy - half * 0.30f, sr = half * 0.28f;
        int prevFill = fill.getColor();
        if (night) {
            aux.reset();
            aux.addCircle(sx, sy, sr, Path.Direction.CW);
            path.reset();
            path.addCircle(sx + sr * 0.38f, sy - sr * 0.14f, sr * 0.84f, Path.Direction.CW);
            if (aux.op(path, Path.Op.DIFFERENCE)) {
                cv.drawPath(aux, fill);
            } else {
                cv.drawCircle(sx, sy, sr * 0.85f, fill);
            }
        } else {
            fill.setColor(COL_SUN);
            cv.drawCircle(sx, sy, sr, fill);
            fill.setColor(prevFill);
        }
        cloud(cx - half * 0.10f, cy + half * 0.14f, half * 0.84f);
        cv.drawPath(path, fill);
    }

    /** 阴：两片错位的实心云（同一路径里两个云，实心叠成层次）。 */
    private void drawCloud(Canvas cv, float cx, float cy, float half, int color) {
        cloud(cx + half * 0.16f, cy - half * 0.12f, half * 0.70f);
        cv.drawPath(path, fill);
        aux.reset();
        fill.setColor(color);
        cloudInto(aux, cx - half * 0.18f, cy + half * 0.16f, half * 0.78f);
        cv.drawPath(aux, fill);
    }

    /** 雨：实心云 + 下方 n 条天蓝斜雨丝。 */
    private void drawRain(Canvas cv, float cx, float cy, float half, int n, int color) {
        cloud(cx, cy - half * 0.16f, half * 0.84f);
        cv.drawPath(path, fill);
        int prevLine = line.getColor();
        line.setColor(COL_RAIN);
        line.setStrokeWidth(Math.max(1f, half * 0.11f));
        float yTop = cy + half * 0.32f, yBot = cy + half * 0.76f;
        for (int i = 0; i < n; i++) {
            float x = cx + (i - (n - 1) / 2f) * half * 0.42f;
            cv.drawLine(x - half * 0.08f, yTop, x - half * 0.24f, yBot, line);
        }
        line.setColor(prevLine);
    }

    /** 雷：实心云 + 一道暖黄折线闪电（实心多边形，不用描边线）。 */
    private void drawThunder(Canvas cv, float cx, float cy, float half, int color) {
        cloud(cx, cy - half * 0.24f, half * 0.82f);
        cv.drawPath(path, fill);
        int prevFill = fill.getColor();
        fill.setColor(COL_BOLT);
        aux.reset();
        aux.moveTo(cx + half * 0.10f, cy + half * 0.22f);
        aux.lineTo(cx - half * 0.20f, cy + half * 0.58f);
        aux.lineTo(cx - half * 0.02f, cy + half * 0.58f);
        aux.lineTo(cx - half * 0.14f, cy + half * 0.92f);
        aux.lineTo(cx + half * 0.26f, cy + half * 0.50f);
        aux.lineTo(cx + half * 0.06f, cy + half * 0.50f);
        aux.close();
        cv.drawPath(aux, fill);
        fill.setColor(prevFill);
    }

    /** 冰雹：实心云 + 下方几颗实心小圆粒。 */
    private void drawHail(Canvas cv, float cx, float cy, float half, int color) {
        cloud(cx, cy - half * 0.18f, half * 0.84f);
        cv.drawPath(path, fill);
        float r = Math.max(1f, half * 0.09f);
        cv.drawCircle(cx - half * 0.28f, cy + half * 0.58f, r, fill);
        cv.drawCircle(cx + half * 0.02f, cy + half * 0.70f, r, fill);
        cv.drawCircle(cx + half * 0.30f, cy + half * 0.54f, r, fill);
    }

    /** 雪：实心云 + 下方 n 个六角小雪花（三笔交叉的短线）。 */
    private void drawSnow(Canvas cv, float cx, float cy, float half, int n) {
        cloud(cx, cy - half * 0.20f, half * 0.82f);
        cv.drawPath(path, fill);
        line.setStrokeWidth(Math.max(1f, half * 0.09f));
        for (int i = 0; i < n; i++) {
            float x = cx + (i - (n - 1) / 2f) * half * 0.40f;
            float y = cy + half * (0.56f + (i % 2) * 0.10f);
            float r = half * 0.13f;
            cv.drawLine(x - r, y, x + r, y, line);
            cv.drawLine(x - r * 0.5f, y - r * 0.87f, x + r * 0.5f, y + r * 0.87f, line);
            cv.drawLine(x - r * 0.5f, y + r * 0.87f, x + r * 0.5f, y - r * 0.87f, line);
        }
    }

    /** 雾：实心云 + 两条横线——与 Z 桌面实拍的「云 + 横线」完全一致。 */
    private void drawFog(Canvas cv, float cx, float cy, float half, int color) {
        cloud(cx, cy - half * 0.18f, half * 0.80f);
        cv.drawPath(path, fill);
        line.setStrokeWidth(Math.max(1f, half * 0.11f));
        cv.drawLine(cx - half * 0.56f, cy + half * 0.52f,
                cx + half * 0.56f, cy + half * 0.52f, line);
        cv.drawLine(cx - half * 0.40f, cy + half * 0.78f,
                cx + half * 0.40f, cy + half * 0.78f, line);
    }

    /** 未知：问号大字，置灰由调用方传淡色；不编造现象。 */
    private void drawUnknown(Canvas cv, float cx, float cy, float half) {
        fill.setTextSize(half * 1.8f);
        cv.drawText("?", cx, cy + half * 0.62f, fill);
    }

    /** 把实心云的路径累加进指定 Path：三圆瓣 + 圆角底带，轮廓更饱满柔和。 */
    private void cloudInto(Path out, float cx, float cy, float half) {
        float r = half * 0.33f;
        float w = half * 0.88f;
        float baseR = half * 0.22f;
        out.addCircle(cx - w * 0.40f, cy + half * 0.10f, r * 0.82f, Path.Direction.CW);
        out.addCircle(cx - w * 0.02f, cy - half * 0.18f, r * 1.04f, Path.Direction.CW);
        out.addCircle(cx + w * 0.42f, cy + half * 0.12f, r * 0.78f, Path.Direction.CW);
        out.addRoundRect(cx - w * 0.62f, cy + half * 0.02f,
                cx + w * 0.62f, cy + half * 0.44f, baseR, baseR, Path.Direction.CW);
    }

    /** 实心云：默认累加到成员 path（复用，零分配）。 */
    private void cloud(float cx, float cy, float half) {
        path.reset();
        cloudInto(path, cx, cy, half);
    }
}
