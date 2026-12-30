package cn.aomcarfiled;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import cn.aomcarfiled.compat.MapFloat;
import cn.aomcarfiled.compat.MapLauncher;
import cn.aomcarfiled.compat.AmapShortcut;
import cn.aomcarfiled.compat.NavReturnHome;
import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.garden.GardenView;
import cn.aomcarfiled.ui.LyricMenu;
import cn.aomcarfiled.ui.WallpaperController;
import cn.aomcarfiled.ui.Ticker;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.ui.DotButton;
import cn.aomcarfiled.ui.NavModeButton;
import cn.aomcarfiled.garden.GardenSystemToggles;
import cn.aomcarfiled.dock.DockMetrics;

/**
 * 负一屏（菜园 + 媒体沉浸）。
 *
 * 壁纸与桌面、应用页共用WallpaperController；静态、轮播、系统壁纸同步选择。
 * 仅前台更换当前图片，夜间由公共策略加暗。
 *
 * 心跳在这里接管：桌面上的组件各 tick 各的，菜园没有组件，
 * 时钟、进度条、媒体轮询都吃同一条 1s 心跳。
 */
public class GardenActivity extends Activity {
    // m682：负一屏是半透明窗口（Theme.LegacyHome.Page），动画壁纸与静态/视频壁纸同口径
    // （m233），统一透出 HomeActivity 的单一 SceneBackdropView。不再自建第二层
    // SceneBackdropView，避免返回主页时暴露主页冻结在进页时刻的旧帧导致火车倒退。


    private GardenView view;

    /**
     * m697：当前存活的负一屏实例（弱引用，不持有）。
     *
     * <p>为什么要这个后门：设置页左栏第一项是「返回桌面」，用户点它期望的一定是桌面。
     * 从负一屏进应用页、再进设置时任务栈是 Home → 负一屏 → 设置，设置只 finish 会退到
     * 负一屏（m696 去掉 GlobalActions.home 之后实测如此）。让设置页在退场时顺手把负一屏
     * 静默收掉，栈只剩 Home → 设置，退出来就是桌面，且不用多发一次 HOME 跳转。
     */
    private static java.lang.ref.WeakReference<GardenActivity> sAlive;

    /** m697：设置页「返回桌面」调用——静默结束负一屏，不播退场动画。 */
    public static void dismissForHome() {
        java.lang.ref.WeakReference<GardenActivity> ref = sAlive;
        GardenActivity act = ref == null ? null : ref.get();
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        act.finishSilently();
    }

    /**
     * m697：不走 animateBottomRow / 左滑那套退场，直接结束。
     *
     * 设置页正在上层渐隐，负一屏底下的退场动画根本看不见，跑了只是白占帧；
     * exitFinished 置位同时挡住 onStop 里那条兜底重复 finish。
     */
    private void finishSilently() {
        if (exitFinished) return;
        closing = true;
        exitFinished = true;
        if (contentAnimator != null) {
            contentAnimator.cancel();
            contentAnimator = null;
        }
        super.finish();
        overridePendingTransition(0, 0);
    }
    private DotButton appsButton;
    /** m162：九点钮右侧的全屏导航模式切换钮（显隐跟设置开关，点击切模式）。 */
    private NavModeButton navModeButton;
    /** m64：底排统一 dock 栏底板——九点钮/格子/开关/音乐卡共用一块底板。 */
    private View dockPlate;
    private cn.aomcarfiled.garden.GardenDockSlots gardenDockSlots;
    private cn.aomcarfiled.garden.GardenSystemToggles gardenSystemToggles;
    private cn.aomcarfiled.garden.GardenMusicCard gardenMusicCard;
    /** 2026-11-18：底排「回家 / 上班」紧凑双图标导航组，插在开关与音乐卡之间。 */
    private cn.aomcarfiled.widget.NavButtonsWidget gardenNavButtons;
    /** 长按音量钮弹出的临时竖音量条（2026-11-13）。 */
    private cn.aomcarfiled.garden.GardenVolumePopup gardenVolumePopup;
    /** 音量条显示时的透明拦截层：点条外空白处收起音量条。 */
    private View volumeDismiss;
    /** 横屏导航栏占掉的左侧安全边：整排按钮统一顶开，别只挪九点钮。 */
    private int uiLeftInset;
    /** 右侧/底部安全边（m135）：底板右沿、音乐卡右沿与九点钮底距同源。 */
    private int uiRightInset, uiBottomInset;
    /** m35 组件级切页：底部一排四组件，动画同参数整组平移/淡隐，壁纸不参与。 */
    private static final long ROW_IN_MS = 260, ROW_OUT_MS = 150, SETTLE_MS = 110;
    /**
     * m36 方向修正：负一屏是「桌面右滑打开 / 本页左滑退出」，组件必须与手势同向——
     * 从屏幕左侧滑入（-X → 0），向左滑出（0 → -X）。旧版取 +X 把进入做成
     * 「自右往左」、退出做成「往右撤」，跟手又取 -dx，三处方向都与手势相反。
     */
    private static final int ROW_SLIDE_DP = 320;
    /** 底部栏的隐藏位：屏幕左侧（负 translationX），进入起点与退出终点共用。 */
    private int rowOutX() { return -Ui.dp(this, ROW_SLIDE_DP); }

    /**
     * 真实窗口宽度（px）——绝对坐标的唯一基准。
     *
     * 2026-11-22 用户「负一屏 Dock 栏没有正常铺满画面，悬浮高德也用不了」。
     * 这台车机上 {@code getResources().getDisplayMetrics().widthPixels} 只有 1160，
     * 而窗口实际宽 1280：差的 120px 全落在右边。底板右沿走
     * {@code GardenBarPolicy.plateRight(width, ...)}、音乐卡右沿同源，于是整条底栏
     * 在右沿 1160-4=1156 就收住，右边空出一条 124px 的壁纸；全屏导航的贴位矩形
     * 同样只到 1160，悬浮高德铺不满右侧、点按位置也跟着对不上。
     *
     * 所以绝对坐标不能问 DisplayMetrics，只能问「布局落定后的真实宽度」：
     * view 是 page 的 MATCH_PARENT 子 View，量完就是窗口宽。首次调用（setContentView
     * 之前）和 insets 回调早于首帧时还是 0，先退回 DisplayMetrics，等量完由
     * onCreate 里挂的 onLayoutChange 补算一次（见 setContentView 之后那段）。
     */
    private int windowWidth() {
        if (view != null && view.getWidth() > 0) return view.getWidth();
        return getResources().getDisplayMetrics().widthPixels;
    }

    /** 真实窗口高度（px），口径同 {@link #windowWidth()}：贴底浮层别用 DisplayMetrics。 */
    private int windowHeight() {
        if (view != null && view.getHeight() > 0) return view.getHeight();
        return getResources().getDisplayMetrics().heightPixels;
    }
    /** m36 崩溃收口：内容层补间必须在 Activity 销毁时取消，否则回调写到已置空的 view。 */
    private android.animation.ValueAnimator contentAnimator;
    // m233：本页不再持有壁纸控制器（改为半透明透出桌面那层），字段保留仅作历史兼容清理
    private boolean closing;
    private boolean exitFinished;
    /**
     * m240：本页是「为了开应用抽屉而临时离场」还是正常退出。
     *
     * 离场时不能置 closing——closing 的语义是「这个窗口要销毁」，一旦置上，
     * finishNow 会在 onStop 里把页面真的关掉，从抽屉返回就没有负一屏了。
     * 用这个独立标记让 onResume 知道该把内容层拉回来（见 settleBottomRow 调用处）。
     */
    private boolean leftForDrawer;
    /** m659：离场动画进行中只允许开一次应用页，防连点叠加两个抽屉。 */
    private boolean drawerStarting;
    /**
     * 负一屏的弹层避让：长按格子（GardenDockSlots）等面板弹出时，把可能自恢复的
     * 高德浮窗收起来。与桌面不同，负一屏没有地图位——面板关闭后不做任何"叫回"，
     * onSheetHidden 留空即可。
     */
    private final Sheet.Observer gardenSheetObserver = new Sheet.Observer() {
        @Override public void onSheetShown() {
            MapFloat.closeAnySustained(GardenActivity.this);
        }

        @Override public void onSheetHidden() {
            // m162：普通负一屏保持收起；但全屏导航模式下，面板关掉要把上半屏地图叫回来
            // （面板打开时 onSheetShown 已 closeAnySustained 收起，关掉得补一发 show）。
            if (Prefs.gardenNavMode(GardenActivity.this)) showNavMap();
        }
    };
    private final Ticker.Listener tick = new Ticker.Listener() {
        @Override
        public void onTick(long nowElapsed) {
            MediaBridge.poll(GardenActivity.this);
            // 在线歌词：歌变了就在这里触发异步取词（内部节流，同歌不重复）
            LyricsRepo.maybeFetch(GardenActivity.this);
            // 时钟/歌词每秒都要重画，天气与系统页由 tick 内部自己节流
            if (view != null) {
                view.tick(nowElapsed);
                view.invalidate();
            }
            // 系统开关胶囊自己 2s 节流读 WiFi/蓝牙/热点状态。
            if (gardenSystemToggles != null) gardenSystemToggles.tick(nowElapsed);
        }
    };

    private final MediaBridge.Listener media = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            if (view != null) view.invalidate();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // m697：登记存活实例，供设置页「返回桌面」把它一并收掉
        sAlive = new java.lang.ref.WeakReference<>(this);
        // 与桌面 / 抽屉同一套窗口设置：切换时状态栏不能"跳"
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        try {
            getWindow().setStatusBarColor(Ui.BG);
            getWindow().setNavigationBarColor(Ui.BG);
        } catch (Throwable ignore) {
        }

        view = new GardenView(this);
        // 轻点任意处退出：车机上返回键不顺手，负一屏又没有可点的控件，
        // "轻点=回桌面"是这页最自然的出路
        // 回桌面走底部按钮排的"⌂"钮——轻点不再退出（2026-11-04 用户需求：
        // 负一屏承担按钮功能）。左滑退出保留。
        view.homeAction = new Runnable() {
            @Override
            public void run() {
                finish();
            }
        };
        // 长按出负一屏菜单（歌词换版本/对时/隐藏）——Sheet 是浮层，收起来
        // 菜园内容原样都在，验收口径里的"长按叶子能立刻回来且窗口内容不丢"
        view.menuAction = new Runnable() {
            @Override
            public void run() {
                LyricMenu.show(GardenActivity.this);
            }
        };
        // 入口与页面一起跟手平移，不能把按钮留在正在退出的内容之外。
        FrameLayout page = new FrameLayout(this);
        page.addView(view, new FrameLayout.LayoutParams(-1, -1));
        /*
         * m682：负一屏不再自建 SceneBackdropView（m580/m654 曾单独挂一层，导致主页那层
         * 被暂停冻结在进页时刻 T0；退出时本页先 setActive(false) 藏起，露出主页 T0 旧帧，
         * 形成「火车倒退一段进度再继续播放」）。本页已是半透明窗口（Theme.LegacyHome.Page），
         * 与 AppDrawerActivity 同口径直接透出 HomeActivity 的唯一场景层，
         * GardenView 仍由 applySceneMode() 调 setSceneOn(on) 让开不透明底色。
         */
        // m64/m65：dock 栏底板——应用格子 / 系统开关 / 音乐卡共用一块底板
        // （GardenTone 材质），多分组功能区合并为一个 dock 栏；应用页按钮不进栏，
        // 在栏左侧独立成钮（用户：「不包含应用按钮，位于应用按钮右侧」）。底板
        // z 序在这些组件之下，几何由 applyBottomRowLayout 统一算。
        dockPlate = new View(this);
        android.graphics.drawable.GradientDrawable plateBg =
                new android.graphics.drawable.GradientDrawable();
        plateBg.setColor(cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(this));
        // m170：底板描边降到 50% 不透明，浅色壁纸上不再是深色硬边。
        // m184：描边色改由 GardenTone 统一给——夜间暗边、日间黑发丝线，随昼夜翻转。
        plateBg.setStroke(Math.max(1, Ui.dp(this, 1)),
                cn.aomcarfiled.garden.GardenSystemToggles.dockPlateEdge(this));
        plateBg.setCornerRadius(Ui.dpf(this, Ui.RADIUS_DP));
        dockPlate.setBackground(plateBg);
        page.addView(dockPlate, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.BOTTOM));

        // m124：长按 dock 栏（底板）打开底板透明度面板。底板只在子组件的空白处
        // 收到触摸；带图标的位置由 GardenDockSlots 的长按菜单提供同一入口。
        dockPlate.setLongClickable(true);
        dockPlate.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (closing) return true;
                showDockAlphaSheet();
                return true;
            }
        });
        appsButton = new DotButton(this, true);
        appsButton.setContentDescription("全部应用");
        int buttonSize = Ui.dp(this, DockMetrics.thickDp(Prefs.dockGear(this)));
        appsButton.setSizePx(buttonSize);
        FrameLayout.LayoutParams buttonParams = new FrameLayout.LayoutParams(
                buttonSize, buttonSize, Gravity.LEFT | Gravity.BOTTOM);
        // m135：初值即最终口径的一半（insets 还没到），applyBottomRowLayout 会按
        // DockMetrics.APPS_BUTTON_* 重算一次，别在这里再留一份 14dp 的旧内缩。
        buttonParams.leftMargin = Ui.dp(this, DockMetrics.APPS_BUTTON_LEFT_DP);
        buttonParams.bottomMargin = Ui.dp(this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
        page.addView(appsButton, buttonParams);
        appsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (closing || drawerStarting) return;
                /*
                 * m240/m659：进应用页前先让本页内容完全离场，再启动抽屉。
                 *
                 * 应用抽屉是半透明窗口（Theme.LegacyHome.Page，windowIsTranslucent），
                 * 自己只铺 20% 昼夜遮罩，壁纸靠桌面那层透出来（m233）。原来这里一边
                 * 启动淡出动画一边立刻 startActivity，负一屏的时钟/歌词/底栏还在
                 * 260ms 渐隐，抽屉已经半透明盖上来——用户看到两页组件叠在一起
                 * （「页面切换组件残影叠加」）。
                 *
                 * 现在照 HomeActivity.openSubPage 的口径：等底排左滑淡出 + 内容渐隐
                 * 的 endAction 回调（ROW_OUT_MS 结束）把 contentAlpha 归零后再
                 * startActivity，抽屉出现时负一屏组件已经不可见。
                 */
                drawerStarting = true;
                leftForDrawer = true;
                final Intent drawer = new Intent(GardenActivity.this, AppDrawerActivity.class);
                drawer.putExtra(AppDrawerActivity.EXTRA_TO_HOME_ON_EXIT, true);
                drawer.putExtra(AppDrawerActivity.EXTRA_REENTER_DIR,
                        cn.aomcarfiled.data.ChromeExitDirection.RIGHT);
                final Runnable launch = new Runnable() {
                    @Override public void run() {
                        if (view == null || !view.isAttachedToWindow()) {
                            drawerStarting = false;
                            return;
                        }
                        // 离场补间已到点：把内容与底排透明度钉到 0，等一帧真正落屏后再开抽屉。
                        if (contentAnimator != null) {
                            contentAnimator.cancel();
                            contentAnimator = null;
                        }
                        view.contentAlpha = 0f;
                        view.invalidate();
                        shiftBottomRow(rowOutX(), 0f);
                        view.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || view == null || !view.isAttachedToWindow()) {
                                    drawerStarting = false;
                                    return;
                                }
                                startActivity(drawer);
                                overridePendingTransition(0, 0);
                            }
                        }, 34L);
                    }
                };
                animateContentAlpha(view == null ? 1f : view.contentAlpha, 0f, ROW_OUT_MS);
                if (appsButton != null) {
                    animateBottomRow(rowOutX(), 0f, ROW_OUT_MS, launch);
                } else {
                    launch.run();
                }
            }
        });
        // m162：应用页按钮右边的「全屏导航模式」切换钮。初始按设置开关显隐，
        // 几何（直径/底距/让位）由 applyBottomRowLayout 统一算，这里只给个初值。
        navModeButton = new NavModeButton(this);
        navModeButton.setSizePx(buttonSize);
        navModeButton.setContentDescription("切换全屏导航模式");
        FrameLayout.LayoutParams nmParams = new FrameLayout.LayoutParams(
                buttonSize, buttonSize, Gravity.LEFT | Gravity.BOTTOM);
        nmParams.leftMargin = uiLeftInset + Ui.dp(this, DockMetrics.APPS_BUTTON_LEFT_DP)
                + buttonSize + Ui.dp(this, cn.aomcarfiled.data.GardenBarPolicy.PLATE_GAP_DP);
        nmParams.bottomMargin = Ui.dp(this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
        navModeButton.setLayoutParams(nmParams);
        navModeButton.setVisibility(Prefs.gardenNavModeBtn(this) ? View.VISIBLE : View.GONE);
        navModeButton.setActive(Prefs.gardenNavMode(this));
        page.addView(navModeButton, nmParams);
        navModeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (closing) return;
                boolean on = !Prefs.gardenNavMode(GardenActivity.this);
                Prefs.setGardenNavMode(GardenActivity.this, on);
                navModeButton.setActive(on);
                if (view != null) { view.navMode = on; view.invalidate(); }
                if (on) showNavMap();
                else MapFloat.closeAny(GardenActivity.this);
            }
        });
        // 应用页按钮右边的 dock 格子（2026-11-11 用户要求，数量在负一屏设置调；
        // 2026-11-12 改为只显示图标、不铺圆形填充，图标与音乐卡封面等大；
        // 组内节距按封面边长收紧，整组宽度由 GardenDockSlots.contentWidth 给出）：
        // 加号占位/应用图标，点空格挑应用、点实格启动、长按更换清空。
        gardenDockSlots = new cn.aomcarfiled.garden.GardenDockSlots(this,
                new cn.aomcarfiled.garden.GardenDockSlots.Host() {
                    @Override public void onGardenDockPick(int index, String title) {
                        if (closing) return;
                        cn.aomcarfiled.data.GardenDockStore.openPicker(
                                GardenActivity.this, index, title);
                    }
                    @Override public void onDockAlpha() {
                        if (closing) return;
                        showDockAlphaSheet();
                    }
                });
        int slotSize = buttonSize;   // 统一高度：与九点钮同高（applyBottomRowLayout 会再按当前设置算一遍）
        gardenDockSlots.setSlotSizePx(slotSize);   // 整排行高 = 应用页按钮直径，唯一真源
        FrameLayout.LayoutParams slotParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, slotSize,
                Gravity.LEFT | Gravity.BOTTOM);
        slotParams.leftMargin = Ui.dp(this, 14) + buttonSize + Ui.dp(this, 10);
        slotParams.bottomMargin = Ui.dp(this, 14);
        page.addView(gardenDockSlots, slotParams);
        // 系统快捷开关胶囊（2026-11-12 用户要求）：原左列矮卡里的 WiFi / 蓝牙 /
        // 热点三颗开关，改挂在格子行右边、音乐卡左边；整排同高同底线。
        // 行高与可见性都由 applyBottomRowLayout 统一算，这里只给初值。
        gardenSystemToggles = new cn.aomcarfiled.garden.GardenSystemToggles(this);
        gardenSystemToggles.setRowHeightPx(buttonSize);
        FrameLayout.LayoutParams tgParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, buttonSize,
                Gravity.LEFT | Gravity.BOTTOM);
        tgParams.bottomMargin = Ui.dp(this, 14);
        page.addView(gardenSystemToggles, tgParams);
        // 2026-11-18 用户「负一屏 dock 栏增加导航 2 个按钮」：系统开关右边的
        // 「回家 / 上班」双图标（MODE_ICON 紧凑形态，和行为主屏时间卡同一组件）。
        // 初值给确定像素宽——WidgetView 继承 FrameLayout 且无子 View，WRAP_CONTENT 会量成 0。
        gardenNavButtons = new cn.aomcarfiled.widget.NavButtonsWidget(this);
        gardenNavButtons.setMode(cn.aomcarfiled.widget.NavButtonsWidget.MODE_ICON);
        // 2026-11-18「导航按钮改为和系统按钮类似的组合按钮」：方钮小圆角 + 深色三态，
        // 与系统快捷开关同家族观感；主屏时间卡不调此法，保持原药丸风格。
        gardenNavButtons.setGardenStyle(true);
        gardenNavButtons.setContentDescription("回家 / 上班导航");
        int navW = cn.aomcarfiled.widget.NavButtonsWidget.contentWidth(this, buttonSize);
        FrameLayout.LayoutParams navParams = new FrameLayout.LayoutParams(
                navW, buttonSize, Gravity.LEFT | Gravity.BOTTOM);
        navParams.bottomMargin = Ui.dp(this, 14);
        page.addView(gardenNavButtons, navParams);
        gardenNavButtons.setListener(new cn.aomcarfiled.widget.NavButtonsWidget.Listener() {
            @Override public void onGo(boolean home) {
                if (closing) return;
                // m650：启动导航后延迟回桌面；没拉起导航才弹提示（见 NavReturnHome）。
                if (NavReturnHome.goThenHome(GardenActivity.this, home)) return;
                android.widget.Toast.makeText(GardenActivity.this,
                        home ? "未设置「家」，也没有可用地图" : "未设置「公司」，也没有可用地图",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        // 底侧音乐小卡（2026-11-12 用户要求）：封面+上一首/暂停/下一首，
        // 在应用页按钮、格子行与系统开关右边自适应填满剩余宽度；整排同高同底线。
        gardenMusicCard = new cn.aomcarfiled.garden.GardenMusicCard(this);
        FrameLayout.LayoutParams musicParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, buttonSize,
                Gravity.LEFT | Gravity.BOTTOM);
        musicParams.rightMargin = Ui.dp(this, 14);
        page.addView(gardenMusicCard, musicParams);
        // 音量快捷控制（2026-11-13）：系统开关胶囊里的音量钮长按 → 弹临时音量条。
        // 先在底层铺一张透明拦截层（MATCH_PARENT），再在它上面放音量条，保证
        // 点条外空白处能收起、且 + / − 命中落在音量条自身而非拦截层。
        gardenSystemToggles.setHost(new cn.aomcarfiled.garden.GardenSystemToggles.Host() {
            @Override public void onOpenControlCenter() {
                /*
                 * m446（用户「控制中心按钮放弃弹窗，改为按钮，到时候直接打开
                 * 原车控制中心界面」）：不再弹自绘宫格，直接启动目标界面。
                 *
                 * 宫格那层（ControlCenterMenu + 全屏拦截层 + 贴钮定位）已整层删除：
                 * m292 之后四格都只是"跳系统设置页"，那这一层就纯属多一步。
                 */
                openControlCenter();
            }
        });
        volumeDismiss = new View(this);
        volumeDismiss.setClickable(true);
        volumeDismiss.setVisibility(View.GONE);
        volumeDismiss.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideVolumePopup(); }
        });
        page.addView(volumeDismiss, new FrameLayout.LayoutParams(-1, -1));
        gardenVolumePopup = new cn.aomcarfiled.garden.GardenVolumePopup(this);
        gardenVolumePopup.setHost(new cn.aomcarfiled.garden.GardenVolumePopup.Host() {
            @Override public void onVolumeChanged() {
                // 音量条 −/+ 后立刻让系统开关胶囊上的音量钮图标同步
                if (gardenSystemToggles != null) {
                    gardenSystemToggles.pollVolumeNow();
                    gardenSystemToggles.invalidate();
                }
            }

            @Override public void onHide() {
                // m67：弹条收起（含 2.6s 自动收起）同步藏掉全屏拦截层，
                // 触摸还给负一屏
                if (volumeDismiss != null) volumeDismiss.setVisibility(View.GONE);
            }
        });
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                Ui.dp(this, 248), Ui.dp(this, 56), Gravity.LEFT | Gravity.BOTTOM);
        page.addView(gardenVolumePopup, pp);
        applyBottomRowLayout();
        setContentView(page);
        /*
         * 2026-11-22：上面这次 applyBottomRowLayout 发生在 setContentView 之前，
         * 那时 view 还没量，windowWidth() 只能退回 DisplayMetrics——这台车机是 1160，
         * 比真实窗口 1280 少 120px，底栏就先按 1160 排窄了，「铺满」这件事一开始
         * 就差了 120px。窗宽一落定（0 → 1280）立刻按真实宽度补算一次；
         * 只在宽度真的变化时重排，setLayoutParams 引起的后续布局不会再进来。
         */
        page.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                  int oldL, int oldT, int oldR, int oldB) {
                if (r - l == oldR - oldL) return;
                applyBottomRowLayout();
                // 全屏导航模式下贴位矩形也吃窗宽，宽度变了要重贴一次，否则地图仍停在旧宽。
                if (!closing && view != null && view.getHeight() > 0
                        && Prefs.gardenNavMode(GardenActivity.this)) {
                    showNavMap();
                }
            }
        });
        // m34：音量条改横条后，弹出时动态定位到音量钮正上方（首次布局后由
        // onVolumeLongPress 里 volumePillRectInParent() 精确定位）。
        // 壁纸移到page后，显式透明，避免GardenView无背景时的实色兜底盖住视频。
        view.setBackground(new android.graphics.drawable.ColorDrawable(0));
        /*
         * m233：负一屏不再自建壁纸控制器。
         *
         * 本页是半透明窗口（Theme.LegacyHome.Page），桌面窗口在它下面仍在合成，
         * 壁纸由桌面那一层独占持有并持续播放；这里只要保持自身不画背景，就能
         * 「屏幕不变、只换前景组件」。旧实现这里 new 一个控制器，进负一屏就要
         * 把共享播放器的 Surface 从桌面 TextureView 摘下来重贴 → 用户看到的
         * 「视频壁纸重新加载」。page 与 view 都不设背景即透明。
         */
        // m56：负一屏纵向滑动切壁纸——手势仍归本页处理，执行权交给壁纸层持有者。
        view.setWallpaperSwitchListener(new GardenView.WallpaperSwitchListener() {
            @Override public void onWallpaperSwitch(int direction) {
                int mode = cn.aomcarfiled.data.WallpaperStore.mode(GardenActivity.this);
                // m551：图片/视频手势共用一个总开关，关掉则两种壁纸都不响应上下划。
                if (!cn.aomcarfiled.data.WallpaperStore.wallGesture(GardenActivity.this)) return;
                if (mode == cn.aomcarfiled.data.WallpaperStore.VIDEO) {
                    cn.aomcarfiled.ui.WallpaperController.switchVideoGlobal(direction);
                } else if (mode == cn.aomcarfiled.data.WallpaperStore.ROTATE
                        && cn.aomcarfiled.data.WallpaperStore
                                .files(GardenActivity.this).length > 1) {
                    cn.aomcarfiled.data.WallpaperStore.setRotateShift(
                            GardenActivity.this, direction);
                    cn.aomcarfiled.ui.WallpaperController.refreshGlobal();
                }
            }
        });

        // m35 组件级切页（用户需求「壁纸不动，切页只动组件」）：右滑打开负一屏
        // = 底部栏自左侧右滑淡入 + 顶部时钟/歌词渐显；m36 修正方向，进出与手势同向。
        // 壁纸层（page 背景 Drawable 与视频 TextureView）全程不参与任何变换，
        // 与桌面共用同一播放器连续播放。
        playEnter();

        view.dragListener = new GardenView.DragListener() {
            @Override public void onDrag(float dx) {
                if (closing) return;
                // 拖拽即手势退出，音量条这种临时浮层该收起，避免跟着底栏错位
                if (gardenVolumePopup != null && gardenVolumePopup.isShown()) hideVolumePopup();
                // 跟手只编排组件：左滑退出时底部栏随手指向左避让+变淡、顶部内容渐隐，
                // 比例封顶。dx 为负（左滑），这里必须同号跟随，才能与退出动画接续。
                float w = Math.max(1, view.getWidth());
                float p = Math.min(1f, Math.abs(dx) / (w * 0.35f));
                shiftBottomRow(dx * 0.55f, 1f - 0.85f * p);
                view.contentAlpha = 1f - p;
                view.invalidate();
            }

            @Override public void onRelease(boolean dismiss) {
                if (closing) return;
                if (dismiss) finish();
                else settleBottomRow();
            }

            @Override public void onCancel() {
                if (!closing) settleBottomRow();
            }
        };
        // 横屏车机的导航栏可能压在右下角，跟桌面一样用 insets 顶开
        page.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                view.setPadding(insets.getSystemWindowInsetLeft(), 0,
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                // 三条安全边都记下来，整排（九点钮/底板/格子/开关/音乐卡）一起重排，
                // 不能只顶开某一件让后面的组件错位。
                uiLeftInset = insets.getSystemWindowInsetLeft();
                uiRightInset = insets.getSystemWindowInsetRight();
                uiBottomInset = insets.getSystemWindowInsetBottom();
                applyBottomRowLayout();
                return insets;
            }
        });
    }

    /**
     * 底部一排统一几何：九点钮、dock 底板、格子行、系统开关组、音乐卡五者同高
     * （高度取 Dock 竖栏厚度 thickDp，与应用页按钮同源）同底线（m135 起 = 九点钮
     * 底距，与桌面那颗兜底圆钮一致），横向由 {@code data/GardenBarPolicy} 一次算出：
     *
     * - 九点钮贴屏左/底（{@link DockMetrics#APPS_BUTTON_LEFT_DP} 等 + insets）；
     * - 底板从钮右缘 6dp 起，右沿 = 屏宽 - 右 insets - 钮底距（右边不再外扩空板）；
     * - 底板内衬、格子行↔开关组↔音乐卡三段可见缝统一成同一个 pad，各组自带内衬
     *   在 leftMargin 里扣掉，任一组件 GONE 时整段收回、音乐卡自适应填满。
     *
     * Dock 档位、格子数量/开关、system toggles、insets 变过后 onResume 与回调都重算。
     */
    private void applyBottomRowLayout() {
        /*
         * m668（用户「负一屏导航卡片改为和时间顶部对齐」）：
         * 导航卡顶部取时间数字的字形上沿，与 drawHead 共用同一套字号/基线公式
         * （view.timeGlyphTopPx()），改字号或基线时两边一起走，不会再写死 20dp
         * 随字号漂移。放在 barOn 早退之前——导航卡独立于底栏显隐，底栏关掉时
         * 它仍要对齐时间。
         */
        int size = Ui.dp(this, DockMetrics.thickDp(Prefs.dockGear(this)));
        /*
         * m264 用户「负一屏增加底部栏显示的开关」：整排显隐的总闸。
         *
         * 关掉时七颗 View 全部 GONE（九点钮、全屏导航钮、底板、应用格、控制中心、
         * 回家上班、音乐卡），一个不留——只关其中几个的话，剩下的仍占着底边，
         * 观感是「底栏还在，只是空了」，与用户关开关的意图相反。
         *
         * 为什么在这里统一收口而不是各自 onResume 里再判断一遍：
         * applyBottomRowLayout 是底排几何的唯一入口（onResume、设置页回来、
         * 档位变化都会走到它），显隐放这里就不会漏。
         */
        boolean barOn = Prefs.gardenDockBar(this);
        if (!barOn) {
            setRowVisibility(View.GONE);
            return;
        }
        // m165：地图切换钮与控制中心长条钮的底板边长改用「应用图标尺寸」而不是栏厚。
        // m189 用户「导航按钮和控制中心按钮对比应用图标按钮上下高度，保持 dock 栏 UI
        // 设计一致性」：原来的 DockMetrics.iconDp（窄档 44dp）并不是负一屏里应用图标的
        // 实际绘制边长——GardenDockSlots 的格位直径取 min(行高, 音乐卡封面边长)，
        // 封面边长又要扣上下各 8dp 内衬，所以窄档 52dp 行高下应用图标只有 36dp。
        // 用 iconDp 的话这两颗钮会比旁边的应用图标高出 8dp、上下各探出一截，
        // 一排看过去就不齐。这里改成直接与实际图标边长同源。
        int plateH = Math.round(
                cn.aomcarfiled.garden.GardenMusicCard.artSizePx(this, size));
        int centerUp = (size - plateH) / 2;
        // 2026-11-22：绝对坐标一律吃真实窗口宽（windowWidth），不用 DisplayMetrics——
        // 这台车机那里是 1160，窗口却是 1280，底栏会短掉右侧 120px。
        int width = windowWidth();
        // m135：九点钮的落点与桌面那颗兜底圆钮同源（DockMetrics.APPS_BUTTON_*），
        // insets 之外不再自己加 14dp 内缩——两页同一个钮，必须落在同一个角上。
        int buttonLeft = uiLeftInset + Ui.dp(this, DockMetrics.APPS_BUTTON_LEFT_DP);
        int rowBottom = uiBottomInset + Ui.dp(this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
        if (appsButton != null) {
            FrameLayout.LayoutParams ap = (FrameLayout.LayoutParams) appsButton.getLayoutParams();
            ap.width = ap.height = size;
            ap.leftMargin = buttonLeft;
            ap.bottomMargin = rowBottom;
            appsButton.setSizePx(size);
            appsButton.setLayoutParams(ap);
        }
        // m163：切换钮收进底板当第一格（不再是 m162 时那种底板外让位）。
        // 底板起点回到九点钮右缘一颗钮，钮本身由 compute 算出的 box.mapBtnLeft 定位；
        // 关掉时 mapBtnWidthPx=0，后面各格自动左移补上空位。
        boolean navBtnOn = Prefs.gardenNavModeBtn(this);
        // m165：地图钮宽度跟它自己的板高 plateH（不是栏厚 size），关掉时整段收回。
        int mapBtnW = navBtnOn ? plateH : 0;
        boolean slotsOn = cn.aomcarfiled.data.GardenDockStore.enabled(this);
        int slotsW = slotsOn ? Math.round(cn.aomcarfiled.garden.GardenDockSlots.contentWidth(
                this, cn.aomcarfiled.data.GardenDockStore.count(this), size)) : 0;
        boolean togglesOn = Prefs.gardenShowToggles(this);
        // m165：控制中心长条钮宽度按新高 plateH 等比缩（contentWidth 内部会缩放图标）。
        int togglesW = Math.round(
                cn.aomcarfiled.garden.GardenSystemToggles.contentWidth(this, plateH));
        // 2026-11-18：导航双图标组整宽（两图标 + 6dp 缝），随行高缩放。
        // 设置页「显示导航按钮」：关掉后整段宽度收回，音乐卡自动左移（同系统开关口径）。
        // m188：回家/上班挪到控制中心右边、并与控制中心同高，故行高改吃 plateH。
        boolean navOn = Prefs.gardenShowNav(this);
        int navW = navOn
                ? cn.aomcarfiled.widget.NavButtonsWidget.contentWidth(this, plateH) : 0;
        // m135：「优化底部栏」——底板内衬、各组间可见缝统一成一个 pad。各组自带内衬
        // （控制中心卡内衬、音乐卡封面内衬）在 leftMargin 里扣掉，让外缘而不是 View
        // 边界落在缝上；底板右沿也收回到「音乐卡 + pad」。
        int pad = Ui.dp(this, cn.aomcarfiled.data.GardenBarPolicy.PAD_DP);
        int plateLeft = cn.aomcarfiled.data.GardenBarPolicy.plateLeft(buttonLeft, size,
                Ui.dp(this, cn.aomcarfiled.data.GardenBarPolicy.PLATE_GAP_DP));
        /*
         * m295 用户「底栏改回 4dp」——回到 DockMetrics.APPS_BUTTON_BOTTOM_DP。
         *
         * m294 曾把它改成 PAD_DP(10dp) 以求与主页一致，但用户要的不是"两页都收"，
         * 而是"底板保持原样、只收主页的内容"。负一屏因此完全回到 m293 之前。
         */
        int outer = Ui.dp(this, DockMetrics.APPS_BUTTON_BOTTOM_DP);   // 右外边距 = 钮底距
        int plateRight = cn.aomcarfiled.data.GardenBarPolicy.plateRight(width,
                uiRightInset, outer);
        // m188 新顺序：地图模式钮 → 应用格 → 控制中心 → 回家/上班 → 音乐卡。
        cn.aomcarfiled.data.GardenBarPolicy.Boxes box =
                cn.aomcarfiled.data.GardenBarPolicy.compute(width, plateLeft, plateRight,
                        pad, slotsOn, slotsW, navW, togglesOn, togglesW,
                        Math.round(cn.aomcarfiled.garden.GardenSystemToggles
                                .contentPad(this, plateH)),
                        mapBtnW,
                        Math.round(cn.aomcarfiled.garden.GardenMusicCard.artPadPx(this)));
        /*
         * m643（用户「负一屏导航卡片起始位置和应用页按钮齐」）：
         * 导航卡的左起线跟着**应用格第一格**（那颗「全部应用」圆钮）走，不再写死 14dp。
         *
         * 为什么必须回填而不能在创建时就定：navPanel 在 addView 阶段（第 221 行附近）
         * 就挂上了，而它的左边基准 box.slotsLeft 要等这里 GardenBarPolicy.compute()
         * 才知道 —— 中间隔着整条底栏的装配顺序。实测卡片在 x=25（14dp），圆钮在 x=11，
         * 差 14px，看着就是"没对齐"。
         *
         * 应用格关掉时没有基准可言，保留创建时的 14dp 内缩（贴最左反而更难看）。
         */
        // m163：地图切换钮落底板内第一格 box.mapBtnLeft，跟随底板动画。
        // m165：板高改 plateH（应用图标尺寸），底距加 centerUp 与其他组件同一水平中线。
        if (navModeButton != null) {
            FrameLayout.LayoutParams np =
                    (FrameLayout.LayoutParams) navModeButton.getLayoutParams();
            np.width = np.height = plateH;
            np.leftMargin = box.mapBtnLeft;
            np.bottomMargin = rowBottom + centerUp;
            navModeButton.setSizePx(plateH);
            navModeButton.setActive(Prefs.gardenNavMode(this));
            navModeButton.setLayoutParams(np);
            navModeButton.setVisibility(navBtnOn ? View.VISIBLE : View.GONE);
        }
        if (dockPlate != null) {
            FrameLayout.LayoutParams dpp =
                    (FrameLayout.LayoutParams) dockPlate.getLayoutParams();
            dpp.leftMargin = box.plateLeft;
            dpp.width = box.plateWidth();
            dpp.height = size;
            dpp.bottomMargin = rowBottom;
            dockPlate.setLayoutParams(dpp);
        }
        if (gardenDockSlots != null) {
            FrameLayout.LayoutParams sp =
                    (FrameLayout.LayoutParams) gardenDockSlots.getLayoutParams();
            sp.height = size;
            sp.bottomMargin = rowBottom;
            sp.leftMargin = box.slotsLeft;
            gardenDockSlots.setSlotSizePx(size);   // 切 Dock 档位后与九点钮重新对齐
            gardenDockSlots.setLayoutParams(sp);
            // 设置页「显示应用格子」开关：0 格 = 关，整行 GONE。
            gardenDockSlots.setVisibility(slotsOn ? View.VISIBLE : View.GONE);
        }
        if (gardenSystemToggles != null) {
            FrameLayout.LayoutParams tp =
                    (FrameLayout.LayoutParams) gardenSystemToggles.getLayoutParams();
            // m165：长条钮板高改 plateH（应用图标尺寸），宽度上面已按 plateH 算进 box。
            tp.height = plateH;
            tp.bottomMargin = rowBottom + centerUp;
            tp.leftMargin = box.togglesLeft;
            gardenSystemToggles.setRowHeightPx(plateH);
            gardenSystemToggles.setLayoutParams(tp);
            // 设置页「显示系统快捷开关」：关掉后整段宽度收回，音乐卡自动左移。
            gardenSystemToggles.setVisibility(togglesOn ? View.VISIBLE : View.GONE);
        }
        if (gardenNavButtons != null) {
            FrameLayout.LayoutParams np =
                    (FrameLayout.LayoutParams) gardenNavButtons.getLayoutParams();
            np.width = navW;
            // m188 用户「导航按钮移动到控制中心按钮左边」+ 回家/上班移到控制中心右边：
            // 它与控制中心长条钮相邻，高度改吃 plateH 并与之一道抬高 centerUp，
            // 否则 52dp 的整行高会在 44dp 的长条旁边凸出一截、中线也错开。
            np.height = plateH;
            np.bottomMargin = rowBottom + centerUp;
            np.leftMargin = box.navLeft;
            gardenNavButtons.setLayoutParams(np);
            // 设置页「显示导航按钮」：关掉后整行 GONE，宽度已在 navW 里收回。
            gardenNavButtons.setVisibility(navOn ? View.VISIBLE : View.GONE);
        }
        if (gardenMusicCard != null) {
            FrameLayout.LayoutParams mp =
                    (FrameLayout.LayoutParams) gardenMusicCard.getLayoutParams();
            mp.height = size;
            mp.bottomMargin = rowBottom;
            mp.leftMargin = box.musicLeft;
            /*
             * 2026-11-17 用户「底部 dock 栏没有完整覆盖组件」；2026-11-22 用户
             * 「负一屏 Dock 栏没有正常铺满画面」——同一个坑的两面。
             *
             * rightMargin 是相对「父容器右缘」的距离，必须拿父容器宽度换算。
             * 之前父宽用 DisplayMetrics.widthPixels（这台车机 1160、窗口 1280），
             * 音乐卡右沿就被算到 1160-24=1136，底板右沿同样卡在 1156，
             * 整条底栏右边空出一片壁纸。windowWidth() 取的就是父容器（view→page）
             * 量完的宽，与 box 的界标同源，直接换算即可。
             */
            mp.rightMargin = box.musicRightMargin(width);
            gardenMusicCard.setLayoutParams(mp);
        }
        // 只在「DisplayMetrics 与真实窗口不一致」时打一行：这台车机正是这种情况，
        // 现场一条 `m206.sh log leghome.GardenBar` 就能确认底栏是不是按 1280 排的。
        // 口径一致时不打，正常机器上零噪声。
        int dmW = getResources().getDisplayMetrics().widthPixels;
        if (width != dmW) {
            android.util.Log.i("leghome.GardenBar",
                    "按真实窗口排：宽=" + width + "（DisplayMetrics=" + dmW
                            + "）右insets=" + uiRightInset
                            + " 底板=" + box.plateLeft + "→" + box.plateRight
                            + " 音乐卡右沿=" + box.musicRight);
        }
    }

    /**
     * m446：打开原车控制中心（用户「控制中心按钮放弃弹窗，改为按钮，到时候直接
     * 打开原车控制中心界面」）。
     *
     * <p>m163 的二级菜单（{@code ControlCenterMenu} 2×2 宫格 + 全屏拦截层 +
     * 贴钮定位/收起）已整层删除：m292 之后四格都只是"跳系统设置页"，那这层
     * 弹窗就只是让用户多点一次。真正的目标界面由
     * {@link cn.aomcarfiled.compat.ControlCenterLauncher} 统一解析
     * （用户配置 → 内置候选 → 系统设置首页）。
     *
     * <p>失败时给一句提示而不是静默：车机上"点了没反应"最容易被当成桌面卡死。
     */
    private void openControlCenter() {
        if (!cn.aomcarfiled.compat.ControlCenterLauncher.open(this)) {
            android.widget.Toast.makeText(this, "没有找到可用的控制中心界面",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 弹临时音量条：定位到系统开关胶囊音量钮正上方（用 page 坐标系，与音量钮同父），
     * 先铺透明拦截层再显示音量条本身。无系统开关胶囊时直接跳过。
     */
    private void showVolumePopup() {
        if (gardenSystemToggles == null || gardenVolumePopup == null
                || volumeDismiss == null || gardenSystemToggles.getVisibility() != View.VISIBLE) {
            return;
        }
        RectF r = gardenSystemToggles.volumePillRectInParent();
        // m54：音量条与 GardenVolumePopup 的横滑条设计对齐（248×56dp）——旧定位
        // 残留竖条 72×220dp，横滑轨在 72dp 宽里只剩约 2dp 死轨，等于不可滑动
        //（用户：「长按出现的音量细条，可以滑动」）。横条居中于音量钮正上方，
        // 靠边时夹回屏内。
        int popW = Ui.dp(this, 248);
        int popH = Ui.dp(this, 56);
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) gardenVolumePopup.getLayoutParams();
        lp.width = popW;
        lp.height = popH;
        int left = Math.round(r.centerX() - popW / 2f);
        int pageW = windowWidth();   // page 即全屏内容，父宽=真实窗口宽
        lp.leftMargin = Math.max(8, Math.min(pageW - popW - 8, left));
        int screenH = windowHeight();
        int gap = Ui.dp(this, 8);
        lp.bottomMargin = (screenH - Math.round(r.top)) + gap;   // Gravity.BOTTOM：屏底到音量条底
        gardenVolumePopup.setLayoutParams(lp);
        volumeDismiss.setVisibility(View.VISIBLE);
        gardenVolumePopup.show();
    }

    /** 收起音量条并撤掉透明拦截层。 */
    private void hideVolumePopup() {
        if (gardenVolumePopup != null) gardenVolumePopup.hide();
        if (volumeDismiss != null) volumeDismiss.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!Prefs.gardenEnabled(this)) {
            finish();
            return;
        }
        // 格子数量/整行开关、系统快捷开关、Dock 窄栏都可能刚在设置里改过：重算整排
        // （m135 起九点钮的直径/落点也由它统一给，别在这里再单独设一遍尺寸）
        applyBottomRowLayout();
        applyDockPlateAlpha();
        // m580：从设置页改过壁纸模式再回来，动画层要跟上。
        applySceneMode();
        if (gardenMusicCard != null) {
            gardenMusicCard.setVisibility(Prefs.gardenShowPlaying(this)
                    ? View.VISIBLE : View.GONE);
        }
        // m734：无论从哪条路径进入负一屏，确保主页卡片层隐藏（保留场景层透出不倒退）。
        HomeActivity.setChromeHiddenForGarden(true);
        // m233：本页前台 → 壁纸层计数 +1（桌面那层不因此暂停/重贴 Surface）
        cn.aomcarfiled.ui.WallpaperController.pageEnter();
        Ticker.resume();
        Ticker.add(tick);
        MediaBridge.pollNow(this);   // 别等第一秒：进来立刻刷一次
        if (view != null) view.tick(android.os.SystemClock.elapsedRealtime());
        // m254：三键条显隐已收口到 AppDisplay 全局页面计数，这里不再手动 hide。
        // m162：全屏导航模式——内容层让位 + 上半屏贴高德；普通模式维持原来的无条件补收。
        // 悬浮高德的窗是别人家的系统级浮窗，层级在我们之上，也不会因为桌面暂停就消失
        // （进程被系统杀掉时连 onPause 都跑不到）。普通负一屏被一块地图盖住就等于没打开。
        boolean navMode = Prefs.gardenNavMode(this);
        if (view != null) view.navMode = navMode;
        if (navMode) showNavMap();
        else MapFloat.closeLast(this);
        // 接管 Sheet 的静态观察者槽位（桌面 onResume 回来时会抢回去）：负一屏的
        // 长按面板也要有避让旁听者，浮窗自恢复时才不会盖住面板。
        Sheet.setObserver(gardenSheetObserver);
        /*
         * m240：从应用抽屉/其他页面回来时把内容层拉回原位。
         *
         * 点九点钮进抽屉前做过一次离场（见 onCreate 里 appsButton 的点击），那次
         * 不走 finish，所以窗口还活着、contentAlpha 和底排 translationX 都停在
         * 淡出态。不在这里归位，用户从抽屉返回看到的就是一片空白负一屏。
         *
         * 只在「确实离过场」时补，不能无条件调：首次进入时 onCreate 的 playEnter
         * 正在放 260ms 进场补间，这里再插一条 110ms 的会把进场动画打断成骤现。
         */
        if (leftForDrawer) {
            leftForDrawer = false;
            drawerStarting = false;
            settleBottomRow();
        }
    }

    /**
     * m162：全屏导航模式贴位——上半屏（底栏上沿之上整块）交给悬浮高德。
     *
     * 矩形用屏幕绝对坐标：负一屏是全屏页、左上原点就是 (0,0)，宽度按
     * {@link #windowWidth()}（与底板/音乐卡同一口径，2026-11-22 起不再用
     * DisplayMetrics——那值在这台车机上是 1160，比窗口少 120px，高德只能铺到
     * 屏幕左边 1160 就断，右边一整条露壁纸、点按位置也跟着错），下沿用
     * contentView 的 bottomBarTop()——正好压在底栏上沿、不盖九点钮/格子/音乐卡。
     * MODE_WIDTH_HEIGHT：送宽高而不是右下边界（高德两种模式语义不同，见 MapFloat）。
     */
    private void showNavMap() {
        if (view == null) return;
        // 首次 onResume 时 view 可能还没量完（height=0），贴位矩形就会是负高、show 直接失败。
        // 延后到布局落定再补发一次（同桌面 postBootMapFloat 口径）。
        if (view.getHeight() <= 0) {
            view.post(new Runnable() {
                @Override public void run() { showNavMap(); }
            });
            return;
        }
        int w = windowWidth();
        int bottom = Math.round(view.bottomBarTopForNav(view.getHeight()));
        if (bottom <= 0) return;
        android.graphics.Rect r = new android.graphics.Rect(0, 0, w, bottom);
        MapFloat.show(this, MapLauncher.resolve(this), r, MapFloat.MODE_WIDTH_HEIGHT);
    }

    @Override
    protected void onPause() {
        // m162：离开负一屏就把全屏导航地图收起，别让它盖住桌面/第三方应用。
        if (Prefs.gardenNavMode(this)) MapFloat.closeAny(this);
        // m682：场景层由 HomeActivity 独占持续驱动（见 onCreate 注释），这里不再停场景。
        // m734：离开负一屏立即恢复主页卡片层可见性。
        HomeActivity.setChromeHiddenForGarden(false);
        // m233：只减计数，壁纸实际是否暂停由「本应用还有没有前台页」决定
        cn.aomcarfiled.ui.WallpaperController.pageLeave();
        hideVolumePopup();
        Ticker.remove(tick);
        // m254：三键条显隐已收口到 AppDisplay 全局页面计数，这里不再手动 show。
        Ticker.pause();
        super.onPause();
    }

    /** m580/m682：把当前壁纸模式同步给 GardenView（让开不透明底色以透出主页场景层）。 */
    private void applySceneMode() {
        boolean on = cn.aomcarfiled.data.WallpaperStore.mode(this)
                == cn.aomcarfiled.data.WallpaperStore.SCENE;
        if (view != null) view.setSceneOn(on);
    }

    @Override
    protected void onDestroy() {
        // m697：只清自己那一份，别把后来新建的实例从槽位里抹掉
        if (sAlive != null && sAlive.get() == this) sAlive = null;
        MediaBridge.removeListener(media);
        // 退出动画与窗口销毁是两条独立时序：先掐断补间，再放行 view.release()。
        if (contentAnimator != null) {
            contentAnimator.cancel();
            contentAnimator = null;
        }
        if (view != null) {
            view.release();
            view = null;
        }
        // m233：壁纸归桌面层所有，这里没有控制器要销毁
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (cn.aomcarfiled.ui.Sheet.dismissTop()) return;
        finish();
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        // 负一屏应用格子的选择回传（2026-11-11）：写入对应格子后刷新格子行
        if (cn.aomcarfiled.data.GardenDockStore.applyPick(this, req, res, data)
                && gardenDockSlots != null) gardenDockSlots.invalidate();
    }

    /** 所有退出路径从当前状态继续：底部栏向左滑出淡隐、顶部内容渐隐，壁纸不动。 */
    @Override
    public void finish() {
        if (closing || exitFinished) return;
        closing = true;
        hideVolumePopup();
        if (view == null || !view.isAttachedToWindow()) {
            finishNow();
            return;
        }
        view.prepareForExit();
        Ticker.remove(tick);
        // 动画收尾只由 appsButton 一路驱动（finishNow 幂等，onStop 兜底），
        // 顶部内容渐隐并行播、不挂回调，避免窗口提前摘除丢 endAction。
        animateBottomRow(rowOutX(), 0f, ROW_OUT_MS, this::finishNow);
        animateContentAlpha(view.contentAlpha, 0f, ROW_OUT_MS);
    }

    private void finishNow() {
        if (exitFinished) return;
        exitFinished = true;
        super.finish();
        // 内容层已完成快速位移/渐隐，禁止系统再盖另一段窗口动画。
        overridePendingTransition(0, 0);
    }

    // ---------------------------------------------------------- 组件级编排（m35）

    /** 对底部一排四组件施加同一组平移/透明度——整排动画的最小等价实现。 */
    /** m72：底排跟手/初始态——dock 栏底板一并跟随（m68 只补了补间路径，
     *  跟手路径漏挂：滑动进出时组件跟手滑移而底板恒定不动，观感为「dock 栏
     *  没有进入退出动画」）。五路统一循环，不含 null 判。 */
    /**
     * m124：把当前透明度口径落到 dock 底板。只改底板填充色，描边、圆角、几何
     * 与子组件的图标文字都不动 —— 这正是「只调底板」的验收口径。
     */
    private void applyDockPlateAlpha() {
        // m669：覆盖档变更后让导航模式钮重绘，onDraw 会从 dockPlateColor 重取统一底色。
        if (navModeButton != null) navModeButton.invalidate();
        if (dockPlate == null) return;
        Drawable bg = dockPlate.getBackground();
        if (bg instanceof android.graphics.drawable.GradientDrawable) {
            ((android.graphics.drawable.GradientDrawable) bg).setColor(
                    cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(this));
        }
    }

    /**
     * m264：整排底栏一次性显隐（总开关关掉时用）。
     *
     * 与 {@link #applyBottomRowLayout} 里的分项 setVisibility 不冲突：分项那次只在
     * 总闸开着时才执行，两边不会互相打架。这里把七颗 View 全措一遍，原因见调用处。
     */
    private void setRowVisibility(int vis) {
        View[] row = {appsButton, navModeButton, dockPlate, gardenDockSlots,
                gardenSystemToggles, gardenNavButtons, gardenMusicCard};
        for (View v : row) {
            if (v != null) v.setVisibility(vis);
        }
    }

    /** 面板里的一档步进；改完立刻落盘、重刷底板并留在本面板连调。 */
    private Sheet.Item dockAlphaStep(String label, final int delta, int shown) {
        return new Sheet.Item(label, "当前 " + shown + "%", Ui.ACCENT, new Runnable() {
            @Override public void run() {
                int now = cn.aomcarfiled.data.GardenDockAlpha.effective(
                        Prefs.widgetAlpha(GardenActivity.this),
                        Prefs.gardenDockAlpha(GardenActivity.this));
                Prefs.setGardenDockAlpha(GardenActivity.this, now + delta);
                applyDockPlateAlpha();
                showDockAlphaSheet();
            }
        });
    }

    /** 长按 dock 栏弹出的透明度面板：按档步进 + 一键 100% + 恢复跟随全局。 */
    private void showDockAlphaSheet() {
        int global = Prefs.widgetAlpha(this);
        int override = Prefs.gardenDockAlpha(this);
        int shown = cn.aomcarfiled.data.GardenDockAlpha.effective(global, override);
        String sub = override == cn.aomcarfiled.data.GardenDockAlpha.FOLLOW
                ? "跟随组件透明度 " + global + "% · 只改 dock 底板"
                : "独立覆盖 · 只改 dock 底板，图标文字不变";
        Sheet.show(this, "Dock 透明度", sub,
                dockAlphaStep("更透明 −10%", -10, shown),
                dockAlphaStep("更实 +10%", +10, shown),
                new Sheet.Item("100% 不透明", "底板全实，当前 " + shown + "%", Ui.ACCENT,
                        new Runnable() {
                            @Override public void run() {
                                Prefs.setGardenDockAlpha(GardenActivity.this, 100);
                                applyDockPlateAlpha();
                                showDockAlphaSheet();
                            }
                        }),
                new Sheet.Item("跟随全局", "恢复默认 · 组件透明度 "
                        + global + "%", Ui.TEXT_DIM, new Runnable() {
                            @Override public void run() {
                                Prefs.setGardenDockAlpha(GardenActivity.this,
                                        cn.aomcarfiled.data.GardenDockAlpha.FOLLOW);
                                applyDockPlateAlpha();
                                showDockAlphaSheet();
                            }
                        }));
    }
    private void shiftBottomRow(float tx, float alpha) {
        // m163：navModeButton 收进底板后一并跟动画（m162 时它在底板外漏挂）。
        View[] row = {appsButton, navModeButton, gardenDockSlots, gardenSystemToggles,
                gardenNavButtons, gardenMusicCard, dockPlate};
        for (View v : row) {
            if (v == null) continue;
            v.setTranslationX(tx);
            v.setAlpha(alpha);
        }
    }

    /** 松手不退出：底部栏回原位、顶部内容回显。 */
    private void settleBottomRow() {
        animateBottomRow(0f, 1f, SETTLE_MS, null);
        animateContentAlpha(view.contentAlpha, 1f, SETTLE_MS);
    }

    /** 进入动画：初始态先落（首帧只见壁纸），底部栏自左侧右滑入、渐显顶部内容。 */
    private void playEnter() {
        shiftBottomRow(rowOutX(), 0f);
        view.contentAlpha = 0f;
        view.invalidate();
        animateBottomRow(0f, 1f, ROW_IN_MS, null);
        animateContentAlpha(0f, 1f, ROW_IN_MS + 20);
    }

    /**
     * 底部栏整组补间。endAction 只挂 appsButton 一路（driving view），
     * 其余三路同步启动但不挂回调——窗口生命期由 finishNow 幂等 + onStop 兜底。
     */
    private void animateBottomRow(float toX, float toAlpha, long dur, Runnable end) {
        if (appsButton != null) {
            android.view.ViewPropertyAnimator a = appsButton.animate()
                    .translationX(toX).alpha(toAlpha).setDuration(dur)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
            if (end != null) a.withEndAction(end);
            a.start();
        }
        // m68：dock 栏底板一并随底排进出场（m64 漏挂——组件滑入淡入而底板
        // 静止，观感为「dock 栏不跟随组件动画」）
        animateRowTo(toX, toAlpha, dur,
                dockPlate, navModeButton, gardenDockSlots, gardenSystemToggles,
                gardenNavButtons, gardenMusicCard);
    }

    private void animateRowTo(float toX, float toAlpha, long dur, View... vs) {
        for (View v : vs) {
            if (v == null) continue;
            v.animate().translationX(toX).alpha(toAlpha).setDuration(dur)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                    .start();
        }
    }

    /** 顶部内容层透明度补间（GardenView.contentAlpha + invalidate）。 */
    private void animateContentAlpha(float from, float to, long dur) {
        if (view == null) return;
        // 快速进出会连开多条补间并发写同一个 contentAlpha；只留最后一条。
        if (contentAnimator != null) contentAnimator.cancel();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, to);
        a.setDuration(dur);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        a.addUpdateListener(an -> {
            // m36：窗口已销毁 / view 已置空时回调仍会到达（实测 NPE），就地掐断。
            if (view == null) { an.cancel(); return; }
            view.contentAlpha = (Float) an.getAnimatedValue();
            view.invalidate();
        });
        contentAnimator = a;
        a.start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // HOME/来电在淡出中把窗口藏起来时，不能等一个不再绘制的View回调才退出。
        if (closing && !exitFinished) finishNow();
    }


}
