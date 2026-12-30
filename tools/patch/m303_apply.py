# -*- coding: utf-8 -*-
"""
m303（2026-11-30）：导航卡与时间卡之间加一条可拖白条，拖动改两者高度比例。

用户：「导航卡片和时间卡片直接没有小白条可以调整布局」。

现状（m250 起）：导航卡高度恒为 NAV_STD_DP=96dp，它与宿主时间卡之间那条缝
被 SlotGrid 主动丢弃（理由：宿主上沿被导航卡切走，那条缝会横穿导航卡，
拖它等于拖一张被盖住的卡）。于是用户没有任何入口调整两者比例。

这次不是把那条旧缝放回去（它仍然横穿导航卡、语义错乱），而是**新增一条专用
白条**：位置在导航卡下沿、时间卡上沿之间那条真正的视觉缝上，语义是
「导航卡占主体高度的多少比例」。

三部分：
  1. Prefs 新增 nav_ratio（默认 0.34，对应 96dp / 282dp 的现有观感）
  2. NavigationLayoutPolicy 按比例算导航卡高度（仍夹在最小/最大值之间）
  3. LayoutPreset 在导航卡下沿生成一条专用 Grip（index = NAV_GRIP_INDEX 哨兵）
     SlotGrid 里按哨兵分流：不走行列权重，直接改 nav_ratio

跑法：python tools/patch/m303_apply.py
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"
EDITS = []


def add(path, why, old, new):
    EDITS.append((path, why, old, new))


# ============================================================ 1) Prefs：nav_ratio
PREFS = r"app\src\main\java\cn\wayecai\leghome\data\Prefs.java"

add(PREFS, "新增 nav_ratio 键与读写",
    u'''    public static void resetRatio(Context c) {
        sp(c).edit().putFloat(keyOf(c, KEY_RATIO), DEFAULT_RATIO).apply();
    }''',
    u'''    public static void resetRatio(Context c) {
        sp(c).edit().putFloat(keyOf(c, KEY_RATIO), DEFAULT_RATIO).apply();
    }

    // ================= m303：导航卡占宿主的高度比例 =================

    /**
     * 导航卡在「导航卡 + 时间卡」这块竖向空间里占的比例（0.20 ~ 0.60）。
     *
     * <h4>为什么是这个默认值</h4>
     *
     * 旧版导航卡固定 96dp、宿主那格在 720p 上约 282dp 高 —— 96/282 ≈ 0.34，
     * 所以默认取 0.34，升级后**画面与旧版一致**，不是"新功能顺带改了观感"。
     *
     * <h4>为什么存比例而不是存 dp</h4>
     *
     * 同一套配置要跨版式、跨屏用：split 右栏、dash 通高列、portrait 双卡行，
     * 宿主那格高度差一倍以上。存 dp 会让"在 split 上刚好的 96dp"到了 dashboard
     * 变成一条缝；存比例才是同一种观感。
     */
    public static final float NAV_RATIO_DEFAULT = 0.34f;
    public static final float NAV_RATIO_MIN = 0.20f;
    public static final float NAV_RATIO_MAX = 0.60f;
    private static final String KEY_NAV_RATIO = "nav_ratio";

    public static float navRatio(Context c) {
        float v = sp(c).getFloat(KEY_NAV_RATIO, NAV_RATIO_DEFAULT);
        if (Float.isNaN(v) || v < NAV_RATIO_MIN) return NAV_RATIO_DEFAULT;
        return Math.min(NAV_RATIO_MAX, v);
    }

    public static void setNavRatio(Context c, float r) {
        if (Float.isNaN(r)) return;
        sp(c).edit().putFloat(KEY_NAV_RATIO,
                Math.max(NAV_RATIO_MIN, Math.min(NAV_RATIO_MAX, r))).apply();
    }''')

# ============================================================ 2) NavigationLayoutPolicy：比例驱动高度
NAV = r"app\src\main\java\cn\wayecai\leghome\data\NavigationLayoutPolicy.java"

add(NAV, "compute 增加 navRatio 参数并按比例定高",
    u'''    /** 标准档：三段式完整版（箭头/距离/路名 + 车道条/道路胶囊 + 时间/ETA）。 */
    public static final float NAV_STD_DP = 96f;
    /** 紧凑档：只留「转向图标 + 转向距离 + 关键道路」，中段整条收起。 */
    public static final float NAV_COMPACT_DP = 68f;''',
    u'''    /** 导航卡**默认**高度（= 比例 0.34 × 典型宿主高 282dp）。只在取不到比例时兜底。 */
    public static final float NAV_STD_DP = 96f;
    /** 导航卡**最小**高度：再矮三行文字与读秒圈就挤成一团，没有信息价值。 */
    public static final float NAV_COMPACT_DP = 68f;
    /**
     * m303：白条专用 grip 的哨兵 index。
     *
     * 既有约定：-1 = 竖屏主分隔（比例）、>=0 = 行列缝（权重）。导航卡这条白条
     * 既不是主分隔也不是行列缝，用一个负哨兵把它分流出去。
     */
    public static final int NAV_GRIP_INDEX = -2;''')

add(NAV, "compute 签名加 navRatio 并改高度来源",
    u'''    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, Result out) {
        out.clear();
        if (slots == null || slots.isEmpty() || density <= 0f) return out;''',
    u'''    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, Result out) {
        return compute(presetId, ids, slots, mapRect, density, -1f, out);
    }

    /**
     * @param navRatio 导航卡占宿主高度的比例；&lt;=0 表示用默认档（NAV_STD_DP）
     */
    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, float navRatio, Result out) {
        out.clear();
        if (slots == null || slots.isEmpty() || density <= 0f) return out;''')

add(NAV, "高度按比例算，仍夹在最小档与「宿主上限」之间",
    u'''        float room = r.height() - hostFloorPx(ids, host, density) - gapPx;
        if (room >= stdPx) {
            out.compact = false;
        } else if (room >= compactPx) {
            out.compact = true;
        } else {
            // 装不下最小档：整张不显示，绝不外溢到地图/别的卡上。
            out.visible = false;
            return out;
        }
        int navH = Math.round(out.compact ? compactPx : stdPx);
        if (navH <= 0) return out;''',
    u'''        /*
         * m303：导航卡高度不再固定，改为「宿主高度 × navRatio」。
         *
         * 上限 room = 宿主高 − 宿主自身下限 − 缝：导航卡再贪心也不能把时间卡
         * 压穿它的最小高度。下限 compactPx（68dp）：再矮三行文字与读秒圈就
         * 挤成一团。落在这个区间之外时**夹住**，不是隐藏 —— 用户拖白条拖到头
         * 应该是"到头了"，不是"卡片突然消失"。
         */
        float room = r.height() - hostFloorPx(ids, host, density) - gapPx;
        if (room < compactPx) {
            // 宿主本身就装不下最小档：整张不显示，绝不外溢到地图/别的卡上。
            out.visible = false;
            return out;
        }
        float wanted = navRatio > 0f ? r.height() * navRatio : stdPx;
        float navHf = Math.max(compactPx, Math.min(room, wanted));
        /*
         * 只有「夹到下限」才算紧凑档。夹到上限不算 —— 那是用户主动拖大，
         * 卡片仍能正常显示全部内容，只是不能再高了。
         */
        out.compact = navHf <= compactPx + 0.5f;
        int navH = Math.round(navHf);
        if (navH <= 0) return out;''')

# ============================================================ 3) LayoutPreset：把比例传下去 + 生成白条
LP = r"app\src\main\java\cn\wayecai\leghome\widget\LayoutPreset.java"

add(LP, "applyNav 传 navRatio 并记录白条区间",
    u'''        NavigationLayoutPolicy.compute(id, f.order, f.slots, f.map, density, r);
        if (!r.visible) return;''',
    u'''        NavigationLayoutPolicy.compute(id, f.order, f.slots, f.map, density,
                cn.wayecai.leghome.data.Prefs.navRatio(c), r);
        if (!r.visible) return;''')

add(LP, "Frame 增加导航白条矩形字段",
    u'''    /** m250：导航卡压在宿主原上沿，宿主被切掉那块后这条缝要跳过（见 SlotGrid）。 */
    public int navBottomForGrip = -1;''',
    u'''    /** m250：导航卡压在宿主原上沿，宿主被切掉那块后这条缝要跳过（见 SlotGrid）。 */
    public int navBottomForGrip = -1;
    /**
     * m303：导航卡下沿那条**可拖白条**的矩形（内容区坐标）。
     *
     * 与 navBottomForGrip 的分工：
     *   · navBottomForGrip 用来**丢掉**宿主与上一格之间那条被导航卡盖住的旧缝；
     *   · 本字段是**新增的一条**，位置就在导航卡与时间卡之间那条真正的视觉缝上，
     *     专门用来调两者比例。两者不是一回事，不能合并。
     */
    public final Rect navGripArea = new Rect();''')

add(LP, "applyNav 末尾填 navGripArea",
    u'''        f.navBottomForGrip = NavigationLayoutPolicy.navBottomWithGap(r, density);''',
    u'''        f.navBottomForGrip = NavigationLayoutPolicy.navBottomWithGap(r, density);
        /*
         * m303：白条落在导航卡下沿与宿主上沿之间那条缝的**中心**上。
         * 高度取 4dp×density（与既有细缝同宽），SlotGrid 命中时会自行放宽。
         */
        {
            int gripH = Math.max(1, Math.round(4f * Math.max(0f, density)));
            int gy = Math.round(r.nav.bottom + (4f * Math.max(0f, density)) * 0.5f);
            f.navGripArea.set(r.nav.left, gy - gripH / 2, r.nav.right, gy - gripH / 2 + gripH);
        }''')

# ============================================================ 4) SlotGrid：把 navGrip 变成一条 grip + 分流拖动
SG = r"app\src\main\java\cn\wayecai\leghome\widget\SlotGrid.java"

add(SG, "字段：记录导航白条矩形",
    u'''    private int navBottomForGrip = -1;''',
    u'''    private int navBottomForGrip = -1;
    /** m303：导航卡下沿那条专用白条（内容区坐标）；空 = 导航卡不在场。 */
    private final Rect navGripRect = new Rect();''')

add(SG, "测量时同步 navGripRect（两处赋值点）",
    u'''        navRect.set(f.navArea);
        navBottomForGrip = f.navBottomForGrip;''',
    u'''        navRect.set(f.navArea);
        navBottomForGrip = f.navBottomForGrip;
        navGripRect.set(f.navGripArea);''')

add(SG, "grip 循环里追加导航白条",
    u'''        gripRects.add(new Rect(g.rect));
            gripVertical.add(g.vertical);
            gripIndex.add(g.index);
        }
        gridCols = f.cols;''',
    u'''        gripRects.add(new Rect(g.rect));
            gripVertical.add(g.vertical);
            gripIndex.add(g.index);
        }
        /*
         * m303：导航卡在场时，追加一条**专用白条**在导航卡下沿。
         *
         * 为什么不在上面那个 for 里一起做：它不属于 Frame.grips（那些是行列缝，
         * 拖动改权重/比例），这条改的是 nav_ratio，落盘出口也不同。混进去会让
         * 「第几条缝」的语义彻底乱掉。用 NAV_GRIP_INDEX 哨兵单列。
         *
         * 为什么导航期间也允许它落盘（不像别的缝那样 navTransient 封掉）：
         * 这条白条**只在导航期间存在**，不落盘就等于拖了白拖。它是"导航卡自身
         * 的高度"，不是"底层的行权重"，与 m250 那条约束不冲突。
         */
        if (navVisible && !navGripRect.isEmpty()) {
            gripRects.add(new Rect(navGripRect));
            gripVertical.add(false);
            gripIndex.add(NavigationLayoutPolicy.NAV_GRIP_INDEX);
        }
        gridCols = f.cols;''')

# 拖动分流：先于 isMainDivider 判断
add(SG, "拖动分流：导航白条走 nav_ratio",
    u'''                    if (!preset.isMainDivider(vertical, index)) {
                        dragRows(index, e, vertical);
                        return true;
                    }''',
    u'''                    /*
                     * m303：导航卡白条 —— 改 nav_ratio，不走行列权重。
                     *
                     * 分母用宿主那格的高度（navRect 下方那块），不是整屏高：
                     * 用户拖 100px 想让导航卡长 100px，若按整屏算就会变成只长
                     * 30px，手感"打滑"。这里直接按宿主高度换算成比例增量。
                     */
                    if (index == NavigationLayoutPolicy.NAV_GRIP_INDEX) {
                        if (!ratioDragActive) {
                            ratioDragActive = true;
                            if (callback != null) callback.onRatioDragBegin();
                        }
                        dragNavRatio(e);
                        return true;
                    }
                    if (!preset.isMainDivider(vertical, index)) {
                        dragRows(index, e, vertical);
                        return true;
                    }''')

# 松手落盘
add(SG, "松手：导航白条写 nav_ratio（不受 navTransient 限制）",
    u'''                            if (preset.isMainDivider(gv, gi)) {''',
    u'''                            /*
                             * m303：这条白条**必须落盘**，哪怕导航期 navTransient=true。
                             * 它只在导航期间存在，不落盘等于白拖；而它改的是
                             * 「导航卡自身高度」，不是 m250 要保护的「底层行权重」。
                             */
                            if (gi == NavigationLayoutPolicy.NAV_GRIP_INDEX) {
                                callback.onNavRatioChanged(navRatioDrag);
                            } else if (preset.isMainDivider(gv, gi)) {''')

print("定义 %d 处改动" % len(EDITS))


def main():
    changed = 0
    problems = []
    for rel, why, old, new in EDITS:
        path = os.path.join(ROOT, rel)
        with io.open(path, "rb") as f:
            raw = f.read()
        bom = raw.startswith(b"\xef\xbb\xbf")
        if bom:
            raw = raw[3:]
        text = raw.decode("utf-8").replace("\r\n", "\n")
        o = old.replace("\r\n", "\n")
        n = new.replace("\r\n", "\n")
        if o not in text:
            if n in text:
                print("SKIP  (已应用) %s :: %s" % (os.path.basename(rel), why))
                continue
            problems.append("%s :: %s —— 目标串未找到" % (os.path.basename(rel), why))
            continue
        if text.count(o) != 1:
            problems.append("%s :: %s —— 出现 %d 次" % (os.path.basename(rel), why, text.count(o)))
            continue
        text = text.replace(o, n, 1)
        out = text.replace("\n", "\r\n").encode("utf-8")
        if bom:
            out = b"\xef\xbb\xbf" + out
        with io.open(path, "wb") as f:
            f.write(out)
        changed += 1
        print("OK    %s :: %s" % (os.path.basename(rel), why))

    print("\n改动 %d 处" % changed)
    if problems:
        print("\n未完成：")
        for p in problems:
            print("  " + p)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
