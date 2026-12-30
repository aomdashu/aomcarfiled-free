package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;

import cn.aomcarfiled.data.LaunchCoverPolicy;
import cn.aomcarfiled.ui.Ui;

import java.io.InputStream;

/**
 * 桌面冷启动封面——「图标启动」（2026-11-18，仿氢桌面）。
 *
 * 原来是整屏「时刻 + 日期」时钟页（SimpleDateFormat + 大字体时钟 + 多支 Paint），
 * 按用户要求改成类似氢桌面的冷启动形态：深色全屏底 + 屏幕正中央一个 carfiled
 * logo，接住壁纸 / 组件 / 天气在启动头几秒里的空档，首帧就绪后按策略淡出。
 * 相比时钟页省掉日期格式化 / 字体测量 / 多支文字画笔，只解码一张现成图片即画，
 * 减轻冷启动头几帧的负担。
 *
 * 只在冷启动（savedInstanceState == null）挂载，热回场与重建不显示；
 * 淡出完成即 GONE，不留常驻绘制开销。纯 Canvas：目标矩形/画笔构造期一次分配，
 * onDraw 零分配；底色在 onDraw 实时读 Ui.BG 令牌，跟当前昼夜主题走。
 */
public final class LaunchCoverView extends View {

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLogo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect logoDst = new Rect();
    private final int logoSize;
    private Bitmap logo;

    private long shownAt;
    private boolean revealing;

    private final Runnable reveal = new Runnable() {
        @Override public void run() {
            if (revealing) return;
            revealing = true;
            removeCallbacks(reveal);
            animate().alpha(0f)
                    .setDuration(LaunchCoverPolicy.FADE_MS)
                    .withEndAction(new Runnable() {
                        @Override public void run() { setVisibility(GONE); }
                    })
                    .start();
        }
    };

    public LaunchCoverView(Context c) {
        super(c);
        setClickable(false);
        logoSize = Ui.dp(c, 56);
        // 现成品牌图，与启动图标同图（关于页同款解码口径：走 assets 不引 R）。
        // m201：文件换无损 WebP（29,709 B -> 17,634 B），像素逐点相同。
        // 解码失败就只留底色，不阻断启动。
        try {
            InputStream in = c.getAssets().open("brand_logo.webp");
            try {
                logo = BitmapFactory.decodeStream(in);
            } finally {
                in.close();
            }
        } catch (Exception ignored) {
            logo = null;
        }
    }

    /** 冷启动挂载后调用：首帧之后按策略延时淡出，另有兜底上限防粘屏。 */
    public void beginReveal() {
        shownAt = SystemClock.uptimeMillis();
        post(new Runnable() {
            @Override public void run() {
                long elapsed = SystemClock.uptimeMillis() - shownAt;
                postDelayed(reveal, LaunchCoverPolicy.revealDelayMs(elapsed));
            }
        });
        // 兜底：无论 post/run 排到哪，封面最多挡 MAX_HOLD + FADE，绝不粘屏
        postDelayed(reveal, LaunchCoverPolicy.MAX_HOLD_MS + LaunchCoverPolicy.FADE_MS);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(reveal);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        pBg.setColor(Ui.BG);
        cv.drawRect(0, 0, w, h, pBg);
        if (logo != null) {
            int left = (w - logoSize) / 2;
            int top = (h - logoSize) / 2;
            logoDst.set(left, top, left + logoSize, top + logoSize);
            cv.drawBitmap(logo, null, logoDst, pLogo);
        }
    }
}
