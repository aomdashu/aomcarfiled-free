package cn.aomcarfiled.widget;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.card.AppsCard;
import cn.aomcarfiled.card.LyricCard;
import cn.aomcarfiled.card.MediaCard;
import cn.aomcarfiled.card.MiniMediaCard;
import cn.aomcarfiled.card.NavCard;
import cn.aomcarfiled.card.SystemCard;
import cn.aomcarfiled.card.TimeCard;
import cn.aomcarfiled.data.Prefs;

/**
 * 组件工厂 + 组件目录。
 *
 * M4 之后目录收敛成 **5 张合并卡**，不再是 12 个单独小件：
 * 时间 / 系统 / 导航 / 媒体 / 常用应用。理由见 card 包里每个类的注释，
 * 一句话：同类信息本来该在一张卡上读完，拆成 12 张之后桌面像一堆便利贴。
 *
 * 旧布局存的是 "clock""weather""battery" 这些老 id，直接读会全部落空、桌面变空。
 * 所以读到老 id 时按 migrate() 折到新卡上，并且**去重** —— 老的 clock + weather
 * + lunar 三张会同时折成 "time"，不去重就是同一张卡叠三遍。
 */
public final class WidgetRegistry {

    public static final String TIME = "time";
    public static final String SYS = "sys";
    public static final String NAV = "nav";
    public static final String MEDIA = "media";
    public static final String MINI = "mini";
    public static final String LYRIC = "lyric";
    public static final String APPS = "apps";

    public static final class Entry {
        public final String id;
        public final String label;
        public final String desc;

        Entry(String id, String label, String desc) {
            this.id = id;
            this.label = label;
            this.desc = desc;
        }
    }

    private WidgetRegistry() {}

    public static List<Entry> catalog() {
        List<Entry> l = new ArrayList<>();
        /*
         * 这个顺序同时是「添加组件」的列表顺序和仪表盘的格位顺序。
         * 媒体排第三不是随便排的：仪表盘里第三个格位是"跨两行/跨两列"的那块，
         * 只有媒体卡需要（也值得）拿双倍长度。顺序一变，媒体卡就会被挤进
         * 普通格子里，封面、控件、歌词三行立刻叠在一起。
         */
        l.add(new Entry(TIME, "时间", "时钟 · 天气"));
        /*
         * 2026-11-07 用户要求：仅使用时间大卡和音乐卡——目录收敛为两张，
         * 系统/小型音乐/歌词/导航/常用应用不再作为独立桌面组件提供
         * （WidgetView 类保留：媒体卡内部仍在用歌词与控件子块）。
         */
        l.add(new Entry(MEDIA, "媒体", "正在播放 · 播放控件 · 歌词"));
        return l;
    }

    /**
     * 老 id → 新卡 id。认不出来的返回 null（调用方按"这项已经不存在"处理）。
     *
     * 保留这张表而不是直接删老 id：用户装过 M3，桌面上摆着 clock/weather/lunar，
     * 升级后不该看到一片空白。老组件类还在（卡片内部用的就是它们），
     * 所以只是"桌面上的摆法变了"，不是"功能没了"。
     */
    public static String migrate(String id) {
        if (id == null) return null;
        switch (id) {
            case "clock":
            case "weather":
            case "lunar":
                return TIME;
            case "toggles":
            case "sysmon":
            case "storage":
            case "battery":
                return SYS;
            case "dest":
            case "speed":
                return NAV;
            case "media":
                return MEDIA;
            case "apps":
                return APPS;
            /*
             * m310（用户「重新定义音乐组件，123 三种布局」）：mini（小卡）与
             * lyric（歌词卡）不再是独立组件，而是 media 的**两种形态**
             * （横排窄卡 / 歌词模式）。老桌面上的它们折回 media，桌面数据不丢。
             *
             * 为什么折回而不是删掉：用户桌上可能正摆着 mini 或 lyric。
             * 返回 null 会让那张卡整个消失（"我的音乐卡不见了"），
             * 折成 media 则是"它变成了同一个播放器的另一种看法"，内容一字不少。
             */
            case MINI:
            case LYRIC:
                return MEDIA;
            case TIME:
            case SYS:
            case NAV:
                return id;
            default:
                return null;
        }
    }

    /**
     * 老 id 折成新卡 + 去重，**保留用户拖出来的顺序**。
     *
     * 之前这一步会把布局顺序收敛到目录顺序 —— 拖卡换位上线后这是错的：
     * 用户刚把系统卡拖到最上面，一重进桌面就被悄悄排回去了，等于换位白做。
     * 现在只做折算和去重，顺序原样保留；目录顺序只在首次迁移（fillMissing
     * 补齐五张卡）时作为初始排布，之后用户的顺序最大。
     *
     * 增删组件后仍要调一次：删掉时间卡再加回来它会排在末尾 —— 那是"加在
     * 末尾"的正常语义，不是被偷偷重排。
     */
    public static void normalizeOrder(Context c) {
        List<String> cur = Prefs.widgets(c);
        List<String> folded = new ArrayList<>();
        for (String id : cur) {
            String n = migrate(id);
            if (n != null && !folded.contains(n)) folded.add(n);
        }
        if (!folded.equals(cur)) Prefs.setWidgets(c, folded);
    }

    /**
     * 把目录里有、桌面上没有的卡补上（只在合并迁移那一次调用）。
     *
     * 老桌面上可能只摆着 clock + media 两张卡，折叠之后就是两个格位 ——
     * 5 张卡的仪表盘会空出三格。合并的意图本来就是"桌面由这 5 张卡组成"，
     * 所以迁移时补齐一次。之后用户再删卡不会被加回来。
     */
    public static void fillMissing(Context c) {
        List<String> cur = new ArrayList<>(Prefs.widgets(c));
        for (Entry e : catalog()) {
            if (!cur.contains(e.id)) cur.add(e.id);
        }
        List<String> ordered = new ArrayList<>();
        for (Entry e : catalog()) {
            if (cur.contains(e.id)) ordered.add(e.id);
        }
        Prefs.setWidgets(c, ordered);
    }

    public static String labelOf(String id) {
        String n = migrate(id);
        for (Entry e : catalog()) {
            if (e.id.equals(n)) return e.label;
        }
        return id;
    }

    public static WidgetView create(Context c, String id) {
        String n = migrate(id);
        if (n == null) return null;
        switch (n) {
            case TIME:
                return new TimeCard(c);
            case SYS:
                return new SystemCard(c);
            case NAV:
                return new NavCard(c);
            case MEDIA:
                return new MediaCard(c);
            case MINI:
                return new MiniMediaCard(c);
            case LYRIC:
                return new LyricCard(c);
            case APPS:
                return new AppsCard(c);
            default:
                return null;
        }
    }
}
