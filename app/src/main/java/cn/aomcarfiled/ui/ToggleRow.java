package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 整行只保留一个可点击开关，文字说明与状态不会分成两个焦点。 */
public final class ToggleRow extends LinearLayout implements Checkable {
    private boolean checked;
    private final Indicator indicator;

    public ToggleRow(Context context, String title, String detail, boolean checked,
                     boolean enabled, View.OnClickListener toggle) {
        super(context);
        this.checked = checked;
        setOrientation(HORIZONTAL); setGravity(Gravity.CENTER_VERTICAL);
        // m606：与控制中心/导航钮同一圆角与按下反馈（改前整行无反馈）。
        setBackground(Ui.pressable(context));
        // m608：行高对齐 ButtonTokens.ROW_DP(48dp)，左右内距 14dp 与 valueRow 同档。
        setMinimumHeight(Ui.dp(context, cn.aomcarfiled.data.ButtonMetrics.ROW_DP));
        setEnabled(enabled);
        setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10));
        /*
         * m626（用户「设置去除三级页面多余的图标」）：撤掉 m608 的左图标槽。
         *
         * 撤的原因不是图标难看，而是它**命中不了就塞一个中性 info**：65 行里 28 行
         * 落到兜底，右栏近一半的行都在挂一个没有含义的圆圈，比留空更难读。
         * 那些真命中语义的（壁纸→图片、亮度→太阳）也一起撤 —— 同一栏里"有的有、
         * 有的没有"比"全都没有"更乱，一致性优先。
         *
         * 槽撤掉后文字直接贴 14dp 内距起排，行高与按下反馈都不动。
         */
        LinearLayout text = new LinearLayout(context); text.setOrientation(VERTICAL);
        TextView label = new TextView(context); label.setText(title); Ui.textSize(label, 15);
        label.setTextColor(enabled ? Ui.TEXT : Ui.TEXT_FAINT); text.addView(label);
        if (detail != null && detail.length() > 0) {
            TextView hint = new TextView(context); hint.setText(detail); Ui.textSize(hint, 11);
            hint.setTextColor(Ui.TEXT_FAINT);
            LayoutParams hp = new LayoutParams(-1, -2); hp.topMargin = Ui.dp(context, 3);
            text.addView(hint, hp);
        }
        text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LayoutParams tp = new LayoutParams(0, -2, 1f); tp.rightMargin = Ui.dp(context, 16);
        addView(text, tp);
        indicator = new Indicator(context); indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(indicator, new LayoutParams(Ui.dp(context, 46), Ui.dp(context, 26)));
        setContentDescription(detail == null || detail.length() == 0 ? title : title + "，" + detail);
        setOnClickListener(view -> {
            if (!isEnabled()) return;
            toggle();
            if (toggle != null) toggle.onClick(this);
        });
    }

    @Override public boolean isChecked() { return checked; }
    @Override public void setChecked(boolean value) {
        checked = value;
        if (indicator != null) indicator.invalidate();
    }
    @Override public void toggle() { setChecked(!checked); }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch"); info.setCheckable(true); info.setChecked(checked);
    }

    private final class Indicator extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();
        private final boolean night;
        Indicator(Context context) {
            super(context); night = cn.aomcarfiled.data.NightMode.isNight(context);
        }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            int color = checked ? Ui.ACCENT : night ? 0xFF292929 : 0xFFD1D3D5;
            paint.setColor(isEnabled() && ToggleRow.this.isEnabled() ? color : Ui.alpha(color, .45f));
            track.set(0, 0, w, h); canvas.drawRoundRect(track, h / 2f, h / 2f, paint);
            paint.setColor(ToggleRow.this.isEnabled() ? 0xFFF1F1F1 : 0xFFAAAAAA);
            canvas.drawCircle(checked ? w - h / 2f : h / 2f, h / 2f, h * .40f, paint);
        }
    }
}
