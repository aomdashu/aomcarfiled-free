package cn.aomcarfiled.garden;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.location.GpsSatellite;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationProvider;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import cn.aomcarfiled.data.Lunar;
import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.dock.DockMetrics;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.PageMotionPolicy;
import cn.aomcarfiled.data.SpeedFixPolicy;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.LyricRowsEngine;
import cn.aomcarfiled.data.WeatherHeaderPolicy;

/**
 * 负一屏 · 单页 · 三分布局（2026-11-04 二轮精简，用户拍板）。
 *
 * 三列各管一件事，一眼看全：
 *   左列：车速（GPS，缩小版，可在设置关）；四颗系统开关 2026-11-12
 *         起移出本 View，改由 GardenSystemToggles 挂在底部音乐卡左边。
 *   中列：时钟（64sp 细体数字）+ 数字下方日期一行（m133 起含天气「阴/19°」）
 *         → 歌词四行（当前行 + 后三行）。右列天气块与城市定位已撤。
 * 音乐卡 2026-11-12 起移出本 View：底侧小卡（GardenMusicCard，封面+上一首/
 * 暂停/下一首）由 GardenActivity 挂在应用页按钮与格子行右边自适应填充，
 * 原右列大面板（GardenMusicPanel）整删。
 *
 * 2026-11-10 UI80 删车辆状态页后，四颗开关曾并入空调卡底部；
 * 2026-11-12 Bencho 删空调面板、用户又要求把开关挪到底部音乐卡左边，
 * 整块绘制 / 命中 / 读态 / 动作已迁到 GardenSystemToggles，本 View 不再画卡。
 *
 * 二轮精简的出处（都有用户原话）：
 *   · 「元素功能占用太多」——时钟 96→64sp、车速 40→28sp、封面 339→203px，
 *     左下音乐小卡片整块删除（播放控制走桌面悬浮条 + 中列歌词区轻点保留）。
 *   · 「歌词太大，数量少」——当前行 26→18sp，后面跟三行 13sp 灰字。
 *   · 「图标参考 lucide.dev」——四个开关钮按 Lucide 官方形状重画（现属于
 *     GardenSystemToggles）：24 网格 / 2px 线宽 / 圆头描边，不用位图。
 *   · 「先留图再写功能对接」——空调占位卡只画壳、数值全 "--"，
 *     2026-11-12 Bencho 要求整块删除，此条仅留作历史。
 *
 * 历史决策：底部信息带与六颗按钮整体退役（内存/存储/电量桌面组件里有）；
 * 天气曾移右上，m133 起并入时钟下方日期行；回桌面只靠左滑（homeAction 保留给滑动退出）。
 *
 * 性能红线照旧：全 Canvas 直绘、onDraw 不分配对象（画笔构造期备好）、
 * 数据源全部是已有管道（MediaBridge/GardenWeather/Lunar/GPS），不新增轮询。
 */
public class GardenView extends View implements LocationListener, GpsStatus.Listener {

    private static final String[] WEEKS = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};


    /** 系统壁纸（调用方负责加载与回收）。null 时退回纯底色。 */
    private Bitmap wallpaper;

    /** m580：动画壁纸在跑时置真——本页不再铺不透明底色，让下层场景透出来。 */
    private boolean sceneOn;

    /** 宿主告知当前是否由动画壁纸铺底。 */
    public void setSceneOn(boolean on) {
        if (sceneOn == on) return;
        sceneOn = on;
        invalidate();
    }

    private final MediaBridge.Listener mediaListener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

    private final LyricsRepo.Listener lyricsListener = new LyricsRepo.Listener() {
        @Override
        public void onLyricsChanged() {
            invalidate();
        }
    };

    private final GardenWeather weather = new GardenWeather();

    private final Paint pTime;
    private final Paint pMeta;       // 时钟下方日期一行（公历+星期+农历）
    /*
     * m596：负一屏歌词改用与桌面同一份渲染器（LyricRowsEngine）——
     * 旧的三级字号（13/15/11sp）+ 逐行淡出是"三行块"时代的样式，
     * 桌面已经是嘟嘟式滚动列表，两个场景不能长得不一样。
     */
    private final LyricRowsEngine lyricRows = new LyricRowsEngine();
    private final Paint pSmall;      // 11sp 弱化小字：标签/GPS 状态/歌手/运行时长
    private final Paint pWall;
    /** onDraw 零分配：画壁纸的目标框字段复用，不在每帧 new RectF。 */
    private final RectF wallDst = new RectF();
    private final Paint pGlyph;      // 占位图形填充（云/音符）

    /** 时间块下沿（drawHead 算好后填，drawLyrics 把它夹在"时间~底部栏"间居中）。 */
    private float timeBottomY;
    /** 歌词命中区（drawLyrics 算好后填，onTouchEvent 轻点播放复用）。 */
    private float lyricTopY = -1, lyricBottomY = -1;


    /** 歌词区局部暗化罩：雪山亮部会吃掉灰阶歌词，罩一层随高度缓存的柔渐变。 */

    private final Calendar cal = Calendar.getInstance();
    // m725：缓存分钟级时间文本，避免 onDraw 每帧 String.format 分配临时对象
    private int lastTimeMinute = -1;
    private String cachedTimeText = "00:00";

    /** 回桌面动作（GardenActivity 挂 finish）。左滑退出走这里。 */
    public Runnable homeAction;

    /** m34：负一屏空白处纵向滑动切壁纸（上滑=下一张、下滑=上一张；视频模式切视频）。 */
    public interface WallpaperSwitchListener { void onWallpaperSwitch(int direction); }

    public interface DragListener {
        void onDrag(float dx);
        void onRelease(boolean dismiss);
        void onCancel();
    }

    /** View只判定触摸，位置和动画统一由宿主PageMotion处理。 */
    public DragListener dragListener;
    private WallpaperSwitchListener wallSwitchListener;

    /**
     * m35 组件级切页：顶部内容层（时钟/歌词/左右两列）整体透明度，1 = 全显。
     * 只影响 drawHead/drawLyrics 两段内容——drawBase 的
     * 壁纸层完全不参与，切页时壁纸保持不动。宿主在动画帧里改值后 invalidate。
     */
    public float contentAlpha = 1f;

    /**
     * m162 全屏导航模式：内容层（时钟/歌词/车速）整块让位给悬浮高德，
     * 只剩壁纸 + 底部 dock 栏。不碰 contentAlpha——那是进出场动画的通道，
     * 直接改会被稳态动画拉回 1。宿主切模式时写这个布尔再 invalidate。
     */
    public boolean navMode = false;

    private float slopPx;
    private float downX;
    private float downY;
    private long downAt;
    /** 手势是否已经超出 slop —— 决定松手算"轻点"还是"滑动"。 */
    private boolean moved;
    /** 原始屏幕坐标位移；根View正在平移时不能再用不断变化的本地坐标计算。 */
    private float exitDx;
    private boolean exitDragging;
    private boolean gestureCancelled;
    private boolean exitPending;

    // ---- 左上角：车速（GPS， SpeedWidget 同一套口径）----
    /** -1 = 无信号/未定位；-2 = 无权限。只有 >= 0 才画速度。 */
    private int speedKmh = -1;
    // 卫星图标已按用户要求删除（2026-11-17），这里不再持有 GpsGlyph。
    private int sats = -1;
    private LocationManager lm;
    private long lastFixElapsed = -1;

    public GardenView(Context c) {
        super(c);
        /*
         * m114：负一屏全部内容直接压在壁纸上，和卡片一样吃固定亮色（GardenTone），
         * 不再跟昼夜调色板走。改前日间取 Ui.TEXT —— 那是给桌面浅卡配的近黑字，
         * 压在暗壁纸上就是「黑字压黑底」：时间、日期、歌词、小字全糊掉。
         * 亮色 + 各自的暗柔边才是这一页的正确组合（亮壁纸由阴影兜住）。
         * m184：底栏组件改成跟昼夜翻转后，这里仍走 wallText/wallTextDim ——
         * 这些字没有卡面托底，颜色只该由壁纸决定，日间改黑会压深色壁纸消失。
         */
        pTime = Ui.paint(c, 64, GardenTone.wallText(c), 0);
        pMeta = Ui.paint(c, 15, Ui.alpha(GardenTone.wallText(c), 0.92f), 1);
        lyricRows.setInvalidateHook(this::invalidate);
        /* m599：负一屏这块高，按 5 行铺（改版前就是 1+1+3）；桌面卡矮，仍按 3 行。 */
        lyricRows.setVisibleRows(cn.aomcarfiled.data.LyricScrollPolicy.GARDEN_ROWS);
        pSmall = Ui.paint(c, 11, GardenTone.wallTextDim(c), 1);
        pMeta.setLetterSpacing(0.10f);
        // 数值时钟换实用字型（2026-11-12 用户要求）：系统 Medium(500)，
        // 不再用内嵌 ExtraLight 子集。浅色壁纸 + 车机一米视距下细体竖笔会糊掉，
        // "1" 还容易看成一根线；Medium 笔画立得住、数字等宽、不挑 ROM 字重。
        pTime.setTypeface(Ui.clockDigits());
        pTime.setTextScaleX(1f);
        pTime.setFakeBoldText(false);
        // 时间投影（阴影）已按用户要求取消；歌词仍保留轻阴影，避免亮壁纸上糊掉。
        // 歌词压在壁纸上，同款阴影（桌面卡内有卡面托底，不需要）。
        /* m603：压壁纸的歌词用 1px 实描边，替掉 1.6dp/3dp 的模糊投影（浅底上那层灰会发脏）。 */
        lyricRows.setOnCard(true);   // m618：白天黑字（原来 false = 压壁纸始终白）
        /*
         * m618：描边原是为"白字压壁纸"托底用的。改 onCard 口径后白天是黑字，
         * 再描一圈深色只会发脏 —— 宽度给 0，即不画（engine 内部 outlineW<=0 时跳过）。
         */
        lyricRows.setOutline(0f, cn.aomcarfiled.data.LyricInkPolicy.OUTLINE_COLOR);
        /*
         * 小字画笔统一带轻阴影：负一屏全部内容都直接压在壁纸上，页面上部
         * 已经没有渐晕罩着（顶部渐晕 2026-11-12 整段删除），雪山亮部能把弱化灰字整个吃掉。
         */
        pSmall.setShadowLayer(Ui.dpf(c, 0.8f), 0, Ui.dpf(c, 2), 0x55000000);

        pWall = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        // 200 而不是 150：底部渐晕已经压过一次，壁纸本身留亮一点，
        // 两个一起压到 150 出来就是"灰蒙蒙"的观感。
        pWall.setAlpha(200);
        pGlyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        pGlyph.setColor(Ui.alpha(GardenTone.wallText(c), 0.55f));

        weather.setOnChange(new Runnable() {
            @Override
            public void run() {
                invalidate();
            }
        });

        slopPx = ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
        MediaBridge.addListener(mediaListener);
        LyricsRepo.addListener(lyricsListener);
    }

    /** 长按歌词区出菜单（换版本 / 对时 / 这首不显示）。由 GardenActivity 挂动作。 */
    public Runnable menuAction;

    private boolean longFired;
    private final Runnable longTask = new Runnable() {
        @Override
        public void run() {
            longFired = true;
            moved = true;   // 长按吃掉这次触摸：松手不能再触发其它动作
            if (menuAction != null) menuAction.run();
        }
    };

    private void startLongPress() {
        longFired = false;
        postDelayed(longTask, ViewConfiguration.getLongPressTimeout());
    }

    // 名字不能叫 cancelLongPress：View 有同签名方法，private 覆盖直接编译不过
    private void stopLongPress() {
        removeCallbacks(longTask);
    }

    /**
     * 壁纸（或纯底）。顶部渐晕已整段删除（2026-11-12，先删日间白纱、再删夜间压暗）。
     *
     * 原先是 {@code Ui.BG} 72% → 0 的线性渐变盖住上 42% 屏高：白天是 #E8E8E8 白雾
     * （m11 已按用户要求去掉），夜间是 #0B0B0B 压暗、用来压住亮天空让白色时间字
     * 读得清（时间投影此前已取消）。用户 2026-11-12 指出负一屏组件本身已是夜间
     * 观感、顶部不需要这层罩子，故夜间那半也一并去掉；{@code pGradTop} /
     * {@code ensureGradients} / {@code gradW/H} 随之删除，不再每帧持有 Shader。
     */
    private void drawBase(Canvas cv, int w, int h) {
        if (wallpaper != null && !wallpaper.isRecycled()) {
            wallDst.set(0, 0, w, h);
            Ui.drawBitmapRound(cv, wallpaper, wallDst, 0, pWall);
        } else if (getBackground() == null) {
            cv.drawColor(Ui.BG_SOFT);
        }
    }

    // 高斯模糊封面缓存 ensureBlurArt / blurArt / blurKey 已删除（2026-11-12 Bencho 要求）。

    /** m34：宿主接壁纸切换回调。 */
    public void setWallpaperSwitchListener(WallpaperSwitchListener l) { wallSwitchListener = l; }

    /** 释放媒体监听与 GPS。Activity onDestroy 时必须调，不然监听器泄漏。 */
    public void release() {
        weather.detach();
        stopLongPress();
        MediaBridge.removeListener(mediaListener);
        LyricsRepo.removeListener(lyricsListener);
        stopGps();
    }

    @Override
    protected void onDetachedFromWindow() {
        weather.detach();
        stopLongPress();
        // 双保险：release 忘了调也不能把监听器挂死在静态表里
        MediaBridge.removeListener(mediaListener);
        LyricsRepo.removeListener(lyricsListener);
        stopGps();
        super.onDetachedFromWindow();
    }

    /** 心跳入口：宿主每秒调一次，页面内部自己决定哪些数据真的需要刷新。 */
    public void tick(long nowElapsed) {
        Context c = getContext();
        if (speedKmh >= 0 && !SpeedFixPolicy.fresh(lastFixElapsed, nowElapsed)) loseFix();
        weather.tick(c, nowElapsed);
    }

    // ------------------------------------------------------------ 几何（draw 与 hit 共用同一套公式）



    // ------------------------------------------------------------ 绘制

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        /* m580：动画壁纸由下面的 SceneBackdropView 铺，这里不能再盖一层不透明底色，
         * 否则场景白画（这正是桌面壁纸层只有 3.54% 可见的同一个坑）。 */
        if (getBackground() == null && !sceneOn) cv.drawColor(Ui.BG);

        int save = cv.save();

        drawBase(cv, w, h);
        // m162：全屏导航模式——内容层整体让位，壁纸留着垫底（高德浮窗压其上）。
        // 不写 contentAlpha（进出场动画要用），这里只跳过三段内容绘制。
        if (navMode) {
            cv.restoreToCount(save);
            return;
        }
        // m35：内容层与壁纸分离——contentAlpha=1 走直绘零开销；动画期间才
        // 开一块离屏层按整层透明度合成，动画结束立即回到直绘路径。
        if (contentAlpha >= 0.999f) {
            drawHead(cv, w, h);
            drawLyrics(cv, w, h);
        } else if (contentAlpha > 0.004f) {
            int layer = cv.saveLayerAlpha(0, 0, w, h, (int) (255 * contentAlpha));
            drawHead(cv, w, h);
            drawLyrics(cv, w, h);
            cv.restoreToCount(layer);
        }

        cv.restoreToCount(save);
    }



    /**
     * m668：时间数字的字形上沿（px，相对本 View 顶部）。
     *
     * <p>导航卡要「和时间顶部对齐」，就必须在布局期拿到与 drawHead 完全一致的
     * 字形上沿。两者共用同一套字号/基线公式，改一处另一处自动跟上，避免再出现
     * 写死 20dp 那种随字号漂移的错位。
     *
     * <p>用字段 pTime 的量算，不新建 Paint：调用点在 applyBottomRowLayout（布局期），
     * 与 onDraw 不同线程时序、不会并发写同一 Paint 的 size/align。
     */
    public float timeGlyphTopPx() {
        int w = getWidth(), h = getHeight();
        Context c = getContext();
        if (w <= 0 || h <= 0) {
            // 首次布局前 view 还没量出来，退回 DisplayMetrics 口径，与 drawHead 的兜底一致。
            w = c.getResources().getDisplayMetrics().widthPixels;
            h = c.getResources().getDisplayMetrics().heightPixels;
        }
        pTime.setTextSize(Ui.sp(c, 64));
        float digitRef = pTime.measureText("0");
        float colonRef = pTime.measureText(":");
        float unit = (digitRef * 4f + colonRef) / pTime.getTextSize();
        float size = Math.min(Ui.sp(c, 64), w * 0.24f / unit);
        pTime.setTextSize(size);
        float clockBase = h * 0.22f;
        return clockBase + pTime.ascent();
    }

    /**
     * 中列上 · 大时钟 + 数字下方日期一行（2026-11-04 照参考图重排）。
     *
     * 结构：实用字型（系统 Medium）的大数字居中，「11月4日 周三 九月廿六」
     * 一行贴在数字正下方。2026-11-12 换掉细体子集，并改成逐字符等宽排布
     * （数字各占一格、冒号自然宽，分钟跳动不左右抖）。
     * 基线按 ascent/descent 算，不能按字号估：数字底到日期顶的间距
     * 用的是真实 descent，换字号不会叠。
     */
    private void drawHead(Canvas cv, int w, int h) {
        Context c = getContext();
        cal.setTimeInMillis(System.currentTimeMillis());
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);
        int minKey = hour * 60 + minute;
        if (minKey != lastTimeMinute) {
            lastTimeMinute = minKey;
            cachedTimeText = String.format(java.util.Locale.US, "%02d:%02d", hour, minute);
        }
        String time = cachedTimeText;

        // 显示的内容开关（2026-11-11 照参考图）：时间/日期可分别隐藏
        boolean showTime = Prefs.gardenShowTime(c);
        boolean showDate = Prefs.gardenShowDate(c);

        // 大时钟：64sp 封顶（二轮精简「时间控件太大」），竖屏窄屏自动缩。
        // 宽度按「4 个等宽数字 + 1 个自然宽冒号」算，绘制也逐字符落在格中心：
        // 每个数字都占一个 "0" 的步进，"11:11 → 11:12" 整行不左右抖。
        pTime.setTextSize(Ui.sp(c, 64));
        float digitRef = pTime.measureText("0");
        float colonRef = pTime.measureText(":");
        float unit = (digitRef * 4f + colonRef) / pTime.getTextSize();
        float size = Math.min(Ui.sp(c, 64), w * 0.24f / unit);
        pTime.setTextSize(size);
        pTime.setTextAlign(Paint.Align.CENTER);
        // 负一屏大时钟透明度（2026-11-12 用户要求）：0–100，默认100
        int tAlpha = Math.round(Prefs.gardenTimeAlpha(c) / 100f * 255f);
        pTime.setAlpha(tAlpha);
        pMeta.setAlpha(tAlpha);
        float cx = w / 2f;
        float clockBase = h * 0.22f;
        if (showTime) {
            float digitW = pTime.measureText("0");
            float colonW = pTime.measureText(":");
            float x = cx - (digitW * 4f + colonW) / 2f;
            for (int i = 0; i < time.length(); i++) {
                float cw = time.charAt(i) == ':' ? colonW : digitW;
                // String 索引版 drawText 不产生临时子串，分钟级重绘零分配。
                cv.drawText(time, i, i + 1, x + cw / 2f, clockBase, pTime);
                x += cw;
            }
        }

        if (showDate) {
            String date = (cal.get(Calendar.MONTH) + 1) + "月" + cal.get(Calendar.DAY_OF_MONTH)
                    + "日  " + WEEKS[cal.get(Calendar.DAY_OF_WEEK) - 1];
            String lunar = lunarText();
            if (lunar.length() > 0) date = date + "  " + lunar;
            /*
             * m133：用户「删除负一屏城市定位，天气整合到时间下的日期一行」。
             * 右上角那块「阴 19° / 杭州」整体撤掉，天气并进这一行末尾；
             * 没开天气开关或没取到结果就只画日期，不写城市也不写 -- 占位。
             */
            boolean withWeather = Prefs.gardenShowWeather(c) && weather.hasResult();
            date = WeatherHeaderPolicy.gardenDateLine(
                    date, weather.condText(), weather.tempText(), withWeather);
            pMeta.setTextAlign(Paint.Align.CENTER);
            cv.drawText(date, cx,
                    clockBase + pTime.descent() + Ui.dpf(c, 12), pMeta);
        }
        // 时间块下沿：供 drawLyrics 把它夹在"时间 ~ 底部栏"中间居中。
        timeBottomY = clockBase + pTime.descent();
        if (showDate) {
            float dateBase = clockBase + pTime.descent() + Ui.dpf(c, 12);
            timeBottomY = Math.max(timeBottomY, dateBase + pMeta.descent());
        }
    }

    /**
     * 中列下 · 歌词：上一句 + 当前行 + 后续三行（2026-11-04 二轮「行数太少、
     * 字号太大」；2026-11-12 用户要求"保留上一句"并把整块垂直居中在"时间~底部栏"
     * 那段间隔里）。当前行 15sp 亮色，上一句 13sp、后续三行 11sp 灰阶递弱；
     * 整组先量总高，超出间隔就从末尾（后续句）开始裁，始终居中不压时间也不压
     * 底部栏。迷你进度条已按用户要求移除（2026-11-07）。
     */
    private void drawLyrics(Canvas cv, int w, int h) {
        if (!Prefs.gardenShowLyrics(getContext())) return;   // 显示的内容开关（2026-11-11）
        Context c = getContext();
        // 歌词颜色与桌面音乐卡同源（设置-歌词颜色：主题白/强调蓝/暖黄/主题色），不再写死白色
        /*
         * m618（用户「歌词默认颜色白天黑晚上白」）：负一屏原来传的是"压壁纸"那一套
         * （onCard=false → 始终近白），所以白天也是白字。改成与桌面歌词卡同一口径
         * （onCard=true → 白天 #2A2A2A 黑、夜间 #F0F0F0 白）。
         */
        int lyricCol = Ui.lyricColor(Prefs.lyricColor(c), true);
        float cx = w / 2f;
        float maxW = w * 0.34f;

        // 歌词暗化罩已按用户要求删除（2026-11-11）：歌词直接浮在壁纸上。
        // 歌词组件垂直区间：时间块下沿 ~ 底部一排上沿。
        float gapTop = timeBottomY + Ui.dpf(c, 14);
        float gapBottom = bottomBarTop(h) - Ui.dpf(c, 10);
        // 轻点播放命中区取这段间隔（drawLyrics 每帧刷新，onTouchEvent 复用）。
        lyricTopY = gapTop;
        lyricBottomY = gapBottom;

        LyricsRepo.State lyrics = LyricsRepo.state();
        List<LyricsRepo.Line> lines = lyrics.lines;
        MediaBridge.State st = MediaBridge.state();
        float left = cx - maxW / 2f;
        float rh = Math.max(1f, gapBottom - gapTop);

        /* 字号：跟随设置，装不下就按同一套口径退档（桌面/负一屏同一个函数）。 */
        int sp = cn.aomcarfiled.data.LyricLayoutPolicy.fitTextSp(Prefs.lyricSizeSp(c), rh,
                Ui.sp(c, 1f), Ui.dpf(c, cn.aomcarfiled.data.LyricScrollPolicy.GAP_MIN_DP));
        if (sp <= 0) return;

        if (!lyrics.hidden && lines != null && !lines.isEmpty()) {
            int idx = LyricsRepo.lineAtStable(lines, MediaBridge.nowPosition() - Prefs.lyricOffsetMs(c),
                    android.os.SystemClock.elapsedRealtime());
            /* idx<0（还没到第一句）：整块不画，等第一句进入 —— 与桌面同一条规则。 */
            if (idx < 0) return;
            lyricRows.layoutLines(c, maxW, rh, sp, lines, idx, false);
            lyricRows.draw(cv, c, left, gapTop, maxW, rh);
        } else if (!lyrics.hidden && st.lyric.length() > 0) {
            /* 通知词：单条整句，不滚动（与桌面同一渲染器）。 */
            lyricRows.layoutSingle(c, maxW, rh, sp, st.lyric, false);
            lyricRows.draw(cv, c, left, gapTop, maxW, rh);
        }
        // m178：按用户要求，无歌词 / 未播放时歌词区留空，不再画「等待播放」「纯音乐」
        // 「开启通知使用权」「已按你的要求」等占位文字。有歌词时上面的分支照常绘制。
    }

    /** 底部一排（九点钮/格子/系统开关/音乐卡）的上沿 y —— 歌词不能压到它。 */
    private float bottomBarTop(int h) {
        Context c = getContext();
        int sizePx = Ui.dp(c, DockMetrics.thickDp(Prefs.dockGear(c)));
        // m135：底栏跟着九点钮落到 4dp 底线（与桌面同一常量），歌词区下沿跟着让出来，
        // 否则底栏下移 10dp 而这里还按 14dp 算，歌词与底栏之间会多出一道空洞。
        int marginPx = Ui.dp(c, DockMetrics.APPS_BUTTON_BOTTOM_DP);
        return h - (marginPx + getPaddingBottom() + sizePx);
    }

    /** m162：宿主贴全屏导航地图用的底栏上沿（与歌词避让同一个真源）。 */
    public float bottomBarTopForNav(int h) {
        return bottomBarTop(h);
    }

    /** 一行歌词（可能折成多段）的显示描述：画笔 + 各段文字 + 行高。
     *  2026-11-17 修「画笔共用」bug：DispLine 必须自带字号/颜色，不能只存 Paint 引用 ——
     *  否则上一句(13sp/0.84)和后续句(11sp/0.54)共用 pLyric2，绘制时会被最后一次设置覆盖。 */

    // 页脚导航提示 drawFooter 已删除（2026-11-12 Bencho 要求）。

    /** 「九月廿六」，有节日前置（「国庆节 · 十月初一」）；换算越界返回空串不崩。 */
    private String lunarText() {
        try {
            Lunar.Date d = Lunar.from(cal);
            if (d == null) return "";
            String s = d.monthText() + d.dayName;
            if (d.festival != null && d.festival.length() > 0) s = d.festival + " · " + s;
            return s;
        } catch (Throwable t) {
            return "";
        }
    }


    // ------------------------------------------------------------ GPS（车速）

    private boolean gpsPermitted() {
        return getContext().checkSelfPermission(
                android.Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startGps() {
        // m625：负一屏的车速改成巡航卡里的高德下发值，GPS 实测在负一屏不再被使用。
        // 原来靠「显示速度」开关判断要不要注册定位；开关删掉后若不在这里一刀切，
        // 就会变成 500ms GPS + 卫星监听常驻空转、却一个数字都不画 —— 2G 车机上纯耗电。
        // 桌面速度卡（SpeedWidget）是另一处，它自己管自己的定位，不受这里影响。
        loseFix();
        /* m625：以下整段停用。负一屏的车速改成巡航卡里读高德下发值，GPS 实测在负一屏没有
         * 消费方了；保留实现是为了将来若要恢复"平峰也显示车速"能一眼看到原口径
         * （500ms + 卫星监听 + 十秒时效缓存），不必重新推导。
        try {
            lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                loseFix();
                return;
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this);
            lm.addGpsStatusListener(this);
            // 与桌面车速卡共用十秒时效，缓存速度不能冒充当前车速。
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) acceptFix(last);
            else loseFix();
        } catch (Throwable t) {
            stopGps();
        }
        */
    }

    private void stopGps() {
        if (lm != null) {
            try { lm.removeUpdates(this); } catch (Throwable ignore) { }
            try { lm.removeGpsStatusListener(this); } catch (Throwable ignore) { }
            lm = null;
        }
        loseFix();
    }

    private void loseFix() {
        boolean changed = speedKmh != -1 || sats != -1;
        speedKmh = -1;
        sats = -1;
        lastFixElapsed = -1;
        if (changed) invalidate();
    }

    private void acceptFix(Location location) {
        long fixElapsed = location.getElapsedRealtimeNanos() / 1_000_000L;
        int speed = SpeedFixPolicy.speedKmh(location.hasSpeed(), location.getSpeed(),
                fixElapsed, SystemClock.elapsedRealtime());
        lastFixElapsed = speed < 0 ? -1 : fixElapsed;
        if (speed != speedKmh) {
            speedKmh = speed;
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        weather.attach(getContext());
        if (!gpsPermitted()) {
            speedKmh = -2;
            lastFixElapsed = -1;
            return;
        }
        startGps();
    }

    @Override
    public void onLocationChanged(Location l) {
        if (lm != null) acceptFix(l);
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
        if (LocationManager.GPS_PROVIDER.equals(provider) && status != LocationProvider.AVAILABLE) loseFix();
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        if (LocationManager.GPS_PROVIDER.equals(provider)) loseFix();
    }

    @Override
    public void onGpsStatusChanged(int event) {
        if (event == GpsStatus.GPS_EVENT_STOPPED) {
            loseFix();
            return;
        }
        if (event != GpsStatus.GPS_EVENT_SATELLITE_STATUS || lm == null) return;
        try {
            GpsStatus st = lm.getGpsStatus(null);
            int n = 0;
            for (GpsSatellite s : st.getSatellites()) {
                if (s.usedInFix()) n++;
            }
            if (n == 0 && speedKmh >= 0) loseFix();
            if (n != sats) {
                sats = n;
                invalidate();
            }
        } catch (Throwable ignore) {
        }
    }

    // ------------------------------------------------------------ 手势

    /** 退出前先取消本页正在进行的触摸，随后锁住输入，防止淡出期间误触或长按。 */
    public void prepareForExit() {
        if (exitPending) return;
        // 先锁住取消回调，不能让关闭前的CANCEL把正在退出的位置动画拉回原点。
        exitPending = true;
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        try {
            dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
        stopLongPress();
        exitDragging = false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (exitPending) return true;
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN
                && (gestureCancelled || e.getPointerCount() > 1)) {
            if (!gestureCancelled && exitDragging && dragListener != null) dragListener.onCancel();
            gestureCancelled = true;
            exitDragging = false;
            stopLongPress();
            invalidate();
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                downAt = e.getEventTime();
                moved = false;
                exitDx = 0f;
                exitDragging = false;
                gestureCancelled = false;
                startLongPress();
                return true;

            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downX;
                float dy = e.getRawY() - downY;
                if (Math.abs(dx) > slopPx || Math.abs(dy) > slopPx) {
                    moved = true;
                    stopLongPress();
                }
                if (!exitDragging && dx < -slopPx && -dx > Math.abs(dy)) exitDragging = true;
                if (exitDragging) {
                    exitDx = dx;
                    if (dragListener != null) dragListener.onDrag(dx);
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                // 被系统打断（来电、窗口切走）：交给宿主回弹，不直接改内容属性。
                stopLongPress();
                if (exitDragging && dragListener != null) dragListener.onCancel();
                exitDragging = false;
                exitDx = 0f;
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP: {
                stopLongPress();
                if (exitDragging) {
                    exitDx = e.getRawX() - downX;
                    if (dragListener != null) dragListener.onDrag(exitDx);
                }
                float velocity = exitDx * 1000f / Math.max(1L, e.getEventTime() - downAt);
                // 负一屏只允许已锁定的左滑退出（18%距离/同向快甩门槛）。
                boolean back = exitDragging && exitDx < 0 && PageMotionPolicy.shouldDismiss(
                        exitDx, velocity, getWidth(),
                        Math.max(1.75f, getResources().getDisplayMetrics().density));
                if (longFired) {
                    exitDx = 0f;
                    invalidate();
                    return true;   // 长按已消费（菜单），松手不再触发其它
                }
                if (exitDragging) {
                    exitDragging = false;
                    if (dragListener != null) dragListener.onRelease(back);
                    else if (back && homeAction != null) homeAction.run();
                    return true;
                }
                // m34：纵向滑动切壁纸——纵向显著大于横向时触发，不与左滑退出冲突
                float dyWall = e.getRawY() - downY;
                float dxWall = e.getRawX() - downX;
                float switchMin = Ui.dp(getContext(), 72);
                if (Math.abs(dyWall) > switchMin && Math.abs(dyWall) > Math.abs(dxWall) * 1.4f
                        && wallSwitchListener != null) {
                    wallSwitchListener.onWallpaperSwitch(dyWall < 0 ? 1 : -1);
                    return true;
                }
                exitDx = 0f;
                invalidate();
                if (!moved) {
                    // 中列歌词区轻点 = 播放/暂停（保留旧习惯：沉浸页就地控制）
                    int w = getWidth(), h = getHeight();
                    // 命中区随歌词组件一起居中在"时间~底部栏"间隔里
                    float lt = lyricTopY > 0 ? lyricTopY : h * 0.34f;
                    float lb = lyricBottomY > 0 ? lyricBottomY : h * 0.62f;
                    if (e.getX() > w * 0.30f && e.getX() < w * 0.70f
                            && e.getY() > lt && e.getY() < lb) {
                        // m126：与桌面音乐卡、负一屏底侧卡共用下发兜底
                        cn.aomcarfiled.widget.MediaWidget.transportOrLaunch(
                                getContext(), MediaBridge.TOGGLE);
                        invalidate();
                        return true;
                    }
                }
                return true;
            }

            default:
                return super.onTouchEvent(e);
        }
    }
}
