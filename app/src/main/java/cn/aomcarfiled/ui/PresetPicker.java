package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.widget.LayoutPreset;

/**
 * 布局预设选择器（带缩略图）。
 *
 * 原来的做法是在 Sheet 里列四行文字：「左图右栏·左边一块地图位，右边竖排 2–4 个组件」。
 * 问题是这四个名字都必须靠文字在脑子里成像 —— "左图右栏"和"上下分栏"光看名字分不清，
 * 用户得挨个点一遍试出来才知道哪个是想要的那个。来回四次之后他就放弃了，直接用默认。
 *
 * 缩略图按野菜桌面的「行/列权重 + 格子覆盖」模型画：格子在共用边界上再各内缩
 * gap/2，卡片之间留出清晰的缝（用户 m578「布局卡片之间直接增加缝隙」）。
 * 地图格与卡格都只填纯色块，不画任何图标或字符（m579「删除符号」）。
 */
public final class PresetPicker {

    public interface OnPick {
        void onPick(String presetId);
    }

    private PresetPicker() {}

    /**
     * @param contentW 格子可用宽度（真实），缩略图按它算格数
     * @param contentH 格子可用高度
     */
    public static void show(final Activity a, final int widgetCount,
                            final int contentW, final int contentH, final OnPick onPick) {
        if (a == null || a.isFinishing()) return;
        final FrameLayout decor = (FrameLayout) a.findViewById(android.R.id.content);
        if (decor == null) return;

        final FrameLayout overlay = new FrameLayout(a);
        overlay.setBackgroundColor(0xC2000000);

        int pad = Ui.dp(a, 18);
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
        bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
        panel.setBackground(bg);
        panel.setClickable(true);

        TextView title = new TextView(a);
        title.setText("桌面布局");
        Ui.textSize(title, 17);
        title.setTextColor(Ui.TEXT);
        title.setTypeface(Ui.typeface(2));
        panel.addView(title);

        TextView sub = new TextView(a);
        // 2026-11-07：横屏/竖屏布局选项已删，横竖屏共用一套预设与小白条位置
        sub.setText("横竖屏共用一套；拖出来的小白条位置会记住");
        Ui.textSize(sub, 11);
        sub.setTextColor(Ui.TEXT_FAINT);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(a, 4);
        panel.addView(sub, subLp);

        // 每个缩略图至少这么宽，低于它就没法看清格子的比例了
        final int minItem = Ui.dp(a, 132);
        final int gap = Ui.dp(a, 10);
        int avail = a.getResources().getDisplayMetrics().widthPixels
                - Ui.dp(a, 48) - pad * 2;
        int cols = Math.max(1, Math.min(4, (avail + gap) / (minItem + gap)));
        int itemW = Math.min(Ui.dp(a, 190), (avail - gap * (cols - 1)) / cols);

        String cur = Prefs.preset(a);
        // 预览当前方向的真实几何；横竖共用一套后不再有"预览另一个方向"的目标
        final int previewW = contentW;
        final int previewH = contentH;
        List<LayoutPreset> all = LayoutPreset.all();

        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = gap;
                panel.addView(row, rlp);
            }
            final LayoutPreset p = all.get(i);
            View item = item(a, p, p.id.equals(cur), itemW, widgetCount, previewW, previewH);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    itemW, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i % cols != 0) ilp.leftMargin = gap;
            row.addView(item, ilp);

            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss(overlay);
                    selectPreset(a, p.id, onPick);
                }
            });
        }

        TextView cancel = new TextView(a);
        cancel.setText("取消");
        Ui.textSize(cancel, 14);
        cancel.setTextColor(Ui.TEXT_DIM);
        cancel.setTypeface(Ui.typeface(2));
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(Ui.dp(a, 44));
        cancel.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.10f)),
                Ui.rounded(Ui.alpha(Ui.TEXT, 0.06f), Ui.dpf(a, 12)), Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 12))));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = Ui.dp(a, 16);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(overlay);
            }
        });
        panel.addView(cancel, cLp);

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        ScrollView scroller = new ScrollView(a);
        scroller.setFillViewport(false);
        scroller.addView(panel);
        panel.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, avail + pad * 2), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        panelLp.height = Math.min(panel.getMeasuredHeight(),
                a.getResources().getDisplayMetrics().heightPixels - Ui.dp(a, 24));
        overlay.addView(scroller, panelLp);
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(overlay);
            }
        });

        decor.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 交给 Sheet 管「返回键关浮层」这条规则，和别的浮层行为一致
        Sheet.adopt(overlay);
        Sheet.animateIn(overlay, scroller);
    }

    /** 设置页直接显示同一套缩略图，按第三列实际宽度排布，不再另开浮层。 */
    public static View inline(final Activity a, final int widgetCount,
                              final int contentW, final int contentH, final OnPick onPick) {
        return new LinearLayout(a) {
            private int gridWidth = -1;
            { setOrientation(LinearLayout.VERTICAL); }

            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int w = View.MeasureSpec.getSize(widthSpec);
                // ScrollView 首次按子内容测高，必须先生成选项再测量，不能等零高布局完成。
                if (w > 0 && w != gridWidth) {
                    gridWidth = w;
                    rebuildOptions(w);
                }
                super.onMeasure(widthSpec, heightSpec);
            }

            private void rebuildOptions(int w) {
                removeAllViews();
                TextView hint = new TextView(a);
                hint.setText("横竖屏共用一套；点击选择布局，小白条位置会记住");
                Ui.textSize(hint, 11);
                hint.setTextColor(Ui.TEXT_DIM);
                LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
                hintLp.bottomMargin = Ui.dp(a, 12);
                addView(hint, hintLp);
                int gap = Ui.dp(a, 10);
                int cols = Math.max(1, Math.min(3, (w + gap) / (Ui.dp(a, 132) + gap)));
                int itemW = Math.max(1, (w - gap * (cols - 1)) / cols);
                List<LayoutPreset> all = LayoutPreset.all();
                LinearLayout row = null;
                for (int i = 0; i < all.size(); i++) {
                    if (i % cols == 0) {
                        row = new LinearLayout(a);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                        if (i > 0) rowLp.topMargin = gap;
                        addView(row, rowLp);
                    }
                    final LayoutPreset preset = all.get(i);
                    View option = item(a, preset, preset.id.equals(Prefs.preset(a)),
                            itemW, widgetCount, contentW, contentH);
                    LinearLayout.LayoutParams optionLp = new LinearLayout.LayoutParams(itemW, -2);
                    if (i % cols != 0) optionLp.leftMargin = gap;
                    row.addView(option, optionLp);
                    option.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            selectPreset(a, preset.id, onPick);
                        }
                    });
                }
            }
        };
    }

    private static void selectPreset(Activity a, String id, OnPick onPick) {
        Prefs.setPreset(a, id);
        // m148：选「竖屏」同时把 Dock 栏切到底部——这套版式本来就是配底栏的。
        // 选其他预设不动 Dock 方位（bottom + 其他预设也是合法组合）。
        // m573：切预设清「卡数偏移」——它是相对旧版式容量算的，套到新版式无意义。
        Prefs.resetSlotTrim(a);
        /*
         * 不重置 split_row_w（用户点白条交换/拖动出来的卡片位置权重）：
         * LayoutPreset.liveRowWeights 已在读取时按 saved.length == count 校验，
         * 卡数不同的版式自动忽略旧权重（回等分）、不会套错；卡数相同（split↔thirds
         * 都是两卡）时本就该保留用户调好的位置。旧代码无条件 reset 是把"切布局"
         * 当成"必须从头来"，导致用户换位后一切布局就恢复默认（用户 m573 报障）。
         */
        if (onPick != null) onPick.onPick(id);
    }

    private static void dismiss(View overlay) {
        Sheet.animateOut(overlay, new Runnable() {
            @Override public void run() {
                Sheet.clearIfCurrent(overlay);
            }
        });
    }

    /** 一个缩略图卡片：上面几何预览，下面名字与适用提示。 */
    private static View item(Activity a, LayoutPreset p, boolean selected,
                             int w, int widgetCount, int contentW, int contentH) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p10 = Ui.dp(a, 10);
        box.setPadding(p10, p10, p10, p10);

        GradientDrawable bg = Ui.rounded(
                selected ? Ui.CARD_HI : Ui.CARD,
                Ui.dpf(a, 16));
        // m733：选中描边保持主题色 2dp，内层色块同步提亮区分地图格与卡片格。
        bg.setStroke(Ui.dp(a, selected ? 2 : 1),
                selected ? Ui.ACCENT : Ui.alpha(Ui.EDGE, 0.9f));
        box.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.08f)),
                bg, Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 16))));
        box.setClickable(true);

        int innerW = w - p10 * 2;
        // 点选会清除卡数偏移与行权重；比例、翻边和卡列表则继续沿用目标方向配置。
        int slots = p.visibleSlotCount(a, widgetCount, contentW, contentH, 0);
        Preview pv = new Preview(a, p, selected, slots, contentW, contentH,
                Prefs.ratio(a), Prefs.flip(a));
        int pvH = Math.min(Ui.dp(a, 102), Math.max(Ui.dp(a, 58), Math.round(innerW
                * (contentH <= 0 || contentW <= 0 ? 0.56f : contentH / (float) contentW))));
        box.addView(pv, new LinearLayout.LayoutParams(innerW, pvH));

        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Ui.dp(a, 9);

        TextView name = new TextView(a);
        name.setText(p.name);
        Ui.textSize(name, 13);
        name.setTextColor(selected ? Ui.ACCENT : Ui.TEXT);
        name.setTypeface(Ui.typeface(2));
        footer.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selected) {
            TextView badge = new TextView(a);
            badge.setText("当前");
            Ui.textSize(badge, 10);
            badge.setTextColor(Ui.ACCENT);
            badge.setPadding(Ui.dp(a, 7), Ui.dp(a, 2), Ui.dp(a, 7), Ui.dp(a, 2));
            badge.setBackground(Ui.rounded(Ui.alpha(Ui.ACCENT, 0.16f), Ui.dpf(a, 99)));
            footer.addView(badge, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        box.addView(footer, fLp);

        /*
         * m332（用户「桌面布局说明文本…标题保留」）：删掉预设卡的说明文字，
         * 只留名称 + 几何预览图。
         *
         * 保留几何预览 —— 它比一行文字更准地表达"点下去会变成什么样"；
         * 被删的只是 desc 那句文案和"会收起 N 个"的附加提示。
         * 整块 View 用 GONE 而不是删代码：卡片高度仍由名称 + 预览决定，
         * 少一个子 View 会让 GridLayout 的均分高度变化。
         */
        TextView note = new TextView(a);
        note.setVisibility(View.GONE);

        return box;
    }

    /**
     * 几何预览（m577 起按野菜格模型画，见类注释）。
     * 格模型在构造期建好，onDraw 只按权重切网格、填色与字符，零分配。
     */
    /**
     * 布局缩略图（m577）。
     *
     * 仿野菜桌面 Desk.Layout 的「行/列权重 + 格子覆盖」模型：每套 preset 定义
     * rows[]/cols[] 权重和若干 cell(r,c,rs,cs,type)，画布按权重切成网格，格子边界
     * 共用——相邻格紧贴，整块拼满，不留缝、不留缺角。这正是用户要的「完整积木矩形」。
     * 之前照搬 frame() 的带 gap 坐标，地图与右栏、两卡之间各留 12dp 缝，才出现「缺口」。
     *
     * 2G 红线：格模型在 {@link CellModel} 构造期一次性建好，onDraw 只读、零 new。
     */
    private static final class Preview extends View {

        // 格子类型：0=地图格（浅一档），1=卡格。符号删掉后时间/音乐格视觉一致，
        // 不再分两种常量——留着只会让人以为画法不同。
        private static final int T_MAP = 0, T_CARD = 1;

        /** 一个格：起始行/列、跨行/列、类型。 */
        private static final class Cell {
            final int r, c, rs, cs, type;
            Cell(int r, int c, int rs, int cs, int type) {
                this.r = r; this.c = c; this.rs = rs; this.cs = cs; this.type = type;
            }
        }

        /** 一套 preset 的网格：列权重、行权重、格子表。 */
        private static final class CellModel {
            final float[] cols, rows;
            final Cell[] cells;
            CellModel(float[] cols, float[] rows, Cell... cells) {
                this.cols = cols; this.rows = rows; this.cells = cells;
            }
        }

        /** 6 套版式 → 格模型（横屏语义；竖屏 portrait 单列）。 */
        private static CellModel model(String id) {
            if ("map_media".equals(id)) {
                return new CellModel(new float[]{1.45f, 1f}, new float[]{1f},
                        new Cell(0, 0, 1, 1, T_MAP), new Cell(0, 1, 1, 1, T_CARD));
            }
            if ("map_time".equals(id)) {
                return new CellModel(new float[]{1.45f, 1f}, new float[]{1f},
                        new Cell(0, 0, 1, 1, T_MAP), new Cell(0, 1, 1, 1, T_CARD));
            }
            // split（一主二卡）：地图跨满左列两行，右列上下两格=时间/音乐。
            return new CellModel(new float[]{1.45f, 1f}, new float[]{1.15f, 1f},
                    new Cell(0, 0, 2, 1, T_MAP), new Cell(0, 1, 1, 1, T_CARD),
                    new Cell(1, 1, 1, 1, T_CARD));
        }

        private final CellModel model;
        private final Paint pSlot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pMap = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pMapStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final boolean selected;

        Preview(Context c, LayoutPreset p, boolean selected, int slots, int realW, int realH, float ratio, boolean flip) {
            super(c);
            this.model = model(p.id);
            this.selected = selected;
            // m733：用柔和主题蓝区分「地图位」与「组件卡」，零符号保持 m579 干净观感。
            pMap.setColor(Ui.alpha(Ui.ACCENT, selected ? 0.28f : 0.14f));
            pMapStroke.setStyle(Paint.Style.STROKE);
            pMapStroke.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1f)));
            pMapStroke.setColor(Ui.alpha(Ui.ACCENT, selected ? 0.42f : 0.22f));
            pSlot.setColor(selected ? Ui.alpha(Ui.ACCENT, 0.12f) : Ui.alpha(Ui.TEXT, 0.10f));
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            // 画布四周留内边距；格子再各自内缩 gap/2，形成卡片间的缝。
            float pad = Math.min(w, h) * 0.05f;
            float gap = Math.max(2.5f, Math.min(w, h) * 0.042f);
            float r = Math.max(3f, Math.min(w, h) * 0.08f);
            float gx0 = pad, gy0 = pad, gw = w - pad * 2f, gh = h - pad * 2f;
            float colSum = 0f, rowSum = 0f;
            for (float v : model.cols) colSum += v;
            for (float v : model.rows) rowSum += v;
            if (colSum <= 0f || rowSum <= 0f) return;

            for (Cell cell : model.cells) {
                float x0 = gx0;
                for (int k = 0; k < cell.c; k++) x0 += gw * model.cols[k] / colSum;
                float x1 = x0;
                for (int k = 0; k < cell.cs; k++) x1 += gw * model.cols[cell.c + k] / colSum;
                float y0 = gy0;
                for (int k = 0; k < cell.r; k++) y0 += gh * model.rows[k] / rowSum;
                float y1 = y0;
                for (int k = 0; k < cell.rs; k++) y1 += gh * model.rows[cell.r + k] / rowSum;
                box.set(x0, y0, x1, y1);
                box.inset(gap * 0.5f, gap * 0.5f);
                if (box.width() <= 0f || box.height() <= 0f) continue;
                if (cell.type == T_MAP) {
                    cv.drawRoundRect(box, r, r, pMap);
                    if (selected) cv.drawRoundRect(box, r, r, pMapStroke);
                } else {
                    cv.drawRoundRect(box, r, r, pSlot);
                }
            }
        }
    }
    /** 供调用方在没有 Activity 尺寸信息时兜底：拿屏幕宽度估格子可用宽度。 */
    public static int guessContentWidth(Context c) {
        return c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 32);
    }

    public static int guessContentHeight(Context c) {
        return c.getResources().getDisplayMetrics().heightPixels
                - Ui.dp(c, 32) - StatusBarView.heightPx(c);
    }

    /** 便于调试与后续扩展：当前可选预设的 id 列表。 */
    public static List<String> ids() {
        List<String> l = new ArrayList<>();
        for (LayoutPreset p : LayoutPreset.all()) l.add(p.id);
        return l;
    }
}
