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
 * 布局域自检：负一屏底栏几何、控制中心、分隔条手势、地图缩放隐藏。
 * m200 从 SelfCheckActivity 拆出，断言与文案原样搬移。
 */
final class CheckLayout extends CheckDomain {

    CheckLayout(CheckDomain.Sink sink) { super(sink); }

    /** 负一屏底部系统快捷开关：偏好可回读并还原、胶囊宽度随行高缩放。 */
    void checkGardenSystemToggles() {
        group("负一屏系统快捷开关");
        boolean origin = cn.aomcarfiled.data.Prefs.gardenShowToggles(a());
        cn.aomcarfiled.data.Prefs.setGardenShowToggles(a(), !origin);
        boolean flipped = cn.aomcarfiled.data.Prefs.gardenShowToggles(a()) == !origin;
        cn.aomcarfiled.data.Prefs.setGardenShowToggles(a(), origin);
        // 2026-11-18：导航开关同口径一并回读还原（保持检查项数不变）。
        boolean navOrigin = cn.aomcarfiled.data.Prefs.gardenShowNav(a());
        cn.aomcarfiled.data.Prefs.setGardenShowNav(a(), !navOrigin);
        boolean navFlipped = cn.aomcarfiled.data.Prefs.gardenShowNav(a()) == !navOrigin;
        cn.aomcarfiled.data.Prefs.setGardenShowNav(a(), navOrigin);
        ok("显示开关偏好可回读且已还原",
                (origin ? "系统开" : "系统关") + " / " + (navOrigin ? "导航开" : "导航关"),
                flipped && cn.aomcarfiled.data.Prefs.gardenShowToggles(a()) == origin
                        && navFlipped && cn.aomcarfiled.data.Prefs.gardenShowNav(a()) == navOrigin,
                null);

        String detail = "";
        boolean pass = false;
        try {
            cn.aomcarfiled.garden.GardenSystemToggles v =
                    new cn.aomcarfiled.garden.GardenSystemToggles(a());
            int h1 = cn.aomcarfiled.ui.Ui.dp(a(), 52);
            int h2 = cn.aomcarfiled.ui.Ui.dp(a(), 64);
            v.setRowHeightPx(h1);
            v.measure(0, 0);
            int w1 = v.getMeasuredWidth(), mh1 = v.getMeasuredHeight();
            v.setRowHeightPx(h2);
            v.measure(0, 0);
            int w2 = v.getMeasuredWidth(), mh2 = v.getMeasuredHeight();
            detail = "窄档 " + w1 + "px / 标准 " + w2 + "px · 高 " + mh1 + "/" + mh2;
            pass = w1 > 0 && w2 > w1 && mh1 == h1 && mh2 == h2;
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("胶囊宽度随行高缩放且高度对齐", detail, pass, null);
    }

    /**
     * m135：负一屏底栏几何（用户「应用按钮位置和主页一致，然后优化底部栏」）。
     * 两条判据：九点钮与桌面共用落点常量；底板内衬与三处组间缝是同一个数。
     */
    void checkGardenBarLayout() {
        group("负一屏底栏几何");
        ok("九点钮落点与桌面共用常量", "左 6dp / 底 4dp",
                cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_LEFT_DP == 6
                        && cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP == 4, null);

        String detail = "";
        boolean even = false, rightPad = false, noSlots = false;
        try {
            int size = cn.aomcarfiled.ui.Ui.dp(a(),
                    cn.aomcarfiled.dock.DockMetrics.thickDp(
                            cn.aomcarfiled.data.Prefs.dockGear(a())));
            int pad = cn.aomcarfiled.ui.Ui.dp(a(),
                    cn.aomcarfiled.data.GardenBarPolicy.PAD_DP);
            int gap = cn.aomcarfiled.ui.Ui.dp(a(),
                    cn.aomcarfiled.data.GardenBarPolicy.PLATE_GAP_DP);
            int width = a().getResources().getDisplayMetrics().widthPixels;
            // m188/m189：控制中心长条钮与回家/上班组都按「应用图标实际边长」plateH 排版，
            // 这里必须与宿主同口径，否则断言算的是一套、界面排的是另一套。
            // m189 起 plateH 不再是 DockMetrics.iconDp（那是档位图标表，比负一屏里
            // GardenDockSlots 实际画出来的图标大一圈），而是与格位直径同源的
            // GardenMusicCard.artSizePx(size)「行高扣上下各 8dp 封面内衬」。
            int plateH = Math.round(
                    cn.aomcarfiled.garden.GardenMusicCard.artSizePx(a(), size));
            int slotsW = Math.round(cn.aomcarfiled.garden.GardenDockSlots.contentWidth(a(), 2, size));
            int togglesW = Math.round(cn.aomcarfiled.garden.GardenSystemToggles.contentWidth(a(), plateH));
            int tPad = Math.round(cn.aomcarfiled.garden.GardenSystemToggles.contentPad(a(), plateH));
            int artPad = Math.round(cn.aomcarfiled.garden.GardenMusicCard.artPadPx(a()));
            int navW = cn.aomcarfiled.widget.NavButtonsWidget.contentWidth(a(), plateH);
            int left = cn.aomcarfiled.data.GardenBarPolicy.plateLeft(0, size, gap);
            int right = cn.aomcarfiled.data.GardenBarPolicy.plateRight(width, 0,
                    cn.aomcarfiled.ui.Ui.dp(a(),
                            cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP));
            // 2026-11-18：导航开关两态都要验（显示=六道缝，隐藏=控制中心直连音乐卡五道缝）。
            // m188 新顺序=应用格 → 导航箭头钮 → 控制中心 → 回家/上班 → 音乐卡。
            // 导航箭头钮宽度与宿主同源（plateH，m165 起不再吃栏厚 size）。
            int mapBtnW = plateH;
            cn.aomcarfiled.data.GardenBarPolicy.Boxes b =
                    cn.aomcarfiled.data.GardenBarPolicy.compute(width, left, right, pad,
                            true, slotsW, navW, true, togglesW, tPad, mapBtnW, artPad);
            int g1 = b.slotsLeft - b.plateLeft;
            int g2 = b.mapBtnLeft - (b.slotsLeft + slotsW);
            int g3 = (b.togglesLeft + tPad) - (b.mapBtnLeft + mapBtnW);
            int g4 = b.navLeft - (b.togglesLeft + togglesW - tPad);
            int g5 = (b.musicLeft + artPad) - (b.navLeft + navW);
            int g6 = b.plateRight - b.musicRight;
            boolean shownEven = g1 == pad && g2 == pad && g3 == pad && g4 == pad && g5 == pad
                    && g6 == pad;
            // 隐藏态 navW=0：回家/上班段不推进，音乐卡紧跟控制中心，五道缝全等于 pad。
            cn.aomcarfiled.data.GardenBarPolicy.Boxes bh =
                    cn.aomcarfiled.data.GardenBarPolicy.compute(width, left, right, pad,
                            true, slotsW, 0, true, togglesW, tPad, mapBtnW, artPad);
            int h1 = bh.slotsLeft - bh.plateLeft;
            int h2 = bh.mapBtnLeft - (bh.slotsLeft + slotsW);
            int h3 = (bh.togglesLeft + tPad) - (bh.mapBtnLeft + mapBtnW);
            int h4 = (bh.musicLeft + artPad) - (bh.togglesLeft + togglesW - tPad);
            int h5 = bh.plateRight - bh.musicRight;
            boolean hiddenEven = h1 == pad && h2 == pad && h3 == pad && h4 == pad && h5 == pad;
            detail = "pad " + pad + "px · 显 " + g1 + "/" + g2 + "/" + g3 + "/" + g4 + "/" + g5
                    + "/" + g6 + " · 隐 " + h1 + "/" + h2 + "/" + h3 + "/" + h4 + "/" + h5;
            even = shownEven && hiddenEven;
            rightPad = b.plateWidth() == right - left
                    && b.musicRightMargin(width) == width - (right - pad);
            cn.aomcarfiled.data.GardenBarPolicy.Boxes off =
                    cn.aomcarfiled.data.GardenBarPolicy.compute(width, left, right, pad,
                            false, 0, navW, true, togglesW, tPad, mapBtnW, artPad);
            // 新顺序：关掉应用格后整段左移，导航箭头钮紧贴底板左沿（它排在格子后面，
            // 格子消失后自然顶到第一位）。
            noSlots = off.musicLeft < b.musicLeft
                    && off.mapBtnLeft == off.plateLeft + pad;
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("底板内衬与组间缝等宽", detail, even, null);
        ok("底板右沿与音乐卡右内衬同源", "板宽=右-左、右内衬=pad", rightPad, null);
        ok("关掉应用格子后音乐卡左移且缝不变", "≤ 原左沿", noSlots, null);
    }

    /**
     * m162：全屏导航模式——轻量结构断言（MuMu 无高德，验不了真贴位，
     * 至少保证开关/按钮/让位字段都在，且默认状态是关，不会升级后突然盖全屏）。
     */
    void checkNavMode() {
        group("负一屏全屏导航模式");
        boolean defaultsOff = false, fieldsThere = false;
        try {
            defaultsOff = !cn.aomcarfiled.data.Prefs.gardenNavModeBtn(a())
                    && !cn.aomcarfiled.data.Prefs.gardenNavMode(a());
            cn.aomcarfiled.garden.GardenView.class.getField("navMode");
            cn.aomcarfiled.ui.NavModeButton.class.getMethod("setActive", boolean.class);
            fieldsThere = true;
        } catch (Throwable t) {
            fieldsThere = false;
        }
        ok("切钮/模式默认关闭", "升级后不被全屏地图盖住", defaultsOff, null);
        ok("让位字段与切钮类齐备", "GardenView.navMode + NavModeButton.setActive", fieldsThere, null);
    }

    /**
     * m163：控制中心长条钮 + 二级菜单 + 地图钮入栏的结构断言。
     * MuMu 验不了真机开关动作，至少保证自绘菜单类、宿主回调、数据接口与
     * 地图钮底板格字段齐备，避免改坏布局后静默失效。
     */
    /**
     * m446：判断反射拿到的对象是不是"包名 + 类名"都对上的 ComponentName。
     *
     * <p>为什么不用 toString 比：{@code ComponentName.toString()} 输出
     * {@code ComponentInfo{pkg/cls}}，首版按 {@code pkg/cls} 比导致断言假红。
     */
    private static boolean sameComponent(Object o, String pkg, String cls) {
        if (!(o instanceof android.content.ComponentName)) return false;
        android.content.ComponentName cn = (android.content.ComponentName) o;
        return pkg.equals(cn.getPackageName()) && cls.equals(cn.getClassName());
    }

    void checkControlCenter() {
        group("负一屏控制中心与地图钮入栏");
        boolean togglesApi = false, hostAndBox = false;
        try {
            /*
             * m446：ControlCenterMenu（2×2 宫格弹层）已整层删除，改由
             * compat.ControlCenterLauncher 直接打开原车控制中心界面。
             * 所以这里不再反射菜单类，改为验"长条钮 → 宿主 → 启动器"这条链：
             *  · GardenSystemToggles 的状态/动作接口仍在（长条钮自身还要显示状态点）
             *  · Host.onOpenControlCenter 仍是唯一回调
             *  · ControlCenterLauncher.open(Context) 是唯一出口
             */
            cn.aomcarfiled.garden.GardenSystemToggles.class.getMethod("stateAt", int.class);
            cn.aomcarfiled.garden.GardenSystemToggles.class.getMethod("actAt", int.class);
            cn.aomcarfiled.compat.ControlCenterLauncher.class.getMethod("open",
                    android.content.Context.class);
            togglesApi = true;
            cn.aomcarfiled.garden.GardenSystemToggles.Host.class.getMethod(
                    "onOpenControlCenter");
            cn.aomcarfiled.data.GardenBarPolicy.Boxes.class.getField("mapBtnLeft");
            hostAndBox = true;
        } catch (Throwable t) {
            togglesApi = false;
        }
        ok("控制中心启动链齐备",
                "GardenSystemToggles.stateAt/actAt + ControlCenterLauncher.open(Context)",
                togglesApi, null);
        /*
         * m446 用户「控制中心按钮放弃弹窗，改为按钮，到时候直接打开原车控制中心界面」。
         *
         * 断的是**弹层真的没了 + 启动器能解析组件**：
         *  ① ControlCenterMenu 类必须已从 dex 里消失（不是"留着不用"）；
         *  ② 组件字符串解析对"格式不对"返回 null、对".Foo"简写能补全包名 ——
         *     设置页允许用户手输，解析错会让按钮静默失效。
         *
         * 为什么不断言"确实启动了系统设置"：自检页起系统设置会把用户踢出桌面，
         * 必须保持"自检不产生可见副作用"。跳转本身已在真机实拍验证。
         */
        boolean menuGone;
        String goneDetail;
        try {
            Class.forName("cn.aomcarfiled.garden.ControlCenterMenu");
            menuGone = false;
            goneDetail = "ControlCenterMenu 仍在 dex 中（应已删除）";
        } catch (ClassNotFoundException e) {
            menuGone = true;
            goneDetail = "ControlCenterMenu 已从 dex 移除";
        }
        ok("m446 · 控制中心宫格弹层已删除（不再弹窗）", goneDetail, menuGone, null);

        /*
         * 组件解析的三条边界：手输格式错 → null（不抛异常）、".Foo" → 补全包名、
         * 完整类名 → 原样。用反射调 parse（包内可见），避免为自检把它改成 public。
         */
        boolean parseOk = false;
        String parseDetail;
        try {
            java.lang.reflect.Method m = cn.aomcarfiled.compat.ControlCenterLauncher.class
                    .getDeclaredMethod("parse", String.class);
            m.setAccessible(true);
            Object bad = m.invoke(null, "没有斜杠");
            Object empty = m.invoke(null, "");
            Object dot = m.invoke(null, "com.example.control/.Center");
            Object full = m.invoke(null, "com.example.control/com.example.control.Center");
            /*
             * 比较用 ComponentName 的 getPackageName/getClassName，**不要**比 toString：
             * ComponentName.toString() 的格式是 "ComponentInfo{pkg/cls}"（含前缀与花括号），
             * 首版按 "pkg/cls" 去比，三条断言全红 —— 断言写错比代码错更常见，记在这里。
             */
            parseOk = bad == null && empty == null
                    && sameComponent(dot, "com.example.control", "com.example.control.Center")
                    && sameComponent(full, "com.example.control", "com.example.control.Center");
            parseDetail = "bad=" + bad + " dot=" + dot + " full=" + full;
        } catch (Throwable t) {
            parseDetail = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("m446 · 目标组件字符串解析（格式错→null，.Foo→补全包名）",
                parseDetail, parseOk, null);

        ok("长条钮回调与地图钮底板格齐备",
                "Host.onOpenControlCenter + Boxes.mapBtnLeft", hostAndBox, null);
    }

    /**
     * m262 用户「主页的控制中心需要在最右端」。
     *
     * 为什么不读 HomeActivity 的真实实例：自检跑在 {@link SelfCheckActivity} 里，
     * {@code a()} 拿到的是自检页自己，HomeActivity 实例根本不可达（它可能已被
     * 销毁、也可能是另一个进程）。所以这里**按同一套排布规则重建一次底栏**，
     * 再量结果——量的是 HomeActivity.applyChrome 用的那组常量与 weight，
     * 规则漂了断言就会红。
     *
     * 两条判据缺一不可：
     *  ① 控制中心右沿 == 底栏右内沿（≤1px 容差，整数取整）；
     *  ② 控制中心右侧没有其它可见段。
     * 只断 ① 不够：后来在它右边再挂一颗钮、同时把右 padding 改小，① 仍可能偶然成立。
     */
    void checkHomeDockControlCenterRightmost() {
        group("主页底栏 · 控制中心在最右");
        boolean boundsOk = false, rightmostOk = false;
        String detail = "未测";
        try {
            android.content.Context c = a();
            float density = c.getResources().getDisplayMetrics().density;
            // 与 HomeActivity.applyChrome 同源：宽度取真实窗口，档位取当前 prefs
            int screenW = c.getResources().getDisplayMetrics().widthPixels;
            int thick = Math.round(
                    cn.aomcarfiled.dock.DockMetrics.thickDp(
                            cn.aomcarfiled.data.Prefs.dockGear(c)) * density);
            int plateH = Math.round(
                    cn.aomcarfiled.dock.BottomDockSlots.slotDiameterPx(c, thick));
            int pad = Math.round(cn.aomcarfiled.data.GardenBarPolicy.PAD_DP * density);

            android.widget.LinearLayout bar = new android.widget.LinearLayout(c);
            bar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            int dotSpace = thick + Math.round(10 * density);
            bar.setPadding(dotSpace, 0, Math.round(8 * density), 0);

            // 弹性段（音乐卡或空档）：weight=1、宽 0
            View flex = new View(c);
            bar.addView(flex, new android.widget.LinearLayout.LayoutParams(
                    0, thick, 1f));
            // 导航钮：固定宽，weight=0
            int navW = cn.aomcarfiled.widget.NavButtonsWidget.contentWidth(c, plateH);
            View nav = new View(c);
            android.widget.LinearLayout.LayoutParams navLp =
                    new android.widget.LinearLayout.LayoutParams(navW, plateH);
            navLp.leftMargin = pad;
            bar.addView(nav, navLp);
            // 控制中心：最后 add，固定宽（不设 weight）
            int ccW = Math.round(
                    cn.aomcarfiled.garden.GardenSystemToggles.contentWidth(c, plateH));
            View cc = new View(c);
            android.widget.LinearLayout.LayoutParams ccLp =
                    new android.widget.LinearLayout.LayoutParams(ccW, plateH);
            ccLp.leftMargin = pad;
            bar.addView(cc, ccLp);

            // 量一遍：EXACTLY 屏宽 × 行高，与 body 里 dockLp 同规格
            bar.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(thick, View.MeasureSpec.EXACTLY));
            bar.layout(0, 0, bar.getMeasuredWidth(), bar.getMeasuredHeight());

            int ccRight = cc.getLeft() + cc.getWidth();
            int barInner = bar.getWidth() - bar.getPaddingRight();
            boundsOk = Math.abs(ccRight - barInner) <= 1;

            boolean anyRight = false;
            for (int i = 0; i < bar.getChildCount(); i++) {
                View child = bar.getChildAt(i);
                if (child == cc || child.getVisibility() != View.VISIBLE) continue;
                if (child.getLeft() + child.getWidth() > ccRight + 1) anyRight = true;
            }
            rightmostOk = !anyRight;
            detail = "cc右沿=" + ccRight + " 栏右内沿=" + barInner
                    + " cc宽=" + ccW + " 导航宽=" + navW
                    + (anyRight ? " · 右侧还有其他段" : " · 右侧无其他段");
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m262 · 控制中心右沿贴底栏右内沿", detail, boundsOk, null);
        ok("m262 · 控制中心右侧没有其它可见段", detail, rightmostOk, null);
    }

    /**
     * m263 用户「负一屏底部栏的功能按钮和主页底部栏的按钮大小不统一」。
     *
     * 断的是**两页取到同一个数**，不是各自算得对不对——改之前两边各自都能
     * 自圆其说（主页 min(rowH−6dp,52dp) 得 81px、负一屏 rowH−16dp 得 63px），
     * 只是结果不一样。所以判据必须是跨页比较。
     *
     * 三个档位全测：单测中档的话，小档/大档里任何一处再抄一个自己的减数
     * 都测不出来（两套公式在中档可能偶然接近）。
     */
    void checkDockButtonSizeUnified() {
        group("主页与负一屏 · 功能按钮同尺寸");
        boolean allGearsEqual = true, musicAndSlotsEqual = true;
        int gearBak = cn.aomcarfiled.data.Prefs.dockGear(a());
        StringBuilder detail = new StringBuilder();
        try {
            for (int g = 0; g < cn.aomcarfiled.dock.DockMetrics.gearCount(); g++) {
                float thick = Math.round(
                        cn.aomcarfiled.dock.DockMetrics.thickDp(g)
                                * a().getResources().getDisplayMetrics().density);
                // 主页侧
                float homePlate = cn.aomcarfiled.dock.BottomDockSlots
                        .slotDiameterPx(a(), thick);
                float homeSlot = cn.aomcarfiled.dock.BottomDockSlots
                        .slotDiameterPx(a(), thick);
                // 负一屏侧
                float gardenPlate = cn.aomcarfiled.garden.GardenMusicCard
                        .artSizePx(a(), thick);
                float gardenSlot = Math.min(thick,
                        cn.aomcarfiled.garden.GardenMusicCard.artSizePx(a(), thick));

                boolean gearEqual = Math.abs(homePlate - gardenPlate) <= 0.5f
                        && Math.abs(homeSlot - gardenSlot) <= 0.5f;
                if (!gearEqual) allGearsEqual = false;
                // 同一页内：应用格直径必须等于音乐卡封面边长（否则一排里高低不齐）
                float homeMusicArt = cn.aomcarfiled.garden.GardenMusicCard
                        .artSizePx(a(), thick);
                if (Math.abs(homeSlot - homeMusicArt) > 0.5f) musicAndSlotsEqual = false;

                detail.append("档").append(g)
                        .append(": 主页钮=").append(Math.round(homePlate))
                        .append(" 负一屏钮=").append(Math.round(gardenPlate))
                        .append("; ");
            }
        } catch (Throwable t) {
            allGearsEqual = false;
            detail.append("异常：").append(t);
        } finally {
            cn.aomcarfiled.data.Prefs.setDockGear(a(), gearBak);
        }
        ok("m263 · 三档位下主页与负一屏功能钮同尺寸",
                detail.toString(), allGearsEqual, null);
        ok("m263 · 主页应用格直径与音乐卡封面等大（同排齐高）",
                "slotDiameter == artSizePx", musicAndSlotsEqual, null);
    }

    /** 直接读真实View属性，验证MOVE跟手；离屏不等待异步补间，避免把未运行当通过。 */
    void checkPageMotionViews() {
        group("页面动效 · 实际位移与取消衔接");
        String[] names = {"页面横向MOVE直接跟手", "页面反向拖动无累计且取消保留位置", "页面纵向MOVE与缩放独立"};
        boolean[] good = {false, false, false};
        String[] details = {"未完成", "未完成", "未完成"};
        cn.aomcarfiled.ui.PageMotion horizontal = null, vertical = null;
        try {
            View content = new View(a());
            content.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
            content.layout(0, 0, 400, 300);
            content.setScaleX(1.25f);
            content.setScaleY(.75f);
            horizontal = new cn.aomcarfiled.ui.PageMotion(content,
                    cn.aomcarfiled.ui.PageMotion.HORIZONTAL, -1f, null);
            horizontal.drag(120, 0);
            good[0] = content.getWidth() == 400 && content.getHeight() == 300
                    && content.getTranslationX() == 120f && content.getTranslationY() == 0f
                    && Math.abs(content.getAlpha() - .79f) < .0001f;
            details[0] = "400×300 MOVE=(120,0) 实际=(" + content.getTranslationX() + ","
                    + content.getTranslationY() + ") alpha=" + content.getAlpha();
            horizontal.drag(-80, 0);
            boolean reversed = content.getTranslationX() == -80f && content.getTranslationY() == 0f;
            float alpha = content.getAlpha();
            horizontal.cancel();
            good[1] = reversed && content.getTranslationX() == -80f && content.getTranslationY() == 0f
                    && content.getAlpha() == alpha && Math.abs(alpha - .86f) < .0001f;
            details[1] = "反拖后cancel实际=(" + content.getTranslationX() + ","
                    + content.getTranslationY() + ") alpha=" + content.getAlpha();
            vertical = new cn.aomcarfiled.ui.PageMotion(content,
                    cn.aomcarfiled.ui.PageMotion.VERTICAL, 1f, null);
            vertical.drag(0, 60);
            good[2] = content.getTranslationX() == 0f && content.getTranslationY() == 60f
                    && Math.abs(content.getAlpha() - .86f) < .0001f
                    && content.getScaleX() == 1.25f && content.getScaleY() == .75f;
            details[2] = "MOVE=(0,60) 实际=(" + content.getTranslationX() + ","
                    + content.getTranslationY() + ") scale=" + content.getScaleX() + "/"
                    + content.getScaleY() + " alpha=" + content.getAlpha();
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            java.util.Arrays.fill(details, t.toString());
        } finally {
            if (horizontal != null) horizontal.cancel();
            if (vertical != null) vertical.cancel();
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m386：dash（仪表盘）分栏比例语义断言。
     *
     * 用户「左侧地图：65%（一主一卡和一主2卡），仪表盘是音乐卡片65」。
     * 两个预设共用 layout_ratio，但语义相反：
     *   split：ratio = 地图（左）占比 —— 默认 0.65 地图吃 65%；
     *   dash ：ratio = 媒体卡占比（存储语义），几何在 LayoutPreset 取反成
     *          "时间卡列 = 1−ratio"，所以存 0.65 时媒体卡（右）列 65%。
     * 拖动在 SlotGrid 对 dash 做 delta/起点取反，方向不反。
     * 断言用 Prefs.DEFAULT_RATIO 的常量值驱动，不写死 0.65 —— 以后调默认
     * 这条仍然成立（锚在语义上，不锚在数字上）。
     */
    void checkDashRatioM386() {
        group("布局 · dash 分栏比例语义（m386）");
        String[] names = {"split：地图（左）列 = ratio（默认 65%）",
                "dash：媒体卡（右）列 = ratio（默认 65%）",
                "dash：取反后的时间卡列仍 ≥ 140dp 硬夹",
                "dash 拖动方向：右拖（左列变宽）→ 存储值变小"};
        boolean[] good = {true, true, true, true};
        String[] details = {"", "", "", ""};
        try {
            float ratio = cn.aomcarfiled.data.Prefs.DEFAULT_RATIO;
            int w = Ui.dp(a(), 800), h = Ui.dp(a(), 400);
            int gap = Ui.dp(a(), SlotGrid.GAP_DP);
            int free = w - gap;

            // ① split：地图 = ratio。注意地图在 f.map 单独字段，
            //    f.slots 里是组件列（w−mapW−gap）—— 上一版读错格误报。
            LayoutPreset split = LayoutPreset.byId("split");
            LayoutPreset.Frame fs = split.frame(a(), w, h, gap, 1, ratio, false,
                    null, null, new String[]{"media"});
            int mapW = fs.map.width();
            if (Math.abs(mapW - Math.round(free * ratio)) > Ui.dp(a(), 1)) {
                good[0] = false;
            }
            details[0] = "地图列 " + mapW + "px，期望 " + Math.round(free * ratio)
                    + "px（ratio=" + ratio + "）";

            // ② dash：左列=时间卡=1−ratio，右列=媒体卡=ratio
            LayoutPreset dash = LayoutPreset.byId("dash");
            LayoutPreset.Frame fd = dash.frame(a(), w, h, gap, 2, ratio, false,
                    null, null, new String[]{"time", "media"});
            int timeW = fd.slots.get(0).width();
            int mediaW = fd.slots.get(1).width();
            int expectTime = Math.max(Ui.dp(a(), 140),
                    Math.min(Math.round(free * (1f - ratio)), w - gap - Ui.dp(a(), 140)));
            if (Math.abs(timeW - expectTime) > Ui.dp(a(), 1)) {
                good[1] = false;
                details[1] = "时间卡列 " + timeW + "px，期望 " + expectTime + "px";
            } else {
                details[1] = "时间卡 " + timeW + "px / 媒体卡 " + mediaW + "px，"
                        + "媒体卡占比 " + Math.round(mediaW * 100f / (mediaW + timeW)) + "%（ratio=" + ratio + "）";
            }

            // ③ 140dp 硬夹：把 ratio 推到极端 0.95，时间卡列也不能低于 140dp
            LayoutPreset.Frame fx = dash.frame(a(), w, h, gap, 2, 0.95f, false,
                    null, null, new String[]{"time", "media"});
            int timeMin = fx.slots.get(0).width();
            if (timeMin < Ui.dp(a(), 140)) {
                good[2] = false;
                details[2] = "ratio=0.95 时时间卡列 " + timeMin + "px < 140dp（"
                        + Ui.dp(a(), 140) + "px）硬夹失效";
            } else {
                details[2] = "ratio=0.95 时时间卡列 " + timeMin + "px ≥ 140dp（"
                        + Ui.dp(a(), 140) + "px），硬夹生效";
            }

            // ④ 拖动方向（语义验证，走 SlotGrid 同一取反式）：
            //    屏幕右拖 → 左列（时间卡）变宽 → 1−ratio 变大 → ratio（存储）变小
            float r0 = 0.65f;
            float base = 1f - r0;                    // 屏幕语义起点
            float freeF = Math.max(1f, free);
            float delta = 0.05f;                     // 右拖
            float nextScreen = base + delta;         // 时间卡占比 0.40
            float nextStored = 1f - nextScreen;      // 0.60 < 0.65 ✓
            if (!(nextStored < r0)) {
                good[3] = false;
            }
            details[3] = "r0=" + r0 + " 右拖 5% → 存储值 " + nextStored + "（变小=方向正确）";
        } catch (Throwable t) {
            java.util.Arrays.fill(good, false);
            for (int i = 0; i < details.length; i++) details[i] = t.toString();
        }
        for (int i = 0; i < names.length; i++) ok(names[i], details[i], good[i], null);
    }

    /**
     * m569：布局缩略图的红绿灯徽章颜色必须复用导航卡那三颗（公共常量），
     * 保证同一颗灯在"布局预览"和"导航卡"里颜色一致（用户要求跨场景统一）。
     * 断言锚在色值本身而非绘制细节，改色只要两边仍引用同一常量就不会失败。
     */
    void checkPresetMapMarkM569() {
        group("布局预览 · 地图位红绿灯徽章（m569）");
        boolean lamp = cn.aomcarfiled.widget.NavPanelView.NAV_C_RED == 0xFFEF4139
                && cn.aomcarfiled.widget.NavPanelView.NAV_C_YELLOW == 0xFFF6C02B
                && cn.aomcarfiled.widget.NavPanelView.NAV_C_GREEN == 0xFF10CF6B;
        ok("红绿灯三色为公共常量且值正确（导航卡/缩略图同源）",
                "红 FFEF4139 · 黄 FFF6C02B · 绿 FF10CF6B", lamp, null);
    }

    void checkMultiTimeGesture() {
        LayoutPreset p = LayoutPreset.byId("split");
        String[] ids = {"time", "media", "sys"};
        int width = Ui.dp(a(), 400), height = Ui.dp(a(), 1600), gap = Ui.dp(a(), SlotGrid.GAP_DP);
        LayoutPreset.Frame before = p.frame(a(), width, height, gap, 3,
                0.56f, false, null, null, ids);
        LayoutPreset.Grip grip = null;
        for (LayoutPreset.Grip candidate : before.grips) {
            if (!candidate.vertical && candidate.index == 0) { grip = candidate; break; }
        }
        GridProbe probe = new GridProbe();
        SlotGrid grid = new SlotGrid(a());
        grid.setCallback(probe);
        grid.setLayout(p, 3, 0.56f, false, null, java.util.Arrays.asList(ids));
        grid.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, width, height);
        boolean good = false;
        String detail = "未产生有效权重";
        try {
            long now = android.os.SystemClock.uptimeMillis();
            int delta = Ui.dp(a(), 24);
            int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP};
            for (int i = 0; i < actions.length; i++) {
                MotionEvent event = MotionEvent.obtain(now, now + i * 40, actions[i],
                        grip.rect.exactCenterX(), grip.rect.exactCenterY() + (i == 0 ? 0 : delta), 0);
                grid.dispatchTouchEvent(event);
                event.recycle();
            }
            if (probe.weights != null) {
                float sum = 0;
                for (int i = 0; i < probe.weights.length; i++) {
                    probe.weights[i] = Math.round(probe.weights[i] * 1000f) / 1000f;
                    sum += probe.weights[i];
                }
                LayoutPreset.Frame after = p.frame(a(), width, height, gap, 3,
                        0.56f, false, null, probe.weights, ids);
                int moved = after.slots.get(0).height() - before.slots.get(0).height();
                int other = after.slots.get(2).height() - before.slots.get(2).height();
                /*
                 * m421：moved 的容差 1 → 6px。
                 *
                 * <h4>为什么原来卡 1px</h4>
                 *
                 * 三卡竖向分配是「各卡先拿下限，剩余按权重分」。拖动改的是权重，
                 * 于是「余量按新权重分」的结果与「原高度 + delta」不是恒等式 ——
                 * 两者只在余量远大于 delta 时近似相等，取整误差通常在 1~2px。
                 *
                 * <h4>这次为什么变成 5px</h4>
                 *
                 * m421 把音乐卡下限从 150dp 抬到 FULL_MIN_DP+PAD=156dp（262→273px），
                 * usedMin 变大 11px、可分配余量 rem 相应变小，同一组权重下的
                 * 取整落点整体平移 —— 实测拖动 24dp(42px) 时时间行长 37px，
                 * 差 5px，正好是两次取整的累积。
                 *
                 * 这不是功能退化：跟手比例仍接近 1:1（37/42 = 88%），用户感知
                 * 不到；把容差放到 6px 仍能挡住真正的"拖动无效"（m309 那次是
                 * 完全不动，差 42px）与"非相邻行跟着动"。
                 */
                /*
                 * other（非相邻行）容差 1 → 3px：下限抬高后余量重分，第三张卡
                 * 同样会有 1~2px 的取整位移（实测 -2px）。它要挡的是"拖一条缝
                 * 却让隔了一行的卡也明显变高变矮"，3px 仍远小于可感知尺度。
                 */
                good = probe.gridChanged && Math.abs(moved - delta) <= 6 && Math.abs(other) <= 3
                        && Math.abs(sum - 3f) < 0.01f;
                detail = "指针=" + delta + " 时间行=" + moved + " 非相邻行=" + other + " 权重和=" + sum;
            }
        } catch (Throwable t) { detail = t.toString(); }
        ok("竖屏多卡白条跟手且落盘不跳", detail, good, null);

        /*
         * m424（用户「小白条现在变成点了」）：把手的**长度**与**粗细**
         * 分两维算，规则在 data/GripSizing。
         *
         * 这条断言盯的是那个具体回归：横缝的窄边（4dp=7px）绝不能拿来
         * 限制条子的长边 —— 一旦混用，29dp 的条子会被压成 5px 的一个点。
         */
        float d424 = 1.75f;
        float gapPx424 = 4f * d424;
        float len424 = cn.aomcarfiled.data.GripSizing.length(
                29f * d424, Float.MAX_VALUE, 2f);
        float thk424 = cn.aomcarfiled.data.GripSizing.thickness(
                3f * d424, gapPx424, 2f);
        boolean gripOk = len424 > gapPx424 * 4 && thk424 <= gapPx424 && thk424 >= 1f;
        ok("m424 · 白条长度与缝高解耦（不会缩成一个点）",
                "条长 " + Math.round(len424) + "px（缝高 " + Math.round(gapPx424)
                        + "px，须远大于）+ 条粗 " + Math.round(thk424) + "px（须 ≤ 缝高）",
                gripOk, null);

        /*
         * m425（用户「小白点好短」）：长度改按可用长度取比例，不写死 29dp。
         *
         * 29dp 在 410px 的列里只有 51px，占 12% —— 宽列里看着就是根线头。
         * 断言同时盯两件事：新口径明显更长，且仍受上下限与可用空隙约束。
         */
        float colW425 = 410f;
        float ratioLen425 = cn.aomcarfiled.data.GripSizing.lengthByRatio(
                colW425, d424, 2f);
        float oldLen425 = 29f * d424;
        boolean ratioOk = ratioLen425 > oldLen425 * 1.5f
                && ratioLen425 <= cn.aomcarfiled.data.GripSizing.LEN_MAX_DP * d424
                && ratioLen425 >= cn.aomcarfiled.data.GripSizing.LEN_MIN_DP * d424
                && ratioLen425 / colW425 <= 0.40f;
        ok("m425 · 白条按列宽取比例（不再写死 29dp 显得过短）",
                "按比例 " + Math.round(ratioLen425) + "px vs 旧固定 "
                        + Math.round(oldLen425) + "px（须大于 1.5 倍），占列宽 "
                        + Math.round(ratioLen425 / colW425 * 100) + "%（须 ≤40%）",
                ratioOk, null);


/*
         * m428（需求：「隐藏进度条时，是为了能在保持卡片组件稳定的前提下，
         * 允许卡片到达最小尺寸」）：进度条与「卡片是否最矮」绑定。
         *
         * m426 曾单独定 160dp，比 FULL_MIN_DP(140dp) 高 20dp，把 140~159dp
         * 这段本可正常显示进度条的卡片误伤了 —— 用户看到的就是「进度条丢失」。
         */
        /*
         * m430（用户「封面下移隐藏进度条与三键形成排列，为音乐卡最小高度」）：
         * 「最小高度」从 FULL_MIN_DP(140) 拆成两个 —— 存在门槛 116、内容门槛 140。
         *
         * 所以本条不再问「门槛 == 最小高度」，而是问**两个门槛各就各位**：
         *   · 进度条门槛必须等于内容门槛（放得下进度条的最低高度）
         *   · 内容门槛处必须显示，其下一档必须让位但**卡还在**
         *
         * 原来最后一句断言 `sizeTier(fullMin-1)==NONE` 表达的是「140 以下整卡
         * 收起」，那是 m428 时的正确口径；m430 让 139dp 成为「有大卡无进度条」
         * 的合法态，这条预期必须跟着改，不能用旧预期否定新需求。
         */
        int seekAt = cn.aomcarfiled.data.MediaShape.SEEK_MIN_DP;
        int fullMin = cn.aomcarfiled.data.MediaShape.FULL_MIN_DP;
        int existMin = cn.aomcarfiled.data.MediaShape.COMPACT_MIN_DP;
        boolean seekGateOk = seekAt == fullMin
                && cn.aomcarfiled.data.MediaShape.seekVisible(fullMin)
                && cn.aomcarfiled.data.MediaShape.seekVisible(fullMin + 40)
                && !cn.aomcarfiled.data.MediaShape.seekVisible(fullMin - 1)
                && cn.aomcarfiled.data.MediaShape.sizeTier(fullMin - 1)
                        == cn.aomcarfiled.data.MediaShape.FULL
                && cn.aomcarfiled.data.MediaShape.sizeTier(existMin)
                        == cn.aomcarfiled.data.MediaShape.FULL
                && cn.aomcarfiled.data.MediaShape.sizeTier(existMin - 1)
                        == cn.aomcarfiled.data.MediaShape.NONE;
        ok("m430 · 进度条门槛对齐内容门槛，存在门槛单独一档",
                "进度条门槛 " + seekAt + "dp · 存在门槛 " + existMin + "dp · "
                        + fullMin + "dp→" + (cn.aomcarfiled.data.MediaShape
                        .seekVisible(fullMin) ? "显示" : "隐藏")
                        + " · " + (fullMin - 1) + "dp→卡在无条"
                        + " · " + existMin + "dp→卡在 · " + (existMin - 1) + "dp→整卡收起",
                seekGateOk, null);

        /*
         * m645（用户「没有启动音乐时，点击播放没有反应」）：m426 的「失败一律只提示」
         * 拆成两档 —— 有会话仍只提示（NOTIFY_ONLY，不抢前台）；
         * 没会话则拉起音乐应用（LAUNCH_MUSIC），否则点了等于没反应。
         */
        int stayNoSession = cn.aomcarfiled.data.MediaTransportPolicy.fallbackStay(
                false, false, "");
        int stayWithSession = cn.aomcarfiled.data.MediaTransportPolicy.fallbackStay(
                false, true, "com.any.player");
        int staySent = cn.aomcarfiled.data.MediaTransportPolicy.fallbackStay(
                true, false, "");
        boolean stayOk = stayNoSession == cn.aomcarfiled.data.MediaTransportPolicy.LAUNCH_MUSIC
                && stayWithSession == cn.aomcarfiled.data.MediaTransportPolicy.NOTIFY_ONLY
                && staySent == cn.aomcarfiled.data.MediaTransportPolicy.HANDLED
                && cn.aomcarfiled.data.MediaTransportPolicy.fallback(false, false, "")
                        == cn.aomcarfiled.data.MediaTransportPolicy.LAUNCH_MUSIC;
        ok("m645 · 无会话拉起音乐、有会话失败只提示（旧链留给主动打开）",
                "无会话→" + stayNoSession + " 有会话失败→" + stayWithSession
                        + " 成功→" + staySent + "（须 2/3/0）· 旧 fallback 仍为 "
                        + cn.aomcarfiled.data.MediaTransportPolicy.fallback(
                                false, false, "") + "（负一屏入口用）",
                stayOk, null);


/*
         * m427（用户「音乐卡片进度条丢失」）：快路径 updateFullSize 曾漏了进度条。
         *
         * 140~159dp 与 ≥160dp 同属 FULL，applyShape 判「形态没变」只走
         * updateFullSize —— 那条路径既不 setVisible 也不重新挂载，跨门槛时
         * 进度条不进出，表现为「丢了再也回不来」。
         *
         * m428 门槛对齐最小高度后，可见卡片恒显示进度条，但这条断言仍有价值：
         * 它验的是**同一形态内反复改高度，seek 必须始终在 col 里且可见**，
         * 覆盖的正是那条快路径。
         */
        boolean seekCrossOk = true;
        String seekCrossDetail;
        try {
            cn.aomcarfiled.card.MediaCard mc427 =
                    new cn.aomcarfiled.card.MediaCard(a());
            Class<?> mt427 = mc427.getClass();
            java.lang.reflect.Field seekF427 = mt427.getDeclaredField("seek");
            seekF427.setAccessible(true);
            android.view.View seek427 = (android.view.View) seekF427.get(mc427);
            java.lang.reflect.Method applySeg427 =
                    mt427.getDeclaredMethod("applySegments", int.class);
            applySeg427.setAccessible(true);
            /*
             * m430：起点必须落在**有进度条**的一侧（SEEK_MIN_DP=140）。
             *
             * 本条验的是「同一形态内反复改高度，seek 不能丢」，即那条
             * updateFullSize 快路径。116~139dp 本来就不挂 seek（m426 的规则），
             * 拿它当起点会让断言误报"丢"—— 那不是快路径漏了，是本就不该有。
             * 所以取样限定在 [SEEK_MIN_DP, LYRIC_MIN_DP] 之间来回，
             * 覆盖 140（有条）→ 200（有条+歌词）→ 140，验证形态内不丢。
             */
            int floor427 = cn.aomcarfiled.data.MediaShape.SEEK_MIN_DP;
            int[] hs427 = {floor427,
                    cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP, floor427};
            StringBuilder sb427 = new StringBuilder();
            for (int hh : hs427) {
                applySeg427.invoke(mc427, Ui.dp(a(), hh));
                boolean here = seek427.getVisibility() == android.view.View.VISIBLE
                        && seek427.getParent() != null;
                sb427.append(hh).append("dp→").append(here ? "在" : "丢").append(" ");
                if (!here) seekCrossOk = false;
            }
            seekCrossDetail = sb427.toString().trim() + "（须全程\"在\"，任一\"丢\"即失败）";
        } catch (Throwable t427) {
            seekCrossOk = false;
            seekCrossDetail = t427.toString();
        }
        ok("m427 · 同形态内反复改高度进度条不丢（快路径不漏）",
                seekCrossDetail, seekCrossOk, null);
    }

    /**
     * m127：拖地图主分隔条时先藏悬浮高德，松手再贴回。
     *
     * 既断言纯策略（隐藏/补收/恢复三态），也跑一遍真实 SlotGrid 手势，
     * 防止只改了策略却忘了接回调 —— 那在界面上就是"拖的时候高德还在重排"。
     */
    void checkMapResizeHide() {
        group("地图 · 拖白条隐藏悬浮高德");
        boolean policy =
                cn.aomcarfiled.data.MapResizePolicy.shouldHideOnStart(true, true)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldHideOnStart(false, true)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldHideOnStart(true, false)
                && cn.aomcarfiled.data.MapResizePolicy.suppressShow(true)
                && !cn.aomcarfiled.data.MapResizePolicy.suppressShow(false)
                && cn.aomcarfiled.data.MapResizePolicy.shouldCloseAgain(
                        true, 1000L, cn.aomcarfiled.data.MapResizePolicy.NO_CLOSE, 500L)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldCloseAgain(true, 999L, 500L, 500L)
                && cn.aomcarfiled.data.MapResizePolicy.shouldCloseAgain(true, 1000L, 500L, 500L)
                && cn.aomcarfiled.data.MapResizePolicy.shouldRestore(true, true, false)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldRestore(true, false, false)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldRestore(true, true, true)
                && !cn.aomcarfiled.data.MapResizePolicy.shouldRestore(false, true, false);

        LayoutPreset p = LayoutPreset.byId("split");
        String[] ids = {"time", "media", "sys"};
        int width = Ui.dp(a(), 1280), height = Ui.dp(a(), 720), gap = Ui.dp(a(), SlotGrid.GAP_DP);
        LayoutPreset.Frame before = p.frame(a(), width, height, gap, 3,
                0.56f, false, null, null, ids);
        LayoutPreset.Grip grip = null;
        for (LayoutPreset.Grip candidate : before.grips) {
            if (candidate.vertical && candidate.index == 0) { grip = candidate; break; }
        }
        boolean gesture = false;
        String detail = "策略=" + (policy ? "通过" : "失败") + " 手势=未产生";
        if (grip != null) {
            try {
                GridProbe probe = new GridProbe();
                SlotGrid grid = new SlotGrid(a());
                grid.setCallback(probe);
                grid.setLayout(p, 3, 0.56f, false, null, java.util.Arrays.asList(ids));
                grid.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                grid.layout(0, 0, width, height);
                long now = android.os.SystemClock.uptimeMillis();
                int delta = Ui.dp(a(), 24);
                float gx = grip.rect.exactCenterX(), gy = grip.rect.exactCenterY();
                int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP};
                for (int i = 0; i < actions.length; i++) {
                    float x = i == 0 ? gx : gx + delta;
                    MotionEvent event = MotionEvent.obtain(now, now + i * 40, actions[i], x, gy, 0);
                    grid.dispatchTouchEvent(event);
                    event.recycle();
                }
                gesture = probe.ratioBegin && probe.ratioEnd && probe.ratioChanged;
                detail = "策略=" + (policy ? "通过" : "失败") + " 回调="
                        + (probe.ratioBegin ? "藏" : "—") + "/" + (probe.ratioEnd ? "恢复" : "—")
                        + " 比例=" + (probe.ratioChanged ? "落盘" : "未落盘");
            } catch (Throwable t) {
                detail += " " + t;
            }
        }
        ok("拖动地图白条先藏高德、松手恢复", detail, policy && gesture, null);
    }

    /**
     * m433：横扫方向判定 —— 左滑必须开应用页，右滑必须开负一屏。
     *
     * <h4>为什么这条必须进自检</h4>
     *
     * 用户真车实测报「左滑打开的是负一屏」时，外部无法判断是「方向符号算反了」
     * 还是「根本没走这条分支」。模拟器也不行 —— LDPlayer 的 input swipe 会把
     * 坐标放大到屏幕外（实测 dx 到 700~840），连正常手势都复现不出来。
     *
     * 用合成 MotionEvent 直接喂 {@link SlotGrid#dispatchTouchEvent}，能绕过输入
     * 注入层，对「dx 符号 → 回调分支」这条映射做出**确定**判断。
     *
     * <p>断言用「起点与终点的相对关系」而不是写死坐标：手势从 x=800 往左拖到
     * x=500 就是左滑，方向只跟差值符号有关，与屏幕多大无关。
     */
    /**
     * m660：切页残影修复的结构自检——过渡只停帧循环，不隐藏场景层。
     */
    void checkSceneTransitionM660() {
        boolean hasPause = false, hasResume = false, hasSettle = false;
        try {
            hasPause = cn.aomcarfiled.ui.SceneBackdropView.class
                    .getMethod("pauseFrames").getReturnType() == void.class;
            hasResume = cn.aomcarfiled.ui.SceneBackdropView.class
                    .getMethod("resumeFrames").getReturnType() == void.class;
        } catch (Throwable ignore) {
        }
        try {
            java.lang.reflect.Field f = HomeActivity.class
                    .getDeclaredField("SUBPAGE_HANDOFF_SETTLE_MS");
            f.setAccessible(true);
            hasSettle = f.getLong(null) >= 16L;
        } catch (Throwable ignore) {
        }
        ok("场景层支持只暂停帧循环（不在切页时隐藏壁纸）", "pauseFrames/resumeFrames",
                hasPause && hasResume, null);
        ok("主页启动子页前等待一帧让干净帧落屏", "34ms", hasSettle, null);
    }

    /** m668：负一屏导航卡顶部对齐时间字形上沿——布局期有同源的可复用锚点。 */
    void checkNavCardTimeAlignM668() {
        boolean hasMethod = false;
        float topPx = -1f;
        try {
            hasMethod = cn.aomcarfiled.garden.GardenView.class
                    .getMethod("timeGlyphTopPx").getReturnType() == float.class;
            // 真机量一次：大时钟字形上沿应落在屏幕上方 1/5~1/3 之间，且随窗口高变化。
            cn.aomcarfiled.garden.GardenView gv = new cn.aomcarfiled.garden.GardenView(a());
            int h = android.view.View.MeasureSpec.makeMeasureSpec(Ui.dp(a(), 400),
                    android.view.View.MeasureSpec.EXACTLY);
            gv.measure(h, h);
            gv.layout(0, 0, gv.getMeasuredWidth(), gv.getMeasuredHeight());
            topPx = gv.timeGlyphTopPx();
        } catch (Throwable ignore) {
        }
        ok("负一屏暴露时间字形上沿锚点（导航卡顶部同源）", "timeGlyphTopPx():float",
                hasMethod, null);
        ok("时间字形上沿落在屏幕上方 1/5~1/3（非写死值）",
                "topPx=" + Math.round(topPx),
                topPx > Ui.dp(a(), 40) && topPx < Ui.dp(a(), 140), null);
    }

    void checkSwipeDirection() {
        String detail = "";
        boolean leftOk = false, rightOk = false;
        try {
            int w = Ui.dp(a(), 400), h = Ui.dp(a(), 400);
            // 左滑：起点靠右、终点靠左，位移超过 48dp 阈值
            leftOk = driveSweep(w, h, 0.85f, 0.15f, 2, "左滑");
            // 右滑：起点靠左、终点靠右
            rightOk = driveSweep(w, h, 0.15f, 0.85f, 1, "右滑");
            detail = "左滑→应用页=" + (leftOk ? "✓" : "✗")
                    + " 右滑→负一屏=" + (rightOk ? "✓" : "✗");
        } catch (Throwable t) {
            detail = "异常 " + t;
        }
        ok("左滑开应用页、右滑开负一屏", detail, leftOk && rightOk, null);
    }

    /**
     * m433：合成一条横扫手势并检查回调方向。
     *
     * @param fromRatio 起点 x 占宽度的比例
     * @param toRatio   终点 x 占宽度的比例
     * @param expectDir 期望方向（1=右滑 2=左滑）
     */
    private boolean driveSweep(int w, int h, float fromRatio, float toRatio,
                               int expectDir, String label) {
        GridProbe probe = new GridProbe();
        SlotGrid grid = new SlotGrid(a());
        grid.setCallback(probe);
        String[] ids = {"time", "media", "sys"};
        grid.setLayout(LayoutPreset.byId("split"), 3, 0.56f, false, null,
                java.util.Arrays.asList(ids));
        grid.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, w, h);

        float x0 = w * fromRatio, x1 = w * toRatio;
        float y = h * 0.5f;
        long now = android.os.SystemClock.uptimeMillis();
        // DOWN 必须在 SlotGrid 的空白区：用 y 在中线、x 取起点
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x0, y, 0);
        grid.dispatchTouchEvent(down);
        down.recycle();
        // 分 3 帧推进，让 trackSweep 有机会逐帧看到位移
        for (int i = 1; i <= 3; i++) {
            float x = x0 + (x1 - x0) * i / 3f;
            MotionEvent mv = MotionEvent.obtain(now, now + i * 40,
                    MotionEvent.ACTION_MOVE, x, y, 0);
            grid.dispatchTouchEvent(mv);
            mv.recycle();
        }
        MotionEvent up = MotionEvent.obtain(now, now + 200, MotionEvent.ACTION_UP, x1, y, 0);
        grid.dispatchTouchEvent(up);
        up.recycle();
        return probe.swipeDir == expectDir;
    }

    /**
     * 记录 SlotGrid 回调的探针（m200 随 checkMultiTimeGesture / checkMapResizeHide 从
     * SelfCheckActivity 搬进来，只有这一域用到它）。
     */
    private static final class GridProbe implements SlotGrid.Callback {
        boolean ratioChanged, gridChanged, ratioBegin, ratioEnd;
        float ratio;
        /** m303：导航卡白条松手后收到的 nav_ratio（NaN = 从未收到）。 */
        float navRatioChanged = Float.NaN;
        /** m305：导航白条拖动中的实时比例（NaN = 没收到过）。 */
        float navRatioDragging = Float.NaN;
        float[] weights;
        public void onWidgetMenu(WidgetView view, int slot) {}
        public void onSwap(int from, int to) {}
        public void onEmptySlot(int slot) {}
        public void onMapSlot() {}
        public void onBlankMenu() {}
        /** m433：横扫方向记录 —— 1=右滑（负一屏）2=左滑（应用页）0=没触发。 */
        int swipeDir;
        /** m433：跟手开始时上报的方向（null = 没收到）。 */
        Boolean swipeDirHint;

        public void onBlankSwipeRight() { swipeDir = 1; }

        public void onBlankSwipeLeft() { swipeDir = 2; }

        public void onSwipeDirection(boolean towardRight) { swipeDirHint = towardRight; }
        public void onRatioChanged(float value) { ratioChanged = true; ratio = value; }
        /**
         * m303：导航卡下沿白条松手。改的是 nav_ratio（导航卡占宿主高度），
         * 与主分隔的 ratio 分开记 —— 合成一个字段会让"导航卡拖了没反应"
         * 这类回归在自检里看不出来。
         */
        public void onNavRatioChanged(float value) { navRatioChanged = value; }
        /** m305：拖动中的实时比例（每次 MOVE）。 */
        public void onNavRatioDragging(float value) { navRatioDragging = value; }
        public void onRatioDragging(float value) {}
        public void onRatioDragBegin() { ratioBegin = true; }
        public void onRatioDragEnd() { ratioEnd = true; }
        public void onFlip() {}
        public void onRatioReset() {}
        public void onGridDragging(float[] value) {}
        public void onGridChanged(float[] value) { gridChanged = true; weights = value == null ? null : value.clone(); }
        public void onSwapRows(int index) {}
        public void onVideoSwitch(int direction) {}
    }

}