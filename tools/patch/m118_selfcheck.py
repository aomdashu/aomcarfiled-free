# -*- coding: utf-8 -*-
"""m118 自检：把「刻度四向对称」变成装机可断言的三条。"""
import io
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SC = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome",
                  "SelfCheckActivity.java")


def load(p):
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        return f.read()


def save(p, s):
    bak = p + ".m118sbak"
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
            print("%-22s SKIP(已插)" % tag)
            return s
        if o not in s:
            print("%-22s MISS" % tag)
            return s
        print("%-22s OK" % tag)
        return s.replace(o, n, 1)
    if o not in s:
        print("%-22s %s" % (tag, "SKIP(已改)" if n in s else "MISS"))
        return s
    print("%-22s OK" % tag)
    return s.replace(o, n, 1)


s = load(SC)

s = sub(s,
        "        checkDayInk();\n        checkWeatherIcons();\n",
        "        checkDayInk();\n        checkDialTicks();\n        checkWeatherIcons();\n",
        "注册 checkDialTicks",
        probe="checkDialTicks();")

METHOD = """
    /**
     * m118（用户「表盘刻度需要对称」）：刻度布点的对称性。
     *
     * 旧的 PathMeasure 布点，12 点在路径上偏了半格、四角长齿数量随盘形随机，
     * 只能靠截图目测；改成解析参数化之后这四条都能在此断言。参数取实机盘形
     * （半宽 208 / 半高 120 / 圆角 51px）。
     */
    private void checkDialTicks() {
        group("表盘刻度 · 四向对称");
        final float a = 208f, b = 120f, cr = 51f;
        float[] xy = new float[cn.wayecai.leghome.data.DialTicks.MAX_COUNT * 4];
        boolean[] major = new boolean[cn.wayecai.leghome.data.DialTicks.MAX_COUNT];
        float step = Math.max(11f, Math.min(26f, b * 0.22f));
        int n = cn.wayecai.leghome.data.DialTicks.count(
                cn.wayecai.leghome.data.DialTicks.perimeter(a, b, cr), step);
        int got = cn.wayecai.leghome.data.DialTicks.fill(
                0f, 0f, a, b, cr, 12f, 21f, n, xy, major);
        int q = n / 4;

        boolean count = got == n && n >= 48 && n <= 120 && n % 4 == 0 && q >= 1;
        boolean mid = count
                && Math.abs(xy[0]) < 0.6f && Math.abs(xy[1] + b) < 0.6f
                && Math.abs(xy[q * 4] - a) < 0.6f && Math.abs(xy[q * 4 + 1]) < 0.6f
                && Math.abs(xy[q * 8]) < 0.6f && Math.abs(xy[q * 8 + 1] - b) < 0.6f
                && Math.abs(xy[q * 12] + a) < 0.6f && Math.abs(xy[q * 12 + 1]) < 0.6f;
        float worst = 0f;
        if (count) {
            for (int i = 1; i < n; i++) {
                int j = (n - i) % n;
                worst = Math.max(worst, Math.max(Math.abs(xy[i * 4] + xy[j * 4]),
                        Math.abs(xy[i * 4 + 1] - xy[j * 4 + 1])));
            }
        }
        int mj = 0;
        int[] per = new int[4];
        for (int i = 0; count && i < n; i++) {
            if (major[i]) {
                mj++;
                per[i / q]++;
            }
        }
        boolean eight = mj == 8 && per[0] == 2 && per[1] == 2 && per[2] == 2 && per[3] == 2;

        ok("刻度数是 4 的倍数且四点落准", "n=" + n + " · 12/3/6/9 精确", count && mid, null);
        ok("刻度左右严格镜像", "最大偏差 < 0.6px", count && worst < 0.6f, null);
        ok("长齿 8 根且四象限各 2", "4 中点 + 4 角，不偏科", eight, null);
    }

    /** 0~255 亮度（检查用，纯整数）。 */
""".lstrip("\n")

s = sub(s,
        "    /** 0~255 亮度（检查用，纯整数）。 */\n",
        METHOD,
        "插入 checkDialTicks 方法",
        probe="private void checkDialTicks()")

save(SC, s)
