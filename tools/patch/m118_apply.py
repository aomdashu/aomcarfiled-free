# -*- coding: utf-8 -*-
"""m118：表盘刻度改为解析参数化布点，保证严格四向对称。

用户：「表盘刻度需要对称」。

旧的 PathMeasure 布点有两处结构性缺陷（详见 DialTicks 类注释）：
① 它假设路径起点在顶边左端，取 halfW-cr 当 12 点；实测起点在左侧直边，
   12 点在路径上偏 π·cr/2，顶边正中正好落在两根齿之间（实测相位偏半格）；
② 长齿按归一化距离阈值判，四角命中格数随盘形变化，常出现「某角 2 根、某角 1 根」。

补齐：ClockWidget 的 ensureDialTicks 改成调用新纯函数 DialTicks，
删掉 Path/PathMeasure 字段（本文件内仅此一处使用）。
"""
import io
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
J = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome")
CW = os.path.join(J, "widget", "ClockWidget.java")
GR = os.path.join(ROOT, "app", "build.gradle")

report = []


def load(p):
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        return f.read()


def save(p, s):
    bak = p + ".m118bak"
    if not os.path.exists(bak):
        shutil.copy2(p, bak)
    with io.open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def crlf(s):
    return s.replace("\r\n", "\n").replace("\n", "\r\n")


def sub(s, old, new, tag, probe=None):
    o, n = crlf(old), crlf(new)
    if probe is not None:
        if probe in s:
            report.append((tag, "SKIP(已改)"))
            return s
        if o not in s:
            report.append((tag, "MISS(锚点不存在)"))
            return s
        return s.replace(o, n, 1)
    if o not in s:
        report.append((tag, "SKIP(已替换)" if n in s else "MISS(锚点不存在)"))
        return s
    return s.replace(o, n, 1)


cw = load(CW)

# 1) 删 import（Path / PathMeasure 仅刻度用）
cw = sub(cw, "import android.graphics.Path;\n", "", "CW import Path", probe=None)
cw = sub(cw, "import android.graphics.PathMeasure;\n", "", "CW import PathMeasure", probe=None)

# 2) 删字段
cw = sub(
    cw,
    """    private final Path dialRing = new Path();
    private final PathMeasure dialMeasure = new PathMeasure();
    private final float[] dialPosition = new float[2];
""",
    "",
    "CW 删 Path 字段",
)

# 3) 重写方法（按起止锚点切片，避免超长 old 块的 CRLF 匹配风险）
START = "    private void ensureDialTicks(Context c, float cx, float cy, float halfW, float halfH,"
END = "\n\n    /**\n     * 数字档：从大到小挑第一个"
i0 = cw.find(START.replace("\n", "\r\n"))
i1 = cw.find(END.replace("\n", "\r\n"))
if "DialTicks.fill" in cw:
    report.append(("CW ensureDialTicks", "SKIP(已改)"))
elif i0 < 0 or i1 < 0 or i1 < i0:
    report.append(("CW ensureDialTicks", "MISS(起止锚点找不到)"))
else:
    NEW = crlf("""
    /**
     * 刻度布点（m118 重写）。
     *
     * 旧实现走 {@code Path.addRoundRect} + {@code PathMeasure}：假设路径起点在顶边左端、
     * 取 {@code halfW - cr} 当 12 点。实测该 Path 的起点落在左侧直边，12 点在路径上
     * 偏了 {@code π·cr/2}，整圈相位跟着偏 —— 顶边正中正好落在两根齿之间（实测相位偏
     * 半格，12 两侧各一根长齿）。长齿又按归一化距离阈值判，四角命中格数随盘形变化，
     * 常出现「某角 2 根、某角 1 根」。
     *
     * 现在几何全部交给纯函数 {@code DialTicks}：i = 0 严格在 12 点、齿数强制 4 的倍数、
     * 长齿按索引给（四中点 + 四角共 8 根）。这些性质可以离线断言，不需要靠人眼看截图。
     * 仍然只在尺寸 / 密度变化时重算，绘制帧只读数组。
     */
    private void ensureDialTicks(Context c, float cx, float cy, float halfW, float halfH,
                                 float cr, float baseLen, float majorLen) {
        float density = Ui.dpf(c, 1);
        if (dialGeometryW == w && dialGeometryH == h && dialGeometryDensity == density) return;
        dialGeometryW = w;
        dialGeometryH = h;
        dialGeometryDensity = density;
        /*
         * 齿距按盘高定（参考图上边直段 19 根倒推）。盘形变了密度不变，
         * 所以按 halfH 取比例再夹住。
         */
        float step = clamp(halfH * 0.22f, Ui.dpf(c, 11f), Ui.dpf(c, 26f));
        float total = cn.wayecai.leghome.data.DialTicks.perimeter(halfW, halfH, cr);
        int n = cn.wayecai.leghome.data.DialTicks.count(total, step);
        dialTickCount = cn.wayecai.leghome.data.DialTicks.fill(
                cx, cy, halfW, halfH, cr, baseLen, majorLen, n, dialTicks, dialTickMajor);
    }
""".rstrip("\r\n"))
    cw = cw[:i0] + NEW + cw[i1:]
    report.append(("CW ensureDialTicks", "REWRITTEN"))

save(CW, cw)

gr = load(GR)
gr = sub(gr, "        versionCode 109\n", "        versionCode 110\n", "gradle code")
gr = sub(gr, '        versionName "0.4.0-m117"\n', '        versionName "0.4.0-m118"\n',
         "gradle name")
save(GR, gr)

for tag, st in report:
    print("%-24s %s" % (tag, st))
