# -*- coding: utf-8 -*-
"""m109 音乐播放特效：频谱带 + 漂飞粒子。幂等，严格「原文 + 新增」。"""
import io, os, sys

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"
SRC = P + "/app/src/main/java/cn/wayecai/leghome"
CHECKS = P + "/tools/checks"

POLICY = '''package cn.wayecai.leghome.data;

/**
 * 音乐播放特效的纯策略：频段目标值、attack/decay 平滑、峰值帽、粒子漂移。
 *
 * 不依赖 Android，可离线断言。查表在静态初始化里一次算完，运行期零分配、零 sin。
 * 数据源是确定性 LUT（仿真频谱），不申请 RECORD_AUDIO、不读第三方播放器 PCM；
 * 真车若验证 android.media.audiofx.Visualizer(0) 可用，只需换掉 targetBand 的
 * 取数实现，平滑/峰值帽/粒子这套绘制口径不用动。
 */
public final class MusicFxPolicy {

    public static final int BANDS = 20;
    public static final int PARTICLES = 24;
    /** 20fps：车机上比 60fps 省三倍重绘，肉眼已足够顺滑。 */
    public static final int FRAME_MS = 50;
    public static final float ATTACK = 0.62f;
    public static final float DECAY = 0.16f;
    public static final float PEAK_FALL = 0.010f;

    private static final int LUT_LEN = 64;
    private static final float[] LUT = new float[LUT_LEN * BANDS];

    static {
        for (int f = 0; f < LUT_LEN; f++) {
            double t = f * 2.0 * Math.PI / LUT_LEN;
            for (int b = 0; b < BANDS; b++) {
                double a = Math.sin(t * (1.0 + (b % 5) * 0.37) + b * 0.83);
                double c = Math.sin(t * 2.0 + b * 1.31);
                double env = 0.55 + 0.45 * Math.sin(t * 0.5 + b * 0.21);
                // 低频更高、高频更低，形状接近真实音乐频谱而不是一排齐刷刷的柱子
                double tilt = 1.0 - 0.45 * (b / (double) (BANDS - 1));
                double v = (0.5 + 0.5 * (a * 0.65 + c * 0.35)) * env * tilt;
                LUT[f * BANDS + b] = (float) Math.max(0.04, Math.min(1.0, v));
            }
        }
    }

    private MusicFxPolicy() {}

    /** 第 band 根柱在 frame 帧的目标高度 0..1；暂停或越界一律 0，不编造数据。 */
    public static float targetBand(int band, long frame, boolean playing) {
        if (!playing || band < 0 || band >= BANDS) return 0f;
        long n = (frame + (long) band * 7L) % LUT_LEN;
        if (n < 0) n += LUT_LEN;
        return LUT[(int) n * BANDS + band];
    }

    /** 上升快、下降慢：频谱「跳动感」的关键，比 FFT 数据本身更影响观感。 */
    public static float smooth(float current, float target) {
        float k = target > current ? ATTACK : DECAY;
        return current + (target - current) * k;
    }

    /** 峰值帽：新高即抬升，否则每帧缓慢下落，且不低于当前柱高。 */
    public static float peakAt(float peak, float value) {
        if (value >= peak) return value;
        return Math.max(value, peak - PEAK_FALL);
    }

    /** 粒子上浮，越界回绕到另一端；不分配、不调用 sin。 */
    public static float driftY(float y, float vy) {
        float n = y - vy;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    public static float driftX(float x, float vx) {
        float n = x + vx;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    /** 只有播放中、可见、有窗口焦点才排帧。 */
    public static boolean running(boolean playing, boolean shown, boolean focused) {
        return playing && shown && focused;
    }
}
'''

FXVIEW = '''package cn.wayecai.leghome.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.MusicFxPolicy;
import cn.wayecai.leghome.ui.Ui;

/**
 * 音乐播放特效：底部 20 柱频谱带 + 缓慢漂飞的光点。
 *
 * 形态参考「自闭车机桌面」com.cartech.desktop.ParticleView —— 它用
 * float[] px/py/vx/vy/radius/alpha + bandPaint/dotPaint/glowPaint + drawCircle
 * 把「频谱带」和「漂浮光点」画在同一个 View 里，并有 setPlaying/setHeavy 开关。
 * 这里按本工程红线复刻：纯 Canvas、onDraw 零分配、独立子 View 自己排帧，
 * 不让特效的高频 invalidate 触发父卡的文字测量与整卡重绘。
 *
 * 数据源是 MusicFxPolicy 的确定性 LUT，不需要 RECORD_AUDIO，也不赌车机 ROM
 * 的 Visualizer(0) 能否创建；暂停 / 不可见 / 失焦即刻停止排帧并画静止帧。
 */
public final class MusicFxView extends View {

    private final Paint pBand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPeak = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private final float[] band = new float[MusicFxPolicy.BANDS];
    private final float[] peak = new float[MusicFxPolicy.BANDS];
    private final float[] px = new float[MusicFxPolicy.PARTICLES];
    private final float[] py = new float[MusicFxPolicy.PARTICLES];
    private final float[] vx = new float[MusicFxPolicy.PARTICLES];
    private final float[] vy = new float[MusicFxPolicy.PARTICLES];
    private final float[] pa = new float[MusicFxPolicy.PARTICLES];
    private final float[] radPx = new float[MusicFxPolicy.PARTICLES];

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override public void onMediaChanged(MediaBridge.State s) {
            apply(s.playing);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!MusicFxPolicy.running(playing, isShown(), hasWindowFocus())) return;
            frame++;
            advance();
            invalidate();
            postDelayed(this, MusicFxPolicy.FRAME_MS);
        }
    };

    private boolean playing;
    private long frame;

    public MusicFxView(Context c) {
        super(c);
        pBand.setStyle(Paint.Style.FILL);
        pPeak.setStyle(Paint.Style.FILL);
        pDot.setStyle(Paint.Style.FILL);
        pGlow.setStyle(Paint.Style.FILL);
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = ((i * 37 + 11) % 97) / 97f;
            py[i] = ((i * 53 + 29) % 89) / 89f;
            vx[i] = ((i % 5) - 2) * 0.0007f;
            vy[i] = 0.006f + (i % 4) * 0.002f;
            pa[i] = 0.20f + (i % 5) * 0.08f;
            radPx[i] = Ui.dpf(c, 1.1f + (i % 3) * 0.6f);
        }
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

    private void apply(boolean on) {
        if (playing == on) return;
        playing = on;
        removeCallbacks(tick);
        if (!on) {
            java.util.Arrays.fill(band, 0f);
            java.util.Arrays.fill(peak, 0f);
        } else {
            postDelayed(tick, MusicFxPolicy.FRAME_MS);
        }
        invalidate();
    }

    private void stop() {
        playing = false;
        java.util.Arrays.fill(band, 0f);
        java.util.Arrays.fill(peak, 0f);
        removeCallbacks(tick);
        invalidate();
    }

    private void advance() {
        for (int i = 0; i < MusicFxPolicy.BANDS; i++) {
            band[i] = MusicFxPolicy.smooth(band[i],
                    MusicFxPolicy.targetBand(i, frame, true));
            peak[i] = MusicFxPolicy.peakAt(peak[i], band[i]);
        }
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = MusicFxPolicy.driftX(px[i], vx[i]);
            py[i] = MusicFxPolicy.driftY(py[i], vy[i]);
        }
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int accent = Ui.ACCENT;
        float baseY = h - 1f;
        float maxH = h * 0.70f;
        float step = (float) w / MusicFxPolicy.BANDS;
        float bw = Math.max(2f, step * 0.52f);
        float corner = Math.min(bw * 0.35f, 3f);

        pBand.setColor(Ui.alpha(accent, 0.88f));
        pPeak.setColor(Ui.alpha(accent, 0.42f));
        for (int i = 0; i < MusicFxPolicy.BANDS; i++) {
            float left = i * step + (step - bw) * 0.5f;
            float v = band[i];
            if (v > 0.001f) {
                r.set(left, Math.max(1f, baseY - maxH * v), left + bw, baseY);
                cv.drawRoundRect(r, corner, corner, pBand);
            }
            float pv = peak[i];
            if (pv > v + 0.01f) {
                float ty = baseY - maxH * pv;
                r.set(left, Math.max(0f, ty - 2f), left + bw, Math.max(2f, ty));
                cv.drawRoundRect(r, 1f, 1f, pPeak);
            }
        }

        float k = playing ? 1f : 0.35f;
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            float rad = radPx[i];
            float a = pa[i] * k;
            pGlow.setColor(Ui.alpha(accent, a * 0.30f));
            cv.drawCircle(x, y, rad * 2.2f, pGlow);
            pDot.setColor(Ui.alpha(accent, a));
            cv.drawCircle(x, y, rad, pDot);
        }
    }
}
'''

CHECK = '''import cn.wayecai.leghome.data.MusicFxPolicy;

/** m109：音乐播放特效纯策略离线断言。 */
public class MusicFxCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  ok  " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    public static void main(String[] args) {
        ok("20 柱 / 24 粒子 / 20fps",
                MusicFxPolicy.BANDS == 20 && MusicFxPolicy.PARTICLES == 24
                        && MusicFxPolicy.FRAME_MS == 50);
        ok("ATTACK 快于 DECAY", MusicFxPolicy.ATTACK > MusicFxPolicy.DECAY);
        ok("暂停目标归零", MusicFxPolicy.targetBand(0, 0L, false) == 0f
                && MusicFxPolicy.targetBand(9, 31L, false) == 0f);
        ok("频段越界归零", MusicFxPolicy.targetBand(-1, 0L, true) == 0f
                && MusicFxPolicy.targetBand(20, 0L, true) == 0f);

        boolean inRange = true, varied = false, tilted = false;
        float first = MusicFxPolicy.targetBand(3, 0L, true);
        float lowSum = 0f, highSum = 0f;
        for (long f = 0; f < 64L; f++) {
            for (int b = 0; b < MusicFxPolicy.BANDS; b++) {
                float v = MusicFxPolicy.targetBand(b, f, true);
                if (v < 0f || v > 1f) inRange = false;
                if (b == 3 && Math.abs(v - first) > 0.15f) varied = true;
                if (b < 5) lowSum += v;
                if (b >= 15) highSum += v;
            }
        }
        tilted = lowSum > highSum;
        ok("LUT 值域 0..1", inRange);
        ok("LUT 随帧起伏（非恒定）", varied);
        ok("低频能量高于高频", tilted);
        ok("帧号负数安全回绕", MusicFxPolicy.targetBand(2, -70L, true) >= 0f);

        float up = MusicFxPolicy.smooth(0.2f, 0.9f);
        float down = MusicFxPolicy.smooth(0.9f, 0.2f);
        ok("上升跨过半程 / 下降不跨过",
                up > 0.55f && down < 0.9f && down > 0.2f);
        ok("smooth 收敛不改符号", MusicFxPolicy.smooth(0f, 0f) == 0f
                && MusicFxPolicy.smooth(1f, 1f) == 1f);

        ok("峰值帽新高即抬升", MusicFxPolicy.peakAt(0.5f, 0.8f) == 0.8f);
        ok("峰值帽缓降", MusicFxPolicy.peakAt(0.8f, 0.2f)
                == 0.8f - MusicFxPolicy.PEAK_FALL);
        ok("峰值帽不低于柱高", MusicFxPolicy.peakAt(0.05f, 0.2f) == 0.2f);

        ok("粒子上浮越界回绕", MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f);
        ok("粒子横摆越界回绕", MusicFxPolicy.driftX(0.998f, 0.006f) < 0.01f);
        ok("粒子区间内不跳变", Math.abs(MusicFxPolicy.driftY(0.5f, 0.006f) - 0.494f) < 0.0001f);
        ok("三重启停门槛", MusicFxPolicy.running(true, true, true)
                && !MusicFxPolicy.running(true, false, true)
                && !MusicFxPolicy.running(true, true, false)
                && !MusicFxPolicy.running(false, true, true));

        System.out.println("SUMMARY musicfx " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
'''


def put(rel, text):
    p = P + "/" + rel
    b = text.encode("utf-8")
    if os.path.exists(p) and io.open(p, "rb").read() == b:
        print("SKIP  ", rel)
        return 0
    os.makedirs(os.path.dirname(p), exist_ok=True)
    io.open(p, "wb").write(b)
    print("WRITE ", rel, len(b), "B")
    return 1


def patch(rel, old_lf, new_lf):
    p = P + "/" + rel
    raw = io.open(p, "rb").read()
    crlf = raw.count(b"\r\n")
    bare = raw.count(b"\n") - crlf
    nl = "\r\n" if crlf > bare else "\n"
    bom = raw[:3] == b"\xef\xbb\xbf"
    s = raw.decode("utf-8-sig")
    old = old_lf.replace("\n", nl)
    new = new_lf.replace("\n", nl)
    if new in s:
        print("SKIP  ", rel, "(already patched)")
        return 0
    n = s.count(old)
    if n != 1:
        raise SystemExit("anchor count %d in %s: %r" % (n, rel, old[:70]))
    s2 = s.replace(old, new, 1)
    out = (b"\xef\xbb\xbf" if bom else b"") + s2.encode("utf-8")
    io.open(p, "wb").write(out)
    print("PATCH ", rel)
    return 1


total = 0
total += put("app/src/main/java/cn/wayecai/leghome/data/MusicFxPolicy.java", POLICY)
total += put("app/src/main/java/cn/wayecai/leghome/widget/MusicFxView.java", FXVIEW)
total += put("tools/checks/MusicFxCheck.java", CHECK)

total += patch("app/src/main/java/cn/wayecai/leghome/card/MediaCard.java",
    "import cn.wayecai.leghome.widget.MediaControls;\nimport cn.wayecai.leghome.widget.MediaWidget;\n",
    "import cn.wayecai.leghome.widget.MediaControls;\nimport cn.wayecai.leghome.widget.MediaWidget;\nimport cn.wayecai.leghome.widget.MusicFxView;\n")

total += patch("app/src/main/java/cn/wayecai/leghome/card/MediaCard.java",
    "    private final LyricWidget lyric;\n",
    "    private final LyricWidget lyric;\n    private final MusicFxView fx;\n")

total += patch("app/src/main/java/cn/wayecai/leghome/card/MediaCard.java",
    "        col.addView(controls, clp);\n    }\n",
    """        col.addView(controls, clp);

        // m109：频谱带 + 漂飞粒子独立叠在 FrameLayout 上，不进 col 的三段权重；
        // 它只有 26dp 高且自己排帧，脏区不会卷进父卡的文字测量与封面重绘。
        // 底部让开 42dp 的控件行，紧凑档在 applySegments 里整块隐藏。
        fx = new MusicFxView(c);
        android.widget.FrameLayout.LayoutParams flp =
                new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 26));
        flp.gravity = android.view.Gravity.BOTTOM;
        flp.bottomMargin = Ui.dp(c, 42);
        addView(fx, flp);
    }
""")

total += patch("app/src/main/java/cn/wayecai/leghome/card/MediaCard.java",
    "        boolean coverPriority = desiredCoverPriority(nh);\n        if (segments == appliedSegments",
    """        boolean coverPriority = desiredCoverPriority(nh);
        if (fx != null) fx.setVisibility(segments == 0
                ? android.view.View.GONE : android.view.View.VISIBLE);
        if (segments == appliedSegments""")

SELF = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
total += patch(SELF,
    "        checkDayNightCombo();\n",
    "        checkDayNightCombo();\n        checkMusicFx();\n")

total += patch(SELF,
    "    private void checkMotionPolicies() {\n",
    """    /** m109：音乐卡频谱带 + 漂飞粒子的纯策略常量与边界。 */
    private void checkMusicFx() {
        group("音乐播放特效 · 频谱带与漂飞粒子");

        boolean c1 = cn.wayecai.leghome.data.MusicFxPolicy.BANDS == 20
                && cn.wayecai.leghome.data.MusicFxPolicy.PARTICLES == 24
                && cn.wayecai.leghome.data.MusicFxPolicy.FRAME_MS == 50;
        ok("20 柱 / 24 粒子 / 20fps", "FRAME_MS=50", c1, null);

        boolean c2 = cn.wayecai.leghome.data.MusicFxPolicy.targetBand(0, 0L, false) == 0f
                && cn.wayecai.leghome.data.MusicFxPolicy.targetBand(-1, 0L, true) == 0f
                && cn.wayecai.leghome.data.MusicFxPolicy.targetBand(20, 0L, true) == 0f;
        ok("暂停与越界频段目标归零", "不编造频谱数据", c2, null);

        boolean inRange = true, varied = false;
        float first = cn.wayecai.leghome.data.MusicFxPolicy.targetBand(3, 0L, true);
        for (long f = 0; f < 64L; f++) {
            for (int b = 0; b < 20; b++) {
                float v = cn.wayecai.leghome.data.MusicFxPolicy.targetBand(b, f, true);
                if (v < 0f || v > 1f) inRange = false;
                if (b == 3 && Math.abs(v - first) > 0.15f) varied = true;
            }
        }
        ok("LUT 值域 0..1 且随帧起伏", "确定性查表，非随机", inRange && varied, null);

        float up = cn.wayecai.leghome.data.MusicFxPolicy.smooth(0.2f, 0.9f);
        float down = cn.wayecai.leghome.data.MusicFxPolicy.smooth(0.9f, 0.2f);
        boolean c4 = up > 0.55f && down > 0.2f && down < 0.9f
                && cn.wayecai.leghome.data.MusicFxPolicy.ATTACK
                   > cn.wayecai.leghome.data.MusicFxPolicy.DECAY;
        ok("上升快 / 下降慢", "ATTACK > DECAY", c4, null);

        boolean c5 = cn.wayecai.leghome.data.MusicFxPolicy.peakAt(0.5f, 0.8f) == 0.8f
                && cn.wayecai.leghome.data.MusicFxPolicy.peakAt(0.8f, 0.2f)
                   == 0.8f - cn.wayecai.leghome.data.MusicFxPolicy.PEAK_FALL
                && cn.wayecai.leghome.data.MusicFxPolicy.peakAt(0.05f, 0.2f) == 0.2f;
        ok("峰值帽只升或缓降且不低于柱高", "PEAK_FALL=0.01", c5, null);

        boolean c6 = cn.wayecai.leghome.data.MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f
                && cn.wayecai.leghome.data.MusicFxPolicy.driftX(0.998f, 0.006f) < 0.01f
                && cn.wayecai.leghome.data.MusicFxPolicy.running(true, true, true)
                && !cn.wayecai.leghome.data.MusicFxPolicy.running(true, false, true)
                && !cn.wayecai.leghome.data.MusicFxPolicy.running(false, true, true);
        ok("粒子回绕与三重启停门槛", "暂停/不可见/失焦即停排帧", c6, null);
    }

    private void checkMotionPolicies() {
""")

total += patch("tools/checks/run.sh",
    "RuntimeLogCoreCheck NavLightPolicyCheck; do\n",
    "RuntimeLogCoreCheck NavLightPolicyCheck MusicFxCheck; do\n")

total += patch("app/build.gradle",
    "        versionCode 100\n        versionName \"0.4.0-m108\"\n",
    "        versionCode 101\n        versionName \"0.4.0-m109\"\n")

print("APPLIED", total)
