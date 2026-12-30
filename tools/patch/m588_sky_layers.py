# -*- coding: utf-8 -*-
"""m588：天幕四层 + 地面三层亮度渐变（用户「整体显黑，只有山峰区域有点亮度」）。

根因（实测，不是观感）：
  天空原先只有 **两个停靠点**（#03050C → #071624，L 5.2 → 19.1），摊在 300px 上
  就是一块几乎均匀的近黑色 —— 边缘条带剖面实测 5.0/6.0/7.0/8.0/9.0/10.1/11.0/
  12.1/13.1/14.2/15.8，是一条几乎笔直的斜坡，人眼读不出「天」。
  地面三段是 0/0.18/1 的位置，第一段就把亮度掉到 16/12/11，往下再也没变化，
  只剩贴地平线的雾带（48）和山脊（L 47.9）两处亮 —— 这就是「只有山峰区域亮」。
"""
import io

P = 'app/src/main/java/cn/aomcarfiled/data/ScenePalette.java'
N = 'app/src/main/java/cn/aomcarfiled/ui/NightSceneWallpaper.java'

# ---------------- 1. 配色表：天空 5 档 + 平原 4 档 ----------------
s = io.open(P, encoding='utf-8').read()

s = s.replace(
"""    /** 天空 */
    public final int skyTop, skyLow;""",
"""    /**
     * 天空：天顶 → 上中天 → 中天 → 贴地平线霞带 → 地平线（m588 由 2 档扩成 5 档）。
     * 两档渐变在 1x 车机屏上就是一块近黑色，读不出"天"；分层之后每层 ΔL≥6 才看得出来。
     */
    public final int skyTop, skyUpper, skyMid, skyNear, skyLow;""")

s = s.replace(
"""    /** 地平线以下的平原，自上而下三段 */
    public final int plainTop, plainMid, plainBot;""",
"""    /** 地平线以下的平原：贴地平线一层受天光的霾 → 三段进夜色（m588 由 3 段扩成 4 段） */
    public final int plainHaze, plainTop, plainMid, plainBot;""")

s = s.replace(
"""    private ScenePalette(int key,
                         int skyTop, int skyLow,""",
"""    private ScenePalette(int key,
                         int skyTop, int skyUpper, int skyMid, int skyNear, int skyLow,""")
s = s.replace(
"""                         int plainTop, int plainMid, int plainBot,""",
"""                         int plainHaze, int plainTop, int plainMid, int plainBot,""")
s = s.replace(
"""        this.skyTop = skyTop; this.skyLow = skyLow;""",
"""        this.skyTop = skyTop; this.skyUpper = skyUpper; this.skyMid = skyMid;
        this.skyNear = skyNear; this.skyLow = skyLow;""")
s = s.replace(
"""        this.plainTop = plainTop; this.plainMid = plainMid; this.plainBot = plainBot;""",
"""        this.plainHaze = plainHaze;
        this.plainTop = plainTop; this.plainMid = plainMid; this.plainBot = plainBot;""")

s = s.replace(
"""            0xFF03050C, 0xFF071624,                  // 天空：oklch(11.5% .02 262) → (19.5% .036 250)""",
"""            /*
             * m588（用户「整体显黑，只有山峰区域有点亮度」）：天空从 2 档扩成 5 档。
             * 站点原值只有天顶/天底两个点，中间靠 LinearGradient 直接线性插值 ——
             * 在显示器上够用（离得近、周边亮），摊到 1x 车机屏 300px 高就是一块死黑。
             * 这五档仍沿站点同一条色轴（#071624 的色相，L 按比例缩放），不是另立一套色：
             *   L 7.9 / 13.4 / 19.1 / 26.2 / 32.6  → 每层差 5.5~7 个亮度单位，看得出层次。
             */
            0xFF03090F, 0xFF05101A, 0xFF071624, 0xFF0A1E31, 0xFF0C253C,  // 天幕五档""")

s = s.replace(
"""            0xFF0E1824, 0xFF070F19, 0xFF04070E,      // 平原：20% .028 252 → 13% .018 258""",
"""            /*
             * m588：地面同理拆成 4 档。原来的第一段 0.18 处就掉到 L≈13，往下只剩一条
             * 平到底的暗坡；现在先留一层「受天光的湿霾」（L≈26），再一路降到 L≈8.9，
             * 让平原也有三层可读的明暗，而不是一块黑加一条雾带。
             */
            0xFF101C2A, 0xFF0B131D, 0xFF080E15, 0xFF060A0F,  // 平原：霾 → 三段进夜色""")

# 日景色板同步扩档（日景目前不启用，但结构必须一致，否则编译不过）
s = s.replace(
"""            0xFFA2B4C3, 0xFFCBDAE2,""",
"""            0xFFA2B4C3, 0xFFAFBFCC, 0xFFBAC9D6, 0xFFC6D5DF, 0xFFCBDAE2,""")
s = s.replace(
"""            0xFF4B535E, 0xFF373E47, 0xFF242931,""",
"""            0xFFCBD6DE, 0xFF4B535E, 0xFF373E47, 0xFF242931,""")

# 雾带：天空/地面都变亮后，原来 .20 的雾会在 hz 上压出一条死白带（实测剖面上 hz 那行 48.3）
s = s.replace(
"""            0x33C4D3E1,                              // 雾带 alpha .20（提亮后雾要稍微实一点）""",
"""            /*
             * m588：雾带 .20 → .14。天空/地面分层后地平线本身就有 L≈33，再叠 .20 的雾，
             * 实测 hz 那一行被抬到 48.3，成了整幅最亮的一条 —— 又回到「只有一条亮带」。
             */
            0x24C4D3E1,                              // 雾带 alpha .14""")

io.open(P, 'w', encoding='utf-8', newline='').write(s)

# ---------------- 2. 绘制：天空 5 停靠点、平原 4 停靠点 ----------------
t = io.open(N, encoding='utf-8').read()
t = t.replace(
"""        // 天空：站点 sky-top → sky-low 的垂直渐变
        bFill.setShader(new LinearGradient(0f, 0f, 0f, hz,
                pal.skyTop, pal.skyLow, Shader.TileMode.CLAMP));""",
"""        /*
         * m588（用户「整体显黑，只有山峰区域有点亮度」）：天空由**两档线性渐变**改成
         * **四层天幕**——天顶 / 上中天 / 中天 / 贴地平线霞带 / 地平线，五个停靠点。
         *
         * 为什么两档不行：实测边缘条带剖面 5.0→15.8 是一条斜率恒定的直线（相邻采样
         * 差 1~1.6），人眼看到的是"一块平的黑"，只剩山脊和雾带两处亮。拆档之后每层
         * ΔL 5.5~7，天空有了可读的层次，山脊也不再是唯一的亮处。
         */
        bFill.setShader(new LinearGradient(0f, 0f, 0f, hz,
                new int[]{pal.skyTop, pal.skyUpper, pal.skyMid, pal.skyNear, pal.skyLow},
                new float[]{0f, 0.30f, 0.62f, 0.86f, 1f}, Shader.TileMode.CLAMP));""")

t = t.replace(
"""        // 平原：三段渐变进夜色，不是硬切一条线
        bFill.setShader(new LinearGradient(0f, hz, 0f, H,
                new int[]{pal.plainTop, pal.plainMid, pal.plainBot},
                new float[]{0f, 0.18f, 1f}, Shader.TileMode.CLAMP));""",
"""        /*
         * m588：平原 3 段 → 4 段。加一层贴地平线的「湿霾」（受天光，L≈26），
         * 再 0.10 → 0.42 → 1.0 一路压到近景 L≈9；第一段不再直接掉到 13，
         * 地面因此有三层明暗，而不是"一块黑 + 一条雾带"。
         */
        bFill.setShader(new LinearGradient(0f, hz, 0f, H,
                new int[]{pal.plainHaze, pal.plainTop, pal.plainMid, pal.plainBot},
                new float[]{0f, 0.10f, 0.42f, 1f}, Shader.TileMode.CLAMP));""")

io.open(N, 'w', encoding='utf-8', newline='').write(t)
print('palette + bake updated')
