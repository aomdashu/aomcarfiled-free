package cn.aomcarfiled;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.data.NavCardStore;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.LayoutPreset;
import cn.aomcarfiled.widget.MapMark;
import cn.aomcarfiled.widget.NavTurnArrows;
import cn.aomcarfiled.widget.SlotGrid;
import cn.aomcarfiled.widget.WidgetRegistry;
import cn.aomcarfiled.widget.WidgetView;

/**
 * 自检页（M5.5 ⑤）：装机后一把量出「这版桌面在我这台车上是否结构完整」。
 *
 * 为什么是 Activity 而不是塞进 tools/checks：它要量几何（density、屏幕尺寸）
 * 和真实构造 7 张卡，这些只有设备上才有答案；tools/checks 守的是纯逻辑。
 * 入口刻意不做进界面 —— 这是诊断工具不是功能，adb 单拉：
 *   adb shell am start -n cn.aomcarfiled/.SelfCheckActivity
 *
 * 全程只读：不写 Prefs、不改布局、不发任何广播。迁移断言用的是
 * "fold(当前值) == 当前值" 的幂等式，不改数据就能确认迁移已经跑过且收敛。
 */
public class SelfCheckActivity extends Activity implements CheckDomain.Sink {

    private static final class Row {
        final String group;     // 非空 = 组标题行
        final String name;
        final String detail;
        final boolean ok;
        final boolean info;     // 信息行（不参与通过/失败）

        Row(String group, String name, String detail, boolean ok, boolean info) {
            this.group = group; this.name = name; this.detail = detail;
            this.ok = ok; this.info = info;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private int passCount;
    private int failCount;
    private float scroll;
    private float touchY;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        runChecks();
        setContentView(new SelfView(this));
    }

    private void runChecks() {
        collectRows();
        // 支持轻量自检输出，减少 logcat 体积与终端 token 消耗：
        // --ez quiet true 只打印 FAIL 与 SUMMARY；--es filter <子串> 额外打印命中项。
        boolean quiet = getIntent() != null && getIntent().getBooleanExtra("quiet", false);
        String filter = getIntent() != null ? getIntent().getStringExtra("filter") : null;
        if (filter != null) filter = filter.trim().toLowerCase(Locale.US);
        // 失败行排最前：诊断页的第一问永远是"哪里红了"（真机上一屏看不全）
        java.util.Collections.sort(rows, (a, b) -> {
            int wa = a.group != null ? 2 : (a.info ? 1 : (a.ok ? 1 : 0));
            int wb = b.group != null ? 2 : (b.info ? 1 : (b.ok ? 1 : 0));
            return wa - wb;
        });
        for (Row r : rows) {
            if (r.group != null) continue;
            boolean isFail = !r.info && !r.ok;
            boolean matchFilter = filter != null && !filter.isEmpty()
                    && ((r.name != null && r.name.toLowerCase(Locale.US).contains(filter))
                    || (r.detail != null && r.detail.toLowerCase(Locale.US).contains(filter)));
            if (!quiet || isFail || matchFilter) {
                android.util.Log.i("aomcarfiled.SelfCheck",
                        (r.info ? "INFO " : (r.ok ? "PASS " : "FAIL ")) + r.name + " | " + r.detail);
            }
        }
        android.util.Log.i("aomcarfiled.SelfCheck",
                "SUMMARY " + passCount + " 通过 / " + failCount + " 失败");
    }

    // ------------------------------------------------------------ 检查体







    private void collectRows() {
        checkSettings = new CheckSettings(this);
        checkLayout = new CheckLayout(this);
        checkTimeMedia = new CheckTimeMedia(this);
        checkGardenNight = new CheckGardenNight(this);
        checkMediaIcons = new CheckMediaIcons(this);
        checkSettings.checkSettingsSwitch();
        checkSettings.checkNotificationCapsule();
        // keymap / immersive / autotask / netdisk checks removed in free edition
        checkSettings.checkGestureThickness();
        checkSettings.checkHomeRebuild();   // m697 重建裁剪 + 返回桌面落点
        checkLayout.checkGardenSystemToggles();
        checkLayout.checkGardenBarLayout();
        checkLayout.checkNavMode();
        checkLayout.checkControlCenter();
        checkLayout.checkHomeDockControlCenterRightmost();
        checkLayout.checkDockButtonSizeUnified();
        /*
         * m307：下面这一整块是**基础几何**断言 —— 描述的是「桌面没有导航卡时」
         * 的版式（地图位、双卡行、三卡权重、白条跟手）。
         *
         * 为什么必须显式压成非导航态：LayoutPreset.frame() 只要发现
         * NavCardStore.active() 为真，就会调 applyNav() 把宿主上沿下移、
         * 多算一条导航白条。于是同一份代码，高德正在导航时跑自检是 300/6、
         * 停掉高德是 306/0，而 6 条红项与任何改动都无关（2026-12-01 用纯净
         * m306 交付包对照过，结果一致）。
         *
         * 这不是放宽断言，是把两件事分开量：
         *   · 基础几何 —— 本块（强制非导航，结果只反映代码本身）
         *   · 导航几何 —— checkTimeCardNavLane / checkNavCardGate /
         *     m303 白条 / m305 实时比例那几条，它们自己造导航态来验
         *
         * 一台正在导航的车本来就不该因为「我在导航」而判自己坏掉。
         */
        NavCardStore.beginCheckSuppress();
        try {
        group("几何 · 五预设 × 横竖");
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        for (LayoutPreset p : LayoutPreset.all()) {
            int capL = p.capacity(this, w, h);
            int capP = p.capacity(this, h, w);
            // 上限只拦"几何爆掉"（NaN/负数/翻倍），不拦产品取舍 ——
            // 竖屏合法值可达 14 张（每张仍 ≥ 84dp 下限），24 是护栏不是政策
            ok(p.name + " 横屏容量", capL + " 张（" + w + "×" + h + "）",
                    capL >= 0 && capL <= 24, null);
            ok(p.name + " 竖屏容量", capP + " 张（" + h + "×" + w + "）",
                    capP >= 0 && capP <= 24, null);
        }
        for (LayoutPreset p : LayoutPreset.all()) {
            float sw = LayoutPreset.defaultSplitRowWeight(p.id);
            ok("splitRowWeight(" + p.id + ")", String.format(Locale.US, "%.2f", sw),
                    sw > 0f && sw <= 2f, null);
        }
        // m89：三套组件条布局已删，老配置里的 id 必须被 byId 归正到默认版式，
        // 否则用户升级后停在空白几何上（宿主再把归正后的 id 写回偏好）。
        for (String gone : new String[]{"mapbar", "duo_bar", "bar_grid"}) {
            ok("已删布局 " + gone + " 归正到默认", "→ " + LayoutPreset.byId(gone).id,
                    LayoutPreset.DEFAULT.equals(LayoutPreset.byId(gone).id), null);
        }

        // m148：竖屏布局——地图在上、双卡横排；分段基数两段（地图不在横排链）；
        // 主分隔 = 地图与双卡行之间的横条。
        LayoutPreset deck = LayoutPreset.byId("portrait");
        LayoutPreset.Frame pf = deck.frame(this, w, Math.max(1, h - Ui.dp(this, 70)),
                Ui.dp(this, 12), 2, 0.42f, false, null, null,
                new String[]{"time", "media"}, 0);
        ok("竖屏 地图在上·双卡横排", "map 占顶 / 双卡贴底同顶线 / 右缘齐屏",
                pf.map.top == 0 && pf.map.left == 0 && pf.map.right == w
                        && pf.slots.size() == 2
                        && pf.slots.get(0).top == pf.slots.get(1).top
                        && pf.slots.get(0).top >= pf.map.bottom
                        && pf.slots.get(1).right == w, null);
        ok("竖屏 主分隔/分段语义", "横条=主分隔 · 竖缝=分段 · 地图不在链",
                deck.isMainDivider(false, 0) && !deck.isMainDivider(true, 0)
                        && deck.hasSegmentDividers() && pf.mapSlot == -1
                        && pf.grips.size() == 2
                        && !pf.grips.get(0).vertical
                        && pf.grips.get(1).vertical, null);

        // m429（用户「整卡收起这个代码移除，组件不再通过小白条收起」）：
        // 原来这一段验的是「权重极小时一张卡收成 0 高、另一张吞掉整列」，
        // 该能力已被删除 —— 现在**两张卡永远都活着**。
        //
        // 断言改成验新契约：给一张卡极小的权重，它仍然保有自己的下限高度，
        // 另一张拿剩下的，两张都不为 0。这才对应"组件不再被小白条收起"。
        LayoutPreset split = LayoutPreset.byId("split");
        for (int direction = 0; direction < 2; direction++) {
            int pw = direction == 0 ? Math.max(w, h) : Math.min(w, h);
            int ph = direction == 0 ? Math.min(w, h) : Math.max(w, h);
            String dirName = direction == 0 ? "横屏" : "竖屏";
            for (int tiny = 0; tiny < 2; tiny++) {
                float[] weights = tiny == 0 ? new float[]{0.001f, 1f} : new float[]{1f, 0.001f};
                LayoutPreset.Frame f = split.frame(this, pw, ph, Ui.dp(this, SlotGrid.GAP_DP), 2,
                        0.56f, false, null, weights, new String[]{"time", "media"});
                android.graphics.Rect squeezed = f.slots.get(tiny);
                android.graphics.Rect other = f.slots.get(1 - tiny);
                ok(dirName + (tiny == 0 ? "极小权重的时间卡仍存活" : "极小权重的音乐卡仍存活"),
                        "被压=" + squeezed.toShortString() + " 另一张=" + other.toShortString(),
                        squeezed.height() > 0 && other.height() > 0
                                && squeezed.bottom <= ph && other.bottom <= ph
                                && cn.aomcarfiled.data.CardPairSizing.matches(f.order), null);
                /*
                 * 缝必须落在两张卡**之间**，不能跑到某张卡内部。
                 *
                 * 用「上卡底边 / 下卡顶边」判断而不是 squeezed/other ——
                 * squeezed 可能是下面那张，方向一反过来条件就恒假
                 * （m429 第一版就踩了这个：tiny=1 时两条断言红）。
                 */
                android.graphics.Rect upper = f.slots.get(0).top <= f.slots.get(1).top
                        ? f.slots.get(0) : f.slots.get(1);
                android.graphics.Rect lower = upper == f.slots.get(0)
                        ? f.slots.get(1) : f.slots.get(0);
                LayoutPreset.Grip grip = f.grips.get(f.grips.size() - 1);
                ok(dirName + "缝位于两卡之间(" + tiny + ")",
                        grip.rect.toShortString() + " 上卡底=" + upper.bottom
                                + " 下卡顶=" + lower.top,
                        grip.rect.top >= upper.bottom - 1 && grip.rect.bottom <= lower.top + 1,
                        null);
            }
            LayoutPreset.Frame trimmed = split.frame(this, pw, ph, Ui.dp(this, SlotGrid.GAP_DP), 1,
                    0.56f, false, null, null, new String[]{"time", "media"});
            ok(dirName + "手动收起一格", "槽数=" + trimmed.slots.size(),
                    trimmed.slots.size() == 1, null);
            LayoutPreset.Frame reverse = split.frame(this, pw, ph, Ui.dp(this, SlotGrid.GAP_DP), 2,
                    0.56f, false, null, new float[]{0.001f, 1f}, new String[]{"media", "time"});
            /*
             * m490：反序列表现在应**跟随列表顺序**（首格 = media）。
             *
             * <h4>为什么把旧口径改掉</h4>
             *
             * m429 这里断言"反序时首格仍是 time"，它锁死的是 split 分支写死
             * time→media 的旧行为。但用户 2026-12-13 明确要求「点横向小白条
             * 把上下两张卡互换」—— 那条路径靠 swapSlots 把 prefs 改成
             * media,time 落地，如果 slotIds 又把顺序盖回 time 优先，
             * 屏幕上就纹丝不动（真机实测过：磁盘变了、画面不变）。
             *
             * 两者不可能同时成立：要么"列表顺序说了算"（白条能换位），
             * 要么"时间卡永远首格"（白条失效）。按用户最新要求取前者。
             * 仍然保留 m429 的另一半意图：两张卡都要存活、都不能被收起。
             */
            ok(dirName + "反序列表跟随列表顺序（首格=media）",
                    "首格=" + reverse.order[0] + " 两卡高="
                            + reverse.slots.get(0).height() + "/" + reverse.slots.get(1).height(),
                    "media".equals(reverse.order[0])
                            && reverse.slots.get(0).height() > 0
                            && reverse.slots.get(1).height() > 0, null);
            LayoutPreset.Frame hiddenExtra = split.frame(this, pw, ph, Ui.dp(this, SlotGrid.GAP_DP), 2,
                    0.56f, false, null, new float[]{0.001f, 1f}, new String[]{"time", "media", "sys"});
            /*
             * m429：这条原来还断言 slots.get(0) 高度为 0（收起）。
             * 收起能力删除后，多卡列表里前两张都应存活。
             */
            ok(dirName + "多卡列表只显示两卡", "编排长度=" + hiddenExtra.order.length
                            + " 两卡高=" + hiddenExtra.slots.get(0).height()
                            + "/" + hiddenExtra.slots.get(1).height(),
                    cn.aomcarfiled.data.CardPairSizing.matches(hiddenExtra.order)
                            && hiddenExtra.slots.get(0).height() > 0
                            && hiddenExtra.slots.get(1).height() > 0, null);
            for (int large = 0; large < 3; large++) {
                float[] weights = {1, 1, 1};
                weights[large] = 18;
                int gap = Ui.dp(this, SlotGrid.GAP_DP);
                LayoutPreset.Frame thirds = LayoutPreset.byId("thirds").frame(this, pw, ph,
                        gap, 2, 0.56f, false, null, weights, new String[]{"time", "media"});
                android.graphics.Rect media = thirds.slots.get(0);
                android.graphics.Rect time = thirds.slots.get(1);
                boolean land = pw >= ph;
                int min = Math.min(Ui.dp(this, 120), ((land ? pw : ph) - gap * 2) / 3);
                boolean joined = land
                        ? media.left == thirds.map.right + gap && time.left == media.right + gap && time.right == pw
                        : media.top == thirds.map.bottom + gap && time.top == media.bottom + gap && time.bottom == ph;
                boolean fits = land
                        ? thirds.map.width() >= min && media.width() >= min && time.width() >= min
                        : thirds.map.height() >= min && media.height() >= min && time.height() >= min;
                ok(dirName + "三卡极端权重(" + large + ")", "相邻无重叠且各段达到下限",
                        joined && fits && thirds.grips.size() == 2, null);
            }
        }

        group("布局宿主 · 固定卡与分隔条手势");
        String[] defaultIds = {"time", "sys", "media", "nav", "apps"};
        for (LayoutPreset p : LayoutPreset.all()) {
            int count = p.visibleSlotCount(this, defaultIds.length, w, h, 0);
            String[] order = p.slotIds(count, defaultIds);
            LayoutPreset.Frame frame = p.frame(this, w, h, Ui.dp(this, SlotGrid.GAP_DP), count,
                    0.56f, false, null, null, defaultIds);
            ok(p.name + "创建与几何同源", java.util.Arrays.toString(order),
                    frame.slots.size() == count && (count == 0
                            || java.util.Arrays.equals(order, frame.order)), null);
        }
        /*
         * m409（用户「主副布局改名，同时新增布局，地图+时间卡片和地图+音乐卡片」，
         * 方案 C）：duo 已拆成 map_media（地图+音乐卡）/ map_time（地图+时间卡）。
         *
         * 原来这条验的是"duo 那一格固定放音乐，不跟随组件列表首张"。
         * 拆成两套之后要验两件事 —— 它们正是这两套的唯一区别：
         *   map_media 那一格必须是 music，哪怕列表首张是 time
         *   map_time  那一格必须是 time，哪怕列表首张是 media
         *
         * 只验一套等于没验"两套是不同的" —— 那正是这次拆分的意义。
         */
        ok("地图+音乐卡 固定放音乐", "不再取列表首张时间卡",
                "media".equals(LayoutPreset.byId("map_media").slotIds(1, defaultIds)[0]), null);
        ok("地图+时间卡 固定放时间", "与地图+音乐卡同一格、内容相反",
                "time".equals(LayoutPreset.byId("map_time")
                        .slotIds(1, new String[]{"media", "time"})[0]), null);
        ok("默认列表三卡按列表顺序取媒体和时间", "两张都在时不再把媒体钉在第一格",
                java.util.Arrays.equals(new String[]{"time", "media"},
                        LayoutPreset.byId("thirds").slotIds(2, defaultIds)), null);
        ok("三卡白条换位后编排跟随列表", "单击/拖动白条写回的列表顺序必须真的换位",
                java.util.Arrays.equals(new String[]{"media", "time"},
                        LayoutPreset.byId("thirds").slotIds(2,
                                new String[]{"media", "time", "sys"})), null);
        /*
         * m99：三卡布局的地图位可以被白条换到中间/末格（以前格 0 被钉死，
         * 地图侧那条缝点了不换位）。这一条盯几何：三段按物理方向排序后，
         * 地图必须正好落在第 mapSlot 段，两张卡仍按编排顺序填剩下的格 ——
         * SlotGrid 是按这个顺序把子 View 摆进 slotRects 的，顺序错了就是卡串位。
         */
        boolean slotMoves = true;
        StringBuilder moveDetail = new StringBuilder();
        int moveGap = Ui.dp(this, SlotGrid.GAP_DP);
        for (int dir = 0; dir < 2; dir++) {
            int pw = dir == 0 ? Math.max(w, h) : Math.min(w, h);
            int ph = dir == 0 ? Math.min(w, h) : Math.max(w, h);
            boolean land = pw >= ph;
            for (int ms = 0; ms < 3; ms++) {
                LayoutPreset.Frame f = LayoutPreset.byId("thirds").frame(this, pw, ph, moveGap,
                        2, 0.56f, false, null, null, new String[]{"media", "time"}, ms);
                int mapLo = land ? f.map.left : f.map.top;
                int before = 0;
                boolean clash = false;
                for (android.graphics.Rect r : f.slots) {
                    int lo = land ? r.left : r.top;
                    int hi = land ? r.right : r.bottom;
                    if (lo < mapLo) {
                        before++;
                        if (hi > mapLo) clash = true;
                    } else if (lo == mapLo) {
                        clash = true;
                    }
                }
                int c0 = land ? f.slots.get(0).left : f.slots.get(0).top;
                int c1 = land ? f.slots.get(1).left : f.slots.get(1).top;
                boolean good = f.mapSlot == ms && before == ms && !clash && c0 < c1;
                if (!good) {
                    slotMoves = false;
                    moveDetail.append(land ? "横" : "竖").append(ms).append(' ');
                }
            }
        }
        ok("三卡地图位可换到任意格", slotMoves ? "0/1/2 段归位、卡按编排顺序填空"
                : "错位 " + moveDetail, slotMoves, null);
        ok("一主2卡优先时间和媒体", "隐藏其他卡时仍使用两卡收起几何",
                java.util.Arrays.equals(new String[]{"time", "media"}, split.slotIds(2, defaultIds)), null);
        ok("删除固定卡保留空位", "媒体缺失不能冒用时间View",
                java.util.Arrays.equals(new String[]{"", "time"},
                        LayoutPreset.byId("thirds").slotIds(2, new String[]{"time", "sys"})), null);
        int timeMinimum = Ui.dp(this, cn.aomcarfiled.data.TimeCardSizing.MIN_HEIGHT_DP)
                + Ui.dp(this, cn.aomcarfiled.widget.WidgetHost.PAD) * 2;
        int portraitW = Math.min(w, h), portraitH = Math.max(w, h);
        int portraitCount = split.visibleSlotCount(this, defaultIds.length, portraitW, portraitH, 2);
        for (int mode = 0; mode < 2; mode++) {
            float[] weights = mode == 0 ? null : new float[]{0.001f, 1, 1};
            LayoutPreset.Frame crowded = split.frame(this, portraitW, portraitH, Ui.dp(this, SlotGrid.GAP_DP),
                    portraitCount, 0.56f, false, null, weights, defaultIds);
            int timeHeight = crowded.slots.get(0).height();
            ok("竖屏五卡收起两卡时间无空壳(" + mode + ")", "时间外框=" + timeHeight
                            + " 简档底线=" + timeMinimum,
                    portraitCount == 3 && "time".equals(crowded.order[0])
                            && timeHeight >= timeMinimum, null);
        }
        LayoutPreset.Frame tooShort = split.frame(this, Ui.dp(this, 200), Ui.dp(this, 260),
                Ui.dp(this, SlotGrid.GAP_DP), 3, 0.74f, false, null, null, defaultIds);
        int shortTime = tooShort.slots.get(0).height();
        ok("极矮多卡时间只保留可读档或整行收起", "时间外框=" + shortTime,
                shortTime == 0 || shortTime >= timeMinimum, null);
        LayoutPreset.Frame resizedPair = split.frame(this, portraitW, portraitH, Ui.dp(this, SlotGrid.GAP_DP),
                2, 0.56f, false, null, new float[]{0.1f, 0.9f}, new String[]{"time", "media"});
        int resizedTime = resizedPair.slots.get(0).height();
        ok("转屏后两卡旧比例不留下时间空壳", "时间外框=" + resizedTime,
                resizedTime == 0 || resizedTime >= timeMinimum, null);
        // m386：dash 分栏比例语义（媒体卡 65%）。
        checkLayout.checkDashRatioM386();
        checkLayout.checkPresetMapMarkM569();   // m569：缩略图红绿灯徽章三色同源
        checkLayout.checkMultiTimeGesture();
        checkLayout.checkMapResizeHide();
        checkLayout.checkSwipeDirection();   // m433：左滑/右滑方向判定
        } finally {
            // 成对释放：从这里往后（导航卡几何、时间卡导航带）恢复真实导航态，
            // 那几条断言本来就要造导航态来验，压着就验不出来了。
            NavCardStore.endCheckSuppress();
        }
        checkTimeMedia.checkTimeCardViews();
        checkTimeMedia.checkTimeCardNavLane();
        checkTimeMedia.checkClockStyle();
        checkTimeMedia.checkSmallCardClockFits();
        checkTimeMedia.checkSmallCardClockNoClip();
        checkTimeMedia.checkWeatherIconScaled();
        checkSettings.checkWallpaperSettings();
        checkSettings.checkWidgetOpacitySegments();
        checkSettings.checkLayoutMigrationCommit();
        checkSettings.checkVideoThumbEdge();
        checkSettings.checkDefaultWallpaper();
        checkSettings.checkAppIconHide();
        checkSettings.checkHomeDockSwitch();
        checkSettings.checkHomeControlCenter();
        checkSettings.checkGardenDockBarSwitch();
        checkSettings.checkGardenPageDockBarEntry();
        checkSettings.checkFunctionSwitchesUsableOnSidebar();
        checkSettings.checkHomeDockPlate();
        checkSettings.checkBottomDockSlotsSwitch();
        checkSettings.checkHomeDockSlotInset();
        checkSettings.checkHomeDockRowAlign();
        checkSettings.checkDockSlotCountUnified();
        checkSettings.checkSidebarCountSplit();
        checkSettings.checkSettingsGroups();
        checkSettings.checkAboutInfoM658();
        checkSettings.checkSettingsTransitionM691();
        checkLayout.checkSceneTransitionM660();
        checkLayout.checkNavCardTimeAlignM668();   // m668：导航卡顶部对齐时间字形上沿
        checkTimeMedia.checkCompactMediaViews();
        checkTimeMedia.checkMediaLayoutM319();
        checkTimeMedia.checkMediaLyricGateM323();
        checkTimeMedia.checkLyricMetaAndFitM656();
        checkTimeMedia.checkMediaSizeContinuityM325();
        /*
         * m399（用户「删除歌词卡」）：这里的 checkMediaLyricLayoutM351() 已移除。
         *
         * 那组断言验的是 applyLyric 的结构契约（col 里歌词在前、底行沉底、
         * 歌词权重 1 吃掉剩余高度）。歌词模式形态本身已删，断言失去被验对象。
         *
         * 不保留成"跳过的组"：自检页的意义是"跑到的都真的验了"，
         * 留一组恒真的空断言只会虚增通过数，比删掉更误导。
         */
        // m378：中卡两列结构 + 内容随高度渐进（歌名 120dp / 歌手 132dp）。
        // m403：封面跨档连续性（用户「封面页不统一」的验收口径）。
        checkTimeMedia.checkMediaCoverContinuityM403();
        checkTimeMedia.checkMediaRowProgressionM378();
        // m413：穷举三档切换后的父容器与顺序（用户「保证形态切换后 View 父容器和顺序正确」）。
        checkTimeMedia.checkMediaTierSwitchM413();
        /*
         * m432（用户「负一屏返回主页，三键动画不对劲」）：窗口不可见期间
         * FLIP 动画残留必须在离开时清掉，回来时不能带着中途的 translationY。
         * 这条直接读渲染变换值 —— 故障在变换上，不在布局上，看 bounds 验不出来。
         */
        checkTimeMedia.checkFlipResidueM432();
        checkLayout.checkPageMotionViews();
        checkGardenNight.checkTurnArrows();
        checkGardenNight.checkMapMark();
        checkGardenNight.checkNavLightSync();
        checkGardenNight.checkDayNightCombo();
        checkGardenNight.checkDayInk();
        checkGardenNight.checkPrototypePalette();
        checkGardenNight.checkAccentForeground();
        checkGardenNight.checkIconSheetCardTone();
        checkGardenNight.checkWallpaperHandover();
        checkMediaIcons.checkIcons();
        checkMediaIcons.checkTransportSync();
        checkMediaIcons.checkSkipColor();
        checkGardenNight.checkWeatherText();
        checkGardenNight.checkWeatherHeader();
        checkGardenNight.checkCityLocate();
        checkGardenNight.checkGardenGpsGlyph();
        checkTimeMedia.checkMusicFx();
        checkTimeMedia.checkLaunchCover();
        checkTimeMedia.checkMediaSource();
        checkTimeMedia.checkMusicLaunch();
        checkTimeMedia.checkMediaCoverRetry();
        checkGardenNight.checkYellowHold();
        checkGardenNight.checkYellowRing();
        checkGardenNight.checkNavCardGate();
        /*
         * m347：远峰车控探测。原来 checkYfAirCondition 写了却**从未在这里调用**
         * （死代码），所以车上跑了这么久一次都没验过。
         * 现在把空调与大灯两条一起接进来：它们共用 libcarservice2-jni.so，
         * 空调能不能用是同一个问题的旁证。
         */
        checkGardenNight.checkYfLight();
        checkGardenNight.checkYfAirCondition();
        checkTimeMedia.checkMotionPolicies();

        group("媒体元数据 · 同歌补充");
        android.graphics.Bitmap art = null;
        try {
            cn.aomcarfiled.data.MediaBridge.State old = new cn.aomcarfiled.data.MediaBridge.State();
            cn.aomcarfiled.data.MediaBridge.State next = new cn.aomcarfiled.data.MediaBridge.State();
            old.title = next.title = "同一首歌";
            old.artist = next.artist = "同一位歌手";
            java.lang.reflect.Method same = old.getClass().getDeclaredMethod("sameAs", old.getClass());
            same.setAccessible(true);
            next.duration = 180000;
            boolean durationChanged = !((Boolean) same.invoke(old, next));
            next.duration = old.duration;
            art = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            next.art = art;
            boolean artChanged = !((Boolean) same.invoke(old, next));
            ok("同歌补时长触发元数据更新", "duration变化不能被sameAs吞掉", durationChanged, null);
            ok("同歌补封面触发元数据更新", "Bitmap变化不能被sameAs吞掉", artChanged, null);
        } catch (Throwable t) {
            ok("同歌补时长触发元数据更新", t.toString(), false, null);
            ok("同歌补封面触发元数据更新", t.toString(), false, null);
        } finally {
            if (art != null) art.recycle();
        }

        group("Prefs 迁移 · 只读");
        List<String> cur = Prefs.widgets(this);
        List<String> folded = new ArrayList<>();
        for (String id : cur) {
            String n = WidgetRegistry.migrate(id);
            if (n != null && !folded.contains(n)) folded.add(n);
        }
        ok("迁移已收敛（fold(当前)==当前）",
                folded.equals(cur) ? "无需再迁移" : "仍有老 id：" + CheckDomain.diff(cur, folded),
                folded.equals(cur), null);
        // fillMissing 只在合并迁移那一次补齐；之后用户删卡是合法状态，
        // 所以这是信息行不是断言 —— 只回答"现在桌面摆了哪几张"。
        List<String> missing = new ArrayList<>();
        for (WidgetRegistry.Entry e : WidgetRegistry.catalog()) {
            if (!cur.contains(e.id)) missing.add(e.id);
        }
        info("目录里未上桌的卡",
                missing.isEmpty() ? "都在" : "用户已收起 " + missing);
        ok("迁移样例", "clock→" + WidgetRegistry.migrate("clock")
                        + " toggles→" + WidgetRegistry.migrate("toggles")
                        + " dest→" + WidgetRegistry.migrate("dest"),
                WidgetRegistry.TIME.equals(WidgetRegistry.migrate("clock"))
                        && WidgetRegistry.SYS.equals(WidgetRegistry.migrate("toggles"))
                        && WidgetRegistry.NAV.equals(WidgetRegistry.migrate("dest")), null);
        ok("未知 id 落 null", String.valueOf(WidgetRegistry.migrate("nope")),
                WidgetRegistry.migrate("nope") == null, null);

        group("应用页 · 原车分类与卸载权限");
        ok("普通安装归个人应用", "普通应用标志不能误归原车",
                !cn.aomcarfiled.data.AppRepository.isOriginalApp(0)
                        && !cn.aomcarfiled.data.AppRepository.isOriginalApp(
                                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
                                        | android.content.pm.ApplicationInfo.FLAG_HAS_CODE), null);
        ok("系统预装归原车应用", "FLAG_SYSTEM",
                cn.aomcarfiled.data.AppRepository.isOriginalApp(
                        android.content.pm.ApplicationInfo.FLAG_SYSTEM), null);
        ok("原车应用更新后不转入个人", "FLAG_UPDATED_SYSTEM_APP单独或叠加都保持原车分类",
                cn.aomcarfiled.data.AppRepository.isOriginalApp(
                        android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
                        && cn.aomcarfiled.data.AppRepository.isOriginalApp(
                                android.content.pm.ApplicationInfo.FLAG_SYSTEM
                                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP), null);
        try {
            String[] requested = getPackageManager().getPackageInfo(getPackageName(),
                    android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
            ok("声明系统确认卸载请求权限", "REQUEST_DELETE_PACKAGES，未发起任何卸载",
                    requested != null && java.util.Arrays.asList(requested)
                            .contains("android.permission.REQUEST_DELETE_PACKAGES"), null);
        } catch (Throwable t) {
            ok("声明系统确认卸载请求权限", t.toString(), false, null);
        }
        try {
            cn.aomcarfiled.ui.DotButton button = new cn.aomcarfiled.ui.DotButton(this);
            boolean fits = true;
            // 2026-11-12 档位化：覆盖档梯两端跳档；m195 删掉宽档/76dp 后
            // 最宽只剩「标准」，所以改成 标准→窄→最窄→标准 来回跨档。
            for (int gear : new int[]{cn.aomcarfiled.dock.DockMetrics.GEAR_STD,
                    cn.aomcarfiled.dock.DockMetrics.GEAR_NARROW,
                    0,
                    cn.aomcarfiled.dock.DockMetrics.GEAR_STD}) {
                int size = Ui.dp(this, cn.aomcarfiled.dock.DockMetrics.thickDp(gear));
                button.setSizePx(size);
                int exact = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY);
                button.measure(exact, exact);
                button.layout(0, 0, size, size);
                fits &= button.sizePx() == size && button.getMeasuredWidth() == size
                        && button.getMeasuredHeight() == size;
            }
            ok("应用入口圆钮跟随Dock栏厚档位", "标准→窄→最窄→标准，EXACT 测量逐一生效", fits, null);
        } catch (Throwable t) {
            ok("应用入口圆钮跟随Dock栏厚档位", t.toString(), false, null);
        }

        group("WidgetRegistry 完整性");
        List<WidgetRegistry.Entry> catalog = WidgetRegistry.catalog();
        ok("目录收敛 2 张（时间+媒体）", catalog.size() + " 张", catalog.size() == 2, null);
        for (WidgetRegistry.Entry e : catalog) {
            String detail;
            boolean good;
            try {
                WidgetView v = WidgetRegistry.create(this, e.id);
                good = v != null && e.id.equals(v.id());
                detail = v == null ? "create 返回 null" : "id=" + v.id();
            } catch (Throwable t) {
                good = false;
                detail = "构造抛异常：" + t;
            }
            ok("构造 " + e.id + "（" + e.label + "）", detail, good, null);
        }

        group("开机守护 · 状态（M5.5，非断言）");
        long at = Prefs.guardAt(this);
        String when = at > 0
                ? new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date(at)) : "无记录";
        info("最近一次窗口", Prefs.guardResult(this) + " · " + Prefs.guardDetail(this) + " · " + when);
        info("开机时刻落盘", Prefs.bootAt(this) > 0 ? "有（被抢回复检宽限期以此起算）" : "无");
        info("连续失败窗口数", String.valueOf(Prefs.guardFailStreak(this))
                + "（到 " + cn.aomcarfiled.svc.GuardPolicy.MAX_FAIL_WINDOWS + " 停止复检）");
        info("当前默认桌面", GlobalActions.isDefaultHome(this) ? "本桌面" : "别的应用");
    }

    private void group(String title) {
        rows.add(new Row(title, null, null, false, false));
    }






























    private void ok(String name, String detail, boolean pass, Void none) {
        rows.add(new Row(null, name, detail, pass, false));
        if (pass) passCount++; else failCount++;
    }

    private void info(String name, String detail) {
        rows.add(new Row(null, name, detail, false, true));
    }

    // ---- CheckDomain.Sink（m200 拆域后，四个 CheckXxx 通过这里回写结果） ----

    @Override
    public Activity activity() {
        return this;
    }

    @Override
    public void addGroup(String title) {
        group(title);
    }

    @Override
    public void addOk(String name, String detail, boolean pass) {
        ok(name, detail, pass, null);
    }

    @Override
    public void addInfo(String name, String detail) {
        info(name, detail);
    }

    private CheckSettings checkSettings;
    private CheckLayout checkLayout;
    private CheckTimeMedia checkTimeMedia;
    private CheckGardenNight checkGardenNight;
    private CheckMediaIcons checkMediaIcons;


    // ------------------------------------------------------------ 自绘结果表

    private final class SelfView extends View {
        private final Paint pTitle;
        private final Paint pGroup;
        private final Paint pName;
        private final Paint pDetail;
        private final Paint pOk;
        private final Paint pFail;
        private final Paint pInfo;

        SelfView(Context c) {
            super(c);
            pTitle = Ui.paint(c, 20, Ui.TEXT, 700);
            pGroup = Ui.paint(c, 14, Ui.ACCENT, 700);
            pName = Ui.paint(c, 14, Ui.TEXT, 400);
            pDetail = Ui.paint(c, 12, Ui.TEXT_DIM, 400);
            pOk = Ui.paint(c, 13, Ui.ACCENT_2, 700);
            pFail = Ui.paint(c, 13, Ui.WARN, 700);
            pInfo = Ui.paint(c, 13, Ui.TEXT_DIM, 400);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touchY = e.getY(); return true;
                case MotionEvent.ACTION_MOVE:
                    scroll -= e.getY() - touchY;
                    touchY = e.getY();
                    clampScroll(rowHeight() * rows.size());
                    invalidate(); return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Ui.BG);
            float pad = Ui.dpf(getContext(), 16);
            float y = pad - scroll;

            cv.drawText("自检 · " + passCount + " 通过 / " + failCount + " 失败"
                    + (failCount == 0 ? " · 全绿" : " · 有失败"), pad, y + Ui.dpf(getContext(), 16), pTitle);
            y += Ui.dpf(getContext(), 34);

            float rowH = rowHeight();
            for (Row r : rows) {
                if (r.group != null) {
                    y += Ui.dpf(getContext(), 8);
                    cv.drawText(r.group, pad, y + Ui.dpf(getContext(), 14), pGroup);
                    y += rowH * 0.7f;
                    continue;
                }
                if (y > -rowH && y < getHeight()) {   // 只画可视区，滚动时省事
                    Paint mark = r.info ? pInfo : (r.ok ? pOk : pFail);
                    cv.drawText(r.info ? "·" : (r.ok ? "PASS" : "FAIL"), pad, y + rowH * 0.7f, mark);
                    float x = pad + Ui.dpf(getContext(), 56);
                    cv.drawText(r.name, x, y + rowH * 0.42f, pName);
                    cv.drawText(r.detail, x, y + rowH * 0.88f, pDetail);
                }
                y += rowH;
            }
            clampScroll(y);
        }

        private float rowHeight() { return Ui.dpf(getContext(), 44); }

        private void clampScroll(float contentH) {
            float max = Math.max(0, contentH - getHeight() + Ui.dpf(getContext(), 24));
            if (scroll < 0) scroll = 0;
            if (scroll > max) scroll = max;
        }
    }
}
