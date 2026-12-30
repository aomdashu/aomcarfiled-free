package cn.aomcarfiled.menu;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import cn.aomcarfiled.data.ClockStyle;
import cn.aomcarfiled.data.ClockStyleThumb;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.ClockStyleThumbView;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * m443：时间卡样式选择面板 —— **三张缩略图并排**（用户「时间卡样式改为缩略图，
 * 不用文字」）。
 *
 * <h4>为什么不再走 {@link Sheet#show}</h4>
 *
 * 通用 Sheet 写死 320dp 宽、条目是「标题 + 副标题」两行字。这一版要的是三张
 * **横向并排的缩略图**，两项都对不上：
 *
 * <ul>
 *   <li>320dp 里塞三列，每列 88dp 宽；按 231:200 的卡比例高度只有 76dp，
 *       表盘刻度与指针会糊成一团，"表盘时钟"和"数字时间"看起来一样。</li>
 *   <li>{@code Sheet.Item} 只有 label/hint/color，没有"放一个自绘 View"的位置。</li>
 * </ul>
 *
 * 所以本面板自建，做法与 {@code Pages.showBigTimeAlphaSheet} 同源：共用
 * {@code Sheet.TAG_OVERLAY} 与 {@code Sheet.clearStale/adopt}，保证两套浮层能
 * 互相清干净（m234 的教训：叠层后返回键只关掉最上面一层）。
 */
public final class ClockStyleThumbMenu {

    private ClockStyleThumbMenu() {
    }

    /**
     * 弹出缩略图面板。
     *
     * @param rebuild 选完后要执行的重建动作（宿主 applyLayout）。
     */
    public static void show(Activity a, final Runnable rebuild) {
        if (a == null || a.isFinishing()) return;
        final FrameLayout decor = (FrameLayout) a.findViewById(android.R.id.content);
        if (decor == null) return;

        // 与 Sheet.show 共用清场逻辑：不这么做的话两套浮层会互相压着不消失。
        Sheet.clearStale(a);

        final FrameLayout overlay = new FrameLayout(a);
        overlay.setTag(Sheet.TAG_OVERLAY);
        overlay.setBackgroundColor(0xB8000000);
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(decor, overlay);
            }
        });

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, ClockStyleThumb.PANEL_PAD_DP);
        sheet.setPadding(pad, pad, pad, Ui.dp(a, 12));
        GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
        bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
        sheet.setBackground(bg);
        sheet.setClickable(true);   // 吃掉点击，避免穿透到遮罩

        TextView title = new TextView(a);
        title.setText("时间卡样式");
        Ui.textSize(title, 18);
        title.setTextColor(Ui.TEXT);
        title.setTypeface(Ui.typeface(2));
        sheet.addView(title);

        /*
         * 副标题只留"选中即固定"这句行为说明，不提每档叫什么 ——
         * 名字要靠图看出来，写出来就违背了"不用文字"。
         */
        TextView sub = new TextView(a);
        sub.setText("选中即固定，不再随卡片高度自动切换");
        Ui.textSize(sub, 11);
        sub.setTextColor(Ui.TEXT_FAINT);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(a, 4);
        sheet.addView(sub, subLp);

        // ---- 三张缩略图并排 ----
        LinearLayout rowView = new LinearLayout(a);
        rowView.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(a, 16);
        sheet.addView(rowView, rowLp);

        int panelW = Ui.dp(a, ClockStyleThumb.PANEL_WIDTH_DP);
        /*
         * 密度必须走 ClockStyleThumb.density()（内含 CAL_DENSITY 地板），不能直接用
         * getDisplayMetrics().density：面板宽度是 Ui.dp() 按 1.75 算的，缩略图若按
         * 物理 1.5 算就两套口径 —— 实测三列内容只铺到行宽的 61%，右边空一大块。
         */
        float density = ClockStyleThumb.density(
                a.getResources().getDisplayMetrics().density);
        float cellW = ClockStyleThumb.cellWidth(panelW - pad * 2, density);
        // View 宽要减掉格内边距，否则比格内容区大、被 FrameLayout 裁掉（高度跟着歪，宽高比失真）。
        float viewW = ClockStyleThumb.viewWidth(cellW, density);
        int viewH = Math.round(ClockStyleThumb.thumbHeight(viewW));
        int gap = Ui.dp(a, ClockStyleThumb.GAP_DP);
        final int current = Prefs.clockStyle(a);

        for (int i = 0; i < ClockStyle.COUNT; i++) {
            final int style = i;
            rowView.addView(cell(a, style, current == style,
                            Math.round(viewW), viewH, decor, overlay, rebuild),
                    cellParams(i, gap));
        }

        overlay.addView(sheet, new FrameLayout.LayoutParams(
                panelW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // m745：在长按时间卡面板内提供「时间透明度」入口（三样式共用日/夜双档）。
        int dayPct = cn.aomcarfiled.data.BigTimeAlpha.display(Prefs.bigTimeAlphaDay(a), false);
        int nightPct = cn.aomcarfiled.data.BigTimeAlpha.display(Prefs.bigTimeAlphaNight(a), true);
        TextView alphaBtn = new TextView(a);
        alphaBtn.setText("时间透明度 · 日间 " + dayPct + "% / 夜间 " + nightPct + "%");
        Ui.textSize(alphaBtn, 14);
        alphaBtn.setTextColor(Ui.ACCENT);
        alphaBtn.setTypeface(Ui.typeface(2));
        alphaBtn.setGravity(Gravity.CENTER);
        alphaBtn.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
        GradientDrawable alphaBg = Ui.rounded(Ui.alpha(Ui.ACCENT, 0.10f), Ui.dpf(a, 12));
        alphaBg.setStroke(Ui.dp(a, 1), Ui.alpha(Ui.ACCENT, 0.28f));
        alphaBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(
                Ui.alpha(Ui.ACCENT, 0.12f)), alphaBg,
                Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 12))));
        alphaBtn.setClickable(true);
        alphaBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Activity host = (Activity) v.getContext();
                close(decor, overlay);
                cn.aomcarfiled.settings.Pages.showBigTimeAlphaSheet(host, rebuild);
            }
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.topMargin = Ui.dp(a, 14);
        sheet.addView(alphaBtn, aLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Ui.dp(a, 10);
        TextView cancel = new TextView(a);
        cancel.setText("取消");
        Ui.textSize(cancel, 14);
        cancel.setTextColor(Ui.TEXT_DIM);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
        cancel.setBackground(Ui.rounded(Ui.alpha(Ui.TEXT, 0.06f), Ui.dpf(a, 12)));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(decor, overlay); }
        });
        sheet.addView(cancel, cLp);

        decor.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 登记成最上面一层：车机上用户按返回就是取消，宿主的 onBackPressed 只认 dismissTop()。
        Sheet.adopt(overlay);
    }

    /** 三列等分，间距放在相邻两列之间。 */
    private static LinearLayout.LayoutParams cellParams(int index, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = index == 0 ? 0 : gap / 2;
        lp.rightMargin = index == ClockStyle.COUNT - 1 ? 0 : gap / 2;
        return lp;
    }

    /**
     * 一张缩略图格：自绘的 {@link ClockStyleThumbView} + 选中描边。
     *
     * <p>选中态用主题色 2dp 描边 —— 与 {@code PresetPicker} 的选中口径一致
     * （selected ? ACCENT 2dp : EDGE 1dp）。三张图之间没有文字区分，描边是
     * 唯一能看出"当前是哪一档"的信号，必须够明显。
     */
    private static View cell(Activity a, final int style, boolean selected, int w, int h,
                             final FrameLayout decor, final View overlay, final Runnable rebuild) {
        FrameLayout box = new FrameLayout(a);
        GradientDrawable bg = Ui.rounded(
                selected ? Ui.CARD_HI : Ui.CARD, Ui.dpf(a, 14));
        bg.setStroke(Ui.dp(a, selected ? 2 : 1), selected ? Ui.ACCENT : Ui.EDGE);
        box.setBackground(new RippleDrawable(ColorStateList.valueOf(
                Ui.alpha(Ui.TEXT, 0.08f)), bg,
                Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 14))));
        box.setClickable(true);
        box.setContentDescription(ClockStyle.nameOf(style) + "，"
                + (selected ? "当前样式" : "点按切换"));

        ClockStyleThumbView pv = new ClockStyleThumbView(a, style);
        FrameLayout.LayoutParams pvLp = new FrameLayout.LayoutParams(w, h);
        pvLp.gravity = Gravity.CENTER;
        box.addView(pv, pvLp);

        int inset = Ui.dp(a, ClockStyleThumb.CELL_INSET_DP);
        box.setPadding(inset, inset, inset, inset);

        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Activity host = (Activity) v.getContext();
                boolean changed = Prefs.clockStyle(host) != style;
                if (changed) Prefs.setClockStyle(host, style);
                close(decor, overlay);
                // 同值早退：不白重建一次（重建会整卡闪一下）。
                if (changed && rebuild != null) rebuild.run();
            }
        });
        return box;
    }

    private static void close(ViewGroup decor, View overlay) {
        if (overlay == null) return;
        decor.removeView(overlay);
        Sheet.clearIfCurrent(overlay);
    }
}
