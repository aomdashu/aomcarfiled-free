package cn.aomcarfiled.card;

import android.content.Context;

import cn.aomcarfiled.widget.LyricWidget;

/**
 * 歌词卡：单独摆的歌词。
 *
 * 当年合并时它被折进了媒体组合卡；拆回来是因为矮格场景下"能操作的
 * 播放器"（MiniMediaCard）和"跟着唱的词"（这张）该分开摆 —— 词可以
 * 去地图旁边的窄列，播放器留在顺手的位置。内容就是 LyricWidget 本身
 * （数据源、降级文案都是现成的），包一层只是让它以"卡"的身份进目录。
 */
public class LyricCard extends CardView {

    private final LyricWidget lyric;

    public LyricCard(Context c) {
        super(c);
        lyric = new LyricWidget(c);
        addWeighted(col, lyric, 1f);
    }

    @Override
    public String id() {
        return "lyric";
    }

    @Override
    public void reload() {
        if (lyric != null) lyric.invalidate();
        super.reload();
    }
}
