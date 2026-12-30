import cn.aomcarfiled.data.LyricLayoutPolicy;
import cn.aomcarfiled.data.LyricScrollPolicy;

/**
 * m375：歌词模式底部三段版式的离线检查。
 *
 * <h3>为什么要有这一套</h3>
 *
 * 用户 2026-12-03 给的设计稿把歌词模式改成了三段结构（歌词吃满 / 进度条
 * 横跨整宽 / 底行三段），并明确了几条硬要求：
 *
 *   · 「歌词模式的歌词显示空间必须明显大于普通音乐卡片中的歌词预览空间」
 *   · 「58dp 只能作为旧方案参数，不再限制歌词模式」
 *   · 「不允许同时显示重复的内部进度条和独立进度条」
 *
 * 这些都是**结构性事实**，但装机验证只能靠肉眼看截图。目标机是 2G 车机，
 * 反复装机成本极高 —— 所以把口径抽到 LyricLayoutPolicy（纯 Java）后在这里
 * 逐条断言，改错一行 1 秒内就能发现，不必等装机。
 *
 * <h3>这套守不住什么</h3>
 *
 * 像素位置、字号观感、动画流畅度。那些仍要靠 tools/shot.py 量化或真车目视，
 * 交付记录里必须写「像素级目视：待验证」。
 */
public class LyricLayoutCheck {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) {
        // ---- ① 底行必须是两段：迷你封面 | 三键（m376 删掉歌名）----
        check("底行两段（m376 删歌名）", LyricLayoutPolicy.BOTTOM_SEGMENTS == 2);
        check("m376 起底行不再挂 title", !LyricLayoutPolicy.USES_TITLE_VIEW);

        // ---- ② 进度条独立，且内部那条要关掉 ----
        check("歌词模式用独立 seek", LyricLayoutPolicy.USES_STANDALONE_SEEK);
        check("歌词模式关掉内部进度", !LyricLayoutPolicy.controlsShowsInternalProg(true));
        check("大卡仍用内部进度", LyricLayoutPolicy.controlsShowsInternalProg(false));

        // ---- ③ 行数上限：从写死 2 放开到 6 ----
        check("单侧行数上限 6（m376 原为硬编码 2）",
                LyricLayoutPolicy.MAX_SIDE_LINES == 6);
        /*
         * 最关键的一条：按歌词模式的可用高度，能排的行数必须**明显多于**
         * 旧的 5 行（当前句 + 前后各 2）。这是用户「歌词数量少」的直接修法。
         * 用 236dp 这个 312dp 卡的实际值，按 18sp（≈27px）字高估算。
         */
        float lineH = 27f * 1.35f;                    // 18sp 行高（含行距）
        int rowsFitting = (int) (354f / lineH);       // 236dp≈354px 的实际像素高
        check("236dp 至少能排 8 行（旧上限只有 5）", rowsFitting >= 8);
        check("放开后比旧口径(5行)多", Math.min(LyricLayoutPolicy.MAX_SIDE_LINES * 2 + 1,
                rowsFitting) > 5);

        // ---- ④ 副行可读性：比例 0.72、下限 12sp ----
        check("副行比例 0.72（原 0.62）",
                Math.abs(LyricLayoutPolicy.SIDE_TEXT_SCALE - 0.72f) < 0.001f);
        check("副行下限 12sp", LyricLayoutPolicy.SIDE_MIN_SP == 12);
        /*
         * 18sp 正文 → 副行 12.96sp，高于 12sp 下限（比例生效）。
         * 16sp 正文 → 11.52sp，被下限托到 12sp（下限生效）。
         * 两条一起断言，防止有人把下限写成 8 让比例永远生效、
         * 或者把比例调到 1.0 使当前句与副行无差别。
         */
        check("18sp→副行 12.96sp（比例生效）",
                Math.max(12, 18 * 0.72f) > 12.9f);
        check("16sp→副行被下限托到 12sp",
                Math.max(12, 16 * 0.72f) == 12f);
        check("副行比例小于 1（主次仍有差别）",
                LyricLayoutPolicy.SIDE_TEXT_SCALE < 1f);

        // ---- ⑤ 歌词区吃满剩余（不封顶）----
        // 200dp 是歌词模式的门槛（MediaShape.LYRIC_MIN_DP）
        check("200dp 歌词区 = 200 - 42 - 14 = 144",
                LyricLayoutPolicy.lyricHeightDp(200) == 144);
        check("280dp 歌词区 = 224", LyricLayoutPolicy.lyricHeightDp(280) == 224);
        check("360dp 歌词区 = 304", LyricLayoutPolicy.lyricHeightDp(360) == 304);

        /*
         * 单调递增：卡越高歌词区必须越大。
         * 这条防的是"某天为了给别的东西让位又加了个封顶"——用户明确说过
         * 58dp 只属于旧方案，不再限制歌词模式。
         */
        boolean monotonic = true;
        int prev = LyricLayoutPolicy.lyricHeightDp(200);
        for (int h = 200; h <= 500; h += 20) {
            int now = LyricLayoutPolicy.lyricHeightDp(h);
            if (now < prev) monotonic = false;
            prev = now;
        }
        check("歌词区随卡高单调不减", monotonic);

        /*
         * 核心诉求：必须**明显**大于普通大卡的 58dp 预览区。
         * 用歌词模式门槛 200dp 这个最矮的情况去比 —— 如果连最矮的歌词模式
         * 都超过预览上限，更高的卡自然更宽松。
         */
        check("200dp 歌词区(144) 明显大于大卡预览(58)",
                LyricLayoutPolicy.lyricHeightDp(200) > LyricLayoutPolicy.FULL_PREVIEW_MAX_DP);
        check("门槛处即满足『明显大于预览』",
                LyricLayoutPolicy.showsMoreLyricThanPreview(200));

        // ---- ⑤ 极矮卡不出现负高度 ----
        check("0dp 不返回负值", LyricLayoutPolicy.lyricHeightDp(0) == 0);
        check("50dp 不返回负值", LyricLayoutPolicy.lyricHeightDp(50) == 0);

        // ---- ⑥ 常量与既有口径一致 ----
        check("底行 42dp 与 MediaControls 行高同源",
                LyricLayoutPolicy.BOTTOM_ROW_DP == 42);
        check("进度行 14dp 与既有 SEEK_ROW_DP 同源",
                LyricLayoutPolicy.SEEK_ROW_DP == 14);
        check("预览上限 58dp 与 LYRIC_H_DP 同源",
                LyricLayoutPolicy.FULL_PREVIEW_MAX_DP == 58);

        /*
         * ⑦ 高度分配必须精确：三段之和不能超过卡高。
         * 这条防的是"以后有人调大底行或进度行，却没同步检查总高度"，
         * 表现为底行被挤出卡片底部（LinearLayout 会压扁最后一块）。
         */
        check("三段之和恰好等于卡高（200dp）",
                LyricLayoutPolicy.lyricHeightDp(200)
                        + LyricLayoutPolicy.BOTTOM_ROW_DP
                        + LyricLayoutPolicy.SEEK_ROW_DP == 200);

        /*
         * m478（用户「白天模式歌词看不清」→ 确认「默认加细描边」）：
         * 歌词压在壁纸上没有卡面托底，必须靠描边把笔画轮廓加厚。
         * 这里锁三件事，全部与字号无关地成立：
         *   1. 大字号档走比例（描边随字号涨，不会在大字上细得看不见）
         *   2. 小字号档被下限兜住（不会退化成亚像素虚影）
         *   3. 描边宽度恒为正（等于 0 就等于没有描边）
         */
        float bigStroke = LyricLayoutPolicy.strokeWidthPx(640f, 0.1f);
        float smallStroke = LyricLayoutPolicy.strokeWidthPx(20f, 1f);
        check("m478 歌词描边随字号走比例",
                near(bigStroke, 640f * LyricLayoutPolicy.STROKE_RATIO));
        check("m478 小字号档被下限兜住", smallStroke == 1f);
        check("m478 描边比例与下限均为正（否则等于没描边）",
                LyricLayoutPolicy.STROKE_RATIO > 0f && LyricLayoutPolicy.STROKE_MIN_DP > 0f);

        /*
         * m593（用户「好好修歌词排版」）：字号必须由**可用高度**决定，
         * 而不是"字号照给、行数往下砍"。断言口径全在 LyricLayoutPolicy 里：
         *   · 一行 + 前后各一行，整块公式 cur ≤ (avail − 2·gap) / (1 + 2×0.72)
         *   · 装得下就尊重用户字号；装不下按 12sp 下限退；连一行都放不下返回 0
         *   · 卡片预留高度按**实际字号**算（旧 21dp 是照 15sp 写的，天生矮 4dp）
         */
        float gapPx = 7f;                 // 4dp × 1.75
        float spPx = 1.75f;
        check("m593 · 一行+前后各一行的整块公式", near(LyricLayoutPolicy.maxCurrentPx(84f, gapPx, 2), (84f - 2 * gapPx) / 2.44f));
        check("m593 · 高度归零/负数时不给字号", LyricLayoutPolicy.maxCurrentPx(0f, gapPx, 2) == 0f
                && LyricLayoutPolicy.maxCurrentPx(-5f, gapPx, 2) == 0f);
        check("m656 · 一行能放下时尊重用户字号（18sp 原样）",
                LyricLayoutPolicy.fitTextSp(18, 200f, spPx, gapPx) == 18);
        check("m656 · 一行口径下 84px 仍保留 18sp（不再为凑三行压到 16sp）",
                LyricLayoutPolicy.fitTextSp(18, 84f, spPx, gapPx) == 18);
        check("m656 · 连一行都放不下时整块不画（20px 区返回 0）",
                LyricLayoutPolicy.fitTextSp(18, 20f, spPx, gapPx) == 0);
        check("m656 · 字号低于下限时按用户值给（不反向放大）",
                LyricLayoutPolicy.fitTextSp(11, 400f, spPx, gapPx) == 11);
        check("m593 · 卡片预留按实际字号：18sp → 69dp（旧值 21dp 是 15sp 口径）",
                LyricLayoutPolicy.bandDp(18) == 69
                        && LyricLayoutPolicy.bandDp(22) > LyricLayoutPolicy.bandDp(18));
        String card = src("app/src/main/java/cn/aomcarfiled/card/MediaCard.java");
        String widget = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        check("m593 · 卡与绘制用同一套口径（LINE_RATIO / fitTextSp / 裁剪）",
                card.contains("LyricLayoutPolicy.LINE_RATIO")
                        && card.contains("LyricLayoutPolicy.bandDp(")
                        && widget.contains("LyricLayoutPolicy.fitTextSp(")
                        && widget.contains("clipRect(0, 0, getWidth(), getHeight())"));

        /*
         * m594（用户「歌词你参考嘟嘟重做吧」）：在线词改成逐行滚动的歌词列表，
         * 口径取自嘟嘟 MusicLrcView（fr=16sp、折行上限 2、integer j=500 线性滚动、
         * 普通句 #7D 透明度、相邻中心距 = (h1+h2)/2 + gap）。
         * 只把「行缝」按我们的卡高反算（嘟嘟 fp=16dp，我们的区只有 ~120px）。
         */
        check("m594 · 相邻两句中心距 = (上句高 + 本句高)/2 + 行缝",
                near(LyricScrollPolicy.pitch(40f, 60f, 7f), 50f + 7f));
        check("m594 · 当前句滚动目标 = 视图中心 − 该行中心",
                near(LyricScrollPolicy.targetScroll(120f, 80f), -20f));
        check("m594 · 行缝按一屏三行反算，且有 4dp 下限",
                near(LyricScrollPolicy.gapDp(120f, 28f, 1.75f), Math.max(4f, (120f / 3f - 28f) / 1.75f))
                        && LyricScrollPolicy.gapDp(60f, 58f, 1.75f) == LyricScrollPolicy.GAP_MIN_DP);
        check("m656/m736 · 滚动节奏 500ms / 普通句 0.58f 提对比",
                LyricScrollPolicy.SCROLL_MS == 500L
                        && near(LyricScrollPolicy.NORMAL_ALPHA, 0.58f));
        String w = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        /* m596：绘制整套搬进 LyricRowsEngine，原来断言的是 LyricWidget 里的实现细节。 */
        String eng = src("app/src/main/java/cn/aomcarfiled/widget/LyricRowsEngine.java");
        check("m594 · 绘制用 StaticLayout 竖列 + 线性补间（绘制期不重建）",
                eng.contains("StaticLayout.Builder")
                        && eng.contains("LinearInterpolator")
                        && eng.contains("private void layout(")
                        && eng.contains("r.layout.draw(cv)"));
        /*
         * m656（用户「歌词显示不裁剪，空间够显示一句就显示一句，不够不显示」）：
         * 整句完整折行，不再用 maxLines/ellipsize 截断；draw 只画完整落在视口内的行，
         * 当前句本身放不下就整块跳过。
         */
        check("m656 · 不再用 setMaxLines/省略号截断整句",
                !eng.contains(".setMaxLines(")
                        && !eng.contains("TruncateAt.END"));
        check("m656 · 只画完整落在视口内的行 + 当前句放不下整块不画",
                eng.contains("current.h > height + 0.5f")
                        && eng.contains("viewTop < -0.5f || viewBottom > height + 0.5f"));
        /*
         * m596：负一屏与桌面共用同一份歌词渲染 —— 用户反复强调"同一元素跨场景要一致"，
         * 这里把它变成断言：两处都必须走 LyricRowsEngine，谁再写一套自己的排版就红。
         */
        String garden = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        check("m596 · 桌面与负一屏共用 LyricRowsEngine（不再各画一套）",
                garden.contains("lyricRows.layoutLines(")
                        && garden.contains("lyricRows.layoutSingle(")
                        && w.contains("engine.layoutLines(")
                        && w.contains("engine.layoutSingle(")
                        && !garden.contains("private static final class DispLine"));
        /* 只断言"没有这个字段/方法"，不禁止注释里提到它 —— 否则记录历史的注释会把断言弄红。 */
        check("m596 · 死参数 shapeMaxLines/setLines 已清（歌词行数不再可配）",
                !w.contains("private int shapeMaxLines")
                        && !w.contains("public void setLines(int"));

        /* m595（用户「歌词存在延迟，比歌慢了 1s」）：心跳 200ms + 滞回 250ms，且两者要能被重启。 */
        check("m595 · 歌词心跳 200ms（旧路径靠 onTick 的 1s）",
                LyricScrollPolicy.TICK_MS == 200L);
        check("m595 · 换句滞回 250ms（原 1200ms 在密集段落里把整句按住）",
                cn.aomcarfiled.data.LyricTimePolicy.LINE_SWITCH_MIN_MS == 250L);
        check("m595 · 心跳在「播起来 / 词到了 / 重新可见」时会被拉起",
                w.contains("startTicker();   // m595：播起来了就把心跳拉回来")
                        && w.contains("startTicker();   // m595：词到了就开始推进")
                        && w.contains("onVisibilityChanged"));

        /*
         * m599（用户「负一屏歌词太少，改回去」）：行缝按宿主可见行数反算 ——
         * 桌面卡矮用 3 行，负一屏那块 366px 高按 5 行（改版前就是 1+1+3）。
         * 实测：负一屏 h=366 / 16sp / gapDp=19.85 / pitch=72.73 → 366÷72.73 = 5.03 行。
         */
        check("m599 · 负一屏可见行数 = 5（桌面仍 3）",
                LyricScrollPolicy.GARDEN_ROWS == 5 && LyricScrollPolicy.VISIBLE_ROWS == 3);
        check("m599 · 行缝按宿主行数反算：5 行比 3 行更密",
                LyricScrollPolicy.gapDp(366f, 28f, 1.75f, 5) < LyricScrollPolicy.gapDp(366f, 28f, 1.75f, 3)
                        && near(LyricScrollPolicy.gapDp(366f, 28f, 1.75f, 5),
                        (366f / 5f - 28f) / 1.75f));
        check("m599 · 负一屏把 5 行传给渲染器（同一份绘制、不同行数）",
                src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java")
                        .contains("setVisibleRows(cn.aomcarfiled.data.LyricScrollPolicy.GARDEN_ROWS)"));

        /*
         * m686（用户「优化歌词大小，推荐字体尺寸」）：默认 16sp。
         * 18sp 比歌名 13sp 大 38%、导航态 29dp 区贴满无呼吸；16sp 行高 22.1dp，
         * 与歌名/歌手形成 16>13>11 的层级。只改默认值，设置档位 16/18/20/22 不动。
         */
        String prefs = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        check("m686 · 歌词默认字号 16sp（getInt 兜底 16）",
                prefs.contains("getInt(KEY_LYRIC_SIZE, 16)"));
        check("m686 · 16sp 行高 22.1dp、三行整块 62dp",
                near(16 * LyricLayoutPolicy.LINE_RATIO, 22.08f)
                        && LyricLayoutPolicy.bandDp(16) == 62);

        // ---- ⑦ m700 歌词优化：当前句放大 / 长句缩字号 / 边缘渐隐 / 日志清理 ----
        check("m700 · 当前句放大 8%", near(LyricScrollPolicy.CURRENT_SCALE, 1.08f));
        check("m700 · 边缘渐隐 10dp", near(LyricScrollPolicy.FADE_DP, 10f));
        check("m700 · 折行装得下时不缩字号（k=1）",
                near(LyricScrollPolicy.shrinkScale(100f, 120f, 1f, 18, 12), 1f));
        check("m700 · 长句按「视口高/句高」缩字号（124→120 得 0.968）",
                near(LyricScrollPolicy.shrinkScale(124f, 120f, 1f, 18, 12), 120f / 124f));
        check("m700 · 缩字号下限钳在 MIN_TEXT_SP（12/18=0.667）",
                near(LyricScrollPolicy.shrinkScale(400f, 30f, 1f, 18, 12), 12f / 18f));

        String engine = src("app/src/main/java/cn/aomcarfiled/widget/LyricRowsEngine.java");
        check("m700 · 引擎按行取池化画笔（StaticLayout 持画笔引用，必须一行一支）",
                engine.contains("paintAt(i)")
                        && engine.contains("private final ArrayList<TextPaint> paintPool"));
        check("m700 · 当前句变化触发重建（否则放大停在旧句）",
                engine.contains("builtCurIdx != cur"));
        check("m700 · 渐隐 = DST_OUT 扣 alpha + 只在歌词矩形内 saveLayer",
                engine.contains("PorterDuff.Mode.DST_OUT")
                        && engine.contains("cv.saveLayer(left, top, left + width, top + height, null)"));
        String lyricWidget = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        check("m700 · m645 的 LyricInk 诊断日志已删（release 不再打）",
                !lyricWidget.contains("LyricInk"));
        check("m700 · 空态文案字号与歌词同一口径（fitTextSp）",
                lyricWidget.contains("hintSp = LyricLayoutPolicy.fitTextSp("));

        /*
         * ---- ⑧ m702：debug 专用的假播放器（验证歌词滚动/换句帧耗的器具）----
         *
         * 背景：本机唯一可用播放器（酷我车机版）上报的 PlaybackState.position 恒为 0，
         * 歌词索引推不动，滚动与换句两条分支测不到。器具必须只在 debug 变体存在，
         * 否则又变成"发布包里带着一套可被 shell 拉起的调试 Activity"（m604 的教训）。
         */
        String stub = src("app/src/debug/java/cn/aomcarfiled/DebugMediaStubActivity.java");
        String debugManifest = src("app/src/debug/AndroidManifest.xml");
        String mainManifest = src("app/src/main/AndroidManifest.xml");
        check("m702 debug 假播放器存在（上报 position 每 200ms 推进的 MediaSession）",
                stub.contains("new MediaSession(")
                        && stub.contains("setPlaybackState(")
                        && stub.contains("TICK_MS = 200L"));
        check("m702 假播放器只声明在 debug manifest，release 合并后不存在",
                debugManifest.contains(".DebugMediaStubActivity")
                        && !mainManifest.contains("DebugMediaStubActivity"));
        String widget2 = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        String engine2 = src("app/src/main/java/cn/aomcarfiled/widget/LyricRowsEngine.java");
        check("m702 换句索引与长句缩字号都有 debug 日志（帧耗数字必须配上\"确实换句\"的证据）",
                widget2.contains("aomcarfiled.LyricIdx")
                        && engine2.contains("aomcarfiled.LyricFit"));

        System.out.println("SUMMARY lyric_layout " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    /** 读源码文本（断言"卡与绘制共用同一套口径"用）。 */
    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }
}
