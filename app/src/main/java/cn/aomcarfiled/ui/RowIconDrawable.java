package cn.aomcarfiled.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * 行内图标 Drawable（m608）：把 {@link RowGlyph} 包装成可放进 ImageView 的图形。
 *
 * <p>为什么不自定义 View：设置页每行已经有两三个 TextView，再塞一个自绘 View 会让
 * 布局层级变深（车机 2G 上多一层 measure/layout 不值）。Drawable 由 ImageView 直接
 * 绘制，Paint/Path 一次分配、长期复用。
 */
public final class RowIconDrawable extends Drawable {

    private final int glyph;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int color;

    public RowIconDrawable(int glyph, int color) {
        this.glyph = glyph;
        this.color = color;
        stroke.setColor(color);
        fill.setColor(color);
    }

    @Override
    public void draw(Canvas cv) {
        stroke.setColor(color);
        fill.setColor(color);
        int w = getBounds().width(), h = getBounds().height();
        if (w <= 0 || h <= 0) return;
        RowGlyph.draw(cv, path, stroke, fill, glyph,
                getBounds().exactCenterX(), getBounds().exactCenterY(), Math.min(w, h));
    }

    @Override public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf);
        fill.setColorFilter(cf);
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
