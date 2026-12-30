package cn.aomcarfiled;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.AppIcons;
import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.PageMotionPolicy;
import cn.aomcarfiled.dock.DockStore;
import cn.aomcarfiled.ui.AppGridView;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.ui.ImagePicker;
import cn.aomcarfiled.ui.PageMotion;

/**
 * 全部应用。
 *
 * 2026-11-10 UI82：三个筛选入口——「全部应用」默认合并两类，另两个分别看
 * 原车应用与个人安装；普通打开和给 Dock 选应用共用这套清单。分类用三态整数
 * 而不是再叠一个布尔，是因为「全部」既不是「原车」也不是「个人」，两个布尔
 * 会拼出一个并不存在的第四态。默认进来看全部，容量 5列×2行 下 20 个应用
 * 自然成两页，UI81 的左滑翻页不用改设置就能看见。
 */
public class AppDrawerActivity extends Activity {

    /** 选择模式：从桌面长按 Dock 栏图标进来，点一下就带着包名回去。 */
    public static final String EXTRA_PICK = "pick";
    public static final String EXTRA_PICK_INDEX = "pick_index";
    public static final String EXTRA_PICK_TITLE = "pick_title";
    public static final String EXTRA_PICK_ASSOCIATION = "pick_association";
    /** 回传：选中的包名。 */
    public static final String EXTRA_PICK_PKG = "pick_pkg";
    /** m518：调用方在实色页面（设置页）上方选择应用时传 true，改用主题实色底而不是透出桌面壁纸。 */
    public static final String EXTRA_SOLID_BG = "solid_bg";
    /**
     * m436：本页**入场方向**，由打开它的入口决定。
     *
     * <h4>为什么要传方向</h4>
     *
     * 同一个应用页有两条入口，桌面离场方向不同：
     *
     * <pre>
     *   圆钮/菜单 → 应用页   整组下沉（ChromeExitDirection.DOWN）
     *   左滑      → 应用页   整组横向左移（ChromeExitDirection.LEFT）
     * </pre>
     *
     * 入场必须与离场互逆，否则方向感是拧的：手指往左推、桌面往左走，
     * 应用页却从上方掉下来。所以入口把方向传过来，本页据此选入场轴。
     *
     * 取值用 {@link cn.aomcarfiled.data.ChromeExitDirection} 的编号，
     * 缺省 DOWN（老入口/外部调用维持 m58 的下移淡入）。
     */
    public static final String EXTRA_ENTER_DIR = "enter_dir";
    /**
     * m448（用户「应用页退出默认是回到桌面」）：从**非桌面**入口（目前只有负一屏）
     * 进来时置 true，退出时显式拉起桌面而不是 {@code finish()} 回上一页。
     *
     * <h4>为什么需要这个标记</h4>
     *
     * 桌面（`HomeActivity`）是 `singleTask`，负一屏（`GardenActivity`）是
     * `singleTop`，两者都在同一个任务栈里：
     *
     * <pre>
     *   桌面 → 应用页        退出 finish() → 自然回桌面 ✓
     *   桌面 → 负一屏 → 应用页   退出 finish() → 回到**负一屏** ✗
     * </pre>
     *
     * 用户要的是"应用页退出默认回到桌面"，所以第二条路要额外做一次跳转。
     *
     * <h4>为什么用标记而不是无条件拉起桌面</h4>
     *
     * 从桌面进来时 `finish()` 本来就直接回桌面，再 `startActivity(Home)` 是
     * 多一次无意义的栈操作（singleTask 会走 onNewIntent 而不是重建，但仍要
     * 过渡一帧）。只在"会回错地方"的路径上跳，行为与开销量都可控。
     */
    public static final String EXTRA_TO_HOME_ON_EXIT = "to_home_on_exit";
    /**
     * m450：退出回桌面时的回场方向（{@code ChromeExitDirection} 编号）。
     *
     * <h4>为什么需要它</h4>
     *
     * 桌面的回场位移按**手势方向**取轴。「负一屏 → 应用页 → 退出」这条路
     * 落地时仍是同一个桌面，但桌面自己不知道用户最初是从哪个手势进来的 ——
     * 不传就只能默认 DOWN（纵向），于是：
     *
     * <pre>
     *   负一屏 → 桌面（右滑，横向）      回场 +560px 横移
     *   负一屏 → 应用页 → 桌面          回场 +126px 纵向下沉  ← 不一致
     * </pre>
     *
     * 传了之后两条都是横向，与手势方向对得上。
     */
    public static final String EXTRA_REENTER_DIR = "reenter_dir";

    private AppGridView grid;
    private TextView empty;
    /** 分类三态：全部 / 原车 / 个人。 */
    private static final int CAT_ALL = 0, CAT_ORIGINAL = 1, CAT_PERSONAL = 2;
    private TextView allTab, originalTab, personalTab;
    /**
     * m39：顶部四钮（三个分类 + 桌面设置）的底片。用户要求「应用页顶部栏按钮
     * 跟随组件透明度」——与 WidgetHost/DockView/DotButton 同口径，只透底板，
     * 文字与选中强调色保持清晰；底片复用同一批 GradientDrawable，不新建 View。
     */
    private final TextView[] topBarButtons = new TextView[4];
    private final GradientDrawable[] topBarPlates = new GradientDrawable[4];
    /** 上次落到底片上的组件透明度（0~100），变了才重设颜色。 */
    private int topBarAlpha = -1;
    /** m760：顶部筛选栏容器，受 Prefs.appDrawerTopBar 控制显隐。 */
    private LinearLayout filterRow;
    private ScrollView appScroll;
    private int category = CAT_ALL;
    private boolean refreshOnResume;
    /**
     * m252：隐藏配置被「应用图标管理」页改动的跨页标记。
     * 抽屉常在后台栈里存活，光靠 refreshOnResume 只覆盖「点桌面设置」那条路径；
     * 管理页改完隐藏集合后必须让回前台的抽屉必定 reloadApps()，
     * 否则图标要等下次手动刷新才消失——用户报的「隐藏后没及时刷新」就是这个。
     * 静态布尔：进程内有效即可，进程重启本来就会 onCreate 全量重扫。
     */
    private static boolean sHiddenConfigChanged;
    public static void markHiddenChanged() { sHiddenConfigChanged = true; }

    /**
     * m670（用户「安装应用不会刷新应用页」）：应用页靠 AppRepository 的静态缓存 sAll，
     * 原来只在 onResume 靠两个标志重扫，全工程没有任何 PACKAGE_ADDED 监听 —— 装完新
     * 应用回抽屉缓存还是旧的，新图标不出现。这里在页面存活期间动态监听包增删，
     * 收到就置同一个「应用集合变了」标记：前台当帧重扫，后台回前台重扫。
     */
    private BroadcastReceiver packageReceiver;
    /** 本页是否在前台：决定包变化时当帧重扫还是留给 onResume。 */
    private boolean resumed;

    private String pendingUninstallPkg;
    private List<AppRepository.App> all = new ArrayList<>();

    private boolean pickMode;
    private boolean associationPick;
    /**
     * m448：退出时是否显式回桌面（由 {@link #EXTRA_TO_HOME_ON_EXIT} 置位）。
     * 只在"从负一屏进来"的路径上为 true，见该常量的说明。
     */
    private boolean toHomeOnExit;
    /** m450：退出回桌面时的回场方向，由发起方（负一屏）传入，缺省 DOWN。 */
    private int reenterDir = cn.aomcarfiled.data.ChromeExitDirection.DOWN;
    private int pickIndex = -1;
    /** 选择模式的第二种口径：往 Dock 栏末尾加一格（回传 index = -1）。 */
    private boolean addMode;
    /** m518：实色主题底（从设置页的选择入口进来时），避免半透明压浅色设置页导致白字看不清。 */
    private boolean solidBg;
    private View pageContent;
    /** m35 组件级切页：跟手/退出动画只动组件根，壁纸层（pageContent 背景+视频）不动。 */
    private LinearLayout motionRoot;
    // m233：本页不再持有壁纸控制器（改半透明透出桌面那层），无该字段

    /**
     * m233：抽屉的 20% 昼夜遮罩（原先由 WallpaperController 的 overlay 参数画）。
     * 壁纸层改归桌面独占后，抽屉是半透明浮层，需要自己铺这层色调来承托文字。
     */
    private void applyDrawerMask() {
        if (pageContent == null) return;
        if (solidBg) {
            // m518：实色底跟主题走（日间浅灰/夜间近黑），名称由 AppGridView 同步改主题文字色。
            pageContent.setBackgroundColor(Ui.BG);
            return;
        }
        int mask = cn.aomcarfiled.data.NightMode.isNight(this) ? 0xFF000000 : 0xFFFFFFFF;
        pageContent.setBackgroundColor(Ui.alpha(mask, 0.20f));
    }
    private boolean closing;
    private boolean exitFinished;
    private PageMotion pageMotion;
    /* m694：上层设置页点「返回桌面」时静默收掉本页，避免设置渐隐透出应用页。 */
    private static java.lang.ref.WeakReference<AppDrawerActivity> sAlive;
    /** 翻页与到头阻尼只位移图标格：标题/筛选条钉住，整页不再跟着平移（UI86）。 */
    /** m92：翻页时与当前页并排渲染的邻页数据（复用，不新增位图）。 */
    private final List<AppRepository.App> pageCompanion = new ArrayList<>();
    /** m92：翻页收尾的偏移动画；同一时刻只允许一条。 */
    private android.animation.ValueAnimator pageSlide;
    private int pageTouchSlop, pageMaxVelocity;
    private VelocityTracker pageVelocity;
    private boolean pageDragging, swipeBlocked, swipeConsumed;
    /** 左滑翻页 / 右滑回退或退出；到头反馈单独走 edgeDragging，不进整页跟手。 */
    private boolean pageTurning, edgeDragging;
    /** 首页右滑（2026-11-10 用户要求）：跟手改整页位移+淡出，不再只动图标格。 */
    private boolean pageFullDrag;
    private int swipeDir;
    /**
     * m46：首页右滑退出改为**组件位移动画**，口径与负一屏（GardenActivity m35/m36）
     * 完全一致——整组内容（顶部筛选栏 + 应用网格）沿手势方向平移滑出并淡出，
     * 壁纸层（wallpaperPage 背景与视频 TextureView）不参与任何变换，视觉连续。
     *
     * 方向：负一屏是左滑退出，组件往左滑出（0 → -320dp）；应用页是右滑退出，
     * 于是往右滑出（0 → +320dp）。系数、距离、时长、曲线全部照搬负一屏，
     * 不再自创一套参数。
     *
     * 沿革：m40 起一直在做「缩小淡出」（m43 调先后顺序、m44 钉缩放轴心、
     * m45 加大缩放深度），但用户要的从来不是形变，而是一段位移——负一屏怎么
     * 滑走，应用页就该怎么滑走。本批把缩放整个撤掉：scale 恒 1，轴心与进度
     * 归一都不再需要，只剩 translationX + alpha 两条属性。
     */
    /** 滑出距离 320dp：与负一屏 ROW_SLIDE_DP 同值，保证两页退出的行程一样长。 */
    private static final int APP_OUT_SLIDE_DP = 320;
    /** 跟手位移系数 0.55（负一屏 dx*0.55）：跟手只让出一半多，余下交给松手补间。 */
    private static final float APP_OUT_DRAG_RATIO = 0.55f;
    /** 跟手最多淡到 0.15（负一屏 1-0.85p）：拖动中始终看得见组件在让位。 */
    private static final float APP_OUT_ALPHA_MAX = 0.85f;
    /** 跟手行程 = 35% 屏宽（负一屏 w*0.35），拖满即到透明度下限。 */
    private static final float APP_OUT_DRAG_SPAN = 0.35f;
    /** 滑出 150ms / 回弹 110ms（负一屏 ROW_OUT_MS / SETTLE_MS 同款）。 */
    private static final long APP_OUT_MS = 150, APP_BACK_MS = 110;
    /** 当前跟手位移（px）：退出与回弹都从当前位置续，不跳变。 */
    private float appExitDragX;
    private boolean appExitTracking;
    private final List<AppRepository.App> visible = new ArrayList<>();
    private final List<AppRepository.App> pageSlice = new ArrayList<>();
    private int pageIndex, pageCount = 1;
    private GradientDrawable edgeGlow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sAlive = new java.lang.ref.WeakReference<>(this);
        ViewConfiguration gestures = ViewConfiguration.get(this);
        pageTouchSlop = gestures.getScaledTouchSlop();
        pageMaxVelocity = gestures.getScaledMaximumFlingVelocity();
        if (savedInstanceState != null) {
            category = savedInstanceState.getInt("app_category", CAT_ALL);
            pendingUninstallPkg = savedInstanceState.getString("pending_uninstall");
            refreshOnResume = savedInstanceState.getBoolean("refresh_apps", false);
        }
        // 与桌面保持同一套窗口设置，否则从桌面进抽屉会看到状态栏"跳"出来
        getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                        | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        try {
            getWindow().setStatusBarColor(Ui.BG);
            getWindow().setNavigationBarColor(Ui.BG);
        } catch (Throwable ignore) {
        }

        all = AppRepository.all(this);
        registerPackageReceiver();

        Intent in = getIntent();
        pickMode = in != null && in.getBooleanExtra(EXTRA_PICK, false);
        associationPick = pickMode && in.getBooleanExtra(EXTRA_PICK_ASSOCIATION, false);
        pickIndex = in == null ? -1 : in.getIntExtra(EXTRA_PICK_INDEX, -1);
        addMode = pickMode && pickIndex < 0;
        /*
         * m673（用户「格子添加应用弹出的窗口背景透明，可读性差」）：
         * 选应用弹窗（pick 模式）复用透明子页主题 + 20% 遮罩，压在壁纸上文字发虚。
         * 所有 openPicker 入口都没传 EXTRA_SOLID_BG，所以这里让 pick 模式自动走
         * 实心底（m518 已有的 solidBg 机制：实色跟主题走、格子和文字色同步切）。
         * 普通打开应用页仍走 20% 半透明浮层，观感不变。
         */
        solidBg = pickMode || (in != null && in.getBooleanExtra(EXTRA_SOLID_BG, false));
        String pickTitle = in == null ? null : in.getStringExtra(EXTRA_PICK_TITLE);

        int pad = Ui.dp(this, 16);

        LinearLayout root = new LinearLayout(this);
        android.widget.FrameLayout wallpaperPage = new android.widget.FrameLayout(this);
        wallpaperPage.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -1));
        pageContent = wallpaperPage;
        motionRoot = root;
        /*
         * 到头反馈只用一块前景渐变：不为它新增 View 或位图（2G 红线）。
         * 色标最后一档落在右缘，左滑到头时右缘泛起一道浅光，松手即灭。
         */
        edgeGlow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0, 0, 0, 0, 0, 0, 0, Ui.alpha(Ui.TEXT, 0.22f)});
        edgeGlow.setAlpha(0);
        wallpaperPage.setForeground(edgeGlow);
        root.setOrientation(LinearLayout.VERTICAL);
        /*
         * 2026-11-07 用户要求：抽屉透出壁纸；遮罩走 WallpaperController 的昼夜
         * 同源参数——日间白罩承托深色文字、夜间黑罩承托白字。
         * 2026-11-12 用户要求「白色遮罩降低为 20%，黑色同理」：55% → 20%。
         * 返回按钮同批删除：系统返回/物理键是出口，顶部三钮均分一行。
         *
         * m233：抽屉不再自建壁纸控制器（会摘掉桌面那层的 Surface → 壁纸"重新加载"）。
         * 本页是半透明窗口，壁纸由桌面层透出；遮罩改成本页自己铺一层 20% 色调，
         * 昼夜色由 applyDrawerMask() 在每次进前台时按当前主题重算。
         */
        wallpaperPage.setBackground(new android.graphics.drawable.ColorDrawable(0));
        applyDrawerMask();
        root.setPadding(pad, pad, pad, 0);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        /*
         * 选择模式的头。
         *
         * 换一行标题说明"我是在挑应用，不是普通打开应用"—— 两种模式点同一个图标
         * 的结果完全不同（一个是打开，一个是替换并退回），不说明白就成了
         * "我点了一下，应用没打开"的 bug 汇报。返回按钮已删（2026-11-07），
         * 退出靠系统返回/物理键。
         */
        if (pickMode) {
            LinearLayout headRow = new LinearLayout(this);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout headText = new LinearLayout(this);
            headText.setOrientation(LinearLayout.VERTICAL);

            TextView head = new TextView(this);
            // index = -1 是「加到 Dock 栏的空格」，其余是「换掉某一格」：同一个页面两种口径
            head.setText(associationPick ? pickTitle : addMode ? "添加到 Dock 栏"
                    : "更换「" + (pickTitle == null || pickTitle.length() == 0 ? "这一格" : pickTitle) + "」");
            head.setTextColor(Ui.TEXT);
            Ui.textSize(head, 17);
            headText.addView(head, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView sub = new TextView(this);
            // 不再是"追加到末尾"：栏的格数是固定的，选中的应用填进下一个空格
            sub.setText(associationPick ? "选择应用后返回组件设置" : addMode ? "点一个应用填进 Dock 栏的空格，并返回桌面" : "点一个应用换成它，并返回桌面");
            sub.setTextColor(Ui.TEXT_FAINT);
            Ui.textSize(sub, 12);
            headText.addView(sub, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = Ui.dp(this, 12);
            headRow.addView(headText, tlp);

            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.bottomMargin = Ui.dp(this, 10);
            root.addView(headRow, hlp);
        }

        /*
         * 「桌面设置」常驻在抽屉顶上（2026-11-03 用户确认）。
         *
         * 抽屉是除桌面外唯一的全屏页面，桌面上找设置的路径（长按/Dock）在
         * 抽屉里都不存在 —— 从抽屉出来再回桌面找入口是绕路。放在筛选项右边
         * 而不是列表末尾：末尾要滚到底才看得见，顶上一眼就有。
         */
        TextView settings = new TextView(this);
        settings.setText(associationPick ? "取消选择" : "桌面设置");
        // m698：自绘顶栏对读屏/自动化没有名字，补上标签本身
        settings.setContentDescription(associationPick ? "取消选择" : "桌面设置");
        Ui.textSize(settings, 13);
        settings.setTextColor(Ui.TEXT_DIM);
        settings.setGravity(Gravity.CENTER);
        // m39：底板不在这里写死，统一交给 setupTopBarPlates 按组件透明度落色。
        settings.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (associationPick) { finish(); return; }
                // m695：从应用页打开设置即销毁本页，任务栈只剩 Home → 设置，设置退出直接回桌面
                openSettingsAndClose();
            }
        });

        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        // 顶部四钮均分一行（2026-11-10 UI82）：返回按钮删除后原为三钮，
        // 现在「全部应用」加入筛选组，四类等权、间隙 8dp 只做呼吸。
        allTab = categoryTab("全部应用", CAT_ALL);
        originalTab = categoryTab("原车应用", CAT_ORIGINAL);
        personalTab = categoryTab("个人应用", CAT_PERSONAL);
        filterRow.addView(allTab, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        LinearLayout.LayoutParams originalLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
        originalLp.leftMargin = Ui.dp(this, 8);
        filterRow.addView(originalTab, originalLp);
        LinearLayout.LayoutParams personalLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
        personalLp.leftMargin = Ui.dp(this, 8);
        filterRow.addView(personalTab, personalLp);
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
        setLp.leftMargin = Ui.dp(this, 8);
        filterRow.addView(settings, setLp);
        setupTopBarPlates(allTab, originalTab, personalTab, settings);
        filterRow.setVisibility(Prefs.appDrawerTopBar(this) ? View.VISIBLE : View.GONE);
        root.addView(filterRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 网格 ----
        grid = new AppGridView(this);
        grid.setOnWallpaper(!solidBg);
        grid.configure(!pickMode, 0);
        grid.setCallback(new AppGridView.Callback() {
            @Override
            public void onOpen(AppRepository.App app) {
                if (pickMode) {
                    Intent out = new Intent();
                    out.putExtra(EXTRA_PICK_PKG, app.pkg);
                    out.putExtra(EXTRA_PICK_INDEX, pickIndex);
                    setResult(RESULT_OK, out);
                    finish();
                    return;
                }
                // m695：点网格里的「桌面设置」虚拟项同样先销毁应用页再开设置，
                // 否则设置透明渐隐时透出的是应用页；「重启桌面」是另一个 cls 不走这里
                if (app.pkg.equals(getPackageName())
                        && SettingsActivity.class.getName().equals(app.cls)) {
                    openSettingsAndClose();
                    return;
                }
                refreshOnResume = true;
                AppRepository.launch(AppDrawerActivity.this, app);
            }

            @Override
            public void onLongPress(AppRepository.App app) {
                // 选择模式下长按没有意义：这里"换成它"和"管理它"是两件相斥的事，
                // 弹了管理菜单反而要多按一次返回
                if (pickMode) return;
                showAppMenu(app);
            }
        });

        ScrollView sv = new ScrollView(this);
        appScroll = sv;
        sv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) grid.configure(!pickMode, Math.max(1, b - t - sv.getPaddingTop() - sv.getPaddingBottom()));
        });
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.addView(grid, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        empty = new TextView(this);
        empty.setTextColor(Ui.TEXT_FAINT);
        Ui.textSize(empty, 13);
        empty.setGravity(Gravity.CENTER);
        empty.setVisibility(View.GONE);

        FrameLayout content = new FrameLayout(this);
        content.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = Ui.dp(this, 8);
        root.addView(content, lp);

        setContentView(wallpaperPage);
        // m35（用户需求「壁纸不动，切页只动组件」）：跟手/进出场只编排组件根，
        // 壁纸层（wallpaperPage 背景 Drawable + 视频 TextureView）全程不动。
        // m58：入场「下移淡入」——enterAlpha 取 0（全程淡入），enterFromTop 让
        /*
         * m437：应用页入场**全局统一**为横向滑入，参数与负一屏完全一致
         * （320dp / 260ms / Decelerate(1.5f)）。
         *
         * <h4>演进过程</h4>
         *
         * <pre>
         *   m58   纵向「下移淡入」：自上方 0.18 屏滑落，120ms
         *   m436  按入口分流：左滑横向、圆钮纵向
         *   m437  统一横向 —— 用户「参考负一屏的动画取消，全局统一」
         * </pre>
         *
         * m436 分流的问题是同一个页面从两个入口进来长得不一样；而且
         * 120ms 配 320dp 位移，速度是负一屏的两倍多，读作"闪一下"而非
         * "滑进来"。统一到负一屏口径后，两个页面的出入场手感一致。
         *
         * <h4>为什么还留 enterDir / enterHorizontal</h4>
         *
         * 轴向由 {@code PageMotionPolicy.enterHorizontal} 统一决定（当前恒 true）。
         * 保留这层而不是硬编码 HORIZONTAL：将来若要再按入口分，只改策略函数
         * 一处即可；调用点不必再动。EXTRA_ENTER_DIR 仍在传，契约不断。
         */
        int enterDir = getIntent() == null
                ? cn.aomcarfiled.data.ChromeExitDirection.DOWN
                : getIntent().getIntExtra(EXTRA_ENTER_DIR,
                        cn.aomcarfiled.data.ChromeExitDirection.DOWN);
        toHomeOnExit = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_TO_HOME_ON_EXIT, false);
        // m450：跟随来源 —— 回场方向由发起方决定；缺省 DOWN（圆钮/菜单入口的既有口径）。
        reenterDir = getIntent() == null ? cn.aomcarfiled.data.ChromeExitDirection.DOWN
                : getIntent().getIntExtra(EXTRA_REENTER_DIR,
                        cn.aomcarfiled.data.ChromeExitDirection.DOWN);
        boolean enterHorizontal =
                cn.aomcarfiled.data.PageMotionPolicy.enterHorizontal(enterDir);
        /*
         * enterSign 恒取 +1：`PageMotion.enter()` 的算式是
         * `offset = extent × 0.18 × enterSign`，再赋给 translationX/Y。
         *
         * 横向要「从右边滑进来」，起始 translationX 必须是**正**值
         * （屏幕右缘之外），故 +1。方向由轴决定，不靠符号颠。
         */
        pageMotion = new PageMotion(motionRoot,
                enterHorizontal ? PageMotion.HORIZONTAL : PageMotion.VERTICAL,
                1f, this::finishAfterFade, 0f);
        // 横向入场不取反：取反会让内容从左边进来。纵向分支已不可达，保留以防策略回退
        pageMotion.setEnterFromTop(!enterHorizontal);
        /*
         * 位移幅度与离场同量级：离场走 appOutX()=320dp（约 560px @1.75）。
         * 若用默认 0.18 屏（约 230px），一去一回差 2.4 倍，回场只看到屏幕
         * 边缘一小段抖动 —— 这也是 m436 当初加这层覆盖的原因，m437 沿用。
         */
        pageMotion.setEnterOffsetPx(cn.aomcarfiled.data.PageMotionPolicy.enterOffsetPx(
                enterHorizontal, appOutX(), getResources().getDisplayMetrics().widthPixels));
        // m438：时长按轴向取 —— 横向与负一屏统一 260ms，纵向（圆钮）180ms
        pageMotion.setEntryDurationMs(
                cn.aomcarfiled.data.PageMotionPolicy.enterDurationMs(enterHorizontal));
        // 翻页/到头/右滑跟手都只位移图标格，退出收尾仍由整页 motion 淡出（UI86）。
        // m92：翻页不再平移 grid 视图，改成在 grid 内部并排渲染当前页与邻页
        // （见 AppGridView.pageOffset）。好处是翻页全程屏上都有内容，
        // 「滑出 → 整屏空白 → 反向淡入」的三段观感被一条连续滑行替代。
        pageMotion.enter();
        filter();
        /*
         * 把列表钉回顶部。
         *
         * 选择模式多了标题行之后，进页面时 ScrollView 会自己带一点偏移 ——
         * 表现是第一行图标的上一半被筛选栏压住，只剩名字露在外面、名字还对不上
         * 下面那一行的图标（看起来像"百度 CarLife"配了个图库的图标）。scrollTo
         * 放在 post 里是因为这一刻还没测量完，直接调等于没调。
         */
        sv.post(new Runnable() {
            @Override
            public void run() {
                sv.scrollTo(0, 0);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        // m233：本页前台 → 壁纸层计数 +1；遮罩按当前昼夜重铺（跨页时主题可能已变）
        cn.aomcarfiled.ui.WallpaperController.pageEnter();
        applyDrawerMask();
        // m39：从「组件透明度」设置页回来本页不重建视图，必须在这里把四块底片
        // 刷一遍（同 DockView/DotButton「读一次 int」的口径），否则只有重启才生效。
        if (filterRow != null) {
            boolean showTop = Prefs.appDrawerTopBar(this);
            filterRow.setVisibility(showTop ? View.VISIBLE : View.GONE);
            if (!showTop && category != CAT_ALL) {
                category = CAT_ALL;
                pageIndex = 0;
                filter();
            }
        }
        applyTopBarAlpha(true);
        // m254：三键条显隐已收口到 AppDisplay 全局页面计数，这里不再手动 hide。
        // 部分车机卸载器不回传约定结果，回到本页也按包的真实安装状态核实。
        if (pendingUninstallPkg != null) completeUninstall();
        else if (sHiddenConfigChanged || refreshOnResume) reloadApps();
        sHiddenConfigChanged = false;
    }

    @Override
    protected void onPause() {
        resumed = false;
        // m233：只减计数；真正暂停由「本应用还有没有前台页」统一决定
        cn.aomcarfiled.ui.WallpaperController.pageLeave();
        // m254：三键条显隐已收口到 AppDisplay 全局页面计数，这里不再手动 show。
        super.onPause();
    }

    private TextView categoryTab(String title, final int cat) {
        TextView tab = new TextView(this);
        tab.setText(title);
        Ui.textSize(tab, 14);
        tab.setGravity(Gravity.CENTER);
        tab.setOnClickListener(v -> {
            if (category == cat) return;
            category = cat;
            pageIndex = 0;   // 换分类回到第一页，否则会停在不存在的页号上
            filter();
            if (appScroll != null) appScroll.scrollTo(0, 0);
        });
        return tab;
    }

    private void filter() {
        visible.clear();
        java.util.Set<String> hidden = Prefs.hiddenApps(this);
        grid.configure(!pickMode, appScroll == null ? 0 : appScroll.getHeight());
        for (AppRepository.App app : all) {
            if (associationPick && getPackageName().equals(app.pkg)) continue;
            // 「重启桌面」是操作项不是应用：选 Dock/组件关联时不能把它当应用回传。
            if (pickMode && AppRepository.RESTART_CLS.equals(app.cls)) continue;
            if (!pickMode && hidden.contains(app.pkg)) continue;
            // 三态过滤：全部不过 original，另两类各自只留一半；隐藏应用与
            // 关联选择排除仍然优先，选择模式的可见范围口径不变。
            if (category == CAT_ORIGINAL && !app.original) continue;
            if (category == CAT_PERSONAL && app.original) continue;
            visible.add(app);
        }
        applyPage();
        styleTab(allTab, category == CAT_ALL);
        styleTab(originalTab, category == CAT_ORIGINAL);
        styleTab(personalTab, category == CAT_PERSONAL);
        applyTopBarAlpha(true);   // m39：选中态变了，按当前组件透明度重算四块底片
        empty.setText(category == CAT_ALL ? "没有可打开的应用"
                : category == CAT_ORIGINAL ? "没有可打开的原车应用" : "没有可打开的个人应用");
        updateEmpty();
    }

    /**
     * 一页 = 列数×行数：AppGridView.configure 用 viewportHeight/rows 定行高，
     * 所以一页正好铺满视口，ScrollView 不再需要纵向滚动。选择模式沿用整张单页
     * 列表，Dock 选应用那条回传链路一点不动。
     *
     * 切页只换 grid 的数据，不新增 View 也不新增位图（2G 红线）；pageSlice 复用
     * 同一个 List，翻页这种低频操作也不留临时对象。
     */
    /** m92：一页容量（选择模式整张单页，与 applyPage 同口径）。 */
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
        int capacity = pageCapacity();
        pageCount = Math.max(1, (visible.size() + capacity - 1) / capacity);
        if (pageIndex >= pageCount) pageIndex = pageCount - 1;
        if (pageIndex < 0) pageIndex = 0;
        int from = pageIndex * capacity;
        int to = Math.min(visible.size(), from + capacity);
        pageSlice.clear();
        if (from < to) pageSlice.addAll(visible.subList(from, to));
        grid.setPage(pageSlice, null);
        if (appScroll != null) appScroll.scrollTo(0, 0);
        updateEmpty();
    }

    private boolean hasNextPage() {
        return pageIndex + 1 < pageCount;
    }

    /**
     * m92：把翻页偏移滑到 target（0 = 回位，±整屏 = 完成翻页）。
     *
     * m104：时长按剩余路程等比给，整屏 230ms 封顶 / 95ms 兜底；
     * Decelerate(1.6) 让起步更跟手、尾部收得更利落（仿氢桌面短促减速）。
     * 取消时先摘监听，避免 cancel 同步回调把 done 也跑一遍（历史坑）。
     *
     * m105：target 的绝对值必须等于图标格宽（±getWidth()），不能用整屏宽；
     * 日志里的 land= 是终点邻页落位残差，恒为 0 才不会在换数据时回弹。
     */
    private void animatePageOffset(float target, float v0PxPerMs, final Runnable done) {
        cancelPageSlide();
        if (grid == null) {
            if (done != null) done.run();
            return;
        }
        final float from = grid.pageOffset();
        if (Math.abs(target - from) < 1f) {
            // 已经贴住终点（例如整页都拖过去了）：直接落位，不补一段空动画。
            grid.setPageOffset(target);
            if (done != null) done.run();
            return;
        }
        float width = Math.max(1f, grid.getWidth());
        long duration = PageMotionPolicy.pageSettleDuration(target - from, v0PxPerMs, width,
                PageMotionPolicy.PAGE_SETTLE_DECEL);
        final long t0 = android.os.SystemClock.uptimeMillis();
        final float fFrom = from;
        final float fTo = target;
        final long fDur = duration;
        final float fV0 = v0PxPerMs;
        android.animation.ValueAnimator a =
                android.animation.ValueAnimator.ofFloat(from, target);
        a.setDuration(duration);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(
                PageMotionPolicy.PAGE_SETTLE_DECEL));
        a.addUpdateListener(animation ->
                grid.setPageOffset((float) animation.getAnimatedValue()));
        // m105：原先挂了两个 onAnimationEnd 监听，第一个把 pageSlide 置 null 后
        // 第二个的守卫必然 false —— arrive 日志从来没打出来过。合并成一个，
        // 少一次对象分配，并把落位残差一并打进来给实机取证。
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (pageSlide != animation) return;   // 已被新动画接管
                android.util.Log.i("leghome.PageSlide", "arrive at="
                        + (grid == null ? "null" : Math.round(grid.pageOffset()))
                        + " real=" + (android.os.SystemClock.uptimeMillis() - t0) + "ms"
                        + " land=" + Math.round(PageMotionPolicy.companionLanding(fTo, width))
                        + "px");
                pageSlide = null;
                if (done != null) done.run();
            }
        });
        pageSlide = a;
        // m96：把「从哪到哪、松手多快、给了多久」打成一行；m105 额外打 land=
        // 落位残差，非 0 即收尾越过/没到落位点，换数据时会看到回弹。
        android.util.Log.i("leghome.PageSlide", "settle from=" + Math.round(fFrom)
                + " to=" + Math.round(fTo) + " v0=" + Math.round(fV0 * 1000f) + "px/s dur="
                + fDur + "ms land=" + Math.round(
                        PageMotionPolicy.companionLanding(fTo, width)) + "px");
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
    private void settlePage(float v0PxPerMs) {
        animatePageOffset(0f, v0PxPerMs, new Runnable() {
            @Override public void run() {
                if (grid != null) grid.setCompanion(null);
                pageCompanion.clear();
            }
        });
    }

    /** 项目统一密度地板，与退出阈值用同一个口径。 */
    private float edgeDensity() {
        return Math.max(1.75f, getResources().getDisplayMetrics().density);
    }

    /** 到头反馈收尾：微光熄灭，阻尼位移交回图标格的 100ms 回弹。 */
    private void finishEdge() {
        edgeDragging = false;
        if (edgeGlow != null) edgeGlow.setAlpha(0);
        settlePage(0f);
    }

    private void styleTab(TextView tab, boolean selected) {
        if (tab == null) return;
        tab.setTextColor(selected ? Ui.ACCENT : Ui.TEXT_DIM);
        tab.setSelected(selected);
        // m39：底板由 topBarPlates 统一持有；这里不再重建 Drawable，
        // 否则选中态一换就把「组件透明度」冲回 100% 实心。
    }

    /**
     * m39：把顶部四钮的底片收进统一数组，一次创建、后续只改颜色。
     * 选中态取 CARD_HI、其余取 CARD，与改前的材质一字不差；差别只在
     * 现在多乘一层「组件透明度」。不套 WALL_PLATE_MIN 地板——那是负一屏
     * 恒深卡片/壁纸入口钮专用的，这几个钮跟昼夜调色板走，照用户设定来。
     */
    private void setupTopBarPlates(TextView a, TextView b, TextView c, TextView d) {
        float r = Ui.dpf(this, 14);
        TextView[] btns = {a, b, c, d};
        for (int i = 0; i < topBarPlates.length; i++) {
            GradientDrawable plate = Ui.rounded(Ui.CARD, r);
            btns[i].setBackground(plate);
            topBarButtons[i] = btns[i];
            topBarPlates[i] = plate;
        }
        applyTopBarAlpha(true);
    }

    /**
     * 只透底片，不动文字（UI46 口径：透明度仅作用于底板，内容保持清晰）。
     * 每次 onResume / 换分类才读一次 Prefs，不在绘制路径里反复查；force 用于
     * 选中态、昼夜或主题切换后颜色源已变但百分比没变的情况。
     */
    private void applyTopBarAlpha(boolean force) {
        int pct = Math.max(0, Math.min(100, Prefs.widgetAlpha(this)));
        if (!force && pct == topBarAlpha) return;
        topBarAlpha = pct;
        float a = pct / 100f;
        for (int i = 0; i < topBarPlates.length; i++) {
            if (topBarPlates[i] == null) continue;
            boolean selected = i < 3 && topBarButtons[i].isSelected();
            /*
             * m307：卡面颜色必须按**当前昼夜实时求值**，不能读 Ui.CARD / Ui.CARD_HI。
             *
             * 这两个是 applyTheme 改写的可变静态字段，而本 Activity 的 plate 是在
             * createTopBar 时创建并 setColor 一次；昼夜翻转后 applyTheme 更新了静态字段，
             * 已建好的四块底片仍停在旧颜色 —— 顶部四个按钮于是深浅不一（有的按新昼夜、
             * 有的还是旧色），这正是用户报的「应用页顶部组件透明度不统一」。
             * GardenTone.card/cardHi 每次调用都按 NightMode.isNight 现算，无此问题。
             */
            int base = selected
                    ? cn.aomcarfiled.garden.GardenTone.cardHi(this)
                    : cn.aomcarfiled.garden.GardenTone.card(this);
            topBarPlates[i].setColor(Ui.alpha(base, a));
        }
    }

    private void reloadApps() {
        refreshOnResume = false;
        AppRepository.invalidate();
        all = AppRepository.all(this);
        if (grid != null) filter();
    }

    /**
     * m670：页面存活期间监听包增删，装/卸应用后应用集合立即失效。
     * 只置「集合变了」标记（复用隐藏配置那条跨页通道），前台当帧重扫、后台回前台重扫；
     * 系统装包常连发 ADDED/REPLACED 多条，reloadApps 本身幂等，多扫几次无副作用。
     */
    private void registerPackageReceiver() {
        packageReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                String action = intent == null ? null : intent.getAction();
                if (!Intent.ACTION_PACKAGE_ADDED.equals(action)
                        && !Intent.ACTION_PACKAGE_REMOVED.equals(action)) return;
                // 包变化是低频事件，打一条便于确认「装包后应用页到底有没有收到」。
                android.util.Log.i("leghome.AppDrawer", "packageChanged action=" + action
                        + " resumed=" + resumed);
                // 自己被更新/安装也无所谓，一并重扫最省事；不在这里做包名过滤。
                sHiddenConfigChanged = true;
                if (resumed && grid != null) {
                    reloadApps();
                    sHiddenConfigChanged = false;
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        // PACKAGE_ADDED/REMOVED 是系统保护广播：系统 UID 发送，NOT_EXPORTED 也能收到，
        // 同时又堵住第三方 App 伪造。API 33+ 必须显式声明，低版本用旧重载。
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(packageReceiver, f);
        }
    }

    private void updateEmpty() {
        empty.setVisibility(grid.count() == 0 ? View.VISIBLE : View.GONE);
    }

    /**
     * 应用长按菜单。用自绘 Sheet 而不是 AlertDialog ——
     * 系统 Dialog 在车机 ROM 上会解析成浅色面板，和深色抽屉撞在一起很突兀。
     */
    private void showAppMenu(final AppRepository.App app) {
        // 「桌面设置」虚拟入口是本体自身：没有应用信息/卸载可言，长按直接忽略。
        if (getPackageName().equals(app.pkg)) return;
        List<Sheet.Item> its = new ArrayList<>();
        its.add(new Sheet.Item("替换图标", "内置图标 / 从设备导入 / 恢复默认", Ui.TEXT, () ->
                showIconPicker(app)));
        its.add(new Sheet.Item("隐藏应用", "可在桌面布局 → 应用列表中恢复", Ui.TEXT, () -> {
            Prefs.setAppHidden(this, app.pkg, true);
            filter();
        }));
        its.add(new Sheet.Item("应用信息", app.original ? "原车应用的停用或卸载更新由系统管理" : "权限、存储与应用管理",
                Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                openAppInfo(app.pkg);
            }
        }));
        /*
         * 只在它真的在 Dock 栏里时才给这一项。
         *
         * 菜单对所有应用都开放（抽屉里每个图标都能长按），但"从 Dock 栏移除"
         * 对着一个不在 Dock 里的应用点下去什么都不会发生 —— 用户会以为没点到，
         * 再点一次，然后怀疑是坏的。不该出现的选项就别出现。
         */
        if (Prefs.dock(this).contains(app.pkg)) {
            its.add(new Sheet.Item("从 Dock 栏移除", Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    removeFromDock(app.pkg);
                }
            }));
        }
        if (!app.original) {
            its.add(new Sheet.Item("卸载", Ui.WARN, new Runnable() {
                @Override public void run() { uninstall(app.pkg); }
            }));
        }
        Sheet.show(this, app.label, app.pkg, its.toArray(new Sheet.Item[0]));
    }

    /** m69：替换图标缩略图选择器（用户：「替换图标设置应该是显示图标缩略图，
     *  方便替换」）——默认 / 内置三颗 / 导入以图标卡横排展示，点卡片即应用；
     *  遮罩点击收起。 */
    private FrameLayout iconPicker;

    private void showIconPicker(final AppRepository.App app) {
        dismissIconPicker();
        iconPicker = new FrameLayout(this);
        iconPicker.setBackgroundColor(0xB8000000);   // 与 Sheet 同款遮罩
        iconPicker.setOnClickListener(v -> dismissIconPicker());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = Ui.rounded(Ui.CARD_HI, Ui.dpf(this, 20));
        cardBg.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.alpha(Ui.TEXT, 0.12f));
        card.setBackground(cardBg);
        card.setClickable(true);                      // 点卡片不落到遮罩收起
        int pad = Ui.dp(this, 16);
        card.setPadding(pad, pad, pad, pad);
        iconPicker.addView(card, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("替换图标 · " + app.label);
        title.setTextColor(Ui.TEXT);
        Ui.textSize(title, 15);
        card.addView(title, new LinearLayout.LayoutParams(-2, -2));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.topMargin = Ui.dp(this, 12);
        scroll.addView(row, rlp);

        row.addView(iconThumb(app.icon, "默认", () -> {
            AppIcons.clear(this, app.pkg);
            reloadApps();
            dismissIconPicker();
            android.widget.Toast.makeText(this, "已恢复默认图标",
                    android.widget.Toast.LENGTH_SHORT).show();
        }));
        row.addView(iconThumb(assetThumb(AppIcons.ASSET_SETTINGS), "齿轮", () ->
                applyIcon(app, AppIcons.ASSET_SETTINGS)));
        row.addView(iconThumb(assetThumb(AppIcons.ASSET_CAR), "汽车", () ->
                applyIcon(app, AppIcons.ASSET_CAR)));
        row.addView(iconThumb(assetThumb(AppIcons.ASSET_APPS), "宫格", () ->
                applyIcon(app, AppIcons.ASSET_APPS)));
        row.addView(importCard(() -> {
            dismissIconPicker();
            importIcon(app);
        }));

        card.addView(scroll, new LinearLayout.LayoutParams(-2, -2));
        ((android.view.ViewGroup) pageContent).addView(iconPicker,
                new FrameLayout.LayoutParams(-1, -1));
    }

    private void dismissIconPicker() {
        if (iconPicker != null && iconPicker.getParent() instanceof ViewGroup) {
            ((ViewGroup) iconPicker.getParent()).removeView(iconPicker);
        }
        iconPicker = null;
    }

    /** m69：内置图标缩略（assets 解码到长边 ≤128px）。 */
    private Drawable assetThumb(String asset) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream bin = getAssets().open(asset)) {
                BitmapFactory.decodeStream(bin, null, bounds);
            }
            if (bounds.outWidth <= 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (o.inSampleSize * 2) >= 128
                    && o.inSampleSize < (1 << 12)) o.inSampleSize *= 2;
            try (InputStream in = getAssets().open(asset)) {
                Bitmap b = BitmapFactory.decodeStream(in, null, o);
                if (b == null) return null;
                return new android.graphics.drawable.BitmapDrawable(getResources(), b);
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** m69：图标缩略卡（缩略 + 标签，点击应用）。 */
    private View iconThumb(Drawable thumb, String label, Runnable click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 76), -2));
        FrameLayout thumbBox = new FrameLayout(this);
        thumbBox.setBackground(Ui.rounded(0x14FFFFFF, Ui.dpf(this, 14)));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(thumb);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int ip = Ui.dp(this, 8);
        thumbBox.setPadding(ip, ip, ip, ip);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        box.addView(thumbBox, new FrameLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Ui.TEXT_DIM);
        tv.setGravity(Gravity.CENTER);
        Ui.textSize(tv, 10);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Ui.dp(this, 6);
        box.addView(tv, tlp);
        box.setOnClickListener(v -> click.run());
        return box;
    }

    /** m69：导入卡（暗底 + 加号大字）。 */
    private View importCard(Runnable click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 76), -2));
        FrameLayout thumbBox = new FrameLayout(this);
        thumbBox.setBackground(Ui.rounded(0x14FFFFFF, Ui.dpf(this, 14)));
        TextView plus = new TextView(this);
        plus.setText("＋");
        plus.setTextColor(Ui.TEXT_DIM);
        plus.setGravity(Gravity.CENTER);
        Ui.textSize(plus, 26);
        thumbBox.addView(plus, new FrameLayout.LayoutParams(-1, -1));
        box.addView(thumbBox, new FrameLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        TextView tv = new TextView(this);
        tv.setText("导入");
        tv.setTextColor(Ui.TEXT_DIM);
        tv.setGravity(Gravity.CENTER);
        Ui.textSize(tv, 10);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Ui.dp(this, 6);
        box.addView(tv, tlp);
        box.setOnClickListener(v -> click.run());
        return box;
    }

    private void applyIcon(AppRepository.App app, String asset) {
        if (AppIcons.setFromAsset(this, app.pkg, asset)) {
            reloadApps();
            android.widget.Toast.makeText(this, "图标已替换",
                    android.widget.Toast.LENGTH_SHORT).show();
        } else {
            android.widget.Toast.makeText(this, "图标替换失败",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** m57：设备导入——DocumentsUI 选图回传后按包名落替换图。 */
    private void importIcon(final AppRepository.App app) {
        iconPkg = app.pkg;
        // m199：原先裸调 ACTION_OPEN_DOCUMENT，车机没 DocumentsUI 时只弹一句
        // Toast 就把 iconPkg 清掉。改走 ui/ImagePicker，系统两级失败会落应用内选择器，
        // 兜底页同样回 file:// Uri，下游 decode 逻辑不用改。
        ImagePicker.pickImage(this, REQ_ICON);
    }

    private void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg));
            refreshOnResume = true;
            startActivity(i);
        } catch (Throwable ignore) {
            android.widget.Toast.makeText(this, "无法打开系统应用信息", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 卸载（2026-11-05 二修"没生效"）：改成 startActivityForResult 带结果回传——
     * 弹了系统确认框但用户取消、或 ROM 静默拒绝，都能如实反馈"未卸载"，
     * 不再是"点了没反应"。两条 Intent 依次兜底，全失败给提示。
     */
    private static final int REQ_UNINSTALL = 9201;
    /** m57：图标导入请求码；iconPkg 记录本次为哪个包导入。 */
    private static final int REQ_ICON = 9202;
    private String iconPkg;

    private void uninstall(String pkg) {
        try {
            int flags = getPackageManager().getApplicationInfo(pkg, 0).flags;
            if (AppRepository.isOriginalApp(flags)) { openAppInfo(pkg); return; }
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            reloadApps();
            android.widget.Toast.makeText(this, "应用已不存在", android.widget.Toast.LENGTH_SHORT).show();
            return;
        } catch (RuntimeException unreadable) {
            openAppInfo(pkg);
            return;
        }
        android.net.Uri u = Uri.parse("package:" + pkg);
        Intent i = new Intent(Intent.ACTION_UNINSTALL_PACKAGE, u);
        i.putExtra(Intent.EXTRA_RETURN_RESULT, true);
        pendingUninstallPkg = pkg;
        try {
            startActivityForResult(i, REQ_UNINSTALL);
            return;
        } catch (Throwable ignore) {
        }
        try {
            Intent fallback = new Intent(Intent.ACTION_DELETE, u).putExtra(Intent.EXTRA_RETURN_RESULT, true);
            startActivityForResult(fallback, REQ_UNINSTALL);
            return;
        } catch (Throwable ignore) {
        }
        pendingUninstallPkg = null;
        android.widget.Toast.makeText(this, "请在系统应用信息中管理卸载",
                android.widget.Toast.LENGTH_SHORT).show();
        openAppInfo(pkg);
    }

    private void completeUninstall() {
        String pkg = pendingUninstallPkg;
        if (pkg == null) return;
        pendingUninstallPkg = null;
        int installed = -1;
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            installed = 1;
        } catch (android.content.pm.PackageManager.NameNotFoundException absent) {
            installed = 0;
        } catch (RuntimeException unavailable) {
            // 包管理器暂时不可读时不能把异常当作卸载成功。
        }
        reloadApps();
        String message = installed == 0 ? "已卸载"
                : installed == 1 ? "未卸载，可在应用信息中管理" : "未能确认卸载结果，请查看应用信息";
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("app_category", category);
        state.putString("pending_uninstall", pendingUninstallPkg);
        state.putBoolean("refresh_apps", refreshOnResume);
        super.onSaveInstanceState(state);
    }

    private void removeFromDock(String pkg) {
        DockStore.removeKey(this, pkg);
    }

    /** 只有明确横扫才接管页面，先取消子控件事件，避免松手时同时启动应用。 */
    private float swipeDnX, swipeDnY;
    /**
     * m96：扣掉 touch slop 之后的拖动基准。越过 slop 那一帧如果直接拿 dx 当偏移，
     * 页面会在第一帧瞬移 24dp（slop 距离），看着就是「卡一下、闪一下」。
     */
    private float pageDnX;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (closing || isFinishing()) return true;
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
                recyclePageVelocity();
                pageDragging = false;
                pageFullDrag = false;
                swipeConsumed = false;
                edgeDragging = false;
                pageTurning = false;
                swipeDir = 0;
                if (edgeGlow != null) edgeGlow.setAlpha(0);
                swipeBlocked = Sheet.isShowing();
                swipeDnX = ev.getRawX();
                swipeDnY = ev.getRawY();
                if (!swipeBlocked) {
                    pageVelocity = VelocityTracker.obtain();
                    pageVelocity.addMovement(ev);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                swipeBlocked = true;
                recyclePageVelocity();
                if (pageDragging || edgeDragging) {
                    pageDragging = false;
                    swipeConsumed = true;
                    finishEdge();
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE: {
                if (swipeConsumed) return true;
                if (pageVelocity != null) pageVelocity.addMovement(ev);
                float dx = ev.getRawX() - swipeDnX;
                float dy = ev.getRawY() - swipeDnY;
                if (Sheet.isShowing()) swipeBlocked = true;
                if (!pageDragging && !swipeBlocked && Math.abs(dy) > pageTouchSlop
                        && Math.abs(dy) >= Math.abs(dx)) {
                    swipeBlocked = true;
                }
                if (!pageDragging && !edgeDragging && !swipeBlocked && Math.abs(dx) > pageTouchSlop
                        && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    /*
                     * 左滑从此只翻页、不退出（推翻 3bf/3bg「左右滑都退出」）：
                     * 有下一页才图标格跟手（UI86：只位移图标，筛选条钉住），没有下一页
                     * 只给 ≤6dp 阻尼 + 右缘微光（同样只动图标格），不换页、不退出。
                     * 右滑在首页仍退出，次页起回上一页。
                     */
                    swipeDir = dx < 0 ? -1 : 1;
                    // m96：接管这一帧从 0 起算，起步不再跳 slop 那一段。
                    pageDnX = swipeDnX + (dx < 0 ? -pageTouchSlop : pageTouchSlop);
                    boolean turn = swipeDir < 0 ? hasNextPage() : pageIndex > 0;
                    pageTurning = turn;
                    edgeDragging = !turn && swipeDir < 0;
                    pageDragging = turn || swipeDir > 0;
                    // m92：翻页一开始就把邻页挂上，拖动时右侧（或左侧）不是空壁纸，
                    // 而是目标页的前半截——这才是「翻页」而不是「整块图标平移」。
                    if (turn) {
                        fillCompanion(pageIndex + (swipeDir < 0 ? 1 : -1));
                        grid.setCompanion(pageCompanion);
                    }
                    // 首页右滑：整页跟手（含透明度），不再只动图标格。
                    pageFullDrag = pageDragging && !turn && swipeDir > 0;
                    // 首页右滑退出走组件位移动画（m46，与负一屏同款）；先掐断入场补间，标记跟手态。
                    if (pageMotion != null) pageMotion.cancel();
                    if (pageFullDrag) appExitTracking = true;
                    MotionEvent cancel = MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                if (edgeDragging) {
                    if (swipeBlocked) {
                        edgeDragging = false;
                        swipeConsumed = true;
                        recyclePageVelocity();
                        finishEdge();
                    } else {
                        float density = edgeDensity();
                        float pull = PageMotionPolicy.edgePull(Math.abs(dx), density);
                        grid.setPageOffset(-pull);
                        if (edgeGlow != null) edgeGlow.setAlpha(Math.round(255
                                * PageMotionPolicy.edgeGlow(Math.abs(dx), density)));
                    }
                    return true;
                }
                if (pageDragging) {
                    if (swipeBlocked) {
                        pageDragging = false;
                        swipeConsumed = true;
                        recyclePageVelocity();
                        if (pageFullDrag) {
                            animateAppExitBack();
                        } else {
                            settlePage(0f);
                        }
                    } else if (pageFullDrag) {
                        /*
                         * m46：首页右滑退出——整组组件随手同向位移 + 变淡，与负一屏
                         * （GardenActivity.onDrag）同一套数值：位移 dx*0.55、透明度
                         * 按 |dx|/(w*0.35) 最多掉到 0.15。壁纸层（wallpaperPage）
                         * 不参与任何变换，视觉连续。
                         *
                         * 不做缩放：形变会让「移动」和「变小」混在一起，位移才是
                         * 用户要的那件事。
                         */
                        applyAppExitDrag(dx, motionRoot == null ? 0 : motionRoot.getWidth());
                    } else {
                        grid.setPageOffset(PageMotionPolicy.clamp(ev.getRawX() - pageDnX,
                                Math.max(1, grid.getWidth())));
                    }
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                if (swipeConsumed) {
                    swipeConsumed = false;
                    recyclePageVelocity();
                    if (edgeGlow != null) edgeGlow.setAlpha(0);
                    return true;
                }
                if (edgeDragging) {
                    recyclePageVelocity();
                    finishEdge();
                    return true;
                }
                if (!pageDragging) {
                    recyclePageVelocity();
                    break;
                }
                float dx = ev.getRawX() - swipeDnX;
                float pageDx = ev.getRawX() - pageDnX;
                float vx = 0;
                if (pageVelocity != null) {
                    pageVelocity.addMovement(ev);
                    pageVelocity.computeCurrentVelocity(1000, pageMaxVelocity);
                    vx = pageVelocity.getXVelocity();
                }
                recyclePageVelocity();
                pageDragging = false;
                // m105：两个宽度口径分开。退出阈值沿用整屏（壁纸层），
                // 翻页落位必须用图标格自身宽度（少左右 padding），否则收尾
                // 会越过邻页落位点、done 归零时反向跳一下（过量位移后回弹）。
                float screenWidth = pageContent == null ? 0 : pageContent.getWidth();
                if (screenWidth <= 0) screenWidth = getResources().getDisplayMetrics().widthPixels;
                float gridWidth = grid == null ? 0 : grid.getWidth();
                if (gridWidth <= 0) gridWidth = screenWidth;
                if (!swipeBlocked && !Sheet.isShowing()
                        && PageMotionPolicy.shouldDismiss(pageTurning ? pageDx : dx, vx,
                        screenWidth, edgeDensity())) {
                    if (pageTurning) {
                        /*
                         * m92 连续翻页：偏移滑到 ±整屏，终点那一帧邻页正好落在 0 位，
                         * 此刻换数据并清零偏移 —— 新旧两页在画面上完全重合，没有空白段。
                         * 起点/方向都由手势决定，不再有「从反方向淡入」。
                         */
                        final int dir = swipeDir;
                        final int target = pageIndex + (dir < 0 ? 1 : -1);
                        animatePageOffset(PageMotionPolicy.pageTurnTarget(gridWidth, dir),
                                vx / 1000f, new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                pageIndex = target;
                                // m96：换数据 + 摘邻页合成一次 measure（原先是两次）。
                                applyPage();
                                pageCompanion.clear();
                            }
                        });
                    } else {
                        // m46：首页右滑退出 = 组件位移动画（照搬负一屏），
                        // 从当前跟手位置继续向右滑出 150ms，壁纸连续；图标格从未位移，无需回位。
                        closing = true;
                        animateAppExitOut(this::finishAfterFade);
                    }
                } else if (pageFullDrag) {
                    animateAppExitBack();
                } else {
                    settlePage(vx / 1000f);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                boolean owned = pageDragging || swipeConsumed || edgeDragging;
                pageDragging = false;
                pageFullDrag = false;
                swipeConsumed = false;
                recyclePageVelocity();
                if (owned) {
                    finishEdge();
                    return true;
                }
                break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void recyclePageVelocity() {
        if (pageVelocity == null) return;
        pageVelocity.recycle();
        pageVelocity = null;
    }

    @Override
    public void onBackPressed() {
        // 抽屉里的浮层（应用长按菜单）要先吃掉返回，否则一按就把抽屉关了
        if (cn.aomcarfiled.ui.Sheet.dismissTop()) return;
        super.onBackPressed();
    }

    /** 按钮与系统返回向下退出；横扫则由手势按自身方向退出。 */
    @Override public void finish() {
        if (closing || isFinishing()) return;
        closing = true;
        pageDragging = false;
        swipeConsumed = false;
        edgeDragging = false;
        if (edgeGlow != null) edgeGlow.setAlpha(0);
        recyclePageVelocity();
        if (pageContent == null || !pageContent.isAttachedToWindow()) {
            finishAfterFade();
            return;
        }
        // m46：系统返回/物理键退出也走同一段向右滑出淡隐，与手势退出同一套视觉。
        animateAppExitOut(this::finishAfterFade);
    }

    /**
     * 首页右滑退出跟手：**只做位移 + 淡出，不缩放**。
     *
     * 数值全部照搬负一屏（GardenActivity.onDrag）：p = |dx| / (w*0.35)，
     * 位移系数 0.55、透明度按 1-0.85p 封顶。区别只在方向——负一屏左滑退出
     * 组件往左让（dx 为负、同号跟随），应用页右滑退出就同号向右让。
     */
    private void applyAppExitDrag(float dx, float w) {
        if (motionRoot == null || w <= 0f) return;
        cancelExitAnimator();               // 手指接管，先掐断回弹/滑出补间
        float p = Math.min(1f, Math.abs(dx) / (w * APP_OUT_DRAG_SPAN));
        appExitDragX = dx * APP_OUT_DRAG_RATIO;
        applyAppExitOffset(appExitDragX, 1f - APP_OUT_ALPHA_MAX * p);
    }

    /**
     * 组件位移落值：translationX + alpha 两条属性，scale 恒 1。
     * 缩放相关的残留（m40~m45 的形变、翻页/入场的残留位移）在这里一并复位，
     * 避免上一批的 0.78 留在 View 上影响这次位移的读感。
     */
    private void applyAppExitOffset(float tx, float alpha) {
        if (motionRoot == null) return;
        motionRoot.setScaleX(1f);
        motionRoot.setScaleY(1f);
        motionRoot.setTranslationY(0f);
        motionRoot.setTranslationX(tx);
        motionRoot.setAlpha(alpha < 0f ? 0f : alpha > 1f ? 1f : alpha);
    }

    /**
     * 退出终点：屏幕右侧外一个身位（+320dp）。
     * 负一屏的 rowOutX() 是 -320dp，因为它是左滑退出；应用页右滑退出取同值反向，
     * 两页退出的行程长度、时长、曲线保持一致。
     */
    private float appOutX() { return Ui.dp(this, APP_OUT_SLIDE_DP); }

    /** 打断退出补间：cancel 会连带丢掉 endAction，收尾由 finishAfterFade 幂等 + onStop 兜底。 */
    private void cancelExitAnimator() {
        if (motionRoot == null) return;
        motionRoot.animate().withEndAction(null).cancel();
    }

    /** 未达触发阈值松手 / 手势转向：从当前位置滑回原位并回显（负一屏 settleBottomRow 口径）。 */
    private void animateAppExitBack() {
        appExitTracking = false;
        appExitDragX = 0f;
        if (motionRoot == null) return;
        cancelExitAnimator();
        motionRoot.setScaleX(1f);
        motionRoot.setScaleY(1f);
        motionRoot.animate().translationX(0f).alpha(1f)
                .setDuration(APP_BACK_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
    }

    /**
     * 退出：从当前跟手位置继续向右滑出到 +320dp 并淡成 0，然后结束页面。
     *
     * 与负一屏 animateBottomRow(rowOutX(), 0f, ROW_OUT_MS, finishNow) 同一套：
     * ViewPropertyAnimator 直接补 translationX/alpha，150ms、Decelerate(1.5)。
     * 不再按「剩余进度」拉伸时长——拖得远的和拖得近的都在这 150ms 里收干净。
     */
    private void animateAppExitOut(Runnable done) {
        appExitTracking = false;
        if (pageMotion != null) pageMotion.cancel();   // 终止入场补间（若有）
        if (motionRoot == null || isFinishing() || isDestroyed()) {
            if (done != null) done.run();
            return;
        }
        cancelExitAnimator();
        // 起点是当前 translationX（跟手过的就从那儿继续），只用复位形变与纵向位移。
        motionRoot.setScaleX(1f);
        motionRoot.setScaleY(1f);
        motionRoot.setTranslationY(0f);
        android.view.ViewPropertyAnimator a = motionRoot.animate()
                .translationX(appOutX()).alpha(0f)
                .setDuration(APP_OUT_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        if (done != null) a.withEndAction(done);
        a.start();
    }

    private void finishAfterFade() {
        if (exitFinished) return;
        exitFinished = true;
        if (pageMotion != null) pageMotion.cancel();
        cancelPageSlide();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        /*
         * m448：从负一屏进来的这条路径，退出要固定回桌面。
         *
         * 用 `FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP` 而不是裸 finish：
         * HomeActivity 是 singleTask，这两个 flag 会把负一屏从它上面清掉、
         * 直接复用已有实例（走 onNewIntent），不会再压一份桌面进栈。
         *
         * 为什么放在 super.finish() **之前**：先起桌面，再 finish 自己，
         * 保证栈顶始终有 Activity，不会出现"应用页消失但桌面还没起来"的白帧。
         */
        if (toHomeOnExit) {
            try {
                Intent home = new Intent(this, HomeActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                /*
                 * m448：这条路径复用已有桌面实例、走 onNewIntent 而非 onResume，
                 * 不显式要求的话桌面直接闪现、没有回场缩放。标记只在这里打。
                 */
                home.putExtra(HomeActivity.EXTRA_REENTER_ANIM, true);
                /*
                 * m450：把来源方向原样交给桌面 —— 桌面据此选**位移的轴**。
                 * 只做传递，不在这一层改任何位移量：轴与量都在
                 * ChromeExitDirection.reenterXPx/reenterYPx 里定，一处口径。
                 */
                home.putExtra(HomeActivity.EXTRA_REENTER_DIR, reenterDir);
                startActivity(home);
            } catch (Throwable t) {
                // 起不来就退回普通 finish，至少别把用户卡在应用页
            }
        }
        super.finish();
        overridePendingTransition(0, 0);
    }

    /**
     * m694：设置页点「返回桌面」时调用——静默结束当前应用页（无退出动画、不主动拉桌面），
     * 让上层设置页渐隐透出的直接是桌面而不是应用页。只结束存活的当前实例，没有则什么都不做。
     */
    public static void dismissForHome() {
        java.lang.ref.WeakReference<AppDrawerActivity> ref = sAlive;
        AppDrawerActivity act = ref == null ? null : ref.get();
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        act.finishSilently();
    }

    /**
     * m695：打开设置的同时静默销毁本页。
     * 先起设置再结束自己，避免结束瞬间露出下层；本页无退场动画、overridePendingTransition(0,0)，
     * 设置页内容层照常滑入，其下直接是 Home，不再经过应用页。
     */
    private void openSettingsAndClose() {
        /*
         * m697：选择应用（pickMode）时**不能**销毁本页。
         *
         * 顶栏那颗钮在选择模式下仍是「桌面设置」，点它只该叠一层设置页、退回来选择器还在。
         * m695 一律销毁，宿主 onActivityResult 收到的是取消 —— 用户前面挑的步骤白做，
         * 且 5 个非关联选择入口（Dock/底栏/负一屏底栏/时间卡应用位）都会踩到。
         */
        if (pickMode) {
            SettingsActivity.open(this);
            return;
        }
        SettingsActivity.open(this);
        finishSilently();
    }

    /** m694：不走 animateAppExitOut / toHomeOnExit 的直接结束（回桌面由调用方负责）。 */
    private void finishSilently() {
        if (closing && exitFinished) return;
        closing = true;
        exitFinished = true;
        if (pageMotion != null) pageMotion.cancel();
        cancelExitAnimator();
        cancelPageSlide();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onDestroy() {
        java.lang.ref.WeakReference<AppDrawerActivity> ref = sAlive;
        if (ref != null && ref.get() == this) sAlive = null;
        if (packageReceiver != null) {
            try { unregisterReceiver(packageReceiver); } catch (Throwable ignored) {}
            packageReceiver = null;
        }
        // m233：壁纸归桌面层所有，本页无控制器可销毁
        recyclePageVelocity();
        cancelExitAnimator();            // 退出补间持有 motionRoot，别让它在销毁后继续回调
        if (pageMotion != null) pageMotion.cancel();
        cancelPageSlide();
        if (pageContent != null) pageContent.animate().withEndAction(null).cancel();
        super.onDestroy();
    }

    @Override protected void onStop() {
        super.onStop();
        if (closing && !exitFinished) finishAfterFade();
        else if (pageDragging || swipeConsumed || edgeDragging) {
            pageDragging = false;
            swipeConsumed = false;
            recyclePageVelocity();
            finishEdge();
        }
    }

    @Override
    public void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_ICON) {
            String pkg = iconPkg;
            iconPkg = null;
            if (pkg == null) return;
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            if (AppIcons.importFromUri(this, pkg, data.getData())) {
                reloadApps();
                android.widget.Toast.makeText(this, "图标已替换",
                        android.widget.Toast.LENGTH_SHORT).show();
            } else {
                android.widget.Toast.makeText(this, "图片读取失败",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (req == REQ_UNINSTALL) {
            // ROM的结果码和实际删除并不总一致，本页保持打开并刷新当前分类。
            completeUninstall();
        }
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
