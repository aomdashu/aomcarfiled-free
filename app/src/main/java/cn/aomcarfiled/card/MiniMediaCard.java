package cn.aomcarfiled.card;

import android.content.Context;

import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.MediaControls;
import cn.aomcarfiled.widget.MediaWidget;

/**
 * 小型音乐卡：封面 + 歌名 + 播放控件，不带歌词。
 *
 * 和组合媒体卡（MediaCard）的分工：组合卡是给大格的"看 / 控 / 跟"三段，
 * 这张是给矮格的"看 / 控"两段 —— 歌词单独拆出去（LyricCard），矮格也能
 * 摆下能操作的播放器。两张卡听同一个 MediaBridge，状态天然同步。
 */
public class MiniMediaCard extends CardView {

    private final MediaWidget media;
    private final MediaControls controls;

    public MiniMediaCard(Context c) {
        super(c);
        media = new MediaWidget(c);
        controls = new MediaControls(c);

        addWeighted(col, media, 1f);

        android.widget.LinearLayout.LayoutParams clp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 42));
        col.addView(controls, clp);
    }

    /**
     * 封面永远不退场，只压控件行（2026-11-03 用户要求）。
     *
     * 原来高度 <96dp 就把封面整块 GONE、只留一排按钮 —— 结果最小化的音乐卡
     * 认不出在放哪首歌，三颗键孤零零浮在一片空里。现在封面一直在，缩成小方块
     * 也比没有强；控件行按卡高在 26–42dp 之间取，最多占一半，剩下的都是封面。
     *
     * 重排照 MediaCard 的教训 post 到下一帧：onSizeChanged 处在 layout 过程中，
     * 此刻改 LayoutParams 间接触发的 requestLayout 会被 ViewRootImpl 丢掉。
     */
    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        post(() -> applyControls(nh));
    }

    private void applyControls(int nh) {
        Context c = getContext();
        int ctlH = Math.max(Ui.dp(c, 26),
                Math.min(Ui.dp(c, 42), Math.round(nh * 0.52f)));
        android.widget.LinearLayout.LayoutParams clp =
                (android.widget.LinearLayout.LayoutParams) controls.getLayoutParams();
        if (clp.height != ctlH) {
            clp.height = ctlH;
            controls.setLayoutParams(clp);
        }
    }

    @Override
    public String id() {
        return "mini";
    }

    @Override
    public void reload() {
        if (media != null) media.invalidate();
        super.reload();
    }
}
