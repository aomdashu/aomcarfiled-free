import cn.aomcarfiled.data.DayNightPolicy;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * 昼夜判据纯函数离线断言（不碰 Context，可直接 java 跑）。
 *
 * m285 用户「不需要降级兜底，精简代码」：全部自动模式在信号缺失时一律判**日间**，
 * 不再回落 systemNight。本套断言随之改写——原来验「无信号跟随系统」的几条，
 * 现在反过来验「无信号与 systemNight 完全无关」。
 */
public final class DayNightPolicyCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }
    private static long utc(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }
    private static boolean solar(long at, double lat, double lon) {
        return DayNightPolicy.solarNight(at, lat, lon);
    }
    /** 9 参唯一入口；headlights / amapNight 缺省为 null（= 无信号）。 */
    private static boolean desired(int mode, boolean system, int brightness, double lat) {
        return DayNightPolicy.desiredNight(mode, system, brightness, 60,
                utc(2026, 6, 21, 4, 0), lat, 116.4, null, null);
    }
    private static boolean desiredHl(int mode, boolean system, Boolean headlights) {
        return DayNightPolicy.desiredNight(mode, system, 255, 60,
                utc(2026, 6, 21, 4, 0), 39.9, 116.4, headlights, null);
    }
    private static boolean desiredAmap(boolean system, Boolean amapNight) {
        return DayNightPolicy.desiredNight(DayNightPolicy.AMAP, system, -1, 60,
                utc(2026, 6, 21, 4, 0), 39.9, 116.4, null, amapNight);
    }
    private static boolean combo(int brightness, long utcMillis, double lat) {
        return DayNightPolicy.desiredNight(DayNightPolicy.SUN_BRIGHTNESS, false,
                brightness, 60, utcMillis, lat, 116.4, null, null);
    }

    public static void main(String[] args) {
        // ---- 固定模式：手动切换入口，不受任何外部信号影响 ----
        check("固定日间忽略系统夜间", !desired(DayNightPolicy.DAY, true, 0, 39.9));
        check("固定夜间忽略系统日间", desired(DayNightPolicy.NIGHT, false, 255, 39.9));

        // ---- 跟随系统：唯一一个"读系统"的模式 ----
        check("系统模式跟随两个状态", desired(DayNightPolicy.SYSTEM, true, 255, 39.9)
                && !desired(DayNightPolicy.SYSTEM, false, 0, 39.9));

        // ---- m285：未知模式不再偷偷跟随系统，一律日间 ----
        check("未知模式判日间（不兜底跟系统）", !desired(99, true, 255, 39.9)
                && !desired(-1, false, 0, 39.9));

        // ---- 跟随屏幕亮度：读不到 = 日间，与 systemNight 无关 ----
        check("亮度阈值包含等号", desired(DayNightPolicy.BRIGHTNESS, false, 60, 39.9));
        check("阈值上方日间", !desired(DayNightPolicy.BRIGHTNESS, true, 61, 39.9));
        check("读取亮度失败判日间（两个 systemNight 都给同一答案）",
                !DayNightPolicy.brightnessNight(-1, 60));
        check("异常亮度不当作夜间", !DayNightPolicy.brightnessNight(300, 60));
        check("最暗与最亮", DayNightPolicy.brightnessNight(0, 0)
                && !DayNightPolicy.brightnessNight(255, 254));

        // ---- 哈弗 H6 大灯：开=夜 / 关=日 / 无信号=日 ----
        check("大灯开为夜间", desiredHl(DayNightPolicy.HEADLIGHTS, false, Boolean.TRUE));
        check("大灯关为日间", !desiredHl(DayNightPolicy.HEADLIGHTS, true, Boolean.FALSE));
        check("大灯无信号判日间（不跟随系统）",
                !desiredHl(DayNightPolicy.HEADLIGHTS, true, null)
                && !desiredHl(DayNightPolicy.HEADLIGHTS, false, null));
        check("大灯三态入口与 desiredNight 同口径",
                DayNightPolicy.headlightsOn(Boolean.TRUE)
                && !DayNightPolicy.headlightsOn(Boolean.FALSE)
                && !DayNightPolicy.headlightsOn(null)
                && desiredHl(DayNightPolicy.HEADLIGHTS, false, Boolean.TRUE)
                        == DayNightPolicy.headlightsOn(Boolean.TRUE));

        // ---- 坐标校验 ----
        check("有效坐标含边界和零度", DayNightPolicy.validCoordinates(0, 0)
                && DayNightPolicy.validCoordinates(-90, -180)
                && DayNightPolicy.validCoordinates(90, 180));
        check("坏坐标拒绝", !DayNightPolicy.validCoordinates(Double.NaN, 0)
                && !DayNightPolicy.validCoordinates(0, Double.POSITIVE_INFINITY)
                && !DayNightPolicy.validCoordinates(90.01, 0)
                && !DayNightPolicy.validCoordinates(0, -180.01));

        // ---- 日出日落：缺坐标 = 日间，两个 systemNight 同答案 ----
        check("太阳模式缺坐标判日间（不跟随系统）",
                !desired(DayNightPolicy.SUN, true, 0, Double.NaN)
                && !desired(DayNightPolicy.SUN, false, 0, Double.NaN));

        // ---- 太阳位置算法本体 ----
        check("北京夏至午间白天", !solar(utc(2026, 6, 21, 4, 0), 39.9, 116.4));
        check("北京夏至午夜夜间", solar(utc(2026, 6, 20, 16, 0), 39.9, 116.4));
        check("北京冬季日出窗口前后", solar(utc(2026, 1, 1, 23, 0), 39.9, 116.4)
                && !solar(utc(2026, 1, 2, 0, 0), 39.9, 116.4));
        check("北京冬季日落窗口前后", !solar(utc(2026, 1, 2, 8, 30), 39.9, 116.4)
                && solar(utc(2026, 1, 2, 10, 0), 39.9, 116.4));
        check("赤道春分昼夜", !solar(utc(2026, 3, 20, 12, 0), 0, 0)
                && solar(utc(2026, 3, 20, 0, 0), 0, 0));
        check("南北半球季节相反", !solar(utc(2026, 6, 21, 0, 0), 89, 0)
                && solar(utc(2026, 6, 21, 0, 0), -89, 0));
        check("北极冬至极夜", solar(utc(2026, 12, 21, 12, 0), 89, 0));
        check("国际日期线东西180同一状态", solar(utc(2026, 3, 20, 0, 0), 0, 180)
                == solar(utc(2026, 3, 20, 0, 0), 0, -180));
        check("经度正确影响太阳时", !solar(utc(2026, 3, 20, 0, 0), 0, 180)
                && solar(utc(2026, 3, 20, 0, 0), 0, 0));
        TimeZone original = TimeZone.getDefault();
        boolean independent;
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));
            boolean first = solar(utc(2026, 2, 28, 23, 0), 39.9, 116.4);
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            independent = first == solar(utc(2026, 2, 28, 23, 0), 39.9, 116.4);
        } finally { TimeZone.setDefault(original); }
        check("太阳规则不依赖设备时区", independent);
        check("闰日太阳计算有限", !solar(utc(2024, 2, 29, 12, 0), 0, 0)
                && solar(utc(2024, 2, 29, 0, 0), 0, 0));

        // ---- 防抖 ----
        DayNightPolicy.Debouncer gate = new DayNightPolicy.Debouncer();
        check("首次观测立即采用真实状态", !gate.update(false, 0, 5, false) && gate.initialized());
        check("自动来源启动延迟", !gate.update(true, 100, 5, false)
                && gate.remainingMillis(100, 5) == 5000);
        check("延迟前保持旧状态", !gate.update(true, 5099, 5, false));
        check("延迟到点切换", gate.update(true, 5100, 5, false)
                && gate.remainingMillis(5100, 5) == 0);
        gate.update(false, 6000, 5, false);
        gate.update(true, 6500, 5, false);
        check("短抖动取消待切换", gate.current() && gate.remainingMillis(6500, 5) == 0);
        gate.update(false, 7000, 5, false);
        check("重现反向来源重新计时", gate.current() && gate.remainingMillis(7000, 5) == 5000);
        check("手动切换绕过延迟", !gate.update(false, 7001, 300, true));
        check("无延迟立即跟随", gate.update(true, 7002, 0, false));
        gate.update(false, 8000, 5, false);
        gate.cancelPending();
        check("停观察后不保留待切换", gate.current() && gate.remainingMillis(9000, 5) == 0);
        gate.update(false, 10000, 5, false);
        check("单调时钟回退安全重新等待", gate.update(false, 9999, 5, false)
                && gate.remainingMillis(9999, 5) == 5000);
        gate.update(false, 15000, 5, false);
        gate.update(true, 16000, 999, false);
        check("超长延迟限制五分钟", gate.remainingMillis(16000, 999) == 300000
                && gate.update(true, 316000, 999, false));

        // ---- m107/m112：组合模式（OR）与嘟嘟哈弗专享大灯协议常量 ----
        long noon = utc(2026, 6, 21, 4, 0);       // 北京夏至正午，太阳判日间
        long midnight = utc(2026, 6, 20, 16, 0);  // 北京夏至午夜，太阳判夜间
        final int SB = DayNightPolicy.SUN_BRIGHTNESS;
        check("m112 模式编号与上限", DayNightPolicy.DAY == 0 && DayNightPolicy.NIGHT == 1
                && DayNightPolicy.SYSTEM == 2 && DayNightPolicy.BRIGHTNESS == 3
                && DayNightPolicy.SUN == 4 && DayNightPolicy.HEADLIGHTS == 5 && SB == 6
                && DayNightPolicy.AMAP == 7 && DayNightPolicy.MODE_MAX == 7);
        check("旧编号迁移表", DayNightPolicy.migratedMode(0) == 0
                && DayNightPolicy.migratedMode(1) == 1
                && DayNightPolicy.migratedMode(2) == 2
                && DayNightPolicy.migratedMode(3) == 4   // 固定时间 → 日出日落
                && DayNightPolicy.migratedMode(4) == 3   // 跟随系统亮度 → 跟随屏幕亮度
                && DayNightPolicy.migratedMode(5) == 4
                && DayNightPolicy.migratedMode(6) == 5   // 哈弗大灯
                && DayNightPolicy.migratedMode(7) == 6   // 固定时间+亮度 → 日出日落+亮度
                && DayNightPolicy.migratedMode(8) == 6
                && DayNightPolicy.migratedMode(9) == 1
                && DayNightPolicy.migratedMode(-1) == 1);
        check("组合谓词只给需要的模式读亮度", DayNightPolicy.usesBrightness(SB)
                && DayNightPolicy.usesBrightness(DayNightPolicy.BRIGHTNESS)
                && !DayNightPolicy.usesBrightness(DayNightPolicy.SUN)
                && !DayNightPolicy.usesBrightness(DayNightPolicy.NIGHT));
        check("日出日落+亮度正午暗判夜", combo(20, noon, 39.9));
        check("日出日落+亮度正午亮判日", !combo(200, noon, 39.9));
        check("日出日落+亮度午夜亮仍判夜", combo(200, midnight, 39.9));
        check("日出日落+亮度读失败只按太阳",
                !combo(-1, noon, 39.9) && combo(-1, midnight, 39.9));
        check("日出日落+亮度缺坐标只按亮度", combo(20, noon, Double.NaN)
                && !combo(200, noon, Double.NaN));
        check("组合是OR不是AND", DayNightPolicy.combinedNight(true, 255, 60)
                && DayNightPolicy.combinedNight(false, 20, 60)
                && !DayNightPolicy.combinedNight(false, 255, 60));
        check("组合阈值边界含等号", DayNightPolicy.combinedNight(false, 60, 60)
                && !DayNightPolicy.combinedNight(false, 61, 60));
        check("组合读失败不误判夜（m285 去掉 systemNight 参数后仍如此）",
                !DayNightPolicy.combinedNight(false, -1, 60)
                && DayNightPolicy.combinedNight(true, -1, 60));
        /*
         * m358：德赛西威 CmdModuleId 映射 / AIDL 事务号断言整段删除 —— 目标机
         * 远峰 IHU01 无 com.desay.svcarinfo 服务，相关常量已随死代码移除。
         * 只保留通用车机的 lamplet 广播名与三态解析。
         */
        check("灯光广播与extra名", DayNightPolicy.LAMPLET_ACTION.equals("xy.xygala.lamplet")
                && DayNightPolicy.LAMPLET_EXTRA.equals("lamplet_state"));
        check("大灯三态值解析", Boolean.TRUE.equals(DayNightPolicy.headlightFromValue(1))
                && Boolean.FALSE.equals(DayNightPolicy.headlightFromValue(0))
                && DayNightPolicy.headlightFromValue(2) == null
                && DayNightPolicy.headlightFromValue(-1) == null);

        /*
         * m306：屏幕亮度作为大灯来源（真车 IHU01 实测的唯一可用信号）。
         *
         * 锁三件事：跌幅门槛、恢复容差、成对事件的折态规则。
         * 这不是"把常量抄一遍"，而是锁住「单次亮度变化不得判为大灯」这条语义——
         * 少了它，用户在设置页调暗就会被当成开灯。
         */
        check("m306 亮度跌幅门槛（实测 175→50 跌 125 判开灯）",
                DayNightPolicy.looksLikeLampOn(175, 50)
                        && DayNightPolicy.looksLikeLampOn(255, 100)
                        && !DayNightPolicy.looksLikeLampOn(175, 160)   // 只跌 15，不够
                        && !DayNightPolicy.looksLikeLampOn(175, 175)   // 没变
                        && !DayNightPolicy.looksLikeLampOn(50, 175)    // 变亮不是开灯
                        && !DayNightPolicy.looksLikeLampOn(0, 50)      // 基准缺失
                        && !DayNightPolicy.looksLikeLampOn(-1, 50));
        check("m306 亮度恢复容差 ±12", DayNightPolicy.looksLikeLampOff(175, 175)
                && DayNightPolicy.looksLikeLampOff(175, 180)
                && DayNightPolicy.looksLikeLampOff(175, 165)
                && !DayNightPolicy.looksLikeLampOff(175, 150)
                && !DayNightPolicy.looksLikeLampOff(175, 50)
                && !DayNightPolicy.looksLikeLampOff(0, 175));
        check("m306 亮度成对事件折成三态", Boolean.TRUE.equals(
                DayNightPolicy.lampStateFromBrightness(175, 50, Boolean.FALSE))
                && Boolean.TRUE.equals(DayNightPolicy.lampStateFromBrightness(175, 50, null))
                && Boolean.FALSE.equals(
                DayNightPolicy.lampStateFromBrightness(175, 175, Boolean.TRUE))
                && DayNightPolicy.lampStateFromBrightness(175, 170, null) == null
                && DayNightPolicy.lampStateFromBrightness(175, 170, Boolean.FALSE) == Boolean.FALSE
                && DayNightPolicy.lampStateFromBrightness(0, 50, null) == null);
        check("m306 开灯期再次落暗不得判成关灯", Boolean.TRUE.equals(
                DayNightPolicy.lampStateFromBrightness(175, 60, Boolean.TRUE))
                && Boolean.TRUE.equals(DayNightPolicy.lampStateFromBrightness(175, 50, Boolean.TRUE))
                && !Boolean.FALSE.equals(
                DayNightPolicy.lampStateFromBrightness(175, 50, Boolean.TRUE)));

        /*
         * m358：德赛西威车况服务重绑退避断言整段删除 —— 目标机远峰 IHU01 无
         * com.desay.svcarinfo 包，serviceRetryDelayMs 已随 AIDL 死代码移除。
         */

        // ---- m285：跟随高德，无信号 = 日间（去掉"保持上次"记忆） ----
        check("跟随高德有值用值", desiredAmap(false, Boolean.TRUE)
                && !desiredAmap(true, Boolean.FALSE));
        check("跟随高德无信号判日间（两个 systemNight 同答案）",
                !desiredAmap(true, null) && !desiredAmap(false, null));

        // ---- m285 总结式断言：所有自动模式在无信号时与 systemNight 无关 ----
        boolean noFallback = desired(DayNightPolicy.BRIGHTNESS, true, -1, 39.9)
                == desired(DayNightPolicy.BRIGHTNESS, false, -1, 39.9)
                && desired(DayNightPolicy.SUN, true, 0, Double.NaN)
                == desired(DayNightPolicy.SUN, false, 0, Double.NaN)
                && desiredHl(DayNightPolicy.HEADLIGHTS, true, null)
                == desiredHl(DayNightPolicy.HEADLIGHTS, false, null)
                && desiredAmap(true, null) == desiredAmap(false, null)
                && !desired(DayNightPolicy.BRIGHTNESS, true, -1, 39.9)
                && !desired(DayNightPolicy.SUN, true, 0, Double.NaN)
                && !desiredHl(DayNightPolicy.HEADLIGHTS, true, null)
                && !desiredAmap(true, null);
        check("m285 所有自动模式无信号一律判日间", noFallback);

        // ---- m357：对齐嘟嘟 PRO 哈弗专享的 2 分钟太阳缓存 + 亮度反翻转 ----
        check("太阳缓存：首次/时钟回退必重算", DayNightPolicy.solarComputeDue(1000L, 0L)
                && DayNightPolicy.solarComputeDue(1000L, -1L)
                && DayNightPolicy.solarComputeDue(1000L, 2000L));
        check("太阳缓存：2 分钟内不重算", !DayNightPolicy.solarComputeDue(120000L, 1000L)
                && !DayNightPolicy.solarComputeDue(119999L, 1000L));
        check("太阳缓存：满 2 分钟到期", DayNightPolicy.solarComputeDue(121000L, 1000L)
                && DayNightPolicy.solarComputeDue(1000L + DayNightPolicy.SOLAR_CACHE_MS, 1000L));
        check("太阳缓存常量=120s（对齐嘟嘟 t0 2 分钟）", DayNightPolicy.SOLAR_CACHE_MS == 120000L);
        check("亮度反翻转：翻转后亮=夜、暗=日", DayNightPolicy.brightnessNightInverted(200, 60, true)
                && !DayNightPolicy.brightnessNightInverted(30, 60, true));
        check("亮度反翻转：关闭时仍暗=夜", DayNightPolicy.brightnessNightInverted(30, 60, false)
                && !DayNightPolicy.brightnessNightInverted(200, 60, false));
        check("亮度反翻转：读不到亮度一律日间（两种方向）",
                !DayNightPolicy.brightnessNightInverted(-1, 60, false)
                        && !DayNightPolicy.brightnessNightInverted(-1, 60, true)
                        && !DayNightPolicy.brightnessNightInverted(300, 60, true));
        // 新增 12 参数重载不影响老 9 参数口径（自检与产品老调用都走委托）
        int modeSB = DayNightPolicy.SUN_BRIGHTNESS;
        boolean legacy = DayNightPolicy.desiredNight(modeSB, false, 90, 60, 0L, 0, 0, null, null);
        boolean fresh = DayNightPolicy.desiredNight(modeSB, false, 90, 60, 0L, 0, 0,
                null, null, false, null);   // 两边都不注入缓存才可比
        check("m357 重载委托：旧签名与新签名默认口径一致", legacy == fresh);
        // brightness=-1（读不到）时 SUN_BRIGHTNESS 退化成纯太阳结论，缓存值唯一决定结果
        boolean cachedNight = DayNightPolicy.desiredNight(modeSB, false, -1, 60, 0L, 0, 0,
                null, null, false, Boolean.TRUE);
        boolean cachedDay = DayNightPolicy.desiredNight(modeSB, false, -1, 60, 0L, 0, 0,
                null, null, false, Boolean.FALSE);
        check("m357 太阳缓存可注入：缓存值直接决定结论", cachedNight && !cachedDay);

        /*
         * ---- m380：大灯/亮度链路加太阳下限 ----
         * 用户「晚上关灯不该切白，主要考虑白天过隧道切灯优化」：
         *   太阳夜 → 恒夜（灯关/亮度高都不翻白）
         *   太阳昼 → 灯开=夜（隧道）/ 灯关=日（原行为）
         * 断言用 solarCached 显式注入，不依赖真实时刻。
         * 旧 9 参签名（solarCached=null 走即时计算）行为不变：desiredHl 的
         * 助手固定 utc 2026-06-21T04:00 北京=夏至昼，大灯三态那批断言继续成立。
         */
        long m380Noon = utc(2026, 6, 21, 4, 0);        // 北京夏至午间（昼）
        long m380Night = utc(2026, 6, 20, 16, 0);      // 北京夏至午夜（夜）
        // 太阳夜 + 灯关/亮度最高 → 恒夜
        check("m380 太阳夜：大灯关仍判夜（晚上关灯不切白）",
                DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Night, 39.9, 116.4, Boolean.FALSE, null,
                        false, Boolean.TRUE));
        check("m380 太阳夜：亮度175仍判夜",
                DayNightPolicy.desiredNight(DayNightPolicy.BRIGHTNESS, false,
                        175, 60, m380Night, 39.9, 116.4, null, null,
                        false, Boolean.TRUE));
        // 太阳夜 + 大灯开 也夜（自然成立，防写反 OR 方向）
        check("m380 太阳夜：大灯开判夜",
                DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Night, 39.9, 116.4, Boolean.TRUE, null,
                        false, Boolean.TRUE));
        // 太阳昼 + 灯开/亮度低 → 夜（白天进隧道）
        check("m380 太阳昼：大灯开判夜（白天过隧道切灯）",
                DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Noon, 39.9, 116.4, Boolean.TRUE, null,
                        false, Boolean.FALSE));
        check("m380 太阳昼：亮度低判夜（原行为）",
                DayNightPolicy.desiredNight(DayNightPolicy.BRIGHTNESS, false,
                        50, 60, m380Noon, 39.9, 116.4, null, null,
                        false, Boolean.FALSE));
        // 太阳昼 + 灯关/亮度高 → 日（原行为保持）
        check("m380 太阳昼：大灯关判日",
                !DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Noon, 39.9, 116.4, Boolean.FALSE, null,
                        false, Boolean.FALSE));
        check("m380 太阳昼：亮度高判日",
                !DayNightPolicy.desiredNight(DayNightPolicy.BRIGHTNESS, false,
                        175, 60, m380Noon, 39.9, 116.4, null, null,
                        false, Boolean.FALSE));
        // 无坐标：solarNight=false → 退回纯灯判据（无坐标兜底不翻转灯结论方向）
        check("m380 无坐标：太阳=昼 → 灯开夜/灯关日（m107 行为不变）",
                DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Noon, Double.NaN, 0, Boolean.TRUE, null,
                        false, Boolean.FALSE)
                && !DayNightPolicy.desiredNight(DayNightPolicy.HEADLIGHTS, false,
                        -1, 60, m380Noon, Double.NaN, 0, Boolean.FALSE, null,
                        false, Boolean.FALSE));

        System.out.println("SUMMARY day_night_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
