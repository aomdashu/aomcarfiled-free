package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.LyricLayoutPolicy;
import cn.aomcarfiled.data.LyricScrollPolicy;
import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * m596：歌词竖列渲染器 —— 桌面音乐卡与负一屏**共用同一份绘制**。
 *
 * <h3>为什么抽出来</h3>
 * m594 把桌面歌词改成了嘟嘟式滚动列表，负一屏却没跟（它还留着"上一句 13sp /
 * 当前句 15sp / 后续句 11sp 三级淡出"的老三行块）。同一首歌在两个场景里长得不一样，
 * 正是用户反复强调的「同一元素跨场景要一致」。口径只能有一份，所以把排版、滚动、
 * 换句动画整套搬到这里，宿主只提供画布矩形与当前索引。
 *
 * <h3>性能</h3>
 * StaticLayout 只在「宽度 / 字号 / 词表 / 明暗」变化时重建；绘制期只 translate +
 * draw，并且只画视口附近的行。动画用 ValueAnimator（500ms 线性，嘟嘟同款），
 * 帧间不分配对象。
 */
public final class LyricRowsEngine {

    /**
     * 行数据：折好行的 StaticLayout + 它在竖列里的中心 y。
     *
     * <p>m700：每行带**自己的画笔**。原因不是风格，是 StaticLayout 的硬约束 ——
     * {@code StaticLayout.Builder.obtain(text, ..., TextPaint)} 保存的是画笔**引用**，
     * 绘制时才从它身上取 textSize。原来全列共用一支画笔，字号只能全列一个值；
     * 现在「当前句放大 8%」「长句单独缩字号」都要按行不同，共用一支必然互相打架
     * （后建的行会把先建的行的字号改掉）。画笔来自下面的池，池只在第一次需要时
     * 增长，稳态零分配。
     */
    private static final class Row {
        StaticLayout layout;
        TextPaint paint;
        float h;
        float centerY;
    }

    private final ArrayList<Row> rows = new ArrayList<Row>();
    private final TextPaint paint = new TextPaint();
    /**
     * m700：行画笔池。按行号取用，用多少建多少，之后一直复用 ——
     * 每帧、每次换句都不再 new（2G 红线）。
     */
    private final ArrayList<TextPaint> paintPool = new ArrayList<TextPaint>();
    /** m700（C）：边缘渐隐用的画笔与渐变；渐变只在尺寸变化时重建。 */
    private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LinearGradient fadeTop, fadeBottom;
    private float fadeH = 0f;

    public LyricRowsEngine() {
        /*
         * m700（C）：边缘渐隐靠 DST_OUT 从"已画内容"里扣 alpha —— 这是 Paint 级的
         * 模式，构造期设一次即可，绘制期只换 shader 与矩形，不再分配。
         */
        fadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    private List<LyricsRepo.Line> builtLines;
    private String builtSingle;
    private int builtSp = -1, builtW = -1, builtH = -1, builtIdx = -2, builtRows = -1;
    /** m700（B）：建列时的当前句索引 —— 它变了要重建（当前句放大 8%）。 */
    private int builtCurIdx = -2;
    /** 可见行数：桌面 3（卡矮），负一屏 5（那块高 366px）。行缝由它反算。 */
    private int visibleRows = LyricScrollPolicy.VISIBLE_ROWS;
    private boolean builtNight, builtLeft;
    private float scrollY;
    private android.animation.ValueAnimator anim;
    private Runnable invalidateHook;

    /** 承载面：true = 卡内（桌面歌词卡，日间深墨），false = 压壁纸（负一屏，白字+描边）。 */
    private boolean onCard;
    /** 描边宽度 px / 颜色；>0 才画描边（压壁纸用，替代 m478 时期的模糊投影）。 */
    private float outlineW = 0f;
    private int outlineColor = 0;

    /**
     * 文字阴影（负一屏铺在壁纸上需要，桌面卡内不需要）。
     * 设了才生效，重建布局时套到画笔上 —— 绘制期不动。
     */
    /** m599：设宿主希望的可见行数（负一屏用 {@link LyricScrollPolicy#GARDEN_ROWS}）。 */
    public void setVisibleRows(int rows) {
        int v = Math.max(1, rows);
        if (v == visibleRows) return;
        visibleRows = v;
        invalidateLayout();
        needFrame();
    }

    /**
     * m603：模糊投影改成实描边。
     *
     * <p>投影是在深底上"托白字"用的；到了浅底（日间场景/浅色壁纸）它托不住白字，
     * 只是在字周围刷一层灰，读起来发脏发糊。描边是**逐字的硬边界**，深浅底都成立。
     * 代价：可见行多一次 draw（3~5 行），与原来一次模糊绘制相比更低。
     */
    public void setOutline(float widthPx, int color) {
        outlineW = widthPx;
        outlineColor = color;
        invalidateLayout();
    }

    /** 承载面：桌面歌词卡 true，负一屏 false。 */
    public void setOnCard(boolean card) {
        if (onCard == card) return;
        onCard = card;
        invalidateLayout();
    }

    /** 宿主提供"该重画了"的方式（View.invalidate / Activity 的刷新）。 */
    public void setInvalidateHook(Runnable hook) {
        invalidateHook = hook;
    }

    private void needFrame() {
        if (invalidateHook != null) invalidateHook.run();
    }

    /**
     * 排一列歌词（在线词）。
     *
     * @param idx 当前句索引；&lt;0 表示还没到第一句
     */
    public void layoutLines(Context c, float width, float height, int sp,
                            List<LyricsRepo.Line> lines, int idx, boolean alignLeft) {
        builtSingle = null;
        layout(c, width, height, sp, lines, idx, alignLeft);
    }

    /** 排一条整句词（播放器通知词 / 无时间轴的词）：只有一行，不滚动。 */
    public void layoutSingle(Context c, float width, float height, int sp, String text,
                             boolean alignLeft) {
        builtSingle = text == null ? "" : text;
        List<LyricsRepo.Line> one = new ArrayList<LyricsRepo.Line>(1);
        one.add(LyricsRepo.Line.of(0L, builtSingle));
        layout(c, width, height, sp, one, 0, alignLeft);
    }

    private void layout(Context c, float width, float height, int sp,
                        List<LyricsRepo.Line> lines, int idx, boolean alignLeft) {
        boolean night = Ui.nightPalette();
        /*
         * m700（B）：当前句比上下文大 8%，所以「当前句变了」也必须重建列 ——
         * 否则那句"放大"永远停在第一次建列时的那一句上。重建成本是可见行数
         * （3~5）个 StaticLayout，每次换句一次（秒级），稳态画笔走池不分配。
         */
        int cur = idx < 0 ? 0 : Math.min(idx, Math.max(0, lines.size() - 1));
        boolean rebuild = builtLines != lines || builtSp != sp || builtW != (int) width
                || builtH != (int) height
                || builtNight != night || builtLeft != alignLeft || builtRows != visibleRows
                || builtCurIdx != cur
                || (builtSingle != null) != (lines.size() == 1 && builtSingle != null);
        if (rebuild) {
            rows.clear();
            builtLines = lines;
            builtSp = sp;
            builtW = (int) width;
            builtH = (int) height;
            builtRows = visibleRows;
            builtNight = night;
            builtLeft = alignLeft;
            builtCurIdx = cur;
            float normalSpPx = Ui.sp(c, sp);
            float lineH = normalSpPx * LyricLayoutPolicy.LINE_RATIO;
            float gapPx = Ui.dpf(c, LyricScrollPolicy.gapDp(height, lineH, Ui.dpf(c, 1f), visibleRows));
            for (int i = 0; i < lines.size(); i++) {
                String txt = lines.get(i).s;
                Row r = new Row();
                r.paint = paintAt(i);
                // m700（B）：当前句 ×1.08，上下文 1.0
                float rowSpPx = normalSpPx * (i == cur ? LyricScrollPolicy.CURRENT_SCALE : 1f);
                r.paint.setTextSize(rowSpPx);
                r.layout = buildLayout(txt, r.paint, width, alignLeft);
                r.h = r.layout.getHeight();
                /*
                 * m700（A）：这一句折行后比视口还高 → 先缩字号塞进去，而不是像
                 * m656 那样整块不画（长英文/说唱一句折 5 行时，整块歌词区会空白，
                 * 用户看到的是"这首没词"）。缩到 MIN_TEXT_SP 仍放不下才交给 draw 放弃。
                 */
                float k = LyricScrollPolicy.shrinkScale(r.h, height, Ui.sp(c, 1f), sp,
                        LyricLayoutPolicy.MIN_TEXT_SP);
                if (k < 0.999f) {
                    r.paint.setTextSize(rowSpPx * k);
                    r.layout = buildLayout(txt, r.paint, width, alignLeft);
                    float shrunkH = r.layout.getHeight();
                    /*
                     * m702：长句兜底的可观测点（仅 debug 包）。
                     * k 与前后高度都打出来 —— 这样「是否真的缩过字号」「缩完是否进视口」
                     * 不再靠肉眼，也不用等真机截图。
                     */
                    if (cn.aomcarfiled.BuildConfig.DEBUG) {
                        android.util.Log.d("aomcarfiled.LyricFit", "row=" + i + " k=" + k
                                + " h0=" + r.h + " h1=" + shrunkH + " avail=" + height);
                    }
                    r.h = shrunkH;
                }
                r.centerY = rows.isEmpty() ? r.h / 2f
                        : rows.get(rows.size() - 1).centerY
                        + LyricScrollPolicy.pitch(rows.get(rows.size() - 1).h, r.h, gapPx);
                rows.add(r);
            }
            buildFade(c, width, height);
            builtIdx = -2;
            scrollY = 0f;
        }
        int target = cur;
        if (target != builtIdx) {
            boolean animate = builtIdx >= 0;
            builtIdx = target;
            float to = rows.isEmpty() ? 0f : LyricScrollPolicy.targetScroll(0f, rows.get(target).centerY);
            if (animate) {
                if (anim != null) anim.cancel();
                anim = android.animation.ValueAnimator.ofFloat(scrollY, to);
                anim.setDuration(LyricScrollPolicy.SCROLL_MS);
                anim.setInterpolator(new android.view.animation.LinearInterpolator());
                anim.addUpdateListener(a -> {
                    scrollY = (Float) a.getAnimatedValue();
                    needFrame();
                });
                anim.start();
            } else {
                scrollY = to;
            }
        }
    }

    /** 取第 i 行的画笔（池化：按需增长一次，之后零分配）。 */
    private TextPaint paintAt(int i) {
        while (paintPool.size() <= i) {
            TextPaint p = new TextPaint(paint);
            p.setAntiAlias(true);
            paintPool.add(p);
        }
        return paintPool.get(i);
    }

    /** 折一句词（整句完整折行，不截断 —— m656 的口径不变）。 */
    private static StaticLayout buildLayout(String txt, TextPaint p, float width, boolean alignLeft) {
        return StaticLayout.Builder
                .obtain(txt, 0, txt.length(), p, (int) Math.max(1f, width))
                .setAlignment(alignLeft ? Layout.Alignment.ALIGN_NORMAL
                        : Layout.Alignment.ALIGN_CENTER)
                .build();
    }

    /**
     * m700（C）：按当前视口建上下两道渐隐渐变。
     *
     * <p>只在重建列时执行（尺寸/词/字号/当前句变化），绘制期只 setShader + drawRect。
     * 渐变对象本身是分配，所以不能放进 draw —— 否则每帧一次，2G 车机上就是长期 GC 抖动。
     */
    private void buildFade(Context c, float width, float height) {
        fadeH = Math.min(Ui.dpf(c, LyricScrollPolicy.FADE_DP), height * 0.4f);
        if (fadeH <= 0.5f) {
            fadeTop = null;
            fadeBottom = null;
            return;
        }
        fadeTop = new LinearGradient(0f, 0f, 0f, fadeH,
                0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        fadeBottom = new LinearGradient(0f, height - fadeH, 0f, height,
                0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
    }

    /**
     * 画在给定矩形里；当前句居中（等价于把该行的中心对到矩形中心）。
     *
     * @param left/top/width/height 宿主给的绘制矩形（px）
     */
    public void draw(Canvas cv, Context c, float left, float top, float width, float height) {
        if (rows.isEmpty()) return;
        int cur = builtIdx < 0 ? 0 : builtIdx;
        Row current = rows.get(cur);
        // m656：当前句折行后仍放不下（缩到最小字号也不够）→ 整块不显示。
        if (current.h > height + 0.5f) return;
        boolean night = cn.aomcarfiled.data.NightMode.isNight(c);
        int rawAccent = Ui.lyricColor(Prefs.lyricColor(c), onCard);
        // m736：彩色歌词自动对比度兜底（日间浅卡压暗过亮色，夜间深底提亮过暗色）。
        int accent = adjustContrast(rawAccent, onCard, night);
        // m736：上下句统一走中性色（随承载面与昼夜），只有当前句保留彩色高亮。
        int neutralBase = onCard
                ? cn.aomcarfiled.data.LyricInkPolicy.onCard(night)
                : cn.aomcarfiled.data.LyricInkPolicy.onWall(night);
        int normal = Ui.ink(neutralBase, LyricScrollPolicy.NORMAL_ALPHA, LyricScrollPolicy.NORMAL_ALPHA);
        float centerOffset = LyricScrollPolicy.targetScroll(height, current.centerY);
        boolean fade = fadeH > 0.5f && fadeTop != null && fadeBottom != null;
        int save = cv.save();
        cv.clipRect(left, top, left + width, top + height);
        /*
         * m700（C）：渐隐要在"已经画好的歌词"上做减法，只能先叠一个图层 ——
         * 直接画渐变矩形会盖住文字。图层就是歌词矩形本身（约 120px 高的小层）。
         */
        int layer = fade ? cv.saveLayer(left, top, left + width, top + height, null) : -1;
        int tr = cv.save();
        cv.translate(left, top + centerOffset);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float rTop = r.centerY - r.h / 2f, rBottom = r.centerY + r.h / 2f;
            /*
             * m656：只画**整句完整落在视口内**的行。上下边缘哪怕只露出半行也跳过，
             * 不再用 clipRect 裁成半截字。滚动动画期间同样按整句进出。
             * m700（C）：边缘那 10dp 由渐隐负责淡出，观感上不再"整句突然出现/消失"。
             */
            float viewTop = rTop + centerOffset;
            float viewBottom = rBottom + centerOffset;
            if (viewTop < -0.5f || viewBottom > height + 0.5f) continue;
            boolean isCur = (i == cur);
            cv.save();
            cv.translate(0f, rTop);
            TextPaint rp = r.paint;
            boolean prevBold = rp.isFakeBoldText();
            rp.setFakeBoldText(isCur);
            /* m603/m736：描边仅画在当前句，避免半透明上下句被描边透脏发糊，同时少画几遍文字。 */
            if (isCur && outlineW > 0f) {
                rp.setStyle(Paint.Style.STROKE);
                rp.setStrokeWidth(outlineW);
                rp.setStrokeJoin(Paint.Join.ROUND);
                rp.setColor(outlineColor);
                r.layout.draw(cv);
                rp.setStyle(Paint.Style.FILL);
            }
            rp.setColor(isCur ? accent : normal);
            r.layout.draw(cv);
            rp.setFakeBoldText(prevBold);
            cv.restore();
        }
        cv.restoreToCount(tr);
        if (fade) {
            /*
             * DST_OUT：src 的 alpha 决定"从已画内容里扣掉多少"。上边黑→透明，
             * 于是最顶端完全扣掉、10dp 处不扣；下边反向。渐隐不需要额外颜色。
             */
            fadePaint.setShader(fadeTop);
            cv.drawRect(left, top, left + width, top + fadeH, fadePaint);
            fadePaint.setShader(fadeBottom);
            cv.drawRect(left, top + height - fadeH, left + width, top + height, fadePaint);
            fadePaint.setShader(null);
        }
        if (layer >= 0) cv.restoreToCount(layer);
        cv.restoreToCount(save);
    }

    /**
     * m736：彩色歌词自动对比度兜底（纯算术零分配）。
     * 日间白卡上若相对亮度过高（如亮黄/浅青）则压暗 32%；夜间/暗底上过暗则提亮 32%。
     */
    private static int adjustContrast(int color, boolean onCard, boolean night) {
        double lum = cn.aomcarfiled.data.LyricInkPolicy.luminance(color);
        if (onCard && !night && lum > 0.45) {
            return scaleRgb(color, 0.68f);
        }
        if ((!onCard || night) && lum < 0.18) {
            return liftRgb(color, 0.32f);
        }
        return color;
    }

    private static int scaleRgb(int color, float k) {
        int a = color & 0xFF000000;
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * k));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * k));
        int b = Math.min(255, Math.round((color & 0xFF) * k));
        return a | (r << 16) | (g << 8) | b;
    }

    private static int liftRgb(int color, float k) {
        int a = color & 0xFF000000;
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) + (255 - ((color >> 16) & 0xFF)) * k));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) + (255 - ((color >> 8) & 0xFF)) * k));
        int b = Math.min(255, Math.round((color & 0xFF) + (255 - (color & 0xFF)) * k));
        return a | (r << 16) | (g << 8) | b;
    }

    /** 宿主尺寸变了就丢缓存（宽度参与折行）。 */
    public void invalidateLayout() {
        builtLines = null;
        builtW = -1;
        builtH = -1;
        builtIdx = -2;
    }
}
