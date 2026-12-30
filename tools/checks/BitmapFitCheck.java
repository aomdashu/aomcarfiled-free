import cn.aomcarfiled.data.BitmapFit;

/**
 * m385：封面 contain（自适应缩放、不裁剪）纯数学断言。
 *
 * 用户「音乐封面改成自适应缩放」：封面对非正方形图不再放大裁剪，
 * 而是 contain 缩放完整可见。三处封面调用点（桌面媒体卡/负一屏音乐卡/
 * Dock 封面）走 Ui.drawBitmapRoundFit，其缩放比与居中偏移来自
 * BitmapFit.contain —— 本套件断言的就是这个纯函数。
 */
public final class BitmapFitCheck {
    private static int passed, failed;

    private static void checkf(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name + " | " + detail); }
        else { failed++; System.out.println("FAIL " + name + " | " + detail); }
    }

    private static boolean eq(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** m392：需要覆盖的源图宽高比（正方形/宽图/高图/极端长条/极小图）。 */
    private static final int[] variants = {
            300, 300,   // 正方形
            1000, 500,  // 2:1 宽图
            500, 1000,  // 1:2 高图
            400, 300,   // 4:3 CD 内嵌图（正是用户报的那种）
            1600, 160,  // 10:1 极端长条
            50, 50      // 小图
    };

    public static void main(String[] args) {
        // ---- ① contain 取 min：宽图/高图都完整可见 ----
        BitmapFit.Fit f = BitmapFit.contain(1000, 500, 0, 0, 200, 200);
        // 宽图：scale=min(200/1000,200/500)=0.2，画 200×100，上下居中留白各 50
        checkf("宽图 contain：宽占满、高等比",
                f != null && eq(f.width, 200) && eq(f.height, 100),
                f == null ? "null" : f.width + "×" + f.height + "（期望 200×100）");
        checkf("宽图上下留白均分各 50",
                f != null && eq(f.top, 50) && eq(f.left, 0),
                f == null ? "null" : "top=" + f.top + " left=" + f.left);

        f = BitmapFit.contain(500, 1000, 0, 0, 200, 200);
        // 高图：scale=0.2，画 100×200，左右居中留白各 50
        checkf("高图 contain：高占满、宽等比",
                f != null && eq(f.width, 100) && eq(f.height, 200),
                f == null ? "null" : f.width + "×" + f.height + "（期望 100×200）");
        checkf("高图左右留白均分各 50",
                f != null && eq(f.left, 50) && eq(f.top, 0),
                f == null ? "null" : "left=" + f.left + " top=" + f.top);

        // ---- ② 正方形图：铺满无留白（与旧 center-crop 视觉一致） ----
        f = BitmapFit.contain(300, 300, 0, 0, 150, 150);
        checkf("正方形图铺满框、无留白",
                f != null && eq(f.left, 0) && eq(f.top, 0)
                        && eq(f.width, 150) && eq(f.height, 150),
                f == null ? "null" : f.width + "×" + f.height + "@" + f.left + "," + f.top);

        // ---- ③ 与 center-crop 的区别：不放大裁剪 ----
        // 框 100×100，源 50×25：crop 会画 100×50（放大），contain 画 100×50（已占满宽）
        f = BitmapFit.contain(50, 25, 0, 0, 100, 100);
        checkf("小图放大到框宽、不裁剪",
                f != null && eq(f.width, 100) && eq(f.height, 50) && eq(f.top, 25),
                f == null ? "null" : f.width + "×" + f.height + " top=" + f.top);
        // 框 100×100，源 200×300：crop 放大到 100×150 裁掉 50，contain 缩到 66.7×100
        f = BitmapFit.contain(200, 300, 0, 0, 100, 100);
        checkf("大图缩小完整可见（crop 会裁）",
                f != null && eq(f.width, 66.667f) && eq(f.height, 100),
                f == null ? "null" : f.width + "×" + f.height + "（期望 66.7×100）");

        // ---- ④ 非零原点：框不在 (0,0) 时偏移正确 ----
        f = BitmapFit.contain(1000, 500, 40, 60, 200, 200);
        checkf("框原点 (40,60)：绘制区平移跟随",
                f != null && eq(f.left, 40) && eq(f.top, 110),
                f == null ? "null" : "left=" + f.left + " top=" + f.top + "（期望 40,110）");

        // ---- ⑤ 非法输入返回 null（不画） ----
        checkf("零尺寸源图返回 null", BitmapFit.contain(0, 500, 0, 0, 200, 200) == null, "sw=0");
        checkf("零尺寸框返回 null", BitmapFit.contain(1000, 500, 0, 0, 0, 200) == null, "dw=0");
        checkf("负尺寸源图返回 null", BitmapFit.contain(-5, 500, 0, 0, 200, 200) == null, "sw<0");

        /*
         * ---- m392：cover（center-crop 铺满）—— 用户「音乐封面存在裁剪，
         * 要始终保持封面为正方形」。
         *
         * 断言锚在需求上：无论源图什么宽高比，绘制矩形必须**恒等于正方形框**，
         * 这才是"封面永远正方形"。只验 scale 会把实现抄一遍，验不出形状。
         */
        for (int i = 0; i < variants.length; i += 2) {
            int sw = variants[i], sh = variants[i + 1];
            BitmapFit.Fit c = BitmapFit.cover(sw, sh, 0, 0, 200, 200);
            checkf("cover " + sw + "×" + sh + " 源图 → 绘制区恒为正方形框",
                    c != null && eq(c.width, 200) && eq(c.height, 200)
                            && eq(c.left, 0) && eq(c.top, 0),
                    c == null ? "null" : c.width + "×" + c.height + "@" + c.left + "," + c.top);
        }
        // 非方形框（防御：万一将来框不是正方形）也应被完全填满
        BitmapFit.Fit wide = BitmapFit.cover(300, 300, 10, 20, 120, 80);
        checkf("cover 也铺满非方形框（普适性）",
                wide != null && eq(wide.width, 120) && eq(wide.height, 80)
                        && eq(wide.left, 10) && eq(wide.top, 20),
                wide == null ? "null" : wide.width + "×" + wide.height);
        checkf("cover 零尺寸源图返回 null", BitmapFit.cover(0, 500, 0, 0, 200, 200) == null, "sw=0");
        checkf("cover 零尺寸框返回 null", BitmapFit.cover(1000, 500, 0, 0, 0, 200) == null, "dw=0");

        System.out.println("SUMMARY bitmapfit " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private BitmapFitCheck() {}
}
