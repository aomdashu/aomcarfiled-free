package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import cn.aomcarfiled.data.MediaBridge;

/**
 * 跳曲/播放/暂停三键的共享绘制 —— GardenMusicCard（负一屏音乐卡）与
 * DockView（竖屏布局底栏音乐区）共用。
 *
 * <h4>m343（用户「负一屏音乐组件同步」）</h4>
 *
 * 在此之前这里是**另一族视觉**：切歌是「双三角」（两个错位三角），播放三角
 * 放大 1.25 倍。而桌面音乐卡（{@code MediaControls}）是「三角+竖条」|◀ ▶|。
 * 用户要求同步成桌面那套 vector 图形。
 *
 * 现在改为直接吃 m342 那四个 drawable（{@code ic_play/pause/prev/next_rounded}），
 * 与桌面音乐卡完全同源。取不到资源时回退到旧的自绘几何，保证不会空白。
 *
 * <h4>尺寸换算（为什么是这几个系数）</h4>
 *
 * 位图是正方形，但图形只占 24×24 viewBox 的一部分，所以"位图边长"不等于
 * "图形可见高度"。要让视觉大小与改动前一致，得按图形占比反算：
 *
 * <pre>
 *   播放三角  y 5.2~18.8 → 占 13.6/24 = 0.5667
 *   切歌图形  y 5.4~18.6 → 占 13.2/24 = 0.5500
 *
 *   原播放总高 = 2 × size × midScale
 *     → 位图边长 L = 2×size×midScale / 0.5667 ≈ size × 3.53 × midScale
 *   原双三角单高 = 1.24 × size
 *     → 位图边长 L = 1.24×size / 0.5500 ≈ size × 2.25
 * </pre>
 *
 * 切歌图形横向占 13/24，新图标横向约 1.22×size（原来双三角跨 1.44×size），
 * 略窄 —— 但这是形状变了之后必然的结果，旧的双三角本来就更宽。
 *
 * <h4>为什么不能直接画 VectorDrawable</h4>
 *
 * 调用方全是 {@code onDraw} 里的路径（2G 车机红线：绘制期零分配、零 XML 解析）。
 * 所以走 {@link MediaIconCache} 的位图缓存，每帧只是 drawBitmap。
 */
public final class TransportGlyph {

    private TransportGlyph() {}

    /** 播放三角在 24 viewBox 中的纵向占比（5.2~18.8）。 */
    private static final float PLAY_RATIO = 13.6f / 24f;
    /** 切歌图形在 24 viewBox 中的纵向占比（5.4~18.6）。 */
    private static final float SKIP_RATIO = 13.2f / 24f;

    /** 资源名 → id 的缓存（不引用 R 符号，见下方说明）。 */
    private static final java.util.HashMap<String, Integer> RES_IDS =
            new java.util.HashMap<>();

    /** action = MediaBridge.PREV/TOGGLE/NEXT（0/1/2）。 */
    public static void draw(Canvas cv, Path path, int action, boolean playing,
                            float cx, float cy, float size, float midScale,
                            float barCorner, Paint p) {
        // m343：优先用 vector 位图；拿不到就回退下面旧的自绘几何。
        if (drawIcon(cv, action, playing, cx, cy, size, midScale, p)) return;

        // ---- 以下是旧的自绘实现，仅作资源缺失时的兜底 ----
        if (action == MediaBridge.TOGGLE) {
            float midSize = size * midScale;
            if (playing) {
                cv.drawRoundRect(cx - midSize * 0.65f, cy - midSize, cx - midSize * 0.2f,
                        cy + midSize, barCorner, barCorner, p);
                cv.drawRoundRect(cx + midSize * 0.2f, cy - midSize, cx + midSize * 0.65f,
                        cy + midSize, barCorner, barCorner, p);
            } else {
                triangle(cv, path, cx - midSize * 0.12f, cy, midSize, false, p);
            }
            return;
        }
        float direction = action == MediaBridge.PREV ? -1 : 1;
        triangle(cv, path, cx - direction * size * 0.30f, cy, size * 0.62f, direction < 0, p);
        triangle(cv, path, cx + direction * size * 0.52f, cy, size * 0.62f, direction < 0, p);
    }

    /**
     * m343：用 vector 位图画三键。
     *
     * @return true = 已画完；false = 没有资源，调用方走自绘兜底
     */
    private static boolean drawIcon(Canvas cv, int action, boolean playing,
                                    float cx, float cy, float size, float midScale, Paint p) {
        Context ctx = MediaIconCache.context();
        if (ctx == null) return false;

        String name;
        float edge;
        if (action == MediaBridge.TOGGLE) {
            name = playing ? "ic_pause_rounded" : "ic_play_rounded";
            edge = 2f * size * midScale / PLAY_RATIO;
        } else {
            name = action == MediaBridge.PREV ? "ic_prev_rounded" : "ic_next_rounded";
            edge = 1.24f * size / SKIP_RATIO;
        }
        int px = Math.round(edge);
        if (px <= 0) return false;

        int id = resId(name);
        if (id == 0) return false;
        Bitmap bmp = MediaIconCache.get(ctx, id, px, p.getColor());
        if (bmp == null) return false;

        float half = bmp.getWidth() / 2f;
        cv.drawBitmap(bmp, cx - half, cy - half, null);
        return true;
    }

    /**
     * m343：资源名 → id。
     *
     * <p>**必须用 Class.forName 而不是 {@code R.drawable.class}**：离线检查
     * （tools/checks/run.sh）用 javac 直接编译源码，不经过 aapt，没有生成的 R 类；
     * 源码里只要出现 R 符号，那一整套检查就编译失败被静默跳过，套数会悄悄变少。
     * m335/m336/m342 已经因为这个坑吃过三次亏。
     */
    private static int resId(String name) {
        Integer hit = RES_IDS.get(name);
        if (hit != null) return hit;
        /*
         * m346：同 MediaControls —— 不能用 Class.forName("...R$drawable")，
         * release 的 R8 会把没人直接引用的 R$drawable 整个删掉，
         * 反射失败后静默回退旧自绘，图标在正式包里消失。改走 getIdentifier。
         */
        int id = 0;
        Context ctx = MediaIconCache.context();
        try {
            if (ctx != null) {
                id = ctx.getResources()
                        .getIdentifier(name, "drawable", ctx.getPackageName());
            }
        } catch (Throwable ignored) {
            id = 0;
        }
        RES_IDS.put(name, id);
        return id;
    }

    private static void triangle(Canvas cv, Path path, float x, float y, float radius,
                                 boolean left, Paint p) {
        float direction = left ? -1 : 1;
        path.reset();
        path.moveTo(x - direction * radius * 0.55f, y - radius);
        path.lineTo(x + direction * radius * 0.75f, y);
        path.lineTo(x - direction * radius * 0.55f, y + radius);
        path.close();
        cv.drawPath(path, p);
    }
}
