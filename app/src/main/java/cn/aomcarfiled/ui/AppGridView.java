package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Bitmap;
import android.graphics.RectF;
import cn.aomcarfiled.data.Prefs;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.AppRepository;

/**
 * 应用网格（4–7 列，纯列表，无分组）。
 *
 * 全自绘而不是每个应用一个子 View：一屏 60 个应用就是 60 个 View，
 * 滚动时 measure/layout 的开销在低端车机上很直观。自绘只有一次 onDraw。
 *
 * 不做字母分组：目标机（哈弗 H6 老车机）只有 2G 内存，抽屉按拼音序平铺
 * 已经够找；分组要为每个应用额外算排序键、多维护三层间接列表，收益配不上
 * 代价。搜索框过滤时走同一条渲染路。
 *
 * 长按用 Handler 定时判定（标准长按时长），不用 GestureDetector —— 省一个对象，
 * 而且这里的触摸逻辑本来就简单。
 */
public class AppGridView extends View {

    public interface Callback {
        void onOpen(AppRepository.App app);

        void onLongPress(AppRepository.App app);
    }

    private static final int MIN_COLS = 4;
    private static final int MAX_COLS = 7;
    private static final int MIN_CELL_W_DP = 110;
    private static final int CELL_H_DP = 86;

    private final List<AppRepository.App> apps = new ArrayList<>();
    /** 每个应用顶边 y（onMeasure 时算好，onDraw/hitTest 共用）。 */
    private final List<Integer> itemTop = new ArrayList<>();
    /** 每个应用的网格列号（onMeasure 时算好）。 */
    private final List<Integer> itemCol = new ArrayList<>();

    private final Paint pName;
    private final Paint pHi;
    private final int slop;
    private final int longPressMs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean custom;
    private int viewportHeight;
    private int configuredCols = 5, configuredRows = 3, scale = 100;
    /** 壁纸上的图标名固定用这个亮色（不吃昼夜），暗柔边由 pName 的 shadowLayer 提供。 */
    private static final int NAME_ON_WALL = 0xFFF0F0F0;
    /** m518：从设置页选的实色底时图标名跟随主题（日间黑/夜间白），否则白字压浅底看不见。 */
    private boolean onWallpaper = true;
    private String[] labels = new String[0];
    private float[] labelWidths = new float[0];
    /**
     * m92：翻页渲染偏移（px）。0 = 静止；负 = 当前页左移、邻页从右侧跟进。
     * 只改绘制坐标，不动 View 的 translationX —— 两页都在同一块画布内，
     * 不会被父容器裁掉，也就不存在「先滑出、整屏空白、再从屏外淡入」的空档。
     */
    private float pageOffset;
    /** m92：翻页时并排渲染的邻页；null = 单页。只存引用，调用方复用同一 List。 */
    private List<AppRepository.App> companion;
    private String[] companionLabels = new String[0];
    private final Paint pBitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Rect clip = new android.graphics.Rect();
    private final RectF iconRect = new RectF();
    // 只为当前可见行保留一块图集；同一帧先画完图集再提交，避免硬件记录引用最后一个图案。
    private int rasterPx;
    private final android.graphics.Rect rasterSource = new android.graphics.Rect();
    private android.view.ViewTreeObserver scrollObserver;
    private final android.view.ViewTreeObserver.OnScrollChangedListener scrollListener = () -> {
        if (this.raster != null) invalidate();
    };
    private Bitmap raster;
    private Canvas rasterCanvas;
    private int cols = MIN_COLS;
    private int cellW;
    private int cellH;
    private int totalH;
    private int pressed = -1;
    private float downX;
    private float downY;
    private boolean longFired;
    private Callback callback;

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            int i = pressed;
            if (i >= 0 && i < apps.size()) {
                longFired = true;
                if (callback != null) callback.onLongPress(apps.get(i));
            }
        }
    };

    public AppGridView(Context c) {
        super(c);
        // m19：应用页没有卡片承托，图标名直接压在壁纸上。原来吃 Ui.TEXT_DIM 跟着
        // 昼夜翻转，日间是 #555555 —— 默认壁纸换成深蓝夜空后这类深灰字几乎隐形。
        // 壁纸上的图形一律固定亮色，再补暗柔边兜住浅色壁纸（同 GardenView 歌词）。
        pName = Ui.paint(c, 11, NAME_ON_WALL, 1);
        pName.setTextAlign(Paint.Align.CENTER);
        pName.setShadowLayer(Ui.dpf(c, 0.9f), 0, Ui.dpf(c, 1.6f), 0x8A000000);
        pHi = new Paint(Paint.ANTI_ALIAS_FLAG);
        pHi.setColor(Ui.alpha(Ui.TEXT, 0.07f));
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        longPressMs = ViewConfiguration.getLongPressTimeout();
    }

    public void configure(boolean custom, int viewportHeight) {
        this.custom = custom;
        this.viewportHeight = viewportHeight;
        configuredCols = custom ? Prefs.appColumns(getContext()) : 0;
        configuredRows = custom ? Prefs.appRows(getContext()) : 0;
        scale = custom ? Prefs.appIconScale(getContext()) : 100;
        int px = custom ? Prefs.appIconPx(getContext()) : 0;
        rasterPx = px;
        int rasterW = px * configuredCols;
        int rasterH = px * (configuredRows + 2);
        if (raster != null && (raster.getWidth() != rasterW || raster.getHeight() != rasterH)) {
            rasterCanvas.setBitmap(null);
            raster.recycle(); raster = null; rasterCanvas = null;
        }
        if (px > 0 && raster == null) {
            raster = Bitmap.createBitmap(rasterW, rasterH, Bitmap.Config.ARGB_8888);
            rasterCanvas = new Canvas(raster);
        }
        requestLayout(); invalidate();
    }

    public void setCallback(Callback cb) {
        this.callback = cb;
    }

    /** m518：实色底（如从设置页进的选择页）下名称改用主题文字色，壁纸模式保持固定亮色+暗柔边。 */
    public void setOnWallpaper(boolean on) {
        if (onWallpaper == on) return;
        onWallpaper = on;
        if (on) {
            pName.setShadowLayer(Ui.dpf(getContext(), 0.9f), 0, Ui.dpf(getContext(), 1.6f), 0x8A000000);
        } else {
            pName.clearShadowLayer();
        }
        invalidate();
    }

    public void setApps(List<AppRepository.App> list) {
        setPage(list, null);
    }

    /**
     * m96：换页数据 + 摘邻页一次做完，只走一次 measure。
     *
     * 落位那一帧原来是 setApps + setCompanion(null) 两次 requestLayout，
     * 每次都重建行高表与省略文字——正好压在动画收尾那一帧上。
     */
    public void setPage(List<AppRepository.App> list, List<AppRepository.App> next) {
        apps.clear();
        if (list != null) apps.addAll(list);
        companion = next;
        companionLabels = new String[0];
        pressed = -1;
        // m92：换页数据即代表画面已到终点，偏移必须归零，否则新页会被画到屏外。
        pageOffset = 0f;
        requestLayout();
        invalidate();
    }

    /**
     * m92：翻页跟手/收尾偏移。负值 = 看下一页（当前页左移），正值 = 看上一页。
     * 只触发重绘，不 requestLayout —— 拖动期间每帧都会调用，不能带布局开销。
     */
    public void setPageOffset(float dx) {
        if (pageOffset == dx) return;
        pageOffset = dx;
        invalidate();
    }

    public float pageOffset() {
        return pageOffset;
    }

    /** m92：挂上/摘下邻页。传 null 收起；文字省略在 onMeasure 里算，onDraw 不分配。 */
    public void setCompanion(List<AppRepository.App> list) {
        companion = list;
        companionLabels = new String[0];
        requestLayout();
        invalidate();
    }

    public int count() {
        return apps.size();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        // 列数跟着宽度走：853dp 宽的车机用 4 列会让每格宽到 213dp，
        // 图标缩在中间一小块，看起来像没加载完。7 列才接近手机桌面的密度。
        int minCell = Ui.dp(getContext(), MIN_CELL_W_DP);
        cols = custom ? configuredCols : Math.max(MIN_COLS, Math.min(MAX_COLS, minCell > 0 ? w / minCell : MIN_COLS));
        cellW = w / cols;
        cellH = custom && viewportHeight > 0 ? Math.max(1, viewportHeight / configuredRows) : Ui.dp(getContext(), CELL_H_DP);
        pName.setTextSize(Ui.sp(getContext(), 11) * Math.min(1f, cellH / Ui.dpf(getContext(), 64)));
        labels = buildLabels(apps);
        labelWidths = new float[apps.size()];
        for (int i = 0; i < apps.size() && i < labels.length; i++) {
            labelWidths[i] = pName.measureText(labels[i]);
        }
        companionLabels = companion == null ? new String[0] : buildLabels(companion);

        itemTop.clear();
        itemCol.clear();
        int y = 0;
        int col = 0;
        // m92：几何要按两页里较长的那页铺，否则「从满页回到半页」时邻页会取到越界行。
        int cells = Math.max(apps.size(), companion == null ? 0 : companion.size());
        for (int i = 0; i < cells; i++) {
            if (col == 0) {
                itemTop.add(y);
                y += cellH;   // 行高在这一行的第一个 app 处结算
            } else {
                itemTop.add(itemTop.get(itemTop.size() - 1));
            }
            itemCol.add(col);
            col++;
            if (col >= cols) col = 0;
        }
        totalH = Math.max(y, 1);
        setMeasuredDimension(w, totalH);
    }

    /** 一页的省略文字；onMeasure 调用，onDraw 只读。 */
    private String[] buildLabels(List<AppRepository.App> list) {
        String[] out = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            out[i] = Ui.ellipsize(pName, list.get(i).label,
                    Math.max(1, cellW - Ui.dpf(getContext(), 14)));
        }
        return out;
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (cellW <= 0) return;
        cv.getClipBounds(clip);
        /*
         * m102（用户：「第一页划到第二页和第二页划到第一页，图标使用缓入缓出
         * 动画」）：翻页全程图标与名称做交叉淡化 —— 离场页 1→0、进场页 0→1，
         * 进度用 PageMotionPolicy.easeInOut（smoothstep）映射：起步缓、中段快、
         * 收尾缓，跟手段与收尾动画两段天然连续。alpha 只乘在图标位图 / 名称
         * paint 上，零分配、不 saveLayer；静止时 pageOffset==0，两页 alpha 恒为
     * 1，与 m96 的稳态逐像素一致。
     *
     * m104（仿氢桌面手感）：淡化机制原样保留，只把进度改成 fadeProgress(pr)
     * —— 前 18% 行程保持满清晰（氢桌面那种整排平移的观感），之后才在剩余
     * 行程里走缓入缓出；配合收尾 230ms/Decelerate(1.6) 收得短促利落。
     */
        float pw = Math.max(1f, getWidth());
        float pr = Math.min(1f, Math.abs(pageOffset) / pw);
        float ease = cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(pr);
        // m92：两页共用一个画布。当前页画在 pageOffset，邻页画在 ±整屏处；
        // 收益是翻页全程屏上都有内容，不会再出现「整屏只剩壁纸」的空白段。
        cv.save();
        cv.translate(pageOffset, 0f);
        drawPage(cv, apps, labels, false, pageOffset, 1f - ease);
        cv.restore();
        List<AppRepository.App> comp = companion;
        if (comp != null && !comp.isEmpty() && pageOffset != 0f) {
            // m105：落位口径与收尾目标共用同一个纯函数，杜绝宽度再次分叉。
            float shift = cn.aomcarfiled.data.PageMotionPolicy
                    .companionLanding(pageOffset, getWidth());
            cv.save();
            cv.translate(shift, 0f);
            drawPage(cv, comp, companionLabels, true, shift, ease);
            cv.restore();
        }
    }

    /**
     * 画一页。companionPage=true 时是邻页：不画按下底、不走滚动栅格缓存
     * （raster 只覆盖当前页），图标直接 draw —— 翻页只有几百毫秒，不值得
     * 为邻页再造一块位图（2G 红线）。
     */
    private void drawPage(Canvas cv, List<AppRepository.App> list, String[] names,
                          boolean companionPage, float shift, float alpha) {
        if (list.isEmpty()) return;
        Context c = getContext();

        float iconSize = Math.min(Math.min(cellW * .82f, cellH - Ui.dpf(c, 28)), Math.min(cellW * .56f, Ui.dpf(c, 52)) * scale / 100f);
        iconSize = Math.max(1, iconSize);
        float groupHeight = iconSize + pName.getTextSize() + Ui.dpf(c, 8);
        float iconOffset = Math.max(0, (cellH - groupHeight) / 2f);
        float nameBase = iconOffset + iconSize + pName.getTextSize() + Ui.dpf(c, 4);

        // m19→m61：名称恒用亮字（用户拍板统一）——浅色壁纸由暗柔边兜底，
        // 不再有「名称底」两态；与负一屏歌词同一口径。
        pName.setColor(onWallpaper ? NAME_ON_WALL : Ui.TEXT);
        /*
         * m102：整页 alpha。当前页图标走 raster 位图 → pBitmap 的 alpha；
         * 邻页图标直画（无位图缓存，2G 红线），用 Drawable.setAlpha 逐个给、
         * 画完立刻恢复 255；名称统一走 pName。alpha==1（静止）完全不进分支，
         * 与 m96 稳态零差异。
         */
        int level = 255;
        if (alpha < 1f) {
            level = Math.round(255f * Math.max(0f, alpha));
            if (!companionPage && raster != null) pBitmap.setAlpha(level);
            pName.setAlpha(level);
        }
        int first = 0, last = list.size();
        if (!companionPage && raster != null) {
            // 硬件Canvas可能给出整个长View的裁剪区，必须从滚动容器取得真正可见行。
            int scrollY = 0;
            int visibleHeight = viewportHeight;
            if (getParent() instanceof android.widget.ScrollView) {
                android.widget.ScrollView scroll = (android.widget.ScrollView) getParent();
                scrollY = scroll.getScrollY();
                visibleHeight = scroll.getHeight();
            }
            int firstRow = Math.max(0, scrollY / Math.max(1, cellH));
            first = Math.min(list.size(), firstRow * cols);
            int visibleRows = Math.max(1, (visibleHeight + cellH - 1) / Math.max(1, cellH) + 1);
            last = Math.min(list.size(), first + Math.min(configuredRows + 2, visibleRows) * cols);
            raster.eraseColor(0);
            for (int i = first; i < last; i++) {
                Drawable d = list.get(i).icon;
                if (d == null) continue;
                int slot = i - first;
                int x = slot % cols * rasterPx, y = slot / cols * rasterPx;
                d.setBounds(x, y, x + rasterPx, y + rasterPx);
                d.draw(rasterCanvas);
            }
        }
        for (int i = first; i < last; i++) {
            // 数据刚换、measure 还没跑完时几何表可能比列表短，跳过这一帧的空位。
            if (i >= itemTop.size() || i >= itemCol.size()) continue;
            AppRepository.App app = list.get(i);
            int top = itemTop.get(i);
            int col = itemCol.get(i);
            float cx = cellW * col + cellW / 2f;
            if (top + cellH < clip.top || top > clip.bottom) continue;
            // m96：邻页只画屏上真看得见的那几列。翻页时另一页可能整排都在屏外，
            // 原来一律 d.draw()，弱机上每帧白画十几个自适应图标。
            if (companionPage && (cx + shift + iconSize * 0.5f < clip.left
                    || cx + shift - iconSize * 0.5f > clip.right)) continue;
            float iconTop = top + iconOffset;

            if (!companionPage && i == pressed) {
                float r = iconSize * 0.78f;
                cv.drawRoundRect(cx - r, iconTop - r * 0.35f, cx + r, iconTop + iconSize + r * 0.35f,
                        Ui.dpf(c, 16), Ui.dpf(c, 16), pHi);
            }

            Drawable d = app.icon;
            if (d != null) {
                int l = Math.round(cx - iconSize / 2f);
                int t = Math.round(iconTop);
                if (!companionPage && raster != null) {
                    int slot = i - first;
                    int x = slot % cols * rasterPx, y = slot / cols * rasterPx;
                    rasterSource.set(x, y, x + rasterPx, y + rasterPx);
                    iconRect.set(l, t, l + iconSize, t + iconSize);
                    cv.drawBitmap(raster, rasterSource, iconRect, pBitmap);
                } else {
                    d.setBounds(l, t, l + Math.round(iconSize), t + Math.round(iconSize));
                    // m102：直画路径（邻页，或当前页无 raster 时）按整页 alpha 淡化
                    if (level < 255) {
                        d.setAlpha(level);
                        d.draw(cv);
                        d.setAlpha(255);
                    } else {
                        d.draw(cv);
                    }
                }
            }

            if (i < names.length) cv.drawText(names[i], cx, top + nameBase, pName);
        }
        if (alpha < 1f) {
            if (!companionPage && raster != null) pBitmap.setAlpha(255);
            pName.setAlpha(255);
        }
    }

    /** 命中点 → apps 下标；落在空白上返回 -1。 */
    private int hitTest(float x, float y) {
        if (cellW <= 0 || x < 0 || x >= getWidth() || y < 0) return -1;
        for (int i = apps.size() - 1; i >= 0; i--) {
            int rowTop = itemTop.get(i);
            if (y < rowTop) continue;
            if (y - rowTop >= cellH) return -1;
            int col = itemCol.get(i);
            int hitCol = (int) (x / cellW);
            if (hitCol != col) {
                // x 落在同行其它列：同行第一个 app = i - col，目标列 = 起点 + hitCol
                int j = i - col + hitCol;
                if (j < 0 || j >= apps.size() || itemCol.get(j) != hitCol) return -1;
                return j;
            }
            return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                longFired = false;
                pressed = hitTest(downX, downY);
                if (pressed < 0) {
                    // 空白处按下：不消费，交给 ScrollView 滚动
                    return false;
                }
                handler.postDelayed(longPress, longPressMs);
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop) {
                    handler.removeCallbacks(longPress);
                    if (pressed >= 0) {
                        pressed = -1;
                        invalidate();
                    }
                    // 拖动交给父容器滚动
                    return false;
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPress);
                int i = hitTest(e.getX(), e.getY());
                int old = pressed;
                pressed = -1;
                invalidate();
                if (!longFired && i >= 0 && i == old && callback != null) {
                    callback.onOpen(apps.get(i));
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                pressed = -1;
                invalidate();
                return true;

            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scrollObserver = getViewTreeObserver();
        scrollObserver.addOnScrollChangedListener(scrollListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (scrollObserver != null && scrollObserver.isAlive()) scrollObserver.removeOnScrollChangedListener(scrollListener);
        scrollObserver = null;
        handler.removeCallbacks(longPress);
        super.onDetachedFromWindow();
    }
}
