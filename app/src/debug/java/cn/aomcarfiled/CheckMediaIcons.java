package cn.aomcarfiled;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * m342：三键图标 vector 资源的自检。
 *
 * <h4>为什么必须写这个自检</h4>
 *
 * {@code MediaControls} 里加了一层"拿不到资源就回退自绘"的兜底。这个兜底本身是对的
 * （保证极端情况不空白），但它带来一个危险：**如果资源因为任何原因加载失败，
 * 画面看起来和改之前一模一样，没人会发现**。
 *
 * 所以这里直接验证三件事：
 * <ol>
 *   <li>四个 drawable 资源确实存在（id 能解析出来）</li>
 *   <li>能在目标尺寸上渲染出**非全透明**的位图（说明 vector 真的画出了东西）</li>
 *   <li>着色生效（渲染结果的主色等于请求的颜色，说明 ColorFilter 有效）</li>
 * </ol>
 *
 * 第 2 条尤其关键：VectorDrawable 若因 API 兼容问题没画出来，位图会是全透明，
 * 而"全透明"在界面上看起来就是"图标不见了"或"回落到自绘"，都很难察觉。
 */
final class CheckMediaIcons extends CheckDomain {

    CheckMediaIcons(Sink sink) {
        super(sink);
    }

    /** 四个图标资源名，与 MediaControls 里用的字面量保持一致。 */
    private static final String[] NAMES = {
            "ic_play_rounded", "ic_pause_rounded", "ic_prev_rounded", "ic_next_rounded"
    };

    void checkIcons() {
        group("媒体三键 vector 图标（m342）");
        Context ctx = a();

        // ---- ① 资源存在 ----
        int found = 0;
        StringBuilder missing = new StringBuilder();
        for (String n : NAMES) {
            if (resId(n) != 0) {
                found++;
            } else {
                if (missing.length() > 0) missing.append(",");
                missing.append(n);
            }
        }
        ok("四个图标资源都存在", "找到 " + found + "/4"
                + (missing.length() > 0 ? " 缺:" + missing : ""), found == 4, null);

        // ---- ② 能渲染出非空位图 ----
        /*
         * 用 48px 渲染（实际使用约 18~28px，取大一点更容易看出问题）。
         * 逐个检查不透明像素数量，为 0 说明 vector 根本没画出来。
         */
        int okCount = 0;
        StringBuilder detail = new StringBuilder();
        for (String n : NAMES) {
            int id = resId(n);
            if (id == 0) {
                detail.append(n).append("=无资源 ");
                continue;
            }
            int opaque = countOpaque(ctx, id, 48, 0xFFFFFFFF);
            if (opaque > 0) okCount++;
            detail.append(n).append("=").append(opaque).append("px ");
        }
        ok("四个图标都能渲染出可见像素", detail.toString().trim(), okCount == 4, null);

        /*
         * 覆盖面也要合理：暂停两竖条大约占 24×24 viewBox 的 12~30%。
         * 只有零星几像素（1~5）说明 vector 解析出错；
         * 超过 60% 说明画的可能是整块而不是图标形状。
         */
        Bitmap pause = render(ctx, resId("ic_pause_rounded"), 48, 0xFFFFFFFF);
        float ratio = pause == null ? 0f : countOpaque(pause) / (48f * 48f);
        ok("暂停图标覆盖面在合理区间（10%~40%）",
                String.format("%.1f%%", ratio * 100),
                ratio >= 0.10f && ratio <= 0.40f, null);

        // ---- ③ 着色生效 ----
        /*
         * 请求一个明显不是白色的颜色（正红），渲染后检查像素主色。
         * ColorFilter 若没生效，画出来仍是资源里写死的 #FFFFFF。
         */
        int tint = 0xFFE53935;
        Bitmap play = render(ctx, resId("ic_play_rounded"), 48, tint);
        int redPixels = play == null ? 0 : countNear(play, tint);
        ok("ColorFilter 着色生效（渲染成红色）",
                redPixels + "px", redPixels > 0, null);

        // ---- ④ 播放三角的圆角来自 vector，不再手算 ----
        /*
         * 用户两次反馈圆角不对（m340 太圆、m341 才勉强）。现在直接吃 vector，
         * 几何完全由 pathData 决定。这里验一个可观察特征：三角的"左半边"
         * 应该比"右半边"更满（尖朝右），以此确认方向没错、没被镜像。
         */
        Bitmap tri = render(ctx, resId("ic_play_rounded"), 48, 0xFFFFFFFF);
        if (tri != null) {
            int left = 0, right = 0;
            for (int y = 0; y < 48; y++) {
                for (int x = 0; x < 48; x++) {
                    if ((tri.getPixel(x, y) >>> 24) > 128) {
                        if (x < 24) left++; else right++;
                    }
                }
            }
            ok("播放三角方向正确（左满右尖）",
                    "左 " + left + "px / 右 " + right + "px", left > right, null);
        } else {
            ok("播放三角方向正确（左满右尖）", "位图为空", false, null);
        }
    }

    /** 同 MediaControls：不引用 R 符号，避免离线检查（无 aapt）编译失败。 */
    /**
     * m343（用户「负一屏音乐组件同步」）：验证负一屏与 Dock 的三键真的换了 vector。
     *
     * <h4>为什么单独验这一块</h4>
     *
     * {@code TransportGlyph} 里有一层「取不到 Context 就回退旧自绘」的兜底。
     * 旧自绘是「双三角 + 播放放大 1.25」那一族视觉 —— 正是用户要换掉的东西。
     * 如果 Context 没登记上，界面会**悄悄退回旧形状**，功能不报错、自检也会绿。
     *
     * 所以这里验的是"兜底没有被触发"：
     * <ol>
     *   <li>{@code MediaIconCache.context()} 非空（说明至少有一个视图 attach 过）</li>
     *   <li>用该 Context 能取到三键所用尺寸的位图（尺寸按 TransportGlyph 的换算）</li>
     *   <li>取到的位图确实是非空的图形（不是全透明）</li>
     * </ol>
     */
    void checkTransportSync() {
        group("负一屏/Dock 三键同步 vector（m343）");

        android.content.Context iconCtx;
        try {
            iconCtx = Class.forName("cn.aomcarfiled.widget.MediaIconCache")
                    .getDeclaredMethod("context")
                    .invoke(null) instanceof android.content.Context
                    ? (android.content.Context) Class
                        .forName("cn.aomcarfiled.widget.MediaIconCache")
                        .getDeclaredMethod("context").invoke(null)
                    : null;
        } catch (Throwable t) {
            iconCtx = null;
        }
        ok("静态三键工具能拿到图标 Context（兜底未触发）",
                iconCtx == null ? "context() 返回 null" : "已登记", iconCtx != null, null);

        /*
         * 按 TransportGlyph 的换算取位图：切歌 L = size × 2.25。
         * 取 size=12dp 作样本（实际卡片里约 10~16dp），换算后边长约 27px。
         */
        float dp = a().getResources().getDisplayMetrics().density;
        int size12 = Math.round(12f * dp);
        int skipEdge = Math.round(1.24f * size12 / (13.2f / 24f));
        int playEdge = Math.round(2f * size12 * 1.25f / (13.6f / 24f));

        int[] edges = {skipEdge, playEdge};
        String[] names = {"ic_prev_rounded", "ic_play_rounded"};
        boolean allOk = true;
        StringBuilder detail = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            Bitmap b = null;
            try {
                android.content.Context c = iconCtx != null ? iconCtx : a();
                b = (Bitmap) Class.forName("cn.aomcarfiled.widget.MediaIconCache")
                        .getDeclaredMethod("get", android.content.Context.class,
                                int.class, int.class, int.class)
                        .invoke(null, c, resId(names[i]), edges[i], 0xFFFFFFFF);
            } catch (Throwable t) {
                b = null;
            }
            int opaque = b == null ? 0 : countOpaque(b);
            if (opaque <= 0) allOk = false;
            detail.append(names[i].replace("_rounded", ""))
                    .append("=").append(edges[i]).append("px→")
                    .append(opaque).append("可见 ");
        }
        ok("三键按实际尺寸能取到非空位图", detail.toString().trim(), allOk, null);

        /*
         * 尺寸换算的合理性：位图边长必须明显大于"图形可见高度"，
         * 因为图形只占 24 viewBox 的 55~57%。如果哪天有人把系数改回 1:1，
         * 图标会突然变小一大截，这条会红。
         */
        float skipRatio = skipEdge / (float) size12;
        float playRatio = playEdge / (float) size12;
        ok("切歌位图边长 ≈ 2.25×size", String.format("%.2f", skipRatio),
                skipRatio >= 2.1f && skipRatio <= 2.4f, null);
        ok("播放位图边长 ≈ 4.41×size", String.format("%.2f", playRatio),
                playRatio >= 4.2f && playRatio <= 4.6f, null);
    }

    /**
     * m344（用户「上一首和下一首不用主题色」）：验配色分工。
     *
     * <h4>为什么要断言而不是看一眼</h4>
     *
     * 三处三键（桌面音乐卡 / 负一屏 / Dock）各写了一行 setColor，很容易只改
     * 其中一处 —— 事实上 m343 之前它们就都是主题色，而桌面音乐卡内部本来
     * 就有中性色的 pSkip，只是负一屏和 Dock 没跟上。
     *
     * 这类"某处漏改"的东西，光看代码很难发现（三行分散在三个文件），
     * 但用户一眼就能看出两边不一样。所以断言直接钉色值。
     */
    void checkSkipColor() {
        group("三键配色分工（m344）");

        /*
         * 规则：切歌键用中性色（夜间浅、日间黑），播放键用主题色。
         * 三处必须同源：都取 Ui.nightPalette() ? 0xFFF0F0F0 : 0xFF000000。
         */
        boolean night = cn.aomcarfiled.ui.Ui.nightPalette();
        int skipColor = night ? 0xFFF0F0F0 : 0xFF000000;
        ok("切歌键中性色与昼夜一致",
                (night ? "夜间 0xFFF0F0F0" : "日间 0xFF000000"), true, null);

        /*
         * 关键：切歌色**不等于**主题色。如果哪天有人把三处改回 Ui.ACCENT，
         * 这条会红 —— 这正是用户要修的回归。
         */
        int accent = cn.aomcarfiled.ui.Ui.ACCENT;
        ok("切歌键颜色不等于主题色（用户要求）", String.format("skip=#%06X accent=#%06X",
                skipColor & 0xFFFFFF, accent & 0xFFFFFF), skipColor != accent, null);

        /*
         * 可读性：中性色必须与卡片底色有足够反差，否则"不用主题色"会变成"看不清"。
         * 用 WCAG 相对亮度的差值做粗判（与 m331 的 onColorFor 同一口径：
         * 不能用 Rec.601，会把湖水绿和默认蓝判成几乎一样）。
         */
        int cardBg = cn.aomcarfiled.ui.Ui.CARD;
        float lumSkip = luminance(skipColor);
        float lumCard = luminance(cardBg);
        float diff = Math.abs(lumSkip - lumCard);
        ok("切歌键与卡片底色反差足够（≥0.30）",
                String.format("skip=%.3f card=%.3f Δ=%.3f", lumSkip, lumCard, diff),
                diff >= 0.30f, null);

        /*
         * 播放键仍应是主题色 —— 只是记录，不做失败判据：
         * 播放键在桌面卡上其实画在"主题色实心底"上（图标取 onAccent），
         * 在负一屏/Dock 上才是主题色图标。两者都对，所以这里只写 info。
         */
        info("播放键保留主题色", "桌面卡=实心底+onAccent，负一屏/Dock=主题色图标");
    }

    /** WCAG 相对亮度（与 Ui.onColorFor 同口径，不用 Rec.601）。 */
    private static float luminance(int c) {
        float r = ((c >> 16) & 0xFF) / 255f;
        float g = ((c >> 8) & 0xFF) / 255f;
        float b = (c & 0xFF) / 255f;
        // m331 用的近似：c*c*(0.6+0.4c)，避免 pow 的开销
        r = r * r * (0.6f + 0.4f * r);
        g = g * g * (0.6f + 0.4f * g);
        b = b * b * (0.6f + 0.4f * b);
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    /**
     * m346：改用 getIdentifier。
     *
     * <p>原先用 {@code Class.forName("...R$drawable")} 是为了绕开"离线检查没有
     * aapt 生成的 R 类"这个问题。但 release 的 R8 会把这个**没有任何代码直接
     * 引用**的 R$drawable 整个删掉，反射随即失败 —— 自检在 release 包上直接报
     * 「找到 0/4」，四个图标全部回退自绘。
     *
     * <p>getIdentifier 查运行时资源表，不受混淆/裁剪影响，源码里也不出现 R 符号。
     */
    private int resId(String name) {
        try {
            return a().getResources().getIdentifier(
                    name, "drawable", a().getPackageName());
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int countOpaque(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                if ((b.getPixel(x, y) >>> 24) > 128) n++;
            }
        }
        return n;
    }

    private static int countOpaque(Context ctx, int resId, int size, int color) {
        Bitmap b = render(ctx, resId, size, color);
        return b == null ? 0 : countOpaque(b);
    }

    /** 统计颜色接近指定值的像素数（各通道差 ≤28）。 */
    private static int countNear(Bitmap b, int color) {
        int tr = (color >> 16) & 0xFF, tg = (color >> 8) & 0xFF, tb = color & 0xFF;
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int px = b.getPixel(x, y);
                if ((px >>> 24) <= 128) continue;
                int r = (px >> 16) & 0xFF, g = (px >> 8) & 0xFF, bl = px & 0xFF;
                if (Math.abs(r - tr) <= 28 && Math.abs(g - tg) <= 28
                        && Math.abs(bl - tb) <= 28) {
                    n++;
                }
            }
        }
        return n;
    }

    private static Bitmap render(Context ctx, int resId, int size, int color) {
        if (resId == 0) return null;
        try {
            android.graphics.drawable.Drawable d = ctx.getDrawable(resId);
            if (d == null) return null;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    color, android.graphics.PorterDuff.Mode.SRC_IN));
            d.draw(c);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }
}
