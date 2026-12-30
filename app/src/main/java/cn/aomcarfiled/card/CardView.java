package cn.aomcarfiled.card;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import cn.aomcarfiled.widget.WidgetView;

/**
 * 合并卡片的基类：一张卡 = 一个竖直容器，里面按权重摆几块指标。
 *
 * 合并的原则是"同一类信息放一张卡"，不是"把卡片做小"：
 *   系统卡 = 快捷开关                   （一眼看清这台机器现在的状态）
 *   时间卡 = 时钟 + 天气                （一眼看清现在是什么时候）
 *   导航卡 = 常用目的地 + 车速          （一眼看清往哪开、开多快）
 *   应用卡 = 常用应用
 *   媒体卡 = 现在放什么 + 歌词 + 控件
 *
 * 内存/存储/电量（2026-11-03）和农历同日撤出：开车时用不上，却常驻占地方。
 * 对应的 Widget 类保留在 widget 包里，想加回来只是几行 addView。
 *
 * 拆开摆的时候每块都有一个标题（"内存""电量"），合并后这些标题还在，
 * 角色从"卡片标题"变成"指标标签"——这正是仪表盘该有的样子，不需要抹掉。
 *
 * 卡片自身不画底板：底板是 WidgetHost 的事（一张卡只有一层壳）。卡片里
 * 只允许画子块之间的细分隔线，且只在真的排了两块以上时才画。
 */
public abstract class CardView extends WidgetView {

    /** 竖直主容器。子块按添加顺序自上而下。 */
    protected final LinearLayout col;

    protected CardView(Context c) {
        super(c);
        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(true);
        addView(col, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 一行并排的几块，等宽。 */
    protected LinearLayout row(Context c, View... kids) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setClipChildren(true);
        for (View k : kids) {
            r.addView(k, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        return r;
    }

}
