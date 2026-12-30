# -*- coding: utf-8 -*-
"""m92：应用页图标翻页改为双页连续渲染。

用户指令：「应用页图标翻页动画不流畅需要优化」

慢放（animator_duration_scale=10）连拍 20 帧实测（`shots/m92_seq/`）：
  f01-f04 旧页向左滑出并淡出 → f05-f08 整屏只剩壁纸（4 帧空白）→
  f09-f13 新页从**左侧**淡入（左滑翻下一页却从左边进来）→ f14+ 稳定。
空白段约 4/20 帧，折合真实时长 40~50ms；方向与手势相反。

根因：只有一张 grid，翻页被拆成两段串行——
  1. PageMotion.exit()：当前页滑到屏外并 alpha→0；
  2. 结束回调里才换数据，再 enterFrom(dir)：新页从 0.18 屏外、alpha 0 淡入。
两段之间没有任何内容在屏上，且 enterFrom 传的方向与滑出方向相同。

改法：把「移动 View」换成「在 grid 内部并排画两页」——
  - AppGridView 新增 pageOffset / companion：当前页画在 pageOffset，
    邻页画在 pageOffset ± 整屏；View 自身的 translationX 恒为 0，
    两页都在同一块画布内，不会被父容器裁掉。
  - 拖动时两页一起跟手（右侧不再是空壁纸）；
  - 松手后偏移量动画到 ±整屏，终点那一帧邻页正好落在 0 位；
    此时换页数据并把偏移清零，画面完全连续，没有空白段与反向淡入。

红线：三个 Java 文件纯 CRLF 无 BOM；onDraw 不分配（省略文字在 onMeasure 预算）。
"""
import io

BASE = "app/src/main/java/cn/wayecai/leghome/"


def load(p):
    raw = io.open(p, "rb").read()
    assert raw[:3] != b"\xef\xbb\xbf", p + " 带 BOM，停手"
    text = raw.decode("utf-8")
    crlf = text.count("\r\n")
    bare = text.count("\n") - crlf
    assert crlf > 0 and bare == 0, p + " 行尾不纯（裸 LF %d）" % bare
    return text.replace("\r\n", "\n")


def save(p, text):
    io.open(p, "wb").write(
        text.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8"))


# ---------------------------------------------------------------- AppGridView
def patch_grid():
    p = BASE + "ui/AppGridView.java"
    t = load(p)

    # 1) 字段
    old = """    private String[] labels = new String[0];
    private float[] labelWidths = new float[0];"""
    new = """    private String[] labels = new String[0];
    private float[] labelWidths = new float[0];
    /**
     * m92：翻页渲染偏移（px）。0 = 静止；负 = 当前页左移、邻页从右侧跟进。
     * 只改绘制坐标，不动 View 的 translationX —— 两页都在同一块画布内，
     * 不会被父容器裁掉，也就不存在「先滑出、整屏空白、再从屏外淡入」的空档。
     */
    private float pageOffset;
    /** m92：翻页时并排渲染的邻页；null = 单页。只存引用，调用方复用同一 List。 */
    private List<AppRepository.App> companion;
    private String[] companionLabels = new String[0];"""
    assert t.count(old) == 1, "字段锚点未命中"
    t = t.replace(old, new)

    # 2) setApps 复位偏移
    old = """    public void setApps(List<AppRepository.App> list) {
        apps.clear();
        if (list != null) apps.addAll(list);
        pressed = -1;
        requestLayout();
        invalidate();
    }"""
    new = """    public void setApps(List<AppRepository.App> list) {
        apps.clear();
        if (list != null) apps.addAll(list);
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
    }"""
    assert t.count(old) == 1, "setApps 锚点未命中"
    t = t.replace(old, new)

    # 3) onMeasure：labels 抽取 + itemTop/itemCol 按两页较大者铺满
    old = """        labels = new String[apps.size()];
        labelWidths = new float[apps.size()];
        pName.setTextSize(Ui.sp(getContext(), 11) * Math.min(1f, cellH / Ui.dpf(getContext(), 64)));
        for (int i = 0; i < apps.size(); i++) {
            labels[i] = Ui.ellipsize(pName, apps.get(i).label, Math.max(1, cellW - Ui.dpf(getContext(), 14)));
            labelWidths[i] = pName.measureText(labels[i]);
        }

        itemTop.clear();
        itemCol.clear();
        int y = 0;
        int col = 0;
        for (int i = 0; i < apps.size(); i++) {"""
    new = """        pName.setTextSize(Ui.sp(getContext(), 11) * Math.min(1f, cellH / Ui.dpf(getContext(), 64)));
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
        for (int i = 0; i < cells; i++) {"""
    assert t.count(old) == 1, "onMeasure 锚点未命中"
    t = t.replace(old, new)

    # 4) onDraw 整体改成两页并排
    old_draw = t[t.index("    @Override\n    protected void onDraw(Canvas cv) {"):t.index("    /** 命中点 → apps 下标；落在空白上返回 -1。 */")]
    new_draw = """    /** 一页的省略文字；onMeasure 调用，onDraw 只读。 */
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
        // m92：两页共用一个画布。当前页画在 pageOffset，邻页画在 ±整屏处；
        // 收益是翻页全程屏上都有内容，不会再出现「整屏只剩壁纸」的空白段。
        cv.save();
        cv.translate(pageOffset, 0f);
        drawPage(cv, apps, labels, false);
        cv.restore();
        List<AppRepository.App> comp = companion;
        if (comp != null && !comp.isEmpty() && pageOffset != 0f) {
            cv.save();
            cv.translate(pageOffset + (pageOffset < 0 ? getWidth() : -getWidth()), 0f);
            drawPage(cv, comp, companionLabels, true);
            cv.restore();
        }
    }

    /**
     * 画一页。companionPage=true 时是邻页：不画按下底、不走滚动栅格缓存
     * （raster 只覆盖当前页），图标直接 draw —— 翻页只有几百毫秒，不值得
     * 为邻页再造一块位图（2G 红线）。
     */
    private void drawPage(Canvas cv, List<AppRepository.App> list, String[] names,
                          boolean companionPage) {
        if (list.isEmpty()) return;
        Context c = getContext();

        float iconSize = Math.min(Math.min(cellW * .82f, cellH - Ui.dpf(c, 28)), Math.min(cellW * .56f, Ui.dpf(c, 52)) * scale / 100f);
        iconSize = Math.max(1, iconSize);
        float groupHeight = iconSize + pName.getTextSize() + Ui.dpf(c, 8);
        float iconOffset = Math.max(0, (cellH - groupHeight) / 2f);
        float nameBase = iconOffset + iconSize + pName.getTextSize() + Ui.dpf(c, 4);

        // m19→m61：名称恒用亮字（用户拍板统一）——浅色壁纸由暗柔边兜底，
        // 不再有「名称底」两态；与负一屏歌词同一口径。
        pName.setColor(NAME_ON_WALL);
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
                    d.draw(cv);
                }
            }

            if (i < names.length) cv.drawText(names[i], cx, top + nameBase, pName);
        }
    }

"""
    t = t.replace(old_draw, new_draw)
    save(p, t)
    print("AppGridView patched")


# ------------------------------------------------------------ PageMotionPolicy
def patch_policy():
    p = BASE + "data/PageMotionPolicy.java"
    t = load(p)
    old = """    /** 右滑回主页的消失补间：固定时长，淡出是主效果。 */
    public static final int EXIT_FADE_DURATION_MS = 150;"""
    new = """    /** 右滑回主页的消失补间：固定时长，淡出是主效果。 */
    public static final int EXIT_FADE_DURATION_MS = 150;
    /**
     * m92 翻页收尾滑行：整屏距离给满 200ms，按剩余路程等比缩短，60ms 兜底。
     * 与旧口径（滑出 60~120ms + 滑入 120ms 两段串行）总时长相当，但中途不间断。
     */
    public static final int PAGE_SLIDE_MAX_MS = 200;
    public static final int PAGE_SLIDE_MIN_MS = 60;"""
    assert t.count(old) == 1, "policy 常量锚点未命中"
    t = t.replace(old, new)

    old = """    /** fraction 是剩余路程占整屏的比例，已拖过的路程不再重复计时。 */"""
    new = """    /** 翻页收尾时长：remaining 为剩余路程占整屏的比例（1 = 从静止滑满整屏）。 */
    public static int pageSlideDuration(float remaining) {
        if (Float.isNaN(remaining)) return PAGE_SLIDE_MIN_MS;
        float f = Math.max(0f, Math.min(1f, remaining));
        return Math.max(PAGE_SLIDE_MIN_MS, Math.round(PAGE_SLIDE_MAX_MS * f));
    }

    /** fraction 是剩余路程占整屏的比例，已拖过的路程不再重复计时。 */"""
    assert t.count(old) == 1, "policy 方法锚点未命中"
    t = t.replace(old, new)
    save(p, t)
    print("PageMotionPolicy patched")


# ----------------------------------------------------------- AppDrawerActivity
def patch_drawer():
    p = BASE + "AppDrawerActivity.java"
    t = load(p)

    # 1) 字段：gridMotion → pageCompanion / pageSlide
    old = """    private PageMotion gridMotion;"""
    new = """    /** m92：翻页时与当前页并排渲染的邻页数据（复用，不新增位图）。 */
    private final List<AppRepository.App> pageCompanion = new ArrayList<>();
    /** m92：翻页收尾的偏移动画；同一时刻只允许一条。 */
    private android.animation.ValueAnimator pageSlide;"""
    assert t.count(old) == 1, "gridMotion 字段未命中"
    t = t.replace(old, new)

    # 2) 创建处
    old = """        gridMotion = new PageMotion(grid, PageMotion.HORIZONTAL, -1f, null);
        // 翻页跟手不衰减透明度（2026-11-10 流畅度优化）：图标格全程不透明、
        // 只有位移变化；滑出/滑入的淡入淡出由两段式翻页自己控制。
        gridMotion.setDragFade(false);"""
    new = """        // m92：翻页不再平移 grid 视图，改成在 grid 内部并排渲染当前页与邻页
        // （见 AppGridView.pageOffset）。好处是翻页全程屏上都有内容，
        // 「滑出 → 整屏空白 → 反向淡入」的三段观感被一条连续滑行替代。"""
    assert t.count(old) == 1, "gridMotion 创建未命中"
    t = t.replace(old, new)

    # 3) 容量抽取 + 邻页填充
    old = """    private void applyPage() {
        int capacity = pickMode ? Math.max(1, visible.size())
                : Math.max(1, Prefs.appColumns(this) * Prefs.appRows(this));"""
    new = """    /** m92：一页容量（选择模式整张单页，与 applyPage 同口径）。 */
    private int pageCapacity() {
        return pickMode ? Math.max(1, visible.size())
                : Math.max(1, Prefs.appColumns(this) * Prefs.appRows(this));
    }

    /** m92：按页号把邻页数据装进复用列表；页号越界则留空（此时不该发起翻页）。 */
    private void fillCompanion(int page) {
        pageCompanion.clear();
        int capacity = pageCapacity();
        int from = page * capacity;
        int to = Math.min(visible.size(), from + capacity);
        if (from >= 0 && from < to) pageCompanion.addAll(visible.subList(from, to));
    }

    private void applyPage() {
        int capacity = pageCapacity();"""
    assert t.count(old) == 1, "applyPage 锚点未命中"
    t = t.replace(old, new)

    # 4) 松手后的偏移动画 + 终结态
    old = """    private boolean hasNextPage() {
        return pageIndex + 1 < pageCount;
    }"""
    new = """    private boolean hasNextPage() {
        return pageIndex + 1 < pageCount;
    }

    /**
     * m92：把翻页偏移滑到 target（0 = 回位，±整屏 = 完成翻页）。
     *
     * 时长按剩余路程等比给，一整屏 200ms；Decelerate 让尾部收得干净。
     * 取消时先摘监听，避免 cancel 同步回调把 done 也跑一遍（历史坑）。
     */
    private void animatePageOffset(float target, final Runnable done) {
        cancelPageSlide();
        if (grid == null) {
            if (done != null) done.run();
            return;
        }
        final float from = grid.pageOffset();
        if (Math.abs(target - from) < 1f) {
            grid.setPageOffset(target);
            if (done != null) done.run();
            return;
        }
        float width = Math.max(1f, grid.getWidth());
        long duration = PageMotionPolicy.pageSlideDuration(Math.abs(target - from) / width);
        android.animation.ValueAnimator a =
                android.animation.ValueAnimator.ofFloat(from, target);
        a.setDuration(duration);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.3f));
        a.addUpdateListener(animation ->
                grid.setPageOffset((float) animation.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (pageSlide != animation) return;   // 已被新动画接管
                pageSlide = null;
                if (done != null) done.run();
            }
        });
        pageSlide = a;
        a.start();
    }

    private void cancelPageSlide() {
        android.animation.ValueAnimator a = pageSlide;
        pageSlide = null;
        if (a == null) return;
        a.removeAllListeners();
        a.cancel();
    }

    /** 翻页收尾：偏移归零，邻页摘掉（回弹 / 到头阻尼共用）。 */
    private void settlePage() {
        animatePageOffset(0f, new Runnable() {
            @Override public void run() {
                if (grid != null) grid.setCompanion(null);
                pageCompanion.clear();
            }
        });
    }"""
    assert t.count(old) == 1, "hasNextPage 锚点未命中"
    t = t.replace(old, new)

    # 5) finishEdge：回弹改走偏移动画
    old = """    private void finishEdge() {
        edgeDragging = false;
        if (edgeGlow != null) edgeGlow.setAlpha(0);
        if (gridMotion != null) gridMotion.settleBack();
    }"""
    new = """    private void finishEdge() {
        edgeDragging = false;
        if (edgeGlow != null) edgeGlow.setAlpha(0);
        settlePage();
    }"""
    assert t.count(old) == 1, "finishEdge 锚点未命中"
    t = t.replace(old, new)

    # 6) DOWN：接管中的偏移动画先跑到终点，避免半途状态残留
    old = """        if (closing || isFinishing()) return true;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                recyclePageVelocity();"""
    new = """        if (closing || isFinishing()) return true;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // m92：上一段翻页还没滑完时又按下——直接把它推到终点（完成换页），
                // 新手势从稳定态起算；否则偏移停在半屏，下一次拖动会跳。
                if (pageSlide != null) {
                    android.animation.ValueAnimator a = pageSlide;
                    pageSlide = null;
                    a.removeAllListeners();
                    a.end();
                }
                recyclePageVelocity();"""
    assert t.count(old) == 1, "DOWN 锚点未命中"
    t = t.replace(old, new)

    # 7) 首次进入拖动：挂邻页
    old = """                    swipeDir = dx < 0 ? -1 : 1;
                    boolean turn = swipeDir < 0 ? hasNextPage() : pageIndex > 0;
                    pageTurning = turn;
                    edgeDragging = !turn && swipeDir < 0;
                    pageDragging = turn || swipeDir > 0;"""
    new = """                    swipeDir = dx < 0 ? -1 : 1;
                    boolean turn = swipeDir < 0 ? hasNextPage() : pageIndex > 0;
                    pageTurning = turn;
                    edgeDragging = !turn && swipeDir < 0;
                    pageDragging = turn || swipeDir > 0;
                    // m92：翻页一开始就把邻页挂上，拖动时右侧（或左侧）不是空壁纸，
                    // 而是目标页的前半截——这才是「翻页」而不是「整块图标平移」。
                    if (turn) {
                        fillCompanion(pageIndex + (swipeDir < 0 ? 1 : -1));
                        grid.setCompanion(pageCompanion);
                    }"""
    assert t.count(old) == 1, "拖动判定锚点未命中"
    t = t.replace(old, new)

    # 8) edge 拖动：改偏移
    old = """                        float pull = PageMotionPolicy.edgePull(Math.abs(dx), density);
                        if (gridMotion != null) gridMotion.drag(-pull, 0f);"""
    new = """                        float pull = PageMotionPolicy.edgePull(Math.abs(dx), density);
                        grid.setPageOffset(-pull);"""
    assert t.count(old) == 1, "edge 拖动锚点未命中"
    t = t.replace(old, new)

    # 9) 拖动中 swipeBlocked：回弹
    old = """                        if (pageFullDrag) {
                            animateAppExitBack();
                        } else if (gridMotion != null) gridMotion.settleBack();"""
    new = """                        if (pageFullDrag) {
                            animateAppExitBack();
                        } else {
                            settlePage();
                        }"""
    assert t.count(old) == 1, "拖动取消锚点未命中"
    t = t.replace(old, new)

    # 10) pageTurning 拖动：改偏移
    old = """                    } else if (gridMotion != null) gridMotion.drag(dx, 0f);
                    return true;"""
    new = """                    } else {
                        grid.setPageOffset(PageMotionPolicy.clamp(dx,
                                Math.max(1, grid.getWidth())));
                    }
                    return true;"""
    assert t.count(old) == 1, "翻页拖动锚点未命中"
    t = t.replace(old, new)

    # 11) UP 达标：连续滑到整屏 → 换页 → 复位
    old = """                    if (pageTurning) {
                        /*
                         * 两段式翻页（2026-11-10 流畅度优化）：旧页沿手势滑出并
                         * 淡出（exit 的完成回调里解锁 exiting），回调内换页数据、
                         * 新页从另一侧 0.18 屏反向滑入淡入——替代
                         * 「瞬间换数据 + 原位回弹」的顿挫。
                         */
                        final int dir = swipeDir;
                        final int target = pageIndex + (dir < 0 ? 1 : -1);
                        if (gridMotion != null) {
                            gridMotion.exit(dir < 0 ? -1f : 1f, new Runnable() {
                                @Override public void run() {
                                    if (isFinishing() || isDestroyed()) return;
                                    pageIndex = target;
                                    applyPage();
                                    gridMotion.enterFrom(dir);
                                }
                            });
                        } else {
                            pageIndex = target;
                            applyPage();
                        }
                    } else {"""
    new = """                    if (pageTurning) {
                        /*
                         * m92 连续翻页：偏移滑到 ±整屏，终点那一帧邻页正好落在 0 位，
                         * 此刻换数据并清零偏移 —— 新旧两页在画面上完全重合，没有空白段。
                         * 起点/方向都由手势决定，不再有「从反方向淡入」。
                         */
                        final int dir = swipeDir;
                        final int target = pageIndex + (dir < 0 ? 1 : -1);
                        animatePageOffset(dir < 0 ? -width : width, new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                pageIndex = target;
                                applyPage();          // 内部清零偏移
                                if (grid != null) grid.setCompanion(null);
                                pageCompanion.clear();
                            }
                        });
                    } else {"""
    assert t.count(old) == 1, "UP 翻页锚点未命中"
    t = t.replace(old, new)

    # 12) UP 未达标 / 其余回弹
    old = """                } else if (pageFullDrag) {
                    animateAppExitBack();
                } else if (gridMotion != null) gridMotion.settleBack();
                return true;"""
    new = """                } else if (pageFullDrag) {
                    animateAppExitBack();
                } else {
                    settlePage();
                }
                return true;"""
    assert t.count(old) == 1, "UP 回弹锚点未命中"
    t = t.replace(old, new)

    # 13) 清理处
    t = t.replace("""        if (gridMotion != null) gridMotion.cancel();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.finish();""", """        cancelPageSlide();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.finish();""")
    t = t.replace("""        if (pageMotion != null) pageMotion.cancel();
        if (gridMotion != null) gridMotion.cancel();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.onDestroy();""", """        if (pageMotion != null) pageMotion.cancel();
        cancelPageSlide();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.onDestroy();""")

    assert "gridMotion" not in t, "还有 gridMotion 残留"
    save(p, t)
    print("AppDrawerActivity patched")


# ---------------------------------------------------------------- SelfCheck
def patch_selfcheck():
    p = BASE + "SelfCheckActivity.java"
    t = load(p)
    anchor = """        String src;"""
    assert t.count(anchor) == 1, "SelfCheck 锚点未命中"
    add = """        ok("翻页滑行时长（满屏 / 半步 / 静止）",
                cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(1f) + " / "
                        + cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(.5f) + " / "
                        + cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(0f) + " ms",
                cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(1f) == 200
                        && cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(.5f) == 100
                        && cn.wayecai.leghome.data.PageMotionPolicy.pageSlideDuration(0f) == 60, null);

        cn.wayecai.leghome.ui.AppGridView pg =
                new cn.wayecai.leghome.ui.AppGridView(this);
        pg.setPageOffset(-120f);
        float back = pg.pageOffset();
        pg.setPageOffset(0f);
        ok("翻页偏移可设可读且能归零",
                "设 -120 → " + back + " → " + pg.pageOffset(),
                back == -120f && pg.pageOffset() == 0f, null);

"""
    t = t.replace(anchor, add + anchor)
    save(p, t)
    print("SelfCheck patched")


if __name__ == "__main__":
    patch_grid()
    patch_policy()
    patch_drawer()
    patch_selfcheck()
    print("done")
