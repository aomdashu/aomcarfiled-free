package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/**
 * 圆形图标按钮。
 *
 * 只有几个字形，全部 Canvas 手绘：系统字体里 U+2302(⌂)、U+25A4(▤) 这类符号
 * 在部分车机 ROM 上直接缺字形，会画成豆腐块或空白。自己画路径就没有这个问题，
 * 而且线宽、圆角、对齐可以跟着字号一起缩放。
 */
public class IconButton extends View {

    public static final int GLYPH_BACK = 0;
    public static final int GLYPH_CLOSE = 1;
    public static final int GLYPH_GEAR = 2;
    public static final int GLYPH_ADD = 3;

    private final int glyph;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint press = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private boolean down;

    public IconButton(Context c, int glyph) {
        super(c);
        this.glyph = glyph;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(Ui.TEXT);
        fill.setColor(Ui.TEXT);
        press.setColor(Ui.alpha(Ui.TEXT, 0.08f));
        setClickable(true);
    }

    @Override
    protected void onDraw(Canvas cv) {
        /*
         * m606：按下时整枚缩小 3%（ButtonTokens.pressScale）。改前只有一层 8% 淡底，
         * 在浅色卡上几乎看不出来；缩放与设置行、负一屏按钮统一。
         */
        float ps = cn.aomcarfiled.ui.ButtonTokens.pressScale(down);
        int _sv = cv.save();
        cv.scale(ps, ps, getWidth() / 2f, getHeight() / 2f);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float s = Math.min(w, h) * 0.5f;

        if (down) {
            cv.drawCircle(cx, cy, Math.min(w, h) / 2f, press);
        }

        stroke.setStrokeWidth(Math.max(Ui.dpf(getContext(), 1.6f), s * 0.075f));
        switch (glyph) {
            case GLYPH_BACK:
                path.reset();
                path.moveTo(cx + s * 0.18f, cy - s * 0.30f);
                path.lineTo(cx - s * 0.16f, cy);
                path.lineTo(cx + s * 0.18f, cy + s * 0.30f);
                cv.drawPath(path, stroke);
                break;
            case GLYPH_CLOSE:
                path.reset();
                path.moveTo(cx - s * 0.24f, cy - s * 0.24f);
                path.lineTo(cx + s * 0.24f, cy + s * 0.24f);
                path.moveTo(cx + s * 0.24f, cy - s * 0.24f);
                path.lineTo(cx - s * 0.24f, cy + s * 0.24f);
                cv.drawPath(path, stroke);
                break;
            case GLYPH_GEAR:
                drawGear(cv, cx, cy, s);
                break;
            default:
                path.reset();
                path.moveTo(cx - s * 0.26f, cy);
                path.lineTo(cx + s * 0.26f, cy);
                path.moveTo(cx, cy - s * 0.26f);
                path.lineTo(cx, cy + s * 0.26f);
                cv.drawPath(path, stroke);
                break;
        }
        cv.restoreToCount(_sv);
    }

    private void drawGear(Canvas cv, float cx, float cy, float s) {
        float rOut = s * 0.30f;
        float rIn = s * 0.13f;
        stroke.setStyle(Paint.Style.STROKE);
        cv.drawCircle(cx, cy, rOut, stroke);
        cv.drawCircle(cx, cy, rIn, stroke);
        // 六根齿：比"画一个齿轮外轮廓"简单得多，小尺寸下反而更清楚
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            float x1 = cx + (float) Math.cos(a) * rOut;
            float y1 = cy + (float) Math.sin(a) * rOut;
            float x2 = cx + (float) Math.cos(a) * (rOut + s * 0.10f);
            float y2 = cy + (float) Math.sin(a) * (rOut + s * 0.10f);
            cv.drawLine(x1, y1, x2, y2, stroke);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                down = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                down = false;
                invalidate();
                if (e.getX() >= 0 && e.getY() >= 0
                        && e.getX() <= getWidth() && e.getY() <= getHeight()) {
                    performClick();
                }
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
