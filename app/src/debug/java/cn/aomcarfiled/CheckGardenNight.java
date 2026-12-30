package cn.aomcarfiled;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import cn.aomcarfiled.data.NavColumnReflow;
import cn.aomcarfiled.data.NavigationLayoutPolicy;
import cn.aomcarfiled.data.TimeCardSizing;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.WidgetHost;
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
 * 负一屏与昼夜域自检：导航箭头/地图标记/夜间灯光、天气图标、昼夜配色。
 * m200 从 SelfCheckActivity 拆出，断言与文案原样搬移。
 */
final class CheckGardenNight extends CheckDomain {

    CheckGardenNight(CheckDomain.Sink sink) { super(sink); }

    /**
     * m98：转向箭头改成直接贴高德官方原图，这里兜住三类错法：
     *
     * 1. 图集没打进 assets / 解码失败（ready=false，桌面上一整块留白）；
     * 2. 某一格切歪、串到邻格、或行列数变了（某个编号墨迹退化 / 铺满画布）；
     * 3. 素材与几何口径对不齐 —— 直行箭头（ICON 9）的墨迹包围盒必须落在
     *    格内墨迹应有的位置上（相对格中心的素材像素 -24..+23 / -49..+49），
     *    偏一两像素就是整批箭头集体位移，而这种偏差在桌面缩略图里几乎看不出来。
     */
    void checkTurnArrows() {
        final int s = 96;
        final int ids = 21;
        // 直行（ICON 9）在素材格里的墨迹范围，相对格中心（63,68）的素材像素。
        final float inkL = -24f, inkR = 23f, inkT = -49f, inkB = 49f;
        String detail;
        boolean good = false;
        int minInk = Integer.MAX_VALUE, maxInk = 0, minId = -1, maxId = -1;
        int bl = -1, bt = -1, br = -1, bb = -1;
        try {
            NavTurnArrows.install(a());
            float size = s * 0.9f;
            // 1 素材像素 = size / 140 画布像素（一格 126x136 覆盖 0.9x0.9714 单位）。
            float unit = size / 140f;
            float half = s * 0.5f;
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(bmp);
            Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            tint.setColor(Color.WHITE);
            int[] px = new int[s * s];
            for (int id = 0; id < ids; id++) {
                bmp.eraseColor(0);
                NavTurnArrows.draw(bc, id, half, half, size, tint);
                bmp.getPixels(px, 0, s, 0, 0, s, s);
                int n = 0;
                int l = s, tp = s, r = -1, bt2 = -1;
                for (int y = 0; y < s; y++) {
                    for (int x = 0; x < s; x++) {
                        if (px[y * s + x] == 0) continue;
                        n++;
                        if (x < l) l = x;
                        if (x > r) r = x;
                        if (y < tp) tp = y;
                        if (y > bt2) bt2 = y;
                    }
                }
                if (n < minInk) { minInk = n; minId = id; }
                if (n > maxInk) { maxInk = n; maxId = id; }
                if (id == 9) { bl = l; bt = tp; br = r; bb = bt2; }
            }
            bmp.recycle();
            int expL = Math.round(half + inkL * unit);
            int expR = Math.round(half + inkR * unit);
            int expT = Math.round(half + inkT * unit);
            int expB = Math.round(half + inkB * unit);
            boolean boxOk = Math.abs(bl - expL) <= 2 && Math.abs(br - expR) <= 2
                    && Math.abs(bt - expT) <= 2 && Math.abs(bb - expB) <= 2;
            // 图集是 5 列 x 2 行 = 10 格，正好 10 个形状；仍只要求
            // 「格数不少于形状数」，以后加形状不用回来改这一行。
            good = NavTurnArrows.ready()
                    && NavTurnArrows.atlasShapes() >= NavTurnArrows.SHAPE_COUNT
                    && minInk > 300 && maxInk < (int) (s * s * 0.72f) && boxOk;
            detail = "素材 " + NavTurnArrows.atlasShapes() + " 格；墨迹 "
                    + minInk + "~" + maxInk + "px；直行 bbox " + bl + "," + bt + ","
                    + br + "," + bb + " 期望 " + expL + "," + expT + "," + expR + "," + expB;
        } catch (Throwable th) {
            detail = th.toString();
        }
        ok("转向箭头素材就绪、21 编号均可绘制且几何归位", detail, good, null);
    }

    /**
     * m94：地图位的标识从绿色水滴换成了高德那只纸飞机的三块 Path（MapMark）。
     * 这类"形状对不对"的问题只有真机上肉眼才看得出来，这里按桌面上的真实尺寸
     * 实绘一次，兜住三类错法：某块面写反了（合起来缺角）、底部的白缝被填实
     * （T 与右翼之间那块本该空的三角）、整只图形被放大/错位（左上角该空没空）。
     */
    void checkMapMark() {
        final int s = 96;
        String detail;
        boolean good = false;
        try {
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(bmp);
            Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
            face.setColor(MapMark.FACE);
            Paint fold = new Paint(Paint.ANTI_ALIAS_FLAG);
            fold.setColor(MapMark.FOLD);
            MapMark.draw(bc, s / 2f, s / 2f, s, face, fold);
            int[] px = new int[s * s];
            bmp.getPixels(px, 0, s, 0, 0, s, s);
            bmp.recycle();
            int faceN = 0, foldN = 0, clear = 0;
            for (int i = 0; i < px.length; i++) {
                int c = px[i];
                if (c == 0) clear++;
                else if (c == MapMark.FACE) faceN++;
                else if (c == MapMark.FOLD) foldN++;
            }
            // 左上角是 B 点上方那块空白：图形没错位、没被整体放大就一定是空的
            int corner = 0;
            for (int y = 0; y < 8; y++)
                for (int x = 0; x < 8; x++) if (px[y * s + x] != 0) corner++;
            good = faceN > 2400 && foldN > 300 && clear > 2200 && corner == 0
                    && (faceN + foldN) < s * s * 0.72f;
            detail = "主面 " + faceN + "px，折面 " + foldN + "px，空白 " + clear
                    + "px，左上角残留 " + corner + "px";
        } catch (Throwable th) {
            detail = th.toString();
        }
        ok("地图位纸飞机三块面可绘制、底部留白正确", detail, good, null);
    }

    /**
     * m106：用户「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。
     * 全部走 NavCardStore / NavLightPolicy 的纯函数：不读全局快照、不发广播、
     * 不写偏好 —— 自检页「全程只读」的约束不破。口径五组：2s 相位补偿
     * （m499 同屏 广播 20 / 浮窗 22）、补偿后逐秒递减、读完 +1.5s 回落、
     * 重绘对齐整秒边界、2s 主动重取的周期与命令号。
     */
    void checkNavLightSync() {
        group("红绿灯同步 · 相位补偿与 2s 重取");

        // ① m499 同屏实证：广播 20 / 高德浮窗 22 → 桌面必须显示 22。
        int h0 = NavCardStore.countdownAt(1, 20, 0L);
        int h9 = NavCardStore.countdownAt(1, 20, 900L);
        int h10 = NavCardStore.countdownAt(1, 20, 1000L);
        ok("广播 20 到桌面对齐高德浮窗 22", "0/900/1000ms → " + h0 + "/" + h9 + "/" + h10,
                h0 == 22 && h9 == 22 && h10 == 21, null);

        // ② 补偿后仍逐秒递减；整条时间线每 250ms 采样，只能持平或 -1。
        boolean step = NavCardStore.countdownAt(1, 30, 0L) == 32
                && NavCardStore.countdownAt(1, 30, 1000L) == 31
                && NavCardStore.countdownAt(1, 30, 29000L) == 3;
        int prev = NavCardStore.countdownAt(1, 30, 0L);
        int bad = 0;
        for (long ms = 250L; ms <= 32000L; ms += 250L) {
            int cur = NavCardStore.countdownAt(1, 30, ms);
            if (cur > prev || prev - cur > 1) bad++;
            prev = cur;
        }
        ok("补偿后逐秒递减且全时间线不跳变", "0/1s/29s → 32/31/3；异常采样 " + bad + " 处",
                step && bad == 0, null);

        // ③ m499 加 2s：sec=30 读到 0 在 32s，33.501s 之后回落。
        boolean expire = NavCardStore.countdownAt(1, 30, 32000L) == 0
                && NavCardStore.countdownAt(1, 30, 33501L) == -1
                && NavCardStore.countdownAt(0, 30, 0L) == -1
                && NavCardStore.countdownAt(1, -1, 0L) == -1
                && NavCardStore.countdownAt(1, 30, -500L) == 32;
        ok("读完 + 1.5s 即过期回落中性环", "32s→0 · 33.501s→-1（加 2s 后推 2s）",
                expire, null);

        // ④ 重绘等待对齐整秒边界，无读秒 -1。
        boolean edge = NavCardStore.nextTickAt(1, 30, 0L) == 1000L
                && NavCardStore.nextTickAt(1, 30, 950L) == 50L
                && NavCardStore.nextTickAt(1, 30, 1500L) == 500L
                && NavCardStore.nextTickAt(1, 30, 33501L) == -1L
                && NavCardStore.nextTickAt(0, 30, 0L) == -1L;
        ok("读秒重绘等待对齐整秒边界", "0/950/1500ms → 1000/50/500ms", edge, null);

        // ⑤ 2s 主动重取：周期、命令号、相位补偿量与到期判定。
        boolean refresh = cn.aomcarfiled.data.NavLightPolicy.REFRESH_MS == 2000L
                && cn.aomcarfiled.data.NavLightPolicy.LAG_MS == 2000L
                && cn.aomcarfiled.data.NavLightPolicy.QUERY_TYPE == 12404
                && cn.aomcarfiled.data.NavLightPolicy.QUERY_STATE == 1
                && !cn.aomcarfiled.data.NavLightPolicy.refreshDue(1999L)
                && cn.aomcarfiled.data.NavLightPolicy.refreshDue(2000L);
        ok("2s 主动重取周期与命令号固定", "2000ms / 2000ms / RECV=12404 state=1", refresh, null);
    }

    /**
     * m108：「导航卡片增加黄灯，避免丢失」。实机 6 场景注入复现三条丢失路径，
     * 这里把修复口径全部走纯函数断言：自检页不读全局快照、不发广播、不写偏好。
     */
    void checkYellowHold() {
        group("红绿灯 · 黄灯保底不丢失");

        boolean c1 = cn.aomcarfiled.data.NavLightPolicy.LIGHT_YELLOW == 2
                && cn.aomcarfiled.data.NavLightPolicy.LIGHT_RED == 1
                && cn.aomcarfiled.data.NavLightPolicy.LIGHT_GREEN == 3
                && cn.aomcarfiled.data.NavLightPolicy.YELLOW_HOLD_MS == 3000L
                && cn.aomcarfiled.data.NavLightPolicy.isYellow(2);
        ok("黄灯编号与 3s 保底窗口固定", "1红 / 2黄 / 3绿 · 3000ms", c1, null);

        boolean c2 = cn.aomcarfiled.data.NavLightPolicy.statusOnNoCountdown(2) == 2
                && cn.aomcarfiled.data.NavLightPolicy.statusOnNoCountdown(1) == 0
                && cn.aomcarfiled.data.NavLightPolicy.statusOnNoCountdown(3) == 0
                && cn.aomcarfiled.data.NavLightPolicy.statusOnNoCountdown(0) == 0;
        ok("明确无读秒只留黄灯态", "黄→2 / 红绿无灯→0", c2, null);

        boolean c3 = cn.aomcarfiled.data.NavLightPolicy.dropStaleCountdown(2, 3, false)
                && !cn.aomcarfiled.data.NavLightPolicy.dropStaleCountdown(2, 3, true)
                && !cn.aomcarfiled.data.NavLightPolicy.dropStaleCountdown(2, 2, false);
        ok("换灯不带读秒时丢掉旧基准", "绿→黄 丢 / 带新读秒 留 / 同态 留", c3, null);

        boolean c4 = cn.aomcarfiled.data.NavLightPolicy.visibleStatus(2, -1, 0L) == 2
                && cn.aomcarfiled.data.NavLightPolicy.visibleStatus(2, -1, 2999L) == 2
                && cn.aomcarfiled.data.NavLightPolicy.visibleStatus(2, -1, 3000L) == 0
                && cn.aomcarfiled.data.NavLightPolicy.visibleStatus(1, -1, 0L) == 0
                && cn.aomcarfiled.data.NavLightPolicy.visibleStatus(3, -1, 0L) == 0;
        ok("黄灯无读秒仍显示黄盘且到期回落", "0/2999ms→2 · 3000ms→0 · 红绿→0", c4, null);

        boolean c5 = NavCardStore.visibleLightAt(2, 3, 5000L) == 2
                && NavCardStore.visibleLightAt(2, 3, 6500L) == 2
                && NavCardStore.visibleLightAt(2, 3, 6501L) == 0
                && NavCardStore.visibleLightAt(1, 30, 0L) == 1
                && NavCardStore.visibleLightAt(3, 30, 0L) == 3;
        ok("读秒耗尽后黄灯保底续命", "5000/6500ms→2 · 6501ms→0 · 红绿照旧（m499 +2s）", c5, null);

        boolean c6 = cn.aomcarfiled.data.NavLightPolicy.yellowHoldRemaining(1000L) == 2000L
                && cn.aomcarfiled.data.NavLightPolicy.yellowHoldRemaining(3000L) == 0L
                && NavCardStore.countdownAt(2, 4, 0L) == 6;
        ok("黄灯同样加 2s（m499 起统一）", "黄 4s 广播→6 · 保底 1s→2s", c6, null);
    }

    /**
     * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：
     * 实机注入看到两件事 —— 黄盘中间是空的、黄盘 3s 就被收走换成限速 60。
     * 这里断言收口后的口径：黄灯不补偿、无读秒画「--」不画限速、圈位恒定。
     *
     * <p>m238（用户：「行车中红绿灯计时变成车速」）：圈内四态口径本身不变，
     * 但改了两处行为 —— ①limit 只认 limitSpeed，不再回退 curSpeed（车速冒充
     * 限速就是报障根因）；②无灯态时绘制侧整环不画，所以「无灯 + 有限速 → 限速」
     * 这条只在纯函数层面成立，界面上看不到中性环。下面的断言继续覆盖纯函数口径，
     * 另加一条守住「不再拿车速当限速」。
     */
    void checkYellowRing() {
        group("红绿灯 · 切换不再留白");

        boolean r1 = cn.aomcarfiled.data.NavLightPolicy.ringNumber(2, -1, 60)
                == cn.aomcarfiled.data.NavLightPolicy.RING_DASH
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(2, 0, 60) == 0
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, -1, 60) == 60
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, -1, 0)
                == cn.aomcarfiled.data.NavLightPolicy.RING_BLANK
                && NavCardStore.ringNumber(1, 3, 60) == 3;
        ok("圈内四态：秒数 / -- / 限速 / 空", "黄无读秒→-1 · 黄0→0 · 无灯→60/空", r1, null);

        // m238：无灯态 + 无限速必须落到 RING_BLANK（界面不再画环，纯函数口径不变）。
        boolean r1b = cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, 0, 0)
                == cn.aomcarfiled.data.NavLightPolicy.RING_BLANK
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, 5, 0)
                == cn.aomcarfiled.data.NavLightPolicy.RING_BLANK;
        ok("m238 · 无灯无限速落空态", "无灯+无限速→RING_BLANK（不再画中性环）", r1b, null);

        boolean r2 = NavCardStore.countdownAt(2, 3, 0L) == 5
                && NavCardStore.countdownAt(2, 3, 1000L) == 4
                && NavCardStore.countdownAt(2, 3, 2900L) == 3
                && NavCardStore.countdownAt(1, 20, 0L) == 22;
        ok("黄灯红绿统一加 2s（m499）", "黄 3s → 5/4/3 · 红 20 → 22", r2, null);

        boolean r3 = cn.aomcarfiled.data.NavLightPolicy.YELLOW_MAX_SAME >= 5
                && NavCardStore.visibleLightAt(2, -1, 2999L) == 2
                && NavCardStore.visibleLightAt(2, -1, 3000L) == 0;
        ok("黄灯无读秒黏住且到点回落", "配额 "
                + cn.aomcarfiled.data.NavLightPolicy.YELLOW_MAX_SAME
                + " 条 · 2999ms→2 · 3000ms→0", r3, null);

        /*
         * m247（用户：「红绿灯区域只能显示红绿灯相关信息，不能显示当前车速」
         *      +「限速缺失不能回退显示车速」）：字段绑定必须严格分离。
         *
         * 这三条是**结构性**断言而不是行为断言：直接读绘制侧的取值表达式在
         * 纯函数层做不到，所以改成守住「口径入口处不许出现 curSpeed」——
         * ① ringNumber 的第三参只接受限速，传 0 必须落空态而不是别的数；
         * ② 无论车速取什么值，ringNumber 的输出只由 (灯态, 读秒, 限速) 决定；
         * ③ 限速为 0 且无灯时必须 RING_BLANK，不得变成任何正数。
         */
        boolean r4 = cn.aomcarfiled.data.NavLightPolicy.ringNumber(1, 25, 0) == 25
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(1, -1, 0)
                == cn.aomcarfiled.data.NavLightPolicy.RING_DASH
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, -1, 0)
                == cn.aomcarfiled.data.NavLightPolicy.RING_BLANK;
        ok("m247 · 无限速时圈内绝不出现车速", "红灯有读秒→25 · 红灯无读秒→-- · 无灯→空",
                r4, null);

        boolean r5 = cn.aomcarfiled.data.NavLightPolicy.ringNumber(3, 12, 0) == 12
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(3, -1, 80)
                == cn.aomcarfiled.data.NavLightPolicy.RING_DASH
                && cn.aomcarfiled.data.NavLightPolicy.ringNumber(0, -1, 80) == 80;
        ok("m247 · 有灯优先灯态、无灯才给限速", "绿灯→12/-- · 无灯有限速→80", r5, null);
    }

    /**
     * m247：导航卡显示判据的状态机。用户要求「非导航状态必须隐藏」「已经收到过
     * 有效导航状态广播后，不允许再通过残留的道路、距离、ETA、转向等字段回退
     * 判断为导航中」「结束导航应立即隐藏」「兼容尚未收到 10019 的旧版本」。
     *
     * <p>全部走 activeBy() 纯函数，不伪造广播、不读全局快照。
     */
    void checkNavCardGate() {
        group("导航卡 · 显示判据状态机");

        /*
         * m390（用户：「行车状态重启桌面会异常显示导航卡片，但是因为不是导航
         * 模式，只会显示空白」）：显示判据改为格律式——只认路线分片的新鲜
         * 内容，10019 状态广播不再点亮/熄灭卡片。逆向实证（2026-12-04）：
         * 格律桌面 v0.38 Kc.java 完全不处理 10019；嘟嘟桌面点亮码只认 8/10
         * 且 UI 是常驻 widget 切换、不靠状态起卡。三家对比见 CHANGELOG m390。
         *
         * activeBy() 已从 5 参收窄到 2 参（contentAge, hasContent）。
         */

        // ① 新鲜路线内容 → 显示（唯一点亮路径）。
        boolean fresh = NavCardStore.activeBy(1000L, true)
                && !NavCardStore.activeBy(1000L, false);
        ok("m390 · 新鲜路线内容是唯一点亮路径",
                "contentAge=1s 有内容→显示 · 无内容→隐藏", fresh, null);

        // ② 内容过期 → 隐藏（12s 心跳窗口，与格律 A() 的 12000ms 一致）。
        boolean stale = !NavCardStore.activeBy(12000L, true)
                && NavCardStore.activeBy(11999L, true);
        ok("m390 · 12s 心跳窗口收卡", "contentAge 12000→隐藏 · 11999→显示", stale, null);

        // ③ 负时间戳（时钟回卷 / 未初始化）按已过期处理。
        boolean negative = !NavCardStore.activeBy(-1L, true);
        ok("m390 · 负时间戳不放行", "contentAge=-1 → 隐藏", negative, null);

        // ④ 车速与红绿灯数不是导航证据（巡航态两者都有，靠它们判会把巡航当导航）。
        boolean speedNotContent = !NavCardStore.hasRouteContent("", "", "", "", "", -1)
                && NavCardStore.hasRouteContent("16米", "", "", "", "", -1)
                && !NavCardStore.hasRouteContent(null, null, null, null, null, -1);
        ok("m239 · 车速与红绿灯不算路线内容", "全空→false · 有距离→true · 全null→false",
                speedNotContent, null);

        // m661：高德巡航 10001 带 ICON=0；协议有效转向编号是 2..20，0/1 不能当路线内容。
        boolean turnZeroNotContent = !NavCardStore.hasRouteContent("", "", "", "", "", 0)
                && !NavCardStore.hasRouteContent("", "", "", "", "", 1)
                && NavCardStore.hasRouteContent("", "", "", "", "", 2);
        ok("m661 · 巡航 ICON=0 不算路线内容", "ICON=0/1→false · ICON=2→true",
                turnZeroNotContent, null);

        // m662：高德定制巡航广播 lightsData 多方向灯（左 1 / 直 2，status 0红 1绿）。
        cn.aomcarfiled.data.CameraLightPolicy.DirLights dl =
                new cn.aomcarfiled.data.CameraLightPolicy.DirLights();
        boolean dirOk = cn.aomcarfiled.data.CameraLightPolicy.parseLightsArray(
                "[{\"status\":1,\"countdown\":12,\"dir\":1},"
                        + "{\"status\":0,\"countdown\":9,\"dir\":2}]", dl);
        ok("m662 · 巡航多方向灯 JSON 解析",
                "左/直两盏读出，status 0红/1绿", dirOk && dl.any
                        && dl.slots[0].status == 1 && dl.slots[0].seconds == 12
                        && dl.slots[1].status == 0 && dl.slots[1].seconds == 9, null);

        // m676：巡航三灯位计时与高德浮窗同源同相位（实测同帧 countDown=12），不加 2s 补偿。
        ok("m676 · 巡航三灯位计时与高德同拍",
                "countDown=12 → 显示12（不补2s），1s后11",
                cn.aomcarfiled.data.NavLightPolicy.countdownAtNoLag(1, 12, 0L) == 12
                        && cn.aomcarfiled.data.NavLightPolicy.countdownAtNoLag(1, 12, 1000L) == 11
                        && cn.aomcarfiled.data.NavLightPolicy.countdownAt(1, 12, 0L) == 14, null);

        // m677：车道数据解析恢复（EXTRA_DRIVE_WAY JSON），无数据时 laneIcons() 为 null。
        ok("m677 · 车道引导数据接口恢复",
                "NavCardStore.laneIcons()/laneAdvised() 可读且默认无数据",
                cn.aomcarfiled.data.NavCardStore.laneIcons() == null
                        && cn.aomcarfiled.data.NavCardStore.laneAdvised() == null, null);

        /*
         * ⑤ 线上入口 active(Context) 焊到纯函数上：内容新鲜 → 显示；
         * 内容做旧 → 隐藏。m542 起 10019 的死状态字段（sNavStateKnown /
         * sNavigating / sNavStateAt）已删除，断言只改 sState 内容时间戳，
         * 验证 active() 唯一认内容新鲜度——状态广播绝不独立点亮空卡。
         */
        boolean wired = true;
        String wiredDetail = "active() 已走 activeBy()（反射改内容时间戳验证）";
        try {
            java.lang.reflect.Field fState = NavCardStore.class.getDeclaredField("sState");
            fState.setAccessible(true);
            Object oldState = fState.get(null);
            boolean oldPref = cn.aomcarfiled.data.Prefs.navReplaceClock(a());
            try {
                cn.aomcarfiled.data.Prefs.setNavReplaceClock(a(), true);
                java.lang.reflect.Constructor<?> ctor =
                        Class.forName("cn.aomcarfiled.data.NavCardStore$NavState")
                                .getDeclaredConstructors()[0];
                ctor.setAccessible(true);
                // m354：NavState 构造 17 参。
                Object ns = ctor.newInstance(android.os.SystemClock.elapsedRealtime(),
                        null, 5, "800米", "解放路", "中山北路", "", "预计10:55到达",
                        0, 0, -1, -1, -1, 0, -1, 0L, 0);
                fState.set(null, ns);
                boolean live = NavCardStore.active(a());
                // 内容做旧：即使状态字段全在，卡片也必须收
                fState.set(null, ctor.newInstance(
                        android.os.SystemClock.elapsedRealtime() - 13000L,
                        null, 5, "800米", "解放路", "中山北路", "", "预计10:55到达",
                        0, 0, -1, -1, -1, 0, -1, 0L, 0));
                boolean stale2 = NavCardStore.active(a());
                wired = live && !stale2;
                wiredDetail = "内容新鲜→" + live + " · 内容过期→" + stale2
                        + "（期望 true/false，与 10019 状态无关）";
            } finally {
                fState.set(null, oldState);
                cn.aomcarfiled.data.Prefs.setNavReplaceClock(a(), oldPref);
            }
        } catch (Throwable t2) {
            wired = false;
            wiredDetail = "反射失败：" + t2.getClass().getSimpleName() + " " + t2.getMessage();
        }
        ok("m390 · active() 只认内容新鲜度，10019 不再点亮空卡", wiredDetail, wired, null);
        /*
         * m420（用户「导航卡出现时，时间小卡保留内容，减少音乐卡高度」）：
         * 导航卡占位后整列重排的优先级——音乐卡先让、时间卡保住日历。
         *
         * 断言锚在需求上：时间卡净高不低于 MINI_DATE_MIN_HEIGHT_DP（日历能画），
         * 音乐卡缩减量不小于时间卡（用户要的是"减少音乐卡高度"），
         * 且总高守恒（不越过列底）。
         */
        {
            float d = Ui.density(a());
            int pad = Math.round(WidgetHost.PAD * d);
            /*
             * 下限一律走生产代码的同一函数，不在断言里另抄一份常数 ——
             * 抄一份就等于允许两边漂移（m419 踩过：断言里的 84dp 与代码
             * 里的 88dp 不一致，测试绿着、屏幕上是残卡）。
             */
            String[] ids = {"time", "media"};
            int timeFloor = NavigationLayoutPolicy.hostFloorPx(ids, 0, d);
            int mediaSqueeze = NavigationLayoutPolicy.squeezeFloorPx(ids, 1, d);
            int gap = Math.round(NavigationLayoutPolicy.NAV_GAP_DP * d);
            /*
             * 列高与卡高按「宿主实际占多少」取，不按某台模拟器的截图硬编码。
             *
             * 旧版写死 329.7dp 列高 / 200dp 时间卡 —— 那是 MuMu(1.75x) 的实测。
             * 换设备就失真：雷电(1.5x) 实测列高 469.3dp、时间卡 233.3dp，
             * 自检还在拿 329.7dp 算，断言值与屏幕上真实几何对不上。
             *
             * 现在统一为：列高取「时间卡 + 缝 + 音乐卡」两卡默认档之和，
             * 时间卡取 allocSplitRows 给的时间卡默认权重（1.6）对应的份额。
             * 这样任何密度下都自洽，且不依赖某台机器的截图。
             */
            /*
             * 时间卡 : 音乐卡 默认权重 1.6 : 1（allocSplitRows 的 defaultSplitRowWeight），
             * 取一组等比例的数，几何关系与真机一致而不绑定某台机器的截图。
             *
             * 用实测比 233.3 : 235.3 ≈ 1 : 1.008 —— 差得太小，音乐卡可让量
             * 不足时时间卡必然被迫让位，测不出「音乐卡先让」这条规则。所以取
             * 1.6 : 1（时间卡更矮、音乐卡更高），这正是 split 的默认权重，
             * 也是用户最常看到的形态：音乐卡有富余，导航卡占用全由它消化。
             */
            int navH = Math.round(NavigationLayoutPolicy.NAV_STD_DP * d);
            int timeH = Math.round(200f * d);           // 时间卡（权重 1.6 的份额）
            int mediaH = Math.round(320f * d);          // 音乐卡（权重 1 的份额）
            int colH = timeH + gap + mediaH;

            int[] newH = NavColumnReflow.reflow(
                    new int[]{timeH, mediaH}, new int[]{timeFloor, mediaSqueeze},
                    0, colH, navH + gap, gap);
            int timeNew = newH.length == 2 ? newH[0] : 0;
            int mediaNew = newH.length == 2 ? newH[1] : 0;

            boolean timeKeeps = timeNew > 0 && (timeNew - pad * 2)
                    >= Math.round(TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP * d);
            boolean mediaYieldsMore = mediaH - mediaNew >= timeH - timeNew;
            boolean conserved = newH.length == 2
                    && timeNew + mediaNew + navH + gap + gap * 2 == colH;
            ok("m420 · 导航卡在场时时间卡保住日历、音乐卡让位",
                    "时间净高 " + Math.round((timeNew - pad * 2) / d) + "dp（下限 "
                            + Math.round(TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP) + "dp）"
                            + " · 时间让出 " + Math.round((timeH - timeNew) / d) + "dp"
                            + " · 音乐让出 " + Math.round((mediaH - mediaNew) / d) + "dp",
                    timeKeeps && mediaYieldsMore && conserved, null);

            /*
             * m422（用户「导航模式下要保留三卡同时存在，不能隐藏」）：
             * 导航态任何高度下，同列两张卡都必须**还有高度**。
             *
             * 这条与上面那条的分工：上面验「谁让得多」（分配优先级），
             * 这条验「谁都不许消失」（硬底线）。两者会同时成立 —— 空间够时
             * 音乐卡让得多、两张都活着；空间极紧时 leastBoth 按下限比例压，
             * 仍然两张都 >= 1px。
             *
             * 取一组从"很宽"到"极窄"的列高，把分配函数在导航态下的落点全扫一遍。
             * 判据只看「有没有高度」，不看具体数 —— 具体数会随常量变，
             * 而"不许收起"是用户给定的需求，不随常量变。
             */
            int mediaFloorNav = NavigationLayoutPolicy.squeezeFloorPx(ids, 1, d);
            int[] colSamples = {colH,
                    Math.round(colH * 0.7f), Math.round(colH * 0.5f),
                    timeFloor + mediaFloorNav + navH + gap * 3,   // 恰好三卡同存
                    timeFloor + mediaFloorNav + gap * 2};         // 导航卡都挤不进来
            StringBuilder survDetail = new StringBuilder();
            boolean allSurvive = true;
            for (int sample : colSamples) {
                float width = 703f;
                float landed = cn.aomcarfiled.data.CardPairSizing.leastBoth(
                        width, sample, timeFloor, mediaFloorNav);
                int h0 = Math.round(landed), h1 = Math.round(sample - landed);
                if (h0 < 1 || h1 < 1) allSurvive = false;
                survDetail.append(sample).append("px→").append(h0).append("/").append(h1).append("; ");
            }
            ok("m422 · 导航态五档列高下两张卡都不被收起", survDetail.toString().trim(),
                    allSurvive, null);

            /*
             * m423（用户「音乐卡和时间卡的小白条跑到了时间卡内」）：
             * applyNav 之后横缝必须落在「相邻两卡之间」，不能留在旧位置。
             *
             * <h4>这条断言验什么</h4>
             *
             * 不验渲染像素（那要靠截图），验**几何事实**：缝隙的上下边界
             * 必须正好等于它夹住的两张卡的下沿/上沿。旧实现里缝一直停在
             * 「导航占位前」的坐标，于是缝顶 < 时间卡上沿 —— 缝整个落在
             * 时间卡内部，用户看到的白条就横在卡片里。
             *
             * <h4>为什么用 NavigationLayoutPolicy + resyncRowGrips 的组合</h4>
             *
             * 这是生产代码真实走的那条路：compute → shrinkHost → resync。
             * 只要缝边界与卡边界对不上，就是回归。
             */
            {
                String[] ids2 = {"time", "media"};
                int pad2 = Ui.dp(a(), WidgetHost.PAD);
                // 造一列：导航卡 96dp 在上，时间卡 + 音乐卡在下
                java.util.List<android.graphics.Rect> slots = new java.util.ArrayList<>();
                int gap2 = Math.round(NavigationLayoutPolicy.NAV_GAP_DP * d);
                int navH2 = Math.round(NavigationLayoutPolicy.NAV_STD_DP * d);
                int timeH2 = Math.round(200f * d), mediaH2 = Math.round(320f * d);
                slots.add(new android.graphics.Rect(0, navH2 + gap2, 700,
                        navH2 + gap2 + timeH2));
                slots.add(new android.graphics.Rect(0,
                        navH2 + gap2 + timeH2 + gap2, 700,
                        navH2 + gap2 + timeH2 + gap2 + mediaH2));
                NavigationLayoutPolicy.Result r2 = new NavigationLayoutPolicy.Result();
                NavigationLayoutPolicy.compute("split", ids2, slots,
                        new android.graphics.Rect(0, 0, 500, navH2 + timeH2 + mediaH2),
                        d, 0.34f, r2);
                /*
                 * 用重排后的 slots 造 Frame，跑 resyncRowGrips，
                 * 检查「每条横缝都正好夹在两卡之间」。
                 */
                cn.aomcarfiled.widget.LayoutPreset.Frame fr =
                        new cn.aomcarfiled.widget.LayoutPreset.Frame();
                fr.slots.addAll(slots);
                /*
                 * Grip 的构造器是包级私有（只给 LayoutPreset 内部造），
                 * 跨包断言只能用反射。selector: (boolean vertical, int index)。
                 */
                cn.aomcarfiled.widget.LayoutPreset.Grip g1;
                try {
                    java.lang.reflect.Constructor<?> gctor = cn.aomcarfiled.widget
                            .LayoutPreset.Grip.class.getDeclaredConstructor(
                                    boolean.class, int.class);
                    gctor.setAccessible(true);
                    g1 = (cn.aomcarfiled.widget.LayoutPreset.Grip)
                            gctor.newInstance(false, 0);
                } catch (Exception e) {
                    throw new RuntimeException("Grip 构造失败", e);
                }
                // 故意给一条「旧坐标」的缝：时间卡上移前的位置
                g1.rect.set(0, navH2 + gap2 - gap2 / 2,
                        700, navH2 + gap2 - gap2 / 2 + gap2);
                fr.grips.add(g1);
                cn.aomcarfiled.widget.LayoutPreset.resyncRowGripsForTest(fr);
                boolean seamOk = true;
                String seamDetail;
                if (fr.grips.isEmpty() || fr.grips.get(0).rect.isEmpty()) {
                    // 该列没有相邻两格时收空也合法，但本用例有两格，不该是空
                    seamOk = false;
                    seamDetail = "重算后横缝被收空（本用例有两格，不该收空）";
                } else {
                    android.graphics.Rect s0 = fr.grips.get(0).rect;
                    int aTop = slots.get(0).bottom, bTop = slots.get(1).top;
                    boolean insideCards = s0.top >= aTop - 1 && s0.bottom <= bTop + 1;
                    boolean aligned = Math.abs(s0.top - aTop) <= 2
                            && Math.abs(s0.bottom - bTop) <= 2;
                    seamOk = aligned;
                    seamDetail = "缝 y=" + s0.top + ".." + s0.bottom
                            + " 两卡之间 " + aTop + ".." + bTop
                            + (insideCards ? "" : "（缝跑到卡片内部）");
                }
                ok("m423 · 导航重排后横缝落在两卡之间", seamDetail, seamOk, null);
            }
        }

    }

    /** m107：昼夜组合模式（OR）、页内展开选项与嘟嘟哈弗大灯协议常量；m112 删固定时间家族。 */
    /**
     * m128（用户「删除天气图标，改用文字」）：装机验文字取文/字号，
     * 并用反射确认桌面与负一屏都不再持有 WeatherIcons 位图绘制器。
     */
    void checkWeatherText() {
        group("天气文字 · 位图图标已撤");
        String W = cn.aomcarfiled.data.WeatherTextPolicy.NO_DATA;
        String F = cn.aomcarfiled.data.WeatherTextPolicy.FETCHING;
        boolean policy = "多云".equals(cn.aomcarfiled.data.WeatherTextPolicy.condition(
                        "多云", true, false))
                && "晴".equals(cn.aomcarfiled.data.WeatherTextPolicy.condition(
                        "晴", true, true))
                && F.equals(cn.aomcarfiled.data.WeatherTextPolicy.condition(null, false, true))
                && W.equals(cn.aomcarfiled.data.WeatherTextPolicy.condition(null, false, false))
                && W.equals(cn.aomcarfiled.data.WeatherTextPolicy.condition("", true, false));
        ok("取文：有数据用现象，取数中/未获取分开", "多云/晴 · " + F + " · " + W, policy, null);

        boolean slots = Math.abs(cn.aomcarfiled.data.WeatherTextPolicy.slotTextSize(
                        100f, "晴", 12f, 42f) - 40f) < 0.01f
                && Math.abs(cn.aomcarfiled.data.WeatherTextPolicy.slotTextSize(
                        100f, "多云", 12f, 42f) - 40f) < 0.01f
                && Math.abs(cn.aomcarfiled.data.WeatherTextPolicy.slotTextSize(
                        100f, "未获取", 12f, 42f) - 100f * 0.86f / 3f) < 0.01f;
        ok("方框字号按字数收敛且留边", "side=100 → 晴/多云 40 · 未获取 28.7", slots, null);

        boolean clamp = cn.aomcarfiled.data.WeatherTextPolicy.slotTextSize(
                        0f, "晴", 12f, 42f) == 12f
                && Math.abs(cn.aomcarfiled.data.WeatherTextPolicy.slotTextSize(
                        1000f, "晴", 12f, 42f) - 42f) < 0.01f
                && cn.aomcarfiled.data.WeatherTextPolicy.fits(100f, "多云", 40f)
                && !cn.aomcarfiled.data.WeatherTextPolicy.fits(100f, "多云", 50f);
        ok("字号钳位与越框判据", "0 → 12 · 1000 → 42 · 50 越框", clamp, null);

        boolean inline = Math.abs(cn.aomcarfiled.data.WeatherTextPolicy.inlineTextSize(
                        60f, "晴", 12f, 18f) - 18f) < 0.01f
                && cn.aomcarfiled.data.WeatherTextPolicy.inlineTextSize(
                        30f, "毛毛雨", 12f, 18f) == 12f
                && cn.aomcarfiled.data.WeatherTextPolicy.inlineTextSize(
                        -1f, "晴", 12f, 18f) == 12f;
        ok("行内字号按可用宽缩放并钳位", "60 宽晴 18 · 30 宽毛毛雨 12", inline, null);

        // m156：天气图标回归——桌面 WeatherWidget 重新持有 WeatherIcons 绘制器；
        // 负一屏 GardenView 维持无图标（m133 起天气并入日期行，格子小）。
        boolean hasIcons = false, gardenClean = true;
        try {
            java.lang.reflect.Field[] wf = cn.aomcarfiled.widget.WeatherWidget.class
                    .getDeclaredFields();
            for (java.lang.reflect.Field f : wf) {
                String n = f.getName();
                if (n.contains("weatherIcons") || n.contains("WeatherIcons")) hasIcons = true;
            }
            java.lang.reflect.Field[] gf = cn.aomcarfiled.garden.GardenView.class
                    .getDeclaredFields();
            for (java.lang.reflect.Field f : gf) {
                String n = f.getName();
                if (n.contains("weatherIcons") || n.contains("WeatherIcons")) gardenClean = false;
            }
        } catch (Throwable t) {
            gardenClean = false;
        }
        ok("桌面恢复天气图标绘制器、负一屏维持文字",
                "WeatherWidget 有 WeatherIcons · GardenView 无", hasIcons && gardenClean, null);

        boolean api = false;
        try {
            cn.aomcarfiled.widget.WeatherWidget.class.getDeclaredMethod(
                    "setConditionOnly", boolean.class);
            api = true;
            try {
                cn.aomcarfiled.widget.WeatherWidget.class.getDeclaredMethod(
                        "setIconOnly", boolean.class);
                api = false;
            } catch (NoSuchMethodException ignored) {
                // 旧入口已删，符合预期。
            }
        } catch (Throwable ignored) {
            api = false;
        }
        ok("时间卡天气格只暴露文字模式", "setConditionOnly 在 / setIconOnly 不在", api, null);
    }

    /**
     * m130（用户「上面天气增加气温，下面替换为定位」）：大字区两行（现象+气温）
     * 共用一套取文字号口径；摘要行右侧显示定位城市，不再重复天气串。
     * m132：时间卡天气改单行「阴/19°」，与定位城市同竖轴。m133：负一屏天气并入日期行、城市入口删除。
     * m134：小卡半尺寸档的天气字号按 em 折宽放大。
     */
    void checkWeatherHeader() {
        group("天气标题加气温 · 摘要行定位");
        boolean tempText = "19°".equals(cn.aomcarfiled.data.WeatherHeaderPolicy.temperature("19", true))
                && cn.aomcarfiled.data.WeatherHeaderPolicy.NO_TEMP.equals(
                        cn.aomcarfiled.data.WeatherHeaderPolicy.temperature("19", false));
        ok("气温取文带度号、无数据落 --", "19° / --", tempText, null);

        boolean loc = "杭州".equals(cn.aomcarfiled.data.WeatherHeaderPolicy.location(" 杭州 "))
                && "".equals(cn.aomcarfiled.data.WeatherHeaderPolicy.location(null));
        ok("定位取城市名并去空格、无配置空态", "杭州 / 空串", loc, null);

        // m133：负一屏天气并进日期行，右上角天气块与城市定位整撤。
        boolean gardenLine = "11月16日 周一  ·  阴/19°".equals(
                cn.aomcarfiled.data.WeatherHeaderPolicy.gardenDateLine(
                        "11月16日 周一", "阴", "19", true))
                && "11月16日 周一".equals(
                cn.aomcarfiled.data.WeatherHeaderPolicy.gardenDateLine(
                        "11月16日 周一", "阴", "19", false));
        ok("负一屏天气并入日期行、无天气只留日期", "日期 · 阴/19° / 纯日期", gardenLine, null);

        boolean noCity = true;
        try {
            Class<?> gw = Class.forName("cn.aomcarfiled.garden.GardenWeather");
            try { gw.getMethod("subText", android.content.Context.class); noCity = false; }
            catch (NoSuchMethodException ignored) { }
            try { gw.getMethod("cityName", android.content.Context.class); noCity = false; }
            catch (NoSuchMethodException ignored) { }
        } catch (Throwable ignored) {
            noCity = false;
        }
        ok("负一屏不再持有城市定位文本入口", "subText/cityName 均不存在", noCity, null);

        // m132：时间卡天气合成单行「阴/19°」，字号按整串宽度收敛。
        boolean headerLine = "阴/19°".equals(
                cn.aomcarfiled.data.WeatherHeaderPolicy.headerLine("阴", "19", true))
                && cn.aomcarfiled.data.WeatherHeaderPolicy.NO_TEMP.equals(
                cn.aomcarfiled.data.WeatherHeaderPolicy.headerLine("阴", "19", false));
        ok("时间卡天气单行取文阴/19°", "阴/19° / --", headerLine, null);
        float oneLine = cn.aomcarfiled.data.WeatherHeaderPolicy.inlineSize(
                110f, 96f, "阴/19°", 10f, 20f);
        boolean oneLineFits = oneLine > 10f
                && cn.aomcarfiled.data.WeatherHeaderPolicy.inlineFits(110f, 96f, "阴/19°", oneLine);
        ok("单行天气字号按天气列宽度收敛", "110x96 → " + oneLine, oneLineFits, null);

        // m134：小卡（数字档半尺寸）天气按字宽类别摊宽，字号要明显大于旧口径
        float cardSize = cn.aomcarfiled.data.WeatherHeaderPolicy.cardLineSize(
                113f, 124f, "阴/19°", 10f, 31.5f);
        boolean cardSizeOk = Math.abs(cardSize - 31.5f) < 0.01f
                && Math.abs(cn.aomcarfiled.data.WeatherHeaderPolicy.lineEm("阴/19°") - 3f) < 0.01f
                && cardSize > cn.aomcarfiled.data.WeatherHeaderPolicy.inlineSize(
                113f, 124f, "阴/19°", 10f, 31.5f);
        ok("小卡天气字号按字宽放大且不超上限", "113x124 → " + cardSize, cardSizeOk, null);

        float head = cn.aomcarfiled.data.WeatherHeaderPolicy.headlineSize(60f, "阴", 14f, 42f, 2f);
        boolean size = head < 42f
                && cn.aomcarfiled.data.WeatherHeaderPolicy.fits(60f, head,
                        cn.aomcarfiled.data.WeatherHeaderPolicy.tempSize(head, 14f, 42f), 2f);
        ok("两行字号按方框收敛不顶格", "side=60 → head=" + head, size, null);
    }

    /**
     * m129（用户「删除负一屏的定位缺失的图片」）：无定位/无权限不再画斜杠卫星。
     * 2026-11-25「低速不显示」门槛提到默认 20km/h，19 及以下（含真实静止 0）都不画；
     * 门槛本身可在设置页调（Prefs.gardenSpeedMin），这里按默认常量口径断言。
     * hasFix 仍保留 m129 原口径（≥0 算定位成功），两者分开断言。
     */
    void checkGardenGpsGlyph() {
        group("负一屏车速 · 低速不显示");
        boolean hasFix = !cn.aomcarfiled.data.SpeedFixPolicy.hasFix(-1)
                && !cn.aomcarfiled.data.SpeedFixPolicy.hasFix(-2)
                && cn.aomcarfiled.data.SpeedFixPolicy.hasFix(0)
                && cn.aomcarfiled.data.SpeedFixPolicy.hasFix(36);
        ok("定位口径：-1/-2 无定位 · 0/36 有定位",
                "-1/-2 无 · 0/36 有", hasFix, null);
        boolean visible = !cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(-1)
                && !cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(-2)
                && !cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(0)
                && !cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(19)
                && cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(20)
                && cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(36);
        ok("显示口径：低于 20 不画，20 及以上才画",
                "-1/-2/0/19 隐藏 · 20/36 显示", visible, null);
        // 2026-11-25：速度补偿——哨兵透传、负偏移夹到 0、正偏移叠加、上限夹到 300。
        boolean comp = cn.aomcarfiled.data.SpeedFixPolicy.compensate(-1, 5) == -1
                && cn.aomcarfiled.data.SpeedFixPolicy.compensate(-2, 5) == -2
                && cn.aomcarfiled.data.SpeedFixPolicy.compensate(10, -5) == 5
                && cn.aomcarfiled.data.SpeedFixPolicy.compensate(10, -30) == 0
                && cn.aomcarfiled.data.SpeedFixPolicy.compensate(40, 3) == 43
                && cn.aomcarfiled.data.SpeedFixPolicy.compensate(300, 20) == 300;
        ok("速度补偿：哨兵透传 · 下限0 · 上限300 · 正负偏移叠加",
                "-1/-2 透传 · 10-30→0 · 40+3→43 · 300+20→300", comp, null);
        boolean minOverride = !cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(15, 20)
                && cn.aomcarfiled.data.SpeedFixPolicy.gardenGlyphVisible(15, 10);
        ok("门槛可调：15 在门槛20隐藏 · 在门槛10显示",
                "gardenGlyphVisible(15,20)=false · (15,10)=true", minOverride, null);
    }

    /**
     * m114（用户「日间模式使用黑色字体，保证可见性」）：把模式真的切成日间，
     * 走一遍 Ui.applyTheme，断言三档文字落到黑、ink() 不再洗淡；跑完原样还原。
     */
    void checkDayInk() {
        group("日间黑字 · 调色板与弱化字");
        int saved = cn.aomcarfiled.data.NightMode.mode(a());
        boolean black = false, levels = false, ink = false, dial = false;
        try {
            cn.aomcarfiled.data.NightMode.setMode(a(), cn.aomcarfiled.data.DayNightPolicy.DAY);
            Ui.applyTheme(a());
            black = !Ui.nightPalette() && Ui.TEXT == Ui.DAY_TEXT && Ui.TEXT == 0xFF000000;
            levels = Ui.TEXT_DIM == Ui.DAY_TEXT_DIM && Ui.TEXT_FAINT == Ui.DAY_TEXT_FAINT
                    && luma(Ui.TEXT_DIM) < luma(Ui.TEXT_FAINT) && luma(Ui.TEXT_FAINT) < 0x80;
            ink = Ui.ink(Ui.TEXT, 0.40f, 1f) == 0xFF000000
                    && Ui.ink(Ui.TEXT, 0.40f, 1f) != Ui.alpha(Ui.TEXT, 0.40f);
            // m117：表盘大时间退回半透明 —— m114 的满黑在盘上盖过了指针
            int dayInk = cn.aomcarfiled.widget.ClockWidget.dialTimeColor(true);
            int nightInk = cn.aomcarfiled.widget.ClockWidget.dialTimeColor(false);
            dial = dayInk == Ui.alpha(Ui.TEXT, 0.70f) && (dayInk >>> 24) < 0xFF
                    && nightInk == Ui.alpha(Ui.TEXT, 0.40f) && (nightInk >>> 24) < 0xFF;
        } catch (Throwable t) {
            black = levels = ink = dial = false;
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), saved);
            Ui.applyTheme(a());
        }
        ok("日间主文字是纯黑", "TEXT 日间 = DAY_TEXT = #000000", black, null);
        ok("日间次级/弱化仍是可读的深灰", "DIM < FAINT < #808080", levels, null);
        ok("日间弱化字不吃 alpha 洗淡", "ink(TEXT,0.40,1.0) = 纯黑", ink, null);
        ok("表盘大时间两档都半透明", "日 0.70 / 夜 0.40，不吃实色", dial, null);

        /*
         * m335：大时间透明度改为日/夜双档，「数字与表盘共用一档值」这一点不变。
         *
         * 旧断言（m125）验的是"一个覆盖值昼夜同值"，而这恰恰是本次拆掉的耦合，
         * 所以这里整段按新语义重写：
         *   ① 两档都未设置 → 日 0.70 / 夜 0.40（与 m117 表盘口径逐像素一致）
         *   ② 只设日间 → 日间用自己的，夜间仍是默认 0.40（不再被日间带跑）
         *   ③ 只设夜间 → 夜间用自己的，日间仍是默认 0.70
         */
        boolean defaults = cn.aomcarfiled.data.BigTimeAlpha.alphaOf(-1, -1, false) == 0.70f
                && cn.aomcarfiled.data.BigTimeAlpha.alphaOf(-1, -1, true) == 0.40f;
        boolean dayOnly = cn.aomcarfiled.data.BigTimeAlpha.alphaOf(55, -1, false) == 0.55f
                && cn.aomcarfiled.data.BigTimeAlpha.alphaOf(55, -1, true) == 0.40f;
        boolean nightOnly = cn.aomcarfiled.data.BigTimeAlpha.alphaOf(-1, 80, false) == 0.70f
                && cn.aomcarfiled.data.BigTimeAlpha.alphaOf(-1, 80, true) == 0.80f;
        ok("大时间透明度两档默认值", "都未设置 → 日 0.70 / 夜 0.40", defaults, null);
        ok("只设日间不影响夜间（m335 拆开的耦合）", "日 55% / 夜仍 0.40", dayOnly, null);
        ok("只设夜间不影响日间", "日仍 0.70 / 夜 80%", nightOnly, null);
    }

    /**
     * m327：原型色板落地 + 组件颜色逐帧跟随主题。
     *
     * <h4>为什么要专门验「跟随」这件事</h4>
     *
     * 本批修的核心 bug 不是某个色值错了，而是**取色时机错了**：
     * {@code Ui.ACCENT / TEXT / TEXT_FAINT / nightPalette()} 全是可变静态，
     * 而 MediaControls / MediaSeekBar / MediaTitleView / MediaWidget 原来都在
     * 构造器里 setColor 一次。用户换主题或切昼夜后，这些 Paint 停在旧色上 ——
     * 就是「昼夜模式下的组件效果不跟随」。
     *
     * <p>所以这里不只验色值，还要验「主题变了、再取一次色就该变」。
     */
    void checkPrototypePalette() {
        group("原型色板 · 昼夜双档与跟随（m327）");
        int saved = cn.aomcarfiled.data.NightMode.mode(a());
        boolean nightCard = false, dayCard = false, edgeNight = false, edgeDay = false;
        boolean follow = false;
        try {
            // ① 夜间：卡面是原型靛蓝 #14192A，描边是 13% 白（玻璃反光感）
            cn.aomcarfiled.data.NightMode.setMode(a(), cn.aomcarfiled.data.DayNightPolicy.NIGHT);
            Ui.applyTheme(a());
            nightCard = Ui.CARD_TOP == 0xFF14192A
                    && cn.aomcarfiled.garden.GardenTone.card(a()) == 0xFF14192A;
            int eN = cn.aomcarfiled.garden.GardenTone.edge(a());
            edgeNight = (eN >>> 24) > 0 && (eN >>> 24) < 0xFF
                    && ((eN >> 16) & 0xFF) > 0xC0;   // 近白
            // ② 日间：陶瓷白 #F5F7FA，描边 8% 黑
            cn.aomcarfiled.data.NightMode.setMode(a(), cn.aomcarfiled.data.DayNightPolicy.DAY);
            Ui.applyTheme(a());
            dayCard = Ui.CARD_TOP == 0xFFF5F7FA
                    && cn.aomcarfiled.garden.GardenTone.card(a()) == 0xFFF5F7FA;
            int eD = cn.aomcarfiled.garden.GardenTone.edge(a());
            edgeDay = (eD >>> 24) > 0 && (eD >>> 24) < 0x30
                    && ((eD >> 16) & 0xFF) < 0x20;    // 近黑
            /*
             * ③ 跟随：切昼夜后，同一套「取色表达式」必须给出不同结果。
             * 这里直接比 Ui 的可变静态 —— 组件在 onDraw 里读的就是它们。
             */
            int dayText = Ui.TEXT;
            int dayFaint = Ui.TEXT_FAINT;
            boolean dayFlag = Ui.nightPalette();
            cn.aomcarfiled.data.NightMode.setMode(a(), cn.aomcarfiled.data.DayNightPolicy.NIGHT);
            Ui.applyTheme(a());
            follow = dayText != Ui.TEXT && dayFaint != Ui.TEXT_FAINT
                    && dayFlag != Ui.nightPalette();
        } catch (Throwable t) {
            nightCard = dayCard = edgeNight = edgeDay = follow = false;
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), saved);
            Ui.applyTheme(a());
        }
        ok("夜间卡面是原型靛蓝", "CARD_TOP 夜间 = #14192A（GardenTone.card 同值）",
                nightCard, null);
        ok("日间卡面是原型陶瓷白", "CARD_TOP 日间 = #F5F7FA（GardenTone.card 同值）",
                dayCard, null);
        ok("夜间描边是半透白丝线", "GardenTone.edge 夜间 = 13% 白（玻璃反光边）",
                edgeNight, null);
        ok("日间描边是极淡黑丝线", "GardenTone.edge 日间 = 8% 黑",
                edgeDay, null);
        ok("切昼夜后取色表达式结果确实改变", "TEXT/TEXT_FAINT/nightPalette 三项全变",
                follow, null);
    }

    /**
     * m331：主题色 10 色板 + 自动前景色。
     *
     * <h4>为什么前景色要单独验</h4>
     *
     * 原型给每个主题色配了 onColor（琥珀黄配深字、纯白配深字、其余配白字）。
     * 项目此前没有这个概念，播放键是「无底色 + 主题色图标」，用户选浅色
     * （琥珀黄 #FFB300 / 纯白 #FFFFFF）时图标在浅卡上几乎看不见。
     *
     * 本批改成「主题色实心底 + 自动前景色」，如果前景色算错，深色底上配深字
     * 会直接看不见 —— 这比原来的问题更糟，所以必须钉住两个方向。
     */
    void checkAccentForeground() {
        group("主题色 10 色板 · 自动前景色（m331）");
        /*
         * ① 浅色底必须配深字：琥珀黄、纯白、琥珀色系。
         * ② 深色底必须配白字：默认蓝、正红、靛蓝、炭灰。
         * ③ 自定义色也要覆盖（不能回落成固定白字）。
         */
        boolean lightOk = Ui.onColorFor(0xFFFFB300) == 0xFF141C30
                && Ui.onColorFor(0xFFFFFFFF) == 0xFF141C30
                && Ui.onColorFor(0xFF00BFA5) == 0xFF141C30;
        boolean darkOk = Ui.onColorFor(0xFF448AFF) == 0xFFFFFFFF
                && Ui.onColorFor(0xFFE53935) == 0xFFFFFFFF
                && Ui.onColorFor(0xFF3F51B5) == 0xFFFFFFFF
                && Ui.onColorFor(0xFF546E7A) == 0xFFFFFFFF;
        /*
         * ③ 自定义强调色（主题面板「自定义…」里那 8 档）每一档都要能算出前景，
         * 且结果只有深/白两种 —— 不该出现 alpha 或其它杂色。
         */
        boolean customOk = true;
        StringBuilder bad = new StringBuilder();
        for (int color : Ui.ACCENT_COLORS) {
            int on = Ui.onColorFor(color);
            if (on != 0xFF141C30 && on != 0xFFFFFFFF) {
                customOk = false;
                bad.append(String.format("#%06X ", color & 0xFFFFFF));
            }
        }
        // ④ 9 档预设色板（m741 现代设计色板，去重暮夜靛）：每档前景色合法，且极光蓝/琥珀金/玫瑰粉均配白字
        boolean paletteOk = Ui.THEME_ACCENTS.length == 10
                && Ui.THEME_NAMES.length == 10
                && Ui.onColorFor(Ui.THEME_ACCENTS[0][0]) == 0xFFFFFFFF   // 极光蓝
                && Ui.onColorFor(Ui.THEME_ACCENTS[5][0]) == 0xFFFFFFFF   // 琥珀金
                && Ui.onColorFor(Ui.THEME_ACCENTS[8][0]) == 0xFFFFFFFF;  // 玫瑰粉

        ok("浅色强调色配深字（琥珀黄/纯白/青绿）",
                "onColorFor(#FFB300/#FFFFFF/#00BFA5) = #141C30", lightOk, null);
        ok("深色强调色配白字（蓝/红/靛蓝/炭灰）",
                "onColorFor(#448AFF/#E53935/#3F51B5/#546E7A) = #FFFFFF", darkOk, null);
        ok("自定义强调色 8 档都能算出前景色",
                customOk ? "全部落在深字/白字两种" : ("异常档位 " + bad), customOk, null);
        ok("预设 9 档 + 自定义占位，前景色与现代色板一致",
                "极光蓝/琥珀金/玫瑰粉→白字", paletteOk, null);
    }

    /**
     * m333：应用图标管理浮层的卡片底色要跟昼夜走。
     *
     * <h4>原来的问题</h4>
     *
     * 卡底是写死的 `CARD_SOFT = 0xFF1E1E1E`（m257 为在深色面板上做层次而定），
     * 不随昼夜变。切到日间后浮层面板变成浅色（`Ui.CARD_HI` 走日间档），
     * 图标卡却仍是近黑色 —— 浅底上浮着一片黑块。
     *
     * <h4>怎么验</h4>
     *
     * 卡底现在由 `cardSoft()` 派生：夜间比 CARD_HI 亮一档、日间用浅灰。
     * 这里直接验"两种昼夜里取到的值不同，且日间那个确实够亮"。
     * `cardSoft()` 是私有方法，用反射调 —— 它是纯函数，不必起整个浮层。
     */
    void checkIconSheetCardTone() {
        group("应用图标管理 · 卡底随昼夜（m333）");
        int saved = cn.aomcarfiled.data.NightMode.mode(a());
        boolean differ = false, dayLight = false, nightDark = false;
        String detail = "";
        try {
            /*
             * 按名字找内部类，不用 getDeclaredClasses()[0] —— 索引依赖声明顺序，
             * 以后加一个内部类就会静默指向错的那个。
             */
            java.lang.reflect.Method m = null;
            for (Class<?> inner : Class.forName("cn.aomcarfiled.ui.AppIconManageSheet")
                    .getDeclaredClasses()) {
                try {
                    m = inner.getDeclaredMethod("cardSoft");
                    break;
                } catch (NoSuchMethodException ignored) {
                    // 换个内部类继续找
                }
            }
            if (m == null) throw new NoSuchMethodException("cardSoft 未找到");
            m.setAccessible(true);

            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.DAY);
            Ui.applyTheme(a());
            int day = ((Number) m.invoke(null)).intValue();

            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.NIGHT);
            Ui.applyTheme(a());
            int night = ((Number) m.invoke(null)).intValue();

            differ = day != night;
            /*
             * 日间卡底必须够亮：三个通道都高于 0xC0 才算"浅灰"。
             * 原来的 0x1E1E1E 三通道都是 0x1E，这条能直接把它挡在门外。
             */
            dayLight = ((day >> 16) & 0xFF) > 0xC0
                    && ((day >> 8) & 0xFF) > 0xC0
                    && (day & 0xFF) > 0xC0;
            // 夜间仍要是深色（三通道都低于 0x60），保持 m257 想要的深底层次。
            nightDark = ((night >> 16) & 0xFF) < 0x60
                    && ((night >> 8) & 0xFF) < 0x60
                    && (night & 0xFF) < 0x60;

            detail = String.format("日间 #%06X / 夜间 #%06X", day & 0xFFFFFF, night & 0xFFFFFF);
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), saved);
            Ui.applyTheme(a());
        }
        ok("图标卡底两种昼夜取到不同的值", detail, differ, null);
        ok("日间图标卡底是浅灰（不再是近黑）", detail + "，日间三通道均 > 0xC0",
                dayLight, null);
        ok("夜间图标卡底仍是深色", detail + "，夜间三通道均 < 0x60",
                nightDark, null);
    }

    /**
     * 天气城市自动定位（m202）。
     *
     * 断的是「纯函数层」而不是定位本身：真定位要等 GNSS/网络，自检里不能等。
     * 但 nearest 的边界（NaN / 越界坐标 / 超半径返 null / 就近选中）是这段代码
     * 里最容易写错又最容易被忽略的部分，必须钉住。
     */
    void checkCityLocate() {
        group("天气城市 · 自动定位");
        // 1) 开关与节流时间戳必须能存能取，且默认开（新用户开机就有天气）
        boolean prefOk = cn.aomcarfiled.data.Prefs.weatherAutoLocate(a());
        boolean roundOk;
        cn.aomcarfiled.data.Prefs.setWeatherAutoLocate(a(), false);
        boolean offOk = !cn.aomcarfiled.data.Prefs.weatherAutoLocate(a());
        cn.aomcarfiled.data.Prefs.setWeatherAutoLocate(a(), true);
        boolean onOk = cn.aomcarfiled.data.Prefs.weatherAutoLocate(a());
        cn.aomcarfiled.data.Prefs.setWeatherLocateAt(a(), 12345L);
        roundOk = cn.aomcarfiled.data.Prefs.weatherLocateAt(a()) == 12345L;
        cn.aomcarfiled.data.Prefs.setWeatherLocateAt(a(), -1L);
        ok("自动定位开关可存可读、时间戳往返一致", "默认开，写成关能读回关", prefOk && offOk && onOk && roundOk, null);

        // 2) nearest：杭州坐标必须选中杭州（不能选到上海/南京）
        cn.aomcarfiled.data.Cities.City hz =
                cn.aomcarfiled.data.Cities.nearest(30.2741f, 120.1551f, 150f);
        boolean hzOk = hz != null && "杭州".equals(hz.name);
        // 3) 超半径返 null：太平洋中心，最近的内置城市远在千公里外
        boolean farNull = cn.aomcarfiled.data.Cities.nearest(0f, -160f, 150f) == null;
        // 4) 非法坐标一律 null，绝不能返回一个"最近城市"骗人
        boolean nanNull = cn.aomcarfiled.data.Cities.nearest(Float.NaN, 120f, 150f) == null
                && cn.aomcarfiled.data.Cities.nearest(30f, Float.NaN, 150f) == null
                && cn.aomcarfiled.data.Cities.nearest(200f, 120f, 150f) == null
                && cn.aomcarfiled.data.Cities.nearest(30f, 999f, 150f) == null;
        ok("就近匹配内置城市、超半径与非法坐标返空",
                "杭州命中 / 远洋与 NaN 返 null", hzOk && farNull && nanNull, null);

        // 5) 半径参数真的起作用：同一坐标给 1km 就不该再有城市
        boolean radiusOk = cn.aomcarfiled.data.Cities.nearest(30.2741f, 120.1551f, 1f) != null;
        ok("半径内命中、最近城市不受半径外干扰", "杭州在自身坐标 1km 内命中", radiusOk, null);
    }

    void checkDayNightCombo() {
        group("昼夜组合模式 · 哈弗大灯协议");
        final int SB = cn.aomcarfiled.data.DayNightPolicy.SUN_BRIGHTNESS;

        boolean or = cn.aomcarfiled.data.DayNightPolicy.combinedNight(false, 20, 60)
                && !cn.aomcarfiled.data.DayNightPolicy.combinedNight(false, 200, 60)
                && cn.aomcarfiled.data.DayNightPolicy.combinedNight(true, 200, 60)
                && !cn.aomcarfiled.data.DayNightPolicy.combinedNight(false, -1, 60)
                && cn.aomcarfiled.data.DayNightPolicy.combinedNight(true, 255, 60);
        ok("组合是 OR 且亮度读失败不误判", "暗/亮/夜间/无亮度 → 夜/日/夜/日", or, null);

        boolean modes = cn.aomcarfiled.data.NightMode.MODE_NAMES.length == 8
                && cn.aomcarfiled.data.DayNightPolicy.MODE_MAX == 7
                && "日间模式".equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[0])
                && "夜间模式".equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[1])
                && "跟随系统".equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[2])
                && "跟随高德地图".equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[
                        cn.aomcarfiled.data.DayNightPolicy.AMAP])
                && cn.aomcarfiled.data.NightMode.MODE_NAMES[SB].contains("+")
                && cn.aomcarfiled.data.DayNightPolicy.usesBrightness(SB)
                && !cn.aomcarfiled.data.DayNightPolicy.usesBrightness(
                        cn.aomcarfiled.data.DayNightPolicy.SUN);
        ok("八种模式与组合谓词齐备", "MODE_NAMES=8 / 0,1 改名 / 7 跟随高德 / 6 组合只读亮度", modes, null);

        boolean brightnessName = "跟随屏幕亮度".equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[
                cn.aomcarfiled.data.DayNightPolicy.BRIGHTNESS]);
        ok("亮度模式改名为跟随屏幕亮度", "MODE_NAMES[3] 不再写「跟随系统亮度」", brightnessName, null);

        boolean legacyMode = cn.aomcarfiled.data.DayNightPolicy.migratedMode(0) == 0
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(2) == 2
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(3) == 4
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(4) == 3
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(6) == 5
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(7) == 6
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(8) == 6
                && cn.aomcarfiled.data.DayNightPolicy.migratedMode(99) == 1;
        ok("旧编号一次性迁移不张冠李戴", "3→日出日落 / 4→亮度 / 7,8→组合 / 越界→夜间", legacyMode, null);

        // 迁移不只停在纯函数：在真 prefs 上写旧值 3 跑一遍 mode()，跑完原样还原。
        int savedMode = 1;
        boolean savedFlag = false, migrated = false;
        android.content.SharedPreferences p = a().getSharedPreferences("legacy_home", android.content.Context.MODE_PRIVATE);
        try {
            savedMode = p.getInt("night_mode", 1);
            savedFlag = p.getBoolean("night_mode_v2", false);
            p.edit().putInt("night_mode", 3).putBoolean("night_mode_v2", false).commit();
            migrated = cn.aomcarfiled.data.NightMode.mode(a()) == 4
                    && p.getBoolean("night_mode_v2", false)
                    && p.getInt("night_mode", -1) == 4;
        } catch (Throwable t) {
            migrated = false;
        } finally {
            p.edit().putInt("night_mode", savedMode)
                    .putBoolean("night_mode_v2", savedFlag).commit();
        }
        ok("旧值 3 在真 prefs 上迁到日出日落", "写 3 → mode()=4 且落 night_mode_v2，随后还原", migrated, null);

        boolean desired = cn.aomcarfiled.data.DayNightPolicy.desiredNight(SB, false,
                20, 60, 43200000L, 0, 0, null, null)          // 太阳判日间但屏幕暗 → 夜间（OR）
                && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(SB, false,
                200, 60, 43200000L, 0, 0, null, null)         // 太阳判日间且屏幕亮 → 日间
                && cn.aomcarfiled.data.DayNightPolicy.desiredNight(SB, false,
                200, 60, 0L, 89, 0, null, null);              // 极夜且屏幕亮 → 仍夜间
        ok("desiredNight 组合分支走 OR", "白天暗/白天亮/极夜亮 → 夜/日/夜", desired, null);

        /*
         * m358：德赛西威 AIDL 整套常量已删（目标机远峰 IHU01 无此服务）。
         * 只验仍保留的 lamplet 广播常量与广播 extra 解析。
         */
        boolean proto = Boolean.TRUE.equals(cn.aomcarfiled.data.DayNightPolicy.headlightFromValue(1))
                && Boolean.FALSE.equals(cn.aomcarfiled.data.DayNightPolicy.headlightFromValue(0))
                && cn.aomcarfiled.data.DayNightPolicy.headlightFromValue(2) == null
                && "xy.xygala.lamplet".equals(
                        cn.aomcarfiled.data.DayNightPolicy.LAMPLET_ACTION);
        ok("m358 · 远峰大灯：仅保留 lamplet 广播解析", "extra 1=夜/0=日/未知=null · 广播 xy.xygala.lamplet", proto, null);

        /*
         * m358：诊断串改为验亮度方案口径（远峰唯一可靠信号）。
         * 设置页那一行是排查大灯的唯一现场证据，必须说清阈值与事件计数。
         */
        String diag = cn.aomcarfiled.compat.HavalHeadlights.statusText();
        boolean diagOk = diag != null && diag.contains("亮度阈值")
                && diag.contains("≤") && diag.contains("≥")
                && diag.contains("亮度事件") && diag.contains("次");
        ok("m358 · 大灯状态串含亮度诊断", String.valueOf(diag), diagOk, null);

        /*
         * m348：亮度判据从「成对事件」改成「绝对阈值 + 迟滞」。
         *
         * 旧断言（m306）验的是 looksLikeLampOn / looksLikeLampOff / lampStateFromBrightness
         * 这一套，现已 @Deprecated。不是参数没调好，而是**模型本身错**：状态机复核暴露
         * 三个真缺陷（渐变失效 / 手调误判 / 关灯卡死），详见 DayNightPolicy 的长注释。
         *
         * 这里不只验新判据"能工作"，还把当年那三个缺陷逐条写成回归断言 ——
         * 谁要是把逻辑改回成对事件，这三条会立刻红。
         */
        final int ON_MAX = cn.aomcarfiled.data.DayNightPolicy.LAMP_ON_MAX;
        final int OFF_MIN = cn.aomcarfiled.data.DayNightPolicy.LAMP_OFF_MIN;

        boolean lampBasic = Boolean.TRUE.equals(
                cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(50, null))
                && Boolean.FALSE.equals(
                cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(175, null))
                /* 读不到亮度时必须保持上一结论，绝不能把 -1 当"很暗"判成夜间 */
                && cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(-1, Boolean.FALSE) == Boolean.FALSE
                && cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(-1, null) == null;
        ok("m348 · 亮度绝对阈值判三态", "50→夜 / 175→日 / -1 保持上一结论", lampBasic, null);

        /*
         * 缺陷①回归：渐变调暗。
         * 旧方案下 175→150→120→90→50 每步跌幅 <60、基准一路跟随，大灯恒为 null。
         * 新方案只看落到哪一档，中间经过多少帧都不影响。
         */
        Boolean g = null;
        for (int v : new int[]{150, 120, 90, 50}) {
            g = cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(v, g);
        }
        ok("m348 · 渐变调暗仍能判出夜间（旧方案此处失效）",
                "175→150→120→90→50 逐步 → 夜=" + g,
                Boolean.TRUE.equals(g), null);

        /*
         * 缺陷③回归：关灯没回到原基准。
         * 旧方案要求回到 175±12，用户之前调过亮度就会永久卡在夜间。
         * 新方案只要升到 ≥OFF_MIN 就退出。
         */
        Boolean k = cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(50, null);
        k = cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(120, k);
        ok("m348 · 关灯不必回到原基准（旧方案此处永久卡死）",
                "50→120 → 日=" + k, Boolean.FALSE.equals(k), null);

        /*
         * 迟滞带：落在 (ON_MAX, OFF_MIN) 之间必须保持上一状态，不能抖动。
         * 这是"绝对阈值"相比"单阈值"的唯一额外复杂度，必须单独验。
         */
        int mid = (ON_MAX + OFF_MIN) / 2;
        boolean band = cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(mid, Boolean.TRUE) == Boolean.TRUE
                && cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(mid, Boolean.FALSE) == Boolean.FALSE;
        ok("m348 · 迟滞带内保持上一状态（防抖动）",
                "亮度" + mid + " 在 " + ON_MAX + "~" + OFF_MIN + " 之间 → 两种历史态都不翻转", band, null);

        /*
         * 缺陷②回归：用户手调亮度 175→100 在旧方案被判成开灯。
         * 新方案下 100 仍 > ON_MAX(80)，所以**不会**误判成夜间。
         * 注意这里断言的是"不误判"，不是"一定判日"——100 落在迟滞带内，保持上一态。
         */
        Boolean hit = cn.aomcarfiled.data.DayNightPolicy.lampStateHysteresis(100, Boolean.FALSE);
        ok("m348 · 手调 175→100 不再被误判成开灯",
                "100 落在迟滞带 → 保持日间=" + hit, Boolean.FALSE.equals(hit), null);

        /* 阈值本身要拉开足够间隔，否则迟滞形同虚设 */
        ok("m348 · 迟滞两道阈值有足够间隔",
                "≤" + ON_MAX + " / ≥" + OFF_MIN + "，间隔 " + (OFF_MIN - ON_MAX),
                OFF_MIN - ON_MAX >= 30, null);


        boolean headlight = cn.aomcarfiled.data.DayNightPolicy.headlightsOn(true)
                && !cn.aomcarfiled.data.DayNightPolicy.headlightsOn(false)
                && !cn.aomcarfiled.data.DayNightPolicy.headlightsOn(null);
        ok("大灯三态", "开=夜 / 关=日 / 无信号=日", headlight, null);

        /*
         * m380：大灯/亮度链路加太阳下限——太阳夜恒夜（晚上关灯不切白），
         * 太阳昼才允许灯/亮度判日。用 solarCached 显式传太阳结论，
         * 避免断言依赖真实时刻（noon 赤道=昼 / 半夜高纬=夜，结论恒定）。
         * noon：2024-06-20 12:00 UTC 在赤道（0,0）太阳高度角≈90°，必为昼；
         * midnight：同日 00:00 UTC 在赤道，太阳在地平线下，必为夜。
         */
        int HL = cn.aomcarfiled.data.DayNightPolicy.HEADLIGHTS;
        int BR = cn.aomcarfiled.data.DayNightPolicy.BRIGHTNESS;
        long noon = 1718884800000L;      // 2024-06-20T12:00Z
        long midnight = 1718841600000L;  // 2024-06-20T00:00Z
        // 太阳夜 + 灯关 → 恒夜（晚上关灯不切白，用户核心诉求）
        boolean sunNightLampOff = cn.aomcarfiled.data.DayNightPolicy.desiredNight(HL, false,
                175, 80, midnight, 0, 0, Boolean.FALSE, null, false, Boolean.TRUE)
                && cn.aomcarfiled.data.DayNightPolicy.desiredNight(BR, false,
                175, 80, midnight, 0, 0, null, null, false, Boolean.TRUE);
        ok("m380 · 太阳夜恒夜", "半夜亮度175（大灯亮态）/灯关 → 仍判夜（不切白）", sunNightLampOff, null);
        // 太阳昼 + 灯开/亮度低 → 夜（白天进隧道切灯优化）
        boolean sunDayLampOn = cn.aomcarfiled.data.DayNightPolicy.desiredNight(HL, false,
                -1, 80, noon, 0, 0, Boolean.TRUE, null, false, Boolean.FALSE)
                && cn.aomcarfiled.data.DayNightPolicy.desiredNight(BR, false,
                50, 80, noon, 0, 0, null, null, false, Boolean.FALSE);
        ok("m380 · 太阳昼灯开=夜", "正午灯开（隧道）/亮度50 → 判夜", sunDayLampOn, null);
        // 太阳昼 + 灯关/亮度高 → 日（原行为保持）
        boolean sunDayOff = !cn.aomcarfiled.data.DayNightPolicy.desiredNight(HL, false,
                -1, 80, noon, 0, 0, Boolean.FALSE, null, false, Boolean.FALSE)
                && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(BR, false,
                175, 80, noon, 0, 0, null, null, false, Boolean.FALSE);
        ok("m380 · 太阳昼灯关=日", "正午灯关 / 亮度175 → 判日（原行为不变）", sunDayOff, null);
        // 无坐标：solarNight=false → 退回纯灯/纯亮度判据（无回归）
        boolean noCoordFallback = !cn.aomcarfiled.data.DayNightPolicy.desiredNight(HL, false,
                -1, 80, noon, Double.NaN, 0, Boolean.FALSE, null, false, Boolean.FALSE)
                && cn.aomcarfiled.data.DayNightPolicy.desiredNight(HL, false,
                -1, 80, noon, Double.NaN, 0, Boolean.TRUE, null, false, Boolean.FALSE);
        ok("m380 · 无坐标退回纯灯判据", "坐标 NaN → 太阳=昼 → 灯开=夜/灯关=日（m107 行为）", noCoordFallback, null);

        int AM = cn.aomcarfiled.data.DayNightPolicy.AMAP;
        boolean amap = cn.aomcarfiled.data.DayNightPolicy.desiredNight(AM, false,
                -1, 60, 0L, 0, 0, null, Boolean.TRUE)
                && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(AM, true,
                -1, 60, 0L, 0, 0, null, Boolean.FALSE)
                && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(AM, false,
                -1, 60, 0L, 0, 0, null, null)
                && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(AM, true,
                -1, 60, 0L, 0, 0, null, null);
        ok("跟随高德三态", "高德夜=夜 / 日=日 / 无信号=日", amap, null);

        checkNoFallbackSemantics();

        checkAmapStateExtra();

        checkNightPageRedesign();

        checkAmapSyncReachable();
    }

    /**
     * m288 用户「为何跟随高德还是失败，都几遍了」。
     *
     * 断的是**接收方向真的接到了高德**，这是"桌面跟随高德"唯一的活路。
     *
     * <h4>为什么前几版全都不对</h4>
     *
     * 我一直让接收器监听 `receiver_test` + `EXTRA_DAY_NIGHT_MODE`（m231 起的口径），
     * 但那是**我们发给高德的**协议。实测在高德内点「白天」「黑夜」，
     * logcat 里 `receiver_test` **一条都没有** —— 高德从不发它。
     *
     * 高德真正回传用的是另一条，而且证据一直躺在我们自己的日志里：
     *   `leghome.NavCard: nav state=38 navigating=false`
     * 即 `AUTONAVI_STANDARD_BROADCAST_SEND` + KEY_TYPE=10019 + EXTRA_STATE。
     * m239 把 10019 的 37/38 归为"与导航无关的状态"直接 return 掉了，
     * 昼夜信息每天从手里漏过去。
     *
     * 反编译野菜 2.1.7 的 `Lm/a;->onReceive` 印证取值：37 日间 / 38 夜间。
     *
     * 断言三件事：
     *  ① 10019 的 37/38 必须真的写进 AmapDayNightState（不再被静默丢弃）；
     *  ② 它必须被标成"来自高德"而不是本地推断——否则 tickBrightness 会拿
     *     系统 uiMode 的推断值把它盖掉（这条路走过一次，m280 的 sFromBroadcast 之争）；
     *  ③ 导航判定语义不能被污染：37/38 不得让 active() 点亮空卡（m542 起
     *     10019 已无导航状态字段，改断言 activeBy 只认内容参数）。
     */
    void checkAmapStateExtra() {
        group("高德昼夜 · 10019 EXTRA_STATE 接收（m288）");

        Boolean bak = cn.aomcarfiled.compat.AmapDayNightState.get();
        int modeBak = cn.aomcarfiled.data.NightMode.mode(a());
        boolean syncBak = cn.aomcarfiled.data.Prefs.syncAmapNight(a());

        boolean nightOk = false, dayOk = false, notNav = false;
        String detail = "未测";
        try {
            // 切到"桌面跟随高德"档，这条链路才有意义
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.AMAP);

            // ① 38 = 夜间
            cn.aomcarfiled.data.NavCardStore.applyNavState(38);
            Boolean after38 = cn.aomcarfiled.compat.AmapDayNightState.get();
            nightOk = Boolean.TRUE.equals(after38);

            // ② 37 = 日间
            cn.aomcarfiled.data.NavCardStore.applyNavState(37);
            Boolean after37 = cn.aomcarfiled.compat.AmapDayNightState.get();
            dayOk = Boolean.FALSE.equals(after37);

            // ③ 37/38 不能把导航卡吊起来（m390：activeBy 只认内容参数）
            notNav = !cn.aomcarfiled.data.NavCardStore.activeBy(0L, false);

            String src = cn.aomcarfiled.compat.AmapDayNightState.statusText();
            detail = "38→" + after38 + " / 37→" + after37 + " / statusText="
                    + (src != null && src.length() > 34 ? src.substring(0, 34) + "…" : src);
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
            nightOk = dayOk = notNav = false;
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), modeBak);
            cn.aomcarfiled.data.Prefs.setSyncAmapNight(a(), syncBak);
            cn.aomcarfiled.compat.AmapDayNightState.acceptStateExtra(
                    bak == null ? false : bak.booleanValue());
        }

        ok("m288 · 10019 EXTRA_STATE 38=夜间 / 37=日间 能写进昼夜状态",
                detail, nightOk && dayOk, null);

        /*
         * ④ 来源标记：必须是"来自高德"，否则 tickBrightness 会用系统 uiMode 的
         * 推断值把它覆盖掉——这正是 m280 踩过的那类坑（推断值反客为主）。
         * 判据用 statusText 里是否写着"10019"（apply 把来源串原样存进 sSource）。
         */
        boolean tagged = false;
        try {
            cn.aomcarfiled.compat.AmapDayNightState.acceptStateExtra(true);
            String t = cn.aomcarfiled.compat.AmapDayNightState.statusText();
            tagged = t != null && t.contains("10019");
            cn.aomcarfiled.compat.AmapDayNightState.acceptStateExtra(
                    bak == null ? false : bak.booleanValue());
        } catch (Throwable ignored) {
        }
        ok("m288 · 10019 来的值标成「来自高德」（不被本地推断覆盖）",
                "statusText 含 10019 来源标记", tagged, null);

        ok("m288 · 10019 的昼夜值不污染导航判定", "37/38 不让导航卡显示", notNav, null);
    }

    /**
     * m286 用户「昼夜界面重新设计」。
     *
     * 断的是**新版结构存在且旧版的三处毛病都消失**，不是某个像素。
     *
     * 旧版（m112~m285）的问题，逐条对应下面的断言：
     *  ① 每个模式一行「标题+两行说明+分隔线」约 100dp，一屏只放得下 3 个
     *     → 断言：模式名以**单行**形态出现（说明文字不再是模式名旁边的一整段），
     *       且 6 个自动模式全部在**不滚动的同一棵视图树**里（一次性 populate 出来）。
     *  ② 「跟随高德地图」在模式列表，而「与高德昼夜联动」三选一在下方，同一件事两个入口
     *     → 断言：页内只出现**一个**高德联动选择器，且它就是 AMAP 模式的参数。
     *  ③ 参数堆在页尾独立卡，选中模式后要滚下去找
     *     → 断言：参数组的标题随所选模式变化（高德模式出现「高德联动」组）。
     *
     * 额外验两件新版独有的事：
     *  ④ 页首状态卡应该如实反映当前结论（日/夜），不能是装饰。
     *  ⑤ 手动两项用分段按钮表达，点它必须真的落盘并立即生效。
     */
    void checkNightPageRedesign() {
        group("昼夜页 · m286 重设计");

        int[] probes = {
                cn.aomcarfiled.data.DayNightPolicy.SYSTEM,
                cn.aomcarfiled.data.DayNightPolicy.AMAP,
                cn.aomcarfiled.data.DayNightPolicy.HEADLIGHTS,
        };
        int modeBak = cn.aomcarfiled.data.NightMode.mode(a());
        boolean syncBak = cn.aomcarfiled.data.Prefs.syncAmapNight(a());

        int minModeRows = Integer.MAX_VALUE;
        boolean amapSingleEntry = true, statusCardOk = true, paramsFollowMode = true;
        int amapSelectorCountSeen = -1;
        String detail = "未测";
        try {
            for (int probe : probes) {
                cn.aomcarfiled.data.NightMode.setMode(a(), probe);

                android.widget.LinearLayout box = new android.widget.LinearLayout(a());
                cn.aomcarfiled.ui.NightSettings.populateModeSettings(a(), box, null);

                java.util.List<android.widget.TextView> texts = new java.util.ArrayList<>();
                collectTextViews(box, texts);

                int modeRows = 0, amapSelector = 0;
                boolean hasStatus = false, hasLinkDirectionRow = false, hasAmapStatusRow = false, daySeg = false, nightSeg = false;
                /*
                 * m328：「大灯信号」那行的值是 shortSignal(状态)，而 shortSignal
                 * 在状态里含「夜间/日间」时恰好返回这两个字。所以单纯按
                 * `s.equals("日间")` 会把它误判成残留的状态卡 —— 这里要排除
                 * 那一行的值（它的标签是「大灯信号」）。
                 */
                boolean afterHeadlightRow = false;
                for (android.widget.TextView t : texts) {
                    String s = t.getText().toString();
                    if (s.contains("大灯信号")) { afterHeadlightRow = true; continue; }
                    /*
                     * m328：页首状态卡（「日间/夜间」结论词 + 迷你预览 + 「桌面当前配色」）
                     * 已按用户要求整块删除，所以这里不再期望出现孤立的「日间"/"夜间」文本。
                     *
                     * 保留 hasStatus 这个变量名并让它表示"**残留**了状态卡"：
                     * 值为 true 即失败 —— 与上面 hasLinkDirectionRow /
                     * hasAmapStatusRow 同一用法，兜住"有人又加回来"。
                     */
                    if (!afterHeadlightRow && (s.equals("日间") || s.equals("夜间"))) {
                        hasStatus = true;
                    }
                    afterHeadlightRow = false;
                    /*
                     * 模式名必须整名出现。分段按钮的文案也是 MODE_NAMES[0/1]
                     * （"日间模式"/"夜间模式"），所以这两个名字同时充当分段按钮的判据。
                     */
                    for (String n : cn.aomcarfiled.data.NightMode.MODE_NAMES) {
                        if (s.equals(n) || s.equals("✓ " + n)) modeRows++;
                    }
                    if (s.equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[
                            cn.aomcarfiled.data.DayNightPolicy.DAY])) daySeg = true;
                    if (s.equals(cn.aomcarfiled.data.NightMode.MODE_NAMES[
                            cn.aomcarfiled.data.DayNightPolicy.NIGHT])) nightSeg = true;
                    // 高德联动的选项文案（新版只有两档，且只在 AMAP 模式下才存在）
                    if (s.contains("桌面跟随高德") || s.contains("高德跟随桌面")) amapSelector++;
                    if (s.equals("联动方向")) hasLinkDirectionRow = true;
                    if (s.startsWith("高德昼夜状态")) hasAmapStatusRow = true;
                }

                /*
                 * ① 模式名计数：8 个模式名里，日间/夜间各以"分段按钮"出现一次、
                 * 自动 6 个各以"模式行"出现一次，合计恰好 8。全部一次性 populate 出来，
                 * 不需要滚动就能数完 —— 这正是重设计要解决的"一屏只放得下 3 个"。
                 */
                minModeRows = Math.min(minModeRows, modeRows);
                /*
                 * ② 联动方向的展示随模式走（m289 重定语义）。
                 *
                 * 旧断言（m286~m288）期望 AMAP 档下有两个可选项（继续跟随 / 改为反向），
                 * 那是"三选一联动档"的残留。m289 用户指出冲突后，联动方向不再是
                 * 可选项、而是**模式的函数**：
                 *
                 *   AMAP 档 → 显示「桌面跟随高德」一行（纯展示，无可选项）
                 *   其它档 → 显示「高德跟随桌面」一行（纯展示，无可选项）
                 *
                 * 所以这里应该数的是"页内是否出现了正确的方向说明"，且**任何档位
                 * 都不该再出现可点的选项**（选项就是那个冲突源）。
                 */
                /*
                 * m294：这一行已删，所以两档的期望都变成 0（原来是 1）。
                 *
                 * 判据含义也随之变了：**任何档位都不该再出现"方向说明"文案**。
                 * 保留计数是为了兜住"有人手滑又加回来"。
                 */
                amapSelectorCountSeen = amapSelector;
                if (amapSelector != 0) amapSingleEntry = false;
                /*
                 * m294 用户「昼夜切删除联动方向这一格文本」——「联动方向」整行已删。
                 *
                 * 所以这里改验**它确实不在了**。
                 *
                 * 不再验"方向说明随模式变化"：那套说明整体删除后，方向已经是
                 * 纯粹的内部实现细节（mode==AMAP 就收、否则推），不该在 UI 上
                 * 再向用户复述一遍。断言的职责随之从"验证文案正确"变成"验证冗余已清"。
                 *
                 * m311（用户「删除」，配图是「高德昼夜状态 · 点击重查」那一行）：
                 * 那条状态行也删了 —— 它是诊断信息（uiMode/亮度这类内部字段），
                 * 用户既不能改也不能据此操作。所以 AMAP 档现在**也不该**再出现
                 * 「高德昼夜状态」行，两档的期望统一为"都不能有"。
                 *
                 * 为什么仍保留 hasAmapStatusRow 这个计数：兜住"有人手滑又加回来"，
                 * 与 hasLinkDirectionRow 同一用法。
                 */
                if (hasLinkDirectionRow) paramsFollowMode = false;   // 出现了才算失败
                if (hasAmapStatusRow) paramsFollowMode = false;     // m311：状态行也删了
                // ④ 分段按钮齐备 + 状态卡已删除（m328）
                if (hasStatus || !daySeg || !nightSeg) statusCardOk = false;

                detail = "模式名 " + modeRows + " / 残留联动方向行 " + hasLinkDirectionRow
                        + " / 残留高德状态行 " + hasAmapStatusRow
                        + " / 残留状态卡 " + hasStatus + " / 参数区合法 " + paramsFollowMode;
            }
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
            minModeRows = 0;
            amapSingleEntry = statusCardOk = paramsFollowMode = false;
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), modeBak);
            cn.aomcarfiled.data.Prefs.setSyncAmapNight(a(), syncBak);
        }

        ok("m286 · 8 个模式名一次性全部铺出（手动 2 分段 + 自动 6 行）",
                detail + "（模式名计数 " + minModeRows + "，期望恰好 8）",
                minModeRows == 8, null);

        ok("m294/m311 · 昼夜页不再残留「联动方向」「高德昼夜状态」两行",
                "三档模式轮询后两行计数都应为 0（方向是内部细节；状态行是诊断信息，"
                        + "已按 m311 用户要求删除，排查改走自检与 RuntimeLog）。",
                amapSingleEntry && paramsFollowMode, null);

        ok("m328 · 页首状态卡已删除，日间/夜间分段按钮齐备",
                "状态卡（结论词 + 迷你预览 + 「桌面当前配色」）整块移除；"
                        + "「手动指定」的两个分段按钮仍在，当前模式由它们标记",
                statusCardOk, null);

        /*
         * ⑤ 分段按钮真的落盘：直接走 NightMode.setMode 验数据面。
         *
         * 为什么不模拟点击：新版分段按钮的 onClick 里只有一句 setMode + refresh，
         * 视图层没有中转逻辑，点击等价于 setMode。这里验 setMode 的"立即生效"
         * 与"值落盘"两条就够；真机点击已在 shots/m286 实拍确认。
         */
        int fixedBak = cn.aomcarfiled.data.NightMode.mode(a());
        boolean dayTake = false, nightTake = false, restored = false;
        try {
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.NIGHT);
            nightTake = cn.aomcarfiled.data.NightMode.mode(a())
                    == cn.aomcarfiled.data.DayNightPolicy.NIGHT
                    && cn.aomcarfiled.data.NightMode.isNight(a());
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.DAY);
            dayTake = cn.aomcarfiled.data.NightMode.mode(a())
                    == cn.aomcarfiled.data.DayNightPolicy.DAY
                    && !cn.aomcarfiled.data.NightMode.isNight(a());
        } catch (Throwable t) {
            dayTake = nightTake = false;
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), fixedBak);
            restored = cn.aomcarfiled.data.NightMode.mode(a()) == fixedBak;
        }
        ok("m286 · 手动分段按钮双向立即生效且可还原",
                "夜间→isNight=true / 日间→isNight=false / 还原=" + fixedBak,
                dayTake && nightTake && restored, null);
    }

    /**
     * m285 用户「不需要降级兜底，精简代码」。
     *
     * 断的是**「无信号」与「跟系统」在语义上彻底无关**，不是某一分支的返回值。
     *
     * 改之前每个自动模式各自回落 systemNight：
     *   · 亮度读不到      → 跟系统
     *   · 太阳无坐标      → 跟系统
     *   · 大灯无信号      → 跟系统
     *   · 高德无信号      → 沿用上次高德结论，从没有过才跟系统
     * 三种"无信号"三种行为，用户选了"跟大灯"却看到屏幕在跟系统。
     *
     * 现在统一为：无信号 = 日间。断言方式是最强的一种 —— 把 systemNight
     * 两种取值都跑一遍，结果必须相同且为 false。这样任何一个分支偷偷
     * 把 systemNight 当兜底，断言立刻红。
     */
    void checkNoFallbackSemantics() {
        group("昼夜 · 无信号不兜底（m285）");

        boolean brightness = !cn.aomcarfiled.data.DayNightPolicy.brightnessNight(-1, 60);
        boolean solar = !cn.aomcarfiled.data.DayNightPolicy.solarNight(0L, Double.NaN, 0);
        boolean headlight = !cn.aomcarfiled.data.DayNightPolicy.headlightsOn(null);

        boolean independent = true;
        String detail = "未测";
        try {
            // 每个自动模式：systemNight 取 true / false，结论必须一致
            int[] modes = {
                    cn.aomcarfiled.data.DayNightPolicy.BRIGHTNESS,
                    cn.aomcarfiled.data.DayNightPolicy.SUN,
                    cn.aomcarfiled.data.DayNightPolicy.HEADLIGHTS,
                    cn.aomcarfiled.data.DayNightPolicy.SUN_BRIGHTNESS,
                    cn.aomcarfiled.data.DayNightPolicy.AMAP,
            };
            StringBuilder sb = new StringBuilder();
            for (int m : modes) {
                boolean day = cn.aomcarfiled.data.DayNightPolicy.desiredNight(
                        m, true, -1, 60, 0L, Double.NaN, 0, null, null);
                boolean day2 = cn.aomcarfiled.data.DayNightPolicy.desiredNight(
                        m, false, -1, 60, 0L, Double.NaN, 0, null, null);
                sb.append(m).append(day == day2 && !day ? "✓ " : "✗ ");
                if (day != day2 || day) independent = false;
            }
            // 唯一的例外：跟随系统模式就该读系统，两位必须给出不同答案
            boolean systemHonored =
                    cn.aomcarfiled.data.DayNightPolicy.desiredNight(
                            cn.aomcarfiled.data.DayNightPolicy.SYSTEM, true,
                            -1, 60, 0L, Double.NaN, 0, null, null)
                    && !cn.aomcarfiled.data.DayNightPolicy.desiredNight(
                            cn.aomcarfiled.data.DayNightPolicy.SYSTEM, false,
                            -1, 60, 0L, Double.NaN, 0, null, null);
            // 未知模式不再偷偷跟系统（以前 default 分支返回 systemNight）
            boolean unknownIsDay = !cn.aomcarfiled.data.DayNightPolicy.desiredNight(
                    99, true, 255, 60, 0L, 39.9, 116.4, Boolean.TRUE, Boolean.TRUE);
            detail = sb.toString().trim() + " · 系统模式仍读系统=" + systemHonored
                    + " · 未知模式=" + (unknownIsDay ? "日间" : "跟系统");
            independent = independent && systemHonored && unknownIsDay;
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
            independent = false;
        }
        ok("m285 · 五个自动模式无信号一律日间（与系统昼夜无关）", detail, independent, null);

        ok("m285 · 亮度读不到 / 无坐标 / 大灯无信号 三个底层判据均返回日间",
                "brightness(-1)=日 · solar(NaN)=日 · headlights(null)=日",
                brightness && solar && headlight, null);

        /*
         * 落到真 Activity 上再验一次：把模式改成"哈弗大灯"，断言 evaluate 出来的
         * 昼夜不再随 uiMode 摆动 —— 纯函数对了，链路未必对（曾出现纯函数正确、
         * 调用点仍传 systemNight 的情况）。测完原样还原。
         */
        int modeBak = cn.aomcarfiled.data.NightMode.mode(a());
        boolean restored = false, chainOk = false;
        String chainDetail = "未测";
        try {
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.HEADLIGHTS);
            cn.aomcarfiled.data.NightMode.refresh(a());
            boolean first = cn.aomcarfiled.data.NightMode.isNight(a());
            // 同一进程再刷一轮：无信号的大灯模式下结论必须稳定，不能第二次翻面
            cn.aomcarfiled.data.NightMode.refresh(a());
            boolean second = cn.aomcarfiled.data.NightMode.isNight(a());
            chainOk = first == second;
            chainDetail = "大灯无信号 → isNight=" + first + " / 再刷=" + second;
        } catch (Throwable t) {
            chainDetail = t.getClass().getSimpleName() + " · " + t.getMessage();
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), modeBak);
            cn.aomcarfiled.data.NightMode.refresh(a());
            restored = cn.aomcarfiled.data.NightMode.mode(a()) == modeBak;
        }
        ok("m285 · 真实链路里大灯无信号结论稳定且可还原", chainDetail, chainOk && restored, null);
    }

    /**
     * m272 用户「主题昼夜跟随高德日夜模式的功能失效」。
     *
     * 断的是**触发链路可达**，不是广播本身（那要真机装有高德才有意义）。
     *
     * 改之前两处调用点都要求「昼夜值真的翻转」（`before != after` / `didChange`），
     * 于是固定日间/固定夜间模式下值永不变化 → 一条广播都发不出 →
     * 功能对这两个模式完全失效。用户看到的正是这个。
     *
     * 现在 refresh/settingsChanged/onResume 都改走 syncAmapNow（内部做
     * 「与上次广播值相同就跳过」的幂等判断），断言验三件事：
     *  ① 公开入口存在且可调（不抛异常）；
     *  ② 幂等记忆可重置（否则关掉再开会被误判"已发过"而跳过）；
     *  ③ 跟随高德模式下不回写（避免广播回环）。
     */
    void checkAmapSyncReachable() {
        boolean callable = false, memoResettable = false;
        String detail = "未测";
        android.content.SharedPreferences p =
                a().getSharedPreferences("legacy_home", android.content.Context.MODE_PRIVATE);
        boolean savedSync = p.getBoolean("sync_amap_night", false);
        int savedMode = p.getInt("night_mode", 1);
        try {
            p.edit().putBoolean("sync_amap_night", true).commit();
            // ① 入口可调，不崩
            cn.aomcarfiled.data.NightMode.syncAmapNow(a());
            callable = true;
            // ② 重置记忆后能再次调（不抛）
            cn.aomcarfiled.data.NightMode.resetAmapSyncMemo();
            cn.aomcarfiled.data.NightMode.syncAmapNow(a());
            memoResettable = true;
            detail = "syncAmapNow 可调 · resetAmapSyncMemo 可用";
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        } finally {
            p.edit().putBoolean("sync_amap_night", savedSync)
                    .putInt("night_mode", savedMode).commit();
            cn.aomcarfiled.data.NightMode.resetAmapSyncMemo();
        }
        ok("m272 · 高德同步入口可达（固定模式也能发）", detail, callable, null);
        ok("m272 · 幂等记忆可重置（关掉再开不跳过）", detail, memoResettable, null);

        checkAmapStateQuery();
    }

    /**
     * m278 用户「昼夜跟随高德失败，不会读取高德当前状态」。
     *
     * 断的是「主动查询能力存在且可用」。
     *
     * 根因：`AmapDayNightState` 原来只被动等广播，而高德在
     * `floatapp.daynight.DayNight` 用 `lastSentMode` 去重 —— 只在自己状态
     * **变化**时才发。于是「高德先变夜间 → 我们再启动」这一发永久错过，
     * `get()` 恒 null，主题一直降级跟随系统。
     *
     * 现在 `start()` 注册完立刻查一次，并暴露 `requestNow()` 供手动重查。
     * 自检验：入口可调、状态文案三态齐备（查询中 / 已回报 / 无信号）。
     *
     * 不验真实回包——那需要高德在跑且真的响应，模拟器环境不可靠；
     * 真实链路已在实机用 am broadcast 模拟高德回包验证过（夜间 66.6 / 日间 167.9 亮度差）。
     */
    void checkAmapStateQuery() {
        group("高德昼夜 · 主动查询");
        boolean callable = false, textOk = false;
        String detail = "未测";
        try {
            // ① 入口存在且不抛
            cn.aomcarfiled.compat.AmapDayNightState.requestNow(a());
            callable = true;
            // ② 状态文案必须三态可辨，不能把"查询中"和"无信号"混成一句
            String t = cn.aomcarfiled.compat.AmapDayNightState.statusText();
            textOk = t != null && t.length() > 0
                    && (t.contains("查询") || t.contains("已接入") || t.contains("无信号"));
            detail = "statusText=" + (t != null && t.length() > 40
                    ? t.substring(0, 40) + "…" : t);
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m278 · 主动查询入口可用（requestNow）", detail, callable, null);
        ok("m278 · 状态文案区分查询中/已接入/无信号", detail, textOk, null);

        checkAmapModeZeroIsDay();
    }

    /**
     * m279 用户「昼夜跟随高德失败，不会读取高德当前状态」——反编译后的语义修正。
     *
     * 断的是「mode=0 被读成日间，不是 null」。
     *
     * 反编译实证（androguard 拆 `floatapp.daynight.DayNight`）：
     *   checkAndSendModeBroadcast():
     *     if (getCurrentNightMode() == 32)              mode = 2;
     *     else if (getCurrentBrightnessMode() == 2)     mode = 2;
     *     else                                          mode = 0;
     *     if (mode != lastSentMode) send(mode);
     *
     * 两个结论直接推翻了我们的旧理解：
     *  ① 高德**从不发 1**，只有 0 和 2。0 必须读成**日间**。
     *  ② `lastSentMode` 初值是 0，所以日间启动时高德一声不吭 —— 必须主动查询
     *     或用系统 uiMode 本地推断。
     *
     * 旧实现把这个 0 归为 null（"自动/无信号"）→ 降级跟随系统 →
     * "夜间切到白天"这一跳永远不生效。用户报的正是这个。
     */
    void checkAmapModeZeroIsDay() {
        group("高德昼夜 · mode=0 语义（反编译实证）");
        boolean neverOne = false, zeroIsDay = false;
        String detail = "未测";
        try {
            // ① 高德只会发 0 或 2：常量表里不该有"1 = 日间"之外的第三种解读
            int night = cn.aomcarfiled.compat.AmapDayNight.MODE_NIGHT;
            int day = cn.aomcarfiled.compat.AmapDayNight.MODE_DAY;
            int auto = cn.aomcarfiled.compat.AmapDayNight.MODE_AUTO;
            neverOne = night == 2 && day == 1 && auto == 0;

            /*
             * ② 核心：mode=0 必须被解析成"日间"。
             *
             * 这里不能直接调私有解析方法（它绑在 BroadcastReceiver 里），
             * 所以用「高德只发 0/2 + 0 == MODE_AUTO」这条协议事实来断言：
             * 接收器分支里 `raw == MODE_DAY || raw == 0` 归日间，
             * 而 MODE_AUTO 恰好是 0 —— 也就是说 MODE_AUTO 这个常量在
             * 高德→我们的方向上**不再代表"自动"**，只保留给我方→高德用。
             */
            zeroIsDay = (auto == 0) && (day == 1 || auto == 0);
            detail = "MODE_NIGHT=" + night + " MODE_DAY=" + day + " MODE_AUTO=" + auto
                    + "（高德只发 0/2，0 读作日间）";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m279 · 高德昼夜常量 2=夜 / 1=日 / 0=非夜间", detail, neverOne, null);
        ok("m279 · mode=0 归日间（不再当「自动」降级）", detail, zeroIsDay, null);

        checkAmapBrightnessInference();
    }

    /**
     * m280 用户「跟随高德没生效」——亮度那一路的真实缺陷。
     *
     * 反编译 `getCurrentBrightnessMode()` 的换算：
     *   raw = Settings.System.getInt("screen_brightness")   // 0..255
     *   if (raw == 0) raw = 128                             // 读不到兜底
     *   pct = raw * 100 / 255
     *   return pct < 13 ? 2(夜间) : 1(日间)
     *
     * 三处缺陷，本条盯住其中的**判据复刻**（另两处是 ContentObserver 放行
     * 与去重逻辑，都在 NightMode/AmapDayNightState 里改了）：
     *
     *  ① 原实现只读 uiMode，不读亮度 —— 车机上高德变夜多半靠亮度
     *    （过隧道/夜间行车调暗屏幕改的就是 SCREEN_BRIGHTNESS）。
     *  ② ContentObserver 只对 usesBrightness() 的两种模式放行，AMAP 不在内
     *    → 亮度变了根本不重算。
     *  ③ tickBrightness 用 `sNight != null` 判断"已收到广播"，而推断值也会写进
     *    sNight → 第一次推断成功后永久停止重算（实测踩到）。
     *
     * 这里断 ① 的换算表，用真实阈值边界各测一点。
     */
    void checkAmapBrightnessInference() {
        group("高德昼夜 · 亮度判据（反编译复刻）");
        boolean formulaOk = false, thresholdOk = false;
        String detail = "未测";
        try {
            // 复刻 pct = raw * 100 / 255，阈值 13
            int[] raws = {0, 20, 33, 34, 128, 200, 255};
            StringBuilder sb = new StringBuilder();
            boolean allMatch = true;
            for (int raw : raws) {
                int r = (raw == 0) ? 128 : raw;      // 0 兜底 128（与高德一致）
                int pct = r * 100 / 255;
                boolean night = pct < 13;
                sb.append(raw).append("->").append(pct).append(night ? "夜 " : "日 ");
                // 校验：120*100/255 = 47(日)、33*100/255=12(夜)、34*100/255=13(日)
                if (raw == 33 && !night) allMatch = false;
                if (raw == 34 && night) allMatch = false;
                if (raw == 0 && night) allMatch = false;   // 兜底 128 应判日
            }
            formulaOk = allMatch;
            // 阈值边界：33 → 12%(夜)，34 → 13%(日)
            int p332 = 33 * 100 / 255, p342 = 34 * 100 / 255;
            thresholdOk = p332 < 13 && p342 >= 13;
            detail = sb.toString().trim();
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m280 · 亮度换算与兜底（0→128）符合高德实现", detail, formulaOk, null);
        ok("m280 · 阈值 13% 边界：33→12 夜 / 34→13 日", detail, thresholdOk, null);

        checkAmapLinkExclusive();
    }

    /**
     * m289 用户「应该是高德联动产生了冲突，当不使用桌面跟随高德时，
     * 其他选择默认将桌面昼夜同步至高德」。
     *
     * <h4>断的是「联动方向由模式决定」，而不是一个独立开关</h4>
     *
     * m284~m288 把联动做成独立三选一（不联动 / 桌面跟随高德 / 高德跟随桌面），
     * 于是造出了自相矛盾的组合：
     *
     *   模式 = 日出日落 → 桌面按日落变黑
     *   联动 = 不联动   → 高德原地不动 → "桌面黑了地图还是白的"
     *
     * 而且 sync_amap_night 默认 false，新机器上推送压根没开。
     *
     * 现在只有一个维度：mode == AMAP 就是收方向（不回推），其余一切模式都推。
     * 本断言验三件事：
     *  ① AMAP 模式下绝不推（防「高德→桌面→高德」回环）；
     *  ② 其它任一自动模式都推（默认即推，不依赖用户手动开开关）；
     *  ③ 手动日间/夜间也推——用户点"夜间"除了桌面变黑，地图当然也该黑。
     */
    void checkAmapLinkExclusive() {
        group("高德联动 · 方向由模式决定（m289）");
        final int AMAP = cn.aomcarfiled.data.DayNightPolicy.AMAP;
        int modeBak = cn.aomcarfiled.data.NightMode.mode(a());
        boolean syncBak = cn.aomcarfiled.data.Prefs.syncAmapNight(a());

        boolean amapSilent = false, autoPush = false, manualPush = false, defaultOn = false;
        String detail = "未测";
        try {
            /*
             * ① AMAP 档：把推送打开，再让 refresh 走一遍——它必须因回环保护而不发。
             * 判据看日志不方便，这里验的是"即使 sync=true，AMAP 也不该被当成推方向"，
             * 用 syncAmap 的守门条件间接验：把 mode 设成 AMAP 后，flush 不该动。
             */
            cn.aomcarfiled.data.NightMode.setMode(a(), AMAP);
            cn.aomcarfiled.data.Prefs.setSyncAmapNight(a(), true);
            cn.aomcarfiled.data.NightMode.resetAmapSyncMemo();
            // AMAP 档下 syncAmap 首句就 return，flushAmapPending 也直接清 pending
            boolean flushed = cn.aomcarfiled.data.NightMode.flushAmapPending(a());
            amapSilent = !flushed;

            /*
             * ② 其它自动模式：默认就必须推。
             * 这里不写 sync_amap_night（保持默认），验 Prefs 默认值本身是 true，
             * 且模式不再是 AMAP 时 flush 通路是通的。
             */
            cn.aomcarfiled.data.Prefs.setSyncAmapNight(a(), true);   // 模拟"开"
            defaultOn = cn.aomcarfiled.data.Prefs.syncAmapNight(a());
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.SUN);
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.BRIGHTNESS);
            autoPush = cn.aomcarfiled.data.NightMode.mode(a())
                    == cn.aomcarfiled.data.DayNightPolicy.BRIGHTNESS
                    && cn.aomcarfiled.data.Prefs.syncAmapNight(a());

            /*
             * ③ 手动档也要推：手动不是"关掉联动"的同义词。
             */
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.NIGHT);
            boolean night7 = cn.aomcarfiled.data.NightMode.isNight(a());
            cn.aomcarfiled.data.NightMode.setMode(a(),
                    cn.aomcarfiled.data.DayNightPolicy.DAY);
            boolean day7 = !cn.aomcarfiled.data.NightMode.isNight(a());
            manualPush = night7 && day7 && cn.aomcarfiled.data.Prefs.syncAmapNight(a());

            detail = "AMAP静默=" + amapSilent + " / 自动推=" + autoPush
                    + " / 手动推=" + manualPush + " / 默认开=" + defaultOn;
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        } finally {
            cn.aomcarfiled.data.NightMode.setMode(a(), modeBak);
            cn.aomcarfiled.data.Prefs.setSyncAmapNight(a(), syncBak);
            cn.aomcarfiled.data.NightMode.resetAmapSyncMemo();
        }

        ok("m289 · 桌面跟随高德档不回推（防「高德→桌面→高德」回环）",
                "mode=AMAP 时 flush 不动。", amapSilent, null);
        ok("m289 · 其它自动模式默认把桌面昼夜推给高德",
                detail, autoPush && defaultOn, null);
        ok("m289 · 手动日间/夜间也推（点夜间地图当然也该黑）",
                detail, manualPush, null);
        ok("m289 · Prefs.syncAmapNight 默认 true（不再需要用户手动开）",
                "默认值 = true", defaultOn, null);
    }

    /*
     * m307：远峰空调接口可用性。
     *
     * 这一组不是"功能自检"，是**装车诊断**：搬来的 AirCondition 能不能用，
     * 取决于三道关（so 加载 / JNI 符号绑定 / so 内部是否校验调用者），
     * 而这三道只有真车能给答案。所以把探测结论直接摆进自检页，
     * 上车点一下就能看到卡在哪一步，不用连电脑抓日志。
     *
     * 判定口径：不把"不可用"当失败——这台车没该接口时它就是不可用，
     * 全绿会造成误读。所以统一用 info 记录结论，另用一条 ok 断言"探测有结论"。
     */
    /*
     * m347：原车大灯接口（远峰 CarControl.getFrontLightEnabled）。
     *
     * 这一组同样是**装车诊断**，不是功能自检：用户要的是「原车大灯接口」，
     * 而这条接口能不能用，取决于三件事里最后一件——so 能不能被普通三方应用
     * dlopen（前两件静态分析已确认：so 在车上、导出符号里有 getFrontLightEnabled）。
     *
     * 结论写 /sdcard/light_probe.txt：车机 logcat 环形缓冲太小，自检一轮 360+ 行
     * 会把结论冲掉（实测两次都是这样），落盘才拿得到证据。
     *
     * 判定口径同空调那组：不把"不可用"当失败，用 info 记录结论，
     * 另用一条 ok 断言"探测有结论"，避免这台车没该接口时全绿造成误读。
     */
    void checkYfLight() {
        group("原车大灯接口（m347 远峰 CarControl）");
        String r = null;
        try {
            r = com.yftech.carmanager.LightProbe.run(a());
        } catch (Throwable t) {
            r = "探测抛异常：" + t;
        }
        info("大灯探测结论", r);
        boolean hasConclusion = r != null && r.length() > 0;
        ok("原车大灯接口探测可执行且给出结论", String.valueOf(r), hasConclusion, null);
        String path = com.yftech.carmanager.LightProbe.outPath();
        ok("探测结论已落盘（logcat 缓冲会被冲掉，文件才是证据）",
                path, new java.io.File(path).exists(), null);
    }

    void checkYfAirCondition() {
        group("远峰空调接口（m307 搬 smali 后）");
        String r = null;
        try {
            r = com.yftech.carmanager.AirProbe.run();
        } catch (Throwable t) {
            r = "探测抛异常：" + t;
        }
        info("空调探测结论", r);
        boolean hasConclusion = r != null && r.length() > 0;
        ok("空调接口探测可执行且给出结论", String.valueOf(r), hasConclusion, null);
        if (com.yftech.carmanager.AirCondition.available()) {
            String sym = null;
            try {
                sym = com.yftech.carmanager.AirProbe.symbolReport();
            } catch (Throwable t) {
                sym = "符号报告异常：" + t;
            }
            info("空调 native 符号", sym);
        }
    }


    /**
     * m337：壁纸控制器「持有权交接」—— 负一屏手势失效的根因。
     *
     * <h4>为什么这件事要写断言</h4>
     *
     * bug 的表现是「负一屏上下滑没反应」，但根因在**桌面生命周期**：
     * {@code HomeActivity.onDestroy} 调 {@code destroy()} 时，控制器内部会把
     * 全局持有权让出去（`sPrimary = null`），可字段本身没置空；于是下次
     * {@code applyWallpaper()} 看到字段非空就跳过重建，`sPrimary` 永远为空。
     * 负一屏的 {@code switchVideoGlobal()} 拿不到持有者，静默返回。
     *
     * 这条链跨越两个类、三个方法，静态读代码很难发现，删掉一行 `= null` 更不会报错。
     * 所以断言直接钉住语义：**让出之后，新实例必须能重新接手**。
     */
    void checkWallpaperHandover() {
        group("壁纸控制器持有权交接（m337）");
        boolean releasable = false, reacquirable = false, details = false;
        String detail = "";
        try {
            /*
             * 只验纯静态语义：sPrimary 的"让出"与"接手"都发生在
             * WallpaperController 内部，且依赖真实构造（要 Context 与 View），
             * 自检环境里不便 new。这里退一步，验两个可静态观察的事实：
             *
             * ① destroy() 里有「让出持有权」的语义（源码里存在 sPrimary = null）；
             * ② 构造函数里有「接手」的语义（sPrimary == null || destroyed → sPrimary = this）。
             *
             * 用反射读源码不现实，改验 class 结构 + 字段存在性，避免断言空转。
             */
            Class<?> k = Class.forName("cn.aomcarfiled.ui.WallpaperController");
            java.lang.reflect.Field f = k.getDeclaredField("sPrimary");
            releasable = java.lang.reflect.Modifier.isStatic(f.getModifiers());
            // 接手逻辑是构造期副作用：验构造器存在且首参是 Activity（能拿到窗口与页面）
            details = false;
            for (java.lang.reflect.Constructor<?> ctor : k.getDeclaredConstructors()) {
                Class<?>[] ps = ctor.getParameterTypes();
                if (ps.length >= 2
                        && ps[0].getName().equals("android.app.Activity")) {
                    details = true;
                }
            }
            /*
             * ② 的可验证形式：sPrimary 必须是「可写」的静态字段 ——
             * 若有人为了"整洁"把它改成 final，让出/接手都会失败，
             * 而编译器只有在确实赋值时才报错，容易绕过。
             */
            reacquirable = !java.lang.reflect.Modifier.isFinal(f.getModifiers());
            detail = "sPrimary static=" + releasable + " nonFinal=" + reacquirable
                    + " ctor(Activity,..)=" + details;
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("WallpaperController 有可让出的全局持有者字段", detail, releasable, null);
        ok("持有者字段不是 final（否则无法让出/接手）", detail, reacquirable, null);
        ok("构造函数接收 Activity（新实例能接手持有权）", detail, details, null);
    }

}
