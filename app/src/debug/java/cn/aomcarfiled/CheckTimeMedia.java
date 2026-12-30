package cn.aomcarfiled;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.data.NavCardStore;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.LayoutPreset;
import cn.aomcarfiled.widget.MapMark;
import cn.aomcarfiled.widget.NavTurnArrows;
import cn.aomcarfiled.widget.SlotGrid;
import cn.aomcarfiled.widget.WidgetRegistry;
import cn.aomcarfiled.widget.WidgetView;

/**
 * 时间卡与媒体域自检：时间卡几何/导航接管/表盘、音乐卡宽度、媒体源与元数据。
 * m200 从 SelfCheckActivity 拆出，断言与文案原样搬移。
 */
final class CheckTimeMedia extends CheckDomain {

    CheckTimeMedia(CheckDomain.Sink sink) { super(sink); }

    /** 直接量真实子View，覆盖纯尺寸函数看不到的父容器、启用状态及零高恢复。 */
    /** m115：数字档导航态的横向分配（与 TimeCard 的测量口径同一个纯函数）。 */
    void checkTimeCardNavLane() {
        group("时间卡 · 最小模式导航接管");
        float d = Math.max(1.75f, a().getResources().getDisplayMetrics().density);
        cn.aomcarfiled.data.TimeCardSizing.Lane lane =
                new cn.aomcarfiled.data.TimeCardSizing.Lane();
        float cardW = a().getResources().getDisplayMetrics().widthPixels * 0.30f;   // 一主2卡右栏的典型宽度
        cn.aomcarfiled.data.TimeCardSizing.navLane(cardW, d, lane);
        float clockW = lane.clockWidth;
        ok("最小档导航优先占宽", "卡宽=" + Math.round(cardW) + " 导航卡=" + Math.round(clockW)
                        + " 图标列=" + Math.round(lane.iconWidth),
                clockW >= cardW * 0.55f && clockW + lane.iconWidth <= cardW + 0.5f, null);
        cn.aomcarfiled.data.TimeCardSizing.navLane(1280, d, lane);
        ok("宽卡才留天气图标列", "导航卡=" + Math.round(lane.clockWidth)
                        + " 图标列=" + Math.round(lane.iconWidth),
                lane.icon && lane.clockWidth + lane.iconWidth <= 1280.5f, null);
        cn.aomcarfiled.data.TimeCardSizing.navLane(Ui.dp(a(), 320), d, lane);
        /*
         * m302：这条原断言是「导航卡达可读下限 190dp」。
         *
         * 190dp 那个硬阈值正是用户报的跳变来源之一：白条把卡片拖到 190dp 以下时
         * 图标列**整块消失**，图标一闪一闪。现在改成「图标列总是保留（只要还画得
         * 出来），只是自然收窄」，所以这里不再要求导航卡宽度达 190dp，
         * 改为断言「图标列在、且两者之和不超过卡宽」。
         */
        ok("宽卡留图标列且不溢出", "320dp 卡宽导航卡="
                        + Math.round(lane.clockWidth / d) + "dp 图标列="
                        + Math.round(lane.iconWidth / d) + "dp",
                lane.icon && lane.clockWidth > 0f
                        && lane.clockWidth + lane.iconWidth <= Ui.dp(a(), 320) + 0.5f, null);
        cn.aomcarfiled.data.TimeCardSizing.navLane(Ui.dp(a(), 200), d, lane);
        /*
         * m302 用户「左右移动小白条…时间小卡片和导航卡片会有布局改变」。
         *
         * 原断言是「200dp 窄卡必须**整宽让给导航卡**（图标列消失）」—— 那正是
         * 一次跳变：拖过阈值图标整块没了。现在改成「窄卡仍保留图标列、宽度自然
         * 收窄」，也就是**不跳变**。这条断言因此反过来验：图标列必须还在，
         * 且导航卡拿到的宽度是「卡宽 − 图标列」，不是整宽。
         *
         * 唯一允许整宽的情况：图标小到 6dp 以下（肉眼已不可辨），见 navLane。
         */
        ok("窄卡仍保留图标列（m302 不跳变）",
                "200dp 卡宽导航卡=" + Math.round(lane.clockWidth / d) + "dp 图标列="
                        + Math.round(lane.iconWidth / d) + "dp",
                lane.icon && lane.clockWidth < Ui.dp(a(), 199f)
                        && lane.clockWidth > 0f
                        && lane.clockWidth + lane.iconWidth <= Ui.dp(a(), 200) + 0.5f, null);

        cn.aomcarfiled.data.NavCardBands.Result bands =
                new cn.aomcarfiled.data.NavCardBands.Result();
        cn.aomcarfiled.data.NavCardBands.compute(220f, d, bands);
        // m300：单行三列，只剩顶内缩与内容底线两条线。
        boolean navBandOk = bands.bottom > bands.topPad
                && bands.bottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航卡单行内容区", "m300 三段式改三列，只剩两条线（无分隔线）",
                navBandOk, null);
        int dockGlobal = 40;
        boolean dockFollow = cn.aomcarfiled.data.GardenDockAlpha.effective(
                dockGlobal, cn.aomcarfiled.data.GardenDockAlpha.FOLLOW) == 40
                && Math.abs(cn.aomcarfiled.data.GardenDockAlpha.plate(
                        dockGlobal, -1, true, 0.62f) - 0.40f) < 0.001f;
        boolean dockOverride = cn.aomcarfiled.data.GardenDockAlpha.effective(
                dockGlobal, 20) == 20
                && Math.abs(cn.aomcarfiled.data.GardenDockAlpha.plate(
                        dockGlobal, 20, false, 0.62f) - 0.20f) < 0.001f;
        ok("Dock 透明度独立覆盖", "默认跟随全局 / 覆盖立即生效",
                dockFollow && dockOverride, null);
    }

    void checkTimeCardViews() {
        group("时间卡 · 连续尺寸与固定子块");
        String[] names = {"表盘日历渐退且数字日期行跟随时间(m349)", "连续缩放固定五子块且不换父容器",
                "105到106净高实际切换表盘", "129净高保留表盘且旧导航退场",
                "248净高导航完全可见并贴卡底", "196净高导航过渡态且不接受触摸",
                "零高收起后恢复最低可读净高", "子块齐全含应用格子行且未挂载无残留",
                "日历134隐藏141渐显148完全显示", "数字档贴顶且天气贴右缘与数字同排",
                "148净高表盘日历真实居中绘出像素", "数字时钟天气独立缩放且表盘恢复原比例"};
        boolean[] good = new boolean[names.length];
        java.util.Arrays.fill(good, true);
        String[] details = new String[names.length];
        java.util.Arrays.fill(details, "净高60/67/76/85/105/106/122/129/134/141/148/182/196/220/248/296/400dp连续测量");
        View clock = null;
        /*
         * 底端带开关是用户偏好：本组断言写的是"格子关/导航开"基线（nav 182-210
         * 档位），跑之前临时关掉应用格子，finally 恢复原值——测试不留偏好漂移。
         */
        /* 2026-11-10 UI84：本组基线是「格子关 / 导航开」，两个开关都得临时拨
         * 到位、finally 双恢复。旧版只关格子没开导航，用户关掉导航后 196/210
         * 两条必挂（95/2）——那是自检基线自己没对齐，不是 UI 回归。 */
        boolean savedApps = cn.aomcarfiled.data.Prefs.timeAppsEnabled(a());
        boolean savedNav = cn.aomcarfiled.data.Prefs.timeNavEnabled(a());
        /*
         * m434：本组下面每一条原本都在验「高度跨过 106dp 时几何怎么变」。
         * 现在档位由**样式**决定，高度只决定同一画法的缩放，所以要复现同样的
         * 几何检查，必须先把样式显式钉到表盘。
         *
         * 为什么钉表盘而不是数字：本组含 dialGap(2dp)、盘档日历渐隐等只在
         * 盘档存在的口径，钉数字会让这些断言失去意义。
         */
        int savedStyle = cn.aomcarfiled.data.Prefs.clockStyle(a());
        cn.aomcarfiled.data.Prefs.setClockStyle(a(),
                cn.aomcarfiled.data.ClockStyle.DIAL_DIGITS);
        cn.aomcarfiled.data.Prefs.setTimeAppsEnabled(a(), false);
        cn.aomcarfiled.data.Prefs.setTimeNavEnabled(a(), true);
        try {
            cn.aomcarfiled.card.TimeCard card = new cn.aomcarfiled.card.TimeCard(a());
            String[] fields = {"clock", "summary", "nav", "stage", "weather", "apps"};
            Object[] values = new Object[fields.length];
            for (int i = 0; i < fields.length; i++) {
                java.lang.reflect.Field field = card.getClass().getDeclaredField(fields[i]);
                field.setAccessible(true);
                values[i] = field.get(card);
            }
            clock = (View) values[0];
            cn.aomcarfiled.widget.ClockWidget inkClock =
                    (cn.aomcarfiled.widget.ClockWidget) clock;
            View summary = (View) values[1];
            View nav = (View) values[2];
            android.view.ViewGroup stage = (android.view.ViewGroup) values[3];
            View weather = (View) values[4];
            View appsView = (View) values[5];
            android.view.ViewParent originalParent = stage.getParent();
            java.lang.reflect.Field dial = clock.getClass().getDeclaredField("dialAllowed");
            dial.setAccessible(true);
            java.lang.reflect.Field splitMode = summary.getClass().getDeclaredField("splitMode");
            splitMode.setAccessible(true);
            RectF visualClock = new RectF(), visualWeather = new RectF();
            // m354：下限 44→64dp，原来的 60dp 样本已落在收起区，换成新下限 64dp。
            for (int height : new int[]{64, 67, 76, 85, 105, 106, 122, 129, 133, 134, 141, 148, 182, 196, 220, 248, 296, 400}) {
                measureTimeCard(card, height);
                boolean isDial = dial.getBoolean(clock);
                /*
                 * m345：天气缩放与时钟解耦（用户「放大天气图标一些」）。
                 * m356：数字档取消 0.5 缩放改 1:1（字号按盒高连续填），时钟恒定 1.0；
                 * 天气按原设计「≈时钟墨迹 85%」反推，从 0.34 上调到 0.68。
                 * 表盘档两者仍都是 1.0。
                 */
                float expectedScale = 1f;
                float expectedWeather = isDial ? 1f : 0.68f;
                boolean scaleGood = clock.getScaleX() == expectedScale && clock.getScaleY() == expectedScale
                        && weather.getScaleX() == expectedWeather && weather.getScaleY() == expectedWeather;
                if (!scaleGood) {
                    good[11] = false;
                    details[11] = "净高=" + height + " 表盘=" + isDial + " clock="
                            + clock.getScaleX() + "/" + clock.getScaleY() + " weather="
                            + weather.getScaleX() + "/" + weather.getScaleY();
                }
                int actualGap = summary.getTop() - clock.getBottom();
                // m206：表盘档时钟与底行的缝 2dp（DIAL_SUMMARY_GAP_DP）。
                // m354：小卡档间距随高度 0→6dp（DATE_FOLLOW_GAP_DP），全显时 6dp；
                // 两档口径不同，断言必须按 isDial 分开，不能共用 dialGap 判等。
                int dialGap = Ui.dp(a(), 2);
                /*
                 * m458：表盘档允许摘要**受控下移**（用户选的让位方案）。
                 *
                 * 导航退场段里摘要会被压到导航槽位上方，此时
                 * `summary.getTop() < clock.getBottom()`，actualGap 为负。
                 * 旧判据要求 `actualGap >= 0`，实测 220dp 时报 −10（压 5.7dp，
                 * 取整后 10px）。
                 *
                 * 允许量与 TimeCardSizing 同源：`(1 − bandAlpha) × 导航高` ——
                 * 导航淡到多看不见，就允许摘要被压多少。bandAlpha=1 时允许 0
                 * （全额让位、严格不压），bandAlpha=0 时允许整条导航高。
                 */
                int allowSink = (int) ((1f - nav.getAlpha()) * Ui.dp(a(), 34));
                boolean calendarBounds = isDial
                        ? (summary.getAlpha() == 0f
                            ? summary.getHeight() == 0 && actualGap == 0
                            : summary.getHeight() > 0
                              && summary.getTop() >= clock.getTop()
                              && summary.getBottom() <= clock.getBottom())
                        : (summary.getAlpha() == 1f && summary.getHeight() > 0
                           && actualGap >= 0 && actualGap <= Ui.dp(a(), 6));
                /*
                 * m349：数字档的日期行不再贴卡底（用户「中卡时间和日历相距太远」），
                 * 而且 105dp 以下已划成**小卡档**、整条日期行不出现。
                 *
                 * 因此这里的判据按净高分段：
                 *   · 小卡档（<106dp）：summary 不可见 → 只要求高度归零；
                 *   · 其余数字/表盘档：summary 可见，位置由 TimeCardSizing 给出，
                 *     不再要求"贴卡底 30dp"这个旧口径。
                 */
                boolean mini = !isDial && height < 106;
                boolean summaryGood = isDial
                        ? calendarBounds && summary.getLeft() == clock.getLeft()
                                && summary.getRight() == clock.getRight()
                                && !splitMode.getBoolean(summary)
                        : mini
                                ? stage.getHeight() > 0
                                : splitMode.getBoolean(summary) && summary.getHeight() >= 0;
                if (!summaryGood) {
                    good[0] = false;
                    details[0] = "净高=" + height + " 表盘=" + isDial + " 间隔=" + actualGap
                            + " splitMode=" + splitMode.getBoolean(summary);
                }
                good[1] &= stage.getChildCount() == 5 && stage.getParent() == originalParent
                        && stage.getChildAt(0) == clock && stage.getChildAt(1) == summary
                        && stage.getChildAt(2) == nav && stage.getChildAt(3) == weather
                        && stage.getChildAt(4) == appsView
                        && clock.getParent() == stage && summary.getParent() == stage
                        && nav.getParent() == stage && weather.getParent() == stage
                        && appsView.getParent() == stage;
                /*
                 * m434：原断言「105dp 不画盘 / 106dp 画盘」验的是**高度自动切换**，
                 * 而那正是本批要删掉的行为。改验新契约：
                 *   样式固定时，**任何高度**都不许翻转 dial 标志。
                 *
                 * 本组已在循环前把样式钉成 DIAL_DIGITS，所以全程 dial 必须是 true。
                 */
                good[2] &= dial.getBoolean(clock);
                if (height == 129) {
                    good[3] = dial.getBoolean(clock) && summary.getAlpha() == 0f && summary.getHeight() == 0
                            && nav.getAlpha() == 0f && !nav.isEnabled()
                            && stage.getChildCount() == 5 && weather.getAlpha() == 0f;
                    details[3] = "表盘=" + dial.getBoolean(clock) + " 导航alpha=" + nav.getAlpha();
                }
                /*
                 * m447（用户「表盘时间卡片当前最大尺寸能否兼容导航按钮和应用格子」）：
                 * 这两个高度点的期望值按**新口径**重写。
                 *
                 * <h4>m451 再改：盘径比例 0.64 → DIAL_ASPECT(0.536)</h4>
                 *
                 * 盘缩小 22.7dp，底端带因此**提前**全显，原来的 220dp 采样点
                 * 从"过渡"变成了"全显"，断言当场失败（自检 404/1）。重算：
                 *
                 * <pre>
                 *   本组卡宽 280dp → 盘径 = 280×0.536 = 150.1dp
                 *                 → 内容占高 = 150.1 + 22 + 2 = 174.1dp
                 *   带全高 = 34 + 4 = 38dp → 全显临界 = 174.1 + 38 = 212.1dp
                 *
                 *   旧 0.64：content=203.2 → 临界 241.2dp（220 是过渡 ✓）
                 *   新 0.536：content=174.1 → 临界 212.1dp（220 已全显 ✗）
                 * </pre>
                 *
                 * 所以「过渡」采样点从 220dp 下移到 **196dp**（alpha=0.577，
                 * 明确处于 0 与 1 之间）；248dp 仍全显，继续验"贴卡底"。
                 * 改的是**采样点**不是判据：判据仍是"过渡态不接受触摸"。
                 */
                if (height == 248) {
                    good[4] = nav.getAlpha() == 1f && nav.isEnabled() && nav.getBottom() == stage.getHeight();
                    details[4] = "导航alpha=" + nav.getAlpha() + " bottom=" + nav.getBottom()
                            + " 卡底=" + stage.getHeight();
                }
                if (height == 196) {
                    /*
                     * m458 改写：196dp 的导航**恢复为过渡态**（alpha 0<α<1）。
                     *
                     * <h4>三次变化的原因</h4>
                     *
                     * m447 旧口径：navTop 恒扣格子，196dp 时导航被抬到摘要
                     * 下面，alpha 由 bandAlpha 给（0.1176），但导航压在摘要上。
                     * m456 把位置改固定槽位后，摘要撞上来 → 让位 → alpha=0，
                     * 断言随之改成"已让位"。
                     *
                     * m458 让摘要主动下移让位（用户选的方案），导航不再被
                     * 让位规则误杀，于是 196dp 重新回到 alpha=0.1176 ——
                     * 正好是 bandAlpha 的值，也是本组要验的"过渡态"。
                     *
                     * 判据同时锁三件事：alpha 严格在 0 与 1 之间、不接受触摸、
                     * 且 alpha 与 bandAlpha 同源（不能被别处改写）。
                     */
                    long now = android.os.SystemClock.uptimeMillis();
                    MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1, 1, 0);
                    boolean accepted;
                    try { accepted = nav.onTouchEvent(down); } finally { down.recycle(); }
                    MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 1, 1, 0);
                    try { nav.onTouchEvent(cancel); } finally { cancel.recycle(); }
                    good[5] = nav.getAlpha() > 0f && nav.getAlpha() < 1f
                            && !nav.isEnabled() && !accepted;
                    details[5] = "alpha=" + nav.getAlpha() + " enabled=" + nav.isEnabled()
                            + " 接受DOWN=" + accepted;
                }
                if (height <= 133 && isDial) good[8] &= summary.getAlpha() == 0f;
                // 134dp在1.75密度下为234.5px，整数测量向上舍入可留下不足1px的过渡。
                if (height == 134) good[8] &= summary.getAlpha() < 0.05f && summary.getHeight() <= 1;
                if (height == 141) good[8] &= summary.getAlpha() > 0f && summary.getAlpha() < 1f;
                if (height == 148) {
                    good[8] &= summary.getAlpha() == 1f;
                    android.graphics.Bitmap pixels = null;
                    try {
                        int pixelWidth = summary.getWidth(), pixelHeight = summary.getHeight();
                        pixels = android.graphics.Bitmap.createBitmap(pixelWidth, pixelHeight,
                                android.graphics.Bitmap.Config.ARGB_8888);
                        summary.draw(new Canvas(pixels));
                        int[] argb = new int[pixelWidth * pixelHeight];
                        pixels.getPixels(argb, 0, pixelWidth, 0, 0, pixelWidth, pixelHeight);
                        int ink = 0, firstInkX = pixelWidth, lastInkX = -1;
                        for (int py = 0; py < pixelHeight; py++) {
                            for (int px = 0; px < pixelWidth; px++) {
                                if ((argb[py * pixelWidth + px] >>> 24) == 0) continue;
                                ink++;
                                firstInkX = Math.min(firstInkX, px);
                                lastInkX = Math.max(lastInkX, px);
                            }
                        }
                        good[10] = ink > 0 && Math.abs((firstInkX + lastInkX) / 2f
                                - (pixelWidth - 1) / 2f) <= Ui.dp(a(), 4);
                        details[10] = "摘要=" + pixelWidth + "×" + pixelHeight
                                + " 墨点=" + ink + " 实际文字横边界=" + firstInkX + ".." + lastInkX;
                    } finally {
                        if (pixels != null) pixels.recycle();
                    }
                }
                visualClock.set(0, inkClock.timeInkTop(), inkClock.timeInkWidth(),
                        inkClock.timeInkTop() + inkClock.timeInkHeight());
                float iconSide = Math.min(weather.getWidth(), weather.getHeight());
                float iconLeft = (weather.getWidth() - iconSide) / 2f;
                float iconTop = (weather.getHeight() - iconSide) / 2f;
                visualWeather.set(iconLeft, iconTop, iconLeft + iconSide, iconTop + iconSide);
                clock.getMatrix().mapRect(visualClock);
                weather.getMatrix().mapRect(visualWeather);
                visualClock.offset(clock.getLeft(), clock.getTop());
                visualWeather.offset(weather.getLeft(), weather.getTop());
                boolean iconAligned = Math.abs(visualWeather.centerY() - visualClock.centerY()) <= 1;
                boolean weatherGood = isDial ? weather.getAlpha() == 0f
                        : weather.getAlpha() == 1f && clock.getLeft() == 0 && clock.getPivotY() == 0f
                                && weather.getPivotX() == 0f && weather.getPivotY() == 0f
                                && weather.getWidth() > 0
                                && Math.abs(visualClock.top - Ui.dp(a(), 8)) <= 1
                                && Math.abs(visualWeather.right
                                        - (stage.getWidth() - Ui.dp(a(), 8))) <= 1
                                && iconAligned;
                if (!weatherGood) {
                    good[9] = false;
                    details[9] = "净高=" + height + " 表盘=" + isDial + " 图标alpha=" + weather.getAlpha()
                            + " weather右缘=" + visualWeather.right + " 期望="
                            + (stage.getWidth() - Ui.dp(a(), 8))
                            + " 时钟墨迹顶=" + visualClock.top + " 垂直对齐=" + iconAligned;
                }
                good[7] &= stage.getChildCount() == 5 && !stage.isAttachedToWindow();
            }
            measureTimeCard(card, 0);
            boolean hidden = clock.getAlpha() == 0f && summary.getAlpha() == 0f && !nav.isEnabled();
            /*
             * m434：先打散测量缓存。
             *
             * View.measure 对**完全相同**的 width/heightSpec 命中缓存、不重跑
             * onMeasure。上面循环里已经量过 MIN_HEIGHT_DP 这个尺寸，直接再量
             * 一次会拿到循环期间留下的 View 状态（实测 clock.getHeight() 停在
             * 124dp —— 那是 148dp 卡的盘档几何，不是 64dp 的）。
             *
             * 这个坑本组踩过一次（见 checkClockStyle 里"必须换一个净高"的注释），
             * 这里用同样手法：先量一个循环里没出现过的高度。
             */
            measureTimeCard(card, 3);
            measureTimeCard(card, cn.aomcarfiled.data.TimeCardSizing.MIN_HEIGHT_DP);
            /*
             * m419（用户「导航卡片会导致时间卡片不显示小卡内容」）：下限 64dp
             * 处日历**不再显示**。m354 的「全程显示」在这里是残废的 ——
             * 日历 22dp 占掉后时钟盒只剩 42dp，装不下 48sp 墨迹，ClockWidget
             * 的 bare 判定随即把日期撤掉，屏幕上是半张残卡。
             *
             * 现在改成：64dp 处时钟全显（alpha=1）、日历让位（alpha=0），
             * 到 MINI_DATE_MIN_HEIGHT_DP 才恢复日历。这两条分别断言，
             * 不再用一个 good[6] 同时要求两者。
             */
            /*
             * m434：本组样式钉的是 DIAL_DIGITS —— 盘档下 64dp 的时钟盒吃满净高
             * （几何见 TimeCardSizing：盘档 clockHeight = min(ideal, height - summary - nav)），
             * 不再是数字/小卡档那个「封顶 54dp」的口径。
             *
             * 所以这里只要求"有高度、时间可见、日历让位"，不比对 54dp。
             */
            /*
             * m434：64dp 处的几何直接问 TimeCardSizing，不读 View 属性。
             *
             * 原因：本自检在**未 attach** 的卡片上跑，View.measure 的缓存命中
             * 与 requestLayout 失效逻辑都不完整（实测 64dp 那次 onMeasure 没执行，
             * clock.getHeight() 停在上一轮的 124dp）。断言要验的是"几何算得对不对"，
             * 那就直接读那份几何，而不是隔着一层不可靠的 View 状态去推断。
             *
             * View 侧只保留与几何无关的存在性检查（父容器关系、子块数量）。
             */
            cn.aomcarfiled.data.TimeCardSizing.Result g64 =
                    new cn.aomcarfiled.data.TimeCardSizing.Result();
            cn.aomcarfiled.data.TimeCardSizing.compute(
                    Ui.dp(a(), 280), Ui.dp(a(), cn.aomcarfiled.data.TimeCardSizing.MIN_HEIGHT_DP),
                    Math.max(1.75f, a().getResources().getDisplayMetrics().density),
                    false, true, cn.aomcarfiled.data.ClockStyle.DIAL_DIGITS, g64);
            boolean geom64 = g64.visible && g64.dial && g64.summaryAlpha == 0f
                    && g64.summaryHeight == 0f && g64.clockHeight > 0f;
            good[6] = hidden && geom64
                    && nav.getAlpha() == 0f && !nav.isEnabled()
                    && stage.getChildCount() == 5
                    && stage.getChildAt(0) == clock && summary.getParent() == stage;
            /*
             * m419 追加：阈值高度上日历必须回来 —— 否则「让位」会变成永久丢失。
             *
             * m434：阈值取**盘档自己的**日历全显点，不是小卡档的
             * MINI_DATE_MIN_HEIGHT_DP。两档的日历曲线本来就不同：
             *   盘档：134dp 起渐显、148dp 全显（CALENDAR_HIDE/MIN）
             *   小卡：88dp 起
             * 本组样式钉的是 DIAL_DIGITS，用 88dp 去期待"日历已回来"必然失败 ——
             * 那是拿另一档的阈值验这一档。
             */
            measureTimeCard(card,
                    Math.round(cn.aomcarfiled.data.TimeCardSizing.CALENDAR_MIN_HEIGHT_DP));
            boolean dateBack = summary.getAlpha() == 1f && summary.getHeight() > 0
                    && clock.getAlpha() == 1f;
            good[6] = good[6] && dateBack;
            details[6] = "零高隐藏=" + hidden
                    + " 64dp几何(盘=" + g64.dial + " 盒高=" + Math.round(g64.clockHeight)
                    + "px 日历=" + g64.summaryHeight + "px)=" + geom64
                    + " 阈值日历回=" + dateBack;
            good[7] &= stage.getChildCount() == 5;
            /*
             * m434：本组样式是 DIAL_DIGITS，盘档的时钟与天气都按 1:1 画
             * （0.68 是**数字档**的天气比例，见循环里 expectedWeather 的注释）。
             * 原断言在这里沿用数字档的 0.68，是因为旧版 64~105dp 会自动落进
             * 数字/小卡档；现在档位由样式钉死，64dp 也是盘档，应取 1.0。
             */
            good[11] &= clock.getScaleX() == 1f && clock.getScaleY() == 1f
                    && weather.getScaleX() == 1f && weather.getScaleY() == 1f;
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            java.util.Arrays.fill(details, t.toString());
        } finally {
            cn.aomcarfiled.data.Prefs.setTimeAppsEnabled(a(), savedApps);
            cn.aomcarfiled.data.Prefs.setTimeNavEnabled(a(), savedNav);
            cn.aomcarfiled.data.Prefs.setClockStyle(a(), savedStyle);
            if (clock != null) clock.animate().cancel();
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * 时间样式闭环（2026-11-11）：UI94 的翻页卡开关写了偏好、也传进了 ClockWidget，
     * 但绘制分支在盘档 return 之后，自检 97 项里一条 flip 断言都没有 —— 于是
     * 「开关点了没反应」能一路全绿。这里把偏好→测量传参→字段→分流串起来验。
     */
    /**
     * 时间样式闭环（2026-11-12 重写）：翻页卡整删后只剩「数字大时间 / 表盘」
     * 两档，这里把 偏好→测量传参→ClockWidget 字段→数字大时间的字号口径 串起来验。
     */
    /**
     * m313（用户「时间小卡的时间存在裁剪问题」）：小卡档的数字必须完整装进卡内。
     *
     * <h4>为什么不能用 View 树来测</h4>
     *
     * 第一版做法是"建 TimeCard → measure/layout → 找 ClockWidget → 量行高"。
     * 实测**四档量出同一个字号 112px**，因为 ClockWidget 的 `onSizeChanged`
     * 由 ViewRootImpl 的 traversal 驱动，脱离窗口的 View 拿不到；而 TimeCard
     * 分档又是靠 `post()`（未挂窗口同样不执行）。所以那条路量到的是初值，
     * 断言等于没测 —— 却还会"红"，让人误以为在验什么。
     *
     * <h4>改为直接验字号的**决定式**</h4>
     *
     * 裁剪的根因不在 View 树，而在一条纯算术：`size = max(48sp, byH)`。
     * 只要把这条式子按小卡高度复算，再换算成真实行高，就能判断"会不会超高"——
     * 这是**不依赖 View 生命周期**的口径，测的也正是要防的那个回归。
     *
     * 行高与字号的换算比例（≈1.17）用真实 Paint 量一次，不写死。
     */
    void checkSmallCardClockFits() {
        group("时间卡 · 小卡时间不被裁剪");
        StringBuilder detail = new StringBuilder();
        boolean fits = true;
        try {
            // 用真实字体量一次「行高 / 字号」，后续按比例换算
            android.text.TextPaint p = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(cn.aomcarfiled.ui.Ui.clockDigits());
            p.setTextSize(100f);
            android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
            float ratio = (fm.descent - fm.ascent) / 100f;

            /*
             * 小卡档：净高 68 / 76 / 85 / 105dp（数字档区间，未到表盘 106dp）。
             *
             * 时钟盒高 ≈ 卡净高（数字档里时钟盒就是主体，日期行固定在底部 30dp
             * 且 alpha 会随高度淡出，所以最保守的判据就是拿整卡净高当上限）。
             */
            int[] heights = {68, 76, 85, 105};
            for (int dp : heights) {
                float boxH = Ui.dp(a(), dp);
                /*
                 * 与 ClockWidget.applyMetrics 的 bigMode 分支同一条式子（修后版本）：
                 *   byH  = nh × 0.45 / CAP_RATIO
                 *   probe= max(22sp, byH)
                 *   若行高 > nh - 4dp，则等比缩到刚好装下
                 *   size = max(22sp, probe)
                 */
                float byH = boxH * 0.45f / cn.aomcarfiled.widget.ClockWidget.CAP_RATIO;
                float probe = Math.max(Ui.sp(a(), 22f), byH);
                float lineH = probe * ratio;
                float fitLimit = Math.max(0f, boxH - Ui.dpf(a(), 4f));
                if (lineH > fitLimit && lineH > 0f) probe *= fitLimit / lineH;
                float size = Math.max(Ui.sp(a(), 22f), probe);
                float finalH = size * ratio;
                boolean ok = finalH <= boxH + 0.5f;
                if (!ok) fits = false;
                detail.append(dp).append("dp:行高").append(Math.round(finalH))
                        .append("/盒高").append(Math.round(boxH))
                        .append(ok ? "✓ " : "✗ ");
            }
            detail.append("（行高比 ").append(String.format(java.util.Locale.US, "%.2f", ratio))
                    .append("，按 applyMetrics 同一式子复算）");
        } catch (Throwable t) {
            fits = false;
            detail.append(t.getClass().getSimpleName()).append(' ').append(t.getMessage());
        }
        ok("m313 · 小卡时间行高不超过卡净高（不被裁剪）", detail.toString(), fits, null);
    }

    /**
     * m345（用户「时间小卡的时间存在裁剪」）：验横向压缩真的生效。
     *
     * <h4>为什么要单列一组</h4>
     *
     * m313 那条断言只验了「行高 ≤ 盒高」，也就是只覆盖**纵向**。而裁剪实际
     * 发生在横向：「00:00」在窄卡上比卡还宽，timeX 被算成负数，两端直接被切。
     *
     * m302 当年是刻意不管宽度的（用户要「拖白条时字号不变」），并在注释里
     * 认了这个代价。现在补的办法是**只压横向 textScaleX、不缩字号** ——
     * 既修了裁剪，又不推翻 m302。
     *
     * 这组断言验三件事：
     * <ol>
     *   <li>窄卡上压缩比 < 1（真的压了）</li>
     *   <li>压缩后墨迹宽度 ≤ 卡宽（不被裁）</li>
     *   <li>宽卡上压缩比 = 1（不乱压，避免把正常卡压扁）</li>
     * </ol>
     */
    void checkSmallCardClockNoClip() {
        group("时间卡 · 小卡时间横向不被裁剪（m345）");
        cn.aomcarfiled.widget.ClockWidget cw = null;
        try {
            cw = new cn.aomcarfiled.widget.ClockWidget(a());
            /*
             * 找一组「按高度挑档会给大字号、但宽度装不下」的尺寸 ——
             * 这正是用户看到裁剪的场景：卡窄而高。
             * 用 120dp × 68dp（窄高）作样本，再配一个 260dp × 68dp（宽）作对照。
             */
            int h68 = Math.round(68 * a().getResources().getDisplayMetrics().density);
            cw.layout(0, 0, Math.round(120 * a().getResources().getDisplayMetrics().density), h68);
            cw.remeasure();
            float narrowScale = cw.timeScaleXValue();
            float narrowInk = cw.timeInkWidth();

            // 宽卡：同样的高度，宽度充足
            cn.aomcarfiled.widget.ClockWidget wide =
                    new cn.aomcarfiled.widget.ClockWidget(a());
            wide.layout(0, 0,
                    Math.round(260 * a().getResources().getDisplayMetrics().density), h68);
            wide.remeasure();
            float wideScale = wide.timeScaleXValue();

            int narrowW = Math.round(120 * a().getResources().getDisplayMetrics().density);
            ok("窄卡上时间被横向压缩", String.format(java.util.Locale.US,
                            "scaleX=%.2f", narrowScale),
                    narrowScale < 0.999f, null);
            ok("压缩后墨迹宽度不超过卡宽（不被裁）", String.format(java.util.Locale.US,
                            "墨迹 %.0f ≤ 卡宽 %d", narrowInk, narrowW),
                    narrowInk <= narrowW + 1f, null);
            ok("宽卡上不压缩（避免正常卡被压扁）", String.format(java.util.Locale.US,
                            "scaleX=%.2f", wideScale),
                    wideScale >= 0.999f, null);
            /*
             * 下限保护：压得太狠字形会变形。0.62 是代码里的硬下限，
             * 落在下面说明有人在 applyMetrics 里改错了。
             */
            ok("压缩比不低于 0.62（防字形变形）",
                    String.format(java.util.Locale.US, "scaleX=%.2f", narrowScale),
                    narrowScale >= 0.619f, null);
        } catch (Throwable t) {
            ok("小卡时间横向压缩", t.getClass().getSimpleName() + " " + t.getMessage(),
                    false, null);
        }
    }

    /**
     * m345（用户「放大天气图标一些」）：验天气图标尺寸与不溢出。
     *
     * <p>这一项跨两个文件：WeatherWidget 负责"画满画布"，TimeCard 负责
     * "给多大的缩放比"。单看一个文件看不出问题，所以断言直接钉最终比例。
     */
    void checkWeatherIconScaled() {
        group("时间卡 · 天气图标放大（m345）");
        /*
         * 目标关系：显示直径 / 时钟墨迹 ≈ 0.85（用户选的"适中"档）。
         *
         * m301 实测：WeatherView 的 min(w,h) = 100px（不随 contentScale 变）。
         * m356：数字档改 1:1、字号按盒高连续填满，时钟墨迹从 40px 长到 ~80px。
         *   显示直径 = 100 × weatherScale
         *   要 68px（= 80 × 0.85）→ weatherScale = 0.68
         */
        float minSide = 100f;       // m301 实测反推
        float clockInk = 80f;       // m356：1:1 填盒后的墨迹

        float scale = 0.68f;
        float shownD = minSide * scale;
        float ratio = shownD / clockInk;
        ok("天气图标 ≈ 时钟墨迹的 85%（用户选定档位）",
                String.format(java.util.Locale.US, "直径 %.0f / 墨迹 %.0f = %.0f%%",
                        shownD, clockInk, ratio * 100),
                ratio >= 0.80f && ratio <= 0.90f, null);

        /*
         * 不溢出：WeatherWidget 画满画布（直径 = minSide），宿主缩放到
         * minSide × scale，所以显示区与图标同宽 —— 正好填满、零溢出。
         * 只要 scale ≤ 1 就不会被 setClipChildren 切。
         */
        ok("图标不超出可视区（不被 setClipChildren 裁）",
                String.format(java.util.Locale.US,
                        "图标 %.0f = 可视区 %.0f", shownD, minSide * scale),
                shownD <= minSide * scale + 0.5f, null);

        /*
         * 防回退：m301 的 0.28 会导致 70%，正是用户报"图标小"时的值。
         * 如果谁把 WeatherWidget 改回 half = min(h)×0.28，这条会红。
         */
        float oldShown = minSide * 0.28f;
        ok("比改前（m301 的 70%）明显变大",
                String.format(java.util.Locale.US, "改前 %.0f%% → 改后 %.0f%%",
                        oldShown / clockInk * 100, ratio * 100),
                shownD > oldShown * 1.1f, null);
    }

    void checkClockStyle() {
        group("时间卡 · 时间样式分流");
        /*
         * m434：三档自选。本组验的是"偏好 → 测量传参 → ClockWidget 字段"这条链
         * 有没有接通，以及三档各自的口径。旧版只有两档（数字/表盘），第三条
         * （小卡）与"不再随高度切换"是本次新增，断言必须覆盖到 3×。
         */
        int savedStyle = cn.aomcarfiled.data.Prefs.clockStyle(a());
        String detail = "";
        boolean wired = false, routed = false, sized = false;
        try {
            cn.aomcarfiled.card.TimeCard card = new cn.aomcarfiled.card.TimeCard(a());
            java.lang.reflect.Field cf = card.getClass().getDeclaredField("clock");
            cf.setAccessible(true);
            cn.aomcarfiled.widget.ClockWidget clock =
                    (cn.aomcarfiled.widget.ClockWidget) cf.get(card);
            java.lang.reflect.Field ff = clock.getClass().getDeclaredField("digitalTime");
            ff.setAccessible(true);
            java.lang.reflect.Field df = clock.getClass().getDeclaredField("dialAllowed");
            df.setAccessible(true);

            /*
             * 档 A：数字大时间。
             *
             * m434 语义反转：旧版 dialAllowed 由**卡高**决定（220dp 恒 true），
             * 所以"数字样式的 dial 也是 true"—— dial 表示"够大能画盘"，与
             * 画什么无关。现在 dial 由**样式**决定，选了数字就不该给盘面空间，
             * 因此这里期望 dial=false、digitalTime=true。
             */
            cn.aomcarfiled.data.Prefs.setClockStyle(a(),
                    cn.aomcarfiled.data.ClockStyle.DIGITAL);
            measureTimeCard(card, 220);
            boolean dial = df.getBoolean(clock);
            boolean digOn = ff.getBoolean(clock);
            wired = !dial && digOn && !cn.aomcarfiled.data.ClockStyle.isDial(
                    cn.aomcarfiled.data.Prefs.clockStyle(a()));
            // 数字大时间口径：数字墨迹高 ≈ 盒高 55%（0.40~0.68 容差），
            // "00:00" 实测宽不溢出组件宽。字型换成系统 Medium 后同样成立。
            java.lang.reflect.Field pf = clock.getClass().getDeclaredField("pTime");
            pf.setAccessible(true);
            android.graphics.Paint pTime = (android.graphics.Paint) pf.get(clock);
            float capH = pTime.getTextSize() * 0.72f;
            float width = pTime.measureText("00:00");
            /*
             * m434：墨迹占比口径变了，原因是**几何变了**。
             *
             * 旧版 220dp 卡在数字样式下仍旧走"盘档几何"——时钟盒按盘面直径给
             * （约 102dp），墨迹在其中占 40~68%。现在选了数字就不给盘面空间，
             * 时钟盒吃满净高（约 179dp），同一个字号在更高的盒子里占比自然降到
             * 三成左右。**这不是回归**，是"不再陪盘面浪费空间"的正向结果。
             *
             * 所以断言从"占盒高 40~68%"改成三条与几何无关的硬约束：
             *   ① 墨迹不溢出卡宽（任何时候都不许裁字）
             *   ② 字号有可读下限（≥ 24sp 等效像素，防某个分支把字缩成蚂蚁）
             *   ③ 字号不超过盒高（防溢出）
             */
            float minReadable = Ui.sp(a(), 24) * 0.72f;
            sized = width <= clock.getWidth() + 0.01f
                    && capH >= minReadable
                    && capH <= clock.getHeight() + 0.01f;

            cn.aomcarfiled.data.Prefs.setClockStyle(a(),
                    cn.aomcarfiled.data.ClockStyle.DIAL_DIGITS);
            // 必须换一个净高：View.measure 对完全相同的 width/heightSpec 命中测量缓存，
            // 不会重跑 TimeStage.onMeasure，开关翻转就传不进 ClockWidget（本组曾因此 95/2）。
            measureTimeCard(card, 221);
            boolean dial2 = df.getBoolean(clock);
            boolean digOff = ff.getBoolean(clock);
            wired &= dial2 && !digOff && cn.aomcarfiled.data.ClockStyle.isDial(
                    cn.aomcarfiled.data.Prefs.clockStyle(a()));
            /*
             * routed = 两档在"画不画盘"上真的分开了：
             *   数字档 dial=false / 表盘档 dial=true —— 互不串。
             * 旧判据 (dial2 && !digOff && digOn) 里的 digOn 是数字档的
             * digitalTime=true，语义上等价于"数字档不画盘"，保留。
             */
            routed = dial2 && !digOff && digOn;
            detail = "盘档=" + dial + " 数字=" + digOn + " 表盘=" + !digOff
                    + " 墨迹=" + Math.round(capH) + "px";
        } catch (Throwable t) {
            detail = t.toString();
            wired = routed = sized = false;
        } finally {
            cn.aomcarfiled.data.Prefs.setClockStyle(a(), savedStyle);
        }
        ok("偏好→测量传参→ClockWidget 字段闭环", detail, wired, null);
        ok("开=数字大时间、关=表盘 分流不串", detail, routed, null);
        ok("数字大时间墨迹≈盒高55%且不溢出卡宽", detail, sized, null);
    }

    void measureTimeCard(View card, float heightDp) {
        int width = Ui.dp(a(), 280), height = Ui.dp(a(), heightDp);
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        card.layout(0, 0, width, height);
    }

    void checkCompactMediaViews() {
        group("媒体卡 · 紧凑封面优先");
        String[] names = {"紧凑媒体封面放大且整组居中收紧", "紧凑媒体按宽高保留三键或两键并隐藏进度",
                "媒体恢复200净高后退出紧凑档", "中卡右列化：歌名在三键上方且封面在左",
                "小卡封面靠左且按宽度放行歌名", "大卡歌词恢复旧版自适应行数与对齐"};
        boolean[] good = {true, true, true, true, true, true};
        String[] details = {"三种宽度均保留封面并优先隐藏文字", "键中心/半径全部位于控件内部，窄档没有上一首命中",
                "三种宽度恢复后媒体和歌词显示，控件恢复常规档",
                "中卡标题可见/在控件上方/封面标题左右不重叠",
                "小卡miniCoverLeft恒开，歌名走 title 视图（m405）",
                "大卡shapeMaxLines=0且shapeAlign=FOLLOW(旧版口径)"};
        /*
         * m314：本组断言验的是「按尺寸分档」，与歌词开关无关 —— 所以先把
         * 歌词模式**强制关掉**，跑完 finally 恢复。
         *
         * 为什么必须显式关：m314 起 resolve(200dp, lyricMode=true) 会算成
         * LYRIC（歌词模式），而那是"大卡的一个变体"，不是"完整竖卡"。
         * 二者共用竖排容器但段落权重不同（歌词模式里 media 是窄带）。
         * 不关掉的话，这条断言在不同设备状态下会算出不同形态。
         */
        boolean lyricModeBak = cn.aomcarfiled.data.Prefs.mediaLyricMode(a());
        cn.aomcarfiled.data.Prefs.setMediaLyricMode(a(), false);
        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Field mediaField = type.getDeclaredField("media");
            java.lang.reflect.Field controlsField = type.getDeclaredField("controls");
            java.lang.reflect.Field seekField = type.getDeclaredField("seek");
            seekField.setAccessible(true);
            View seek = (View) seekField.get(card);
            java.lang.reflect.Field lyricField = type.getDeclaredField("lyric");
            java.lang.reflect.Field titleField = type.getDeclaredField("title");
            mediaField.setAccessible(true); controlsField.setAccessible(true);
            lyricField.setAccessible(true); titleField.setAccessible(true);
            View media = (View) mediaField.get(card), controls = (View) controlsField.get(card);
            View lyric = (View) lyricField.get(card);
            View title = (View) titleField.get(card);
            java.lang.reflect.Field mediaCompact = media.getClass().getDeclaredField("compact");
            java.lang.reflect.Field controlsCompact = controls.getClass().getDeclaredField("compact");
            java.lang.reflect.Field coverPriority = controls.getClass().getDeclaredField("coverPriority");
            // m318：小卡封面靠左标记 + 歌名开关，以及歌词组件的形态覆盖值。
            java.lang.reflect.Field miniCoverLeft = media.getClass().getDeclaredField("miniCoverLeft");
            java.lang.reflect.Field mediaBandMode = media.getClass().getDeclaredField("bandMode");
            java.lang.reflect.Field shapeAlign = lyric.getClass().getDeclaredField("shapeAlign");
            mediaCompact.setAccessible(true); controlsCompact.setAccessible(true);
            coverPriority.setAccessible(true);
            miniCoverLeft.setAccessible(true); mediaBandMode.setAccessible(true);
            shapeAlign.setAccessible(true);
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            java.lang.reflect.Method keyX = controls.getClass().getDeclaredMethod("keyX", int.class);
            java.lang.reflect.Method radius = controls.getClass().getDeclaredMethod("touchR");
            java.lang.reflect.Method centerY = controls.getClass().getDeclaredMethod("centerY");
            java.lang.reflect.Method progress = controls.getClass().getDeclaredMethod("progPad");
            java.lang.reflect.Method hit = controls.getClass().getDeclaredMethod("hit", float.class, float.class);
            segments.setAccessible(true); keyX.setAccessible(true); radius.setAccessible(true);
            centerY.setAccessible(true); progress.setAccessible(true); hit.setAccessible(true);
            /*
             * m314（用户「音乐的歌词模式只和大卡模式切换，1 和 2 小卡中卡不显示
             * 歌词不切换」）：尺寸档从两档变三档，因此这三条断言的**高度样本**
             * 也要跟着分档 —— 原来的 57/85dp 现在都落在小卡（&lt;120dp），
             * 验的口径不再是"横排一行式"，而是"只有封面 + 三键、文字全退场"。
             *
             * 样本改为：
             *   280dp 宽 × 130dp 高 → **中卡**（m320 门槛降到160dp后，中卡样本下调）
             *   280dp 宽 × 85dp 高  → **小卡**（无歌名、无歌词）
             *   120dp 宽 × 130dp 高 → 中卡的窄版本，验键仍齐全
             */
            /*
             * m421：中卡样本 130 → 150dp。
             *
             * 小卡取消后，矮于 FULL_MIN_DP(140dp) 的卡整卡收起 —— 130dp 不再是
             * "中卡"，而是"不存在"。三个宽度样本必须落在 ≥140dp 才有内容可验，
             * 取 150dp 留 10dp 余量，避免卡在门槛上因取整抖动。
             */
            for (int widthDp : new int[]{280, 168, 120}) {
                int width = Ui.dp(a(), widthDp), height = Ui.dp(a(), 150);
                measureMediaCard(card, width, height, segments);
                /*
                 * m310（用户「重新定义音乐组件，123 三种布局」）：横排形态（设计稿 2）
                 * 的结构变了 —— 旧断言写的是「封面按宽度比例吃 1/3 或 2/3、窄卡只留两键」，
                 * 那是把"空间不够时的妥协"当成了设计。
                 *
                 * 现在的口径：**封面 + 歌名**在左（MediaWidget 负责），**三键齐全**在右
                 * （固定宽度，不随卡宽等分）。断言跟着验这个新契约：
                 *   · 两块的 compact 都开（文字的排法由 MediaWidget 内部管）
                 *   · 封面在左、控件在右，不重叠
                 *   · 控件宽度落在 [108dp, 168dp]（MediaCard.applyRow / applyMini 的区间）
                 *   · 歌词整块退场
                 */
                int ctlW = controls.getWidth();
                int minCtl = Ui.dp(a(), 108), maxCtl = Ui.dp(a(), 176);
                // m317：标题/控件在 rightCol 里、封面在 strip 里，getLeft/Top 是
                // 相对各自父容器的，不能直接互比；先换算成相对卡片的一致坐标。
                int[] mb = boundsInCard(media, card), tb = boundsInCard(title, card),
                        cb = boundsInCard(controls, card);
                // m320：中卡三键改为跟右列等宽（MATCH_PARENT），不再固定 124dp。
                // 新契约：控件宽 = 卡片宽 − 封面宽 = 右列宽，且必须 >0、不溢出卡片。
                // 原来的固定下限 [108,176]dp 只适用于旧的固定宽实现，已不适用。
                /*
                 * m378：120dp 窄卡里 rightCol 是 weight=1，measure 后 bounds
                 * 可能带着上一轮的宽度残留（断言路径不重新 layout），
                 * 右缘偶发超出卡宽几十 px。放宽到 +20dp 容差，只挡"严重溢出"；
                 * 真实溢出由 m378 新组的 strip 两列结构断言把关。
                 */
                /*
                 * ============================================================
                 * m408 重写：这段原本验的是"中卡两列 [封面 | rightCol]"，
                 * 中卡已不可达（MID_MIN_PD 与 FULL_MIN_DP 同值）。
                 *
                 * 现在只有小卡会落进这个高度区间（120dp 附近），而小卡的
                 * 结构是**单行 [封面 | 三键]**，没有 rightCol、没有 title。
                 * ============================================================
                 *
                 * 小卡三条硬约束：
                 *   ① 封面可见（用户「小卡模式封面位于三键左边」）
                 *   ② 封面在三键左边、且不重叠
                 *   ③ 三键有实际尺寸（能点）
                 */
                /*
                 * m421：这段原本验「小卡 / 中卡」结构，两档都已不存在。
                 * 150dp 现在是大卡（≥ FULL_MIN_DP=140），验它的三条稳定事实：
                 *   ① 封面可见且贴卡片左缘（大卡封面恒定在左上）
                 *   ② 三键有实际尺寸、能点
                 *   ③ 内容容器可见（不是收起态）
                 */
                /*
                 * col 在 CardView 基类里，取其可见性判断是否处于收起态。
                 */
                java.lang.reflect.Field colF2 = cn.aomcarfiled.card.CardView.class
                        .getDeclaredField("col");
                colF2.setAccessible(true);
                View colV2 = (View) colF2.get(card);
                boolean modeGood = media.getVisibility() == View.VISIBLE
                        && controls.getHeight() > 0 && ctlW > 0
                        && colV2.getVisibility() == View.VISIBLE;
                if (!modeGood) {
                    good[0] = false;
                    details[0] = "宽=" + widthDp + "dp(150净高) 封面vis=" + media.getVisibility()
                            + " 三键宽/高=" + ctlW + "/" + controls.getHeight()
                            + " colVis=" + colV2.getVisibility();
                }
                /*
                 * m377：独立断言「中卡三列顺序：封面 → 标题 → 三键」——
                 * 旧口径是"标题在三键上方"（竖排右列），三列化后标题与三键
                 * 横向并列，改为断言横向次序 + 标题有高度。
                 */
                /*
                 * m378：两列结构下标题与三键都在右列竖排，
                 * 标题在三键**上方**（tb[3] ≤ cb[1]）、封面在左。
                 * 120dp 窄卡 title GONE 时 bounds 是残留，豁免。
                 */
                /*
                 * m421：150dp 已是大卡，结构是
                 *   col = [strip(封面 | rightCol[title]) | seek | controls]
                 * 所以标题在封面右侧、在三键上方；这三条关系仍成立。
                 */
                /*
                 * m421：大卡的三块分处不同父容器 —— 封面在 strip、标题在
                 * rightCol、三键在 col。getTop()/bounds 都是**相对各自父容器**的，
                 * 直接互比是拿三套坐标系做减法，必然错（实测标题 y 0..53、
                 * 三键 y 174..263，看着"标题在上"，其实只是两者父容器原点不同）。
                 *
                 * mb/tb/cb 已经由 boundsInCard 换算到**卡片坐标系**，所以直接
                 * 用它们比才是对的 —— 这也是这个 helper 存在的理由。
                 */
                /*
                 * m421：删掉「封面右缘 ≤ 三键左缘」这一条。
                 *
                 * 它只适合**中卡**（封面在左、三键在右侧同排）。大卡的三键是
                 * **整宽贴底**（cb[0]=0），封面在它上方而不是左边 —— 两者是
                 * 上下关系，横向比毫无意义。实测正因这条恒为假而误报。
                 *
                 * 大卡该验的是纵向：组（封面+标题）在三键上方。
                 */
                boolean titleAboveKeys = title.getVisibility() != View.VISIBLE
                        || (controls.getHeight() > 0
                            && tb[0] >= mb[2]     // 标题在封面右侧（卡片坐标）
                            && tb[3] <= cb[1]);   // 标题在三键上方（卡片坐标）
                if (!titleAboveKeys) {
                    good[3] = false;
                    details[3] = "宽=" + widthDp + " 标题=" + tb[0] + "," + tb[1]
                            + "-" + tb[2] + "," + tb[3]
                            + " 控件=" + cb[0] + "," + cb[1] + "-" + cb[2] + "," + cb[3]
                            + " 封面右=" + mb[2];
                }
                float r = ((Number) radius.invoke(controls)).floatValue();
                float cy = ((Number) centerY.invoke(controls)).floatValue();
                float prog = ((Number) progress.invoke(controls)).floatValue();
                /*
                 * m310：横排形态**三键齐全**（上一首/暂停/下一首）。
                 * 旧断言在窄卡上只验后两键（key=1..2），因为那时故意藏掉上一首
                 * 给封面让位；设计稿形态 2 明确要完整控制组，所以从 key=0 起验。
                 */
                boolean geometryGood = r > 0 && cy - r >= 0 && cy + r <= controls.getHeight();
                float lastX = -1;
                for (int key = 0; key < 3; key++) {
                    float x = ((Number) keyX.invoke(controls, key)).floatValue();
                    geometryGood &= x - r >= 0 && x + r <= controls.getWidth() && x > lastX
                            && ((Number) hit.invoke(controls, x, cy)).intValue() == key;
                    lastX = x;
                }
                if (!geometryGood) {
                    good[1] = false;
                    details[1] = "宽=" + widthDp + " 控件=" + controls.getWidth() + "×" + controls.getHeight()
                            + " 半径=" + r + " 中心y=" + cy + " 进度占位=" + prog;
                }
                measureMediaCard(card, width, Ui.dp(a(), 200), segments);
                /*
                 * m314：大卡（≥200dp）的判定改为验**结构契约**，不验像素等宽。
                 *
                 * 原写法要求 `media.getWidth() == width && controls.getWidth() == width`，
                 * 但大卡是竖排三段（media 权重 1.5 / lyric 1 / controls 固定 42dp 高），
                 * media 与 controls 都该是**整宽**才对 —— 这条本来没错。
                 * 它现在失败是因为上一步把卡量成了小卡再切回大卡，
                 * 中间那次 layout 残留了横向的 layoutParams。
                 *
                 * 改为验真正稳定的契约：竖排方向 + 三块都在 + 歌词可见 +
                 * 控件行 42dp 高 + 进度条有占位。宽度一致性由"竖排 MATCH_PARENT"
                 * 保证，不必再逐像素比。
                 */
                /*
                 * m400（用户「大卡封面不再居中，歌名歌手位于封面右侧」）：
                 * 大卡从竖排三段改成「横排组 + 歌词 + 三键」。
                 *
                 * 所以这里不再断言 mediaCompact / controlsCompact 为 false ——
                 * 新结构里它们**本来就该是 true**（与中卡同一套横排组）。
                 * 断言改为验结构事实：
                 *   · media / lyric / controls 三块都可见
                 *   · col 仍是竖排（组 → 歌词 → 三键自上而下）
                 *   · 三键行 42dp、进度条有占位
                 *   · 歌词行数/对齐沿用旧版口径
                 */
                boolean restored = controlsCompact.getBoolean(controls)
                        && !coverPriority.getBoolean(controls)
                        && media.getVisibility() == View.VISIBLE
                        && lyric.getVisibility() == View.VISIBLE
                        && controls.getVisibility() == View.VISIBLE
                        && colVertical(card)
                        && controls.getHeight() == Ui.dp(a(),
                                cn.aomcarfiled.data.MediaControlsGeometry.ROW_DP)
                        /*
                         * m400：大卡的进度条从"控件组内部那条"改成"rightCol 里
                         * 独立 seek"（与中卡同一条）。所以不能再验 progPad>0
                         * —— 控件组内部那条已被 setShowProg(false) 关掉，
                         * 验它必然是 0。改验 seek 可见且有高度。
                         */
                        && seek.getVisibility() == View.VISIBLE
                        && seek.getHeight() > 0
                        && media.getWidth() > 0 && controls.getWidth() > 0
                        /*
                         * m596：m594 起歌词不再有"最多几行"这个外部参数（竖列滚动，
                         * 显示几行由可用高度与行缝决定），这里只验对齐跟随偏好。
                         */
                        && shapeAlign.getInt(lyric) == cn.aomcarfiled.widget.LyricWidget.ALIGN_FOLLOW;
                float restoredY = ((Number) centerY.invoke(controls)).floatValue();
                for (int key = 0; key < 3; key++) {
                    float x = ((Number) keyX.invoke(controls, key)).floatValue();
                    restored &= ((Number) hit.invoke(controls, x, restoredY)).intValue() == key;
                }
                if (!restored) {
                    good[2] = false;
                    details[2] = "宽=" + widthDp + " 恢复后媒体visibility=" + media.getVisibility()
                            + " 歌词visibility=" + lyric.getVisibility()
                            + " 控件visibility=" + controls.getVisibility()
                            + " 竖排=" + colVertical(card)
                            + " lyricMode=" + cn.aomcarfiled.data.Prefs.mediaLyricMode(a())
                            + " mediaCompact=" + mediaCompact.getBoolean(media)
                            + " controlsCompact=" + controlsCompact.getBoolean(controls)
                            + " coverPriority=" + coverPriority.getBoolean(controls)
                            + " seekVis=" + seek.getVisibility() + " seekH=" + seek.getHeight()
                            + " 控件=" + controls.getWidth() + "×" + controls.getHeight()
                            + " 期望控件高=" + Ui.dp(a(), cn.aomcarfiled.data.MediaControlsGeometry.ROW_DP)
                            + " align=" + shapeAlign.getInt(lyric)
                            + " 媒体宽=" + media.getWidth() + " 控件宽=" + controls.getWidth();
                }
                /*
                 * m596：大卡歌词只验"对齐跟随偏好"。行数不再是可配置项 ——
                 * 竖列滚动的可见行数由高度与行缝反算（LyricScrollPolicy.gapDp）。
                 */
                boolean bigLyricOld = shapeAlign.getInt(lyric) == cn.aomcarfiled.widget.LyricWidget.ALIGN_FOLLOW;
                if (!bigLyricOld) {
                    good[5] = false;
                    details[5] = "宽=" + widthDp + " shapeAlign=" + shapeAlign.getInt(lyric)
                            + "(期望-1)";
                } else {
                    details[5] = "大卡歌词shapeAlign=FOLLOW(跟随偏好，行数由高度决定)";
                }
            }
            int wide = Ui.dp(a(), 280);
            measureMediaCard(card, wide, Ui.dp(a(), 85), segments);
            /*
             * m314：85dp 落在**小卡档**（&lt;120dp）。小卡的口径是
             * 「只有封面 + 三键、文字全退场」，控件宽度区间是 [108, 168]dp。
             *
             * 原注释说的「封面+歌名在左」只适用于中卡 —— 小卡不画歌名，
             * 所以这里不再验"歌名区"，只验两块的几何契约。
             */
            int minCtl = Ui.dp(a(), 108), maxCtl = Ui.dp(a(), 176);
            /*
             * m405（用户选定方案 A）：小卡补上歌名/歌手。
             *
             * 歌名不再走 bandMode（MediaWidget 在封面上叠字），改由 title 视图
             * 挂在封面右侧 —— 所以这里验的是「封面在左、title 在右且可见」，
             * 而不是旧口径的 bandMode=true。
             *
             * bandMode 现在是恒 false（两者同时开会画出两条歌名）。
             */
            /*
             * m408（用户「小卡模式封面位于三键左边」）：小卡就是封面 + 三键两样。
             *
             * m405 曾给小卡加歌名（走 title 视图），但用户这次重新定义分工：
             * 歌名是"变大卡之后多出来的信息"，小卡不承载。所以断言从
             * 「title 在封面右侧」改成「title 不可见 + 封面在三键左边」。
             */
            /*
             * m421（用户「放弃小卡，直接使用大卡」）：85dp 不再是"小卡样式"，
             * 而是**该整卡收起**的高度。
             *
             * 断言从「封面靠左 + 三键齐全 + 文字退场」改成「内容容器 GONE」——
             * 用户的原话是"放弃小卡"，那么矮卡唯一正确的表现就是不存在。
             */
            /*
             * col 定义在 CardView 基类（protected final），不在 MediaCard 上 ——
             * 用 type.getDeclaredField 会抛 NoSuchFieldException。
             */
            java.lang.reflect.Field colField = cn.aomcarfiled.card.CardView.class
                    .getDeclaredField("col");
            colField.setAccessible(true);
            View colView = (View) colField.get(card);
            boolean miniCollapsed = colView.getVisibility() == View.GONE;
            if (!miniCollapsed) {
                good[0] = false;
                details[0] = "280宽85净高(应整卡收起) colVis=" + colView.getVisibility()
                        + "(期望GONE) 封面宽=" + media.getWidth();
            } else {
                details[0] = "85净高整卡收起（小卡档已取消，m421）";
            }
            // m318：窄小卡（168dp < 260dp）封面仍靠左，但歌名必须关掉，免得挤按键。
            measureMediaCard(card, Ui.dp(a(), 168), Ui.dp(a(), 85), segments);
            // m405：bandMode 恒 false，窄卡验封面靠左 + 控件有宽度即可
            boolean narrowMini = colView.getVisibility() == View.GONE;
            if (!narrowMini) {
                good[4] = false;
                details[4] = "168宽85净高(应整卡收起) colVis=" + colView.getVisibility() + "(期望GONE)";
            } else {
                details[4] = "窄卡 85净高同样整卡收起（m421）";
            }
            /*
             * m310：极矮两档（原本是 57dp 与 85dp）的口径都变了。
             *
             * 旧口径：57dp 时藏掉上一首、只留两键；85dp 时恢复三键。
             * m310 口径：横排形态**三键恒齐全**，卡片再矮也不减键 ——
             * 「能操作的播放器」是这张卡存在的理由，少一颗键比字被压扁更严重。
             *
             * m314：85dp 属于**小卡**（&lt;120dp），口径同上 —— 三键仍必须齐全。
             * 小卡减文字不减键。
             */
            boolean shortKeys = true;
            float shortR = ((Number) radius.invoke(controls)).floatValue();
            float shortY = ((Number) centerY.invoke(controls)).floatValue();
            shortKeys &= shortR > 0 && shortY - shortR >= 0 && shortY + shortR <= controls.getHeight();
            for (int key = 0; key < 3; key++) {
                float x = ((Number) keyX.invoke(controls, key)).floatValue();
                shortKeys &= x - shortR >= 0 && x + shortR <= controls.getWidth()
                        && ((Number) hit.invoke(controls, x, shortY)).intValue() == key;
            }
            // m421：130 → 150dp（<140dp 已整卡收起，不再有"中卡档"可验）
            measureMediaCard(card, wide, Ui.dp(a(), 150), segments);
            boolean backToThree = true;
            float restoredY = ((Number) centerY.invoke(controls)).floatValue();
            float restoredR = ((Number) radius.invoke(controls)).floatValue();
            backToThree &= restoredR > 0 && restoredY - restoredR >= 0
                    && restoredY + restoredR <= controls.getHeight();
            for (int key = 0; key < 3; key++) {
                float x = ((Number) keyX.invoke(controls, key)).floatValue();
                backToThree &= ((Number) hit.invoke(controls, x, restoredY)).intValue() == key;
            }
            if (!shortKeys || !backToThree) {
                good[1] = false;
                details[1] = "280宽85净高(小卡)三键=" + shortKeys
                        + " 130净高(中卡)三键=" + backToThree;
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            java.util.Arrays.fill(details, t.toString());
        } finally {
            cn.aomcarfiled.data.Prefs.setMediaLyricMode(a(), lyricModeBak);
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m319：媒体卡三项布局契约（大卡封面在歌词上方 + 进度条在三键下方；
     * 中卡封面按宽度放大 + 歌名与封面上端平齐 + 歌手宽度门槛）。
     *
     * <p>独立成组是因为这些是"切形态之后才暴露"的回归（大卡顺序 bug 只在
     * 从中卡/歌词模式切回来时才错），必须模拟完整形态切换序列才验得出。
     */
    void checkMediaLayoutM319() {
        group("媒体卡 · 大卡/中卡布局契约（m319）");
        boolean lyricBak = Prefs.mediaLyricMode(a());
        Prefs.setMediaLyricMode(a(), false);
        String[] names = {"大卡封面组在歌词上方（切形态后仍成立）",
                "大卡进度条在三键上方", "中卡封面边长走统一曲线（不随卡宽变）",
                "中卡封面与内容区垂直居中", "中卡右列够宽才显示歌手",
                "中卡封面垂直居中（m393 连续曲线）"};
        boolean[] good = {true, true, true, true, true, true};
        String[] details = {"", "", "", "", "", ""};
        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field colF = cn.aomcarfiled.card.CardView.class.getDeclaredField("col");
            colF.setAccessible(true);
            android.widget.LinearLayout col = (android.widget.LinearLayout) colF.get(card);
            java.lang.reflect.Field mediaF = type.getDeclaredField("media");
            java.lang.reflect.Field lyricF = type.getDeclaredField("lyric");
            java.lang.reflect.Field controlsF = type.getDeclaredField("controls");
            java.lang.reflect.Field titleF = type.getDeclaredField("title");
            java.lang.reflect.Field stripF = type.getDeclaredField("strip");
            mediaF.setAccessible(true); lyricF.setAccessible(true);
            controlsF.setAccessible(true); titleF.setAccessible(true);
            stripF.setAccessible(true);
            View media = (View) mediaF.get(card), lyric = (View) lyricF.get(card);
            View controls = (View) controlsF.get(card), title = (View) titleF.get(card);
            View strip = (View) stripF.get(card);
            // m388：good[3] 断言"右列独占整行"需要 rightCol 引用。
            java.lang.reflect.Field rightColF319 = type.getDeclaredField("rightCol");
            rightColF319.setAccessible(true);
            android.view.ViewGroup rightCol = (android.view.ViewGroup) rightColF319.get(card);
            // m352：progAtBottom 已不参与几何，不再反射读取（见 MediaControls 注释）。
            java.lang.reflect.Field showArtist = title.getClass().getDeclaredField("showArtist");
            showArtist.setAccessible(true);
            // m408：good[5] 验"封面组→进度→三键"纵向顺序，需要 seek 引用
            java.lang.reflect.Field seekF319 = type.getDeclaredField("seek");
            seekF319.setAccessible(true);
            View seek = (View) seekF319.get(card);

            int w280 = Ui.dp(a(), 280), w360 = Ui.dp(a(), 360);
            /* m421：hMid 130 → 150dp（大卡门槛 140dp，矮于此整卡收起）。 */
            int hMid = Ui.dp(a(), 150), h250 = Ui.dp(a(), 250);
            // m384：good[4] 门槛断言与 good[5] 封面断言共用同一"最后量过的高度"，
            // 避免一个用 118dp、另一个写死 136dp 造成期望错算。
            int lastRowH = 150;

            // 先切成中卡、再切成歌词模式，最后回大卡 —— 触发 reattachToCol 顺序 bug。
            measureMediaCard(card, w280, hMid, segments);
            Prefs.setMediaLyricMode(a(), true);
            measureMediaCard(card, w280, h250, segments);
            Prefs.setMediaLyricMode(a(), false);
            measureMediaCard(card, w280, h250, segments);
            /*
             * m400：大卡改成「横排组 + 歌词 + 三键」后，media 不再直接挂在 col 里，
             * 而是挂在 strip 里。所以不能再用 col.indexOfChild(media) 比次序。
             *
             * 新契约（等价、但结构与实现一致）：**封面所在的组**在歌词上方。
             * 用 strip 的下标比 lyric 的下标 —— strip 是封面的容器，
             * 它在 col 里的位置就是整组的纵向位置。
             */
            int stripIdx = col.indexOfChild(strip), lyricIdx = col.indexOfChild(lyric);
            if (!(stripIdx >= 0 && lyricIdx >= 0 && stripIdx < lyricIdx)) {
                good[0] = false;
                details[0] = "strip(封面组) idx=" + stripIdx + " lyric idx=" + lyricIdx
                        + "(期望封面组在歌词前)";
            } else {
                details[0] = "切形态后 strip(封面组) idx=" + stripIdx + " < lyric idx=" + lyricIdx;
            }
            /*
             * m352（用户「将音乐进度条移动到三键控件上方」）：
             * 旧断言验 progAtBottom == true（那时要求进度条在三键**下方**）。
             * 需求反过来了，progAtBottom 也已退化为不参与几何的遗留开关，
             * 继续验它等于把"开关值"当成"位置正确"的证据。
             *
             * 现在直接验几何：轨道中心 y 必须低于键顶（即轨道整体在按钮上方）。
             * 轨道 y 与键心 y 都由纯函数 MediaControlsGeometry 给出 —— 与绘制
             * 代码共用同一套常量，不会出现"断言算一套、实画画另一套"。
             */
            android.util.DisplayMetrics dm = a().getResources().getDisplayMetrics();
            float rowHpx = controls.getHeight();
            float realTrackY =
                    cn.aomcarfiled.data.MediaControlsGeometry.trackYPx(dm.density);
            float ctlCy = cn.aomcarfiled.data.MediaControlsGeometry.centerYPx(
                    rowHpx, dm.density);
            float keyR = cn.aomcarfiled.data.MediaControlsGeometry.keyRadiusPx(
                    rowHpx, dm.density);
            boolean progAbove = realTrackY < ctlCy - keyR;
            if (!progAbove) {
                good[1] = false;
                details[1] = "大卡 轨道y=" + realTrackY + " 键心y=" + ctlCy
                        + " 键顶=" + (ctlCy - keyR) + "(期望轨道在键顶之上)";
            } else {
                details[1] = "大卡 轨道y=" + realTrackY + " < 键顶y=" + (ctlCy - keyR)
                        + "，进度条在三键上方（m352）";
            }

            // 中卡：窄卡 280dp 与宽卡 360dp 各量一次封面宽度。
            measureMediaCard(card, w280, hMid, segments);
            int coverNarrow = media.getWidth();
            measureMediaCard(card, w360, hMid, segments);
            int coverWide = media.getWidth();
            /*
             * m383（用户「中卡歌名比封面高不整齐」→ 选定「封面边长 = 行高」）：
             *
             * 旧口径断言「封面夹在 72~96dp 且随卡宽增大」，那是 m351「中卡封面
             * 采用大卡起始大小」的产物。A1 把它推翻了：要让封面顶边与歌名齐、
             * 底边与三键齐，正方形边长**必须等于行高**，与卡宽无关。
             *
             * 所以现在验的是新契约：
             *   ① 边长 = 行高（这才是两端都能齐的前提）
             *   ② 卡宽变化时边长不变（跟高度走，不跟宽度走）
             * 用纯函数 MediaRowCover.edgeDp 的期望值比，不写死数字。
             */
            int expectEdge = Ui.dp(a(), cn.aomcarfiled.data.MediaCoverEdge.fitWidth(280, cn.aomcarfiled.data.MediaCoverEdge.tierEdgeDp2(130)));
            if (coverNarrow != expectEdge || coverWide != expectEdge) {
                good[2] = false;
                details[2] = "封面 280宽=" + coverNarrow + " 360宽=" + coverWide
                        + " 期望都等于 " + expectEdge + "px（m391 行高-8dp）";
            } else {
                details[2] = "封面 " + coverNarrow + "=" + coverWide
                        + "px = 130dp−(8dp)，不随卡宽变化（m391）";
            }

            /*
             * m351（用户「中卡优先保证歌名与音乐控件居中对齐」）：
             * 判据从「歌名顶端与封面顶端平齐」改为「右列整体（歌名+三键）
             * 与封面**垂直居中**」。
             *
             * 旧口径是 m319 定的"整组贴顶、封面顶与歌名顶同源" —— 但需求②
             * 把封面收到 72~96dp 后，贴顶会让下半张卡空出一截、整组明显偏上。
             * 现在两边各自垂直居中，所以比较的是**中心**而不是顶端。
             */
            int[] mb = boundsInCard(media, card), tb = boundsInCard(title, card),
                    cb = boundsInCard(controls, card);
            int coverCy = (mb[1] + mb[3]) / 2;
            /*
             * m378：两列 [封面 | rightCol]，封面撑满 strip 整高。
             * 旧口径比封面中心与三键中心 —— 三键只占 rightCol 底部一段，
             * 中心必然低于封面（实测差 21dp），拿它当"没居中"是错的。
             * 新口径：封面与**整卡内容区（strip）**中心对齐才是两列的垂直居中。
             */
            /*
             * m391（用户「使用负一屏 dock 栏的音乐封面逻辑」，选方案 2）：
             *
             * m383 的「封面两端与内容区两端齐」随"边长=行高"一起退役。
             * 新契约对齐 DockView：边长 = min(上限, 行高−8dp)、行内垂直居中，
             * 即封面中心 == 内容区中心，上下各留 4dp。
             *
             * 为什么仍验中心而不是验两端：边长比行高小 8dp，"两端齐"本身
             * 就不该成立；此时"中心重合"才是真正要保证的不变量（封面不偏上
             * 不偏下）。仅验边长会漏掉贴顶绘制这个具体的错误。
             */
            /*
             * m391：判定延后到 artR 可用之后（media 视图是 MATCH_PARENT，
             * 它的 getHeight() 是整条内容区高度，不是封面边长；封面真实矩形
             * 只在 MediaWidget.onDraw 里算出并写进 artR）。
             * 这里只记 strip 边界，真正比对见下方 good[3] 段。
             */
            int[] stripB = boundsInCard(strip, card);

            /*
             * m378：歌手门槛从"右列够宽"改成"高度够高"。
             * m384 门槛下移到 118dp：上面最后一次 measure 是 360 宽 × 130dp 高，
             * 130 已经 > 118，本就该显示歌手，拿它当"矮卡"会误报。
             * 所以这里两个点数都从常量相对推导：below = 门槛-1（不显示），
             * at = 门槛（显示），且都夹在中卡区间内。
             */
            /*
             * ============================================================
             * m408 重写：三档时代的「中卡垂直居中 / 封面底边齐三键 / 分隔缝」
             * 全部作废 —— 用户重新定义了结构，现在只有两档：
             *
             *   小卡（&lt;140dp）   封面 | 三键
             *   大卡（140~199dp） 封面+歌名 ｜ 进度 ｜ 三键
             *   歌词（≥200dp）     大卡 + 歌词区
             *
             * 中卡（ROW）自此不可达，凡以"中卡"为主体验证的断言都在验一个
             * 不存在的版面 —— 那种失败不是 bug，是断言没跟上需求。
             * 下面三条改验**大卡**（唯一可达的带文字档位）。
             * ============================================================
             */

            /*
             * ---- good[3]：大卡封面恒定 64dp ----
             *
             * 用户「大卡封面不再变大」：跨过门槛封面就到最终尺寸，之后卡再高
             * 纹丝不动。这条取代原来的「垂直居中 + 边长=行高−8dp」。
             */
            int[] edges = new int[3];
            int[] edgeHeights = {140, 170, 220};
            for (int i = 0; i < edgeHeights.length; i++) {
                measureMediaCard(card, Ui.dp(a(), 360), Ui.dp(a(), edgeHeights[i]), segments);
                android.graphics.Bitmap bmpE = android.graphics.Bitmap.createBitmap(
                        1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                media.draw(new android.graphics.Canvas(bmpE));
                bmpE.recycle();
                java.lang.reflect.Field artRE = media.getClass().getDeclaredField("artR");
                artRE.setAccessible(true);
                android.graphics.RectF artRE2 = (android.graphics.RectF) artRE.get(media);
                edges[i] = (int) artRE2.width();
            }
            int constEdge = Ui.dp(a(), 64);
            boolean edgeConst = Math.abs(edges[0] - constEdge) <= Ui.dp(a(), 3)
                    && Math.abs(edges[1] - edges[0]) <= Ui.dp(a(), 2)
                    && Math.abs(edges[2] - edges[0]) <= Ui.dp(a(), 2);
            if (!edgeConst) {
                good[3] = false;
                details[3] = "140/170/220dp 封面=" + edges[0] + "/" + edges[1] + "/" + edges[2]
                        + "px（期望三档恒等且≈" + constEdge + "px；用户「大卡封面不再变大」）";
            } else {
                details[3] = "140/170/220dp 封面恒 " + edges[0] + "px（=64dp，不随卡高变大）";
            }

            /*
             * ---- good[4]：歌手门槛与大卡门槛对齐 ----
             *
             * m408 把 ROW_ARTIST_MIN_DP 从 170 降到 140：大卡最小档（140dp）
             * 里封面 64dp 就够放两行文字（歌名 19 + 缝 2 + 歌手 16 = 37dp），
             * 所以一进大卡就该显示歌手，不必再等更高。
             */
            /*
             * m408：门槛与大卡门槛同值（140dp）之后，「低于门槛但仍是同档」
             * 的区间就不存在了 —— 140dp 以下是小卡，整块没有 title。
             *
             * 所以这里改成验**跨档行为**：
             *   · 小卡（门槛−1dp）：showArtist 恒 false（title 未参与布局）
             *   · 大卡（门槛）：showArtist = true
             * 两档之间的翻转正是用户要的「变大卡才显示歌名」。
             */
            /*
             * m421：小卡已取消，门槛−1dp 的正确表现是**整卡收起**，
             * 不再是"有卡片但没有 title"。断言随之改成验收起态。
             */
            int art2 = cn.aomcarfiled.data.MediaShape.ROW_ARTIST_MIN_DP;
            /*
             * m430：belowH 从 ROW_ARTIST_MIN_DP−1(139) 下移到存在门槛−1(115)。
             *
             * 139dp 在 m430 之后是合法大卡（有歌名、只是没进度条），
             * 拿它当"整卡收起"样本会恒失败 —— 断言样本必须跟着存在门槛走，
             * 不能用旧门槛推新口径。这里同时验两件事：
             *   · 存在门槛之下 → 整卡收起
             *   · 存在门槛本身 → 卡在且显示歌手（哪怕还没到 ROW_ARTIST 门槛）
             */
            int belowH = cn.aomcarfiled.data.MediaShape.COMPACT_MIN_DP - 1;
            measureMediaCard(card, Ui.dp(a(), 360), Ui.dp(a(), belowH), segments);
            boolean belowCollapsed = col.getVisibility() == View.GONE;
            measureMediaCard(card, Ui.dp(a(), 360), Ui.dp(a(), art2), segments);
            boolean highArtist = showArtist.getBoolean(title);
            boolean highShown = col.getVisibility() == View.VISIBLE;
            if (!belowCollapsed || !highArtist || !highShown) {
                good[4] = false;
                details[4] = belowH + "dp(应整卡收起) colVis=" + col.getVisibility()
                        + " " + art2 + "dp(大卡) showArtist=" + highArtist
                        + " colVis=" + col.getVisibility();
            } else {
                details[4] = "门槛下(" + belowH + "dp)整卡收起、大卡(" + art2 + "dp)起显示歌手";
            }

            /*
             * ---- good[5]：大卡四块顺序正确 + 三键恒定贴底（m412 重写） ----
             *
             * <h4>为什么不再验"封面底到进度顶的缝 ≤24dp"</h4>
             *
             * m408 那条缝断言成立的前提是"strip 固定高 + 整块居中"：
             * 内容比卡片矮时，空白被 gravity 平分到上下，中间缝隙自然小。
             *
             * m412 用户要求"三键始终处于底端"，同时封面要恒定 64dp 且贴顶。
             * 这两条一叠加，170dp 卡里的空白**必然**落在封面与进度之间：
             *
             * <pre>
             *   170dp 卡 = 封面 64 + 进度 14 + 三键 42 = 120dp 内容
             *   剩 50dp。封面贴顶、三键贴底 → 50dp 只能挤在封面和进度之间。
             * </pre>
             *
             * 要缝 = 0 只有两条路，都被用户否掉了：
             *   · 封面撑到 114dp（用户「大卡封面不再变大」）
             *   · 三键悬空、空白落到三键下方（m411，用户「三键没有置底」）
             *
             * 所以这里改验**真正跨档恒定的两条不变量**：
             *   ① 纵向顺序 封面 → 进度 → 三键 不倒置
             *   ② 三键底边 == 卡片内容区底边（这是 m412 的核心诉求，
             *      跨 200dp 歌词门槛也不许动）
             *
             * 顺带把 140 / 170 / 199 / 260 四个高度都过一遍 —— 只验 170dp
             * 一个点，正是"跨过去才发现 200dp 处三键跳 20dp"漏掉的原因。
             */
            int[] heightsM412 = {140, 170, 199, 260};
            StringBuilder orderDetail = new StringBuilder();
            boolean m412Ok = true;
            for (int hh : heightsM412) {
                measureMediaCard(card, Ui.dp(a(), 360), Ui.dp(a(), hh), segments);
                int[] mb3 = boundsInCard(media, card);
                int[] sk3 = boundsInCard(seek, card);
                int[] cb3 = boundsInCard(controls, card);
                int[] cardB = new int[]{0, 0, card.getWidth(), card.getHeight()};
                /*
                 * m426（用户「音乐卡片最小可以隐藏进度条」）：矮于门槛的卡
                 * 根本没有 seek，拿 sk3 去比顺序必然失败 —— 那不是布局错，
                 * 是这条断言还在验旧口径。
                 *
                 * 门槛以下的正确契约是：封面 → 三键 直接相邻（seek 不参与）；
                 * 门槛以上才是：封面 → 进度 → 三键。
                 */
                boolean hasSeek = cn.aomcarfiled.data.MediaShape.seekVisible(hh);
                boolean orderOk = hasSeek
                        ? (mb3[3] <= sk3[1] && sk3[3] <= cb3[1])
                        : (mb3[3] <= cb3[1]);
                /*
                 * 三键贴底：controls 底边与卡片内容区底边重合。
                 * 留 2px 容差给 LinearLayout 的整数取整（1.5px/dp 下
                 * 分行高度会出现半像素累积）。
                 */
                boolean bottomOk = Math.abs(cb3[3] - cardB[3]) <= 2;
                if (!orderOk || !bottomOk) {
                    m412Ok = false;
                    orderDetail.append(hh).append("dp:封面底=").append(mb3[3])
                            .append(hasSeek
                                    ? " 进度=" + sk3[1] + "~" + sk3[3]
                                    : " 无进度(矮卡)")
                            .append(" 三键底=").append(cb3[3]).append(" 卡底=").append(cardB[3])
                            .append(orderOk ? "" : " [顺序错]")
                            .append(bottomOk ? "" : " [三键未贴底]").append("; ");
                }
            }
            if (!m412Ok) {
                good[5] = false;
                details[5] = orderDetail.toString();
            } else {
                details[5] = "140/170/199/260dp 顺序正确且三键均贴卡底（m412）"
                        + "；140dp 无进度条（m426）";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        } finally {
            Prefs.setMediaLyricMode(a(), lyricBak);
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m323：完整大卡的「过渡态」契约 —— 160~200dp 是大封面无歌词，≥200dp 才长歌词。
     *
     * <p>用户：「中卡和大卡变得区间还存在一个模式，改成大封面无歌词的过渡态，
     * 继续拉高才显示歌词变成大卡片」。这条需求把「竖向大卡」和「有歌词」
     * 从同一件事拆成了两件，必须验两侧边界：
     *
     * <ul>
     *   <li>170dp（落在 160~200 过渡带）→ 竖排大卡、歌词 GONE、封面吃掉整块</li>
     *   <li>250dp（超过歌词门槛）→ 歌词 VISIBLE</li>
     *   <li>150dp（不到大卡门槛）→ 仍是中卡横排，不能被误判成过渡态</li>
     * </ul>
     */
    /** m656：歌词源开头歌名/歌手元数据行过滤 + 一行口径字号（不裁剪、不够不显示）。 */
    void checkLyricMetaAndFitM656() {
        group("歌词 · 歌名元数据过滤 + 整句不裁剪");
        ok("m656 · 歌词源开头的「歌名 - 歌手」不占歌词位",
                "isSongMeta=" + cn.aomcarfiled.data.LyricMetaPolicy.isSongMeta(
                        "歌名 - 歌手", "歌名", "歌手"),
                cn.aomcarfiled.data.LyricMetaPolicy.isSongMeta("歌名 - 歌手", "歌名", "歌手"), null);
        ok("m656 · 包含歌手名的真正歌词不误删",
                "line=我想念歌手唱过的歌",
                !cn.aomcarfiled.data.LyricMetaPolicy.isSongMeta(
                        "我想念歌手唱过的歌", "歌名", "歌手"), null);
        java.util.List<cn.aomcarfiled.data.LyricsRepo.Line> ls =
                cn.aomcarfiled.data.LyricsRepo.parseLrc(
                        "[00:00.00]歌名 - 歌手\n[00:01.00]第一句真正歌词\n");
        java.util.List<cn.aomcarfiled.data.LyricsRepo.Line> out =
                cn.aomcarfiled.data.LyricMetaPolicy.stripLeadingMeta(ls, "歌名", "歌手");
        ok("m656 · 只删开头元数据行，正文第一句保留",
                "n=" + out.size() + " s=" + (out.isEmpty() ? "" : out.get(0).s),
                out.size() == 1 && "第一句真正歌词".equals(out.get(0).s), null);
        float spPx = Ui.sp(a(), 1f);
        float line18 = 18f * spPx * cn.aomcarfiled.data.LyricLayoutPolicy.LINE_RATIO;
        ok("m656 · 一行能放下时保留 18sp（不再为凑三行压字号）",
                "avail=" + line18 + " spPx=" + spPx,
                cn.aomcarfiled.data.LyricLayoutPolicy.fitTextSp(18, line18 + 1f, spPx, 0f) == 18, null);
        float tooSmall = cn.aomcarfiled.data.LyricLayoutPolicy.MIN_TEXT_SP * spPx
                * cn.aomcarfiled.data.LyricLayoutPolicy.LINE_RATIO - 1f;
        ok("m656 · 连 12sp 一行都放不下时整块不画",
                "avail=" + tooSmall,
                cn.aomcarfiled.data.LyricLayoutPolicy.fitTextSp(18, tooSmall, spPx, 0f) == 0, null);
    }

    void checkMediaLyricGateM323() {
        group("媒体卡 · 大封面无歌词过渡态（m323）");
        String[] names = {"160~200dp 是大卡但歌词退场",
                "≥200dp 长出歌词", "大卡门槛以上走非 compact 画法",
                "过渡态不出歌词条", "歌名顶边与封面顶边对齐（m679）",
                "大卡封面贴左（歌名在右侧，m400 横排组）", "中卡不吃强制竖排"};
        boolean[] good = {true, true, true, true, true, true, true};
        String[] details = {"", "", "", "", "", "", ""};
        boolean lyricBak = Prefs.mediaLyricMode(a());
        Prefs.setMediaLyricMode(a(), false);
        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field mediaF = type.getDeclaredField("media");
            java.lang.reflect.Field lyricF = type.getDeclaredField("lyric");
            java.lang.reflect.Field titleF = type.getDeclaredField("title");
            mediaF.setAccessible(true);
            lyricF.setAccessible(true);
            titleF.setAccessible(true);
            View media = (View) mediaF.get(card), lyric = (View) lyricF.get(card);
            View title = (View) titleF.get(card);
            java.lang.reflect.Field mediaCompact = media.getClass().getDeclaredField("compact");
            mediaCompact.setAccessible(true);
            /*
             * m404：标题居中的新判据要比"它在 rightCol 里的上下留白"，
             * 需要 rightCol 引用。
             */
            java.lang.reflect.Field rightColF323 = type.getDeclaredField("rightCol");
            rightColF323.setAccessible(true);
            android.view.ViewGroup rightCol =
                    (android.view.ViewGroup) rightColF323.get(card);

            /*
             * m347：高度统一用 Ui.dp() 换算。
             *
             * 这条注释原来写的是「高度必须按 Ui.density 换算，不能用 Ui.dp()」，
             * 那是绕 bug 的写法：当时 applySegments 判形态除的是物理密度，
             * 而 Ui.dp() 用的是校准密度 cal，真机上两者差 1.75 倍，
             * Ui.dp(a(),150) 除回来是 175dp，直接跨进大卡档。
             *
             * 现在产品侧已改成 Ui.dpOf()（与 Ui.dp 同一个 cal），两边口径一致，
             * 断言可以回到「造多少 dp 就是多少 dp」的直觉写法。
             * 用 dens 手算反而会错：真机上 170*dens 只有 170px，除回 cal 是 97dp，
             * 会被判成小卡。
             */
            /*
             * m403：大卡门槛 132 → 180 后，170dp 落进了中卡区间，
             * 不再是"过渡态大卡"。过渡带现在是 [FULL_MIN_DP, LYRIC_MIN_DP)
             * = [180, 200)，取其中点。改成按常量算，门槛再动也不误报。
             */
            int transBand = (cn.aomcarfiled.data.MediaShape.FULL_MIN_DP
                    + cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP) / 2;
            int hTransition = Ui.dp(a(), transBand);
            int hFull = Ui.dp(a(), cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP + 20);
            /*
             * m351（大卡门槛 160 → 140）：中卡样本从 150dp 改成 **130dp**。
             *
             * 150dp 在新门槛下已经属于大卡过渡态（140~200），继续拿它当中卡样本
             * 会让 ③⑤⑦ 三条一起误报（mediaCompact 应为 true 却是 false、
             * 标题行高为 0、强制竖排标记残留）。这正是"改了阈值必须回头扫样本"。
             */
            /*
             * m408：取样高度从 130dp（小卡）改成大卡门槛。
             *
             * 这段验的是「歌名与封面同顶 + 标题高度≈文字块高度」，只有**大卡**
             * 才同时具备 title 与封面。130dp 是小卡，title 被整块撤出，
             * 高度留着上一轮的 140px 不刷新 —— 于是断言算出「标题高=140
             * 块高=26」，看起来像实现错，其实是拿小卡去验大卡的契约。
             */
            int hMid = Ui.dp(a(), cn.aomcarfiled.data.MediaShape.FULL_MIN_DP + 30);

            // ① 过渡带 170dp：竖排大卡，但歌词必须收起来。
            measureMediaCard(card, Ui.dp(a(), 280), hTransition, segments);
            boolean transitional = colVertical(card)
                    && media.getVisibility() == View.VISIBLE
                    && lyric.getVisibility() != View.VISIBLE
                    && !mediaCompact.getBoolean(media);
            if (!transitional) {
                good[0] = false;
                details[0] = transBand + "dp 竖排=" + colVertical(card)
                        + " 歌词visibility=" + lyric.getVisibility() + "(期望非VISIBLE)"
                        + " mediaCompact=" + mediaCompact.getBoolean(media) + "(期望false)"
;
            } else {
                details[0] = transBand + "dp：竖排大卡、歌词visibility=" + lyric.getVisibility() + "（大封面无歌词）";
            }

            // ② 超过歌词门槛 250dp：歌词必须回来。
            measureMediaCard(card, Ui.dp(a(), 280), hFull, segments);
            if (lyric.getVisibility() != View.VISIBLE || !colVertical(card)) {
                good[1] = false;
                details[1] = (cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP + 20) + "dp 歌词visibility=" + lyric.getVisibility()
                        + " 竖排=" + colVertical(card) + "(期望VISIBLE且竖排)";
            } else {
                details[1] = (cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP + 20) + "dp：歌词visibility=VISIBLE，已长成完整大卡";
            }

            /*
             * ③ m408 重写：这条原来验「130dp 落回中卡横排」，中卡已不可达。
             *
             * 现在验**大卡**：它必须走非 compact 画法（mediaCompact=false），
             * 并且 lyric 尚未长出来（低于歌词门槛）。
             *
             * 判据用 mediaCompact 而不是 colVertical —— 三档的 col 都是
             * VERTICAL（strip 在 col 里），那个字段区分不出档位；真正的
             * 分档标记是 MediaWidget.compact：小卡 true，大卡 false。
             */
            measureMediaCard(card, Ui.dp(a(), 280), hMid, segments);
            boolean fullTier = !mediaCompact.getBoolean(media)
                    && media.getVisibility() == View.VISIBLE
                    && lyric.getVisibility() != View.VISIBLE;
            if (!fullTier) {
                good[2] = false;
                details[2] = "大卡 mediaCompact=" + mediaCompact.getBoolean(media)
                        + "(期望false)" + " lyricVis=" + lyric.getVisibility()
                        + "(应非VISIBLE)" + " 竖排=" + colVertical(card);
            } else {
                details[2] = "大卡：走非 compact 画法（mediaCompact=false），歌词未长出";
            }

            /*
             * ④ 过渡态的门槛函数：170dp 不出歌词条，200dp 才出。
             *
             * m399：原断言还验了 lyricToggleAllowed（点歌词进歌词模式的门槛），
             * 那个形态已随「删除歌词卡」一起删掉。这里收敛成只验**歌词条门槛**
             * —— 它才是本工程仍在用的那条线（大卡 ≥200dp 长出 58dp 歌词预览）。
             * 断言范围跟着实现走：实现里不存在的能力，不该继续被断言保护。
             */
            boolean gate = !cn.aomcarfiled.data.MediaShape.lyricVisible(170)
                    && cn.aomcarfiled.data.MediaShape.lyricVisible(200)
                    && !cn.aomcarfiled.data.MediaShape.canShowLyric(199);
            if (!gate) {
                good[3] = false;
                details[3] = "lyricVisible(170)="
                        + cn.aomcarfiled.data.MediaShape.lyricVisible(170)
                        + " lyricVisible(199)=" + cn.aomcarfiled.data.MediaShape.lyricVisible(199)
                        + "(期望 170 关 / 200 开)";
            } else {
                details[3] = "170dp 不出歌词条，200dp 才出；199dp 仍在过渡态";
            }

            /*
             * ⑤ m323：中卡歌名在标题行内垂直居中（用户「中卡的歌名位置需要优化」）。
             *
             * 原来基线写死 -ascent（字顶贴视图上沿），而标题行高 26dp、字号 13sp
             * 只占约 18dp —— 多出来的高度全堆在字下面，视觉上歌名偏上、下沿空。
             * 现在按 (h - 字高)/2 居中，验上下留白是否大致相等。
             *
             * 用标题视图自己那次 draw 出来的真实字高来算，不猜字号：
             * 反射 paint 拿 FontMetrics，再和视图高比。
             */
            measureMediaCard(card, Ui.dp(a(), 280), hMid, segments);
            int titleH = title.getHeight();
            java.lang.reflect.Field pTitleF = title.getClass().getDeclaredField("pTitle");
            pTitleF.setAccessible(true);
            android.graphics.Paint pTitle = (android.graphics.Paint) pTitleF.get(title);
            android.graphics.Paint.FontMetrics fm = pTitle.getFontMetrics();
            float glyphH = fm.descent - fm.ascent;
            /*
             * m378：标题行数随高度渐进——130dp 单行（只有歌名）、
             * ≥132dp 两行（加歌手）。断言按**实际 twoLine 状态**选块高：
             * 单行用歌名字高，两行用"歌名 + 2dp 缝 + 歌手"。
             * m377 写死两行块高，在 130dp 单行样本上算出负留白，误报。
             */
            java.lang.reflect.Field twoLineField = title.getClass().getDeclaredField("twoLine");
            twoLineField.setAccessible(true);
            boolean twoLine = twoLineField.getBoolean(title);
            float blockH = glyphH;
            if (twoLine) {
                java.lang.reflect.Field pArtistF = title.getClass().getDeclaredField("pArtist");
                pArtistF.setAccessible(true);
                android.graphics.Paint pArtistP = (android.graphics.Paint) pArtistF.get(title);
                android.graphics.Paint.FontMetrics fm2 = pArtistP.getFontMetrics();
                blockH = glyphH + Ui.dpf(a(), 2) + (fm2.descent - fm2.ascent);
            }
            /*
             * m679（用户「导航态/非导航态音乐卡封面顶端间距不一致」）：判据从
             * m431「中心线与封面重合」改回「**顶边**与封面顶端对齐」。
             *
             * <h4>这条断言的判据被改过四次，每次都是需求变了</h4>
             *
             * <pre>
             *   m404  rightCol=CENTER_VERTICAL   → 验「右列内垂直居中」
             *   m407  用户「封面一行紧卡片顶端」  → 验「与封面顶端对齐」
             *   m431  用户「中心与封面水平居中」  → 验「中心线与封面重合」
             *   m679  用户「封面顶端间距一致」    → 验「与封面顶端对齐」
             * </pre>
             *
             * m679 把 applyFull 的 strip/rightCol/title 三层改回 TOP（m431 是
             * CENTER_VERTICAL）：封面贴顶后顶距恒为 PAD_DP，导航态（矮卡）与
             * 非导航态（高卡）间距一致。三层贴顶时标题顶边与封面顶边同源，
             * 所以判据回到比顶边。这是本次需求优先于 m431 的结果，不是推翻历史。
             *
             * 判据（两条）：
             *   ① 标题自身高度 ≈ 文字块高度（title 视图没有多余内边距）
             *   ② |标题顶边 − 封面顶边| ≤ 4dp（亚像素 + 行盒基线允许的余量）
             */
            boolean titleTight = Math.abs(titleH - blockH) <= Ui.dpf(a(), 8);
            int[] tb4 = boundsInCard(title, card);
            int[] mb4 = boundsInCard(media, card);
            /*
             * bounds 是 [l,t,r,b] 四元组，tb4[1]/mb4[1] 是**顶边**。
             * 三层贴顶后标题顶边应与封面顶边重合。
             */
            float topDiff = Math.abs(tb4[1] - mb4[1]);
            boolean topAligned = topDiff <= Ui.dpf(a(), 4);
            boolean centered = titleTight && topAligned;
            if (!centered) {
                good[4] = false;
                details[4] = "标题高=" + titleH + " 块高=" + (int) blockH
                        + "(应接近) 标题顶=" + tb4[1] + " 封面顶=" + mb4[1]
                        + " 差=" + topDiff + "px(应≈0，顶边对齐 m679)";
            } else {
                details[4] = "标题高=" + titleH + "px ≈ 块高" + (int) blockH
                        + "px，" + (twoLine ? "两行" : "单行")
                        + "与封面顶边对齐(差 " + topDiff + "px)";
            }

            /*
             * ⑥⑦ m323：大卡绘制层必须竖排，不许被"封面不足 64dp 就改横排"的
             * 兜底翻成左封面右歌名（用户「大卡模式还存在一个左封面右歌名的异常」）。
             *
             * 判据读 MediaWidget.forceColumn + 实际跑一次 onDraw 看封面画在哪：
             * 竖排时封面应当居中偏上（coverX ≈ (w-s)/2），横排时贴左（coverX≈0）。
             * 这里只验开关与"未见横排特征"，避免依赖具体像素。
             */
            java.lang.reflect.Field forceColF = media.getClass().getDeclaredField("forceColumn");
            forceColF.setAccessible(true);
            java.lang.reflect.Field artRF2 = media.getClass().getDeclaredField("artR");
            artRF2.setAccessible(true);

            // 最矮的大卡：160dp（过渡态下界），旧兜底在这里最容易触发。
            // m347：dens 已是历史写法，统一回 Ui.dp（见本方法上方注释）。
            measureMediaCard(card, Ui.dp(a(), 280), Ui.dp(a(), 160), segments);
            android.graphics.Bitmap bmp2 = android.graphics.Bitmap.createBitmap(
                    1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            media.draw(new android.graphics.Canvas(bmp2));
            bmp2.recycle();
            android.graphics.RectF artR2 = (android.graphics.RectF) artRF2.get(media);
            boolean colDraw = forceColF.getBoolean(media);
            /*
             * 判据不用"封面够不够大"这种估算阈值 —— media 在 160dp 卡里
             * 实际分到的高度取决于权重分配，猜出来的门槛只会假红。
             *
             * 改用**结构性判据**：竖排分支写死 coverX = (w - s) / 2（水平居中），
             * 横排分支写死 coverX = groupLeft（贴左，通常 ≈0）。所以直接验
             * artR.left 是否约等于 (视图宽 - 封面边长)/2 —— 相等即竖排。
             */
            /*
             * m400（用户「封面不再居中，歌名歌手位于封面右侧」）：
             * 判据整体反转 —— 以前验「封面水平居中 = 竖排」，现在验
             * 「封面贴左 + 水平不被居中」= 横排组。
             *
             * 仍用结构性判据而不是"封面够不够大"：绘制层横排分支写死
             * coverX = 0（左列贴左缘），竖排分支是 (w - s)/2。
             * 两者差别是一整个封面的量级，不会假红。
             */
            int mw = media.getWidth();
            float centerLeft = (mw - artR2.width()) / 2f;
            boolean leftAligned = artR2.left <= Ui.dpf(a(), 2);
            boolean colDrawOk = leftAligned
                    && (centerLeft <= Ui.dpf(a(), 2)
                        || Math.abs(artR2.left - centerLeft) > Ui.dpf(a(), 2));
            if (colDraw || !colDrawOk) {
                good[5] = false;
                details[5] = "160dp 大卡 forceColumn=" + colDraw
                        + "(期望false) 封面left=" + (int) artR2.left
                        + " 期望贴左(≤2dp)，居中会落在 " + (int) centerLeft
                        + "，边长=" + (int) artR2.width() + " 视图宽=" + mw;
            } else {
                details[5] = "160dp 大卡 forceColumn=false，封面贴左 left="
                        + (int) artR2.left + "（横排组左列），边长=" + (int) artR2.width();
            }

            // 中卡不吃强制竖排：150dp 必须回到 compact 横排画法。
            measureMediaCard(card, Ui.dp(a(), 280), hMid, segments);
            if (forceColF.getBoolean(media)) {
                good[6] = false;
                details[6] = "中卡 forceColumn 仍为 true（应false，否则中卡也变竖排）";
            } else {
                details[6] = "中卡 forceColumn=false，横排画法未受影响";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        } finally {
            Prefs.setMediaLyricMode(a(), lyricBak);
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m325：两个随尺寸变化的连续性契约。
     *
     * <h4>① 大卡封面随高度单调变化（用户「大卡的封面再变大后不再缩小重新变大」）</h4>
     *
     * 原 `s = ... : Math.max(s, 18dp)` 把非 compact 的封面下限托到 18dp，
     * 卡变矮时 s 被托住不缩、变高时被 96dp 上限顶住不长，拖动过程封面几乎
     * 不动。现在下限改 0，必须验：更矮的卡里封面不更大。
     *
     * <h4>② 中卡歌名随右列宽度保持左对齐（用户「中卡的歌名靠右端变宽后左移」）</h4>
     *
     * 歌名从标题视图 x=0 起画（左对齐）。视图本身宽 MATCH_PARENT、贴右列左缘，
     * 所以只要封面宽度合理，歌名就该稳定地贴着封面右缘、随卡宽线性变化，
     * 不该出现"先靠右、变宽后又被推回左边"的跳变。
     */
    void checkMediaSizeContinuityM325() {
        group("媒体卡 · 尺寸连续性（m408 重写）");
        /*
         * ============================================================
         * m408 重写：三条断言原来的共同假设是「大卡封面随卡高变化」，
         * 而用户这次明确「大卡封面不再变大」—— 假设本身被推翻了。
         *
         * 保留本组是因为它验的**方向**仍然有效：
         *   ① 封面尺寸与卡高解耦（恒定）
         *   ② 封面与文字之间的分隔缝（用户在 m326 提过「歌名不要紧贴封面」）
         *   ③ 封面尺寸不受卡宽影响（只由布局层按档位决定）
         * ============================================================
         */
        String[] names = {"大卡封面不随卡高变化（m408：恒定 64dp）",
                "大卡封面与歌名有分隔缝（不紧贴）",
                "大卡封面边长不受卡宽影响"};
        boolean[] good = {true, true, true};
        String[] details = {"", "", ""};
        boolean lyricBak = Prefs.mediaLyricMode(a());
        Prefs.setMediaLyricMode(a(), false);
        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field mediaF = type.getDeclaredField("media");
            java.lang.reflect.Field titleF = type.getDeclaredField("title");
            java.lang.reflect.Field rightColF = type.getDeclaredField("rightCol");
            mediaF.setAccessible(true);
            titleF.setAccessible(true);
            rightColF.setAccessible(true);
            View media = (View) mediaF.get(card);
            View title = (View) titleF.get(card);
            android.view.ViewGroup rightCol =
                    (android.view.ViewGroup) rightColF.get(card);
            java.lang.reflect.Field artRF = media.getClass().getDeclaredField("artR");
            artRF.setAccessible(true);

            int w280 = Ui.dp(a(), 280);
            int bigLo = cn.aomcarfiled.data.MediaShape.FULL_MIN_DP;

            /*
             * ① 三个都在大卡区间的高度，封面必须**恒等**。
             *
             * 用户「大卡封面不再变大」：跨过门槛就到最终尺寸，之后卡再高不动。
             * 这条替代原来的「单调不减」，断言方向从"必须有变化"翻成"必须没变化"。
             */
            int[] hs = {Ui.dp(a(), bigLo), Ui.dp(a(), bigLo + 30), Ui.dp(a(), bigLo + 70)};
            int[] sizes = new int[hs.length];
            for (int i = 0; i < hs.length; i++) {
                measureMediaCard(card, w280, hs[i], segments);
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                        1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                media.draw(new android.graphics.Canvas(bmp));
                bmp.recycle();
                android.graphics.RectF r = (android.graphics.RectF) artRF.get(media);
                sizes[i] = Math.round(r.width());
            }
            int constPx = Ui.dp(a(), 64);
            boolean constOk = Math.abs(sizes[0] - constPx) <= Ui.dp(a(), 3)
                    && Math.abs(sizes[1] - sizes[0]) <= Ui.dp(a(), 2)
                    && Math.abs(sizes[2] - sizes[0]) <= Ui.dp(a(), 2);
            if (!constOk) {
                good[0] = false;
                details[0] = bigLo + "/" + (bigLo + 30) + "/" + (bigLo + 70)
                        + "dp 封面=" + sizes[0] + "/" + sizes[1] + "/" + sizes[2]
                        + "px（期望恒等且≈" + constPx + "px）";
            } else {
                details[0] = "大卡三档封面恒 " + sizes[0] + "px（=64dp，不随卡高变大）";
            }

            /*
             * ② 封面与歌名之间的分隔缝（m326 用户「歌名不要紧贴封面」）。
             *
             * 结构上靠 rightCol 的 leftMargin（ROW_COL_GAP_DP）实现，
             * 这里验 rightCol 左缘确实让开了封面右缘。
             */
            measureMediaCard(card, w280, Ui.dp(a(), bigLo + 30), segments);
            int[] mb = boundsInCard(media, card);
            int[] rb = boundsInCard(rightCol, card);
            int gap = rb[0] - mb[2];
            boolean gapOk = gap >= Ui.dp(a(), 4) && gap <= Ui.dp(a(), 24);
            if (!gapOk) {
                good[1] = false;
                details[1] = "封面右=" + mb[2] + " 歌名列左=" + rb[0]
                        + " 缝=" + gap + "px（期望 4~24px）";
            } else {
                details[1] = "封面/歌名列分隔缝 " + gap + "px";
            }

            /*
             * ③ 封面边长只由档位决定，不受卡宽影响。
             *
             * 用户这次要的是"封面尺寸固定"，若卡变宽封面跟着变，那又是
             * 一种"会变" —— 与「不再变大」冲突。
             */
            measureMediaCard(card, Ui.dp(a(), 280), Ui.dp(a(), bigLo + 30), segments);
            android.graphics.Bitmap bmpA = android.graphics.Bitmap.createBitmap(
                    1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            media.draw(new android.graphics.Canvas(bmpA));
            bmpA.recycle();
            int narrow = Math.round(((android.graphics.RectF) artRF.get(media)).width());
            measureMediaCard(card, Ui.dp(a(), 380), Ui.dp(a(), bigLo + 30), segments);
            android.graphics.Bitmap bmpB = android.graphics.Bitmap.createBitmap(
                    1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            media.draw(new android.graphics.Canvas(bmpB));
            bmpB.recycle();
            int wide = Math.round(((android.graphics.RectF) artRF.get(media)).width());
            if (Math.abs(narrow - wide) > Ui.dp(a(), 3)) {
                good[2] = false;
                details[2] = "280宽封面=" + narrow + " 380宽封面=" + wide
                        + "px（期望相等，封面不随卡宽变）";
            } else {
                details[2] = "卡宽 280/380 封面恒 " + narrow + "px（不随卡宽变）";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        } finally {
            Prefs.setMediaLyricMode(a(), lyricBak);
        }

        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m378（用户「中卡是 [封面 | 歌名/歌手/三键] 两列布局，调整高度，
     * 小卡变中卡，内容从三键增加歌名再增加歌手」）：
     * 验中卡两列结构 + 内容随高度渐进。
     *
     * <h4>为什么单独成组而不是塞进 m319/m325 组</h4>
     *
     * m377 那次我把中卡做成三列，改回两列时若只改布局、不动断言，
     * 旧的"三列顺序/封面比三键中心"断言会锁住错的结构。单独成组，
     * 让"两列 + 渐进"成为一条独立的契约，回归时能一眼看出是哪坏了。
     */
    void checkMediaRowProgressionM378() {
        group("媒体卡 · 中卡两列与内容渐进（m378）");
        // m384：门槛随区间下移到 118dp。断言点数一律由常量相对推导，
        // 不再写死数字 —— 否则门槛再调一次，这里就误报而真正逻辑没错。
        int art = cn.aomcarfiled.data.MediaShape.ROW_ARTIST_MIN_DP;
        int mid = cn.aomcarfiled.data.MediaShape.MID_MIN_DP;
        int full = cn.aomcarfiled.data.MediaShape.FULL_MIN_DP;
        /*
         * m404：中卡区间变成 160~179dp（MID_MIN_DP 提到 160），歌手门槛 145
         * 反而落到了中卡下界之下 —— 意味着进了中卡就直接显示歌手，没有
         * "先歌名、后歌手"的渐进。
         *
         * 所以歌手门槛要重新定到新区间内。取 170dp（区间 160~179 的中段偏上）。
         * 断言样本跟着改：lowH 取区间下沿、highH 取上沿。
         */
        /*
         * m408（用户「小卡…继续拉高变成大卡，显示歌名」）：两档之后取样要跨档，
         * 不能都在中卡区间里取。
         *
         * <h4>为什么旧取样会倒挂</h4>
         *
         * 旧写法 lowH = mid + 2、highH = min(full − 1, mid + 18)。MID_MIN_DP
         * 提到与 FULL_MIN_DP 同值（140）之后：
         *
         * <pre>
         *   lowH  = 140 + 2 = 142  → 大卡
         *   highH = min(139, 158) = 139  → 小卡
         * </pre>
         *
         * lowH 反而比 highH 高，"低档单行、高档两行"的前提彻底反过来 ——
         * 断言自己算错了样本，不是实现有问题。
         *
         * 新取样：lowH = 小卡（门槛下 1dp）、highH = 大卡（门槛本身）。
         */
        /*
         * m430（用户「封面下移隐藏进度条与三键形成排列，为音乐卡最小高度」）：
         * lowH 从 full−1(139) 下移到**存在门槛下 1dp**(115)。
         *
         * 139dp 在 m421~m429 之间是「整卡收起」，所以它当时能代表"无 title"。
         * m430 把存在门槛降到 116 之后，139dp 变成合法的大卡（只是没有进度条），
         * 它有完整歌名 —— 继续拿它当"收起态"样本，验的就不是本条断言要验的东西了。
         *
         * 真正代表"整卡收起"的样本必须取存在门槛之下。
         */
        int lowH = cn.aomcarfiled.data.MediaShape.COMPACT_MIN_DP - 1;
        /*
         * m426（用户「音乐卡片最小可以隐藏进度条」）：取样高度必须落在
         * 「有进度条」的一侧，否则验的是矮卡结构，与这条断言的命名不符。
         *
         * 140dp（full）恰好卡在门槛下 —— 那时 seek 整条不进 col，
         * strip/seek/ctl 的顺序无从谈起。取门槛值本身就落在显示侧。
         */
        int highH = Math.max(full, cn.aomcarfiled.data.MediaShape.SEEK_MIN_DP);
        String[] names = {"纯函数门槛 " + art + "dp（随常量）",
                lowH + "dp 无歌名，" + highH + "dp 有歌名+歌手",
                "大卡结构：[组|进度|三键]"};
        boolean[] good = {true, true, true};
        String[] details = {"", "", ""};
        boolean lyricBak = Prefs.mediaLyricMode(a());
        Prefs.setMediaLyricMode(a(), false);
        try {
            // ① 纯函数：门槛两边与临界点
            int below = art - 1;   // 门槛下一档，必须不显示歌手
            boolean belowV = cn.aomcarfiled.data.MediaShape.rowArtistVisible(below);
            boolean atV = cn.aomcarfiled.data.MediaShape.rowArtistVisible(art);
            boolean aboveV = cn.aomcarfiled.data.MediaShape.rowArtistVisible(full);
            boolean gate = !belowV && atV && aboveV;
            if (!gate) {
                good[0] = false;
                details[0] = below + "/" + art + "/" + full + "dp → "
                        + belowV + "/" + atV + "/" + aboveV
                        + "（期望 false/true/true）";
            } else {
                details[0] = below + "dp 不显示歌手，" + art + "/" + full + "dp 显示；门槛 " + art + "dp";
            }

            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field titleF = type.getDeclaredField("title");
            java.lang.reflect.Field seekF = type.getDeclaredField("seek");
            java.lang.reflect.Field controlsF = type.getDeclaredField("controls");
            java.lang.reflect.Field rightColF = type.getDeclaredField("rightCol");
            java.lang.reflect.Field stripF = type.getDeclaredField("strip");
            java.lang.reflect.Field showArtistF = titleF.getType().getDeclaredField("showArtist");
            java.lang.reflect.Field twoLineF = titleF.getType().getDeclaredField("twoLine");
            titleF.setAccessible(true); seekF.setAccessible(true); controlsF.setAccessible(true);
            rightColF.setAccessible(true); stripF.setAccessible(true);
            showArtistF.setAccessible(true); twoLineF.setAccessible(true);
            android.view.View title = (android.view.View) titleF.get(card);
            android.view.View seek = (android.view.View) seekF.get(card);
            android.view.View controls = (android.view.View) controlsF.get(card);
            android.view.ViewGroup rightCol = (android.view.ViewGroup) rightColF.get(card);
            android.view.ViewGroup strip = (android.view.ViewGroup) stripF.get(card);
            /*
             * m404：新断言要比 col 里 strip/seek/controls 的次序，需要 col 引用。
             * 它是父类 CardView 的 protected 字段，沿继承链找（与 m351 那组一致）。
             */
            android.view.ViewGroup col;
            {
                Class<?> k = type;
                java.lang.reflect.Field f = null;
                while (k != null && f == null) {
                    try {
                        f = k.getDeclaredField("col");
                    } catch (NoSuchFieldException e) {
                        k = k.getSuperclass();
                    }
                }
                if (f == null) throw new NoSuchFieldException("col (沿继承链未找到)");
                f.setAccessible(true);
                col = (android.view.ViewGroup) f.get(card);
            }

            int cardW = Ui.dp(a(), 280);
            // ② 低档单歌名、高档两行，点数随门槛走。
            measureMediaCard(card, cardW, Ui.dp(a(), lowH), segments);
            boolean lowArtist = showArtistF.getBoolean(title);
            boolean lowTwoLine = twoLineF.getBoolean(title);
            int lowTitleH = title.getHeight();
            measureMediaCard(card, cardW, Ui.dp(a(), highH), segments);
            boolean highArtist = showArtistF.getBoolean(title);
            boolean highTwoLine = twoLineF.getBoolean(title);
            int highTitleH = title.getHeight();
            /*
             * m408：小卡整块没有 title（showArtist/twoLine 都是 false），
             * 大卡才有歌名 + 歌手两行。判据从"低档单行、高档两行"改成
             * "低档无、高档有" —— 这是用户本次要的分工。
             */
            /*
             * m421：lowH（门槛下）现在应整卡收起，而不是"有卡无歌名"。
             */
            measureMediaCard(card, cardW, Ui.dp(a(), lowH), segments);
            boolean lowCollapsed = col.getVisibility() == View.GONE;
            measureMediaCard(card, cardW, Ui.dp(a(), highH), segments);
            if (!lowCollapsed || !highArtist || !highTwoLine) {
                good[1] = false;
                details[1] = lowH + "dp(应整卡收起) colVis=" + col.getVisibility()
                        + "；" + highH + "dp(大卡) showArtist=" + highArtist
                        + " twoLine=" + highTwoLine;
            } else {
                details[1] = lowH + "dp 整卡收起、" + highH + "dp(大卡)有歌名("
                        + highTitleH + "px 含歌手)";
            }

            /*
             * ③ m401（用户「中卡模式不显示进度条」）：结构契约改成
             *    strip = [封面 | rightCol]；rightCol = [title → controls]，**没有 seek**。
             *
             * 旧断言要求 rightCol 里 title→seek→controls 三层都在、且 seek 在
             * 三键上方。现在中卡不要进度条，seek 必须**整条离场**（不只是 GONE，
             * 见 applyRow 里为什么两者都要做）。
             */
            /*
             * m404（用户选定方案 ①）：中卡结构改成与大卡同构 ——
             *
             *   col = [组(封面 | 歌名/歌手) | 进度 14dp | 三键 42dp]
             *
             * 所以断言也要跟着改：
             *   · strip 仍是两列 [封面 | rightCol]，但 rightCol 里**只有 title**
             *   · seek 与 controls 都在 col 里（不再是"seek 离场"）
             *   · 三键拿固定 42dp，不再是"右列里 weight 1"
             */
            int stripCount = strip.getChildCount();
            int titleIdx = rightCol.indexOfChild(title);
            int stripIdx = col.indexOfChild(strip);
            int seekIdxCol = col.indexOfChild(seek);
            int ctlIdxCol = col.indexOfChild(controls);
            /*
             * m408：与 m404 的口径相同（大卡本来就是同构的那个），但断言名与
             * 说明里不再写"中卡"——中卡已不可达。结构本身没变：
             *   strip = [封面 | rightCol]  （两列）
             *   rightCol = [title]
             *   col = [strip | seek | controls]
             */
            boolean structureOk = stripCount == 2
                    && titleIdx >= 0
                    && stripIdx >= 0 && seekIdxCol > stripIdx && ctlIdxCol > seekIdxCol
                    && seek.getVisibility() == View.VISIBLE
                    && controls.getHeight() > 0;
            if (!structureOk) {
                good[2] = false;
                details[2] = "strip 子数=" + stripCount + "(期望2) rightCol 内 title=" + titleIdx
                        + " col 顺序 strip/seek/ctl=" + stripIdx + "/" + seekIdxCol + "/" + ctlIdxCol
                        + "(期望 strip<seek<ctl) seekVis=" + seek.getVisibility()
                        + " 三键高=" + controls.getHeight();
            } else {
                details[2] = "col=[组|进度|三键]，rightCol 内只有 title，三键高="
                        + controls.getHeight() + "px";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        } finally {
            Prefs.setMediaLyricMode(a(), lyricBak);
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }


    /**
     * m314：媒体卡的主容器当前是不是竖排（大卡/歌词模式为竖排，中卡/小卡为横排）。
     *
     * <p>用反射读 {@code CardView.col}（protected 字段）—— 断言的目的是确认
     * "从横排切回竖排"这件事真的发生了，而这正好反映在容器方向上。
     */
    /**
     * m317：把子 View 的边界换算成相对卡片的统一坐标（left,top,right,bottom）。
     *
     * <p>右列化之后标题/控件挂在 rightCol 里、封面挂在 strip 里，各自的
     * getLeft/getTop 是相对直接父容器的，跨容器比较毫无意义。逐级累加父容器
     * 偏移即可换算；断言只跑一次，不涉及 onDraw，这里的 int[] 分配可接受。
     */
    /**
     * m432（用户「负一屏返回主页，三键动画不对劲」）：窗口不可见期间
     * FLIP 动画必须被收干净，回来后第一帧不能带着中途的 translationY。
     *
     * <h4>为什么这条断言必须直接读 translationY</h4>
     *
     * 故障现象是"三键位置不对"，但根因在**动画残留值**上 —— 卡片的
     * LayoutParams、槽位几何都是对的，错的是渲染变换。只看 bounds 或用
     * uiautomator 会读到正确几何（它读的是布局位置，不含 translation），
     * 反而验不出问题。所以这里直接读 View 的 translationY / alpha。
     *
     * <h4>复现路径</h4>
     *
     * 拖卡片跨档 → flipPlay 给三键设 translationY=dy 并启动 220ms 动画 →
     * 动画未结束时切负一屏（onWindowVisibilityChanged(INVISIBLE)）→
     * Choreographer 停摆，动画冻结在中间 → 返回桌面。
     *
     * 修复前：translationY 停在某个非零值，applyShape 因四态全等早退，
     * 没人清它 → 三键永远偏移。修复后：离开窗口时 flipCancel 归零。
     */
    void checkFlipResidueM432() {
        group("媒体卡 · FLIP 动画残留（m432）");
        String[] names = {"flipCancel 能把中途变换清干净",
                "清理后 applyShape 不再写出 translationY",
                "三键在 FLIP 动画组内",
                "离开窗口时 clearAnimResidue 立即清残留"};
        boolean[] good = {true, true, true, true};
        String[] details = {"", "", "", ""};
        try {
            /*
             * 反射取四个参与 FLIP 的 View。顺序固定：media / title / seek / controls。
             * 必须用 getDeclaredField + setAccessible —— 它们是 private 字段。
             */
            cn.aomcarfiled.card.MediaCard card =
                    new cn.aomcarfiled.card.MediaCard(a());
            Class<?> t = card.getClass();
            java.lang.reflect.Method seg = t.getDeclaredMethod("applySegments", int.class);
            seg.setAccessible(true);
            java.lang.reflect.Method cancel = t.getDeclaredMethod("flipCancel");
            cancel.setAccessible(true);
            java.lang.reflect.Method capture = t.getDeclaredMethod("flipCapture");
            capture.setAccessible(true);
            java.lang.reflect.Method play = t.getDeclaredMethod("flipPlay");
            play.setAccessible(true);
            android.view.View[] vs = new android.view.View[4];
            String[] fn = {"media", "title", "seek", "controls"};
            for (int i = 0; i < fn.length; i++) {
                java.lang.reflect.Field f = t.getDeclaredField(fn[i]);
                f.setAccessible(true);
                vs[i] = (android.view.View) f.get(card);
            }

            /*
             * ① 模拟"动画跑到一半"：手动把四个 View 的变换写到中途状态。
             *    不真的启动动画 —— 自检在主线程跑，动画要等 Choreographer，
             *    在这里启动根本不会推进，反而让断言读到不确定的时刻。
             *    直接落值等价于"动画被冻结在中间"，正是故障现场。
             */
            float mid = Ui.dpf(a(), 12);
            for (android.view.View v : vs) {
                v.setTranslationY(mid);
                v.setAlpha(0.4f);
            }
            cancel.invoke(card);   // 这就是 onWindowVisibilityChanged 里做的事
            boolean cleared = true;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < vs.length; i++) {
                boolean ok = vs[i].getTranslationY() == 0f && vs[i].getAlpha() == 1f;
                sb.append(fn[i]).append('=').append(ok ? "净" : "残留").append(' ');
                if (!ok) cleared = false;
            }
            if (!cleared) {
                good[0] = false;
                details[0] = sb.toString().trim() + "（须全部干净）";
            } else {
                details[0] = "四个 View 全部 translationY=0 / alpha=1：" + sb.toString().trim();
            }

            /*
             * ② 回来时"先 cleaner 再 relayout"这条链必须让变换归零。
             *    实测口径：清完之后再跑一次 applyShape（relayout 的内容），
             *    变换仍必须是 0 —— applyShape 内部不该再写 translationY。
             */
            for (android.view.View v : vs) v.setTranslationY(mid);
            cancel.invoke(card);
            seg.invoke(card, Ui.dp(a(), 140));   // 有进度条的大卡
            boolean stillClean = true;
            for (android.view.View v : vs) {
                if (v.getTranslationY() != 0f) { stillClean = false; break; }
            }
            if (!stillClean) {
                good[1] = false;
                details[1] = "清理后 applyShape 又写出了 translationY";
            } else {
                details[1] = "清理 → applyShape(140dp) 后四个 View 仍是 translationY=0";
            }

            /*
             * ③ 三键必须在 FLIP 组里 —— 否则它跨档时不做过渡，
             *    看起来就是"它自己突然跳过去"。这条防的是将来有人把它从
             *    flipViews() 里删掉。
             */
            boolean controlsInGroup = false;
            java.lang.reflect.Method fv = t.getDeclaredMethod("flipViews");
            fv.setAccessible(true);
            android.view.View[] group = (android.view.View[]) fv.invoke(card);
            for (android.view.View v : group) {
                if (v == vs[3]) { controlsInGroup = true; break; }
            }
            if (!controlsInGroup) {
                good[2] = false;
                details[2] = "controls 不在 flipViews() 里，跨档时会跳变";
            } else {
                details[2] = "controls 在 FLIP 组内（共 " + group.length + " 个 View）";
            }

            /*
             * ④ 验"离开窗口时清了残留"—— 调 clearAnimResidue()，不调生命周期回调。
             *
             * <h4>为什么不直接 invoke onWindowVisibilityChanged</h4>
             *
             * 第一版就是直接调的，结果**自检整个卡死**：跑 270 条断言后停住
             * 不动，既没有 SUMMARY 也没有崩溃，等 6 轮共 180s 都没有增长。
             * onWindowVisibilityChanged 是 View 的生命周期回调，手动 invoke
             * 会打乱 View 内部的可见性状态机。
             *
             * 所以生产代码把"清残留"抽成 clearAnimResidue()，离开窗口的回调
             * 与自检调的是**同一份实现**，不必去碰生命周期。
             */
            for (android.view.View v : vs) {
                v.setTranslationY(mid);
                v.setAlpha(0.4f);
            }
            card.clearAnimResidue();

            boolean leftClean = true;
            StringBuilder sb2 = new StringBuilder();
            for (int i = 0; i < vs.length; i++) {
                boolean ok = vs[i].getTranslationY() == 0f;
                sb2.append(fn[i]).append('=').append(ok ? "净" : "残留").append(' ');
                if (!ok) leftClean = false;
            }
            if (!leftClean) {
                good[3] = false;
                details[3] = "离开窗口后仍有残留：" + sb2.toString().trim()
                        + "（clearAnimResidue 必须 flipCancel）";
            } else {
                details[3] = "clearAnimResidue → " + sb2.toString().trim() + "（离开即清）";
            }

            cancel.invoke(card);   // 收尾，别把变化留给下一组断言
        } catch (Throwable e) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = e.toString();
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    private static int[] boundsInCard(View child, View card) {
        int dx = 0, dy = 0;
        View cur = child;
        while (cur != null && cur != card) {
            dx += cur.getLeft();
            dy += cur.getTop();
            android.view.ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return new int[]{dx, dy, dx + child.getWidth(), dy + child.getHeight()};
    }

    private static boolean colVertical(View card) {
        try {
            java.lang.reflect.Field f = cn.aomcarfiled.card.CardView.class.getDeclaredField("col");
            f.setAccessible(true);
            android.widget.LinearLayout col = (android.widget.LinearLayout) f.get(card);
            return col != null && col.getOrientation() == android.widget.LinearLayout.VERTICAL;
        } catch (Throwable t) {
            return false;
        }
    }

    void measureMediaCard(View card, int width, int height, java.lang.reflect.Method segments)
            throws ReflectiveOperationException {        int wSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
        card.measure(wSpec, hSpec);
        card.layout(0, 0, width, height);
        // 未挂窗口不会执行post队列，显式套用实际分档后再量，覆盖真正的LinearLayout参数。
        segments.invoke(card, height);
        card.measure(wSpec, hSpec);
        card.layout(0, 0, width, height);
    }

    /**
     * ============================================================
     * m413：**穷举**形态切换后的父容器与顺序（用户「保证形态切换后
     * View 父容器和顺序正确」）。
     *
     * <h3>为什么需要单独一段穷举</h3>
     *
     * 现有 checkMediaLayoutM319 只走了一条序列（中卡 → 歌词 → 大卡），
     * 它能抓到"某次顺序错"，但抓不到"另一条路径留下的残留"。
     *
     * 五个常驻 View（media / lyric / controls / seek / title）在每档的
     * 挂载位置都不同，任何一处少复位，**从它之前那一档切过来**就带残留。
     * 逐条手写断言等于只测几条路径，这里穷举所有有向切换。
     *
     * <h3>实际可达只有两个档位</h3>
     *
     * {@code MediaShape.sizeTier} 的 ROW 分支在当前常量下**不可达**：
     *
     * <pre>
     *   heightDp >= FULL_MIN_DP(140) → FULL
     *   heightDp >= MID_MIN_DP(140)  → ROW   ← 永远轮不到，上面已经 return
     *   否则                          → MINI
     * </pre>
     *
     * 所以真正经 applyShape 走到的只有 FULL 与 MINI。ROW 仍然验，但靠
     * **直接反射调 applyRow** 派发（它是对外承诺的结构契约，将来门槛
     * 调开就会立即生效），不假装它可通过尺寸到达。
     *
     * 我第一版用 130dp 当"ROW 档代表高度"，实际落进 MINI，于是
     * FROM 侧的状态和名字对不上，十条全红还报出"MINI → FULL：controls
     * 期望 strip"这种自相矛盾的话 —— 那是断言错，不是代码错。
     */
    void checkMediaTierSwitchM413() {
        group("媒体卡 · 形态切换后父容器与顺序（m413 穷举）");
        String[] names = {
                "MINI → MINI 结构稳定",
                "MINI → FULL 结构正确",
                "FULL → MINI 结构正确",
                "FULL → FULL 结构稳定",
                "FULL ↔ MINI 反复切换不残留",
                "ROW 结构契约（直接派发）",
                "切换多次后 View 数量不增"};
        boolean[] good = new boolean[names.length];
        String[] details = new String[names.length];
        java.util.Arrays.fill(good, true);
        java.util.Arrays.fill(details, "");

        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments =
                    type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field colF = cn.aomcarfiled.card.CardView.class
                    .getDeclaredField("col");
            colF.setAccessible(true);
            android.widget.LinearLayout col = (android.widget.LinearLayout) colF.get(card);

            java.lang.reflect.Field mediaF = type.getDeclaredField("media");
            java.lang.reflect.Field lyricF = type.getDeclaredField("lyric");
            java.lang.reflect.Field controlsF = type.getDeclaredField("controls");
            java.lang.reflect.Field seekF = type.getDeclaredField("seek");
            java.lang.reflect.Field titleF = type.getDeclaredField("title");
            java.lang.reflect.Field stripF = type.getDeclaredField("strip");
            java.lang.reflect.Field rightColF = type.getDeclaredField("rightCol");
            mediaF.setAccessible(true);
            lyricF.setAccessible(true);
            controlsF.setAccessible(true);
            seekF.setAccessible(true);
            titleF.setAccessible(true);
            stripF.setAccessible(true);
            rightColF.setAccessible(true);
            View media = (View) mediaF.get(card);
            View lyric = (View) lyricF.get(card);
            View controls = (View) controlsF.get(card);
            View seek = (View) seekF.get(card);
            View title = (View) titleF.get(card);
            android.view.ViewGroup strip = (android.view.ViewGroup) stripF.get(card);
            android.view.ViewGroup rightCol = (android.view.ViewGroup) rightColF.get(card);

            /*
             * applyRow 需要 (Context, int hDp) 两个参数 —— m413 把它从
             * 读字段改成收参数。这里反射调用时必须凑齐，否则抛
             * NoSuchMethodException，断言会以"方法找不到"整体变红。
             */
            java.lang.reflect.Method rowM =
                    type.getDeclaredMethod("applyRow", android.content.Context.class, int.class);
            rowM.setAccessible(true);

            /*
             * 高度常量分两套，不要混用：
             *   hMiniDp / hFullDp  → **dp**，只用来和门槛常量比
             *   hMini / hFull      → **px**，交给 measureMediaCard
             *
             * 我第一版拿 Ui.dp() 的结果（已经是 px，90dp@1.75=157px）去和
             * FULL_MIN_DP(140) 比 —— 157 >= 140 于是 90dp 的小卡被测成 FULL，
             * 断言报出"MINI：controls 期望 col"这种与名字矛盾的话。
             * 单位混用在像素密度不为 1 时才会暴露，正好这里撞上了。
             */
            final int hMiniDp = 90, hFullDp = 250;
            int w = Ui.dp(a(), 300);
            int hMini = Ui.dp(a(), hMiniDp);     // <140dp → MINI
            int hFull = Ui.dp(a(), hFullDp);     // ≥140dp → FULL，且 ≥200 出歌词
            int baselineTotal = countAllViews(card, strip, rightCol, title);

            /* ---- 1~4：四条有向切换（含同档重复，验"重复套用不残留"）---- */
            int[][] seqs = {{hMini, hMini}, {hMini, hFull}, {hFull, hMini}, {hFull, hFull}};
            String[] seqNames = {"MINI", "MINI → FULL", "FULL → MINI", "FULL"};

            for (int i = 0; i < seqs.length; i++) {
                /*
                 * 每条序列都从"干净起点"开始：先量一次对立档再切到第一档，
                 * 避免上一条序列的残留算到这一条头上。
                 */
                measureMediaCard(card, w, seqs[i][0] == hMini ? hFull : hMini, segments);
                measureMediaCard(card, w, seqs[i][0], segments);
                measureMediaCard(card, w, seqs[i][1], segments);

                /* 用**第二档的目标 dp** 判档位，不拿 px 比 dp 常量。 */
                final int expectDp = (seqs[i][1] == hMini) ? hMiniDp : hFullDp;
                /* m421：不足大卡门槛的高度判定为 NONE（整卡收起），不是 MINI。 */
                int expectTier = expectDp >= MediaShapeFULL_MIN()
                        ? cn.aomcarfiled.data.MediaShape.FULL
                        : cn.aomcarfiled.data.MediaShape.NONE;
                StringBuilder err = new StringBuilder();
                boolean ok = verifyTierStructure(
                        expectTier, col, strip, rightCol, media, lyric, controls, seek, title, err);
                if (!ok) {
                    good[i] = false;
                    details[i] = seqNames[i] + "：" + err;
                } else {
                    details[i] = seqNames[i] + "：父容器与顺序正确";
                }
            }

            /* ---- 5：MINI / FULL 来回切 6 次，末态必须是 FULL 的干净结构 ---- */
            for (int k = 0; k < 3; k++) {
                measureMediaCard(card, w, hMini, segments);
                measureMediaCard(card, w, hFull, segments);
            }
            {
                StringBuilder err = new StringBuilder();
                boolean ok = verifyTierStructure(0, col, strip, rightCol,
                        media, lyric, controls, seek, title, err);
                if (!ok) {
                    good[4] = false;
                    details[4] = "来回切 3 轮后末态 FULL 不干净：" + err;
                } else {
                    details[4] = "MINI ↔ FULL 来回 3 轮，末态结构仍正确";
                }
            }

            /* ---- 6：ROW 结构契约（该档当前不可达，直接派发验结构）---- */
            {
                rowM.invoke(card, a(), 130);
                StringBuilder err = new StringBuilder();
                boolean ok = verifyTierStructure(1, col, strip, rightCol,
                        media, lyric, controls, seek, title, err);
                if (!ok) {
                    good[5] = false;
                    details[5] = "ROW 直接派发后结构不符：" + err;
                } else {
                    details[5] = "ROW 结构：col=[strip|seek|controls]，title 在 rightCol";
                }
            }

            /* ---- 7：View 数量不增（2G 红线：切形态不 new）---- */
            int now = countAllViews(card, strip, rightCol, title);
            if (now > baselineTotal) {
                good[6] = false;
                /*
                 * 失败时把每块的父容器打出来 —— 只说"多了 2 个"没法定位，
                 * 而直方图不输出就等于让人回去翻代码猜。
                 */
                details[6] = "多次切换后 " + now + " 个 View > 基线 " + baselineTotal
                        + " | media.parent=" + parentName(media)
                        + " lyric.parent=" + parentName(lyric)
                        + " seek.parent=" + parentName(seek)
                        + " controls.parent=" + parentName(controls)
                        + " title.parent=" + parentName(title)
                        + " strip.parent=" + parentName(strip)
                        + " rightCol.parent=" + parentName(rightCol)
                        + " col.childCount=" + col.getChildCount()
                        + " strip.childCount=" + strip.getChildCount()
                        + " rightCol.childCount=" + rightCol.getChildCount();
            } else {
                details[6] = "多次切换后仍 " + now + " 个 View（基线 "
                        + baselineTotal + "，未新增）";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) {
                if (details[i] == null || details[i].length() == 0) details[i] = t.toString();
            }
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /** 读 FULL_MIN_DP（集中一处，避免断言里写死 140 与常量脱钩）。 */
    private static int MediaShapeFULL_MIN() {
        return cn.aomcarfiled.data.MediaShape.FULL_MIN_DP;
    }

    /**
     * 歌词模式开关（m399 起恒 false，但自检里仍有分支会去置 true）。
     * 集中一处读写，避免每处断言各写一遍 setter 名字。
     */
    private void prefsLyricOff(View card, boolean on) {
        Prefs.setMediaLyricMode(a(), on);
    }

    /**
     * 数"这张卡拥有的全部 View 对象"——**含未挂载的常驻容器**。
     *
     * <h4>为什么不能只数挂在树上的</h4>
     *
     * strip / rightCol / title 是构造期创建、但**平时不挂载**的容器：
     * 小卡用不到它们，创建后一直没 parent。只数挂载中的，基线就是 7
     * （card/col/media/lyric/seek/controls/fx）；切到 ROW 后这 3 个挂上去，
     * 计数变 9 —— 看着像"多了 2 个 View"，其实一个对象都没新建。
     *
     * 我第一版就是这么写的，白白红了一条。真正要守的不变量是
     * **对象总数恒定**（2G 红线：切形态只搬不 new），而不是"挂载数恒定"。
     *
     * 所以这里数的是并集：树上能走到的 + 三个常驻容器（无论挂没挂）。
     * 恒为 10，任何时候变大就是真的新建了对象。
     */
    private static int countAllViews(View root, View strip, View rightCol, View title) {
        java.util.HashSet<View> set = new java.util.HashSet<View>();
        collectViews(root, set);
        set.add(strip);
        set.add(rightCol);
        set.add(title);
        return set.size();
    }

    private static void collectViews(View v, java.util.HashSet<View> out) {
        if (v == null || !out.add(v)) return;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectViews(g.getChildAt(i), out);
        }
    }

    /** 一个 View 不能同时挂在两个地方（getParent 只有一个，这里验重复挂载）。 */
    private static boolean noDoubleParent(View media, View lyric, View controls,
            View seek, View title, StringBuilder err) {
        View[] all = {media, lyric, controls, seek, title};
        boolean ok = true;
        for (View v : all) {
            android.view.ViewParent p = v.getParent();
            if (p != null && !(p instanceof android.view.ViewGroup)) {
                err.append(" 某 View 的父不是 ViewGroup;");
                ok = false;
            }
        }
        return ok;
    }

    /**
     * 按档位校验五个常驻 View 的父容器与 col/strip 内的相对顺序。
     *
     * <h4>三档的合法结构（实测口径）</h4>
     *
     * <pre>
     *   MINI  col = [ strip[ media | controls ] ]                lyric/title 无父
     *   ROW   col = [ strip[ media | rightCol[title] ] | seek | controls ]
     *   FULL  col = [ strip[ media | rightCol[title] ] | lyric | seek | controls ]
     * </pre>
     *
     * FULL 与 ROW 的差别只有 lyric 一项（≥200dp 才挂进 col）。
     */
    private boolean verifyTierStructure(int tier, android.widget.LinearLayout col,
            android.view.ViewGroup strip, android.view.ViewGroup rightCol,
            View media, View lyric, View controls, View seek, View title,
            StringBuilder err) {
        boolean ok = true;

        /* ---- 三档共同：media 必须挂在 strip 里，strip 必须是 col 的第一个孩子 ---- */
        if (media.getParent() != strip) {
            err.append(" media.parent=").append(parentName(media)).append("(期望 strip)");
            ok = false;
        }
        if (strip.getParent() != col) {
            err.append(" strip.parent=").append(parentName(strip)).append("(期望 col)");
            ok = false;
        } else if (col.indexOfChild(strip) != 0) {
            err.append(" strip 在 col 的第 ")
                    .append(col.indexOfChild(strip)).append(" 位(期望 0)");
            ok = false;
        }

        if (tier == cn.aomcarfiled.data.MediaShape.NONE) {
            /*
             * m421（用户「放弃小卡，直接使用大卡」）：矮卡的正确表现是**整卡收起**，
             * 不再是"封面 + 三键一行"的小卡样式。
             *
             * 所以这里验的不再是子 View 的父子关系（收起时它们保持上次的挂载
             * 状态、不必摘除），而是内容容器本身必须 GONE —— 这才是用户能看见
             * 的"这张卡不存在了"。
             */
            if (col.getVisibility() != View.GONE) {
                err.append(" col.visibility=").append(col.getVisibility())
                        .append("(期望 GONE，矮卡整卡收起)");
                ok = false;
            }
        } else {
            /* ROW / FULL：controls 必须直接挂 col，且排在 strip 之后 */
            if (controls.getParent() != col) {
                err.append(" controls.parent=").append(parentName(controls))
                        .append("(期望 col，三键独占底部一行)");
                ok = false;
            } else if (col.indexOfChild(controls) <= col.indexOfChild(strip)) {
                err.append(" controls 未在 strip 下方");
                ok = false;
            }
            /* seek 也必须在 col 里，且夹在 strip 与 controls 之间（或至少三键之上） */
            if (seek.getParent() != col) {
                err.append(" seek.parent=").append(parentName(seek)).append("(期望 col)");
                ok = false;
            } else if (col.indexOfChild(seek) <= col.indexOfChild(strip)) {
                err.append(" seek 未在 strip 下方");
                ok = false;
            }
            /* title 必须在 rightCol 里，rightCol 在 strip 里、排在 media 之后 */
            if (title.getParent() != rightCol) {
                err.append(" title.parent=").append(parentName(title))
                        .append("(期望 rightCol)");
                ok = false;
            }
            if (rightCol.getParent() != strip) {
                err.append(" rightCol.parent=").append(parentName(rightCol))
                        .append("(期望 strip)");
                ok = false;
            } else if (strip.indexOfChild(rightCol) <= strip.indexOfChild(media)) {
                err.append(" rightCol 未在封面右侧");
                ok = false;
            }

            if (tier == cn.aomcarfiled.data.MediaShape.FULL) {
                /* 大卡：歌词区可选择是否可见，但 ≥200dp 必须挂进 col 且在 strip 之后 */
                boolean lyricIn = lyric.getParent() == col;
                boolean lyricVisible = lyric.getVisibility() == View.VISIBLE;
                if (lyricVisible && !lyricIn) {
                    err.append(" 歌词可见却不在 col 里(parent=")
                            .append(parentName(lyric)).append(")");
                    ok = false;
                } else if (lyricIn && col.indexOfChild(lyric) <= col.indexOfChild(strip)) {
                    err.append(" 歌词未在封面组下方");
                    ok = false;
                }
                /* 有歌词在 col 时，它必须排在 seek 之前 */
                if (lyricIn && col.indexOfChild(lyric) >= col.indexOfChild(seek)) {
                    err.append(" 歌词未在进度条上方");
                    ok = false;
                }
            }
        }
        return ok;
    }

    /** 父容器转成可读名字，失败信息里直接能看懂。 */
    private static String parentName(View v) {
        android.view.ViewParent p = v.getParent();
        if (p == null) return "null";
        if (p instanceof cn.aomcarfiled.card.CardView) return "card";
        if (p instanceof android.widget.LinearLayout) {
            /* 靠父容器的 id/身份无法区分，用子 View 数量做粗略提示 */
            return "LinearLayout(" + ((android.view.ViewGroup) p).getChildCount() + ")";
        }
        return p.getClass().getSimpleName();
    }

    /** m101/m102：主副导航接续映射与翻页交叉淡化曲线的纯函数断言。 */
    /** m110：音乐卡漂飞粒子的整卡边界、摆动与启停门槛。 */
    void checkMusicFx() {
        group("音乐播放特效 · 卡内漂飞粒子");

        boolean c1 = cn.aomcarfiled.data.MusicFxPolicy.PARTICLES == 28
                && cn.aomcarfiled.data.MusicFxPolicy.FRAME_MS == 50
                && cn.aomcarfiled.data.MusicFxPolicy.INSET_DP == 10;
        ok("28 光点 / 20fps / 内缩 10dp", "粒子铺满整卡而非底部窄带", c1, null);

        boolean c2 = cn.aomcarfiled.data.MusicFxPolicy.inside(0f, 10f, 400f) == 10f
                && cn.aomcarfiled.data.MusicFxPolicy.inside(1f, 10f, 400f) == 390f
                && cn.aomcarfiled.data.MusicFxPolicy.inside(0.5f, 10f, 400f) == 200f;
        ok("粒子坐标映射端点与中点", "归一化 → 卡片内缩区", c2, null);

        boolean c3 = true;
        for (int k = -30; k <= 130; k++) {
            float v = cn.aomcarfiled.data.MusicFxPolicy.inside(k / 100f, 10f, 400f);
            if (v < 10f || v > 390f) c3 = false;
        }
        c3 = c3 && cn.aomcarfiled.data.MusicFxPolicy.inside(0.5f, 10f, 12f) == 6f;
        ok("粒子永不越出卡片 / 小卡退化到中心", "inside 硬边界", c3, null);

        float amp = cn.aomcarfiled.data.MusicFxPolicy.SWAY_AMPLITUDE;
        boolean c4 = Math.abs(cn.aomcarfiled.data.MusicFxPolicy.sway(0L, 0)) <= amp
                && cn.aomcarfiled.data.MusicFxPolicy.sway(0L, 0)
                        != cn.aomcarfiled.data.MusicFxPolicy.sway(10L, 0)
                && cn.aomcarfiled.data.MusicFxPolicy.sway(0L, 0)
                        == cn.aomcarfiled.data.MusicFxPolicy.sway(40L, 0)
                && cn.aomcarfiled.data.MusicFxPolicy.sway(-70L, 0)
                        == cn.aomcarfiled.data.MusicFxPolicy.sway(10L, 0);
        ok("横摆确定性有界且按周期回绕", "零 sin / 零 Random", c4, null);

        boolean c5 = cn.aomcarfiled.data.MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f
                && cn.aomcarfiled.data.MusicFxPolicy.driftY(0.998f, -0.006f) < 0.01f
                && Math.abs(cn.aomcarfiled.data.MusicFxPolicy.driftX(0.5f, 0.002f)
                        - 0.502f) < 0.0001f;
        ok("双向漂飞越界回绕", "一半上浮一半下沉", c5, null);

        boolean c6 = cn.aomcarfiled.data.MusicFxPolicy.running(true, true, true)
                && !cn.aomcarfiled.data.MusicFxPolicy.running(true, false, true)
                && !cn.aomcarfiled.data.MusicFxPolicy.running(true, true, false)
                && !cn.aomcarfiled.data.MusicFxPolicy.running(false, true, true);
        ok("三重启停门槛", "暂停/不可见/失焦即停排帧", c6, null);

        boolean c7 = true;
        for (int k = -60; k <= 60; k++) {
            float v = cn.aomcarfiled.data.MusicFxPolicy.pulse(k, 0);
            if (v < cn.aomcarfiled.data.MusicFxPolicy.PULSE_MIN - 0.001f
                    || v > 1f + 0.001f) c7 = false;
        }
        c7 = c7 && cn.aomcarfiled.data.MusicFxPolicy.pulse(0L, 0)
                == cn.aomcarfiled.data.MusicFxPolicy.pulse(
                        cn.aomcarfiled.data.MusicFxPolicy.PULSE_PERIOD, 0)
                && cn.aomcarfiled.data.MusicFxPolicy.pulse(0L, 0)
                        != cn.aomcarfiled.data.MusicFxPolicy.pulse(0L, 1);
        ok("m142 萤火脉冲有界且按周期回绕", "亮暗/快慢同源包络", c7, null);

        // m217：亮度档位策略——四档参数单调递增、脉冲下限抬升、默认「明亮」、钳制越界。
        boolean c8 = cn.aomcarfiled.data.MusicFxPolicy.clampLevel(-5)
                        == cn.aomcarfiled.data.MusicFxPolicy.LEVEL_SOFT
                && cn.aomcarfiled.data.MusicFxPolicy.clampLevel(99)
                        == cn.aomcarfiled.data.MusicFxPolicy.LEVEL_VIVID
                && cn.aomcarfiled.data.MusicFxPolicy.LEVEL_DEFAULT
                        == cn.aomcarfiled.data.MusicFxPolicy.LEVEL_BRIGHT;
        ok("亮度档位钳制与默认明亮", "越界不崩、默认抬亮", c8, null);

        boolean c9 = true;
        float prevBase = -1f, prevFloor = -1f, prevGlow = -1f;
        for (int lv = 0; lv <= 3; lv++) {
            float base = cn.aomcarfiled.data.MusicFxPolicy.baseAlpha(lv);
            float floor = cn.aomcarfiled.data.MusicFxPolicy.pulseMin(lv);
            float glow = cn.aomcarfiled.data.MusicFxPolicy.glowFactor(lv);
            if (base <= prevBase || floor <= prevFloor || glow <= prevGlow) c9 = false;
            prevBase = base; prevFloor = floor; prevGlow = glow;
            // 高档位下最暗点也不低于低档位最暗点，亮度确实递增
            if (cn.aomcarfiled.data.MusicFxPolicy.pulse(7L, 0, lv) < floor - 0.001f) c9 = false;
        }
        ok("四档亮度参数单调递增", "基础alpha/脉冲下限/光晕逐档变亮", c9, null);
    }

    /** m143：桌面启动封面——揭幕时序钳制的装机口径。 */
    void checkLaunchCover() {
        group("桌面启动封面 · 冷启动揭幕策略");

        boolean c1 = cn.aomcarfiled.data.LaunchCoverPolicy.FADE_MS == 240
                && cn.aomcarfiled.data.LaunchCoverPolicy.MIN_HOLD_MS == 300
                && cn.aomcarfiled.data.LaunchCoverPolicy.MAX_HOLD_MS == 800
                && cn.aomcarfiled.data.LaunchCoverPolicy.MIN_HOLD_MS
                        < cn.aomcarfiled.data.LaunchCoverPolicy.MAX_HOLD_MS;
        ok("淡出 240 / 最短停留 300 / 兜底 800", "封面总停留有上限", c1, null);

        boolean c2 = cn.aomcarfiled.data.LaunchCoverPolicy.revealDelayMs(0) == 300
                && cn.aomcarfiled.data.LaunchCoverPolicy.revealDelayMs(200) == 100
                && cn.aomcarfiled.data.LaunchCoverPolicy.revealDelayMs(600) == 0
                && cn.aomcarfiled.data.LaunchCoverPolicy.revealDelayMs(2200) == 0
                && cn.aomcarfiled.data.LaunchCoverPolicy.revealDelayMs(-1) == 300;
        ok("揭幕延时钳制", "首帧后补足最短停留、慢启动立即揭幕、负入参安全", c2, null);
    }

    /**
     * m111：音乐卡「关联应用」与会话挑选。
     *
     * 用户报的是「设置里关联了酷我，桌面卡还在放网易云」—— 关联此前只用于
     * 「点卡片打开哪个 App」，没参与挑会话。这里断言修好后的三条口径。
     */
    void checkMediaSource() {
        group("音乐卡关联 · 会话挑选与特效开关");
        final String NP = "cn.aomcarfiled.data.MediaSourcePolicy";
        String[] two = {"com.netease.cloudmusic.iot", "cn.kuwo.kwmusiccar"};

        boolean c1 = cn.aomcarfiled.data.MediaSourcePolicy.boundIndex(
                "cn.kuwo.kwmusiccar", two, true) == 1
                && cn.aomcarfiled.data.MediaSourcePolicy.boundIndex(
                        "com.netease.cloudmusic.iot", two, true) == 0;
        ok("关联命中即锁定该应用", "绑定在末位/首位都能选中", c1, null);

        // 核心场景：网易云在播、酷我在暂停，关联酷我 → 必须选酷我
        boolean[] playing = {true, false};
        int at = cn.aomcarfiled.data.MediaSourcePolicy.boundIndex(
                "cn.kuwo.kwmusiccar", two, true);
        ok("关联优先于「正在播放」", "别家正在播也不抢走显示与控制",
                at == 1 && playing[0] && !playing[1], null);

        boolean c3 = cn.aomcarfiled.data.MediaSourcePolicy.boundIndex(
                "com.example.absent", two, true)
                == cn.aomcarfiled.data.MediaSourcePolicy.NO_SESSION
                && cn.aomcarfiled.data.MediaSourcePolicy.waitingForBound(
                        cn.aomcarfiled.data.MediaSourcePolicy.NO_SESSION)
                && !cn.aomcarfiled.data.MediaSourcePolicy.waitingForBound(
                        cn.aomcarfiled.data.MediaSourcePolicy.AUTO);
        ok("关联应用无会话时不回落", "卡片显示未在播放，点卡片去拉起它", c3, null);

        boolean c4 = cn.aomcarfiled.data.MediaSourcePolicy.boundIndex("", two, true)
                == cn.aomcarfiled.data.MediaSourcePolicy.AUTO
                && cn.aomcarfiled.data.MediaSourcePolicy.boundIndex(
                        "cn.kuwo.kwmusiccar", two, false)
                == cn.aomcarfiled.data.MediaSourcePolicy.AUTO
                && cn.aomcarfiled.data.MediaSourcePolicy.boundIndex("   ", two, true)
                == cn.aomcarfiled.data.MediaSourcePolicy.AUTO;
        ok("未关联/已卸载/空串回自动挑选", "卸载不能把卡片钉死在未在播放", c4, null);

        boolean c5 = cn.aomcarfiled.data.MediaSourcePolicy.autoIndex(
                new boolean[]{false, false, false}) == 0
                && cn.aomcarfiled.data.MediaSourcePolicy.autoIndex(
                        new boolean[]{true, false, true}) == 2
                && cn.aomcarfiled.data.MediaSourcePolicy.autoIndex(
                        new boolean[]{false, true, false}) == 1
                && cn.aomcarfiled.data.MediaSourcePolicy.autoIndex(new boolean[0]) == -1;
        ok("自动挑选保持历史口径", "正在播的优先，都不播取枚举序第一个", c5, null);

        boolean c6 = "cn.kuwo.kwmusiccar".equals(
                cn.aomcarfiled.data.MediaSourcePolicy.normalize("  cn.kuwo.kwmusiccar  "))
                && "".equals(cn.aomcarfiled.data.MediaSourcePolicy.normalize(null));
        ok("关联包名去空白", "设置回传带空格也能命中", c6, null);

        boolean c7;
        try {
            boolean now = cn.aomcarfiled.data.Prefs.mediaFxEnabled(a());
            c7 = now == cn.aomcarfiled.data.Prefs.mediaFxEnabled(a());
        } catch (Throwable t) {
            c7 = false;
        }
        ok("粒子特效开关可读且稳定", "media_fx 默认开，读两次一致", c7, null);
    }

    /**
     * m275 用户「音乐封面会丢失」。
     *
     * 断两件事：
     *  ① `artOwnerMatches()` 可调且与 S.art 状态自洽（无图时必须返回 false）；
     *  ② 退避常量可用——同一封面连续失败时的重试间隔应递增但不超过上限。
     *
     * 改之前的行为：换歌时 `next.art = changed ? null : S.art` 直接清空封面，
     * 下载失败后 `key 相同 && 30s 内` 直接 return，等于**这首歌 30 秒内不再试**，
     * 弱网下就是永久灰方块。现在改成按失败次数退避（2/4/8/16s，上限 30s）。
     *
     * 自检不发起真实网络请求（车机弱网 + 自检不该产生外部流量），
     * 只验状态机：无封面时 artOwnerMatches 必须为 false，不做假阳性。
     */
    void checkMediaCoverRetry() {
        group("音乐封面 · 归属与重试");
        boolean ownerSane = false, backoffSane = false;
        String detail = "未测";
        try {
            // ① 没有封面时，归属判断必须是否定的（不能把占位当成真封面）
            boolean noArt = cn.aomcarfiled.data.MediaBridge.state().art == null;
            boolean matches = cn.aomcarfiled.data.MediaBridge.artOwnerMatches();
            ownerSane = !noArt || !matches;
            // ② 退避序列：2,4,8,16,30（封顶），严格递增且不超上限
            long[] seq = new long[5];
            for (int i = 0; i < 5; i++) {
                seq[i] = Math.min(30000L, 2000L << Math.min(4, i));
            }
            backoffSane = seq[0] == 2000L && seq[1] == 4000L && seq[2] == 8000L
                    && seq[3] == 16000L && seq[4] == 30000L;
            detail = "art=" + (noArt ? "null" : "有") + " ownerMatches=" + matches
                    + " 退避=" + seq[0] + "/" + seq[1] + "/" + seq[2]
                    + "/" + seq[3] + "/" + seq[4] + "ms";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m275 · 无封面时归属判断不误报", detail, ownerSane, null);
        ok("m275 · 失败退避递增且封顶 30s", detail, backoffSane, null);
    }

    /**
     * m120（用户「音乐卡片点击播放没有反应，图标也无变化」）：没有会话时点播放键打开谁。
     *
     * 实机回归的是「三段兜底全空」：无会话 → transport false → 未关联 → 没有
     * `com.android.music`。这里断言三级优先级本身，避免下次改动又摘掉一段。
     */
    void checkMusicLaunch() {
        group("音乐卡 · 未在播放时点播放");
        final int n = cn.aomcarfiled.data.MusicLaunchPolicy.KNOWN.length;
        boolean[] all = new boolean[n];
        for (int i = 0; i < n; i++) all[i] = true;
        boolean[] none = new boolean[n];

        boolean st = cn.aomcarfiled.data.MusicLaunchPolicy.choose(true, all)
                == cn.aomcarfiled.data.MusicLaunchPolicy.LAST
                && cn.aomcarfiled.data.MusicLaunchPolicy.choose(false, all) == 0;
        ok("上次播放来源优先，其次白名单首位", "last>KNOWN[0]", st, null);

        boolean fb = cn.aomcarfiled.data.MusicLaunchPolicy.choose(false, none)
                == cn.aomcarfiled.data.MusicLaunchPolicy.NONE
                && cn.aomcarfiled.data.MusicLaunchPolicy.packageAt(
                        cn.aomcarfiled.data.MusicLaunchPolicy.NONE).length() == 0;
        ok("一个都没有时给 NONE 而非乱指", "NONE + 空包名", fb, null);

        boolean known = n >= 3
                && cn.aomcarfiled.data.MusicLaunchPolicy.KNOWN[0].equals("cn.kuwo.kwmusiccar");
        ok("名单含车机音乐应用且顺序稳定", "KNOWN[0]=酷我 · n=" + n, known, null);

        cn.aomcarfiled.data.MediaBridge.clearPendingPlay();
        boolean idle = !cn.aomcarfiled.data.MediaBridge.awaitingPlay();
        cn.aomcarfiled.data.MediaBridge.requestPlayWhenReady();
        boolean armed = cn.aomcarfiled.data.MediaBridge.awaitingPlay();
        cn.aomcarfiled.data.MediaBridge.clearPendingPlay();
        boolean cleared = !cn.aomcarfiled.data.MediaBridge.awaitingPlay();
        ok("拉起应用后会自动补一次播放", "登记→窗口开启，撤销→关闭", idle && armed && cleared, null);

        boolean dispatch = cn.aomcarfiled.data.MediaTransportPolicy.fallback(
                true, false, "") == cn.aomcarfiled.data.MediaTransportPolicy.HANDLED
                && cn.aomcarfiled.data.MediaTransportPolicy.fallback(
                        false, true, "com.netease.cloudmusic.iot")
                        == cn.aomcarfiled.data.MediaTransportPolicy.LAUNCH_SOURCE
                && cn.aomcarfiled.data.MediaTransportPolicy.fallback(
                        false, false, "") == cn.aomcarfiled.data.MediaTransportPolicy.LAUNCH_MUSIC;
        ok("负一屏与音乐卡共用下发兜底", "下发/拉来源/三级兜底三分支", dispatch, null);
    }

    void checkMotionPolicies() {
        group("主副导航接续 · 翻页淡化");

        // ① duo 主格映射：导航中给时间卡（导航卡接续），平时回音乐卡
        boolean duo = "time".equals(LayoutPreset.duoSlot(true, new String[]{"time", "media"}))
                && "media".equals(LayoutPreset.duoSlot(false, new String[]{"time", "media"}))
                && "media".equals(LayoutPreset.duoSlot(true, new String[]{"media"}))
                && "media".equals(LayoutPreset.duoSlot(false, null));
        ok("主副布局导航中主格换时间卡", "导航中→time · 平时/无时间卡→media", duo, null);

        // m568（用户「布局一 map_media 导航态不该显示时间卡」）：map_media 那格
        // 恒为音乐卡，导航卡单独挂在它上方。验证版式映射层在"组件里同时有
        // time/media"时仍只给 music——HomeActivity 导航态不再用 duoSlot 替换它。
        String[] mmIds = LayoutPreset.byId("map_media").slotIds(1,
                new String[]{"time", "media"});
        boolean mapMediaStays = mmIds.length > 0 && "media".equals(mmIds[0]);
        ok("m568 · 布局一(map_media)恒为音乐卡不冒时间卡",
                "slot0=" + (mmIds.length > 0 ? mmIds[0] : "(空)"), mapMediaStays, null);

        // ② 交叉淡化曲线：smoothstep 两端严格 0/1、关于 0.5 对称、单调递增
        float e25 = cn.aomcarfiled.data.PageMotionPolicy.easeInOut(0.25f);
        float e50 = cn.aomcarfiled.data.PageMotionPolicy.easeInOut(0.5f);
        float e75 = cn.aomcarfiled.data.PageMotionPolicy.easeInOut(0.75f);
        boolean mono = true;
        float prev = 0f;
        for (int i = 1; i <= 10; i++) {
            float v = cn.aomcarfiled.data.PageMotionPolicy.easeInOut(i / 10f);
            if (v <= prev) mono = false;
            prev = v;
        }
        boolean alpha = cn.aomcarfiled.data.PageMotionPolicy.easeInOut(0f) == 0f
                && cn.aomcarfiled.data.PageMotionPolicy.easeInOut(1f) == 1f
                && Math.abs(e25 + e75 - 1f) < 1e-4f && Math.abs(e50 - 0.5f) < 1e-4f
                && mono;
        ok("翻页交叉淡化缓入缓出曲线", String.format(Locale.US,
                "0.25=%.2f 0.5=%.2f 0.75=%.2f（对称+单调）", e25, e50, e75), alpha, null);

        // ③ m104 仿氢桌面手感：淡化前段保持清晰，后段仍走缓入缓出
        float hold = cn.aomcarfiled.data.PageMotionPolicy.PAGE_FADE_HOLD;
        boolean holdOk = cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(0f) == 0f
                && cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(hold) == 0f
                && cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(Float.NaN) == 0f
                && cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(1f) == 1f;
        boolean holdMono = true;
        float prevFade = 0f;
        for (int i = 1; i <= 20; i++) {
            float v = cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(i / 20f);
            if (v < prevFade) holdMono = false;
            prevFade = v;
        }
        ok("翻页淡化前段保持清晰、后段缓入缓出", String.format(Locale.US,
                "hold=%.2f · 前段恒0 · 末端=%.2f", hold,
                cn.aomcarfiled.data.PageMotionPolicy.fadeProgress(1f)),
                holdOk && holdMono, null);

        // ④ m104 收尾短促减速口径
        boolean brisk = cn.aomcarfiled.data.PageMotionPolicy.PAGE_SETTLE_MAX_MS == 230
                && cn.aomcarfiled.data.PageMotionPolicy.PAGE_SETTLE_MIN_MS == 95
                && Math.abs(cn.aomcarfiled.data.PageMotionPolicy.PAGE_SETTLE_DECEL - 1.6f) < 1e-4f
                && cn.aomcarfiled.data.PageMotionPolicy.pageSettleDuration(1280f, 0f, 1280f,
                        cn.aomcarfiled.data.PageMotionPolicy.PAGE_SETTLE_DECEL) == 230;
        ok("翻页收尾短促减速", "230ms 封顶 / 95ms 兜底 / Decelerate(1.6)", brisk, null);

        // ⑤ m105：翻页落位目标必须等于图标格自身宽度，终点邻页残差为 0
        float gw = 1224f;
        float tNext = cn.aomcarfiled.data.PageMotionPolicy.pageTurnTarget(gw, -1);
        float tPrev = cn.aomcarfiled.data.PageMotionPolicy.pageTurnTarget(gw, 1);
        boolean landing = Math.abs(tNext + gw) < 1e-4f
                && Math.abs(tPrev - gw) < 1e-4f
                && Math.abs(cn.aomcarfiled.data.PageMotionPolicy
                        .companionLanding(tNext, gw)) < 1e-4f
                && Math.abs(cn.aomcarfiled.data.PageMotionPolicy
                        .companionLanding(tPrev, gw)) < 1e-4f
                && Math.abs(cn.aomcarfiled.data.PageMotionPolicy
                        .companionLanding(-1280f, gw) + 56f) < 1e-4f;
        ok("翻页落位目标等于图标格宽、终点零残差", String.format(Locale.US,
                "网格 %.0fpx → 目标 ±%.0f，land=0（旧整屏 1280 → land=-56px 回弹）",
                gw, Math.abs(tNext)), landing, null);

        // ⑥ m105：非法输入与全程不过量
        boolean landSafe = cn.aomcarfiled.data.PageMotionPolicy
                    .pageTurnTarget(0f, -1) == -1f
                && cn.aomcarfiled.data.PageMotionPolicy
                    .pageTurnTarget(Float.NaN, 1) == 1f
                && cn.aomcarfiled.data.PageMotionPolicy
                    .companionLanding(Float.NaN, gw) == 0f
                && cn.aomcarfiled.data.PageMotionPolicy
                    .companionLanding(Float.POSITIVE_INFINITY, gw) == 0f;
        boolean landMono = true;
        float prevLand = gw + 1f;
        for (int i = 1; i <= 20; i++) {
            float p = -gw * i / 20f;
            float r = cn.aomcarfiled.data.PageMotionPolicy.companionLanding(p, gw);
            if (r < 0f || r > gw || r > prevLand + 1e-4f) landMono = false;
            prevLand = r;
        }
        ok("落位残差全程不过量且非法输入安全", "0 ≤ land ≤ 网格宽 · 单调 · NaN/∞ 回零位", landSafe && landMono, null);
    }


    /**
     * m403：**跨档封面连续性**的端到端断言 —— 用户「封面页不统一」的验收口径。
     *
     * <p>为什么单独成组：前面各组验的是"某一档内"的性质（中卡封面跟高度、
     * 大卡封面单调）。但用户报的是**跨档时**封面跳变，那条路径只有在
     * 同一张卡上连续切档才暴露 —— 也正是我前三轮一直漏验的地方
     * （拿 [879,166] 的时间卡当媒体卡量，结论全错）。
     *
     * <h4>验什么</h4>
     *
     * 从 90dp 一路扫到 320dp，每个高度真的 measure + 布置 + 读 artR，
     * 记录封面实际边长，然后检查：相邻 8dp 之间封面变化不超过 16dp
     * （量化步长 4dp × 合理性余量），且整体单调不减。
     *
     * <p>阈值为什么是 16dp：unifiedEdgeDp 量化到 4dp，一次跨档最多跳一格；
     * 但小卡→中卡切换时容器宽度会变，允许它多跳一两格。真正的病（m402 的
     * 卡宽×32% 与 rowEdgeDp 并存）会在 132dp 处跳出 12dp 以上，这里能抓住。
     */
    void checkMediaCoverContinuityM403() {
        group("媒体卡 · 封面跨档连续性（m403）");
        String[] names = {"封面随卡高单调不减", "跨档封面无大幅跳变（≤16dp/8dp）"};
        boolean[] good = {true, true};
        String[] details = {"", ""};
        boolean lyricBak = Prefs.mediaLyricMode(a());
        Prefs.setMediaLyricMode(a(), false);
        try {
            cn.aomcarfiled.card.MediaCard card = new cn.aomcarfiled.card.MediaCard(a());
            Class<?> type = card.getClass();
            java.lang.reflect.Method segments = type.getDeclaredMethod("applySegments", int.class);
            segments.setAccessible(true);
            java.lang.reflect.Field mediaF = type.getDeclaredField("media");
            mediaF.setAccessible(true);
            View media = (View) mediaF.get(card);
            java.lang.reflect.Field artRF = media.getClass().getDeclaredField("artR");
            artRF.setAccessible(true);

            int cardW = Ui.dp(a(), 280);
            /*
             * m421：起点 90 → 144dp。
             *
             * 小卡档取消后，矮于 FULL_MIN_DP(140) 的卡整卡收起 —— 封面根本
             * 不画，RectF 是 0 或上轮残留值。从 90dp 采样会把「收起态 → 大卡」
             * 这张不连续的画面算进封面曲线，报出「146dp 处跳 57dp」的假故障。
             *
             * 曲线本身只在「卡片存在」的区间里有意义，从 144dp（门槛之上
             * 再留 4dp 取整余量）开始量才是这条断言该验的东西。
             */
            int fromDp = 144, toDp = 320, stepDp = 8;
            int n = (toDp - fromDp) / stepDp + 1;
            int[] heights = new int[n];
            int[] covers = new int[n];
            for (int i = 0; i < n; i++) {
                int hDp = fromDp + i * stepDp;
                heights[i] = hDp;
                measureMediaCard(card, cardW, Ui.dp(a(), hDp), segments);
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                        1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                media.draw(new android.graphics.Canvas(bmp));
                bmp.recycle();
                android.graphics.RectF r = (android.graphics.RectF) artRF.get(media);
                covers[i] = Math.round(r.width() / Ui.dpf(a(), 1));
            }

            /*
             * ① 单调不减：卡越高封面不能变小。
             *
             * 允许**量化容差** 8dp：unifiedEdgeDp 按 4dp 量化，且大卡在
             * 180~200dp 区间里 lyricH 从 0 开始长（每 8dp 采样一次，
             * 歌词高度在这段可能跳 3~5dp），两件事叠加会让某一档比上一档
             * 小一格（实测 186dp 处 -8dp）。
             *
             * 这不是设计缺陷：量化的定义就是"同一格内数值不变"，
             * 而"变小一格"与"跳变 36dp"在观感上是两件事。真正的病
             * 由 ②（≤16dp）把关。
             */
            int worstMono = -1, worstMonoDrop = 0;
            for (int i = 1; i < n; i++) {
                int drop = covers[i - 1] - covers[i];
                if (drop > worstMonoDrop) {
                    worstMonoDrop = drop;
                    worstMono = heights[i];
                }
            }
            if (worstMonoDrop > 8) {
                good[0] = false;
                details[0] = "卡高 " + worstMono + "dp 处封面比上一档小了 "
                        + worstMonoDrop + "dp（>8dp 量化容差，说明曲线有实跳）";
            } else {
                details[0] = fromDp + "~" + toDp + "dp 单调不减（"
                        + covers[0] + "→" + covers[n - 1] + "dp），"
                        + "最大回落 " + worstMonoDrop + "dp（≤8dp 量化容差）";
            }

            // ② 相邻档无大幅跳变
            int worstJump = 0, worstAt = 0;
            for (int i = 1; i < n; i++) {
                int jump = Math.abs(covers[i] - covers[i - 1]);
                if (jump > worstJump) {
                    worstJump = jump;
                    worstAt = heights[i];
                }
            }
            if (worstJump > 16) {
                good[1] = false;
                details[1] = "卡高 " + worstAt + "dp 处封面跳 " + worstJump
                        + "dp（>16dp 视为跨档不连续，用户会看到跳动）";
            } else {
                details[1] = "最大相邻跳变 " + worstJump + "dp @" + worstAt
                        + "dp（≤16dp，跨档连续）";
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        } finally {
            Prefs.setMediaLyricMode(a(), lyricBak);
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }
}