package cn.aomcarfiled.data;

/**
 * 负一屏底部栏横向几何（纯 Java，可离线断言）。
 *
 * m135 用户两句话：「负一屏应用按钮的位置和主页位置一致」「优化负一屏底部栏」。
 *
 * 前半句不在这里，落在 {@link cn.aomcarfiled.dock.DockMetrics#APPS_BUTTON_BOTTOM_DP}：
 * 九点钮的左缘/底距两页用同一常量算，负一屏不再自己加 14dp 内缩。
 *
 * 后半句在这里。原来的排布是「View 边界等距」：格子行、系统开关组、音乐卡各按
 * 自己的 leftMargin 累加，可每个 View 自带内衬 —— 开关组左右各 11dp*scale 的卡内衬、
 * 音乐卡封面又自带 8dp 内衬，宿主再统一加 10dp 缝。实机量出来的可见缝是三档
 * 33 / 11 / 31px，一排里三种节奏；底板右沿还比音乐卡外扩 10dp，右边比左边闷。
 *
 * 现在改成「看得见的边缘等距」：排布时把各组的内部内衬从 leftMargin 里扣掉，
 * 让视觉缝处处等于 {@link #PAD_DP}，底板内衬也用同一个数。判据是数学性质
 * （几个缝相等、右内衬等于缝），不是手感。
 *
 * 2026-11-18 用户「负一屏 dock 栏增加导航 2 个按钮」：插一组「回家 / 上班」紧凑
 * 双图标（{@link cn.aomcarfiled.widget.NavButtonsWidget} MODE_ICON），导航段同样
 * 按「可见边缘落在缝上」推进，音乐卡自动收窄。同日用户「位置调整为系统功能的左边」
 * 后，顺序定为 应用格 → 导航 → 系统开关 → 音乐卡。
 *
 * 2026-11-18 晚：曾短暂加过「组件间可拖动小白条把手」实现三道缝独立调宽，用户随后
 * 要求删除把手功能、但保留组件之间的间隔——故回到三道缝统一用 PAD_DP 的形态，
 * 无把手、不可单独调宽。组件间仍有缝（即「保留间隔」）。
 *
 * 只做加法：输入是各组自己的实测宽度（contentWidth 已含内部内衬），输出是各 View
 * 的 leftMargin；绘制侧一行没改。
 */
public final class GardenBarPolicy {

    private GardenBarPolicy() {}

    /** 九点钮右缘 → 底板左沿（dp）：钮是独立浮件，与底板留一道比组间缝更紧的缝。 */
    public static final int PLATE_GAP_DP = 6;

    /** 底板内衬 = 组间视觉缝（dp）：三道组件间缝都用它。 */
    public static final int PAD_DP = 10;

    /** 一次排布的横向结果（px，均为 View 的 leftMargin / 边界）。 */
    public static final class Boxes {
        public final int plateLeft, plateRight;
        public final int mapBtnLeft;
        public final int slotsLeft;
        public final int togglesLeft;
        public final int navLeft;
        public final int musicLeft, musicRight;

        Boxes(int plateLeft, int plateRight, int mapBtnLeft, int slotsLeft, int togglesLeft,
              int navLeft, int musicLeft, int musicRight) {
            this.plateLeft = plateLeft;
            this.plateRight = plateRight;
            this.mapBtnLeft = mapBtnLeft;
            this.slotsLeft = slotsLeft;
            this.togglesLeft = togglesLeft;
            this.navLeft = navLeft;
            this.musicLeft = musicLeft;
            this.musicRight = musicRight;
        }

        /** 底板宽：右沿 - 左沿（负值收成 0，别把 View 设成负宽）。 */
        public int plateWidth() {
            return Math.max(0, plateRight - plateLeft);
        }

        /** 音乐卡右外边距：右沿离屏右缘的距离（宿主设 rightMargin 用）。 */
        public int musicRightMargin(int screenWidthPx) {
            return Math.max(0, screenWidthPx - musicRight);
        }
    }

    /** 底板左沿 = 九点钮右缘 + 缝。 */
    public static int plateLeft(int buttonLeftPx, int sizePx, int plateGapPx) {
        return Math.max(0, buttonLeftPx) + Math.max(0, sizePx) + Math.max(0, plateGapPx);
    }

    /** 底板右沿 = 屏宽 - 右 insets - 外边距（外边距与九点钮底距同宽）。 */
    public static int plateRight(int screenWidthPx, int insetRightPx, int outerPx) {
        return Math.max(0, screenWidthPx) - Math.max(0, insetRightPx) - Math.max(0, outerPx);
    }

    /**
     * @param slotsOn          应用格子是否开启（关掉时整段收回，音乐卡左移）
     * @param slotsWidthPx     格子行实测宽（含行内格距）
     * @param navWidthPx       导航双图标组（回家/上班）实测宽；>0 时在控制中心右边插一段
     * @param togglesOn        系统快捷开关（控制中心长条钮）是否显示
     * @param togglesWidthPx   控制中心长条钮实测宽（含两端卡内衬）
     * @param togglesPadPx     控制中心单侧卡内衬：排布时扣掉，让长条外缘落在缝上
     * @param mapBtnWidthPx    m163：全屏导航模式切换钮宽；>0 时在应用格子右边插一格
     *                        （m188 起它排在应用格与控制中心之间，不再是底板第一格）
     * @param musicArtPadPx    音乐卡封面单侧内衬：同上，让封面左缘落在缝上
     *
     * 2026-11-21 用户「上班和回家按钮移动到控制中心按钮右边，导航按钮移动到控制中心按钮左边」：
     * 顺序由「应用格 → 导航 → 控制中心 → 音乐卡」改为
     * **应用格 → 导航箭头钮 → 控制中心 → 回家/上班 → 音乐卡**：回家/上班跨到控制中心右边，
     * 导航箭头钮（地图模式切换）退到应用格与控制中心之间。
     */
    public static Boxes compute(int screenWidthPx, int plateLeftPx, int plateRightPx, int padPx,
                                boolean slotsOn, int slotsWidthPx,
                                int navWidthPx,
                                boolean togglesOn, int togglesWidthPx, int togglesPadPx,
                                int mapBtnWidthPx,
                                int musicArtPadPx) {
        int left = Math.max(0, plateLeftPx);
        int right = Math.max(left, plateRightPx);
        int pad = Math.max(0, padPx);
        int tPad = Math.max(0, togglesPadPx);
        int artPad = Math.max(0, musicArtPadPx);

        int cursor = left + pad;

        // 底板内第一组：应用格子。m188 用户「导航按钮移动到控制中心按钮左边」，
        // 顺序定为「应用格 → 导航箭头钮 → 控制中心 → 回家/上班」，故格子先占第一格，
        // 导航模式钮退到格子右边（m163 时它是第一格，这次被格子换到了后面）。
        int slotsLeft = cursor;
        if (slotsOn && slotsWidthPx > 0) cursor = slotsLeft + Math.max(0, slotsWidthPx) + pad;

        // m163 全屏导航模式切换钮：现在排在应用格子右边、控制中心左边。
        int mapBtnLeft = cursor;
        if (mapBtnWidthPx > 0) cursor += Math.max(0, mapBtnWidthPx) + pad;

        // 控制中心长条钮按可见外缘定位：View 左沿 = 可见左缘 - 卡内衬。
        int togglesLeft = cursor - tPad;
        if (togglesOn && togglesWidthPx > 0) {
            cursor += Math.max(0, togglesWidthPx) - 2 * tPad + pad;
        }

        // m188：回家/上班双图标组挪到控制中心右边（原来在它左边）。
        int navLeft = cursor;
        if (navWidthPx > 0) cursor += Math.max(0, navWidthPx) + pad;

        // 音乐卡同理：封面左缘落在缝上，View 左沿再往左让出一个封面内衬。
        int musicLeft = Math.max(left, cursor - artPad);
        int musicRight = Math.max(musicLeft, right - pad);
        return new Boxes(left, right, mapBtnLeft, slotsLeft, togglesLeft,
                navLeft, musicLeft, musicRight);
    }
}
