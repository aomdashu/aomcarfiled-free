package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * 单一用途的线条图标。
 *
 * 为什么不复用 {@link IconButton}：那个是"可点的圆形按钮"，自带底盘、按下态和
 * 40dp 的最小触摸区；设置页左栏要的是"图标长在菜单项里"，底盘由整行负责。
 * 两个东西混在一起用，会出现图标自己画一圈底、行又画一圈底的叠罗汉。
 *
 * 所有图形按 0..1 归一化坐标写死，边长取 min(w,h)，所以同一个图标缩到 18dp
 * （窄档）还是 22dp（标准）笔画粗细都跟着走，不会出现"大图标细线、小图标粗线"。
 */
public class GlyphView extends View {

    public static final int GLYPH_BACK = 0;    // ← 返回
    public static final int GLYPH_LAYOUT = 1;  // 版式：大方块 + 右侧两小格
    public static final int GLYPH_WIDGET = 2;  // 组件：四宫格
    public static final int GLYPH_NAV = 3;     // 导航：圈里一个 ‹
    public static final int GLYPH_DATA = 4;    // 数据：数据库柱体
    public static final int GLYPH_INFO = 5;    // 关于：圈里一个 i
    public static final int GLYPH_FOLDER = 6;  // 文件夹：页签 + 梯形盒体
    public static final int GLYPH_PLAY = 7;    // 播放：实心三角，标视频文件
    public static final int GLYPH_CLOUD = 8;   // 网盘：云朵轮廓
    public static final int GLYPH_APK = 9;     // 安装包：盒子 + 中部拉链，区别于通用文件夹
    public static final int GLYPH_IMAGE = 10;  // 图片占位：相框 + 山峰，缩略图解码失败时兜底
    public static final int GLYPH_FILE = 11;   // 通用文件：折角文档纸

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    // m527：三角形路径提成字段。onDraw 里 new Path() 会每帧分配，违反 2G 车机零分配红线。
    private final android.graphics.Path tri = new android.graphics.Path();
    private int glyph;
    // m527：默认色由 TEXT_DIM 提到 TEXT。文件类型图标在 84×48 的浅灰底上，
    // TEXT_DIM(#AAAAAA) 对比度不足看着像没画，提到 TEXT(#F0F0F0) 才清楚。
    private int color = Ui.TEXT;

    public GlyphView(Context c, int glyph) {
        super(c);
        this.glyph = glyph;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    /** 选中/未选中只换颜色，形状不变 —— 形状变会让整列图标在切换时"跳"一下。 */
    public void setGlyphColor(int c) {
        if (color == c) return;
        color = c;
        invalidate();
    }

    /** m527：列表复用时切换字形（图片缩略图加载失败回退成图片占位图标）。 */
    public void setGlyph(int g) {
        if (glyph == g) return;
        glyph = g;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        float s = Math.min(w, h);
        float ox = (w - s) / 2f;
        float oy = (h - s) / 2f;

        p.setColor(color);
        // m739：描边进一步收细（s*0.072），观感更轻盈精致，不显臃肿。
        p.setStrokeWidth(Math.max(1.4f, s * 0.072f));

        // 归一化 → 像素
        float x0 = ox, y0 = oy, u = s;

        switch (glyph) {
            case GLYPH_BACK: {
                cv.drawLine(x0 + u * 0.80f, y0 + u * 0.50f, x0 + u * 0.22f, y0 + u * 0.50f, p);
                cv.drawLine(x0 + u * 0.45f, y0 + u * 0.26f, x0 + u * 0.20f, y0 + u * 0.50f, p);
                cv.drawLine(x0 + u * 0.20f, y0 + u * 0.50f, x0 + u * 0.45f, y0 + u * 0.74f, p);
                break;
            }
            case GLYPH_LAYOUT: {
                r.set(x0 + u * 0.14f, y0 + u * 0.18f, x0 + u * 0.86f, y0 + u * 0.82f);
                cv.drawRoundRect(r, u * 0.14f, u * 0.14f, p);
                cv.drawLine(x0 + u * 0.54f, y0 + u * 0.19f, x0 + u * 0.54f, y0 + u * 0.81f, p);
                cv.drawLine(x0 + u * 0.54f, y0 + u * 0.50f, x0 + u * 0.85f, y0 + u * 0.50f, p);
                break;
            }
            case GLYPH_WIDGET: {
                float b = u * 0.29f;
                float[] cxs = {0.16f, 0.55f};
                float[] cys = {0.16f, 0.55f};
                for (float cy : cys) {
                    for (float cx : cxs) {
                        r.set(x0 + u * cx, y0 + u * cy, x0 + u * cx + b, y0 + u * cy + b);
                        cv.drawRoundRect(r, u * 0.08f, u * 0.08f, p);
                    }
                }
                break;
            }
            case GLYPH_NAV: {
                // m738：「高级功能」改用闪电轮廓，避免原「圈内左箭头」被误看成返回按钮。
                tri.reset();
                tri.moveTo(x0 + u * 0.56f, y0 + u * 0.14f);
                tri.lineTo(x0 + u * 0.26f, y0 + u * 0.54f);
                tri.lineTo(x0 + u * 0.50f, y0 + u * 0.54f);
                tri.lineTo(x0 + u * 0.44f, y0 + u * 0.86f);
                tri.lineTo(x0 + u * 0.74f, y0 + u * 0.46f);
                tri.lineTo(x0 + u * 0.50f, y0 + u * 0.46f);
                tri.close();
                cv.drawPath(tri, p);
                break;
            }
            case GLYPH_DATA: {
                // m738：「其他设置」改用三段调节滑块，比数据库圆柱更符合设置语义。
                float[] ys = {0.28f, 0.50f, 0.72f};
                float[] ks = {0.36f, 0.66f, 0.44f};
                float kr = u * 0.08f;
                for (int i = 0; i < 3; i++) {
                    float y = y0 + u * ys[i];
                    float kx = x0 + u * ks[i];
                    cv.drawLine(x0 + u * 0.18f, y, kx - kr, y, p);
                    cv.drawLine(kx + kr, y, x0 + u * 0.82f, y, p);
                    cv.drawCircle(kx, y, kr, p);
                }
                break;
            }
            case GLYPH_INFO: {
                cv.drawCircle(x0 + u * 0.50f, y0 + u * 0.50f, u * 0.34f, p);
                float dotR = Math.max(1f, p.getStrokeWidth() * 0.60f);
                Paint fill = p;
                Paint.Style old = fill.getStyle();
                fill.setStyle(Paint.Style.FILL);
                cv.drawCircle(x0 + u * 0.50f, y0 + u * 0.33f, dotR, fill);
                fill.setStyle(old);
                cv.drawLine(x0 + u * 0.50f, y0 + u * 0.47f, x0 + u * 0.50f, y0 + u * 0.68f, p);
                break;
            }
            case GLYPH_FOLDER: {
                // 页签（左上小矩形）+ 盒体（下方大矩形）。两笔就够辨认，
                // 不必画成带折角的完整文件夹轮廓。
                r.set(x0 + u * 0.12f, y0 + u * 0.30f, x0 + u * 0.46f, y0 + u * 0.42f);
                cv.drawRoundRect(r, u * 0.05f, u * 0.05f, p);
                r.set(x0 + u * 0.12f, y0 + u * 0.38f, x0 + u * 0.88f, y0 + u * 0.78f);
                cv.drawRoundRect(r, u * 0.08f, u * 0.08f, p);
                break;
            }
            case GLYPH_APK: {
                // 安装包：圆角方盒 + 顶部半圆提手 + 中部横带 + 一个实心扣点。
                // 与文件夹（页签+梯形）区分开，用户一眼能认出这是可安装的 APK。
                r.set(x0 + u * 0.16f, y0 + u * 0.30f, x0 + u * 0.84f, y0 + u * 0.84f);
                cv.drawRoundRect(r, u * 0.12f, u * 0.12f, p);
                // 提手：顶部居中的半圆（用弧，起点终点落在盒体上沿）
                r.set(x0 + u * 0.38f, y0 + u * 0.20f, x0 + u * 0.62f, y0 + u * 0.44f);
                cv.drawArc(r, 0, 180, false, p);
                // 中部横带：把盒子分成上下两半，像压缩包/安装包的封条
                cv.drawLine(x0 + u * 0.16f, y0 + u * 0.50f, x0 + u * 0.84f, y0 + u * 0.50f, p);
                // 实心扣点：横带正中一个小圆点，强调"可安装"
                float dotR = Math.max(1.5f, p.getStrokeWidth() * 0.9f);
                Paint.Style keep = p.getStyle();
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(x0 + u * 0.50f, y0 + u * 0.50f, dotR, p);
                p.setStyle(keep);
                break;
            }
            case GLYPH_PLAY: {
                // 实心三角：描边版在 20dp 以下会糊成一团。用完把画笔样式还回去，
                // 下一个字形接着按描边画。
                Paint.Style keep = p.getStyle();
                p.setStyle(Paint.Style.FILL);
                tri.reset();
                tri.moveTo(x0 + u * 0.34f, y0 + u * 0.22f);
                tri.lineTo(x0 + u * 0.34f, y0 + u * 0.78f);
                tri.lineTo(x0 + u * 0.78f, y0 + u * 0.50f);
                tri.close();
                cv.drawPath(tri, p);
                p.setStyle(keep);
                break;
            }
            case GLYPH_IMAGE: {
                // 图片占位：相框 + 左上小圆（太阳）+ 一条山峰折线。
                // 缩略图解码失败时显示，避免"图裂了"那种空白灰块让人以为主图坏了。
                r.set(x0 + u * 0.14f, y0 + u * 0.22f, x0 + u * 0.86f, y0 + u * 0.78f);
                cv.drawRoundRect(r, u * 0.10f, u * 0.10f, p);
                cv.drawCircle(x0 + u * 0.34f, y0 + u * 0.38f, u * 0.07f, p);
                cv.drawLine(x0 + u * 0.18f, y0 + u * 0.70f, x0 + u * 0.42f, y0 + u * 0.46f, p);
                cv.drawLine(x0 + u * 0.42f, y0 + u * 0.46f, x0 + u * 0.58f, y0 + u * 0.62f, p);
                cv.drawLine(x0 + u * 0.58f, y0 + u * 0.62f, x0 + u * 0.72f, y0 + u * 0.50f, p);
                cv.drawLine(x0 + u * 0.72f, y0 + u * 0.50f, x0 + u * 0.82f, y0 + u * 0.62f, p);
                break;
            }
            case GLYPH_FILE: {
                // 通用文件：带折角的文档纸。缩略图图标体系补全的最后一类。
                tri.reset();
                tri.moveTo(x0 + u * 0.20f, y0 + u * 0.16f);
                tri.lineTo(x0 + u * 0.62f, y0 + u * 0.16f);
                tri.lineTo(x0 + u * 0.80f, y0 + u * 0.34f);
                tri.lineTo(x0 + u * 0.80f, y0 + u * 0.84f);
                tri.lineTo(x0 + u * 0.20f, y0 + u * 0.84f);
                tri.close();
                cv.drawPath(tri, p);
                cv.drawLine(x0 + u * 0.62f, y0 + u * 0.16f, x0 + u * 0.62f, y0 + u * 0.34f, p);
                cv.drawLine(x0 + u * 0.62f, y0 + u * 0.34f, x0 + u * 0.80f, y0 + u * 0.34f, p);
                break;
            }
            case GLYPH_CLOUD: {
                // m738：云朵 + 中部向下下载箭头，「网盘下载」一眼识别。
                r.set(x0 + u * 0.18f, y0 + u * 0.38f, x0 + u * 0.50f, y0 + u * 0.70f);
                cv.drawArc(r, 175, 190, false, p);
                r.set(x0 + u * 0.36f, y0 + u * 0.22f, x0 + u * 0.74f, y0 + u * 0.62f);
                cv.drawArc(r, 190, 165, false, p);
                r.set(x0 + u * 0.58f, y0 + u * 0.38f, x0 + u * 0.84f, y0 + u * 0.70f);
                cv.drawArc(r, 270, 180, false, p);
                cv.drawLine(x0 + u * 0.34f, y0 + u * 0.70f, x0 + u * 0.42f, y0 + u * 0.70f, p);
                cv.drawLine(x0 + u * 0.62f, y0 + u * 0.70f, x0 + u * 0.71f, y0 + u * 0.70f, p);
                cv.drawLine(x0 + u * 0.52f, y0 + u * 0.52f, x0 + u * 0.52f, y0 + u * 0.82f, p);
                cv.drawLine(x0 + u * 0.41f, y0 + u * 0.72f, x0 + u * 0.52f, y0 + u * 0.83f, p);
                cv.drawLine(x0 + u * 0.63f, y0 + u * 0.72f, x0 + u * 0.52f, y0 + u * 0.83f, p);
                break;
            }
            default:
                break;
        }
    }
}
