package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.MusicFxPolicy;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 音乐卡内部漂飞的光点（m110：只保留粒子，撤掉 m109 的 20 柱频谱带）。
 *
 * 形态参考「自闭车机桌面」com.cartech.desktop.ParticleView 的
 * float[] px/py/vx/vy/radius/alpha + dotPaint/glowPaint + drawCircle，
 * 但活动范围从卡底窄带放大到整张音乐卡：粒子坐标经 MusicFxPolicy.inside()
 * 映射到卡片内缩区域，永不越出卡片、不贴边。
 *
 * 按本工程红线：纯 Canvas、onDraw 零分配、独立子 View 自己排帧，不让特效的
 * invalidate 触发父卡的 fitTitle() 文字测量与整卡重绘。View 覆盖整卡但不消费
 * 触摸，卡片控件行照常可点。暂停 / 不可见 / 失焦立即停排帧，且暂停时不画光点。
 */
public final class MusicFxView extends View {

    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] px = new float[MusicFxPolicy.PARTICLES];
    private final float[] py = new float[MusicFxPolicy.PARTICLES];
    private final float[] vx = new float[MusicFxPolicy.PARTICLES];
    private final float[] vy = new float[MusicFxPolicy.PARTICLES];
    private final float[] pa = new float[MusicFxPolicy.PARTICLES];
    private final float[] radPx = new float[MusicFxPolicy.PARTICLES];

    // m560：六芒星两组各 6 顶点（外圈固定、内圈能量伸缩），onSizeChanged 预建比例，
    // onDraw 只读不分配。旋转用 canvas.save/rotate/restore，不 new Matrix。
    private final float[] hx = new float[MusicFxPolicy.HEX_VERTICES];
    private final float[] hy = new float[MusicFxPolicy.HEX_VERTICES];

    private final float insetPx;

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override public void onMediaChanged(MediaBridge.State s) {
            apply(s.playing);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            scheduled = false;
            if (!MusicFxPolicy.running(playing, isShown(), hasWindowFocus())) {
                // m142：门槛不满足就退电并把 playing 归位。旧实现只 return：
                // playing 仍挂在 true 上，之后 apply(true) 因 playing==want 早退，
                // 排帧循环没人救活——粒子冻结，直到进出页面 detach/attach 才重启
                //（用户主诉「切页面后才会刷新，直接播放不动」）。
                playing = false;
                invalidate();
                return;
            }
            frame++;
            advance();
            invalidate();
            postDelayed(this, MusicFxPolicy.FRAME_MS);
            scheduled = true;
        }
    };

    private boolean playing;
    private boolean scheduled;
    private long frame;
    /** m217：当前亮度档位，构造与 refreshEnabled 时从 Prefs 读取，onDraw 直接用。 */
    private int fxLevel = MusicFxPolicy.LEVEL_DEFAULT;
    /** m560：当前律动样式，构造与 refreshEnabled 时读 Prefs。 */
    private int fxStyle = MusicFxPolicy.FX_PARTICLES;

    public MusicFxView(Context c) {
        super(c);
        pDot.setStyle(Paint.Style.FILL);
        pGlow.setStyle(Paint.Style.FILL);
        insetPx = Ui.dpf(c, MusicFxPolicy.INSET_DP);
        fxLevel = MusicFxPolicy.clampLevel(Prefs.mediaFxLevel(c));
        fxStyle = MusicFxPolicy.clampStyle(Prefs.musicFxStyle(c));
        // 六芒星顶点比例只算一次；第二组错开 30°（两组叠加成六芒星），
        // 这里先用同一组顶点、绘制时第二组整体 rotate 30° 即可，省一半数组。
        for (int i = 0; i < MusicFxPolicy.HEX_VERTICES; i++) {
            hx[i] = MusicFxPolicy.polyX(i, MusicFxPolicy.HEX_VERTICES, 1f);
            hy[i] = MusicFxPolicy.polyY(i, MusicFxPolicy.HEX_VERTICES, 1f);
        }
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = ((i * 37 + 11) % 97) / 97f;
            py[i] = ((i * 53 + 29) % 89) / 89f;
            vx[i] = ((i % 5) - 2) * 0.0012f;
            // 一半上浮、一半下沉，交错漂飞比整齐上浮更像光点
            vy[i] = (i % 2 == 0 ? 1f : -1f) * (0.0035f + (i % 4) * 0.0015f);
            // m217：pa 由「写死的 alpha」改为「alpha 错相位序号 0..4」，
            // 真正的 alpha 在 onDraw 按当前亮度档位现算，改档下一帧即生效。
            pa[i] = i % 5;
            radPx[i] = Ui.dpf(c, 1.2f + (i % 3) * 0.7f);
        }
        // 覆盖整卡也不能吃掉控件行的点击：View 默认不消费触摸，这里写明意图
        setClickable(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(listener);
        apply(MediaBridge.state().playing);
    }

    @Override protected void onDetachedFromWindow() {
        MediaBridge.removeListener(listener);
        stop();
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) apply(MediaBridge.state().playing); else stop();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility != VISIBLE) stop();
        else apply(MediaBridge.state().playing);
    }

    /**
     * m111：设置里的「播放特效」总开关在这里兜底。
     *
     * 不只靠 MediaCard 设 GONE —— apply() 会在 attach / 焦点 / 可见性多种时机被调用，
     * 每次都乘上开关，才不会出现「卡片隐藏了但 tick 还在排」的窗口。
     */
    /**
     * m142：apply 只把状态对齐到 want，不再 playing==want 早退——
     * playing 表达「排帧循环活着」，随时可能被 tick 的门槛自清掉；
     * scheduled 防重复排队。任何时机（attach / 焦点 / 可见性 / 媒体变化）
     * 调进来都把循环扶正：正在播就必有一个待执行的 tick。
     */
    private void apply(boolean on) {
        boolean want = on && Prefs.mediaFxEnabled(getContext());
        if (!want) {
            if (playing || scheduled) removeCallbacks(tick);
            scheduled = false;
            if (playing) {
                playing = false;
                // 暂停时这一帧会把上一帧的光点清空（onDraw 里 !playing 直接返回）
                invalidate();
            }
            return;
        }
        boolean was = playing;
        playing = true;
        if (!scheduled) {
            postDelayed(tick, MusicFxPolicy.FRAME_MS);
            scheduled = true;
        }
        if (!was) invalidate();
    }

    private void stop() {
        removeCallbacks(tick);
        scheduled = false;
        playing = false;
        invalidate();
    }

    /** m111：设置里改了总开关后调用，不必重建卡片，立即停/启。 */
    public void refreshEnabled() {
        // m217：亮度档位、m560：律动样式可能在设置页改动，重读一次，下一帧即生效。
        fxLevel = MusicFxPolicy.clampLevel(Prefs.mediaFxLevel(getContext()));
        fxStyle = MusicFxPolicy.clampStyle(Prefs.musicFxStyle(getContext()));
        apply(MediaBridge.state().playing);
    }

    private void advance() {
        // m560：六芒星样式不画粒子，跳过推进省 CPU（2G 车机）。
        if (fxStyle == MusicFxPolicy.FX_HEXAGRAM) return;
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = MusicFxPolicy.driftX(px[i],
                    vx[i] + MusicFxPolicy.sway(frame, i));
            // m142：纵向速度乘萤火脉冲——暗时近乎悬停、亮时窜动，如萤火虫飞
            py[i] = MusicFxPolicy.driftY(py[i],
                    vy[i] * MusicFxPolicy.pulse(frame, i));
        }
    }

    @Override protected void onDraw(Canvas cv) {
        if (!playing) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (fxStyle == MusicFxPolicy.FX_HEXAGRAM) {
            drawHexagram(cv, w, h);
            return;
        }
        int accent = Ui.ACCENT;
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            float x = MusicFxPolicy.inside(px[i], insetPx, w);
            float y = MusicFxPolicy.inside(py[i], insetPx, h);
            float rad = radPx[i];
            // m142：萤火脉冲同时调亮度——光点在包络内明灭，不再是恒定亮度
            // m217：包络下限、基础 alpha、光晕系数均按亮度档位现算（档位越高越亮）。
            float env = MusicFxPolicy.pulse(frame, i, fxLevel);
            float a = (MusicFxPolicy.baseAlpha(fxLevel) + pa[i] * MusicFxPolicy.alphaStep(fxLevel)) * env;
            pGlow.setColor(Ui.alpha(accent, a * MusicFxPolicy.glowFactor(fxLevel)));
            cv.drawCircle(x, y, rad * 2.2f, pGlow);
            pDot.setColor(Ui.alpha(accent, a));
            cv.drawCircle(x, y, rad, pDot);
        }
    }

    /**
     * m560：六芒星（对标乐酷 HexagramView 的轻量移植）。
     *
     * <p>为什么这样画：乐酷原版用真实 FFT 喂数据、每帧 Math.cos/sin 算顶点，
     * 在 2G 车机上既耗电又要 RECORD_AUDIO 权限。这里顶点在构造时预建比例数组，
     * onDraw 只做 save/rotate/drawLine/restore——零分配、零权限、零 sin；
     * 能量用现有 pulse 帧函数驱动内圈伸缩，观感"随音乐律动"但完全本地确定性。
     */
    private void drawHexagram(Canvas cv, int w, int h) {
        float cx = w * 0.5f, cy = h * 0.5f;
        float r = Math.min(cx, cy) - insetPx;
        if (r <= 1f) return;
        int accent = Ui.ACCENT;
        // 内圈能量：取 0 号相位脉冲，映射到 [1-幅度, 1] 的半径比例。
        float energy = MusicFxPolicy.pulse(frame, 0, fxLevel);
        float inner = r * (1f - MusicFxPolicy.HEX_PULSE_SCALE
                + MusicFxPolicy.HEX_PULSE_SCALE * energy);
        float a = MusicFxPolicy.baseAlpha(fxLevel) + MusicFxPolicy.alphaStep(fxLevel);
        pDot.setColor(Ui.alpha(accent, a));
        pGlow.setColor(Ui.alpha(accent, a * MusicFxPolicy.glowFactor(fxLevel)));

        int n = MusicFxPolicy.HEX_VERTICES;
        cv.save();
        cv.translate(cx, cy);
        cv.rotate((frame & 0x7f) * MusicFxPolicy.HEX_ROTATE_DEG);
        // 外圈六边形（光晕粗线）——两遍：0° 与 30° 叠加成六芒星。
        drawPoly(cv, pGlow, r, 3.2f, 0f);
        drawPoly(cv, pGlow, r, 3.2f, 30f);
        cv.restore();

        // 内圈随能量伸缩（细线，不旋转），给"呼吸/律动"感。
        cv.save();
        cv.translate(cx, cy);
        pDot.setStrokeWidth(Ui.dp(getContext(), 1.6f));
        pDot.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            cv.drawLine(hx[i] * inner, hy[i] * inner, hx[j] * inner, hy[j] * inner, pDot);
        }
        pDot.setStyle(Paint.Style.FILL);
        cv.restore();
    }

    /** 画一遍正六边形；rotateDeg 错开角度，半径/线宽由参数给定。调用方已 translate 到圆心。 */
    private void drawPoly(Canvas cv, Paint p, float r, float stroke, float rotateDeg) {
        int n = MusicFxPolicy.HEX_VERTICES;
        p.setStrokeWidth(stroke);
        p.setStyle(Paint.Style.STROKE);
        cv.save();
        cv.rotate(rotateDeg);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            cv.drawLine(hx[i] * r, hy[i] * r, hx[j] * r, hy[j] * r, p);
        }
        cv.restore();
        p.setStyle(Paint.Style.FILL);
    }
}
