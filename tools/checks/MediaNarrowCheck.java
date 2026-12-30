import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;

/**
 * m719：三卡布局下的「居中大封面」音乐卡。
 *
 * <p>只断言**口径**与**接线**，因为这一版真正难的是"为什么 media 撑不开"：
 * 根因是歌词按 m402 口径吃掉 277dp，把 media 压到 48dp 兜底（84px），
 * 而不是 LayoutParams 没生效。所以断言里同时钉住"窄条歌词必须限高"这一条 ——
 * 它一被改回完整口径，封面就会立刻缩回小方块。
 */
public final class MediaNarrowCheck {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        String card = read("app/src/main/java/cn/aomcarfiled/card/MediaCard.java");
        String widget = read("app/src/main/java/cn/aomcarfiled/widget/MediaWidget.java");
        String title = read("app/src/main/java/cn/aomcarfiled/widget/MediaTitleView.java");

        // ---- 形态判定 ----
        check("m719 窄条判定按宽高比 0.8（不再用卡宽绝对值）",
                card.contains("public static final float NARROW_MAX_RATIO = 0.8f")
                        && card.contains("(float) wDp < (float) hDp * NARROW_MAX_RATIO"));
        check("m719 窄条判定不再命中 split 右列（245×194 → 1.26 不触发）",
                !card.contains("wDp < NARROW_MAX_W_DP ||"));
        check("m719 窄条是 FULL 的另一种结构（进早退与形态比较）",
                card.contains("narrowNow == appliedNarrow"));

        // ---- 结构 ----
        check("m719 窄条结构 col = media / title / lyric / seek / controls",
                card.contains("private void applyFullNarrow0(")
                        && card.contains("col.addView(media, lpOfPx(pendingMediaH))")
                        && card.contains("col.addView(title, lpOfPx(pendingTitleH))"));
        check("m719 歌词在窄条里限高 44dp（否则 media 被压到 48dp 兜底）",
                card.contains("public static final int NARROW_LYRIC_MAX_DP = 44")
                        && card.contains("narrowLyricH(c, hDp, showLyric)"));
        check("m719 media 高度 = 卡高 − 三键 − 进度 − 歌词 − 标题",
                card.contains("cardH - controlsH - seekH - lyricH - titleH"));

        // ---- 绘制 ----
        check("m719 封面撑满宽度并居中（min(视图宽,视图高)）",
                widget.contains("public void setCoverFillWidth")
                        && widget.contains("s = Math.min(w, h);")
                        && widget.contains("coverX = (w - s) / 2f;")
                        && widget.contains("coverY = (h - s) / 2f;"));
        check("m719 封面块不再重复画歌名（文字交给 title）",
                widget.contains("if (coverFillWidth) return;"));
        check("m719 歌名/歌手居中两行",
                title.contains("public void setCenter")
                        && title.contains("(w - pTitle.measureText(shownTitle)) / 2f"));

        // ---- m720：导航几何变化后必须补排（否则导航卡与宿主卡重叠） ----
        String grid = read("app/src/main/java/cn/aomcarfiled/widget/SlotGrid.java");
        check("m720 记录上一轮导航几何（navVisible + navRect）",
                grid.contains("private boolean lastNavVisible;")
                        && grid.contains("private final Rect lastNavRect = new Rect();"));
        check("m720 几何变化时补排一次（不是只看首帧）",
                grid.contains("navVisible != lastNavVisible || !navRect.equals(lastNavRect)")
                        && grid.contains("post(relayoutOnce);"));
        check("m720 补排用常驻 Runnable，不每帧 new",
                grid.contains("private final Runnable relayoutOnce = new Runnable()"));

        System.out.println("SUMMARY medianarrow " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), Charset.forName("UTF-8"));
    }
}
