package cn.aomcarfiled.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

import cn.aomcarfiled.compat.HavalHeadlights;
import cn.aomcarfiled.data.DayNightPolicy;
import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.data.Prefs;

/**
 * 昼夜切换页（m286 重设计）。
 *
 * <h3>为什么推倒重来</h3>
 *
 * m112~m285 这版是"每个模式一行、标题 + 两行说明 + 分隔线"，实测单行约 100dp：
 * 一屏（右栏可视约 411dp）只放得下 3 个模式，看完 8 个要滚三屏；而且
 *
 * 1. **同一件事有两个入口**：模式列表里的「跟随高德地图」与下面「与高德昼夜联动」
 *    的三选一（m284 做的）本质是一个状态，用户读完不知道点哪个才算数。
 * 2. **参数与模式割裂**：亮度阈值 / 城市坐标 / 大灯状态堆在页尾独立卡里，
 *    选中「日出日落」后必须滚下去找它的坐标配置。
 * 3. **没有全局预览**：当前是日还是夜、由谁生效，只能回桌面看。
 *
 * <h3>新结构（自上而下）</h3>
 *
 * <pre>
 *   手动指定      日间 / 夜间 两个分段按钮，点即生效
 *   自动判断      6 个模式的单选列表：名称 · 右侧现值 · 圆点
 *                 └ 选中项的参数就地展开（不再有页尾"当前模式参数"卡）
 *   切换设置      昼夜切换延迟
 * </pre>
 *
 * <p>m328：原先最上面还有一块「状态卡」（迷你桌面预览 + 当前结论 + 「桌面当前配色」），
 * 用户要求删除 —— 切完之后桌面上直接就能看见配色，设里画一个 40dp 缩略图是多余的；
 * 当前是哪个模式，分段按钮与模式列表的圆点也已标出。
 *
 * <h3>行的形态为什么改成「单行 + 右侧现值 + 圆点」</h3>
 *
 * 说明文字在**未选中**时没有信息价值（用户是在挑一个，不是在读每个模式的说明书），
 * 而"这个模式现在读到什么值"（系统日/夜、亮度 60、北京、大灯无信号）反而是选它的
 * 依据。把说明压成右侧现值后单行降到约 46dp，6 个模式一屏可见，同时信息量更大。
 * 完整说明只在选中项的参数区里出现，那时才需要它。
 */
public final class NightSettings {
    private NightSettings() { }

    /** 模式名（含手动两项）沿用 {@link NightMode#MODE_NAMES}，不另起一套文案。 */
    private static final String[] MODE_NAMES = NightMode.MODE_NAMES;

    public static void populateModeSettings(Activity activity, LinearLayout container, Runnable onChanged) {
        final int selected = NightMode.mode(activity);

        /*
         * m328（用户「昼夜切换内的桌面当前配色，看的到」→ 选定「整张状态卡删掉」）：
         * 页首那块「迷你桌面预览 + 日间/夜间 + 桌面当前配色」的 StatusCard 已移除。
         *
         * 为什么可以不要：当前是哪个模式，下面「手动指定」的分段按钮和
         * 「自动判断」列表的实心圆点都已经标出；这一块只是在做第二次表达。
         * 它原本的价值是「让你确认当前配色长什么样」，而配色本身在切完之后
         * 桌面上直接就能看见 —— 不需要在设置页里再画一个 40dp 的缩略图。
         *
         * 顺带删掉两个内部类 StatusCard / Preview，避免留死代码。
         */

        // ---------------- 手动指定 ----------------
        SettingsGroup.group(container, "手动指定", new SegmentRow(activity, selected, onChanged));

        // ---------------- 自动判断 ----------------
        ArrayList<View> auto = new ArrayList<>();
        for (int mode = 0; mode < MODE_NAMES.length; mode++) {
            if (mode <= DayNightPolicy.NIGHT) continue;      // 手动两项已由分段按钮表达
            auto.add(new ModeRow(activity, mode, mode == selected, onChanged));
        }
        SettingsGroup.group(container, "自动判断", auto.toArray(new View[0]));

        // ---------------- 选中项参数（就地，不再独立成组）----------------
        ArrayList<View> params = buildParams(activity, selected, onChanged);
        if (!params.isEmpty()) {
            /*
             * m291 用户「高德联动和当前模式参数这行文本没必要残留」。
             *
             * 这两个标题原本是为了在长列表里做视觉分隔，但现在参数行就在
             * 选中模式的正下方、且样式与模式行完全不同（带说明小字），
             * 标题反而成了多余的第三层文字。所以直接 card() 出卡、不加 head()。
             *
             * 用 card() 而不是 group()：后者会先插一个分组标题，我们要的正是
             * "有卡没标题"。
             */
            SettingsGroup.card(container, params.toArray(new View[0]));
        }

        // ---------------- 切换设置 ----------------
        SettingsGroup.group(container, "切换设置", delayRow(activity, onChanged));
    }

    /**
     * 选中模式的参数行。空列表 = 该模式没有可调参数（日间/夜间/跟随系统都是零参数）。
     *
     * 写明「零参数就不出卡」的理由：m112 曾为手动模式留一张只说"当前模式无需额外参数"
     * 的空卡，实测是纯噪声——用户不会因为它而知道更多。
     */
    private static ArrayList<View> buildParams(Activity a, int selected, Runnable onChanged) {
        ArrayList<View> rows = new ArrayList<>();

        if (DayNightPolicy.usesBrightness(selected)) {
            rows.add(valueRow(a, "夜间亮度阈值",
                    NightMode.brightnessThreshold(a) + " / 255",
                    "屏幕亮度 ≤ 此值时该条件成立；读不到亮度时这一路不参与判定",
                    () -> InputSheet.show(a, "夜间亮度阈值", "0—255",
                            "" + NightMode.brightnessThreshold(a), value -> {
                                try {
                                    int number = Integer.parseInt(value.trim());
                                    if (number < 0 || number > 255) throw new NumberFormatException();
                                    NightMode.setBrightnessThreshold(a, number);
                                    refresh(a, onChanged);
                                } catch (NumberFormatException ignored) {
                                    Toast.makeText(a, "请输入0—255的整数", Toast.LENGTH_SHORT).show();
                                }
                            })));
            /*
             * m357（对齐嘟嘟 SDATA_CHANGE_SKIN_LIANGDU_FANZHUAN）：亮度判据反翻转。
             * 只在亮度参与判定的模式出现；用一个二选一面板而非裸 Switch，
             * 和阈值行同一套交互（车机触控不易误触小开关）。默认"正常"，
             * 不改变任何老用户的既有行为。
             */
            boolean inverted = NightMode.brightnessInverted(a);
            rows.add(valueRow(a, "亮度判据方向",
                    inverted ? "翻转（亮=夜）" : "正常（暗=夜）",
                    inverted ? "屏幕亮度高于阈值时判为夜间，适配特殊车机 ROM"
                             : "屏幕亮度低于等于阈值时判为夜间",
                    () -> {
                        Sheet.Item[] items = new Sheet.Item[]{
                                new Sheet.Item((inverted ? "" : "✓ ") + "正常（暗=夜）",
                                        Ui.TEXT, () -> {
                                    NightMode.setBrightnessInverted(a, false);
                                    refresh(a, onChanged);
                                }),
                                new Sheet.Item((inverted ? "✓ " : "") + "翻转（亮=夜）",
                                        Ui.TEXT, () -> {
                                    NightMode.setBrightnessInverted(a, true);
                                    refresh(a, onChanged);
                                })
                        };
                        Sheet.show(a, "亮度判据方向", "极端车机 ROM 的亮度语义反转，普通车机保持正常", items);
                    }));
        }

        if (selected == DayNightPolicy.SUN || selected == DayNightPolicy.SUN_BRIGHTNESS) {
            boolean ok = DayNightPolicy.validCoordinates(Prefs.weatherLat(a), Prefs.weatherLon(a));
            String city = Prefs.weatherCityName(a);
            /*
             * m332（用户「日出日落位置」说明文本删除）：已配置时只显示位置本身，
             * 不再解释"坐标从哪来、太阳高度角怎么算"。
             *
             * 未配置时保留一句「请先选天气城市」—— 那不是说明，是操作指引；
             * 删了用户就不知道自己该做什么，只能干瞪着一个「未配置」。
             */
            rows.add(valueRow(a, "日出日落位置",
                    ok ? (city.length() == 0 ? "已配置坐标" : city) : "未配置",
                    ok ? null : "请先选天气城市",
                    null));
        }

        if (selected == DayNightPolicy.HEADLIGHTS) {
            String status = HavalHeadlights.statusText();
            rows.add(valueRow(a, "大灯信号", shortSignal(status), status, null));
        }

        /*
         * m311（用户「删除」，配图是昼夜页里那一行）：
         * 「高德昼夜状态 · 点击重查」这一整格已去掉，所以整个 AMAP 分支随之消失。
         *
         * <h4>为什么删是对的</h4>
         *
         * 它显示的是**诊断信息**：
         *
         *   已接入：系统推断（高德未回报 · uiMode=日 亮度=日）· 高德日间
         *
         * 这不是用户能用来做选择的参数 —— 他看到的是内部字段名（uiMode、亮度），
         * 既不能改、也不能据此做什么。与 m291 删「正在生效：…」、m294 删
         * 「联动方向」是同一条线：**设置页只留能改的东西**。
         *
         * <h4>排查能力没有丢</h4>
         *
         * `AmapDayNightState.statusText()` / `requestNow()` 都保留：
         * 自检（CheckGardenNight）靠它断言接入状态，RuntimeLog 靠它记排查线索。
         * 删掉的只是"把诊断字段摆在用户设置页上"这一处展示。
         *
         * <h4>为什么连 if 一起删</h4>
         *
         * 同 m294 的处理：留一个空分支只会让人以为"这里少了什么"。
         * 高德档现在没有任何可配置项（推送是默认行为），本来就不需要参数区。
         */
        /*
         * m294：非 AMAP 分支原来有一行「联动方向 / 高德跟随桌面」，已按用户要求删除。
         */

        return rows;
    }

    private static View delayRow(Activity a, Runnable onChanged) {
        int delay = NightMode.delaySeconds(a);
        return valueRow(a, "昼夜切换延迟",
                delay == 0 ? "立即切换" : delay + " 秒",
                delay == 0 ? "自动来源一变就立刻切换" : "自动来源需持续稳定该时长才切换，避免亮度临界值反复跳变",
                () -> {
                    int[] delays = {0, 1, 2, 3, 4, 5, 6, 10, 15, 30};
                    Sheet.Item[] items = new Sheet.Item[delays.length];
                    for (int i = 0; i < delays.length; i++) {
                        final int seconds = delays[i];
                        items[i] = new Sheet.Item((seconds == NightMode.delaySeconds(a) ? "✓ " : "")
                                + (seconds == 0 ? "立即切换" : seconds + "秒"), Ui.TEXT, () -> {
                            NightMode.setDelaySeconds(a, seconds);
                            refresh(a, onChanged);
                        });
                    }
                    Sheet.show(a, "昼夜切换延迟", "自动来源持续稳定后切换，避免亮度临界值反复跳变", items);
                });
    }

    /** 把状态长文案压成参数行放得下的短词。 */
    private static String shortSignal(String status) {
        if (status == null) return "无信号";
        if (status.contains("夜间")) return "夜间";
        if (status.contains("日间")) return "日间";
        if (status.contains("查询")) return "查询中";
        if (status.contains("无信号") || status.contains("未回报")) return "无信号";
        return status.length() > 8 ? status.substring(0, 8) + "…" : status;
    }

    // ================================================================= 行控件

    /**
     * 手动指定的两段按钮。
     *
     * 用分段而不是两行单选：日间/夜间是同一维度的两个值（互斥、必选其一、无参数），
     * 分段按钮正好表达"二选一即刻生效"，也比两行省一半高度。
     */
    private static final class SegmentRow extends LinearLayout {
        SegmentRow(Activity a, int selected, Runnable onChanged) {
            super(a);
            setOrientation(HORIZONTAL);
            setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));

            for (int mode = DayNightPolicy.DAY; mode <= DayNightPolicy.NIGHT; mode++) {
                final int target = mode;
                final boolean on = selected == mode;
                TextView seg = new TextView(a);
                seg.setText(MODE_NAMES[mode]);
                seg.setGravity(Gravity.CENTER);
                Ui.textSize(seg, 15);
                /*
                 * 选中/未选中的区分不能只靠描边色：第一版未选中用 EDGE 描边、选中用
                 * ACCENT 描边，而日间 EDGE 是 0x99FFFFFF（近白），在浅卡上边界几乎消失，
                 * 实测两个按钮看着一模一样。改成三重区分——填充、文字色、字重：
                 *   选中 = 强调色 14% 填充 + 强调色文字 + 粗体
                 *   未选 = 透明填充 + 弱化文字 + 常规
                 */
                seg.setTextColor(on ? Ui.ACCENT : Ui.TEXT_FAINT);
                seg.setTypeface(Ui.typeface(on ? 2 : 1));
                seg.setBackground(on
                        ? Ui.rounded(Ui.alpha(Ui.ACCENT, 0.16f), Ui.dpf(a, 10))
                        : Ui.rounded(Ui.alpha(Ui.TEXT, 0.04f), Ui.dpf(a, 10)));
                seg.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
                seg.setOnClickListener(v -> {
                    if (NightMode.mode(a) == target) return;   // 已选则不重建，避免无谓闪一下
                    NightMode.setMode(a, target);
                    refresh(a, onChanged);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (mode == DayNightPolicy.DAY) lp.rightMargin = Ui.dp(a, 8);
                addView(seg, lp);
            }
        }
    }

    /**
     * 一个自动模式 = 一行：名称 · 圆点。
     *
     * <h4>为什么没有右侧"实时值"</h4>
     *
     * m286 第一版在右侧放了这个模式此刻的读数（系统日间 / 阈值 60 / 北京 / 无信号）。
     * 用户否掉了：「自动判断说明不合适，一般选完模式后不会变了」。
     *
     * 这个判断是对的，两个理由：
     *  ① **这页是一次性配置，不是仪表盘**。用户装好车机后选一次模式就再不回来；
     *     给一个不回来的人看实时读数，等于给每行都加一份永远没人读的噪声。
     *  ② **右侧值与下方参数区是同一个数**。选中「跟随屏幕亮度」时，右侧写"阈值 60"，
     *     下方参数区第一行也写"阈值 60"——同一页里重复两遍，既冗余又让人以为是两个设置。
     *
     * 所以行里只留「名称 + 圆点」。选中项要看的那些数（阈值/城市/信号）在它正下方的
     * 参数组里，那里才是它们该出现的位置：需要配置时才出现，不需要时一行不留。
     *
     * 圆点是自绘 View 而不是 RadioButton：本工程零 androidx、也不引 AppCompat 主题，
     * RadioButton 默认会带上系统的选中色与尺寸，和这套自绘配色对不上。
     */
    private static final class ModeRow extends LinearLayout {
        ModeRow(Activity a, int mode, boolean on, Runnable onChanged) {
            super(a);
            final int target = mode;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));

            TextView name = new TextView(a);
            name.setText(MODE_NAMES[mode]);
            Ui.textSize(name, 15);
            name.setTextColor(on ? Ui.ACCENT : Ui.TEXT);
            name.setTypeface(Ui.typeface(on ? 2 : 1));
            addView(name, new LinearLayout.LayoutParams(0, -2, 1f));

            addView(new Dot(a, on), new LinearLayout.LayoutParams(Ui.dp(a, 18), Ui.dp(a, 18)));

            setOnClickListener(v -> {
                if (NightMode.mode(a) == target) return;
                NightMode.setMode(a, target);
                refresh(a, onChanged);
            });
            setContentDescription(MODE_NAMES[mode]);
        }
    }

    /**
     * m286：模式行右侧的"实时值"曾在这里（liveValue + systemNight）。
     *
     * 用户「自动判断说明不合适，一般选完模式后不会变了」后整体删除。删除理由见
     * {@link ModeRow} 的注释：这页是一次性配置，且右侧值与下方参数区重复。
     * 需要看某个源的读数时，选中它，值就在参数组里（那边是唯一出口）。
     */

    /** 单选圆点：选中实心、未选中空心细描边。 */
    private static final class Dot extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean on;

        Dot(Activity a, boolean on) {
            super(a);
            this.on = on;
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.62f;
            if (on) {
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(Ui.ACCENT);
                cv.drawCircle(cx, cy, r, p);
            } else {
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, Ui.dpf(getContext(), 1.5f)));
                p.setColor(Ui.alpha(Ui.EDGE, 1f));
                cv.drawCircle(cx, cy, r, p);
            }
        }
    }

    /**
     * 一行「左标题 + 右值 + ›」的可点行（参数项与延迟共用）。
     *
     * 与 SettingsActivity.valueRow 的区别：这版把说明放在**第二行**而不是只给右值，
     * 因为参数项的说明（"读不到亮度时不参与判定"）是用户真正需要读的内容，
     * 右值只承担"现在是多少"。
     */
    private static View valueRow(Activity a, String title, String value, String detail,
                                 Runnable open) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 16);
        box.setPadding(pad, Ui.dp(a, 14), pad, Ui.dp(a, 14));

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(a);
        label.setText(title);
        Ui.textSize(label, 15);
        label.setTextColor(Ui.TEXT);
        top.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView val = new TextView(a);
        val.setText(value == null ? "" : value);
        Ui.textSize(val, 13);
        val.setTextColor(Ui.TEXT_DIM);
        val.setGravity(Gravity.END);
        top.addView(val, new LinearLayout.LayoutParams(-2, -2));

        if (open != null) {
            TextView chev = new TextView(a);
            chev.setText("›");
            Ui.textSize(chev, 16);
            chev.setTextColor(Ui.TEXT_FAINT);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.leftMargin = Ui.dp(a, 6);
            top.addView(chev, clp);
        }
        box.addView(top, new LinearLayout.LayoutParams(-1, -2));

        if (detail != null && detail.length() > 0) {
            TextView hint = new TextView(a);
            hint.setText(detail);
            Ui.textSize(hint, 11);
            hint.setTextColor(Ui.TEXT_FAINT);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
            hp.topMargin = Ui.dp(a, 4);
            box.addView(hint, hp);
        }

        if (open != null) box.setOnClickListener(v -> open.run());
        return box;
    }

    private static void refresh(Activity activity, Runnable onChanged) {
        Ui.applyTheme(activity);
        if (onChanged != null) onChanged.run();
    }

    // ================================================================= 联动（m289 重定语义）

    /*
     * m289 用户「应该是高德联动产生了冲突，当不使用桌面跟随高德时，
     * 其他选择默认将桌面昼夜同步至高德」。
     *
     * 这里原来有 applyAmapLinkForCheck / LINK_* / amapLinkState / setAmapLink 一整套
     * "三档联动"机制（m284 立的），现在整体删除。原因是那套机制本身就是冲突源：
     *
     * 它把「联动方向」做成了**独立于昼夜模式**的第二个维度，于是可以组合出
     * "模式=日出日落（桌面会按日落变黑）+ 联动=不联动（高德不动）"这种
     * 自相矛盾的状态——用户看到桌面黑了、地图还是白的，还得再找一处开关
     * 才知道为什么。而且 sync_amap_night 默认 false，新机器上推送压根没开。
     *
     * 现在的模型只有一个维度：
     *
     *     mode == AMAP（桌面跟随高德）→ 收方向，不回推（防回环）
     *     其它一切模式                → 推方向：桌面算完，同步给高德
     *
     * 这个判断直接写在 NightMode.syncAmap() 的守门条件里（mode==AMAP 就 return），
     * 不需要在这里存第二份状态。少一个字段就少一种不可能组合。
     */
}
