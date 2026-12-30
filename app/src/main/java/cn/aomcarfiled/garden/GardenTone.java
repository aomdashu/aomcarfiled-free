package cn.aomcarfiled.garden;

import android.content.Context;

import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 负一屏底栏与弹出组件的材质色源。
 *
 * <p>历史：2026-11-12 用户要求「白天也保持深色卡片」，本类当时是四个
 * {@code static final} 夜间常量，整个负一屏与昼夜调色板解耦。m184 用户改口
 * 「负一屏 dock 栏跟随主题切换昼夜模式」，于是改成按 Context 求值的纯函数：
 * 夜间仍取原来那套夜间材质（观感逐像素不变），日间取桌面时间卡同款浅灰卡 +
 * 黑字（{@link Ui#CARD} #EDEDED / {@link Ui#DAY_TEXT}）。
 *
 * <p><b>为什么不用 {@code Ui.CARD} / {@code Ui.TEXT} 这两个可变静态字段：</b>
 * 它们由 {@code Ui.applyTheme} 在 Activity 创建之后才刷新，而本类的调用方都在
 * 构造器 / {@code onCreate} 里取色。直接读全局字段会在昼夜刚翻转的那一帧拿到
 * 上一套调色板，卡片先按旧色画出来再也不会重取。所以这里写死与桌面那套
 * 逐值相同的日间常量，取值时只看 {@link NightMode#isNight}，时序上无依赖。
 *
 * <p>不透明度另设地板 {@link #MIN_PLATE}：组件透明度默认 40%，卡面压到亮壁纸上
 * 会只剩中灰，卡内 10~13sp 的字对比掉到 3:1 上下、读不出来。深色卡得先够深，
 * 所以白天在 40% 之上抬一道下限（夜间不变，见 {@link #plate}）；用户把透明度
 * 往高调仍然照常生效。
 *
 * <p>m184 起本类对 ui/widget 包也开放（{@code NavModeButton}、
 * {@code NavButtonsWidget} 的负一屏分支也要跟昼夜翻，不能各写一套）。
 */
public final class GardenTone {

    /** 日间卡面：m327 起对齐原型陶瓷白（原先 #EDEDED 偏灰）。 */
    private static final int DAY_CARD = 0xFFF5F7FA;
    /** 日间内层小块（tile）：比卡面深一档，做出「嵌进去」的层次。 */
    private static final int DAY_CARD_HI = 0xFFE9EDF3;
    /** 日间主文字：与 Ui.DAY_TEXT 同值。 */
    private static final int DAY_TEXT = 0xFF000000;
    /** 日间次要文字：与 Ui.DAY_TEXT_DIM 同值。 */
    private static final int DAY_TEXT_DIM = 0xFF2A2A2A;

    /** 深色卡最低不透明度（62%）：默认 40% 的黑在亮壁纸上托不住亮字。 */
    public static final float MIN_PLATE = Ui.WALL_PLATE_MIN;

    /** 卡面底色（不含透明度，透明度见 {@link #plate}）。 */
    public static int card(Context c) {
        return NightMode.isNight(c) ? Ui.NIGHT_CARD : DAY_CARD;
    }

    /** 内层小块底色：夜间比卡面略深一档才看得出「板中板」。 */
    public static int cardHi(Context c) {
        return NightMode.isNight(c) ? 0xFF1B2136 : DAY_CARD_HI;
    }

    /**
     * 描边色。夜间沿用 m170 定下的 50% 暗边；日间换成 10% 黑发丝线——
     * 浅灰卡上的深色硬边会显得脏，但完全不给边又和壁纸糊在一起。
     */
    public static int edge(Context c) {
        /*
         * m327：对齐原型的两条「玻璃描边」。原型的夜间描边是 13% 白
         * （rgba(255,255,255,0.13)），不是深色暗边 —— 深色卡上一条白丝线
         * 才像玻璃的反光边缘；日间是 8% 黑，比原来的 10% 更轻。
         */
        return NightMode.isNight(c)
                ? Ui.alpha(0xFFFFFFFF, 0.13f)
                : Ui.alpha(0xFF000000, 0.08f);
    }

    /**
     * 描边色再按「组件透明度」透一档。
     *
     * <p>m203 用户拍板：描边要跟随组件透明度。在此之前描边恒为固定值，用户把卡面
     * 拉到 20% 时卡几乎透明、边框还是满不透明 —— 看起来只剩一个框，不是"淡了的卡"。
     * 拖到 0% 时文字控件仍按用户设定可见，但卡面与边框一起消失，这是 0% 应有的语义。
     *
     * <p>基准档位与 {@link #edge} 完全一致，只是再乘一层 {@code plateAlpha}；
     * 不要在这里另写一套底色档位，否则又会出现「调透明度时边框比卡面跳一档」。
     */
    public static int edge(Context c, float plateAlpha) {
        float a = Math.max(0f, Math.min(1f, plateAlpha));
        // m327：基准档位跟着 {@link #edge} 一起走，避免两处不一致。
        return NightMode.isNight(c)
                ? Ui.alpha(0xFFFFFFFF, 0.13f * a)
                : Ui.alpha(0xFF000000, 0.08f * a);
    }

    /** 主文字色。 */
    public static int text(Context c) {
        return NightMode.isNight(c) ? Ui.NIGHT_TEXT : DAY_TEXT;
    }

    /** 次要文字色。 */
    public static int textDim(Context c) {
        return NightMode.isNight(c) ? Ui.NIGHT_TEXT_DIM : DAY_TEXT_DIM;
    }

    /**
     * 直接压在壁纸上的文字（时间、日期、歌词、小字），不随昼夜。
     *
     * <p>这些东西没有卡面托底，颜色只由壁纸决定。m114 曾把日间取值从
     * {@code Ui.TEXT} 换成固定亮色，就是因为浅灰字压暗壁纸会糊；反过来日间把
     * 它们改成黑字，压在用户自己的深色壁纸上会直接消失。只有「有卡面」的组件
     * 才跟着昼夜翻（见 {@link #card}），压在壁纸上的固定用亮色 + 暗柔边。
     */
    public static int wallText(Context c) {
        return Ui.NIGHT_TEXT;
    }

    /** 压壁纸的次要文字，同上不随昼夜。 */
    public static int wallTextDim(Context c) {
        return Ui.NIGHT_TEXT_DIM;
    }

    /**
     * 叠加墨色：夜间给白、日间给黑，alpha 两侧各给一档。
     *
     * <p>负一屏里大量元素是「在卡面上叠一层半透明亮色」（按下高亮、tile 描边、
     * 未激活状态点、进度槽）。夜间它必须是白的；同一份 alpha 拿到浅灰卡上就
     * 什么都看不见，所以日间要换成黑色再给一个自己的档位。
     */
    public static int ink(Context c, float nightAlpha, float dayAlpha) {
        return NightMode.isNight(c)
                ? Ui.alpha(0xFFFFFFFF, nightAlpha)
                : Ui.alpha(0xFF000000, dayAlpha);
    }

    /**
     * 卡面不透明度。
     *
     * <p>夜间卡片本来就压在暗壁纸上，40% 也已经接近纯黑，照旧用用户设定；
     * 白天亮壁纸会把 40% 抬成中灰，卡内文字对比不够，所以只在这一侧抬下限。
     * 夜间观感因此逐像素不变。
     */
    public static float plate(Context c) {
        float a = Math.max(0f, Math.min(1f, Prefs.widgetAlpha(c) / 100f));
        return NightMode.isNight(c) ? a : Math.max(MIN_PLATE, a);
    }

    private GardenTone() { }
}
