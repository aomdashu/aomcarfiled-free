package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 单行文本输入浮层。
 *
 * Sheet 家族里唯一带 EditText 的成员，为「常用目的地」而设。视觉与 Sheet 严格同款：
 * 深色卡片、圆角、同一个字重体系——系统 Dialog 在 DeviceDefault 主题下的浅色问题
 * （README §5）对它同样成立，所以照样自绘。
 *
 * 输入依赖车机 ROM 自带的输入法。少数精简 ROM 没有 IME，此时 EditText 点了没反应，
 * 这是系统层的缺口，应用侧无法补——目的地清空（点「清除」）不依赖输入法，留作退路。
 */
public final class InputSheet {

    public interface Callback {
        void onDone(String text);
    }

    private InputSheet() {}

    public static void show(final Activity a, String title, String hint,
                            String initial, final Callback cb) {
        if (a == null || a.isFinishing()) return;
        final FrameLayout decor = (FrameLayout) a.findViewById(android.R.id.content);
        if (decor == null) return;

        final FrameLayout overlay = new FrameLayout(a);
        overlay.setBackgroundColor(0xB8000000);
        overlay.setClickable(true);   // 吃掉点击，避免穿透

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
        bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
        card.setBackground(bg);

        TextView t = new TextView(a);
        t.setText(title);
        Ui.textSize(t, 18);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Ui.typeface(2));
        card.addView(t);

        final EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        Ui.textSize(et, 14);
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.TEXT_FAINT);
        et.setHint(hint);
        et.setText(initial == null ? "" : initial);
        et.setSelection(et.getText().length());
        et.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        et.setBackground(Ui.rounded(Ui.alpha(Ui.TEXT, 0.06f), Ui.dpf(a, 12)));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.topMargin = Ui.dp(a, 16);
        card.addView(et, etLp);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(a, 16);
        card.addView(row, rowLp);

        TextView cancel = button(a, "取消", Ui.TEXT_DIM);
        TextView ok = button(a, "确定", Ui.ACCENT);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.rightMargin = Ui.dp(a, 8);
        row.addView(cancel, half);
        row.addView(ok, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable close = new Runnable() {
            @Override
            public void run() {
                ViewParent p = overlay.getParent();
                if (p instanceof ViewGroup) ((ViewGroup) p).removeView(overlay);
                Sheet.clearIfCurrent(overlay);
            }
        };

        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close.run();
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close.run();
                if (cb != null) cb.onDone(et.getText().toString());
            }
        });
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close.run();
            }
        });

        overlay.addView(card, new FrameLayout.LayoutParams(
                Ui.dp(a, 320), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        decor.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Sheet.adopt(overlay);   // 返回键 = 取消
        et.requestFocus();
    }

    private static TextView button(Activity a, String text, int color) {
        TextView tv = new TextView(a);
        tv.setText(text);
        Ui.textSize(tv, 14);
        tv.setTextColor(color);
        tv.setTypeface(Ui.typeface(2));
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(Ui.dp(a, 44));
        GradientDrawable bgc = Ui.rounded(Ui.alpha(Ui.TEXT, 0.06f), Ui.dpf(a, 12));
        tv.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.10f)),
                bgc, Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 12))));
        tv.setClickable(true);
        return tv;
    }
}
