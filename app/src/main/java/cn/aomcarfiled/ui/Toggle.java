package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * 开关的"显示部分"。
 *
 * 刻意不处理触摸：整行都是点击热区，比让用户去戳一个 44x26dp 的小圆角
 * 在车机上可靠得多。行把点击转成 setChecked()，这里只负责画。
 */
public class Toggle extends View {

    private static final int W_DP = 46;
    private static final int H_DP = 27;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;

    public Toggle(Context c) {
        super(c);
        knob.setColor(0xFFFFFFFF);
    }

    public static int widthPx(Context c) {
        return Ui.dp(c, W_DP);
    }

    public static int heightPx(Context c) {
        return Ui.dp(c, H_DP);
    }

    public void setChecked(boolean v) {
        if (checked == v) return;
        checked = v;
        invalidate();
    }

    public boolean isChecked() {
        return checked;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(widthPx(getContext()), heightPx(getContext()));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        float r = h / 2f;

        track.setColor(checked ? Ui.ACCENT : Ui.alpha(Ui.TEXT, 0.16f));
        cv.drawRoundRect(0, 0, w, h, r, r, track);

        float kr = r - Ui.dpf(getContext(), 3);
        float kx = checked ? w - r : r;
        cv.drawCircle(kx, h / 2f, kr, knob);
    }
}
