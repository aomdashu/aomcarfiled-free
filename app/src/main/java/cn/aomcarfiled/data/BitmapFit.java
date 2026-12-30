package cn.aomcarfiled.data;

/**
 * 封面缩放纯数学：m385 引入 contain，m392 改为 center-crop 为主（用户
 * 「音乐封面存在裁剪，要始终保持封面为正方形」）。
 *
 * <p>为什么单独成类：绘制在 {@code Ui.drawBitmapRoundFit} 里，但那个类一碰
 * android.graphics 就是 Stub! 离线跑不了（见 NavTextBlock 的教训）。
 * 缩放比与居中偏移是纯算术，抽出来离线可断言：
 *
 * <pre>
 *   scale = min(dw/sw, dh/sh)   —— contain，整图完整可见
 *                 （center-crop 是 max，放大到覆盖、超出裁掉）
 *   绘制矩形以框中心为对称轴居中，单侧留白
 * </pre>
 */
public final class BitmapFit {
    private BitmapFit() {}

    /** 矩形：left/top/width/height，单位 px。 */
    public static final class Fit {
        public final float left, top, width, height;
        public Fit(float left, float top, float width, float height) {
            this.left = left; this.top = top; this.width = width; this.height = height;
        }
    }

    /**
     * 源图 (sw×sh) 按 contain 缩放并居中进目标框 (dw×dh，左上角 ox,oy)。
     * 返回实际绘制矩形。任一输入非正数返回 null（不画）。
     */
    /**
     * m392：center-crop —— 取 max 缩放铺满目标框，超出部分裁掉。
     *
     * <h4>为什么改回 crop（用户 2026-12-04）</h4>
     *
     * m385 为了让非方形封面「完整可见」改用 contain：整图缩进框内、单侧留白。
     * 但封面框是**正方形**，4:3 的 CD 内嵌图 contain 后只占 192×144，上下
     * 各留 24px 底色 —— 用户看到的封面成了一个横向矩形，"不是正方形"。
     * 而封面是版面里的视觉锚点，形状不稳比裁掉边缘更难看。
     *
     * 所以改回 crop：正方形框永远被填满，封面位恒为正方形。
     * 代价是宽图的左右、高图的上下会被裁掉一部分（原图边缘），
     * 这是封面类 UI 的通行做法（系统锁屏、各家播放器都这么画）。
     *
     * 返回的是**被绘制矩形**（等于目标框）；裁剪由 shader 的缩放矩阵自然
     * 完成，不额外建 Rect。
     */
    public static Fit cover(float sw, float sh, float ox, float oy, float dw, float dh) {
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return null;
        // max：放大到覆盖整个目标框，短边溢出
        float scale = Math.max(dw / sw, dh / sh);
        // 绘制矩形恒等于目标框（框被填满，故封面形状 = 框形状 = 正方形）
        return new Fit(ox, oy, dw, dh);
    }

    /**
     * m385：contain（整图完整可见、单侧留白）。m392 起不再是封面主路径，
     * 保留给"必须完整显示整张图"的场合与既有断言。
     */
    public static Fit contain(float sw, float sh, float ox, float oy, float dw, float dh) {
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return null;
        float scale = Math.min(dw / sw, dh / sh);
        float w = sw * scale, h = sh * scale;
        // 以框中心为轴居中：留白均分两侧
        float left = ox + (dw - w) / 2f;
        float top = oy + (dh - h) / 2f;
        return new Fit(left, top, w, h);
    }
}
