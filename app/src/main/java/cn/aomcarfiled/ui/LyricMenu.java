package cn.aomcarfiled.ui;

import android.app.Activity;

import java.util.List;
import java.util.Locale;

import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.data.Prefs;

/**
 * 歌词菜单的统一出口：桌面歌词卡的长按、负一屏的长按都进这里。
 *
 * 两级：主菜单（换版本入口 / 对时两档 / 这首不显示）→ 版本列表。
 * 对时改完重开主菜单让"当前 +0.15s"的文案即时跟着走 —— Sheet 套 Sheet 是
 * 既有能力（桌面菜单 → 地图菜单走的同一条路）。
 */
public final class LyricMenu {

    private LyricMenu() {}

    public static void show(Activity a) {
        LyricsRepo.State ls = LyricsRepo.state();
        int off = Prefs.lyricOffsetMs(a);
        int n = ls.versionCount;
        boolean hidden = ls.hidden;

        List<Sheet.Item> its = new java.util.ArrayList<>();
        its.add(new Sheet.Item("换歌词版本",
                n > 0 ? "有 " + n + " 个候选（多来源）" : "还没有候选：让它播几秒再开",
                n > 0 ? Ui.ACCENT : Ui.TEXT_FAINT,
                n > 0 ? () -> showVersions(a) : null));
        its.add(new Sheet.Item("歌词延后 0.05s", offLabel(off), Ui.TEXT, () -> {
            LyricsRepo.nudgeOffset(a, 50);
            show(a);
        }));
        its.add(new Sheet.Item("歌词提前 0.05s", "负值 = 画面比唱声早", Ui.TEXT, () -> {
            LyricsRepo.nudgeOffset(a, -50);
            show(a);
        }));
        if (hidden) {
            its.add(new Sheet.Item("取消「这首不显示」", "重新为这首歌找词", Ui.TEXT, () -> {
                LyricsRepo.unhideThis(a);
            }));
        } else {
            its.add(new Sheet.Item("这首不显示",
                    "加进不显示歌单，下一首自动恢复", Ui.WARN, () -> {
                LyricsRepo.hideThis(a);
            }));
        }
        its.add(new Sheet.Item("完成", Ui.TEXT, null));

        Sheet.show(a, "歌词",
                "来源：" + (ls.sourceLabel.length() > 0 ? ls.sourceLabel : "通知/本地")
                        + " · 对时 " + offLabel(off),
                its.toArray(new Sheet.Item[0]));
    }

    /** 版本列表：一个来源一个候选，点谁用谁；正在取的替换成提示行。 */
    public static void showVersions(Activity a) {
        List<LyricsRepo.Version> vs = LyricsRepo.versions();
        if (vs.isEmpty()) {
            Sheet.show(a, "换歌词版本", "没有候选：这首歌可能真的没有词",
                    new Sheet.Item("返回", Ui.TEXT, () -> show(a)));
            return;
        }
        List<Sheet.Item> its = new java.util.ArrayList<>();
        LyricsRepo.State ls = LyricsRepo.state();
        for (LyricsRepo.Version v : vs) {
            String label = v.sourceLabel + " · " + v.title
                    + (v.artist.length() > 0 ? " · " + v.artist : "");
            String sub = fmtDur(v.durMs);
            boolean cur = ls.versionTag.equals(v.sourceId + ":" + v.title + ":" + v.artist);
            its.add(new Sheet.Item(label,
                    sub + (cur ? " · 正在用" : ""),
                    cur ? Ui.ACCENT_2 : Ui.TEXT,
                    () -> LyricsRepo.pickVersion(a, v)));
            if (its.size() >= 12) break;   // Sheet 一屏的合理上限，多了滚动意义不大
        }
        its.add(new Sheet.Item("返回主菜单", Ui.TEXT, () -> show(a)));
        Sheet.show(a, "换歌词版本",
                vs.size() + " 个候选 · 只发歌名/歌手/时长",
                its.toArray(new Sheet.Item[0]));
    }

    private static String offLabel(int ms) {
        return (ms >= 0 ? "+" : "") + String.format(Locale.US, "%.2f", ms / 1000.0) + "s";
    }

    private static String fmtDur(long ms) {
        return String.format(Locale.US, "%d:%02d", ms / 60000L, (ms % 60000L) / 1000L);
    }
}
