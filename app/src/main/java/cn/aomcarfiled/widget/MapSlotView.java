package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import cn.aomcarfiled.ui.Ui;

/**
 * 地图位。
 *
 * 它不是"装着地图的窗口"——Android 不允许跨进程把别人的 Activity 渲染进自己的子窗口。
 * 它是一块**留白**：告诉地图的悬浮窗"往这儿浮"，并且点一下能把地图拉起来。
 * m771：去掉整块圆角矩形底板与描边，仅保留居中纸飞机图标，减少翻页时底板残影与视觉干扰；
 * 仅在悬浮窗未授权时补一行琥珀色提示。
 */
public class MapSlotView extends View {

    private final Paint planeFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint planeFold = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint warn;

    private String appLabel = "";
    /** 地图没拿到悬浮窗权限时置 true：悬浮版地图也浮不出来，这条必须让人看见。 */
    private boolean overlayWarn = false;

    public MapSlotView(Context c) {
        super(c);
        planeFace.setColor(MapMark.FACE);
        planeFold.setColor(MapMark.FOLD);
        warn = Ui.paint(c, 11, Ui.WARN, 1);
        setClickable(true);
        setLongClickable(true);
    }

    /** 由宿主在 populate 时调用：地图位要能说出"我会打开谁"。 */
    public void setAppLabel(String s) {
        appLabel = s == null ? "" : s;
        invalidate();
    }

    /** 地图没有悬浮窗权限时置 true，画一行琥珀色提示。 */
    public void setOverlayWarn(boolean b) {
        overlayWarn = b;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;

        // 标识：高德的纸飞机（m771：无底板无文字，仅保留居中图标）。
        float size = Math.min(Ui.dpf(getContext(), 34), getHeight() * 0.30f);
        MapMark.draw(cv, cx, cy - Ui.dpf(getContext(), 2), size, planeFace, planeFold);

        // 未授权提示只在高卡上画：矮卡挤进来会压住图标，那就不如不画
        if (overlayWarn && getHeight() > Ui.dpf(getContext(), 175)) {
            warn.setTextAlign(Paint.Align.CENTER);
            cv.drawText("悬浮窗未授权 · 长按这里去开启", cx,
                    cy + Ui.dpf(getContext(), 44), warn);
        }
    }
}
