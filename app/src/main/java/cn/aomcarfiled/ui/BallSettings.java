package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.AtomicFile;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import cn.aomcarfiled.compat.Overlay;
import cn.aomcarfiled.data.Prefs;

/** 设置宿主只负责容器与重建，不持有悬浮窗或自定义图片的大图。 */
public final class BallSettings {
    public static final int REQUEST_ICON = 0x4B41;
    static final String ICON_FILE = "floating-ball.png";
    private static final String[] ACTIONS = {"返回", "回桌面", "应用页", "最近任务", "系统设置"};
    private static final String[] ICONS = {"小白点", "圆环", "返回箭头", "自定义图片"};

    private BallSettings() {}

    static String actionLabel(int value) { return ACTIONS[Math.max(0, Math.min(4, value))]; }

    public static void populate(Activity activity, LinearLayout parent, Runnable rebuild) {
        List<View> rows = new ArrayList<>();
        rows.add(addToggle(activity, parent, "显示", null, Prefs.ballEnabled(activity), () -> {
            boolean on = !Prefs.ballEnabled(activity);
            Prefs.setBallEnabled(activity, on);
            changed(activity, rebuild);
            // m226：开小白点会关掉三键导航，同步撤掉可能挂着的悬浮条。
            FloatingStrip.get(activity).refresh();
            if (on && !Overlay.canDraw(activity)) Overlay.request(activity);
        }));
        if (!Overlay.canDraw(activity)) {
            rows.add(add(activity, parent, "悬浮窗权限", "点击授权后小白点才能显示", () -> Overlay.request(activity)));
        }
        rows.add(addToggle(activity, parent, "始终显示", "默认桌面不显示，开启后桌面与其它应用中都显示", Prefs.ballAlways(activity), () -> {
            Prefs.setBallAlways(activity, !Prefs.ballAlways(activity));
            changed(activity, rebuild);
        }));
        rows.add(add(activity, parent, "自定义图标", ICONS[Prefs.ballIcon(activity)], () -> {
            Sheet.Item[] items = new Sheet.Item[4];
            for (int index = 0; index < 3; index++) {
                final int icon = index;
                items[index] = new Sheet.Item(ICONS[index], Ui.TEXT, () -> {
                    Prefs.setBallIcon(activity, icon);
                    changed(activity, rebuild);
                });
            }
            items[3] = new Sheet.Item("选择图片", "只保存一张不超过128px的小图，不保留原图", Ui.TEXT, () -> {
                // m199：原先这里是裸的 ACTION_OPEN_DOCUMENT，车机没有 DocumentsUI 时
                // 只弹一句「没有可用的图片选择器」就没下文。改走 ImagePicker，
                // 系统拉不起来自动落到应用内 FilePickerActivity。
                ImagePicker.pickImage(activity, REQUEST_ICON);
            });
            Sheet.show(activity, "小白点图标", "内置样式或自定义图片", items);
        }));
        rows.add(add(activity, parent, "大小", Prefs.ballSize(activity) + "dp", () -> {
            int[] sizes = {32, 40, 46, 56, 64, 72};
            Sheet.Item[] items = new Sheet.Item[sizes.length];
            for (int index = 0; index < sizes.length; index++) {
                final int size = sizes[index];
                items[index] = new Sheet.Item(size + "dp", Ui.TEXT, () -> {
                    Prefs.setBallSize(activity, size);
                    changed(activity, rebuild);
                });
            }
            Sheet.show(activity, "小白点大小", "拖动小白点可以调整位置", items);
        }));
        rows.add(add(activity, parent, "空闲透明度", Prefs.ballIdleAlpha(activity) + "%（静置3.5秒后）", () -> {
            int[] levels = {20, 35, 55, 70, 85, 100};
            Sheet.Item[] items = new Sheet.Item[levels.length];
            for (int index = 0; index < levels.length; index++) {
                final int level = levels[index];
                items[index] = new Sheet.Item(level + "%", Ui.TEXT, () -> {
                    Prefs.setBallIdleAlpha(activity, level);
                    changed(activity, rebuild);
                });
            }
            Sheet.show(activity, "空闲透明度", "触摸时恢复不透明", items);
        }));
        rows.add(add(activity, parent, "点击绑定", actionLabel(Prefs.ballClick(activity)), () -> bindings(activity, false, rebuild)));
        rows.add(add(activity, parent, "长按绑定", actionLabel(Prefs.ballLongClick(activity)), () -> bindings(activity, true, rebuild)));
        SettingsGroup.group(parent, "小白点", rows.toArray(new View[0]));
    }

    private static ToggleRow addToggle(Activity activity, LinearLayout parent, String title,
                                  String detail, boolean checked, Runnable action) {
        ToggleRow row = new ToggleRow(activity, title, detail, checked, true, view -> action.run());
        return row;
    }

    private static void bindings(Activity activity, boolean longPress, Runnable rebuild) {
        Sheet.Item[] items = new Sheet.Item[ACTIONS.length];
        for (int index = 0; index < ACTIONS.length; index++) {
            final int action = index;
            items[index] = new Sheet.Item(ACTIONS[index],
                    index == 0 || index == 3 ? "需要系统无障碍授权" : null, Ui.TEXT, () -> {
                if (longPress) Prefs.setBallLongClick(activity, action);
                else Prefs.setBallClick(activity, action);
                changed(activity, rebuild);
            });
        }
        Sheet.show(activity, longPress ? "长按绑定" : "点击绑定", "只提供本机可执行的动作", items);
    }

    private static void changed(Activity activity, Runnable rebuild) {
        FloatingBall.refresh(activity);
        if (rebuild != null && !activity.isFinishing() && !activity.isDestroyed()) rebuild.run();
    }

    private static LinearLayout add(Activity activity, LinearLayout parent, String title, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(activity, 14);
        row.setPadding(pad, pad, pad, pad);
        TextView name = new TextView(activity);
        name.setText(title);
        Ui.textSize(name, 15);
        name.setTextColor(Ui.TEXT);
        row.addView(name);
        TextView sub = new TextView(activity);
        sub.setText(detail);
        Ui.textSize(sub, 11);
        sub.setTextColor(Ui.TEXT_DIM);
        row.addView(sub);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    /** 宿主收到true后重建设置面板；取消选图同样属于本请求，但不改变原图。 */
    public static boolean onActivityResult(Activity activity, int request, int result, Intent data) {
        if (request != REQUEST_ICON) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Bitmap bitmap = null;
        AtomicFile output = new AtomicFile(new File(activity.getFilesDir(), ICON_FILE));
        FileOutputStream writing = null;
        try {
            Uri uri = data.getData();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(input, null, options);
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) throw new IllegalArgumentException("image");
            options.inSampleSize = sample(options.outWidth, options.outHeight);
            options.inJustDecodeBounds = false;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(input, null, options);
            }
            if (bitmap == null || bitmap.getWidth() > 128 || bitmap.getHeight() > 128) throw new IllegalArgumentException("image size");
            writing = output.startWrite();
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, writing)) throw new IllegalArgumentException("write");
            output.finishWrite(writing);
            writing = null;
            // 先释放解码临时图，再让悬浮窗加载最终小图，避免两份位图常驻。
            bitmap.recycle();
            bitmap = null;
            Prefs.setBallIcon(activity, 3);
            FloatingBall.refresh(activity);
        } catch (Exception ignored) {
            if (writing != null) output.failWrite(writing);
            Toast.makeText(activity, "图片无法读取，请重新选择", Toast.LENGTH_SHORT).show();
        } finally {
            if (bitmap != null) bitmap.recycle();
        }
        return true;
    }

    static int sample(int width, int height) {
        int value = 1;
        while (Math.max(width, height) / value > 128) value *= 2;
        return value;
    }
}
