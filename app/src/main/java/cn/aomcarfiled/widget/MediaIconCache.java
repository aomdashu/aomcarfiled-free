package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;

import java.util.HashMap;

/**
 * m342：媒体三键图标的矢量渲染缓存。
 *
 * <h4>为什么要有这个类</h4>
 *
 * 用户给的三个图标（播放三角 / 暂停两竖条 / 切歌挡线+三角）是 vector 资源。
 * 但 {@code MediaControls} 是自绘 View，每帧在 {@code onDraw} 里走 Canvas ——
 * 既不能在 onDraw 里 inflate VectorDrawable（每帧解析 XML 会卡死 2G 车机），
 * 也不能直接 draw 一个未按目标尺寸渲染的 VectorDrawable（会重复栅格化）。
 *
 * 所以这里做一层**按 (资源, 尺寸, 颜色) 三元组缓存的位图**：
 * 每个组合只渲染一次，之后每帧只是 {@code drawBitmap}，零解析、零分配。
 *
 * <h4>为什么用 PorterDuffColorFilter 着色而不是换资源</h4>
 *
 * 图标在三种状态下颜色不同（正常 / 暗 / 禁用），另外播放键上的图标颜色还要跟着
 * 主题色自动在黑与白之间选（详见 Ui.onColorFor）。如果为每种颜色准备一份 vector，
 * 资源会爆炸；用 ColorFilter 在渲染时染色，一份资源就够。
 *
 * <h4>容量与释放</h4>
 *
 * 组合数量有限：4 个图标 × 2~3 档尺寸 × 3 种颜色 ≈ 二三十张，全是小图（≤64px）。
 * 换主题时颜色变了会新增条目，所以设了上限，超了就整体清空重建 —— 这比维护
 * LRU 简单，且换主题本来就是低频事件。
 */
public final class MediaIconCache {

    private static final int MAX_ENTRIES = 40;

    /** key = 资源名 + 尺寸 + 颜色，值 = 已渲染好的位图。 */
    private static final HashMap<String, Bitmap> CACHE = new HashMap<>();

    /** 复用的临时 Canvas 与 Paint，避免每次渲染都 new。 */
    private static Canvas tmpCanvas;
    private static final Paint TINT = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * m343：给静态绘制工具（{@link TransportGlyph}）用的 Context。
     *
     * <p>**只存 Application 级 Context**：TransportGlyph 是纯静态工具，
     * 调用方（负一屏、Dock）不传 Context。如果这里存 Activity，页面一销毁就泄漏。
     * 用 {@code getApplicationContext()} 就没有这个风险 —— 拿 drawable 资源本身
     * 也不需要 Activity 的能力。
     */
    private static Context appCtx;

    private MediaIconCache() { }

    /** m343：登记一个 Context（内部只保留 Application 级引用）。 */
    public static void attach(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        appCtx = app != null ? app : ctx;
    }

    /** m343：静态工具取 Context；未登记过则返回 null（调用方走自绘兜底）。 */
    public static Context context() {
        return appCtx;
    }

    /**
     * 取一张渲染好的图标位图。
     *
     * @param resId  drawable 资源（ic_play_rounded 等）
     * @param sizePx 目标边长（正方形）
     * @param color  着色，ARGB
     * @return 位图；资源缺失或尺寸非法时返回 null（调用方需兜底）
     */
    public static Bitmap get(Context ctx, int resId, int sizePx, int color) {
        if (sizePx <= 0) return null;
        String key = resId + ":" + sizePx + ":" + color;
        Bitmap hit = CACHE.get(key);
        if (hit != null && !hit.isRecycled()) return hit;

        Drawable d;
        try {
            d = ctx.getDrawable(resId);
        } catch (Exception e) {
            return null;    // 资源不存在：让调用方走自绘兜底
        }
        if (d == null) return null;

        // 超过上限就整体清空：换主题是低频事件，简单清空比 LRU 更好维护。
        if (CACHE.size() >= MAX_ENTRIES) {
            for (Bitmap b : CACHE.values()) {
                if (b != null && !b.isRecycled()) b.recycle();
            }
            CACHE.clear();
        }

        Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return null;    // 2G 机可能真的分配不出来，交给兜底
        }

        if (tmpCanvas == null) tmpCanvas = new Canvas();
        tmpCanvas.setBitmap(bmp);
        // 先按目标尺寸设置 bounds，VectorDrawable 才会按目标像素栅格化
        d.setBounds(0, 0, sizePx, sizePx);
        // 用 ColorFilter 把 vector 里的 #FFFFFF 染成目标色
        TINT.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        d.setColorFilter(TINT.getColorFilter());
        d.draw(tmpCanvas);
        tmpCanvas.setBitmap(null);

        CACHE.put(key, bmp);
        return bmp;
    }

    /**
     * 换主题时调用：颜色体系变了，旧位图全部作废。
     *
     * <p>不在这里 recycle 是安全的 —— 位图可能正被某一帧的 Canvas 引用。
     * 直接丢弃引用交给 GC，与项目里 {@code WallpaperController.releaseBitmap}
     * 的口径一致（m52 那次 recycle 导致过 DecorView 崩）。
     */
    public static void invalidate() {
        CACHE.clear();
        tmpCanvas = null;
    }
}
