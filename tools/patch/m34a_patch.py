# -*- coding: utf-8 -*-
# m34：①负一屏壁纸切换手势+视频去轮播+图片轮播保留 ②音量钮 25% 循环+滑条弹层
#      ③音乐卡无封面音符占位 ④系统组件高度对齐格子+间距紧缩
import os

def patch(p, edits):
    raw = open(p, 'rb').read().decode('utf-8')
    crlf0 = raw.count('\r\n'); bare0 = raw.count('\n') - crlf0
    style = '\r\n' if crlf0 > bare0 else '\n'
    s = raw.replace('\r\n', '\n')
    for old, new, cnt in edits:
        if new in s and old not in s:
            continue
        found = s.count(old)
        assert found == cnt, p + ': ' + old[:50] + ' 命中 ' + str(found) + ' 期望 ' + str(cnt)
        s = s.replace(old, new)
    open(p, 'wb').write(s.replace('\n', style).encode('utf-8'))
    print('[OK]', p)

R = os.path.dirname(os.path.abspath(__file__))

# ========== 1) VideoWallpaper：删视频自动轮播（视频不轮播） ==========
VW = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/ui/VideoWallpaper.java')
patch(VW, [
    # rotate handler/tick 字段删除
    ('''    private final android.os.Handler rotate = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable rotateTick = new Runnable() {
        @Override public void run() {
            if (!active || !cn.wayecai.leghome.data.WallpaperStore.videoRotate(host.getContext())) return;
            switchBy(1);
            rotate.postDelayed(this, cn.wayecai.leghome.data.WallpaperStore
                    .intervalSeconds(host.getContext()) * 1000L);
        }
    };
''', '''    // m34：视频不再自动轮播（用户要求「视频不需要轮播」）——手动切换走
    // 桌面 SlotGrid 手势 / 负一屏手势（GardenView.onWallpaperSwitch）。
''', 1),
    # resume 里的轮播调度删除
    ('''        rotate.removeCallbacks(rotateTick);
        if (cn.wayecai.leghome.data.WallpaperStore.videoList(host.getContext()).size() > 1
                && cn.wayecai.leghome.data.WallpaperStore.videoRotate(host.getContext())) {
            rotate.postDelayed(rotateTick, cn.wayecai.leghome.data.WallpaperStore
                    .intervalSeconds(host.getContext()) * 1000L);
        }
    }''',
'''    }''', 1),
    # pause 里的 rotate 清理删除
    ('''    void pause() {
        active = false;
        rotate.removeCallbacks(rotateTick);''',
'''    void pause() {
        active = false;''', 1),
    # 注释更新
    ('''    /** 手势/轮播切换：列表内循环偏移后换文件重开（delta = ±1）。 */''',
'''    /** m34：手势手动切换视频（delta = ±1）；自动轮播已按用户要求移除。 */''', 1),
])

# ========== 2) WallpaperStore：ROTATE 图片轮播支持手动偏移 ==========
WS = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/data/WallpaperStore.java')
patch(WS, [
    ('''    public static int videoIndex(Context c) {''',
'''    /** m34：图片轮播的手动切换偏移（负一屏/桌面上滑=下一张、下滑=上一张）。
     *  自动轮播按 elapsed 取模推进，偏移在其上叠加——手势切一张，自动轮播继续走。 */
    public static int rotateShift(Context c) {
        return prefs(c).getInt("wall_rotate_shift", 0);
    }

    public static void setRotateShift(Context c, int delta) {
        prefs(c).edit().putInt("wall_rotate_shift",
                prefs(c).getInt("wall_rotate_shift", 0) + delta).apply();
    }

    public static int videoIndex(Context c) {''', 1),
])

# ========== 3) WallpaperController：refreshNow 公开（手动切图即刻重载） ==========
WC = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/ui/WallpaperController.java')
patch(WC, [
    ('''    public void resume() {
        if (destroyed) return;
        active = true;
        main.removeCallbacks(tick);
        tick.run();
    }''',
'''    public void resume() {
        if (destroyed) return;
        active = true;
        main.removeCallbacks(tick);
        tick.run();
    }

    /** m34：手动切图后立即重载当前壁纸（不等下一个 tick）。 */
    public void refreshNow() {
        if (destroyed) return;
        main.removeCallbacks(tick);
        tick.run();
    }''', 1),
])

# ========== 4) GardenView：空白处纵向滑动手势 → 壁纸切换回调 ==========
GV = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/garden/GardenView.java')
patch(GV, [
    ('''    public interface DragListener {''',
'''    /** m34：负一屏空白处纵向滑动切壁纸（上滑=下一张、下滑=上一张；视频模式切视频）。 */
    public interface WallpaperSwitchListener { void onWallpaperSwitch(int direction); }

    public interface DragListener {''', 1),
    ('''    public DragListener dragListener;
''', '''    public DragListener dragListener;
    private WallpaperSwitchListener wallSwitchListener;
    private float wallDownX, wallDownY;
''', 1),
    ('''    public void setWallpaper(Bitmap b) {''',
'''    /** m34：宿主接壁纸切换回调（GardenActivity 分发到 WallpaperController）。 */
    public void setWallpaperSwitchListener(WallpaperSwitchListener l) { wallSwitchListener = l; }

    public void setWallpaper(Bitmap b) {''', 1),
    # ACTION_UP：纵向滑动判定（退出拖拽是横向 dx，纵向 dy 不冲突）
    ('''                if (exitDragging) {
                    exitDragging = false;
                    if (dragListener != null) dragListener.onRelease(back);
                    else if (back && homeAction != null) homeAction.run();
                    return true;
                }
                exitDx = 0f;''',
'''                if (exitDragging) {
                    exitDragging = false;
                    if (dragListener != null) dragListener.onRelease(back);
                    else if (back && homeAction != null) homeAction.run();
                    return true;
                }
                // m34：纵向滑动切壁纸——只在纵向显著大于横向时触发，不与左滑退出冲突
                float dyWall = e.getRawY() - downY;
                float dxWall = e.getRawX() - downX;
                float switchMin = Ui.dp(getContext(), 72);
                if (Math.abs(dyWall) > switchMin && Math.abs(dyWall) > Math.abs(dxWall) * 1.4f
                        && wallSwitchListener != null) {
                    wallSwitchListener.onWallpaperSwitch(dyWall < 0 ? 1 : -1);
                    return true;
                }
                exitDx = 0f;''', 1),
])

# ========== 5) GardenActivity：接手势回调 + 音量条改横条定位 ==========
GA = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/GardenActivity.java')
patch(GA, [
    # 壁纸切换手势分发
    ('''        wallpaperController = new cn.wayecai.leghome.ui.WallpaperController(this, page, 0f);''',
'''        wallpaperController = new cn.wayecai.leghome.ui.WallpaperController(this, page, 0f);
        // m34：负一屏空白处纵向滑动切壁纸——视频模式切视频（手动）、图片轮播模式切图片；
        // 视频不再自动轮播（用户要求），轮播职责归图片壁纸的自动 tick。
        view.setWallpaperSwitchListener(new cn.wayecai.leghome.garden.GardenView.WallpaperSwitchListener() {
            @Override public void onWallpaperSwitch(int direction) {
                if (wallpaperController == null) return;
                int mode = cn.wayecai.leghome.data.WallpaperStore.mode(GardenActivity.this);
                if (mode == cn.wayecai.leghome.data.WallpaperStore.VIDEO) {
                    wallpaperController.switchVideo(direction);
                } else if (mode == cn.wayecai.leghome.data.WallpaperStore.ROTATE) {
                    cn.wayecai.leghome.data.WallpaperStore.setRotateShift(GardenActivity.this, direction);
                    wallpaperController.refreshNow();
                }
            }
        });''', 1),
])

# ========== 6) GardenSystemToggles：音量钮 25% 循环 + 图标同步 + 尺寸/间距对齐 ==========
GST = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/garden/GardenSystemToggles.java')
patch(GST, [
    # 尺寸对齐：方钮边长 = 格子图标边长（行高扣上下各 8dp，同封面口径）；间距 12→8
    ('''    private static final float BASE_ROW_DP = 64f;
    private static final float CELL_HALF_DP = 21f;   // 钮半幅 21dp → 42dp 方钮（2026-11-12 再放大 36→42）
    private static final float CELL_GAP_DP = 12f;     // 缝同比放大（8→12）
    private static final float CARD_PAD_DP = 11f;     // 卡内留白（14→11，让位给放大的方钮）''',
'''    private static final float BASE_ROW_DP = 64f;
    // m34：方钮边长与应用格子图标一致（行高扣上下各 8dp，即 artSizePx 口径）——
    // 原固定 42dp 在 64dp 行高下比格子直径（48dp）矮一截，两排并排不齐。
    private static final float CELL_GAP_DP = 8f;      // m34：按钮间距紧缩（12→8）
    private static final float CARD_PAD_DP = 11f;     // 卡内留白''', 1),
    # cellHalf 改按行高直算（不再走 64dp 基准缩放）
    ('''    private static float cellHalf(Context c, float rowH) {
        return Ui.dpf(c, CELL_HALF_DP) * scale(c, rowH);
    }''',
'''    private static float cellHalf(Context c, float rowH) {
        return Math.max(0f, (rowH - Ui.dpf(c, 16f)) / 2f);   // m34：与格子图标/封面同口径
    }''', 1),
    # 音量图标比例与其他三钮统一（0.56 特例取消）
    ('''            case TG_VOL:   // 音量：非静音画喇叭+声波，静音画喇叭+X
                drawVolumeIcon(cv, cx, cy, r * 0.56f, on, p);
                break;''',
'''            case TG_VOL:   // 音量：非静音画喇叭+声波，静音画喇叭+X（m34 比例与三钮统一）
                drawVolumeIcon(cv, cx, cy, r, on, p);
                break;''', 1),
    # 点按音量钮 = 25% 循环（原静音切换）
    ('''                    if (pressedPill == TG_VOL) {
                        if (!volLongFired) actToggle(TG_VOL);   // 短按=静音切换；长按已弹条
                    } else {
                        actToggle(pressedPill);
                    }''',
'''                    if (pressedPill == TG_VOL) {
                        if (!volLongFired) volStep25();   // m34：短按=音量 25% 循环；长按已弹滑条
                    } else {
                        actToggle(pressedPill);
                    }''', 1),
    # volStep25 实现（插在 pollTogglesNow 前）
    ('''    private void pollTogglesNow() {''',
'''    /**
     * m34：点按音量钮 = 媒体音量按 25% 循环（0 → 25 → 50 → 75 → 100 → 0）。
     * 静音态下点按先回到 25%；档位四舍五入到最近一档再 +1，保证任意系统音量值
     * 都能归入 0/25/50/75/100 五档循环。
     */
    private void volStep25() {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (max <= 0) return;
            boolean muted = am.isStreamMute(AudioManager.STREAM_MUSIC);
            int level = am.isStreamMute(AudioManager.STREAM_MUSIC)
                    ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int idx = Math.round(level * 4f / max);           // 0..4
            idx = (idx + 1) % 5;
            int next = Math.round(max * idx / 4f);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, next), 0);
            if (muted) am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_UNMUTE, 0);
        } catch (Throwable ignore) {
        }
        pollVolumeNow();
        invalidate();
    }

    private void pollTogglesNow() {''', 1),
])

print('m34 补丁 A 组落盘')
