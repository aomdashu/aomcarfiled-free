# -*- coding: utf-8 -*-
"""m119：回退 m118 的刻度重写，恢复 m117 的 PathMeasure 布点。

用户：「回退」。

m118 把刻度几何搬到纯函数 data/DialTicks（解析参数化、i=0 锁 12 点、齿数强制
4 的倍数、长齿按索引给 8 根）。数值上确实四向对称，但实机观感与 m117 不同，
用户要求退回原状。本脚本只做回退，不改进：

① ClockWidget：恢复 Path/PathMeasure 三个字段与两个 import；
  ensureDialTicks 换回 m117 的实现（Path + PathMeasure + 归一化距离判长齿）。
② 删 data/DialTicks.java、tools/checks/DialTicksCheck.java，从 run.sh 摘掉该套。
③ SelfCheckActivity：删 checkDialTicks 方法与调用。
④ docs/checks.json：删 dialticks 条目（回到 18 套）。
⑤ 版本 m119 / code 111。
"""
import io
import json
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
J = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome")
CW = os.path.join(J, "widget", "ClockWidget.java")
SC = os.path.join(J, "SelfCheckActivity.java")
DT = os.path.join(J, "data", "DialTicks.java")
DT_CHECK = os.path.join(ROOT, "tools", "checks", "DialTicksCheck.java")
RUNSH = os.path.join(ROOT, "tools", "checks", "run.sh")
CHECKS = os.path.join(ROOT, "docs", "checks.json")
GR = os.path.join(ROOT, "app", "build.gradle")

report = []


def load(p):
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        return f.read()


def save(p, s):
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


# ---------------------------------------------------------------- ClockWidget
cw = load(CW)

cw = sub(cw, "import android.graphics.Paint;\n",
         "import android.graphics.Paint;\nimport android.graphics.Path;\n"
         "import android.graphics.PathMeasure;\n",
         "CW import 恢复", probe="import android.graphics.PathMeasure;")

cw = sub(cw,
         "    private float dialGeometryDensity;\n",
         "    private float dialGeometryDensity;\n"
         "    private final Path dialRing = new Path();\n"
         "    private final PathMeasure dialMeasure = new PathMeasure();\n"
         "    private final float[] dialPosition = new float[2];\n",
         "CW 字段恢复", probe="private final PathMeasure dialMeasure")

OLD_METHOD = """
    private void ensureDialTicks(Context c, float cx, float cy, float halfW, float halfH,
                                 float cr, float baseLen, float majorLen) {
        float density = Ui.dpf(c, 1);
        if (dialGeometryW == w && dialGeometryH == h && dialGeometryDensity == density) return;
        dialGeometryW = w;
        dialGeometryH = h;
        dialGeometryDensity = density;
        dialTickCount = 0;
        dialRing.rewind();
        dialRing.addRoundRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH,
                cr, cr, Path.Direction.CW);
        dialMeasure.setPath(dialRing, false);
        float total = dialMeasure.getLength();
        if (total <= 0) return;
        // 齿距按盘高定：参考图 1.82:1 的盘上齿距 ≈ 盘高 6%，平盘上按同一个
        // 绝对量铺就太稀，所以按 halfH 取比例再夹住，盘形变了密度不变。
        /*
         * 齿距 = halfH × 0.22（参考图上边直段 19 根倒推）。上一版 0.125 密了
         * 一倍多，一圈排了 60 多根，读起来像"锯齿边"而不是"刻度"。
         */
        float step = clamp(halfH * 0.22f, Ui.dpf(c, 11f), Ui.dpf(c, 26f));
        int n = Math.max(48, Math.min(120, Math.round(total / step)));
        float slot = total / n;
        float s0 = halfW - cr;      // 顶边正中（12 点）在路径上的位置
        float[] pos = dialPosition;
        for (int i = 0; i < n; i++) {
            float s = s0 + i * slot;
            s = s - total * (float) Math.floor(s / total);
            dialMeasure.getPosTan(s, pos, null);
            float dx = cx - pos[0];
            float dy = cy - pos[1];
            float d = (float) Math.hypot(dx, dy);
            if (d < 1f) continue;
            /*
             * 长短不按"每五格一根"（路径长度和钟面角度不成正比，长齿会落在
             * 莫名其妙的位置），按**归一化坐标**判定：
             *   · 贴近某条边的中点（|dxn| 或 |dyn| 很小）→ 正对 12 / 6 / 9 / 3；
             *   · 两个方向都贴边（|dxn|、|dyn| 都大）→ 在圆角上，也就是四角。
             * 这两处发长齿，其余短齿 —— 与参考图"12 上下一根长的、四个角
             * 各一根长的"完全对应。
             */
            float dxn = Math.abs(pos[0] - cx) / halfW;
            float dyn = Math.abs(pos[1] - cy) / halfH;
            boolean major = (dxn > 0.74f && dyn > 0.74f) || dxn < 0.09f || dyn < 0.09f;
            float len = major ? majorLen : baseLen;
            int at = dialTickCount * 4;
            dialTicks[at] = pos[0];
            dialTicks[at + 1] = pos[1];
            dialTicks[at + 2] = pos[0] + dx / d * len;
            dialTicks[at + 3] = pos[1] + dy / d * len;
            dialTickMajor[dialTickCount++] = major;
        }
    }
""".rstrip("\r\n")

START = "    /**\n     * 刻度布点（m118 重写）。"
END = "\n\n    /**\n     * 数字档：从大到小挑第一个"
if "PathMeasure dialMeasure" in cw and "DialTicks.fill" not in cw:
    report.append(("CW ensureDialTicks", "SKIP(已回退)"))
else:
    i0 = cw.find(crlf(START))
    i1 = cw.find(crlf(END))
    if i0 < 0 or i1 < 0 or i1 < i0:
        report.append(("CW ensureDialTicks", "MISS(起止锚点找不到)"))
    else:
        cw = cw[:i0] + crlf(OLD_METHOD) + cw[i1:]
        report.append(("CW ensureDialTicks", "REVERTED"))

save(CW, cw)

# ------------------------------------------------------------ SelfCheckActivity
sc = load(SC)
sc = sub(sc, "        checkDialTicks();\n", "", "SC 删调用", probe=None)

S_START = "    /**\n     * m118（用户「表盘刻度需要对称」）：刻度布点的对称性。"
S_END = "\n\n    /** 0~255 亮度（检查用，纯整数）。 */"
if "checkDialTicks" not in sc:
    report.append(("SC 删方法", "SKIP(已删)"))
else:
    i0 = sc.find(crlf(S_START))
    i1 = sc.find(crlf(S_END))
    if i0 < 0 or i1 < 0 or i1 < i0:
        report.append(("SC 删方法", "MISS(起止锚点找不到)"))
    else:
        sc = sc[:i0] + sc[i1:]
        report.append(("SC 删方法", "REMOVED"))
save(SC, sc)

# ------------------------------------------------------------------ 文件与台账
for p, tag in ((DT, "data/DialTicks.java"), (DT_CHECK, "DialTicksCheck.java")):
    if os.path.exists(p):
        os.remove(p)
        report.append((tag, "DELETED"))
    else:
        report.append((tag, "SKIP(已不存在)"))

rs = load(RUNSH)
rs = sub(rs, " WeatherIconCodeCheck DialTicksCheck; do", " WeatherIconCodeCheck; do",
         "run.sh 摘套")
save(RUNSH, rs)

raw = load(CHECKS)
if '"dialticks"' not in raw:
    report.append(("checks.json", "SKIP(已删)"))
else:
    lines = raw.split("\r\n")
    out = []
    for ln in lines:
        if '"dialticks"' in ln:
            continue
        if ln.startswith("  ]") and out and out[-1].rstrip().endswith(","):
            out[-1] = out[-1].rstrip()[:-1]
        if ln.startswith('  "generated_at"'):
            ln = '  "generated_at": "2026-11-16T09:05:00+0800",'
        out.append(ln)
    raw = "\r\n".join(out)
    save(CHECKS, raw)
    d = json.loads(raw)
    report.append(("checks.json", "套数=%d 用例=%d 全绿=%s" % (
        len(d["suites"]), sum(s["passed"] for s in d["suites"]), d["all_green"])))

# ------------------------------------------------------------------- 版本号
gr = load(GR)
gr = sub(gr, "        versionCode 110\n", "        versionCode 111\n", "gradle code")
gr = sub(gr, '        versionName "0.4.0-m118"\n', '        versionName "0.4.0-m119"\n',
         "gradle name")
save(GR, gr)

for tag, st in report:
    print("%-26s %s" % (tag, st))
