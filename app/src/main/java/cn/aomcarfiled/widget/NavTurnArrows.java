package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.InputStream;

/**
 * m98：导航转向箭头直接用高德车机版的**官方原图**，运行期只做贴图。
 *
 * 素材是用户提供的 res/drawable-hdpi-v4/global_image_landfront_*.png ——
 * 53x70 固定画布，主箭头纯白不透明，路口其他分支纯黑 alpha 77（30%）。
 * 「固定画布」这点很关键：所有形状共用同一个 53x70 盒子，切换箭头时
 * 包围盒不跳，版式不会跟着晃。
 *
 * 离线打包：tools/patch/gen_nav_atlas_official.py 按形状语义挑了 8 张原图
 * （直行 / 直行·路口 / 左转 / 右转 / 左前 / 右前 / 掉头左 / 掉头右），
 * 加上官方**没提供**的两个形状（POI 圆点、环岛环，几何生成）打进一张
 * 图集 assets/nav/turn_atlas.webp，5 列 x 2 行 = 10 格，每格 126x136。
 * 官方 53x70 按高度铺满格子（136/70 = 1.9429，宽 103，水平居中），
 * 于是「1 归一化单位 = 140 像素」这个口径与 m97 完全一致：
 *
 *   矢量  translate(cx,cy) + scale(size) + drawPath(单位坐标)
 *   位图  1 单位 = 140 素材像素，一格 = 0.90 x 0.9714 单位
 *   ⇒ dst 以 (cx,cy) 为**格中心**：宽 0.90*size、高 0.9714*size
 *
 * m98 把 dst 的纵向基准从「顶边 + 0.45」改成「格中心对齐 (cx,cy)」：
 * 官方素材的墨迹在格内是居中的（直行 47x98，包围盒中心 (62.5,68) 就是格
 * 中心），而 m97 那套点表墨迹本来偏上 5 素材像素，正好抵消了顶边对齐带来
 * 的 0.0357*size 下沉。直接沿用旧口径会让整批箭头比 m97 低 3px —— 自检
 * 首跑就是这么抓出来的（bbox 33,21,61,81 对期望 33,18,62,78）。
 *
 * 实测墨迹：直行 47x98 素材像素 = 0.336 x 0.700 单位（m97 是 0.329 x 0.686），
 * 差 1%，所以 ClockWidget 里的占位与间距数值一个都没动。
 *
 * 着色：素材离线归一化成「白色 + 原 alpha」（官方辅路原本是纯黑 30%，
 * 归一化后只看 alpha），运行期用 PorterDuff SRC_IN 色滤整片换成白 / 黑，
 * alpha 比例原样保留 —— 正好等于 m82 那四个颜色（夜间 0xFFFFFFFF +
 * 0x3AFFFFFF，白天 0xFF000000 + 0x3A000000）。
 *
 * 编号语义沿用 m79 的协议实证：AUTONAVI_STANDARD_BROADCAST_SEND 的
 * ICON / NEW_ICON 是 int 转向编号（2..20）。官方文件名后缀（0/5/8/20/21/
 * 43/61/63…）与广播编号是**两套空间**，映射按形状语义做，不按数字对。
 * 官方未提供环岛与 POI 图标，11/17/18（进 / 出环岛）用环、10/13/14/15
 * （途经点 / 服务区 / 收费站 / 目的地）用圆点。
 */
public final class NavTurnArrows {

    /** m79 协议里出现过的最大 ICON 编号。 */
    private static final int MAX_ID = 20;

    /** ICON 编号 -> 素材格序号；越界 / 未知编号落到 0（前方直行）。 */
    private static final int[] ICON_SHAPE = {
        0,   //  0 未使用 -> 直行
        1,   //  1 未使用 -> 直行·路口
        2,   //  2 左转
        3,   //  3 右转
        4,   //  4 左前
        5,   //  5 右前
        6,   //  6 左后（掉头左）
        7,   //  7 右后（掉头右）
        6,   //  8 掉头
        0,   //  9 直行
        8,   // 10 途经点（圆点）
        9,   // 11 进环岛
        9,   // 12 出环岛（右）
        8,   // 13 服务区（圆点）
        8,   // 14 收费站（圆点）
        8,   // 15 目的地（圆点）
        1,   // 16 隧道（直行·路口）
        9,   // 17 进环岛
        9,   // 18 出环岛（左）
        7,   // 19 掉头（右）
        0    // 20 顺行
    };

    /** 素材里的形状总数；与图集 5 列 x 2 行对齐，自检会核。 */
    public static final int SHAPE_COUNT = 10;

    // m201：改吃无损 WebP（42,810 B -> 16,624 B）。像素逐点相同——离线用
    // PIL 存 lossless 后再解码回来做 ImageChops 比对，差异为空才换的文件，
    // 所以箭头的墨迹、格位、SRC_IN 色滤口径全都与 PNG 版一模一样。
    // minSdk 23 已包含 WebP 有损/无损解码（API 14 / 18 起），无需回退分支。
    private static final String ASSET = "nav/turn_atlas.webp";
    private static final int COLS = 5;
    private static final int CELL_W = 126;
    private static final int CELL_H = 136;

    /** 1 归一化单位对应的素材像素；官方原图 53x70 的 2 倍。 */
    private static final float UNIT_PX = 140f;
    /** 一格覆盖的几何幅面。 */
    private static final float CELL_U = CELL_W / UNIT_PX;
    private static final float CELL_V = CELL_H / UNIT_PX;

    /**
     * m350：对外公开"一格的高度占 size 的几倍"。
     *
     * <p>为什么必须公开：导航卡的箭头有两条绘制路径 —— 有 {@code s.icon}
     * 时贴一张位图、没有时走 {@link #draw} 矢量。两条路径的**实际墨高不同**：
     * 矢量画的是 {@code CELL_V*size}（0.9714），而位图分支历史写的是
     * {@code 0.94*CELL_U*size}（0.846），差 13%。
     *
     * <p>m350 要把三行文本块的上下沿严格锁到箭头的上下沿，就必须有一个
     * **唯一**的箭头高度口径；各写一份必然会随图片有无而跳动。所以把格子
     * 高度暴露出来，让调用方和这里共用同一个数。
     *
     * <p><b>真值在 {@link cn.aomcarfiled.data.NavTextBlock}</b>：这里只做
     * 转发，不重复定义数字 —— 否则离线断言（纯 javac）没法验，而本类静态
     * 初始化就 new Rect()，在断言环境里会抛 {@code Stub!}。
     */
    public static float cellV() {
        return cn.aomcarfiled.data.NavTextBlock.ARROW_CELL_V;
    }

    /** 格宽占 size 的倍数，同上（位图分支算宽度上限时要用）。 */
    public static float cellU() {
        return cn.aomcarfiled.data.NavTextBlock.ARROW_CELL_U;
    }

    private static Bitmap atlas;
    private static int atlasShapes = -1;

    /** onDraw 期间复用，避免逐帧建对象。 */
    private static final Rect SRC = new Rect();
    private static final RectF DST = new RectF();

    private NavTurnArrows() { }

    /**
     * 载入图集。幂等，构造期（非 onDraw）调用一次即可。
     * 解码失败不抛：{@link #ready()} 会一直是 false，自检会把它揪出来，
     * 桌面端表现是箭头位置留白而不是整卡崩掉。
     */
    public static synchronized void install(Context c) {
        if (ready()) return;
        Bitmap bmp = null;
        try (InputStream in = c.getAssets().open(ASSET)) {
            bmp = BitmapFactory.decodeStream(in);
        } catch (Throwable ignored) {
        }
        if (bmp == null) return;
        int shapes = (bmp.getWidth() / CELL_W) * (bmp.getHeight() / CELL_H);
        if (shapes < SHAPE_COUNT) {
            bmp.recycle();
            return;
        }
        atlas = bmp;
        atlasShapes = shapes;
    }

    /** 素材是否可用；false 时 {@link #draw} 静默跳过。 */
    public static boolean ready() {
        return atlas != null && !atlas.isRecycled();
    }

    /** 自检用：素材里实际切出的形状格数（未就绪为 -1）。 */
    public static int atlasShapes() {
        return atlasShapes;
    }

    /**
     * @param iconId 高德 ICON 编号；&lt;0 / 越界落到默认「前方直行」
     * @param cx,cy  箭头包围盒中心（与矢量版同一基准）
     * @param size   1 归一化单位对应的像素数（等价于矢量版 scale 参数）
     * @param paint  构造期定型的着色 Paint（SRC_IN 色滤，昼夜各一只）
     */
    public static void draw(Canvas cv, int iconId, float cx, float cy, float size,
                            Paint paint) {
        Bitmap bmp = atlas;
        if (bmp == null || bmp.isRecycled()) return;
        int id = (iconId < 0 || iconId > MAX_ID) ? 9 : iconId;
        int shape = ICON_SHAPE[id];
        int col = shape % COLS;
        int row = shape / COLS;
        SRC.set(col * CELL_W, row * CELL_H, col * CELL_W + CELL_W, row * CELL_H + CELL_H);
        // 格中心对齐 (cx,cy)：垂直于「箭头在占位里光学居中」，也不受格高
        // 0.9714 与格宽 0.90 不相等的影响。
        float halfW = CELL_U * size * 0.5f;
        float halfH = CELL_V * size * 0.5f;
        DST.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        cv.drawBitmap(bmp, SRC, DST, paint);
    }
}
