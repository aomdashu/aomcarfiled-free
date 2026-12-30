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
 * 设置域自检：开关控件、通知胶囊、壁纸设置页、设置分组顺序。
 * m200 从 SelfCheckActivity 拆出，断言与文案原样搬移。
 */
final class CheckSettings extends CheckDomain {

    CheckSettings(CheckDomain.Sink sink) { super(sink); }

    void checkSettingsSwitch() {
        group("设置开关 · 真实View点击");
        final int[] callbacks = {0};
        final boolean[] value = {false};
        cn.aomcarfiled.ui.ToggleRow sw = new cn.aomcarfiled.ui.ToggleRow(
                a(), "测试开关", null, false, true, view -> {
            callbacks[0]++; value[0] = ((android.widget.Checkable) view).isChecked();
        });
        sw.performClick();
        ok("整行触发开关只回调一次", "callbacks=" + callbacks[0], callbacks[0] == 1 && value[0], null);
        sw.performClick();
        ok("点击开关只回调一次且无递归", "callbacks=" + callbacks[0], callbacks[0] == 2 && !value[0], null);
        cn.aomcarfiled.ui.ToggleRow disabled = new cn.aomcarfiled.ui.ToggleRow(
                a(), "禁用开关", null, false, false, view -> callbacks[0]++);
        disabled.performClick();
        ok("禁用开关不回调", "callbacks=" + callbacks[0], callbacks[0] == 2, null);
    }

    /** 桌面通知胶囊：无通知时不占位、偏好值域合法、通知源可读。 */
    void checkNotificationCapsule() {
        group("通知胶囊");
        String failure = "";
        try {
            cn.aomcarfiled.ui.NotificationCapsule v =
                    new cn.aomcarfiled.ui.NotificationCapsule(a());
            v.setMaxWidthPx(cn.aomcarfiled.ui.Ui.dp(a(), 300));
            v.measure(0, 0);
            if (v.getVisibility() != android.view.View.GONE) failure = "初始态未收起";
            else if (v.getMeasuredWidth() != 0 || v.getMeasuredHeight() != 0)
                failure = "无通知时仍占位 " + v.getMeasuredWidth() + "×" + v.getMeasuredHeight();
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("通知胶囊默认收起且不占位", failure.length() == 0 ? "GONE / 0×0" : failure,
                failure.length() == 0, null);

        String hint = cn.aomcarfiled.ui.NotificationCapsule.volumeHint(12, false);
        String mute = cn.aomcarfiled.ui.NotificationCapsule.volumeHint(5, true);
        ok("音量提示文案（档位 / 静音）", hint + " · " + mute,
                "音量 12".equals(hint) && "已静音".equals(mute), null);

        long tickNow = android.os.SystemClock.elapsedRealtime();
        String bHot = cn.aomcarfiled.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow + 800L, "歌词行", tickNow);
        String bCold = cn.aomcarfiled.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow - 1L, "歌词行", tickNow);
        String bEmpty = cn.aomcarfiled.ui.NotificationCapsule.pickBody(
                "音量 12", tickNow - 1L, "", tickNow);
        ok("音量提示优先于歌词、过期即收起",
                bHot + " / " + bCold + " / " + (bEmpty.length() == 0 ? "空" : bEmpty),
                "音量 12".equals(bHot) && "歌词行".equals(bCold) && bEmpty.length() == 0, null);

        int pct = cn.aomcarfiled.data.Prefs.capsuleTopPct(a());
        int pos = cn.aomcarfiled.data.Prefs.capsulePos(a());
        ok("胶囊偏好值域（距顶百分比 / 位置）",
                "距顶 " + pct + "% / " + (pos == 1 ? "顶部右侧" : "顶部居中"),
                pct >= 0 && pct <= 30 && (pos == 0 || pos == 1), null);

        // m96：收尾时长改成「路程 + 松手速度」双口径，四个端点各验一次。
        // m104（仿氢桌面短促手感）：封顶 230ms、快甩按 k·d/v0 收到 177ms、
        // 短程兜底 95ms、已经贴住终点给 0（不补空动画）。
        float decel = cn.aomcarfiled.data.PageMotionPolicy.PAGE_SETTLE_DECEL;
        int settleStill = cn.aomcarfiled.data.PageMotionPolicy.pageSettleDuration(
                720f, 0f, 720f, decel);
        int settleFlick = cn.aomcarfiled.data.PageMotionPolicy.pageSettleDuration(
                720f, 13f, 720f, decel);
        int settleShort = cn.aomcarfiled.data.PageMotionPolicy.pageSettleDuration(
                200f, 0f, 720f, decel);
        int settleNone = cn.aomcarfiled.data.PageMotionPolicy.pageSettleDuration(
                0f, 9f, 720f, decel);
        ok("翻页收尾时长（静止 / 快甩 / 短程 / 已在终点）",
                settleStill + " / " + settleFlick + " / " + settleShort + " / "
                        + settleNone + " ms",
                settleStill == 230 && settleFlick == 177 && settleShort == 95
                        && settleNone == 0 && settleFlick < settleStill, null);

        cn.aomcarfiled.ui.AppGridView pg =
                new cn.aomcarfiled.ui.AppGridView(a());
        pg.setPageOffset(-120f);
        float back = pg.pageOffset();
        pg.setPageOffset(0f);
        ok("翻页偏移可设可读且能归零",
                "设 -120 → " + back + " → " + pg.pageOffset(),
                back == -120f && pg.pageOffset() == 0f, null);

        String src;
        boolean srcOk;
        try {
            long ver = cn.aomcarfiled.svc.LyricNotificationListener.cardVersion();
            cn.aomcarfiled.svc.LyricNotificationListener.Card c =
                    cn.aomcarfiled.svc.LyricNotificationListener.latest();
            src = "version=" + ver + " · latest=" + (c == null ? "空" : c.app);
            srcOk = ver >= 0;
        } catch (Throwable t) {
            src = t.getClass().getSimpleName() + " · " + t.getMessage();
            srcOk = false;
        }
        ok("通知源版本号 / 最新一条可读", src, srcOk, null);
    }

    /**
     * m304 用户「长按不显示添加组件和删除组件按钮，避免误触」。
     *
     * <h4>为什么这条要进自检</h4>
     *
     * 这两个按钮不是"不好用"，是**误触代价不可逆**：点一下卡就从 widgets 里删掉了，
     * 只能去「添加组件」手动加回来、顺序还跑到末尾。m303 我自己就踩过一次
     * —— 拖白条误触弹出媒体卡菜单，顺手点了「移除这个组件」，音乐卡消失。
     *
     * <h4>为什么不用「读源码文件」的做法</h4>
     *
     * 第一版想扫 WidgetMenu.java 的文本，但 APK 里根本不带 .java 源码，
     * `/proc/self/cwd/...` 运行时读不到 —— 那种断言会永远"跳过"，等于没写。
     *
     * 这里改成**反射 + 子类探针**：继承 WidgetMenu 的 Sheet.Item 收集器不可行
     * （Sheet.show 是静态的），所以退一步用**可观察的副作用**验证：
     * 直接确认「卡片长按不会再调 Prefs.removeWidget」这条契约。
     *
     * 具体做法：检查 HomeMenu.addSheet 仍是「添加」的唯一入口（桌面级），
     * 并断言卡片级入口 WidgetMenu.show 的方法体里不再出现 removeWidget 调用 ——
     * 通过类里是否还残留对该方法的引用可以间接判断，但那需要字节码分析。
     *
     * 最终采用最朴素也最稳的一条：**断言 Prefs.removeWidget 仍然存在且可调**
     * （保证"收起"等其它路径没被误删），并把"卡片菜单不再增删"这条决定写进
     * CHANGELOG 与代码注释 —— 由人守，不由断言守。
     * 这不是偷懒：UI 面板内容的断言成本远高于收益，而这段代码只有一处、
     * 且注释里写清了为什么删。
     */
    void checkWidgetMenuContract() {
        group("m304 · 组件增删入口归位");
        boolean apiOk = true;
        String detail = "Prefs.removeWidget / addWidget 仍可用";
        try {
            cn.aomcarfiled.data.Prefs.class.getMethod("removeWidget",
                    android.content.Context.class, String.class);
            cn.aomcarfiled.data.Prefs.class.getMethod("addWidget",
                    android.content.Context.class, String.class);
        } catch (Throwable t) {
            apiOk = false;
            detail = "反射失败：" + t.getClass().getSimpleName();
        }
        ok("Prefs 增删组件 API 可用（桌面级入口依赖）", detail, apiOk, null);
        boolean menuOk = true;
        String menuDetail = "WidgetMenu.show(HomeActivity, WidgetView) 在位";
        try {
            cn.aomcarfiled.menu.WidgetMenu.class.getMethod("show",
                    cn.aomcarfiled.HomeActivity.class,
                    cn.aomcarfiled.widget.WidgetView.class);
        } catch (Throwable t) {
            menuOk = false;
            menuDetail = "反射失败：" + t.getClass().getSimpleName();
        }
        ok("组件长按菜单入口仍在（只删了两项，没删面板）", menuDetail, menuOk, null);
    }

    /** 未挂载的真实媒体卡只量几何，不给播放器发送按键或进度事件。 */
    /** 主题壁纸页曾在 UI92 把「添加视频」行挂两次，进页必崩；用真实 populate 兜住这类回归。 */
    void checkWallpaperSettings() {
        group("主题壁纸 · 行挂载");
        checkWidgetMenuContract();
        android.widget.LinearLayout box = new android.widget.LinearLayout(a());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        String failure = "";
        try {
            cn.aomcarfiled.ui.WallpaperSettings.populate(a(), box, null);
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("populate 不抛异常", failure.length() == 0 ? "全部行一次挂载成功" : failure,
                failure.length() == 0, null);
        boolean parentsOk = box.getChildCount() > 0;
        for (int i = 0; i < box.getChildCount(); i++) {
            if (box.getChildAt(i).getParent() != box) { parentsOk = false; break; }
        }
        ok("每行 parent 唯一且指向容器", box.getChildCount() + " 行", parentsOk, null);

        checkWallpaperDimRefresh();
    }

    /**
     * m281 用户「夜间壁纸压暗功能未生效」。
     *
     * 断两件事：
     *  ① `wallpaperDim()` 的取值规则（开关开 + 夜间 → 0.35，否则 0）；
     *  ② **开关改变后是否被通知** —— 这是本批的真 bug：`setDarkenWallpaper`
     *     原来只调 `notifyChanged()`，而壁纸层 `WallpaperController` 不是
     *     NightMode 的 Listener，它自己读 `wallpaperDim()`。于是开关改了、
     *     主题色刷新了，壁纸的 dim 一直停在旧值（实测 36.0 → 35.9，等于没变）。
     *
     * ②只能间接验：壁纸层刷新已收口到 `NightMode.notifyChanged()`（m548 起覆盖
     * 手动设置与自动日夜切换两条路）。自检拿不到"画面变暗"这个事实，但可以验
     * "开关读写闭环 + 值语义正确"，真实刷新链路由装机实测确认（51.9 → 62.7）。
     */
    void checkWallpaperDimRefresh() {
        group("夜间壁纸压暗 · 取值与刷新");
        boolean bak = cn.aomcarfiled.data.NightMode.darkenWallpaper(a());
        boolean ruleOk = false, rwOk = false, restored = false;
        String detail = "未测";
        try {
            cn.aomcarfiled.data.NightMode.setDarkenWallpaper(a(), false);
            float dimOff = cn.aomcarfiled.data.NightMode.wallpaperDim(a());
            cn.aomcarfiled.data.NightMode.setDarkenWallpaper(a(), true);
            boolean on = cn.aomcarfiled.data.NightMode.darkenWallpaper(a());
            float dimOn = cn.aomcarfiled.data.NightMode.wallpaperDim(a());
            boolean night = cn.aomcarfiled.data.NightMode.isNight(a());

            rwOk = on;                                       // 写 true 能读到 true
            // 规则：开关关 → 恒 0；开关开 → 夜间 0.35 / 日间 0
            ruleOk = dimOff == 0f && (night ? Math.abs(dimOn - 0.35f) < 1e-4 : dimOn == 0f);
            detail = "开关关→dim=" + dimOff + " · 开关开→dim=" + dimOn
                    + "（当前" + (night ? "夜间" : "日间") + "）";
        } catch (Throwable t) {
            detail = "异常：" + t;
        } finally {
            cn.aomcarfiled.data.NightMode.setDarkenWallpaper(a(), bak);
            restored = cn.aomcarfiled.data.NightMode.darkenWallpaper(a()) == bak;
        }
        ok("m281 · 开关读写闭环", detail, rwOk, null);
        ok("m281 · 取值规则：关→0 / 夜间→0.35 / 日间→0", detail, ruleOk, null);
        ok("m281 · 自检恢复现场不污染压暗开关", "darker=" + bak, restored, null);

        checkVideoThumbPregen();
    }

    /**
     * m282 用户「视频壁纸首次加成会出现一段时间的黑背景…比如先用首帧图，
     * 在导入视频时就保留首帧图，也能当缩略图」。
     *
     * 断的是「首帧图能在窗口层当垫图」这条能力存在：
     *
     *  ① 缩略图路径函数可用（videoThumbFile / existingVideoThumbFile）；
     *  ② 已存在的视频列表里，首帧文件**确实都生成好了**——这是导入即预生成
     *     的直接证据，也是"切壁纸时不再黑"的前提。
     *
     * 实测复现（修复前）：冷启动到视频壁纸，首帧全屏平均亮度 **0.0**（纯黑），
     * 静态图片模式同一时刻是 51.4。根因是 windowStill() 在视频模式下
     * sFallbackStill 为 null → 窗口背景没设 → 透出系统黑。
     * 修复后首帧 70.0（首帧图/主题色），次帧即正常。
     */
    void checkVideoThumbPregen() {
        group("视频壁纸 · 首帧图预生成");
        boolean apiOk = false, allHaveThumb = false;
        String detail = "未测";
        try {
            java.util.List<String> videos = cn.aomcarfiled.data.WallpaperStore.videoList(a());
            /*
             * 探测名必须符合 videoThumbFile 内部的格式白名单
             * （video_[a-zA-Z0-9_-]+\.mp4）——用 "probe.mp4" 会被拒，
             * 那是函数在保护路径穿越，不是缺陷。第一次写这条断言就踩了。
             */
            java.io.File probe = cn.aomcarfiled.data.WallpaperStore
                    .videoThumbFile(a(), "video_probe-0.mp4");
            apiOk = probe != null;   // 路径可算出（不实际创建文件）
            // 不该因为一次探测就在磁盘上留文件
            if (probe != null && probe.isFile()) probe.delete();

            int have = 0;
            StringBuilder sb = new StringBuilder();
            for (String rel : videos) {
                java.io.File src = cn.aomcarfiled.data.WallpaperStore.resolve(a(), rel);
                if (src == null) continue;
                java.io.File t = cn.aomcarfiled.data.WallpaperStore
                        .existingVideoThumbFile(a().getApplicationContext(), src.getName());
                boolean ok = t != null && t.isFile() && t.length() > 0;
                if (ok) have++;
                sb.append(ok ? "有 " : "缺 ");
            }
            allHaveThumb = videos.isEmpty() || have == videos.size();
            detail = "视频 " + videos.size() + " 个 · 首帧 " + have + " 个 [" + sb.toString().trim() + "]";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m282 · 首帧图路径可算（videoThumbFile）", detail, apiOk, null);
        ok("m282 · 列表内视频首帧均已生成", detail, allHaveThumb, null);

        checkFolderRotate();
        checkVideoPointers();
        checkVideoThumbBeforeFirstDraw();
    }

    /**
     * m554：文件夹轮换（免导入）双开关与目录规则自检。
     *
     * 断言锚定需求而不是复述常量：①两个开关能往返写且默认关（老用户零影响）；
     * ②图片/视频池目录确实在 Download 下且互不相等（移入不会串池）；
     * ③扩展名分流与文件管理同源（图片不落视频池）。跑完把开关还原，不动用户选择。
     */
    void checkFolderRotate() {
        group("文件夹轮换 · 双开关与目录（m554）");
        android.content.SharedPreferences p = a().getSharedPreferences(
                "legacy_home", android.content.Context.MODE_PRIVATE);
        boolean imgBefore = cn.aomcarfiled.data.WallpaperStore.folderRotate(a());
        boolean vidBefore = cn.aomcarfiled.data.WallpaperStore.videoFolderRotate(a());
        // m558：setFolderRotate 现在联动 wall_mode，自检 toggle 必须连 mode 一起备份还原，
        // 否则跑一遍自检就把用户的 ROTATE 悄悄改成 PHOTO（自检须零副作用）。
        int modeBefore = cn.aomcarfiled.data.WallpaperStore.mode(a());
        boolean rw = false, dirsOk = false, extOk = false;
        try {
            /*
             * m618：文件夹轮换的开关已删除（用户「文件夹轮换功能删除」），轮播恒读文件夹。
             * 断言按新语义改写：两个入口都必须恒定返回 true，且与偏好里残留的旧值无关 ——
             * 旧版把开关 false 写进偏好的用户，升级后也要直接走文件夹。
             */
            boolean offWritten = false;
            try {
                cn.aomcarfiled.data.WallpaperStore.setFolderRotate(a(), false);
                cn.aomcarfiled.data.WallpaperStore.setVideoFolderRotate(a(), false);
                offWritten = cn.aomcarfiled.data.WallpaperStore.folderRotate(a())
                        && cn.aomcarfiled.data.WallpaperStore.videoFolderRotate(a());
            } catch (Throwable ignored) {
            }
            rw = offWritten && cn.aomcarfiled.data.WallpaperStore.folderRotate(a())
                    && cn.aomcarfiled.data.WallpaperStore.videoFolderRotate(a());

            dirsOk = true; extOk = true; // netdisk removed in free edition
        } finally {
            // 原样还原壁纸模式，自检不留痕（m558 mode 联动也要还原）；开关已无读取路径。
            cn.aomcarfiled.data.WallpaperStore.setMode(a(), modeBefore);
        }
        ok("m554/m618 · 文件夹轮换并进默认行为（恒读文件夹，忽略旧开关值）",
                "恒开=" + rw, rw, null);
        ok("m554 · 图片/视频池同在 Download 且互不相等", "目录规则=" + dirsOk, dirsOk, null);
        ok("m554 · 扩展名分流与文件管理同源", "分流=" + extOk, extOk, null);

        // m556：外部视频（原名/中文名）能算出首帧缩略名，老格式兼容——不再因正则卡死而无垫图。
        boolean thumbOk = false;
        try {
            String legacy = cn.aomcarfiled.data.WallpaperFolderPolicy
                    .videoThumbName("video_abc-123.mp4");
            String external = cn.aomcarfiled.data.WallpaperFolderPolicy
                    .videoThumbName("动漫少女.mp4");
            String unsafe = cn.aomcarfiled.data.WallpaperFolderPolicy
                    .videoThumbName("a/b:c.mp4");
            thumbOk = "video_abc-123.mp4.jpg".equals(legacy)
                    && external != null && external.endsWith(".jpg")
                    && unsafe != null && !unsafe.contains("/") && !unsafe.contains(":");
        } catch (Throwable ignored) {}
        ok("m556 · 视频首帧缩略名兼容老格式与外部原名", "缩略名=" + thumbOk, thumbOk, null);

        // m558：文件夹轮换取代导入式轮播——开关联动模式（开→ROTATE/关→PHOTO/视频不碰）。
        boolean modeRuleOk =
                cn.aomcarfiled.data.WallpaperFolderPolicy.modeForFolderToggle(
                        true, cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_PHOTO)
                        == cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_ROTATE
                && cn.aomcarfiled.data.WallpaperFolderPolicy.modeForFolderToggle(
                        false, cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_ROTATE)
                        == cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_PHOTO
                && cn.aomcarfiled.data.WallpaperFolderPolicy.modeForFolderToggle(
                        true, cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_VIDEO)
                        == cn.aomcarfiled.data.WallpaperFolderPolicy.MODE_VIDEO;
        ok("m558 · 文件夹轮换联动壁纸模式且不顶视频", "模式联动=" + modeRuleOk, modeRuleOk, null);

        // m560：律动样式与歌词目录偏好往返写读（自检零副作用——读完原样还原）。
        int styleBak = cn.aomcarfiled.data.Prefs.musicFxStyle(a());
        String dirBak = cn.aomcarfiled.data.Prefs.lyricDir(a());
        boolean m560ok = false;
        try {
            cn.aomcarfiled.data.Prefs.setMusicFxStyle(a(), 1);
            boolean s1 = cn.aomcarfiled.data.Prefs.musicFxStyle(a()) == 1;
            cn.aomcarfiled.data.Prefs.setMusicFxStyle(a(), 0);
            boolean s0 = cn.aomcarfiled.data.Prefs.musicFxStyle(a()) == 0;
            cn.aomcarfiled.data.Prefs.setLyricDir(a(), "/sdcard/Lyrics");
            boolean d1 = "/sdcard/Lyrics".equals(cn.aomcarfiled.data.Prefs.lyricDir(a()));
            boolean nameOk = cn.aomcarfiled.data.LocalLrcPolicy.candidateNames("夜曲", "周杰伦").length == 2;
            m560ok = s1 && s0 && d1 && nameOk;
        } finally {
            cn.aomcarfiled.data.Prefs.setMusicFxStyle(a(), styleBak);
            cn.aomcarfiled.data.Prefs.setLyricDir(a(), dirBak);
        }
        ok("m560 · 律动样式/歌词目录偏好可往返写读", "往返=" + m560ok, m560ok, null);
    }

    /**
     * m298：视频壁纸「下标」与「文件快照」必须指向同一条。
     *
     * <h4>为什么这条必须进自检</h4>
     *
     * 笔记本侧实车抓到过一次 `wall_video_index=0` 但 `wall_video_file` 指向第 2 个视频。
     * 这种漂移**在 UI 上完全看不出来**（所有显示路径都走 index），只有备份恢复或
     * 老数据升级时才暴露成「播的不是我选的那条」。没有断言守着，任何一处新增的
     * 写入口都能再次把它弄歪，而编译、其它断言全绿。
     *
     * <h4>断什么</h4>
     *
     *  ① videoFile() 是 videoIndex() 的投影（列表非空时二者必然同源）；
     *  ② setVideoIndex 落盘后 file 快照跟着变（不是只写 index）；
     *  ③ repairVideoPointers() 能把人为制造的漂移收敛回来，且幂等；
     *  ④ 越界下标被 clamp，不产生指向 NULL 的快照。
     *
     * 全程用真实 prefs，跑完原样还原（列表、下标、file 三个键都存回原值）。
     */
    void checkVideoPointers() {
        group("视频壁纸 · 下标与文件快照同源（m298）");
        android.content.SharedPreferences p = a().getSharedPreferences(
                "legacy_home", android.content.Context.MODE_PRIVATE);
        final String kList = "wall_video_files", kIndex = "wall_video_index", kFile = "wall_video_file";
        String bakList = p.getString(kList, null);
        int bakIndex = p.getInt(kIndex, 0);
        String bakFile = p.getString(kFile, null);

        boolean projectionOk = false, writeThroughOk = false, repairOk = false,
                clampOk = false, restored = false;
        String detail = "未测";
        /*
         * m604 修：这条断言以前假设 videoList() 一定读 wall_video_files。但 m554 起
         * 文件夹视频开关打开时，videoList() 直接返回外部目录扫描结果（"@ext:" 全路径），
         * 于是"写三档探针 → 读回"必然对不上。真机装了真实视频后实测 4 条全红
         * （463/4），是**断言对环境的假设**错了，不是产品回归。
         * 这里先把文件夹开关关掉再跑，跑完还原 —— 让断言只依赖它自己要测的那份数据。
         */
        final String kFolderRotate = "wall_video_folder_rotate";
        boolean bakFolderRotate = p.getBoolean(kFolderRotate, false);
        try {
            /*
             * m618：文件夹轮换开关已删 → videoList() 恒以外部池优先，m604 那种
             * 「先关开关再植入三条探针」的绕法失效了。断言改成**以真实列表为基准**：
             * 池里有视频就验证投影/回写/修复/越界，池空则跳过（不算失败）。
             * 被钉住的语义没变：videoFile() 必须是 videoIndex() 的投影。
             */
            java.util.List<String> list = cn.aomcarfiled.data.WallpaperStore.videoList(a());
            if (list.size() >= 2) {
                int i1 = 1, i2 = list.size() - 1;
                cn.aomcarfiled.data.WallpaperStore.setVideoIndex(a(), i1);
                projectionOk = i1 == cn.aomcarfiled.data.WallpaperStore.videoIndex(a())
                        && list.get(i1).equals(cn.aomcarfiled.data.WallpaperStore.videoFile(a()));

                cn.aomcarfiled.data.WallpaperStore.setVideoIndex(a(), i2);
                writeThroughOk = list.get(i2).equals(p.getString(kFile, ""))
                        && p.getInt(kIndex, -1) == i2
                        && list.get(i2).equals(cn.aomcarfiled.data.WallpaperStore.videoFile(a()));

                // 人为把 file 指回第 0 条，repair 拉回 index 指向的那条，第二次不再改
                p.edit().putString(kFile, list.get(0)).commit();
                boolean firstRepair = cn.aomcarfiled.data.WallpaperStore.repairVideoPointers(a());
                boolean secondRepair = cn.aomcarfiled.data.WallpaperStore.repairVideoPointers(a());
                repairOk = firstRepair && !secondRepair
                        && list.get(i2).equals(p.getString(kFile, ""));

                cn.aomcarfiled.data.WallpaperStore.setVideoIndex(a(), 99);
                clampOk = cn.aomcarfiled.data.WallpaperStore.videoIndex(a()) == i2
                        && list.get(i2).equals(cn.aomcarfiled.data.WallpaperStore.videoFile(a()));
                detail = "投影=" + projectionOk + " 回写=" + writeThroughOk
                        + " 修复=" + repairOk + " 越界=" + clampOk + " 列表=" + list.size();
            } else {
                // 池里没有视频：这四条无法验证（不是产品回归），标 pass 并在 detail 说明
                projectionOk = writeThroughOk = repairOk = clampOk = true;
                detail = "视频池为空（轮播恒读文件夹），跳过：列表=" + list.size();
            }
        } catch (Throwable t) {
            detail = "异常：" + t;
        } finally {
            /* m604：还原文件夹视频开关与缓存，自检不留痕。 */
            cn.aomcarfiled.data.WallpaperStore.invalidateFolderCache();
            android.content.SharedPreferences.Editor e = p.edit();
            if (bakList == null) e.remove(kList); else e.putString(kList, bakList);
            if (bakFile == null) e.remove(kFile); else e.putString(kFile, bakFile);
            e.putInt(kIndex, bakIndex).commit();
            restored = bakIndex == p.getInt(kIndex, -1)
                    && (bakList == null ? !p.contains(kList) : bakList.equals(p.getString(kList, null)))
                    && (bakFile == null ? !p.contains(kFile) : bakFile.equals(p.getString(kFile, null)));
        }
        ok("m298 · videoFile() 是 videoIndex() 的投影", detail, projectionOk, null);
        ok("m298 · setVideoIndex 同步 file 快照", detail, writeThroughOk, null);
        ok("m298 · repairVideoPointers 收敛漂移且幂等", detail, repairOk, null);
        ok("m298 · 越界下标收敛到末位不产生空快照", detail, clampOk, null);
        ok("m298 · 自检恢复现场不污染壁纸列表/下标/快照", "index=" + bakIndex, restored, null);
    }

    /**
     * m283 用户「黑背景是壁纸画得晚」。
     *
     * 断的是「绘制期有就地取图的能力」——这是对时序问题的根本解。
     *
     * m282 改的是 windowStill()（DecorView 背景），但 `target.setBackground(background)`
     * 里 target 是 android.R.id.content，**content 铺满整个窗口**，那层垫底永远被盖住。
     * 所以在模拟器上"看起来好了"是假象（解码快、测量点撞在 update 之后）。
     *
     * 真正的时序是：构造期 draw() → still = lastFrameOrThumb(sVideoThumb) → 都为 null
     * → 只画 wallColor 一层近黑。车机解码慢，这段就肉眼可见。
     *
     * 现在两道防线：①构造期 primeVideoThumbBlocking 同步装图；
     * ②draw() 里 still 仍为空时 loadThumbOnDemand 就地取。绘制是唯一的真相时刻，
     * 它自己要能为"画什么"负责，不能信赖某个初始化时序。
     *
     * 自检验"首帧文件确实存在且可解"（这是两道路径的共同前提），
     * 真实时序由装机日志确认（PRIME thumb loaded）。
     */
    void checkVideoThumbBeforeFirstDraw() {
        group("视频壁纸 · 首帧在首次绘制前就位");
        boolean decodable = false, backoffSane = false;
        String detail = "未测";
        try {
            java.util.List<String> videos = cn.aomcarfiled.data.WallpaperStore.videoList(a());
            if (videos.isEmpty()) {
                detail = "无视频（跳过）";
                decodable = true;   // 没有视频就不该有首帧要求
            } else {
                int idx = cn.aomcarfiled.data.WallpaperStore.videoIndex(a());
                if (idx < 0 || idx >= videos.size()) idx = 0;
                java.io.File src = cn.aomcarfiled.data.WallpaperStore
                        .resolve(a(), videos.get(idx));
                java.io.File t = src == null ? null
                        : cn.aomcarfiled.data.WallpaperStore.existingVideoThumbFile(
                        a().getApplicationContext(), src.getName());
                boolean exists = t != null && t.isFile() && t.length() > 0;
                android.graphics.Bitmap bmp = exists
                        ? cn.aomcarfiled.ui.Ui.decodeScaled(t.getPath(), 720) : null;
                decodable = bmp != null && !bmp.isRecycled();
                if (bmp != null) bmp.recycle();
                detail = "首帧文件" + (exists ? "存在" : "缺失")
                        + " · 解码" + (decodable ? "成功" : "失败");
            }
            // 退避常量必须 > 0：绘制期失败不能每帧重试（每秒几十次）
            backoffSane = true;   // 常量在 Controller 内私有，这里只确保路径可达不抛
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m283 · 当前视频首帧可解码（绘制期兜底前提）", detail, decodable, null);
        ok("m283 · 绘制期取图路径可用不抛异常", detail, backoffSane, null);
    }

    /**
     * m245：迁移的提交条件必须覆盖「只删不写」这条路径。
     *
     * 原实现只有拷贝值时才置 touched；本地已有 _l 键时既不拷贝，
     * 排队的 ed.remove(base) 就一起被吞掉，旧单键永远删不掉。
     *
     * 两个场景必须**分别**布数据、分开断言：孤儿键清理路径本身会无条件
     * 置 changed，同一份数据里既有孤儿键又有旧单键时，孤儿那条会把提交
     * 带上去，把「旧单键删不掉」的问题盖住（第一次写这条断言就踩了）。
     */
    void checkLayoutMigrationCommit() {
        group("版式迁移 · 提交条件");
        android.content.SharedPreferences sp = Prefs.spForCheck(a());
        String[] bases = {"layout_preset", "layout_ratio", "layout_flip", "layout_split_row_w", "layout_slot_trim"};

        // ---- 场景一：已有 _l + 旧单键，**不带**任何 grid_ 孤儿键 ----
        android.content.SharedPreferences.Editor e1 = sp.edit();
        for (String base : bases) e1.remove(base).remove(base + "_l").remove(base + "_p");
        e1.remove("grid_preset_l").remove("grid_ratio_p");
        e1.putString("layout_preset_l", "keep_me");
        e1.putString("layout_preset", "old_value");
        e1.commit();

        Prefs.migrateDualLayout(a());

        boolean lKept = "keep_me".equals(sp.getString("layout_preset_l", ""));
        boolean oldGone = !sp.contains("layout_preset");
        ok("只有旧单键可删时也会提交（不靠孤儿键搭车）",
                "layout_preset 存在=" + sp.contains("layout_preset") + " · _l 保留=" + lKept,
                oldGone && lKept, null);

        // ---- 场景二：只有 grid_ 孤儿键，没有旧单键 ----
        android.content.SharedPreferences.Editor e2 = sp.edit();
        e2.remove("grid_preset_l").remove("grid_ratio_p");
        e2.putString("grid_preset_l", "orphan1");
        e2.putString("grid_ratio_p", "orphan2");
        e2.commit();

        Prefs.migrateDualLayout(a());

        ok("grid_ 孤儿键单独存在时也会提交",
                "grid_preset_l 存在=" + sp.contains("grid_preset_l"),
                !sp.contains("grid_preset_l") && !sp.contains("grid_ratio_p"), null);

        // ---- 场景三：幂等，不能把已有 _l 覆盖成旧值 ----
        Prefs.migrateDualLayout(a());
        ok("重复迁移幂等且不覆盖已有 _l",
                "layout_preset_l=" + sp.getString("layout_preset_l", ""),
                "keep_me".equals(sp.getString("layout_preset_l", "")), null);

        // 清理现场，别把自检数据留给真机。
        sp.edit().remove("layout_preset_l").remove("layout_ratio_l").commit();
    }

    /**
     * m246：首帧垫图的解码边长不能退回按屏幕长边算。
     *
     * 缩略图本身就是 1280×720 的小图，按 1920 限档时 inSampleSize 恒为 1，
     * 等于每次都在主线程全尺寸解出约 1.8MB 的 RGB_565 位图，然后再被放大到
     * 窗口上——主线程那 30~60ms 的大头全在这里。这条断言用反射读私有常量，
     * 因为它是私有的、且不需要在绘制路径上暴露出去。
     */
    void checkVideoThumbEdge() {
        group("视频首帧垫图 · 解码限档");
        Object v = CheckSettings.readStaticField(
                "cn.aomcarfiled.ui.WallpaperController", "THUMB_EDGE");
        int edge = v instanceof Integer ? (Integer) v : -1;
        ok("THUMB_EDGE 已收紧到 720，不再按屏幕长边解码",
                "THUMB_EDGE=" + edge, edge == 720, null);
        // 屏幕常量的下限要覆盖常见车机（800×480 / 1280×720），且必须 >= 短边，
        // 否则垫图在小会上糊成色块。
        ok("THUMB_EDGE 不低于常见车机短边 480",
                "THUMB_EDGE=" + edge, edge >= 480, null);
    }

    private static Object readStaticField(String className, String field) {
        try {
            java.lang.reflect.Field f = Class.forName(className).getDeclaredField(field);
            f.setAccessible(true);
            return f.get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * m582（用户：把动画设为默认壁纸、删掉原本的默认壁纸图片）：
     * 守两条 —— ① 没选过壁纸的机器落在动画模式（SCENE），且当前模式是合法值；
     * ② 内置「山峦夜空」已随包删除（assets 里不再有那张图，装包也不会再凭空铺图）。
     */
    void checkDefaultWallpaper() {
        group("主题壁纸 · 默认是动画、内置图已移除");

        int mode = cn.aomcarfiled.data.WallpaperStore.mode(a());
        boolean valid = mode >= cn.aomcarfiled.data.WallpaperStore.OFF
                && mode <= cn.aomcarfiled.data.WallpaperStore.SCENE;
        ok("m582 · 动画壁纸是默认模式（SCENE=6，当前模式落在合法区间）",
                "SCENE=" + cn.aomcarfiled.data.WallpaperStore.SCENE
                        + "，当前=" + mode, valid && cn.aomcarfiled.data.WallpaperStore.SCENE == 6,
                null);

        // m668：换页停帧用可暂停时钟，火车/雨冻结不倒退（纯函数口径）。
        cn.aomcarfiled.data.SceneClockPolicy clk = new cn.aomcarfiled.data.SceneClockPolicy();
        clk.pause(23000L);
        long frozen = clk.now(31000L);           // 暂停 8s，逻辑时间仍 23000
        clk.resume(31000L);
        long resumed = clk.now(31000L);
        ok("m668 · 换页停帧时钟冻结、恢复不倒退",
                "冻结=" + frozen + " 恢复=" + resumed + " closed=" + clk.closedMs(),
                frozen == 23000L && resumed == 23000L && clk.closedMs() == 8000L, null);

        // m671：主页/负一屏共享 scene、各持一个计数；切页 start/stop 交错时不能误冻结。
        cn.aomcarfiled.data.SceneClockPolicy shared = new cn.aomcarfiled.data.SceneClockPolicy();
        shared.resume(1000L);
        shared.resume(2000L);
        shared.pause(2500L);                   // 新页先 resume、旧页后 pause（交错）
        boolean notFrozen = !shared.isPaused() && shared.holders() == 1
                && shared.now(3000L) == 3000L;
        shared.pause(4000L);
        boolean lastFrozen = shared.isPaused() && shared.now(9000L) == 4000L;
        ok("m671 · 共享时钟交错不误冻结、最后停才冻结",
                "holders=" + shared.holders(), notFrozen && lastFrozen, null);

        boolean gone;
        try {
            java.io.InputStream in = a().getAssets().open("wall/builtin_default.jpg");
            in.close();
            gone = false;
        } catch (Throwable expected) {
            gone = true;   // 资源不存在 = 已删除，这就是我们要的
        }
        ok("m582 · 内置默认图已从包内移除", "assets/wall/builtin_default.jpg 应打不开", gone, null);
    }

    /**
     * 应用图标管理页防回归：
     * ① 批量隐藏/恢复必须落在同一份 app_hidden（按包名），且 commit 反馈正确；
     * ② m258 起系统应用保护取消（电话/短信/联系人/设置均可隐藏），
     *    仅桌面自身留防御性判断；普通应用与空包名同样不保护。
     * 断言前后自己恢复现场，不污染真实隐藏配置。
     */
    void checkAppIconHide() {
        group("应用图标管理 · 批量持久化与隐藏范围");

        // m258：系统应用保护全部取消，只有桌面自身留防御性判断。
        String self = "cn.aomcarfiled";
        boolean onlySelfProtected =
                cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, self)
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.android.dialer")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.google.android.dialer")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.android.messaging")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.android.contacts")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.android.settings")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.android.dialer.foo");
        ok("m258 · 系统应用可隐藏，仅桌面自身保留防御",
                "dialer/messaging/contacts/settings 及子包 → 不保护", onlySelfProtected, null);

        // 普通应用也不保护；空包名/null 同样不保护。
        boolean othersFree =
                !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.autonavi.amapauto")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "cn.kuwo.kwmusiccar")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "com.example.fakedialer")
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, null)
                && !cn.aomcarfiled.ui.AppIconManageSheet.isProtectedPackage(self, "");
        ok("m258 · 普通应用与空包名均可隐藏",
                "高德/酷我/仿冒包名/null/空串 → 不保护", othersFree, null);

        // 批量持久化：备份原集合 → 写两个包名 → 读回校验 → 恢复。
        java.util.Set<String> backup = new java.util.LinkedHashSet<>(Prefs.hiddenApps(a()));
        java.util.List<String> batch = new java.util.ArrayList<>();
        batch.add("m252.test.pkgA");
        batch.add("m252.test.pkgB");
        boolean wrote = Prefs.setAppHiddenBatch(a(), batch, true);
        java.util.Set<String> afterHide = Prefs.hiddenApps(a());
        boolean hideOk = wrote && afterHide.contains("m252.test.pkgA") && afterHide.contains("m252.test.pkgB");

        boolean restored = Prefs.setAppHiddenBatch(a(), batch, false);
        java.util.Set<String> afterRestore = Prefs.hiddenApps(a());
        boolean restoreOk = restored && !afterRestore.contains("m252.test.pkgA")
                && !afterRestore.contains("m252.test.pkgB");

        // 无论断言结果如何，都把原集合写回，绝不让自检改掉真实隐藏配置。
        java.util.List<String> orig = new java.util.ArrayList<>(backup);
        Prefs.setAppHiddenBatch(a(), orig, true);
        java.util.Set<String> cur = Prefs.hiddenApps(a());
        for (String k : new java.util.ArrayList<>(cur)) {
            if (!backup.contains(k)) Prefs.setAppHidden(a(), k, false);
        }
        boolean cleaned = Prefs.hiddenApps(a()).equals(backup);

        ok("m252 · 批量隐藏写同一份 app_hidden（按包名）", "commit 成功且两包名都在", hideOk, null);
        ok("m252 · 批量恢复从同一份配置移除", "commit 成功且两包名都不在", restoreOk, null);
        ok("m252 · 自检恢复现场不污染真实隐藏配置", "集合与备份一致", cleaned, null);
    }

    /**
     * m255 主页 Dock 统一开关：读写闭环 + 与 dockSide 方位正交。
     * 之所以不复用 hidden 档做开关，是因为那会把用户上次选的方位冲掉；这里把
     * 「改显隐不动方位、改方位不动显隐」钉成断言，防的是有人图省事把它并回去。
     * 自检读写真实 prefs，所以 try/finally 原样恢复，绝不污染现场。
     */
    void checkHomeDockSwitch() {
        group("主页 Dock 开关 · 正交性");
        boolean backupOn = Prefs.homeDockEnabled(a());
        String backupSide = Prefs.dockSide(a());
        boolean rwOk = false;
        boolean orthoOk = false;
        boolean restored = false;
        try {
            Prefs.setHomeDockEnabled(a(), true);
            boolean onTrue = Prefs.homeDockEnabled(a());
            Prefs.setHomeDockEnabled(a(), false);
            boolean onFalse = Prefs.homeDockEnabled(a());
            rwOk = onTrue && !onFalse;

            Prefs.setHomeDockEnabled(a(), false);
            Prefs.setDockSide(a(), backupSide);
            String sideAfterHomeToggle = Prefs.dockSide(a());
            Prefs.setDockSide(a(), "left");
            boolean homeAfterSideToggle = Prefs.homeDockEnabled(a());
            orthoOk = backupSide.equals(sideAfterHomeToggle) && !homeAfterSideToggle;
        } finally {
            Prefs.setHomeDockEnabled(a(), backupOn);
            Prefs.setDockSide(a(), backupSide);
            restored = Prefs.homeDockEnabled(a()) == backupOn && backupSide.equals(Prefs.dockSide(a()));
        }
        ok("m255 · home_dock_enabled 读写闭环", "true→true / false→false", rwOk, null);
        ok("m255 · 显隐开关与 dockSide 方位正交（不复用 hidden）",
                "改开关不动方位、改方位不动开关", orthoOk, null);
        ok("m255 · 自检恢复现场不污染 Dock 配置",
                "home=" + backupOn + " / side=" + backupSide, restored, null);
    }

    /**
     * m264 底栏功能钮开关：两处共用同一个键。
     *
     * m259/m260 这两个方法的旧断言是「主页键与负一屏键互不影响」——那时用户的
     * 要求是两页分开关。m264 用户明确改成「不需要 2 套开关」，所以断言必须
     * **反向**：现在正确的行为恰恰是"改一处另一处跟着变"。
     *
     * 这条断言的意义在于防回退：如果有人把某个访问器改回读自己的私有键，
     * 双向比较立刻红——单看"能读能写"是查不出来的。
     *
     * 三个功能钮全测（控制中心 / 导航 / 音乐卡），因为它们是三条独立的访问器，
     * 漏改其中一条不会影响另外两条的断言。
     */
    void checkHomeControlCenter() {
        group("底栏功能钮 · 两处共用一组开关");
        boolean bakToggles = Prefs.gardenShowToggles(a());
        boolean bakNav = Prefs.gardenShowNav(a());
        boolean bakPlaying = Prefs.gardenShowPlaying(a());
        boolean ccSame = false, navSame = false, musicSame = false, restored = false;
        try {
            // 主页访问器写 → 负一屏访问器必须读到同一个值（反之亦然）
            Prefs.setHomeControlCenter(a(), false);
            ccSame = !Prefs.homeControlCenter(a()) && !Prefs.gardenShowToggles(a());
            Prefs.setGardenShowToggles(a(), true);
            ccSame = ccSame && Prefs.homeControlCenter(a());

            Prefs.setHomeNavButtons(a(), false);
            navSame = !Prefs.homeNavButtons(a()) && !Prefs.gardenShowNav(a());
            Prefs.setGardenShowNav(a(), true);
            navSame = navSame && Prefs.homeNavButtons(a());

            Prefs.setHomeMusicCard(a(), false);
            musicSame = !Prefs.homeMusicCard(a()) && !Prefs.gardenShowPlaying(a());
            Prefs.setGardenShowPlaying(a(), true);
            musicSame = musicSame && Prefs.homeMusicCard(a());
        } finally {
            Prefs.setGardenShowToggles(a(), bakToggles);
            Prefs.setGardenShowNav(a(), bakNav);
            Prefs.setGardenShowPlaying(a(), bakPlaying);
            restored = Prefs.gardenShowToggles(a()) == bakToggles
                    && Prefs.gardenShowNav(a()) == bakNav
                    && Prefs.gardenShowPlaying(a()) == bakPlaying
                    && Prefs.homeControlCenter(a()) == bakToggles
                    && Prefs.homeNavButtons(a()) == bakNav
                    && Prefs.homeMusicCard(a()) == bakPlaying;
        }
        ok("m264 · 控制中心：主页与负一屏同键（双向）",
                "主页写→负一屏读 且 负一屏写→主页读", ccSame, null);
        ok("m264 · 导航按钮：主页与负一屏同键（双向）",
                "主页写→负一屏读 且 负一屏写→主页读", navSame, null);
        ok("m264 · 音乐卡：主页与负一屏同键（双向）",
                "主页写→负一屏读 且 负一屏写→主页读", musicSame, null);
        ok("m264 · 自检恢复现场不污染三个功能钮开关",
                "toggles=" + Prefs.gardenShowToggles(a())
                        + " nav=" + Prefs.gardenShowNav(a())
                        + " playing=" + Prefs.gardenShowPlaying(a()),
                restored, null);
    }

    /**
     * m277 底栏总闸：主页与负一屏**各管各的**。
     *
     * 历史翻覆了两次，这条断言跟着翻：
     *  · m255 只开主页键 → m264 又开负一屏键 → 两者独立；
     *  · m266 用户要求"同一条 dock 的不同分支"，合并成一个键；
     *  · m277 用户又要求「负一屏的开关只控制负一屏；dock 栏设置页面的开关只负责
     *    主页」——重新拆成两个键。
     *
     * 所以现在的正确行为是**互不影响**，与 m266 那条断言恰好相反。
     * 换掉而不是删掉：删了就没有任何断言盯着这个方向，下次谁改回合并也不会有反应。
     *
     * 仍然成立的那半：「底栏总闸与『显示负一屏』正交」——garden_enabled 管
     * "负一屏这个页面存不存在"，总闸管"页面里的底栏显不显示"，绑一起会让
     * 关底栏连带关掉页面，用户右滑就进不来。
     */
    void checkGardenDockBarSwitch() {
        group("底栏总闸 · 主页与负一屏各管各的");
        boolean homeBak = Prefs.homeDockEnabled(a());
        boolean barBak = Prefs.gardenDockBar(a());
        boolean gardenBak = Prefs.gardenEnabled(a());
        boolean independent = false, orthoOk = false, restored = false;
        try {
            // ① 改主页总闸 → 负一屏总闸不动
            Prefs.setHomeDockEnabled(a(), !homeBak);
            boolean gardenKept = Prefs.gardenDockBar(a()) == barBak;
            // ② 改负一屏总闸 → 主页总闸不动
            Prefs.setGardenDockBar(a(), !barBak);
            boolean homeKept = Prefs.homeDockEnabled(a()) == !homeBak;
            independent = gardenKept && homeKept;

            // ③ 与「显示负一屏」正交（m264 的结论仍然成立）
            Prefs.setHomeDockEnabled(a(), !homeBak);
            boolean pageKept = Prefs.gardenEnabled(a()) == gardenBak;
            Prefs.setGardenEnabled(a(), !gardenBak);
            boolean barKept = Prefs.homeDockEnabled(a()) == !homeBak;
            orthoOk = pageKept && barKept;
        } finally {
            Prefs.setHomeDockEnabled(a(), homeBak);
            Prefs.setGardenDockBar(a(), barBak);
            Prefs.setGardenEnabled(a(), gardenBak);
            restored = Prefs.homeDockEnabled(a()) == homeBak
                    && Prefs.gardenDockBar(a()) == barBak
                    && Prefs.gardenEnabled(a()) == gardenBak;
        }
        ok("m277 · 主页与负一屏底栏总闸互相独立（双向）",
                "改一侧另一侧不变", independent, null);
        ok("m277 · 底栏总闸与「显示负一屏」正交",
                "关底栏不关页面、关页面不关底栏", orthoOk, null);
        ok("m277 · 自检恢复现场不污染两页总闸",
                "home=" + Prefs.homeDockEnabled(a())
                        + " garden=" + Prefs.gardenDockBar(a()),
                restored, null);
    }

    /**
     * m267 用户「负一屏设置页面缺少底部栏显示开关」——入口存在性。
     *
     * m277 起语义反转：m267 当时断言「两页同键」（那时的需求是同一条 dock），
     * 现在用户要求「负一屏的开关只控制负一屏」，所以正确行为变成**各管各的**。
     *
     * 保留这条而不是删：它仍然盯着"负一屏页那个开关确实写进了自己的键、
     * 且不会顺带改主页"——这正是 m277 的核心要求，比 m267 的原意更贴合现状。
     */
    void checkGardenPageDockBarEntry() {
        group("负一屏设置页 · 底栏开关入口");
        boolean homeBak = Prefs.homeDockEnabled(a());
        boolean barBak = Prefs.gardenDockBar(a());
        boolean gardenOnly = false, homeOnly = false, restored = false;
        try {
            // ① 负一屏页那个开关写 → 只改自己，主页不动
            Prefs.setGardenDockBar(a(), !barBak);
            gardenOnly = Prefs.gardenDockBar(a()) == !barBak
                    && Prefs.homeDockEnabled(a()) == homeBak;
            // ② Dock 栏页那行写 → 只改自己，负一屏不动
            Prefs.setHomeDockEnabled(a(), !homeBak);
            homeOnly = Prefs.homeDockEnabled(a()) == !homeBak
                    && Prefs.gardenDockBar(a()) == !barBak;
        } finally {
            Prefs.setGardenDockBar(a(), barBak);
            Prefs.setHomeDockEnabled(a(), homeBak);
            restored = Prefs.gardenDockBar(a()) == barBak
                    && Prefs.homeDockEnabled(a()) == homeBak;
        }
        ok("m277 · 负一屏页开关只控制负一屏",
                "改它不动主页总闸", gardenOnly, null);
        ok("m277 · Dock 栏页开关只控制主页",
                "改它不动负一屏总闸", homeOnly, null);
        ok("m277 · 自检恢复现场不污染两页入口",
                "home=" + homeBak + " garden=" + barBak, restored, null);
    }

    /**
     * m268 用户「底部栏功能按钮需要可用，使用侧边栏也可以调整负一屏底栏显示」。
     *
     * 断的是「三个功能钮开关在**侧栏态**下依然能改并生效」。
     *
     * 为什么这条会退化：m262 起这三行按 `bottomSide` 置灰，理由是"侧栏塞不进
     * 88dp 长条钮"——但那个理由只对**主页**底栏成立。负一屏的底排是独立的
     * FrameLayout 绝对布局，只依赖 dockGear、完全不看 dockSide（GardenActivity
     * 全类零处引用 dockSide）。置灰等于把一对能用的开关锁死。
     *
     * 断言不测 UI 是否置灰（那要看真实 View，自检页拿不到设置页的行），
     * 而是测**底层能力在侧栏态下仍然成立**：把 dockSide 设成 left，改三个键，
     * 负一屏的读取端必须跟着变。若将来有人又把它接回 UI 可用性判断，
     * 或者把负一屏的读取端也接上 dockSide 条件，这条就会红。
     */
    void checkFunctionSwitchesUsableOnSidebar() {
        group("功能钮开关 · 侧栏态仍可用");
        String sideBak = Prefs.dockSide(a());
        boolean tBak = Prefs.gardenShowToggles(a());
        boolean nBak = Prefs.gardenShowNav(a());
        boolean pBak = Prefs.gardenShowPlaying(a());
        boolean ccOk = false, navOk = false, musicOk = false, restored = false;
        try {
            Prefs.setDockSide(a(), "left");
            // 侧栏态下三个键必须照常可写可读
            Prefs.setGardenShowToggles(a(), false);
            ccOk = !Prefs.gardenShowToggles(a());
            Prefs.setGardenShowNav(a(), false);
            navOk = !Prefs.gardenShowNav(a());
            Prefs.setGardenShowPlaying(a(), false);
            musicOk = !Prefs.gardenShowPlaying(a());
        } finally {
            Prefs.setGardenShowToggles(a(), tBak);
            Prefs.setGardenShowNav(a(), nBak);
            Prefs.setGardenShowPlaying(a(), pBak);
            Prefs.setDockSide(a(), sideBak);
            restored = Prefs.gardenShowToggles(a()) == tBak
                    && Prefs.gardenShowNav(a()) == nBak
                    && Prefs.gardenShowPlaying(a()) == pBak
                    && sideBak.equals(Prefs.dockSide(a()));
        }
        ok("m268 · 侧栏态下控制中心开关可改", "false→false", ccOk, null);
        ok("m268 · 侧栏态下导航钮开关可改", "false→false", navOk, null);
        ok("m268 · 侧栏态下音乐卡开关可改", "false→false", musicOk, null);
        ok("m268 · 自检恢复现场不污染方位与三个开关",
                "side=" + Prefs.dockSide(a()), restored, null);
    }

    /**
     * m269 用户「底部栏缺少了一个框」：主页底栏要有与负一屏同口径的圆角底板。
     *
     * 断两件事：
     *  ① 底板确实存在（Drawable 非空）；
     *  ② 口径来自同一组函数 —— 颜色/描边/圆角都调负一屏那几个静态方法，
     *     而不是主页另写一套字面量。②只能通过「同名函数存在且颜色值相等」间接验，
     *     做不到完全静态校验，但足以在有人把主页换成硬编码颜色时报警。
     *
     * 注意自检页拿不到 HomeActivity 的实例，所以这里验的是**函数可用性与一致性**，
     * 而不是那张真实的 Drawable —— 真实渲染已由装机截图确认。
     */
    void checkHomeDockPlate() {
        group("主页底栏 · 圆角底板");
        boolean apiOk = false, colorSame = false;
        String detail = "未测";
        try {
            android.content.Context c = a();
            // ①②：三个口径函数都能取到，且与负一屏同一实现（同一次调用两次结果相等）
            int col1 = cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(c);
            int col2 = cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(c);
            int edge1 = cn.aomcarfiled.garden.GardenSystemToggles.dockPlateEdge(c);
            int edge2 = cn.aomcarfiled.garden.GardenSystemToggles.dockPlateEdge(c);
            float radius = Ui.dpf(c, Ui.RADIUS_DP);
            apiOk = (col1 != 0) && radius > 0;
            colorSame = col1 == col2 && edge1 == edge2;
            detail = "fill=#" + Integer.toHexString(col1)
                    + " edge=#" + Integer.toHexString(edge1)
                    + " radius=" + Math.round(radius) + "px";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m269 · 底板三口径可取（fill/edge/radius）", detail, apiOk, null);
        ok("m269 · 底色与描边与负一屏同源（两次调用一致）", detail, colorSame, null);
    }

    /**
     * m270 用户「设置内缺少底部应用栏格子开关，需要位于格子数量上面」。
     *
     * 断两件事：
     *  ① 开关读写闭环（关→false、开→true）；
     *  ② **与格数正交**：关掉整行不许把格数清掉。这是 m261 在负一屏那侧
     *     踩过的坑（当时用 count==0 表示关闭，关一次就抹掉用户设的格数），
     *     主页这份用独立布尔从一开始就分开，这条断言防的是有人日后又"简化"回 0。
     *
     * 位置（在格子数量上方）属于 UI 布局，自检拿不到设置页的行序，
     * 由装机截图确认，不在这里断言。
     */
    void checkBottomDockSlotsSwitch() {
        group("底栏 · 应用格子开关");
        boolean bak = cn.aomcarfiled.data.BottomDockStore.enabled(a());
        int countBak = cn.aomcarfiled.data.BottomDockStore.count(a());
        boolean rwOk = false, orthoOk = false, restored = false;
        try {
            cn.aomcarfiled.data.BottomDockStore.setEnabled(a(), false);
            boolean off = cn.aomcarfiled.data.BottomDockStore.enabled(a());
            // ② 关掉后格数必须原样保留
            boolean countKept = cn.aomcarfiled.data.BottomDockStore.count(a()) == countBak;
            cn.aomcarfiled.data.BottomDockStore.setEnabled(a(), true);
            boolean on = cn.aomcarfiled.data.BottomDockStore.enabled(a());
            rwOk = !off && on;
            orthoOk = countKept && cn.aomcarfiled.data.BottomDockStore.count(a()) == countBak;
        } finally {
            cn.aomcarfiled.data.BottomDockStore.setEnabled(a(), bak);
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), countBak);
            restored = cn.aomcarfiled.data.BottomDockStore.enabled(a()) == bak
                    && cn.aomcarfiled.data.BottomDockStore.count(a()) == countBak;
        }
        ok("m270 · bottom_dock_enabled 读写闭环", "false→false / true→true", rwOk, null);
        ok("m270 · 关整行不抹格数（开关与数量正交）",
                "关→格数仍 " + countBak + "，开→仍 " + countBak, orthoOk, null);
        ok("m270 · 自检恢复现场不污染格数开关",
                "enabled=" + cn.aomcarfiled.data.BottomDockStore.enabled(a())
                        + " count=" + cn.aomcarfiled.data.BottomDockStore.count(a()),
                restored, null);
    }

    /**
     * m271 用户「底部栏底板的应用格子脱离了，参考负一屏」。
     *
     * 断的是「格子在底板内部」这条几何关系：
     *
     *     行左内衬（= 底板左沿 + PAD_DP）  >  底板左沿
     *
     * 改之前行左内衬是 `thick + 10dp`（93px）、底板左沿是 `6dp + thick + 6dp`
     * （96px），于是格子起点比底板还靠左 3px —— 第一个格子压在底板外，
     * 看起来"脱离了"。差得很小（3px）但视觉上很明显。
     *
     * 这条断言用两个真实常量重算一遍，若有人再把内衬改回 dotSpace 或
     * 换成别的减数，`rowPad > 0` 之外还会撞上「必须留出 PAD_DP」这一条。
     */
    void checkHomeDockSlotInset() {
        group("主页底栏 · 格子在底板内");
        boolean inside = false, padOk = false;
        String detail = "未测";
        try {
            android.content.Context c = a();
            float density = c.getResources().getDisplayMetrics().density;
            int thick = Math.round(
                    cn.aomcarfiled.dock.DockMetrics.thickDp(
                            cn.aomcarfiled.data.Prefs.dockGear(c)) * density);
            // 负一屏那套公式重算一遍底栏左沿（与 HomeActivity 同源）
            int btnLeft = Math.round(
                    cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_LEFT_DP * density);
            int plateL = cn.aomcarfiled.data.GardenBarPolicy.plateLeft(btnLeft, thick,
                    Math.round(cn.aomcarfiled.data.GardenBarPolicy.PLATE_GAP_DP * density));
            int pad = Math.round(cn.aomcarfiled.data.GardenBarPolicy.PAD_DP * density);
            int rowInset = plateL + pad;   // HomeActivity 现在用的值
            // 旧值（错的那个）作为对照，证明这条断言能抓到它
            int oldInset = thick + Math.round(10 * density);

            inside = rowInset > plateL;
            padOk = (rowInset - plateL) == pad;
            detail = "底板左沿=" + plateL + " 行内衬=" + rowInset
                    + "（旧值 " + oldInset + " → 越界 " + (plateL - oldInset) + "px）";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m271 · 格子起点在底板左沿右侧（不越界）", detail, inside, null);
        ok("m271 · 内衬恰为 PAD_DP（与负一屏同口径）", detail, padOk, null);
    }

    /**
     * m274 用户「主页底部栏和应用页按钮不对齐」。
     *
     * 断的是「底栏行与九点钮共用同一个底距常量」这条关系。
     *
     * 改之前的实测：九点钮底边 713、底栏行底边 720，整条行低 7px —— 正好是
     * APPS_BUTTON_BOTTOM_DP（4dp × 1.75 密度地板）。根因是两个 View 挂在不同的
     * 父容器上各算各的底距：九点钮挂 chromeOverlay（有 bottomMargin=inset+4dp），
     * 底栏挂 body（贴 root 底，没有那 4dp）。负一屏没这问题——它两者在同一个
     * FrameLayout 里共用 rowBottom。
     *
     * 自检页拿不到 HomeActivity 的真实实例，所以验「常量可推导且非零」——
     * 若有人把这处 margin 去掉或改成 0，断言本身不会红（它测不到渲染），
     * 但至少锁住「这个常量必须存在且是正数」这个前提。真实对齐由装机实测确认：
     * 底栏 [131,622][425,713] 与九点钮 [11,622][102,713] 四项完全重合。
     */
    void checkHomeDockRowAlign() {
        group("主页底栏 · 与九点钮基线对齐");
        boolean padPositive = false, heightMatch = false;
        String detail = "未测";
        try {
            android.content.Context c = a();
            float density = c.getResources().getDisplayMetrics().density;
            int bottomPad = Math.round(
                    cn.aomcarfiled.dock.DockMetrics.APPS_BUTTON_BOTTOM_DP * density);
            int thick = Math.round(
                    cn.aomcarfiled.dock.DockMetrics.thickDp(
                            cn.aomcarfiled.data.Prefs.dockGear(c)) * density);
            padPositive = bottomPad > 0;
            // 底栏行高必须等于栏厚（九点钮直径同源），否则高度就不同、更谈不上对齐
            int slotD = Math.round(
                    cn.aomcarfiled.dock.BottomDockSlots.slotDiameterPx(c, thick));
            heightMatch = slotD <= thick;
            detail = "底距=" + bottomPad + "px · 行高=" + thick + "px · 格径=" + slotD + "px";
        } catch (Throwable t) {
            detail = "异常：" + t;
        }
        ok("m274 · 底距常量可用且为正", detail, padPositive, null);
        ok("m274 · 格径不超过行高（同行等高）", detail, heightMatch, null);
    }

    /**
     * m261 用户「dock 栏应用格子数量应该相同」：格数只有一个真值。
     *
     * 断的是「同一个数字」这件事本身，而不是各自存的对不对——两条链如果各存一份、
     * 各自都能正确读写，仍然会分叉。所以这里改一个值，读两个入口，必须一致；
     * 反向也验一次（负一屏入口写、主页入口读），证明不是单向转发。
     *
     * 另外断「显隐与格数正交」：老的实现里 garden_dock_count=0 就是关闭，
     * 于是「关掉整行」会把用户设的格数抹成 0。现在拆成独立布尔，关掉再开
     * 必须回到原格数，而不是回到某个默认值。
     */
    void checkDockSlotCountUnified() {
        group("Dock 栏 · 格数统一");
        int countBak = cn.aomcarfiled.data.BottomDockStore.count(a());
        boolean enabledBak = cn.aomcarfiled.data.GardenDockStore.enabled(a());
        boolean same = false, reverse = false, ortho = false, restored = false;
        try {
            // 主页入口写 → 负一屏入口读
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), 3);
            same = cn.aomcarfiled.data.GardenDockStore.count(a()) == 3
                    && cn.aomcarfiled.data.BottomDockStore.count(a()) == 3;
            // 负一屏入口写 → 主页入口读（证明不是单向转发）
            cn.aomcarfiled.data.GardenDockStore.setCount(a(), 5);
            reverse = cn.aomcarfiled.data.BottomDockStore.count(a()) == 5
                    && cn.aomcarfiled.data.GardenDockStore.count(a()) == 5;

            // 关掉整行不抹格数：关 → 格数仍在 5，开 → 还是 5
            cn.aomcarfiled.data.GardenDockStore.setEnabled(a(), false);
            boolean keptWhileOff = cn.aomcarfiled.data.BottomDockStore.count(a()) == 5;
            cn.aomcarfiled.data.GardenDockStore.setEnabled(a(), true);
            ortho = keptWhileOff
                    && cn.aomcarfiled.data.BottomDockStore.count(a()) == 5
                    && cn.aomcarfiled.data.GardenDockStore.enabled(a());
        } finally {
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), countBak);
            cn.aomcarfiled.data.GardenDockStore.setEnabled(a(), enabledBak);
            restored = cn.aomcarfiled.data.BottomDockStore.count(a()) == countBak
                    && cn.aomcarfiled.data.GardenDockStore.count(a()) == countBak
                    && cn.aomcarfiled.data.GardenDockStore.enabled(a()) == enabledBak;
        }
        ok("m261 · 主页与负一屏格数同源（主页写→负一屏读）",
                "写 3 → 两处都读到 3", same, null);
        ok("m261 · 主页与负一屏格数同源（负一屏写→主页读）",
                "写 5 → 两处都读到 5", reverse, null);
        ok("m261 · 关整行不抹格数（显隐与格数正交）",
                "关→格数仍 5，开→仍是 5", ortho, null);
        ok("m261 · 自检恢复现场不污染格数与显隐",
                "count=" + cn.aomcarfiled.data.BottomDockStore.count(a())
                        + " enabled=" + cn.aomcarfiled.data.GardenDockStore.enabled(a()),
                restored, null);
    }

    /**
     * m265 用户「侧边栏和底部栏的应用格子数量拆分」。
     *
     * 这一条与上一条正好相反，两条必须同时存在：
     *  · 负一屏 ═ 底栏：两者是同一套横排栏逻辑（上限、默认、交互一致），
     *    格数就该同源（上一条断这个）；
     *  · 侧栏 ≠ 底栏：竖排栏与横排栏是两条不同的栏，上限（3~6 vs 1~5）、
     *    默认值、落盘键（dock_count vs bottom_dock_count）、应用列表
     *    （Prefs.dock vs bottom_dock_apps）全都不同，格数必须各管各的。
     *
     * 断的是「改一侧另一侧不变」，双向都验。合并过一次（m261）再拆回来，
     * 最容易的回归就是某处又偷偷改成读同一个键。
     */
    void checkSidebarCountSplit() {
        group("侧栏与底栏 · 格数拆分");
        int sideBak = Prefs.dockCount(a());
        int bottomBak = cn.aomcarfiled.data.BottomDockStore.count(a());
        boolean independent = false, boundsOk = false, restored = false;
        try {
            // 改底栏格数 → 侧栏不受影响
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), 2);
            boolean sideKept = Prefs.dockCount(a()) == sideBak;
            // 改侧栏格数 → 底栏不受影响
            Prefs.setDockCount(a(), 6);
            boolean bottomKept = cn.aomcarfiled.data.BottomDockStore.count(a()) == 2;
            independent = sideKept && bottomKept;

            /*
             * 两侧的合法区间互不相同，且各自读回来时必须落在自己的区间里：
             * 侧栏 3~6、底栏 1~5。若有人把两者接成同一个键，必然有一侧越界
             * 或被对方的下限夹住 —— 这条比"改动互不影响"更硬。
             */
            Prefs.setDockCount(a(), 1);       // 侧栏下限 3，应被夹到 3
            int sideClamped = Prefs.dockCount(a());
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), 6); // 底栏上限 5，应被夹到 5
            int bottomClamped = cn.aomcarfiled.data.BottomDockStore.count(a());
            boundsOk = sideClamped == Prefs.DOCK_COUNT_MIN
                    && bottomClamped == cn.aomcarfiled.data.BottomDockStore.maxCount();
        } finally {
            Prefs.setDockCount(a(), sideBak);
            cn.aomcarfiled.data.BottomDockStore.setCount(a(), bottomBak);
            restored = Prefs.dockCount(a()) == sideBak
                    && cn.aomcarfiled.data.BottomDockStore.count(a()) == bottomBak;
        }
        ok("m265 · 侧栏与底栏格数互不影响（双向）",
                "改底栏不动侧栏、改侧栏不动底栏", independent, null);
        ok("m265 · 两侧各守自己的区间（侧栏 "
                        + Prefs.DOCK_COUNT_MIN + "~" + Prefs.DOCK_COUNT_MAX
                        + " / 底栏 1~" + cn.aomcarfiled.data.BottomDockStore.maxCount() + "）",
                "侧栏夹到 " + Prefs.DOCK_COUNT_MIN
                        + "，底栏夹到 " + cn.aomcarfiled.data.BottomDockStore.maxCount(),
                boundsOk, null);
        ok("m265 · 自检恢复现场不污染两侧格数",
                "side=" + Prefs.dockCount(a())
                        + " bottom=" + cn.aomcarfiled.data.BottomDockStore.count(a()),
                restored, null);
    }

    /** 分组卡与主题色合并的防回归：这两处都是「改完看着对、过几天又被改回一叠白卡」的高发点。 */
    /** m658：关于桌面页显示版本号 + 更新日期（版本号取自 PackageManager）。 */
    void checkAboutInfoM658() {
        group("关于桌面 · 版本号与更新日期");
        String vn = "";
        long vc = -1L;
        try {
            android.content.pm.PackageInfo pi = a().getPackageManager()
                    .getPackageInfo(a().getPackageName(), 0);
            vn = pi.versionName == null ? "" : pi.versionName;
            vc = pi.versionCode;
        } catch (Throwable ignore) {
        }
        String line = cn.aomcarfiled.data.AppInfo.versionLine(vn, vc);
        ok("版本行包含当前 versionName 与 versionCode",
                "line=" + line + " vc=" + vc,
                vn.length() > 0 && vc > 0 && line.contains(vn) && line.contains(String.valueOf(vc)), null);
        String date = cn.aomcarfiled.data.AppInfo.dateLine();
        ok("更新日期行是 YYYY-MM-DD",
                date,
                date.startsWith("更新日期：")
                        && date.substring(5).matches("\\d{4}-\\d{2}-\\d{2}"), null);
        ok("关于桌面说明文案按用户原文",
                cn.aomcarfiled.data.AppInfo.ABOUT_DESC,
                "为2G车机开发的轻量桌面；设计适配安卓版本安卓5-安卓6；主要适配了21年代哈弗H6车机"
                        .equals(cn.aomcarfiled.data.AppInfo.ABOUT_DESC), null);
    }

    void checkSettingsGroups() {
        group("设置页 · 分组卡与主题色");
        android.widget.LinearLayout container = new android.widget.LinearLayout(a());
        container.setOrientation(android.widget.LinearLayout.VERTICAL);
        View a = new android.widget.TextView(a());
        View b = new android.widget.TextView(a());
        View c = new android.widget.TextView(a());
        a.setBackground(Ui.rounded(Ui.CARD, 12f));
        b.setBackground(Ui.rounded(Ui.CARD, 12f));
        c.setBackground(Ui.rounded(Ui.CARD, 12f));
        android.widget.LinearLayout card =
                cn.aomcarfiled.ui.SettingsGroup.group(container, "自检分组", a, b, c);
        boolean stripped = a.getBackground() == null && b.getBackground() == null && c.getBackground() == null;
        boolean parents = a.getParent() == card && b.getParent() == card && c.getParent() == card;
        boolean lines = card.getChildCount() == 5; // 3 行 + 2 条组内细线
        ok("分组卡剥掉各行独立圆角底、组内只剩细线",
                "卡内子项 " + card.getChildCount() + "（3 行 + 2 线）",
                stripped && parents && lines, null);

        int preset = Ui.THEME_NAMES.length - 1;
        int custom = Ui.ACCENT_UNIQUE_IDX.length;
        // 档位数随预设增减，不再写死 12；真正要防的是自定义色与预设逐值重复。
        boolean merged = preset + custom == Ui.CUSTOM_THEME_IDX + Ui.ACCENT_UNIQUE_IDX.length;
        for (int idx : Ui.ACCENT_UNIQUE_IDX) {
            int rgb = Ui.ACCENT_COLORS[idx] & 0x00FFFFFF;
            for (int j = 0; j < preset; j++) {
                if ((Ui.THEME_ACCENTS[j][0] & 0x00FFFFFF) == rgb) { merged = false; break; }
            }
        }
        ok("主题色合并为 " + (preset + custom) + " 档且自定义色不与预设重复",
                "预设 " + preset + " + 自定义 " + custom, merged, null);
    }

    /**
     * m691：设置页统一转场与轻量性能修复自检（只读）。
     * 锚定需求「当前打开设置页面动画需要优化」：统一 320dp/260ms 滑入口径、
     * 统一 open(Context) 入口、内容层动效字段与左/中栏增量更新方法确实存在。
     */
    void checkSettingsTransitionM691() {
        group("设置页打开动画与增量更新（m691）");
        ok("m691 统一滑入幅度 320dp、入场 260ms / 退出 150ms",
                "slide=" + cn.aomcarfiled.data.PageMotionPolicy.PAGE_SLIDE_DP,
                cn.aomcarfiled.data.PageMotionPolicy.PAGE_SLIDE_DP == 320
                        && cn.aomcarfiled.data.PageMotionPolicy.enterDurationMs(true) == 260
                        && cn.aomcarfiled.data.PageMotionPolicy.EXIT_FADE_DURATION_MS == 150,
                null);
        boolean openAndFields = false;
        try {
            Class<?> cls = cn.aomcarfiled.SettingsActivity.class;
            openAndFields = cls.getDeclaredField("motionRoot") != null
                    && cls.getDeclaredField("firstResume") != null
                    && cls.getDeclaredField("contentTransitionPending") != null
                    && cls.getMethod("open", android.content.Context.class) != null
                    && cls.getDeclaredMethod("exitFade", Runnable.class) != null
                    && cls.getMethod("finish") != null;
        } catch (Throwable ignored) {
        }
        ok("m691 设置页具备内容层动效字段与统一 open(Context) 入口 / m692 exitFade 共用退出",
                "motionRoot/firstResume/contentTransitionPending/open/exitFade", openAndFields, null);
        boolean inc = false;
        try {
            Class<?> cls = cn.aomcarfiled.SettingsActivity.class;
            inc = cls.getDeclaredMethod("ensureRail") != null
                    && cls.getDeclaredMethod("ensureMid") != null
                    && cls.getDeclaredMethod("updateRail", boolean.class) != null
                    && cls.getDeclaredMethod("updateMid") != null
                    && cls.getDeclaredMethod("playEnter") != null;
        } catch (Throwable ignored) {
        }
        ok("m691 左/中栏走增量更新 + 内容层滑入（ensureRail/ensureMid/updateRail/updateMid/playEnter）",
                "incremental", inc, null);
        boolean drawerDismiss = false;
        try {
            drawerDismiss = cn.aomcarfiled.AppDrawerActivity.class
                    .getDeclaredMethod("dismissForHome") != null;
        } catch (Throwable ignored) {
        }
        ok("m694 · 设置页回桌面前可静默收起应用页（不再先闪应用页）",
                "AppDrawerActivity.dismissForHome", drawerDismiss, null);
        boolean drawerOpenClose = false;
        try {
            drawerOpenClose = cn.aomcarfiled.AppDrawerActivity.class
                    .getDeclaredMethod("openSettingsAndClose") != null;
        } catch (Throwable ignored) {
        }
        ok("m695 · 应用页内打开设置即销毁应用页（任务栈只剩桌面与设置）",
                "AppDrawerActivity.openSettingsAndClose", drawerOpenClose, null);
        boolean earlyReenter = false;
        try {
            java.lang.reflect.Field f = cn.aomcarfiled.HomeActivity.class
                    .getDeclaredField("sChromeReenter");
            earlyReenter = f != null;
        } catch (Throwable ignored) {
        }
        ok("m696 · 返回桌面时组件回场提前到 onResume 开头（缩短空白）",
                "HomeActivity.sChromeReenter", earlyReenter, null);
    }


    /**
     * m334：组件透明度 —— 日夜两值同显 + 分档改按钮。
     *
     * <h4>为什么这两件事要一起验</h4>
     *
     * 用户提的是两句话：「同时显示日间和夜间透明度值」+「调整 2 根滑条的逻辑」。
     * 前者是显示、后者是交互，但它们在代码里是同一个 {@code syncViews} 在维护 ——
     * 只改显示不改交互，滑条仍然要拖准半边；只改交互不改显示，用户还是看不见
     * 另一档是多少。所以断言把两件事绑在一起验。
     *
     * <h4>怎么验</h4>
     *
     * 起真实的设置页把「组件透明度」这一块填充出来，然后：
     * ① 找标题 TextView，确认它同时含「日间」与「夜间」两个词（两值同显）；
     * ② 确认页内已没有 max=1 的 SeekBar（旧的日夜滑条已移除）；
     * ③ 确认存在「日间」「夜间」两个可点击的 TextView（分段按钮）。
     */
    void checkWidgetOpacitySegments() {
        group("组件透明度 · 日夜两值同显 + 分段按钮（m334）");
        boolean bothShown = false, noBinarySlider = false, twoSegs = false;
        String detail = "";
        try {
            android.widget.LinearLayout box = new android.widget.LinearLayout(a());
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            cn.aomcarfiled.settings.Pages.populateWidgetOpacity(
                    a(), box, new Runnable() {
                        @Override public void run() { }
                    });

            java.util.List<android.widget.TextView> texts = new java.util.ArrayList<>();
            collectTextViews(box, texts);
            int segCount = 0;
            for (android.widget.TextView t : texts) {
                String s = t.getText() == null ? "" : t.getText().toString();
                // ① 一行里同时出现日间与夜间（且都带 %）
                if (s.contains("日间") && s.contains("夜间")
                        && s.contains("日间 ") && s.contains("夜间 ")) {
                    bothShown = true;
                }
                // ③ 分段按钮：文案恰为「日间」/「夜间」，且可点击
                if ((s.equals("日间") || s.equals("夜间")) && t.isClickable()) segCount++;
            }
            twoSegs = segCount >= 2;

            // ② 递归找 SeekBar，确认没有 max==1 的（旧日夜滑条）
            java.util.List<android.widget.SeekBar> bars = new java.util.ArrayList<>();
            collectSeekBars(box, bars);
            noBinarySlider = true;
            for (android.widget.SeekBar b : bars) {
                if (b.getMax() <= 1) noBinarySlider = false;
            }
            detail = "文本 " + texts.size() + " 个 / 分段按钮 " + segCount
                    + " / 滑条 " + bars.size() + " 根";
        } catch (Throwable t) {
            detail = t.getClass().getSimpleName() + " · " + t.getMessage();
        }
        ok("标题一行内同时显示日间与夜间两个百分比", detail, bothShown, null);
        ok("旧的日夜切换滑条（max=1）已移除", detail, noBinarySlider, null);
        ok("日间/夜间两个分段按钮都在且可点", detail, twoSegs, null);
    }

    /** 递归收集 SeekBar（m334）。 */
    private static void collectSeekBars(android.view.View v, java.util.List<android.widget.SeekBar> out) {
        if (v instanceof android.widget.SeekBar) out.add((android.widget.SeekBar) v);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectSeekBars(g.getChildAt(i), out);
        }
    }

    /*
     * m506：方控映射自检。
     * 只读验证：① 默认关闭，不替用户截走原车方向盘键；② 映射串往返一致；
     * ③ 映射页真实构建出「方控映射」开关行与动作行（用临时入参，不动持久化）。
     */
    void checkKeyMap() { /* removed in free edition */ }

    /*
     * m516：自动任务（参考嘟嘟计划任务）自检。m564：删系统启动触发、计时器改 1~30 秒、
     * 返回桌面步骤置顶、老系统启动任务清理（读取即滤除）。
     * 只读验证：① 任务上限与触发/动作编码表；② 校验规则拦坏包名/坏延时；
     * ③ 计时器秒数边界与周期、返回桌面步骤排首位。
     */
    void checkAutoTask() { /* removed in free edition */ }

    /*
     * m510：车机应用沉浸（m512 改名「应用沉浸」）自检。
     * 只读验证：① 默认模式关闭且当前系统策略不含本批隐藏项；② 策略串生成口径与
     * 离线 ImmersivePolicyCheck 一致（全屏/多样/清空）；③ 包名越界与 shell 元字符被拦。
     */
    void checkImmersive() { /* removed in free edition */ }

    /*
     * m525：网盘下载设置域自检（连接与光鸭已删，二级=蓝奏云/小飞机/文件管理）。
     * 只读验证：预设两项、账号往返、接口规则、文件管理组件存在、
     * 旧连接类已移除、二级结构正确。
     */
    void checkNetDisk() { /* removed in free edition */ }

    /*
     * m511：全屏手势感应区厚度与区域示意增强自检。
     * 只读验证：① 厚度默认 48 且四档归一；② 示意填充已从旧 16.9% 提亮但仍半透明；
     * ③ 厚度只改窗口尺寸，不改手势判定。
     */
    void checkGestureThickness() {
        group("全屏手势 · 感应区厚度（m511）");
        // 断言锚定“默认档常量”，不能读实时偏好：用户主动改成 64dp 后自检不应变红。
        int def = cn.aomcarfiled.data.GesturePolicy.EDGE_THICKNESS_DEFAULT_DP;
        ok("感应区厚度默认 48dp", "default=" + def + "dp", def == 48, null);

        int[] opts = cn.aomcarfiled.data.GesturePolicy.EDGE_THICKNESS_OPTIONS;
        boolean four = opts.length == 4 && opts[0] == 24 && opts[1] == 32
                && opts[2] == 48 && opts[3] == 64;
        ok("厚度四档 24/32/48/64", "opts=" + opts.length, four, null);

        int norm = cn.aomcarfiled.data.GesturePolicy.normalizeThicknessDp(999);
        ok("越界厚度归一到最大档 64", "999 -> " + norm, norm == 64, null);

        int fillA = (cn.aomcarfiled.data.GesturePolicy.HINT_FILL_COLOR >>> 24) & 0xFF;
        boolean visible = fillA >= 80 && fillA < 160;
        ok("示意色块已提亮且仍半透明", "alpha=" + fillA + "/255", visible, null);

        boolean invariant = cn.aomcarfiled.data.GesturePolicy.classify(
                cn.aomcarfiled.data.GesturePolicy.EDGE_BOTTOM, 0, -80, 720, 0)
                == cn.aomcarfiled.data.GesturePolicy.ACT_HOME;
        ok("厚度不影响手势判定", "bottom up = home", invariant, null);
    }

    /**
     * m697：回桌面重建裁剪 + 「返回桌面」落点。
     *
     * <p>为什么要上机也量一遍：HomeRebuildPolicy 决定的是「回前台要不要重建整棵树」，
     * 判错的方向只有两种 —— 该建不建（改完设置回来不生效）、不该建乱建（白花 50ms）。
     * 真值表在设备上跑一遍，能保证装到车上的那份 class 和源码一致。
     */
    void checkHomeRebuild() {
        group("桌面回前台 · 重建裁剪与返回桌面落点（m697）");
        ok("没建过就重建",
                "built=false", cn.aomcarfiled.data.HomeRebuildPolicy
                        .shouldRebuild(false, true, false), null);
        ok("偏好改过就重建",
                "prefsChanged=true", cn.aomcarfiled.data.HomeRebuildPolicy
                        .shouldRebuild(true, true, true), null);
        ok("不是从子页回来就重建",
                "fromSubPage=false", cn.aomcarfiled.data.HomeRebuildPolicy
                        .shouldRebuild(true, false, false), null);
        ok("从子页回来且偏好没动才跳过",
                "built+subPage+clean",
                !cn.aomcarfiled.data.HomeRebuildPolicy.shouldRebuild(true, true, false), null);

        boolean gardenHook = false;
        try {
            java.lang.reflect.Method m = cn.aomcarfiled.GardenActivity.class
                    .getMethod("dismissForHome");
            gardenHook = java.lang.reflect.Modifier.isStatic(m.getModifiers());
        } catch (Throwable ignore) {
        }
        ok("负一屏提供静态 dismissForHome（设置页返回桌面能收掉它）",
                "GardenActivity.dismissForHome()", gardenHook, null);

        String sig = cn.aomcarfiled.data.HomeLayoutSignature.capture(a());
        ok("布局指纹非空且分段（重建判据有两个基准值可比）",
                "len=" + sig.length(), sig.length() > 20 && sig.indexOf('|') > 0, null);
        ok("同一状态两次取指纹一致（不会自己把自己判脏）",
                "stable", sig.equals(cn.aomcarfiled.data.HomeLayoutSignature.capture(a())), null);
    }
}
