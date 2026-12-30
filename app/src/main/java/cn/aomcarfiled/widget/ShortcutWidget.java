package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 常用应用：一行 4 个图标，不带应用名（2026-11-03 用户确认）。
 *
 * 它是 Dock 栏的延伸而不是替代：栏只有 5 格且钉在屏幕边缘，卡片上的这 4 格
 * 在视线高度，横屏车机上比伸手够底部更顺手。
 *
 * 取的是 Dock 栏之外的应用，避免同一个图标出现两次 —— 那会让人以为点错了。
 *
 * 固定 4×1 不再分 2×2：车机上用户认图标不认字（歌名都省了，何况应用名），
 * 一行四个是横向空间最自然的消费方式，卡片也不用再占一大块高度 —— 图标
 * 居中摆，格子矮就矮着放。去掉标签行之后 84dp 的矮格也够图标舒展。
 *
 * 不画「常用应用」标题：这张卡放进哪张卡、叫什么，设置页的组件列表里都写着，
 * 卡内一行标题只占高度不产出信息，省下来给图标。
 */
public class ShortcutWidget extends WidgetView {

    private static final int COUNT = 4;
    private static final int COLS = 4;

    private final List<AppRepository.App> apps = new ArrayList<>();
    private final Paint pTitle;
    private final Paint pHi;
    private int pressed = -1;

    public ShortcutWidget(Context c) {
        super(c);
        pTitle = Ui.paint(c, 11, Ui.TEXT_FAINT, 1);
        pHi = new Paint(Paint.ANTI_ALIAS_FLAG);
        pHi.setColor(Ui.alpha(Ui.TEXT, 0.07f));
        load();
    }

    @Override
    public String id() {
        return "apps";
    }

    private void load() {
        apps.clear();
        Context c = getContext();
        List<String> dock = Prefs.dock(c);
        for (AppRepository.App a : AppRepository.all(c)) {
            if (apps.size() >= COUNT) break;
            if (dock.contains(a.pkg)) continue;
            if (c.getPackageName().equals(a.pkg)) continue;
            apps.add(a);
        }
    }

    public void reload() {
        load();
        invalidate();
    }

    // ---- 几何 ----

    private float cellW() {
        return w / (float) COLS;
    }

    private float cellH() {
        return Math.max(1f, h);
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();

        if (apps.isEmpty()) {
            cv.drawText("没有可用的应用", 0, h / 2f, pTitle);
            return;
        }

        float cw = cellW();
        float ch = cellH();
        float iconSize = Math.min(Math.min(cw * 0.62f, ch * 0.8f), Ui.dpf(c, 52));
        if (iconSize < Ui.dpf(c, 16)) iconSize = Ui.dpf(c, 16);

        for (int i = 0; i < apps.size(); i++) {
            int col = i % COLS;
            float cx = cw * col + cw / 2f;
            float cy = ch / 2f;

            if (i == pressed) {
                float r = iconSize * 0.74f;
                cv.drawRoundRect(cx - r, cy - r, cx + r, cy + r,
                        Ui.dpf(c, 14), Ui.dpf(c, 14), pHi);
            }

            Drawable d = apps.get(i).icon;
            if (d != null) {
                int l = Math.round(cx - iconSize / 2f);
                int t = Math.round(cy - iconSize / 2f);
                d.setBounds(l, t, l + Math.round(iconSize), t + Math.round(iconSize));
                d.draw(cv);
            }
        }
    }

    private int hitTest(float x, float y) {
        if (w <= 0 || h <= 0) return -1;
        int col = (int) (x / cellW());
        if (col < 0 || col >= COLS) return -1;
        return col < apps.size() ? col : -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = hitTest(e.getX(), e.getY());
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0) {
                    pressed = hitTest(e.getX(), e.getY());
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                int i = hitTest(e.getX(), e.getY());
                int old = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && i == old) {
                    AppRepository.launch(getContext(), apps.get(i));
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
