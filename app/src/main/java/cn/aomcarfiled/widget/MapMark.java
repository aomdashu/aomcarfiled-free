package cn.aomcarfiled.widget;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * 地图位的标识图形：高德那只纸飞机（m94）。
 *
 * 原来这里是一个绿色的定位水滴——通用、但和"这块会拉起高德"没有关系。换成
 * 高德的图标之后，桌面上这块留白和外面那块悬浮地图一眼就能对上。
 *
 * 不用位图：图标要在 10dp（版式缩略图）到 34dp（三卡布局）之间连续缩放，
 * 位图要么糊要么得铺好几套；也不用字体字形（车机字体里没有这个码位）。
 * 三块面用 Path 量出来，读数是 288px 官方图标逐像素扫的，原点在图形左上、
 * 尺寸 162×159，所以 draw 只认一个 size：
 *
 *   上表面（亮蓝）  A 右上尖 → B 左翼尖 → 弧 → C，再沿折缝的弧回到 A
 *   折面（深蓝）    A 沿同一条弧到 C，底下收出一个向下的折角尖 T
 *   右翼（亮蓝）    A → 折缝交点 R → 右下尖 E
 *
 * 底部 T 与右翼之间那道白缝是原图里本来就有的（机腹折进去的暗面），照抄，
 * 不要"补"成实心——补了就变成一块三角形色块，不像纸飞机了。
 */
public final class MapMark {

    /** 官方图标的两个颜色，取像素众数：#0085FE 主面 / #0055F0 折面。 */
    public static final int FACE = 0xFF0085FE;
    public static final int FOLD = 0xFF0055F0;

    /** 图形原始读数：宽 162、高 159（等比，近似正方形）。 */
    private static final float W = 162f;
    private static final float H = 159f;

    private static final Path UPPER = new Path();
    private static final Path FOLD_PATH = new Path();
    private static final Path WING = new Path();

    private MapMark() {
    }

    /**
     * 以 (cx, cy) 为图形中心画一只纸飞机，size 是外接正方形的宽。
     *
     * 三个 Path 是静态复用的，只允许在主线程画（桌面地图位、版式缩略图都在
     * UI 线程），onDraw 里不产生新对象。
     */
    public static void draw(Canvas cv, float cx, float cy, float size, Paint face, Paint fold) {
        if (cv == null || size <= 0f || face == null || fold == null) return;
        float f = size / W;
        float ox = cx - size * 0.5f;
        float oy = cy - H * 0.5f * f;

        // 三个点表都是**相对左上角**的读数（原图绝对坐标减 56/66），所以
        // 右上的 A 正好落在 (W,0)、右下的 E 落在 (W,H)。
        // 上表面：右上尖 → 左翼尖 → 下内点，再顺着折缝的弧回去
        UPPER.reset();
        UPPER.moveTo(ox + 162f * f, oy + 0f);
        UPPER.lineTo(ox + 0f, oy + 83f * f);
        UPPER.quadTo(ox + 27f * f, oy + 96f * f, ox + 54f * f, oy + 124f * f);
        UPPER.quadTo(ox + 92f * f, oy + 62f * f, ox + 162f * f, oy + 0f);
        UPPER.close();

        // 折面：共享那条折缝弧，底部折角 T 与右翼之间留出原图的白缝
        FOLD_PATH.reset();
        FOLD_PATH.moveTo(ox + 162f * f, oy + 0f);
        FOLD_PATH.quadTo(ox + 92f * f, oy + 62f * f, ox + 54f * f, oy + 124f * f);
        FOLD_PATH.lineTo(ox + 62f * f, oy + 147f * f);
        FOLD_PATH.lineTo(ox + 77f * f, oy + 128f * f);
        FOLD_PATH.lineTo(ox + 66f * f, oy + 120f * f);
        FOLD_PATH.close();

        // 右翼：与折面共享 A-R 边，R 往下与底部的白缝分开
        WING.reset();
        WING.moveTo(ox + 162f * f, oy + 0f);
        WING.lineTo(ox + 66f * f, oy + 120f * f);
        WING.lineTo(ox + 131f * f, oy + 159f * f);
        WING.close();

        // 折面最后画：它压在两条共享边上，能盖掉相邻面抗锯齿留下的细缝
        cv.drawPath(WING, face);
        cv.drawPath(UPPER, face);
        cv.drawPath(FOLD_PATH, fold);
    }
}
