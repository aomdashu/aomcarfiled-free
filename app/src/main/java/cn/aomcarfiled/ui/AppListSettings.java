package cn.aomcarfiled.ui;

import android.app.Activity;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.View;
import java.util.List;
import cn.aomcarfiled.data.Prefs;
import java.util.ArrayList;

/** 应用列表设置只改变抽屉，不改变 Dock 或组件关联选择页。 */
public final class AppListSettings {
    private AppListSettings() { }
    public static void populate(Activity a, LinearLayout parent, Runnable rebuild) {
        List<View> display = new ArrayList<>();
        // m252：把「管理被隐藏的应用」+「批量隐藏应用」两个纯文本浮层合并成「应用图标管理」。
        // m253：按用户要求从独立页改成自绘弹窗（AppIconManageSheet）——不新开 Activity，
        // 返回键走 Sheet.dismissTop()；真图标/勾选态/状态标签/批量按钮全部保留。
        display.add(add(a, "应用图标管理", "真图标 · 多选 · 批量隐藏/恢复 · 搜索筛选", () ->
                AppIconManageSheet.show(a)));
        int px = Prefs.appIconPx(a);
        display.add(add(a, "应用图标分辨率", px == 0 ? "默认" : px + " × " + px, () -> {
            final int[] values = {0, 32, 64, 96};
            final String[] names = {"默认", "低 · 32 × 32", "中 · 64 × 64", "高 · 96 × 96"};
            Sheet.Item[] items = new Sheet.Item[values.length];
            for (int i = 0; i < values.length; i++) {
                final int value = values[i];
                items[i] = new Sheet.Item(names[i], value == Prefs.appIconPx(a) ? Ui.ACCENT : Ui.TEXT, () -> {
                    Prefs.setAppIconPx(a, value); changed(a, rebuild);
                });
            }
            Sheet.show(a, "应用图标分辨率", "默认使用应用原图；降低分辨率不改变图标占位大小", items);
        }));
        display.add(add(a, "应用图标缩放", Prefs.appIconScale(a) + "%", () -> choices(a, "应用图标缩放",
                new int[]{50, 75, 90, 100, 110, 125, 150}, "%", 0, rebuild)));
        // m760：应用页顶部栏显隐开关（隐藏时自动显示全部应用）。
        final boolean topBarOn = Prefs.appDrawerTopBar(a);
        if (a instanceof cn.aomcarfiled.SettingsActivity) {
            display.add(((cn.aomcarfiled.SettingsActivity) a).switchRow(
                    "显示顶部栏",
                    topBarOn ? "显示分类筛选与桌面设置按钮" : "已隐藏，应用页默认展示全部应用",
                    topBarOn, true,
                    v -> {
                        Prefs.setAppDrawerTopBar(a, !topBarOn);
                        changed(a, rebuild);
                    }));
        } else {
            display.add(add(a, "显示顶部栏", topBarOn ? "开启" : "关闭", () -> {
                Prefs.setAppDrawerTopBar(a, !topBarOn);
                changed(a, rebuild);
            }));
        }
        SettingsGroup.group(parent, "应用显示", display.toArray(new View[0]));

        LinearLayout counts = new LinearLayout(a);
        counts.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(a); left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout right = new LinearLayout(a); right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.rightMargin = Ui.dp(a, 4);
        counts.addView(left, lp); counts.addView(right, new LinearLayout.LayoutParams(0, -2, 1f));
        left.addView(add(a, "应用显示行数", Prefs.appRows(a) + "行", () -> choices(a, "应用显示行数", new int[]{2, 3, 4, 5, 6}, "行", 1, rebuild)));
        right.addView(add(a, "应用显示列数", Prefs.appColumns(a) + "列", () -> choices(a, "应用显示列数", new int[]{3, 4, 5, 6, 7, 8}, "列", 2, rebuild)));
        List<View> layout = new ArrayList<>();
        layout.add(counts);
        // m61：「应用名称显示背景」撤——名称底统一亮字（P1.1 收账），不再两态。
        SettingsGroup.group(parent, "布局", layout.toArray(new View[0]));
    }
    private static void choices(Activity a, String title, int[] values, String unit, int kind, Runnable rebuild) {
        Sheet.Item[] items = new Sheet.Item[values.length];
        int current = kind == 0 ? Prefs.appIconScale(a) : kind == 1 ? Prefs.appRows(a) : Prefs.appColumns(a);
        for (int i = 0; i < values.length; i++) {
            final int value = values[i];
            items[i] = new Sheet.Item(value + unit, value == current ? Ui.ACCENT : Ui.TEXT, () -> {
                if (kind == 0) Prefs.setAppIconScale(a, value);
                else if (kind == 1) Prefs.setAppRows(a, value);
                else Prefs.setAppColumns(a, value);
                changed(a, rebuild);
            });
        }
        Sheet.show(a, title, kind == 0 ? "图标缩放保持每格点击范围，尺寸过大时自动适配格子" : "按应用页实际可用空间排列，超出一屏可上下滚动", items);
    }
    private static void changed(Activity a, Runnable rebuild) {
        if (rebuild != null && !a.isFinishing() && !a.isDestroyed()) rebuild.run();
    }
    private static LinearLayout add(Activity a, String title, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL); int pad = Ui.dp(a, 16);
        row.setPadding(pad, Ui.dp(a, 12), pad, Ui.dp(a, 12)); row.setMinimumHeight(Ui.dp(a, 52));
        TextView label = new TextView(a); label.setText(title); label.setTextColor(Ui.TEXT); Ui.textSize(label, 14);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView value = new TextView(a); value.setText(detail + "  ›"); value.setTextColor(Ui.TEXT_DIM); Ui.textSize(value, 13);
        row.addView(value, new LinearLayout.LayoutParams(-2, -2));
        row.setOnClickListener(v -> action.run());
        return row;
    }
}
