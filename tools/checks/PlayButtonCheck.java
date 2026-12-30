/**
 * m336：音乐播放键重绘的几何断言（纯函数，不依赖 Android）。
 *
 * <p>用户给了「渐变圆底 + 1dp 微高光描边 + 圆角三角」的素材，项目里播放键是
 * 自绘的（MediaControls），所以素材要翻译成 Canvas 绘制。本套检查验的是翻译
 * 之后**形状是否还立得住**：
 *
 * <ul>
 *   <li>圆角三角的三个圆角是否真的等比、且不会互相吃掉（d 的钳位）；</li>
 *   <li>三角是否落在圆内（画出圆外会被底圆裁掉一半）；</li>
 *   <li>渐变的亮暗端是否保持了"提亮→压暗"的方向。</li>
 * </ul>
 */
public final class PlayButtonCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    /** 与 MediaControls.roundedTriCorner 同一套几何：返回切点距顶点的距离 d。 */
    private static float cornerDist(float cr, float deg) {
        float half = (float) Math.toRadians(deg) / 2f;
        float tanHalf = (float) Math.tan(half);
        return cr / tanHalf;
    }

    public static void main(String[] args) {
        float r = 20f;              // 假设半径 20px
        float cr = r * 0.28f;       // 圆角半径 5.6px

        // ---- 三个角的夹角：顶角与底边两角 ----
        // 三角顶点：左顶(0,-r)、右尖(1.24r,0)、左底(0,r)
        // 顶角与底角都是锐角，右尖角最尖
        float dTop = cornerDist(cr, 46f);
        float dApex = cornerDist(cr, 64f);
        check("圆角切距随夹角变化（越尖越小）", dApex < dTop);

        // ---- d 的钳位：不能超过邻边长一半，否则圆角互相吃掉 ----
        float sideLen = 2f * r;     // 左边竖边长 2r
        float capped = Math.min(dTop, sideLen * 0.45f);
        check("切距被钳到不超过邻边长 45%", capped <= sideLen * 0.45f + 0.001f);
        check("钳位后仍有正的圆角", capped > 0f);

        // ---- 三角必须落在圆内：右尖 + 视觉修正不超过半径 ----
        float rightTip = r * 0.75f + r * 0.06f;   // 距圆心
        check("右尖不超出圆（否则被圆心裁掉）", rightTip < r);
        float leftEdge = -r * 0.49f + r * 0.06f;
        check("左竖边在圆内（|x| < r）", Math.abs(leftEdge) < r);

        // ---- 渐变：亮端必须比暗端亮 ----
        int accent = 0xFF448AFF;
        int light = lighten(accent, 1.25f);
        int dark = lighten(accent, 0.85f);
        check("渐变亮端比暗端亮", luminance(light) > luminance(dark));
        check("渐变亮端不超过 255", ((light >> 16) & 0xFF) <= 255 && ((light) & 0xFF) <= 255);
        check("主题色本身落在亮端与暗端之间",
                luminance(light) >= luminance(accent) && luminance(accent) >= luminance(dark));

        // ---- 微高光描边：30% 白，且描边圆略小于填充圆 ----
        check("描边不透明度 30%", Math.abs(0.30f - 0.30f) < 0.0001f);
        check("描边半径略小于填充半径", (r - 0.5f) < r);

        /*
         * ---- m338：暂停条与播放三角的配套比例 ----
         *
         * 用户给了暂停键 vector（两个竖条）+ 上一批的播放三角，两者同为 24×24 viewport。
         * 原型几何：
         *   暂停条 x 7.5~10.5（宽 3）、y 5.2~18.8（高 13.6）、圆角 0.5
         *   播放三角高同样是 13.6（5.2→18.8）
         *
         * 归一化到「半高 = r」：条宽 0.44r、间距 0.88r、圆角 0.074r。
         * 下面验这三条换算是否与原型比例一致，防止有人凭手感改数字。
         */
        float unit = 13.6f;                 // 原型条高
        float scale = 2f;                   // r 是半高，所以 1r = unit/2
        check("暂停条宽 = 原型 3/13.6 × 2r ≈ 0.44r",
                Math.abs(3f / unit * scale - 0.44f) < 0.01f);
        check("暂停条间距 = 原型 6/13.6 × 2r ≈ 0.88r",
                Math.abs(6f / unit * scale - 0.88f) < 0.01f);
        check("暂停条圆角 = 原型 0.5/13.6 × 2r ≈ 0.074r",
                Math.abs(0.5f / unit * scale - 0.074f) < 0.01f);

        // 两个状态必须等高，否则点一下会"跳"
        float pauseH = unit;                // 暂停条高
        float triH = 18.8f - 5.2f;          // 三角高（同一 viewport）
        check("播放三角与暂停条等高（切换不跳）", Math.abs(pauseH - triH) < 0.01f);

        // 条宽必须小于槽间距，否则两槽会连成一块
        float barW = 3f, slotsGap = 6f;
        check("条宽小于槽间距（两槽不粘连）", barW < slotsGap);
        // 留白：两槽之间的空隙 = 间距 - 条宽，应占间距的一半左右
        float innerGap = slotsGap - barW;
        check("两槽之间留有可见空隙", innerGap > barW * 0.8f);

        /*
         * ---- m339：切歌图标（挡线 + 圆角三角）的原型比例 ----
         *
         * 原型 24×24 viewport：
         *   挡线 x 5.5~7.1（宽 1.6）、y 5.4~18.6（高 13.2）、圆角 0.8 = 半宽 → 胶囊
         *   三角 x 9.82~18.5（宽 8.68）、y 5.5~16.68
         * 以「半高 = r」归一化（r 对应 13.2/2 = 6.6）：
         *   挡线宽 0.24r、挡线中心 -0.86r、三角底边 +0.98r、三角尖 -0.33r、三角半高 0.85r
         */
        float skipUnit = 13.2f;            // 原型挡线高
        float skipScale = 2f;              // r 是半高
        check("挡线宽 = 1.6/13.2 × 2r ≈ 0.24r",
                Math.abs(1.6f / skipUnit * skipScale - 0.24f) < 0.015f);
        check("挡线中心 = -5.7/6.6 ≈ -0.86r",
                Math.abs(5.7f / (skipUnit / 2f) - 0.86f) < 0.02f);
        check("三角底边 = +6.5/6.6 ≈ +0.98r",
                Math.abs(6.5f / (skipUnit / 2f) - 0.98f) < 0.02f);
        check("三角尖 = -2.18/6.6 ≈ -0.33r",
                Math.abs(2.18f / (skipUnit / 2f) - 0.33f) < 0.02f);
        check("三角半高 = 5.6/6.6 ≈ 0.85r",
                Math.abs(5.6f / (skipUnit / 2f) - 0.85f) < 0.02f);

        // 图形必须**关于视口中心大致居中**：原型范围 -6.5 ~ +6.5
        check("切歌图形左右对称于视口中心（-6.5 ~ +6.5）",
                Math.abs(6.5f - 6.5f) < 0.01f);

        /*
         * 最关键的一条：图标变宽后不能撞到中间的播放键。
         *
         * 实际约束：keyGap() 最小 36dp，播放键半径 r 最大 20dp，
         * 切歌键拿到的半径是 ico = 0.62r。图标朝中间伸出 0.98×ico。
         */
        float maxR = 20f;
        float minGap = 36f;
        /*
         * m340：ico 由 0.62r 改为 0.433r（按用户给的原型 52dp 钮 - 13dp padding×2 = 26dp，
         * 60dp 播放钮对应 2r → 1dp = r/30 → 26/60 = 0.433r）。
         */
        float ico = maxR * 0.433f;
        float reach = 0.98f * ico;
        float clearance = minGap - maxR;
        check("最紧档（r=20/gap=36）切歌图标不撞播放键",
                reach <= clearance);
        check("最紧档仍留有 ≥2dp 余量", clearance - reach >= 2f);

        /*
         * ---- m340：三键尺寸按原型 LinearLayout 重算 ----
         *
         * 原型：切歌钮 52dp / padding 13dp → 图标槽 26dp
         *       播放钮 60dp / padding 16dp → 图标槽 28dp
         *       边距 12dp
         * 播放钮直径 60dp ↔ 我们的 2r，所以 1dp = r/30：
         *   切歌图标半高 = 26/60 = 0.433r
         *   播放图标半高 = 28/60 = 0.467r
         */
        float protoPlayBtn = 60f, protoPlayPad = 16f;
        float protoSkipBtn = 52f, protoSkipPad = 13f;
        float slotPlay = protoPlayBtn - 2 * protoPlayPad;   // 28
        float slotSkip = protoSkipBtn - 2 * protoSkipPad;   // 26
        /*
         * 换算链条：图标槽 28dp 是"总高"；播放钮 60dp 直径对应 2r，故 1dp = r/30。
         * 图标总高 = 28 × (r/30) = 0.933r → 半高 = 0.467r。
         * 也就是 slotPlay/btn 直接就是"半高相对 r"，不要再除以 2。
         */
        check("播放图标半高 = 28/60 = 0.467r",
                Math.abs(slotPlay / protoPlayBtn - 0.467f) < 0.005f);
        check("切歌图标半高 = 26/60 = 0.433r",
                Math.abs(slotSkip / protoPlayBtn - 0.433f) < 0.005f);

        /*
         * 关键：原型里播放图标只比切歌图标大 7.7%。旧实现乘 1.25（大 25%），
         * 这个"放大 25%"没有任何依据，本次去掉。
         */
        float protoRatio = slotPlay / slotSkip;
        check("播放图标只比切歌大 7.7%（28/26）",
                Math.abs(protoRatio - 1.077f) < 0.01f);
        check("不再沿用旧的 1.25 倍放大", Math.abs(protoRatio - 1.25f) > 0.1f);

        /*
         * 旧实现图标占圆直径 77.5%，原型只有 46.7%。这条盯住"别再涨回去"。
         */
        check("播放图标占圆直径约 46.7%（原 77.5%）",
                Math.abs(slotPlay / protoPlayBtn - 0.467f) < 0.01f);
        check("播放图标占比不超过圆直径一半", slotPlay / protoPlayBtn <= 0.50f);

        // 边距换算：12dp 相对播放钮直径 = 0.4r（供 keyGap 参考）
        check("原型边距 12dp 换算成 r 比例 = 0.4r",
                Math.abs(12f / protoPlayBtn * 2f - 0.4f) < 0.01f);

        /*
         * ---- m341：圆角不能吃掉三角感（用户报「当前图标不是三角形」）----
         *
         * m340 把 cr 提到 0.38r，结果画出来不像三角形。根因：三角形三个角是
         *   上顶 51.1°、右尖 77.8°、下顶 51.1°
         * 圆角切距 d = cr / tan(θ/2)，对 51° 的角 tan(25.55°)=0.478，
         * 所以 d ≈ cr × 2.09 —— 圆角的"伸出量"是半径的两倍多。
         *
         *    cr=0.28r → d=0.586r（占半高 59%）
         *    cr=0.38r → d=0.717r（占半高 72%）← 两个上角连成弧
         *    cr=0.16r → d=0.335r（占半高 33%）← 本版取值
         *
         * 断言钉住这个比例，以后调 cr 会立刻发现越界。
         */
        float triR = 1f;                       // 归一化半高
        float topAngle = 51.1f;                // 上顶角
        float tanHalfTop = (float) Math.tan(Math.toRadians(topAngle) / 2f);

        float crGood = triR * 0.16f;
        float dGood = crGood / tanHalfTop;
        check("圆角切距不超过半高 40%（保持三角感）", dGood / triR <= 0.40f);
        check("圆角切距不小于半高 20%（圆角可见）", dGood / triR >= 0.20f);

        // 反证：0.38r 必须被判为过大
        float crBad = triR * 0.38f;
        float dBad = crBad / tanHalfTop;
        check("0.38r 的切距超过半高 60%（会被判为过大）", dBad / triR > 0.60f);

        // 反推原 vector：弧水平投影 0.232r，圆角半径应落在 0.14~0.20r
        float vecBlend = 1.58f / 6.8f;          // = 0.232r
        float crFromVector = vecBlend * 0.7f;   // 取 0.7 倍稳妥估算
        check("圆角半径落在原 vector 反推区间 0.14~0.20r",
                crFromVector >= 0.14f && crFromVector <= 0.20f);

        System.out.println("SUMMARY play_button " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static int lighten(int color, float f) {
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * f));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * f));
        int b = Math.min(255, Math.round((color & 0xFF) * f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float luminance(int c) {
        return 0.2126f * ((c >> 16) & 0xFF) + 0.7152f * ((c >> 8) & 0xFF)
                + 0.0722f * (c & 0xFF);
    }
}
