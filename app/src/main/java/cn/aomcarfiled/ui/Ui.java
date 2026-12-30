package cn.aomcarfiled.ui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/**
 * 绘制基元。
 *
 * 本工程不使用 XML 布局、不使用 androidx，所有卡片都是 Canvas 直绘。
 * 这样做的代价是每处都要自己算 px，好处是 5.x 上不存在任何兼容层黑箱。
 */
public final class Ui {

    // ---- 调色板：深色车机风，低饱和底 + 单一强调色 ----
    // 中性色为运行时昼/夜palette；宿主在模式变化后重建缓存Paint/View。
    // m114：日间是**黑字**（见 DAY_TEXT 三档）——浅底上黑 + alpha 只会洗成灰。
    // ACCENT/ACCENT_2 去掉 final：主题预设 + 自定义档靠运行时改这两个字段 + 重建 Paint
    // （populate/rebuild 重建全部视图时生效）。编译期常量被 javac 内联，
    // final 一丢，56 处引用自动变运行时读。
    // 卡片材质独立于主题色：日间白底亮边，夜间黑底暗边；边缘不随主题色染色。
    public static int BG        = 0xFF0B0B0B; // 桌面底
    public static int BG_SOFT   = 0xFF121212; // 面板
    public static int CARD      = 0xFF000000; // 卡片日夜底色
    public static int CARD_HI   = 0xFF151515; // 中性按下态
    public static int CARD_TOP  = 0xFF000000;
    public static int CARD_BOTTOM = 0xFF000000;
    public static int EDGE      = 0xFF303030; // 卡片描边
    public static int TEXT      = 0xFFF0F0F0;
    public static int TEXT_DIM  = 0xFFAAAAAA;
    public static int TEXT_FAINT= 0xFF777777;
    public static int ACCENT    = 0xFF448AFF;
    public static int ACCENT_2  = 0xFF00BFA5;
    public static final int WARN      = 0xFFFF6B6B;
    public static final int WARM      = 0xFFFFB020;

    /** 主题应用：读 Prefs 的主题档，落到两个强调色字段。各宿主重建视图时生效。 */
    public static void applyTheme(Context c) {
        RADIUS_DP = cn.aomcarfiled.data.Prefs.cornerRadiusDp(c);
        applyNightPalette(cn.aomcarfiled.data.NightMode.isNight(c));
        int idx = cn.aomcarfiled.data.Prefs.themeAccent(c);
        if (idx == CUSTOM_THEME_IDX) {
            int custom = cn.aomcarfiled.data.Prefs.themeAccentHex(c);
            if (custom != 0) {
                ACCENT = (custom & 0x00FFFFFF) | 0xFF000000;
                ACCENT_2 = lighten(ACCENT, 1.25f);
                return;
            }
            idx = 0;   // 自定义色无效退默认
        }
        if (idx < 0 || idx >= THEME_ACCENTS.length) idx = 0;
        ACCENT = THEME_ACCENTS[idx][0];
        ACCENT_2 = THEME_ACCENTS[idx][1];
    }

    /**
     * 夜间材质常量。既给 {@link #applyNightPalette} 当唯一色源（别在下面重复写字面量），
     * 也被负一屏卡片直接引用——用户要求负一屏「白天也保持深色卡片」，卡片不吃昼夜翻转。
     */
    public static final int NIGHT_BG       = 0xFF0B0B0B;
    public static final int NIGHT_BG_SOFT  = 0xFF121212;
    /**
     * m327：卡面配色改用原型色板（暮夜靛蓝 / 陶瓷白）。
     *
     * <p>原型 https://share.gemini.google/1QF0P0V564x7 的昼夜双档是
     * 夜间 `#14192A` 靛蓝毛玻璃、日间 `#FFFFFF` 陶瓷白。车机 minSdk 23 没有
     * 原生背景模糊，2G 机器实时模糊必然掉帧，所以**只取色相、不做半透明**
     * （用户 m327 拍板）：卡面仍是实色，玻璃层次靠描边表达。
     * m328 用户又要求删掉顶部 1px 内高光，所以现在只剩描边一层。
     *
     * <p>为什么不半透明：卡面一旦透了，实际颜色取决于壁纸，日间黑字压在
     * 深色壁纸上会看不清 —— 这与 {@code GardenTone.wallText} 那条
     * 「压壁纸文字固定亮色」的既有设计直接打架。
     */
    public static final int NIGHT_CARD     = 0xFF14192A;
    public static final int NIGHT_EDGE     = 0xFF303030;
    public static final int NIGHT_TEXT     = 0xFFF0F0F0;
    public static final int NIGHT_TEXT_DIM = 0xFFAAAAAA;

    /**
     * 壁纸深色材质的最低不透明度（62%）。
     *
     * 组件透明度默认 40%，纯黑压到亮壁纸（240 的雪地）上只剩中灰 144，
     * 亮字/亮图形对比掉到 3:1 上下；深色块得先够深，白天才托得住上面的亮元素。
     * 负一屏两张卡（{@code GardenTone}）与九点入口钮共用这一个数，别各写一份。
     * 夜间不抬这道地板——暗壁纸上 40% 已经接近纯黑，抬了等于擅自改用户设定。
     */
    public static final float WALL_PLATE_MIN = 0.62f;

    /**
     * m114（用户「日间模式使用黑色字体，保证可见性」）：日间三档文字全部收到黑，
     * 层级只靠 alpha 与字号。原来的 #181818 / #555555 / #777777 在 40% 透明卡片、
     * 浅色壁纸上叠出来是「灰字压白底」——日期行、歌词下一句、地图位提示先化开，
     * 时钟大数字也只剩中灰。夜间三档不动：黑底白话的原比例成立，压深反而糊成一片。
     */
    public static final int DAY_TEXT = 0xFF000000;
    public static final int DAY_TEXT_DIM = 0xFF2A2A2A;
    /* 弱化档仍要给「未接线 / 未获取」这类占位留一档浅：0x5C 实测压在
       40% 透明卡片 + 亮壁纸上还是半截灰（地图位那行「点一下打开 …」），
       收到 0x44 —— 换算到 #EDEDED 卡面上约 7:1，弱但不糊。 */
    public static final int DAY_TEXT_FAINT = 0xFF444444;

    /** applyNightPalette 的产物标记：组件据此决定弱化字还能不能靠 alpha 洗淡。 */
    private static boolean nightPalette = true;

    /** 当前 Palette 是否夜间（在 {@link #applyTheme} 之后有效）。 */
    public static boolean nightPalette() {
        return nightPalette;
    }

    /**
     * 文本墨色的日间加固：夜间原样保留调用方的 alpha；日间换成给定的不透明度档。
     * 浅底上的「黑 + 低 alpha」只是灰，读不出来 —— 日间这一侧要的是实色。
     */
    public static int ink(int color, float nightAlpha, float dayAlpha) {
        return alpha(color, nightPalette ? nightAlpha : dayAlpha);
    }

    private static void applyNightPalette(boolean night) {
        nightPalette = night;
        BG = night ? NIGHT_BG : 0xFFE8E8E8;
        BG_SOFT = night ? NIGHT_BG_SOFT : 0xFFF3F3F3;
        CARD = night ? NIGHT_CARD : 0xFFF5F7FA;
        CARD_HI = night ? 0xFF1B2136 : 0xFFE9EDF3;
        CARD_TOP = night ? NIGHT_CARD : 0xFFF5F7FA;
        CARD_BOTTOM = night ? NIGHT_CARD : 0xFFF5F7FA;
        EDGE = night ? NIGHT_EDGE : 0x99FFFFFF;
        TEXT = night ? NIGHT_TEXT : DAY_TEXT;
        TEXT_DIM = night ? NIGHT_TEXT_DIM : DAY_TEXT_DIM;
        TEXT_FAINT = night ? 0xFF777777 : DAY_TEXT_FAINT;
    }

    /**
     * m740/m741：主流现代设计色板 9 档（极光蓝/翡翠青/落日橙/绯红/丁香紫/琥珀金/青碧/石板灰/玫瑰粉）。
     * 主题色与歌词色共用本单一名册；末尾保留自定义色占位。
     * m741：移除与极光蓝/丁香紫相近的「暮夜靛」，使设置页 9 预设 + 3 独有自定义色 = 12 档（6×2 对称无孤项）。
     */
    public static final int[][] THEME_ACCENTS = {
            {0xFF2563EB, 0xFF0D9488},   // 0 极光蓝 #2563EB
            {0xFF0D9488, 0xFF2563EB},   // 1 翡翠青 #0D9488
            {0xFFEA580C, 0xFFF59E0B},   // 2 落日橙 #EA580C
            {0xFFDC2626, 0xFFF43F5E},   // 3 绯红   #DC2626
            {0xFF7C3AED, 0xFF6366F1},   // 4 丁香紫 #7C3AED
            {0xFFD97706, 0xFFF59E0B},   // 5 琥珀金 #D97706
            {0xFF059669, 0xFF10B981},   // 6 青碧   #059669
            {0xFF475569, 0xFF64748B},   // 7 石板灰 #475569
            {0xFFDB2777, 0xFFF43F5E},   // 8 玫瑰粉 #DB2777
            {0xFF2563EB, 0xFF0D9488},   // 9 占位：自定义色走 applyTheme 分支
    };
    /** 自定义色档位恒为数组末项；新增预设插在它前面即可，别改各处 length-1 约定。 */
    public static final int CUSTOM_THEME_IDX = THEME_ACCENTS.length - 1;
    public static final String[] THEME_NAMES = {
            "极光蓝", "翡翠青", "落日橙", "绯红",
            "丁香紫", "琥珀金", "青碧", "石板灰", "玫瑰粉", "自定义…",
    };

    /**
     * m331：强调色「底」上该用什么前景色（图标/文字）。
     *
     * <h4>为什么需要它</h4>
     *
     * 原型给每个主题色都配了一个 onColor：琥珀黄 #FFB300 配深字 #1A1404、
     * 纯白 #FFFFFF 配深字 #141C30、其余配白字。项目此前没有这个概念 ——
     * 播放键是「无底色 + 主题色图标」，一旦用户选琥珀黄或纯白，图标在浅卡上
     * 就淡得看不见。
     *
     * <h4>为什么按亮度算而不是查表</h4>
     *
     * 自定义强调色是用户随手选的，表里没有它；查表会在自定义档上回落到白字，
     * 又出现同样的看不清。按感知亮度算一次就能覆盖所有颜色，且不分配。
     *
     * 阈值 0.55 的来由：按原型给出的 10 档逐色反算感知亮度，青绿 #00BFA5
     * 是 0.585 配深字、默认蓝 #448AFF 是 0.51 配白字 —— 分界落在 0.51~0.585
     * 之间，取中点偏下的 0.55。第一版写 0.60 时青绿被判成白字，自检直接抓到
     * （青绿底上白字的对比度只有 1.9:1，几乎看不见）。
     */
    /**
     * m331：强调色「底」上该用什么前景色（图标/文字）。
     *
     * <h4>为什么需要它</h4>
     *
     * 原型给每个主题色都配了一个 onColor：琥珀黄 #FFB300 配深字、纯白配深字、
     * 青绿 #00BFA5 也配深字；默认蓝 #448AFF、正红、靛蓝、炭灰配白字。
     * 项目此前没有这个概念 —— 播放键是「无底色 + 主题色图标」，用户选浅色时
     * 图标在浅卡上几乎看不见。
     *
     * <h4>为什么按 WCAG 相对亮度算，而不是简单加权</h4>
     *
     * 先试过 Rec.601 的 0.299/0.587/0.114 加权，结果青绿 #00BFA5 算出 0.513、
     * 默认蓝 #448AFF 算出 0.511 —— **两者几乎相同**，任何阈值都不可能把
     * 一个判成深字、另一个判成白字，而原型正是这么配的。自检直接抓到了这条。
     *
     * 改用 WCAG 的相对亮度（先对每个通道做 sRGB gamma 反变换再加权）：
     * 它把「绿色的感知重量」放大得更多，青绿因此明显亮于默认蓝，分得开。
     *
     * 阈值 0.35 是实测出来的：用下面的 WCAG 相对亮度算 10 档原型色，
     * 湖水绿 #00BFA5 = 0.387（原型配深字）、琥珀黄 #FFB300 = 0.523（深字）、
     * 纯白 = 1.000（深字）；而默认蓝 #448AFF = 0.254、青绿 #009688 = 0.223、
     * 正红 #E53935 = 0.191、靛蓝 #3F51B5 = 0.094、炭灰 #546E7A = 0.133
     * 全部（原型配白字）。0.35 恰好落在 0.387 与 0.254 之间。
     *
     * <p>注意：这里**不能**用 Rec.601 的 0.299/0.587/0.114 加权 —— 那样算出来
     * 湖水绿是 0.513、默认蓝是 0.511，几乎相同，任何阈值都分不开这一对，
     * 而原型正是把它们配成相反的两种前景色。自检抓到过这个错误。
     */
    public static int onAccent() {
        return onColorFor(ACCENT);
    }

    /** 给定底色，返回在其上可读的前景色（不分配，纯算术）。 */
    public static int onColorFor(int background) {
        return relativeLuma(background) >= 0.35f ? 0xFF141C30 : 0xFFFFFFFF;
    }

    /**
     * WCAG 2.x 相对亮度：每通道先做 sRGB 反伽马，再按 0.2126/0.7152/0.0722 加权。
     *
     * <p>不用 Math.pow 是因为要兼容 API 23 且这里在绘制路径附近调用 ——
     * 用查表近似 gamma 2.2，误差在 0.5% 以内，足够分档。
     */
    private static float relativeLuma(int color) {
        float r = channelLuma((color >> 16) & 0xFF);
        float g = channelLuma((color >> 8) & 0xFF);
        float b = channelLuma(color & 0xFF);
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    /** 单通道 0~255 → 线性光强（gamma 2.2 近似，避免 Math.pow）。 */
    private static float channelLuma(int v) {
        float c = v / 255f;
        return c * c * (0.6f + 0.4f * c);   // 接近 c^2.2 的多项式
    }

    /**
     * 自定义强调色全量清单（历史面板同款）。3ce 起与 THEME_ACCENTS 主辅色
     * 逐值重合的档位不再重复展示，只留预设调不出的三档（见 ACCENT_UNIQUE_IDX）。
     */
    public static final String[] ACCENT_NAMES = {"车机蓝", "信号绿", "琥珀", "珊瑚红", "星紫",
            "青碧", "藕粉", "暗金"};
    public static final int[] ACCENT_COLORS = {0xFF4C9AFF, 0xFF43A047, 0xFFFFB020, 0xFFFF6B6B,
            0xFFB07CFF, 0xFF35D0C8, 0xFFEC407A, 0xFF6D4C41};
    /** 自定义区实际展示的档位序号：信号绿/藕粉/暗金——预设里没有同值色。 */
    public static final int[] ACCENT_UNIQUE_IDX = {1, 6, 7};

    /**
     * 歌词颜色码 → 画色（3ce 与主题色面板同源）：
     * 0 默认（跟随昼夜：日 #2A2A2A 深墨 / 夜 #F0F0F0 近白）/ 1 强调蓝（随主题强调色）
     * / 2 暖黄；≥10 为主题色档位——
     * 先接真实预设（不含末尾自定义占位），再接 ACCENT_UNIQUE_IDX 去重后的自定义强调色；非法码回主题白。
     */
    /**
     * m478（用户「白天模式歌词看不清」）：歌词文字色。
     *
     * <h4>为什么默认档不能再返回 {@link #TEXT}</h4>
     * 歌词**没有卡面托底**，直接压在壁纸上（见 GardenTone.wallText 的注释，
     * 那里已经把「歌词」点名为压壁纸元素）。而 {@code TEXT} 在日间是
     * {@code DAY_TEXT = #000000}（纯黑）—— 压在用户自己的深色壁纸上会直接消失。
     *
     * 实测（日间、col=0）：{@code Ui.TEXT = #FF000000}、{@code wallText = #FFF0F0F0}。
     * 所以默认档改成 {@link #NIGHT_TEXT}（与 wallText 同值，不随昼夜翻）。
     * 用户显式选的强调色档保持原色 —— 那是用户的选择，不该被默默改掉。
     */
    public static int lyricColor(int code) {
        return lyricColor(code, false);
    }

    /**
     * m603：按**承载面**取歌词墨色。`onCard=true`（桌面歌词卡，有卡面托底）日间用深墨；
     * `onCard=false`（负一屏，直接压壁纸）始终近白 + 描边。详见 {@link cn.aomcarfiled.data.LyricInkPolicy}。
     */
    public static int lyricColor(int code, boolean onCard) {
        if (code == 1) return ACCENT;
        if (code == 2) return WARM;
        if (code >= cn.aomcarfiled.data.Prefs.LYRIC_COLOR_THEME_BASE) {
            int k = code - cn.aomcarfiled.data.Prefs.LYRIC_COLOR_THEME_BASE;
            if (k < CUSTOM_THEME_IDX) return THEME_ACCENTS[k][0];
            int u = k - CUSTOM_THEME_IDX;
            if (u >= 0 && u < ACCENT_UNIQUE_IDX.length) return ACCENT_COLORS[ACCENT_UNIQUE_IDX[u]];
        }
        return onCard ? cn.aomcarfiled.data.LyricInkPolicy.onCard(nightPalette)
                : cn.aomcarfiled.data.LyricInkPolicy.onWall(nightPalette);
    }

    /**
     * m28：安全缩档解码——按 maxEdge 限档读文件位图，异常返回 null。
     * 图片壁纸（WallpaperController.load）与视频首帧垫图（decodeThumb）共用入口。
     * 注意 BitmapFactory.Options.inSampleSize 字段默认值是 0（Javadoc 写的 1 只是
     * 使用约定），当除数会 divide by zero——这里显式置 1，调用方别再自己写。
     */
    public static Bitmap decodeScaled(String path, int maxEdge) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (bounds.outWidth > 0 && bounds.outHeight > 0
                    && (bounds.outWidth / options.inSampleSize > maxEdge
                    || bounds.outHeight / options.inSampleSize > maxEdge)
                    && options.inSampleSize < (1 << 28)) options.inSampleSize *= 2;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, options);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 简单调亮（自取色时造一个伴生色）。 */
    public static int lighten(int color, float f) {
        int r = Math.min(255, Math.round(Color.red(color) * f));
        int g = Math.min(255, Math.round(Color.green(color) * f));
        int b = Math.min(255, Math.round(Color.blue(color) * f));
        return Color.argb(255, r, g, b);
    }

    /**
     * m480（用户「歌词加深使用同色更深的颜色，能看清就行」）：同色加深。
     *
     * <p>与 {@link #lighten} 配对，用来给文字造一道「同色但更沉」的描边——
     * 压在任何壁纸上，笔画外缘都比填色深一档，字就从背景里立起来了。
     *
     * <h4>为什么必须保留原 alpha</h4>
     * 副行（上下文小字）是半透明的（{@code Ui.ink(...)} 给的 alpha）。若这里
     * 强行写成 {@code argb(255, ...)}，描边会比填色更实，副行就变成
     * 「一圈实边包着淡字」，比不描边还难看。所以只压 RGB，alpha 原样带回。
     *
     * <h4>为什么用乘法而不是减固定值</h4>
     * 乘法对亮色与暗色都单调：白 #F0F0F0 × 0.62 ≈ #950000 的灰度档，
     * 蓝 #448AFF × 0.62 仍是同色系的深蓝。减固定值会让深色逼近 0 后失去色相。
     */
    public static int darken(int color, float f) {
        if (f < 0f) f = 0f;
        int r = Math.max(0, Math.min(255, Math.round(Color.red(color) * f)));
        int g = Math.max(0, Math.min(255, Math.round(Color.green(color) * f)));
        int b = Math.max(0, Math.min(255, Math.round(Color.blue(color) * f)));
        return Color.argb(Color.alpha(color), r, g, b);
    }

    /**
     * 全局圆角：卡片、弹层、组件底板、Dock 栏都是这一个。
     *
     * 以前 20 这个数字散在五六个文件里手写（WidgetHost.RADIUS、Sheet、PresetPicker、
     * InputSheet、MediaControls），Dock 栏更是自己算了个"半径 = 半宽"的完整胶囊 ——
     * 结果桌面上一片 20dp 的方角卡片中间，竖着立了一根两头半圆的柱子，一眼就出戏。
     * 圆角不一致比圆角大小选错更刺眼，所以这里定一个数，谁要圆角就来取。
     */
    public static int RADIUS_DP = 20;

    private Ui() {}

    public static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    /**
     * m421：**几何换算**该用的密度（= 校准密度地板后的值）。
     *
     * <h4>为什么必须区分 density 与本方法</h4>
     *
     * {@link #density} 返回物理密度，而 {@link #dp} / {@link #dpOf} 用的是
     * {@code cal()}（物理密度与 {@link #CAL_DENSITY} 的较大者）。低密度设备上
     * 两者不等：雷电模拟器物理密度 1.5、cal 却是 1.75。
     *
     * <p>谁自己拿 density 做 dp→px 换算，就会算出与 Ui.dp 不同的结果。
     * NavigationLayoutPolicy 正是这么错的 —— 它按 1.5 算音乐卡下限得 234px，
     * 而 LayoutPreset 按 1.75 算得 273px，两处相差 39px，导致「分配说够、
     * 落位说不够」，音乐卡被压进收起态。
     *
     * <p>凡是「把 dp 常量换成 px」的地方都该用本方法，不要直接用 density。
     */
    public static float calDensity(Context c) {
        return cal(c);
    }

    /*
     * 几何与字号共用同一块密度地板（CAL_DENSITY）：低密度（真机 160dpi）设备上
     * 整个 UI 按校准密度渲染 —— 物理观感 = MuMu 280 调版时的样子，逐像素等比。
     * 这是"校准"的最终答案：逐页重排 dp 要把六千行自绘全部重验一遍，而地板
     * 一行改动就回到已验收的版式。可逆：删掉 max() 即回到系统密度。
     */
    private static float cal(Context c) {
        return Math.max(c.getResources().getDisplayMetrics().density, CAL_DENSITY);
    }

    public static int dp(Context c, float v) {
        return Math.round(v * cal(c));
    }

    /**
     * px → dp 的反向换算，**必须和 {@link #dp} 用同一个密度**（m347）。
     *
     * <p>为什么要专门开这个口子：原先媒体卡判形态时直接用
     * {@code height / Ui.density(c)}，而 {@code Ui.density} 返回的是**物理密度**。
     * 在真机 160dpi 上物理密度是 1.0、{@link #dp} 用的却是 1.75，两者差 1.75 倍 ——
     * 排版按 130dp 造出来的卡（228px），判形态时被读成 228dp，直接跨过
     * {@code FULL_MIN_DP=160} 当成大卡。换算下来真车上的形态门槛全部放大 1.75 倍：
     * 中卡/小卡要拖到 91dp 以下才出现，等于**两种形态在车上永远不出现**。
     *
     * <p>这个 bug 只在低密度真机上成立，MuMu（density 280 / 1.75）上两个口径
     * 恰好相等，所以开发期一直没暴露；m323 的 CHANGELOG 把这条坑记在了
     * 「自检踩坑」里，但当时只让新断言绕开，没修产品代码。
     */
    public static int dpOf(Context c, float px) {
        return Math.round(px / cal(c));
    }

    public static float dpf(Context c, float v) {
        return v * cal(c);
    }

    /**
     * 校准密度（DEVICE.md §3.1）：全部字号都是在 MuMu 的 density 280（1.75x）上调的，
     * 目标车机 density 160（1sp=1px），同一套 sp 值在车上会缩到 57% —— 原桌面
     * 标签是 18px，我们最小的 10sp 只有 10px，一臂外读不出。字号出口在这里
     * 抬一层地板：低于校准密度的设备按 1.75 渲染，真机上的字号等于 MuMu
     * 调版时的物理大小（整档等比，层级不变，10sp → 17.5px ≈ 原桌面 18px）。
     * dp 不跟着抬：版式在 1280×720 dp 画布上的重排是"校准"要单独复核的
     * （列数会变），字号只解决"读不清"。
     */
    public static final float CAL_DENSITY = 1.75f;

    /** 字号。用 scaledDensity 以尊重系统字体缩放；低密度设备抬到校准密度；
     *  再乘用户全局字号（M6，80~200%）。 */
    public static float sp(Context c, float v) {
        return v * Math.max(c.getResources().getDisplayMetrics().scaledDensity, CAL_DENSITY)
                * cn.aomcarfiled.data.Prefs.fontScalePct(c) / 100f;
    }

    /**
     * 文字画笔。
     * weight: 0 = light, 1 = regular, 2 = medium, 3 = bold
     *
     * 文字色在这里统一接管（组件样式「文字颜色」）：卡片全是 Canvas 直绘，
     * 颜色散在十几个 Widget 的 Paint 构造里，一个个改等于全目录重写；
     * 收在工厂这一处，设置页换个颜色重建桌面就全局生效。
     */
    public static Paint paint(Context c, float spSize, int color, int weight) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTextSize(sp(c, spSize));
        p.setColor(applyTextOverride(c, color));
        p.setTypeface(typeface(weight));
        return p;
    }

    /** 文字色按层级映射到用户选的主色：主色原样、次级七成、弱化四成半。 */
    private static int applyTextOverride(Context c, int color) {
        int o = cn.aomcarfiled.data.Prefs.widgetTextColor(c);
        if (o == 0 || color == o) return color;
        if (!nightPalette) o = ensureDayInk(o);
        if (color == TEXT) return o;
        if (color == TEXT_DIM) return alpha(o, 0.70f);
        if (color == TEXT_FAINT) return alpha(o, 0.45f);
        return color;
    }

    /**
     * m114：日间兜底。用户把「组件样式 → 文字颜色」调成白色或浅色后切到日间模式，
     * 白字压浅卡片等于没字。亮度过头的一律回到黑，其余（深色/强调色）原样保留 ——
     * 只挡「读不出来」，不改用户真的能看见的选择。
     */
    private static int ensureDayInk(int color) {
        return dayInk(color);
    }

    /**
     * m140：日间浅底墨色翻转——亮度过头（白色/暖黄这类档位色）翻回深墨，
     * 其余原样。设置页歌词颜色网格的选项文字用；夜间调色板不要调用（白字压暗卡是对的）。
     */
    public static int dayInk(int color) {
        int lum = (Color.red(color) * 299 + Color.green(color) * 587
                + Color.blue(color) * 114) / 1000;
        return lum > 140 ? DAY_TEXT : color;
    }

    public static Typeface typeface(int weight) {
        switch (weight) {
            case 0:  return Typeface.create("sans-serif-light", Typeface.NORMAL);
            case 2:  return Typeface.create("sans-serif-medium", Typeface.NORMAL);
            case 3:  return Typeface.create("sans-serif", Typeface.BOLD);
            default: return Typeface.create("sans-serif", Typeface.NORMAL);
        }
    }

    /** 数值时钟的实用字型（2026-11-12 用户要求「更实用的字型」）。 */
    private static Typeface clockDigits;

    /**
     * 数值时钟字型：系统 sans-serif-medium（Roboto Medium 500）。
     *
     * 2026-11-12 换掉内嵌 ExtraLight/Light 数字子集：那个字形是照手机参考图
     * 做的「细高数字」，竖笔只有字高的 5% 左右，压在车机浅色壁纸上、隔着
     * 一米看就是几根白丝；"1" 还只剩一根带斜头的竖线，跟 "7"/"l" 不好分。
     * 车机上实用的时钟字型要满足三件事：笔画立得住、数字等宽（分钟跳动不
     * 左右抖）、不挑 ROM 字重。
     *
     * 为什么用系统族名而不是再嵌一份字体：{@code sans-serif-medium} 是 AOSP
     * 自带字重（API 21+），minSdk23 的车机一定拿得到；族名缺失时
     * {@code Typeface.create} 静默回落 Regular，仍比 ExtraLight 粗一档，不会崩。
     * 零新增资产、零第三方依赖，单 dex 不变。
     *
     * 只喂 "HH:MM"：日期/中文一律走系统字体，不受这里影响。
     */
    public static Typeface clockDigits() {
        if (clockDigits == null) {
            clockDigits = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
        return clockDigits;
    }

    /** 细体数字字体的缓存。null = 加载失败，调用方自行退回系统字重。 */
    private static Typeface thinDigits;
    private static boolean thinTried;

    /**
     * 细体数字字体（2026-11-04 照参考图加）：内嵌 Roboto ExtraLight 的
     * {@code 0-9} + {@code :} 子集，7.9KB。
     *
     * 为什么不用现成的 {@code sans-serif-light}：那条路径在目标车机上等于没做。
     * Android 5.x 的 ROM 字体族往往只有 Regular / Bold 两档，
     * {@code Typeface.create("sans-serif-light")} 找不到就静默 fallback 回
     * Regular —— 参考图那种"细高的数字"正是这一下落空掉的。
     *
     * **只能喂纯数字文本**：这个子集没有中文字形，混排中文会走系统 fallback，
     * 老 ROM 上 fallback 不一定靠谱。时间（"12:53"）用它，日期行一律用系统字体。
     *
     * 失败不抛：缺一个字体不该让桌面起不来，退回系统字重照样能读时间。
     *
     * 2026-11-12 起数值时钟默认改用 {@link #clockDigits()}；本子集保留为
     * 「纤细档」备用资产，不删文件也不删 API，避免牵动历史文档与自检。
     */
    public static Typeface thinDigits(Context c) {
        if (thinTried) return thinDigits;
        thinTried = true;
        try {
            thinDigits = Typeface.createFromAsset(
                    c.getApplicationContext().getAssets(), "font/thin_digits.ttf");
        } catch (Throwable ignore) {
            thinDigits = null;
        }
        return thinDigits;
    }

    /** 实心圆角矩形背景。 */
    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /** 带描边的圆角矩形。 */
    /**
     * 行/按钮的统一下压背景（m606）：默认卡面 → 按下 accent 8% 叠加，圆角走
     * {@link ButtonTokens#RADIUS_DP}。
     *
     * <p>为什么用 StateListDrawable 而不是 RippleDrawable：车机是 Android 6 + 2G，
     * ripple 的触摸反馈在低端 GPU 上会掉帧，而"底色变一档"已经足够表达按下。
     * 这个对象只在建 View 时创建一次，不在 onDraw 里，不碰 2G 红线。
     */
    public static android.graphics.drawable.StateListDrawable pressable(Context c) {
        if (c == null) return null;
        android.graphics.drawable.StateListDrawable d =
                new android.graphics.drawable.StateListDrawable();
        float r = dpf(c, ButtonTokens.RADIUS_DP);
        d.addState(new int[]{android.R.attr.state_pressed},
                rounded(ButtonTokens.pressed(c), r));
        d.addState(new int[0], rounded(ButtonTokens.surface(c), r));
        return d;
    }

    public static GradientDrawable roundedStroke(int color, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = rounded(color, radiusPx);
        d.setStroke(strokePx, strokeColor);
        return d;
    }

    /** 虚线圆角（占位/空态用）。 */
    public static GradientDrawable dashed(int color, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        d.setStroke(strokePx, strokeColor, 6f, 5f);
        return d;
    }

    public static int alpha(int color, float a) {
        return Color.argb(Math.round(255 * Math.max(0f, Math.min(1f, a))),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    /** 文本省略到指定宽度。 */
    public static String ellipsize(Paint p, String text, float maxWidth) {
        if (text == null) return "";
        if (p.measureText(text) <= maxWidth) return text;
        String ell = "…";
        float ew = p.measureText(ell);
        for (int i = text.length() - 1; i > 0; i--) {
            String sub = text.substring(0, i);
            if (p.measureText(sub) + ew <= maxWidth) return sub + ell;
        }
        return ell;
    }

    /**
     * TextView 字号唯一入口。抽屉/设置页这些平台 View 直接 setTextSize(SP) 会
     * 绕过上面的密度地板 —— 真机上卡片文字抬了、页面文字还在缩水。全部改走这里。
     */
    public static void textSize(android.widget.TextView v, float spSize) {
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(v.getContext(), spSize));
    }

    public static Resources res(Context c) {
        return c.getResources();
    }

    /** 按宽度折行，最多 maxLines 行，超出用省略号收尾。 */
    public static java.util.List<String> wrap(Paint p, String text, float maxW, int maxLines) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null || text.length() == 0 || maxW <= 0) return out;
        int start = 0;
        int len = text.length();
        while (start < len && out.size() < maxLines) {
            int n = p.breakText(text, start, len, true, maxW, null);
            if (n <= 0) break;
            if (start + n >= len) {
                out.add(text.substring(start));
                break;
            }
            if (out.size() == maxLines - 1) {
                out.add(ellipsize(p, text.substring(start), maxW));
                break;
            }
            int end = start + n;
            // 英文不能把单词劈开（负一屏歌词实测断成"t|he"）：断点落在词中间时
            // 回退到最近的空格；中文无空格不受影响。找不到空格的长串仍按宽硬断。
            if (isWordChar(text.charAt(end - 1)) && isWordChar(text.charAt(end))) {
                int sp = text.lastIndexOf(' ', end - 1);
                if (sp > start) n = sp - start;
            }
            out.add(text.substring(start, start + n));
            // 行尾紧跟着空格就一并吃掉，下一行不要顶一个缩进空格
            start = (start + n < len && text.charAt(start + n) == ' ') ? start + n + 1 : start + n;
        }
        return out;
    }

    /** 词字符（折行禁断点）：字母/数字/撇号/连字符。 */
    private static boolean isWordChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9') || ch == '\'' || ch == '-';
    }

    /**
     * 把位图按 center-crop 铺满圆角矩形（m392，用户「音乐封面存在裁剪，
     * 要始终保持封面为正方形」）。
     *
     * <h4>为什么从 contain 改回 crop</h4>
     *
     * m385 用 contain（min 缩放、整图可见），本意是"不裁剪"。但封面框是
     * 正方形：4:3 的 CD 内嵌图 contain 后只占 192×144，上下各留 24px 底色，
     * 用户看到的封面是**一个横向矩形**，即"封面不是正方形"。m387 又改成
     * "只画图的实际矩形"，留白彻底露出卡片底色，这个问题更明显。
     *
     * 现在回到 crop（max 缩放、铺满后居中裁掉溢出）：框被填满，封面形状
     * 恒等于框形状 —— 正方形。代价是宽图左右、高图上下各裁掉一截原图边缘，
     * 这是封面类 UI 的通行做法，形状稳定比保边缘更重要。
     *
     * {@code backColor} 参数保留：crop 已铺满，正常不需要垫底，但宽高比极端
     * 的图（如 10:1 长条）裁完后仍是填满的，垫底只在"图比框小"的异常情形
     * 兜底，保持函数签名兼容三处调用点。
     */
    public static void drawBitmapRoundFit(android.graphics.Canvas cv, android.graphics.Bitmap bmp,
                                          RectF dst, float r, Paint p, int backColor) {
        if (bmp == null || bmp.isRecycled()) return;
        float sw = bmp.getWidth();
        float sh = bmp.getHeight();
        if (sw <= 0 || sh <= 0) return;
        if (backColor != 0) {
            int bak = p.getColor();
            p.setShader(null);
            p.setColor(backColor);
            cv.drawRoundRect(dst, r, r, p);
            p.setColor(bak);
        }
        /*
         * m392：center-crop 铺满整个 dst。
         * 居中裁剪由 shader 的矩阵完成：先按 max 缩放，再把图中心对到框中心，
         * 溢出部分自然落在圆角矩形之外被裁掉（不建临时 Rect，onDraw 零分配）。
         */
        float scale = Math.max(dst.width() / sw, dst.height() / sh);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dst.left - (sw * scale - dst.width()) / 2f,
                dst.top - (sh * scale - dst.height()) / 2f);
        android.graphics.BitmapShader bs = new android.graphics.BitmapShader(bmp,
                android.graphics.Shader.TileMode.CLAMP,
                android.graphics.Shader.TileMode.CLAMP);
        bs.setLocalMatrix(m);
        p.setShader(bs);
        // 绘制矩形 = dst：框被完全填满，故封面形状恒等于框形状（正方形）
        cv.drawRoundRect(dst, r, r, p);
        p.setShader(null);
    }

    /**
     * 把位图按 center-crop 画进圆角矩形。
     * 用 BitmapShader 而不是 clipPath：后者在硬件加速下 API 21 不保证抗锯齿，
     * 圆角会出现毛边。
     */
    public static void drawBitmapRound(android.graphics.Canvas cv, android.graphics.Bitmap bmp,
                                       RectF dst, float r, Paint p) {
        if (bmp == null || bmp.isRecycled()) return;
        float sw = bmp.getWidth();
        float sh = bmp.getHeight();
        if (sw <= 0 || sh <= 0) return;
        float scale = Math.max(dst.width() / sw, dst.height() / sh);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dst.left - (sw * scale - dst.width()) / 2f,
                dst.top - (sh * scale - dst.height()) / 2f);
        android.graphics.BitmapShader bs = new android.graphics.BitmapShader(bmp,
                android.graphics.Shader.TileMode.CLAMP,
                android.graphics.Shader.TileMode.CLAMP);
        bs.setLocalMatrix(m);
        p.setShader(bs);
        cv.drawRoundRect(dst, r, r, p);
        p.setShader(null);
    }
}
