package cn.aomcarfiled.data;

import android.content.Context;
import android.content.SharedPreferences;


import java.util.ArrayList;
import java.util.List;

/**
 * 布局持久化。
 *
 * 故意用 SharedPreferences 而不是数据库：桌面布局是小结构化数据，
 * 5.x 上 SQLite 冷启动代价不划算，而且这里要的是"原子写 + 立刻可读"。
 */
public final class Prefs {

    private static final String FILE = "legacy_home";
    private static final String KEY_WIDGETS = "widgets";      // 逗号分隔的组件 id，顺序即格子顺序
    private static final String KEY_DOCK = "dock";            // 逗号分隔的包名（底栏）
    private static final String KEY_DOCK_SIDE = "dock_side";  // bottom / left / right / hidden
    private static final String KEY_DOCK_SIZE = "dock_size";  // 0 标准 / 1 窄
    private static final String KEY_DOCK_COUNT = "dock_count"; // 栏里固定几格（应用数）

    /*
     * 下面这批键在 m600 的手工编辑里被误删（一次按索引切割跨过了不该动的区域），
     * 已按**设备上真实存在的偏好键名**逐个还原，键名一个字都不能改 ——
     * 改了等于把用户已存的设置读丢：`full_gesture_on`/`full_gesture_hint`/`strip_vertical`
     * 在实机 shared_prefs/legacy_home.xml 里都有值，其余是缺省即默认。
     */
    private static final String KEY_STATUS = "status";              // 状态栏项目（battery,net…）
    private static final String KEY_STRIP = "strip";                // 悬浮条总开关
    private static final String KEY_STRIP_VERTICAL = "strip_vertical";  // 竖条（旧形态）
    private static final String KEY_STRIP_RIGHT = "strip_right";    // 竖条贴右（旧形态）
    private static final String KEY_STRIP_Y = "strip_y";            // 旧纵条纵向比例
    private static final String KEY_FULL_GESTURE = "full_gesture_on";   // 全屏手势
    private static final String KEY_FULL_GESTURE_HINT = "full_gesture_hint";
    private static final String KEY_FULL_GESTURE_EDGE = "full_gesture_edge";  // 左右边缘宽度 dp
    private static final String KEY_FULL_GESTURE_BOTTOM_EDGE = "full_gesture_bottom_edge";  // 底部感应高度 dp
    private static final String KEY_FULL_GESTURE_BOTTOM_WIDTH = "full_gesture_bottom_width";  // 底部宽度百分比
    private static final String KEY_FULL_GESTURE_BOTTOM_MODE = "full_gesture_bottom_mode";  // 底部动作模式
    private static final String KEY_FULL_GESTURE_SENSITIVITY = "full_gesture_sensitivity";  // 滑动阈值 px

    /** 默认只开电量与网速：时间和日期桌面的大时钟已经有了，重复显示像两个不同步的表。 */
    private static final String DEFAULT_STATUS = "battery,net";

    /*
     * 版式参数单套记忆（2026-11-07 用户拍板删除横屏/竖屏布局选项：横竖屏
     * 共用一套预设与小白条位置，键名固定 = 键 + "_l"）。
     *
     * 历史：单键（2026-11-05 有界重写）→ 双键（2026-11-06 六预设重开）→
     * 收回单套（2026-11-07）。migrateDualLayout 的 _l/_p 拷贝保留（幂等，
     * 保证旧装升级后 "_l" 一定有值）；历史 "_p" 键残留在存储里，不读不写。
     */
    private static final String KEY_PRESET = "layout_preset";
    private static final String KEY_RATIO = "layout_ratio";
    private static final String KEY_FLIP = "layout_flip";
    /** 右栏各卡的行高权重（逗号分隔的浮点）。 */
    private static final String KEY_SPLIT_ROW_W = "split_row_w";
    /**
     * 手动卡数偏移：正数 = 收起几张，负数 = 多摆几张，0 = 跟着版式自动算。
     *
     * 存"偏移量"而不是"卡数绝对值"，是因为卡数本来就由版式和几何一起决定：
     * 同样 4 张卡，横屏右栏宽时是 2 列、拖窄了变 1 列，绝对卡数存下来立刻就不对。
     * 偏移量的意思是"在自动值上再少摆/多摆一张"，几何怎么变都仍然成立。
     */
    private static final String KEY_SLOT_TRIM = "slot_trim";
    /**
     * 三卡布局里地图位落在第几格（0/1/2）。
     *
     * 三卡的三格是「地图位 + 两张卡」，以前地图位被钉死在格 0，格间白条的
     * 点击只能换右边那两张卡 —— 地图旁边那条缝点了没反应。现在地图位也能
     * 参与换位：点地图侧的白条 = 地图与相邻那格互换，落在这里。
     *
     * 存格序号而不是"地图在第几列"：竖屏三行时格序就是行序，同一个数直接可用。
     */
    private static final String KEY_THIRDS_MAP = "thirds_map_slot";

    /** 默认档：一主两副（对齐野菜缩略图默认选中态）。 */
    private static final String DEFAULT_PRESET = "split";
    /*
     * m386（用户「左侧地图：65%（一主一卡和一主2卡）」）：0.56 → 0.65。
     * 0.65 在两个方向的限位区间内（竖向 0.34~0.68、横向 0.30~0.70），
     * 不需要动限位。注意 dash 预设对这个值的语义是反的（时间卡占比），
     * 那边在 LayoutPreset 里取反，见下。
     */
    /** m386 起对外可见：自检断言与 dash 语义文档都引用它，是分栏比例的对外契约值。 */
    public static final float DEFAULT_RATIO = 0.65f;

    /** 常用目的地：存名称字符串，既做显示也做 geo: 查询词。 */
    private static final String KEY_DEST_HOME = "dest_home";
    private static final String KEY_DEST_WORK = "dest_work";
    /**
     * 悬浮地图贴位方式。0 = 精确（w/h 装右/下边界，实测高德按 Rect(l,t,r,b) 解），
     * 1 = 兼容（w/h 装宽高）。默认精确；换到行为不同的高德版本时由菜单切。
     */
    private static final String KEY_MAP_RECT_MODE = "map_rect_mode";
    /** m30：设置页各一级页签下选中的二级下标（跨启动记忆；键 = settings_sub_<tab>）。 */
    private static final String KEY_SETTINGS_SUB_PREFIX = "settings_sub_";

    /** m26：悬浮地图偏移补偿（px，可负）——地图窗口相对地图位的平移量。 */
    private static final String KEY_MAP_OFFSET_X = "map_offset_x";
    private static final String KEY_MAP_OFFSET_Y = "map_offset_y";
    /** 偏移上限（px）：贴位坐标是屏幕绝对系，超出 ±500 已无意义。 */
    private static final int MAP_OFFSET_LIMIT = 500;

    /** 设置页当前一级页签下标（0 桌面布局 … 4 关于）。 */
    private static final String KEY_SETTINGS_TAB = "settings_tab";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /**
     * 只给自检用的读口：迁移这类「写进去才看得到结果」的逻辑，必须能
     * 直接观察落盘值，否则断言只能绕着 getter 猜。生产代码不要用它。
     */
    public static SharedPreferences spForCheck(Context c) {
        return sp(c);
    }

    public static List<String> widgets(Context c) {
        return split(sp(c).getString(KEY_WIDGETS, null), defaultWidgets());
    }

    public static void setWidgets(Context c, List<String> ids) {
        sp(c).edit().putString(KEY_WIDGETS, join(ids)).apply();
    }

    public static List<String> dock(Context c) {
        return split(sp(c).getString(KEY_DOCK, null), defaultDock());
    }

    public static void setDock(Context c, List<String> pkgs) {
        sp(c).edit().putString(KEY_DOCK, join(pkgs)).apply();
    }

    public static void removeWidget(Context c, String id) {
        List<String> cur = new ArrayList<>(widgets(c));
        cur.remove(id);
        setWidgets(c, cur);
    }

    public static void addWidget(Context c, String id) {
        List<String> cur = new ArrayList<>(widgets(c));
        if (!cur.contains(id)) cur.add(id);
        setWidgets(c, cur);
    }

    /**
     * 悬浮条默认开。
     *
     * 目标用户是 Android 5.x~6.x 的老车机，那个年代 SYSTEM_ALERT_WINDOW 安装即授予，
     * 没有额外授权摩擦；而"进到应用里出不来"是原厂桌面被替换后最痛的问题，
     * 默认关掉等于把这个功能藏起来了。
     */
    // ------------------------------------------------------------ 版式（2026-11-07 起：单套记忆，横竖共用）

    /**
     * 一次性迁移：单键时代（有界重写）→ 双键（横竖各记一套）。
     * 由 HomeActivity/SettingsActivity onCreate 首行调用；幂等。
     *
     * 规则：五组布局键若存在单键且无 _l 键，把单键值同时拷给 _l 和 _p
     * （横竖初始同值，之后各自拖动各自记），单键删除。dash 时代的 grid_*
     * 孤儿后缀键顺手清掉。
     *
     * m245 修：提交条件原来只看「有没有拷过值」，导致两类清理被吞掉 ——
     * ①本地已有 _l 键时不再拷值（touched 保持 false），但 ed.remove(base)
     * 已经排队，最后不 apply，旧单键永远删不掉；②grid_* 孤儿键的 remove
     * 也排在同一批事务里，同样被吞。改成只要「写过、删过、清过」任一发生
     * 就提交，清理职责才算兑现。
     */
    public static void migrateDualLayout(Context c) {
        SharedPreferences sp = sp(c);
        java.util.Map<String, ?> all = sp.getAll();
        SharedPreferences.Editor ed = sp.edit();
        boolean changed = false;
        String[] bases = {KEY_PRESET, KEY_RATIO, KEY_FLIP, KEY_SPLIT_ROW_W, KEY_SLOT_TRIM};
        for (String base : bases) {
            if (!all.containsKey(base)) continue;
            Object v = all.get(base);
            String lk = base + "_l", pk = base + "_p";
            if (!all.containsKey(lk)) {
                if (v instanceof Boolean) ed.putBoolean(lk, (Boolean) v).putBoolean(pk, (Boolean) v);
                else if (v instanceof Integer) ed.putInt(lk, (Integer) v).putInt(pk, (Integer) v);
                else if (v instanceof Float) ed.putFloat(lk, (Float) v).putFloat(pk, (Float) v);
                else if (v instanceof String) ed.putString(lk, (String) v).putString(pk, (String) v);
            }
            // 无论是否拷过值，单键都要删；删了就是一次变更，必须提交。
            ed.remove(base);
            changed = true;
        }
        for (String k : all.keySet()) {
            if ((k.endsWith("_l") || k.endsWith("_p")) && k.startsWith("grid_")) {
                ed.remove(k);
                changed = true;
            }
        }
        if (changed) ed.apply();
    }

    /**
     * 布局键名：2026-11-07 用户拍板删除横屏/竖屏布局选项，横竖屏共用一套——
     * 预设、比例（小白条位置）、翻边、卡数偏移、行权重全部固定落在 "_l" 键。
     * 旧数据里可能残留 "_p" 键（历史"单独选"），一律不读不写。
     */
    private static String keyOf(Context c, String base) {
        return base + "_l";
    }

    public static String preset(Context c) {
        return sp(c).getString(keyOf(c, KEY_PRESET), DEFAULT_PRESET);
    }

    public static void setPreset(Context c, String id) {
        sp(c).edit().putString(keyOf(c, KEY_PRESET), id).apply();
    }

    public static float ratio(Context c) {
        return sp(c).getFloat(keyOf(c, KEY_RATIO), DEFAULT_RATIO);
    }

    public static void setRatio(Context c, float r) {
        sp(c).edit().putFloat(keyOf(c, KEY_RATIO), r).apply();
    }

    public static void resetRatio(Context c) {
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
    /**
     * m371（用户「导航模式下，拖动小白条会跳变」）：下限 0.20 → 0.2840。
     *
     * <h4>跳变的真正根因</h4>
     *
     * 导航卡高度 = clamp(宿主可用空间 room, NAV_COMPACT_DP·density,
     * NAV_BASE_DP·density·navRatio)。旧下限 0.20 换算出 wanted = 282×0.20 = 56.4dp，
     * **远低于 NAV_COMPACT_DP(80dp)**，于是 navRatio 在 0.20~0.2837 这一整段
     * （占下限区间的 42%）都被夹在 80dp 上：
     *
     * <pre>
     *   拖动：navRatioDrag 一直在变，卡高却一动不动 → 手感「拖了没反应」
     *   松手：把**未夹取的名义值**写进 prefs
     *   再拖：dividerBaseRatio 取自那个名义值，而屏幕上是夹取后的 80dp
     *         → 一上手卡高就跳一截
     * </pre>
     *
     * m371 把 NAV_COMPACT_DP 从 68 抬到 80 后，死区从 0.20~0.2411 扩大到
     * 0.20~0.2837（**翻了一倍多**），所以用户这次明显感觉到跳变。
     *
     * <h4>为什么改下限而不是改拖动算法</h4>
     *
     * 拖动阈值本身没错，错的是「允许存一个永远显示不出来的比例」。把下限抬到
     * 恰好对应 80dp（80/282 = 0.283688，取 0.2840 留浮点余量），比例区间与
     * 可见高度区间就一一对应了：拖多少卡长多少，没有死区，也不会隔次跳变。
     *
     * 注意不能用 0.283688 这种精确值：wanted 是浮点乘法，正好落在 80.000dp 时
     * 可能因舍入差一点点而被 compactPx 夹住，等于又留了一条头发丝宽的死区。
     */
    public static final float NAV_RATIO_MIN = 0.2840f;
    /**
     * m397：上限 0.60 → 0.426（用户「导航卡片固定尺寸不再缩放」）。
     *
     * <h4>为什么要把可拖上限收窄</h4>
     *
     * m397 把元素缩放锁死在基准档（{@code NavScalePolicy.SCALE_MAX = 1.0}），
     * 于是「卡变高」不再有任何视觉收益 —— 元素不变、只是上下留白变多。
     * 原来 0.60 换算出 169dp，比基准 96dp 高 76%，那 73dp 现在全是空白，
     * 拖到底是"拖了半天什么也没发生"，反而比不给拖更糟。
     *
     * 收到 0.426（282 × 0.426 ≈ 120dp）的理由：
     * <ul>
     *   <li>120dp 比基准高 25%，留白是"呼吸感"而不是"空旷"；</li>
     *   <li>仍保留拖动自由度 —— 用户还能按自己的壁纸密度微调观感；</li>
     *   <li>下限 80dp 到 120dp 是一段有意义的区间，每一 dp 都看得见卡在变。</li>
     * </ul>
     *
     * <h4>老用户存量</h4>
     *
     * 存过 &gt;0.426 的值会在 {@link #navRatio} 的夹取里落到 0.426，
     * 即导航卡**变矮到 120dp**。这是有意的：那些用户当初拖大是为了让内容变大，
     * 而内容现在已经不跟着大了，维持 169dp 只会在卡里留一大片空白。
     */
    public static final float NAV_RATIO_MAX = 0.426f;
    private static final String KEY_NAV_RATIO = "nav_ratio";

    public static float navRatio(Context c) {
        float v = sp(c).getFloat(KEY_NAV_RATIO, NAV_RATIO_DEFAULT);
        if (Float.isNaN(v)) return NAV_RATIO_DEFAULT;
        /*
         * m371：旧值迁移。下限从 0.20 抬到 0.2840 后，老用户存在 0.20~0.2840 的
         * 值会命中下面的区间判断。这里**钳到新下限**而不是回退默认 0.34 ——
         * 回退会让所有把导航卡拖到最矮的用户升级后卡高突然跳到 96dp，
         * 那正是本批要消灭的跳变。
         *
         * 只有明显异常的值（负数、远低于历史下限）才回默认：0.20 是本次之前
         * 的最小合法值，低于它说明数据坏了。
         */
        if (v < 0.20f) return NAV_RATIO_DEFAULT;
        return Math.max(NAV_RATIO_MIN, Math.min(NAV_RATIO_MAX, v));
    }

    public static void setNavRatio(Context c, float r) {
        if (Float.isNaN(r)) return;
        sp(c).edit().putFloat(KEY_NAV_RATIO,
                Math.max(NAV_RATIO_MIN, Math.min(NAV_RATIO_MAX, r))).apply();
    }

    /*
     * m501（用户「点导航白条让导航卡与第一张卡换位，退出后保留」）：
     * 导航卡位置的持久档位。false = 列顶（默认，与原行为一致），
     * true = 第一张卡之后。存 prefs 而非仅内存，退出导航再进来位置不丢。
     */
    private static final String KEY_NAV_BELOW_FIRST = "nav_below_first";

    public static boolean navBelowFirst(Context c) {
        return sp(c).getBoolean(KEY_NAV_BELOW_FIRST, false);
    }

    public static void setNavBelowFirst(Context c, boolean below) {
        sp(c).edit().putBoolean(KEY_NAV_BELOW_FIRST, below).apply();
    }

    public static boolean flip(Context c) {
        return sp(c).getBoolean(keyOf(c, KEY_FLIP), false);
    }

    public static void setFlip(Context c, boolean f) {
        sp(c).edit().putBoolean(keyOf(c, KEY_FLIP), f).apply();
    }

    /** 手动卡数偏移（正 = 收起几张，负 = 多摆几张）。横竖共用一套。 */
    public static int slotTrim(Context c) {
        return sp(c).getInt(keyOf(c, KEY_SLOT_TRIM), 0);
    }

    public static void setSlotTrim(Context c, int v) {
        if (v == 0) sp(c).edit().remove(keyOf(c, KEY_SLOT_TRIM)).apply();
        else sp(c).edit().putInt(keyOf(c, KEY_SLOT_TRIM), v).apply();
    }

    /** 换版式之后必须清掉：偏移量是相对旧版式的容量算的，套到新版式上没有意义。 */
    public static void resetSlotTrim(Context c) {
        sp(c).edit().remove(KEY_SLOT_TRIM + "_l").remove(KEY_SLOT_TRIM + "_p").apply();
    }

    /**
     * 右栏各卡的行高权重。
     *
     * 存**相对比例**（1.0 / 1.5 这种），不存像素 —— 存像素的话任何几何
     * 变化都会让旧值画出歪卡。
     */
    /** 三卡布局地图位所在格（0..2）；坏数据一律回 0。 */
    public static int thirdsMapSlot(Context c) {
        int v = sp(c).getInt(KEY_THIRDS_MAP, 0);
        return v < 0 || v > 2 ? 0 : v;
    }

    public static void setThirdsMapSlot(Context c, int slot) {
        if (slot < 0 || slot > 2) return;
        if (slot == 0) sp(c).edit().remove(KEY_THIRDS_MAP).apply();
        else sp(c).edit().putInt(KEY_THIRDS_MAP, slot).apply();
    }

    public static float[] splitRowWeights(Context c) {
        String raw = sp(c).getString(keyOf(c, KEY_SPLIT_ROW_W), null);
        if (raw == null || raw.length() == 0) return null;
        String[] parts = raw.split(",");
        float[] out = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i].trim());
        } catch (Throwable t) {
            return null;
        }
        float sum = 0f;
        for (float v : out) {
            if (!(v > 0f)) return null;   // 权重必须为正；坏数据一律回到等分
            sum += v;
        }
        /*
         * 量级校验：这组值是**相对比例**（1.0 / 1.5 这种），落盘也只保留三位小数。
         * 出现 177 这种量级的项，说明文件里被塞进了像素值 —— 历史脏数据。它的
         * 后果很隐蔽：比例被撑到 1:177，时间卡只剩 1px 余量，整卡只画得出天气行，
         * 用户看到的是"时间板块没了"（2026-11-04 报障的第二个问题）。
         * 和超过 20 就整组弃用，回到按卡类型的默认权重。
         */
        if (sum > 20f) return null;
        return out;
    }

    public static void setSplitRowWeights(Context c, float[] w) {
        if (w == null || w.length == 0) {
            resetSplitRowWeights(c);
            return;
        }
        float sum = 0;
        for (float weight : w) {
            if (!(weight > 0) || Float.isInfinite(weight)) {
                resetSplitRowWeights(c);
                return;
            }
            sum += weight;
        }
        if (sum > 20f) { resetSplitRowWeights(c); return; }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(Math.round(w[i] * 1000f) / 1000f);
        }
        sp(c).edit().putString(keyOf(c, KEY_SPLIT_ROW_W), sb.toString()).apply();
    }

    public static void resetSplitRowWeights(Context c) {
        sp(c).edit().remove(keyOf(c, KEY_SPLIT_ROW_W)).apply();
    }

    /**
     * 组件合并（M4）只做一次迁移。
     *
     * 原来桌面上是 12 个小件、预设可能停在"左图右栏"。合并后 5 张卡每张都大得多，
     * 挤进旧的 4 格分栏里只能显示一半，所以第一次启动时把版式统一换成仪表盘。
     * 只在没迁移过时做一次 —— 之后用户自己选的版式不能被反复覆盖。
     */
    private static final String KEY_MERGED = "cards_merged";

    public static boolean merged(Context c) {
        return sp(c).getBoolean(KEY_MERGED, false);
    }

    public static void setMerged(Context c) {
        sp(c).edit().putBoolean(KEY_MERGED, true).apply();
    }

    /*
     * 这里没有"收起组件列"的状态键，是故意的。
     *
     * 原来有一个 layout_collapsed：分隔条推过阈值就把组件列收成一条边缘标签、
     * 地图铺满整屏。在 720p 车机上那件事只发生在"想把地图调大一点"的时候，
     * 用户并不想要一个全屏地图；真想要的人会直接开高德。现在分隔条只在限位
     * 区间内调比例（见 LayoutPreset.ratioMax），没有第二种结局，也就不需要这个键。
     */

    // ------------------------------------------------------------ 顶部信息栏 / Dock

    public static List<String> statusItems(Context c) {
        return split(sp(c).getString(KEY_STATUS, DEFAULT_STATUS), splitList(DEFAULT_STATUS));
    }

    public static void toggleStatusItem(Context c, String id) {
        List<String> cur = new ArrayList<>(statusItems(c));
        if (!cur.remove(id)) cur.add(id);
        /*
         * 无论勾还是取消，都按 StatusBarView.ALL 的固定顺序重排一遍。
         *
         * 这个顺序同时是"窄屏时先裁谁"的优先级。如果按用户勾选先后排，
         * 同一台机器上换个勾选顺序就会显示/裁掉不同的项，看起来像随机的。
         */
        List<String> sorted = new ArrayList<>();
        for (String k : cn.aomcarfiled.ui.StatusBarView.ALL) {
            if (cur.contains(k)) sorted.add(k);
        }
        sp(c).edit().putString(KEY_STATUS, join(sorted)).apply();
    }

    private static List<String> splitList(String raw) {
        return split(raw, new ArrayList<String>());
    }

    public static String dockSide(Context c) {
        // m148：底部档恢复（竖屏布局：地图在上 · 双卡在下 · Dock 贴底）。
        // 未设置过的新装机默认左侧（不给所有存量用户换桌面）；11-06 前选过
        // 底部的存量用户拿回他们选过的方位。
        return sp(c).getString(KEY_DOCK_SIDE, "left");
    }

    public static void setDockSide(Context c, String side) {
        sp(c).edit().putString(KEY_DOCK_SIDE, side).apply();
    }

    /*
     * 底栏总闸 —— m277 重新拆成两个独立开关：主页一个、负一屏一个。
     *
     * 历史：m255 开了 home_dock_enabled（只管主页）→ m264 开 garden_dock_bar
     * （只管负一屏）→ m266 判为"同一条 dock 的不同分支"合并成一个键。
     * m277 用户改口：「负一屏的显示底部栏开关只控制负一屏；dock 栏设置页面的
     * 开关只负责主页」——即两页要能各自关掉。
     *
     * 为什么这次拆是合理的：两页虽然是同一套组件与同一套布局逻辑，但**入口
     * 位置不同**（一个在桌面底部、一个在负一屏底排）。用户想"桌面干净但负一屏
     * 保留底排"是完全正当的诉求，合并时那条"同一条 dock"的论证忽略了这个场景。
     *
     * 迁移：合并期间只有一个键 garden_dock_enabled，拆开后两页都从它继承初值
     * （谁也不会因为升级而突然多/少一条底栏）。之后各自独立演进。
     */
    private static final String KEY_HOME_DOCK_ENABLED = "home_dock_enabled";

    /** 主页底栏显隐 —— 只管主页，负一屏不看这个键。 */
    public static boolean homeDockEnabled(Context c) {
        migrateDockBarSplitIfNeeded(c);
        return sp(c).getBoolean(KEY_HOME_DOCK_ENABLED,
                sp(c).getBoolean("garden_dock_enabled", true));
    }

    public static void setHomeDockEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_HOME_DOCK_ENABLED, on).apply();
    }

    /**
     * m277：把合并期的单一键拆成两个。
     *
     * 只在"两个新键都还不存在、而合并键存在"时执行一次：两页都继承旧值，
     * 之后 migrateDockBarSwitch 的标记把它变成空跑。
     *
     * 幂等标记用 home_dock_enabled 是否已写入来判断——m266 的迁移会删掉它，
     * 所以这里 `contains` 为 false 才需要拆。
     */
    static void migrateDockBarSplitIfNeeded(Context c) {
        SharedPreferences p = sp(c);
        if (p.contains(KEY_HOME_DOCK_ENABLED)) return;   // 已拆过
        if (sDockBarSplitDone) return;                   // 本进程内已处理（防重入）
        sDockBarSplitDone = true;
        boolean legacy = p.getBoolean("garden_dock_enabled", true);
        p.edit()
                .putBoolean(KEY_HOME_DOCK_ENABLED, legacy)
                .putBoolean("garden_dock_bar", legacy)
                .apply();
    }

    /**
     * 防止迁移重入：两个访问器都会先调迁移，而迁移本身要读原始键。
     * 用进程内标记而不是只靠"键是否存在"——putBoolean+apply 是异步落盘的，
     * 同一帧内第二次调用时 contains 可能仍为 false。
     */
    private static boolean sDockBarSplitDone;

    /*
     * m264 用户「负一屏显示底栏功能按钮的开关和主页的底栏开关功能相同，不需要 2 套开关」。
     *
     * 三个功能按钮（控制中心 / 回家上班 / 音乐卡）现在**两处共用一个键**。
     * m259/m260 当初给主页各开一个独立键，理由是「想不想在主页看见它」与
     * 「想不想在负一屏看见它」是两件事——用户这次明确否掉了这个判断：
     * 两处是同一套底栏、同一个功能，分开关只会让设置页出现六行开关，
     * 用户分不清"我到底关的是哪个"。
     *
     * 键名沿用负一屏那三个（garden_show_toggles / garden_show_nav /
     * garden_show_playing）：它们比主页那三个早存在一轮，存量用户的数据都在
     * 它们上面，改名要迁移、不改也能表达同样的意思。
     *
     * 主页那三个键（home_control_center / home_nav_buttons / home_music_card）
     * 保留为**只读迁移源**：若用户之前把主页某个关掉、负一屏留着，迁移时以
     * 「任一为关则关」为准——保守方向，避免用户升级后突然多出一个他关过的按钮。
     * 迁移后不再写回，只读一次。
     */
    private static final String KEY_HOME_CC = "home_control_center";
    private static final String KEY_HOME_NAV = "home_nav_buttons";
    private static final String KEY_HOME_MUSIC = "home_music_card";

    /** 主页底栏是否显示控制中心 —— 与负一屏共用 garden_show_toggles。 */
    public static boolean homeControlCenter(Context c) {
        return gardenShowToggles(c);
    }

    public static void setHomeControlCenter(Context c, boolean on) {
        setGardenShowToggles(c, on);
    }

    /** 主页底栏是否显示「回家 / 上班」—— 与负一屏共用 garden_show_nav。 */
    public static boolean homeNavButtons(Context c) {
        return gardenShowNav(c);
    }

    public static void setHomeNavButtons(Context c, boolean on) {
        setGardenShowNav(c, on);
    }

    /** 主页底栏是否显示音乐卡 —— 与负一屏共用 garden_show_playing。 */
    public static boolean homeMusicCard(Context c) {
        return gardenShowPlaying(c);
    }

    public static void setHomeMusicCard(Context c, boolean on) {
        setGardenShowPlaying(c, on);
    }

    /**
     * m264 一次性迁移：把主页那三个旧独立键并进负一屏那三个共用键。
     * 规则「任一为关则关」：用户当初只要关过任一页的某颗钮，说明他不想看见它；
     * 合并后如果取"或"（任一为开就开），他关过的钮会重新冒出来。
     *
     * 幂等：用 garden_show_* 是否已含迁移标记判断——这里用简单的「旧键存在才搬，
     * 搬完删旧键」实现，删掉后下次进来 `contains` 为 false 直接跳过。
     */
    public static void migrateHomeDockSwitches(Context c) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor e = null;
        if (p.contains(KEY_HOME_CC)) {
            if (!p.getBoolean(KEY_HOME_CC, true)) {
                if (e == null) e = p.edit();
                e.putBoolean(KEY_GARDEN_TOGGLES, false);
            }
            if (e == null) e = p.edit();
            e.remove(KEY_HOME_CC);
        }
        if (p.contains(KEY_HOME_NAV)) {
            if (!p.getBoolean(KEY_HOME_NAV, true)) {
                if (e == null) e = p.edit();
                e.putBoolean(KEY_GARDEN_NAV, false);
            }
            if (e == null) e = p.edit();
            e.remove(KEY_HOME_NAV);
        }
        if (p.contains(KEY_HOME_MUSIC)) {
            if (!p.getBoolean(KEY_HOME_MUSIC, true)) {
                if (e == null) e = p.edit();
                e.putBoolean(KEY_GARDEN_PLAYING, false);
            }
            if (e == null) e = p.edit();
            e.remove(KEY_HOME_MUSIC);
        }
        if (e != null) e.apply();
    }

    /*
     * Dock 栏厚档位（2026-11-12 用户要求「可调节档位 + 快捷档位」）：布尔两档
     * 升级为多档梯（DockMetrics.GEARS）。旧键 dock_size（0=标准/1=窄）保留
     * 不删不写——降级安装回旧版仍能读到；新值写 dock_gear，读时旧键迁移：
     * 0→档 2（标准 64dp）、1→档 1（窄档 52dp）、无键=默认标准档。
     *
     * m195 用户「删除宽档及以上」：档梯从 5 档（44/52/64/76/88）砍到 3 档
     * （44/52/64），夹取上界跟着从 4 收到 2。老用户存的 3/4 会被夹成 2（大），
     * 也就是「原来选宽档的人升级后回到大」——这是砍档的必然结果，比留个
     * 越界下标去索引越界数组安全。
     *
     * m227 用户「dock宽度默认中」：全新安装（dock_gear 与旧 dock_size 两键都无）
     * 由默认大（档2/64dp）改为默认中（档1/52dp）。**只改全新安装**：已存过
     * dock_gear 的多档用户、以及只有旧 dock_size 键的布尔用户，都走各自老口径，
     * 升级后宽度原样保留，不强行改动老用户已选的宽度。
     */
    private static final String KEY_DOCK_GEAR = "dock_gear";

    public static int dockGear(Context c) {
        if (sp(c).contains(KEY_DOCK_GEAR)) {
            // 夹取与 DockMetrics.clampGear 同口径（0..2），不反向依赖 dock 包
            return Math.max(0, Math.min(2, sp(c).getInt(KEY_DOCK_GEAR, 2)));
        }
        // 老布尔键用户：保持升级前的迁移口径（0=标准→大档2 / 1=窄→中档1），不动。
        if (sp(c).contains(KEY_DOCK_SIZE)) {
            return sp(c).getInt(KEY_DOCK_SIZE, 0) == 1 ? 1 : 2;
        }
        // m227：全新安装默认中（档1 / 52dp）。
        return 1;
    }

    public static void setDockGear(Context c, int gear) {
        sp(c).edit().putInt(KEY_DOCK_GEAR,
                Math.max(0, Math.min(2, gear))).apply();
    }

    /*
     * Dock 栏的格数（= 栏里能放几个应用）。
     *
     * 2026-11-03 从"应用几个就几格 + 末尾再加一格加号"改成固定格数：
     * 旧口径下每加一个应用，全栏的格距就重算一次，图标被自适应压小一圈，
     * 摆到第六个时图标已经只剩 36dp；格数固定之后加应用只是"填掉一个空格"，
     * 其余图标一个像素都不动。
     *
     * 下限 3：两格撑不起"常用入口"这个定位（电话 + 音乐就没了）。
     * 上限 6：竖栏 400dp 高、扣掉栏头和时间区后每格只剩 42dp 上下，
     * 再往上加图标就糊成色块了 —— 这是 720p 车机在 60cm 外的物理上限，不是随便定的。
     */
    public static final int DOCK_COUNT_MIN = 3;
    public static final int DOCK_COUNT_MAX = 6;
    public static final int DOCK_COUNT_DEFAULT = 4;

    public static int dockCount(Context c) {
        int n = sp(c).getInt(KEY_DOCK_COUNT, DOCK_COUNT_DEFAULT);
        // 手改配置文件、或以后把上限调小，都可能留下越界值：读的时候夹一次，
        // 比在每个调用点判断便宜
        return Math.max(DOCK_COUNT_MIN, Math.min(DOCK_COUNT_MAX, n));
    }

    public static void setDockCount(Context c, int n) {
        sp(c).edit().putInt(KEY_DOCK_COUNT, n).apply();
    }

    public static boolean stripEnabled(Context c) {
        return sp(c).getBoolean(KEY_STRIP, true);
    }
    public static void setStripEnabled(Context c, boolean on) {
        // m226：小白点与三键导航单选互斥——开一个自动关另一个；允许两个都关。
        SharedPreferences.Editor e = sp(c).edit().putBoolean(KEY_STRIP, on);
        if (on) e.putBoolean("ball_enabled", false);
        e.apply();
    }

    /**
     * m509：三键方向。默认横向——老用户升级后布局不变，竖向是主动选择。
     * 方向只影响外观与贴边几何，不改三键的语义与位置记忆。
     */
    public static boolean stripVertical(Context c) {
        return sp(c).getBoolean(KEY_STRIP_VERTICAL, false);
    }

    public static void setStripVertical(Context c, boolean vertical) {
        sp(c).edit().putBoolean(KEY_STRIP_VERTICAL, vertical).apply();
    }

    /** m507：全屏手势开关。默认关——车机上任何默认打开的悬浮层都会被当成 bug。 */
    public static boolean fullGestureEnabled(Context c) {
        return sp(c).getBoolean(KEY_FULL_GESTURE, false);
    }

    /**
     * m507：只写自己的键，不动 strip/ball。用户要求全屏手势与三键、小白点可并存，
     * 所以这里刻意不做任何互斥联动（与 setStripEnabled 形成对照）。
     */
    public static void setFullGestureEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_FULL_GESTURE, on).apply();
    }

    /**
     * m508：区域示意开关。默认关；它只是显示辅助，不改变手势判定，
     * 所以总开关关闭时这个键即使残留为 true 也不会有任何浮层出现。
     */
    public static boolean fullGestureHint(Context c) {
        return sp(c).getBoolean(KEY_FULL_GESTURE_HINT, false);
    }

    public static void setFullGestureHint(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_FULL_GESTURE_HINT, on).apply();
    }

    /** m511：感应区厚度档位（dp）。读写都过 GesturePolicy 归一，旧装/脏数据自动落默认 48。 */
    public static int fullGestureEdgeDp(Context c) {
        return cn.aomcarfiled.data.GesturePolicy.normalizeThicknessDp(
                sp(c).getInt(KEY_FULL_GESTURE_EDGE, GesturePolicy.EDGE_THICKNESS_DEFAULT_DP));
    }

    public static void setFullGestureEdgeDp(Context c, int dp) {
        sp(c).edit().putInt(KEY_FULL_GESTURE_EDGE, GesturePolicy.normalizeThicknessDp(dp)).apply();
    }

    /** 底部感应区高度档位（dp），独立于左右缘宽度；未设置时沿用左右缘值，兼容老配置。 */
    public static int fullGestureBottomEdgeDp(Context c) {
        int fallback = fullGestureEdgeDp(c);
        return cn.aomcarfiled.data.GesturePolicy.normalizeThicknessDp(
                sp(c).getInt(KEY_FULL_GESTURE_BOTTOM_EDGE, fallback));
    }

    public static void setFullGestureBottomEdgeDp(Context c, int dp) {
        sp(c).edit().putInt(KEY_FULL_GESTURE_BOTTOM_EDGE, GesturePolicy.normalizeThicknessDp(dp)).apply();
    }

    /** 底部感应区宽度百分比（45/60/100），默认居中 60% 避免误吞角标按钮。 */
    public static int fullGestureBottomWidthPct(Context c) {
        return GesturePolicy.normalizeBottomWidthPct(
                sp(c).getInt(KEY_FULL_GESTURE_BOTTOM_WIDTH, GesturePolicy.BOTTOM_WIDTH_PCT_DEFAULT));
    }

    public static void setFullGestureBottomWidthPct(Context c, int pct) {
        sp(c).edit().putInt(KEY_FULL_GESTURE_BOTTOM_WIDTH, GesturePolicy.normalizeBottomWidthPct(pct)).apply();
    }

    /** 底部上滑动作模式（0=短滑桌面·停顿最近任务 1=仅最近任务 2=仅返回桌面），默认 0。 */
    public static int fullGestureBottomMode(Context c) {
        return GesturePolicy.normalizeBottomMode(
                sp(c).getInt(KEY_FULL_GESTURE_BOTTOM_MODE, GesturePolicy.BOTTOM_MODE_HYBRID));
    }

    public static void setFullGestureBottomMode(Context c, int mode) {
        sp(c).edit().putInt(KEY_FULL_GESTURE_BOTTOM_MODE, GesturePolicy.normalizeBottomMode(mode)).apply();
    }

    /** 手势滑动灵敏度阈值（px：24/32/48），默认 32px。 */
    public static int fullGestureSensitivityPx(Context c) {
        return GesturePolicy.normalizeSensitivityPx(
                sp(c).getInt(KEY_FULL_GESTURE_SENSITIVITY, GesturePolicy.SENSITIVITY_PX_DEFAULT));
    }

    public static void setFullGestureSensitivityPx(Context c, int px) {
        sp(c).edit().putInt(KEY_FULL_GESTURE_SENSITIVITY, GesturePolicy.normalizeSensitivityPx(px)).apply();
    }

    /**
     * m226：升级兼容。老版本两个开关彼此独立，可能同时开着；单选化后收敛为一个。
     * 保留小白点（后来手动开启的通常是它），关掉三键导航。
     */
    public static void reconcileFloatNav(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("ball_enabled", false) && p.getBoolean(KEY_STRIP, true)) {
            p.edit().putBoolean(KEY_STRIP, false).apply();
        }
    }

    /*
     * 悬浮条中心位置（占屏比例，2026-11-12 改横向导航条）：strip_x + strip_y
     * 两个比例。旧纵条键迁移——strip_y 沿用（纵比语义不变），strip_right 转
     * 成 x 侧位（右→0.92 / 左→0.08）；两键都没有（新装）默认靠近底部居中。
     */
    private static final String KEY_STRIP_X = "strip_x";

    public static float[] stripPos(Context c) {
        if (sp(c).contains(KEY_STRIP_X)) {
            return new float[]{sp(c).getFloat(KEY_STRIP_X, 0.5f),
                    sp(c).getFloat(KEY_STRIP_Y, 0.92f)};
        }
        if (sp(c).contains(KEY_STRIP_Y)) {
            return new float[]{sp(c).getBoolean(KEY_STRIP_RIGHT, true) ? 0.92f : 0.08f,
                    sp(c).getFloat(KEY_STRIP_Y, 0.55f)};
        }
        return new float[]{0.5f, 0.92f};
    }

    public static void setStripPos(Context c, float x, float y) {
        // 与 FloatingStrip.clamp01 同口径：中心点不贴死屏幕边缘
        x = Math.max(0.08f, Math.min(0.92f, x));
        y = Math.max(0.08f, Math.min(0.92f, y));
        sp(c).edit().putFloat(KEY_STRIP_X, x).putFloat(KEY_STRIP_Y, y).apply();
    }

    /*
     * m509：竖条位置记忆与横条隔离——横条默认 y=0.92 贴底，竖条默认 y=0.5 居中。
     * m515：x 也参与记忆（用户要求三键可自由移动不强制吸边）；旧数据没有 strip_vx，
     * 默认 0.97（仍靠右，但用户拖动后按拖动位置保存，不再被锁回右缘）。
     * 下限不设 0.08/0.92 硬夹：窄条贴边时 x 比例本来就可能到 0.96+，由 FloatingStrip 按像素边界夹取。
     */
    private static final String KEY_STRIP_VY = "strip_vy";
    private static final String KEY_STRIP_VX = "strip_vx";
    /** 位置比例的物理安全范围：中心点不能离开屏幕（0~1），避免存进屏外/NaN 值。 */
    private static float clampRatio(float v) {
        if (Float.isNaN(v)) return 0.5f;
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float[] stripVerticalPos(Context c) {
        return new float[]{
                clampRatio(sp(c).getFloat(KEY_STRIP_VX, 0.97f)),
                clampRatio(sp(c).getFloat(KEY_STRIP_VY, 0.5f))};
    }

    /** m515：竖条 x/y 一起保存（自由拖动）；旧版只有 y 的调用形态已全部改为两参。 */
    public static void setStripVerticalPos(Context c, float x, float y) {
        sp(c).edit().putFloat(KEY_STRIP_VX, clampRatio(x))
                .putFloat(KEY_STRIP_VY, clampRatio(y)).apply();
    }

    // 隐藏原车顶部栏已删除（2026-11-12 Bencho 要求）：移除 hide_oem_topbar 开关与 ui/TopBarCover。

    /**
     * 桌面通知胶囊（UI109 原「截取原车通知卡片」于 2026-11-12 改造，默认关）。
     *
     * 用户原话「原车通知图标太大，想用桌面内部胶囊通知取代」：采集仍在通知监听器里，
     * 但展示从「设置页里翻卡片列表」换成桌面自己画的一条小药丸 —— 只用小圆点 +
     * 应用名 + 一行文字，不画原车那颗大图标。键沿用旧值，已开启的用户升级后不用重开。
     */
    public static boolean captureCarNotifications(Context c) {
        return sp(c).getBoolean("capture_car_notifications", false);
    }

    public static void setCaptureCarNotifications(Context c, boolean on) {
        sp(c).edit().putBoolean("capture_car_notifications", on).apply();
    }

    /**
     * m60：导航时时间卡临时显示导航卡片（高德车机标准广播），默认开。
     *
     * <p>m250 起语义变了：导航卡成了**独立卡**，不再替换时间卡，这个键只剩
     * 「导航卡总开关」的作用 —— 关掉 = 高德还在导航也不显示导航卡。
     */
    public static boolean navReplaceClock(Context c) {
        return sp(c).getBoolean("nav_replace_clock", true);
    }

    public static void setNavReplaceClock(Context c, boolean on) {
        sp(c).edit().putBoolean("nav_replace_clock", on).apply();
    }

    /** m52：胶囊距顶部百分比（0~30），默认 6%。 */
    public static int capsuleTopPct(Context c) {
        return Math.max(0, Math.min(30, sp(c).getInt("capsule_top_pct", 6)));
    }

    public static void setCapsuleTopPct(Context c, int pct) {
        sp(c).edit().putInt("capsule_top_pct", Math.max(0, Math.min(30, pct))).apply();
    }

    /** 胶囊位置：0 = 顶部居中（灵动岛式），1 = 顶部右侧；默认 0。 */
    public static int capsulePos(Context c) {
        return sp(c).getInt("capsule_pos", 0);
    }

    public static void setCapsulePos(Context c, int v) {
        sp(c).edit().putInt("capsule_pos", v == 1 ? 1 : 0).apply();
    }

    /**
     * 截到通知后同时收起原车那条系统通知（默认关，实验性）。
     *
     * 只对可取消的、非持续型、非媒体通知生效 —— 导航/倒车影像/音乐这类 ongoing
     * 通知一律不碰。真车上原车提示有安全含义，所以默认只加桌面胶囊、不动原车。
     */
    public static boolean capsuleHideOem(Context c) {
        return sp(c).getBoolean("capsule_hide_oem", false);
    }

    public static void setCapsuleHideOem(Context c, boolean on) {
        sp(c).edit().putBoolean("capsule_hide_oem", on).apply();
    }

    /**
     * m289 用户「当不使用桌面跟随高德时，其他选择默认将桌面昼夜同步至高德」。
     *
     * <h4>为什么默认值从 false 改成 true</h4>
     *
     * 这个字段原来是一个**独立于昼夜模式**的用户开关（m172 起默认关），
     * 于是产生了自相矛盾的状态组合：模式选「日出日落」让桌面变黑，
     * 而推送默认关着 → 高德原地不动 → 用户看到"桌面黑了地图还是白的"，
     * 还得再去某处找一个开关才知道为什么。这就是用户说的"联动产生了冲突"。
     *
     * 现在语义变成：**只要不是「桌面跟随高德」，就推**。用户不需要理解这个字段。
     * 默认 true 让新装机器一开始就是一致的。
     *
     * 仍然保留这个字段而不是删掉：老用户的 prefs 里可能存着 false（旧版手动关过），
     * 那些值我们要尊重——所以只改默认值，不做强制覆盖。设置页也不再暴露它，
     * 避免再造出"模式一套、推送一套"的第二个入口。
     */
    /**
     * 无障碍自愈开关（m624，默认关）。
     *
     * <p>默认关是刻意的：m528 用户反馈过「在系统里关掉无障碍，桌面一启动又被加回，
     * 等于关不掉」。所以自愈必须由用户显式打开；关掉时 App 绝不碰系统设置。
     */
    public static boolean accessibilityAutoHeal(Context c) {
        /*
         * m651：默认从关改开。原先 m624 默认关是怕擅自改系统设置，但 tryHeal 内部有
         * everOn 门——只有「用户曾手动开过无障碍」才会补，从没授权过一律跳过。
         * 因此默认开不会误开别人的无障碍，反而能让「重启后自动恢复」开箱即用，
         * 不必让用户先找到那个开关。想彻底关掉仍可在设置页关。
         */
        return sp(c).getBoolean("a11y_auto_heal", true);
    }

    public static void setAccessibilityAutoHeal(Context c, boolean on) {
        sp(c).edit().putBoolean("a11y_auto_heal", on).apply();
    }

    /**
     * 「用户曾在系统里开过无障碍」的持久证据（m624）。
     *
     * <p>为什么需要它：车机上最典型的一种丢失是 ROM 开机把
     * {@code secure.enabled_accessibility_services} 整个还原成空串。此时列表里既没有我们、
     * 也没有任何痕迹，光看列表无法区分「用户从没开过」和「开过又被抹掉了」。
     * 只有 app 侧记着「这服务曾经真的连上过」，才能判断这次是丢失而不是没授权，
     * 才不会把「用户本来就想要」的功能当成「擅自替用户打开系统设置」。
     */
    public static boolean a11yEverEnabled(Context c) {
        return sp(c).getBoolean("a11y_ever_enabled", false);
    }

    public static void setA11yEverEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("a11y_ever_enabled", on).apply();
    }

    /**
     * m644（用户「无障碍服务异常消失」）：自愈的「先删后加」中间有 2 秒空窗，
     * 车机熄火断电或进程被杀正好跨过它时，追加那一半永远丢失 ——
     * 列表里从此没有我们的服务，用户下次开机发现无障碍没了。
     *
     * <p>这个标记就是那半截写回的"收据"：先把「我欠一次补写」落盘，补完再清。
     * 下次任何一次 tryHeal 进来先看它，欠着就直接补，不再依赖进程活到 2 秒后。
     */
    public static boolean a11yReaddPending(Context c) {
        return sp(c).getBoolean("a11y_readd_pending", false);
    }

    public static void setA11yReaddPending(Context c, boolean on) {
        sp(c).edit().putBoolean("a11y_readd_pending", on).apply();
    }


    public static boolean syncAmapNight(Context c) {
        return sp(c).getBoolean("sync_amap_night", true);
    }

    public static void setSyncAmapNight(Context c, boolean on) {
        sp(c).edit().putBoolean("sync_amap_night", on).apply();
    }

    // ------------------------------------------------------------ 常用目的地 / 页签

    /** 见 {@link #KEY_MAP_RECT_MODE}。 */
    public static int mapRectMode(Context c) {
        return sp(c).getInt(KEY_MAP_RECT_MODE, 0);
    }

    public static void setMapRectMode(Context c, int mode) {
        sp(c).edit().putInt(KEY_MAP_RECT_MODE, mode).apply();
    }

    /** m30：设置页某一级页签下选中的二级下标（跨启动记忆；越界由使用方按当页夹取）。 */
    public static int settingsSub(Context c, int tab) {
        return sp(c).getInt(KEY_SETTINGS_SUB_PREFIX + Math.max(0, tab), 0);
    }

    public static void setSettingsSub(Context c, int tab, int sub) {
        sp(c).edit().putInt(KEY_SETTINGS_SUB_PREFIX + Math.max(0, tab),
                Math.max(0, sub)).apply();
    }

    /**
     * m517：高级功能删掉「导航卡片」二级项（搬到组件设置），原来存在 settings_sub_2
     * 里的逻辑下标 2~6 需要整体减 1，否则升级后会落到错误的二级页。
     * 用独立标记保证只迁移一次（老用户 0/1 不受影响）。
     */
    public static void migrateSettingsSub517(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("settings_sub_517_migrated", false)) return;
        int sub = p.getInt(KEY_SETTINGS_SUB_PREFIX + "2", 0);
        SharedPreferences.Editor e = p.edit().putBoolean("settings_sub_517_migrated", true);
        if (sub >= 2 && sub <= 6) e.putInt(KEY_SETTINGS_SUB_PREFIX + "2", sub - 1);
        e.apply();
    }

    /**
     * m530：网盘下载二级默认落到「文件管理」。
     *
     * <p>为什么用一次性迁移而不是把 settingsSub() 默认值直接改成 2：默认值对所有页签生效，
     * 会把桌面布局/组件设置等页的默认二级一起带偏。这里只针对网盘下载(tab=4)——
     * 用户明确要求"打开就是文件管理"，升级后第一次把它的旧选中（默认 0=蓝奏云）改成 2；
     * 独立标记保证只跑一次，之后用户自己点选的二级照常记忆。
     */
    public static void migrateNetDiskSub530(Context c) {}

    /** m26：悬浮地图 X 偏移补偿（px，正右负左）。 */
    public static int mapOffsetX(Context c) {
        return sp(c).getInt(KEY_MAP_OFFSET_X, 0);
    }

    public static void setMapOffsetX(Context c, int v) {
        sp(c).edit().putInt(KEY_MAP_OFFSET_X, clampOffset(v)).apply();
    }

    /** m26：悬浮地图 Y 偏移补偿（px，正下负上）。 */
    public static int mapOffsetY(Context c) {
        return sp(c).getInt(KEY_MAP_OFFSET_Y, 0);
    }

    public static void setMapOffsetY(Context c, int v) {
        sp(c).edit().putInt(KEY_MAP_OFFSET_Y, clampOffset(v)).apply();
    }

    private static int clampOffset(int v) {
        return Math.max(-MAP_OFFSET_LIMIT, Math.min(MAP_OFFSET_LIMIT, v));
    }

    /**
     * 设置页停在哪一个一级页签。
     *
     * 记住的理由不是"贴心"，是这个页签结构本身决定的：五项里有两项是"配完就走"
     * （天气城市、通知使用权），用户下次大概率还要回到同一页改同一件事；
     * 每次进来都回到第一页，等于每次都要多点一下。
     */
    public static int settingsTab(Context c) {
        return sp(c).getInt(KEY_SETTINGS_TAB, 0);
    }

    public static void setSettingsTab(Context c, int tab) {
        sp(c).edit().putInt(KEY_SETTINGS_TAB, tab).apply();
    }

    public static String destHome(Context c) {
        return sp(c).getString(KEY_DEST_HOME, "");
    }

    public static void setDestHome(Context c, String name) {
        sp(c).edit().putString(KEY_DEST_HOME, name == null ? "" : name.trim()).apply();
    }

    public static String destWork(Context c) {
        return sp(c).getString(KEY_DEST_WORK, "");
    }

    public static void setDestWork(Context c, String name) {
        sp(c).edit().putString(KEY_DEST_WORK, name == null ? "" : name.trim()).apply();
    }

    /**
     * 默认 5 张合并卡：时间 / 系统 / 媒体 / 导航 / 应用。
     *
     * 原顺序沿自已删的仪表盘格位（媒体排第三占右端竖长格），对现在的
     * 右栏编排同样成立：媒体卡最高（默认权重 1.5），排中间承上启下。
     */
    private static List<String> defaultWidgets() {
        List<String> l = new ArrayList<>();
        l.add("time");
        l.add("media");
        return l;
    }

    /**
     * 默认 Dock 栏不预置任何应用（2026-11-18 用户要求「主页 dock 栏默认无应用」）。
     *
     * 新装 / 一键恢复初始后，栏里全是虚线「+」空位，由用户自己从应用抽屉挑应用填进来。
     * 历史版本在这里预置 电话/短信/浏览器/设置 四项内置项（由隐式 Intent 解析，见
     * dock.DockView#addBuiltin），现全部移除。DockView 对 __dial 等内置项的解析能力保留
     * —— 用户手改配置仍可用 —— 只是默认值不再放它们。已配置过的用户不受影响：只有
     * dock 键为空（新装或被清空）时才走这个兜底。
     */
    private static List<String> defaultDock() {
        return new ArrayList<>();
    }

    private static List<String> split(String raw, List<String> fallback) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            out.addAll(fallback);
            return out;
        }
        if (raw.length() == 0) return out; // 用户清空了就是空
        for (String s : raw.split(",")) {
            if (s != null && s.length() > 0) out.add(s);
        }
        return out;
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(l.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ 天气

    /**
     * 天气用经纬度而不是城市名：Open-Meteo 只认坐标，而且老车机没有定位授权时
     * 手填一次城市坐标就够了。NaN = 未配置，天气卡显示"未获取"。
     *
     * 城市名单独存一份，只用于展示：负一屏天气页要写"杭州"，界面不能反过来
     * 拿坐标去猜名字。名字缺省时界面对应位置留空，不影响取数。
     */
    private static final String KEY_WX_LAT = "weather_lat";
    private static final String KEY_WX_LON = "weather_lon";
    private static final String KEY_WX_NAME = "weather_city";

    public static float weatherLat(Context c) {
        return sp(c).getFloat(KEY_WX_LAT, Float.NaN);
    }

    public static float weatherLon(Context c) {
        return sp(c).getFloat(KEY_WX_LON, Float.NaN);
    }

    /** 已选城市名；没配过是空串。只有坐标的老配置会反查内置表补上名字。 */
    public static String weatherCityName(Context c) {
        String s = sp(c).getString(KEY_WX_NAME, "");
        if (s != null && s.length() > 0) return s;
        return Cities.nameOf(weatherLat(c), weatherLon(c));
    }

    public static void setWeatherCity(Context c, float lat, float lon) {
        sp(c).edit().putFloat(KEY_WX_LAT, lat).putFloat(KEY_WX_LON, lon).apply();
    }

    public static void setWeatherCity(Context c, String name, float lat, float lon) {
        sp(c).edit()
                .putString(KEY_WX_NAME, name == null ? "" : name)
                .putFloat(KEY_WX_LAT, lat)
                .putFloat(KEY_WX_LON, lon)
                .apply();
    }

    // ---- 天气城市自动定位（m202） ----

    /**
     * 是否让定位来决定天气城市。默认开：新用户开机就有天气，不用先去设置里选城市。
     *
     * 为什么手动选城市要把这个关掉：见 {@link cn.aomcarfiled.settings.Pages}
     * 的 applyCity——用户刚选了杭州，下一轮定位又改回当前位置，等于选择无效。
     */
    private static final String KEY_WX_AUTO = "weather_auto_locate";

    public static boolean weatherAutoLocate(Context c) {
        return sp(c).getBoolean(KEY_WX_AUTO, true);
    }

    public static void setWeatherAutoLocate(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_WX_AUTO, on).apply();
    }

    /** 上次定位尝试的单调时钟。只做节流用，跨重启无意义（elapsedRealtime 会归零）。 */
    private static final String KEY_WX_LOCATE_AT = "weather_locate_at";

    public static long weatherLocateAt(Context c) {
        return sp(c).getLong(KEY_WX_LOCATE_AT, -1L);
    }

    public static void setWeatherLocateAt(Context c, long elapsed) {
        sp(c).edit().putLong(KEY_WX_LOCATE_AT, elapsed).apply();
    }

    // ------------------------------------------------------------ 组件样式

    /**
     * 文字色：全局一个主色，0 = 跟随默认。映射规则在 {@link Ui} 的 Paint 工厂里
     * （主色原样、次级七成、弱化四成半），卡片侧一个字都不用改。
     */
    private static final String KEY_WSTYLE_TEXT = "widget_text_color";

    public static int widgetTextColor(Context c) {
        return sp(c).getInt(KEY_WSTYLE_TEXT, 0);
    }

    /** 全局底色透明度（界面0–100，默认40；2026-11-12 Bencho 要求由100改40），文字与控件不跟随底色变淡。 */
    private static final String KEY_WSTYLE_ALPHA = "widget_alpha";

    // ---- 时间大卡底端带（2026-11-10 用户要求）：导航/应用格子双开关 ----
    /** 显示导航胶囊行（回家/上班）。默认开。 */
    private static final String KEY_TIME_NAV = "time_nav_enabled";
    /**
     * 显示底端应用格子行。m249 起默认开 —— 用户原话「时间卡片默认显示应用格子」。
     *
     * 默认开的语义只有一半：格子行只有在卡片够高时才真的滑入。底端带的渐显
     * 起点是「日历完整显示点之后」（148+104+28=280dp，1280×720 车机上约 490px），
     * 小卡（当前布局约 286px）永远到不了这个高度，格子行 bandAlpha=0 全程透明。
     * 这不是 bug 而是既有的版式门槛（m169 定的：先让日历走完渐显，底端带再滑入，
     * 两条渐变带不重叠），用户 2026-11-27 拍板「小卡不显示格子，只在大卡显示」，
     * 所以这里只改默认值，不动门槛。
     */
    private static final String KEY_TIME_APPS = "time_apps_enabled";

    public static boolean timeNavEnabled(Context c) {
        return sp(c).getBoolean(KEY_TIME_NAV, true);
    }

    public static void setTimeNavEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_TIME_NAV, on).apply();
    }

    public static boolean timeAppsEnabled(Context c) {
        return sp(c).getBoolean(KEY_TIME_APPS, true);
    }

    public static void setTimeAppsEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_TIME_APPS, on).apply();
    }

    // ---- 时间样式（m434：三档自选，不再随卡高自动切换）----
    //
    // 老键 clock_flip_style（boolean，键沿用 UI94）保留为**兼容读**：
    // 2026-11-12 删翻页卡改数字大时间后，原翻页卡用户（true）落到数字档。
    // m434 起新键存三值 int，写新键的同时把老键也写一份 —— 万一用户降级回
    // m433 及更早版本，老版本读老键仍能得到"数字/表盘"二选一（小卡样式
    // 在老版本里没有对应值，会退化成表盘，这是可接受的降级）。
    private static final String KEY_CLOCK_STYLE = "clock_style";
    private static final String KEY_CLOCK_STYLE_LEGACY = "clock_flip_style";

    /** m434：读时间样式（{@link ClockStyle}）。老键自动迁移。 */
    public static int clockStyle(Context c) {
        android.content.SharedPreferences p = sp(c);
        boolean hasNew = p.contains(KEY_CLOCK_STYLE);
        int val = hasNew ? p.getInt(KEY_CLOCK_STYLE, ClockStyle.DEFAULT) : ClockStyle.DEFAULT;
        boolean legacyDigital = p.getBoolean(KEY_CLOCK_STYLE_LEGACY, true);
        return ClockStyle.resolve(legacyDigital, hasNew, val);
    }

    /** m434：写时间样式，同时同步老键供降级读。 */
    public static void setClockStyle(Context c, int style) {
        int v = ClockStyle.sanitize(style);
        sp(c).edit()
                .putInt(KEY_CLOCK_STYLE, v)
                .putBoolean(KEY_CLOCK_STYLE_LEGACY, v != ClockStyle.DIAL_DIGITS)
                .apply();
    }

    /**
     * 兼容旧调用点：m434 之前遍地都是 clockDigitalTime()。
     *
     * <p>现在它的语义是"当前样式是否不画表盘"（数字 + 小卡都算）。保留这个方法
     * 是为了让调用点不用同时理解两个概念；新代码请直接用 {@link #clockStyle}。
     */
    public static boolean clockDigitalTime(Context c) {
        return !ClockStyle.isDial(clockStyle(c));
    }

    /** 兼容旧调用点（m434 前）。on=true → 数字，false → 表盘。 */
    public static void setClockDigitalTime(Context c, boolean on) {
        setClockStyle(c, on ? ClockStyle.DIGITAL : ClockStyle.DIAL_DIGITS);
    }

    // ---- 负一屏显示的内容（2026-11-11 用户要求照参考图；数据拿不到的组件直接隐藏）----
    private static final String KEY_GARDEN_TIME = "garden_show_time";
    private static final String KEY_GARDEN_DATE = "garden_show_date";
    private static final String KEY_GARDEN_WEATHER = "garden_show_weather";
    private static final String KEY_GARDEN_LYRICS = "garden_show_lyrics";
    private static final String KEY_GARDEN_PLAYING = "garden_show_playing";
    private static final String KEY_GARDEN_SPEED = "garden_show_speed";
    /** 负一屏底部系统快捷开关胶囊（2026-11-12 用户要求，默认显示）。 */
    private static final String KEY_GARDEN_TOGGLES = "garden_show_toggles";
    /** 负一屏底部「回家 / 上班」导航双图标（2026-11-18 用户要求，默认显示）。 */
    private static final String KEY_GARDEN_NAV = "garden_show_nav";
    /** m162：九点钮右侧「全屏导航模式」切换钮是否显示（默认关，去设置页开）。 */
    private static final String KEY_GARDEN_NAV_MODE_BTN = "garden_nav_mode_btn";
    /** m162：全屏导航模式状态——开时负一屏内容让位给悬浮高德上半屏贴位。 */
    private static final String KEY_GARDEN_NAV_MODE = "garden_nav_mode";

    private static boolean gardenShow(Context c, String key) {
        return sp(c).getBoolean(key, true);
    }

    private static void setGardenShow(Context c, String key, boolean on) {
        sp(c).edit().putBoolean(key, on).apply();
    }

    public static boolean gardenShowTime(Context c) { return gardenShow(c, KEY_GARDEN_TIME); }
    public static void setGardenShowTime(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_TIME, on); }
    public static boolean gardenShowDate(Context c) { return gardenShow(c, KEY_GARDEN_DATE); }
    public static void setGardenShowDate(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_DATE, on); }
    public static boolean gardenShowWeather(Context c) { return gardenShow(c, KEY_GARDEN_WEATHER); }
    public static void setGardenShowWeather(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_WEATHER, on); }
    public static boolean gardenShowLyrics(Context c) { return gardenShow(c, KEY_GARDEN_LYRICS); }
    public static void setGardenShowLyrics(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_LYRICS, on); }
    public static boolean gardenShowPlaying(Context c) { return gardenShow(c, KEY_GARDEN_PLAYING); }
    public static void setGardenShowPlaying(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_PLAYING, on); }
    // 车速开关（2026-11-12 用户要求）
    /**
     * m625：负一屏巡航卡片开关（默认开）。
     *
     * <p>默认开是因为用户明确要这张卡；它与旧的车速开关不同 ——
     * 只有高德进入巡航（10019 的 24）才显示，平峰整块不画，不会常驻占位。
     */
    public static boolean gardenCruiseCard(Context c) {
        return sp(c).getBoolean("garden_cruise_card", true);
    }

    public static void setGardenCruiseCard(Context c, boolean on) {
        sp(c).edit().putBoolean("garden_cruise_card", on).apply();
    }

    /**
     * m635：负一屏导航卡的演示数据开关（**调试用**，默认关）。
     *
     * <p>为什么需要：这张卡只有在高德真的在导航、且 12s 内有路线分片时才会出现，
     * 平时想调样式只能靠伪造广播（还得先 root 起负一屏）。打开这个开关后，
     * 卡片恒定显示一组假数据（车速 45、红灯 20 秒倒计时），随时能看。
     *
     * <p>它只影响 `NavPanelView.drawThreePane` 与宿主的显隐闸，**不写进
     * NavCardStore**，所以真导航数据不会被污染；关掉即恢复真实行为。
     * 不进设置页 —— 它是调试口，不是产品功能。
     *
     * <p><b>为什么用文件标记而不是 SharedPreferences</b>：实测 prefs 这条路走不通 ——
     * HOME 进程被 kill 后系统立刻拉起新进程，它在 `cp` 之前就读了旧文件并缓存，
     * 启动后整表回写，把刚写进去的键又抹掉（连试两次都是 4134 字节、键不见了）。
     * 文件标记没有这个竞态：存在即开、删掉即关。
     *
     * <p>用法（需要 root）：
     * <pre>
     * adb shell "touch /data/data/cn.aomcarfiled/files/nav_demo"     # 开
     * adb shell "rm /data/data/cn.aomcarfiled/files/nav_demo"        # 关
     * </pre>
     */
    public static boolean gardenNavDemo(Context c) {
        try {
            return new java.io.File(c.getFilesDir(), "nav_demo").exists();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean gardenShowSpeed(Context c) { return gardenShow(c, KEY_GARDEN_SPEED); }
    public static void setGardenShowSpeed(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_SPEED, on); }
    // 2026-11-25 用户「车速增加速度补偿设置，车速低于20不显示」：
    // 偏移 = 显示车速在测得车速上的加量（0~+10，默认 0）；门槛 = 低于多少不画（默认 20）。
    // 2026-11-25 m220：用户把补偿范围收窄为 0~10 —— getter 夹到 [0,10]，
    // 旧版可能存过负值/更大的值，升级后统一钳到新范围，避免与弹窗档位不一致。
    private static final String KEY_GARDEN_SPEED_OFFSET = "garden_speed_offset";
    private static final String KEY_GARDEN_SPEED_MIN = "garden_speed_min";
    /**
     * 车速补偿偏移，km/h，默认 0（不补偿），范围夹到 [0,9]。
     *
     * m294 用户「车速补偿：0，+1，+2，+3，+4，+5，+6，+7，+8，+9」。
     * 上限从 10 收到 9，与弹窗档位对齐——否则 store 里能存 10、菜单里却选不出来，
     * 形成"值存在但无法表达"的死角。老数据里存的 10 会被这里夹成 9。
     */
    public static int gardenSpeedOffset(Context c) {
        return Math.max(0, Math.min(9, sp(c).getInt(KEY_GARDEN_SPEED_OFFSET, 0)));
    }
    public static void setGardenSpeedOffset(Context c, int kmh) {
        sp(c).edit().putInt(KEY_GARDEN_SPEED_OFFSET, kmh).apply();
    }
    /** 低速隐藏门槛，km/h，默认 20。 */
    public static int gardenSpeedMin(Context c) {
        return sp(c).getInt(KEY_GARDEN_SPEED_MIN, 20);
    }
    public static void setGardenSpeedMin(Context c, int kmh) {
        sp(c).edit().putInt(KEY_GARDEN_SPEED_MIN, kmh).apply();
    }
    // 底部系统快捷开关胶囊：关掉后宿主收回整段宽度，音乐卡自动左移。
    public static boolean gardenShowToggles(Context c) { return gardenShow(c, KEY_GARDEN_TOGGLES); }
    public static void setGardenShowToggles(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_TOGGLES, on); }
    // 底部「回家/上班」导航双图标：关掉后宿主收回整段宽度，音乐卡自动左移。
    public static boolean gardenShowNav(Context c) { return gardenShow(c, KEY_GARDEN_NAV); }
    public static void setGardenShowNav(Context c, boolean on) { setGardenShow(c, KEY_GARDEN_NAV, on); }

    // m162：全屏导航模式——两个独立开关，默认都关（不复用 gardenShow 的默认 true，
    // 免得升级后老用户一进负一屏就莫名被一块全屏地图盖住）。
    // m215（2026-11-25）：按用户要求隐藏负一屏导航模式功能——两个 getter 强制返回 false，
    // 于是底栏切换钮恒 GONE、showNavMap()/closeAny() 恒不触发、按钮宽度恒为 0。
    // 原读取逻辑与 setter 一并保留，待用户后期统一删除整条功能链时再清：
    //   return sp(c).getBoolean(KEY_GARDEN_NAV_MODE_BTN, false);
    //   return sp(c).getBoolean(KEY_GARDEN_NAV_MODE, false);
    public static boolean gardenNavModeBtn(Context c) {
        return false;
    }
    public static void setGardenNavModeBtn(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_GARDEN_NAV_MODE_BTN, on).apply();
    }
    public static boolean gardenNavMode(Context c) {
        return false;
    }
    public static void setGardenNavMode(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_GARDEN_NAV_MODE, on).apply();
    }

    // 负一屏大时钟透明度（2026-11-12 用户要求）：0–100，默认100（不透明）。
    // 仅影响负一屏中列大时钟与日期文字，不影响桌面时间卡。
    public static int gardenTimeAlpha(Context c) {
        return Math.max(0, Math.min(100, sp(c).getInt("garden_time_alpha", 100)));
    }

    public static void setGardenTimeAlpha(Context c, int alpha) {
        sp(c).edit().putInt("garden_time_alpha", Math.max(0, Math.min(100, alpha))).apply();
    }

    // m124：负一屏 dock 底板透明度独立覆盖（长按 dock 栏修改）。
    // -1 = 跟随全局组件透明度；0~100 = 用户明确指定的底板不透明度。
    public static int gardenDockAlpha(Context c) {
        return cn.aomcarfiled.data.GardenDockAlpha.clampOverride(
                sp(c).getInt("garden_dock_alpha",
                        cn.aomcarfiled.data.GardenDockAlpha.FOLLOW));
    }

    public static void setGardenDockAlpha(Context c, int alpha) {
        sp(c).edit().putInt("garden_dock_alpha",
                cn.aomcarfiled.data.GardenDockAlpha.clampOverride(alpha)).apply();
    }

    /*
     * m335：大时间透明度改为日/夜双档（数字大时间 + 表盘大时间仍共用同一档值）。
     *
     * 旧 key `big_time_alpha` 是单值语义。迁移口径 —— **旧值归日间档，夜间档留空**：
     *
     *   旧值 -1（跟随昼夜）  -> 日间 UNSET、夜间 UNSET，读出来仍是 日70/夜40，逐像素不变
     *   旧值 0~100（显式）   -> 日间 = 旧值、夜间 UNSET，夜间回落到 0.40 默认
     *
     * 为什么不把显式旧值也抄给夜间：旧的显式值本来就是"昼夜同值"，如果照搬到夜间档，
     * 就等于替用户做了"夜间也用它"的决定 —— 而这正是本次要拆掉的耦合。夜间留空后
     * 用户想调再调，不调就一直是默认 40%。
     *
     * 旧 key 不删：万一用户回滚到旧版本，那边还读得到。
     */
    public static int bigTimeAlphaDay(Context c) {
        return cn.aomcarfiled.data.BigTimeAlpha.clamp(
                sp(c).getInt("big_time_alpha_day",
                        sp(c).getInt("big_time_alpha",
                                cn.aomcarfiled.data.BigTimeAlpha.UNSET)));
    }

    public static int bigTimeAlphaNight(Context c) {
        return cn.aomcarfiled.data.BigTimeAlpha.clamp(
                sp(c).getInt("big_time_alpha_night",
                        cn.aomcarfiled.data.BigTimeAlpha.UNSET));
    }

    public static void setBigTimeAlphaDay(Context c, int alpha) {
        sp(c).edit().putInt("big_time_alpha_day",
                cn.aomcarfiled.data.BigTimeAlpha.clamp(alpha)).apply();
    }

    public static void setBigTimeAlphaNight(Context c, int alpha) {
        sp(c).edit().putInt("big_time_alpha_night",
                cn.aomcarfiled.data.BigTimeAlpha.clamp(alpha)).apply();
    }

    /** 清掉某档的显式值，回到该档默认。 */
    public static void clearBigTimeAlpha(Context c, boolean night) {
        sp(c).edit().putInt(night ? "big_time_alpha_night" : "big_time_alpha_day",
                cn.aomcarfiled.data.BigTimeAlpha.UNSET).apply();
    }
    // 负一屏高斯模糊封面背景已删除（2026-11-12 Bencho 要求）：移除 garden_blur_art 开关与绘制。

    /** 卡片圆角以dp保存，旧用户默认保持20dp。 */
    public static int cornerRadiusDp(Context c) {
        return Math.max(0, Math.min(40, sp(c).getInt("corner_radius_dp", 20)));
    }
    public static void setCornerRadiusDp(Context c, int radius) {
        sp(c).edit().putInt("corner_radius_dp", Math.max(0, Math.min(40, radius))).apply();
    }
    public static boolean bootAutoStartMap(Context c) {
        return sp(c).getBoolean("boot_auto_start_map", false);
    }
    public static void setBootAutoStartMap(Context c, boolean enabled) {
        sp(c).edit().putBoolean("boot_auto_start_map", enabled).apply();
    }

    /**
     * 桌面启动拉起悬浮高德后，多久把桌面带回前台（毫秒）。
     * 默认 1600ms：给高德 MainMapActivity 真正 resume、注册贴位接收器的时间。
     * 后期可用自动任务 / 设置调这个键改启动节奏，不必改代码。
     */
    public static long bootMapRestoreDelayMs(Context c) {
        return sp(c).getLong("boot_map_restore_delay_ms", 1600L);
    }
    public static void setBootMapRestoreDelayMs(Context c, long ms) {
        sp(c).edit().putLong("boot_map_restore_delay_ms", Math.max(0L, ms)).apply();
    }

    /** 桌面回前台后多久补发 showmap 贴位（毫秒），默认 2600ms，同上可调。 */
    public static long bootMapShowmapDelayMs(Context c) {
        return sp(c).getLong("boot_map_showmap_delay_ms", 2600L);
    }
    public static void setBootMapShowmapDelayMs(Context c, long ms) {
        sp(c).edit().putLong("boot_map_showmap_delay_ms", Math.max(0L, ms)).apply();
    }

    /**
     * 夜间单独一套组件透明度（m307）。
     *
     * 为什么不开新键给日间：老键 `widget_alpha` 里存的一直是"用户唯一调过的那个值"，
     * 升级后把它当日间值、夜间标记为未设置（-1 回落到日间），观感逐像素不变。
     */
    private static final String KEY_WSTYLE_ALPHA_NIGHT = "widget_alpha_night";

    /**
     * 当前生效的全局组件透明度（0–100），**已按当前昼夜取值**。
     *
     * 调用点一律走这个入口、不要自己去读昼夜再挑值 —— 全工程 15 处消费者
     * （桌面卡片/Dock/圆钮/导航钮/地图位/负一屏/应用页顶栏）由此同一口径。
     * 昼夜判定走 NightMode.isNight，与昼夜配色同源，不会出现"卡片翻了但透明度没翻"。
     */
    public static int widgetAlpha(Context c) {
        int day = sp(c).getInt(KEY_WSTYLE_ALPHA, cn.aomcarfiled.data.WidgetAlpha.DAY_DEFAULT);
        int night = sp(c).getInt(KEY_WSTYLE_ALPHA_NIGHT, cn.aomcarfiled.data.WidgetAlpha.NIGHT_UNSET);
        boolean isNight = false;
        try {
            isNight = cn.aomcarfiled.data.NightMode.isNight(c);
        } catch (Throwable ignore) {
            // 极端情况下（无 Context 资源等）退回日间值，不要让取透明度把页面搞崩。
        }
        return cn.aomcarfiled.data.WidgetAlpha.effective(day, night, isNight);
    }

    /** 日间值（设置页调日间滑条时写这里）。 */
    public static int widgetAlphaDay(Context c) {
        return cn.aomcarfiled.data.WidgetAlpha.clamp(
                sp(c).getInt(KEY_WSTYLE_ALPHA, cn.aomcarfiled.data.WidgetAlpha.DAY_DEFAULT));
    }

    /** 夜间值；{@link WidgetAlpha#NIGHT_UNSET} = 跟随日间。 */
    public static int widgetAlphaNight(Context c) {
        return sp(c).getInt(KEY_WSTYLE_ALPHA_NIGHT, cn.aomcarfiled.data.WidgetAlpha.NIGHT_UNSET);
    }

    /**
     * 写透明度。日间永远写到 `widget_alpha`；夜间写 `widget_alpha_night`。
     *
     * 保留原方法名与签名：老的"只有一个值"语义在日间完全等价，
     * 而夜间调用方（设置页夜间滑条）显式走 {@link #setWidgetAlphaNight}。
     */
    public static void setWidgetAlpha(Context c, int a) {
        sp(c).edit().putInt(KEY_WSTYLE_ALPHA, cn.aomcarfiled.data.WidgetAlpha.clamp(a)).apply();
    }

    /** 写夜间值；传 {@link WidgetAlpha#NIGHT_UNSET} 表示改回"跟随日间"。 */
    public static void setWidgetAlphaNight(Context c, int a) {
        sp(c).edit().putInt(KEY_WSTYLE_ALPHA_NIGHT,
                a < 0 ? cn.aomcarfiled.data.WidgetAlpha.NIGHT_UNSET
                        : cn.aomcarfiled.data.WidgetAlpha.clamp(a)).apply();
    }

    /**
     * 每格透明度覆盖：`style_alpha_<组件id>`，-1 = 跟随全局。
     * 只覆盖透明度不覆盖颜色 —— 颜色是 Paint 工厂全局的，按格拆等于回到"每个
     * Widget 自己查 Prefs"的老路，不值当。
     */
    private static final String KEY_WSTYLE_PER = "style_alpha_";

    public static int perWidgetAlpha(Context c, String id) {
        return sp(c).getInt(KEY_WSTYLE_PER + id, -1);
    }

    public static void setPerWidgetAlpha(Context c, String id, int a) {
        sp(c).edit().putInt(KEY_WSTYLE_PER + id, a).apply();
    }

    // ------------------------------------------------------------ 开机守护（M5.5）

    /*
     * 守护只落三样：最后一次窗口的结局、一句原因、发生时刻。够 SelfCheck 和
     * 设置页如实展示"开机那场仗打没打赢"就行 —— 守护是 15s 一次性的，不值得
     * 一张表。streak 是防死循环的：同一轮开机里连续 3 个窗口都失败，就不再
     * 发起"被抢回复检"（见 svc/GuardPolicy.MAX_FAIL_WINDOWS）。
     */
    private static final String KEY_GUARD_RESULT = "guard_result";
    private static final String KEY_GUARD_DETAIL = "guard_detail";
    private static final String KEY_GUARD_AT = "guard_at";
    private static final String KEY_GUARD_STREAK = "guard_fail_streak";
    private static final String KEY_GUARD_BOOT_AT = "guard_boot_at";
    private static final String KEY_GUIDE = "desk_guide_done";
    /*
     * m236：开机守护的「本轮开机已经试过几次」与「本轮开机已经成功过」。
     *
     * 为什么要落盘而不是放 static：开机路径上进程被杀是常态（接收器跑完就没人
     * 保活它），static 计数一死就归零，于是每次亮屏都重新拉起一轮 —— 观感上就是
     * 桌面在车机上"反复往前台蹦"。这两个键都以 boot_id 为主键，换一次开机自动失效。
     */
    private static final String KEY_GUARD_ROUND_BOOT = "guard_round_boot";
    private static final String KEY_GUARD_ROUND_COUNT = "guard_round_count";
    private static final String KEY_GUARD_WON_BOOT = "guard_won_boot";

    /** 终态统一入口：WON / GAVE_UP / CANCELLED / SKIPPED。 */
    public static void recordGuardResult(Context c, String result, String detail) {
        sp(c).edit()
                .putString(KEY_GUARD_RESULT, result)
                .putString(KEY_GUARD_DETAIL, detail == null ? "" : detail)
                .putLong(KEY_GUARD_AT, System.currentTimeMillis())
                .apply();
        if ("GAVE_UP".equals(result)) {
            sp(c).edit().putInt(KEY_GUARD_STREAK, guardFailStreak(c) + 1).apply();
        } else if ("WON".equals(result) || "CANCELLED".equals(result)) {
            sp(c).edit().putInt(KEY_GUARD_STREAK, 0).apply();
        }
    }

    public static String guardResult(Context c) {
        return sp(c).getString(KEY_GUARD_RESULT, "");
    }

    public static String guardDetail(Context c) {
        return sp(c).getString(KEY_GUARD_DETAIL, "");
    }

    public static long guardAt(Context c) {
        return sp(c).getLong(KEY_GUARD_AT, 0L);
    }

    public static int guardFailStreak(Context c) {
        return sp(c).getInt(KEY_GUARD_STREAK, 0);
    }

    public static void resetGuardStreak(Context c) {
        sp(c).edit().putInt(KEY_GUARD_STREAK, 0).apply();
    }

    public static void stampBootAt(Context c) {
        sp(c).edit().putLong(KEY_GUARD_BOOT_AT, System.currentTimeMillis()).apply();
    }

    public static long bootAt(Context c) {
        return sp(c).getLong(KEY_GUARD_BOOT_AT, 0L);
    }

    /**
     * m236：本轮开机（boot 标识一致）已经发起过几次拉起。
     *
     * 跨进程持久化是刻意的 —— 开机路径的进程随时可能被 ROM 杀掉，static 计数会
     * 归零，导致每次亮屏（SCREEN_ON / USER_PRESENT）都当成"第一次"重新拉起。
     */
    public static int guardRoundCount(Context c, String boot) {
        if (boot == null || boot.isEmpty()) return 0;
        if (!boot.equals(sp(c).getString(KEY_GUARD_ROUND_BOOT, ""))) return 0;
        return sp(c).getInt(KEY_GUARD_ROUND_COUNT, 0);
    }

    /** 记一次拉起。boot 变化时自动从 0 重新开始，不需要调用方清场。 */
    public static int bumpGuardRoundCount(Context c, String boot) {
        if (boot == null || boot.isEmpty()) return 0;
        SharedPreferences.Editor e = sp(c).edit();
        int next = guardRoundCount(c, boot) + 1;
        e.putString(KEY_GUARD_ROUND_BOOT, boot).putInt(KEY_GUARD_ROUND_COUNT, next).apply();
        return next;
    }

    /** m236：本轮开机桌面是否已经成功到过前台 —— 成功过就不再抢。 */
    public static boolean guardWonThisBoot(Context c, String boot) {
        if (boot == null || boot.isEmpty()) return false;
        return boot.equals(sp(c).getString(KEY_GUARD_WON_BOOT, ""));
    }

    public static void markGuardWon(Context c, String boot) {
        if (boot == null || boot.isEmpty()) return;
        sp(c).edit().putString(KEY_GUARD_WON_BOOT, boot).apply();
    }

    /** 桌面体检（M7 四步引导）：收口过就不再自动弹；手动入口常驻设置页。 */
    public static boolean guideDone(Context c) {
        return sp(c).getBoolean(KEY_GUIDE, false);
    }

    public static void setGuideDone(Context c) {
        sp(c).edit().putBoolean(KEY_GUIDE, true).apply();
    }

    // ------------------------------------------------------------ 在线歌词（M5）

    /*
     * 五个键，全部有默认值、全部能没有 —— 老安装升级后一行 XML 都不用迁移。
     * offset 是"对时"：>0 = 歌词延后显示（画面比唱得晚），单位 ms，±1000 封顶、
     * 50（0.05s）一档 —— 交接文档 M5 口径。hidden 是"这首不显示"的歌单，
     * 键为 title|artist，\n 分隔，50 首封顶（防无限增长，2G 红线）。
     */
    private static final String KEY_LYRIC_OFFSET = "lyric_offset_ms";
    private static final String KEY_LYRIC_COLOR = "lyric_color";
    private static final String KEY_LYRIC_SIZE = "lyric_size";
    private static final String KEY_LYRIC_ALIGN = "lyric_align";
    private static final String KEY_LYRIC_HIDDEN = "lyric_hidden";
    private static final String KEY_LYRIC_POS = "lyric_pos_v2";
    private static final String KEY_AMAP_NIGHT = "amap_night";
    private static final String KEY_AMAP_NIGHT_AT = "amap_night_at";

    public static int lyricOffsetMs(Context c) {
        return sp(c).getInt(KEY_LYRIC_OFFSET, 0);
    }

    public static void setLyricOffsetMs(Context c, int v) {
        sp(c).edit().putInt(KEY_LYRIC_OFFSET, Math.max(-1000, Math.min(1000, v))).apply();
    }

    /** m362：歌词播放位置快照（编码格式见 LyricTimePolicy.encodePos）。 */
    public static String lyricPosition(Context c) {
        return sp(c).getString(KEY_LYRIC_POS, "");
    }

    public static void setLyricPosition(Context c, String v) {
        sp(c).edit().putString(KEY_LYRIC_POS, v).apply();
    }

    /** m363：高德昼夜结论的持久化，进程重启后接上上次状态。 */
    public static boolean amapNight(Context c) {
        return sp(c).getBoolean(KEY_AMAP_NIGHT, false);
    }

    public static long amapNightAt(Context c) {
        return sp(c).getLong(KEY_AMAP_NIGHT_AT, 0L);
    }

    public static void setAmapNight(Context c, boolean night, long atMs) {
        sp(c).edit().putBoolean(KEY_AMAP_NIGHT, night).putLong(KEY_AMAP_NIGHT_AT, atMs).apply();
    }

    /** 0 = 主题白，1 = 强调蓝，2 = 暖黄。≥LYRIC_COLOR_THEME_BASE 为主题色档位（3ce 与歌词面板同源）。 */
    public static final int LYRIC_COLOR_THEME_BASE = 10;

    public static int lyricColor(Context c) {
        return sp(c).getInt(KEY_LYRIC_COLOR, 0);
    }

    public static void setLyricColor(Context c, int v) {
        // 3ce 前只有 0~2 三档，clamp 在 [0,2] 会把主题色档位截断；不再收窄到旧三档。
        sp(c).edit().putInt(KEY_LYRIC_COLOR, Math.max(0, v)).apply();
    }

    /** 正文字号 sp，16~22；默认 16（m686：原 18 比歌名 13sp 还大一圈，导航态 29dp 区贴满无呼吸）。 */
    public static int lyricSizeSp(Context c) {
        return sp(c).getInt(KEY_LYRIC_SIZE, 16);
    }

    public static void setLyricSizeSp(Context c, int v) {
        sp(c).edit().putInt(KEY_LYRIC_SIZE, Math.max(16, Math.min(22, v))).apply();
    }

    /** 0 = 居中，1 = 左对齐。 */
    public static int lyricAlign(Context c) {
        return sp(c).getInt(KEY_LYRIC_ALIGN, 0);
    }

    public static void setLyricAlign(Context c, int v) {
        sp(c).edit().putInt(KEY_LYRIC_ALIGN, Math.max(0, Math.min(1, v))).apply();
    }

    public static String lyricHidden(Context c) {
        return sp(c).getString(KEY_LYRIC_HIDDEN, "");
    }

    public static void setLyricHidden(Context c, String joined) {
        sp(c).edit().putString(KEY_LYRIC_HIDDEN, joined == null ? "" : joined).apply();
    }

    // ------------------------------------------------------------ 外观与系统（M6）

    /** 全局字号 80~200（%），只在 Ui.sp 单出口生效。 */
    private static final String KEY_FONT_SCALE = "font_scale_pct";
    private static final String KEY_STAY_ON = "stay_on";
    public static int fontScalePct(Context c) {
        return sp(c).getInt(KEY_FONT_SCALE, 100);
    }

    public static void setFontScalePct(Context c, int pct) {
        sp(c).edit().putInt(KEY_FONT_SCALE, Math.max(80, Math.min(200, pct))).apply();
    }

    public static boolean stayOn(Context c) {
        return sp(c).getBoolean(KEY_STAY_ON, false);
    }

    public static void setStayOn(Context c, boolean v) {
        sp(c).edit().putBoolean(KEY_STAY_ON, v).apply();
    }

    // ------------------------------------------------------------ 主题与壁纸（M6）

    /** 主题档 0~9 = 预设（9=白色），末档 = 自定义色（themeAccentHex）；上界以 Ui.CUSTOM_THEME_IDX 为准。 */
    private static final String KEY_THEME = "theme_accent";
    private static final String KEY_THEME_HEX = "theme_accent_hex";
    private static final String KEY_THEME_V2 = "theme_accent_v2";  // 白色档插入后的一次性迁移标记
    private static final String KEY_WALL_MODE = "wall_mode";     // 0 关 1 纯色 2 照片
    private static final String KEY_WALL_COLOR = "wall_color";
    private static final String KEY_WALL_FILE = "wall_file";     // filesDir 内文件名

    public static int themeAccent(Context c) {
        int v = sp(c).getInt(KEY_THEME, 0);
        if (!sp(c).getBoolean(KEY_THEME_V2, false)) {
            // 2026-11-12 新增白色预设：旧版 9 = 自定义色，新版 9 = 白色、末档 = 自定义色。
            // 仅当存的是旧自定义档且确实存过色值才平移，老用户选过的自定义色不丢。
            if (v == 9 && sp(c).getInt(KEY_THEME_HEX, 0) != 0) {
                v = cn.aomcarfiled.ui.Ui.CUSTOM_THEME_IDX;
                sp(c).edit().putInt(KEY_THEME, v).apply();
            }
            sp(c).edit().putBoolean(KEY_THEME_V2, true).apply();
        }
        return v;
    }

    public static void setThemeAccent(Context c, int v) {
        sp(c).edit()
                .putInt(KEY_THEME, Math.max(0, Math.min(cn.aomcarfiled.ui.Ui.CUSTOM_THEME_IDX, v)))
                .putBoolean(KEY_THEME_V2, true)
                .apply();
    }

    public static int themeAccentHex(Context c) {
        return sp(c).getInt(KEY_THEME_HEX, 0);
    }

    public static void setThemeAccentHex(Context c, int rgb) {
        sp(c).edit().putInt(KEY_THEME_HEX, rgb).apply();
    }

    public static void setWallMode(Context c, int v) {
        sp(c).edit().putInt(KEY_WALL_MODE, Math.max(0, Math.min(2, v))).apply();
    }

    public static int wallColor(Context c) {
        return sp(c).getInt(KEY_WALL_COLOR, 0xFF11151F);
    }

    public static void setWallColor(Context c, int argb) {
        sp(c).edit().putInt(KEY_WALL_COLOR, argb).apply();
    }

    public static String wallFile(Context c) {
        return sp(c).getString(KEY_WALL_FILE, "");
    }

    public static void setWallFile(Context c, String name) {
        sp(c).edit().putString(KEY_WALL_FILE, name == null ? "" : name).apply();
    }

    // 应用关联与显示开关独立保存，备份沿用全量类型快照。
    /** 空关联代表本桌面的设置页，显式关联后按所选包启动。 */
    public static String timePackage(Context c) { return sp(c).getString("time_package", ""); }    public static void setTimePackage(Context c, String pkg) {
        sp(c).edit().putString("time_package", pkg == null ? "" : pkg).apply();
    }

    public static String musicPackage(Context c) { return sp(c).getString("music_package", ""); }
    public static void setMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("music_package", pkg == null ? "" : pkg.trim()).apply();
    }

    /**
     * m446：控制中心长条钮要打开的**原车控制中心组件**（"包名/类名"）。
     *
     * <p>空串 = 未指定，由 {@code compat.ControlCenterLauncher} 走内置候选 + 系统设置兜底。
     *
     * <p>为什么做成可配置而不是写死常量：原车控制中心的组件名在工程文档里没有记录，
     * 开发机（模拟器）也没有远峰 ROM，无法枚举。用户在真车上 `dumpsys window` 拿到
     * 真名之后填一次就能生效，不必改代码、重新打包。
     */
    public static String controlCenterComponent(Context c) {
        return sp(c).getString("control_center_component", "");
    }

    public static void setControlCenterComponent(Context c, String flat) {
        sp(c).edit().putString("control_center_component", flat == null ? "" : flat.trim()).apply();
    }

    /**
     * m120：「未在播放」时点播放键优先打开谁 —— 最近一次真正拿到会话的音乐包。
     *
     * 只在包名变化时写（见 MediaBridge.rememberLast），不跟着 2s 轮询刷盘。
     */
    public static String lastMusicPackage(Context c) {
        return sp(c).getString("last_music_package", "");
    }

    public static void setLastMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("last_music_package", pkg == null ? "" : pkg.trim()).apply();
    }

    /**
     * m111：音乐卡播放特效（卡内漂飞粒子）总开关。
     *
     * 默认开 —— 老用户升上来行为不变；关掉后 MusicFxView 不排帧、不绘制，
     * 连 View 都是 GONE，等于完全不存在。
     */
    public static boolean mediaFxEnabled(Context c) { return sp(c).getBoolean("media_fx", true); }
    public static void setMediaFxEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("media_fx", on).apply();
    }

    /**
     * 音乐卡的「歌词模式」开关 —— <b>m399 起已废弃，恒为 false</b>。
     *
     * <h4>为什么保留方法而不删掉</h4>
     *
     * 用户 2026-12-05 要求「删除歌词卡」，选定方案是「删歌词模式、保留大卡歌词条」。
     * 形态本身（{@code MediaShape.LYRIC}）已经删了，但读键盘面在两处还活着：
     * 自检断言要从「歌词模式开着」的旧状态里恢复（{@code lyricModeBak}），
     * 以及 {@code MediaShape.resolve} 的第二参数。
     *
     * 若把方法删掉，这些调用点必须各自改写，而它们表达的都是同一件事：
     * 「这套断言/这条路曾经受歌词模式影响」。统一在这里返回 false，
     * 等于一处关掉整条链路 —— 老机器上 prefs 里残留的 {@code media_lyric_mode=true}
     * 也自动失效，不必写迁移代码。
     *
     * <p>写入端保留为**空实现**：setter 还有调用点（断言恢复备份值），
     * 让它静默不落盘，既不炸也不用改调用方。
     */
    public static boolean mediaLyricMode(Context c) {
        return false;
    }

    /** m399：见 {@link #mediaLyricMode} —— 废弃，不落盘。 */
    public static void setMediaLyricMode(Context c, boolean on) {
    }

    /**
     * m217：音乐卡卡内粒子亮度档位（柔弱/标准/明亮/很亮），默认「明亮」。
     * 用户 2026-11-25 要"增加亮度"，默认抬到明亮档；标准档保留老观感可供回退。
     */
    public static int mediaFxLevel(Context c) {
        return sp(c).getInt("media_fx_level", cn.aomcarfiled.data.MusicFxPolicy.LEVEL_DEFAULT);
    }
    public static void setMediaFxLevel(Context c, int level) {
        sp(c).edit().putInt("media_fx_level",
                cn.aomcarfiled.data.MusicFxPolicy.clampLevel(level)).apply();
    }

    /**
     * m560：律动样式（0=漂飞粒子·老样式，1=六芒星·对标乐酷 HexagramView）。
     * 默认保留粒子，老用户观感不变；切样式只换绘制层，启停/排帧共用一套。
     */
    public static int musicFxStyle(Context c) {
        int s = sp(c).getInt("music_fx_style", 0);
        return s < 0 || s > 1 ? 0 : s;
    }
    public static void setMusicFxStyle(Context c, int style) {
        sp(c).edit().putInt("music_fx_style", (style < 0 || style > 1) ? 0 : style).apply();
    }

    /**
     * m560：用户自定义歌词目录（对标乐酷 lrc_file_path）。空串=不启用，
     * 非空时扫描器优先按「歌名.lrc / 歌名-歌手.lrc」精确命中这里。默认空，老用户零影响。
     */
    public static String lyricDir(Context c) {
        String d = sp(c).getString("lyric_dir", "");
        return d == null ? "" : d.trim();
    }
    public static void setLyricDir(Context c, String dir) {
        sp(c).edit().putString("lyric_dir", dir == null ? "" : dir.trim()).apply();
    }

    public static String mapPackage(Context c) { return sp(c).getString("map_package", ""); }
    public static void setMapPackage(Context c, String pkg) {
        sp(c).edit().putString("map_package", pkg == null ? "" : pkg.trim()).apply();
    }
    public static boolean forceLandscape(Context c) { return sp(c).getBoolean("force_landscape", false); }
    public static void setForceLandscape(Context c, boolean on) {
        sp(c).edit().putBoolean("force_landscape", on).apply();
    }
    public static boolean bootAutoStart(Context c) { return sp(c).getBoolean("boot_auto_start", true); }
    public static void setBootAutoStart(Context c, boolean on) {
        sp(c).edit().putBoolean("boot_auto_start", on).apply();
    }

    /** 默认保留负一屏；入口与页面恢复都使用同一开关。 */
    public static boolean gardenEnabled(Context c) { return sp(c).getBoolean("garden_enabled", true); }
    public static void setGardenEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("garden_enabled", on).apply();
    }

    /*
     * m264 曾把负一屏这条也开成独立键 garden_dock_bar；m266 合并成
     * GardenDockStore.enabled；m277 用户要求「负一屏的开关只控制负一屏」，
     * 于是拆回独立键 garden_dock_bar。
     *
     * 关掉时整排（九点钮 / 底板 / 应用格 / 控制中心 / 导航 / 音乐卡）一起收起，
     * 负一屏内容区自然占满——这才是「底部栏不显示」用户期待的样子。
     *
     * 默认开：存量用户升级后行为不变。
     */
    public static boolean gardenDockBar(Context c) {
        migrateDockBarSplitIfNeeded(c);
        return sp(c).getBoolean("garden_dock_bar",
                sp(c).getBoolean("garden_dock_enabled", true));
    }

    public static void setGardenDockBar(Context c, boolean on) {
        sp(c).edit().putBoolean("garden_dock_bar", on).apply();
    }

    /**
     * m266 的合并迁移，m277 起改为**空操作**。
     *
     * 保留方法签名是因为 HomeActivity / SettingsActivity 的 onCreate 仍在调它；
     * 直接删除会让两处编译失败，而这两处调用本身无害（幂等空跑）。
     * 真正的工作已挪到 {@link #migrateDockBarSplitIfNeeded}——它把合并期的
     * 单一键拆回两个，方向与 m266 相反。
     *
     * 不删旧键 garden_dock_enabled：它现在作为两个新键的初值来源保留，
     * 删掉会让"刚升级还没读过"的路径拿不到原状态。
     */
    public static void migrateDockBarSwitches(Context c) {
        migrateDockBarSplitIfNeeded(c);
    }

    // 小白点独立于旧悬浮导航条；默认关闭，不改变已有用户的桌面和触摸区域。
    public static boolean ballEnabled(Context c) { return sp(c).getBoolean("ball_enabled", false); }
    public static void setBallEnabled(Context c, boolean value) {
        // m226：与三键导航单选互斥——开小白点自动关三键导航；允许两个都关。
        SharedPreferences.Editor e = sp(c).edit().putBoolean("ball_enabled", value);
        if (value) e.putBoolean(KEY_STRIP, false);
        e.apply();
    }
    public static boolean ballAlways(Context c) { return sp(c).getBoolean("ball_always", false); }
    public static void setBallAlways(Context c, boolean value) { sp(c).edit().putBoolean("ball_always", value).apply(); }
    public static int ballSize(Context c) { return Math.max(32, Math.min(72, sp(c).getInt("ball_size", 46))); }
    public static void setBallSize(Context c, int value) { sp(c).edit().putInt("ball_size", Math.max(32, Math.min(72, value))).apply(); }
    public static int ballIdleAlpha(Context c) { return Math.max(20, Math.min(100, sp(c).getInt("ball_idle_alpha", 55))); }
    public static void setBallIdleAlpha(Context c, int value) { sp(c).edit().putInt("ball_idle_alpha", Math.max(20, Math.min(100, value))).apply(); }
    public static int ballIcon(Context c) { return Math.max(0, Math.min(3, sp(c).getInt("ball_icon", 0))); }
    public static void setBallIcon(Context c, int value) { sp(c).edit().putInt("ball_icon", Math.max(0, Math.min(3, value))).apply(); }
    public static int ballClick(Context c) { return Math.max(0, Math.min(4, sp(c).getInt("ball_click", 0))); }
    public static void setBallClick(Context c, int value) { sp(c).edit().putInt("ball_click", Math.max(0, Math.min(4, value))).apply(); }
    public static int ballLongClick(Context c) { return Math.max(0, Math.min(4, sp(c).getInt("ball_long_click", 1))); }
    public static void setBallLongClick(Context c, int value) { sp(c).edit().putInt("ball_long_click", Math.max(0, Math.min(4, value))).apply(); }
    public static float ballX(Context c) { return ballRatio(sp(c).getFloat("ball_x", 0.94f), 0.94f); }
    public static float ballY(Context c) { return ballRatio(sp(c).getFloat("ball_y", 0.55f), 0.55f); }
    public static void setBallPosition(Context c, float x, float y) {
        sp(c).edit().putFloat("ball_x", ballRatio(x, 0.94f)).putFloat("ball_y", ballRatio(y, 0.55f)).apply();
    }
    private static float ballRatio(float value, float fallback) {
        return Float.isNaN(value) || Float.isInfinite(value) ? fallback : Math.max(0, Math.min(1, value));
    }

    // 抽屉外观独立于 Dock 与组件选应用，隐藏只影响普通应用列表。
    public static java.util.Set<String> hiddenApps(Context c) {
        return new java.util.HashSet<>(sp(c).getStringSet("app_hidden", java.util.Collections.<String>emptySet()));
    }
    public static void setAppHidden(Context c, String pkg, boolean hidden) {
        java.util.Set<String> keys = hiddenApps(c);
        if (hidden) keys.add(pkg); else keys.remove(pkg);
        sp(c).edit().putStringSet("app_hidden", keys).apply();
    }

    /**
     * m252 批量隐藏/恢复：一次性写整批包名。
     * 用 commit 而不是 apply —— 这一页要在写盘后立刻给「成功 N 个」反馈，
     * apply 是异步落盘、拿不到成败；批量操作低频（点一次按钮才一次），
     * 主线程 commit 的几毫秒可接受。返回 false 表示保存失败，调用方如实提示。
     */
    public static boolean setAppHiddenBatch(Context c, java.util.List<String> pkgs, boolean hidden) {
        if (pkgs == null || pkgs.isEmpty()) return true;
        java.util.Set<String> keys = hiddenApps(c);
        for (String pkg : pkgs) {
            if (pkg == null || pkg.length() == 0) continue;
            if (hidden) keys.add(pkg); else keys.remove(pkg);
        }
        return sp(c).edit().putStringSet("app_hidden", keys).commit();
    }
    public static int appIconPx(Context c) {
        int px = sp(c).getInt("app_icon_px", 0);
        return px == 32 || px == 64 || px == 96 ? px : 0;
    }
    public static void setAppIconPx(Context c, int px) {
        sp(c).edit().putInt("app_icon_px", px == 32 || px == 64 || px == 96 ? px : 0).apply();
    }
    public static int appIconScale(Context c) { return Math.max(50, Math.min(150, sp(c).getInt("app_icon_scale", 100))); }
    public static void setAppIconScale(Context c, int value) { sp(c).edit().putInt("app_icon_scale", Math.max(50, Math.min(150, value))).apply(); }
    public static int appRows(Context c) { return Math.max(2, Math.min(6, sp(c).getInt("app_rows", 3))); }
    public static void setAppRows(Context c, int value) { sp(c).edit().putInt("app_rows", Math.max(2, Math.min(6, value))).apply(); }
    public static int appColumns(Context c) { return Math.max(3, Math.min(8, sp(c).getInt("app_cols", 5))); }
    public static void setAppColumns(Context c, int value) { sp(c).edit().putInt("app_cols", Math.max(3, Math.min(8, value))).apply(); }
    /** m760：应用页顶部栏（全/原车/个人/桌面设置）显示开关，默认开启。 */
    public static boolean appDrawerTopBar(Context c) { return sp(c).getBoolean("app_drawer_topbar", true); }
    public static void setAppDrawerTopBar(Context c, boolean on) { sp(c).edit().putBoolean("app_drawer_topbar", on).apply(); }

    // m506：方控（方向盘按键映射）——总开关与映射串都放主 prefs，导出/恢复出厂一起带走。
    // 默认关闭：需要整包替换车机 JNI 行为的能力，不替用户擅自打开。
    public static boolean keyMapEnabled(Context c) {
        return sp(c).getBoolean("keymap_enabled", false);
    }

    public static void setKeyMapEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("keymap_enabled", on).apply();
    }

    /** 映射串格式见 {@link KeyMapPolicy}（"键码:动作码,键码:动作码"）。 */
    /** m605：方控键 → 标准键值（"6:87,7:88"）。空 = 不替换，走桌面动作表。 */
    public static String keyMapInject(Context c) {
        return sp(c).getString("keymap_inject", "");
    }

    public static void setKeyMapInject(Context c, String rules) {
        sp(c).edit().putString("keymap_inject", rules == null ? "" : rules).apply();
    }

    public static String keyMapRules(Context c) {
        return sp(c).getString("keymap_rules", "");
    }

    public static void setKeyMapRules(Context c, String rules) {
        sp(c).edit().putString("keymap_rules", rules == null ? "" : rules).apply();
    }

    /**
     * m666：设置页显示的按键列表（键码串）。非空 = 严格的显示集合
     * （删了的不再出现、录制的会出现）。
     *
     * <h4>m706：注释与实现对齐 + 老用户迁移</h4>
     *
     * 旧注释写的是「空 = 回退到内置 8 键」，但实现（{@code Pages.populateKeyMap} 读到空串
     * 直接不画任何行）与断言都按「空 = 空列表」执行 —— 注释是 m667 改语义后没跟着改的
     * 残留，照它维护就会退回旧行为。
     *
     * 更要紧的是升级路径：m666 之前配过的用户只有 {@code keymap_rules/keymap_inject}，
     * 没有 {@code keymap_shown}，于是映射**照旧生效**却整块从设置页消失，用户既看不到
     * 也删不掉（"幽灵规则"）。迁移见 {@link #migrateKeyMapShown666}。
     */
    public static String keyMapShown(Context c) {
        return sp(c).getString("keymap_shown", "");
    }

    public static void setKeyMapShown(Context c, String shown) {
        sp(c).edit().putString("keymap_shown", shown == null ? "" : shown).apply();
    }

    /**
     * m706：一次性、幂等地把老用户的映射补进设置页显示列表。
     *
     * <p>判据：迁移标记未落 && {@code keymap_shown} 为空 && 两张表里确实配过键。
     * 补的是**两张表的键并集**，并且跳过 {@code key:0}（那是"删除键"留下的幽灵项，
     * m706 起删除会真正移除条目，但历史数据里还有）。
     *
     * <p>为什么不在 {@link #keyMapShown} 里懒迁移：getter 里写盘会让每次读都可能落盘，
     * 且顺序依赖调用时机；放在 AppDisplay 启动路径上一次跑完更可控（与 PrefsFileHeal 同段）。
     */
    public static void migrateKeyMapShown666(Context c) {}

    /** m510：车机应用沉浸——模式/应用集合/多样规则都放主 prefs，导出与恢复出厂一并带走。 */
    private static final String KEY_IMMERSIVE_MODE = "immersive_mode";
    private static final String KEY_IMMERSIVE_APPS = "immersive_apps";
    private static final String KEY_IMMERSIVE_RULES = "immersive_rules";

    /** 默认关闭（默认模式）：不擅自隐藏任何应用的系统栏。 */
    public static int immersiveMode(Context c) {
        return sp(c).getInt(KEY_IMMERSIVE_MODE, 0);
    }

    public static void setImmersiveMode(Context c, int mode) {
        sp(c).edit().putInt(KEY_IMMERSIVE_MODE, Math.max(0, Math.min(4, mode))).apply();
    }

    /** 固定模式下选中的应用包名（逗号分隔，规范化由 ImmersivePolicy 负责）。 */
    public static String immersiveApps(Context c) {
        return sp(c).getString(KEY_IMMERSIVE_APPS, "");
    }

    public static void setImmersiveApps(Context c, String apps) {
        sp(c).edit().putString(KEY_IMMERSIVE_APPS, apps == null ? "" : apps).apply();
    }

    /** 多样模式规则：pkg:mode 逗号分隔。 */
    public static String immersiveRules(Context c) {
        return sp(c).getString(KEY_IMMERSIVE_RULES, "");
    }

    public static void setImmersiveRules(Context c, String rules) {
        sp(c).edit().putString(KEY_IMMERSIVE_RULES, rules == null ? "" : rules).apply();
    }

    /** m525：连接（WebDAV/FTP）已删除，旧键 netdisk_connections 保留在旧 prefs 里不再读取。 */

    /** m520：网盘账号（预设网盘登录凭据），只存本机。 */
    private static final String KEY_NETDISK_ACCOUNTS = "netdisk_accounts";



    /**
     * m519：一级页签在「其他设置」后插入「网盘」，原来的「关于桌面」下标 4 变成 5。
     * 老用户 settings_tab=4 时若不迁移会落到网盘页，以为关于页丢了——所以一次性 +1，
     * 用独立标记保证幂等。
     */
    public static void migrateSettingsTab519(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("settings_tab_519_migrated", false)) return;
        int tab = p.getInt(KEY_SETTINGS_TAB, 0);
        SharedPreferences.Editor e = p.edit().putBoolean("settings_tab_519_migrated", true);
        if (tab >= 4) e.putInt(KEY_SETTINGS_TAB, tab + 1);
        e.apply();
    }

    /** 恢复出厂：清空全部偏好（同步落盘，调用方随后自重建）。 */
    public static void factoryReset(Context c) {
        sp(c).edit().clear().commit();
    }
}
