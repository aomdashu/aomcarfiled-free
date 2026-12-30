package cn.aomcarfiled.settings;

/*
 * m31：设置页各二级页的构建方法（自 SettingsActivity 外迁）。
 *
 * 全部静态方法，约定签名 (SettingsActivity a, LinearLayout list, ..., Runnable rebuild)：
 * a 供行构造助手（a.valueRow / a.switchRow / a.section / a.toast 等）与
 * Activity 级 API（startActivityForResult / 权限请求等）使用；rebuild 供
 * 偏好变化后整页重建。逻辑与外迁前逐行一致（机械搬迁，零行为变化）。
 */
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import cn.aomcarfiled.AppDrawerActivity;
import cn.aomcarfiled.AppDisplay;
import cn.aomcarfiled.SettingsActivity;
import cn.aomcarfiled.compat.Overlay;
import cn.aomcarfiled.data.Cities;
import cn.aomcarfiled.data.GesturePolicy;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.TimeApps;
import cn.aomcarfiled.dock.DockMenu;
import cn.aomcarfiled.dock.DockMetrics;
import cn.aomcarfiled.ui.FloatingStrip;
import cn.aomcarfiled.ui.GuideSheet;
import cn.aomcarfiled.ui.ImagePicker;
import cn.aomcarfiled.ui.InputSheet;
import cn.aomcarfiled.ui.PresetPicker;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;
import java.util.ArrayList;
import java.util.List;

/** 设置页二级页构建（详见 docs/CODEMAP.md 的 SettingsActivity 分段地图）。 */
public final class Pages {

    /** m28 起共享的清理标志（pageData「清除缓存」防重复点击），随方法迁入。 */
    private static boolean clearingCache;

public static void populateDesk(SettingsActivity a, LinearLayout list, int sub, Runnable rebuild) {
        if (sub == 0) {
            populateDesktopLayouts(a, list, rebuild);
            return;
        } else if (sub == 4) {
            populateGardenDisplay(a, list, rebuild);
            return;
        } else if (sub == 3) {
            cn.aomcarfiled.ui.AppListSettings.populate(a, list, rebuild);
            return;
        } else if (sub == 2) {
            populateDesktopGlobals(a, list, rebuild);
            return;
        } else {
            /*
             * m277 用户「dock 栏设置页面的开关只负责主页」。
             *
             * m266 曾把主页与负一屏的总闸合成一行（判为"同一条 dock 的分支"），
             * 本批按用户要求拆回：这一行**只管主页**，负一屏那个开关在「负一屏」页。
             *
             * 文案要点（用户明确要求"优化文本"）：
             *  · 标题点名"主页"，不再用笼统的「启用 Dock 栏」；
             *  · 副标题第一句说清作用域（只影响桌面），第二句指出负一屏开关在别处——
             *    否则用户在这里关掉后发现负一屏底排还在，会以为开关坏了。
             */
            final boolean dockBarOn = Prefs.homeDockEnabled(a);
            View rHomeDock = a.switchRow("主页显示 Dock 栏", "",
                    dockBarOn, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Prefs.setHomeDockEnabled(a, !dockBarOn);
                            rebuild.run();
                        }
                    });
            int gear = Prefs.dockGear(a);
            View rPos = a.valueRow("Dock 位置",
                    DockMenu.sideLabel(Prefs.dockSide(a)),
                    0,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            DockMenu.showPositionSheet(a, new Runnable() {
                                @Override
                                public void run() {
                                    rebuild.run();
                                }
                            });
                        }
                    });
            View rWidth = a.valueRow("Dock 宽度",
                    DockMetrics.gearLabel(gear) + " · " + DockMetrics.thickDp(gear) + "dp",
                    0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            DockMenu.showWidthSheet(a, new Runnable() {
                                @Override public void run() { rebuild.run(); }
                            });
                        }
                    });
            /*
             * m265 用户「侧边栏和底部栏的应用格子数量拆分」。
             *
             * 这一行必须按方位分叉回两套配置，因为侧栏和底栏是**两条不同的栏**：
             *  · 侧栏 DockView 读 {@code Prefs.dockCount}（3~6 格），竖排铺满整列；
             *  · 底栏 BottomDockSlots 读 {@code BottomDockStore.count}（1~5 格），
             *    横排一行。
             * 两者上限、默认值、落盘键、应用列表（Prefs.dock vs bottom_dock_apps）
             * 全都不同，共用一个数字没有意义。
             *
             * m261 曾把这条合并成单一入口，副作用是：位置选「左侧」时这一行写的
             * 是 bottom_dock_count，而侧栏实际读 Prefs.dockCount —— 用户改了数字
             * 却毫无反应。这不是设计取舍，是 bug，这次一并修掉。
             *
             * 负一屏不在这里分叉：它的格数历来跟随底栏（GardenDockStore.count
             * 直接转发 BottomDockStore.count），两者的栏形态、上限、交互都一致，
             * 所以下面「负一屏显示应用格子」那一行仍然共用底栏这一份。
             */
            final boolean atBottom = "bottom".equals(Prefs.dockSide(a));
            /*
             * m270 用户「设置内缺少底部应用栏格子开关，需要位于格子数量上面」。
             *
             * 主页底栏此前只能靠调格数来"让它空一点"，而格数下限是 1，
             * 根本没有"关掉这一排"的办法；负一屏那边却有「负一屏显示应用格子」。
             * 这条补上后两页对称。
             *
             * 位置严格按用户要求：紧贴在「格子数量」的**上方**——
             * 先有"要不要这一排"，再谈"要几格"，顺序与阅读逻辑一致。
             *
             * 侧栏态下这一行也保留可用：侧栏的 DockView 有自己的 3~6 格，
             * 但同样没有显隐开关，暂不扩到侧栏（用户这次只提了底部应用栏）。
             */
            /*
             * m600（用户选 A）：**侧栏与底栏的选项分成两段并列显示**。
             *
             * 老版只一行「应用格子数量」，标题和动作按当前 Dock 位置分叉
             * （atBottom ? 底栏 : 侧栏）—— 想同时看/调两栏，得来回切位置；
             * 而这两栏的列表与格数本来就是各自独立的键（dock/dock_count
             * 与 bottom_dock_apps/bottom_dock_count），界面把它们藏在一个入口后面
             * 才是"没分开显示"的真正原因。
             *
             * 现在两张卡平铺：侧栏一张（只有格数，它没有显隐开关）、底栏一张
             * （开关 + 格数）。位置那一行留在上面那张卡里 —— 它决定**哪条栏挂载**，
             * 是两栏的共同前置，不属于任何一边。
             */
            final int sidebarCount = Prefs.dockCount(a);
            View rCountSide = a.valueRow("应用格子数量",
                    sidebarCount + " 个 · 位置为「左侧」时生效",
                    0,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            DockMenu.showCountSheet(a, new Runnable() {
                                @Override public void run() { rebuild.run(); }
                            });
                        }
                    });
            final boolean slotsOn = cn.aomcarfiled.data.BottomDockStore.enabled(a);
            View rSlotsSwitch = a.switchRow("应用格子", "主页底栏与负一屏底排共用",
                    slotsOn, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            cn.aomcarfiled.data.BottomDockStore.setEnabled(a, !slotsOn);
                            rebuild.run();
                        }
                    });
            final int bottomCount = cn.aomcarfiled.data.BottomDockStore.count(a);
            View rCountBottom = a.valueRow("应用格子数量",
                    bottomCount + " 个 · 位置为「底部/右侧」时生效",
                    0,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            DockMenu.showBottomCountSheet(a, new Runnable() {
                                @Override public void run() { rebuild.run(); }
                            });
                        }
                    });
            /*
             * m264 用户「负一屏显示底栏功能按钮的开关和主页的底栏开关功能相同，
             * 不需要 2 套开关」：三段功能钮**两处共用一组开关**，行标题不再带
             * "底栏显示…" 的前缀，改用「功能按钮」这一组名——它们是同一套底栏功能，
             * 用户不需要知道"主页"和"负一屏"各有一套。
             *
             * m268 用户「底部栏功能按钮需要可用，使用侧边栏也可以调整负一屏底栏显示」
             * —— 这三行**不再按方位置灰**。
             *
             * 之前置灰（m262 起）的理由是"侧栏竖排塞不进 88dp 长条钮"，但那个理由
             * 只对**主页**成立：主页底栏与侧栏是互斥的两条栏，选侧栏时主页那条底栏
             * 根本不挂载。而这三颗钮还挂在**负一屏**的底排上，负一屏的底排是独立的
             * FrameLayout 绝对布局，只依赖 dockGear（宽度档位）、完全不看 dockSide
             * （见 GardenActivity：全类只引用 thickDp，零处 dockSide）。
             *
             * 所以侧栏态下这三行照样有效：关掉它们，负一屏底排对应的钮立刻消失；
             * 置灰等于把一对能用的开关锁死，用户无法理解。
             */
            final boolean bottomSide = "bottom".equals(Prefs.dockSide(a));

            final boolean ccOn = Prefs.gardenShowToggles(a);
            View rCc = a.switchRow("控制中心", "", ccOn, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Prefs.setGardenShowToggles(a, !ccOn);
                            rebuild.run();
                        }
                    });
            final boolean navOn = Prefs.gardenShowNav(a);
            View rNav = a.switchRow("导航按钮", "", navOn, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Prefs.setGardenShowNav(a, !navOn);
                            rebuild.run();
                        }
                    });
            final boolean musicOn = Prefs.gardenShowPlaying(a);
            View rMusic = a.switchRow("音乐卡", "", musicOn, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Prefs.setGardenShowPlaying(a, !musicOn);
                            rebuild.run();
                        }
                    });
            /*
             * UI101：Dock 各项是同一组调节，收进一张卡而非独立卡互相咬边。
             * m255：主页显隐开关也收进同一张卡。
             * m259：底栏三段组件（控制中心/导航/音乐卡）并入。
             * m261：删掉「负一屏格子数量」这一行——格数已统一成一个真值。
             * m262：负一屏三段组件也搬进来。
             * m264：三段功能钮两处共用一个开关（删掉重复三行）。
             * m266：曾把两个总闸合并成一行「启用 Dock 栏」。
             * m277：按用户要求拆回——本卡这一行**只管主页**，负一屏那个开关
             * 留在「负一屏」页。两者从此各读写自己的键，可独立关闭。
             *
             * 全卡顺序：主页底栏总闸 → 位置/宽度/数量 → 三个功能钮（两页共用）。
             */
            cn.aomcarfiled.ui.SettingsGroup.group(list, "Dock 栏",
                    rHomeDock, rPos, rWidth);
            /* m600：侧栏与底栏各自一张卡，选项并列可见，不用切位置才看得全。 */
            cn.aomcarfiled.ui.SettingsGroup.group(list, "侧栏", rCountSide);
            cn.aomcarfiled.ui.SettingsGroup.group(list, "底栏",
                    // m270：「显示应用格子」在「格子数量」上方——先要不要，再要几格。
                    rSlotsSwitch, rCountBottom,
                    rCc, rNav, rMusic);
        }
    }

public static void populateGardenDisplay(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        // UI106：「显示负一屏」总开关从全局设置挪来本页——开关管的是负一屏本身，
        // 跟负一屏显示哪些内容放在同一页找得到。
        final boolean garden = Prefs.gardenEnabled(a);
        View rEntry = a.switchRow("显示负一屏", "开启后可从桌面右滑或长按菜单进入", garden, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenEnabled(a, !garden);
                        rebuild.run();
                    }
                });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "负一屏", rEntry);
        /*
         * m267 用户「负一屏设置页面缺少底部栏显示开关」。
         *
         * m266 把两个总闸合并成 Dock 栏页那一行「启用 Dock 栏」，副作用是负一屏
         * 这一页再没有任何底栏入口 —— 用户在这页调「显示负一屏」时，很自然想
         * 顺手调"这页的底栏"，结果得跳到 Dock 栏页。
         *
         * 这里补一个入口。m277 用户要求「负一屏的显示底部栏开关只控制负一屏」，
         * 所以它读写的键已与 Dock 栏页那一行**分开**（garden_dock_bar vs
         * home_dock_enabled），两页可以各自关掉。
         *
         * 位置紧贴「显示负一屏」：两个开关都是"这一页要不要有某样东西"，
         * 放一起才有对照感（关页面 vs 关页面里的底栏）。
         */
        final boolean gardenDockBarOn = Prefs.gardenDockBar(a);
        View rGardenDockBar = a.switchRow("负一屏显示底部栏", "",
                gardenDockBarOn, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenDockBar(a, !gardenDockBarOn);
                        rebuild.run();
                    }
                });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "底部栏", rGardenDockBar);
        /*
         * m259 用户「负一屏的 dock 栏功能开关移动到 dock 栏页」：应用格子的两行搬走。
         * m262 用户「负一屏的底部组件开关统一到设置内的 dock 栏」：**这一轮把剩下
         * 三段也搬完**——控制中心、回家/上班、音乐卡全落到 Dock 栏页。
         *
         * 为什么整排都要搬：这四段本来就是「同一条 dock 栏上的四个位置」，
         * 分散在两个页签意味着用户想关掉底排某个东西，得先猜它在哪一页。
         * 现在 Dock 栏页是"这条底栏全部**分项**开关"的唯一入口。
         *
         * m267：总闸例外——它在两页各有一个入口（同一个键），因为「这页要不要有
         * 底栏」是本页最自然的问题；分项开关仍只在 Dock 栏页，避免重复。
         */
        View rTime = a.switchRow("时间", "",
                Prefs.gardenShowTime(a), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenShowTime(a,
                                !Prefs.gardenShowTime(a));
                        rebuild.run();
                    }
                });
        View rDate = a.switchRow("日期", "",
                Prefs.gardenShowDate(a), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenShowDate(a,
                                !Prefs.gardenShowDate(a));
                        rebuild.run();
                    }
                });
        View rWeather = a.switchRow("天气", "",
                Prefs.gardenShowWeather(a), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenShowWeather(a,
                                !Prefs.gardenShowWeather(a));
                        rebuild.run();
                    }
                });
        View rLyric = a.switchRow("歌词", "",
                Prefs.gardenShowLyrics(a), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setGardenShowLyrics(a,
                                !Prefs.gardenShowLyrics(a));
                        rebuild.run();
                    }
                });
        // m625：车速连同「速度补偿」「低速不显示门槛」一起迁到「导航卡片」段，
        // 因为车速不再常驻负一屏，只在巡航卡里出现。这里只留下时间/日期/天气/歌词。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "显示内容",
                rTime, rDate, rWeather, rLyric);
    }

public static void populateWidgets(SettingsActivity a, LinearLayout list, int sub, Runnable rebuild) {
        // m213：组件关联由 sub==5 改为 sub==4（组件透明已移出本页，见全局设置）。
        if (sub == 4) {
            String pkg = Prefs.timePackage(a);
            View timeRow = a.valueRow("时间卡片关联",
                    pkg.isEmpty() ? "桌面设置（默认）" : associationLabel(a, pkg), 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { showTimeAssociationSheet(a, rebuild); }
                    });
            String musicPkg = Prefs.musicPackage(a);
            View musicRow = a.valueRow("音乐卡片关联",
                    musicPkg.isEmpty() ? "未关联 · 使用自动选择" : associationLabel(a, musicPkg), 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { showAssociationSheet(a, true, rebuild); }
                    });
            String mapPkg = Prefs.mapPackage(a);
            View mapRow = a.valueRow("地图卡片关联",
                    mapPkg.isEmpty() ? "未关联 · 使用自动选择" : associationLabel(a, mapPkg), 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { showAssociationSheet(a, false, rebuild); }
                    });
            // 三行都是「给卡片挑关联应用」，收进一张卡后不再出现三层白卡互相咬边。
            cn.aomcarfiled.ui.SettingsGroup.group(list, "卡片关联", timeRow, musicRow, mapRow);
            return;
        }
        if (sub == 3) {
            // 整页只由一个 populate 生成：页首那个「夜间壁纸更暗」曾由 NightSettings 注入，
            // 与壁纸页内同名开关读写同一个 night_wall_darker，点一个另一个跟着跳。
            cn.aomcarfiled.ui.WallpaperSettings.populate(a, list, new Runnable() {
                @Override public void run() { rebuild.run(); }
            });
            return;
        }
        if (sub == 1) {
            populateTimeCard(a, list, rebuild);
            return;
        }
        if (sub == 0 || sub == 2) {
            final boolean music = sub == 0;
            if (music) {
                populateLyricSettings(a, list, rebuild);
            } else {
                cn.aomcarfiled.ui.NightSettings.populateModeSettings(a, list, new Runnable() {
                    @Override public void run() { rebuild.run(); }
                });
            }
            return;
        }
        // m517：导航卡片独立成 sub5，挂在「组件设置」末尾。
        if (sub == 5) {
            populateNavCardBar(a, list, rebuild);
            return;
        }
        // m213：组件透明页已整体移入「桌面布局 → 全局设置」，本页不再有兜底分支。
        // 合法 sub（0/1/2/3/4/5）均已在上方 return；落到此处只可能是越界下标，保持右栏为空即可。
    }

public static void populateTimeCard(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        View rNav = a.switchRow("导航按钮", "",
                Prefs.timeNavEnabled(a), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setTimeNavEnabled(a,
                                !Prefs.timeNavEnabled(a));
                        rebuild.run();
                    }
                });
        View rApps = a.switchRow("应用格子", "",
                Prefs.timeAppsEnabled(a), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setTimeAppsEnabled(a,
                                !Prefs.timeAppsEnabled(a));
                        rebuild.run();
                    }
                });
        View rCount = a.valueRow("应用格子数量", TimeApps.count(a) + " 格", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showTimeAppCountSheet(a, rebuild); }
                });
        // 时间样式二选一（2026-11-12 删翻页卡改大数字）：数字大时间（默认）
        // 与表盘并列，键沿用 clock_flip_style。
        View rStyle = a.valueRow("时间样式",
                cn.aomcarfiled.data.ClockStyle.nameOf(Prefs.clockStyle(a)), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showClockStyleSheet(a, rebuild); }
                });
        // m125：数字大时间与表盘大时间共用这一档透明度，独立面板调节。
        View rBigAlpha = a.valueRow("大时间透明度", bigTimeAlphaLabel(a), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showBigTimeAlphaSheet(a, rebuild); }
                });
        // 负一屏应用格子数量已迁到「桌面布局 → 负一屏 → 应用格子」（开关 + 面板选数量），
        // 这里不再放第二份入口，避免同一份 garden_dock_count 两处各调一次。
        /*
         * m479 曾把「导航卡片」开关从本页搬到「高级功能 → 导航卡片」；
         * m517 用户要求移回「组件设置」内，按确认方案独立成「组件设置 → 导航卡片」
         * 二级项（见 populateNavCardBar）。偏好键 navReplaceClock 始终不变。
         */
        // UI101：时间卡片设置收一张卡；萌伴设置已删（m51）。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "时间卡片",
                rNav, rApps, rCount, rStyle, rBigAlpha);
    }

public static void populateNav(SettingsActivity a, LinearLayout list, int sub, Runnable rebuild) {
        // m517：导航卡片搬到「组件设置」后，高级功能下标整体顺延：
        // sub0 小白点 / sub1 三键导航 / sub2 自动任务 / sub3 方控映射 / sub4 全屏手势 / sub5 应用沉浸。
        if (sub == 5) {
            populateImmersive(a, list, rebuild);
            return;
        }
        if (sub == 4) {
            populateFullGesture(a, list, rebuild);
            return;
        }
        if (sub == 3) {
            // keymap settings removed in free edition
            return;
        }
        if (sub == 2) {
            // boot task settings removed in free edition
            return;
        }
        if (sub == 0) { cn.aomcarfiled.ui.BallSettings.populate(a, list, new Runnable() {
            @Override public void run() { rebuild.run(); }
        }); return; }
        boolean overlayOk = Overlay.canDraw(a);
        boolean stripOn = Prefs.stripEnabled(a);
        View rStrip = a.switchRow("三键导航",
                overlayOk ? "离开桌面后出现在屏幕边缘，可长按拖动"
                        : "需要「显示在其他应用上层」权限",
                stripOn, overlayOk,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!Overlay.canDraw(a)) {
                            Toast.makeText(a,
                                    "先允许「显示在其他应用上层」，悬浮条才能浮在别的应用上",
                                    Toast.LENGTH_LONG).show();
                            Overlay.request(a);
                            return;
                        }
                        boolean on = Prefs.stripEnabled(a);
                        Prefs.setStripEnabled(a, !on);
                        FloatingStrip.get(a).refresh();
                        // m226：开三键导航会关掉小白点，同步撤掉可能挂着的小白点。
                        cn.aomcarfiled.ui.FloatingBall.refresh(a);
                        rebuild.run();
                    }
                });
        // m509 方向选择；m515 用户「三键导航可以自由移动，不是强制吸边」——竖条不再锁死
        // 右缘，横竖都按拖动后的实际位置记忆；文案去掉「贴右」避免误导。
        final boolean vertical = Prefs.stripVertical(a);
        View rDir = a.valueRow("排列方向", vertical ? "竖向" : "横向",
                Ui.ACCENT, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean next = !Prefs.stripVertical(a);
                        Prefs.setStripVertical(a, next);
                        FloatingStrip.get(a).refresh();
                        rebuild.run();
                    }
                });
        rDir.setEnabled(stripOn && overlayOk);
        cn.aomcarfiled.ui.SettingsGroup.group(list, "三键导航", rStrip, rDir);
    }

    /**
     * m517：导航卡片设置页（组件设置 → 导航卡片）。
     *
     * 从「高级功能 → 导航卡片」搬来，只换入口不改偏好键 nav_replace_clock：
     * 用户已开启/关闭的状态升级后保持不变。
     */
    public static void populateNavCardBar(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        View rNavClock = a.switchRow("导航卡片",
                "导航时用转向、距离、车速替换时钟，结束后自动恢复",
                Prefs.navReplaceClock(a), true, v -> {
                    Prefs.setNavReplaceClock(a, !Prefs.navReplaceClock(a));
                    rebuild.run();
                });
        // m625（用户「导航卡片设置中增加负一屏巡航卡片，读取巡航红绿灯和车速」）：
        // 巡航卡只在负一屏、且高德进入巡航时出现 —— 红绿灯色圈带读秒 + 车速。
        final boolean cruise = Prefs.gardenCruiseCard(a);
        View rCruise = a.switchRow("负一屏巡航卡片",
                "导航或巡航时显示前方红绿灯读秒与车速（平峰不显示）",
                cruise, true, v -> {
                    Prefs.setGardenCruiseCard(a, !cruise);
                    rebuild.run();
                });
        // 两个参数跟着卡走：它们原本是负一屏常驻车速的显示参数，
        // 车速迁进巡航卡后若留在「显示内容」段就没有作用对象了。
        final View rCruiseOffset = a.valueRow("速度补偿",
                speedOffsetLabel(Prefs.gardenSpeedOffset(a)), 0, new View.OnClickListener() {
                    @Override public void onClick(View v) { showSpeedOffsetSheet(a, rebuild); }
                });
        final View rCruiseMin = a.valueRow("低速不显示门槛",
                Prefs.gardenSpeedMin(a) + " km/h 以下隐藏", 0, new View.OnClickListener() {
                    @Override public void onClick(View v) { showSpeedMinSheet(a, rebuild); }
                });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "导航卡片", rNavClock, rCruise,
                rCruiseOffset, rCruiseMin);
    }

    /**
     * m507：全屏手势设置页（高级功能 → 全屏手势）。
     *
     * 手势条和三键/小白点不互斥：本页开关只写 full_gesture_on，不联动其它两个。
     * 需要悬浮窗权限才能贴边触摸，故与三键一样先查 Overlay.canDraw。
     */
    public static void populateFullGesture(final SettingsActivity a, LinearLayout list,
                                           final Runnable rebuild) {
        boolean overlayOk = Overlay.canDraw(a);
        boolean on = Prefs.fullGestureEnabled(a);
        View rOn = a.switchRow("全屏手势",
                overlayOk
                        ? "左缘内滑回桌面、右缘内滑返回；底部上滑可调（带跟手特效）"
                        : "需要「显示在其他应用上层」权限",
                on, overlayOk,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!Overlay.canDraw(a)) {
                            Toast.makeText(a,
                                    "先允许「显示在其他应用上层」，手势条才能浮在别的应用上",
                                    Toast.LENGTH_LONG).show();
                            Overlay.request(a);
                            return;
                        }
                        boolean next = !Prefs.fullGestureEnabled(a);
                        Prefs.setFullGestureEnabled(a, next);
                        cn.aomcarfiled.ui.FullGestureBar.get(a).refresh();
                        rebuild.run();
                    }
                });
        // m508：区域示意开关。只在全屏手势已开、且有悬浮权限时可用；
        // 它是纯显示辅助，改它不重启浮层、也不联动总开关。
        boolean hintOn = Prefs.fullGestureHint(a);
        // enabled 用 when 当前总开关值（点击后会 rebuild 重算），匿名类里不捕获非 final 的 on。
        final boolean hintEnabled = overlayOk && on;
        View rHint = a.switchRow("区域示意",
                "在屏幕边缘显示半透明感应区与方向箭头（仅辅助辨识，不影响手势）",
                hintOn, hintEnabled,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean next = !Prefs.fullGestureHint(a);
                        Prefs.setFullGestureHint(a, next);
                        cn.aomcarfiled.ui.FullGestureBar.get(a).setHint(next);
                        rebuild.run();
                    }
                });
        // m511：感应区厚度——用户报「示意块看不出来」并要点选确认「厚度调节调感应区厚度」，
        // 档位 24/32/48/64dp，默认 48 保持现状；触摸感应窗与示意色块一起变，所见即所触。
        final int edgeDp = Prefs.fullGestureEdgeDp(a);
        View rThick = a.valueRow("左右感应区宽度", edgeDp + "dp", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!(overlayOk && on)) {
                            Toast.makeText(a, "先打开全屏手势并授予「显示在其他应用上层」权限",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        final int[] opts = GesturePolicy.EDGE_THICKNESS_OPTIONS;
                        Sheet.Item[] items = new Sheet.Item[opts.length];
                        for (int i = 0; i < opts.length; i++) {
                            final int dp = opts[i];
                            items[i] = new Sheet.Item(dp + "dp",
                                    dp == Prefs.fullGestureEdgeDp(a) ? Ui.ACCENT : Ui.TEXT,
                                    new Runnable() {
                                        @Override public void run() {
                                            Prefs.setFullGestureEdgeDp(a, dp);
                                            cn.aomcarfiled.ui.FullGestureBar.get(a)
                                                    .setEdgeThicknessDp(dp);
                                            rebuild.run();
                                        }
                                    });
                        }
                        Sheet.show(a, "左右感应区宽度",
                                "左/右缘返回的感应宽度，同时决定示意色块宽度；只影响触摸范围",
                                items);
                    }
                });
        // 底部感应区高度独立成行：方便单独把底栏调高/调低而不影响左右返回热区。
        final int bottomDp = Prefs.fullGestureBottomEdgeDp(a);
        View rBottomThick = a.valueRow("底部感应区高度", bottomDp + "dp", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!(overlayOk && on)) {
                            Toast.makeText(a, "先打开全屏手势并授予「显示在其他应用上层」权限",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        final int[] opts = GesturePolicy.EDGE_THICKNESS_OPTIONS;
                        Sheet.Item[] items = new Sheet.Item[opts.length];
                        for (int i = 0; i < opts.length; i++) {
                            final int dp = opts[i];
                            items[i] = new Sheet.Item(dp + "dp",
                                    dp == Prefs.fullGestureBottomEdgeDp(a) ? Ui.ACCENT : Ui.TEXT,
                                    new Runnable() {
                                        @Override public void run() {
                                            Prefs.setFullGestureBottomEdgeDp(a, dp);
                                            cn.aomcarfiled.ui.FullGestureBar.get(a)
                                                    .setBottomEdgeThicknessDp(dp);
                                            rebuild.run();
                                        }
                                    });
                        }
                        Sheet.show(a, "底部感应区高度",
                                "底部上滑打开最近任务的感应高度，独立于左右缘宽度",
                                items);
                    }
                });
        final int bottomMode = Prefs.fullGestureBottomMode(a);
        View rBottomMode = a.valueRow("底部上滑动作",
                GesturePolicy.bottomModeLabel(bottomMode), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int[] modes = {
                                GesturePolicy.BOTTOM_MODE_HYBRID,
                                GesturePolicy.BOTTOM_MODE_HOME,
                                GesturePolicy.BOTTOM_MODE_RECENTS
                        };
                        Sheet.Item[] items = new Sheet.Item[modes.length];
                        for (int i = 0; i < modes.length; i++) {
                            final int m = modes[i];
                            items[i] = new Sheet.Item(GesturePolicy.bottomModeLabel(m),
                                    m == Prefs.fullGestureBottomMode(a) ? Ui.ACCENT : Ui.TEXT,
                                    new Runnable() {
                                        @Override public void run() {
                                            Prefs.setFullGestureBottomMode(a, m);
                                            rebuild.run();
                                        }
                                    });
                        }
                        Sheet.show(a, "底部上滑动作",
                                "混合模式下：短滑回桌面，上滑停顿 0.3 秒（药丸变宽）开最近任务",
                                items);
                    }
                });
        final int bottomWidthPct = Prefs.fullGestureBottomWidthPct(a);
        View rBottomWidth = a.valueRow("底部感应区宽度",
                GesturePolicy.bottomWidthLabel(bottomWidthPct), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final int[] opts = GesturePolicy.BOTTOM_WIDTH_PCT_OPTIONS;
                        Sheet.Item[] items = new Sheet.Item[opts.length];
                        for (int i = 0; i < opts.length; i++) {
                            final int pct = opts[i];
                            items[i] = new Sheet.Item(GesturePolicy.bottomWidthLabel(pct),
                                    pct == Prefs.fullGestureBottomWidthPct(a) ? Ui.ACCENT : Ui.TEXT,
                                    new Runnable() {
                                        @Override public void run() {
                                            Prefs.setFullGestureBottomWidthPct(a, pct);
                                            cn.aomcarfiled.ui.FullGestureBar.get(a)
                                                    .setBottomWidthPct(pct);
                                            rebuild.run();
                                        }
                                    });
                        }
                        Sheet.show(a, "底部感应区宽度",
                                "收窄居中热区可避免误吞高德/音乐底部角标按钮",
                                items);
                    }
                });
        final int sensPx = Prefs.fullGestureSensitivityPx(a);
        View rSens = a.valueRow("滑动灵敏度",
                GesturePolicy.sensitivityLabel(sensPx), 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final int[] opts = GesturePolicy.SENSITIVITY_PX_OPTIONS;
                        Sheet.Item[] items = new Sheet.Item[opts.length];
                        for (int i = 0; i < opts.length; i++) {
                            final int px = opts[i];
                            items[i] = new Sheet.Item(GesturePolicy.sensitivityLabel(px),
                                    px == Prefs.fullGestureSensitivityPx(a) ? Ui.ACCENT : Ui.TEXT,
                                    new Runnable() {
                                        @Override public void run() {
                                            Prefs.setFullGestureSensitivityPx(a, px);
                                            rebuild.run();
                                        }
                                    });
                        }
                        Sheet.show(a, "滑动灵敏度",
                                "滑过阈值瞬间气泡/药丸高亮变蓝，松手触发；拉回边缘可取消",
                                items);
                    }
                });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "全屏手势",
                rOn, rHint, rBottomMode, rThick, rBottomThick, rBottomWidth, rSens);
    }

    /**
     * m512：应用沉浸设置页（高级功能 → 应用沉浸）。
     *
     * m510 的「模式行 + 选择应用浮层」按应用管家改版为页内直排：顶部横向一排模式
     * 按钮，下方应用图标网格，点模式/点应用即时落盘并刷新策略。实现集中在
     * {@link cn.aomcarfiled.ui.ImmersivePage}，这里只做入口转发，保持 Pages 路由稳定。
     */
    public static void populateImmersive(final SettingsActivity a, LinearLayout list,
                                         final Runnable rebuild) {
        // immersive removed in free edition
    }

public static void populateDisplayControl(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        View rSys = a.valueRow("系统设置", "", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { a.openSafe(Settings.ACTION_SETTINGS); }
                });
        View rDefault = a.valueRow("设置默认桌面", "", 0, new View.OnClickListener() {
            @Override public void onClick(View v) { a.openHomeSettings(); }
        });
        final boolean boot = Prefs.bootAutoStart(a);
        View rBoot = a.switchRow("开机自启动桌面", "车机无法自启时使用", boot, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setBootAutoStart(a, !boot);
                        if (boot) cn.aomcarfiled.svc.BootGuardService.stop(a);
                        rebuild.run();
                    }
                });
        final boolean stay = Prefs.stayOn(a);
        View rStay = a.switchRow("保持屏幕常亮", "", stay, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleStayOn(a, rebuild); }
                });
        boolean autoTime = Settings.Global.getInt(a.getContentResolver(), Settings.Global.AUTO_TIME, 0) != 0;
        View rAutoTime = a.valueRow("自动校准网络时间", autoTime ? "系统自动时间已开启" : "前往系统日期与时间开启自动时间", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { a.openSafe(Settings.ACTION_DATE_SETTINGS); }
                });
        final boolean landscape = Prefs.forceLandscape(a);
        View rLand = a.switchRow("强制横屏显示", "关闭后跟随系统", landscape, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Prefs.setForceLandscape(a, !landscape);
                        AppDisplay.apply(a);
                        rebuild.run();
                    }
                });
        // UI101：显示控制六项收进一张卡。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "显示控制",
                rSys, rDefault, rBoot, rStay, rAutoTime, rLand);
    }

public static void populateConnections(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        List<View> conn = new ArrayList<>();
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            // 新系统不允许普通应用直接开关，入口直接交给系统，避免显示成功却没有生效。
            conn.add(a.valueRow("WiFi", "", 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { a.openSafe(Settings.ACTION_WIFI_SETTINGS); }
                    }));
        } else {
        final android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                a.getSystemService(Context.WIFI_SERVICE);
        final boolean wifiOn = wm != null && wm.isWifiEnabled();
        conn.add(a.switchRow("WiFi",
                wifiOn ? "已开启（点开关关闭）" : "已关闭（点开关开启）",
                wifiOn, wm != null,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            if (wm != null && !wm.setWifiEnabled(!wifiOn)) a.openSafe(Settings.ACTION_WIFI_SETTINGS);
                        } catch (SecurityException denied) { a.openSafe(Settings.ACTION_WIFI_SETTINGS); }
                        rebuild.run();
                    }
                }));
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            // 读取蓝牙状态也要求 CONNECT 运行时权限；此页无需为一个入口申请设备权限。
            conn.add(a.valueRow("蓝牙", "", 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { a.openSafe(Settings.ACTION_BLUETOOTH_SETTINGS); }
                    }));
        } else {
        final android.bluetooth.BluetoothAdapter btAdapter =
                android.bluetooth.BluetoothAdapter.getDefaultAdapter();
        final boolean btOn = btAdapter != null && btAdapter.isEnabled();
        conn.add(a.switchRow("蓝牙",
                btAdapter == null ? "这台设备没有蓝牙"
                        : btOn ? "已开启（点开关关闭）" : "已关闭（点开关开启）",
                btOn, btAdapter != null,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (btAdapter == null) return;
                        try {
                            boolean accepted = btOn ? btAdapter.disable() : btAdapter.enable();
                            if (!accepted) a.openSafe(Settings.ACTION_BLUETOOTH_SETTINGS);
                        } catch (SecurityException denied) { a.openSafe(Settings.ACTION_BLUETOOTH_SETTINGS); }
                        rebuild.run();
                    }
                }));
        }
        // 热点（2026-11-12 用户要求）：与负一屏系统开关排同一套读写——
        // wifi_ap_state 读态 + setWifiApEnabled 反射（API23 公开），26+ 降级系统页。
        conn.add(hotspotRow(a, rebuild));
        // UI101：WiFi / 蓝牙 / 热点 / 天气城市收进一张「连接与天气」卡；天气说明作为卡后提示。
        conn.add(weatherRow(a, list, rebuild));
        cn.aomcarfiled.ui.SettingsGroup.group(list, "连接与天气", conn.toArray(new View[0]));
        TextView note = new TextView(a);
        note.setText("天气组件与负一屏共用一个城市；没设置时天气一直显示「未获取」");
        Ui.textSize(note, 12);
        note.setTextColor(Ui.TEXT_FAINT);
        note.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), 0);
        list.addView(note);
    }

public static void populateData(SettingsActivity a, LinearLayout list, Object nav, int sub, Runnable rebuild) {
        if (sub == 0) { populateDisplayControl(a, list, rebuild); return; }
        sub--;
        if (sub == 0) {
            /*
             * 桌面体检（M7 首启引导的手动入口）：四步权限聚合。onResume 的
             * rebuild 让这行的开合状态实时刷新。
             */
            final int miss = GuideSheet.missing(a);
            View rCheck = a.valueRow("检查权限",
                    miss == 0 ? "4/4 就绪" : "缺 " + miss + " 步 · 去补齐",
                    miss == 0 ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            GuideSheet.show(a);
                        }
                    });
            boolean notif = a.hasNotificationAccess();
            View rNotif = a.valueRow("通知使用权",
                    notif ? "已开启" : "未开启 · 去开启",
                    notif ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.openSafe(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                        }
                    });
            boolean loc = a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            View rLoc = a.valueRow("定位权限",
                    loc ? "已开启" : "未开启 · 去开启",
                    loc ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.requestPermissions(new String[]{
                                    android.Manifest.permission.ACCESS_FINE_LOCATION}, SettingsActivity.REQ_LOC);
                        }
                    });
            boolean home = cn.aomcarfiled.compat.GlobalActions.isDefaultHome(a);
            View rHome = a.valueRow("默认桌面",
                    home ? "已设为默认" : "未设置 · 去设置",
                    home ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            a.openHomeSettings();
                        }
                    });
            boolean storage = a.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED
                    && a.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            View rStorage = a.valueRow("存储权限",
                    storage ? "已开启" : "未开启 · 去开启",
                    storage ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.requestPermissions(new String[]{
                                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                                    SettingsActivity.REQ_STORAGE);
                        }
                    });
            boolean overlay = Settings.canDrawOverlays(a);
            View rOverlay = a.valueRow("悬浮窗权限",
                    overlay ? "已开启" : "未开启 · 去开启",
                    overlay ? Ui.ACCENT_2 : Ui.WARM,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            a.openSafe(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                        }
                    });
        // UI101/m742：权限卡片补齐「默认桌面」与「存储权限」。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "权限",
                rCheck, rHome, rNotif, rLoc, rStorage, rOverlay);
            return;
        }
        if (sub == 1) { populateConnections(a, list, rebuild); return; }
        // 维护与重置：显示可清理缓存大小并支持一键清理（含临时文件、天气与网盘缩略图）。
        long cacheBytes = clearingCache ? 0L : cn.aomcarfiled.data.AppCacheCleaner.measureBytes(a);
        String cacheSub = clearingCache ? "正在清理…"
                : "当前 " + cn.aomcarfiled.data.AppCacheCleaner.formatBytes(cacheBytes)
                + " · 临时文件与天气缓存，保留设置";
        View rClear = a.valueRow("清除缓存", cacheSub, 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { clearAppCache(a, rebuild); }
                });
        // 导出/导入备份已删（2026-11-09 用户要求）
        // UI108：运行记录导出——crash / 帧耗时 / 内存心跳，供上车后优化。
        View rExport = a.valueRow("导出运行记录", "崩溃、翻页卡帧耗时与内存心跳报告", 0,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        cn.aomcarfiled.data.RuntimeLog.event("export-tap", null);
                        java.io.File f = cn.aomcarfiled.data.RuntimeLog.exportReport(
                                a);
                        Toast.makeText(a,
                                f != null ? "已导出：" + f.getAbsolutePath()
                                        : "导出失败，稍后再试",
                                Toast.LENGTH_LONG).show();
                    }
                });
        View rReset = a.valueRow("一键恢复初始", "", Ui.WARN,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Sheet.show(a, "一键恢复初始",
                                "将清空全部设置并恢复默认布局，不可找回",
                                new Sheet.Item("清空并重启桌面", Ui.WARN, new Runnable() {
                                    @Override
                                    public void run() {
                                        Prefs.factoryReset(a);
                                        AppDisplay.apply(a);
                                        Ui.applyTheme(a);
                                        a.recreate();
                                    }
                                }),
                                new Sheet.Item("取消", Ui.TEXT, null));
                    }
                });
        // UI101：维护与重置收进一张卡（一键恢复初始保留 WARN 红字）。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "维护与重置", rClear, rExport, rReset);

    }

public static void populateAbout(SettingsActivity a, LinearLayout list) {
        list.addView(a.aboutCard());
    }

public static void populateDesktopLayouts(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        int w = PresetPicker.guessContentWidth(a);
        if ("left".equals(Prefs.dockSide(a)) || "right".equals(Prefs.dockSide(a))) {
            // 厚度从 DockMetrics 取（全站唯一一份）：Dock 栏改尺寸后预览会跟着错位
            w -= Ui.dp(a, DockMetrics.thickDp(Prefs.dockGear(a)));
        }
        int ph = PresetPicker.guessContentHeight(a);
        if ("bottom".equals(Prefs.dockSide(a))) {
            // m148：竖屏布局 Dock 贴底，布局预览高度扣掉栏厚（与真机一致）。
            ph -= Ui.dp(a, DockMetrics.thickDp(Prefs.dockGear(a)));
        }
        list.addView(PresetPicker.inline(a, Prefs.widgets(a).size(), w,
                ph, new PresetPicker.OnPick() {
                    @Override
                    public void onPick(String presetId) {
                        // 选择与桌面弹窗共用落盘，重建第三列以更新选中态。
                        rebuild.run();
                    }
                }));
    }

public static void populateDesktopGlobals(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        int fs = Prefs.fontScalePct(a);
        View rFont = a.valueRow("全局字号",
                "当前 " + fs + "%（80~200，桌面/设置/负一屏一起变）",
                0,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showFontScaleSheet(a, rebuild);
                    }
                });
        View rCorner = a.valueRow("圆角", Prefs.cornerRadiusDp(a) + "dp", 0, v -> {
            int[] radii = {0, 8, 12, 16, 20, 24, 28, 32, 40};
            Sheet.Item[] choices = new Sheet.Item[radii.length];
            for (int i = 0; i < radii.length; i++) {
                final int radius = radii[i];
                choices[i] = new Sheet.Item((Prefs.cornerRadiusDp(a) == radius ? "✓ " : "")
                        + (radius == 0 ? "0dp · 直角" : radius + "dp"), Ui.TEXT, () -> {
                    Prefs.setCornerRadiusDp(a, radius);
                    Ui.applyTheme(a); rebuild.run();
                });
            }
            Sheet.show(a, "圆角", "桌面组件、地图位、Dock及负一屏音乐卡；默认20dp", choices);
        });
        // UI101：字号/圆角同属全局外观，收进一张卡。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "全局外观", rFont, rCorner);

        // m213：组件透明度从「组件设置 → 组件透明」二级整体移来全局设置——
        // 它调的是所有组件的底色，与字号/圆角/主题色同属全局外观，不该藏在组件设置里。
        // m214：按用户要求把透明度挪到主题色上面（全局外观 → 透明度 → 主题色）。
        a.section(a, list, "组件透明度");
        populateWidgetOpacity(a, list, rebuild);

        // UI106：主题色从独立二级挪到全局设置页尾——强调色本就是全局外观。
        a.section(a, list, "主题色");
        addThemeColorGrid(a, list, rebuild);
    }

public static void populateLyricSettings(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        // m111：播放特效总开关。放「音乐设置」首组，和歌词分开 —— 它是音乐卡
        // 的装饰开关，不属于歌词排版。
        View rFx = a.switchRow("播放特效（卡内粒子）",
                "",
                Prefs.mediaFxEnabled(a), true, v -> {
                    Prefs.setMediaFxEnabled(a, !Prefs.mediaFxEnabled(a));
                    rebuild.run();
                });
        // m217：亮度档位，值行+离散档位（车机触控不易误触），默认「明亮」。
        View rFxLevel = a.valueRow("粒子亮度",
                cn.aomcarfiled.data.MusicFxPolicy.levelLabel(Prefs.mediaFxLevel(a)), 0, v -> {
            int[] levels = {cn.aomcarfiled.data.MusicFxPolicy.LEVEL_SOFT,
                    cn.aomcarfiled.data.MusicFxPolicy.LEVEL_NORMAL,
                    cn.aomcarfiled.data.MusicFxPolicy.LEVEL_BRIGHT,
                    cn.aomcarfiled.data.MusicFxPolicy.LEVEL_VIVID};
            Sheet.Item[] choices = new Sheet.Item[levels.length];
            for (int i = 0; i < levels.length; i++) {
                final int lv = levels[i];
                String label = cn.aomcarfiled.data.MusicFxPolicy.levelLabel(lv);
                choices[i] = new Sheet.Item((Prefs.mediaFxLevel(a) == lv ? "✓ " : "") + label,
                        Ui.TEXT, () -> { Prefs.setMediaFxLevel(a, lv); rebuild.run(); });
            }
            Sheet.show(a, "粒子亮度", "卡内光点明暗；默认明亮", choices);
        });
        // m560：律动样式切换（漂飞粒子 / 六芒星）——对标乐酷 visualizer，两样式都零权限零分配。
        View rFxStyle = a.valueRow("律动样式",
                cn.aomcarfiled.data.Prefs.musicFxStyle(a) == 1 ? "六芒星" : "漂飞粒子", 0, v -> {
            Sheet.Item[] styles = {
                    new Sheet.Item((Prefs.musicFxStyle(a) == 0 ? "✓ " : "") + "漂飞粒子",
                            Ui.TEXT, () -> { Prefs.setMusicFxStyle(a, 0); rebuild.run(); }),
                    new Sheet.Item((Prefs.musicFxStyle(a) == 1 ? "✓ " : "") + "六芒星",
                            Ui.TEXT, () -> { Prefs.setMusicFxStyle(a, 1); rebuild.run(); })};
            Sheet.show(a, "律动样式", "漂飞粒子=原样；六芒星=对标乐酷，内六边形随音乐伸缩", styles);
        });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "播放特效", rFx, rFxLevel, rFxStyle);

        // m560：自定义歌词目录（对标乐酷 lrc_file_path）。用预设目录而非任意文本输入——
        // 车机触控输入长路径既难又易错，预置常见目录 + 文件管理移入即可覆盖主场景，
        // 零新组件、零权限。命中规则见 LocalLrcScanner.findAnyWithDir。
        String curDir = cn.aomcarfiled.data.Prefs.lyricDir(a);
        String extRoot = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
        final String preset1 = extRoot + "/Download/Lyrics";
        final String preset2 = extRoot + "/Lyrics";
        String dirLabel = curDir.length() == 0 ? "未设置（自动扫描播放器缓存）" : curDir;
        View rLyricDir = a.valueRow("歌词目录", dirLabel, 0, v -> {
            Sheet.Item[] opts = {
                    new Sheet.Item("自动扫描（默认）", Ui.TEXT, () -> {
                        Prefs.setLyricDir(a, ""); rebuild.run(); }),
                    new Sheet.Item("Download/Lyrics", Ui.TEXT, () -> {
                        Prefs.setLyricDir(a, preset1); rebuild.run(); }),
                    new Sheet.Item("Lyrics（存储根）", Ui.TEXT, () -> {
                        Prefs.setLyricDir(a, preset2); rebuild.run(); })};
            Sheet.show(a, "歌词目录", "把 歌名.lrc 或 歌名-歌手.lrc 放进该目录即优先读取", opts);
        });
        cn.aomcarfiled.ui.SettingsGroup.group(list, "本地歌词", rLyricDir);
        // m140：歌词颜色不再收进弹层——全档位（基础 3 + 主题预设 10 + 去重自定义 3）
        // 由 lyricColorOptions 单一名册供给，展开成本页底部网格 addLyricColorGrid
        // （调用见方法尾部），版式与主题色网格同款；原「歌词颜色」valueRow + Sheet 退场。
        View rSize = a.valueRow("歌词字号", Prefs.lyricSizeSp(a) + "sp", 0, v -> {
            int[] sizes = {16, 18, 20, 22};
            Sheet.Item[] choices = new Sheet.Item[sizes.length];
            for (int i = 0; i < sizes.length; i++) {
                final int size = sizes[i];
                choices[i] = new Sheet.Item((Prefs.lyricSizeSp(a) == size ? "✓ " : "") + size + "sp", Ui.TEXT, () -> {
                    Prefs.setLyricSizeSp(a, size); rebuild.run();
                });
            }
            Sheet.show(a, "歌词字号", "桌面和负一屏共用", choices);
        });
        View rAlign = a.valueRow("歌词对齐", Prefs.lyricAlign(a) == 1 ? "左对齐" : "居中", 0, v -> {
            Sheet.Item[] choices = new Sheet.Item[2];
            for (int i = 0; i < 2; i++) {
                final int align = i;
                choices[i] = new Sheet.Item((Prefs.lyricAlign(a) == i ? "✓ " : "")
                        + (i == 1 ? "左对齐" : "居中"), Ui.TEXT, () -> {
                    Prefs.setLyricAlign(a, align); rebuild.run();
                });
            }
            Sheet.show(a, "歌词对齐", "桌面和负一屏共用", choices);
        });
        View rOffset = a.valueRow("歌词对时", lyricOffsetLabel(a), 0, v -> showLyricOffsetSheet(a, rebuild));
        // UI101：歌词设置收进一张卡（m140 起颜色独立成网格置底，卡内留字号/对齐/对时）。
        cn.aomcarfiled.ui.SettingsGroup.group(list, "歌词", rSize, rAlign, rOffset);
        // m140：歌词颜色展开置底——用户「整理合并歌词颜色选项，并展开在外部，
        // 选项置底优化排版」。不点开弹层，16 档平铺页尾一屏可扫。
        a.section(a, list, "歌词颜色");
        addLyricColorGrid(a, list, rebuild);
    }

public static void populateWidgetOpacity(final android.app.Activity a, LinearLayout list, final Runnable rebuild) {
        /*
         * m307（用户「不提示；组件增加一个日夜滑条」）：
         *
         * 版面 = 一行「日间 x% / 夜间 y%」+ 一条透明度滑条 + 日间/夜间两个按钮
         *        （+ 一套快捷档位）。
         *
         * m334（用户「组件透明度同时显示日间和夜间透明度值，同时调整2根滑条的
         * 逻辑」→ 确认「切换改用两个按钮」+「合并成一行显示」）：
         *
         * ① **两个值同时显示**。原来标题只写"当前在调的那一档 + 它自己"，用户
         *    看不见另一档是多少，也就无法判断两档差多少。现在一行写全，正在调的
         *    那一档用主题色 + 加粗标出。
         *
         * ② **日夜切换由滑条改成分段按钮**。原来那根滑条 max=1、左日右夜，位置连续、
         *    要拖准半边 —— 车机上很容易拖过头变成"改错了档"却看不出来。两个按钮
         *    点哪档就是哪档，没有中间态。
         *
         * 数据仍日/夜分开存（widget_alpha / widget_alpha_night），互不覆盖。
         */
        final TextView value = new TextView(a);
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(a, 18));
        value.setTextColor(Ui.TEXT);
        value.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 8));
        list.addView(value);

        final SeekBar slider = new SeekBar(a);
        slider.setMax(100);
        slider.setKeyProgressIncrement(1);
        slider.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        slider.setThumbTintList(ColorStateList.valueOf(Ui.ACCENT));
        list.addView(slider, new LinearLayout.LayoutParams(-1, Ui.dp(a, 48)));

        /*
         * 当前编辑档位用数组持着：两条滑条彼此依赖（换档要改透明度滑条的值与标题，
         * 改透明度要知道往哪一档写），局部 final 变量装不住这种互相读写。
         * 只有两个元素、生命周期就是本次 populate，不值得为此建一个类。
         */
        final boolean[] editingNight = { cn.aomcarfiled.data.NightMode.isNight(a) };

        /*
         * m334：日间 / 夜间 两个分段按钮，取代原来 max=1 的日夜滑条。
         *
         * 这里先只把按钮"造出来 + 摆好"，监听器留到 syncViews 声明之后再挂 ——
         * 按钮回调要调 syncViews，而 syncViews 要改按钮外观，Java 不允许
         * 局部变量前向引用。
         *
         * 高度 44dp 略小于快捷档位按钮的 48dp：前者是"选档"、后者是"选值"，
         * 尺寸上差一档，不至于被看成一排。
         */
        final LinearLayout segRow = new LinearLayout(a);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 44));
        segLp.bottomMargin = Ui.dp(a, 8);
        list.addView(segRow, segLp);

        final TextView segDay = new TextView(a);
        final TextView segNight = new TextView(a);
        for (int i = 0; i < 2; i++) {
            final TextView seg = i == 0 ? segDay : segNight;
            seg.setText(i == 1 ? "夜间" : "日间");
            seg.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(a, 13));
            seg.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i == 1) lp.setMargins(Ui.dp(a, 4), 0, 0, 0);
            else lp.setMargins(0, 0, Ui.dp(a, 4), 0);
            segRow.addView(seg, lp);
        }

        /*
         * 把所有「跟当前档位有关」的显示同步一遍：整行值、滑条位置、两个按钮的选中态。
         *
         * m334：标题同时写日间与夜间两个值，正在调的那一档用主题色 + 加粗。
         * 用 SpannableString 而不是三个 TextView 拼：整行交给系统排版，车机窄屏上
         * 不会把「夜间」和它的百分比拆到两行。
         */
        final Runnable syncViews = new Runnable() {
            @Override public void run() {
                int day = cn.aomcarfiled.data.Prefs.widgetAlphaDay(a);
                int night = cn.aomcarfiled.data.WidgetAlpha.nightDisplay(day,
                        cn.aomcarfiled.data.Prefs.widgetAlphaNight(a));
                final boolean nightEditing = editingNight[0];
                final int v = nightEditing ? night : day;

                String dayPart = "日间 " + day + "%";
                String nightPart = "夜间 " + night + "%";
                String full = "组件透明度 · " + dayPart + " / " + nightPart;
                android.text.SpannableString line = new android.text.SpannableString(full);
                String active = nightEditing ? nightPart : dayPart;
                int s0 = full.indexOf(active);
                if (s0 >= 0) {
                    line.setSpan(new android.text.style.ForegroundColorSpan(Ui.ACCENT),
                            s0, s0 + active.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    line.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                            s0, s0 + active.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                value.setText(line);

                slider.setProgress(v);
                slider.setContentDescription(
                        (nightEditing ? "夜间" : "日间") + "组件透明 " + v + "%");

                /*
                 * 分段按钮三态：选中 = 主题色底 + 自动前景色（m331 的 onAccent），
                 * 未选 = 卡底 + 次要文字色。选中态和播放键用同一套前景色口径，
                 * 选择琥珀黄/纯白这些浅色主题时不会出现白底白字。
                 */
                segDay.setTextColor(nightEditing ? Ui.TEXT_DIM : Ui.onAccent());
                segDay.setBackground(Ui.rounded(
                        nightEditing ? Ui.alpha(Ui.CARD, 1f) : Ui.ACCENT, Ui.dp(a, 10)));
                segDay.setContentDescription(nightEditing ? "切到日间编辑" : "正在编辑日间");
                segNight.setTextColor(nightEditing ? Ui.onAccent() : Ui.TEXT_DIM);
                segNight.setBackground(Ui.rounded(
                        nightEditing ? Ui.ACCENT : Ui.alpha(Ui.CARD, 1f), Ui.dp(a, 10)));
                segNight.setContentDescription(nightEditing ? "正在编辑夜间" : "切到夜间编辑");
            }
        };
        syncViews.run();

        /*
         * 换档只切「正在编辑哪一档」，不写任何透明度值 —— 换档本身不该改数据。
         * 挂监听器必须放在 syncViews 之后：回调里要用它。
         */
        segDay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (editingNight[0]) { editingNight[0] = false; syncViews.run(); }
            }
        });
        segNight.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!editingNight[0]) { editingNight[0] = true; syncViews.run(); }
            }
        });

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText("组件透明度 · " + (editingNight[0] ? "夜间" : "日间") + " · " + progress + "%");
                bar.setContentDescription((editingNight[0] ? "夜间" : "日间") + "组件透明 " + progress + "%");
                // 触屏拖动等抬手落盘；按键和无障碍调整没有抬手回调。
                if (fromUser && !tracking) write(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { tracking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                tracking = false;
                write(bar.getProgress());
                rebuild.run();
            }
            private void write(int percent) {
                if (editingNight[0]) cn.aomcarfiled.data.Prefs.setWidgetAlphaNight(a, percent);
                else cn.aomcarfiled.data.Prefs.setWidgetAlpha(a, percent);
            }
        });

        LinearLayout quick = null;
        for (int i = 0; i < 10; i++) {
            final int percent = (i + 1) * 10;
            // 分成两行，避免车机第三列按钮过窄而难以触摸。
            if (i % 6 == 0) {
                quick = new LinearLayout(a);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                rowLp.bottomMargin = Ui.dp(a, 8);
                list.addView(quick, rowLp);
            }
            TextView button = new TextView(a);
            button.setText(percent + "%");
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(a, 12));
            button.setTextColor(Ui.TEXT);
            button.setGravity(Gravity.CENTER);
            button.setBackground(Ui.roundedStroke(Ui.CARD, Ui.dpf(a, 10), Ui.EDGE, Ui.dp(a, 1)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1);
            lp.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
            quick.addView(button, lp);
            button.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (editingNight[0]) cn.aomcarfiled.data.Prefs.setWidgetAlphaNight(a, percent);
                    else cn.aomcarfiled.data.Prefs.setWidgetAlpha(a, percent);
                    rebuild.run();
                }
            });
        }
    }

public static void addThemeColorGrid(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        // 3ce：自定义色清单统一在 Ui 共享（主题面板与歌词面板同源）；与预设
        // THEME_ACCENTS 逐值重合的档位交由 ACCENT_UNIQUE_IDX 剔除，不再摆两处重复色。
        // UI99：预设 + 自定义 3 档合成一个连续网格（2026-11-12 起预设 10 档 → 共 13 档，
        // 末行单列由下方 spacer 补齐），不必再滚一屏去找自定义色。
        final int presetCount = Ui.THEME_NAMES.length - 1;
        final int[] unique = Ui.ACCENT_UNIQUE_IDX;
        final int count = presetCount + unique.length;
        int current = Prefs.themeAccent(a);
        int customHex = Prefs.themeAccentHex(a);
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                rowLp.bottomMargin = Ui.dp(a, 10);
                list.addView(row, rowLp);
            }
            final boolean custom = i >= presetCount;
            final int index = custom ? i - presetCount : i;
            final int color = custom ? Ui.ACCENT_COLORS[unique[index]] : Ui.THEME_ACCENTS[index][0];
            boolean selected = custom ? current == Ui.CUSTOM_THEME_IDX && customHex == (color & 0x00FFFFFF)
                    : current == index;
            LinearLayout option = new LinearLayout(a);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            option.setMinimumHeight(Ui.dp(a, 52));
            GradientDrawable plate = Ui.rounded(selected ? Ui.CARD_HI : Ui.CARD,
                    Ui.dpf(a, 12));
            plate.setStroke(Ui.dp(a, selected ? 2 : 1), Ui.EDGE);
            option.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.10f)),
                    plate, Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 12))));
            View swatch = new View(a);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(color);
            swatch.setBackground(dot);
            option.addView(swatch, new LinearLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20)));
            TextView label = new TextView(a);
            label.setText(custom ? Ui.ACCENT_NAMES[unique[index]] : Ui.THEME_NAMES[index]);
            label.setTextColor(selected ? Ui.ACCENT : Ui.TEXT);
            Ui.textSize(label, 13);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0, -2, 1f);
            labelLp.leftMargin = Ui.dp(a, 10);
            option.addView(label, labelLp);
            option.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (custom) Prefs.setThemeAccentHex(a, color & 0x00FFFFFF);
                    Prefs.setThemeAccent(a, custom ? Ui.CUSTOM_THEME_IDX : index);
                    Ui.applyTheme(a);
                    rebuild.run();
                }
            });
            LinearLayout.LayoutParams optionLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i % 2 == 1) optionLp.leftMargin = Ui.dp(a, 10);
            row.addView(option, optionLp);
        }
        if (count % 2 != 0 && row != null) {
            LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);
            spacerLp.leftMargin = Ui.dp(a, 10);
            row.addView(new View(a), spacerLp);
        }
    }

    /*
     * m261：showGardenDockCountSheet 已删。
     *
     * 格数统一成一个真值后，负一屏没有自己的数量面板了——它的格数就是
     * 「底栏应用格子数量」那一行（DockMenu.showBottomCountSheet）。留着这个面板
     * 就是第二条写入口，两处上限还不同（旧 1–4 vs 现 1–5），迟早再对不上。
     */

public static void showTimeAppCountSheet(SettingsActivity a, Runnable rebuild) {
        int cur = TimeApps.count(a);
        Sheet.Item[] items = new Sheet.Item[4];
        for (int i = 1; i <= 4; i++) {
            final int n = i;
            items[i - 1] = new Sheet.Item(n + " 格" + (n == cur ? "（当前）" : ""),
                    n == cur ? "" : "底端应用格子行", Ui.TEXT, new Runnable() {
                        @Override public void run() {
                            TimeApps.setCount(a, n);
                            rebuild.run();
                        }
                    });
        }
        Sheet.show(a, "应用格子数量", "时间卡底端的格子个数", items);
    }

    /** 车速补偿行的当前值文案（带正负号）。 */
    private static String speedOffsetLabel(int offset) {
        return (offset >= 0 ? "+" : "") + offset + " km/h";
    }

    /**
     * 速度补偿：点值行弹出离散档位，一点即中，避免滑条拖过头。
     *
     * m294 用户「车速补偿：0，+1，+2，+3，+4，+5，+6，+7，+8，+9」。
     * 原来是 0/5/10 三档（5 的倍数），粒度太粗——车机 GPS 读数通常只偏高
     * 1~3 km/h，给 5 的倍数等于逼用户要么不修、要么修过头。现在改成 0~9
     * 逐 1 递增，覆盖实测常见的偏差范围。
     *
     * 上限从 10 收到 9：Prebs 侧的 clamp 也同步（见 Prefs.setGardenSpeedOffset），
     * 否则用户能存进 10 但菜单里选不出来，形成"值存在却无法表达"的死角。
     */
    private static void showSpeedOffsetSheet(final SettingsActivity a, final Runnable rebuild) {
        final int cur = Math.max(0, Math.min(9, Prefs.gardenSpeedOffset(a)));
        int[] choices = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};
        Sheet.Item[] items = new Sheet.Item[choices.length];
        for (int i = 0; i < choices.length; i++) {
            final int v = choices[i];
            String label = (v > 0 ? "+" : "") + v + " km/h" + (v == cur ? "（当前）" : "")
                    + (v == 0 ? " · 关闭补偿" : "");
            items[i] = new Sheet.Item(label, v == cur ? "" : "显示车速 = 测得值 + 该补偿",
                    v == cur ? Ui.ACCENT : Ui.TEXT, new Runnable() {
                        @Override public void run() {
                            Prefs.setGardenSpeedOffset(a, v);
                            rebuild.run();
                        }
                    });
        }
        Sheet.show(a, "速度补偿", "给测得车速加一个固定偏移；0 即不补偿", items);
    }

    /** 低速门槛：点值行弹出离散档位（0~60 每 5 一档），一点即中。 */
    private static void showSpeedMinSheet(final SettingsActivity a, final Runnable rebuild) {
        final int cur = Math.max(0, Math.min(60, Prefs.gardenSpeedMin(a)));
        int[] choices = {0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 60};
        Sheet.Item[] items = new Sheet.Item[choices.length];
        for (int i = 0; i < choices.length; i++) {
            final int v = choices[i];
            items[i] = new Sheet.Item(v + " km/h 以下隐藏" + (v == cur ? "（当前）" : ""),
                    v == cur ? "" : "低于该速度不显示车速数字",
                    v == cur ? Ui.ACCENT : Ui.TEXT, new Runnable() {
                        @Override public void run() {
                            Prefs.setGardenSpeedMin(a, v);
                            rebuild.run();
                        }
                    });
        }
        Sheet.show(a, "低速不显示门槛", "车速低于该值时隐藏车速数字；默认 20 km/h", items);
    }

/**
 * m335：大时间透明度行的当前值文案 —— 日/夜两个值同时写出来。
 *
 * 原来只有两种形态：「跟随昼夜（日 70% / 夜 40%）」或「独立覆盖 · 60%」。
 * 后者看不出这个 60% 套在日间还是夜间、另一档又是多少 —— 与组件透明度页
 * 同一个毛病，所以同样改成一行写全。
 */
private static String bigTimeAlphaLabel(SettingsActivity a) {
    int day = Prefs.bigTimeAlphaDay(a);
    int night = Prefs.bigTimeAlphaNight(a);
    return "日间 " + cn.aomcarfiled.data.BigTimeAlpha.display(day, false) + "%"
            + " / 夜间 " + cn.aomcarfiled.data.BigTimeAlpha.display(night, true) + "%";
}

/*
 * m335：大时间透明度面板 —— 与「组件透明度」同一套交互。
 *
 * 用户先确认了组件透明度的改法（两值同显 + 分段按钮），这次要求大时间也
 * "优化调整逻辑"，按同一口径重做，两处体验一致：
 *
 *   一行「日间 70% / 夜间 40%」，正在调的那档主题色加粗
 *   日间 / 夜间 两个分段按钮
 *   一条滑条（0~100）
 *   「恢复本档默认」只清当前那一档
 *
 * 为什么沿用 {@link cn.aomcarfiled.ui.Sheet} 而不开 AlertDialog：全站浮层
 * 都是 Sheet（自绘在 decor 上），它的遮罩色、圆角、边距、点外部关闭都由它统一管。
 * AlertDialog 会引入第二套弹窗外观，在车机上还多一层系统窗口。
 * Sheet 只支持固定 Item 列表，所以这里自己搭一套同款容器，样式参数直接对齐它
 * （CARD_HI 底 + 20dp 圆角 + EDGE 描边 + 20dp 内边距）。
 */
public static void showBigTimeAlphaSheet(final android.app.Activity a, final Runnable rebuild) {
    if (a == null || a.isFinishing()) return;
    final android.widget.FrameLayout decor =
            (android.widget.FrameLayout) a.findViewById(android.R.id.content);
    if (decor == null) return;

    // 与 Sheet.show 共用同一套清场逻辑（m234 的教训），避免两套浮层互相清不掉。
    cn.aomcarfiled.ui.Sheet.clearStale(a);

    final android.widget.FrameLayout overlay = new android.widget.FrameLayout(a);
    overlay.setTag(cn.aomcarfiled.ui.Sheet.TAG_OVERLAY);
    overlay.setBackgroundColor(0xB8000000);
    overlay.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
            decor.removeView(overlay);
            cn.aomcarfiled.ui.Sheet.clearIfCurrent(overlay);
            if (rebuild != null) rebuild.run();
        }
    });

    LinearLayout sheet = new LinearLayout(a);
    sheet.setOrientation(LinearLayout.VERTICAL);
    int pad = Ui.dp(a, 20);
    sheet.setPadding(pad, pad, pad, Ui.dp(a, 12));
    GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
    bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
    sheet.setBackground(bg);
    sheet.setClickable(true);   // 吃掉点击，避免穿透到遮罩

    TextView headTitle = new TextView(a);
    headTitle.setText("大时间透明度");
    Ui.textSize(headTitle, 18);
    headTitle.setTextColor(Ui.TEXT);
    headTitle.setTypeface(Ui.typeface(2));
    sheet.addView(headTitle);

    final boolean[] editingNight = { cn.aomcarfiled.data.NightMode.isNight(a) };

    final TextView title = new TextView(a);
    Ui.textSize(title, 15);
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
    tlp.topMargin = Ui.dp(a, 14);
    tlp.bottomMargin = Ui.dp(a, 10);
    sheet.addView(title, tlp);

    // 分段按钮
    LinearLayout segRow = new LinearLayout(a);
    segRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 44));
    segLp.bottomMargin = Ui.dp(a, 12);
    sheet.addView(segRow, segLp);

    final TextView segDay = new TextView(a);
    final TextView segNight = new TextView(a);
    for (int i = 0; i < 2; i++) {
        final TextView seg = i == 0 ? segDay : segNight;
        seg.setText(i == 1 ? "夜间" : "日间");
        Ui.textSize(seg, 13);
        seg.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        if (i == 1) lp.setMargins(Ui.dp(a, 4), 0, 0, 0);
        else lp.setMargins(0, 0, Ui.dp(a, 4), 0);
        segRow.addView(seg, lp);
    }

    final SeekBar slider = new SeekBar(a);
    slider.setMax(cn.aomcarfiled.data.BigTimeAlpha.MAX);
    slider.setKeyProgressIncrement(1);
    slider.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
    slider.setThumbTintList(ColorStateList.valueOf(Ui.ACCENT));
    sheet.addView(slider, new LinearLayout.LayoutParams(-1, Ui.dp(a, 48)));

    final Runnable[] syncRef = new Runnable[1];
    final Runnable syncViews = new Runnable() {
        @Override public void run() {
            int day = Prefs.bigTimeAlphaDay(a);
            int night = Prefs.bigTimeAlphaNight(a);
            final boolean nightEditing = editingNight[0];
            int dayShow = cn.aomcarfiled.data.BigTimeAlpha.display(day, false);
            int nightShow = cn.aomcarfiled.data.BigTimeAlpha.display(night, true);
            final int v = nightEditing ? nightShow : dayShow;

            title.setText(bigAlphaLine(dayShow, nightShow, nightEditing));
            slider.setProgress(v);
            slider.setContentDescription(
                    (nightEditing ? "夜间" : "日间") + "大时间透明 " + v + "%");

            segDay.setTextColor(nightEditing ? Ui.TEXT_DIM : Ui.onAccent());
            segDay.setBackground(Ui.rounded(
                    nightEditing ? Ui.alpha(Ui.CARD, 1f) : Ui.ACCENT, Ui.dp(a, 10)));
            segDay.setContentDescription(nightEditing ? "切到日间编辑" : "正在编辑日间");
            segNight.setTextColor(nightEditing ? Ui.onAccent() : Ui.TEXT_DIM);
            segNight.setBackground(Ui.rounded(
                    nightEditing ? Ui.ACCENT : Ui.alpha(Ui.CARD, 1f), Ui.dp(a, 10)));
            segNight.setContentDescription(nightEditing ? "正在编辑夜间" : "切到夜间编辑");
        }
    };
    syncRef[0] = syncViews;
    syncViews.run();

    // 监听器必须在 syncViews 之后挂：回调要用它（Java 不允许局部变量前向引用）。
    segDay.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
            if (editingNight[0]) { editingNight[0] = false; syncRef[0].run(); }
        }
    });
    segNight.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
            if (!editingNight[0]) { editingNight[0] = true; syncRef[0].run(); }
        }
    });

    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        private boolean tracking;
        @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            boolean nightEditing = editingNight[0];
            int dayShow = nightEditing ? cn.aomcarfiled.data.BigTimeAlpha.display(
                    Prefs.bigTimeAlphaDay(a), false) : progress;
            int nightShow = nightEditing ? progress : cn.aomcarfiled.data.BigTimeAlpha.display(
                    Prefs.bigTimeAlphaNight(a), true);
            title.setText(bigAlphaLine(dayShow, nightShow, nightEditing));
            bar.setContentDescription(
                    (nightEditing ? "夜间" : "日间") + "大时间透明 " + progress + "%");
            // 触屏拖动等抬手落盘（拖一次不写几百次 prefs）；按键/无障碍调整没有抬手回调，直接写。
            if (fromUser && !tracking) write(progress);
        }
        @Override public void onStartTrackingTouch(SeekBar bar) { tracking = true; }
        @Override public void onStopTrackingTouch(SeekBar bar) {
            tracking = false;
            write(bar.getProgress());
        }
        private void write(int percent) {
            if (editingNight[0]) Prefs.setBigTimeAlphaNight(a, percent);
            else Prefs.setBigTimeAlphaDay(a, percent);
            rebuild.run();
        }
    });

    // 只清当前那一档，另一档保持不动 —— 双档的意义就在这里。
    TextView reset = new TextView(a);
    reset.setText("恢复本档默认");
    Ui.textSize(reset, 13);
    reset.setTextColor(Ui.TEXT_DIM);
    reset.setGravity(Gravity.CENTER);
    reset.setBackground(Ui.roundedStroke(Ui.CARD, Ui.dpf(a, 10), Ui.EDGE, Ui.dp(a, 1)));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 44));
    rlp.topMargin = Ui.dp(a, 10);
    sheet.addView(reset, rlp);
    reset.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
            Prefs.clearBigTimeAlpha(a, editingNight[0]);
            rebuild.run();
            syncRef[0].run();
        }
    });

    TextView done = new TextView(a);
    done.setText("完成");
    Ui.textSize(done, 14);
    done.setTextColor(Ui.onAccent());
    done.setGravity(Gravity.CENTER);
    done.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(a, 10)));
    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 46));
    dlp.topMargin = Ui.dp(a, 12);
    sheet.addView(done, dlp);
    done.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
            decor.removeView(overlay);
            cn.aomcarfiled.ui.Sheet.clearIfCurrent(overlay);
            if (rebuild != null) rebuild.run();
        }
    });

    // 720px 高的车机上让面板垂直居中、两侧留白，与 Sheet 的落点一致。
    android.widget.FrameLayout.LayoutParams slp = new android.widget.FrameLayout.LayoutParams(
            Ui.dp(a, 420), -2);
    slp.gravity = Gravity.CENTER;
    overlay.addView(sheet, slp);
    decor.addView(overlay, new android.widget.FrameLayout.LayoutParams(-1, -1));
    cn.aomcarfiled.ui.Sheet.adopt(overlay);
}

/**
 * m335：面板标题「日间 x% / 夜间 y%」，正在调的那档用主题色加粗。
 *
 * 抽成纯函数只为让自检能直接断言"两个值都写出来了"，不必去解析 Spannable。
 */
private static CharSequence bigAlphaLine(int dayShow, int nightShow, boolean nightEditing) {
    String dayPart = "日间 " + dayShow + "%";
    String nightPart = "夜间 " + nightShow + "%";
    String full = dayPart + " / " + nightPart;
    android.text.SpannableString line = new android.text.SpannableString(full);
    String active = nightEditing ? nightPart : dayPart;
    int s0 = full.indexOf(active);
    if (s0 >= 0) {
        line.setSpan(new android.text.style.ForegroundColorSpan(Ui.ACCENT),
                s0, s0 + active.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                s0, s0 + active.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    return line;
}

public static void showClockStyleSheet(SettingsActivity a, final Runnable rebuild) {
        /*
         * m443（用户「时间卡样式改为缩略图，不用文字」）：设置页入口与长按菜单
         * 共用同一张缩略图面板，不各写一套 —— 本项目吃过"两处各写一份、结果
         * 方向相反"的亏（见 HomeActivity 描边故事的注释）。
         */
        cn.aomcarfiled.menu.ClockStyleThumbMenu.show(a, rebuild);
    }

public static void showTimeAssociationSheet(SettingsActivity a, Runnable rebuild) {
        Sheet.show(a, "关联时间应用", "单击时间卡片打开；默认关联桌面设置",
                new Sheet.Item("选择应用", Ui.TEXT, new Runnable() {
                    @Override public void run() {
                        Intent pick = new Intent(a, AppDrawerActivity.class);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK, true);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK_ASSOCIATION, true);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK_TITLE, "关联时间应用");
                        a.startActivityForResult(pick, SettingsActivity.REQ_TIME_APP);
                    }
                }), new Sheet.Item("恢复默认（桌面设置）", Ui.TEXT, new Runnable() {
                    @Override public void run() { Prefs.setTimePackage(a, ""); rebuild.run(); }
                }), new Sheet.Item("返回", Ui.TEXT, null));
    }

public static void showAssociationSheet(SettingsActivity a, boolean music, Runnable rebuild) {
        Sheet.show(a, music ? "关联音乐应用" : "关联地图应用", "选择已安装应用；取消关联后恢复自动选择",
                new Sheet.Item("选择应用", Ui.TEXT, new Runnable() {
                    @Override public void run() {
                        Intent pick = new Intent(a, AppDrawerActivity.class);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK, true);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK_ASSOCIATION, true);
                        pick.putExtra(AppDrawerActivity.EXTRA_PICK_TITLE, music ? "关联音乐应用" : "关联地图应用");
                        a.startActivityForResult(pick, music ? SettingsActivity.REQ_MUSIC_APP : SettingsActivity.REQ_MAP_APP);
                    }
                }),
                new Sheet.Item("取消关联", Ui.TEXT, new Runnable() {
                    @Override public void run() {
                        if (music) {
                            Prefs.setMusicPackage(a, "");
                            // m111：解除关联要立刻回到自动挑选，否则源锁定还停在旧包
                            MediaBridge.rebind(a);
                        } else {
                            Prefs.setMapPackage(a, "");
                        }
                        rebuild.run();
                    }
                }), new Sheet.Item("返回", Ui.TEXT, null));
    }

public static String associationLabel(SettingsActivity a, String pkg) {
        try {
            PackageManager pm = a.getPackageManager();
            String label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            return label + (pm.getLaunchIntentForPackage(pkg) == null ? " · 无法打开，请重新关联" : "");
        } catch (Exception ignored) { return pkg + " · 未安装，请重新关联"; }
    }

public static String lyricOffsetLabel(SettingsActivity a) {
        int ms = Prefs.lyricOffsetMs(a);
        return (ms >= 0 ? "+" : "") + (ms / 1000.0f) + "s";
    }

public static void showLyricOffsetSheet(SettingsActivity a, Runnable rebuild) {
        List<Sheet.Item> choices = new ArrayList<>();
        choices.add(new Sheet.Item("延后 0.05s", Ui.TEXT, () -> {
            Prefs.setLyricOffsetMs(a, Prefs.lyricOffsetMs(a) + 50);
            rebuild.run(); showLyricOffsetSheet(a, rebuild);
        }));
        choices.add(new Sheet.Item("提前 0.05s", Ui.TEXT, () -> {
            Prefs.setLyricOffsetMs(a, Prefs.lyricOffsetMs(a) - 50);
            rebuild.run(); showLyricOffsetSheet(a, rebuild);
        }));
        if (Prefs.lyricOffsetMs(a) != 0) choices.add(new Sheet.Item("对时归零", Ui.TEXT, () -> {
            Prefs.setLyricOffsetMs(a, 0); rebuild.run(); showLyricOffsetSheet(a, rebuild);
        }));
        choices.add(new Sheet.Item("完成", Ui.TEXT, null));
        Sheet.show(a, "歌词对时", "当前 " + lyricOffsetLabel(a) + " · 桌面和负一屏共用",
                choices.toArray(new Sheet.Item[0]));
    }

/** m144：精简档位的展示名与档位码（下标对齐）——16 档同系合并成 9 档。 */
// m740/m741：与 Ui.THEME_ACCENTS / THEME_NAMES 完全对齐（9 预设，单一名册，零重复色值）。
private static final String[] LYRIC_COLOR_LABELS = {
        "默认", "跟随主题",
        "极光蓝", "翡翠青", "落日橙", "绯红",
        "丁香紫", "琥珀金", "青碧", "石板灰", "玫瑰粉",
};
private static final int[] LYRIC_COLOR_CODES = {
        0, 1,
        10, 11, 12, 13, 14, 15, 16, 17, 18,
};

/** m144：歌词颜色档位单一名册——展开网格与当前值文案共用。
 *  用户「减少歌词可选颜色，删除使用人数少的颜色，合并同系颜色」：16 → 9。
 *  同系归并——白系（白色并入主题白）、蓝系（靛蓝并入蓝）、绿青系（蓝绿/信号绿
 *  并入绿）、黄橙金系（琥珀/暗金分别并入暖黄/深橙）、紫粉系（紫并入藕粉）。
 *  被裁 7 档（靛蓝 14/蓝绿 15/紫 16/琥珀 17/白色 19/信号绿 20/暗金 22）的
 *  渲染映射仍在 Ui.lyricColor——已存这些值的老用户颜色不变，只是不再提供选项。 */
public static int lyricColorCount() {
        return LYRIC_COLOR_CODES.length;
    }

/** m144：把精简档位填进调用方预分配的三个数组（labels/codes/swatches 下标对齐）。
 *  swatch 直接取 Ui.lyricColor(code)——与实际歌词渲染色同源；主题白例外染
 *  Sheet 友好的纯白（实际渲染吃主题文字色，m27 口径）。 */
public static void lyricColorOptions(String[] labels, int[] codes, int[] swatches) {
        for (int i = 0; i < LYRIC_COLOR_CODES.length; i++) {
            labels[i] = LYRIC_COLOR_LABELS[i];
            codes[i] = LYRIC_COLOR_CODES[i];
            /*
             * m643（用户「歌词颜色主题白改为默认，白天黑色颜色白色」）：
             * 0 档原来在这块表里被特判成纯白（0xFFFFFFFF），标签又叫「主题白」，
             * 于是设置页看起来就是「歌词是白字」—— 而实际渲染早就是
             * LyricInkPolicy.onCard：日间 #2A2A2A 深墨、夜间 #F0F0F0 近白。
             *
             * 两处一起改：标签改「默认」，色块不再特判，直接与实际渲染色同源。
             * Ui.lyricColor(code, true) 对 1/2/≥10 档与单参版返回值一致，
             * 只有 0 档走 onCard 的昼夜分支 —— 这正是要的。
             */
            swatches[i] = Ui.lyricColor(LYRIC_COLOR_CODES[i], true);
        }
    }

/**
 * m140：歌词颜色网格——选项直接展开在音乐设置页底，不再收进弹层
 * （用户「整理合并歌词颜色选项，并展开在外部，选项置底优化排版」）。
 * 版式与主题色网格（addThemeColorGrid）同款：2 列、色点 + 染色文字
 * （m27 口径不变：选项文字即实际渲染色，主题白染纯白，实际渲染吃主题
 * 文字色见 Ui.lyricColor），当前档 CARD_HI 高亮 + 2px 描边。
 */
public static void addLyricColorGrid(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        final int count = lyricColorCount();
        String[] labels = new String[count];
        int[] codes = new int[count];
        int[] swatches = new int[count];
        lyricColorOptions(labels, codes, swatches);
        final int current = Prefs.lyricColor(a);
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                rowLp.bottomMargin = Ui.dp(a, 10);
                list.addView(row, rowLp);
            }
            final int code = codes[i];
            final boolean selected = code == current;
            LinearLayout option = new LinearLayout(a);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            option.setMinimumHeight(Ui.dp(a, 52));
            GradientDrawable plate = Ui.rounded(selected ? Ui.CARD_HI : Ui.CARD,
                    Ui.dpf(a, 12));
            plate.setStroke(Ui.dp(a, selected ? 2 : 1), Ui.EDGE);
            option.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.10f)),
                    plate, Ui.rounded(0xFFFFFFFF, Ui.dpf(a, 12))));
            View swatch = new View(a);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(swatches[i]);
            swatch.setBackground(dot);
            option.addView(swatch, new LinearLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20)));
            TextView label = new TextView(a);
            label.setText(labels[i]);
            // 日间浅底上过亮的档位文字（主题白/暖黄/白色/琥珀…）翻深墨，夜间原样；
            // 色点不翻——它本就是色样（m114 ensureDayInk 同款判据，抽成 Ui.dayInk）。
            label.setTextColor(Ui.nightPalette()
                    ? swatches[i] : Ui.dayInk(swatches[i]));
            Ui.textSize(label, 13);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0, -2, 1f);
            labelLp.leftMargin = Ui.dp(a, 10);
            option.addView(label, labelLp);
            option.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.setLyricColor(a, code);
                    rebuild.run();
                }
            });
            LinearLayout.LayoutParams optionLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i % 2 == 1) optionLp.leftMargin = Ui.dp(a, 10);
            row.addView(option, optionLp);
        }
        if (count % 2 != 0 && row != null) {
            LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);
            spacerLp.leftMargin = Ui.dp(a, 10);
            row.addView(new View(a), spacerLp);
        }
    }

public static void showWallpaperSheet(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        List<Sheet.Item> its = new ArrayList<>();
        its.add(new Sheet.Item("关闭", "回到深色底", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                Prefs.setWallMode(a, 0);
                rebuild.run();
            }
        }));
        its.add(new Sheet.Item("纯色底", "低饱和深色，和卡片同族", Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                Prefs.setWallMode(a, 1);
                Prefs.setWallColor(a, 0xFF11151F);
                rebuild.run();
            }
        }));
        its.add(new Sheet.Item("选一张照片…", "从图库里挑；按屏幕尺寸采样存本地", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                // m199：原来只发 ACTION_GET_CONTENT，车机没图库选择器时只弹 Toast。
                // 统一走 ImagePicker，系统那两级都起不来就落应用内选择器。
                ImagePicker.pickImage(a, SettingsActivity.REQ_PHOTO);
            }
        }));
        Sheet.show(a, "壁纸", "负一屏继续用系统壁纸；这里管桌面背景",
                its.toArray(new Sheet.Item[0]));
    }

public static void showFontScaleSheet(SettingsActivity a, Runnable rebuild) {
        int cur = Prefs.fontScalePct(a);
        int[] opts = {80, 100, 120, 140, 160, 180, 200};
        List<Sheet.Item> its = new ArrayList<>();
        for (final int o : opts) {
            its.add(new Sheet.Item(o + "%",
                    o == 100 ? "调版基准，感觉字不对就回这档" : null,
                    o == cur ? Ui.ACCENT : Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    Prefs.setFontScalePct(a, o);
                    rebuild.run();
                    showFontScaleSheet(a, rebuild);
                }
            }));
        }
        its.add(new Sheet.Item("完成", Ui.TEXT, null));
        Sheet.show(a, "全局字号",
                cur + "% · 信息栏高度会跟着抬，200% 下不裁字",
                its.toArray(new Sheet.Item[0]));
    }

public static void toggleStayOn(SettingsActivity a, Runnable rebuild) {
        Prefs.setStayOn(a, !Prefs.stayOn(a));
        AppDisplay.apply(a);
        rebuild.run();
    }

public static void clearAppCache(SettingsActivity a, Runnable rebuild) {
        if (clearingCache) return;
        clearingCache = true;
        rebuild.run();
        cn.aomcarfiled.data.AppCacheCleaner.clear(a, new cn.aomcarfiled.data.AppCacheCleaner.Callback() {
            @Override public void onDone(cn.aomcarfiled.data.AppCacheCleaner.Result result) {
                clearingCache = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                String message = "已清理 " + result.count + " 个文件，" + (result.bytes / 1024) + " KB";
                if (result.failures > 0) message += "；" + result.failures + " 项暂未清理";
                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                rebuild.run();
            }
        });
    }

public static void showCitySheet(SettingsActivity a, Runnable rebuild) {
        final String cur = Prefs.weatherCityName(a);
        final boolean auto = Prefs.weatherAutoLocate(a);
        final int n = Math.min(18, Cities.COMMON.length);
        // m202：多一项「自动定位」放在最前。用户在别处手动选过城市后自动定位会自己
        // 关掉，想恢复必须有个入口——这一项就是那个入口，且放在第一屏最显眼处。
        Sheet.Item[] items = new Sheet.Item[n + 2];
        items[0] = new Sheet.Item("自动定位",
                auto ? "已开启 · 天气城市随车走" : "跟随当前位置决定城市",
                auto ? Ui.ACCENT : Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                applyAutoLocate(a, rebuild);
            }
        });
        for (int i = 0; i < n; i++) {
            final Cities.City c = Cities.COMMON[i];
            boolean on = !auto && c.name.equals(cur);
            items[i + 1] = new Sheet.Item(c.name, on ? "当前使用" : null,
                    on ? Ui.ACCENT : Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    applyCity(a, c, rebuild);
                }
            });
        }
        items[n + 1] = new Sheet.Item("手动输入城市", "没有你的城市？填城市或区县名", Ui.ACCENT,
                new Runnable() {
            @Override
            public void run() {
                inputCity(a, rebuild);
            }
        });
        Sheet.show(a, "天气城市",
                auto ? "自动定位已开启：天气城市随车走，想固定就选一个城市"
                        : "天气组件与负一屏天气页共用这一个选择", items);
    }

public static void applyCity(SettingsActivity a, Cities.City c, Runnable rebuild) {
        Prefs.setWeatherCity(a, c.name, c.lat, c.lon);
        // m202：手动选城市 = 用户明确表态"就是这个城市"，必须关掉自动定位。
        // 否则下一轮定位会把它改回当前位置，用户会觉得自己的选择没生效。
        // 想恢复自动定位，回到城市选择 Sheet 点「自动定位」那一项即可。
        Prefs.setWeatherAutoLocate(a, false);
        a.toast("天气城市已设为 " + c.name);
        rebuild.run();
        // 桌面组件与负一屏不靠这条通知：它们各自心跳里比对经纬度，变了就重取
    }

    /**
     * 切回自动定位（m202）。
     *
     * 只改开关、不立刻定位：定位要等 GNSS 收敛，让用户点一下就成功是不可能的。
     * 清掉节流时间戳，然后发一次定位；定位真正落定后再 rebuild 一次，否则这一行
     * 会拿着重建时的旧城市名（实测出现过"自动定位 · 上海"而实际已定位到金华）。
     */
    public static void applyAutoLocate(final SettingsActivity a, final Runnable rebuild) {
        Prefs.setWeatherAutoLocate(a, true);
        Prefs.setWeatherLocateAt(a, -1L);
        a.toast("已开启自动定位，天气城市随车走");
        rebuild.run();
        // 落定回调里再重建一次：拿到位置就显示新城市，超时就保持原样（不误导）。
        cn.aomcarfiled.data.CityLocator.ensure(a, new Runnable() {
            @Override
            public void run() {
                rebuild.run();
            }
        });
    }

public static void inputCity(SettingsActivity a, Runnable rebuild) {
        InputSheet.show(a, "天气城市", "例如：杭州，或义乌", Prefs.weatherCityName(a),
                new InputSheet.Callback() {
                    @Override
                    public void onDone(String text) {
                        final String q = text == null ? "" : text.trim();
                        if (q.length() == 0) return;
                        // 内置表能直接命中就别发网络请求
                        Cities.City builtin = Cities.find(q);
                        if (builtin != null) {
                            applyCity(a, builtin, rebuild);
                            return;
                        }
                        Toast.makeText(a, "正在查「" + q + "」…",
                                Toast.LENGTH_SHORT).show();
                        Cities.resolve(q, new Cities.Callback() {
                            @Override
                            public void onResult(Cities.City city) {
                                if (city == null) {
                                    Toast.makeText(a,
                                            "没查到这个城市，换个写法试试（如「义乌市」）",
                                            Toast.LENGTH_LONG).show();
                                    return;
                                }
                                applyCity(a, city, rebuild);
                            }
                        });
                    }
                });
    }

public static String navText(Object s) { return ""; }

public static View weatherRow(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        final String city = Prefs.weatherCityName(a);
        final boolean auto = Prefs.weatherAutoLocate(a);
        // m202：自动定位时把「城市由定位决定」说清楚，否则用户看到城市名会以为
        // 是手动选的。定位还没出结果（城市名为空）时给「自动定位中…」。
        final String value;
        final int color;
        if (auto) {
            value = city.length() > 0 ? "自动定位 · " + city : "自动定位中…";
            color = Ui.ACCENT_2;
        } else {
            value = city.length() > 0 ? city : "未设置 · 去选择";
            color = city.length() > 0 ? 0 : Ui.WARN;
        }
        return a.valueRow("天气城市", value, color,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showCitySheet(a, rebuild);
                    }
                });
    }

public static View hotspotRow(SettingsActivity a, Runnable rebuild) {
        final boolean on = apState(a) == 12 || apState(a) == 13;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            return a.valueRow("热点", on ? "已开启 · 前往系统设置关闭" : "前往系统热点设置", 0,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { openTetherPage(a); }
                    });
        }
        final android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                a.getSystemService(Context.WIFI_SERVICE);
        return a.switchRow("热点",
                wm == null ? "这台设备没有热点"
                        : on ? "已开启（点开关关闭）" : "已关闭（点开关开启）",
                on, wm != null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (wm == null) return;
                        try {
                            java.lang.reflect.Method m = wm.getClass().getMethod(
                                    "setWifiApEnabled", android.net.wifi.WifiConfiguration.class, boolean.class);
                            if (!(Boolean) m.invoke(wm, new android.net.wifi.WifiConfiguration(), !on)) {
                                openTetherPage(a);
                            }
                        } catch (Throwable t) {
                            openTetherPage(a);
                        }
                        rebuild.run();
                    }
                });
    }

public static int apState(SettingsActivity a) {
        try {
            return android.provider.Settings.Global.getInt(a.getContentResolver(), "wifi_ap_state", -1);
        } catch (Throwable t) {
            return -1;
        }
    }

public static void openTetherPage(SettingsActivity a) {
        try {
            a.startActivity(new Intent().setClassName("com.android.settings",
                    "com.android.settings.TetherSettings")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            a.openSafe(android.provider.Settings.ACTION_WIRELESS_SETTINGS);
        }
    }

    /** m31：关联应用选择回传（REQ_MUSIC/MAP/TIME）——落盘并要求重建。返回 true 表示请求已消费。 */
    public static boolean onAssociationResult(SettingsActivity a, int req, int res,
                                               android.content.Intent data) {
        if (req != SettingsActivity.REQ_MUSIC_APP && req != SettingsActivity.REQ_MAP_APP
                && req != SettingsActivity.REQ_TIME_APP) return false;
        if (res != Activity.RESULT_OK || data == null) return true;
        String pkg = data.getStringExtra(AppDrawerActivity.EXTRA_PICK_PKG);
        if (pkg == null || pkg.equals(a.getPackageName())
                || a.getPackageManager().getLaunchIntentForPackage(pkg) == null) {
            android.widget.Toast.makeText(a, "请选择可启动的其他应用",
                    android.widget.Toast.LENGTH_SHORT).show();
            return true;
        }
        if (req == SettingsActivity.REQ_MUSIC_APP) {
            Prefs.setMusicPackage(a, pkg);
            // m111：关联改了要立刻按新来源重挑会话，不能等下一次 2s 轮询
            MediaBridge.rebind(a);
        } else if (req == SettingsActivity.REQ_MAP_APP) {
            Prefs.setMapPackage(a, pkg);
        }
        else Prefs.setTimePackage(a, pkg);
        return true;
    }

    /** m31：壁纸照片回传（REQ_PHOTO）——m55 起按 1920 长边有界解码重存（原为原图直拷，大图会拖慢全链路）。 */
    public static void onWallpaperPhoto(SettingsActivity a, android.content.Intent data,
                                         Runnable rebuild) {
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream bin = a.getContentResolver().openInputStream(data.getData())) {
                android.graphics.BitmapFactory.decodeStream(bin, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalStateException("bounds");
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (o.inSampleSize * 2) >= 1920
                    && o.inSampleSize < (1 << 20)) o.inSampleSize *= 2;
            android.graphics.Bitmap bitmap;
            try (java.io.InputStream in = a.getContentResolver().openInputStream(data.getData())) {
                bitmap = android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            if (bitmap == null) throw new IllegalStateException("decode");
            java.io.File dst = new java.io.File(a.getFilesDir(), "wallpaper.jpg");
            try (java.io.FileOutputStream os = new java.io.FileOutputStream(dst)) {
                if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, os)) {
                    throw new IllegalStateException("compress");
                }
                os.getFD().sync();
            }
            bitmap.recycle();
            Prefs.setWallMode(a, 2);
            Prefs.setWallFile(a, "wallpaper.jpg");
            android.widget.Toast.makeText(a, "壁纸已设置，回桌面生效",
                    android.widget.Toast.LENGTH_SHORT).show();
            rebuild.run();
        } catch (Throwable t) {
            android.widget.Toast.makeText(a, "照片读取失败",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}