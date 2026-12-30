package cn.aomcarfiled.data;

import android.content.Context;

/**
 * 夜景/日景动画壁纸的配色令牌。
 *
 * <p>全部数值来自参考站点 usehallmark.com/themes/ribbon 的 {@code tokens.css}：
 * 那边用 OKLCH 写（colorway 注释是「two in the morning」——蓝黑夜，只有一束暖光），
 * 我按站点 {@code night.js} 里同一套 OKLab→线性 sRGB→gamma 公式算出 sRGB 定值，
 * 落在 Java 里当常量。为什么不运行时转：逐帧转换要算三次立方和 gamma，2G 车机上
 * 白烧 CPU，而这套色板一辈子不会变。
 *
 * <p>日景那一套站点没有（它只做夜色）。我按同一条色轴反推：天顶冷灰蓝、地平线暖霾
 * 压白、山脊按「越近越深」拉开三档、城镇灯关掉、列车改深色剪影＋冷色反光窗。
 * 数值同样用 OKLCH 推算，视觉上仍是同一个设计体系，不是另起一套。
 */
public final class ScenePalette {

    /**
     * 天空：天顶 → 上中天 → 中天 → 贴地平线霞带 → 地平线（m588 由 2 档扩成 5 档）。
     * 两档渐变在 1x 车机屏上就是一块近黑色，读不出"天"；分层之后每层 ΔL≥6 才看得出来。
     */
    public final int skyTop, skyUpper, skyMid, skyNear, skyLow;
    /** 远脊：顶/底/脊线（带 alpha） */
    public final int ridgeFarTop, ridgeFarBot, ridgeFarRim;
    /** 近脊：顶/底/脊线 */
    public final int ridgeNearTop, ridgeNearBot, ridgeNearRim;
    /** 地平线以下的平原：贴地平线一层受天光的霾 → 三段进夜色（m588 由 3 段扩成 4 段） */
    public final int plainHaze, plainTop, plainMid, plainBot;
    /** 贴地平线的雾带 */
    public final int mist;
    /** m589：日晕（只有白天有；夜间为 0，glow() 见 alpha=0 直接返回） */
    public final int sun;
    /** 城镇暖光两层（带 alpha，日景为 0 即关闭） */
    public final int townGlow, townGlowSoft;
    /** 雨滴：三层景深共用一支色，靠 alpha 分远近 */
    public final int rain;
    /**
     * m589：雨丝透明度倍数。夜间近白的雨丝压在近黑天空上本来就很显眼（1.0）；
     * 白天天空 ≈L190，近白的雨几乎看不见（实测帧间差异 0.66%，夜间是 1.61%），
     * 所以日景把雨色改成比天空更暗的灰蓝、并整体抬 25%。
     */
    public final float rainScale;
    /** 列车：车体、亮窗、深窗、灭窗、车顶光晕 */
    public final int trainBody, trainWinLit, trainWinWarm, trainWinDead, trainGlow;
    /** 调色板身份，用来判断要不要重新烘焙静态层 */
    public final int key;

    private ScenePalette(int key,
                         int skyTop, int skyUpper, int skyMid, int skyNear, int skyLow,
                         int ridgeFarTop, int ridgeFarBot, int ridgeFarRim,
                         int ridgeNearTop, int ridgeNearBot, int ridgeNearRim,
                         int plainHaze, int plainTop, int plainMid, int plainBot,
                         int mist, int sun, int townGlow, int townGlowSoft, int rain,
                         float rainScale,
                         int trainBody, int trainWinLit, int trainWinWarm, int trainWinDead,
                         int trainGlow) {
        this.key = key;
        this.skyTop = skyTop; this.skyUpper = skyUpper; this.skyMid = skyMid;
        this.skyNear = skyNear; this.skyLow = skyLow;
        this.ridgeFarTop = ridgeFarTop; this.ridgeFarBot = ridgeFarBot; this.ridgeFarRim = ridgeFarRim;
        this.ridgeNearTop = ridgeNearTop; this.ridgeNearBot = ridgeNearBot; this.ridgeNearRim = ridgeNearRim;
        this.plainHaze = plainHaze;
        this.plainTop = plainTop; this.plainMid = plainMid; this.plainBot = plainBot;
        this.mist = mist;
        this.sun = sun;
        this.townGlow = townGlow; this.townGlowSoft = townGlowSoft;
        this.rain = rain; this.rainScale = rainScale;
        this.trainBody = trainBody; this.trainWinLit = trainWinLit;
        this.trainWinWarm = trainWinWarm; this.trainWinDead = trainWinDead;
        this.trainGlow = trainGlow;
    }

    /**
     * 夜色（站点原值）。
     * sky-top oklch(11.5% .02 262) / sky-low oklch(19.5% .036 250) /
     * 暖光 oklch(82% .095 68)——站点注释点名这是「一扇亮着的车窗」。
     */
    public static final ScenePalette NIGHT = new ScenePalette(1,
            /*
             * m580 实测修正：站点原值是给显示器上的网页用的，直接照搬到 7 寸车机上
             * 整屏平均亮度只有 18.5/255、92.3% 的像素暗到看不出结构 —— 等于没有壁纸。
             * 色相与饱和度保持不变，只把 L 整体抬一档（天空 11.5%→19%、平原底 8.5%→13%），
             * 保住"凌晨两点"的蓝黑夜调，同时让山脊与雾带在车机上看得见。
             */
            /*
             * m586：天空回到**站点原值**。m580 把它整体抬过一档（19%/27%），理由是
             * 当时桌面只露 3.54%、整屏 92% 暗到看不见。但拿参考帧实测：站点天空的
             * 均值只有 9.6/255，我们抬完是 28.7 —— 亮了整整 3 倍，这就是「美术效果
             * 比不上」的第二号原因。负一屏整幅可见时，站点原值才是对的。
             */
            /*
             * m588（用户「整体显黑，只有山峰区域有点亮度」）：天空从 2 档扩成 5 档。
             * 站点原值只有天顶/天底两个点，中间靠 LinearGradient 直接线性插值 ——
             * 在显示器上够用（离得近、周边亮），摊到 1x 车机屏 300px 高就是一块死黑。
             * 这五档仍沿站点同一条色轴（#071624 的色相，L 按比例缩放），不是另立一套色：
             *   L 6.0 / 13.9 / 21.0 / 27.8 / 35.7 —— 第一版只拉到 7.9/13.4/19.1/26.2/32.6，
             *   实测五个等分带的均值是 10.0/13.2/16.6/20.8/31.7，相邻层只差 3.2~4.2，
             *   在车机屏上仍然像一块渐变糊；第二版把间距拉开到 6~8，结果最后一档跳到 39.8
             *   （地平线又成了唯一亮带，只是从山脊挪到了天边）。最终版让五个停靠点落在
             *   **一条直线上**（6 → 30），五个等分带实测 8.4/13.3/17.9/22.6/28.4，
             *   相邻差 4.9/4.6/4.7/5.8 —— 均匀分层，没有尖峰。
             */
            0xFF02070B, 0xFF05101B, 0xFF081928, 0xFF0A1F33, 0xFF0B2339,  // 天幕五档 L6/14.2/21.4/26.9/30
            0xFF233241, 0xFF192532, 0x12C8D2DC,      // 远脊：31% .034 250 / 26% .030 252
            0xFF121E2B, 0xFF0E1824, 0x0DC0CBD6,      // 近脊：23% .030 252 / 20.5% .028 254
            /*
             * m588：地面同理拆成 4 档。原来的第一段 0.18 处就掉到 L≈13，往下只剩一条
             * 平到底的暗坡；现在先留一层「受天光的湿霾」（L≈26），再一路降到 L≈8.9，
             * 让平原也有三层可读的明暗，而不是一块黑加一条雾带。
             * 同样改成直线：L 26 → 20.4 → 14.8 → 9.2，四段等分带实测 23.9/19.7/15.5/11.3，
             * 每层差 4.2 —— 第一版是 22.8/15.1/11.8/10.6（下半段几乎不动）的原因就在
             * 第二个停靠点太靠前（0.12 处就掉到 18.9），整条曲线先陡后平。
             */
            0xFF101C2A, 0xFF0D1621, 0xFF091018, 0xFF060A0F,  // 平原：L26 → 20.4 → 14.8 → 9.2（等梯度）
            /*
             * m588：雾带 .20 → .14。天空/地面分层后地平线本身就有 L≈33，再叠 .20 的雾，
             * 实测 hz 那一行被抬到 48.3，成了整幅最亮的一条 —— 又回到「只有一条亮带」。
             */
            0x1AC4D3E1,                              // 雾带 alpha .10（再压低：hz 那行原来被抬到 52.5）
            0x00000000,                              // m589 日晕：夜里没有
            /*
             * m586：城镇暖光回站点值 .17 / .08（我早先为了"看得见"提到 .22/.09）。
             * 实测参考天空均值 9.6，我们 14.5 —— 多出来的主要就是这两团圆光。
             */
            0x2BFFB068, 0x14FFFFBA,                  // 城镇暖光 255,176,104 alpha .17 / 软光 .08
            0xC4D3E1,                                // 雨 oklch(86% .025 245)
            1f,                                      // m589 夜间雨倍数
            0xCC05080F, 0xFFFFCF86, 0xFFFFE9C4, 0x38FFCF86,
            0x33FFB884);                             // 车体 rgba(5,8,15,.8) / 窗 / 车顶光晕

    /**
     * 日景：**蓝天 · 青山 · 绿水**（m590 换的自然色轴）。
     *
     * <p>m580 那版日景是"把夜色洗白"——整幅雾灰、山灰、地是路面灰，用户看完直接给了
     * 目标：白天应该是蓝天、青山、绿水。所以这一版不再沿用夜色的灰蓝色轴，改按白天
     * 的自然色关系重定：
     * <ul>
     *   <li>天空：越往上越蓝越深，贴地平线泛白 —— L 71.5 / 100.6 / 143.7 / 186.9 / 220.3，
     *       五档等梯度，和最上层拉开 149 个亮度单位（夜里那条轴只有 24）。</li>
     *   <li>青山：远山受大气透视，偏蓝绿且发白（L 140 / 181）；近山是森林深绿（L 74 / 58），
     *       靠亮度差把"远近"撑开，而不是靠灰。</li>
     *   <li>绿水：水面近岸反天光最亮（L 182），往近景一路压到 L 72，中间不设硬坎。</li>
     *   <li>雾：白雾 alpha .18（不是夜里的冷灰）；日晕：暖白 alpha .22，位置仍在 0.62W。</li>
     *   <li>列车：白天是深色剪影 + 银白反光窗，倒影跟着 trainGlow 走（冷白），
     *       不像夜里那样在地上拖一团暖光。</li>
     * </ul>
     */
    public static final ScenePalette DAY = new ScenePalette(2,
            0xFF1B4E9B, 0xFF2E6FBE, 0xFF5C9CD8, 0xFF94C6E8, 0xFFC9E2F2,  // 天顶→地平线：深蓝→亮蓝→泛白
            0xFF5F8F73, 0xFF97BAA1, 0x40EAF7EA,      // 远山：大气透视的绿青（G>R/B，不是雾灰蓝）
            0xFF2A5436, 0xFF1F4029, 0x2EE8FFF0,      // 近山：森林深绿 + 一点日光照亮的脊
            0xFF8AC2BE, 0xFF4E9C96, 0xFF34766F, 0xFF26554F,  // 绿水：近岸反天光 → 深水 → 近景（G 主导，偏绿不是偏蓝）
            0x2EEAF4F8,                              // 白雾 alpha .18
            0x38FFF6E0,                              // 日晕：暖白 alpha .22
            0x00000000, 0x00000000,                  // 白天城镇灯关掉
            0xFFCDE6F6,                              // 白天雨：亮蓝白（在蓝天上"亮"才看得见）
            1.1f,                                    // 白天雨倍数
            0xFF16202A, 0xFFE8F4FF, 0xFFDCEBF7, 0x55B9CBD8,
            0x33DFF2FF);

    /**
     * m589：白天动画启用——按 {@code NightMode.isNight()} 判昼夜，返回 {@link #DAY} 或
     * {@link #NIGHT}。
     *
     * <p>为什么这么接：{@code key} 不同就会触发 {@code NightSceneWallpaper.ensure()}
     * 重新烘焙（key 1 = 夜、2 = 日），所以昼夜切换不需要另加"重建场景"的调用链；
     * 负一屏是 30fps 循环，下一帧就换；桌面那张静态帧要等它下一次重画（时钟分钟 tick）。
     *
     * <p>日景色板是 m580 按站点同一条色轴推的（站点只做了夜色，没有日景参考），
     * 到 m588 才补上五档天幕的层次；m589 再加一层日晕把"天光方向"点出来。
     */
    public static ScenePalette pick(Context c) {
        return cn.aomcarfiled.data.NightMode.isNight(c) ? NIGHT : DAY;
    }
}