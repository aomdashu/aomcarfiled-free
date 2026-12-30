package cn.aomcarfiled.data;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Pure day/night rules; coordinates use east-positive longitude, without GPS or network.
 *
 * m107（用户「昼夜模式增加组合模式……哈弗大灯使用嘟嘟哈弗接口数据」）：
 * 新增组合模式，判据经用户确认为 **OR** ——主来源判为夜间，或屏幕亮度 ≤ 阈值，
 * 任一成立即夜间（白天进隧道/地库也变暗）。亮度读不到（-1）时不参与合成，只按
 * 主来源，避免把「无数据」当成夜间信号。该口径与反编译「嘟嘟桌面 PRO-哈弗专享」
 * 的 Luma Blend Mode（ID 7：夜间时段固定夜间、白天时段按屏幕亮度）一致，作为旁证。
 *
 * m112：删掉「固定时间」与「固定时间+屏幕亮度」，组合只剩 SUN_BRIGHTNESS 一个；
 * 模式编号同时前移，历史 prefs 经 {@link #migratedMode(int)} 迁移一次。
 */
public final class DayNightPolicy {
    /*
     * m112（用户「昼夜切换删除无用选项……模式删除固定时间……优化分组设置」）：
     * 删除「固定时间」与「固定时间+屏幕亮度」两个模式后重新编号，编号与设置页
     * 的展示顺序逐位对应。旧编号经 migratedMode(int) 一次性迁移（见
     * NightMode.mode() 的 night_mode_v2 标记），不做静默猜测。
     */
    public static final int DAY = 0, NIGHT = 1, SYSTEM = 2, BRIGHTNESS = 3, SUN = 4;
    /**
     * 哈弗 H6 大灯：原车大灯开 = 夜间、关 = 日间。m107 起协议已接入
     * （见 compat/HavalHeadlights）；headlights 为 null（无信号）时判日间
     * （m285 起不再降级跟随系统，见 desiredNight）。长安大灯 / 方易通 7862 等其他车型不做。
     */
    public static final int HEADLIGHTS = 5;
    /** 日出日落 + 屏幕亮度（OR）。 */
    public static final int SUN_BRIGHTNESS = 6;
    /**
     * m231：跟随高德地图昼夜。高德车机版 floatapp.daynight.DayNight 在昼夜/亮度变化时
     * 发全局广播 com.autonavi.amapauto.receiver_test（KEY_TYPE=10048、EXTRA_DAY_NIGHT_MODE
     * 2=夜间/0=非夜间），见 compat/AmapDayNightState。无信号时判日间（m285 起不再
     * 降级跟随系统，也不再沿用上次高德结论）。
     */
    public static final int AMAP = 7;
    public static final int MODE_MAX = AMAP;

    /*
     * m358：删除德赛西威（DSXW）车况服务整套协议常量。
     * 目标机是远峰 IHU01 —— 既无 xy.xygala.lamplet 广播、也无 com.desay.svcarinfo
     * 包（m306 真车实测），那套 AIDL 复刻（CARINFO_* / HEADLIGHT_FUNC / moduleIndex /
     * serviceRetryDelayMs）是永远走不到的死代码，整段移除。远峰唯一可靠的大灯
     * 信号是屏幕亮度（见 HavalHeadlights 类注释与 lampStateHysteresis）。
     *
     * 保留：lamplet 广播常量（通用三合一车机可能发，注册成本极低）与
     * headlightFromValue（解析广播 extra）。
     */
    /** 通用三合一车机灯光广播（fyt 链路）；远峰 IHU01 上恒无信号。 */
    public static final String LAMPLET_ACTION = "xy.xygala.lamplet";
    public static final String LAMPLET_EXTRA = "lamplet_state";
    /** 广播 extra / 车况 value 中，1=灯开、0=灯关；未知值返回 null（不猜）。 */
    private static final int HEADLIGHT_ON = 1;

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private DayNightPolicy() { }

    /** 车况 value / 广播 extra → 三态大灯；未知值返回 null（不猜亮灭）。 */
    public static Boolean headlightFromValue(int value) {
        if (value == HEADLIGHT_ON) return Boolean.TRUE;
        if (value == 0) return Boolean.FALSE;
        return null;
    }

    /** 该模式是否需要读取 SCREEN_BRIGHTNESS（组合模式也必须读）。 */
    public static boolean usesBrightness(int mode) {
        return mode == BRIGHTNESS || mode == SUN_BRIGHTNESS;
    }

    /*
     * ====================================================================
     * m306：哈弗大灯的第二条真实来源 —— 屏幕亮度。
     *
     * 为什么加这条：m107 接入的两条来源在真车 IHU01 上**都不存在**（2026-11-30 实测）：
     *   · `xy.xygala.lamplet` 广播：开关大灯多次，`logcat` 零条记录
     *   · `com.desay.svcarinfo` AIDL：`pm list packages` 无此包
     * 远峰车机真正的车况 SDK 是 `com.yftech.carmanager`（反编译 VehicleCenter.odex 所得），
     * 但它的 `CarInfo$Event` / `CarSetup$Event` 里**根本没有"大灯当前开关"字段**
     * （只有灯光延时配置），且这些类不在任何应用可加载的 classpath 上。
     *
     * 实测到的可靠信号：**开灯时车机自己把屏幕亮度压低，关灯调回**。
     *   sysfs  14/20 → 4/20     settings 175 → 50
     * 四次开关四次同步，无一次例外；且车上无光感器件（sensorservice 无 type=5）、
     * 亮度模式为手动（screen_brightness_mode=0），排除环境光与用户手调干扰。
     *
     * 判据不是"亮度低 = 夜间"，而是**成对事件**：必须"显著下降"且"之后恢复"
     * 才认作一次大灯开关。理由：SCREEN_BRIGHTNESS 是全局设置，用户在设置页
     * 手动调暗也会改它；只看单次变化必然误判。
     * ====================================================================
     */

    /**
     * 判为"大灯引起的下降"所需的最小跌幅（0~255 口径）。
     *
     * @deprecated m348：成对事件方案已废弃，改用 {@link #LAMP_ON_MAX} /
     *             {@link #LAMP_OFF_MIN} 的绝对阈值 + 迟滞。保留常量只为旧断言可比对。
     */
    @Deprecated
    public static final int LAMP_DROP_MIN = 60;

    /**
     * 恢复判定容差：回到基准值 ±该值内即认作恢复。
     *
     * @deprecated m348：同 {@link #LAMP_DROP_MIN}，成对事件方案已废弃。
     */
    @Deprecated
    public static final int LAMP_RESTORE_TOLERANCE = 12;

    /*
     * ====================================================================
     * m348（用户「当前哈弗大灯移除屏幕亮度……屏幕亮度方案有问题」）：
     * 成对事件方案废弃，改成【绝对阈值 + 迟滞】。
     *
     * ── 为什么废掉成对事件 ──
     *
     * 原方案：记住"开灯前基准"，跌到 baseline-60 才算开灯，恢复到 baseline±12 才算关灯。
     * 状态机复核（把 onBrightnessChanged 与 lampStateFromBrightness 逐帧复刻）暴露三个真缺陷，
     * **都不是参数没调好，而是模型本身错**：
     *
     *   ① 渐变调暗彻底失效
     *      175→150→120→90→50，每步跌幅 32/30/30/40 都不到 60；
     *      而"未判开灯时基准跟随当前值"那条逻辑让基准一路 150→120→90→50 跟着跑，
     *      **永远算不出跌了 60**，大灯恒为 null（无信号→判日间）。
     *      车机若是分几帧压亮度，这个方案就是完全失效，不是偶尔失效。
     *
     *   ② 用户手调亮度被误判成开灯
     *      175→100 跌幅 75 ≥ 60 立即判开灯。原文说"成对事件可排除用户手调"，
     *      但排除只发生在**恢复**环节，单次大幅下调已经先误判了。
     *
     *   ③ 关灯没回到原基准就永久卡在夜间
     *      175→50（开灯）→120（关灯但用户之前调过亮度），120 不在 175±12 内，
     *      于是永远判不出关灯。
     *
     * ── 为什么绝对阈值成立 ──
     *
     * 实测开灯 175→50、关灯回 175（m306 四次开关四次同步）。这不是"跌了一点"，
     * 而是**两个相距极远的稳定态**。既然如此，根本不需要知道基准 —— 直接看
     * "当前亮度落在哪个态"就行，天然免疫上面三个缺陷：
     *   · 渐变调暗：不管中间经过多少帧，最终落进 ≤80 就是夜间 ✓
     *   · 用户手调：只有调到 ≤80 才算夜间（那时用户本来就想屏幕暗，当夜间无害）✓
     *   · 关灯：升回 ≥120 就退出夜间，不依赖"是否回到当初那个数" ✓
     *
     * 迟滞（低/高两道阈值）是为了防在阈值附近抖动：低于 {@link #LAMP_ON_MAX}
     * 才算夜间，高于 {@link #LAMP_OFF_MIN} 才算白天，中间那段**保持上一状态**。
     *
     * 阈值取值依据：实测夜间态 50、日间态 175。
     *   上限取 80：比 50 高 30，容得下夜间态本身的小幅波动；
     *   下限取 120：比 175 低 55，容得下日间态波动，且离 80 有 40 的间隔防抖。
     * 用户若在设置页把日间亮度调到 120 以下（很少见），会判成夜间 —— 这是
     * 本方案已知的代价，比原方案"渐变就彻底失效"好得多。
     * ====================================================================
     */

    /** 亮度 ≤ 此值判为夜间（大灯开）。实测夜间态 50，留 30 余量。 */
    public static final int LAMP_ON_MAX = 80;

    /** 亮度 ≥ 此值判为日间（大灯关）。实测日间态 175，留 55 余量。 */
    public static final int LAMP_OFF_MIN = 120;

    /**
     * 这次亮度变化是否构成"疑似开灯"。
     *
     * @deprecated m348：成对事件已废弃，请用 {@link #lampStateHysteresis}。
     */
    @Deprecated
    public static boolean looksLikeLampOn(int baseline, int current) {
        if (baseline <= 0 || current < 0 || current > 255) return false;
        if (baseline > 255) return false;
        return baseline - current >= LAMP_DROP_MIN;
    }

    /**
     * 这次亮度变化是否构成"已回到开灯前"。
     *
     * @deprecated m348：成对事件已废弃，请用 {@link #lampStateHysteresis}。
     */
    @Deprecated
    public static boolean looksLikeLampOff(int baseline, int current) {
        if (baseline <= 0 || current < 0 || current > 255) return false;
        if (baseline > 255) return false;
        return Math.abs(current - baseline) <= LAMP_RESTORE_TOLERANCE;
    }

    /**
     * 把"亮度事件"折成三态大灯结论。
     *
     * @deprecated m348：改用 {@link #lampStateHysteresis(int, Boolean)}。
     *             保留此方法只为让 m306~m347 的历史断言继续可编译、可对照旧行为，
     *             产品代码不再调用它。
     */
    @Deprecated
    public static Boolean lampStateFromBrightness(int baseline, int current, Boolean wasOn) {
        if (baseline <= 0) return wasOn;
        if (Boolean.TRUE.equals(wasOn)) {
            // 已经判为开灯：只看是否恢复到基准。
            return looksLikeLampOff(baseline, current) ? Boolean.FALSE : Boolean.TRUE;
        }
        if (looksLikeLampOn(baseline, current)) return Boolean.TRUE;
        return wasOn;
    }

    /**
     * m348：亮度 → 三态大灯，绝对阈值 + 迟滞。这是亮度链路**唯一**的判定出口。
     *
     * <p>与 {@link #lampStateFromBrightness} 的根本区别：不需要"基准"，因此不会因为
     * 渐变、手调或没回到原值而失效（三个缺陷的详细成因见上方长注释）。
     *
     * <p>读不到亮度（&lt;0 或 &gt;255）时**保持上一结论**，不猜。这一点很重要：
     * 读数失败如果被当成"亮度 0"，会误判成夜间。
     *
     * @param current 当前屏幕亮度（0~255，负值=读不到）
     * @param wasOn   上一拍的三态结论（null = 尚未判过）
     * @return TRUE=夜间（大灯开）/ FALSE=日间 / null=读不到且还没判过
     */
    public static Boolean lampStateHysteresis(int current, Boolean wasOn) {
        if (current < 0 || current > 255) return wasOn;
        if (current <= LAMP_ON_MAX) return Boolean.TRUE;
        if (current >= LAMP_OFF_MIN) return Boolean.FALSE;
        // 落在迟滞带内：保持上一状态，绝不抖动。
        return wasOn;
    }


    /**
     * m112 旧模式编号 → 新编号。只对历史版本写下的 night_mode 生效一次：
     * 旧 3「固定时间」→ 日出日落（同样是按天时判夜，且不用手填两个时刻），
     * 旧 7「固定时间+屏幕亮度」→ 日出日落+屏幕亮度（保留 OR 口径），
     * 其余按下表直迁；越界值兜底到夜间模式，不猜用户意图。
     */
    public static int migratedMode(int legacy) {
        switch (legacy) {
            case 0: return DAY;
            case 1: return NIGHT;
            case 2: return SYSTEM;
            case 3: return SUN;
            case 4: return BRIGHTNESS;
            case 5: return SUN;
            case 6: return HEADLIGHTS;
            case 7: return SUN_BRIGHTNESS;
            case 8: return SUN_BRIGHTNESS;
            default: return NIGHT;
        }
    }

    public static boolean validCoordinates(double latitude, double longitude) {
        return !Double.isNaN(latitude) && !Double.isInfinite(latitude) && latitude >= -90
                && latitude <= 90 && !Double.isNaN(longitude) && !Double.isInfinite(longitude)
                && longitude >= -180 && longitude <= 180;
    }

    /**
     * 屏幕亮度判夜：读不到/越界一律日间（false），不再回落 systemNight。
     *
     * m285 用户「不需要降级兜底」：以前 brightness<0 时返回 systemNight，
     * 等于把"读不到"悄悄交给系统。现在无数据 = 日间，语义明确、不伪装修正。
     */
    public static boolean brightnessNight(int brightness, int threshold) {
        if (brightness < 0 || brightness > 255) return false;
        return brightness <= Math.max(0, Math.min(255, threshold));
    }

    /**
     * Approximate solar position from NOAA's general solar equations, with the conventional
     * -0.833 degree sunrise/sunset horizon. This also handles polar day/night without NaN times.
     * https://gml.noaa.gov/grad/solcalc/solareqns.PDF
     */
    public static boolean solarNight(long utcMillis, double latitude, double longitude) {
        if (!validCoordinates(latitude, longitude)) return false;   // m285：无坐标=日间
        Calendar utc = Calendar.getInstance(UTC);
        utc.setTimeInMillis(utcMillis);
        double minutes = utc.get(Calendar.HOUR_OF_DAY) * 60 + utc.get(Calendar.MINUTE)
                + utc.get(Calendar.SECOND) / 60d;
        double gamma = 2 * Math.PI / utc.getActualMaximum(Calendar.DAY_OF_YEAR)
                * (utc.get(Calendar.DAY_OF_YEAR) - 1 + (minutes / 60d - 12) / 24d);
        double equation = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma)
                - 0.032077 * Math.sin(gamma) - 0.014615 * Math.cos(2 * gamma)
                - 0.040849 * Math.sin(2 * gamma));
        double declination = 0.006918 - 0.399912 * Math.cos(gamma)
                + 0.070257 * Math.sin(gamma) - 0.006758 * Math.cos(2 * gamma)
                + 0.000907 * Math.sin(2 * gamma) - 0.002697 * Math.cos(3 * gamma)
                + 0.00148 * Math.sin(3 * gamma);
        double solarMinutes = (minutes + equation + 4 * longitude) % 1440;
        if (solarMinutes < 0) solarMinutes += 1440;
        double hourAngle = Math.toRadians(solarMinutes / 4 - 180);
        double lat = Math.toRadians(latitude);
        double cosZenith = Math.sin(lat) * Math.sin(declination)
                + Math.cos(lat) * Math.cos(declination) * Math.cos(hourAngle);
        return cosZenith < Math.cos(Math.toRadians(90.833));
    }

    /**
     * m357（对齐嘟嘟 PRO 哈弗专享 k/c.g() 模式2）：日出日落结果的缓存有效期。
     *
     * <p>嘟嘟把日出日落结果缓存在 SP（ZDATA_LAST_DAN_RICHURILUO_TEMP），
     * 距上次计算超过 2 分钟才重算一次。桌面这边 evaluate() 每 2s 跑一次，
     * 每次都跑一整套 NOAA 三角函数对 2G 车机是浪费；太阳位置 2 分钟内
     * 几乎不变，缓存足够。用 elapsedRealtime 的单调时钟传入，避免系统
     * 时间被校正导致缓存提前失效或永久不刷新。
     */
    public static final long SOLAR_CACHE_MS = 120_000L;

    /**
     * m357：判断是否需要重算太阳位置。
     *
     * @param now            当前单调时刻（elapsedRealtime）
     * @param lastComputeAt  上次计算时刻；负值或 0 表示从未算过
     * @return true=需要重算（首次 / 已过期 / 时钟回退）
     */
    public static boolean solarComputeDue(long now, long lastComputeAt) {
        if (lastComputeAt <= 0L || now < lastComputeAt) return true;
        return now - lastComputeAt >= SOLAR_CACHE_MS;
    }

    /**
     * m357：亮度判据的"反翻转"（对齐嘟嘟 SDATA_CHANGE_SKIN_LIANGDU_FANZHUAN）。
     *
     * <p>正常口径：亮度 ≤ 阈值 = 夜间；反翻转后：亮度 > 阈值 = 夜间
     * （用于"高亮才算夜"的特殊车机 ROM）。读不到亮度（-1）一律 false，
     * 与 {@link #brightnessNight} 的"无信号=日间"口径一致。
     */
    public static boolean brightnessNightInverted(int brightness, int threshold, boolean inverted) {
        if (!inverted) return brightnessNight(brightness, threshold);
        if (brightness < 0 || brightness > 255) return false;
        return brightness > Math.max(0, Math.min(255, threshold));
    }

    /**
     * 昼夜判定的唯一入口。
     *
     * m285 用户「不需要降级兜底」：每个自动模式在信号缺失时一律判**日间**，
     * 不再回落 systemNight。语义一览：
     *
     *   DAY / NIGHT          → 固定（手动切换入口，不受任何信号影响）
     *   SYSTEM               → 跟随系统 uiMode
     *   BRIGHTNESS           → 亮度 ≤ 阈值；读不到 → 日间
     *   SUN                  → 太阳高度角；无坐标 → 日间
     *   HEADLIGHTS           → 大灯开=夜/关=日；无信号 → 日间
     *   SUN_BRIGHTNESS       → 太阳夜 OR 亮度夜；两路都无 → 日间
     *   AMAP                 → 高德值；无信号 → 日间
     *
     * 为什么"无信号=日间"是对的：信号缺失 = 不知道天黑了 → 保持亮色
     * 是最安全的默认。以前各模式各自回落 systemNight 的做法，等于每个
     * 模式偷偷换源，用户看到的是"我选了跟大灯，屏幕却在跟系统"。
     */
    public static boolean desiredNight(int mode, boolean systemNight, int brightness, int threshold,
                                       long utcMillis, double latitude, double longitude,
                                       Boolean headlights, Boolean amapNight) {
        return desiredNight(mode, systemNight, brightness, threshold, utcMillis,
                latitude, longitude, headlights, amapNight, false, null);
    }

    /**
     * m357：带"反翻转 + 太阳缓存"的完整口径；旧的 9 参数版本委托到这里
     * （inverted=false、solarCached=null 即即时计算），自检与老调用无需改。
     *
     * @param solarCached 预算好的太阳结论；null=本函数内即时算（SUN/SUN_BRIGHTNESS 用）
     */
    public static boolean desiredNight(int mode, boolean systemNight, int brightness, int threshold,
                                       long utcMillis, double latitude, double longitude,
                                       Boolean headlights, Boolean amapNight,
                                       boolean inverted, Boolean solarCached) {
        switch (mode) {
            case DAY: return false;
            case NIGHT: return true;
            case SYSTEM: return systemNight;
            case BRIGHTNESS:
                /*
                 * m380（用户「哈弗h6灯光模式……即使在晚上关灯也不该切白，主要考虑
                 * 白天过隧道切灯优化」）：亮度链路加太阳下限——太阳说是夜，无论
                 * 亮度多高都不切回日间。太阳昼时维持原判据（亮度≤阈值=夜）。
                 * solarCached=null（旧调用方未传）时行为与 m357 完全一致，旧断言不变。
                 */
                boolean solarB = solarCached != null ? solarCached
                        : solarNight(utcMillis, latitude, longitude);
                return solarB || brightnessNightInverted(brightness, threshold, inverted);
            case SUN: return solarCached != null ? solarCached
                    : solarNight(utcMillis, latitude, longitude);
            case HEADLIGHTS:
                /*
                 * m380：大灯链路同样加太阳下限。太阳夜恒夜（晚上关灯不切白）；
                 * 太阳昼时灯开=夜（白天进隧道/雨雾开灯切夜）、灯关=日。
                 * 无坐标时 solarNight=false，退回 m107 起的纯灯判据，无回归。
                 */
                boolean solarH = solarCached != null ? solarCached
                        : solarNight(utcMillis, latitude, longitude);
                return solarH || headlightsOn(headlights);
            case SUN_BRIGHTNESS:
                boolean solar = solarCached != null ? solarCached
                        : solarNight(utcMillis, latitude, longitude);
                if (brightness < 0 || brightness > 255) return solar;
                return solar || brightnessNightInverted(brightness, threshold, inverted);
            case AMAP: return amapNight != null && amapNight;   // null → 日间
            default: return false;
        }
    }

    /** 大灯开 = 夜间；无信号（null）= 日间。m285 去掉 fallback。 */
    public static boolean headlightsOn(Boolean headlights) {
        return Boolean.TRUE.equals(headlights);
    }

    /**
     * m363（P7 昼夜兜底）：高德昼夜信号的有效期与钟点兜底。
     *
     * 为什么需要：高德不是一直在发昼夜——导航退出后就没了。若直接按"无信号→日间"，
     * 傍晚 17:50 天还亮着、车机主题却已切夜时，进桌面会闪一下。这里给信号 30 分钟
     * 有效期；超时或没信号就按钟点猜（<6 或 ≥18 判夜），与参考件 DayNight 一致。
     *
     * 注意：本函数只服务 AMAP 模式；其它模式 m285 的"无信号→日间"口径不变。
     * 提取成纯函数让时效/钟点边界能离线断言，不依赖 android。
     */
    public static final long AMAP_FRESH_MS = 30L * 60L * 1000L;

    public static boolean amapNightEffective(Boolean signal, long ageMs, long utcMillis) {
        if (signal != null && ageMs >= 0 && ageMs < AMAP_FRESH_MS) return signal;
        // 目标机固定中国时区（UTC+8、无夏令时），用 UTC 毫秒推本地小时，
        // 不 new Calendar（该函数在心跳里调用，避免每次分配）。
        long hour = ((utcMillis / 3600000L) + 8) % 24;
        if (hour < 0) hour += 24;
        return hour < 6 || hour >= 18;
    }

    /** 太阳 OR 亮度；两路都缺 → 日间。m285 去掉 systemNight。 */
    public static boolean combinedNight(boolean solarNight, int brightness, int threshold) {
        if (brightness < 0 || brightness > 255) return solarNight;
        return solarNight || brightnessNight(brightness, threshold);
    }

    /** Uses monotonic elapsed time, so system clock corrections cannot bypass/reset the delay. */
    public static final class Debouncer {
        private boolean initialized, current, pending;
        private long since = -1;

        public boolean update(boolean desired, long elapsedMillis, int delaySeconds, boolean immediate) {
            if (!initialized || immediate || delaySeconds <= 0) {
                initialized = true;
                current = desired;
                since = -1;
            } else if (desired == current) {
                since = -1;
            } else {
                if (since < 0 || pending != desired || elapsedMillis < since) {
                    pending = desired;
                    since = elapsedMillis;
                }
                if (elapsedMillis - since >= Math.min(300, delaySeconds) * 1000L) {
                    current = desired;
                    since = -1;
                }
            }
            return current;
        }

        public long remainingMillis(long elapsedMillis, int delaySeconds) {
            if (since < 0) return 0;
            return Math.max(0, Math.min(300, Math.max(0, delaySeconds)) * 1000L
                    - Math.max(0, elapsedMillis - since));
        }

        public boolean current() { return current; }
        public boolean initialized() { return initialized; }
        public void cancelPending() { since = -1; }
    }
}
