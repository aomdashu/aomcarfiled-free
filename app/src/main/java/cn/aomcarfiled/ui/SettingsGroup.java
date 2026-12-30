package cn.aomcarfiled.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 设置页分组卡（2026-11-11 用户要求「选项别叠在一起、分类清晰」）。
 *
 * 为什么不能只把行距拉大：右栏 list 的透明 divider 原先只给 8dp，而每行圆角底
 * 是 12dp —— 间隙小于圆角时，上一行底边的弧与下一行顶边的弧会咬出一个凹口，
 * 看上去就是两张白卡粘住／重叠。把连续的同类行收进一张卡、组内只用细线分隔后，
 * 圆角只出现在分组的外边界，咬合从结构上消失，分组标题也才有落点。
 *
 * 这里不另造一套行控件：仍复用 valueRow / ToggleRow / NightSettings.row，
 * 只把各自带的圆角底剥掉再装进卡里，避免 padding、字号与点击态出现两套口径。
 */
public final class SettingsGroup {
    private SettingsGroup() { }

    /** 分组标题。SettingsActivity.section() 委托到这里，保证两处样式不分叉。 */
    public static void head(LinearLayout container, String name) {
        Context c = container.getContext();
        TextView t = new TextView(c);
        t.setText(name);
        Ui.textSize(t, 12);
        t.setTextColor(Ui.TEXT_FAINT);
        t.setTypeface(Ui.typeface(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(c, 4);
        // 组间留白由 list 的 divider 承担，这里只留一点抬头，避免标题与卡相隔一整屏。
        lp.topMargin = Ui.dp(c, 12);
        container.addView(t, lp);
    }

    /** 一张圆角卡装若干行；行自带的背景与 bottomMargin 在这里统一清掉，组内补细线。 */
    public static LinearLayout card(LinearLayout container, View... rows) {
        Context c = container.getContext();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(Ui.CARD, Ui.dpf(c, 12)));
        int inset = Ui.dp(c, 16);
        boolean first = true;
        for (View r : rows) {
            if (r == null) continue;
            r.setBackground(null);
            if (!first) {
                View line = new View(c);
                line.setBackgroundColor(Ui.alpha(Ui.TEXT_DIM, 0.20f));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(c, 1)));
                lp.leftMargin = inset;
                lp.rightMargin = inset;
                card.addView(line, lp);
            }
            // 换掉原有 LayoutParams：顺手清掉各行自带的 bottomMargin，组内只靠细线分段。
            card.addView(r, new LinearLayout.LayoutParams(-1, -2));
            first = false;
        }
        container.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    public static LinearLayout group(LinearLayout container, String name, View... rows) {
        head(container, name);
        return card(container, rows);
    }
}
