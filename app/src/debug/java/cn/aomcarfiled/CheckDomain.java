package cn.aomcarfiled;

import android.app.Activity;
import android.view.View;

import java.util.List;

/**
 * 自检分域的公共基类（m200）。
 *
 * 为什么要拆：SelfCheckActivity 到 m199 已涨到 2333 行、30 个 check 方法、
 * 149 条断言挤在一个文件里，改哪一块都要在两千多行里翻。按业务域切成
 * Settings / Layout / TimeMedia / GardenNight 四个子类后，每个文件只装
 * 自己那一域，边界清楚、review 时能一眼看完。
 *
 * 为什么用继承而不是把 ok/info/group 做成静态工具：这三件事都要往
 * 宿主 Activity 的 rows 里追加并累加两个计数器，状态天然属于宿主；
 * 拆成静态工具就得把计数器到处传，反而更乱。子类只声明检查方法、
 * 不持有状态，宿主每次 new 一个用完即弃。
 */
abstract class CheckDomain {

    /** 结果宿主：Activity 提供 Context 与结果收集，CheckDomain 只写不读。 */
    interface Sink {
        Activity activity();

        void addGroup(String title);

        void addOk(String name, String detail, boolean pass);

        void addInfo(String name, String detail);
    }

    protected final Sink sink;

    CheckDomain(Sink sink) {
        this.sink = sink;
    }

    /** Activity 上下文（子类里到处要用 Ui.dp / Prefs / 构造 View）。 */
    protected final Activity a() {
        return sink.activity();
    }

    protected final void group(String title) {
        sink.addGroup(title);
    }

    /** 第 4 参是旧签名里的占位（恒传 null），保留它可以让搬过来的断言体一字不改。 */
    protected final void ok(String name, String detail, boolean pass, Void none) {
        sink.addOk(name, detail, pass);
    }

    protected final void info(String name, String detail) {
        sink.addInfo(name, detail);
    }

    // ---------------- 分域公用小工具（原散在 SelfCheckActivity 里的静态方法） ----------------

    /** 两张字符串表的差集首项，用于「迁移还有老 id 没归正」这类诊断文案。 */
    static String diff(List<String> a, List<String> b) {
        for (String s : a) if (!b.contains(s)) return s;
        return "?";
    }

    /** 0~255 亮度（纯整数，避免浮点抖动影响断言）。 */
    static int luma(int c) {
        return (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587
                + android.graphics.Color.blue(c) * 114) / 1000;
    }

    /** 把一棵 View 树里的 TextView 收进 out（设置分组顺序断言用）。 */
    static void collectTextViews(View v, List<android.widget.TextView> out) {
        if (v instanceof android.widget.TextView) out.add((android.widget.TextView) v);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTextViews(g.getChildAt(i), out);
        }
    }
}
