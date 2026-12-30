package cn.aomcarfiled;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.compat.MapFloat;
import cn.aomcarfiled.compat.MapLauncher;
import cn.aomcarfiled.data.MapResizePolicy;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.NavigationLayoutPolicy;
import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.dock.DockMenu;
import cn.aomcarfiled.dock.DockMetrics;
import cn.aomcarfiled.dock.DockView;
import cn.aomcarfiled.svc.BootGuardService;
import cn.aomcarfiled.svc.BootMapLaunch;
import cn.aomcarfiled.svc.GuardPolicy;
import cn.aomcarfiled.ui.DotButton;
import cn.aomcarfiled.ui.GuideSheet;
import cn.aomcarfiled.ui.InputSheet;
import cn.aomcarfiled.ui.LyricMenu;
import cn.aomcarfiled.ui.PresetPicker;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ticker;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.card.NavCard;
import cn.aomcarfiled.widget.EmptySlotView;
import cn.aomcarfiled.widget.DestWidget;
import cn.aomcarfiled.widget.LayoutPreset;
import cn.aomcarfiled.widget.MapSlotView;
import cn.aomcarfiled.menu.HomeMenu;
import cn.aomcarfiled.menu.MapMenu;
import cn.aomcarfiled.menu.WidgetMenu;
import cn.aomcarfiled.widget.SlotGrid;
import cn.aomcarfiled.widget.WidgetHost;
import cn.aomcarfiled.widget.WidgetRegistry;
import cn.aomcarfiled.widget.WidgetView;

/**
 * 桌面本体。
 *
 * 版式是「格子绑定」的（对照原桌面普通版）：每套预设由若干固定格子组成，
 * 格子里放组件、留一块地图位，换预设时格子里的东西跟着保留。
 *
 * 刻意没有任何"首次使用引导弹窗"：降级版的目标用户是从原版迁移过来的，
 * 弹窗只会让他们觉得这东西不成熟。所有可发现性都放在界面本身
 * （空格子写着「添加组件」、圆钮和长按菜单里都有「全部应用」）。
 *
 * 返回键在这里被吞掉 —— 桌面不该能被返回键退出去。
 */
public class HomeActivity extends Activity {

    /** m218：从地图位「关联地图应用」回传（与 Dock 0x0D0C / 时间卡 0x0D0E 各自独立）。 */
    public static final int REQ_MAP_BIND = 0x0D10;

    private SlotGrid grid;
    private DockView dock;
    /**
     * m250：独立导航卡（三段式自绘）。挂在 gridWrap 上，几何来自
     * {@link SlotGrid#navBounds()}；导航态才可见，非导航 GONE 且不占位。
     */
    private cn.aomcarfiled.widget.NavPanelView navPanel;
    /** 当前是否处于导航态（用于判断"要重排几何了"）。 */
    private boolean navShown;
    private boolean navLayoutListenerAttached;
    /** m250：导航进出的几何重排时长（淡碰，不做位移 —— 位移会让卡片看起来在飞）。 */
    private static final long NAV_FADE_IN_MS = 220L;
    private static final long NAV_FADE_OUT_MS = 180L;

    /**
     * m250：把 SlotGrid 算出来的导航卡矩形套到 NavPanelView 上。
     *
     * 每次 SlotGrid 布局完成都会调一次（几何/档位可能因拖动、转屏、换版式而变），
     * 这里只做「同值早退」，没有动画、没有重新测量 —— 每帧成本是几次 int 比较。
     */
    private void syncNavPanelBounds() {
        if (grid == null || navPanel == null) return;
        if (!grid.navCardVisible()) {
            /*
             * m250：几何上放不下时也要收掉，不能只看 navShown。
             *
             * 为什么：navShown 记的是「导航态」，navCardVisible 记的是「几何上
             * 摆得下」。原来这里写 `&& !navShown` —— 意思是导航态里就别动
             * 面板，等淡出动画收尾。但空间不足时策略返回 visible=false，
             * 淡出动画压根不会启动（syncNavCard 里 active==navShown，进不去
             * 分支），结果 NavPanelView 带着上一轮的 MATCH_PARENT 尺寸挂在
             * 0,0-1189,720 全屏可见，把整个桌面盖住 —— 实测就是这么炸的。
             * 空间不足 = 不显示，这是需求第 7 条空间分配优先级的硬要求。
             */
            if (navPanel.getVisibility() != View.GONE) {
                navPanel.animate().cancel();
                navPanel.setAlpha(1f);
                navPanel.setVisibility(View.GONE);
            }
            return;
        }
        grid.navBoundsInView(navTmpRect);
        /*
         * m250：改 LayoutParams 而不是调 navPanel.layout()。
         *
         * 为什么：navPanel 是 gridWrap（FrameLayout）的子 View，每次父容器
         * onLayout 都会按 LayoutParams 重新摆放，直接 layout() 设的位置下一帧
         * 就被覆盖回 MATCH_PARENT（实测视图树里恒为 0,0-1189,720）。m183 的
         * 应用圆钮换档失效是同一类坑 —— FrameLayout 只认 LayoutParams。
         */
        android.view.ViewGroup.LayoutParams lp = navPanel.getLayoutParams();
        boolean paramsChanged = false;
        if (lp instanceof android.widget.FrameLayout.LayoutParams) {
            android.widget.FrameLayout.LayoutParams flp =
                    (android.widget.FrameLayout.LayoutParams) lp;
            if (flp.width != navTmpRect.width() || flp.height != navTmpRect.height()
                    || flp.leftMargin != navTmpRect.left || flp.topMargin != navTmpRect.top) {
                /*
                 * 必须**新建**一个 LayoutParams 再 set，不能改手上这个对象。
                 * 实测（m250）：改原对象再 setLayoutParams 传同一个引用，父容器
                 * 认不出变化，只应用了 margin、宽高还停在 MATCH_PARENT —— 视图树
                 * 里看到 668,5-1857,725（宽 1189 高 720），只有偏移生效。
                 */
                android.widget.FrameLayout.LayoutParams fresh =
                        new android.widget.FrameLayout.LayoutParams(
                                navTmpRect.width(), navTmpRect.height());
                fresh.leftMargin = navTmpRect.left;
                fresh.topMargin = navTmpRect.top;
                navPanel.setLayoutParams(fresh);
                paramsChanged = true;
            }
        }
        if (paramsChanged) navPanel.requestLayout();
        /*
         * m250：立刻自己量一次再摆一次。
         *
         * 为什么不能只靠 requestLayout：本方法是在 SlotGrid 的 onLayoutChange 里
         * 被回调的，也就是说**正处在一次 layout 流程中**；此刻挂起的
         * requestLayout 要等下一帧 ViewRootImpl.performTraversals 才会被消费，
         * 而 dumpsys / 触摸分发读的正是当前这一帧的 mLeft/mRight —— 实测抓到
         * NavPanelView 报 668,5-1857,725（宽 1189 = MATCH_PARENT 的旧测量值），
         * 但截图里导航卡其实已经画在 663..1179 × 0..144 的准确位置上：
         * 绘制用 canvas 裁剪、命中测试用 mLeft/mRight，两套不同步就会出现
         * 「看得见但点不到 / 点得到别处」。
         *
         * 自己 measure + layout 一次是 O(1)（NavPanelView 无子 View、无文本测量
         * 之外的活），换来三套矩形（绘制 / 触摸 / View）当场一致。
         */
        navPanel.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(
                        navTmpRect.width(), android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(
                        navTmpRect.height(), android.view.View.MeasureSpec.EXACTLY));
        navPanel.layout(navTmpRect.left, navTmpRect.top,
                navTmpRect.right, navTmpRect.bottom);
        navPanel.setCompact(grid.navCardCompact());
        /*
         * m276：导航卡的卡面透明度跟随「组件透明度」，与其它卡同源。
         * 每次布局都传一次（幂等，值没变则内部不动），保证设置页改完回来
         * 立刻生效——这条同步链与 WidgetHost.setPlateAlpha 的调用时机一致。
         */
        navPanel.setPlateAlpha(styleAlphaFor("nav"));
        if (navPanel.getVisibility() != View.VISIBLE && navShown) {
            navPanel.setVisibility(View.VISIBLE);
        }
        navPanel.invalidate();
    }

    /** m642：上一次的显示链签名（只在变化时打 NavDisp 日志）。 */
    private String lastDispSig = "";

    /** 导航卡矩形复用（避免每帧 new Rect）。 */
    private final android.graphics.Rect navTmpRect = new android.graphics.Rect();
    /** m229：底部 dock 从 DockView 拆出，独立一套配置 + 仿负一屏格子行。 */
    private cn.aomcarfiled.dock.BottomDockSlots bottomDock;
    /*
     * m259：主页底栏的「控制中心」——与负一屏同一套组件，不是另写一份。
     *
     * 用户「主页使用与负一屏相同的 Dock 功能」「系统功能按钮是控制中心」：
     * 复用 GardenSystemToggles（长条钮 + 四项状态读写）与 ControlCenterMenu
     * （2×2 宫格），两个类都不改一行，只在宿主侧换一次布局参数与弹窗锚点。
     * 复制一份过来做主页专用版，等于以后每次改 WiFi/音量逻辑都要改两处 ——
     * 这正是 AGENTS.md 里「唯一出口」原则要防的事。
     *
     * 主机位（menu/dismiss 的挂点）用 chromeOverlay：它是桌面根 FrameLayout，
     * 与 dock 的 body 平级，弹层不被 body 的权重约束裁切。
     */
    private cn.aomcarfiled.garden.GardenSystemToggles homeToggles;
    /**
     * m259 第二批：底栏的「回家 / 上班」与音乐卡，各一颗，与负一屏同一套组件。
     * 音乐卡内部自己 onAttachedToWindow 订阅 MediaBridge，宿主不用管轮询；
     * 导航钮要宿主绑 Listener（走 AmapShortcut，与负一屏同一路径）。
     */
    private cn.aomcarfiled.widget.NavButtonsWidget homeNavButtons;
    private cn.aomcarfiled.garden.GardenMusicCard homeMusicCard;
    /** 底栏容器（应用格 + 控制中心 + 导航 + 音乐卡）：applyChrome 重排要摘了重挂。 */
    private LinearLayout homeDockBar;
    /**
     * m270：底栏的叠放容器 = 底板 + 内容行。
     *
     * 为什么必须多一层 FrameLayout：底板要从九点钮右缘起算（不含九点钮），
     * 而内容行的左内衬是 dotSpace（九点钮宽 + 10dp）——两者左沿不同，
     * 用同一个 View 的背景表达不了。
     */
    private FrameLayout homeDockWrap;
    /** m270：底栏圆角底板（独立 View，与负一屏 dockPlate 同口径）。 */
    private View homeDockPlate;
    private LinearLayout body;
    /** Dock 栏藏起来时的兜底圆钮，只在需要时创建。 */
    private DotButton dot;
    /** m35 组件级切页：主内容根（grid+dock 的容器），出/回场动画主驱动。 */
    private static volatile java.lang.ref.WeakReference<HomeActivity> sLive;
    private LinearLayout chromeRoot;

    /**
     * m734：负一屏（透明以共享唯一场景层）在绕过 openSubPage 直接拉起或重建时，
     * 主页卡片层仍停在 alpha=1 会与负一屏叠画。由 GardenActivity onResume/onPause 调用。
     */
    public static void setChromeHiddenForGarden(boolean hidden) {
        HomeActivity h = sLive == null ? null : sLive.get();
        if (h == null || h.isFinishing() || h.isDestroyed()) return;
        float a = hidden ? 0f : 1f;
        if (h.chromeRoot != null) h.chromeRoot.setAlpha(a);
        if (h.dot != null) h.dot.setAlpha(a);
    }
    /** m35：从负一屏/应用页回来时播放整组组件回场动画（openSubPage 置位）。 */
    static boolean sChromeReenter;
    /**
     * m433：回场/离场的**方向**（{@link cn.aomcarfiled.data.ChromeExitDirection}），
     * 与 {@link #sChromeReenter} 同生命周期。
     *
     * <h4>为什么从 boolean 换成 int</h4>
     *
     * 原来是 {@code sChromeReenterDown}，只能表达"下沉/不下沉"两种。加了左滑
     * 打开应用页之后有第三个方向（横向左移），boolean 装不下 —— 硬塞的话
     * 左滑会套用"下沉"位移，方向感是拧的。
     */
    static int sChromeReenterDir = cn.aomcarfiled.data.ChromeExitDirection.NONE;

    /**
     * m697：本轮回前台是不是「从自家子页（负一屏/应用页/设置）回来」。
     *
     * <p>只用来决定要不要整棵重建组件树，见 {@link cn.aomcarfiled.data.HomeRebuildPolicy}。
     * 消费 {@link #sChromeReenter} 的地方顺便置位，回完就清。
     */
    private boolean reenteredFromSubPage;
    /**
     * m697：桌面上层要叠的是「自家页面」（设置/应用页/负一屏）。
     *
     * <p>为什么不能只看 {@link #sChromeReenter}：设置页是直接 startActivity 打开的，
     * 不走 openSubPage，所以那条路上 sChromeReenter 一直是 false —— 于是最常见的
     * 「设置 → 返回桌面」永远判成「不是从子页回来」，重建裁剪一次也用不上。
     */
    static boolean sOwnPageOpened;

    /** m697：设置页打开时登记一次，供桌面回前台判断这次回来是不是自家页面。 */
    public static void noteOwnPageOpened() {
        sOwnPageOpened = true;
    }
    /** m697：组件树是否已建过至少一次（判断要不要重建的另一半输入）。 */
    private boolean chromeBuilt;
    /**
     * m697：上次建完时的「布局输入指纹」（见 {@link cn.aomcarfiled.data.HomeLayoutSignature}）。
     *
     * <p>不用「偏好变了就重建」的监听器：桌面自己在 onResume 里就会写偏好
     * （无障碍自愈、开机守护计数），实测每次都判脏，等于没裁。只比布局真正依赖的那几个值。
     */
    private String lastLayoutSig;

    /** 当前生效的预设与格数，flip / 比例变化时不用重新算。 */
    public LayoutPreset preset = LayoutPreset.byId(LayoutPreset.DEFAULT);
    public int slotCount;
    /** 当前版式放不下的组件数。不为 0 时要在切版式的面板里如实说出来。 */
    public int hiddenCount;

    /**
     * 地图位与其 resolved 的地图包名。
     * 供悬浮地图贴位协议用（见 compat/MapFloat）：进前台/布局变动时上报矩形，
     * 离开时收起。没有地图位的版式里两者为 null。
     */
    private MapSlotView mapSlotView;
    public String mapPkg;
    /** 拖动小白条时用的节流上报任务；lastMapSync 是上一次发出的时刻。 */
    private final Runnable mapSync = new Runnable() {
        @Override
        public void run() {
            refreshMapFloat();
        }
    };

    /** m153：菜单类（menu/MapMenu）改完贴位参数后的统一回传入口。 */
    /** 拖动小白条或重启桌面时用的合并上报延迟，等沉浸栏/Dock/格子多轮布局落定后再发 showmap。 */
    private static final long MAP_SYNC_DEBOUNCE_MS = 180L;

    public void postMapSync() {
        if (mapSlotView != null) {
            mapSlotView.removeCallbacks(mapSync);
            mapSlotView.postDelayed(mapSync, MAP_SYNC_DEBOUNCE_MS);
        }
    }
    private long lastMapSync;

    /**
     * m127：拖地图主分隔条期间先收起悬浮高德。
     *
     * 旧路径每 90ms 发 showmap 让地图跟手，等于拖一次白条逼高德重排十几次窗；
     * 现在拖动中只发稀疏的 closemap，松手才按最终矩形贴一次。
     */
    private boolean mapResizeHiding;
    /** m755：单次跟手翻页手势内是否已收起悬浮高德（避免拖动每帧发广播）。 */
    private boolean mapClosedForSwipe;
    private long lastMapHideClose;
    private final Handler mapResizeHandler = new Handler(Looper.getMainLooper());
    /** 定时补收：拖动可能持续很久，高德浮窗会自恢复，不能只靠 begin 那一发。 */
    private final Runnable mapResizeCloseTick = new Runnable() {
        @Override
        public void run() {
            if (!mapResizeHiding) return;
            closeMapForResize();
            scheduleMapResizeClose();
        }
    };

    /** onResume/onPause 维护的前台标志：Activity.isResumed() 是隐藏 API，编译不过。 */
    private boolean homeVisible;
    /**
     * m218：桌面启动拉高德的就绪门。有浮层（首启体检引导 / 任何面板）挡着时不开门，
     * BootMapLaunch 会推迟拉起、等面板关闭后由 sheetObserver.onSheetHidden 再调 ready() 重试。
     * 用 Sheet.isShowing() 做单一事实源，避免引导面板 state 在两处各记一份而对不上。
     */
    private final BootMapLaunch bootMapLaunch = new BootMapLaunch(this,
            () -> !cn.aomcarfiled.ui.Sheet.isShowing());

    // ---- 开机守护（M5.5）信号位：BootGuardService 在窗口期间读写，规则见 svc/GuardPolicy ----
    /** 守护窗口是否活跃；只有活跃时下面两个信号位才有意义。 */
    public static volatile boolean sGuardActive;
    /** 本轮窗口内桌面成功到过前台（onResume 置位）。 */
    public static volatile boolean sGuardResumed;
    /** 本轮窗口内用户主动离开了桌面（onUserLeaveHint 置位）。 */
    public static volatile boolean sGuardUserLeft;
    /** 本次 onPause 是不是 onUserLeaveHint 先行通知过的（用户主动离开）。 */
    private boolean userLeaveHinted;

    public static void beginGuardWindow() {
        sGuardActive = true;
        sGuardResumed = false;
        sGuardUserLeft = false;
    }

    public static void endGuardWindow() {
        sGuardActive = false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        coldStart = savedInstanceState == null;   // m143：只有冷启动挂封面
        // m223：桌上已经起来 = 重启闹钟已经消费。兜底 cancel 同请求码可能残留的闹钟，
        // 防止它在约 5s 后再投一次 CLEAR_TASK 把刚稳定的桌面 + 高德浮窗推倒重来。
        cn.aomcarfiled.compat.LauncherRestart.cancelPending(this);
        // 有界重写迁移：横竖双记忆（_l/_p）→ 单键，必须在任何 Prefs 读取之前
        Prefs.migrateDualLayout(this);
        // m264：主页三个底栏开关并进负一屏那组共用键，幂等（迁完删旧键即跳过）。
        Prefs.migrateHomeDockSwitches(this);
        // m266：两个旧的底栏总闸键并入 GardenDockStore.enabled（幂等）。
        Prefs.migrateDockBarSwitches(this);
        // m226：小白点与三键导航单选化，老版本可能两个都开——收敛为一个后再读开关。
        Prefs.reconcileFloatNav(this);
        applyWindow();
        // 菜单是自绘在本 Activity 里的，悬浮地图是系统级浮窗：开菜单时让它让开
        Sheet.setObserver(sheetObserver);
        buildUi();
    }

    @Override
    protected void onDestroy() {
        // 不在这里清 Sheet 观察者：静态槽位可能正被负一屏占用（它在 onResume 接管、
        // 回桌面时由桌面的 onResume 抢回来），置空会顺手抹掉负一屏的保护。观察者
        // 是 WeakReference，宿主回收后 notify 拿到 null 自然变 no-op，不清也不泄漏。
        Ticker.remove(homeTogglesTick);   // m259：底栏控制中心的心跳
        /*
         * m337（用户「负一屏切换壁纸手势失效」；确认为「切过模式后失效」）：
         *
         * destroy() 内部会把全局持有权让出去（`if (sPrimary == this) sPrimary = null`），
         * 但**这里没有把字段本身置空**。于是下次 applyWallpaper() 看到
         * `wallpaperController != null` 就跳过重建，直接对一个 destroyed 的实例
         * resume —— 结果 sPrimary 永远是 null。
         *
         * 后果：负一屏手势调 switchVideoGlobal() 时 `p = sPrimary` 为空，
         * 静默 return，用户感知就是「切过壁纸模式后，负一屏上下划没反应」。
         * 桌面自己的手势走实例方法（第 741 行），不经过 sPrimary，所以桌面还好用 ——
         * 这正好解释了「只有负一屏失效」。
         *
         * 修法：销毁后必须断引用，让下一次 applyWallpaper() 真正新建，
         * 新实例的构造函数会重新接手 sPrimary。
         */
        if (sceneBackdrop != null) {
            // m591：场景实例是共享的，销毁顺序必须「先停层、再让控制器 release 场景」
            // —— 反过来的话层里还拿着一个已回收的 terrain 位图，下一帧就画到 recycled。
            sceneBackdrop.setActive(false);
            sceneBackdrop.release();
            sceneBackdrop = null;
        }
        if (wallpaperController != null) {
            wallpaperController.destroy();
            wallpaperController = null;
        }
        cancelChromeIn();               // 回场补间持有整组组件，销毁后不能再回调
        cn.aomcarfiled.data.NavCardStore.removeListener(navGridSync);  // m101
        cn.aomcarfiled.data.NavCardStore.unregister(this);  // m60：导航广播
        cn.aomcarfiled.svc.KuwoDirect.unregister(this);     // m366
        clearMapResizeHide();
        super.onDestroy();
    }

    /**
     * m127：主分隔条（地图宽高）开始拖动。
     *
     * 先收一发 closemap，再挂 500ms 的补收定时器。这里刻意不用
     * MapFloat.closeAnySustained()：那支的延时广播无法取消，短拖一下就松手时
     * 会在 restore 之后再把地图藏掉，表现为"松手后地图没了"。
     */
    private void beginMapResizeHide() {
        if (mapResizeHiding) return;
        if (!MapResizePolicy.shouldHideOnStart(mapPkg != null, homeVisible)) return;
        mapResizeHiding = true;
        lastMapHideClose = MapResizePolicy.NO_CLOSE;
        closeMapForResize();
        scheduleMapResizeClose();
    }

    /** 拖动中的稀疏补收；会被 onRatioDragging 和布局变化两条路径共用。 */
    private void closeMapForResize() {
        long now = android.os.SystemClock.uptimeMillis();
        if (!MapResizePolicy.shouldCloseAgain(mapResizeHiding, now,
                lastMapHideClose, MapResizePolicy.CLOSE_INTERVAL_MS)) return;
        lastMapHideClose = now;
        MapFloat.closeAny(this);
    }

    private void scheduleMapResizeClose() {
        mapResizeHandler.removeCallbacks(mapResizeCloseTick);
        if (!mapResizeHiding) return;
        mapResizeHandler.postDelayed(mapResizeCloseTick, MapResizePolicy.CLOSE_INTERVAL_MS);
    }

    /** 松手 / CANCEL：只在真的隐藏过时补一次最终贴位。 */
    private void endMapResizeHide() {
        boolean wasHiding = mapResizeHiding;
        mapResizeHiding = false;
        lastMapHideClose = MapResizePolicy.NO_CLOSE;
        mapResizeHandler.removeCallbacks(mapResizeCloseTick);
        if (!wasHiding) return;
        if (MapResizePolicy.shouldRestore(true, homeVisible, sheetOpen)) {
            if (mapSlotView != null) mapSlotView.post(mapSync);
        } else {
            // 桌面已退后台 / 面板正开着：保持收起，由各自的恢复路径接管
            MapFloat.closeAny(this);
        }
    }

    /** 生命周期收尾：只清状态，不恢复贴位（调用方本来就正在收起地图）。 */
    private void clearMapResizeHide() {
        mapResizeHiding = false;
        lastMapHideClose = MapResizePolicy.NO_CLOSE;
        mapResizeHandler.removeCallbacks(mapResizeCloseTick);
    }

    /**
     * 浮层开/关时让悬浮地图避让。
     *
     * 座舱里高德的悬浮窗层级压在我们整个窗口之上，面板再往上画也画不过去；
     * 关掉浮层再把地图叫回来，是唯一不依赖系统特权就能让菜单看得清的做法。
     *
     * sheetOpen 必须是粘滞的：菜单套菜单（桌面菜单 → 地图菜单）时，旧面板关掉会
     * 触发一次"叫回地图"，紧接着新面板又要求"让开"，两条广播的先后取决于 post 的
     * 时序 —— 实测就是新面板被地图盖住。状态位一立，谁后到都不会把地图放回来。
     */
    private boolean sheetOpen;

    private final Sheet.Observer sheetObserver = new Sheet.Observer() {
        @Override
        public void onSheetShown() {
            sheetOpen = true;
            // 不再要求 mapPkg 非空：高德浮窗会自恢复，布局里没有地图位时它也可能
            // 挂在屏幕上盖住面板。closeAnySustained 无条件收起并在 0.5s/1s 补收
            // 两发（m30），罩住弹层开着期间的自恢复窗口，见 MapFloat。
            if (homeVisible) MapFloat.closeAnySustained(HomeActivity.this);
        }

        @Override
        public void onSheetHidden() {
            sheetOpen = false;
            if (mapSlotView != null) mapSlotView.post(mapSync);
            // m218：面板（含首启体检引导）关掉 = 桌面启动完成的信号。若拉高德此前
            // 因就绪门未开而推迟，这里再投递一次让它重试；已拉过则 sConsumed 会挡住。
            bootMapLaunch.ready();
            // m221：同理补发开机自动任务——它也有面板就绪门，引导开着时被挡下，
            // 现在面板关了重投一次，让权限提示确实优先于一切开机动作。
            // boot task removed in free edition
        }
    };

    private void applyWindow() {
        // 隐藏状态栏（桌面上已经有时钟了，再顶一条系统时间就是重复信息），
        // 但保留导航栏 —— 那是用户在车机上回到这里的最后一条路。
        //
        // m232：SYSTEM_UI_FLAG_FULLSCREEN 在 Android 11(API30) 已废弃，车机 ROM 上
        // 从全屏页面（高德等）返回后系统可能把状态栏重新放出来。两条通道都走：
        // 老 flags 覆盖 API23~29，新 WindowInsetsController 覆盖 API30+；并在
        // onResume / onWindowFocusChanged 重新调用，确保每次回到桌面都重新隐藏。
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            StatusBarHider30.hide(this);
        }
        try {
            getWindow().setStatusBarColor(Ui.BG);
            getWindow().setNavigationBarColor(Ui.BG);
        } catch (Throwable ignore) {
        }
    }

    /**
     * m232：API30+ 的状态栏隐藏单独隔离成静态类。WindowInsetsController 是 API30
     * 才有的类，放进独立类里，API23 加载 HomeActivity 时就不会去解析它（沿用项目里
     * GnssStatus 桥接的隔离思路，避免低版本 NoClassDefFoundError）。
     */
    private static final class StatusBarHider30 {
        static void hide(Activity a) {
            try {
                android.view.WindowInsetsController c =
                        a.getWindow().getDecorView().getWindowInsetsController();
                if (c != null) {
                    c.hide(android.view.WindowInsets.Type.statusBars());
                    c.setSystemBarsBehavior(
                            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } catch (Throwable ignore) {
            }
        }
    }

    private void buildUi() {
        final int pad = Ui.dp(this, 3);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        chromeRoot = root;
        sLive = new java.lang.ref.WeakReference<HomeActivity>(this);
        /*
         * root 不铺底色（2026-11-04 修"自定义壁纸不显示"）：壁纸由 applyWallpaper
         * 贴在 android.R.id.content 上，root 自己再画一层不透明 Ui.BG 会把壁纸
         * 整层盖住。关壁纸/纯色/加载失败时的兜底底色都在 applyWallpaper 里给。
         */

        // 横屏车机上导航栏可能压在右下角。用 insets 把整块内容顶上去，
        // 而不是猜 navigation_bar_height（那个值在横屏下经常是错的）。
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int bottom = insets.getSystemWindowInsetBottom();
                int right = insets.getSystemWindowInsetRight();
                int left = insets.getSystemWindowInsetLeft();
                if (v.getPaddingBottom() != bottom || v.getPaddingRight() != right
                        || v.getPaddingLeft() != left) {
                    v.setPadding(left, 0, right, bottom);
                    chromeInsetLeft = left;
                    chromeInsetBottom = bottom;
                    // m270：底栏底板的右沿要扣掉右 insets，与圆钮落点同一套。
                    chromeInsetRight = right;
                    if (dot != null && dot.getParent() == chromeOverlay) {
                        // 竖排随 Dock 几何沿栏宽中线对齐、隐藏态落地图框内；
                        // 只有底部栏 / 兜底才用屏幕角锚点（placeDot 内按 dockSide 分流）。
                        placeDot();
                    }
                }
                return insets;
            }
        });

        /*
         * 不再套 ScrollView。
         *
         * 格子版式在构造时就保证"所有格子加间隔正好等于可见区"，永远不需要滚动；
         * 而 ScrollView 的 onInterceptTouchEvent 只要竖向位移超过 slop 就无条件抢手势，
         * 是 M2 拖拽失灵的头号元凶。既然版式不需要滚，就把它整根拿掉，
         * 这一类坑以后不会再踩。
         */
        FrameLayout gridWrap = new FrameLayout(this);
        grid = new SlotGrid(this);
        /*
         * m250：独立导航卡。它不是 SlotGrid 的子 View（SlotGrid 只管格子），
         * 挂在同一个 FrameLayout 上、按 SlotGrid 算出来的 navBounds() 摆放。
         *
         * 为什么挂在 gridWrap 而不是 grid 里塞一格：需求要求"不新增持久化 Slot"，
         * 塞进 grid 就会卷入 childOfSlot 的配对与拖动命中判定；挂在包一层反而是
         * 纯叠加，槽位体系完全不知道它存在。
         */
        navPanel = new cn.aomcarfiled.widget.NavPanelView(this);
        navPanel.setVisibility(View.GONE);
        // m38：右滑跟手——拖动过程逐帧把 0..1 进度交给桌面整组组件实时缩放淡出，
        // 松手未达阈值或转向就回弹；达到阈值才走原来的 onBlankSwipeRight 开页。
        grid.setSwipeProgressListener(new cn.aomcarfiled.widget.SlotGrid.SwipeProgressListener() {
            @Override public void onSwipeProgress(float progress) {
                if (transitioning) return;
                // m754：负一屏关闭后，右滑不触发桌面缩放淡出，避免停在半退场状态卡住。
                if (chromeMoveDir == cn.aomcarfiled.data.ChromeExitDirection.RIGHT
                        && !Prefs.gardenEnabled(HomeActivity.this)) {
                    return;
                }
                chromeTracking = true;
                // m755：手指开始滑动即收起悬浮高德（每次手势只发一次），避免地图悬停在缩放/平移中的桌面上脱节。
                if (progress > 0.02f && mapPkg != null && !mapClosedForSwipe) {
                    mapClosedForSwipe = true;
                    MapFloat.close(HomeActivity.this, mapPkg);
                }
                applyChromeProgress(progress);
            }
            @Override public void onSwipeCancel() {
                if (transitioning) return;
                animateChromeBack();
            }
        });
        grid.setPadding(pad, pad, pad, pad);
        grid.setCallback(new SlotGrid.Callback() {
            @Override
            public void onWidgetMenu(WidgetView wv, int slot) {
                showWidgetMenu(wv);
            }

            @Override
            public void onSwap(int from, int to) {
                swapSlots(from, to);
            }

            @Override
            public void onEmptySlot(int slot) {
                showAddSheet();
            }

            @Override
            public void onMapSlot() {
                openMap();
            }

            @Override
            public void onBlankMenu() {
                showDesktopMenu();
            }

            @Override
            public void onBlankSwipeRight() {
                openGarden();
            }

            /**
             * m433（用户「主页增加左滑手势打开应用页」）：左滑打开应用页。
             *
             * <p>走 {@link #openDrawerBySwipe()} 而不是 {@link #openDrawer()} ——
             * 前者整组跟着手指左移、应用页自右侧进入；后者是圆钮入口的"下沉"动效。
             * 落到的 Activity 完全一样。
             */
            @Override
            public void onBlankSwipeLeft() {
                openDrawerBySwipe();
            }

            /**
             * m433：跟手开始时报方向，让 {@link #applyChromeProgress} 知道
             * 这一程该往哪边移。
             *
             * <p>赋值给 {@link #chromeMoveDir} 而不是另立字段：跟手与离场必须是
             * 同一条方向，分两个字段就会出现"跟手往左移、松手却下沉"的错位。
             * 到达阈值后 {@link #openSubPage} 会再写一次同一个字段（值相同），
             * 幂等。
             */
            @Override
            public void onSwipeDirection(boolean towardRight) {
                chromeMoveDir = towardRight
                        ? cn.aomcarfiled.data.ChromeExitDirection.RIGHT
                        : cn.aomcarfiled.data.ChromeExitDirection.LEFT;
            }

            @Override
            public void onRatioChanged(float ratio) {
                Prefs.setRatio(HomeActivity.this, ratio);
                // 松手才重算卡数：栏宽过门槛就多摆一张，拖回去再收起来
                applySlotCount();
                // m127：隐藏态下这里不能贴位，恢复统一交给 onRatioDragEnd
                if (!MapResizePolicy.suppressShow(mapResizeHiding)
                        && mapSlotView != null) mapSlotView.post(mapSync);
            }

            /**
             * m303：导航卡白条松手 —— 存 nav_ratio，然后重排一次让新高度生效。
             *
             * 为什么不需要 applySlotCount()：这条白条只改「导航卡 : 时间卡」的
             * 竖向比例，不改栏宽，所以卡数不会变。
             *
             * 为什么不做 navTransient 保护：这条白条**只在导航期间存在**，
             * 不落盘等于拖了白拖；它改的是导航卡自身高度，不是 m250 要保护的
             * 底层行权重。
             */
            @Override
            public void onNavRatioChanged(float navRatio) {
                Prefs.setNavRatio(HomeActivity.this, navRatio);
                if (grid != null) grid.requestLayout();
            }

            /**
             * m305：导航白条拖动中 —— 立刻按新几何重摆导航卡。
             *
             * <h4>为什么不能等 onLayoutChange</h4>
             *
             * `syncNavPanelBounds()` 挂在 `grid.addOnLayoutChangeListener` 上，
             * 触发条件是 **SlotGrid 自身 bounds 变化**。拖这条白条时 SlotGrid
             * 一直铺满全屏、bounds 一次都不变，于是那个监听器不回调，
             * NavPanelView 停在旧位置 —— 表现就是用户报的
             * 「不显示拖动动画，只显示拖动结果」。
             *
             * 所以这里在每次 MOVE 主动调一次。代价：一次 measure+layout
             * （NavPanelView 无子 View，几十微秒），拖动帧率足够。
             *
             * 注意要先让 SlotGrid 把新几何算进字段：`syncNavigationGeometry()`
             * 是只算不摆的入口，正好用于"拖动中同步取真值"。
             */
            /**
             * m501：点导航白条 —— 导航卡在「列顶 / 第一张卡之后」两档间切换。
             * 位置写进 prefs，退出导航再进来仍保持（用户选的「退出后保留」）。
             * 换位后要清让位锁存：两档的第一张卡不同，锁存量必须按新档重算，
             * 否则沿用旧档的让位量会让卡片落在错位。
             */
            @Override
            public void onNavGripClick() {
                Prefs.setNavBelowFirst(HomeActivity.this, !Prefs.navBelowFirst(HomeActivity.this));
                NavigationLayoutPolicy.resetReservedNeed();
                applyLayout();
                /*
                 * m501：applyLayout 只是让 SlotGrid 标记重测；导航卡（NavPanelView）
                 * 的位置由 syncNavPanelBounds 按 navRect 摆，而那个监听器挂在 grid
                 * bounds 变化上 —— 换位没改 grid 全屏 bounds，不会自动回调。这里
                 * 先同步几何再主动摆一次，与 onNavRatioDragging 同理。
                 */
                if (grid != null) {
                    grid.syncNavigationGeometry();
                    syncNavPanelBounds();
                }
            }

            @Override
            public void onNavRatioDragging(float navRatio) {
                if (grid == null) return;
                grid.syncNavigationGeometry();
                syncNavPanelBounds();
            }

            @Override
            public void onRatioDragging(float ratio) {
                // m127：拖动中先藏起高德，只补发稀疏 closemap，绝不再每帧 showmap。
                if (mapResizeHiding) {
                    closeMapForResize();
                    return;
                }
                /*
                 * 非地图白条（或没装地图）保留旧的 90ms 跟手贴位。
                 * 节流 90ms：一次广播会让高德重排自己的窗，逐帧发会把拖动拖卡。
                 */
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastMapSync < 90) return;
                lastMapSync = now;
                if (mapSlotView != null) mapSlotView.post(mapSync);
            }

            @Override
            public void onRatioDragBegin() {
                beginMapResizeHide();
            }

            @Override
            public void onRatioDragEnd() {
                endMapResizeHide();
            }

            @Override
            public void onFlip() {
                /*
                 * m497（用户「导航模式下横向小白条功能缺失」+ 明确要求
                 * 「导航态所有白条都放开、永久生效退出后保留」）：删掉 m250
                 * 的 navTransient 拦截。
                 *
                 * <h4>为什么放开是安全的</h4>
                 *
                 * m250 担心"导航态临时几何写回用户配置"。但 setLayout 传给
                 * SlotGrid 的 rowW/ratio/flip 全是 Prefs 的**持久化值**，
                 * 导航挤压发生在 LayoutPreset.applyNav 的 frame 计算里，
                 * 并不写回 SlotGrid 的 rowWeights 字段。所以这里落盘的
                 * 是用户亲手拖/点出来的干净值，不是被导航挤压的临时值 ——
                 * 不存在"把临时几何写回去"的风险。
                 *
                 * 用户已明确选择"永久互换、退出后保留"，旧约束作废。
                 */
                // m568（用户「仪表盘左右不能对换卡片」）：dash 的左右几何只由
                // ratio 决定、根本不读 flip，点中央白条切 flip 画面纹丝不动。
                // 仪表盘改为直接交换两张卡的顺序（与三卡/竖屏点白条对调同语义），
                // 其余版式保持原 flip 行为。
                if ("dash".equals(preset.id)) {
                    swapSlots(0, 1);
                } else {
                    Prefs.setFlip(HomeActivity.this, !Prefs.flip(HomeActivity.this));
                    applyLayout();
                }
            }

            @Override
            public void onRatioReset() {
                /*
                 * 长按复位：复"地图 : 组件"的比例，顺带把右栏行高权重一起
                 * 归默认（长按的可能来自竖条也可能来自横条，两个都复最省事，
                 * 代价只是丢一次已保存的行高分配）。
                 *
                 * m497：按用户「导航态所有白条都放开、永久生效」删掉 m250 的
                 * 导航拦截。复位写的是 Prefs 默认值（不是临时几何），安全。
                 */
                Prefs.resetRatio(HomeActivity.this);
                Prefs.resetSplitRowWeights(HomeActivity.this);
                // 卡数也回自动：用户点"复位"想要的是这个版式的原样，包括摆几张
                Prefs.resetSlotTrim(HomeActivity.this);
                applySlotCount();   // 复位比例也可能跨过卡数门槛
                applyLayout();
            }

            @Override
            public void onGridDragging(float[] weights) {
                // 拖动中 SlotGrid 已经 requestLayout，这里不需要再做任何事：
                // 多一次 invalidate 只会让拖动掉帧
            }

            @Override
            public void onGridChanged(float[] weights) {
                // 松手才落盘，避免拖动过程中反复写 SharedPreferences。
                // 右栏行高单独存（splitRowWeights）。
                Prefs.setSplitRowWeights(HomeActivity.this, weights);
            }

            @Override
            public void onSwapRows(int index) {
                /*
                 * 格间白条点一下：相邻两格互换。
                 *
                 * 三卡布局的三格是「地图位 + 两张卡」，地图位也能参与：
                 *   缝邻着地图 → 改地图的格位（地图右移/左移一格），卡列表不动，
                 *                卡自动往地图腾出的那格挪 —— 视觉上就是两者互换；
                 *   缝夹在两卡之间 → 照旧换卡列表顺序。
                 *
                 * 上一版这里无条件 index--，等于把地图侧那条缝直接吃掉：用户点
                 * 地图旁边的小白条，白条会亮一下，画面纹丝不动（2026-11-15 反馈）。
                 */
                if (index < 0) return;
                /*
                 * m497（用户「导航模式下横向小白条功能缺失」+ 明确要求
                 * 「永久互换、退出后保留」）：删掉 m250 的 navTransient 拦截。
                 *
                 * <h4>为什么放开</h4>
                 *
                 * 导航态横条几何是存在的（探针实测 #1 H idx=0，位于两卡之间），
                 * 但这一句 return 让点击直接失效 —— 用户看到的就是"横条没了"。
                 * swapSlots 只换 widgets 顺序（+ split_row_w 对应项），
                 * setThirdsMapSlot 换地图格位，写的都是用户配置的干净值，
                 * 不是导航挤压的临时几何。用户已选"退出后保留"，旧约束作废。
                 */
                if ("thirds".equals(preset.id)) {
                    // 匿名 Callback 里 this 是回调对象本身，取上下文必须写外部类。
                    int mapAt = Prefs.thirdsMapSlot(HomeActivity.this);
                    if (index == mapAt) {
                        Prefs.setThirdsMapSlot(HomeActivity.this, mapAt + 1);
                        applyLayout();
                        return;
                    }
                    if (index + 1 == mapAt) {
                        Prefs.setThirdsMapSlot(HomeActivity.this, index);
                        applyLayout();
                        return;
                    }
                    int slot = index - (index > mapAt ? 1 : 0);
                    swapSlots(slot, slot + 1);
                    return;
                }
                swapSlots(index, index + 1);
            }

            @Override
            public void onVideoSwitch(int direction) {
                // 空白处单指上下划切换视频壁纸（开关与视频模式由 SlotGrid 前置判定）
                if (wallpaperController != null) wallpaperController.switchVideo(direction);
            }

        });
        gridWrap.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dock = new DockView(this);
        /*
         * 长按 Dock 栏里的图标 → 换成别的应用。
         *
         * 车机上"想换一个常用应用"这件事原来的路径是：进设置 → Dock 栏 → 挑一格。
         * 那是配置逻辑，不是使用逻辑；用户是在看着那个图标心里说"我想要的不是它"。
         * 所以长按直接给出这两个动作，改完立刻重画 Dock 栏。
         */
        dock.setCallback(new DockView.Callback() {
            @Override
            public void onItemLongPress(final int dockIndex, final String key, String label) {
                if (cn.aomcarfiled.dock.DockStore.KEY_GRID.equals(key)) {
                    // m148：底栏首格九点钮的长按 = 桌面菜单（竖屏布局的浮动圆钮退场）。
                    showDesktopMenu();
                    return;
                }
                showDockItemMenu(dockIndex, key, label);
            }

            @Override
            public void onAdd() {
                // 虚线「+」：走和应用选择页同一个回传通道，index = -1 表示加到末尾
                DockMenu.openPickerForAdd(HomeActivity.this);
            }
        });

        /*
         * 三层的结构：root(竖排) [ 顶部信息栏 · body ]。
         *
         * 信息栏放在 body 外面而不是 body 里面：Dock 栏换到左侧时，信息栏应该仍然横贯整屏，
         * 而不是被 Dock 栏挤到右边 —— 那条带子的职责是"贴着屏幕顶边报状态"，
         * 一旦被 Dock 栏推开，它就不再是"顶部"信息栏了。
         *
         * body 的方向与子 View 顺序由 applyChrome() 按 Dock 栏的方位重排。
         */
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        gridWrapHolder = gridWrap;
        /*
         * m250：导航卡与 SlotGrid 同尺寸叠在 gridWrap 上（SlotGrid 自己带内边距，
         * navBounds() 已把坐标系换成"本 View 坐标"）。
         *
         * 顺序：grid → navPanel。导航卡在最上层是对的 —— 它本来就在宿主卡上方
         * 那块地盘里，SlotGrid 的格子已经让开了，不会真盖住卡片；叠在上层只是
         * 为了拖动/换位动画期间不被卡片绘制盖出半截。
         *
         * 踩过的坑：grid 在 buildUi 早段（上面 576 行处）就 addView 进 gridWrap 了，
         * 我第一次在这里又 add 了一遍，直接 "The specified child already has a
         * parent" 崩在启动。gridWrap 的子 View 只在这里补 navPanel 一只。
         */
        gridWrap.addView(navPanel, new FrameLayout.LayoutParams(-1, -1));
        chromeOverlay = new FrameLayout(this);
        /*
         * m591：桌面也开一层独立的场景动画层（与负一屏同一个类）。
         *
         * <h4>为什么必须独立成层</h4>
         * 桌面这张动画壁纸原先画在 WallpaperController 的窗口背景里 —— 只有窗口
         * 背景失效才重画。实测空闲约 1 帧/秒、最长 45 秒不重画，拖动小白条期间也只有
         * 1~2 帧：用户看到的就是「拖白条把动画拖住了」。负一屏 m580 已经用
         * SceneBackdropView 解决过同一个问题（30fps 只重画这一层），这里照同一套走。
         *
         * 位置在 index 0：场景在最底层，组件/格子/底栏都在它上面，触摸不受影响
         * （普通 View 不吃事件）。
         */
        sceneBackdrop = new cn.aomcarfiled.ui.SceneBackdropView(this);
        chromeOverlay.addView(sceneBackdrop, 0, new FrameLayout.LayoutParams(-1, -1));
        chromeOverlay.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(chromeOverlay);
        // 桌面启动封面——冷启动盖一层「深色底 + 居中 logo」的图标启动封面接住
        // 壁纸/组件/天气的首屏空档，首帧就绪后按 LaunchCoverPolicy 淡出；热回场/重建不显示。
        if (coldStart) {
            launchCover = new cn.aomcarfiled.widget.LaunchCoverView(this);
            chromeOverlay.addView(launchCover,
                    new FrameLayout.LayoutParams(-1, -1));
            launchCover.beginReveal();
        }
        cn.aomcarfiled.data.NavCardStore.register(this);   // m60：高德导航广播
        cn.aomcarfiled.svc.KuwoDirect.attach(this);        // m366：酷我私有状态广播
        cn.aomcarfiled.svc.KuwoDirect.register(this);
        // m75：回桌面补一次昼夜同步——覆盖高德进程被杀重启后丢模式、以及桌面
        // 在后台期间错过的昼夜翻转；开关关时保持不发，交给高德自己的自动。
        //
        // m272：改走 NightMode.syncAmapNow —— 它内部有「与上次广播值相同就跳过」
        // 的幂等判断，所以从"每次 buildUi 无条件发"变成"只在真需要时发"，
        // 同时也覆盖了固定日间/夜间模式（那两种模式昼夜值永不变化，
        // 旧的 didChange 判据永远不成立，导致一次都发不出去）。
        cn.aomcarfiled.data.NightMode.syncAmapNow(this);
        applyChrome();
        populate();
        // m697：首建已完成，记下布局指纹，之后回前台按它判断要不要再建
        chromeBuilt = true;
        lastLayoutSig = cn.aomcarfiled.data.HomeLayoutSignature.capture(this);
        // m101：主副布局的格子跟着导航态走（导航中给时间卡接续导航卡，结束回音乐卡）
        // m250：起导航卡已是独立 View，这条监听同时负责所有版式的导航卡几何重排
        cn.aomcarfiled.data.NavCardStore.addListener(navGridSync);
        // 进首页时可能正处于导航中（从负一屏/桌面重启回来），先对一次齐。
        navShown = cn.aomcarfiled.data.NavCardStore.active(this);
        if (navShown) navPanel.setVisibility(View.VISIBLE);
    }

    /** 供 applyChrome 重排时复用，避免每次重新 new 一个 gridWrap。 */
    private FrameLayout gridWrapHolder;


    /**
     * 按 Dock 栏的方位重排 body。
     *
     * 栏可摆到底部/左侧/右侧/隐藏。这不是凑数：车机横屏 1280×720 上底栏固定吃掉 70dp，
     * 组件区只剩 600 出头，媒体卡和歌词卡都会被压扁；换到侧边立刻多出 70dp 的纵向空间。
     * 原桌面把这条做成可选项，正是同一个原因。
     */
    public void applyChrome() {
        if (body == null || dock == null) return;
        String side = Prefs.dockSide(this);
        /*
         * m255：主页 Dock 总开关关掉后，无论位置档位是 left/right/bottom，
         * 都当成"没有栏"处理——vertical/bottom 一起置假，body 走竖排 + 纯
         * gridWrapHolder 分支，不挂 DockView 也不挂 BottomDockSlots。
         * 位置档位原样留在 prefs 里，再打开开关时回到用户上次选的方位。
         */
        boolean dockOn = Prefs.homeDockEnabled(this);
        boolean vertical = dockOn && ("left".equals(side) || "right".equals(side));
        boolean bottom = dockOn && "bottom".equals(side);

        /*
         * m229：底栏从 DockView 拆出，方位二选一——底部用独立的 BottomDockSlots，
         * 侧边（left/right）才用 DockView。两者不会同时挂载。
         * 侧栏的 DockView 不再兼任底栏：setVertical 恒为 true（仅在侧栏分支用），
         * 底栏那套胶囊底板 / 音乐区从此不再出现。
         */
        dock.setVertical(true, Prefs.dockGear(this));
        /*
         * m701：把侧栏实际尺寸打一行（仅 debug 包）。
         *
         * 「改了档位到底有没有作用到布局」此前只能装机目视 —— 而截图在自动流程里
         * 读不出来。档位表是 44/52/64dp，打一行 w/h 就能直接对：w 应当等于
         * thickDp(gear) × 密度，差值就是档位差。数字比"看起来变宽了"可验收。
         */
        if (cn.aomcarfiled.BuildConfig.DEBUG) {
            dock.post(new Runnable() {
                @Override public void run() {
                    /*
                     * 档位必须**在 run 里**读，不能在 post 之前捕获：实测同一帧里
                     * applyChrome 会连跑多次，先捕获的旧档位会配上后一次布局出的
                     * 宽度，日志就成了「gear=2 但 w 还是档 0 的 77px」——正是我第一版
                     * 被误导的那条。读数与读值必须在同一时刻。
                     */
                    android.util.Log.d("aomcarfiled.Dock",
                            "gear=" + Prefs.dockGear(HomeActivity.this)
                                    + " count=" + Prefs.dockCount(HomeActivity.this)
                                    + " w=" + dock.getWidth() + " h=" + dock.getHeight()
                                    + " dpPx=" + Ui.dpf(HomeActivity.this, 1f)
                                    + " thickDp=" + cn.aomcarfiled.dock.DockMetrics
                                    .thickDp(Prefs.dockGear(HomeActivity.this)));
                }
            });
        }

        body.removeAllViews();
        /*
         * 方位切换时 View 还挂在旧父容器里——body.removeAllViews 只摘容器，
         * 摘不掉子 View 自己；不先脱离旧 parent，addView 直接炸
         * "child already has a parent"（01:15 实测崩点 applyChrome:389）。
         */
        if (dock.getParent() instanceof ViewGroup) {
            ((ViewGroup) dock.getParent()).removeView(dock);
        }
        if (bottomDock != null && bottomDock.getParent() instanceof ViewGroup) {
            ((ViewGroup) bottomDock.getParent()).removeView(bottomDock);
        }
        if (homeDockBar != null && homeDockBar.getParent() instanceof ViewGroup) {
            ((ViewGroup) homeDockBar.getParent()).removeView(homeDockBar);
        }
        if (homeDockWrap != null && homeDockWrap.getParent() instanceof ViewGroup) {
            ((ViewGroup) homeDockWrap.getParent()).removeView(homeDockWrap);
        }
        if (homeToggles != null && homeToggles.getParent() instanceof ViewGroup) {
            ((ViewGroup) homeToggles.getParent()).removeView(homeToggles);
        }
        if (homeNavButtons != null && homeNavButtons.getParent() instanceof ViewGroup) {
            ((ViewGroup) homeNavButtons.getParent()).removeView(homeNavButtons);
        }
        if (homeMusicCard != null && homeMusicCard.getParent() instanceof ViewGroup) {
            ((ViewGroup) homeMusicCard.getParent()).removeView(homeMusicCard);
        }
        if (gridWrapHolder.getParent() instanceof ViewGroup) {
            ((ViewGroup) gridWrapHolder.getParent()).removeView(gridWrapHolder);
        }
        body.setOrientation(vertical ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        int thick = dock.thicknessPx();
        LinearLayout.LayoutParams gridLp = vertical
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        LinearLayout.LayoutParams dockLp = vertical
                ? new LinearLayout.LayoutParams(thick, ViewGroup.LayoutParams.MATCH_PARENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thick);

        if (vertical) {
            if (dockCol == null) {
                dockCol = new LinearLayout(this) {
                    @Override protected void onMeasure(int widthSpec, int heightSpec) {
                        int available = Math.max(0, View.MeasureSpec.getSize(heightSpec)
                                - getPaddingTop() - getPaddingBottom());
                        String side = Prefs.dockSide(HomeActivity.this);
                        boolean vertical = "left".equals(side) || "right".equals(side);
                        int footer = vertical && dot != null
                                ? dot.sizePx() + Ui.dp(HomeActivity.this, 10) : Ui.dp(HomeActivity.this, 4);
                        LinearLayout.LayoutParams dockLp = (LinearLayout.LayoutParams) dock.getLayoutParams();
                        if (dockLp != null && View.MeasureSpec.getMode(heightSpec) != View.MeasureSpec.UNSPECIFIED) {
                            dockLp.height = Math.max(1, available - footer);
                            dockLp.weight = 0;
                        }
                        super.onMeasure(widthSpec, heightSpec);
                    }
                };
                dockCol.setOrientation(LinearLayout.VERTICAL);
            }
            dockCol.setPadding(0, Ui.dp(this, DockMetrics.SIDE_TOP_DP), 0, 0);
            dockCol.removeAllViews();
            dockCol.addView(dock, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            if ("left".equals(side)) {
                body.addView(dockCol, dockLp);
                body.addView(gridWrapHolder, gridLp);
            } else {
                body.addView(gridWrapHolder, gridLp);
                body.addView(dockCol, dockLp);
            }
        } else if (bottom) {
            /*
             * m229：独立底栏——只画应用图标 + 虚线环加号（和负一屏 dock 一致），
             * 无胶囊底板、无音乐区。左侧留出应用页圆钮的位置，避免压住第一格。
             *
             * 排布用 weight 而不是算绝对 leftMargin：应用格数是用户可改的
             * （BottomDockStore 1~5 格），宽度会变；重量分配天然「左边按内容、
             * 右边贴右沿」，格数改了也不用重算任何 x 坐标。
             *
             * 段落顺序见下方 m262 注释（控制中心已挪到最右）。
             */
            /*
             * m262 用户「主页的控制中心需要在最右端」。
             *
             * m259 只有控制中心一颗时它本来就在最右；m260 加了导航钮与音乐卡、
             * 按负一屏的顺序（控制中心 → 导航 → 音乐卡）往后接，控制中心就被挤到
             * 中间去了。这次把**控制中心挪到最末一位**，顺序变成：
             *
             *   九点钮 │ 应用格 │ 音乐卡(弹性) │ 导航 │ 控制中心←最右
             *
             * 为什么音乐卡排在导航左边而不是继续夹在两者之间：它是唯一吃剩余宽度的
             * 弹性段。弹性段放在最右会把它自己撑到屏边、右侧留白全给它；放在应用格
             * 右边、把两个固定宽度的钮留给最右，视觉上"功能区贴右沿"才成立。
             *
             * weight 仍然只给一个（音乐卡或空档），理由见上：两个同时为 1 会把剩余
             * 宽度对半分，宽档位下三键飞出（m193 踩过）。
             */
            body.addView(gridWrapHolder, gridLp);
            if (bottomDock == null) {
                bottomDock = new cn.aomcarfiled.dock.BottomDockSlots(this,
                        new cn.aomcarfiled.dock.BottomDockSlots.Host() {
                            @Override public void onPick(int index, String title) {
                                cn.aomcarfiled.data.BottomDockStore.openPicker(
                                        HomeActivity.this, index, title);
                            }
                            @Override public void onCount() {
                                showBottomDockCountSheet();
                            }
                        });
            }
            bottomDock.setSlotSizePx(thick);
            /*
             * m270 用户「主页底部栏底板和负一屏不一致」。
             *
             * m269 把底板画在 homeDockBar 自己的背景上，于是它从**屏幕最左**铺到
             * 最右，把九点钮也包了进去；负一屏的底板是从九点钮右缘 +6dp 起算的
             * （GardenBarPolicy.plateLeft），两者起点差整整一颗钮。
             *
             * 改法：底板恢复成**独立 View**，几何按负一屏同一组公式算——
             *   left  = plateLeft(buttonLeft, size, PLATE_GAP_DP)
             *   right = plateRight(width, uiRightInset, APPS_BUTTON_BOTTOM_DP)
             *   top   = 行的底距 rowBottom，height = thick
             * 容器从 LinearLayout 换成 FrameLayout 承载这层叠放：底板在下
             * （先 add），内容行在上（后 add）。这与负一屏的结构一致，
             * 也让"底板范围 ≠ 内容行范围"这件事有地方表达。
             *
             * 为什么不再用"容器背景"这个做法：容器背景天然覆盖整个容器，
             * 而底板必须从九点钮右边起——除非把容器本身缩进，但那会把
             * 应用格也一起右移（应用格的左内衬是 dotSpace，与底板的起点不同）。
             */
            if (homeDockBar == null) {
                homeDockBar = new LinearLayout(this);
                homeDockBar.setOrientation(LinearLayout.HORIZONTAL);
                homeDockBar.setGravity(Gravity.CENTER_VERTICAL);
            }
            homeDockBar.removeAllViews();
            homeDockBar.setBackground(null);   // m270：底板改独立 View，容器不再铺底
            /*
             * m271 用户「底部栏底板的应用格子脱离了，参考负一屏」。
             *
             * 根因：内容行左内衬用的是 dotSpace = thick + 10dp = 93px，而底板左沿
             * plateLeft = 6dp + thick + 6dp = 96px —— **格子起点比底板左沿还靠左 3px**，
             * 于是第一个格子压在底板外/贴着边缘，看起来"脱离了"。
             * 负一屏那边格子起点是 plateLeft + PAD_DP，稳定留 15px 内衬。
             *
             * 修法：内容行左内衬改成「底板左沿 + PAD_DP」，与负一屏同一套口径。
             * 底板左沿必须在设 padding 之前算出来，所以把这段几何前置到这里；
             * 下方的底板布局复用这两个变量，不再重算。
             */
            final int gearThick = dock.thicknessPx();
            final int plateBarW = getResources().getDisplayMetrics().widthPixels;
            final int btnLeft = chromeInsetLeft
                    + Ui.dp(this, cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_LEFT_DP);
            final int plateL = cn.aomcarfiled.data.GardenBarPolicy.plateLeft(
                    btnLeft, gearThick,
                    Ui.dp(this, cn.aomcarfiled.data.GardenBarPolicy.PLATE_GAP_DP));
            final int rowPad = Ui.dp(this,
                    cn.aomcarfiled.data.GardenBarPolicy.PAD_DP);
            // 左内衬 = 底板左沿 + pad（格子在底板内部，与负一屏一致）
            /*
             * m295：右内衬回到 8dp（m293 曾改 10dp）。
             *
             * 用户要的是"只把控制中心/音乐卡往里收"，不是把整行一起收。行内衬
             * 保持 8dp，内容侧的收缩改由 ccLp.rightMargin 单独表达——这样应用格、
             * 导航钮的位置完全不动，只有最右那一段让出几个 dp。
             */
            homeDockBar.setPadding(plateL + rowPad, 0, Ui.dp(this, 8), 0);
            homeDockBar.addView(bottomDock, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, thick));
            /*
             * m270：整行开关。关掉时 GONE + 宽度量 0（onMeasure 里处理），
             * 右侧功能区随之左移——只设 GONE 不够，WRAP_CONTENT 在 LinearLayout
             * 里仍会按 rowHeight 撑开高度，视觉上"格子没了但位置还占着"。
             */
            final boolean slotsOn = cn.aomcarfiled.data.BottomDockStore.enabled(this);
            bottomDock.setVisibility(slotsOn ? View.VISIBLE : View.GONE);

            final boolean ccOn = Prefs.homeControlCenter(this);
            final boolean navOn = Prefs.homeNavButtons(this);
            final boolean musicOn = Prefs.homeMusicCard(this);
            // 组间距与行内衬同一个 PAD_DP 值，直接复用上面算好的 rowPad。
            final int pad = rowPad;
            // 长条钮/导航钮/音乐卡高度统一取「应用图标实际边长」，与负一屏同口径。
            int plateH = Math.round(
                    cn.aomcarfiled.dock.BottomDockSlots.slotDiameterPx(this, thick));
            int plateTop = Math.max(0, (thick - plateH) / 2);
            /* m295：最右一段（控制中心 / 控制中心关时的音乐卡）额外右收 6dp，见下方 ccLp 注释。 */
            final int ccRightInset = Ui.dp(this, 6);

            /*
             * 弹性段只能有一个：
             *  - 音乐卡在 → 它 weight=1，吃掉应用格到导航之间的全部空档；
             *  - 音乐卡关 → 空档 weight=1 顶上，把导航/控制中心推到最右。
             * 两个同时 weight=1 会把剩余宽度对半分，宽档位下三键飞出（m193 踩过）。
             */
            /*
             * m295：控制中心关掉时，音乐卡就是最右一格——这时右边距要由它承担，
             * 否则"只收最右一段"的规则会失效（音乐卡会顶到 8dp 行内衬上）。
             *
             * 音乐卡开着但控制中心也开着时不加：那时音乐卡右边是控制中心，
             * 加 margin 会在两者之间凭空多出一道缝，破坏 PAD_DP 的统一节奏。
             */
            final int tailInset = ccOn ? 0 : ccRightInset;
            if (musicOn) {
                attachHomeMusicCard();
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                        0, thick, 1f);
                mLp.leftMargin = pad;
                mLp.rightMargin = tailInset;
                homeDockBar.addView(homeMusicCard, mLp);
                homeMusicCard.setVisibility(View.VISIBLE);
            } else {
                if (homeMusicCard != null) homeMusicCard.setVisibility(View.GONE);
                View spacer = new View(this);
                homeDockBar.addView(spacer, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }

            if (navOn) {
                attachHomeNavButtons(plateH);
                LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(
                        cn.aomcarfiled.widget.NavButtonsWidget.contentWidth(this, plateH),
                        plateH);
                navLp.leftMargin = pad;
                navLp.topMargin = plateTop;
                navLp.bottomMargin = plateTop;
                homeDockBar.addView(homeNavButtons, navLp);
                homeNavButtons.setVisibility(View.VISIBLE);
            } else if (homeNavButtons != null) {
                homeNavButtons.setVisibility(View.GONE);
            }

            /*
             * m295 用户「只左移主页的控制中心按钮和音乐组件几个 dp」。
             *
             * <h4>为什么加 rightMargin 而不是改整行内衬</h4>
             *
             * 改整行内衬会把应用格、导航钮一起推，那是"整体收窄"；用户要的是
             * **只有最右那一段**往回收，左边原封不动。rightMargin 加在最后一个
             * 子 View 上，正好只影响它自己（它右侧没有别的子 View 需要让位）。
             *
             * <h4>为什么是 6dp</h4>
             *
             * 实测（density 1.75 / 屏宽 1280 / 底板右沿 1273）：
             *   底板内沿 = 1273 − 10dp(17px) = 1256
             *   内容行右沿（当前）= 1280 − 8dp(14px) = 1266
             * 差 10px(≈6dp)。加 6dp 后控制中心右缘落在 1256，**与底板内沿齐平**，
             * 不再溢出到圆角外面——这正是"视觉对称"的具体含义：左边贴着底板
             * 左内沿，右边也该贴着右内沿，而不是压过圆角。
             *
             * 音乐卡是 weight=1 的弹性段，右边被控制中心挤着，所以它会自动跟着
             * 收 6dp，不需要单独改。
             */
            if (ccOn) {
                attachHomeControlCenter(thick);
                LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, plateH);
                ccLp.leftMargin = pad;
                ccLp.rightMargin = ccRightInset;   // m295：只收最右这一段
                ccLp.topMargin = plateTop;
                ccLp.bottomMargin = plateTop;
                // 最后 add = 最右一格，这就是「控制中心在最右端」。
                homeDockBar.addView(homeToggles, ccLp);
                homeToggles.setVisibility(View.VISIBLE);
            } else if (homeToggles != null) {
                homeToggles.setVisibility(View.GONE);
            }

            if (homeDockWrap == null) {
                homeDockWrap = new FrameLayout(this);
            }
            homeDockWrap.removeAllViews();
            if (homeDockPlate == null) {
                homeDockPlate = new View(this);
            }
            /*
             * m270：底板几何按负一屏同一组公式，而不是"铺满容器"。
             *
             *  - 左沿 = plateLeft(九点钮左缘, 钮径, PLATE_GAP_DP)
             *  - 右沿 = plateRight(窗口宽, 右 insets, APPS_BUTTON_BOTTOM_DP)
             *  - 顶底 = 与内容行同高同底距（height=thick，贴着行底）
             *
             * 这里用 chromeInsetLeft/Bottom 与 dock.thicknessPx()，与 applyDot
             * 里那颗九点钮用的是同一组数——两处同源，圆钮动底板就跟着动。
             */
            /*
             * m295 用户「底栏改回 4dp；只左移主页的控制中心按钮和音乐组件几个 dp」。
             *
             * 底板外边距回到 APPS_BUTTON_BOTTOM_DP(4dp)——m293/m294 把它改成 10dp
             * 是我想统一"底板到屏幕"与"底板内组间缝"的口径，但用户要的不是这个：
             * 底板位置保持原样，只把**内容**从右沿往里收。
             *
             * 所以对称感改由内容侧承担（见下面 ccLp.rightMargin），底板不动。
             */
            int plateR = cn.aomcarfiled.data.GardenBarPolicy.plateRight(plateBarW,
                    chromeInsetRight,
                    Ui.dp(this, cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP));
            /*
             * m296（笔记本侧实车修复，2026-11-29）：底板必须按「内容行真实宽」定位，
             * 不能用 DisplayMetrics。
             *
             * 实测（IHU01 / GuangDong_YF / Android 6.0.1 / 1280x720 @160dpi）：
             *   DisplayMetrics.widthPixels = 1160   ← 系统上报的可用宽
             *   homeDockBar.getWidth()     = 1280   ← 内容行布局落定后的真实宽
             * 两者差 120px，于是底板只排到 1153，而第 4 个子 View（控制中心）
             * 排在 1168..1255，整颗悬在底板外面 —— 用户「底栏只到导航按钮为止」。
             *
             * 注：chromeOverlay.getWidth() 同样是 1160（挂在被 setPadding 让位过的
             * 父级下），所以不能拿它当数据源；homeDockBar.getWidth() 才是 1280。
             *
             * 修法：底板右沿吃 homeDockBar 量完的宽。首帧量不到时先按原值排，
             * 再由下面的 post 回调补算一次；宽度已一致就跳过，不反复重排。
             * **不调 buildUi()** —— 整树重建会让首帧画不出来（实车试过会黑屏）。
             */
            final View plateView = homeDockPlate;
            final int plateLeftFinal = plateL;
            homeDockBar.post(new Runnable() {
                @Override public void run() {
                    int w = homeDockBar.getWidth();
                    if (w <= 0 || plateView == null) return;
                    int r = cn.aomcarfiled.data.GardenBarPolicy.plateRight(w,
                            chromeInsetRight,
                            Ui.dp(HomeActivity.this,
                                    cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP));
                    FrameLayout.LayoutParams lp =
                            (FrameLayout.LayoutParams) plateView.getLayoutParams();
                    if (lp == null) return;
                    int want = Math.max(0, r - plateLeftFinal);
                    if (lp.width == want) return;
                    lp.width = want;
                    lp.leftMargin = plateLeftFinal;
                    plateView.setLayoutParams(lp);
                }
            });
            /*
             * m274 用户「主页底部栏和应用页按钮不对齐」。
             *
             * 实测：九点钮底边 713、底栏行底边 720，两者高度都是 91，整条行低了 7px
             * —— 正好是 APPS_BUTTON_BOTTOM_DP（4dp × 1.75 密度地板 = 7px）。
             *
             * 根因是两个 View 挂在不同的父容器上，底距各算各的：
             *  · 九点钮挂 chromeOverlay，bottomMargin = chromeInsetBottom + 4dp；
             *  · 底栏挂 body（root 的竖排子级），body 贴到 root 底部，没有那 4dp。
             * 负一屏没这问题——它两者都在同一个 FrameLayout 里共用 rowBottom。
             *
             * 修法：把 homeDockWrap 的高度加一个 APPS_BUTTON_BOTTOM_DP，并让底板与
             * 内容行都**底对齐**（gravity=BOTTOM）。这样整条栏（底板 + 图标 + 按钮）
             * 一起上移 4dp，与九点钮同基线；不需要动 body 的布局语义，也不会把
             * 内容压进底板。
             *
             * 为什么不用 bottomMargin：body 是竖排 LinearLayout，子级的 weight
             * 分配会把多余空间吞掉，margin 顶不出可见偏移；加高度 + BOTTOM gravity
             * 与布局体系无关，任何 body 朝向都成立。
             */
            final int dockBottomPad = Ui.dp(this,
                    cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP);
            homeDockPlate.setBackground(homeDockPlateDrawable());
            FrameLayout.LayoutParams plateLp = new FrameLayout.LayoutParams(
                    Math.max(0, plateR - plateL), thick, Gravity.BOTTOM | Gravity.LEFT);
            plateLp.leftMargin = plateL;
            homeDockWrap.addView(homeDockPlate, plateLp);
            homeDockWrap.addView(homeDockBar, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, thick, Gravity.BOTTOM));
            /*
             * m274：wrap 用 bottomMargin 整体上移 dockBottomPad，与九点钮同底边。
             *
             * 为什么用 margin 而不是"加高 wrap + 内容底对齐"：后者只是把 wrap 撑高，
             * wrap 自身仍贴 body 底部（= 屏幕底），内容底对齐到 wrap 底 → 位置不变。
             * 只有 margin 才会让整条栏真的离开屏幕下沿。
             *
             * 高度保持 thick（不再 +7）：多出来的高度会由 body 的 weight 分配吃掉，
             * 视觉上没有任何作用，反而让 wrap 的测量高度与内容不一致。
             */
            LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, thick);
            wrapLp.bottomMargin = dockBottomPad;
            body.addView(homeDockWrap, wrapLp);
        } else {
            body.addView(gridWrapHolder, gridLp);
        }

        // m229：应用页入口不再收进 Dock 首格（底栏已独立且无 __grid 内置项），
        // 一律用浮动圆钮；底栏态的圆钮落在左下角，位置由 placeDot 处理。
        dock.setLeadGrid(false);
        applyDot();
        if (vertical) dock.reload();
        else if (bottomDock != null) bottomDock.invalidate();
    }

    /** m229：底部栏格数面板（独立配置，与侧栏 Dock 应用数量互不影响）。 */
    private void showBottomDockCountSheet() {
        DockMenu.showBottomCountSheet(this, new Runnable() {
            @Override public void run() {
                if (bottomDock != null) bottomDock.invalidate();
            }
        });
    }

    /**
     * m269：主页底栏的圆角底板（与负一屏 {@code GardenActivity.dockPlate} 同一套口径）。
     *
     * 为什么抽成方法而不就地建：透明度可能在任何时候变（设置页调组件透明度、
     * 昼夜翻转），重新 setBackground 时要用当时的颜色重算。就地写一次的话，
     * 后续没有地方能重建。
     *
     * 描边至少 1px：Ui.dp(1) 在低密度下可能取整成 1，仍保证细线可见；
     * 负一屏那处用的是 Math.max(1, ...)，这里保持同一写法，避免两边在
     * 某些密度下一条有一像素边、另一条没有。
     */
    private android.graphics.drawable.Drawable homeDockPlateDrawable() {
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(this));
        bg.setStroke(Math.max(1, Ui.dp(this, 1)),
                cn.aomcarfiled.garden.GardenSystemToggles.dockPlateEdge(this));
        bg.setCornerRadius(Ui.dpf(this, Ui.RADIUS_DP));
        return bg;
    }

    /**
     * m269/m270：透明度和昼夜变化后重建底板。触发点：
     *  · onResume（设置页改完组件透明度回来）
     *  · recreate / 主题切换（Ui.applyTheme 之后）
     *
     * m270 起底板是独立 View（{@link #homeDockPlate}），不再给容器设背景，
     * 所以这里重刷的是那块 View 的 background。
     * 只在底栏真的挂着时重建（方位为底部且开关开着），否则白建一个对象。
     */
    private void refreshHomeDockPlate() {
        if (homeDockPlate == null) return;
        if (!Prefs.homeDockEnabled(this)) return;
        if (!"bottom".equals(Prefs.dockSide(this))) return;
        homeDockPlate.setBackground(homeDockPlateDrawable());
    }

    /*
     * ===================== m259：主页底栏的控制中心 =====================
     *
     * 与负一屏共用的两个类：GardenSystemToggles（长条钮，自己 2s 节流读 WiFi/
     * 蓝牙/热点/音量态）与 ControlCenterMenu（2×2 宫格面板）。两个类一行没改，
     * 差异全在宿主侧：挂哪个父容器、菜单按哪颗钮定位。
     *
     * 为什么不把这套逻辑抽成一个「控制中心宿主」公共类再让两个 Activity 都用：
     * 负一屏那份的定位锚点是 gardenSystemToggles 且底排是 FrameLayout 绝对布局
     * （box.togglesLeft 已由 GardenBarPolicy 算好），主页这份是 LinearLayout
     * weight 排布（位置由布局引擎给）。抽公共类要么塞一堆 if，要么把其中一个
     * Activity 改成另一种布局体系 —— 都比复制 40 行接线贵。
     */

    /**
     * 创建（或复用）主页那颗控制中心长条钮，并把它挂到 chromeOverlay 上等布局。
     *
     * 注意它**不在** body 里：body 的底排高度就是 thick，钮比 thick 矮、
     * 上下还要留中线余量，挂 body 会被压扁。真正参与排布的是
     * 「往 homeDockBar 里加它」这一步（见 applyChrome 的 bottom 分支），
     * 这里只负责对象存在、Host 已绑、菜单与拦截层已就位，**不 addView 它自己**——
     * 挂了 chromeOverlay 再往 homeDockBar 加就是 "child already has a parent"，
     * 这一条第一次实现时踩过（applyChrome:1257 启动即崩）。
     */
    private void attachHomeControlCenter(int thick) {
        if (homeToggles == null) {
            homeToggles = new cn.aomcarfiled.garden.GardenSystemToggles(this);
            homeToggles.setContentDescription("控制中心");
            homeToggles.setHost(new cn.aomcarfiled.garden.GardenSystemToggles.Host() {
                @Override public void onOpenControlCenter() { openControlCenter(); }
            });
        }
        int plateH = Math.round(
                cn.aomcarfiled.dock.BottomDockSlots.slotDiameterPx(this, thick));
        homeToggles.setRowHeightPx(plateH);
        /*
         * m446：原来这里还建了宫格菜单 homeControlCenter + 全屏拦截层
         * homeControlDismiss（m163）。用户要求"放弃弹窗、直接打开原车控制中心"，
         * 那两块已随 ControlCenterMenu 一起删除 —— 留着一个永远不 show 的
         * 自绘 View 只会白占内存（2G 红线）。
         */
    }

    /**
     * m446：打开原车控制中心（用户「控制中心按钮放弃弹窗，改为按钮，到时候直接
     * 打开原车控制中心界面」）。
     *
     * <p>与负一屏共用 {@link cn.aomcarfiled.compat.ControlCenterLauncher}，
     * 不各写一套 —— 本项目吃过"两处各写一份、结果方向相反"的亏（描边那次）。
     * m163 的宫格弹窗 + 全屏拦截层 + 贴钮定位已整层删除。
     */
    private void openControlCenter() {
        if (!cn.aomcarfiled.compat.ControlCenterLauncher.open(this)) {
            Toast.makeText(this, "没有找到可用的控制中心界面", Toast.LENGTH_SHORT).show();
        }
    }

    /*
     * ============ m259 第二批：底栏的「回家 / 上班」与音乐卡 ============
     *
     * 两个组件都与负一屏共用同一份实现，本类只做接线：
     *  - NavButtonsWidget：MODE_ICON 紧凑双图标 + gardenStyle 方钮皮肤，
     *    点击走 AmapShortcut.go/fallback，与 GardenActivity 逐行一致
     *    （那条链路含「未设置家/公司 + 没有可用地图 → toast」的三级兜底）；
     *  - GardenMusicCard：封面 + 三键 + 只读进度条，自己 onAttachedToWindow
     *    订阅/退订 MediaBridge，宿主不需要额外轮询，也不该再订阅一份。
     *
     * 两者都不在这里 addView —— 挂载权唯一归 applyChrome，否则第二次布局就是
     * "child already has a parent"（第一批控制中心踩过，见 CHANGELOG m259 踩坑）。
     */

    /** 建（或复用）底栏导航钮并绑动作。高度由调用方按 plateH 传入，保证与图标等高。 */
    private void attachHomeNavButtons(int plateH) {
        if (homeNavButtons != null) return;
        homeNavButtons = new cn.aomcarfiled.widget.NavButtonsWidget(this);
        homeNavButtons.setMode(cn.aomcarfiled.widget.NavButtonsWidget.MODE_ICON);
        // 与负一屏同款皮肤：方钮小圆角 + 深色三态，而不是时间卡那种药丸。
        // 同一排里两颗钮长得不一样，用户会以为是两种功能。
        homeNavButtons.setGardenStyle(true);
        homeNavButtons.setContentDescription("回家 / 上班导航");
        homeNavButtons.setListener(new cn.aomcarfiled.widget.NavButtonsWidget.Listener() {
            @Override public void onGo(boolean home) {
                // m650：启动导航后延迟回桌面；没拉起导航才弹提示（见 NavReturnHome）。
                if (cn.aomcarfiled.compat.NavReturnHome.goThenHome(HomeActivity.this, home)) return;
                // 与负一屏同一句兜底文案：没设地址又没地图时，静默失败比报错更让人困惑。
                android.widget.Toast.makeText(HomeActivity.this,
                        home ? "未设置「家」，也没有可用地图" : "未设置「公司」，也没有可用地图",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 建（或复用）底栏音乐卡。它自己管 MediaBridge 订阅，这里只保证对象存在。 */
    private void attachHomeMusicCard() {
        if (homeMusicCard != null) return;
        homeMusicCard = new cn.aomcarfiled.garden.GardenMusicCard(this);
        homeMusicCard.setContentDescription("音乐");
    }

    /** 侧栏时栏与圆钮共用的那一列。 */
    private LinearLayout dockCol;
    private FrameLayout chromeOverlay;
    // m143：桌面启动封面——冷启动挂载，就绪淡出；热回场/重建不显示
    private cn.aomcarfiled.widget.LaunchCoverView launchCover;
    private boolean coldStart;
    private int chromeInsetLeft, chromeInsetBottom;
    /** m270：底栏底板右沿要扣右 insets。 */
    private int chromeInsetRight;

    /**
     * m259：主页控制中心长条钮的状态轮询。
     *
     * 为什么需要它：GardenSystemToggles 自己不注册心跳，负一屏那边是 GardenActivity
     * 的 tick 每 1s 调一次 {@code gardenSystemToggles.tick(now)}（内部再 2s 节流读态）。
     * 桌面原来没有心跳消费者，长条钮挂上来之后如果不接这一路，四颗状态点会永远停在
     * 首次构造时读到的值 —— 用户在别处开了 WiFi，回桌面看到的还是灰的。
     *
     * 只在这一颗钮真实可见时挂：桌面 24h 在前台，多一个每秒回调就是多一份常驻唤醒，
     * 2G 老车机上不能白给。
     */
    private final Ticker.Listener homeTogglesTick = new Ticker.Listener() {
        @Override public void onTick(long nowElapsed) {
            if (homeToggles != null && homeToggles.getVisibility() == View.VISIBLE) {
                homeToggles.tick(nowElapsed);
            }
        }
    };

    /**
     * 兜底圆钮：进「全部应用」的常驻入口。
     *
     * 2026-11-03 起它不再只在 Dock 隐藏时出现（原来那句"否则桌面上再没有去全部应用
     * 的地方"是 Dock 里还有九宫格那一版的前提）。现在九宫格从 Dock 里撤了，圆钮改成
     * 常驻，位置随 Dock 方位分流（placeDot 里实现）：
     *
     * - 左侧 / 右侧栏：挂在栏的最下方，沿栏宽中线对齐（动态跟随 Dock 几何，
     *   栏宽与圆钮直径同为 dock.thicknessPx()，故「居中」即左右沿与栏对齐）；
     * - 底部栏：保持屏幕左下角（栏已贴底，按钮下无空间，不强行塞进去）；
     * - 隐藏栏：落地图框左下角内侧（内缩约 6dp，避开高德 +/− 钮）；
     *   无地图位的版式（dash）兜底回屏幕左下角。
     *
     * 直径均取 Dock 厚度：标准70dp、窄档56dp。入口与栏使用同一尺寸出口，
     * 切换宽窄或方位时一起更新，不能再由圆钮内部的旧46dp默认值覆盖宿主尺寸。
     */
    private void applyDot() {
        if (gridWrapHolder == null || dock == null) return;
        if (dot == null) {
            dot = new DotButton(this);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openDrawer();
                }
            });
            dot.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showDesktopMenu();
                    return true;
                }
            });
            /*
             * m48：圆钮是绝对定位的外挂件，轴心按「父中心 - 自身左上角」换算。
             * 旋转屏 / insets 变化 / 换宽窄都会重新布局，轴心必须跟着重算，
             * 否则下一次动画仍绕旧中心缩，圆钮又会「原地不动」。
             */
            dot.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                     int ol, int ot, int or, int ob) {
                    if (l == ol && t == ot && r == or && b == ob) return;
                    alignPivotToGroup(v);
                }
            });
        }

        // 应用页入口跟随Dock同一份厚度，不能仍用固定46dp导致换宽窄不同步。
        dot.setSizePx(dock.thicknessPx());

        if (dot.getParent() != chromeOverlay) {
            if (dot.getParent() instanceof ViewGroup) {
                ((ViewGroup) dot.getParent()).removeView(dot);
            }
            int d = dot.sizePx();
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(d, d,
                    Gravity.BOTTOM | Gravity.LEFT);
            lp.leftMargin = chromeInsetLeft + Ui.dp(this, DockMetrics.APPS_BUTTON_LEFT_DP);
            lp.bottomMargin = chromeInsetBottom + Ui.dp(this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
            chromeOverlay.addView(dot, lp);
        } else {
            /*
             * m183：换宽窄档后必须同步写回圆钮的 LayoutParams 宽高。
             *
             * 原来只在首次挂载时用当时的厚度建一次 LayoutParams，之后调
             * setSizePx() 只改了 DotButton 内部的 sizePx 和 requestLayout()：
             * FrameLayout 下发给它的 MeasureSpec 是 LayoutParams 的精确值
             * （EXACTLY 旧尺寸），onMeasure 里 resolveSize(sizePx, EXACTLY old)
             * 只会原样返回 old —— 圆钮就永远停在挂载那一刻的直径上，
             * 标准档 64dp 切到窄档 52dp 也不缩。
             *
             * 所以这里补一次宽高写回；尺寸没变就不 setLayoutParams，
             * 避免每帧重排整层。
             */
            int d = dot.sizePx();
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dot.getLayoutParams();
            if (lp.width != d || lp.height != d) {
                lp.width = d;
                lp.height = d;
                dot.setLayoutParams(lp);
            }
        }
        placeDot();
    }

    /**
     * 取 v 左上角在 chromeOverlay 坐标系里的位置。
     * 用 getLeft/getTop 沿父链逐级累加——这是布局坐标，不受回场动画 scale/translate
     * 的绘制变换影响；不能用 getLocationOnScreen（它含缩放后的屏幕变换，
     * 回场动画 0.86→1 期间读到被缩小的 Dock 位置，会把圆钮算出偏位再跳回）。
     */
    private void locationInOverlay(View v, int[] out) {
        int x = 0, y = 0;
        View cur = v;
        while (cur != null && cur != chromeOverlay) {
            x += cur.getLeft();
            y += cur.getTop();
            android.view.ViewParent p = cur.getParent();
            if (!(p instanceof View)) break;
            cur = (View) p;
        }
        out[0] = x;
        out[1] = y;
    }

    /**
     * 按 Dock 方位把应用入口钮摆到合身位置。只改已挂载圆钮的 LayoutParams，
     * 不再来回 add/remove（那会在方位切换时炸 "child already has a parent"）。
     *
     * 竖排 / 隐藏两态依赖 Dock 或地图位的布局坐标（getLeft/getTop 累加，不受回场
     * 缩放影响），applyChrome 时还没布局，故一律 dot.post 到下一帧再算；
     * 底部态用屏幕角锚点，无需等布局。
     */
    private void placeDot() {
        if (dot == null || dot.getParent() != chromeOverlay) return;
        final int d = dot.sizePx();
        /*
         * m255：开关关掉（或老 hidden 档）时按"无栏"摆位——圆钮落地图框
         * 左下角内侧。不能仍读 left/bottom 去走 dock 几何：那时 dock 没挂载、
         * getWidth=0，圆钮会摆到屏幕外/错位。
         */
        String side = dockVisible() ? Prefs.dockSide(this) : "hidden";

        /*
         * m229：底栏已拆成独立的 BottomDockSlots（没有 __grid 内置项），应用页
         * 入口不再收进底栏首格——底部态也显示浮动圆钮，落在屏幕左下角。
         * 只有侧边/隐藏态走下面的按 Dock 几何定位逻辑。
         */
        /*
         * m639（用户「删除吧，滑一下就能进应用页」）：**没有 Dock 栏时不显示这颗圆钮**。
         *
         * 原来这里无条件 VISIBLE。无栏时它按下面的兜底落到屏幕左下角（有地图位则贴
         * 地图内角）—— 桌面上就剩一颗悬空的应用页键，底下什么都没有，看着像残留。
         * 而左滑手势（m433 openDrawerBySwipe）同样能进应用页，入口没有断。
         *
         * 有栏时保留：那时它贴着 Dock（底部在栏左侧空档、竖排在栏正下方），
         * 是 Dock 的配套入口，位置有依托。
         *
         * 实测依据：无 dock 时 uiautomator dump 里圆钮仍在 [16,613][107,704]，
         * 与有 dock 时逐像素一致 —— 说明它确实一直在，不是"本来就没了"。
         */
        dot.setVisibility(dockVisible() ? View.VISIBLE : View.GONE);

        final boolean vertical = "left".equals(side) || "right".equals(side);
        dot.post(new Runnable() {
            @Override public void run() {
                if (dot.getParent() != chromeOverlay) return;
                int[] anchor = new int[2];
                int left, bottomMargin;
                if (vertical) {
                    // 竖排：圆钮中心精确对齐 Dock 中线。用 Dock 的实际宽度算中心，
                    // 不依赖「直径==栏宽」的假设——宽窄档/内边距变化后仍居中。
                    // 作为栏正下方的独立按钮，与栏底留 4dp 间距（见下方 gap）。
                    if (dock == null) return;
                    locationInOverlay(dock, anchor);
                    int dockW = dock.getWidth() > 0 ? dock.getWidth() : d;
                    int dockCenterX = anchor[0] + dockW / 2;
                    left = dockCenterX - d / 2;
                    int dockBottom = anchor[1] + dock.getHeight();
                    // 竖排：圆钮作为栏正下方的独立按钮，与栏底拉开 DOT_GAP 间距，
                    // 不贴着栏底（贴着时看着像 Dock 的最后一格）。gap 与 dockCol 的 footer 预留联动。
                    int gap = Ui.dp(HomeActivity.this, 4);
                    bottomMargin = chromeOverlay.getHeight() - (dockBottom + d + gap);
                } else if ("bottom".equals(side)) {
                    // m229：底部态圆钮落在屏幕左下角（底栏 bar 已为其留出左侧空档）。
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dot.getLayoutParams();
                    lp.leftMargin = chromeInsetLeft + Ui.dp(HomeActivity.this, DockMetrics.APPS_BUTTON_LEFT_DP);
                    lp.bottomMargin = chromeInsetBottom + Ui.dp(HomeActivity.this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
                    dot.setLayoutParams(lp);
                    return;
                } else {
                    // 隐藏栏：地图框左下角内侧，内缩 6dp 避开高德 +/− 钮。
                    // 无地图位版式兜底回屏幕左下角。
                    if (mapSlotView == null) {
                        FrameLayout.LayoutParams lp =
                                (FrameLayout.LayoutParams) dot.getLayoutParams();
                        lp.leftMargin = chromeInsetLeft + Ui.dp(HomeActivity.this, DockMetrics.APPS_BUTTON_LEFT_DP);
                        lp.bottomMargin = chromeInsetBottom + Ui.dp(HomeActivity.this, DockMetrics.APPS_BUTTON_BOTTOM_DP);
                        dot.setLayoutParams(lp);
                        return;
                    }
                    locationInOverlay(mapSlotView, anchor);
                    int inset = Ui.dp(HomeActivity.this, 6);
                    left = anchor[0] + inset;
                    int mapBottom = anchor[1] + mapSlotView.getHeight();
                    bottomMargin = chromeOverlay.getHeight() - mapBottom + inset;
                }
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dot.getLayoutParams();
                lp.leftMargin = left;
                lp.bottomMargin = bottomMargin;
                dot.setLayoutParams(lp);
            }
        });
    }

    public void openDrawer() {
        /*
         * m438：圆钮入口保留下移淡入（用户「圆钮还是该保留下移淡入」）。
         *
         * 整组下沉离场（m53）+ 应用页纵向自上方滑落（m58），两段同方向。
         * 点按不是横扫，纵向落下更贴点按语义；"全局统一"的范围是左右滑动，
         * 不包含这条。
         */
        Intent i = new Intent(this, AppDrawerActivity.class);
        i.putExtra(AppDrawerActivity.EXTRA_ENTER_DIR,
                cn.aomcarfiled.data.ChromeExitDirection.DOWN);
        openSubPage(i, cn.aomcarfiled.data.ChromeExitDirection.DOWN);
    }

    /**
     * m433（用户「主页增加左滑手势打开应用页」）：横扫进入应用页。
     *
     * <p>与 {@link #openDrawer()} 的差别**只在动效方向**：圆钮是点按，走下沉；
     * 左滑是横扫，整组跟着手指往左推走，应用页自右侧进入。落到同一个
     * AppDrawerActivity，功能完全一致。
     *
     * <p>为什么不做成 openDrawer() 的别名：动效方向必须由**手势方向**决定，
     * 否则手指往左推、画面往下沉，方向感是拧的。
     */
    public void openDrawerBySwipe() {
        Intent i = new Intent(this, AppDrawerActivity.class);
        /*
         * m436：把入场方向告诉应用页，让它自右侧滑入、与这里的横向左移互逆。
         *
         * 不传的话应用页按缺省 DOWN 走下移淡入 —— 手指往左推、桌面往左走，
         * 应用页却从上方掉下来，方向拧着，观感上就像"没有进入动画"。
         */
        i.putExtra(AppDrawerActivity.EXTRA_ENTER_DIR,
                cn.aomcarfiled.data.ChromeExitDirection.LEFT);
        openSubPage(i, cn.aomcarfiled.data.ChromeExitDirection.LEFT);
    }

    /** 负一屏：壁纸 + 大时钟 + 歌词（菜园）+ 底部四格信息带。桌面右滑进入。 */
    public void openGarden() {
        if (!Prefs.gardenEnabled(this)) {
            // m754：若已产生跟手进度，必须回弹复原桌面，否则画面会卡在缩放淡出态。
            if (chromeTracking) animateChromeBack();
            return;
        }
        // m433：负一屏保持 RIGHT —— 纯缩放淡出，不加横向位移（m38 既有手感）。
        openSubPage(new Intent(this, GardenActivity.class),
                cn.aomcarfiled.data.ChromeExitDirection.RIGHT);
    }

    /** m35 组件级切页进行中（防连点重放）。 */
    private boolean transitioning;
    /** m53：本次离场是否走应用页的「下沉」变体（openSubPage 置位）。 */
    /** m433：本次离场方向（前缀 chromeMove 与旧 chromeMoveDown 一脉相承，现在装方向）。 */
    private int chromeMoveDir = cn.aomcarfiled.data.ChromeExitDirection.NONE;
    /**
     * m37：桌面整组组件出场/回场。m35 的 0.94/150ms 幅度太小、又被切页黑帧盖住，
     * 用户实机几乎看不到「缩小淡出」；这里放大幅度、拉长到 240ms（与负一屏
     * ROW_IN_MS=260 对齐），整组缩放仍只作用于组件层，壁纸层不参与。
     * m38：0..1 的跟手进度与出场补间共用同一映射，手指拖动时就实时缩放淡出，
     * 达到触发阈值后只补完剩余行程，不再"松手才开始播 240ms"。
     * m47：0.90 对整屏内容仍偏弱（1280 宽下边缘只内收 64px，远场卡片几乎看不出
     * 位移），收紧到 0.86——边缘内收 90px，离场与回场共用同一深度，两个方向对称。
     */
    private static final float CHROME_OUT_SCALE = 0.86f;
    /**
     * m53：应用页入场方向——应用钮单击后整组**下沉**离场（用户：「单击应用按钮
     * 不应该是上移而是下移进入应用页」）。原来的缩小淡出绕屏幕中心收，底部圆钮
     * 观感是向上飘（y 654→624）；叠加 72dp 下沉位移让入场方向明确向下，回场与
     * 之互逆（自下方上浮）。负一屏路径不用这个变体，保持 m47 调好的纯缩放口径。
     */
    private static final int CHROME_SINK_DP = 72;
    /**
     * m47：回场首帧的下限不透明度。
     *
     * 负一屏滑出时组件在 150ms 里 alpha 就从 0.15 掉到 0，之后还要等窗口切换；
     * 实测「负一屏已经看不见」到「桌面组件开始显形」之间有约 140ms 只有壁纸。
     * 回场若仍从 alpha=0 慢慢浮起，这 140ms 加上淡入的前半程会被读成「回桌面
     * 没有动画」。首帧直接落 0.35 接住空档，再用 sqrt 曲线把 alpha 尽快拉满。
     */
    private static final float CHROME_IN_ALPHA_FLOOR = 0.35f;
    private static final long CHROME_OUT_MS = 240, CHROME_IN_MS = 240, CHROME_BACK_MS = 170;
    /**
     * m660：离场补间结束后多等一帧再启动半透明子页。
     *
     * ViewPropertyAnimator 的 endAction 在 alpha 写到 0 的同一拍回调；若立刻
     * startActivity，Home 被暂停，最后那一帧「alpha=0 的干净画面」可能还没落到
     * 窗口缓冲里，子页半透明背景透出的仍是上一帧带组件残影的 Home。等 ~1 帧
     * 让干净帧真正呈现，再由子页入场，半透明卡片就不会和旧页组件叠成实心。
     */
    private static final long SUBPAGE_HANDOFF_SETTLE_MS = 34L;
    /**
     * m448：回场等焦点的上限。
     *
     * 正常情况下 {@code onWindowFocusChanged(true)} 在回场后一帧内就到
     * （实测与补间启动相差不到 20ms）。这个 500ms 只是给"焦点迟迟不来"
     * 的异常场景兜底，避免组件永久停在 scale=0.86 半透明。
     */
    private static final long CHROME_IN_FOCUS_WAIT_MS = 500;
    /**
     * m448：要求桌面在 {@code onNewIntent} 里补一次回场动画的 intent 标记。
     *
     * 只由 {@code AppDrawerActivity.finishAfterFade()}（应用页退出回桌面）打上，
     * 因为那条路径复用已有桌面实例、走 onNewIntent 而不走 onResume。
     * 其余启动 HomeActivity 的场景（重启桌面/开机任务）不应有这段假动画。
     */
    public static final String EXTRA_REENTER_ANIM = "reenter_anim";
    /**
     * m450：{@link #onNewIntent} 补回场时的方向（{@code ChromeExitDirection} 编号）。
     *
     * <p>与 {@link #EXTRA_REENTER_ANIM} 配套：前者说"要回场"，这个说"按哪个手势的轴回场"。
     * 由 {@code AppDrawerActivity} 从负一屏传来的值转填。
     */
    public static final String EXTRA_REENTER_DIR = "reenter_dir";
    /** m448：回场首帧已落、补间尚未启动（等待窗口焦点）。 */
    private boolean chromeInPending;
    /** m448：等待焦点的兜底定时器，保证任何情况下都能落回终态。 */
    private Runnable chromeInFallback;
    /** 跟手进度：0 = 组件原位，1 = 完全出场；commit 时按它续播剩余时长。 */
    private float chromeProgress;
    private boolean chromeTracking;
    /** m47：回场补间直接写整组 scale/alpha，离场、跟手、销毁前都必须先掐断它。 */
    private android.animation.ValueAnimator chromeInAnimator;

    /**
     * m35（用户需求「壁纸不动，切页只动组件」）：桌面整组组件缩小淡出后
     * 0/0 起子页。子页壁纸与桌面共用同一播放器（m33），壁纸视觉全程连续；
     * 回场动画由 onResume 的 sChromeReenter 触发。
     */
    private void openSubPage(Intent i) {
        openSubPage(i, cn.aomcarfiled.data.ChromeExitDirection.RIGHT);
    }

    /**
     * m433：dir = 离场方向（{@link cn.aomcarfiled.data.ChromeExitDirection}）。
     *
     * <pre>
     *   右滑 → 负一屏   RIGHT  纯缩放淡出（m38 原口径，不加位移）
     *   圆钮 → 应用页   DOWN   整组下沉 / 自下方回场（m53 原口径）
     *   左滑 → 应用页   LEFT   整组左移 / 自右侧回场（m433 新增）
     * </pre>
     *
     * <p>为什么圆钮打开应用页仍用 DOWN 而不是 LEFT：那是既有手感，用户没要求改；
     * 左滑作为**新手势**才采用与手指同向的横向位移。入口不同、动效不同是合理的，
     * 因为触发方式本身就不同（点按 vs 横扫）。
     */
    private void openSubPage(Intent i, int dir) {
        if (transitioning) return;
        transitioning = true;
        chromeMoveDir = dir;
        /*
         * m654：切页过渡期间暂停动画壁纸帧循环，别和 240ms 的缩放/透明补间抢 GPU。
         * 只有暂停，不释放场景。
         */
        pauseSceneForTransition();
        // m41/m755：离桌瞬间收起悬浮地图（若跟手阶段已收起则不再重复发广播）。
        if (mapPkg != null && !mapClosedForSwipe) {
            mapClosedForSwipe = true;
            MapFloat.close(this, mapPkg);
        }
        animateChromeOut(() -> {
            sChromeReenter = true;
            sChromeReenterDir = dir;
            /*
             * m660：先确保组件层已完全透明并让这一帧真正落屏，再启动子页。
             * 不然半透明应用页/负一屏会透出 Home 的最后一帧组件残影。
             */
            if (chromeRoot != null) chromeRoot.setAlpha(0f);
            if (dot != null) dot.setAlpha(0f);
            getWindow().getDecorView().postDelayed(() -> {
                try {
                    startActivity(i);
                    overridePendingTransition(0, 0);
                    /*
                     * m682：负一屏与应用页都是半透明主题（Theme.LegacyHome.Page），
                     * 壁纸统一由桌面这层唯一 SceneBackdropView 透出。不再对负一屏
                     * 特判保持暂停 —— 之前跳过 applySceneLayer() 会让桌面帧缓冲冻结
                     * 在进页时刻 T0，返回时负一屏一撤下就露出旧帧造成火车倒退。
                     */
                    applySceneLayer();
                } catch (Throwable t) {
                    sChromeReenter = false;
                    sChromeReenterDir = cn.aomcarfiled.data.ChromeExitDirection.NONE;
                    animateChromeIn();
                }
                transitioning = false;
            }, SUBPAGE_HANDOFF_SETTLE_MS);
        }, dir);
    }

    /**
     * m432：清掉所有卡片自身的渲染变换残留（FLIP 动画 + 待跑布局）。
     *
     * <p>卡片是 SlotGrid 里的子 View，桌面整组缩放与卡片自己的 FLIP 动画
     * 会叠加在同一个 View 树上。离场/回场这种"整组动"的时机，必须先让
     * 每张卡把自己的位移收干净，否则两套变换同时写、观感错乱。
     *
     * <p>遍历顺序无关，每张卡清各自的四个 View（封面/歌名/进度/三键）。
     */
    private void clearCardAnimResidue() {
        if (grid == null) return;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View ch = grid.getChildAt(i);
            if (ch instanceof cn.aomcarfiled.card.CardView) {
                cn.aomcarfiled.card.CardView cv =
                        (cn.aomcarfiled.card.CardView) ch;
                /*
                 * 只有 MediaCard 有 FLIP 动画。用 instanceof 而不是反射判类型 ——
                 * 反射在这里既慢又容易写错，类型判断本来就是编译期信息。
                 */
                if (cv instanceof cn.aomcarfiled.card.MediaCard) {
                    ((cn.aomcarfiled.card.MediaCard) cv).clearAnimResidue();
                }
            }
        }
    }

    /** 桌面组件组：主内容 + 应用入口钮。壁纸背景不在其中。 */
    private View[] chromeGroup() {
        int n = 1 + (dot != null ? 1 : 0);
        View[] g = new View[n];
        int i = 0;
        g[i++] = chromeRoot;
        if (dot != null) g[i++] = dot;
        // m48：取组即同步轴心——每次落值/启动补间前都对一遍，布局或 insets 变了也不会用旧轴心。
        for (View v : g) alignPivotToGroup(v);
        return g;
    }

    /**
     * m48：让整组组件「绕同一个屏幕中心」缩放。
     *
     * chromeRoot 铺满屏幕，pivot 默认自身中心 = 屏幕中心，缩放天然是向中心收；
     * 但应用入口圆钮（chromeOverlay 的独立子 view）绝对定位、pivot 默认自身中心。
     * 0.86 的缩放下圆钮自身只收 5dp、坐标一点不动，
     * 而整组边缘已经内收 90px——于是它看着像「没跟着组件走，留在原地」。
     *
     * 把 pivot 换算成父坐标系里的屏幕中心后，这枚外挂件与整组绕同一中心缩放：
     * 位置（向中心收）+ 尺寸（同步缩）一起变，观感上就是跟着整组位移。
     * pivot 允许超出自身范围，View 不裁剪，是合法用法。
     * 前提：该控件 translation 恒 0（本类从不给它设位移），否则换算要另算。
     */
    private void alignPivotToGroup(View v) {
        if (v == null) return;
        View parent = (v.getParent() instanceof View) ? (View) v.getParent() : null;
        if (v == chromeRoot || parent == null
                || parent.getWidth() <= 0 || parent.getHeight() <= 0) {
            // 主内容铺满屏幕；父容器还没量出来时退回自身中心，别用 0 尺寸算出负偏差。
            v.setPivotX(v.getWidth() * 0.5f);
            v.setPivotY(v.getHeight() * 0.5f);
            return;
        }
        v.setPivotX(parent.getWidth() * 0.5f - v.getLeft());
        v.setPivotY(parent.getHeight() * 0.5f - v.getTop());
    }

    /**
     * m38：跟手逐帧落值。缩放与透明度用同一条线性映射（1→{@link #CHROME_OUT_SCALE} / 1→0），
     * 这样手指拖到哪、组件就收缩到哪；不启动补间，避免每帧叠动画造成粘滞。
     * m48 起轴心由 {@link #chromeGroup()} 统一对齐到屏幕中心，外挂件与主内容同一条轨迹。
     */
    private void applyChromeProgress(float p) {
        cancelChromeIn();               // 手指接管：回场补间也在写 scale/alpha，先掐断
        // m654：回场动画被手指打断，立即恢复被暂停的动画壁纸（幂等：已在跑则不动）。
        resumeSceneForTransition();
        chromeProgress = Math.max(0f, Math.min(1f, p));
        float s = 1f - (1f - CHROME_OUT_SCALE) * chromeProgress;
        float a = 1f - chromeProgress;
        /*
         * m433：跟手位移也按方向走。
         *
         * 原来这里硬写 translationY(0f)，注释说"跟手只认原位"。那是只有右滑
         * 时的正确做法（负一屏是覆盖式页面，不需要横向推）。加了左滑之后必须有
         * 位移 —— 否则手指往左推、组件只顾自己缩小不动，手感是断的。
         *
         * 位移量与离场动画同一口径（{@link #chromeSwingPx}），跟手到头正好是
         * 离场动画的起点，衔接不跳。
         */
        final int dir = chromeMoveDir;
        final float swing = chromeSwingPx();
        float tx = cn.aomcarfiled.data.ChromeExitDirection
                .translationXPx(dir, chromeProgress, swing);
        float ty = cn.aomcarfiled.data.ChromeExitDirection
                .translationYPx(dir, chromeProgress, swing);
        for (View v : chromeGroup()) {
            v.animate().cancel();       // 取消上一帧可能残留的补间
            v.setScaleX(s);
            v.setScaleY(s);
            v.setAlpha(a);
            v.setTranslationX(tx);
            v.setTranslationY(ty);
        }
    }

    /**
     * m433：离场位移的基准距离（px）。
     *
     * <p>横轴取整屏宽（把当前页整块推走，与"第 0 页往左推露出下一页"一致）；
     * 纵轴取 {@link #CHROME_SINK_DP}（72dp，只补偿绕中心缩放造成的上飘，
     * 不是整屏下沉）。两者差一个量级是刻意的：横向切页是真正的位移，
     * 下沉只是补偿项。
     */
    private float chromeSwingPx() {
        return chromeSwingPx(chromeMoveDir);
    }

    /** m433：带方向的版本 —— 回场时 chromeMoveDir 已经是上一轮的值，不能再用它。 */
    private float chromeSwingPx(int dir) {
        return cn.aomcarfiled.data.ChromeExitDirection.isHorizontal(dir)
                ? getResources().getDisplayMetrics().widthPixels
                : Ui.dp(this, CHROME_SINK_DP);
    }

    /** 未达触发阈值松手 / 手势转向：从当前进度平滑回弹到原位。 */
    private void animateChromeBack() {
        cancelChromeIn();
        // m654：跟手回弹后场景要恢复（若之前被回场动画暂停过）。
        resumeSceneForTransition();
        chromeTracking = false;
        chromeProgress = 0f;
        mapClosedForSwipe = false;
        for (View v : chromeGroup()) {
            // m433：横轴也要归零 —— 左滑跟手中途放弃时，translationX 必须回到 0。
            android.view.ViewPropertyAnimator a = v.animate()
                    .scaleX(1f).scaleY(1f).alpha(1f)
                    .translationX(0f).translationY(0f).setDuration(CHROME_BACK_MS)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            if (v == chromeRoot) a.withEndAction(new Runnable() {
                @Override public void run() { refreshMapFloat(); }
            });
            a.start();
        }
    }

    /** 整组组件缩小淡出：m38 从跟手进度续播，只跑剩余时长；菜单入口 p=0 走满 240ms。 */
    private void animateChromeOut(Runnable done) {
        // m433：无参重载沿用"纯缩放"口径（负一屏语义），调用方要方向请用三参版本。
        animateChromeOut(done, cn.aomcarfiled.data.ChromeExitDirection.RIGHT);
    }

    /**
     * m53：离场带方向。原 moveDown 语义现在由 dir 表达：
     * 缩小绕屏幕中心收会让底部圆钮上飘约 32px，下沉位移把它盖成净向下；非下沉
     * 路径位移目标 0，顺带把回场被打断可能残留的位移清回原位。
     */
    private void animateChromeOut(Runnable done, int dir) {
        /*
         * m432（用户「负一屏返回主页，三键动画不对劲」）：离场前先清掉卡片
         * 自身的 FLIP 残留。
         *
         * <h4>为什么会叠加</h4>
         *
         * 用户拖卡片跨档 → MediaCard.flipPlay 启动 220ms 的 translationY 动画。
         * 若在 220ms 内点负一屏，这里开始整组缩小淡出（240ms）—— 两个动画
         * **同时**写同一个 View 树：卡片的 translationY 在动，chromeRoot 的
         * scale/alpha 也在动。视觉上三键在"缩小的同时还在自己跳位置"。
         *
         * 更麻烦的是 220ms 结束前就 startActivity 了：桌面进入后台，
         * Choreographer 停摆，卡片的 translationY 冻结在中途值上。回场时
         * applyShape 因四态全等早退（尺寸没变），没人清它 → 三键永久偏移。
         *
         * <h4>为什么在离场动画之前清，而不是等 onPause</h4>
         *
         * 离场动画本身有 240ms，用户会看到这段过程。若等到 onPause 才清，
         * 前 240ms 里三键仍在叠加位移 —— 用户看到的就是"动画不对劲"。
         * 在动画开始前清，整段离场过程都是干净的。
         */
        clearCardAnimResidue();
        cancelChromeIn();
        float p = chromeTracking ? chromeProgress : 0f;
        chromeTracking = false;
        long dur = Math.round(CHROME_OUT_MS * (1f - p));
        /*
         * m433：位移按方向算，不再只认"下沉"。
         *
         * LEFT  → translationX = −屏宽（整页推走）
         * DOWN  → translationY = +72dp（补偿上飘）
         * RIGHT → 两者都是 0（负一屏既有手感，纯缩放）
         *
         * 用 ChromeExitDirection 的纯函数算，而不是在这里写 switch ——
         * 那套算术要能被离线断言覆盖，而本类引用 Android 类不能进纯 javac 检查。
         */
        final float swing = chromeSwingPx();
        final float outTx = cn.aomcarfiled.data.ChromeExitDirection
                .translationXPx(dir, 1f, swing);
        final float outTy = cn.aomcarfiled.data.ChromeExitDirection
                .translationYPx(dir, 1f, swing);
        if (dur <= 0) {
            applyChromeProgress(1f);
            for (View v : chromeGroup()) {
                v.setTranslationX(outTx);
                v.setTranslationY(outTy);
            }
            if (done != null) done.run();
            return;
        }
        View[] g = chromeGroup();
        for (int i = 0; i < g.length; i++) {
            android.view.ViewPropertyAnimator a = g[i].animate()
                    .scaleX(CHROME_OUT_SCALE).scaleY(CHROME_OUT_SCALE).alpha(0f)
                    .translationX(outTx).translationY(outTy)
                    .setDuration(dur)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f));
            if (i == 0 && done != null) a.withEndAction(done);
            a.start();
        }
    }

    /**
     * 整组组件回场（m47）：scale 0.86 → 1 收尾减速，alpha 走 sqrt 曲线前快后慢。
     *
     * 三件事：
     * ① 首帧先落 {@link #CHROME_IN_ALPHA_FLOOR}，不等补间跑起来——窗口出现的这一帧
     *    就有半可见内容，接住负一屏滑出与窗口切换之间约 140ms 的纯壁纸空档；
     * ② alpha 与 scale 用不同曲线：p=0.25 时 alpha 已到 0.675、p=0.5 到 0.81，而缩放
     *    此时才 0.921 / 0.965——先「出现」再「放大」，放大是收尾动作而不是显形手段；
     * ③ 单条 ValueAnimator 驱动，跟手/离场会先 cancelChromeIn()，不会有两路抢写。
     */
    /**
     * m448（用户「应用页返回桌面，桌面也需要缩放动画」）：回场补间**等窗口拿到焦点后再跑**。
     *
     * <h4>实测出来的根因</h4>
     *
     * 改前的写法是在 {@code onResume} 里直接启动 240ms 补间。实测时序（logcat）：
     *
     * <pre>
     *   animateChromeIn START t=271749  focused=false
     *   animateChromeIn END   t=272000  focused=true    ← 全程 251ms
     * </pre>
     *
     * 也就是说：**整段缩放动画都在窗口尚未获得焦点时播完了**，等窗口真正可见，
     * 组件早已停在 scale=1 / alpha=1 的终态。用户看到的是静止画面，于是判断
     * "返回没有动画"。连拍抓帧也印证：第 1→2 帧差异 68.5%（动画已结束的跳变），
     * 之后 2.67 → 1.33（静止）。
     *
     * <h4>改法：首帧照落，补间等焦点</h4>
     *
     * 分成两段：
     * ① {@link #primeChromeIn()} 立刻把首帧落成「缩小 + 半透明 + 位移」，
     *    这样窗口一出现就是"还没回来的样子"，接住上一页淡出留下的空档；
     * ② {@link #startChromeInAnimator()} 等 {@code onWindowFocusChanged(true)} 再跑补间，
     *    保证缩放进程落在**用户真正看得见**的那 240ms 里。
     *
     * <h4>为什么还要超时兜底</h4>
     *
     * 个别场景（分屏、画中画、某些 ROM 的焦点抢占）可能长时间不回调焦点。
     * 若只等焦点，组件会永久停在 scale=0.86 半透明。所以放一个 500ms 的
     * 定时兜底：到点无论有没有焦点都跑，保证任何情况下都能落回终态。
     */
    private void animateChromeIn() {
        // m654：回场缩放动画期间也先暂停场景，动画结束（startChromeInAnimator 末尾）再恢复。
        pauseSceneForTransition();
        primeChromeIn();
        /*
         * 已经在焦点态（比如 Activity 重建、或从设置页快速返回）就没必要等 ——
         * 此时窗口本来就可见，直接跑，否则会白等一帧。
         */
        if (hasWindowFocus()) {
            startChromeInAnimator();
            return;
        }
        /*
         * 注意顺序：primeChromeIn() 内部会 cancelChromeIn()，而后者会清 pending。
         * 所以 pending 必须在这里（prime 之后）才置位，否则立刻被自己清掉。
         */
        chromeInPending = true;
        if (chromeInFallback != null) getWindow().getDecorView().removeCallbacks(chromeInFallback);
        chromeInFallback = new Runnable() {
            @Override public void run() {
                chromeInFallback = null;
                if (chromeInPending) startChromeInAnimator();
            }
        };
        getWindow().getDecorView().postDelayed(chromeInFallback, CHROME_IN_FOCUS_WAIT_MS);
    }

    /**
     * m448：回场首帧 —— 只落静止状态，不启动补间。
     *
     * <p>与 {@link #startChromeInAnimator()} 拆开的原因见 {@link #animateChromeIn()}：
     * 首帧必须立刻生效（接住壁纸空档），补间必须等焦点。
     */
    private void primeChromeIn() {
        chromeProgress = 0f;
        chromeTracking = false;
        cancelChromeIn();
        /*
         * m433：回场位移按方向决定轴与符号 —— 与离场严格互逆。
         *
         *   LEFT  离场把整组推到屏幕左侧 → 回场首帧应落在**右侧**，再滑回原位
         *   DOWN  离场下沉 → 回场首帧在下方（m53 口径）
         *   RIGHT 无位移
         *
         * 首帧位移取离场终点值（progress=1 处的位移），这样"窗口刚出现"
         * 与"上一页最后渲染的一帧"是同一个位置，不会看到内容瞬移。
         */
        /*
         * m474（用户「负一屏和应用页返回桌面的动画取消位移动画，就用缩放」）：
         * 回场**只保留缩放 + 显形**，横向/纵向位移全部取消（起始值 0）。
         *
         * <h4>为什么位移归零而不是删掉调用</h4>
         * m450 起的位移是「按手势方向取轴与符号」的一套映射
         * （左滑 −整屏宽 / 右滑 +320dp / 圆钮 +72dp），实现在
         * ChromeExitDirection.reenterXPx/reenterYPx 里、并有离线断言。
         * 用户现在只要缩放，本卡不再需要这两个函数的返回值 —— 但
         * ChromeExitDirection 的离开场部分（outRatio / translationXPx /
         * translationYPx）仍在用，类的其余函数也仍被离线断言覆盖，所以保留类、
         * 只在这里把起始位移直接置 0。将来若要恢复位移，改这两行即可。
         *
         * 这样首帧是「缩到 0.86 + 半透明、不位移」，补间只动 scale 与 alpha。
         */
        final float startTx = 0f;
        final float startTy = 0f;
        final View[] g = chromeGroup();
        for (View v : g) {
            v.animate().cancel();            // 清掉离场/回弹残留补间
            v.setScaleX(CHROME_OUT_SCALE);
            v.setScaleY(CHROME_OUT_SCALE);
            v.setAlpha(CHROME_IN_ALPHA_FLOOR);
            v.setTranslationX(startTx);      // m474：取消位移
            v.setTranslationY(startTy);      // m474：取消位移
        }
    }

    /**
     * m448：真正跑回场补间（scale 0.86→1、alpha floor→1、位移→0）。
     *
     * <p>幂等：重复调用会先清掉待播标记与兜底定时器；正在跑的补间由
     * {@code cancelChromeIn()} 掐断后重来。
     */
    private void startChromeInAnimator() {
        chromeInPending = false;
        if (chromeInFallback != null) {
            getWindow().getDecorView().removeCallbacks(chromeInFallback);
            chromeInFallback = null;
        }
        cancelChromeIn();
        /* m474：与 primeChromeIn 同一口径 —— 回场不做位移，只跑缩放 + 显形。 */
        final float startTx = 0f;
        final float startTy = 0f;
        final View[] g = chromeGroup();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(CHROME_IN_MS);
        a.setInterpolator(new android.view.animation.LinearInterpolator());  // 缓动在映射里做
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator an) {
                float p = (Float) an.getAnimatedValue();
                float e = 1f - (1f - p) * (1f - p);          // 缩放：减速收尾
                float s = CHROME_OUT_SCALE + (1f - CHROME_OUT_SCALE) * e;
                float alpha = CHROME_IN_ALPHA_FLOOR
                        + (1f - CHROME_IN_ALPHA_FLOOR) * (float) Math.sqrt(p);   // 显形：前快
                for (View v : g) {
                    v.setScaleX(s);
                    v.setScaleY(s);
                    v.setAlpha(alpha);
                    // m433：位移与缩放同一减速曲线；横纵两个轴都按各自首帧值收回 0。
                    v.setTranslationX(startTx * (1f - e));
                    v.setTranslationY(startTy * (1f - e));   // m53：位移与缩放同一减速曲线
                }
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (chromeInAnimator != an) return;
                chromeInAnimator = null;
                // m433：两个轴都落定为 0，不留浮点残差。
                for (View v : g) {
                    v.setTranslationX(0f);
                    v.setTranslationY(0f);   // m53：位移落定为 0，不留浮点残差
                }
                // m41：比例回到 1 之后读到的屏幕矩形才是正确几何，此时补发贴位。
                refreshMapFloat();
                // 应用按钮与悬浮地图同理：onResume 里 applyDot 的 placeDot 经 dot.post
                // 落在动画中间态，读到被缩放(0.86)后的 Dock 屏幕几何，算出错误 margin，
                // 动画结束就固定在错位（沉底/偏右）。比例回到 1 后按正确 Dock 几何重摆一次。
                placeDot();
                // m654：回场动画结束，恢复动画壁纸帧循环（仅 SCENE 模式会真的启动）。
                applySceneLayer();
            }
        });
        chromeInAnimator = a;
        a.start();
    }

    /** 打断回场补间：它直接写整组 scale/alpha，与跟手、离场争同一组属性。 */
    private void cancelChromeIn() {
        /*
         * m448：待播标记与兜底定时器也一起清。
         *
         * 不清会有两种漏法：
         *  ① 离场/跟手开始时只掐补间、不清 pending，焦点回来那次仍会起补间，
         *     与离场动画抢写同一批 View；
         *  ② 兜底定时器留在队列里，Activity 已离场后还会回调 startChromeInAnimator。
         */
        chromeInPending = false;
        if (chromeInFallback != null) {
            getWindow().getDecorView().removeCallbacks(chromeInFallback);
            chromeInFallback = null;
        }
        android.animation.ValueAnimator a = chromeInAnimator;
        chromeInAnimator = null;
        if (a == null) return;
        a.removeAllUpdateListeners();
        a.removeAllListeners();
        a.cancel();
    }

    /** Dock 栏是否在侧边（影响格子可用宽度）。 */
    private boolean dockVertical() {
        String side = Prefs.dockSide(this);
        return "left".equals(side) || "right".equals(side);
    }

    /**
     * Dock 栏是否参与占位（隐藏时不吃空间）。
     *
     * m255：除了老的 hidden 方位档，还要看主页 Dock 总开关。关掉开关时这里返回
     * false，contentWidth/contentHeight 就不扣栏厚——主页内容区恢复满屏，
     * 且不留任何不可见的触摸响应区（applyChrome 同时不再挂栏）。
     * 负一屏 Dock 不看这个键，天然不受影响。
     */
    private boolean dockVisible() {
        return Prefs.homeDockEnabled(this) && !"hidden".equals(Prefs.dockSide(this));
    }

    /*
     * 格子可用区。
     *
     * 用屏幕尺寸反推，而不是问 grid.getWidth()：首次 populate 发生在测量之前，
     * 那时宽度还是 0，算出来是负的。栏厚、信息栏高、内边距三者都是确定的，
     * 减一遍就得到准确值。
     */
    public int contentWidth() {
        int w = getResources().getDisplayMetrics().widthPixels
                - grid.getPaddingLeft() - grid.getPaddingRight();
        if (dockVisible() && dockVertical()) w -= dock.thicknessPx();
        return w;
    }

    public int contentHeight() {
        int h = getResources().getDisplayMetrics().heightPixels
                - grid.getPaddingTop() - grid.getPaddingBottom();
        if (dockVisible() && !dockVertical()) h -= dock.thicknessPx();
        return h;
    }

    // ------------------------------------------------------------ 重建

    public void populate() {
        // m251：WidgetRecreateCount —— 整桌重建计数。需求第 12 条要证明
        // 「导航刷新不频繁重建桌面」，这个计数在导航中必须保持不动。
        /*
         * 合并迁移只做一次：先跑，再读 ids。
         *
         * 顺序很要紧 —— 老 prefs 里可能同时存着会折成同一张卡的多个老 id
         * （比如 clock + weather 都折成 time）；不先去重，桌面上会出现两张
         * 一模一样的卡。normalizeOrder 负责折算 + 去重 + 落盘。
         */
        if (!Prefs.merged(this)) {
            Prefs.setMerged(this);
            Prefs.setPreset(this, LayoutPreset.DEFAULT);
            Prefs.resetSplitRowWeights(this);
            WidgetRegistry.normalizeOrder(this);   // 老 id 先折成新卡、去掉重复
            WidgetRegistry.fillMissing(this);      // 再补齐 5 张，别让仪表盘空三格
        }
        WidgetRegistry.normalizeOrder(this);

        preset = LayoutPreset.byId(Prefs.preset(this));
        /*
         * 预设被删掉之后要落盘归正：byId 只是"读的时候不崩"，偏好里留着的
         * 老 id（如已移除的 quad）会让设置页一直读回默认值、换布局面板一个都
         * 不选中。写回一次就彻底干净，也避免每帧都过一遍不存在的分支。
         */
        if (!preset.id.equals(Prefs.preset(this))) Prefs.setPreset(this, preset.id);
        List<String> ids = Prefs.widgets(this);

        slotCount = computeSlotCount(ids);
        hiddenCount = Math.max(0, ids.size() - slotCount);

        applyLayout();

        grid.removeAllViews();
        mapSlotView = null;
        mapPkg = MapLauncher.resolve(this);
        if (preset.hasMap) {
            final MapSlotView map = new MapSlotView(this);
            map.setAppLabel(mapPkg == null ? "" : MapLauncher.label(this, mapPkg));
            map.setOverlayWarn(mapPkg != null
                    && !MapLauncher.overlayGranted(this, mapPkg));
            map.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openMap();
                }
            });
            map.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showMapMenu(mapPkg);
                    return true;
                }
            });
            /*
             * 贴位广播只跟着"地图位的真实矩形"走。
             *
             * 原来是在 applyLayout() 里 post 一次，但 post 只是把消息投进主线程队列，
             * 并不保证排在下一帧布局之后 —— 读到的还是上一次的宽高，发出去的是旧矩形，
             * 地图窗口就停在原地（长按复位后见过：比例已经回到 0.56、落盘也对，
             * 屏幕上的地图还卡在 0.34 的位置）。onLayoutChange 只有几何真的变了才回调，
             * 时机天然正确，也不用再在 populate 末尾补一次。
             */
            map.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    if (l != ol || t != ot || r != or || b != ob) {
                        // 重启桌面/切沉浸栏时首帧与终帧可能分两次 layout，立即发 showmap 会让
                        // 高德先按较窄右缘绘制再补齐。改走合并延迟，等最终矩形落定后只发一次。
                        postMapSync();
                        // 隐藏 Dock 时应用钮落在地图框内侧，地图矩形变了要跟着重摆。
                        placeDot();
                    }
                }
            });
            grid.addView(map);
            mapSlotView = map;
        } else if (mapPkg != null) {
            // 版式里没有地图位：万一悬浮地图还贴在上一版的矩形上，让它收起来
            MapFloat.close(this, mapPkg);
        }
        /*
         * m250：导航卡会在 SlotGrid.onMeasure 里算出自己的矩形，这里挂一个布局
         * 监听跟着摆 —— 不用 post，post 拿到的还是上一轮的几何（地图位贴位那
         * 个坑已经踩过一次，见上面 map 的 onLayoutChange 注释）。
         */
        // m250/m751：只挂一次布局监听，避免每次切换布局叠加重复监听器。
        if (!navLayoutListenerAttached) {
            navLayoutListenerAttached = true;
            grid.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    syncNavPanelBounds();
                }
            });
        }
        String[] visible = visibleIds();
        for (int i = 0; i < visible.length; i++) {
            String id = visible[i];
            WidgetView wv = id.length() == 0 ? null : WidgetRegistry.create(this, id);
            if (wv instanceof NavCard) {
                ((NavCard) wv).dest().setListener(new DestWidget.Listener() {
                    @Override
                    public void onEditDest(boolean home) {
                        editDest(home);
                    }
                });
            }
            if (wv != null) {
                WidgetHost host = new WidgetHost(this, wv);
                host.setPlateAlpha(styleAlphaFor(wv.id()));
                grid.addView(host);
            } else {
                grid.addView(new EmptySlotView(this, i, new EmptySlotView.Listener() {
                    @Override
                    public void onEmptySlot(int slot) {
                        showAddSheet();
                    }
                }));
            }
        }
        // m749/m750/m751：切换布局重建视图后强制同步导航卡几何与显隐。
        // 注意：navShown 必须按实际可见性（showNav）记录，绝不能在隐藏时仍标记为 true；
        // 且绝不能在 populate() 内调用 syncDuoSlot()（会反向回调 populate() 死循环）。
        if (navPanel != null) {
            NavigationLayoutPolicy.resetReservedNeed();
            grid.syncNavigationGeometry();
            syncNavPanelBounds();
            boolean navActive = cn.aomcarfiled.data.NavCardStore.active(this);
            boolean showNav = navActive && grid.navCardVisible();
            navShown = showNav;
            navPanel.animate().cancel();
            navPanel.setAlpha(showNav ? 1f : 0f);
            navPanel.setVisibility(showNav ? View.VISIBLE : View.GONE);
            if (showNav) navPanel.invalidate();
            grid.post(new Runnable() {
                @Override public void run() {
                    if (navPanel == null) return;
                    grid.syncNavigationGeometry();
                    syncNavPanelBounds();
                    boolean aNow = cn.aomcarfiled.data.NavCardStore.active(HomeActivity.this);
                    boolean sNow = aNow && grid.navCardVisible();
                    navShown = sNow;
                    navPanel.animate().cancel();
                    navPanel.setAlpha(sNow ? 1f : 0f);
                    navPanel.setVisibility(sNow ? View.VISIBLE : View.GONE);
                    if (sNow) navPanel.invalidate();
                }
            });
        }
    }

    /**
     * 当前该摆几张卡：版式自动算出来的值，再叠加用户手动的偏移。
     *
     * 三层夹逼，顺序不能换：
     *   1. 版式说该开几格（{@code slotCountFor}，带产品取舍）；
     *   2. 减去用户手动收起的张数（负数即多摆）；
     *   3. 卡数不能超过组件数（摆多了会出现空卡），也不能超过物理容量
     *      （每张卡至少 84dp 高，再挤就只剩一行字）。
     *
     * 下限恒为 1：桌面永远留一整格，哪怕用户把组件全删了 —— 空桌面没有
     * 任何可点的东西，连"长按空白出菜单"都没有落点。
     */
    private int computeSlotCount(List<String> ids) {
        return preset.visibleSlotCount(this, ids.size(), contentWidth(), contentHeight(), Prefs.slotTrim(this));
    }

    /**
     * 手动加减一张。
     *
     * 写回的是"偏移量 = 自动值 − 目标卡数"，而不是把目标卡数直接存下来：
     * 自动值会随栏宽、方向、版式变，存绝对值下一次就自相矛盾（比如横屏存了 4，
     * 转竖屏只放得下 3，读回来还是 4 就会硬挤）。
     */
    public void stepCardCount(int delta) {
        List<String> ids = Prefs.widgets(this);
        int auto = preset.slotCountFor(ids.size(), this, contentWidth(), contentHeight());
        int hi = Math.max(1, preset.visibleSlotCount(this, ids.size(), contentWidth(), contentHeight(), -6));
        int target = Math.max(1, Math.min(hi, slotCount + delta));
        if (target == slotCount) return;
        Prefs.setSlotTrim(this, auto - target);
        applySlotCount();
    }

    /**
     * 竖条松手 / 手动加减之后同步卡数：比例变了可能多放得下一张（或少放一张）。
     *
     * 拖动中不动 —— 拖到一半卡片增减会打断手势，还会让悬浮地图跟着重排。
     * 格数变了就把行高权重清掉（旧格数的权重对新格数没有意义），回到
     * 按卡类型给的默认权重让用户重新拖。
     */
    private void applySlotCount() {
        List<String> ids = Prefs.widgets(this);
        int want = computeSlotCount(ids);
        if (want == slotCount) return;
        slotCount = want;
        hiddenCount = Math.max(0, ids.size() - slotCount);
        if (preset.isSplitLike()) Prefs.resetSplitRowWeights(this);
        rebuildCards();
    }

    /**
     * 卡数变化时的轻量重排：地图位原样保留（MapSlotView 重建会触发一次
     * 多余的贴位广播），只把右栏的卡拆了重摆。几何走 applyLayout。
     */
    private void rebuildCards() {
        for (int i = grid.getChildCount() - 1; i >= 0; i--) {
            if (!(grid.getChildAt(i) instanceof MapSlotView)) grid.removeViewAt(i);
        }
        List<String> ids = Prefs.widgets(this);
        String[] visible = visibleIds();
        for (int i = 0; i < visible.length; i++) {
            String id = visible[i];
            WidgetView wv = id.length() == 0 ? null : WidgetRegistry.create(this, id);
            if (wv instanceof NavCard) {
                ((NavCard) wv).dest().setListener(new DestWidget.Listener() {
                    @Override
                    public void onEditDest(boolean home) {
                        editDest(home);
                    }
                });
            }
            if (wv != null) {
                WidgetHost host = new WidgetHost(this, wv);
                host.setPlateAlpha(styleAlphaFor(wv.id()));
                grid.addView(host);
            } else {
                grid.addView(new EmptySlotView(this, i, new EmptySlotView.Listener() {
                    @Override
                    public void onEmptySlot(int slot) {
                        showAddSheet();
                    }
                }));
            }
        }
        applyLayout();
    }

    /**
     * 组件透明度：每格覆盖优先，没有就跟随全局。
     *
     * 透明度仅交给卡片外壳底色，文字、控件和亮边不随底片变淡。
     * 允许0%透明底片，文字、控件与描边仍可见。
     */
    private float styleAlphaFor(String id) {
        int per = Prefs.perWidgetAlpha(this, id);
        int a = per >= 0 ? per : Prefs.widgetAlpha(this);
        return Math.max(0f, Math.min(1f, a / 100f));
    }

    /** 只更新几何（预设/比例/翻边/权重），不动子 View。 */
    private void applyLayout() {
        // m251：调试面板的 LayoutRecalculateCount。计数放在最前面 ——
        // 需求要的是「重算了几次」，早退也算一次调用，不能漏。
        // 地图位的贴位广播由 mapSlotView 的 onLayoutChange 负责（见 populate），这里不再补发
        // 左右分栏走比例，这里只读右栏行高权重。
        float[] rowW = Prefs.splitRowWeights(this);
        /*
         * 长度对不上就弃用。卡数变过之后（增删卡、旧版残留）落盘的权重
         * 数组长度可能和当前卡数不一致，sliceW 会拿 144.55 这种历史值
         * 配 1 去分高度，布局歪得看不出规律 —— 不如整组退回默认权重，
         * 用户重新拖一次就有一组长度正确的新值。
         */
        // 三卡布局的格权重长 3（列/行含地图段），slotCount 只有 2 卡——豁免，
        // 否则松手落盘的权重立刻被丢弃，小白条拖完弹回等分（"吸附问题"真因）
        boolean thirdsW = "thirds".equals(preset.id) && rowW != null && rowW.length == slotCount + 1;
        if (rowW != null && rowW.length != slotCount && !thirdsW) rowW = null;
        grid.setLayout(preset, slotCount, Prefs.ratio(this), Prefs.flip(this),
                rowW, java.util.Arrays.asList(visibleIds()),
                Prefs.thirdsMapSlot(this));
    }

    /**
     * m101：当前该显示的编排。主副（duo）布局导航中把那 1 格换成时间卡，
     * 导航卡才有地方接续显示（旧口径写死音乐卡，切到主副即「丢导航」）；
     * 其余版式原样走 {@link LayoutPreset#slotIds}。三处消费点统一走这里：
     * populate（整桌重建）、rebuildCards（卡数变化）、applyLayout（几何）。
     */
    private String[] visibleIds() {
        String[] visible = preset.slotIds(slotCount, Prefs.widgets(this).toArray(new String[0]));
        /*
         * m409：原 duo 的"导航时那一格换成时间卡"接续逻辑，两套新布局都要保留 ——
         *
         *   地图+音乐卡：导航中换成时间卡（钟面位置显示导航），结束后回音乐卡
         *   地图+时间卡：本来就是时间卡，duoSlot(true) 返回 time，无变化
         *
         * <h4>为什么 map_time 也走这段</h4>
         *
         * duoSlot 在 available 里没有 time 时会回落 media。地图+时间卡这套若
         * 用户把时间卡删了，那一格就该留空而不是塞进音乐卡 —— 所以下面的
         * 守卫额外检查"这套版式允许的卡型"，避免跨版式错塞。
         */
        // m568（用户「布局一导航态不该显示时间卡」）：map_media 是"地图+音乐卡"
        // 版式，导航卡单独挂在音乐卡上方，那格恒为音乐卡 —— 旧逻辑导航态用
        // duoSlot(true) 把它换成时间卡，屏幕上冒出一张用户没放的时间卡，与版式
        // 名称/组件列表都不符。只对 map_time（地图+时间卡）保留 duo 接续。
        if ("map_time".equals(preset.id) && visible.length > 0) {
            String slot = LayoutPreset.duoSlot(
                    cn.aomcarfiled.data.NavCardStore.active(this),
                    Prefs.widgets(this).toArray(new String[0]));
            if ("time".equals(slot)) visible[0] = slot;
        }
        return visible;
    }

    /**
     * m250：主副布局的格子跟着导航态走 + **所有版式**都要重算导航卡几何。
     *
     * 老职责（m101）只服务 duo：导航中把那一格从音乐卡换成时间卡。m250 起导航卡
     * 成了独立 View，任何版式都要在「导航开始 / 结束」时重排一次几何（宿主卡
     * 让位 / 收回）。重排走 applyLayout()（只调 setLayout + requestLayout，不建
     * 子 View），所以每来一条导航广播也不会整桌重建 —— 需求「显隐通过统一状态
     * 通知触发，避免频繁重建整个桌面」。
     */
    private final Runnable navGridSync = new Runnable() {
        @Override public void run() { syncNavCard(); }
    };

    /** m250：导航进出时重排几何，并按档位刷新导航卡。 */
    private void syncNavCard() {
        if (grid == null) return;
        boolean active = cn.aomcarfiled.data.NavCardStore.active(this);
        /*
         * m642（用户「导航卡片不显示是模拟器上」）：判定为真但界面没出来，
         * 说明断点在「判定之后」这一段。这里把这条链上的每个值一次打全：
         * grid 尺寸（geometry 的输入）、navCardVisible（摆得下吗）、navPanel 的实际可见性。
         *
         * <p>只在任一值变化时输出 —— 1Hz 广播不会刷屏。
         */
        String disp = active + "/" + navShown + "/" + grid.navCardVisible() + "/"
                + navPanel.getVisibility() + "/" + grid.getWidth() + "x" + grid.getHeight()
                + "/" + navPanel.getLeft() + "," + navPanel.getTop() + ","
                + navPanel.getRight() + "," + navPanel.getBottom()
                + "/" + navPanel.getWidth() + "x" + navPanel.getHeight();
        if (!disp.equals(lastDispSig)) {
            lastDispSig = disp;
            android.util.Log.i("aomcarfiled.NavDisp", "active=" + active + " navShown=" + navShown
                    + " navCardVisible=" + grid.navCardVisible()
                    + " vis=" + (navPanel.getVisibility() == View.VISIBLE ? "VISIBLE"
                            : navPanel.getVisibility() == View.GONE ? "GONE" : "INVIS")
                    + " grid=" + grid.getWidth() + "x" + grid.getHeight()
                    + " alpha=" + navPanel.getAlpha()
                    + " panel=[" + navPanel.getLeft() + "," + navPanel.getTop() + "]["
                    + navPanel.getRight() + "," + navPanel.getBottom() + "]");
                    android.util.Log.i("aomcarfiled.NavDisp", "panelSize="
                    + navPanel.getWidth() + "x" + navPanel.getHeight()
                    + " parent=" + (navPanel.getParent() == null ? "null"
                            : navPanel.getParent().getClass().getSimpleName())
                    + " parentVis=" + (navPanel.getParent() instanceof android.view.View
                            ? ((android.view.View) navPanel.getParent()).getVisibility() : -1));
        }
        if (active != navShown) {
            navShown = active;
            // m251：导航进出是排查的起点，必须留一条事件锚点
            /*
             * m501：退出导航时清掉让位锁存，下次进入按当时的 nav 高度重新锁定。
             * 不清的话下次进入会沿用上一段会话的让位量（若期间拖过白条，
             * 锁存值已被改变），两卡让位与上一段不一致。
             */
            if (!active) NavigationLayoutPolicy.resetReservedNeed();
            /*
             * dash / duo / thirds / portrait 这几套在导航期的几何会不同（宿主
             * 卡让位），必须重排；split 也一样。统一调 applyLayout，不重建子 View。
             */
            applyLayout();
            if (active) {
                /*
                 * m250：进场前先问一句「这次摆得下吗」。
                 *
                 * 为什么：applyLayout() 只是让 SlotGrid 重算几何，策略判定
                 * visible=false（空间不足）时 navArea 是空的。原来这里无条件
                 * setVisibility(VISIBLE) 并淡入，面板会以上一轮残留的尺寸
                 * 显示出来（实测整屏 0,0-1189,720）。摆不下就干脆不亮。
                 *
                 * m251：applyLayout 只 requestLayout，新几何要等下一次 onMeasure
                 * 才落地，所以这里必须**同步**补算一次，否则读到的是上一轮的
                 * navVisible —— 实测因此把可见的导航卡记成
                 * NAV_DEGRADED_TO_HIDDEN，调试面板上出现假事件。
                 */
                grid.syncNavigationGeometry();
                /*
                 * m501：换位档下导航卡要落在第一张卡之后，位置与默认档不同。
                 * syncNavigationGeometry 只把新 navRect 抄进字段，NavPanelView 的
                 * 实际摆放靠 syncNavPanelBounds；进场时 grid bounds 没变、
                 * onLayoutChange 不会回调，必须在这里显式摆一次。
                 */
                syncNavPanelBounds();
                if (!grid.navCardVisible()) {
                    navShown = false;
                    navPanel.setVisibility(View.GONE);
                    syncDuoSlot();
                    return;
                }
                // 入场：先按新几何摆好，再淡入（避免卡片从旧位置滑过去的错觉）。
                navPanel.setAlpha(0f);
                navPanel.setVisibility(View.VISIBLE);
                navPanel.animate().alpha(1f).setDuration(NAV_FADE_IN_MS).start();
            } else {
                // 出场：淡出后收起，几何已按「无导航」重排。
                navPanel.animate().alpha(0f).setDuration(NAV_FADE_OUT_MS)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                if (!navShown) navPanel.setVisibility(View.GONE);
                            }
                        }).start();
            }
        }
        // m751：自愈兜底——即使 active 与 navShown 相等，只要导航态且当前版式摆得下，
        // 而 navPanel 仍停在 GONE/透明，立即重新对齐并显形（防止切布局后再次导航不出现）。
        if (active && grid != null) {
            if (!grid.navCardVisible()) grid.syncNavigationGeometry();
            if (grid.navCardVisible() && (navPanel.getVisibility() != View.VISIBLE
                    || navPanel.getAlpha() < 0.99f)) {
                navShown = true;
                syncNavPanelBounds();
                navPanel.animate().cancel();
                navPanel.setAlpha(1f);
                navPanel.setVisibility(View.VISIBLE);
                navPanel.invalidate();
            }
        }
        if (navShown) navPanel.invalidate();
        // m251：几何每变一次就让叠加层重画一次（面板自己有 1s 心跳）
        syncDuoSlot();
    }

    /**
     * 主副布局导航接续：格子与当前导航态一致就早退（导航中每秒一次的开销
     * 只是几次比较），真换了态才整桌重建。弹层开着、拖卡/拖条进行中都不动
     * —— 下一条广播还会再对齐，错过这一秒无所谓，手势不能断。
     */
    private void syncDuoSlot() {
        // m409：方法名沿用（调用点很多），实际服务 map_media / map_time 两套。
        if (!preset.isMapDualLike()) return;
        if (grid == null || sheetOpen) return;
        if (grid.isDragBusy()) return;
        String[] visible = visibleIds();
        if (visible.length == 0) return;
        if (sameOrder(visible, currentOrder())) return;
        populate();
    }

    /** 当前台面上真实的卡编排（空槽记 ""，与 visibleIds 口径一致）。 */
    private String[] currentOrder() {
        int n = Math.max(0, grid.getChildCount());
        String[] cur = new String[n];
        for (int i = 0; i < n; i++) {
            android.view.View child = grid.getChildAt(i);
            if (child instanceof WidgetHost) {
                WidgetView wv = ((WidgetHost) child).content();
                cur[i] = wv == null ? "" : wv.id();
            } else {
                cur[i] = "";
            }
        }
        return cur;
    }

    /** 编排是否一致：长度与逐格 id 都相等才算没变（避免多余重建）。 */
    private static boolean sameOrder(String[] a, String[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == null ? b[i] != null : !a[i].equals(b[i])) return false;
        }
        return true;
    }



    private void refreshMapFloat() {
        if (mapPkg == null) return;
        // m127：拖动地图白条期间任何来源的贴位请求都吞掉（拖动回调、
        // 布局变化、BootMapLaunch 补发都走这条路），否则地图会在拖动中途
        // 重新冒出来，等于白藏。这里只按 500ms 节流补收。
        if (MapResizePolicy.suppressShow(mapResizeHiding)) {
            closeMapForResize();
            return;
        }
        // sheetOpen：菜单正开着，地图要让开（高德浮窗压在我们所有窗口之上）
        // m41：组件级切页期间（chromeRoot 比例 != 1）一律收起，绝不贴位。
        // 原因：悬浮地图是系统级窗口，不参与桌面的整组缩放；而 getLocationOnScreen
        // 会累加到父 transform 矩阵，缩放态读到的屏幕矩形是"被父缩放带偏"的——
        // 切页回来（chromRoot 还停在 0.90）时 onLayoutChange 据此贴位就会发错坐标，
        // 且桌面落定后不再重排，地图永久偏一格。所以缩放/过渡期间只收起，
        // 等桌面落定（比例回到 1）由 animateChromeIn/Back 收尾补发。
        if (!homeVisible || mapSlotView == null || sheetOpen
                || chromeRoot == null || Math.abs(chromeRoot.getScaleX() - 1f) > 0.001f) {
            MapFloat.close(this, mapPkg);
            return;
        }
        int[] loc = new int[2];
        mapSlotView.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1],
                loc[0] + mapSlotView.getWidth(), loc[1] + mapSlotView.getHeight());
        // m26 偏移补偿：高德自己的浮窗定位在某些机型/版本上会出现整体偏移，
        // 桌面没有别的抓手，只能由用户按实观感平移补偿（右移/下移为正）。
        // 在贴位前对整块矩形平移——精确/兼容两种贴位模式都只动 x/y，语义一致。
        r.offset(Prefs.mapOffsetX(this), Prefs.mapOffsetY(this));
        mapClosedForSwipe = false;
        MapFloat.show(this, mapPkg, r, Prefs.mapRectMode(this));
    }

    /**
     * UI85 开机贴位：桌面本来就恒在前台，按当前地图位几何补发一次 showmap。
     * 不依赖 onLayoutChange 的偶然触发，也不拉起第三方全屏 Activity；
     * 没有地图位的版式里 mapSlotView 为 null，什么都不发。
     */
    public void postBootMapFloat() {
        if (mapSlotView != null) mapSlotView.post(mapSync);
    }

    // ------------------------------------------------------------ 手势结果

    private void swapSlots(int from, int to) {
        List<String> ids = new ArrayList<>(Prefs.widgets(this));
        String[] visible = preset.slotIds(slotCount, ids.toArray(new String[0]));
        if (from < 0 || from >= visible.length || to < 0 || to >= visible.length) {
            return;
        }
        int source = ids.indexOf(visible[from]);
        int target = ids.indexOf(visible[to]);
        if (target >= 0) {
            String a = ids.get(source);
            ids.set(source, ids.get(target));
            ids.set(target, a);
        } else {
            // 落到空格子：空位总是从前往后填，所以"挪到空位"等于"挪到末尾"
            String moved = ids.remove(source);
            ids.add(moved);
        }
        Prefs.setWidgets(this, ids);
        /*
         * m491（用户「交换卡片只交换位置，不变更尺寸」）：权重数组的对应两项一起换。
         *
         * <h4>不换会怎样</h4>
         *
         * split_row_w 是**按槽位下标**存的相对权重（实测 0.397,0.603 → 上格 265px、
         * 下格 410px）。只换 ids 不换权重，等于「卡片搬走、格子不动」：
         * 时间卡换到 0.603 那格就被拉成 410px，音乐卡换到 0.397 那格被压成 265px。
         * 用户要的是"连身高一起搬"——卡有多高，换到哪格都还是那么高。
         *
         * <h4>为什么放在 swapSlots 里而不是 populate</h4>
         *
         * 这是"卡片换了谁"的语义，只有本方法知道 from/to 的配对关系；
         * populate 只看到最终顺序，无法判断要不要动权重（用户拖缝调比例也会
         * 走 populate，那里绝不能动权重，否则用户拖好的比例被抹掉）。
         *
         * <h4>为什么只在两卡都存活时换</h4>
         *
         * 落到空格子那条分支（target < 0）没有"对面那张卡"可以交换身高，
         * 此时保留原权重才是对的：空位本来就该维持原比例。
         */
        if (target >= 0) swapRowWeights(from, to);
        populate();
    }

    /**
     * 交换 {@code split_row_w} 里 {@code from} / {@code to} 两项。
     *
     * <p>数组长度不够、或者任一下标越界时**原样不动** —— 缺省权重（返回 null）
     * 代表"等分"，等分本来就不需要交换；坏数据也不该在这里被写坏。
     * 只在两卡都存活的对调路径调用（见 swapSlots 注释）。
     */
    private void swapRowWeights(int from, int to) {
        float[] w = Prefs.splitRowWeights(this);
        if (w == null || from == to) return;
        if (from < 0 || to < 0 || from >= w.length || to >= w.length) return;
        float t = w[from];
        w[from] = w[to];
        w[to] = t;
        Prefs.setSplitRowWeights(this, w);
    }

    public void openMap() {
        MapMenu.open(this);
    }

    /**
     * 地图位的长按菜单。
     *
     * 起因是"悬浮高德不显示"这条反馈：地图的悬浮窗是地图应用**自己**画的，
     * 6.0 起它要悬浮窗权限，侧载装上默认没有，浮不出来还不报错。
     * 桌面能做的是把这件事显性化——查 AppOps，没授权就提醒，并直达授权页；
     * 查不了（老 ROM、反射失败）就当已授权，宁可少提醒不误报。
     */
    // m151：HomeMenu.openMapFromDesktop 调用（菜单区外迁后公开）。
    // m153：地图菜单家族外迁 menu/MapMenu.java（纯搬零行为变化）——宿主一行委托。
    public void showMapMenu(final String pkg) {
        MapMenu.show(this, pkg);
    }



    // ------------------------------------------------------------ 面板

    /**
     * 长按 Dock 栏某一格。
     *
     * 面板、选择页、落盘规则都在 dock 包里：桌面这边只负责"改完重画"。
     * 以前这段是七十行内联代码，混在桌面二百多行的菜单区里，想调 Dock 的
     * 文案得先找到这个 Activity。
     */
    private void showDockItemMenu(final int dockIndex, final String key, final String label) {
        DockMenu.showItemMenu(this, dockIndex, key, label, new Runnable() {
            @Override
            public void run() {
                if (dock != null) dock.reload();
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        // m218：地图位「关联地图应用」回传——落盘后刷新地图位的标签。
        if (MapMenu.onBindResult(this, req, res, data)) {
            mapPkg = MapLauncher.resolve(this);
            if (mapSlotView != null) mapSlotView.setAppLabel(
                    mapPkg == null ? "" : MapLauncher.label(this, mapPkg));
            return;
        }
        // m229：底部栏独立选择回传（请求码与侧栏 Dock / 时间卡各自独立）
        if (cn.aomcarfiled.data.BottomDockStore.applyPick(this, req, res, data)) {
            if (bottomDock != null) bottomDock.invalidate();
        }
        // 换上的可能是刚装的应用，图标缓存要重扫 —— 所以 reload 不能省
        if (DockMenu.applyPick(this, req, res, data) && dock != null) dock.reload();
        // 时间大卡底端应用格子的选择回传（请求码与 Dock 互相独立）
        if (cn.aomcarfiled.data.TimeApps.applyPick(this, req, res, data)) {
            cn.aomcarfiled.card.TimeCard tc = findTimeCard();
            if (tc != null) tc.refreshApps();
        }
    }

    /** 时间卡可能收起或换位，遍历网格找它；找不到（如卡被移除）就跳过刷新。 */
    private cn.aomcarfiled.card.TimeCard findTimeCard() {
        for (int i = 0; i < grid.getChildCount(); i++) {
            android.view.View v = grid.getChildAt(i);
            if (v instanceof cn.aomcarfiled.widget.WidgetHost) {
                android.view.View inner = ((cn.aomcarfiled.widget.WidgetHost) v)
                        .getChildAt(0);
                if (inner instanceof cn.aomcarfiled.card.TimeCard) {
                    return (cn.aomcarfiled.card.TimeCard) inner;
                }
            }
        }
        return null;
    }

    // m151：菜单区外迁 menu 包（P2.2 收口，纯搬零行为变化）——宿主只留一行委托。
    private void showWidgetMenu(final WidgetView wv) {
        WidgetMenu.show(this, wv);
    }


    private void showPerAlphaSheet(final String id) {
        WidgetMenu.perAlphaSheet(this, id);
    }

    private void showDesktopMenu() {
        HomeMenu.show(this);
    }

    private void killBackgrounds() {
        HomeMenu.killBackgrounds(this);
    }


    private void openMapMenuFromDesktop() {
        HomeMenu.openMapFromDesktop(this);
    }

    private void showPresetSheet() {
        HomeMenu.presetSheet(this);
    }

    // ------------------------------------------------------------ 目的地编辑

    private void editDest(final boolean home) {
        WidgetMenu.editDest(this, home);
    }

    private void showAddSheet() {
        HomeMenu.addSheet(this);
    }

    private void showDockSheet() {
        HomeMenu.dockSheet(this);
    }

    // ------------------------------------------------------------ 生命周期

    /** 三页共用壁纸通道，解码与轮播由控制器按前台生命周期执行。 */
    private cn.aomcarfiled.ui.WallpaperController wallpaperController;
    /** m591：桌面场景动画层（壁纸模式 SCENE 时按 33ms 驱动，否则 GONE）。 */
    private cn.aomcarfiled.ui.SceneBackdropView sceneBackdrop;

    private void applyWallpaper() {
        if (wallpaperController == null) wallpaperController = new cn.aomcarfiled.ui.WallpaperController(
                this, findViewById(android.R.id.content), 0f);
        wallpaperController.resume();
        applySceneLayer();
    }

    /**
     * m591：桌面场景动画层与壁纸模式同步（建页 / 回页 / 设置里换模式都要过这里）。
     *
     * <p>两块要一起变：
     * <ul>
     *   <li>模式是 SCENE → 打开独立层的帧循环，并把控制器里那份场景实例**共用**过来
     *       （不新增地形位图），同时让控制器别在窗口背景里再画一遍；</li>
     *   <li>不是 SCENE → 关掉独立层，把窗口背景那一路还原成控制器自己画。</li>
     * </ul>
     * 罩子/压暗跟着场景走（原来这两笔在控制器里），所以每轮都刷一次 shade。
     */
    /**
     * m654/m660：切页过渡期间只停帧循环，不把背景层隐藏。
     *
     * 旧实现 setActive(false) 会同时 setVisibility(GONE)，过渡中半透明卡片背后的
     * 壁纸消失，卡片直接叠在纯色窗口背景上，观感就是「半透明组件变成实心」。
     */
    private void pauseSceneForTransition() {
        if (sceneBackdrop != null) sceneBackdrop.pauseFrames();
    }

    /** m654/m660：恢复被切页过渡暂停的场景循环（非 SCENE 模式不动，setActive 幂等）。 */
    private void resumeSceneForTransition() {
        if (sceneBackdrop != null
                && cn.aomcarfiled.data.WallpaperStore.mode(this)
                        == cn.aomcarfiled.data.WallpaperStore.SCENE) {
            sceneBackdrop.setActive(true);
        }
    }

    private void applySceneLayer() {
        if (sceneBackdrop == null) return;
        boolean on = cn.aomcarfiled.data.WallpaperStore.mode(this)
                == cn.aomcarfiled.data.WallpaperStore.SCENE;
        if (wallpaperController != null) {
            wallpaperController.setSceneInView(on);
            if (on) sceneBackdrop.setScene(wallpaperController.sceneForView());
        }
        sceneBackdrop.setShade(0f, cn.aomcarfiled.data.NightMode.wallpaperDim(this));
        sceneBackdrop.setActive(on);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        /*
         * m448：从"负一屏 → 应用页 → 退出回桌面"这条路进来时，桌面走的是
         * onNewIntent 而**不是** onResume（singleTask + CLEAR_TOP 复用已有实例）。
         *
         * 实测：不加这段的话，从负一屏退出回桌面完全无动画、直接闪现 ——
         * 因为 sChromeReenter 只在 openSubPage 里置位，而这条路径由
         * AppDrawerActivity.finishAfterFade() 主动 startActivity(Home) 触发，
         * 桌面实例一直活着，onResume 不跑。
         *
         * <h4>为什么要一个显式标记，不能"凡是 onNewIntent 就播"</h4>
         *
         * 本工程另有 3 处会启动 HomeActivity：LauncherRestart（重启桌面）、
         * BootTaskRunner（开机任务）、以及外部 intent。那些场景桌面可能是
         * 刚建或刚重启，播放"从 0.86 放大回来"反而是假动画。只有应用页退出
         * 这一条明确要求补回场，所以用 EXTRA_REENTER_ANIM 点名。
         */
        if (intent != null && intent.getBooleanExtra(EXTRA_REENTER_ANIM, false)
                && !sChromeReenter && chromeInAnimator == null && !chromeInPending) {
            /*
             * m450（用户「应该是参考手势方向的缩放」）：方向读发起方传来的值，不再硬编码。
             *
             * 硬编码 DOWN 时，「负一屏 → 应用页 → 桌面」走纵向下沉，而
             * 「负一屏 → 桌面」走横向滑回 —— 同样从负一屏来、同样落桌面，
             * 一个纵向一个横向，与"参考手势方向"不符。
             *
             * 缺省 DOWN：圆钮/菜单入口进应用页本就是纵向，无来源信息时最贴合。
             */
            sChromeReenterDir = intent.getIntExtra(EXTRA_REENTER_DIR,
                    cn.aomcarfiled.data.ChromeExitDirection.DOWN);
            animateChromeIn();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        final long resumeT0 = android.os.SystemClock.elapsedRealtime();
        // m232：从全屏页面（高德等）返回时系统可能已把状态栏放出来，回桌面重新隐藏。
        applyWindow();
        homeVisible = true;
        // m696（返回桌面空白优化）：整组组件回场提前到其余刷新之前，
        // 窗口出首帧就是「缩小 + 半透明」的组件，不再等 applyChrome/populate 的 ~70ms；
        // 壁纸与场景层随后由 applyWallpaper 接管，回场补间仍等窗口焦点再起跑。
        if (sChromeReenter) {
            sChromeReenter = false;
            // m697：这条路径就是「从自家子页回来」，重建判断要用
            reenteredFromSubPage = true;
            animateChromeIn();
        }
        // 负一屏 onResume 会接管 Sheet 的静态观察者槽位；回到桌面时这里抢回来，
        // 保证桌面上的长按菜单始终有避让地图的旁听者在岗。
        Sheet.setObserver(sheetObserver);
        // m221：首次安装的权限提示最优先——在任何桌面动作（重建格子、拉高德、
        // 开机任务）之先同步弹出体检引导，让后面所有启动门都能看到"有面板挡着"。
        GuideSheet.maybeAutoShow(this);
        userLeaveHinted = false;   // 上一轮离开已被消化，从这里重新记账
        // m624：无障碍自愈（默认关）。回桌面是最自然的检测点 —— 车机上"服务被杀"
        // 几乎都伴随回到桌面这一步，此时补一次比开机补更及时，且不需要常驻巡检。
        boolean a11yHealOn = cn.aomcarfiled.data.Prefs.accessibilityAutoHeal(this);
        boolean a11yHealed = false;
        // 排查线索：车机上「无障碍丢了有没有被修」全靠这一行判断，
        // 只记开关值与结果，不记列表内容（列表里可能有别家的服务名）。
        cn.aomcarfiled.data.RuntimeLog.event("a11y",
                "healOn=" + a11yHealOn + " healed=" + a11yHealed);
        // 守护窗口在看：桌面到前台 = 本轮守护赢了（svc/BootGuardService）
        if (sGuardActive) {
            sGuardResumed = true;
        }
        /*
         * m236 起把「本轮开机已经成功过」落盘。
         *
         * sGuardResumed 是进程内 static，而开机窗口里进程被杀是常态 ——
         * 之后每次亮屏（SCREEN_ON/USER_PRESENT）都会以为还没成功又拉一次，
         * 观感就是桌面在反复往前台蹦。以 boot_id 为键落盘，换开机自动失效。
         *
         * m237：不再挂在 sGuardActive 里面。开自主启改由 BootReceiver 直接
         * PendingIntent 拉起、不再开 BootGuardService 窗口后，sGuardActive
         * 永远是 false；若继续门控，won 永不落盘，ROM 重复发的 QUICKBOOT 会
         * 把已经稳定的桌面再推一遍。这里改成「桌面到前台就记本轮成功」——
         * 语义本身也是对的：桌面能起来，这一轮开机自启就算成功。
         * 反过来说，若 PendingIntent 被 ROM 拦掉、桌面根本没起来，onResume
         * 不会执行、won 也就不会写，唤醒类广播仍会按 round 上限继续重试。
         */
        String guardBoot = cn.aomcarfiled.svc.BootReceiver.currentBootId(this);
        if (!Prefs.guardWonThisBoot(this, guardBoot)) Prefs.markGuardWon(this, guardBoot);
        // 保持亮屏（M6）：桌面在前台时压着屏幕，去别的应用自然交还
        getWindow().getDecorView().setKeepScreenOn(Prefs.stayOn(this));
        // 主题与壁纸（M6）：Paint 在 populate 重建时取新色，壁纸贴在 root 背景上
        Ui.applyTheme(this);
        // m233：本页进入前台，壁纸层计数 +1（负一屏/抽屉切回时不会白摘 Surface）
        cn.aomcarfiled.ui.WallpaperController.pageEnter();
        /*
         * m307 诊断：T0 = 桌面 onResume，开新一轮计时。
         *
         * 必须放在 applyWallpaper() **之前**：T0 是所有后续偏移的基准，
         * 放后面会把 construct/resume 的耗时漏在基准之外。
         *
         * 同时记录此刻视觉状态的两个关键量：壁纸模式、是否有视频在播——
         * 只有 VIDEO 模式才需要关心后续的 Surface 重建。
         */
        int diagRound = 0;
        
        applyWallpaper();
        /*
         * m697：回场补间还在（等焦点或正在跑）时，把场景帧循环再压一次。
         *
         * 上面的 applyWallpaper -> applySceneLayer -> setActive(true) 会把 animateChromeIn()
         * 刚暂停的帧循环重新拉起来（SceneBackdropView.setActive 见到 running=false 就 start），
         * 于是 240ms 缩放/显形期间场景在烤帧，正好是 m654 要避免的 GPU 争抢。
         * 动画末尾 startChromeInAnimator 的 applySceneLayer() 会正常恢复。
         */
        if (chromeInPending || chromeInAnimator != null) pauseSceneForTransition();
        Ticker.resume();
        // m259：主页底栏控制中心的状态轮询（内部按可见性早退，不可见时不读系统态）。
        Ticker.add(homeTogglesTick);
        // m254：三键条显隐已收口到 AppDisplay 的全局页面计数，这里不再手动 hide。
        // Dock 栏的方位、信息栏的勾选项都可能在设置页被改过，先重排再重建格子 ——
        // 顺序不能反：先 populate 的话用的是旧的栏厚，格子会按错误的可用区算出来，
        // 表现就是"改完设置回来，格子明显偏大或偏小，要再进一次才正常"。
        //
        // m697（2G 性能）：这段是整棵树重建（applyChrome 摘挂 child + populate 全量 new 卡片），
        // 实测约 50ms/次。只有真可能变了才跑，判据见 HomeRebuildPolicy。
        boolean fromOwnPage = reenteredFromSubPage || sOwnPageOpened;
        reenteredFromSubPage = false;
        sOwnPageOpened = false;
        // 只有「已建过 + 从自家页面回来」才去算指纹：其它情况按策略本来就要重建
        boolean layoutChanged = true;
        if (chromeBuilt && fromOwnPage) {
            String sig = cn.aomcarfiled.data.HomeLayoutSignature.capture(this);
            layoutChanged = lastLayoutSig == null || !lastLayoutSig.equals(sig);
        }
        boolean rebuild = cn.aomcarfiled.data.HomeRebuildPolicy
                .shouldRebuild(chromeBuilt, fromOwnPage, layoutChanged);
        if (rebuild) {
            applyChrome();
            if (dock != null) dock.reload();
            if (grid != null) populate();
            chromeBuilt = true;
            // 建完再取一次：populate 内部会归一化预设/顺序，用归一化后的值作下次比较基准
            lastLayoutSig = cn.aomcarfiled.data.HomeLayoutSignature.capture(this);
        }
        // m697：调试包留一行「这轮到底重没重建、花了多久」——验收要靠它，release 不输出
        if (BuildConfig.DEBUG) {
            android.util.Log.i("aomcarfiled.Home", "resume rebuild=" + rebuild
                    + " cost=" + (android.os.SystemClock.elapsedRealtime() - resumeT0) + "ms");
        }
        // m269：组件透明度/昼夜可能在设置页被改过，回来重建底栏底板颜色。
        // 放在 applyChrome 之后：那时 homeDockBar 才按当前方位决定挂不挂。
        refreshHomeDockPlate();
        /*
         * m272：每次回桌面都做一次幂等对齐。
         *
         * 为什么放在 onResume 而不只是 buildUi：HomeActivity 是常驻实例，
         * 从设置页改完昼夜模式返回时 buildUi 不会重跑，只有 onResume 会。
         * 用户在设置里把模式从「跟随系统」切成「固定夜间」，之后回桌面
         * 就该让高德立刻变夜间——旧实现这条路完全断着。
         */
        cn.aomcarfiled.data.NightMode.syncAmapNow(this);
        // m697：dock.reload()/populate() 已并入上面的重建分支，这里不再重复跑
        // m221：体检引导已前移到本方法最前（Sheet.setObserver 之后），此处不再重复弹出。
        bootMapLaunch.resume();
        // boot task removed
        // m696：sChromeReenter 的回场已提前到 onResume 开头（applyWindow 之后），这里不再重复触发
        // 切主题 / 从设置返回走 recreate：onPause 里已经发了 closemap 收起悬浮地图，
        // 重建回来若只靠 populate 挂的那一次 OnLayoutChange，矩形没变就不会再触发，
        // 浮窗就永久丢了。这里无条件延后到桌面落定补发一次贴位（合并延迟避免首帧缺边）。
        postMapSync();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            /*
             * m448：回场补间到这里才真正起跑。
             *
             * 实测：从应用页/负一屏返回时，onResume 阶段的窗口还没拿到焦点，
             * 240ms 补间会在"用户看不见"的 251ms 里跑完。挂到焦点回调之后，
             * 缩放才落在可见期。首帧已由 primeChromeIn() 落好，这里只起补间。
             */
            if (chromeInPending) startChromeInAnimator();
            // m232：拿到焦点再压一次状态栏——某些 ROM 在焦点切换时才重算 system bar。
            applyWindow();
            // boot task & autotask removed in free edition
            bootMapLaunch.ready();
        }
    }

    /**
     * 转屏（2026-11-06 六预设重开恢复横竖双记忆）：方向一变，键后缀就变了——
     * 重读预设/比例再重排，横竖两套布局自动换。configChanges 压住不重建，
     * 这里是唯一的换向入口。
     */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (grid == null) return;   // onCreate 前的回调没有东西可换
        // 同样卡数也可能从无地图换成有地图，必须一起重建地图宿主和固定卡编排。
        populate();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // 系统只在这里告诉我们"是用户自己要走的"（按桌面键 / 点了应用）。
        // OEM 程序性抢占不会走这里 —— 这正是区分"该让"和"该抢回来"的唯一信号。
        userLeaveHinted = true;
        if (sGuardActive) sGuardUserLeft = true;
    }

    @Override
    protected void onPause() {
        bootMapLaunch.pause(userLeaveHinted);
        /*
         * m233：不再无条件 pause 壁纸。
         *
         * 旧行为一进负一屏/应用抽屉就摘 Surface，回来再重贴，观感就是「背景重新加载」。
         * 现在三页共享同一层壁纸（子页半透明透出），这里只把前台页计数 -1；计数归零
         * 且 120ms 后确实没有别的页接手，才真正暂停解码（离开本应用时的省电语义保留）。
         */
        cn.aomcarfiled.ui.WallpaperController.pageLeave();
        homeVisible = false;
        /*
         * m287 用户「当前手动切换高德地图为黑夜失败」。
         *
         * 实测根因：高德只在**自己在前台**时应用昼夜广播，后台收到的直接丢弃。
         * 用户在设置页切昼夜时高德必然在后台，那一发就废了。而我们收不到
         * 「用户切到高德」的回调，只能在离开桌面后短时探测补发。
         * 窗口 30s / 间隔 3s，仅在有欠发（sAmapPending）时启动，常态空转。
         */
        cn.aomcarfiled.data.NightMode.startAmapFlushWindow(this);
        // 拖到一半被切走：取消补收定时器和隐藏态，下面的 closemap 照常收起
        clearMapResizeHide();
        Ticker.pause();
        // 2G 红线：离开桌面就丢掉媒体 controller 引用（歌名/封面等 State 保留，
        // 回桌面下一轮轮询自愈）。日志见 MediaBridge.release。
        MediaBridge.release();
        // m254：三键条显隐已收口到 AppDisplay 全局计数，这里不再手动 show。
        // 悬浮地图同理：贴在地图位上的窗属于桌面，人走了就该收起来——
        // 尤其是点地图位进全屏地图时，不收的话两块地图叠在一起
        /*
         * m279：自启窗口内不收。
         *
         * BootMapLaunch 的流程是「拉起高德 → 桌面必然 onPause → 延时把桌面带回前台 → 贴位」。
         * 原来这里无条件 close，于是贴好的浮窗被自家 onPause 立刻收掉，
         * 回来再 showmap —— 实测一次启动出现 3 次 closemap，观感是地图闪动。
         *
         * 只在自启窗口（sLaunching）内跳过；从桌面正常离开去别的应用时，
         * 这个标志是 false，收地图的行为保持原样。
         */
        if (mapPkg != null && !cn.aomcarfiled.svc.BootMapLaunch.launchingNow()) {
            MapFloat.close(this, mapPkg);
        }
        // 被抢回复检（M5.5）：onUserLeaveHint 没来过的 onPause，说明不是用户走的，
        // 是有应用程序性把我们顶掉了 —— OEM 固件就在开机/唤醒后干这个。
        // 应战边界见 svc/GuardPolicy：开机宽限期内 + 本轮开机连续失败没到上限。
        boolean leftByUser = userLeaveHinted;
        userLeaveHinted = false;
        /*
         * m237：本轮开机已经成功把桌面拉起来过，就不再走「被抢回复检」。
         *
         * won 落盘之后代表这一轮开机自启已经达标；此时熄屏/唤醒引起的
         * onPause（没有 onUserLeaveHint）不该再补拉一次，否则观感就是
         * 桌面在休眠唤醒时莫名跳到前台，实测日志里会出现一条没有 `boot rx`
         * 前置的 `launch via pendingintent`。
         */
        if (Prefs.bootAutoStart(this) && !leftByUser && !sGuardActive
                && !Prefs.guardWonThisBoot(this, cn.aomcarfiled.svc.BootReceiver.currentBootId(this))
                && System.currentTimeMillis() - Prefs.bootAt(this) < GuardPolicy.DISPLACED_GRACE_MS
                && Prefs.guardFailStreak(this) < GuardPolicy.MAX_FAIL_WINDOWS) {
            BootGuardService.start(this);
        }
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // 有浮层时返回先关浮层 —— 车机用户按返回就是"取消"，不该没反应
        if (Sheet.dismissTop()) return;
        // 桌面不接受返回：吞掉，不退出、不跳转
    }

    /**
     * m721：方控的**第二条通道** —— 标准 KeyEvent。
     *
     * <p>车管 JNI（libcarservice2-jni.so）不可用时，方向盘键仍会以普通 KeyEvent
     * 送到前台窗口；这里接住媒体/音量/电话类键交给映射引擎，方向键与回车照常放行。
     * 没有显式配置过该键时完全放行（见 KeyMapEngine.handleSystemKey）。
     */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e != null && e.getAction() == android.view.KeyEvent.ACTION_DOWN
                && e.getRepeatCount() == 0) {
            // keymap removed
        }
        return super.dispatchKeyEvent(e);
    }
}
