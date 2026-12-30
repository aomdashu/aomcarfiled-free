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
 * m219：车道图标直接用高德车机版的**官方原图**（lane_pdf_0..48）。
 *
 * 素材来源与协议见 data/NavCardStore（EXTRA_DRIVE_WAY JSON 的
 * drive_way_lane_Back_icon 是 int 图标码 0..48，与格律桌面一致）。
 * 49 张原图离线打进一张图集 assets/nav/lane_atlas.webp，7 列 x 7 行、
 * 每格 96x96；墨迹在格内垂直居中（高 58px、y∈[19,76]），所以绘制以
 * 格中心对齐 cx,cy，切换车道时包围盒不跳。
 *
 * 原图是统一深蓝（#2040A0）不透明箭头 + 透明背景，运行期用 PorterDuff
 * SRC_IN 色滤整片换成白 / 淡蓝（推荐 / 非推荐），alpha 比例原样保留。
 * 与 NavTurnArrows 同一套口径，构造期 install 一次、onDraw 零分配。
 */
public final class LaneIcons {

    /** 高德车道图标码有效区间。 */
    private static final int MAX_CODE = 48;

    private static final String ASSET = "nav/lane_atlas.webp";
    private static final int COLS = 7;
    private static final int CELL = 96;
    /** 原图墨迹高 58px（96 画布内 y 19..76），用于按目标墨迹高反算整格尺寸。 */
    private static final float INK_H = 58f;
    private static final float CELL_SCALE = CELL / INK_H;

    private static Bitmap atlas;
    private static final Rect SRC = new Rect();
    private static final RectF DST = new RectF();

    private LaneIcons() { }

    /** 载入图集，幂等；解码失败静默跳过（绘制侧留白，不崩卡）。 */
    public static synchronized void install(Context c) {
        if (atlas != null && !atlas.isRecycled()) return;
        Bitmap bmp = null;
        try (InputStream in = c.getAssets().open(ASSET)) {
            bmp = BitmapFactory.decodeStream(in);
        } catch (Throwable ignored) {
        }
        if (bmp == null) return;
        if (bmp.getWidth() < COLS * CELL || bmp.getHeight() < COLS * CELL) {
            bmp.recycle();
            return;
        }
        atlas = bmp;
    }

    public static boolean ready() {
        return atlas != null && !atlas.isRecycled();
    }

    /**
     * 画一个车道箭头。
     *
     * @param code    drive_way_lane_Back_icon（0..48）；越界落到 0（直行）
     * @param cx,cy   箭头墨迹包围盒中心
     * @param inkH    目标墨迹高度（像素），整格按 96/58 反算
     * @param paint   构造期定型的 SRC_IN 着色 Paint
     */
    public static void draw(Canvas cv, int code, float cx, float cy, float inkH, Paint paint) {
        Bitmap bmp = atlas;
        if (bmp == null || bmp.isRecycled() || cv == null) return;
        int id = (code < 0 || code > MAX_CODE) ? 0 : code;
        int col = id % COLS;
        int row = id / COLS;
        SRC.set(col * CELL, row * CELL, col * CELL + CELL, row * CELL + CELL);
        float cell = inkH * CELL_SCALE;
        float half = cell * 0.5f;
        DST.set(cx - half, cy - half, cx + half, cy + half);
        cv.drawBitmap(bmp, SRC, DST, paint);
    }
}
