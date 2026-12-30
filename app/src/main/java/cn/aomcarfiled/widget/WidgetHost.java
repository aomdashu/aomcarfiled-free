package cn.aomcarfiled.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import cn.aomcarfiled.garden.GardenTone;
import cn.aomcarfiled.ui.Ui;

/**
 * 卡片外壳。
 *
 * 只负责三件事：圆角底、内边距、按下的水波纹。
 * 标题、内容全部交给里面的 WidgetView 自己画 —— 统一在壳上画标题会让
 * 时钟这种"大字本身就是标题"的组件多一条冗余横线。
 */
public class WidgetHost extends FrameLayout {

    public static final int PAD = 8;     // dp，卡片内边距（2026-11-05 用户要求收紧）

    private final WidgetView content;
    private final GradientDrawable plate;

    public WidgetHost(Context c, WidgetView inner) {
        super(c);
        this.content = inner;

        float r = Ui.dpf(c, Ui.RADIUS_DP);
        // 底色透明度独立于内容，但描边跟着底色一起透（见 setPlateAlpha）。
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.CARD_TOP, Ui.CARD_BOTTOM});
        plate = bg;
        bg.setCornerRadius(r);
        // m203：描边色源改走 GardenTone，与负一屏统一（夜间 50% #303030 / 日间 10% 黑）。
        // 此前这里用 Ui.EDGE（夜间实色 #303030、日间 60% 白），与负一屏 m170/m184 的结果
        // 方向相反 —— 浅灰卡上挂一圈白边，用户报「描边不一致」。
        bg.setStroke(Ui.dp(c, 1), GardenTone.edge(c));

        // RippleDrawable 是 API 21 的，minSdk 21 刚好 —— 不需要兼容分支
        GradientDrawable mask = Ui.rounded(0xFFFFFFFF, r);
        RippleDrawable ripple = new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(0xFFFFFFFF, 0.06f)), bg, mask);
        setBackground(ripple);

        addView(inner, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setPadding(Ui.dp(c, PAD), Ui.dp(c, PAD), Ui.dp(c, PAD), Ui.dp(c, PAD));
    }

    public void setPlateAlpha(float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha));
        plate.setColors(new int[]{Ui.alpha(Ui.CARD_TOP, a), Ui.alpha(Ui.CARD_BOTTOM, a)});
        // m203：描边与卡面同比例透出。此前只改 fill，描边恒满不透明，透明度拉低后
        // 卡面几乎看不见、边框却清清楚楚，像只剩一个空框。
        plate.setStroke(Ui.dp(getContext(), 1), GardenTone.edge(getContext(), a));
    }

    public WidgetView content() {
        return content;
    }

    private int curPad = -1;

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        /*
         * 超装压缩卡的内边距收缩。
         *
         * 左图右栏在"地图拉到最大、一列装下全部卡"时会按 24dp 下限压缩行高
         * （2026-11-03 用户拍板：宁可每张变矮也不丢卡）。16dp×2 的固定内边距
         * 在这种卡上比卡本身还高，里面的组件被压成 0 高、整卡空白 —— 看起来
         * 比丢卡还像渲染坏了。高度不够时把内边距让出去，保底 4dp，至少给
         * 组件留 20dp 的画字空间。
         */
        int full = Ui.dp(getContext(), PAD);
        int keep = Ui.dp(getContext(), 20);
        int pad = nh < full * 2 + keep
                ? Math.max(Ui.dp(getContext(), 4), (nh - keep) / 2)
                : full;
        if (pad == curPad) return;
        curPad = pad;
        // onSizeChanged 处于 layout 过程中，直接 setPadding 的 requestLayout
        // 会被 ViewRootImpl 丢掉（媒体卡踩过的同一个坑），post 到下一帧
        post(new Runnable() {
            @Override
            public void run() {
                setPadding(curPad, curPad, curPad, curPad);
            }
        });
    }
}
