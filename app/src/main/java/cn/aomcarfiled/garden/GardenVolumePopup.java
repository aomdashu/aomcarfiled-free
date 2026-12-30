package cn.aomcarfiled.garden;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;

import cn.aomcarfiled.ui.Ui;

/**
 * 负一屏 · 长按音量钮弹出的横向音量滑条（m34 重做，用户要求「滑动滑块线调节」）。
 *
 * 与系统开关胶囊同款深色材质（GardenTone），整条 Canvas 直绘。结构（自左而右）：
 * 百分比文字 → 滑轨（已播 Accent + 未播暗轨）→ 圆头滑块。手指按在滑条上拖动
 * 即实时调 STREAM_MUSIC；松手重置自动收起计时。约 2.6s 无操作或点条外自动隐藏。
 * 出现/收起走淡入淡出；隐藏期间整条 GONE 不挡负一屏任何触摸。
 *
 * 红线：全 Canvas 自绘、onDraw 不分配；零 AndroidX / 第三方依赖。
 */
public final class GardenVolumePopup extends View {

    private static final long DISMISS_MS = 2600L;

    private final Paint pCard = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Handler h = new Handler();
    private final Runnable dismissTask = new Runnable() {
        @Override public void run() { hide(); }
    };

    private int level, max;
    private boolean shown, dragging;
    private float trackL, trackR, trackY;
    /** 拖动中由手指位置直接写音量（非拖动时从系统读）。 */
    private int dragLevel = -1;

    public interface Host {
        void onVolumeChanged();

        /** m67：弹条收起（含 2.6s 自动收起）时回调——宿主藏掉全屏拦截层。 */
        void onHide();
    }
    private Host host;

    public GardenVolumePopup(Context c) {
        super(c);
        float plateA = GardenTone.plate(c);
        // m184：卡面/描边/文字随昼夜翻转（夜间黑卡白字、日间浅灰卡黑字）。
        pCard.setColor(Ui.alpha(GardenTone.card(c), plateA));
        pEdge.setStyle(Paint.Style.STROKE);
        pEdge.setColor(GardenTone.edge(c));
        pTrack.setColor(GardenTone.ink(c, 0.10f, 0.12f));
        pFill.setColor(Ui.ACCENT);
        pThumb.setColor(Ui.ACCENT);
        pText.setColor(GardenTone.text(c));
        pText.setTextAlign(Paint.Align.CENTER);
        setVisibility(GONE);
    }

    public void setHost(Host hst) { host = hst; }

    private void readState() {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        level = am.getStreamVolume(AudioManager.STREAM_MUSIC);
    }

    private void setVol(int v) {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        // m54：落值同步回显——松手后 dragging=false，百分比读 level 字段，
        // 不同步的话会跳回弹出时的旧值（实测拖到 0 松手显示回 52%）。
        level = Math.max(0, Math.min(max, v));
        try {
            // m67：0 档 = 真静音——ROM 会把 setStreamVolume(0) 钳到最小档 1，
            // getStreamVolume 恒 ≥1，音量钮的「音量 0 = 无色」条件永不成立
            //（用户：「媒体音量0的时候，音量图标不显示绿色」）。0 走 ADJUST_MUTE，
            // ≥1 先 UNMUTE 再设值（修静音中拉高仍不出声）。
            if (level == 0) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE, 0);
            } else {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0);
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE, 0);
            }
        } catch (Throwable ignore) { }
        if (host != null) host.onVolumeChanged();
    }

    public void show() {
        readState();
        shown = true; dragging = false; dragLevel = -1;
        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(140).start();
        reschedule();
        invalidate();
    }

    public void hide() {
        if (!shown) return;
        shown = false; dragging = false; dragLevel = -1;
        animate().alpha(0f).setDuration(120)
                .withEndAction(new Runnable() {
                    @Override public void run() { setVisibility(GONE); }
                }).start();
        h.removeCallbacks(dismissTask);
        // m67：自动收起时同步藏掉宿主的全屏拦截层——否则负一屏所有点击被
        // 透明层吃掉，第一下点哪儿都只是把层藏掉（实测连击音量钮无响应）。
        if (host != null) host.onHide();
    }

    private void reschedule() {
        h.removeCallbacks(dismissTask);
        h.postDelayed(dismissTask, DISMISS_MS);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), hgt = getHeight();
        if (w <= 0 || hgt <= 0) return;
        Context c = getContext();
        float pad = Ui.dpf(c, 12);
        float radius = Ui.dpf(c, Ui.RADIUS_DP);

        pCard.setColor(Ui.alpha(GardenTone.card(c), GardenTone.plate(c)));
        tmp.set(0, 0, w, hgt);
        cv.drawRoundRect(tmp, radius, radius, pCard);
        pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
        pEdge.setColor(GardenTone.edge(c));
        cv.drawRoundRect(tmp, radius, radius, pEdge);

        // 百分比文字（左）
        pText.setTextSize(Ui.sp(c, 15));
        String pct;
        if (dragging && dragLevel >= 0) pct = Math.round(dragLevel * 100f / Math.max(1, max)) + "%";
        else pct = Math.round(level * 100f / Math.max(1, max)) + "%";
        float textW = pText.measureText(pct);
        cv.drawText(pct, pad + textW / 2f, hgt / 2f + pText.getTextSize() * 0.35f, pText);

        // 滑轨 + 已播 + 滑块（中段）
        float trackL = pad * 2 + textW;
        float trackR = w - pad * 2;
        float trackY = hgt / 2f;
        float half = Ui.dpf(c, 3f);
        pTrack.setStrokeWidth(half * 2f);
        cv.drawLine(trackL, trackY, trackR, trackY, pTrack);

        int vol = dragging && dragLevel >= 0 ? dragLevel : level;
        float frac = max > 0 ? Math.max(0f, Math.min(1f, vol / (float) max)) : 0f;
        float bx = trackL + (trackR - trackL) * frac;
        pFill.setStrokeWidth(half * 2f);
        cv.drawLine(trackL, trackY, bx, trackY, pFill);
        pThumb.setStrokeWidth(half * 2f);
        cv.drawCircle(bx, trackY, half * 1.4f, pThumb);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!shown) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                onDragPos(e.getX());
                reschedule();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) { onDragPos(e.getX()); reschedule(); }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                reschedule();
                return true;
            default:
                return true;
        }
    }

    /** 把手指 X 换算成音量档位（实时落盘 + 重绘）。 */
    private void onDragPos(float x) {
        Context c = getContext();
        float pad = Ui.dpf(c, 12);
        pText.setTextSize(Ui.sp(c, 15));
        float textW = pText.measureText("100%");
        float trackL = pad * 2 + textW;
        float trackR = getWidth() - pad * 2;
        if (trackR <= trackL) return;
        float frac = Math.max(0f, Math.min(1f, (x - trackL) / (trackR - trackL)));
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        dragLevel = Math.max(0, Math.min(mx, Math.round(mx * frac)));
        setVol(dragLevel);
    }
}
