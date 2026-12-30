# -*- coding: utf-8 -*-
"""m590：日景改成「蓝天 · 青山 · 绿水」（用户「白天蓝天青山绿水这样」）。

原来的日景是 m580 按夜景同一条灰蓝色轴推的：整幅雾灰，山是灰、地是路面灰——
按用户的口径这就是"没有白天"，只是把夜里那套洗白了。这一版换一条**自然色轴**：

  天空  深蓝天顶 → 亮蓝 → 近地平线泛白（五档，L 71.5 / 100.6 / 143.7 / 186.9 / 220.3）
  青山  远山 = 大气透视的蓝绿（L 140 / 181），近山 = 森林深绿（L 74 / 58）
  绿水  水面 近岸反天光（L 182）→ 中景（121）→ 深水（92）→ 近景（72）

色值都是手定的 sRGB 定值，不运行时换算（2G 车机红线：烘焙期一次，绘制期零换算）。
"""
import io

P = 'app/src/main/java/cn/aomcarfiled/data/ScenePalette.java'
s = io.open(P, encoding='utf-8').read()

old = """    /**
     * 日景（我按同一色轴推的，站点没有这一套）。
     * 天顶 oklch(76% .03 245)、地平线 oklch(88% .02 230)、
     * 山脊三档 64%/48%/36%、雾 oklch(90% .015 240)、
     * 车体 oklch(22% .015 255)、窗用冷色反光 oklch(88% .02 235)。
     */
    public static final ScenePalette DAY = new ScenePalette(2,
            0xFFA2B4C3, 0xFFAFBFCC, 0xFFBAC9D6, 0xFFC6D5DF, 0xFFCBDAE2,
            0xFF838D98, 0xFF727B86, 0x66E8EEF2,
            0xFF565F69, 0xFF464E58, 0x4DE6EBEF,
            0xFFAEBECB, 0xFF6E7A86, 0xFF525A65, 0xFF3B434C,  // m589 日景地面：亮霾→路面灰，坎从 121 摊到 68
            0x8CD6E0E7,
            0x38FFF2D6,                              // m589 日晕：暖白 alpha .22
            0x00000000, 0x00000000,                  // 白天城镇灯关掉
            0xFF70818F,                              // m589 白天雨：比天空暗的灰蓝（近白在亮天上等于不存在）
            1.25f,                                   // m589 白天雨倍数
            0xFF161B22, 0xFFCBDAE3, 0xFFD8E7F0, 0x55CBDAE3,
            0x00FFFFFF);"""

new = """    /**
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
            0xFF6C97A6, 0xFF9FBDC6, 0x40EAF4F8,      // 远山：大气透视的蓝绿 + 淡亮脊线
            0xFF2F5B3C, 0xFF23482F, 0x2EE8FFF0,      // 近山：森林深绿 + 一点日光照亮的脊
            0xFF8FC4D2, 0xFF3E8FA0, 0xFF2A6E82, 0xFF1F5668,  // 绿水：近岸反天光 → 深水 → 近景
            0x2EEAF4F8,                              // 白雾 alpha .18
            0x38FFF6E0,                              // 日晕：暖白 alpha .22
            0x00000000, 0x00000000,                  // 白天城镇灯关掉
            0xFFCDE6F6,                              // 白天雨：亮蓝白（在蓝天上"亮"才看得见）
            1.1f,                                    // 白天雨倍数
            0xFF16202A, 0xFFE8F4FF, 0xFFDCEBF7, 0x55B9CBD8,
            0x33DFF2FF);"""

assert old in s
io.open(P, 'w', encoding='utf-8', newline='').write(s.replace(old, new, 1))
print('DAY palette → 蓝天青山绿水')
