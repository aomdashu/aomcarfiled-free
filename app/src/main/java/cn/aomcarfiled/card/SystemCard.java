package cn.aomcarfiled.card;

import android.content.Context;

import cn.aomcarfiled.widget.QuickTogglesWidget;

/**
 * 系统卡：只放快捷开关。
 *
 * 原来它还是"开关 + 内存 + 存储 + 电量"四合一，但这三个数字对开车的人几乎没有
 * 决策价值（手机内存剩多少和要不要开空调无关），却占掉半张卡 —— 2026-11-03
 * 按用户要求撤掉，整张卡归开关。
 *
 * 开关行不设固定高度：它跟着格子高矮走，图标和状态字都按卡片高度放大
 * （见 QuickTogglesWidget 的绘制），矮格里自动收小，不会留一片空。
 *
 * 内存/存储/电量三个 Widget 类保留在 widget 包里没有删：它们本身是干净的
 * 自绘块，将来想做成可开关的显示项，接回去只是一行 addView。
 */
public class SystemCard extends CardView {

    private final QuickTogglesWidget toggles;

    public SystemCard(Context c) {
        super(c);
        toggles = new QuickTogglesWidget(c);
        addWeighted(col, toggles, 1f);
    }

    @Override
    public String id() {
        return "sys";
    }

    @Override
    public void reload() {
        if (toggles != null) toggles.invalidate();
        super.reload();
    }
}
