package cn.aomcarfiled.dock;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.MusicStripPolicy;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.garden.GardenTone;
import cn.aomcarfiled.widget.MediaIconCache;
import cn.aomcarfiled.widget.TransportGlyph;
import cn.aomcarfiled.ui.Ticker;
import cn.aomcarfiled.ui.Ui;

/**
 * Dock 栏。底部 / 左侧 / 右侧 / 隐藏，四个方位。
 *
 * 中间四项用隐式 Intent 解析（拨号/短信/浏览器/设置），不写死包名 ——
 * 车机上拨号、浏览器经常被替换成厂商自己的，写死就会点出"应用未安装"。
 *
 * 栏里铺满用户设定的格数（默认 4，设置里可调 3~6）。放不满的格子画虚线「+」，
 * 点它就是挑一个应用填进那个空格 —— 「+」不是一格额外按钮，是"这里还空着"的占位，
 * 满员时不出现。进「全部应用」不在这条栏里：它是栏外面那个圆钮
 * （见 {@code HomeActivity#applyDot}）—— 参考图就是这么分的，栏装"常用的几个"，
 * 圆钮装"全部"，两者各占一个视觉层级。
 *
 * 四个方位不是为了凑功能：车机横屏 1280×720 上，底栏要吃掉 70dp，留给组件
 * 的高度只剩 600 出头，媒体卡和歌词卡都会被压扁；换到侧边立刻多出这 70dp。
 * 原桌面把它做成可选项，正是同一个原因。
 *
 * 尺寸口径全部来自 {@link DockMetrics}，本类不自己存数字：设置页的换布局预览
 * 要按同样的厚度扣宽度，面板要给用户看"图标 52dp · 栏厚 70dp"。一份数字三个
 * 用处，写三遍就必然有一处落后。
 */
public class DockView extends View implements Ticker.Listener {

    // 尺寸口径见 DockMetrics：厚度、图标、缝隙、两端留白都从那边取。

    private static final int GLYPH_NONE = 0;
    private static final int GLYPH_SETTINGS = 2;
    /** 虚线圆 + 号：空格占位（点一下挑应用填进来）。不是应用。 */
    private static final int GLYPH_PLUS = 3;
    /** m148：九点钮 glyph（竖屏布局把应用页入口收进底栏首格）。 */
    private static final int GLYPH_GRID = 4;

    /**
     * 长按 Dock 栏里的图标。
     *
     * 只对"真的落在配置里的那一格"回调：dockIndex 是它在 {@link Prefs#dock} 列表里的
     * 下标，key 是落盘键（内置项是 __dial 这类，应用是包名）。兜底补位进来的应用
     * （配置不足 4 格时自动填的）dockIndex = -1，长按没有可改的对象，就不回调 ——
     * 让用户去改一个"本来就不在配置里"的格子，改完还不知道存到哪，比不改更糟。
     */
    public interface Callback {
        void onItemLongPress(int dockIndex, String key, String label);

        /** 点了虚线「+」：宿主去开应用选择页，选中的应用填进那个空格。 */
        void onAdd();
    }

    private static final class Item {
        Drawable icon;
        String label;
        Runnable action;
        int glyph = GLYPH_NONE;
        /** 落盘键；null = 不落盘的项（虚线「+」、兜底补位）。 */
        String key;
        /** 在 Prefs.dock 里的下标；-1 = 不落盘。 */
        int dockIndex = -1;
    }

    private final List<Item> items = new ArrayList<>();
    private final Paint pPlate;
    private final Paint pPlateEdge;
    private final Paint pCapsule;
    private final Paint pCapsuleEdge;
    private final Paint pTime;
    private final Paint pPlus;
    private final Paint pLine;
    private final Paint pHi;
    /** 设置齿轮描边笔（2026-11-18 性能：原先 drawGearGlyph 每帧 new，唯一例外，提为字段复用）。 */
    private final Paint pGear;
    /** m148：九点钮 glyph 的实心圆点画笔（见 drawGridGlyph）。 */
    private final Paint pDots;
    /** m152：底栏音乐区三键画笔（图标主题色 + 按下淡底）。 */
    private final Paint pMusicIcon;
    private final Paint pMusicFill;
    private final android.graphics.Path musicPath = new android.graphics.Path();
    /** m152：音乐区播放/暂停图标随媒体会话状态翻面。 */
    private final MediaBridge.Listener mediaListener = new MediaBridge.Listener() {
        @Override public void onMediaChanged(MediaBridge.State s) {
            playing = s.playing;
            invalidate();
        }
    };
    private boolean playing;
    /** m155：歌名文字画笔（onDraw 零分配，构造期创建）。 */
    private final Paint pMusicTitle = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    /** m155：进度线画笔（track 暗色 / fill 主题色）。 */
    private final Paint pProgTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pProgFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** m159：封面缩略图画笔——有封面时承载 BitmapShader，无封面时画灰底圆角。 */
    private final Paint pArt = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** m159：无封面时的音符占位字形。 */
    private final Paint pArtGlyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** m159：封面矩形复用，onDraw 零分配。 */
    private final android.graphics.RectF artRect = new android.graphics.RectF();
    /** m152：竖屏布局（Dock 贴底）底栏右端音乐区开关（见 setMusicZone）。 */
    private boolean musicZone;
    /** m152：音乐区按下的键（0/1/2 对齐 MediaBridge.PREV/TOGGLE/NEXT；-1 无）。 */
    private int pressedMusic = -1;
    /** 胶囊矩形 / 虚线圆路径：每帧复用，避免在 onDraw 里分配（2G 车机的老账）。 */
    private final android.graphics.RectF capRect = new android.graphics.RectF();
    /** 栏底片（可绘制 + 可命中的区域）。底栏是缩进后的悬浮条，侧栏贴满整宽。 */
    private final android.graphics.RectF plate = new android.graphics.RectF();
    private final android.graphics.Path plusPath = new android.graphics.Path();
    private android.graphics.DashPathEffect plusDash;
    private int pressed = -1;

    private Callback callback;

    public void setCallback(Callback cb) {
        callback = cb;
    }

    /** 长按已经成立过一次：UP 时不能再当成点击去启动应用。 */
    private boolean longFired;
    /** 长按计时器。手指一动就撤掉，避免"想划一下 Dock 栏"结果弹出菜单。 */
    private final Runnable longTask = new Runnable() {
        @Override
        public void run() {
            if (longFired || pressed < 0 || pressed >= items.size()) return;
            Item it = items.get(pressed);
            if (it.dockIndex < 0 || callback == null) return;
            longFired = true;
            pressed = -1;
            invalidate();
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            callback.onItemLongPress(it.dockIndex, it.key, it.label);
        }
    };

    /** 竖排（Dock 栏在左侧/右侧）。默认横排（在底部）。 */
    private boolean vertical;
    /** 栏厚档位（DockMetrics.GEARS 下标，2026-11-12 从布尔窄/标准升级）。 */
    private int gear = cn.aomcarfiled.dock.DockMetrics.GEAR_STD;
    /** m148：竖屏布局（Dock 贴底）把九点钮收进底栏首格——见 build 与 setLeadGrid。 */
    private boolean leadGrid;

    /** 虚线「+」的动作：交给宿主开选择页（栏自己起不了 Activity 结果回传）。 */
    private final Runnable addItemAction = new Runnable() {
        @Override
        public void run() {
            if (callback != null) callback.onAdd();
        }
    };

    public DockView(Context c) {
        super(c);
        /*
         * m343：登记 Context，Dock 底栏音乐区的三键才能用上 vector 图标。
         * 理由同 GardenMusicCard —— 绘制时机不保证晚于桌面音乐卡，
         * 多处 attach 幂等（都归一成 Application Context）。
         */
        MediaIconCache.attach(c);
        /*
         * 自绘图标（设置齿轮）的底板。
         *
         * 系统应用图标几乎都自带一层白/彩色圆角底，而齿轮是裸线条 ——
         * 混排在同一列里，前者的视觉重量是后者的两三倍，看起来像"这一格没装上
         * 图标"。补一块同尺寸的浅色圆角底，重量就对齐了；不描边的话在纯黑背景上
         * 只有一层 8% 白，边界会虚。
         */
        pPlate = new Paint(Paint.ANTI_ALIAS_FLAG);
        pPlate.setColor(Ui.alpha(Ui.TEXT, 0.08f));
        pPlateEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        pPlateEdge.setStyle(Paint.Style.STROKE);
        pPlateEdge.setColor(Ui.alpha(Ui.TEXT, 0.12f));

        /*
         * 栏的底片（2026-11-04 三改：与组件卡片同一套材质）。
         *
         * 原来是「白 3.5% 填充 + 白 10% 描边」的浅色玻璃，压在山景壁纸上看
         * 只是一圈淡淡的白边，而旁边的组件卡是 Ui.CARD 深色底 —— 同一屏里
         * 两种材质，Dock 像是"没铺底板的一列图标"。
         *
         * 现在直接取组件卡的配方：底色 Ui.CARD、描边 Ui.EDGE，透明度跟随
         * 设置里的「组件透明度」（WidgetHost 是对整卡 setAlpha，等价于把
         * 填充与描边一起按同一比例透出来，这里照做）。
         */
        pCapsule = new Paint(Paint.ANTI_ALIAS_FLAG);
        pCapsuleEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        pCapsuleEdge.setStyle(Paint.Style.STROKE);
        applyPlateAlpha(Prefs.widgetAlpha(c));

        pTime = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTime.setColor(Ui.TEXT);
        pTime.setTextAlign(Paint.Align.CENTER);
        pTime.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);

        pPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
        pPlus.setStyle(Paint.Style.STROKE);
        pPlus.setStrokeCap(Paint.Cap.ROUND);
        pPlus.setColor(Ui.alpha(Ui.TEXT, 0.34f));

        pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        pLine.setColor(Ui.alpha(Ui.TEXT, 0.18f));

        pHi = new Paint(Paint.ANTI_ALIAS_FLAG);
        pHi.setColor(Ui.alpha(Ui.TEXT, 0.05f));

        pGear = new Paint(Paint.ANTI_ALIAS_FLAG);
        pGear.setColor(Ui.TEXT_DIM);
        pGear.setStyle(Paint.Style.STROKE);
        pDots = new Paint(Paint.ANTI_ALIAS_FLAG);
        pDots.setColor(Ui.TEXT_DIM);
        pDots.setStyle(Paint.Style.FILL);
        pMusicIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
        pMusicIcon.setStyle(Paint.Style.FILL);
        pMusicFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        pMusicFill.setStyle(Paint.Style.FILL);
        pMusicTitle.setTextAlign(Paint.Align.LEFT);
        pProgTrack.setStyle(Paint.Style.FILL);
        pProgFill.setStyle(Paint.Style.FILL);
        pGear.setStrokeCap(Paint.Cap.ROUND);
        // m159：音符占位字形居中，字号随封面边长在绘制时设定。
        // 用户要求封面位不透明——占位音符用实心 TEXT，不再压 α。
        pArtGlyph.setColor(Ui.TEXT);
        pArtGlyph.setTextAlign(Paint.Align.CENTER);

        gear = Prefs.dockGear(c);
    }

    /** 上次落到底片上的透明度（0~100），变了才重设颜色。 */
    private int plateAlpha = -1;

    /**
     * 底片配色跟随组件卡：Ui.CARD 打底 + Ui.EDGE 描边，整体按 alpha 透出。
     *
     * 与 {@code HomeActivity#styleAlphaFor} 同口径（0–100%范围防呆），这样用户在
     * 设置里拉"组件透明度"时，Dock 和卡片是一起变的，不会有"卡淡了栏还实"。
     */
    private void applyPlateAlpha(int pct) {
        if (pct == plateAlpha) return;
        plateAlpha = pct;
        float a = Math.max(0f, Math.min(1f, pct / 100f));
        pCapsule.setColor(Ui.alpha(Ui.CARD, a));
        // m203：描边色源改走 GardenTone 并与底片同比例透出，与负一屏和主页卡片统一。
        // 此前是 Ui.EDGE 恒满不透明，画面上出现「栏淡了边还实」。
        pCapsuleEdge.setColor(GardenTone.edge(getContext(), a));
        invalidate();
    }

    /** 竖栏顶部的时间文本，只在值变了才重画。 */
    private String timeText = "";
    private final Paint.FontMetrics headFm = new Paint.FontMetrics();

    /** 竖栏顶部时间区的高度；横栏没有这一段。绘制、命中、平分都用这一个出口。 */
    private float headHeightPx() {
        if (!vertical) return 0;
        return Ui.dpf(getContext(), DockMetrics.headDp(gear));
    }

    /**
     * 栏底片的边界。
     *
     * 侧栏贴满整个 View（栏宽就是它的全部）；底栏左右各缩 10dp、上 4dp、下 6dp ——
     * 上下不对称是因为离屏幕底边要留一口气，否则圆角会被屏幕边缘吃掉，
     * 看着还是"贴着底的一条带子"。
     *
     * 绘制和命中都从这里取：底栏缩进之后，坐标原点不再等于 View 左边，
     * 两处各算一遍必然差那 10dp。
     */
    private void plateBounds(Context c) {
        if (vertical) {
            plate.set(0, 0, getWidth(), getHeight());
        } else {
            plate.set(Ui.dpf(c, 3), Ui.dpf(c, 3),
                    getWidth() - Ui.dpf(c, 3), getHeight() - Ui.dpf(c, 1));
        }
    }

    /** 切换排布方向与栏厚档位。宿主要在换方位/换档后调用，调用后需要重新测量。 */
    public void setVertical(boolean v, int g) {
        if (vertical == v && gear == g) return;
        vertical = v;
        gear = g;
        requestLayout();
        invalidate();
    }

    /** m148：竖屏布局（Dock 贴底）置 true——底栏首格注入九点钮（见 build）。 */
    public void setLeadGrid(boolean b) {
        if (leadGrid == b) return;
        leadGrid = b;
        build();
        invalidate();
    }

    /**
     * Dock 栏的厚度（底栏取高，侧栏取宽），宿主排布时要用。
     *
     * 只是个带 Context 的换算糖；dp 值本身在 {@link DockMetrics}，别人要
     * 直接算宽度（设置页的换布局预览）就去取那边的，不必为了一个静态方法
     * 记住 DockView 这个类。
     */
    public int thicknessPx() {
        return Ui.dp(getContext(), DockMetrics.thickDp(gear));
    }

    private float iconSizePx() {
        return Ui.dpf(getContext(), DockMetrics.iconDp(gear));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        build();
        lastMinute = -1;
        onTick(0);
        Ticker.add(this);
        // m152：音乐区播放/暂停图标随媒体会话状态翻面
        playing = MediaBridge.state().playing;
        MediaBridge.addListener(mediaListener);
    }

    /** 上次算过时间的分钟序号：心跳是 1 秒一次，但栏上只显示到分钟。 */
    private long lastMinute = -1;

    @Override
    public void onTick(long nowElapsed) {
        long m = System.currentTimeMillis() / 60000L;
        if (m == lastMinute) return;
        lastMinute = m;
        /*
         * 用 Calendar 取时分，不用 millis 除算。
         *
         * 除算拿到的是 UTC：中国时区下显示的会是"现在减 8 小时"，而且看着还挺像
         * 一个正常时间，不细看根本发现不了。（顶栏那份时间也是这么写的，一起修了。）
         */
        java.util.Calendar cal = java.util.Calendar.getInstance();
        timeText = String.format(java.util.Locale.US, "%02d:%02d",
                cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));
        if (vertical) invalidate();
    }

    private void build() {
        items.clear();
        Context c = getContext();
        java.util.Set<String> used = new java.util.HashSet<>();

        // 格数由用户在设置里定死（3~6），栏永远铺满这么多格
        int slots = Prefs.dockCount(c);
        List<String> conf = Prefs.dock(c);
        int idx = 0;
        // m148：竖屏布局（Dock 贴底）把九点钮收进底栏首格——浮动圆钮退场，
        // 长按这一格 = 桌面菜单。用户配置里已有 __grid 时不重复注入。
        if (leadGrid && !conf.contains(DockStore.KEY_GRID)) {
            addBuiltin(c, DockStore.KEY_GRID, used, idx);
            idx++;
        }
        for (String key : conf) {
            if (items.size() >= slots) break;   // 配置比格数长（手改过配置）：多出来的不画
            if (DockStore.isBuiltin(key)) {
                addBuiltin(c, key, used, idx);
            } else {
                AppRepository.App a = AppRepository.byPackage(c, key);
                if (a != null && used.add(a.pkg)) {
                    add(a.icon, a.label, launch(a.pkg), a.pkg, idx);
                }
            }
            /*
             * 这一格没解析出来（应用被卸载、或车机上没有拨号/短信）——**留空**，
             * 让位给下面补的虚线「+」。
             *
             * 原来这里是"从应用列表里抓下一个没用过的顶上"。那在"栏有固定格数"
             * 之后变成了害处：用户明明没加过这个应用，它自己出现在栏里，还把唯一的
             * 空格占掉了，于是"+"永远不出现、用户也找不到地方加东西。空格比
             * 一个陌生图标诚实。
             */
            idx++;
        }

        /*
         * 剩下的空格画虚线「+」。
         *
         * 2026-11-03 用户要求"「+」只添加应用"：它不再是一格额外的按钮，而是
         * "这里还空着"的占位 —— 满员时不出现，出现时点它只做一件事：挑一个应用
         * 填进空格。所以格数固定之后，栏里看到几个「+」= 还能加几个应用。
         */
        while (items.size() < slots) {
            Item plus = new Item();
            plus.label = "添加应用";
            plus.glyph = GLYPH_PLUS;
            plus.action = addItemAction;
            items.add(plus);
        }

        /*
         * m255：功能设置按钮（__settings 齿轮，点开本应用设置页）固定到最右格。
         * 原来它在配置里排第几就显示第几，用户挪动应用后设置入口会跟着乱跑。
         * 这里把它挪到 items 末尾——即所有应用格与"+"占位的右边。
         * 只调整"显示顺序"，不动 dockIndex（长按改的是配置下标，必须保持原样），
         * 也不新增格位：配置里没有 __settings 时不显示，保持主页形态不变。
         */
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (DockStore.KEY_SETTINGS.equals(it.key) && i != items.size() - 1) {
                items.remove(i);
                items.add(it);
                break;
            }
        }

        invalidate();
    }

    private void addBuiltin(Context c, String key, java.util.Set<String> used, int idx) {
        AppRepository.App a = null;
        switch (key) {
            case "__dial":
                a = AppRepository.pick(c, Intent.ACTION_DIAL, "tel:");
                break;
            case "__sms":
                a = AppRepository.pick(c, Intent.ACTION_VIEW, "smsto:");
                break;
            case "__browser":
                a = AppRepository.pick(c, Intent.ACTION_VIEW, "http://");
                break;
            case "__grid":
                // m148：九点钮——进应用页（竖屏布局把入口收进底栏首格）。
                addGlyph(c, GLYPH_GRID, "应用", new Runnable() {
                    @Override public void run() {
                        try {
                            Intent i = new Intent(c,
                                    cn.aomcarfiled.AppDrawerActivity.class);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            c.startActivity(i);
                        } catch (Throwable ignore) {
                        }
                    }
                }, key, idx);
                return;
            case "__settings":
                // 指向本应用自己的设置页，不是系统设置。
                // 原来这里解析 com.android.settings：那是系统的，用户进去找不到
                // "返回键怎么开"，而且部分车机 ROM 上根本没有这个包。
                addGlyph(c, GLYPH_SETTINGS, "设置", new Runnable() {
                    @Override
                    public void run() {
                        try {
                            cn.aomcarfiled.SettingsActivity.open(c);
                        } catch (Throwable ignore) {
                        }
                    }
                }, key, idx);
                return;
            default:
                break;
        }
        if (a != null && used.add(a.pkg)) {
            // 内置项解析到的是具体应用，但落盘键始终是 __dial 这类 ——
            // 用户换掉手机上的拨号应用后，这一格应该跟着新应用走，而不是钉死旧包名
            add(a.icon, a.label, launch(a.pkg), key, idx);
        }
    }

    private void addGlyph(Context c, int glyph, String label, Runnable action,
                          String key, int dockIndex) {
        Item it = new Item();
        it.glyph = glyph;
        it.label = label;
        it.action = action;
        it.key = key;
        it.dockIndex = dockIndex;
        items.add(it);
    }

    private void add(Drawable icon, String label, Runnable action, String key, int dockIndex) {
        Item it = new Item();
        it.icon = icon;
        it.label = label;
        it.action = action;
        it.key = key;
        it.dockIndex = dockIndex;
        items.add(it);
    }

    private Runnable launch(final String pkg) {
        return new Runnable() {
            @Override
            public void run() {
                AppRepository.launchPackage(getContext(), pkg);
            }
        };
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int thick = thicknessPx();
        int w, h;
        if (vertical) {
            // 竖栏：宽度固定为厚度，高度交给父容器（fill 时就是可用高度的全部）
            w = thick;
            h = MeasureSpec.getSize(hSpec);
            if (MeasureSpec.getMode(hSpec) != MeasureSpec.EXACTLY
                    && MeasureSpec.getMode(hSpec) != MeasureSpec.AT_MOST) {
                h = thick;
            }
        } else {
            w = MeasureSpec.getSize(wSpec);
            h = thick;
            if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
                h = MeasureSpec.getSize(hSpec);
            }
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (getWidth() == 0 || items.isEmpty()) return;
        Context c = getContext();
        // 设置页改完透明度回来，栏要跟着卡一起变（读一次 int，绘制才发生，不是每帧）
        applyPlateAlpha(Prefs.widgetAlpha(c));

        int n = items.size();
        float iconSize = iconSizePx();
        float headH = headHeightPx();
        plateBounds(c);

        /*
         * 栏底片：四个方位同一片圆角。（2026-11-03 用户要求"圆角和全局统一"）
         *
         * 侧栏原来用的是"半径 = 半宽"的完整胶囊（70dp 宽 → 35dp 圆角），而桌面上
         * 的卡片、弹层、组件底板全是 20dp 方角 —— 一片方角里立着一根两头半圆的柱子，
         * 一眼就出戏。现在统一取 {@link Ui#RADIUS_DP}。
         *
         * 底栏原来根本不画底片，只有一条 1px 的分隔线贴着屏幕边（圆角贴边等于没有
         * 圆角）。改成左右各留 10dp、离屏底 6dp 的悬浮条，圆角才立得住 —— 代价是
         * 少了 20dp 的可用宽度，换来的是一片"浮在桌面上的栏"。
         *
         * 颜色/透明度与组件卡完全同源（见 applyPlateAlpha）：同一屏里只有一种材质，
         * 用户说"dock 配色跟组件不一致"就是在说这里以前是浅色玻璃、卡是深色底。
         */
        float radius = Ui.dpf(c, Ui.RADIUS_DP);
        float in = Math.max(1f, Ui.dpf(c, 0.5f));
        capRect.set(plate.left + in, plate.top + in, plate.right - in, plate.bottom - in);
        cv.drawRoundRect(capRect, radius, radius, pCapsule);
        pCapsuleEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
        cv.drawRoundRect(capRect, radius, radius, pCapsuleEdge);
        if (vertical) drawHead(cv, c);

        /*
         * 沿 Dock 栏的长边平分，但要先扣掉两端的起止留白和顶部的时间区。
         *
         * 不留白时首项图标直接贴住上沿、末项压住下沿，看起来像被切掉了一半。
         * 侧栏尤其明显，因为车机的可视高度本来就只有 400 出头。
         *
         * 现在格数是固定的（Prefs.dockCount），所以这条平分线只跟用户设的格数有关，
         * 不跟"栏里放了几个应用"有关：加一个应用不会让全栏图标重新缩放一遍。
         */
        float runLen = vertical ? plate.height() - headH : plate.width();
        float runPad = Ui.dpf(c, DockMetrics.RUN_PAD);
        float itemExtent = Math.max(1f, (runLen - runPad * 2) / n);

        /*
         * 2026-11-03 用户要求去掉应用名：格内只摆图标、在格内居中。
         * 车机离屏 60cm，dock 图标一眼认出的是形状不是 11sp 的小字；
         * 名字撤掉后每格更清爽，长名字（"嘟嘟桌面PRO-哈弗"）也不再溢出。
         * Item.label 保留 —— 长按菜单、无障碍还要用。
         */
        float contentH = iconSize;

        // 底栏的可用高度是底片高度（悬浮条上下各留了边），不是整个 View 高度
        float avail = vertical ? itemExtent : plate.height();

        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            // 横栏（底栏）：固定格距 + 整组居中（A1）；竖栏维持平分并横向居中于栏

            /*
             * 竖栏里每个应用的高度可能比图标还高（5 个应用塞进 400dp，
             * 每个 80dp），也可能更矮（塞进 300dp 就只有 60dp）。
             * 前者要居中留白，后者必须把图标压小 —— 否则图标会溢出到相邻格子里。
             */
            /*
             * 每格里给图标留的上下气 8dp。
             *
             * 竖栏五格、每格约 50dp 时：留 10dp 会把 52 的图标压到 42 以下，留 6dp
             * 图标能到 44 但相邻两格只隔 6dp，四个图标看着像一列粘在一起的色块。
             * 8dp 是这两头之间的和解 —— 图标 42dp（正好是参考图"占栏宽六成"的口径），
             * 相邻格之间留 8dp，看得出是四格。
             */
            float fit = Math.min(1f, (avail - Ui.dpf(c, 4)) / Math.max(1f, contentH));
            float drawnIcon = iconSize * fit;

            float cx = vertical ? getWidth() / 2f : itemCenterX(c, i);
            float top = vertical
                    ? (plate.top + headH + runPad + i * itemExtent + (itemExtent - drawnIcon) / 2f)
                    : (plate.top + (plate.height() - drawnIcon) / 2f);

            if (i == pressed) {
                float r = drawnIcon * 0.9f;
                cv.drawRoundRect(cx - r, top - Ui.dpf(c, 6),
                        cx + r, top + drawnIcon + Ui.dpf(c, 6), Ui.dpf(c, 14), Ui.dpf(c, 14), pHi);
            }

            float icy = top + drawnIcon / 2f;
            if (it.glyph == GLYPH_PLUS) {
                // 虚线圆圈 + 号：不铺底板，这一格本来就该"看得见底"
                drawPlusGlyph(cv, cx, icy, drawnIcon);
            } else if (it.glyph != GLYPH_NONE) {
                // 自绘图标补一块同尺寸底板：和旁边带白底的应用图标视觉等重
                float rr = drawnIcon * 0.30f;
                cv.drawRoundRect(cx - drawnIcon / 2f, top, cx + drawnIcon / 2f, top + drawnIcon,
                        rr, rr, pPlate);
                pPlateEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
                cv.drawRoundRect(cx - drawnIcon / 2f, top, cx + drawnIcon / 2f, top + drawnIcon,
                        rr, rr, pPlateEdge);
                if (it.glyph == GLYPH_SETTINGS) {
                    drawGearGlyph(cv, cx, icy, drawnIcon * 0.85f);
                } else if (it.glyph == GLYPH_GRID) {
                    // m148：九点钮 glyph——3×3 实心圆点，色与齿轮同源（Ui.TEXT_DIM）
                    drawGridGlyph(cv, cx, icy, drawnIcon * 0.85f);
                }
            } else if (it.icon != null) {
                int l = Math.round(cx - drawnIcon / 2f);
                int t = Math.round(top);
                it.icon.setBounds(l, t, l + Math.round(drawnIcon), t + Math.round(drawnIcon));
                it.icon.draw(cv);
            }
        }

        // m152→m155：底栏右端音乐区——歌名 + 三键 + 进度线，竖屏布局专属。
        if (musicZone && !vertical) {
            float scale = Ui.dpf(c, 1f);
            float keyHalf = MusicStripPolicy.keyHalf((int) plate.height(), scale);
            float zw = MusicStripPolicy.zoneWidth(keyHalf, scale);
            float zl = plate.right - zw;
            float kLeft = MusicStripPolicy.keysLeft(zl, scale);
            float kw = MusicStripPolicy.keysWidth(keyHalf);
            float cy = plate.centerY();
            MediaBridge.State st = MediaBridge.state();

            // 区左缘竖线：与条目区分界
            pLine.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
            cv.drawRect(zl, plate.top + Ui.dpf(c, 6), zl + Ui.dpf(c, 1),
                    plate.bottom - Ui.dpf(c, 6), pLine);

            /*
             * m159 封面缩略图：画在歌名区左段。有会话且有封面时贴圆角位图，
             * 否则画灰底圆角 + 音符占位（与 MediaWidget 空态同一套视觉）。
             * 先画封面再画文字，文字中线按封面右缘重新排，避免盖住封面。
             */
            int zoneH = (int) plate.height();
            float artSide = MusicStripPolicy.artSide(zoneH, scale);
            float artL = MusicStripPolicy.artLeft(zl, scale);
            float artT = cy - artSide / 2f;
            artRect.set(artL, artT, artL + artSide, artT + artSide);
            float artRadius = Math.min(Ui.dpf(c, 8), artSide * 0.22f);
            if (st.available && st.art != null && !st.art.isRecycled()) {
                // pArt 是可复用画笔：先恢复不透明，避免占位态残留的 α 把专辑图洗淡
                pArt.setColor(0xFF000000);
                pArt.setAlpha(255);
                // m385：封面 contain 自适应缩放不裁剪；Dock 要求封面位不透明，
                // 留白垫 CARD_HI 实心底（与占位态同色）
                Ui.drawBitmapRoundFit(cv, st.art, artRect, artRadius, pArt, Ui.CARD_HI);
            } else {
                // 用户要求封面位不透明——实心底 + 实心音符，不再叠 α（透出壁纸会显灰）。
                pArt.setAlpha(255);
                pArt.setColor(Ui.CARD_HI);
                cv.drawRoundRect(artRect, artRadius, artRadius, pArt);
                pArtGlyph.setTextSize(artSide * 0.56f);
                cv.drawText("♫", artRect.centerX(),
                        artRect.centerY() - (pArtGlyph.descent() + pArtGlyph.ascent()) / 2f,
                        pArtGlyph);
            }

            // m155/m754 歌名：封面右侧左对齐（无歌手时垂直居中），无会话显示占位文案。
            float textLeft = MusicStripPolicy.artRight(zl, zoneH, scale)
                    + MusicStripPolicy.ART_GAP_DP * scale;
            float tw = MusicStripPolicy.titleTextWidth(scale);
            if (st.available && st.title.length() > 0) {
                boolean hasArtist = st.artist != null && st.artist.length() > 0;
                pMusicTitle.setColor(Ui.TEXT);
                pMusicTitle.setTextSize(Ui.sp(c, 12.5f));
                String shown = Ui.ellipsize(pMusicTitle, st.title, tw);
                float titleY = hasArtist
                        ? cy - Ui.dpf(c, 3)
                        : cy - (pMusicTitle.descent() + pMusicTitle.ascent()) / 2f;
                cv.drawText(shown, textLeft, titleY, pMusicTitle);
                if (hasArtist) {
                    pMusicTitle.setColor(Ui.TEXT_DIM);
                    pMusicTitle.setTextSize(Ui.sp(c, 10.5f));
                    String artist = Ui.ellipsize(pMusicTitle, st.artist, tw);
                    cv.drawText(artist, textLeft, cy + Ui.dpf(c, 13), pMusicTitle);
                }
            } else {
                pMusicTitle.setColor(Ui.TEXT_DIM);
                pMusicTitle.setTextSize(Ui.sp(c, 11.5f));
                String empty = Ui.ellipsize(pMusicTitle, "未在播放", tw);
                cv.drawText(empty, textLeft,
                        cy - (pMusicTitle.descent() + pMusicTitle.ascent()) / 2f, pMusicTitle);
            }

            // 三键（m754：播放主键对齐桌面音乐卡——实心主题色圆底 + 反色图标）
            float[] xs = MusicStripPolicy.keyX(kLeft, kw);
            for (int action = 0; action < 3; action++) {
                boolean isMiddle = action == MediaBridge.TOGGLE;
                if (isMiddle) {
                    pMusicFill.setColor(st.available ? Ui.ACCENT : Ui.alpha(Ui.TEXT, 0.14f));
                    float btnR = Math.min(keyHalf * 1.05f, zoneH * 0.40f);
                    cv.drawCircle(xs[action], cy, btnR, pMusicFill);
                }
                if (pressedMusic == action) {
                    pMusicFill.setColor(Ui.alpha(Ui.TEXT, 0.18f));
                    cv.drawCircle(xs[action], cy, keyHalf, pMusicFill);
                }
                int skipColor = Ui.nightPalette() ? 0xFFF0F0F0 : 0xFF000000;
                int iconColor = isMiddle
                        ? (st.available ? Ui.onAccent() : Ui.alpha(skipColor, 0.55f))
                        : Ui.alpha(skipColor, st.available ? 1f : 0.55f);
                pMusicIcon.setColor(iconColor);
                drawMusicTransport(cv, action, st.playing, xs[action], cy, keyHalf);
            }

            // m155/m754 进度线：圆角细线贴底片下缘，与胶囊底片更协调。
            if (st.available && st.duration > 0) {
                float progH = Ui.dp(c, MusicStripPolicy.PROG_DP);
                float pr = progH / 2f;
                float inset = Ui.dpf(c, 8);
                float y = plate.bottom - progH - Ui.dpf(c, 3);
                pProgTrack.setColor(Ui.alpha(Ui.ACCENT, 0.18f));
                cv.drawRoundRect(zl + inset, y, plate.right - inset, y + progH, pr, pr, pProgTrack);
                long pos = Math.min(st.duration, Math.max(0L, MediaBridge.nowPosition()));
                float f = pos / (float) st.duration;
                float right = zl + inset + (plate.right - inset - zl - inset) * f;
                pProgFill.setColor(Ui.ACCENT);
                cv.drawRoundRect(zl + inset, y, right, y + progH, pr, pr, pProgFill);
            }
        }

    }

    /**
     * m152：音乐区三键形状——m154 起走 widget.TransportGlyph 共享绘制（与
     * GardenMusicCard 同源），本类只传音乐区几何与画笔。主键放大倍数取
     * MusicStripPolicy.MID_SCALE（1.25，与三键命中几何同源）。
     */
    private void drawMusicTransport(Canvas cv, int action, boolean playing,
                                    float cx, float cy, float keyHalf) {
        float size = keyHalf * 0.42f;
        TransportGlyph.draw(cv, musicPath, action, playing, cx, cy, size,
                MusicStripPolicy.MID_SCALE, Ui.dpf(getContext(), 1f), pMusicIcon);
    }

    /**
     * 竖栏顶部：时间 + 一条短分隔线。
     *
     * 分隔线只有栏宽的四成、居中，和参考图一致 —— 它不是为了"分隔"，是为了让时间
     * 和下面的图标不在同一个视觉格里，否则时间会被读成"第一个应用的名字"。
     */
    private void drawHead(Canvas cv, Context c) {
        float thick = thicknessPx();
        float cx = getWidth() / 2f;

        /*
         * 时间自适应（2026-11-11 真车反馈"时间溢出 Dock 栏"）：定制 ROM 的字体
         * metrics 偏大，固定字号下 ascent 顶出板顶、"17:22" 宽度顶满板宽。
         * 两道钳制——宽度超板内宽、或 ascent 超 6dp 顶距+分隔线以上空间——
         * 都按比例缩字号；模拟器/标准字体下两道都不触发，观感不变。
         */
        float size = Ui.dpf(c, DockMetrics.headTextDp(gear));
        String shown = timeText.isEmpty() ? "00:00" : timeText;
        pTime.setTextSize(size);
        float maxW = thick - Ui.dpf(c, DockMetrics.DIVIDER_INSET_DP * 2);
        float tw = pTime.measureText(shown);
        if (tw > maxW) size *= maxW / tw;
        pTime.getFontMetrics(headFm);
        float ascent = -headFm.ascent;
        float ascentMax = Ui.dpf(c, DockMetrics.dividerDp(gear)) - Ui.dpf(c, 6);
        if (ascent > ascentMax) size *= ascentMax / ascent;
        pTime.setTextSize(size);

        float baseline = plate.top + Math.max(Ui.dpf(c, DockMetrics.timeBaselineDp(gear)),
                Math.min(ascent * (size / Ui.dpf(c, DockMetrics.headTextDp(gear)))
                        + Ui.dpf(c, 4), Ui.dpf(c, DockMetrics.dividerDp(gear))));
        cv.drawText(shown, cx, baseline, pTime);

        float half = Math.max(0f, (plate.width() - Ui.dpf(c, DockMetrics.DIVIDER_INSET_DP * 2)) / 2f);
        float y = plate.top + Ui.dpf(c, DockMetrics.dividerDp(gear));
        cv.drawRect(cx - half, y, cx + half, y + Math.max(1f, Ui.dpf(c, 1)), pLine);
    }

    /** 虚线圆 + 加号。虚线用路径描边实现：drawCircle 上 DashPathEffect 在部分 ROM 上不生效。 */
    private void drawPlusGlyph(Canvas cv, float cx, float cy, float size) {
        if (plusDash == null) {
            // 短划 + 等长间隙，比例照参考图（直径上的虚线约 12 段）
            float dash = Math.max(2.5f, Ui.dpf(getContext(), 4.2f));
            plusDash = new android.graphics.DashPathEffect(new float[]{dash, dash}, 0);
        }
        float r = size * 0.5f;
        plusPath.reset();
        plusPath.addCircle(cx, cy, r, Path.Direction.CW);
        pPlus.setStrokeWidth(Math.max(Ui.dpf(getContext(), 1.2f), size * 0.045f));
        pPlus.setPathEffect(plusDash);
        cv.drawPath(plusPath, pPlus);

        float arm = size * 0.26f;
        plusPath.reset();
        plusPath.moveTo(cx - arm, cy);
        plusPath.lineTo(cx + arm, cy);
        plusPath.moveTo(cx, cy - arm);
        plusPath.lineTo(cx, cy + arm);
        pPlus.setPathEffect(null);
        cv.drawPath(plusPath, pPlus);
    }

    /** 齿轮：外圈 + 内圈 + 六根齿。小尺寸下比画完整齿轮轮廓更清楚。 */
    /** m148：九点钮 glyph——3×3 实心圆点（应用页入口收进底栏首格时用）。 */
    private void drawGridGlyph(Canvas cv, float cx, float cy, float size) {
        float r = size * 0.10f;
        float step = size * 0.30f;
        for (int row = -1; row <= 1; row++) {
            for (int col = -1; col <= 1; col++) {
                cv.drawCircle(cx + col * step, cy + row * step, r, pDots);
            }
        }
    }

    private void drawGearGlyph(Canvas cv, float cx, float cy, float size) {
        // 性能（2026-11-18）：Paint 提为字段 pGear，只按当前尺寸更新线宽，不再每帧 new。
        Paint p = pGear;
        p.setStrokeWidth(Math.max(Ui.dpf(getContext(), 1.4f), size * 0.055f));

        float rOut = size * 0.30f;
        float rIn = size * 0.115f;
        cv.drawCircle(cx, cy, rOut, p);
        cv.drawCircle(cx, cy, rIn, p);
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            cv.drawLine(cx + (float) Math.cos(a) * rOut, cy + (float) Math.sin(a) * rOut,
                    cx + (float) Math.cos(a) * (rOut + size * 0.10f),
                    cy + (float) Math.sin(a) * (rOut + size * 0.10f), p);
        }
    }

    /**
     * 底栏格位几何（A1，2026-11-04）：固定格距 + 整组居中。
     *
     * 整宽平分在 5~6 格时格距 146dp、图标 52dp，相邻空 94dp，一排孤岛。
     * 改为格距 = min(平分格距, DockMetrics.pitchDp)，放不下才回落平分；
     * 整组以底片中线居中，两侧余白对称。
     * 竖栏不用：竖向空间紧（可用 400dp 出头），平分本来就是想要的。
     *
     * 绘制与命中必须同源（教训同 plateBounds：两处各算一遍必然差出 10dp），
     * 所以 onDraw 的 cx 和 hitTest 的序号都从这两个方法取。
     */
    private float itemPitch(Context c) {
        float avail = Math.max(1f, musicRegionRight(c) - musicRegionLeft(c));
        float even = Math.max(1f, avail / items.size());
        return Math.min(even, Ui.dpf(c, DockMetrics.pitchDp(gear)));
    }

    /**
     * 底栏第一格的中心 x —— 绘制（itemCenterX）与命中（hitTest）共用，保证同源。
     *
     * m160 用户「Dock 栏应用按钮和格子要靠近左边」：竖屏底栏（bottom + 音乐区）
     * 原来整组以条目区中线居中，九点钮带格子落在左半区中间、离栏左缘一大段；
     * 现在整组贴条目区左缘，第一格中心 = 左缘 + 半格距。侧栏 / 无音乐区
     * 维持原来的居中口径不动（那两种没有右端音乐区要避让）。
     */
    private float firstItemX(Context c) {
        float pitch = itemPitch(c);
        if (musicZone && !vertical) {
            return musicRegionLeft(c) + pitch / 2f;
        }
        float center = (musicRegionLeft(c) + musicRegionRight(c)) / 2f;
        return center - pitch * (items.size() - 1) / 2f;
    }

    /** 横栏第 i 项的中心 x（固定格距，首格落点见 firstItemX）。 */
    private float itemCenterX(Context c, int i) {
        return firstItemX(c) + itemPitch(c) * i;
    }

    /**
     * m152：条目区右缘。竖屏布局（bottom + musicZone）= 音乐区左缘——条目让出
     * 右端给三键；其余方位条目区铺满整片。
     */
    private float musicRegionRight(Context c) {
        if (musicZone && !vertical) {
            return zoneLeft() - Ui.dpf(c, DockMetrics.RUN_PAD);
        }
        return plate.right - Ui.dpf(c, DockMetrics.RUN_PAD);
    }

    private float musicRegionLeft(Context c) {
        return plate.left + Ui.dpf(c, DockMetrics.RUN_PAD);
    }

    private int hitTest(float x, float y) {
        if (items.isEmpty()) return -1;
        /*
         * 横纵都要出界检查。竖栏曾经只看 y：从栏里向屏幕中间滑动、
         * 在远处松手，y 没变就照常触发出发的那个图标 —— 表现是
         * "想在桌面上划一下，却莫名其妙打开了浏览器"。
         */
        /*
         * 节距必须和 onDraw 用同一套算法（底片长度减掉两端留白再平分），
         * 否则图标会画在 A 处、点击命中 B 处 —— 差的那 14dp 在 5 个应用上
         * 就是"点第四个却打开了第五个"。底栏底片缩进 10dp 之后，起点也要跟着
         * 位移，所以这里从 plateBounds 拿。
         */
        plateBounds(getContext());
        float pad = Ui.dpf(getContext(), DockMetrics.RUN_PAD);
        if (vertical) {
            if (x < 0 || x > getWidth()) return -1;
            float head = headHeightPx();
            float extent = Math.max(1f, (plate.height() - head - pad * 2) / items.size());
            int i = (int) ((y - plate.top - head - pad) / extent);
            return (i >= 0 && i < items.size()) ? i : -1;
        }
        if (y < 0 || y > getHeight()) return -1;
        /*
         * 底栏与绘制同源（itemCenterX/itemPitch）：取最近的格心，超过半格距不算命中。
         * 原来的"平分带宽"命中在整组居中后两端会出现大片死区（画了没得点、点了没画）。
         */
        float pitch = itemPitch(getContext());
        // m160：绘制与命中同源——都从 firstItemX 取首格，不再用 plate.centerX()
        // 另算一遍（竖屏有音乐区时两者差一大截，点左边画着的图标会没反应）。
        float first = firstItemX(getContext());
        int i = Math.round((x - first) / pitch);
        return (i >= 0 && i < items.size()
                && Math.abs(x - (first + pitch * i)) <= pitch * 0.5f) ? i : -1;
    }

    /** 长按判定用的起点与阈值。手指一旦滑开就撤掉计时器。 */
    private float downX, downY;
    private int touchSlop;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (touchSlop <= 0) {
            touchSlop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                longFired = false;
                removeCallbacks(longTask);
                downX = e.getX();
                downY = e.getY();
                plateBounds(getContext());
                pressed = hitTest(e.getX(), e.getY());
                pressedMusic = -1;
                if (pressed >= 0) {
                    postDelayed(longTask, android.view.ViewConfiguration.getLongPressTimeout());
                } else if (musicZone && !vertical) {
                    // m152/m754：音乐区命中（传入相对 plate.top 的 y，修复底片有上边距时的偏移）。
                    pressedMusic = MusicStripPolicy.hit(e.getX(), e.getY() - plate.top,
                            zoneLeft(), zoneWidthPx(), (int) plate.height(), Ui.dpf(getContext(), 1f));
                    if (pressedMusic >= 0) invalidate();
                    return pressedMusic >= 0;
                }
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_MOVE: {
                if (Math.abs(e.getX() - downX) > touchSlop
                        || Math.abs(e.getY() - downY) > touchSlop) {
                    // 在 Dock 栏上划动是在"找图标"，不是要改图标
                    removeCallbacks(longTask);
                }
                if (pressedMusic >= 0) {
                    // m152：音乐区按下后拖动只刷新按压反馈，不跨界触发
                    int mz = MusicStripPolicy.hit(e.getX(), e.getY() - plate.top,
                            zoneLeft(), zoneWidthPx(), (int) plate.height(), Ui.dpf(getContext(), 1f));
                    if (mz != pressedMusic) {
                        pressedMusic = mz;
                        invalidate();
                    }
                    return true;
                }
                int now = hitTest(e.getX(), e.getY());
                if (pressed >= 0 && now != pressed) {
                    pressed = now;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                removeCallbacks(longTask);
                int i = hitTest(e.getX(), e.getY());
                int old = pressed;
                pressed = -1;
                invalidate();
                if (longFired) {
                    // 长按菜单已经弹出来了，这一下松手不能再当成"点开这个应用"
                    longFired = false;
                    return true;
                }
                if (pressedMusic >= 0) {
                    // m152→m155：音乐区松手——三键命中同键走 transportOrLaunch；
                    // 歌名区（HIT_TITLE）拉起音乐应用（MediaWidget.launchMusic 同链）。
                    int pm = pressedMusic;
                    pressedMusic = -1;
                    invalidate();
                    if (MusicStripPolicy.hit(e.getX(), e.getY() - plate.top,
                            zoneLeft(), zoneWidthPx(), (int) plate.height(),
                            Ui.dpf(getContext(), 1f)) == pm) {
                        if (pm == MusicStripPolicy.HIT_TITLE) {
                            cn.aomcarfiled.widget.MediaWidget.launchMusic(getContext());
                        } else {
                            cn.aomcarfiled.widget.MediaWidget.transportOrLaunch(getContext(), pm);
                        }
                    }
                    return true;
                }
                if (i >= 0 && i == old) {
                    Item it = items.get(i);
                    if (it.action != null) it.action.run();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTask);
                longFired = false;
                pressed = -1;
                pressedMusic = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(longTask);
        Ticker.remove(this);
        MediaBridge.removeListener(mediaListener);
        super.onDetachedFromWindow();
    }

    /** m152：竖屏布局（Dock 贴底）置 true——底片右端划出音乐区（三键），条目区相应让宽。 */
    public void setMusicZone(boolean b) {
        if (musicZone == b) return;
        musicZone = b;
        requestLayout();
        invalidate();
    }

    /** m152：音乐区左缘（贴底片右缘）。仅 bottom + musicZone 时有意义。 */
    private float zoneLeft() {
        float sc = Ui.dpf(getContext(), 1f);
        float keyHalf = MusicStripPolicy.keyHalf((int) plate.height(), sc);
        return plate.right - MusicStripPolicy.zoneWidth(keyHalf, sc);
    }

    private float zoneWidthPx() {
        float sc = Ui.dpf(getContext(), 1f);
        return MusicStripPolicy.zoneWidth(
                MusicStripPolicy.keyHalf((int) plate.height(), sc), sc);
    }

    /** 布局变化后重建（比如卸载了应用）。 */
    public void reload() {
        AppRepository.invalidate();
        build();
    }
}
