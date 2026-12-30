package cn.aomcarfiled.card;

import android.content.Context;
import android.widget.LinearLayout;

import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.DestWidget;
import cn.aomcarfiled.widget.SpeedWidget;

/**
 * 导航卡：常用目的地 + 车速。
 *
 * 这两样在同一张卡上是有理由的：车速只在"正在开"的时候有意义，
 * 而开车时最常做的另一件事就是导航。摆在一起，眼睛不用在屏幕上找第二处。
 *
 * 左半是家 / 公司两行，右半是车速大字。窄的时候（竖屏或把卡片拖小）
 * 车速会先被压缩 —— 它有字号下限，目的地名会跟着缩，两边都不会溢出。
 */
public class NavCard extends CardView {

    private final DestWidget dest;

    public NavCard(Context c) {
        super(c);

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(true);

        dest = new DestWidget(c);
        body.addView(dest, new LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1.15f));

        SpeedWidget speed = new SpeedWidget(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = Ui.dp(c, 12);
        body.addView(speed, lp);

        addWeighted(col, body, 1f);
    }

    @Override
    public String id() {
        return "nav";
    }

    public DestWidget dest() {
        return dest;
    }
}
