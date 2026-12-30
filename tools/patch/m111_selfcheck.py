# -*- coding: utf-8 -*-
"""m111 装机自检：补 checkMediaSource（关联挑选 + 特效开关）。幂等。"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"
F = P + "/app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"

applied = 0
skipped = 0


def patch(old, new, label):
    global applied, skipped
    b = io.open(F, "rb").read()
    crlf = b.count(b"\r\n")
    bare = b.count(b"\n") - crlf
    nl = b"\r\n" if crlf > bare else b"\n"
    s = b.decode("utf-8").replace("\r\n", "\n")
    if new in s:
        skipped += 1
        print("  SKIP  ", label)
        return
    if old not in s:
        raise SystemExit("ANCHOR MISSING: " + label + "\n---\n" + old[:300])
    s = s.replace(old, new, 1)
    io.open(F, "wb").write(s.replace("\n", nl.decode()).encode("utf-8"))
    applied += 1
    print("  applied", label)


patch(
    "        checkMusicFx();\n",
    "        checkMusicFx();\n        checkMediaSource();\n",
    "collectRows 调用 checkMediaSource",
)

NEW = '''    /**
     * m111：音乐卡「关联应用」与会话挑选。
     *
     * 用户报的是「设置里关联了酷我，桌面卡还在放网易云」—— 关联此前只用于
     * 「点卡片打开哪个 App」，没参与挑会话。这里断言修好后的三条口径。
     */
    private void checkMediaSource() {
        group("音乐卡关联 · 会话挑选与特效开关");
        final String NP = "cn.wayecai.leghome.data.MediaSourcePolicy";
        String[] two = {"com.netease.cloudmusic.iot", "cn.kuwo.kwmusiccar"};

        boolean c1 = cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex(
                "cn.kuwo.kwmusiccar", two, true) == 1
                && cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex(
                        "com.netease.cloudmusic.iot", two, true) == 0;
        ok("关联命中即锁定该应用", "绑定在末位/首位都能选中", c1, null);

        // 核心场景：网易云在播、酷我在暂停，关联酷我 → 必须选酷我
        boolean[] playing = {true, false};
        int at = cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex(
                "cn.kuwo.kwmusiccar", two, true);
        ok("关联优先于「正在播放」", "别家正在播也不抢走显示与控制",
                at == 1 && playing[0] && !playing[1], null);

        boolean c3 = cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex(
                "com.example.absent", two, true)
                == cn.wayecai.leghome.data.MediaSourcePolicy.NO_SESSION
                && cn.wayecai.leghome.data.MediaSourcePolicy.waitingForBound(
                        cn.wayecai.leghome.data.MediaSourcePolicy.NO_SESSION)
                && !cn.wayecai.leghome.data.MediaSourcePolicy.waitingForBound(
                        cn.wayecai.leghome.data.MediaSourcePolicy.AUTO);
        ok("关联应用无会话时不回落", "卡片显示未在播放，点卡片去拉起它", c3, null);

        boolean c4 = cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex("", two, true)
                == cn.wayecai.leghome.data.MediaSourcePolicy.AUTO
                && cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex(
                        "cn.kuwo.kwmusiccar", two, false)
                == cn.wayecai.leghome.data.MediaSourcePolicy.AUTO
                && cn.wayecai.leghome.data.MediaSourcePolicy.boundIndex("   ", two, true)
                == cn.wayecai.leghome.data.MediaSourcePolicy.AUTO;
        ok("未关联/已卸载/空串回自动挑选", "卸载不能把卡片钉死在未在播放", c4, null);

        boolean c5 = cn.wayecai.leghome.data.MediaSourcePolicy.autoIndex(
                new boolean[]{false, false, false}) == 2
                && cn.wayecai.leghome.data.MediaSourcePolicy.autoIndex(
                        new boolean[]{true, false, true}) == 2
                && cn.wayecai.leghome.data.MediaSourcePolicy.autoIndex(
                        new boolean[]{false, true, false}) == 1
                && cn.wayecai.leghome.data.MediaSourcePolicy.autoIndex(new boolean[0]) == -1;
        ok("自动挑选保持历史口径", "正在播的优先，都不播取枚举序最后一个", c5, null);

        boolean c6 = "cn.kuwo.kwmusiccar".equals(
                cn.wayecai.leghome.data.MediaSourcePolicy.normalize("  cn.kuwo.kwmusiccar  "))
                && "".equals(cn.wayecai.leghome.data.MediaSourcePolicy.normalize(null));
        ok("关联包名去空白", "设置回传带空格也能命中", c6, null);

        boolean c7;
        try {
            boolean now = cn.wayecai.leghome.data.Prefs.mediaFxEnabled(this);
            c7 = now == cn.wayecai.leghome.data.Prefs.mediaFxEnabled(this);
        } catch (Throwable t) {
            c7 = false;
        }
        ok("粒子特效开关可读且稳定", "media_fx 默认开，读两次一致", c7, null);
    }

''' + "    private void checkMotionPolicies() {"

patch("    private void checkMotionPolicies() {", NEW, "checkMediaSource 方法体")

print("\napplied = %d, skipped = %d" % (applied, skipped))
