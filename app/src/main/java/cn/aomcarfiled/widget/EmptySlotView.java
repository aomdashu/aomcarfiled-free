package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import cn.aomcarfiled.ui.Ui;

/**
 * 空格子。
 *
 * 原桌面每个空格子上写着「放入应用或组件」，点一下就能挑。我们也照做：
 * 一个空桌面如果只有一块底色，新用户根本不知道能点哪儿 —— 可发现性不能全押在
 * "长按空白"这条没有提示的手势上。
 */
public class EmptySlotView extends View {

    public interface Listener {
        void onEmptySlot(int slot);
    }

    private final int slot;
    private final Paint plus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label;
    private final float density;

    public EmptySlotView(Context c, int slot, final Listener l) {
        super(c);
        this.slot = slot;
        density = Ui.density(c);
        setBackground(Ui.dashed(Ui.alpha(Ui.CARD, 0.35f), Ui.dpf(c, 20),
                Ui.alpha(Ui.EDGE, 0.9f), Math.max(1, Math.round(density))));

        plus.setStyle(Paint.Style.STROKE);
        plus.setStrokeWidth(Ui.dpf(c, 2));
        plus.setStrokeCap(Paint.Cap.ROUND);
        plus.setColor(Ui.ink(Ui.TEXT_DIM, 0.7f, 0.85f));
        label = Ui.paint(c, 12, Ui.TEXT_FAINT, 1);
        label.setTextAlign(Paint.Align.CENTER);

        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onEmptySlot(slot);
            }
        });
    }

    @Override
    protected void onDraw(Canvas cv) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;

        // 太窄的格子不画字，只留一个加号，否则字会压到边框上
        boolean roomy = getWidth() > Ui.dpf(getContext(), 110)
                && getHeight() > Ui.dpf(getContext(), 84);

        float arm = Ui.dpf(getContext(), 9);
        float oy = roomy ? cy - Ui.dpf(getContext(), 8) : cy;
        cv.drawLine(cx - arm, oy, cx + arm, oy, plus);
        cv.drawLine(cx, oy - arm, cx, oy + arm, plus);

        if (roomy) {
            cv.drawText("添加组件", cx, oy + Ui.dpf(getContext(), 30), label);
        }
    }
}
