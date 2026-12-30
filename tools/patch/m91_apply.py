# -*- coding: utf-8 -*-
"""m91：通知胶囊不常驻音量，只在音量加减时短暂显示档位。

用户指令：「通知胶囊不常驻通知音量功能，只在音量加减时显示当前音量档位，
尽量减少无用通知项目」

现状：m52 把胶囊改成「常驻音量图标 + 歌词当前行」，无歌词时退化成一颗只有
喇叭的小药丸；音量不变时图标永远一个样，属于纯占位。

改法：
  - 常驻内容只剩歌词；音量改成「变了才出提示」的临时态（音量 12 / 已静音），
    VOL_HINT_MS=1800ms 后由心跳收场；
  - 正文为空（无歌词且提示已过期）时整条 GONE，不占位不挡触摸；
  - 音量变化用动态注册的 VOLUME_CHANGED_ACTION 即时发现（按键到出字无延迟），
    Ticker 的 1s 心跳作兜底与到期判定，两条路收敛到同一个 onTick；
  - 首次取样只记基准，回桌面 / 重载不会把当前音量当成一次「加减」弹提示。

红线：三个 Java 文件都是纯 CRLF、无 BOM，全程二进制读写。
"""
import io
import sys

BASE = "app/src/main/java/cn/wayecai/leghome/"


def load(p):
    raw = io.open(p, "rb").read()
    assert raw[:3] != b"\xef\xbb\xbf", p + " 带 BOM，停手"
    text = raw.decode("utf-8")
    crlf = text.count("\r\n")
    bare = text.count("\n") - crlf
    assert crlf > 0 and bare == 0, p + " 行尾不纯（裸 LF %d）" % bare
    return text


def save(p, text):
    io.open(p, "wb").write(text.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8"))


CAPSULE = """package cn.wayecai.leghome.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import cn.wayecai.leghome.data.LyricsRepo;
import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.Prefs;

/**
 * 桌面顶部状态胶囊（m52 改版，m91 收口）。
 *
 * m52 曾把胶囊主体改成「常驻音量图标 + 歌词当前行」，无歌词时退化成一颗只有
 * 喇叭的小药丸。实际用起来那颗图标没有信息量：音量不变时它永远一个样，还常驻
 * 占着桌面顶部一条。m91 按用户要求收口：
 *
 *   - 音量不再常驻，只在「音量加减 / 静音切换」后短暂显示一次当前档位
 *     （「音量 12」/「已静音」），约 2 秒自动退场；
 *   - 常驻内容只剩音乐歌词当前行（LyricsRepo + MediaBridge 外推进度）；
 *   - 正文为空（没歌词、音量提示也过期）时整条胶囊 GONE，不占位、不挡触摸。
 *
 * 音量变化的发现途径有两条，都收敛到同一个 onTick：
 *   1. 动态注册的 VOLUME_CHANGED_ACTION —— 系统受保护广播，只在系统音量真变时
 *      发，按键到出字没有心跳延迟；
 *   2. Ticker 的 1s 心跳 —— 个别 ROM 不发该广播、或拖动滑条时广播被节流时兜底；
 *      同时负责让音量提示到期收场（没有额外定时器）。
 *
 * 挂在 HomeActivity 的 chromeOverlay 里，是桌面内部的一个 View，不需要悬浮窗
 * 权限，也不遮第三方应用。距顶部高度由设置「距顶部百分比」控制
 * （Prefs.capsuleTopPct，applyPlacement 按父容器高度折算）。
 *
 * 零分配红线：RectF / Paint / 已省略好的文字都在字段里缓存，onDraw 只做
 * setColor + drawRoundRect + drawText；ellipsize 放在 onMeasure。
 *
 * 交互：点一下展开「最近通知」面板，长按收起；音量 / 歌词内容变化时自动复活。
 */
public final class NotificationCapsule extends View implements Ticker.Listener {

    private static final int HEIGHT_DP = 26;
    /** 音量提示停留时长：一次按键后约 2 秒退场（心跳 1s 粒度，实际 1.8~2.8s）。 */
    private static final long VOL_HINT_MS = 1800L;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Paint pBody;
    /** 垂直居中基线偏移；换字号/主题时在 rebuildPaints 里重算，onDraw 不碰 FontMetrics。 */
    private float textOffset;

    private boolean showing;
    /** 长按收起后置位；内容变化时自动复位复活。 */
    private boolean userHidden;
    /** 音量态（STREAM_MUSIC）：只在读数变了的那一拍用来出提示，不参与常驻绘制。 */
    private boolean volMuted, volReady;
    private int volLevel;
    /** 音量提示文案与到期时刻（elapsedRealtime）；空串 / 过期都不显示。 */
    private String hintText = "";
    private long hintUntil;
    private String lyricLine = "";
    /** 当前正文（提示优先，其次歌词）；空串 = 整条收起。 */
    private String body = "";
    private String bodyFit = "";
    private int maxWidthPx = -1;
    private Runnable onOpen;

    /** m91：系统音量广播 → 立刻取样出提示，不等 1s 心跳。 */
    private final BroadcastReceiver volRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent it) {
            if (it == null || !AudioManager.VOLUME_CHANGED_ACTION.equals(it.getAction())) return;
            onTick(SystemClock.elapsedRealtime());
        }
    };
    private boolean rxOn;

    public NotificationCapsule(Context c) {
        super(c);
        pEdge.setStyle(Paint.Style.STROKE);
        rebuildPaints();
        setVisibility(GONE);
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                if (onOpen != null) onOpen.run();
            }
        });
        setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                userHidden = true;
                dismiss();
                return true;
            }
        });
    }

    private void rebuildPaints() {
        Context c = getContext();
        pBody = Ui.paint(c, 11, Ui.TEXT, 1);
        Paint.FontMetrics fm = pBody.getFontMetrics();
        textOffset = (fm.ascent + fm.descent) / 2f;
    }

    /** 点胶囊展开「最近通知」；由宿主注入，避免 View 自己做 Activity 级操作。 */
    public void setOnOpen(Runnable r) {
        onOpen = r;
    }

    /** 胶囊最大宽度（宿主按屏宽给），文字按它省略。 */
    public void setMaxWidthPx(int w) {
        maxWidthPx = w;
        if (showing) requestLayout();
    }

    /** 设置页改完 / 主题切换 / 回到桌面时重读配置并重排位置。 */
    public void reload() {
        rebuildPaints();
        applyPlacement();
        if (!Prefs.captureCarNotifications(getContext())) dismiss();
        else requestLayout();
        invalidate();
    }

    private void applyPlacement() {
        ViewGroup.LayoutParams raw = getLayoutParams();
        if (!(raw instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
        Context c = getContext();
        int pos = Prefs.capsulePos(c);
        int gravity = Gravity.TOP | (pos == 1 ? Gravity.RIGHT : Gravity.CENTER_HORIZONTAL);
        int right = pos == 1 ? Ui.dp(c, 14) : 0;
        // m52：距顶部百分比（0~30，默认 6）按父容器高度折算；父容器还没布局时按
        // 360dp 兜底，attach 完成后的 reload 会再校准一次。
        ViewGroup parent = (ViewGroup) getParent();
        int parentH = parent != null && parent.getHeight() > 0
                ? parent.getHeight() : Ui.dp(c, 360);
        int top = Math.round(parentH * Prefs.capsuleTopPct(c) / 100f);
        if (lp.gravity != gravity || lp.rightMargin != right || lp.topMargin != top) {
            lp.gravity = gravity;
            lp.rightMargin = right;
            lp.topMargin = top;
            setLayoutParams(lp);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Ticker.add(this);
        startVolWatch();
        reload();
    }

    @Override protected void onDetachedFromWindow() {
        stopVolWatch();
        Ticker.remove(this);
        super.onDetachedFromWindow();
    }

    /** 动态注册系统音量广播；个别 ROM 拒绝注册也不影响心跳兜底。 */
    private void startVolWatch() {
        if (rxOn) return;
        try {
            getContext().registerReceiver(volRx,
                    new IntentFilter(AudioManager.VOLUME_CHANGED_ACTION));
            rxOn = true;
        } catch (Throwable ignore) {
            rxOn = false;
        }
    }

    private void stopVolWatch() {
        if (!rxOn) return;
        rxOn = false;
        try {
            getContext().unregisterReceiver(volRx);
        } catch (Throwable ignore) {
        }
    }

    @Override public void onTick(long nowElapsed) {
        Context c = getContext();
        if (!Prefs.captureCarNotifications(c)) {
            if (showing) dismiss();
            return;
        }
        // 1) 音量：不常驻，只在读数变了的那一拍换成提示文案。
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            int lv = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            boolean mu = am.isStreamMute(AudioManager.STREAM_MUSIC);
            if (!volReady) {
                // 首次只记基准：回桌面 / 重载不该把当前音量当成一次「加减」。
                volReady = true;
                volLevel = lv;
                volMuted = mu;
            } else if (lv != volLevel || mu != volMuted) {
                volLevel = lv;
                volMuted = mu;
                hintText = volumeHint(lv, mu);
                hintUntil = nowElapsed + VOL_HINT_MS;
                userHidden = false;   // 用户刚动了音量：现在需要反馈
            }
        }
        // 2) 歌词当前行（进度由 MediaBridge 外推）。
        String newLyric = "";
        LyricsRepo.State ls = LyricsRepo.state();
        if (ls != null && ls.lines != null && !ls.lines.isEmpty()) {
            int idx = LyricsRepo.lineAt(ls.lines, MediaBridge.nowPosition());
            if (idx >= 0) newLyric = ls.lines.get(idx).s;
        }
        lyricLine = newLyric;
        // 3) 正文 = 音量提示（未过期）> 歌词；都空则整条退场，不占位。
        String next = pickBody(hintText, hintUntil, lyricLine, nowElapsed);
        if (!next.equals(body)) {
            body = next;
            userHidden = false;   // 内容变了：长按收起解除
            requestLayout();
        }
        if (body.length() == 0 || userHidden) {
            if (showing) dismiss();
            return;
        }
        if (!showing) {
            showing = true;
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            requestLayout();
        }
        invalidate();
    }

    /** 收起胶囊（长按 / 无内容 / 总开关关闭）；内容变化时 onTick 自动复活。 */
    public void dismiss() {
        showing = false;
        if (getVisibility() != GONE) setVisibility(GONE);
    }

    /**
     * 音量提示文案：静音优先；不只带总量，车上扫一眼就够。
     * 纯函数，装机自检直接断言输出。
     */
    public static String volumeHint(int level, boolean muted) {
        return muted ? "已静音" : "音量 " + Math.max(0, level);
    }

    /**
     * 正文选择：音量提示未过期时优先，否则用歌词；都空返回空串（整条收起）。
     * 抽成纯函数，是为了让自检能直接覆盖「过期即收起」这条边界。
     */
    public static String pickBody(String hint, long hintUntil, String lyric, long now) {
        if (hint != null && hint.length() > 0 && now < hintUntil) return hint;
        return lyric == null ? "" : lyric;
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        if (!showing) {
            setMeasuredDimension(0, 0);
            return;
        }
        Context c = getContext();
        int h = Math.max(Ui.dp(c, HEIGHT_DP), Math.round(pBody.getTextSize() * 1.55f));
        int parentW = MeasureSpec.getSize(wSpec);
        int avail = maxWidthPx > 0
                ? (parentW > 0 ? Math.min(maxWidthPx, parentW) : maxWidthPx)
                : (parentW > 0 ? parentW : Ui.dp(c, 420));
        float pad = Ui.dpf(c, 10);
        // m91：布局只剩 [pad][正文][pad]，不再给常驻音量图标留位。
        float textMax = Math.max(Ui.dpf(c, 40), avail - pad * 2f);
        bodyFit = Ui.ellipsize(pBody, body, textMax);
        int w = bodyFit.length() == 0 ? 0 : (int) Math.min(avail, pad * 2f + pBody.measureText(bodyFit));
        setMeasuredDimension(w <= 0 ? 0 : Math.max(w, Ui.dp(c, 36)), h);
    }

    @Override protected void onDraw(Canvas cv) {
        if (!showing || bodyFit.length() == 0) return;
        Context c = getContext();
        float w = getWidth(), h = getHeight();
        float r = h / 2f;
        rect.set(0f, 0f, w, h);
        pBg.setColor(Ui.alpha(Ui.CARD_HI, 0.96f));
        cv.drawRoundRect(rect, r, r, pBg);
        pEdge.setColor(Ui.alpha(Ui.TEXT, 0.16f));
        pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 0.8f)));
        cv.drawRoundRect(rect, r, r, pEdge);
        cv.drawText(bodyFit, Ui.dpf(c, 10), h / 2f - textOffset, pBody);
    }
}
"""


def patch_capsule():
    p = BASE + "ui/NotificationCapsule.java"
    load(p)
    save(p, CAPSULE)
    print("capsule rewritten")


def patch_pages():
    p = BASE + "settings/Pages.java"
    t = load(p)
    old = ("\"顶部小胶囊 m52 改为常驻显示：系统音量图标 + 音乐歌词当前行，"
           "通知文本移到「查看最近通知」；需先开启通知使用权\"")
    new = ("\"顶部小胶囊：常驻只显示音乐歌词当前行；音量加减时短暂显示当前档位，"
           "无内容自动隐藏；需先开启通知使用权\"")
    assert t.count(old) == 1, "Pages 文案未命中"
    save(p, t.replace(old, new))
    print("pages text updated")


def patch_sheet():
    p = BASE + "ui/NotificationSheet.java"
    t = load(p)
    old = "\"最新在前 · 最多 8 条 · 桌面胶囊只显示最新一条\""
    new = "\"最新在前 · 最多 8 条 · 桌面胶囊不再显示通知文本\""
    assert t.count(old) == 1, "Sheet 副标题未命中"
    save(p, t.replace(old, new))
    print("sheet subtitle updated")


def patch_selfcheck():
    p = BASE + "SelfCheckActivity.java"
    t = load(p)
    anchor = """        int pct = cn.wayecai.leghome.data.Prefs.capsuleTopPct(this);"""
    assert t.count(anchor) == 1, "SelfCheck 锚点未命中"

    add = """        String hint = cn.wayecai.leghome.ui.NotificationCapsule.volumeHint(12, false);
        String mute = cn.wayecai.leghome.ui.NotificationCapsule.volumeHint(5, true);
        ok("音量提示文案（档位 / 静音）", hint + " · " + mute,
                "音量 12".equals(hint) && "已静音".equals(mute), null);

        long tickNow = android.os.SystemClock.elapsedRealtime();
        String bHot = cn.wayecai.leghome.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow + 800L, "歌词行", tickNow);
        String bCold = cn.wayecai.leghome.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow - 1L, "歌词行", tickNow);
        String bEmpty = cn.wayecai.leghome.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow - 1L, "", tickNow);
        ok("音量提示优先于歌词、过期即收起",
                bHot + " / " + bCold + " / " + (bEmpty.length() == 0 ? "空" : bEmpty),
                "音量 12".equals(bHot) && "歌词行".equals(bCold) && bEmpty.length() == 0, null);

"""
    save(p, t.replace(anchor, add + anchor))
    print("selfcheck patched")


if __name__ == "__main__":
    patch_capsule()
    patch_pages()
    patch_sheet()
    patch_selfcheck()
    print("done")
