package cn.aomcarfiled.garden;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.widget.TransportGlyph;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.MediaIconCache;
import cn.aomcarfiled.widget.MediaWidget;

/**
 * 负一屏底侧音乐小卡（2026-11-12 用户要求，参考图：封面 + 上一首/暂停/下一首）。
 *
 * 由 GardenActivity 挂在应用页按钮与格子行右边、宽度自适应填满剩余空间
 * （左 margin 宿主按格子数量算，本 View 只管画与点）。替代原右列大面板
 * （GardenMusicPanel 已删）：seek 依旧不做——在这条窄卡上拖进给是手指折磨，
 * 播放进度看桌面媒体卡或本卡底部的只读进度条，中列歌词区轻点暂停的旧习惯
 * 保留在 GardenView。
 *
 * m22（2026-11-12 用户要求「负一屏音乐卡增加自适应歌名和进度条」）：
 * 卡底只读进度条——nowPosition() 外推实时进度（轮询 2s 一档，直接读会卡格），
 * 播放中每秒自驱重绘；样式与桌面 MediaControls 同源（暗轨 + 主题色已播 + 端头圆点）。
 * m172（用户「删除音乐2个文字」）：原自适应歌名 + 歌手两行已整块删除，卡片
 * 只留封面 + 三键 + 进度条；fitTitle / pTitle / pSub 一并清理。
 *
 * 复用 MediaBridge 既有会话，不新建轮询；封面点击打开关联音乐应用。
 * m172 起不再显示歌名/歌手/「未在播放」文字（用户要求删掉两行文字）。
 *
 * 2026-11-12 用户要求「负一屏应用格子图标和封面图标一样大」：封面边长
 * （行高扣上下各 8dp）抽成 {@link #artSizePx}，GardenDockSlots 的格位直径 /
 * 图标边长直接取它 —— 两边共用一个真源，任何 Dock 档位、任何密度下都严格
 * 等大，不会各写各的 dp 之后慢慢漂移。
 */
public final class GardenMusicCard extends View {

    /** 与 MediaBridge.PREV/TOGGLE/NEXT 数值刻意对齐（0/1/2），hit 直接回传。 */
    private static final int NONE = -1;
    private static final int ACT_COVER = 3;

    /** 封面四周内边距（dp）：卡壳亮边内缩，也是封面边长的唯一减数。 */
    private static final float ART_PAD_DP = 8f;

    /**
     * m193：窄卡下封面可以被压缩，但小于这个尺寸就整块撤掉。
     * 用户 2026-11-21「dock栏在不同的宽度下适配不好」——宽档位时右侧各固定段
     * 都随档位放大，音乐卡是唯一的弹性段，宽度不够时三键会飞出卡片。
     * 这里给出「封面让位」的下限：再小就只是一条看不清的色块，
     * 不如把整个宽度让给三键。
     */
    private static final float MIN_ART_DP = 24f;

    /**
     * 底排封面边长（px）= 整行高 − 上下各 {@link #ART_PAD_DP}。
     * 负一屏应用格子图标 / 格位直径直接调用它，保证两者一样大。
     *
     * m263：实际计算已挪到 {@link cn.aomcarfiled.dock.DockMetrics#itemSidePx}，
     * 这里只做转发。原因是主页底栏也要用同一个数，而 BottomDockSlots 明确不引用
     * garden 包的 artSizePx（会把"底栏组件"倒挂依赖到"负一屏组件"）。真源放
     * DockMetrics 后两页同吃一份，公式再变也只改一处。
     */
    public static float artSizePx(Context c, float rowHeightPx) {
        return cn.aomcarfiled.dock.DockMetrics.itemSidePx(c, rowHeightPx);
    }

    /**
     * m135：封面左侧内衬（px）。宿主排底栏时扣掉这段，卡片的「可见左缘」（封面）
     * 才落在组间缝上；原来这段内衬叠在缝上，开关组到封面比别处宽一截。
     */
    public static float artPadPx(Context c) {
        return Ui.dpf(c, ART_PAD_DP);
    }

    /**
     * m193：按卡片「实际宽度」排布封面与三键，返回封面边长（0 表示封面已让位）。
     *
     * 背景（用户 2026-11-21「dock栏在不同的宽度下适配不好」）：底栏左侧各固定段
     * ——应用格 / 地图钮 / 控制中心 / 回家上班——都随 Dock 档位线性放大，而音乐卡
     * 是唯一被剩余宽度决定的弹性段。宽档位（88dp）时回家上班整组要吃 264px，
     * 音乐卡只剩三百来 px；原来 step 写死，三键按步距左排就直接压进封面、
     * 再往外就飞出卡片左缘。
     *
     * 收缩顺序（用户拍板「三键自适应 + 封面可收」，只处理三键溢出）：
     * 1. 理想键距（键径×2 + 6dp 缝，且不小于 34dp）+ 满尺寸封面；
     * 2. 放不下就把键距收到「三键外切」（{@code keyHalf*2}），紧贴但不重叠；
     * 3. 还不够就压缩封面，最低到 {@link #MIN_ART_DP}；
     * 4. 仍不够则封面整块撤掉，三键用省下的宽度把键距摊回去（不超过理想值）。
     *
     * 三键始终贴右缘排，播放主键位置在任何宽度下都不跳，点按手感稳定。
     * onDraw 与 hit 都调它，绘制与命中天然同源。
     *
     * m197（用户「负一屏音乐封面应该紧贴播放控件，播放后移动显示歌名歌手」）：
     * 两种状态两种排布——
     *  - 无会话：卡上只有封面 + 三键，封面直接贴到「上一首」左边（隔一个 gap），
     *    三键仍贴右缘，整组靠右，左边不留一段空膛；
     *  - 有会话：封面回到卡左缘，中间那段让给歌名 + 歌手两行（m172 删掉的两行
     *    在这里回来），三键位置一动不动——播放主键在任何状态下都不跳。
     * 文字区宽不足时先压封面，压到下限还不足就这次不画文字（退回只有封面 + 三键）。
     */
    private float layOut(Context c, int w, int h, float pad, boolean withText) {
        keyHalf = (h - pad * 2) / 2f;
        keyY = h / 2f;
        float gap = Ui.dpf(c, 8);              // 封面与三键之间的横向缝
        float idealStep = Math.max(keyHalf * 2 + Ui.dpf(c, 6), Ui.dpf(c, 34));
        float minStep = keyHalf * 2f;          // 三键外切，再小就互相重叠
        float inner = w - pad * 2f;            // 卡内可用宽
        float art = artSizePx(c, h);
        float minArt = Ui.dpf(c, MIN_ART_DP);
        // m197：有会话要塞歌名+歌手两行，至少给这么宽，否则字挤成一团不如不给
        float minText = Ui.dpf(c, 56f);
        textRoom = 0f;

        float step = idealStep;
        // 1→2：理想键距放不下，先收键距
        if (art + gap + 2f * step + keyHalf * 2f > inner) {
            step = minStep;
        }
        // 2→3：最小键距仍放不下，压缩封面
        if (art + gap + 2f * step + keyHalf * 2f > inner) {
            art = Math.max(0f, inner - gap - 2f * step - keyHalf * 2f);
            // 3→4：封面压到下限还不行，撤掉封面、把宽度让给三键
            if (art < minArt) {
                art = 0f;
                float room = inner - (2f * minStep + keyHalf * 2f);
                if (room > 0f) {
                    step = Math.min(idealStep, minStep + room * 0.5f);
                } else {
                    // 4→5：连外切都放不下（宽档位下右侧固定段吃得太狠），
                    // 只能把键径一起收——三键整体外沿 6*keyHalf 不能超过 inner，
                    // 否则最左边那颗会被卡片左缘裁掉半个。
                    float fit = inner / 6f;
                    if (fit < keyHalf && fit > 0f) {
                        keyHalf = fit;
                        step = keyHalf * 2f;
                    }
                }
            }
        }

        // m197：有会话要留位置给两行字，先把封面让一让；让到下限仍不够就本次不画文字
        if (withText && art > 0f) {
            float need = art + gap + 2f * step + keyHalf * 2f + minText;
            if (need > inner) {
                float shrunk = Math.max(minArt, art - (need - inner));
                if (shrunk >= minArt
                        && shrunk + gap + 2f * step + keyHalf * 2f + minText <= inner) {
                    art = shrunk;
                } else {
                    withText = false;
                }
            }
        }

        keyX[MediaBridge.NEXT] = w - pad - keyHalf;
        keyX[MediaBridge.TOGGLE] = keyX[MediaBridge.NEXT] - step;
        keyX[MediaBridge.PREV] = keyX[MediaBridge.TOGGLE] - step;
        // 先按「封面贴左缘」估文字可用宽，够宽才算真的有文字；
        // 不够就别把封面留在左边空着——直接退回贴三键的常态排布。
        float prevLeft = keyX[MediaBridge.PREV] - keyHalf;
        if (withText && art > 0f) {
            textRoom = prevLeft - gap - (pad + art + gap);
            if (textRoom < minText) textRoom = 0f;
        }
        if (textRoom > 0f) {
            artLeft = pad;                     // 有会话：封面贴左缘，中间写字
        } else {
            // 无会话 / 文字塞不下 / 封面已被挤掉：封面贴到「上一首」左边，整组靠右
            artLeft = prevLeft - gap - art;
            if (artLeft < pad) artLeft = pad;
            // 有会话但封面没了（art==0）：空白让给文字，不白留
            if (withText && art <= 0f) {
                float avail = prevLeft - gap - pad;
                textRoom = avail >= minText ? avail : 0f;
            }
        }
        return art;
    }

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pNote;   // 无封面音符占位（m34）
    private final Paint pTrack;   // 进度轨道（m22）
    private final Paint pBar;     // 进度已播（m22）
    /** m197：歌名（大）与歌手（小）两行文字。 */
    private final Paint pTitle;
    private final Paint pArtist;
    private final Path tmpPath = new Path();
    private final RectF artR = new RectF();
    private final float[] keyX = new float[3];
    private float keyY, keyHalf;
    /** m197：封面左缘。无会话贴三键、有会话贴卡左缘，由 layOut 每帧算。 */
    private float artLeft;
    /** m197：歌名/歌手可用宽（px）。0 = 本次不画文字（无会话或宽度不足）。 */
    private float textRoom;
    private float slopPx;
    private int pressed = NONE;
    private float downX, downY;

    private final MediaBridge.Listener mediaListener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

    public GardenMusicCard(Context c) {
        super(c);
        /*
         * m343：把 Context 登记给 MediaIconCache，三键才能用上 vector 图标。
         *
         * 为什么这里也要 attach：负一屏的绘制时机不保证晚于桌面音乐卡。
         * 如果只依赖 MediaControls 构造时登记，冷启动直接进负一屏就会出现
         * appCtx == null → 静默回退自绘 → 三键还是旧形状，而且看不出原因。
         * 多处 attach 是幂等的（都归一成 Application Context）。
         */
        MediaIconCache.attach(c);
        // m184：卡面材质随昼夜翻转（夜间黑卡白字、日间浅灰卡黑字），
        // 这里只初始化画笔，颜色在 onDraw 里按当时昼夜重取。
        pNote = new Paint(Paint.ANTI_ALIAS_FLAG);
        pNote.setColor(Ui.alpha(GardenTone.text(c), 0.35f));
        pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTrack.setStyle(Paint.Style.STROKE);
        pTrack.setStrokeCap(Paint.Cap.ROUND);
        pTrack.setColor(Ui.alpha(GardenTone.textDim(c), 0.45f));
        pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBar.setStyle(Paint.Style.STROKE);
        pBar.setStrokeCap(Paint.Cap.ROUND);
        pBar.setColor(Ui.ACCENT);
        // m197：两行文字画笔（颜色在 onDraw 里按昼夜重取）
        pTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTitle.setColor(GardenTone.text(c));
        pArtist = new Paint(Paint.ANTI_ALIAS_FLAG);
        pArtist.setColor(GardenTone.textDim(c));
        pEdge.setStyle(Paint.Style.STROKE);
        pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
        pEdge.setColor(GardenTone.edge(c));
        slopPx = ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(mediaListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        MediaBridge.removeListener(mediaListener);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas cv) {
        Context c = getContext();
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = Ui.dpf(c, ART_PAD_DP);
        // m64：卡壳撤除——底排共用 dock 栏底板（GardenActivity.dockPlate），
        // 封面与控制键直接落在 dock 栏上。

        // m184：有卡面托底，颜色随昼夜翻转；♫ 占位与按下反馈同理。
        pNote.setColor(Ui.alpha(GardenTone.text(c), 0.35f));
        pTrack.setColor(Ui.alpha(GardenTone.textDim(c), 0.45f));
        pTitle.setColor(GardenTone.text(c));
        pArtist.setColor(GardenTone.textDim(c));
        MediaBridge.State st = MediaBridge.state();
        // m197：有会话就要在中间露歌名/歌手（播放态才有内容可显示），
        // 无会话或宽度不够时 layOut 会退回「封面贴三键、不画文字」。
        boolean wantText = st.available;
        // 左侧封面：圆形底不合适——参考图是圆角方，与桌面媒体卡同款画法
        // m193：封面边长不再是固定值，窄卡下会先压键距、再压封面、最后整块撤掉
        // （见下方 layOut()），避免三键在宽档位下飞出卡片。
        // m197：封面左缘不再是常量 pad——无会话贴三键、有会话贴卡左缘。
        float artSize = layOut(c, w, h, pad, wantText);
        float artRadius = Ui.dpf(c, 8);
        artR.set(artLeft, pad, artLeft + artSize, pad + artSize);
        if (artSize <= 0f) {
            // m193：卡太窄，封面整块让位给三键，这里什么都不画。
        } else if (st.art != null && !st.art.isRecycled()) {
            // m385：封面 contain 自适应缩放不裁剪；留白透明露出卡片底色
            Ui.drawBitmapRoundFit(cv, st.art, artR, artRadius, pBitmap, 0);
        } else {
            // m34：无封面时画 ♫ 音符占位（仿桌面 MediaWidget 同款），不再是空灰底
            pFill.setColor(GardenTone.ink(c, 0.12f, 0.10f));
            cv.drawRoundRect(artR, artRadius, artRadius, pFill);
            pNote.setTextSize(artSize * 0.42f);
            pNote.setTextAlign(Paint.Align.CENTER);
            cv.drawText("\u266B", artR.centerX(),
                    artR.centerY() + pNote.getTextSize() * 0.35f, pNote);
        }
        if (artSize > 0f) {
            pEdge.setColor(GardenTone.edge(c));
            cv.drawRoundRect(artR, artRadius, artRadius, pEdge);
        }

        /*
         * 右侧三颗控制钮（m606 重绘，用户「音乐三键没有设计感」）。
         *
         * 改前三颗是**同尺寸的透明大圆**，只在按下时铺一层淡底：没有主次、没有边界，
         * 看起来像三个洞。现在按"一个主操作 + 两个次级"分层：
         *   中间播放/暂停 = 实心主题色圆 + 白色图标（唯一强调色，视觉锚点）；
         *   两侧上一曲/下一曲 = 1dp 描边圆 + 中性图标（不跟主题色抢，m344 的口径不变）。
         * 视觉圆比命中格小一圈（0.78），键与键之间才有呼吸；命中区不放小，
         * 仍是整格 keyHalf，车机上手指不用瞄。
         * 按下 = 0.94 收缩 + 底色加深（主键用更深一档主题色），瞬时不带动画。
         */
        boolean avail = st.available;
        float visR = keyHalf * 0.78f;
        for (int action = MediaBridge.PREV; action <= MediaBridge.NEXT; action++) {
            boolean isMid = action == MediaBridge.TOGGLE;
            float pressScale = pressed == action ? 0.94f : 1f;
            cv.save();
            cv.scale(pressScale, pressScale, keyX[action], keyY);
            if (isMid) {
                pFill.setColor(avail ? Ui.ACCENT : Ui.alpha(Ui.ACCENT, 0.42f));
                cv.drawCircle(keyX[action], keyY, visR, pFill);
                if (pressed == action && avail) {
                    // 主键按下：中心压一层亮白，比改色更稳（主题色深浅已定死）。
                    pFill.setColor(0x24FFFFFF);
                    cv.drawCircle(keyX[action], keyY, visR, pFill);
                }
            } else {
                if (pressed == action) {
                    pFill.setColor(cn.aomcarfiled.ui.ButtonTokens.pressed(c));
                    cv.drawCircle(keyX[action], keyY, visR, pFill);
                }
                pEdge.setColor(cn.aomcarfiled.ui.ButtonTokens.outline(c));
                pEdge.setStyle(Paint.Style.STROKE);
                pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1f)));
                cv.drawCircle(keyX[action], keyY, visR, pEdge);
            }
            cv.restore();
            /*
             * m344（用户「上一首和下一首不用主题色」）：
             *
             * 切歌键改用中性色，只有中间的播放/暂停保留主题色 ——
             * 主题色只留一个主操作，视觉重心才不会被三颗键平分。
             *
             * 色值照抄桌面音乐卡 MediaControls 的 pSkip：
             *   Ui.nightPalette() ? 0xFFF0F0F0 : 0xFF000000
             * 三处（桌面卡 / 负一屏 / Dock）必须同一套，否则同一首曲子在不同
             * 位置呈现的强弱不一样，看着像没做好。
             *
             * 用明暗两级中性色而不是 GardenTone.textDim：卡面随昼夜翻转，
             * 深卡配浅图标、浅卡配黑图标，对比度才够。
             */
            int skipColor = Ui.nightPalette() ? 0xFFF0F0F0 : 0xFF000000;
            pIcon.setColor(isMid
                    ? (avail ? 0xFFFFFFFF : 0x66FFFFFF)
                    : Ui.alpha(skipColor, avail ? 1f : 0.55f));
            // 图标自身的按下缩放与圆底同源，否则圆缩了图标不缩，像两层贴纸。
            float s2 = pressed == action ? 0.94f : 1f;
            cv.save();
            cv.scale(s2, s2, keyX[action], keyY);
            drawTransport(cv, action, st.playing);
            cv.restore();
        }

        // m197（用户「播放后移动显示歌名歌手」）：m172 删掉的两行在这里回来——
        // 只在有会话且 layOut 判定宽度够时画，两行上下居中排在封面与三键之间。
        if (textRoom > 0f) {
            float textLeft = artR.right + Ui.dpf(c, 8);
            float titleSize = Math.min(Ui.dpf(c, 15f), h * 0.30f);
            float artistSize = Math.min(Ui.dpf(c, 12f), h * 0.24f);
            pTitle.setTextSize(titleSize);
            pArtist.setTextSize(artistSize);
            String title = st.title.length() > 0 ? st.title : "未在播放";
            String artist = st.artist.length() > 0 ? st.artist : st.pkg;
            title = Ui.ellipsize(pTitle, title, textRoom);
            artist = Ui.ellipsize(pArtist, artist, textRoom);
            // 两行作为一块在卡高内垂直居中：上行基线与下行基线对称于中线
            float lineGap = Ui.dpf(c, 2f);
            float blockH = titleSize + lineGap + artistSize;
            float top = (h - blockH) / 2f;
            cv.drawText(title, textLeft, top + titleSize * 0.86f, pTitle);
            cv.drawText(artist, textLeft, top + titleSize + lineGap + artistSize * 0.86f,
                    pArtist);
        }

        // m172（用户「删除音乐2个文字」）：歌名 + 歌手两行整块删除，卡片只留
        // 封面 + 三键 + 进度条。textLeft 仍是进度条起点，故保留。
        // m197：有会话时封面回到左缘，进度条起点跟着封面右缘走。
        float textLeft = artR.right + pad;
        // 卡底进度条（m22）：有会话且时长>0 才画；只读不 seek（见类注释）。
        // 位置用 nowPosition() 外推，播放中每秒 postInvalidate 自驱，暂停时静止。
        if (avail && st.duration > 0) {
            float half = Ui.dpf(c, 1.5f);
            float barY = h - pad - half;
            pTrack.setStrokeWidth(half * 2f);
            // m80：轨道右端从「上一首」左缘延到最右侧「下一首」箭头外缘
            // （keyX[NEXT] + keyHalf == w - pad）。m172 起卡上无文字，整条进度
            // 带直接铺到控制键前。ROUND 端头会外扩 half，故再内收 half。
            float barRight = w - pad - half;
            float barStrip = barRight - textLeft;
            cv.drawLine(textLeft, barY, barRight, barY, pTrack);
            long pos = Math.min(st.duration, Math.max(0, MediaBridge.nowPosition()));
            float f = pos / (float) st.duration;
            float bx = textLeft + barStrip * f;
            pBar.setStrokeWidth(half * 2f);
            cv.drawLine(textLeft, barY, bx, barY, pBar);
            cv.drawCircle(bx, barY, half * 1.15f, pBar);
            if (st.playing) postInvalidateDelayed(1000);
        }
    }

    /**
     * 跳曲双三角（prev/next）、播放三角 / 暂停双条——m154 起形状走
     * widget.TransportGlyph 共享绘制（与 DockView 底栏音乐区同源），本类只传
     * 各自的键位几何与画笔。播放/暂停主键放大 1.25 倍（命中圆内）。
     */
    private void drawTransport(Canvas cv, int action, boolean playing) {
        float size = keyHalf * 0.78f * 0.46f;
        float cx = keyX[action], cy = keyY;
        // m645：线宽与其它 dock 图形同一支口径（原为固定 1dp）
        TransportGlyph.draw(cv, tmpPath, action, playing, cx, cy, size,
                1.25f, cn.aomcarfiled.data.IconGrid.strokePx(
                        size, Ui.dpf(getContext(), 1.2f)), pIcon);
    }

    /** 命中：封面开应用、右侧三钮走 MediaBridge；几何与 onDraw 同源。 */
    private int hit(float x, float y) {
        Context c = getContext();
        // m193：键位依赖卡片宽度，onAtouch 前 onDraw 未必跑过（比如刚切档位），
        // 这里重算一遍保证绘制与命中永远同一套几何。
        // m197：封面左缘也依赖会话状态（贴三键 or 贴左缘），重算后要同步 artR，
        // 否则封面已经挪走、命中框还停在旧位置，点空白会误开音乐应用。
        if (getWidth() > 0 && getHeight() > 0) {
            float pad = artPadPx(c);
            float art = layOut(c, getWidth(), getHeight(), pad, MediaBridge.state().available);
            artR.set(artLeft, pad, artLeft + art, pad + art);
        }
        if (artR.contains(x, y)) return ACT_COVER;
        if (keyHalf <= 0) return NONE;
        float halfWidth = keyHalf + Ui.dpf(c, 6);
        if (Math.abs(y - keyY) > halfWidth) return NONE;
        // 窄卡下键距可能收到外切，容差圈会互相重叠——取最近的那颗，别按枚举顺序吞掉。
        int best = NONE;
        float bestDx = Float.MAX_VALUE;
        for (int action = MediaBridge.PREV; action <= MediaBridge.NEXT; action++) {
            float dx = Math.abs(x - keyX[action]);
            if (dx <= halfWidth && dx < bestDx) {
                best = action;
                bestDx = dx;
            }
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                pressed = hit(downX, downY);
                if (pressed != NONE) invalidate();
                return pressed != NONE;   // 空白处交回负一屏手势（左滑退出等）

            case MotionEvent.ACTION_MOVE:
                if (pressed != NONE && (Math.abs(e.getX() - downX) > slopPx
                        || Math.abs(e.getY() - downY) > slopPx)) {
                    pressed = NONE;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP: {
                int p = pressed;
                pressed = NONE;
                invalidate();
                if (p == NONE || hit(e.getX(), e.getY()) != p) return true;
                act(p);
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                pressed = NONE;
                invalidate();
                return true;

            default:
                return pressed != NONE;
        }
    }

    private void act(int action) {
        Context c = getContext();
        if (action == ACT_COVER) {
            // m126：与桌面音乐卡封面同一条链（关联 → 上次来源 → 已知名单），
            // 没设关联且没会话时也不再静默无事发生。
            MediaWidget.launchMusic(c);
            return;
        }
        // m126：与桌面 MediaControls 共用下发兜底，两卡状态与行为同步。
        MediaWidget.transportOrLaunch(c, action);
    }
}
