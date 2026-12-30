package cn.aomcarfiled;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;


import cn.aomcarfiled.data.PageMotionPolicy;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.settings.Pages;
import cn.aomcarfiled.ui.GlyphView;
import cn.aomcarfiled.ui.PageMotion;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/*
 * 桌面设置。
 *
 * 存在的理由只有一个：这个降级版的"关键能力"全都不是自己能开关的 ——
 * 默认桌面、无障碍返回、悬浮窗、通知使用权，四项都在系统设置里。
 * 没有一个地方把它们的状态摊开，用户就只能靠猜。
 *
 * 所以这一页的首要职责是"如实报告状态"，而不是罗列选项：
 * 每一项都写着现在到底是开还是关，点一下直接跳到对应系统页面。
 */
public class SettingsActivity extends Activity {

    /* 右栏滚动内容。旧版是整页唯一容器，改两栏后仍是右栏内容的挂点。 */
    private LinearLayout list;
    /* 右栏外层滚动容器：三级浏览要占满剩余高度，需临时关滚动+fillViewport。 */
    private ScrollView rightScroll;

    /*
     * m525：按用户要求删除「连接」（WebDAV/FTP）与「光鸭云盘」后，「网盘下载」二级
     * 只剩 蓝奏云 / 小飞机 / 文件管理，各自右栏挂一个内嵌 View（都带 ListView 与
     * 后台线程，切页签/切二级要 destroy）。m521 的连接三级浏览态随之移除。
     */

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            int[] remembered = savedInstanceState.getIntArray("settings_subs");
            if (remembered != null) System.arraycopy(remembered, 0, subSel, 0, Math.min(remembered.length, subSel.length));
        } else {
            // m30：跨启动记忆——冷启动从偏好恢复各页签的二级选中（进程内旋转
            // 仍走上面的 savedInstanceState，比偏好新鲜）。
            for (int i = 0; i < subSel.length; i++) subSel[i] = Prefs.settingsSub(this, i);
        }
        Prefs.migrateDualLayout(this);   // 幂等：桌面已迁过则空跑
        // m264：主页三个底栏开关并进负一屏那组共用键（幂等，桌面侧已迁过则空跑）。
        Prefs.migrateHomeDockSwitches(this);
        // m266：两个旧的底栏总闸键并入 GardenDockStore.enabled（幂等）。
        Prefs.migrateDockBarSwitches(this);
        // m517：高级功能删了「导航卡片」二级项，旧二级下标整体减 1（幂等）。
        Prefs.migrateSettingsSub517(this);
        // m519：一级页签在「其他设置」后插入「网盘」，原「关于桌面」4→5（幂等）。
        Prefs.migrateSettingsTab519(this);
        if (savedInstanceState == null) subSel[4] = Prefs.settingsSub(this, 4);
        buildUi();
        // m691：内容只在 onCreate 建一次，首次 onResume 不再重复 rebuild。
        rebuild();
        playEnter();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putIntArray("settings_subs", subSel);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // m691：onCreate 已重建过一次，首次 onResume 不再重复整页重建。
        if (firstResume) { firstResume = false; return; }
        // 从系统设置回来时状态可能变了，每次可见都重建而不是缓存
        rebuild();
        // m254：三键条显隐已收口到 AppDisplay 全局页面计数，这里不再手动 hide/show。
    }

    @Override
    protected void onDestroy() {
        // m691：滑入/滑出补间持有 motionRoot，销毁前掐断避免持有已销毁窗口
        if (pageMotion != null) {
            pageMotion.cancel();
            pageMotion = null;
        }
        if (motionRoot != null) {
            motionRoot.animate().withEndAction(null).cancel();
        }
        // m536：Activity 销毁时视图里的安装结果接收器/线程池要一起释放，
        // 否则 logcat 会报 IntentReceiverLeaked（实测注册了未注销）。
        // m693：方控诊断监听持有本页，销毁时必须摘掉，避免按键回调重建已销毁页面。
        // keymap removed
        /*
         * m706：页面销毁必须撤录制态。旧代码只清诊断监听，录制态留着 ——
         * 用户点过「录制按键」再返回，下一次方向盘按键会被当成录制吞掉，
         * 而且那份匿名 KeyCapture 强引用着这个 Activity（泄漏）。
         */
        // keymap removed
        super.onDestroy();
    }

    // ------------------------------------------------------------ 骨架

    /*
     * 一级页签。2026-11-03 照参考图把原来那条长列表拆成"左栏一级 + 右栏二级"。
     *
     * 为什么拆：这一页原来 14 条内容一列排下来要滚两屏多，而里面只有 4 条是
     * "配一次就不再动"的（默认桌面、天气城市、通知使用权、无障碍），其余都是
     * 会反复调的桌面外观。混在一起的结果是每次改个透明度都要从一堆权限条目
     * 中间翻过去 —— 拆页之后每页最多 7 条，一屏看得完。
     *
     * 只分 5 项不再往细拆：再拆就会出现"点进去只有一个开关"的空页。
     */
    // m520：一级「网盘」按用户口径改名「网盘下载」；二级在「连接」后加「网盘账号」
    // （预设网盘登录，模仿应用管家的账号凭据管理），逻辑下标 0=连接、1=网盘账号。
    private static final String[] TABS = {"桌面布局", "组件设置", "高级功能", "其他设置", "网盘下载", "关于桌面"};
    /*
     * 每个一级项下的二级分类（中栏，2026-11-07 参考野菜三段式）：
     * 左栏一级 → 中栏二级 → 右栏该二级的具体行（开关/调值行/卡片）。
     */
    private static final String[][] SUBS = {
            // UI106：主题色并入「全局设置」二级（主题色本来就是全局外观，不必独占一栏）。
            {"桌面布局", "Dock 栏", "全局设置", "应用列表", "负一屏"},
            // m213：组件透明移入「桌面布局 → 全局设置」（与字号/圆角/主题色同属全局外观）。
            {"音乐设置", "时间卡片", "昼夜切换", "主题壁纸", "组件关联", "导航卡片"},
            // m225：删「开机启动」二级（m210 起已无选项，只剩说明页）；自动任务由 idx3→idx2。
            // m479（用户「把导航卡片开关移动到高级功能内」+「单独一项：导航卡片」）：
            // 「导航卡片」从「组件设置 → 时间卡片」独立成这里的一级二级项。
            // 为什么单独建一栏、不并入三键导航：三键导航是"离开桌面后浮在屏幕
            // 边缘"的操控条，导航卡片是"导航时替换时钟"的卡片行为，两者语义不同，
            // 硬并在一页会让用户以为它们是同一个开关的两种形态。
            // m506（用户「参考嘟嘟哈弗增加方控映射」）：方控映射独立一栏。
            // m507（用户「高级功能增加全屏手势」）：全屏手势挂末尾 idx5。
            // m510（用户「高级功能增加车机应用沉浸，参考应用管家」）：车机应用沉浸挂末尾 idx6；m512 改名「应用沉浸」。
            {"小白点", "三键导航", "自动任务", "方控映射", "全屏手势", "应用沉浸"},
            {"显示控制", "检查权限", "连接设置", "维护与重置"},
            // m525：网盘下载二级 = 蓝奏云 / 小飞机 / 文件管理（连接与光鸭云盘已删）。
            {"蓝奏云", "小飞机", "文件管理"},
            {"关于"}
    };
    private static final int[] TAB_ICONS = {
            GlyphView.GLYPH_LAYOUT, GlyphView.GLYPH_WIDGET, GlyphView.GLYPH_NAV,
            GlyphView.GLYPH_DATA, GlyphView.GLYPH_CLOUD, GlyphView.GLYPH_INFO
    };
    /*
     * 中栏显示顺序（m21）：只排渲染顺序，SUBS 的逻辑下标与 pageXxx(sub) 路由的
     * 对齐关系（UI106 定）不动。排序口径 = 调得勤、看得见的排前：
     *   桌面布局：布局选择（页签本名）→ Dock 栏（宽度档位常调）→ 负一屏（m13 起
     *             九个批次的高频页）→ 全局设置 → 应用列表；
     *   组件设置：时间卡片（翻页样式/格子常调）→ 主题壁纸（m19 默认壁纸入口）
     *             → 昼夜切换 → 音乐设置 → 组件关联（配一次不再动）；
     *             m213：组件透明已移到「桌面布局 → 全局设置」，本栏不再有该项；
     *   高级功能：小白点 → 自动任务 → 三键导航（m225 删「开机启动」无选项项）；
     *   其他设置：显示控制（强制横屏/默认桌面/常亮）已在首位，原序即重要性序；
     *   关于：单项。
     */
    private static final int[][] SUB_ORDER = {
            {0, 1, 4, 2, 3},
            // m213：去掉组件透明（原 idx4），组件关联由 idx5→idx4。
            // m517：导航卡片独立成 idx5（挂在末尾，老项下标不动）。
            {1, 3, 2, 0, 4, 5},
            // m225：删开机启动（原 idx2）；自动任务 idx3→2，顺序 小白点→自动任务→三键导航。
            // m479：插入「导航卡片」为 idx2，自动任务顺延到 idx3。
            // 顺序 小白点(0) → 三键导航(1) → 导航卡片(2) → 自动任务(3)。
            // m506：方控映射挂在末尾 idx4，老项下标与顺序都不变。
            // m507：全屏手势挂末尾 idx5，老项下标与顺序都不变。
            // m510：车机应用沉浸挂末尾 idx6，m512 改名「应用沉浸」，老项下标与顺序都不变。
            // m517：导航卡片移到「组件设置」，高级功能删 idx2，后面各项顺延（自动任务 3→2，
            // 方控映射 4→3，全屏手势 5→4，应用沉浸 6→5），逻辑下标与顺序一并对齐。
            {0, 1, 2, 3, 4, 5},
            {0, 1, 2, 3},
            // m530：文件管理置顶——用户「打开就是文件管理」，显示顺序改为 文件管理/蓝奏云/小飞机。
            // 只改渲染顺序，SUBS/SUB_ORDER 的逻辑下标与 case4 路由不动（蓝奏云0/小飞机1/文件管理2）。
            {2, 0, 1},
            {0},
    };
    private static final int TAB_NAVIGATION = 2;

    /* 左栏宽。参考图是屏宽 21%，我们 731dp 的屏上 152dp 刚好放得下五个汉字。 */
    private static final int RAIL_W_DP = 152;
    /*
     * 中栏宽（m21）：148→118dp。中栏条目是 15sp 居中纯文字，最长「维护与重置」
     * 五字加选中态左缘竖条（3dp）与间距（8dp）约 86dp，再加左右 8dp 内边距
     * 102dp 就放得下，148dp 里常年空着四十多 dp。缩出来的宽度全部让给右栏
     * （weight=1 的选项列）——设置页的价值密度在右栏那列行上。
     */
    private static final int MID_W_DP = 118;
    /*
     * 卡片固定高。两列网格里高矮不一会让整行看着歪，宁可写死。
     *
     * 82 是"标题 + 最多两行副标题 + 上下 12dp 内边距"算出来的：88 时空出来的
     * 那 20 多 dp 全堆在卡底，五张卡排在一起像每张都少写了一行字。
     */
    private static final int CARD_H_DP = 82;

    private LinearLayout rail;
    private LinearLayout mid;
    private TextView pageTitle;
    private int tab;
    /* m691：整页内容层外壳（透明窗口下做横向滑入滑出）。 */
    private FrameLayout motionRoot;
    private PageMotion pageMotion;
    private boolean exiting;
    private boolean firstResume = true;
    /* 切换一级/二级时给右栏内容做短淡入过渡。 */
    private boolean contentTransitionPending;
    private static final int CONTENT_SWITCH_MS = 100;
    /* 左栏固定条目（0=返回桌面，1..TABS.length=一级页签），重建只更新选中态与警告点。 */
    private GradientDrawable[] railBgs;
    private GradientDrawable[] railBarBgs;
    private View[] railBars;
    private GlyphView[] railGlyphs;
    private TextView[] railLabels;
    private View[] railDots;
    /* 中栏已构建的一级页签下标与条目引用；同一页签内切二级只更新选中态。 */
    private int midBuiltTab = -1;
    private TextView[] midItems;
    private GradientDrawable[] midBgs;
    private GradientDrawable[] midBars;
    private int[] midLogical;
    /* m535：本次页面生命周期内是否已申请过写存储权限，防止拒绝后在 rebuild 里反复弹窗。 */
    private boolean askedStoragePerm;
    /* 每个一级项下选中的二级下标（会话内记忆，不落盘）。 */
    private final int[] subSel = new int[TABS.length];

    private void buildUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN);
        try {
            getWindow().setStatusBarColor(Ui.BG);
            getWindow().setNavigationBarColor(Ui.BG);
        } catch (Throwable ignore) {
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int bottom = insets.getSystemWindowInsetBottom();
                int left = insets.getSystemWindowInsetLeft();
                int right = insets.getSystemWindowInsetRight();
                if (v.getPaddingBottom() != bottom || v.getPaddingRight() != right
                        || v.getPaddingLeft() != left) {
                    v.setPadding(left, 0, right, bottom);
                }
                return insets;
            }
        });

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        // 左栏：返回桌面 + 五个页签。条目在 rebuild 里重建（选中态和警告点都随状态变）
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        // 黑白分层（2026-11-10 用户要求）：左栏 = BG_SOFT（亮一档），中/右栏内容区
        // = BG（暗态最黑/日态灰绿），行卡浮在内容区上——三个纵向层次各归各位。
        rail.setBackgroundColor(Ui.BG_SOFT);
        int rp = Ui.dp(this, 8);
        rail.setPadding(rp, Ui.dp(this, 10), rp, Ui.dp(this, 10));
        body.addView(rail, new LinearLayout.LayoutParams(
                Ui.dp(this, RAIL_W_DP), ViewGroup.LayoutParams.MATCH_PARENT));

        // 中栏：二级分类（参考野菜三段式的中列），条目在 rebuildMid 里重建
        mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        body.addView(mid, new LinearLayout.LayoutParams(
                Ui.dp(this, MID_W_DP), ViewGroup.LayoutParams.MATCH_PARENT));

        // 右栏：页标题固定，内容独立滚动
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(Ui.dp(this, 22), Ui.dp(this, 16), Ui.dp(this, 22), 0);

        pageTitle = new TextView(this);
        Ui.textSize(pageTitle, 24);
        pageTitle.setTextColor(Ui.TEXT);
        pageTitle.setTypeface(Ui.typeface(2));
        right.addView(pageTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // UI107：标题下的灰色摘要行（「其他设置 · 显示、权限…」）整行删除——
        // 二级名本身已说明位置，左中右三栏结构让摘要成了每页重复的冗余。

        ScrollView sc = new ScrollView(this);
        rightScroll = sc;
        sc.setVerticalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        // 功能行统一间隔：透明中缝 divider 给每两行之间固定 16dp 空隙。
        // 2026-11-11 由 8dp 提到 16dp：行圆角是 12dp，8dp 间隙比圆角还小，
        // 上下两张白卡的弧会咬在一起看着像重叠；同类行另由 SettingsGroup 收进
        // 一张分组卡，这里的大小只负责「没分组的行」与「组与组之间」的留白。
        list.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        list.setDividerDrawable(new android.graphics.drawable.InsetDrawable(
                new android.graphics.drawable.ColorDrawable(0x00000000),
                0, Ui.dp(this, 8), 0, Ui.dp(this, 8)));
        list.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 26));
        sc.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        right.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        body.addView(right, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // m691：整页放进透明外壳里做横向滑入；窗口透明后渐隐退出能直接露出下层桌面/应用页。
        motionRoot = new FrameLayout(this);
        motionRoot.setBackgroundColor(0x00000000);
        motionRoot.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(motionRoot);
    }

    /** m691：与负一屏/应用页同口径的横向滑入（320dp / 260ms / Decelerate 1.5）。 */
    private void playEnter() {
        if (motionRoot == null) return;
        pageMotion = new PageMotion(motionRoot, PageMotion.HORIZONTAL, 1f, null, 0f);
        pageMotion.setEnterFromTop(false);
        pageMotion.setEnterOffsetPx(Ui.dp(this, PageMotionPolicy.PAGE_SLIDE_DP));
        pageMotion.setEntryDurationMs(PageMotionPolicy.enterDurationMs(true));
        pageMotion.enter();
    }

    /** m691：统一入口；不传系统默认转场，由设置页自己滑入。 */
    public static void open(Context c) {
        if (c == null) return;
        try {
            Intent i = new Intent(c, SettingsActivity.class);
            if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // m697：告诉桌面「上面叠的是自家页面」——回前台才敢跳过整棵组件树重建
            HomeActivity.noteOwnPageOpened();
            c.startActivity(i);
            if (c instanceof Activity) ((Activity) c).overridePendingTransition(0, 0);
        } catch (Throwable ignore) {
        }
    }

    /** m692：退出统一为整页渐隐（不再右滑），系统返回与「返回桌面」按钮共用一套观感。 */
    @Override
    public void finish() {
        exitFade(new Runnable() {
            @Override public void run() { finishNow(); }
        });
    }

    /**
     * m692：整页 alpha 1→0（150ms、Decelerate(1.5f)）后执行收尾。
     * 为什么只做渐隐：窗口是透明的，渐隐能直接露出下层桌面；右滑在这种
     * 直接回桌面的语义里像「关页」而不像「回去」，与负一屏/应用页的退场也不一致。
     */
    private void exitFade(final Runnable done) {
        if (exiting) return;
        if (isFinishing() || isDestroyed() || motionRoot == null || !motionRoot.isAttachedToWindow()) {
            if (done != null) done.run();
            return;
        }
        exiting = true;
        if (pageMotion != null) pageMotion.cancel();
        motionRoot.animate().withEndAction(null).cancel();
        motionRoot.animate()
                .alpha(0f)
                .setDuration(PageMotionPolicy.EXIT_FADE_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator(PageMotionPolicy.ENTER_DECEL))
                .withEndAction(done)
                .start();
    }

    private void finishNow() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    // ------------------------------------------------------------ 列表构建

    private void rebuild() {
        if (list == null) return;
        Ui.textSize(pageTitle, 24);

        final boolean navWarnFixed = true;
        boolean navWarn = false;

        tab = Prefs.settingsTab(this);
        if (tab < 0 || tab >= TABS.length) tab = 0;

        // m535：网盘下载落点与应用管家一致（公共 Download 根目录），需要写外部存储权限。
        // 只在第一次进「网盘下载」时申请一次；拒绝后不反复弹，NetDiskStore 自动回落到
        // 应用外部目录 netdisk，下载仍然可用。
        if (tab == 4 && !askedStoragePerm
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            askedStoragePerm = true;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
        }

        // m691：左栏/中栏固定建一次，之后只做增量选中态更新，不再每次 rebuild 全量 removeAllViews。
        ensureRail();
        updateRail(navWarn);

        // 中栏：二级分类（选中态随一级走；越界复位）
        String[] subs = SUBS[tab];
        if (subSel[tab] < 0 || subSel[tab] >= subs.length) {
            subSel[tab] = 0;
            Prefs.setSettingsSub(this, tab, 0);   // m30：复位同步偏好
        }
        ensureMid();
        updateMid();

        pageTitle.setText(subs[subSel[tab]]);

        // 重建会移除右栏所有 View，先停掉旧网盘/文件管理视图的后台线程，避免回调改已移除的列表
        // m521：网盘/文件管理视图要占满右栏剩余高度让 ListView 能滚；普通设置页恢复可滚动 + 内容高。
        // 根因：ScrollView 里 WRAP_CONTENT 的 list 会让内部 MATCH_PARENT ListView 只测出一行高。
        boolean fullHeight = tab == 4;
        if (rightScroll != null) {
            rightScroll.setFillViewport(fullHeight);
            android.view.ViewGroup.LayoutParams lp = list.getLayoutParams();
            lp.height = fullHeight
                    ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
            list.setLayoutParams(lp);
        }
        list.removeAllViews();
        int sub = subSel[tab];
        switch (tab) {
            case 0:
                Pages.populateDesk(this, list, sub, this::rebuild);
                break;
            case 1:
                Pages.populateWidgets(this, list, sub, this::rebuild);
                break;
            case TAB_NAVIGATION:
                Pages.populateNav(this, list, sub, this::rebuild);
                break;
            case 3:
                Pages.populateData(this, list, null, sub, this::rebuild);
                break;
            case 4:
                // m525：二级 0=蓝奏云、1=小飞机、2=文件管理（连接与光鸭云盘已删）。
                if (sub >= 2) {
                    // netdisk removed
                                    } else {
                    String provider = "";
                    // netdisk removed
                                    }
                break;
            default:
                Pages.populateAbout(this, list);
                break;
        }
        // m691：切一级/二级时右栏短淡入+微位移；其余重建保持原样不闪。
        list.animate().cancel();
        if (contentTransitionPending) {
            contentTransitionPending = false;
            list.setAlpha(0f);
            list.setTranslationY(Ui.dp(this, 6));
            list.animate().alpha(1f).translationY(0f)
                    .setDuration(CONTENT_SWITCH_MS)
                    .setInterpolator(new DecelerateInterpolator(PageMotionPolicy.ENTER_DECEL))
                    .start();
        } else {
            list.setAlpha(1f);
            list.setTranslationY(0f);
        }
    }

    /*
     * 中栏条目：纯文字（选中 = 左缘主题色竖条 + 主题色文字 + 主题色淡底），点击切换二级并重建右栏。
     * m691：条目只在切换一级页签时重建，同一页签内切换二级只更新选中态。
     */
    private void ensureMid() {
        if (midBuiltTab == tab && midItems != null) return;
        mid.removeAllViews();
        String[] subs = SUBS[tab];
        int[] order = subOrder();
        int n = order.length;
        midItems = new TextView[n];
        midBgs = new GradientDrawable[n];
        midBars = new GradientDrawable[n];
        midLogical = new int[n];
        for (int i = 0; i < n; i++) {
            final int idx = order[i];
            midLogical[i] = idx;
            TextView t = new TextView(this);
            t.setText(subs[idx]);
            Ui.textSize(t, 15);
            t.setGravity(Gravity.CENTER);
            GradientDrawable bg = Ui.rounded(0x00000000, Ui.dpf(this, 12));
            t.setBackground(bg);
            GradientDrawable bar = new GradientDrawable();
            bar.setCornerRadius(Ui.dpf(this, 2));
            bar.setSize(Ui.dp(this, 3), Ui.dp(this, 18));
            t.setCompoundDrawablePadding(Ui.dp(this, 8));
            t.setMinHeight(Ui.dp(this, 52));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < n - 1) lp.bottomMargin = Ui.dp(this, 6);
            mid.addView(t, lp);
            midItems[i] = t;
            midBgs[i] = bg;
            midBars[i] = bar;
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { switchSub(idx); }
            });
        }
        midBuiltTab = tab;
    }

    private void updateMid() {
        if (midItems == null || midLogical == null) return;
        int sel = subSel[tab];
        for (int i = 0; i < midItems.length; i++) {
            boolean selected = midLogical[i] == sel;
            midBgs[i].setColor(selected ? Ui.alpha(Ui.ACCENT, 0.10f) : 0x00000000);
            midBars[i].setColor(Ui.ACCENT);
            midItems[i].setTextColor(selected ? Ui.ACCENT : Ui.TEXT_DIM);
            midItems[i].setTypeface(selected ? Ui.typeface(2) : Typeface.DEFAULT);
            midItems[i].setCompoundDrawablesRelativeWithIntrinsicBounds(
                    selected ? midBars[i] : null, null, null, null);
        }
    }

    private void switchSub(int idx) {
        if (subSel[tab] == idx) return;
        clearLevel3();   // 换二级项也要退出网盘三级，避免错停
        subSel[tab] = idx;
        Prefs.setSettingsSub(this, tab, idx);   // m30：跨启动记忆
        contentTransitionPending = true;
        rebuild();
        scrollToTop();
    }

    /* 防御：置换表长度与 SUBS 不齐时退回自然顺序，别让中栏丢条目。 */
    private int[] subOrder() {
        int[] o = (tab >= 0 && tab < SUB_ORDER.length) ? SUB_ORDER[tab] : null;
        if (o == null || o.length != SUBS[tab].length) {
            o = new int[SUBS[tab].length];
            for (int i = 0; i < o.length; i++) o[i] = i;
        }
        return o;
    }

    /** m691：左栏固定建一次（返回桌面 + 一级页签）；之后只改选中态与警告点。 */
    private void ensureRail() {
        if (rail.getChildCount() > 0) return;
        int n = TABS.length + 1;
        railBgs = new GradientDrawable[n];
        railBarBgs = new GradientDrawable[n];
        railBars = new View[n];
        railGlyphs = new GlyphView[n];
        railLabels = new TextView[n];
        railDots = new View[n];
        rail.addView(logRailBounds(createRailItem(0, GlyphView.GLYPH_BACK, "返回桌面",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // m694：从应用页进来时先把下层应用页静默收掉，渐隐透出的直接是桌面，不再先闪一下应用页
                        AppDrawerActivity.dismissForHome();
                        // m697：从负一屏经应用页进来时，下层还压着负一屏——只 finish 会退到负一屏而不是桌面
                        // （m696 去掉 HOME 跳转后实测）。把负一屏也静默收掉，栈只剩 Home → 设置。
                        GardenActivity.dismissForHome();
                        // m696：不再额外发 GlobalActions.home —— finish 后系统自然回到下层 Home，
                        // 省掉一次 onNewIntent + 二次 onResume 的 ~130ms 空档；渐隐结束才 finish，避免桌面在透明页下直接跳出来
                        exitFade(new Runnable() {
                            @Override public void run() {
                                finishNow();
                            }
                        });
                    }
                }), "返回桌面"));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            rail.addView(logRailBounds(createRailItem(i + 1, TAB_ICONS[i], TABS[i],
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) { switchTab(idx); }
                    }), TABS[i]));
        }
    }

    private View createRailItem(int slot, int glyph, String label, View.OnClickListener click) {
        LinearLayout it = new LinearLayout(this);
        it.setOrientation(LinearLayout.HORIZONTAL);
        it.setGravity(Gravity.CENTER_VERTICAL);
        int hp = Ui.dp(this, 12);
        it.setPadding(hp, 0, hp, 0);

        boolean isBack = (slot == 0);
        GradientDrawable bg;
        if (isBack) {
            // m761：方案 3 —— 极简悬浮卡片（Polestar 风），纯白/深灰实心底 + 细描边 + 轻投影。
            bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(this, 14));
            bg.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.EDGE, 0.9f));
        } else {
            bg = Ui.rounded(0x00000000, Ui.dpf(this, 12));
        }
        it.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.08f)), bg, null));
        if (isBack) {
            it.setElevation(Ui.dpf(this, 2));
        }
        it.setClickable(true);
        it.setOnClickListener(click);
        // m738/m740/m757：「返回桌面」56dp + 8dp 间隔，其余 6 项 48dp + 4dp，
        // 总高 376dp 落在 720px(411.4dp) 屏内留足上下呼吸，避免「关于桌面」被裁切。
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, isBack ? 56 : 48));
        lp.bottomMargin = Ui.dp(this, isBack ? 8 : 4);
        it.setLayoutParams(lp);

        View bar = new View(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setCornerRadius(Ui.dpf(this, 2));
        bar.setBackground(barBg);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                Ui.dp(this, 3), Ui.dp(this, 24));
        blp.rightMargin = Ui.dp(this, 6);
        it.addView(bar, blp);

        GlyphView g = new GlyphView(this, glyph);
        int iconDp = isBack ? 20 : 22;
        it.addView(g, new LinearLayout.LayoutParams(Ui.dp(this, iconDp), Ui.dp(this, iconDp)));

        TextView t = new TextView(this);
        t.setText(label);
        Ui.textSize(t, isBack ? 15 : 14);
        if (isBack) {
            t.setTypeface(Ui.typeface(2));
            t.setLetterSpacing(0.02f);
        }
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 10);
        it.addView(t, tlp);

        View dot = null;
        // 警告点只挂在「其他设置」（tab==3 -> slot==4）这一项上，指出权限状态在哪看
        if (slot == 4) {
            dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(Ui.WARM);
            dot.setBackground(d);
            dot.setVisibility(View.GONE);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 6), Ui.dp(this, 6));
            dlp.leftMargin = Ui.dp(this, 6);
            it.addView(dot, dlp);
        }

        railBgs[slot] = bg;
        railBarBgs[slot] = barBg;
        railBars[slot] = bar;
        railGlyphs[slot] = g;
        railLabels[slot] = t;
        railDots[slot] = dot;
        return it;
    }

    private void updateRail(boolean navWarn) {
        if (railBgs == null) return;
        for (int slot = 0; slot < railBgs.length; slot++) {
            if (slot == 0) {
                // m761：保留「返回桌面」极简悬浮白卡样式，随昼夜切换自动更新底色/描边/字色。
                railBgs[0].setColor(Ui.CARD_HI);
                railBgs[0].setStroke(Ui.dp(this, 1), Ui.alpha(Ui.EDGE, 0.9f));
                railBars[0].setVisibility(View.GONE);
                railGlyphs[0].setGlyphColor(Ui.TEXT);
                railLabels[0].setTextColor(Ui.TEXT);
                railLabels[0].setTypeface(Ui.typeface(2));
                continue;
            }
            boolean selected = (slot - 1) == tab;
            railBgs[slot].setColor(selected ? Ui.alpha(Ui.ACCENT, 0.10f) : 0x00000000);
            railBarBgs[slot].setColor(Ui.ACCENT);
            railBarBgs[slot].setCornerRadius(Ui.dpf(this, 2));
            railBars[slot].setVisibility(selected ? View.VISIBLE : View.GONE);
            railGlyphs[slot].setGlyphColor(selected ? Ui.ACCENT : Ui.TEXT_DIM);
            railLabels[slot].setTextColor(selected ? Ui.ACCENT : Ui.TEXT_DIM);
            railLabels[slot].setTypeface(Ui.typeface(selected ? 2 : 1));
            if (railDots[slot] != null) {
                railDots[slot].setVisibility((slot == 4 && navWarn) ? View.VISIBLE : View.GONE);
            }
        }
    }

    private void switchTab(int idx) {
        if (tab == idx) return;
        clearLevel3();   // 换一级页签必须退掉网盘三级
        tab = idx;
        Prefs.setSettingsTab(SettingsActivity.this, idx);
        contentTransitionPending = true;
        midBuiltTab = -1;   // 中栏条目随一级页签更换，必须重建
        rebuild();
        scrollToTop();
    }

    // ------------------------------------------------------------ 各页内容

    // ------------------------------------------------------------ 参考图行型：开关行 / 调值行

    /*
     * 参考野菜设置行（2026-11-07 三段式）：标签(+说明)在左、pill 开关在右。
     * 开关共用自绘 ToggleRow，点按整行都会翻转。
     */
    public View switchRow(String label, String sub, boolean checked, boolean enabled,
                           final View.OnClickListener toggle) {
        android.view.View row =
                new cn.aomcarfiled.ui.ToggleRow(this, label, sub, checked, enabled, toggle);
        logRowBounds(row, label);
        return row;
    }

    /**
     * m698：调试包把这一行的屏幕矩形打进 logcat。
     *
     * <p>为什么需要：设置页是全自绘（行不是 TextView 栈出来的），而本机
     * {@code uiautomator dump} 在这套模拟器镜像上直接报 {@code null root node}
     * （系统设置页也一样），拿不到任何 bounds。验收要点「Dock 宽度」这种行时
     * 只能靠坐标试错，一次要撞十几次。打一行矩形就能一次点中，且只存在于 debug 包。
     */
    /** m698：左栏项也打一次矩形（「桌面布局」这类一级页签只能靠它定位）。 */
    private View logRailBounds(View item, String label) {
        logRowBounds(item, "rail:" + label);
        return item;
    }

    private void logRowBounds(final android.view.View row, final String label) {
        if (!BuildConfig.DEBUG) return;
        row.postDelayed(new Runnable() {
            @Override public void run() {
                if (row.getWidth() == 0) return;
                int[] xy = new int[2];
                row.getLocationOnScreen(xy);
                android.util.Log.d("aomcarfiled.SetRow", label + " ["
                        + xy[0] + "," + xy[1] + "][" + (xy[0] + row.getWidth())
                        + "," + (xy[1] + row.getHeight()) + "]");
            }
        }, 900);   // 900ms：等左栏/内容层的滑入补间跑完再量，否则取到的是动画中间态的矩形
    }

    /*
     * 设置值行（m608 排版重做）：左图标槽 + 标签 + 右侧值 + 矢量箭头。
     *
     * 改前三件糟心事：①没有图标，65 行全是纯文字，扫读只能靠读字；
     * ②"进入下级"用的是字符 "›"，字号 16sp，与箭头位置/粗细都不受控；
     * ③圆角 12dp 与其它按钮不一致。
     *
     * 现在：图标槽固定 20dp（宽度固定才好对齐，没配图标也画中性 info，
     * 不能留空），箭头换成 10dp 矢量（RowGlyph.G_CHEVRON，1 网格线宽），
     * 行内距按 ButtonTokens.ROW_DP 48dp 口径。
     */
    public View valueRow(String label, String value, int valueColor,
                          final View.OnClickListener open) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(cn.aomcarfiled.ui.Ui.pressable(this));
        row.setMinimumHeight(Ui.dp(this, cn.aomcarfiled.ui.ButtonTokens.ROW_DP));
        int padH = Ui.dp(this, 14);
        row.setPadding(padH, Ui.dp(this, 10), padH, Ui.dp(this, 10));

        // m626：右栏不再画行图标（见 ToggleRow 的同类说明）。槽位一并撤掉，
        // 文字直接贴 14dp 内距起排，否则会留下一条 30dp 空白让整栏看起来"缺了什么"。

        TextView l = new TextView(this);
        l.setText(label);
        Ui.textSize(l, 15);
        l.setTextColor(Ui.TEXT);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(l, llp);

        TextView v = new TextView(this);
        v.setText(value);
        Ui.textSize(v, 13);
        v.setTextColor(valueColor == 0 ? Ui.TEXT_DIM : valueColor);
        v.setSingleLine(true);
        row.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        android.widget.ImageView chev = new android.widget.ImageView(this);
        chev.setImageDrawable(new cn.aomcarfiled.ui.RowIconDrawable(
                cn.aomcarfiled.ui.RowGlyph.G_CHEVRON, Ui.TEXT_FAINT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(this, 10), Ui.dp(this, 10));
        clp.leftMargin = Ui.dp(this, 6);
        row.addView(chev, clp);
        row.setOnClickListener(open);
        // m698：自绘行对读屏与自动化都没有名字，补上标签本身
        row.setContentDescription(value == null || value.length() == 0
                ? label : label + "，" + value);
        logRowBounds(row, label);
        return row;
    }

    /**
     * m693：只读信息行（无箭头、不可点），给方控诊断这类「只展示不操作」的状态用。
     * 值用纵向换行而不是单行截断——失败原因可能较长，宁可多占一行也不能被裁掉半截。
     */
    public View infoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(this, 14);
        row.setPadding(padH, Ui.dp(this, 10), padH, Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, cn.aomcarfiled.ui.ButtonTokens.ROW_DP));
        TextView l = new TextView(this);
        l.setText(label);
        Ui.textSize(l, 12);
        l.setTextColor(Ui.TEXT_FAINT);
        row.addView(l, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = new TextView(this);
        v.setText(value == null ? "" : value);
        Ui.textSize(v, 13);
        v.setTextColor(Ui.TEXT);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(this, 2);
        row.addView(v, vlp);
        return row;
    }

    /** 免费版已移除方控诊断页。 */
    public boolean isKeyMapPage() {
        return false;
    }

    /**
     * m626 起右栏不再调用本方法（图标已整体撤掉）。
     *
     * 保留实现只为两件事：① 万一日后想恢复「只在命中语义时画」有现成代码；
     * ② 离线套件 settings_icons 仍可核对 RowIconPolicy 映射表本身没退化。
     * 任何新增行不要再调它 —— 那会重新引入"近一半行挂无意义图标"的问题。
     */
    private android.view.View glyphSlot(String label) {
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageDrawable(new cn.aomcarfiled.ui.RowIconDrawable(
                cn.aomcarfiled.ui.RowGlyph.forLabel(label), Ui.TEXT));
        iv.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(this, 20), Ui.dp(this, 20)));
        return iv;
    }

    // ------------------------------------------------------------ M6：字号 / 亮屏 / 备份

    public static final int REQ_PHOTO = 9103;
    public static final int REQ_LOC = 9104;
    public static final int REQ_MUSIC_APP = 9105;
    public static final int REQ_MAP_APP = 9106;
    public static final int REQ_TIME_APP = 9107;
    public static final int REQ_STORAGE = 9108;

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_STORAGE) {
            // 授权结果决定 NetDiskStore 的落点：给了就写公共 Download，没给回落应用目录。
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, granted
                    ? "已授权：文件保存到 Download 目录"
                    : "未授权：文件保存到应用目录，文件管理页显示完整路径", Toast.LENGTH_SHORT).show();
            rebuild();
            return;
        }
        if (req == REQ_LOC) {
            Toast.makeText(this, results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED
                    ? "定位权限已授权" : "未授权：定位相关功能保持「无权限」", Toast.LENGTH_SHORT).show();
            rebuild();
        }
    }





    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (false) {
            rebuild(); return;
        }
        if (cn.aomcarfiled.ui.WallpaperSettings.onActivityResult(this, req, res, data)) { rebuild(); return; }
        if (cn.aomcarfiled.ui.BallSettings.onActivityResult(this, req, res, data)) { rebuild(); return; }
        if (Pages.onAssociationResult(this, req, res, data)) { rebuild(); return; }
        if (req == SettingsActivity.REQ_PHOTO && res == RESULT_OK) {
            Pages.onWallpaperPhoto(this, data, this::rebuild);
        }
    }























    public void section(SettingsActivity a, LinearLayout list, String name) {
        // 标题样式只有一份：ui 包里的分组卡与这里的独立标题共用，别改出两套字号。
        cn.aomcarfiled.ui.SettingsGroup.head(list, name);
    }

    /*
     * 只在切换一级/二级页签时把右栏滚回顶部：分组标题排在页首，沿用上一页的滚动
     * 偏移会让人以为这一页没分组。开关触发的 rebuild 不复位，否则拨一次开关就跳回页首。
     */
    private void scrollToTop() {
        if (list.getParent() instanceof ScrollView) ((ScrollView) list.getParent()).scrollTo(0, 0);
    }

    private TextView rowTitle(String title) {
        TextView t = new TextView(this);
        t.setText(title);
        Ui.textSize(t, 15);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Ui.typeface(2));
        return t;
    }

    private TextView rowSub(String sub) {
        TextView t = new TextView(this);
        t.setText(sub);
        Ui.textSize(t, 11);
        t.setTextColor(Ui.TEXT_FAINT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 4);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView valueText(String v, int color) {
        TextView t = new TextView(this);
        t.setText(v);
        Ui.textSize(t, 12);
        t.setTextColor(color);
        t.setTypeface(Ui.typeface(2));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    public View aboutCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        box.setPadding(p, p, p, p);
        GradientDrawable bg = Ui.rounded(Ui.alpha(Ui.CARD, 0.55f), Ui.dpf(this, 14));
        bg.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.EDGE, 0.8f));
        box.setBackground(bg);

        // m145：项目正式更名「傲桌面-CarFileD」——关于页头部放官方 logo 与新名；
        // m161：用户要求补充改名「傲哈桌面-CarFileD」——关于页显示名同步更新；
        // m658：用户要求「关于桌面增加版本号更新和日期」——版本行重新加回，
        // 版本号读 PackageManager（不引 R/BuildConfig），更新日期取 AppInfo 构建期常量。
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        // m145b：logo 走 assets——本仓 Java 零 R 引用（离线检查裸源码编译，
        // R 类只在 gradle 构建期生成，引用 R 会挂 RegistryMigrateCheck 的编译）。
        // m201：文件换无损 WebP（29,709 B -> 17,634 B），像素逐点相同。
        try {
            logo.setImageBitmap(android.graphics.BitmapFactory.decodeStream(
                    getAssets().open("brand_logo.webp")));
        } catch (Throwable t) {
            logo.setVisibility(View.GONE);
        }
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
        TextView name = new TextView(this);
        name.setText("傲哈桌面-CarFileD");
        Ui.textSize(name, 16);
        name.setTextColor(Ui.TEXT);
        name.setTypeface(Ui.typeface(2));
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.leftMargin = Ui.dp(this, 12);
        head.addView(name, nameLp);
        box.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView d = rowTextView(cn.aomcarfiled.data.AppInfo.ABOUT_DESC);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        box.addView(d, lp);

        // m658：版本号 / 更新日期两行，沿用说明文字的小字风格，不加新卡片。
        String verName = null;
        long verCode = -1L;
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            verName = pi.versionName;
            verCode = pi.versionCode;
        } catch (Throwable ignore) {
        }
        TextView ver = rowTextView(cn.aomcarfiled.data.AppInfo.versionLine(verName, verCode));
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        verLp.topMargin = Ui.dp(this, 6);
        box.addView(ver, verLp);
        TextView update = rowTextView(cn.aomcarfiled.data.AppInfo.dateLine());
        LinearLayout.LayoutParams updateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        updateLp.topMargin = Ui.dp(this, 2);
        box.addView(update, updateLp);
        TextView qq = rowTextView(cn.aomcarfiled.data.AppInfo.QQ_GROUP);
        LinearLayout.LayoutParams qqLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qqLp.topMargin = Ui.dp(this, 2);
        box.addView(qq, qqLp);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.topMargin = Ui.dp(this, 12);
        box.setLayoutParams(boxLp);
        return box;
    }

    private TextView rowTextView(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        Ui.textSize(t, 11);
        t.setTextColor(Ui.TEXT_FAINT);
        t.setLineSpacing(Ui.dpf(this, 3), 1f);
        return t;
    }

    // ------------------------------------------------------------ 状态查询

    /*
     * 是否拿到通知使用权。
     *
     * 用 Settings.Secure 的扁平串而不是 NotificationManager.getEnabledListenerPackages()：
     * 后者是 API 27 才加的，在 5.x 上会直接抛 NoSuchMethodError —— 而这正是本版的目标机型。
     */
    public boolean hasNotificationAccess() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(),
                    "enabled_notification_listeners");
            return flat != null && flat.contains(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------ 跳转

    public void openHomeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            return;
        } catch (Throwable ignore) {
        }
        openSafe(Settings.ACTION_SETTINGS);
    }

    public void openSafe(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Throwable t) {
            toast("这台设备没有这个设置页：" + action);
        }
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /* m525：切页签/切二级时只清标记；视图重建时已在 rebuild 开头 destroy。 */
    private void clearLevel3() {
        // 连接三级浏览已随「连接」一起删除；保留空方法避免调用点散落改动。
    }

    @Override
    public void onBackPressed() {
        /*
         * 先关浮层，再退网盘二级内的子目录（蓝奏云/小飞机进了子目录时先退父目录），
         * 最后关页面。车机无系统返回键，但外接键盘/部分 ROM 仍会触发。
         */
        if (Sheet.dismissTop()) return;
        // netdisk removed
        super.onBackPressed();
    }
}
