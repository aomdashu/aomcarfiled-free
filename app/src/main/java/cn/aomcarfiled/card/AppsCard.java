package cn.aomcarfiled.card;

import android.content.Context;

import cn.aomcarfiled.widget.ShortcutWidget;

/**
 * 应用卡：常用应用的 4 个快捷方式。
 *
 * 单独一层包装而不直接放 ShortcutWidget，是因为这张卡以后要加"换应用"的入口
 * （长按某个图标 → 从全部应用里挑），那时候需要一个属于卡片的地方放回调。
 * 现在先把结构留出来，比事后往 ShortcutWidget 里塞宿主回调干净。
 */
public class AppsCard extends CardView {

    private final ShortcutWidget grid;

    public AppsCard(Context c) {
        super(c);
        grid = new ShortcutWidget(c);
        addWeighted(col, grid, 1f);
    }

    @Override
    public String id() {
        return "apps";
    }

    @Override
    public void reload() {
        if (grid != null) grid.reload();
        super.reload();
    }
}
