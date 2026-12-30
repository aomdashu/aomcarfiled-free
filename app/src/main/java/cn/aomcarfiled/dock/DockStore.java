package cn.aomcarfiled.dock;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.Prefs;

/**
 * Dock 栏列表的**规则**，和存储（{@link Prefs#dock}）分开放。
 *
 * 分层的理由：Prefs 只该知道"这个键存了个逗号分隔的字符串"，而"换掉第 3 格"、
 * "把这一格删掉"、"下标越界怎么办"是业务规则。这些规则原来散在
 * {@code HomeActivity}（长按菜单 + onActivityResult）和 {@code AppDrawerActivity}
 * （抽屉里的「从 Dock 栏移除」）里，三处各写一遍 {@code new ArrayList<>(Prefs.dock(...))}
 * 再各自 setDock —— 任何一次规则变化（比如以后要限制最少几格）都得记住改三处。
 *
 * 内置项的键名也收在这里。它们本来就是 Dock 的词汇表：{@code __dial} 这类键
 * 只有 Dock 认识，只有 Dock 需要把它翻译成"电话"。
 */
public final class DockStore {

    private DockStore() {}

    public static final String KEY_DIAL = "__dial";
    public static final String KEY_SMS = "__sms";
    public static final String KEY_BROWSER = "__browser";
    public static final String KEY_SETTINGS = "__settings";
    /** m148：应用页入口（竖屏布局收进底栏首格）。 */
    public static final String KEY_GRID = "__grid";

    /**
     * 是不是内置项。
     *
     * 判据是前缀而不是枚举：配置文件是用户手改也改不坏的纯文本，遇到不认识的
     * {@code __xxx} 应当安静地当成内置项去解析（解析不出来会被补位顶上），
     * 而不是当成包名去查应用列表 —— 那必然查不到，还会占掉一次补位。
     */
    public static boolean isBuiltin(String key) {
        return key != null && key.startsWith("__");
    }

    /** 内置项的中文名，给面板标题和"更换「XX」"用；普通应用返回 null。 */
    public static String builtinLabel(String key) {
        if (key == null) return null;
        switch (key) {
            case KEY_DIAL:     return "电话";
            case KEY_SMS:      return "短信";
            case KEY_BROWSER:  return "浏览器";
            case KEY_SETTINGS: return "设置";
            case KEY_GRID:     return "应用";
            default:           return null;
        }
    }

    /**
     * 追加一格到末尾（Dock 栏上那个虚线「+」的动作）。
     *
     * 已经在栏里的不再加第二次：Dock 是"常用入口"，同一个应用放两格不增加任何
     * 可达性，只把本来能再放一格的位置占掉。用户要点两下才发现"没反应"，
     * 看起来更像坏了 —— 所以重复时返回 false，让宿主给出提示。
     *
     * 也不管格数上限：格数是用户在设置里定死的（3~6），栏里有几个空格由
     * {@code DockView} 算，能点到「+」就说明还空着格 —— 这里再加一道上限判断
     * 只会变成第二个口径，迟早和栏上画的对不上。
     *
     * @return 是否真的加了
     */
    public static boolean addAtEnd(Context c, String key) {
        if (key == null || key.length() == 0) return false;
        List<String> cur = new ArrayList<>(Prefs.dock(c));
        if (cur.contains(key)) return false;
        cur.add(key);
        Prefs.setDock(c, cur);
        return true;
    }

    /**
     * 设定栏里的格数。
     *
     * 调小时**直接截掉末尾多余的**（2026-11-03 用户拍板）：调档之后栏里立刻少一个
     * 图标，如果配置里还留着那个应用，用户下次把格数调回来会惊讶地发现"它又回来了"，
     * 于是分不清到底删没删。宁可让他重新加一次，也不要一个看不见却还在的状态。
     *
     * 调大时什么都不补：新格子先画成虚线「+」，用户自己去填 —— 替他随便塞一个
     * 应用才是真正让人摸不着头脑的事。
     *
     * @return 截掉了几个（0 = 没删东西）
     */
    public static int setCount(Context c, int n) {
        int v = Math.max(Prefs.DOCK_COUNT_MIN, Math.min(Prefs.DOCK_COUNT_MAX, n));
        Prefs.setDockCount(c, v);
        List<String> cur = new ArrayList<>(Prefs.dock(c));
        if (cur.size() <= v) return 0;
        int cut = cur.size() - v;
        Prefs.setDock(c, new ArrayList<>(cur.subList(0, v)));
        return cut;
    }

    /**
     * 把第 index 格换成 key（包名）。
     *
     * @return 是否真的改了。越界时一个字都不写 —— 用户挑完应用回来，配置却在
     *         这中间被别的入口改短了，这种情况宁可什么都不做，也不能写坏列表。
     */
    public static boolean replaceAt(Context c, int index, String key) {
        if (key == null || index < 0) return false;
        List<String> cur = new ArrayList<>(Prefs.dock(c));
        if (index >= cur.size()) return false;
        if (key.equals(cur.get(index))) return false;
        cur.set(index, key);
        Prefs.setDock(c, cur);
        return true;
    }

    /**
     * 按 key 移除一格。
     *
     * 按 key 而不是按下标：Dock 里允许出现同一个应用两次（用户自己配的），
     * 下标在"删了一个之后"就全部错位，而 key 至少能明确删掉一个。
     *
     * @return 移除后剩下的格数，没找到时返回 -1。
     */
    public static int removeKey(Context c, String key) {
        if (key == null) return -1;
        List<String> cur = new ArrayList<>(Prefs.dock(c));
        if (!cur.remove(key)) return -1;
        Prefs.setDock(c, cur);
        return cur.size();
    }
}
