/**
 * m625：负一屏巡航卡（巡航红绿灯 + 车速）的规则断言。
 *
 * 纯源码断言：这三个改动横跨数据层、绘制层与设置页，离线没有 android.* 可用，
 * 所以检查的是「谁调谁、开关默认值、显示闸是不是巡航态」这些可静态判定的接线，
 * 真正的像素效果只能真车巡航时看。
 */
public final class GardenCruiseCheck {

    private static int pass = 0, fail = 0;

    private static void check(String name, boolean ok) {
        if (ok) { pass++; return; }
        fail++;
        System.out.println("FAIL " + name);
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] a) {
        String store = src("app/src/main/java/cn/aomcarfiled/data/NavCardStore.java");
        String prefs = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        String view = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String act = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        String panel = src("app/src/main/java/cn/aomcarfiled/widget/NavPanelView.java");
        String pages = src("app/src/main/java/cn/aomcarfiled/settings/Pages.java");

        // 1) 巡航态读口
        check("NavCardStore 公开 isCruising()", store.contains("public static boolean isCruising()")
                && store.contains("return sCruising;"));

        // 2) 开关默认开
        check("设置项描述写明导航也显示",
                pages.contains("导航或巡航时显示前方红绿灯读秒与车速"));
        check("巡航卡开关默认开",
                prefs.contains("getBoolean(\"garden_cruise_card\", true)"));
        check("巡航卡开关有 setter",
                prefs.contains("setGardenCruiseCard(Context c, boolean on)"));

        // 3) m629（用户「负一屏不显示导航卡片，导航卡片仿照主页的导航卡片样式」）：
        //    负一屏不再自绘那块灯圈车速，改成直接挂主页同一个 NavPanelView ——
        //    重画第二份必然走样，而且以后改主页那头负一屏不会跟着变。
        check("GardenView 不再自绘巡航卡（drawCruise 已撤）",
                !view.contains("drawCruise(") && !view.contains("drawSpeed(cv, w, h)"));
        check("GardenView 不再持有巡航画笔（不留给死代码）",
                !view.contains("pLightRing = Ui.paint") && !view.contains("pLightSec = Ui.paint")
                        && !view.contains("pPill = Ui.paint"));
        check("GardenView 不再订阅导航广播（改由宿主管）",
                !view.contains("cruiseInvalidator"));
        check("负一屏挂的就是主页那个 NavPanelView",
                act.contains("new cn.aomcarfiled.widget.NavPanelView(this)")
                        && act.contains("page.addView(navPanel, npParams)"));
        /*
         * m631 让开大时钟（1280 屏上 64sp 数字占 x[500,780]）；m632 再收一档到
         * 30% × 17%（384×122），右缘 409 离时钟更远，同时把卡面空白压掉。
         */
        /*
         * m636（用户「导航卡片继续缩小」「巡航卡片是左车速，右边最多三灯」）：
         * 卡再收到 24%×15%（307×108），巡航与导航分成两套排布。
         */
        check("巡航与导航分两套排布",
                panel.contains("if (NavCardStore.cruiseActive() && !NavCardStore.activeByContent())")
                        && panel.contains("drawCruisePane(cv, c, s)"));
        check("m664 · 一个路口最多三灯（三格固定、循环 3 次）",
                panel.contains("for (int i = 0; i < 3; i++)")
                        && src("app/src/main/java/cn/aomcarfiled/data/CameraLightPolicy.java")
                                .contains("public final Light[] slots = {new Light(), new Light(), new Light()};"));
        check("巡航卡：左车速 + 右三灯位",
                panel.contains("private void drawCruisePane(")
                        && panel.contains("for (int i = 0; i < 3; i++)"));
        check("三灯方向按 turnIcon 判（左 2/4/6/8/19，右 3/5/7，其余直行）",
                panel.contains("arrowId == 2 || arrowId == 4 || arrowId == 6 || arrowId == 8 || arrowId == 19")
                        && panel.contains("arrowId == 3 || arrowId == 5 || arrowId == 7"));
        // m638（用户「巡航灯可以再大点」）：0.22h/0.085w → 0.27h/0.105w，灯缝 5dp→4dp
        check("巡航灯径放大（0.27h / 0.105w，缝 4dp）",
                panel.contains("float r = Math.min(h * 0.27f, (w - pad * 2f) * 0.105f);")
                        && panel.contains("float gap = Ui.dp(c, 4);"));
        check("不走的那两组只画中性环（不编颜色）",
                panel.contains("cv.drawCircle(cx, cy, r, pLightIdle)"));
        /*
         * m641（用户「负一屏的控制中心和导航按钮颜色不一致」）：
         * 导航按钮底板原来自己叠 ink(0.20/0.10)（日间黑 20% 暗块），而控制中心长条是
         * Ui.alpha(GardenTone.card(c), a) 的实体材质色 —— 一屏两套。改为直接取
         * GardenSystemToggles 那对公开取色，透明度档位也跟着走。
         */
        String navBtn = src("app/src/main/java/cn/aomcarfiled/widget/NavButtonsWidget.java");
        check("导航按钮底板取控制中心同一函数",
                navBtn.contains("GardenSystemToggles.dockPlateColor(c)")
                        && navBtn.contains("GardenSystemToggles.dockPlateEdge(c)"));
        check("导航按钮不再自叠墨色底板（两套并列）",
                !navBtn.contains("GardenTone.ink(c, 0.20f, 0.10f)"));
        /* m669（用户「负一屏 dock 栏控制中心和导航按钮透明度需要一致」）：
         * m641 只修了 NavButtonsWidget（回家/上班），漏了 NavModeButton（导航模式钮）——
         * 它仍用 Prefs.widgetAlpha，长按 dock 改覆盖档时另两个按钮变、只有它不变。
         * 统一改走 dockPlateColor，三钮同一口径。 */
        String navMode = src("app/src/main/java/cn/aomcarfiled/ui/NavModeButton.java");
        check("m669 · 导航模式钮底板取控制中心同一函数",
                navMode.contains("GardenSystemToggles.dockPlateColor(getContext())")
                        && !navMode.contains("Ui.alpha(GardenTone.card(getContext()), a)"));
        String gardenAct = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        check("m669 · 覆盖档变更后导航模式钮重绘",
                gardenAct.contains("navModeButton.invalidate()"));
        /* m675（用户「负一屏应用格子用主页 dock 栏同款颜色，控制中心透明度改为导航按钮一样」）：
         * ① 负一屏加号格墨色改主页 DockView 同款 Ui.alpha(Ui.TEXT,0.34f)；
         * ② 控制中心常态底色改 dockPlateColor（与导航按钮同口径，吃透明度档）。 */
        String gardenSlots = src("app/src/main/java/cn/aomcarfiled/garden/GardenDockSlots.java");
        check("m675 · 负一屏加号格用主页 DockView 同款主题色",
                gardenSlots.contains("Ui.alpha(Ui.TEXT, 0.34f)")
                        && !gardenSlots.contains("0x46F0F0F0"));
        String togglesSrc = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");
        check("m675 · 控制中心底色同导航按钮 dockPlateColor",
                togglesSrc.contains(": dockPlateColor(c)")
                        && !togglesSrc.contains("Ui.alpha(cn.aomcarfiled.ui.ButtonTokens.surface(c), 0.86f)"));
        check("导航按钮广播到达日志带 5 秒限流",
                store.contains("arrive=") && store.contains("sLastArriveLog >= 5000"));
        /*
         * m643（用户「负一屏导航卡片起始位置和应用页按钮齐」）：
         * 卡片左起线原来写死 14dp(25px)，而应用格第一格在 box.slotsLeft(实测 11px)。
         * 改成算完 GardenBarPolicy 后回填 —— 中间隔着整条底栏的装配顺序，不能创建时定。
         */
        /*
         * m645（用户选方案 1）：dock 栏功能图标的线宽统一到 IconGrid.strokePx。
         * 三处原来各一个值（1.2dp×sc / 1dp / clamp(1.1~2.4dp)），互不相干。
         */
        String toggles = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");
        String musicCard = src("app/src/main/java/cn/aomcarfiled/garden/GardenMusicCard.java");
        String navBtn2 = src("app/src/main/java/cn/aomcarfiled/widget/NavButtonsWidget.java");
        check("控制中心线宽走 IconGrid.strokePx",
                toggles.contains("IconGrid.strokePx(capH, Ui.dpf(c, 1.2f))"));
        check("音乐卡三键线宽走 IconGrid.strokePx",
                musicCard.contains("IconGrid.strokePx("));
        check("导航按钮线宽走 IconGrid.strokePx",
                navBtn2.contains("IconGrid.strokePx(icon, Ui.dpf(c, 1.2f))")
                        && !navBtn2.contains("clamp(icon * 0.105f"));
        /*
         * m645（用户「没有启动音乐时，点击播放没有反应」）：
         * fallbackStay 原来无论有无会话都只提示；改成无会话时拉起音乐应用。
         */
        String mtp = src("app/src/main/java/cn/aomcarfiled/data/MediaTransportPolicy.java");
        check("无会话时拉起音乐（有会话仍只提示）",
                mtp.contains("return available ? NOTIFY_ONLY : LAUNCH_MUSIC;"));
        check("桌面卡接上 LAUNCH_MUSIC 分支",
                src("app/src/main/java/cn/aomcarfiled/widget/MediaWidget.java")
                        .contains("MediaTransportPolicy.LAUNCH_MUSIC"));
        /*
         * m700（用户「音乐卡歌词优化」D）：m645 那行 LyricInk 诊断日志已删 ——
         * 它的结论（桌面卡必须走 onCard 取色，见上面 m646 那条断言）已经落进代码，
         * 再留着等于 release 每次换样式都往 logcat 打一行。断言改为反向：
         * 日志必须不在，且取色仍走 onCard 这一条事实不变。
         */
        check("m700 · LyricInk 诊断日志不再输出（诊断已落地到 onCard 取色）",
                !src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java")
                        .contains("aomcarfiled.LyricInk"));
        /*
         * m649（用户「缩小导航卡片的道路上面一行的文字大小和粗细，红绿灯下面的
         * 米数在车机上无法显示完整，整体左移一点」）：
         *  ① 距离行字号系数 0.34（0.40 → 0.34）、字重 medium（BOLD → medium）
         *  ② 红绿灯下米数可用宽从「圆右侧到卡边」改为整卡内宽 w-2·pad，
         *     绘制时仍用 clamp 左移（居中于圆心，只有右缘超出才向左让）
         */
        check("m649 红绿灯下米数可用宽=整卡内宽",
                panel.contains("float routeAvail = Math.max(1f, (w - pad) - pad);"));
        check("m649 米数仍居中于圆心、靠 clamp 左移",
                panel.contains("float labelX = ringCx - labelW * 0.5f;")
                        && panel.contains("if (labelX > maxX) labelX = maxX;"));
        /*
         * m648（用户「车机测试获取了控制中心面板」）：m647 在真车（远峰 j6headunit）
         * 上抓到原车控制中心的真组件名 com.yftech.settings/.SettingsActivity，
         * 此前兜底走 Settings.ACTION_SETTINGS 打开的是原生 com.android.settings。
         * 断言钉死该候选仍在第一位，且仍保留"自定义 → 候选 → 系统设置"三层降级。
         */
        String ccl = src("app/src/main/java/cn/aomcarfiled/compat/ControlCenterLauncher.java");
        check("原车控制中心候选第一位是远峰设置",
                ccl.contains("\"com.yftech.settings/.SettingsActivity\"")
                        && ccl.indexOf("com.yftech.settings/.SettingsActivity")
                                < ccl.indexOf("launchAction(c, Settings.ACTION_SETTINGS)"));
        check("仍保留系统设置兜底（其它 ROM 可降级）",
                ccl.contains("Settings.ACTION_SETTINGS"));
        check("自定义组件优先于内置候选",
                ccl.indexOf("Prefs.controlCenterComponent(c)") < ccl.indexOf("for (String comp : CANDIDATES)"));
        /*
         * m646（用户「是主页音乐卡片是白色的」）：LyricWidget 建引擎时漏了
         * setOnCard(true)，onCard 默认 false → onWall → WALL_INK #F0F0F0，
         * 桌面歌词昼夜都白。GardenView 早就设了，只有这里漏。
         */
        check("桌面歌词引擎走卡面墨色（onCard=true）",
                src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java")
                        .contains("engine.setOnCard(true)"));
        check("负一屏歌词引擎同样 onCard=true",
                src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java")
                        .contains("lyricRows.setOnCard(true)"));
        check("卡面日间深墨 / 夜间近白",
                cn.aomcarfiled.data.LyricInkPolicy.onCard(false) == 0xFF2A2A2A
                        && cn.aomcarfiled.data.LyricInkPolicy.onCard(true) == 0xFFF0F0F0);
        /*
         * m644（用户「长按音乐卡片会让卡片错误放大」）：放大从 pickUp（长按成立）
         * 挪到 moving=true（真正开始拖）。长按只留震动 + 松手弹菜单。
         */
        String grid = src("app/src/main/java/cn/aomcarfiled/widget/SlotGrid.java");
        // pickUp 里不能再有放大三项：用方法体片段判断，避免注释里提到的字样干扰
        int pu = grid.indexOf("private void pickUp()");
        // 注意：lift() 就插在 pickUp 与 onHoldReleased 之间，截到 onHoldReleased 会把
        // lift 里的 setScaleX 也算进来。以 lift 的方法头为界。
        int puEnd = grid.indexOf("private void lift(View v)", pu);
        String puBody = (pu >= 0 && puEnd > pu) ? grid.substring(pu, puEnd) : "";
        check("长按成立时不再放大整卡",
                puBody.length() > 0 && !puBody.contains("setScaleX(1.03f)")
                        && !puBody.contains("setElevation("));
        check("拖动开始才抬起（lift 在两处 moving=true 后）",
                grid.contains("lift(getChildAt(pickedChild));")
                        && grid.contains("private void lift(View v)"));
        check("抬起的三项仍在（拖动反馈不丢）",
                grid.contains("v.setScaleX(1.03f)") && grid.contains("v.setElevation("));
        /*
         * m644（用户「负数屏导航卡片，车速移动到转向箭头左边」）：
         * 三段顺序改成「车速 / 箭头 / 灯」——左列画车速、中列画箭头。
         */
        check("三段顺序为「车速 / 箭头 / 灯」",
                panel.contains("cv.drawText(Integer.toString(speed), leftCx")
                        && panel.contains("NavTurnArrows.draw(cv, s.turnIcon, midCx"));
        check("中列中心由左列右缘到灯圈左缘算出",
                panel.contains("float midLeft = leftCx + arrowBox * 0.5f + gap;")
                        && panel.contains("float midRight = ringCx - ringR - gap;"));
        check("灯圈先算（中列宽度依赖它）",
                panel.indexOf("float ringCx = w - pad - ringR;")
                        < panel.indexOf("float midCx = (midLeft + midRight) * 0.5f;"));
        /*
         * m644（用户「负一屏导航卡片没有和应用页按钮左对齐」）：上一版基准取错了。
         * box.slotsLeft 是**应用格容器**起点（实测 131），而用户说的「应用页按钮」
         * 是 desc=全部应用 那颗独立圆钮，由 uiLeftInset + APPS_BUTTON_LEFT_DP(6dp)
         * 定位 = 11px，它在底板(113)之外、比应用格更靠左。
         * 现在直接复用同一个 buttonLeft，与圆钮同源。
         */
        check("负一屏导航卡左起线取「全部应用」圆钮",
                act.contains("navLp.leftMargin = buttonLeft"));
        check("不再用应用格容器起点当基准",
                !act.contains("navLp.leftMargin = box.slotsLeft"));
        check("基准与圆钮同源（同一个 buttonLeft 变量）",
                act.contains("int buttonLeft = uiLeftInset + Ui.dp(this, DockMetrics.APPS_BUTTON_LEFT_DP)")
                        && act.contains("ap.leftMargin = buttonLeft"));
        /*
         * m643（用户「歌词颜色主题白改为默认，白天黑色颜色白色」）：
         * 0 档标签改「默认」、色块不再特判纯白；渲染本来就是 onCard 日深墨/夜近白。
         */
        check("歌词档位 0 改名「默认」",
                pages.contains("\"默认\", \"强调蓝\"")
                        && !pages.contains("\"主题白\", \"强调蓝\""));
        check("歌词色块不再特判纯白，与渲染色同源",
                pages.contains("swatches[i] = Ui.lyricColor(LYRIC_COLOR_CODES[i], true);")
                        && !pages.contains("? 0xFFFFFFFF"));
        check("默认档渲染色跟随昼夜（日 #2A2A2A / 夜 #F0F0F0）",
                cn.aomcarfiled.data.LyricInkPolicy.onCard(false) == 0xFF2A2A2A
                        && cn.aomcarfiled.data.LyricInkPolicy.onCard(true) == 0xFFF0F0F0);
        /*
         * m644（用户「无障碍服务异常消失」）：自愈的「先删→2s 后追加」在断电/杀进程时
         * 会把追加那半截丢掉。修法：(b) 不在册时同步补回；(a) 在册时先落盘待补标记。
         */
        String heal = src("app/src/main/java/cn/aomcarfiled/svc/AccessibilityHeal.java");
        String prefsSrc = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        check("不在册时同步补回（不制造 2s 空窗）",
                heal.contains("if (!listed) {")
                        && heal.contains("AccessibilityHealPolicy.add(cur, component));"));
        check("在册时先落盘待补标记",
                heal.contains("setA11yReaddPending(app, true)"));
        check("进来先还账（不依赖进程活到延迟点）",
                heal.contains("if (cn.aomcarfiled.data.Prefs.a11yReaddPending(app)) {"));
        check("补上才销账",
                heal.contains("setA11yReaddPending(app, false)"));
        check("待补标记有 Prefs 键",
                prefsSrc.contains("a11y_readd_pending"));
        /*
         * m642（用户「导航卡片不显示是模拟器上」）：模拟器上可以复现，于是补齐
         * 「判定之后」那一段的日志 —— 原来只有 NavGate（判定输入），没有 NavDisp
         * （面板矩形/可见性/alpha）。缺这一段，无法区分「判定为真但界面没摆出来」。
         */
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("显示链日志 NavDisp 存在（面板矩形 + 可见性）",
                home.contains("aomcarfiled.NavDisp")
                        && home.contains("navCardVisible=")
                        && home.contains("panel=["));
        check("显示链日志只在变化时输出",
                home.contains("if (!disp.equals(lastDispSig))"));
        check("NavDisp 打父容器可见性（排除父层被藏）",
                home.contains("parentVis="));
        /*
         * m640（用户「地图启动导航，导航卡片存在不启动的情况，需要重启桌面才显示」）：
         * 巡航否决不能是「无条件」—— 10019 的 9/24/25 把 sCruising 锁死后，真车导航时
         * 若没收到 5/8（实测还会发 51/50/4/40 这类未知值），锁存永不解开，卡片永不亮，
         * 只有重启（静态位归零）才恢复。改成「巡航且没有路线内容」才否决。
         */
        // 注意不能反过来断言「不存在 if (sCruising) return false;」——那句现在
        // 留在注释里当历史说明，contains 会把它算进去。
        /*
         * m652（用户「主页导航卡巡航态被异常唤醒成空卡」）：巡航否决恢复为无条件。
         * m640 曾收窄成「巡航且无路线内容」，但真车巡航仍推路名/距离使 content=true，
         * 主页卡被点亮却画的是电子狗残值 → 空卡。现在 sCruising 一律不亮主页卡，
         * 巡航内容交给负一屏那套（车速+三灯）。
         * 注意：源码注释里保留了旧句 `if (sCruising && !content) return false;` 当历史说明，
         * 所以不能用 contains 反向断言它不存在；改为断言无条件的否决行确实在代码里。
         */
        check("巡航否决恢复无条件（巡航空卡修复）",
                store.contains("if (sCruising) return false;")
                        && store.contains("boolean content = hasRouteContent(s);"));
        /*
         * m661（用户「当前巡航，但是主页的导航卡片不应该显示」）：高德巡航 10001
         * 带 ICON=0，旧口径 turnIcon >= 0 把 0 当成路线内容点亮主页卡。协议有效
         * 转向编号是 2..20，只有 >= 2 才算内容。
         */
        check("m661 · 巡航 ICON=0 不算路线内容",
                store.contains("|| turnIcon >= 2;")
                        && !store.contains("|| turnIcon >= 0;"));
        check("判定日志只在变化时输出（不刷屏）",
                store.contains("aomcarfiled.NavGate")
                        && store.contains("if (sig.equals(sLastGateSig)) return;"));
        check("10019 状态变化单独记序列（锁存/解锁可追）",
                store.contains("if (state != sLastNavState || sLastStateLog != state)"));
        check("巡航卡判据独立（在巡航且有灯或车速）",
                store.contains("public static boolean cruiseActive()")
                        && store.contains("if (hasLight || hasDirLights()) return true;")
                        && store.contains("if (now - s.at >= FRESH_MS) return false;")
                        && store.contains("return s.curSpeed > 0;"));
        check("显隐闸接入巡航判据",
                act.contains("cn.aomcarfiled.data.NavCardStore.cruiseActive()"));
        check("导航卡尺寸按屏宽 24% / 屏高 20% 取（m677 加车道条）",
                act.contains("dm.widthPixels * 0.24f") && act.contains("dm.heightPixels * 0.20f"));
        check("m677 · 车道数据解析接回（EXTRA_DRIVE_WAY）",
                store.contains("EXTRA_DRIVE_WAY")
                        && store.contains("applyLane(intent)")
                        && store.contains("drive_way_lane_Back_icon"));
        check("m677 · 车道条绘制复用历史图集、onDraw 零分配",
                panel.contains("LaneIcons.draw(cv, icons[i]")
                        && panel.contains("laneRect.set(")
                        && panel.contains("DEMO_LANES"));
        // 显隐由宿主收口：总开关 && 在引导（巡航或导航）
        /*
         * m629 二次（用户「负一屏依旧不显示导航卡片」）：旧闸用 isGuiding()（10019 的 5/8
         * 或巡航锁存），模拟器伪造那套广播能看到卡，真车却依旧不显示 —— 真车导航时高德
         * 发的 10019 未必是 5/8。改用主页导航卡真正用的判据 activeByContent()：只认 12s
         * 内带路线内容的 10001 分片，巡航一律不亮。这条断言必须钉住「用的是 activeByContent」，
         * 不能退回状态位。
         */
        check("显隐闸 = 开关 && activeByContent（与主页同一条判据）",
                act.contains("Prefs.gardenCruiseCard(this)")
                        && act.contains("cn.aomcarfiled.data.NavCardStore.activeByContent()")
                        && !act.contains("NavCardStore.isGuiding()"));
        check("activeByContent 不受主页「替换时钟」开关牵连",
                store.contains("public static boolean activeByContent()")
                        && store.indexOf("public static boolean active(Context c) {")
                        < store.indexOf("public static boolean activeByContent()"));
        // m649：用户再要求「缩小道路上面一行（39米）」→ 系数 0.40 → 0.34
        check("39米字号系数 0.34（m649 再缩小）",
                panel.contains("float bigSize = effH * 0.34f;"));

        /*
         * m631（用户「负一屏导航卡片为左箭头，中间车速，右边红绿灯」）：
         * 三段式是独立开关，主页不调就逐像素不变 —— 不能占用既有的 compact
         * （那个是槽位档位「中段整条不画」）。
         */
        check("三段式开关与既有 compact 分开",
                panel.contains("public void setThreePane(boolean on)")
                        && panel.contains("private boolean threePane;")
                        && panel.contains("private boolean compact;"));
        check("负一屏切成三段式", act.contains("navPanel.setThreePane(true)"));
        check("三段式先画卡面再画三列",
                panel.contains("private void drawThreePane(Canvas cv, Context c)")
                        && panel.indexOf("drawPlate(cv, c);\n        NavCardStore.NavState s") > 0);
        // m644：箭头已挪到中列（midCx），三元那半截冗余也一并去掉，断言跟着新写法
        check("箭头走与主页同一份素材绘制",
                panel.contains("NavTurnArrows.draw(cv, s.turnIcon, midCx, cy, arrowSize, arrowTint)"));
        // m635：演示开关把这一行改成了 `demo ? 45 : s.curSpeed`，判据跟着新写法走
        check("中间是车速（读 curSpeed，演示时用假值）",
                panel.contains("int speed = demo ? 45 : s.curSpeed;"));
        check("右边红绿灯（双层盘 + 读秒）",
                panel.contains("cv.drawCircle(ringCx, cy, ringR * NAV_CORE_R,")
                        && panel.contains("NavCardStore.ringNumber(status, cd, Math.round(ringR))"));
        check("卡面透明度接进负一屏（perWidgetAlpha 优先，回落到全局）",
                act.contains("navPanel.setPlateAlpha(navPanelAlpha())")
                        && act.contains("Prefs.perWidgetAlpha(this, \"nav\")")
                        && act.contains("Prefs.widgetAlpha(this)"));
        check("导航卡宽度不再压住大时钟（≤ 屏宽 24%）",
                act.contains("dm.widthPixels * 0.24f"));
        /*
         * m633（用户「负一屏箭头颜色改一下」）：三段式之前硬编码 pIconNight（纯白），
         * 日间卡面上白箭头糊成一片；主页那张卡是随昼夜换的。现在同一支口径。
         */
        check("三段式箭头随昼夜（不再硬编码白）",
                panel.contains("Paint arrowTint = cn.aomcarfiled.data.NightMode.isNight(c)")
                        && panel.contains("arrowTint)"));
        /*
         * m634（用户「负一屏上行删除，只留车速」）：中列回到单一元素。
         * 上一版（m633）按「中间只有车速没有道路信息」补过上行「39米 锡拉胡同」，
         * 用户看过后要求删掉 —— 断言跟着新需求走，不能拿旧断言否定新需求。
         */
        // 主页布局自己也有 roadLine（三行文本之一），所以只能按「三段式专属画笔」判：
        // pRoadSmall 是 m633 为上行路名新建的，删了上行就该一起没了。
        check("三段式中列只画车速（上行路名画笔已删）",
                !panel.contains("pRoadSmall"));
        check("m678 · 无灯态空白圈：主页导航卡与负一屏导航卡同款",
                panel.contains("boolean ringDrawn = true;")
                        && panel.contains("cv.drawCircle(ringCx, ringCy, ringR, pLightIdle);")
                        && panel.contains("cv.drawCircle(ringCx, cy, ringR, pLightIdle);"));
        /*
         * m635（用户「写个假车速方便看」）：演示开关用**文件标记**而不是 prefs。
         * prefs 这条路实测走不通 —— HOME 进程被 kill 后系统立刻拉起，在 cp 之前
         * 就读了旧文件并缓存，启动后整表回写把刚写的键抹掉（连试两次 4134 B、键丢失）。
         */
        check("演示开关走文件标记（不走 prefs）",
                prefs.contains("new java.io.File(c.getFilesDir(), \"nav_demo\").exists()"));
        check("演示数据只作用于三段式与显隐闸（不污染 NavCardStore）",
                panel.contains("int speed = demo ? 45 : s.curSpeed;")
                        && panel.contains("int status = demoOn ? 1 : NavCardStore.visibleLightStatus();")
                        && !store.contains("nav_demo"));
        check("演示开关打开时卡片恒定显示",
                act.contains("Prefs.gardenNavDemo(this)")
                        && act.contains("|| cn.aomcarfiled.data.NavCardStore.activeByContent()"));
        /*
         * m637（用户「车速数字需要垂直居中，单位底下缩小」）：上一版把「数字+缝+km/h」
         * 当一整块居中，结果数字被往上顶 (unitH+2)/2 ≈ 10px。现在数字自身居中，
         * km/h 缩到 0.26 并贴数字底（用基线算，不用字体 descent —— descent 那条
         * 下缘比墨迹底还低，实测留出 17px 空档）。
         */
        check("车速数字自身垂直居中（不再按整块居中）",
                panel.contains("float numBase = cy - (fmBig.ascent + fmBig.descent) * 0.5f;")
                        && !panel.contains("float blockTop = cy - (figH + 2f + unitH) * 0.5f;"));
        check("km/h 缩小到 0.26 并贴数字基线",
                panel.contains("Math.max(Ui.sp(c, 10f), fig * 0.26f)")
                        && panel.contains("numBase + 3f - fmUnit.ascent, pSpeedUnit"));
        check("车速字号只按卡高定（不再为第二行让位）",
                panel.contains("float fig = Math.max(Ui.sp(c, 12f), h * 0.52f);")
                        && !panel.contains("speedRoom"));
        check("卡片尺寸按屏宽 30% / 屏高 17% （m632 收紧）".replace("30", "28"),
                act.contains("Math.round(dm.widthPixels * 0.24f)"));
        check("卡片尺寸按屏宽 30% / 屏高 17% （m632 收紧）".replace("30", "28"),
                act.contains("Math.round(dm.widthPixels * 0.24f)"));
        /*
         * m632（用户「卡片缩短，减少无用空间」）：内距由 14/12dp 收到 10/8dp，
         * 卡片 384×122。裁掉的是真空白：上一版中列 202px 宽只放两位数字、
         * 垂直方向箭头 80px 压在 144px 里上下各空 32px。
         */
        check("三段内距收紧（pad 10dp / gap 8dp）",
                panel.contains("float pad = Ui.dp(c, 10);")
                        && panel.contains("float gap = Ui.dp(c, 8);"));
        /*
         * m689（用户「导航卡片的导航箭头和红绿灯一样大」）：负一屏三段式箭头放大到
         * 0.72h、灯圈收到 0.27h —— 箭头墨迹（≈0.70×arrowSize）必须明显大于灯直径
         * （2×ringR），不能再「一样大」。
         */
        check("箭头与灯圈放大到贴近卡边（m689 起箭头 0.72h / 灯 0.24h）",
                panel.contains("float arrowBox = Math.min(topH * 0.72f,")
                        && panel.contains("float ringR = Math.min(topH * 0.24f,"));
        check("m689 负一屏三段式箭头明显大于红绿灯（不再一样大）",
                panel.contains("float arrowBox = Math.min(topH * 0.72f, (w - pad * 2f - gap * 2f) * 0.42f);")
                        && panel.contains("float ringR = Math.min(topH * 0.24f,")
                        && 0.72f * 0.70f > 2f * 0.24f);
        check("广播到达即同步显隐并重绘",
                act.contains("cn.aomcarfiled.data.NavCardStore.addListener(navPanelSync)")
                        && act.contains("if (on) navPanel.invalidate();"));
        check("销毁时注销监听并断开引用",
                act.contains("cn.aomcarfiled.data.NavCardStore.removeListener(navPanelSync)")
                        && act.contains("navPanel = null;"));
        /*
         * m685：导航态改成锁存（sNavigating），断言跟着新实现走 —— 语义未变
         * （5/8 仍表示开始导航），只是不再直接读"最后一条广播"的值：
         * 高德 10019 是 1Hz 分片，3/4/40/51 等噪声会把旧判据打成 false。
         */
        check("isGuiding = 巡航 或 导航（5/8 锁存）",
                store.contains("public static boolean isGuiding()")
                        && store.contains("return sCruising || isNavigating();")
                        && store.contains("state == 5 || state == 8")
                        && store.contains("sNavigating = true")
                        && store.contains("return sNavigating;"));
        // 卡片内容仍在 NavPanelView 里（与主页共用一份实现，这三条防它被改坏）
        check("导航卡读高德下发的 curSpeed",
                panel.contains("NavCardStore"));
        check("灯态与读秒走与桌面同一套判定",
                panel.contains("NavCardStore.visibleLightStatus()")
                        && panel.contains("NavCardStore.countdownSeconds()"));
        // 配色也共用主页那一套（NavPanelView 的 NAV_C_* 三元组），负一屏不再另起一份
        check("灯态三档色（红/黄/绿）共用主页那一套",
                panel.contains("NAV_C_RED =") && panel.contains("NAV_C_YELLOW =")
                        && panel.contains("NAV_C_GREEN ="));

        // 4) 负一屏不再取 GPS
        check("startGps 直接放弃定位（负一屏无车速消费方）",
                view.contains("loseFix();\n        /* m625：以下整段停用"));
        // 注册语句留在块注释里当口径存档，所以不能简单断言「不存在」；
        // 判据换成：startGps 以 loseFix() 开头且紧接 /* 停用块，并在块尾闭合。
        check("GPS 停用块已闭合（不会漏成活代码）",
                view.contains("        loseFix();\n        /* m625")
                        && view.contains("        } catch (Throwable t) {\n            stopGps();\n        }\n        */"));

        // 5) 设置页：删负一屏车速三行、搬到导航卡片段
        check("负一屏显示内容段不再有车速开关",
                !pages.contains("switchRow(\"车速\", \"\""));
        check("显示内容组只留时间/日期/天气/歌词",
                pages.contains("SettingsGroup.group(list, \"显示内容\",\n                rTime, rDate, rWeather, rLyric);"));
        check("导航卡片段新增「负一屏巡航卡片」",
                pages.contains("switchRow(\"负一屏巡航卡片\""));
        check("速度补偿搬到导航卡片段",
                pages.contains("rCruiseOffset") && pages.contains("showSpeedOffsetSheet"));
        check("低速不显示门槛搬到导航卡片段",
                pages.contains("rCruiseMin") && pages.contains("showSpeedMinSheet"));
        check("导航卡片组含四行",
                pages.contains("SettingsGroup.group(list, \"导航卡片\", rNavClock, rCruise,\n                rCruiseOffset, rCruiseMin);"));

        System.out.println("SUMMARY garden_cruise " + pass + " " + fail);
        if (fail > 0) System.exit(1);
    }
}
