package cn.aomcarfiled.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.garden.GardenTone;

/**
 * 负一屏九点钮右侧的「全屏导航模式」切换钮（m162）。
 *
 * 为什么自绘而不是真 Button：底排四个组件（NavButtonsWidget / GardenSystemToggles /
 * GardenMusicCard）全是 Canvas 直绘，这块钮要跟它们同一家族观感、同高同底距；插一个
 * 原生 Button 会带 ripple/最小高度两套额外层级，2G 内存红线不划算。整块就是一块圆角
 * 深色底 + 一个手绘导航箭头，onDraw 全部复用实例级 Path/Paint，不分配对象。
 *
 * 两态：关=文字色三角（普通负一屏），开=主题色三角 + 底部高亮条（全屏导航模式）。
 * 显隐由设置页开关 {@code garden_nav_mode_btn} 控制，点击只切换模式状态
 * {@code garden_nav_mode}——两者职责分离，按钮出现后可随时点它进出导航模式。
 *
 * m191：按用户参考图重绘——去掉 m166 的内层小 tile，只留单层深色方块，纸飞机放大到
 * 约占按钮 3/4。原来「外层板 + 内层 tile」双层嵌套既压暗又让飞机只剩一小块，跟参考图
 * 那种「一块深色方块上一个大白飞机」差得远。
 */
public class NavModeButton extends View {

    private final Paint pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 实例级 Path 复用：绘制导航箭头，onDraw 零分配。 */
    private final Path arrowPath = new Path();
    private final GradientDrawable bgPlate;
    private int sizePx;
    private boolean active;
    private int plateAlpha = -1;

    public NavModeButton(Context c) {
        super(c);
        sizePx = Ui.dp(c, 46);
        pIcon.setStyle(Paint.Style.FILL);
        // m191：内层 tile 与它的描边画笔一并删掉（用户要单层方块）。
        bgPlate = new GradientDrawable();
        float radius = Ui.dpf(c, Ui.RADIUS_DP * 0.42f);
        bgPlate.setCornerRadius(radius);
        bgPlate.setColor(GardenTone.card(c));
        bgPlate.setStroke(Ui.dp(c, 1), GardenTone.edge(c));
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(0xFFFFFFFF);
        setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.14f)), bgPlate, mask));
        setClickable(true);
        applyPlateAlpha(Prefs.widgetAlpha(c));
    }

    /** 与九点钮共用直径：切 Dock 档位时同步更新。 */
    public void setSizePx(int px) {
        int v = Math.max(1, px);
        if (sizePx == v) return;
        sizePx = v;
        requestLayout();
        invalidate();
    }

    /** 导航模式状态：开时图标吃主题色并加一道底部高亮，关时暗色。 */
    public void setActive(boolean on) {
        if (active == on) return;
        active = on;
        invalidate();
    }

    /**
     * m669：底板透明度与同排的控制中心（GardenSystemToggles）、回家/上班钮
     * （NavButtonsWidget）统一走 dockPlateColor —— 它含全局组件透明度 + 长按 dock 的
     * 独立覆盖档 + 白天可读性地板。改前这里只用 Prefs.widgetAlpha，长按 dock 调
     * 透明度时另两个按钮变、只有导航模式钮不变，三钮观感不一致。
     *
     * <p>不再按 pct 做 early-return：dockPlateColor 内部已按昼夜/覆盖档取当前值，
     * 每帧重取是几个 int/float 运算（零分配），昼夜切换与覆盖档变更都能当帧跟上。
     */
    public void applyPlateAlpha(int pct) {
        plateAlpha = pct;
        bgPlate.setColor(cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(getContext()));
        bgPlate.setStroke(Ui.dp(getContext(), 1), GardenTone.edge(getContext()));
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(sizePx, wSpec), resolveSize(sizePx, hSpec));
    }

    @Override
    protected void onDraw(Canvas cv) {
        // 设置页改完透明度回来，底板同帧跟进（同 DotButton / DockView 口径）。
        applyPlateAlpha(Prefs.widgetAlpha(getContext()));
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float half = Math.min(w, h) * 0.5f;
        /*
         * m194：用户「导航按钮的图标仿造回家按钮，图标是旋转 45 度的箭头，合理放置箭头」。
         *
         * m191 那只纸飞机是斜向不对称的（机头右上、机尾下尖），放在方块里重心偏右，
         * 跟旁边「回家」那种左右轴对称的实心图标摆一排就显得歪。这里换成经典导航指针：
         * 尖角 + 两条等长侧翼 + 底部中心内凹的燕尾，本身就是左右对称的图形，
         * 只把它绕中心旋转 45° 指向右上，视觉重量就回到方块正中。
         *
         * 尺寸也从 m191 的 0.75（几乎撑满）收到 0.62——回家图标在方块里约六成，
         * 两颗钮并排时图标才算同一档，不会一个满溢一个内缩。
         */
        float s = half * 0.62f;
        /*
         * 先算「旋转后包围盒中心会跑到哪」，再把旋转中心反向挪过去，
         * 这样不管转多少度，图形包围盒都正好落在方块正中。
         *
         * 顶点（未旋转，原点在中心）：顶尖 (0,-s)、右翼 (.70s,.86s)、
         * 燕尾 (0,.42s)、左翼 (-.70s,.86s)。顺时针转 45° 后：
         *   x' = (x-y)/√2, y' = (x+y)/√2
         * 四个点的 x' 落在 [-1.103s, +0.707s]、y' 落在 [-0.707s, +1.103s]，
         * 包围盒中心 = (-0.198s, +0.198s)。把整个旋转中心挪到
         * (cx+0.198s, cy-0.198s)，图形的视觉中心就回到方块中心。
         *
         * 注意 translate 必须写在 rotate 之前——写在后面它会作用在已旋转的
         * 坐标系里，位移向量自己再被转 45°，补偿值就全错了（m194 首版即此坑）。
         */
        cv.save();
        cv.translate(cx + s * 0.198f, cy - s * 0.198f);
        cv.rotate(45f);   // 箭头基形朝上，转 45° → 指向右上
        arrowPath.reset();
        arrowPath.moveTo(0f, -s);                    // 顶尖
        arrowPath.lineTo(s * 0.70f, s * 0.86f);      // 右翼
        arrowPath.lineTo(0f, s * 0.42f);             // 底部中心内凹（燕尾）
        arrowPath.lineTo(-s * 0.70f, s * 0.86f);     // 左翼
        arrowPath.close();
        // m171：未激活态用白色（不用主题色），激活态保留主题色 + 底部高亮条。
        // m184：日间卡面是浅灰，白图标看不见——未激活态改走 GardenTone 文字色。
        pIcon.setColor(active ? Ui.ACCENT : GardenTone.text(getContext()));
        cv.drawPath(arrowPath, pIcon);
        cv.restore();
        // 开启态底部一道高亮条，暗态不画——车机一臂外也能看出当前在哪一态。
        // 尺寸不跟图标半径联动（图标缩小后这道条若跟着缩会细成一根线）。
        if (active) {
            cv.drawRect(cx - half * 0.30f, cy + half * 0.74f,
                    cx + half * 0.30f, cy + half * 0.86f, pIcon);
        }
    }
}
