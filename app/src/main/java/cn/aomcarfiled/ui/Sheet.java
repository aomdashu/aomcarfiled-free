package cn.aomcarfiled.ui;

import cn.aomcarfiled.BuildConfig;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 自绘操作浮层。
 *
 * 不用 AlertDialog 的原因很具体：系统 Dialog 跟随 DeviceDefault 的明暗主题，
 * 在车机 ROM 上经常弹出一块浅灰面板 —— 整个产品是深色单色系，等于每次操作都
 * 闪一块异色出来。自己画一个只要一百行，还能一次改全站。
 *
 * 现在桌面（组件菜单、添加组件）和应用抽屉（应用长按菜单）共用这一套。
 */
public final class Sheet {

    /** 浮层里的一个操作项。 */
    public static final class Item {
        public final String label;
        public final String hint;
        public final int color;
        public final Runnable run;

        public Item(String label, String hint, int color, Runnable run) {
            this.label = label;
            this.hint = hint;
            this.color = color;
            this.run = run;
        }

        public Item(String label, int color, Runnable run) {
            this(label, null, color, run);
        }
    }

    private Sheet() {}

    /*
     * 当前打开的浮层。
     *
     * 这个引用只为一件事存在：让返回键能关掉面板。车机上用户不会去找"取消"按钮，
     * 他就是按返回 —— 之前浮层不接返回，按一下等于什么都没发生，看起来像卡住了。
     * 用 WeakReference 是为了不给 Activity 添一条静态泄漏路径。
     */
    private static java.lang.ref.WeakReference<View> current;

    /**
     * m234：本类挂上去的遮罩层的标记。
     *
     * 用来在 {@link #show} 里把历史遗留的旧遮罩一次性清干净 —— 只靠
     * {@link #current} 记不住叠了多层的场景（每次 onResume 都会重弹一次）。
     *
     * m335 起改为 public：大时间透明度面板需要自己搭一套带滑条的浮层（Sheet 只支持
     * 固定 Item 列表），但它必须和这里共用同一个标记，否则两套浮层互相清不掉 ——
     * 打开其中一个时另一个还留在屏上。
     */
    public static final String TAG_OVERLAY = "leghome.Sheet.overlay";

    /**
     * m335：按标记清掉所有遗留浮层。自定义浮层在挂自己之前调用，行为与
     * {@link #show} 内部那段完全一致（反序摘除，避免叠层）。
     */
    public static void clearStale(android.app.Activity a) {
        if (a == null) return;
        android.view.View decor = a.findViewById(android.R.id.content);
        if (!(decor instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup g = (android.view.ViewGroup) decor;
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            android.view.View stale = g.getChildAt(i);
            if (TAG_OVERLAY.equals(stale.getTag())) g.removeViewAt(i);
        }
    }

    /**
     * 浮层开/关的旁听者。
     *
     * 存在的理由很具体：悬浮版高德是一个**系统级浮窗**，层级在我们整个 Activity 之上，
     * 而我们的菜单是 Activity 里自绘的 —— 地图一旦铺满地图位，居中的面板就会被盖掉
     * 大半（实测面板 [360,122][920,598]，地图占 [28,81][798,692]，盖掉三分之二）。
     * 桌面自己没法把面板提到别人的窗口之上，所以改成"开菜单时请地图先让开，关掉再回来"。
     */
    public interface Observer {
        void onSheetShown();

        void onSheetHidden();
    }

    private static java.lang.ref.WeakReference<Observer> observer;

    public static void setObserver(Observer o) {
        observer = o == null ? null : new java.lang.ref.WeakReference<Observer>(o);
    }

    private static void notify(boolean shown) {
        Observer o = observer == null ? null : observer.get();
        if (o == null) return;
        if (shown) o.onSheetShown();
        else o.onSheetHidden();
    }

    /** 关掉最上面的浮层。返回 true 表示确实有关掉一层，宿主应当吃掉这次返回。 */
    public static boolean isShowing() {
        View v = current == null ? null : current.get();
        return v != null && v.getParent() != null && v.isShown();
    }

    public static boolean dismissTop() {
        View v = current == null ? null : current.get();
        if (v == null) return false;
        android.view.ViewParent p = v.getParent();
        if (p instanceof ViewGroup) {
            ((ViewGroup) p).removeView(v);
        }
        current = null;
        notify(false);
        return true;
    }

    /** m735：统一弹窗入场/退场时长（纯硬件属性动画，2G 车机零常驻开销）。 */
    static final long ANIM_IN_MS = 180L;
    static final long ANIM_OUT_MS = 110L;
    private static final android.view.animation.Interpolator DECEL =
            new android.view.animation.DecelerateInterpolator();

    /** 统一浮层入场：遮罩淡入 + 面板轻微上浮缩放。 */
    static void animateIn(View overlay, View panel) {
        if (overlay == null) return;
        overlay.animate().cancel();
        overlay.setAlpha(0f);
        overlay.animate().alpha(1f).setDuration(140L).setInterpolator(DECEL).start();
        if (panel != null) {
            panel.animate().cancel();
            panel.setAlpha(0f);
            panel.setScaleX(0.96f);
            panel.setScaleY(0.96f);
            panel.setTranslationY(Ui.dpf(panel.getContext(), 14f));
            panel.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(ANIM_IN_MS)
                    .setInterpolator(DECEL)
                    .start();
        }
    }

    /** 统一浮层退场：防重复触发，动画结束后再 removeView。 */
    static void animateOut(final View overlay, final Runnable onEnd) {
        if (overlay == null) { if (onEnd != null) onEnd.run(); return; }
        if (Boolean.TRUE.equals(overlay.getTag())) return;
        overlay.setTag(Boolean.TRUE);
        overlay.animate().cancel();
        View panel = (overlay instanceof ViewGroup && ((ViewGroup) overlay).getChildCount() > 0)
                ? ((ViewGroup) overlay).getChildAt(0) : null;
        if (panel != null) {
            panel.animate().cancel();
            panel.animate().scaleX(0.97f).scaleY(0.97f).alpha(0f)
                    .setDuration(ANIM_OUT_MS).setInterpolator(DECEL).start();
        }
        overlay.animate().alpha(0f).setDuration(ANIM_OUT_MS).setInterpolator(DECEL)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        android.view.ViewParent p = overlay.getParent();
                        if (p instanceof ViewGroup) ((ViewGroup) p).removeView(overlay);
                        if (onEnd != null) onEnd.run();
                    }
                }).start();
    }

    private static void close(final View overlay) {
        animateOut(overlay, new Runnable() {
            @Override public void run() {
                if (current != null && current.get() == overlay) {
                    current = null;
                    Sheet.notify(false);
                }
            }
        });
    }

    /**
     * 把别的浮层登记成"最上面这一层"。
     *
     * 不是 Sheet 本体的浮层（历史上是布局选择器，今为 DockMenu 等面板）
     * 同样要能被返回键关掉 —— 车机上用户按返回就是"取消"。与其让每个浮层
     * 各写一套返回键逻辑，不如统一登记到这里，宿主的 onBackPressed 只认
     * dismissTop() 一个入口。
     */
    public static void adopt(View overlay) {
        current = new java.lang.ref.WeakReference<View>(overlay);
        /*
         * 和 Sheet.show 同一条规矩：浮层一出现就请悬浮地图让开。
         *
         * 漏了这一句的后果实测过：布局面板是三张缩略图横排，宽度快吃满屏幕，
         * 左边一张正好落在高德的浮窗底下 —— 用户眼里是"换布局面板被地图切掉了
         * 一半"，而且那一半还挺关键（就是当前选中的那一项）。
         */
        notify(true);
    }

    /** 浮层自己关掉了：它正好是登记的那一层时清掉登记，别让返回键去关一个已经不在的视图。 */
    public static void clearIfCurrent(View overlay) {
        View v = current == null ? null : current.get();
        if (v == overlay) {
            current = null;
            notify(false);
        }
    }

    /**
     * m698：调试包把浮层每个选项的屏幕矩形打进 logcat。
     *
     * <p>同 {@code SettingsActivity.logRowBounds}：本机 uiautomator dump 拿不到节点，
     * 「Dock 宽度 → 大」这类选择只能靠坐标撞，打一行矩形就能一次点中。
     */
    private static void logItemBounds(final View v, final String label) {
        if (!BuildConfig.DEBUG) return;
        v.post(new Runnable() {
            @Override public void run() {
                if (v.getWidth() == 0) return;
                int[] xy = new int[2];
                v.getLocationOnScreen(xy);
                android.util.Log.d("aomcarfiled.SheetItem", label + " ["
                        + xy[0] + "," + xy[1] + "][" + (xy[0] + v.getWidth())
                        + "," + (xy[1] + v.getHeight()) + "]");
            }
        });
    }

    public static void show(Activity a, String title, String sub, Item... items) {
        if (a == null || a.isFinishing()) return;
        final FrameLayout decor = (FrameLayout) a.findViewById(android.R.id.content);
        if (decor == null) return;

        /*
         * m234：先清掉遗留的旧浮层，再挂新的。
         *
         * 旧实现里 {@link #current} 只是「最后一层」的单引用，close()/dismissTop()
         * 也只摘它指向的那一层；而 onResume（从系统设置、负一屏、应用抽屉回来）
         * 会再走一次 GuideSheet.maybeAutoShow → Sheet.show，每次都 decor.addView
         * 一层新遮罩，旧的没人摘 —— 实测「桌面体检」在桌面上叠出 2 层，
         * 反复进出能叠到 5 层（1 → 3 → 5）。表现就是用户说的
         * 「当前桌面体检不在最上层」：外层 0xB8 遮罩把里层面板压暗、
         * 两层标题错位，看着像被别的东西盖住了。
         *
         * 按 tag 反序清场而不是只摘 current：叠了多层时 current 只记得最上面那层，
         * 摘一层仍会留下历史遗留层。
         */
        for (int i = decor.getChildCount() - 1; i >= 0; i--) {
            View stale = decor.getChildAt(i);
            if (TAG_OVERLAY.equals(stale.getTag())) decor.removeViewAt(i);
        }

        final FrameLayout overlay = new FrameLayout(a);
        overlay.setTag(TAG_OVERLAY);
        overlay.setBackgroundColor(0xB8000000);

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        sheet.setPadding(pad, pad, pad, Ui.dp(a, 12));
        GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
        bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
        sheet.setBackground(bg);
        sheet.setClickable(true);   // 吃掉点击，避免穿透到遮罩

        TextView t = new TextView(a);
        t.setText(title);
        Ui.textSize(t, 18);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Ui.typeface(2));
        sheet.addView(t);

        if (sub != null && sub.length() > 0) {
            TextView s = new TextView(a);
            s.setText(sub);
            Ui.textSize(s, 11);
            s.setTextColor(Ui.TEXT_FAINT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, 4);
            sheet.addView(s, lp);
        }

        // 操作项放进一个可滚动的 body：组件目录最多 6 项，加上"桌面设置"和"取消"
        // 在 720px 高的横屏车机上会顶出屏幕。宁可滚动，也不能让最后一项点不到。
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);

        boolean first = true;
        int needed = 0;
        for (final Item it : items) {
            TextView b = button(a, it.label, it.hint, it.color);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, first ? 16 : 8);
            first = false;
            body.addView(b, lp);
            logItemBounds(b, it.label);
            needed += Ui.dp(a, (it.hint != null && it.hint.length() > 0 ? 52 : 44) + 8);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    close(overlay);
                    if (it.run != null) it.run.run();
                }
            });
        }

        TextView cancel = button(a, "取消", null, Ui.TEXT_DIM);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Ui.dp(a, first ? 16 : 8);
        body.addView(cancel, cLp);
        needed += Ui.dp(a, 52);

        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        int chrome = Ui.dp(a, 28 + 20 + 20 + 32);          // 标题 + 说明 + 内外边距
        /*
         * 面板内容区的最大高度。
         *
         * 原来取 0.72×屏高，720p 车机上只剩 343px —— 单行 52dp 的项只露得出三行多。
         * 组件目录那种长列表无所谓（反正要滚），但"应用数量"是四选一：第 4 档藏在
         * 滚动区外，用户会以为只有 3~5 三个选项。放到 0.90 之后 5 行（4 档 + 取消）
         * 一屏看得完；chrome 这里仍然按 100dp 保守预留（实测只有约 78dp），
         * 所以整片面板连边距一起仍在屏幕内。
         */
        int maxBody = (int) (screenH * 0.90f) - chrome;
        int bodyH = Math.min(needed, Math.max(maxBody, Ui.dp(a, 120)));

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                needed > maxBody ? bodyH : ViewGroup.LayoutParams.WRAP_CONTENT);
        sheet.addView(sv, svLp);

        overlay.addView(sheet, new FrameLayout.LayoutParams(
                Ui.dp(a, 320), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        overlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close(overlay);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close(overlay);
            }
        });

        decor.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        current = new java.lang.ref.WeakReference<View>(overlay);
        notify(true);
        animateIn(overlay, sheet);
    }

    /** 二次确认。用于"恢复默认布局"这类会覆盖用户配置的动作用。 */
    public static void confirm(Activity a, String title, String sub, String okLabel,
                               int okColor, final Runnable ok) {
        show(a, title, sub, new Item(okLabel, okColor, ok));
    }

    /**
     * m28：数值步进面板（偏移补偿面板泛化）——副标题实时显示当前值，
     * 每档步进一行（粗调/细调标签），点完留在本面板连调，末尾带"重置"行。
     *
     * @param title   面板标题（如「补偿X坐标」）
     * @param unit    数值单位文案（如 " px"）
     * @param current 取当前值（重开面板与重置行都实时读它）
     * @param steps   步进档位（负值在前正值在后）
     * @param onApply 落盘回调（收到的是步进量；调用方自行 clamp/持久化/刷新）
     * @param onReset 重置回调（归默认值）
     */
    /*
     * m716：这里原本用 java.util.function.IntSupplier / IntConsumer。
     *
     * 那两个类在 Android 上是 **API 24** 才有，而本工程 minSdk 23、目标车机是 Android 6.0.1。
     * 默认 D8 不做 core library desugaring（工程零三方依赖，也没有 desugar_jdk_libs），
     * 所以只要用户点进"地图 → 补偿 X/Y 坐标"，加载到这个方法签名就会
     * NoClassDefFoundError: java.util.function.IntSupplier 直接崩。
     * 换成自定义单方法接口后 lambda 语法照旧，运行时是 D8 合成的类，API 23 完全可用。
     */
    public interface IntSrc { int get(); }

    /** 应用一次步进值（替代 java.util.function.IntConsumer，原因同上）。 */
    public interface IntAct { void accept(int v); }

    public static void showStepper(Activity a, String title, String unit,
                                   IntSrc current,
                                   int[] steps,
                                   IntAct onApply,
                                   Runnable onReset) {
        java.util.List<Item> items = new java.util.ArrayList<>();
        for (final int step : steps) {
            final String tag = Math.abs(step) >= 10 ? "（粗调）"
                    : (Math.abs(step) <= 2 ? "（细调）" : "");
            items.add(new Item(
                    (step > 0 ? "+" : "") + step + unit + " " + tag,
                    "当前：" + current.get() + unit, Ui.TEXT, new Runnable() {
                @Override public void run() {
                    onApply.accept(step);
                    showStepper(a, title, unit, current, steps, onApply, onReset);
                }
            }));
        }
        items.add(new Item("重置", "回到默认值", Ui.TEXT_DIM, new Runnable() {
            @Override public void run() {
                onReset.run();
                showStepper(a, title, unit, current, steps, onApply, onReset);
            }
        }));
        show(a, title, "当前：" + current.get() + unit, items.toArray(new Item[0]));
    }

    /**
     * 按钮。
     *
     * 有 hint 时做成两行（主标题 + 说明）：像"桌面设置 · 默认桌面、返回键"这种
     * 塞不进一行的长文案，压成一行会被截断成一串省略号，用户根本不知道点进去是什么。
     */
    private static TextView button(Activity a, String text, String hint, int color) {
        boolean hasHint = hint != null && hint.length() > 0;

        TextView tv = new TextView(a);
        Ui.textSize(tv, 14);
        tv.setTextColor(color);
        tv.setGravity(hasHint ? (Gravity.CENTER_VERTICAL | Gravity.START) : Gravity.CENTER);
        tv.setTypeface(Ui.typeface(2));

        if (hasHint) {
            // 两行要两种字号和深浅：拼成一个 String 用 "\n" 会让说明文字和标题
            // 一样粗一样亮，看不出主次。用 Span 而不是两个 TextView，是为了让整块
            // 保持单一点击热区。
            SpannableStringBuilder ssb = new SpannableStringBuilder(text);
            ssb.append('\n');
            int start = ssb.length();
            ssb.append(hint);
            ssb.setSpan(new AbsoluteSizeSpan(Math.round(Ui.sp(a, 11))), start, ssb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new ForegroundColorSpan(Ui.alpha(color, 0.62f)), start, ssb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tv.setText(ssb);
            tv.setLineSpacing(Ui.dpf(a, 3), 1f);
        } else {
            tv.setText(text);
        }

        int php = Ui.dp(a, 14);
        int pv = Ui.dp(a, 8);
        if (hasHint) {
            tv.setPadding(php, pv, php, pv);
            tv.setMinHeight(Ui.dp(a, 52));
        } else {
            tv.setPadding(php, 0, php, 0);
            tv.setMinHeight(Ui.dp(a, 44));
        }

        /*
         * m606：弹层行改走统一下压背景（圆角 12→ButtonTokens 14dp）。
         * 原来用 RippleDrawable，在 2G 车机上按下那圈水波会掉帧；改成一档底色变化，
         * 与设置行/负一屏按钮同一种手感。可见边缘仍是 52dp 行高的圆角块。
         */
        tv.setBackground(Ui.pressable(a));
        tv.setClickable(true);
        tv.setMinimumHeight(Ui.dp(a, cn.aomcarfiled.ui.ButtonTokens.ROW_DP));
        return tv;
    }
}
