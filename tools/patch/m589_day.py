# -*- coding: utf-8 -*-
"""m589：① 列车班次间隔缩短（周期 38s→30s，空档 14s→6s）；② 白天动画真启用。

白天动画怎么做（站点只做夜色，日景是我按同一条色轴推的，m580 就把色板放在 ScenePalette.DAY）：
  · pick() 原来恒返回 NIGHT（m580「先做夜景版确认效果」的临时口径），现在按 NightMode 判断；
  · 日景多一层**日晕**（pal.sun）：地平线附近一团极淡暖白，给"天光从哪来"一个方向；
    夜间 sun=0，glow() 直接 return，不建 shader、零成本；
  · 色板沿用 m588 的五档天幕 / 四档平原结构，日景五档 L 176→198、平原 203→36 收敛到路面灰。
"""
import io

S = 'app/src/main/java/cn/aomcarfiled/ui/NightSceneWallpaper.java'
P = 'app/src/main/java/cn/aomcarfiled/data/ScenePalette.java'
C = 'tools/checks/NightSceneCheck.java'

# ---------------- ① 列车班次 ----------------
s = io.open(S, encoding='utf-8').read()
s = s.replace(
"    private static final int TRAIN_PERIOD_MS = 38000, TRAIN_TRAVEL_MS = 24000;",
"""    /*
     * m589（用户「火车头尾循环间隔缩短」）：周期 38s → 30s。横穿仍是 24s
     * （车速不变，m584 定的「减半」保留），所以空档从 14s 压到 **6s**——
     * 上一班车尾淡出后 6 秒下一班车头就进画面，不再有 14 秒的空场。
     * 不再往下压的原因：24s 走完全程、6s 空档，人眼刚好不会觉得"往复"太频繁；
     * 再短就会变成"一直有车"，列车那条签名反而失去"偶尔经过"的分量。
     */
    private static final int TRAIN_PERIOD_MS = 30000, TRAIN_TRAVEL_MS = 24000;""")
assert 'TRAIN_PERIOD_MS = 30000' in s

s = s.replace(
"""        // 城镇暖光：先画在山脊之前，脊线压上去才有「光从山后透出来」的层次""",
"""        /*
         * m589：白天的日晕。站点没有日景，这是按"天光从哪来"补的一层方向感——
         * 地平线偏右一团极淡暖白（0.62W），左边再压一层更弱的做空气透视。
         * 夜间 pal.sun = 0，glow() 第一行就 return，一次 shader 都不建。
         */
        glow(g, 0.62f * W, hz, 0.46f * W, 110f * density, pal.sun);
        glow(g, 0.34f * W, hz, 0.30f * W, 74f * density,
                (pal.sun & 0x00FFFFFF) | (((pal.sun >>> 24) / 2) << 24));

        // 城镇暖光：先画在山脊之前，脊线压上去才有「光从山后透出来」的层次""")
assert 'pal.sun' in s
io.open(S, 'w', encoding='utf-8', newline='').write(s)

# ---------------- ② 色板：加 sun 字段；pick 按昼夜 ----------------
p = io.open(P, encoding='utf-8').read()
p = p.replace(
"""    /** 贴地平线的雾带 */
    public final int mist;""",
"""    /** 贴地平线的雾带 */
    public final int mist;
    /** m589：日晕（只有白天有；夜间为 0，glow() 见 alpha=0 直接返回） */
    public final int sun;""")
p = p.replace(
"""                         int mist, int townGlow, int townGlowSoft, int rain,""",
"""                         int mist, int sun, int townGlow, int townGlowSoft, int rain,""")
p = p.replace(
"""        this.mist = mist;""",
"""        this.mist = mist;
        this.sun = sun;""")
# 夜间 sun = 0
p = p.replace(
"""            0x1AC4D3E1,                              // 雾带 alpha .10（再压低：hz 那行原来被抬到 52.5）""",
"""            0x1AC4D3E1,                              // 雾带 alpha .10（再压低：hz 那行原来被抬到 52.5）
            0x00000000,                              // m589 日晕：夜里没有""")
# 日间 sun：暖白 alpha .22
p = p.replace(
"""            0x8CD6E0E7,
            0x00000000, 0x00000000,                  // 白天城镇灯关掉""",
"""            0x8CD6E0E7,
            0x38FFF2D6,                              // m589 日晕：暖白 alpha .22
            0x00000000, 0x00000000,                  // 白天城镇灯关掉""")
# pick()
p = p.replace(
"""    /**
     * m580 本批**只启用夜景**（用户「先做夜景版确定效果」）：固定返回 NIGHT。
     *
     * <p>日景色板已经按同一色轴算好放在 {@link #DAY}，但站点没有日景参考，那是我的
     * 推演值——夜景效果确认之后，把这里改成按 NightMode 判昼夜返回两套之一即可，
     * 不用改别处。现在恒定夜色，是为了让这一轮看到的就是唯一被确认过的那一版。
     */
    public static ScenePalette pick(Context c) {
        return NIGHT;
    }""",
"""    /**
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
    }""")
io.open(P, 'w', encoding='utf-8', newline='').write(p)

# ---------------- ③ 断言 ----------------
c = io.open(C, encoding='utf-8-sig').read()
c = c.replace(
'''        check("m584 · 列车 6节×5窗、横穿 24s（车速减半）、周期 38s、两端淡入淡出",
                scene.contains("TRAIN_PERIOD_MS = 38000")''',
'''        check("m589 · 列车 6节×5窗、横穿 24s、周期 30s（空档 14s→6s）、两端淡入淡出",
                scene.contains("TRAIN_PERIOD_MS = 30000")''')
anchor = '''        check("m588 · 平原四档等梯度（L26→20.4→14.8→9.2），地面不再是一块黑",
                scene.contains("new float[]{0f, 0.33f, 0.66f, 1f}")
                        && scene.contains("new int[]{pal.plainHaze, pal.plainTop, pal.plainMid, pal.plainBot}")
                        && palette.contains("plainHaze"));
'''
add = anchor + '''
        /*
         * m589（用户「制作白天动画」）：色板原来恒定返回 NIGHT。
         * 现在按 NightMode 判昼夜；日景多一层日晕（pal.sun，夜间为 0）。
         * 断言锚在"判昼夜 + 日晕字段 + 日景色板五档"这三件事上。
         */
        check("m589 · 白天动画启用：pick() 按 NightMode 判昼夜，key 变化触发重新烘焙",
                palette.contains("NightMode.isNight(c) ? NIGHT : DAY")
                        && palette.contains("key 1 = 夜、2 = 日"));
        check("m589 · 日晕只白天有（pal.sun；夜间 alpha=0 时 glow 直接返回，不建 shader）",
                palette.contains("public final int sun;")
                        && palette.contains("0x00000000,                              // m589 日晕：夜里没有")
                        && scene.contains("glow(g, 0.62f * W, hz, 0.46f * W, 110f * density, pal.sun)"));
'''
assert anchor in c
c = c.replace(anchor, add, 1)
io.open(C, 'w', encoding='utf-8-sig', newline='').write(c)
print('m589 patch applied')
