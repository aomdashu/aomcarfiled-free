# -*- coding: utf-8 -*-
"""m117：日间表盘大时间颜色回退（用户「白天模式，表盘内的时间改回去」）。

背景：m114 把表盘中心的 4 位数字从 `alpha(TEXT, day 0.70)` 改成 `ink(TEXT, .40, 1)`
（日间满不透明黑）。实测盘面层级倒挂：满黑数字比时针分针（日间 0xE6000000）更抢眼，
原本「指针是第一视觉、时间退后」的设计不成立。本补丁只回退这两处（时间 + 日期），
m114 其余 5 处（micro 日期、歌词侧句、两处加号、播放键）全部保留。

幂等：插入类传 probe 判「已插过」，替换类判 old 是否存在。
行尾：工程全部 CRLF，old/new 的 \n 统一折成 \r\n。
"""
import io
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
J = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome")
CW = os.path.join(J, "widget", "ClockWidget.java")
SC = os.path.join(J, "SelfCheckActivity.java")
GR = os.path.join(ROOT, "app", "build.gradle")

report = []


def load(path):
    with io.open(path, "r", encoding="utf-8", newline="") as f:
        return f.read()


def save(path, s):
    bak = path + ".m117bak"
    if not os.path.exists(bak):
        shutil.copy2(path, bak)
    with io.open(path, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def crlf(s):
    return s.replace("\r\n", "\n").replace("\n", "\r\n")


def sub(s, old, new, tag, probe=None):
    """probe 不为空时按 probe 判幂等（插入类）；否则按 old 是否存在（替换类）。"""
    o, n = crlf(old), crlf(new)
    if probe is not None:
        if probe in s:
            report.append((tag, "SKIP(已插过)"))
            return s
        if o not in s:
            report.append((tag, "MISS(锚点不存在)"))
            return s
        return s.replace(o, n, 1)
    if o not in s:
        report.append((tag, "SKIP(已替换)" if n in s else "MISS(锚点不存在)"))
        return s
    return s.replace(o, n, 1)


# ---------------- ClockWidget ----------------
cw = load(CW)

cw = sub(
    cw,
    """
            // m114：日间改满不透明黑。0.70 在 40% 透明卡片上叠出来是中灰，
            // 用户要求「日间黑字」；盘面层级改由字号与指针粗细承担。
            pTime.setColor(Ui.ink(Ui.TEXT, 0.40f, 1f));
""",
    """
            // m114：日间改满不透明黑。0.70 在 40% 透明卡片上叠出来是中灰，
            // 用户要求「日间黑字」；盘面层级改由字号与指针粗细承担。
            // m117 回退：满黑的数字比时针分针更抢眼，盘上第一视觉倒挂（用户
            // 「白天模式，表盘内的时间改回去」）。日间回到 0.70 半透明、夜间
            // 仍 0.40，指针（日间 0xE6000000 实黑）重新成为唯一第一层。
            pTime.setColor(dialTimeColor(dayTheme));
""",
    "CW 表盘时间回退",
    probe="dialTimeColor(dayTheme)",
)

cw = sub(
    cw,
    """
            pDate.setColor(Ui.ink(Ui.TEXT, 0.62f, 0.88f));
""",
    """
            // m117：日期跟着回到 m114 前的不分昼夜 0.62 —— 日间实色日期会比
            // 刚变浅的时间更黑，表盘内层级倒挂。
            pDate.setColor(Ui.alpha(Ui.TEXT, 0.62f));
""",
    "CW 表盘日期回退",
    probe="pDate.setColor(Ui.alpha(Ui.TEXT, 0.62f));",
)

cw = sub(
    cw,
    """
    @Override
    public void onTick(long nowElapsed) {
""",
    """
    /**
     * m117：盘心大时间的墨色。日间半透明近黑（0.70）、夜间 0.40。
     *
     * m114 一度让日间走满不透明黑，但盘面上会出现「数字比时针分针深」的倒挂：
     * 秒读时间反而比看时间更抢眼，指针失去第一视觉地位。这里收回成纯函数，
     * 顺带让装机自检能直接断言，不必靠截图取色。
     */
    public static int dialTimeColor(boolean day) {
        return Ui.alpha(Ui.TEXT, day ? 0.70f : 0.40f);
    }

    @Override
    public void onTick(long nowElapsed) {
""",
    "CW 新增 dialTimeColor",
    probe="public static int dialTimeColor",
)

save(CW, cw)

# ---------------- SelfCheck ----------------
sc = load(SC)

sc = sub(
    sc,
    "        boolean black = false, levels = false, ink = false;\n",
    "        boolean black = false, levels = false, ink = false, dial = false;\n",
    "SC 断言变量",
    probe="ink = false, dial = false;",
)

sc = sub(
    sc,
    """            ink = Ui.ink(Ui.TEXT, 0.40f, 1f) == 0xFF000000
                    && Ui.ink(Ui.TEXT, 0.40f, 1f) != Ui.alpha(Ui.TEXT, 0.40f);
        } catch (Throwable t) {
            black = levels = ink = false;
""",
    """            ink = Ui.ink(Ui.TEXT, 0.40f, 1f) == 0xFF000000
                    && Ui.ink(Ui.TEXT, 0.40f, 1f) != Ui.alpha(Ui.TEXT, 0.40f);
            // m117：表盘大时间退回半透明 —— m114 的满黑在盘上盖过了指针
            int dayInk = cn.wayecai.leghome.widget.ClockWidget.dialTimeColor(true);
            int nightInk = cn.wayecai.leghome.widget.ClockWidget.dialTimeColor(false);
            dial = dayInk == Ui.alpha(Ui.TEXT, 0.70f) && (dayInk >>> 24) < 0xFF
                    && nightInk == Ui.alpha(Ui.TEXT, 0.40f) && (nightInk >>> 24) < 0xFF;
        } catch (Throwable t) {
            black = levels = ink = dial = false;
""",
    "SC 表盘时间断言体",
    probe="dialTimeColor(true)",
)

sc = sub(
    sc,
    '        ok("日间弱化字不吃 alpha 洗淡", "ink(TEXT,0.40,1.0) = 纯黑", ink, null);\n',
    '        ok("日间弱化字不吃 alpha 洗淡", "ink(TEXT,0.40,1.0) = 纯黑", ink, null);\n'
    '        ok("表盘大时间两档都半透明", "日 0.70 / 夜 0.40，不吃实色", dial, null);\n',
    "SC 表盘时间断言",
    probe="表盘大时间两档都半透明",
)

save(SC, sc)

# ---------------- 版本号 ----------------
gr = load(GR)
gr = sub(gr, "        versionCode 108\n", "        versionCode 109\n", "gradle code")
gr = sub(gr, '        versionName "0.4.0-m116"\n', '        versionName "0.4.0-m117"\n',
         "gradle name")
save(GR, gr)

for tag, st in report:
    print("%-20s %s" % (tag, st))
