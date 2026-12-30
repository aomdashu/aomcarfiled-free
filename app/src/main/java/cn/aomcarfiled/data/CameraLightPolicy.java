package cn.aomcarfiled.data;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 高德巡航多方向红绿灯（CameraLightInfo / lightsData）字段解析——纯函数，离线可断言。
 *
 * <h4>为什么要这一类（m652）</h4>
 *
 * 本工程原来只认 m84 老协议的顶层 {@code trafficLightStatus} / {@code redLightCountDownSeconds}，
 * 真车巡航多方向灯走的是**定制高德**下发的另一套结构（见
 * {@code F:/AI开发/DSH/逆向_红绿灯辅助工具/分析报告.md} §4.2）：
 * {@code lightsData} / {@code LIGHTS_DATA} 里的 {@code CameraLightInfo{direction=X,status=Y,countDown=Z}}
 * 文本或 JSON（字段别名 dir/direction/c、status/trafficLightStatus/d、countdown/countDown/e）。
 * 字段对不上 → 真车负一屏读不到巡航红绿灯。这里把解析提成纯函数，NavCardStore.apply 只调它。
 *
 * <h4>状态口径（沿用高德原始值，归一交给 NavCardStore.normalizeLightStatus）</h4>
 *
 * 报告 §4.2：红灯=1、绿灯=4、黄灯=0/2/3/5/6。本工程 m84 的 normalizeLightStatus
 * 正好把 1→红、4→绿、其它正数→黄，所以原样传 status 即可，不另造一套映射。
 *
 * <h4>方向口径</h4>
 *
 * 报告 §4.2：掉头=0、左=1、右=2/3、直行=4、斜向=5~8、未知=999。
 * 负一屏三灯位只有「左/直/右」三格（见 drawCruisePane 的 dir 判定），这里把方向归成
 * 0=左 / 1=直 / 2=右，与绘制侧现有口径一致；无法归类的返回 -1（调用方不予采用）。
 */
public final class CameraLightPolicy {

    /** 解析结果（复用语义；调用方自己 new，本类不在 onDraw 里分配）。 */
    public static final class Light {
        public int dir = -1;        // 0 左 / 1 直 / 2 右 / -1 未知
        public int status = -1;     // 高德原始灯态（1 红 / 4 绿 / 其它 黄），-1 未带
        public int seconds = -1;    // 读秒初值，-1 未带

        public boolean valid() {
            return status > 0 || seconds >= 0;
        }
    }

    private static final Pattern CAMERA_INFO = Pattern.compile(
            "CameraLightInfo\\s*\\{([^}]*)\\}");

    private CameraLightPolicy() {
    }

    /**
     * 从一段文本里解析 CameraLightInfo（正则抓花括号内的 key=value[, key=value ...]）。
     * 兼容 {@code CameraLightInfo{direction=1,status=4,countDown=15}} 与 JSON 形态里
     * 的 {@code "dir":2,"status":1,"countdown":9}（JSON 走 {@link #parseFields} 的键扫描）。
     *
     * @return 是否解析到有效灯态（写进 out）
     */
    public static boolean parseText(String text, Light out) {
        if (text == null || text.length() == 0 || out == null) return false;
        boolean any = false;
        Matcher m = CAMERA_INFO.matcher(text);
        while (m.find()) {
            if (parseFields(m.group(1), out)) any = true;
        }
        // 整段就是 JSON / 裸键值（没有 CameraLightInfo{} 外壳）时再扫一次全串。
        // JSON 去掉首尾花括号，裸键值（c=4,d=4,e=20）原样扫。
        if (!any) {
            String body = text;
            int lb = text.indexOf('{');
            int rb = text.lastIndexOf('}');
            if (lb >= 0 && rb > lb) body = text.substring(lb + 1, rb);
            any = parseFields(body, out);
        }
        return any;
    }

    /** 扫描 key=value / "key":value 片段，取 dir/status/countdown 三类别名。 */
    public static boolean parseFields(String body, Light out) {
        return parseFields(body, out, false);
    }

    /**
     * m662：高德小熊猫增强版 lightsData JSON 里的 direction 是 CameraLightInfo
     * 原始编号（0 掉头 / 1 左 / 2 直 / 3 右），不能套标准协议的 2=右 口径；
     * rawCameraDir=true 时按这份映射落到三灯位，否则按旧 normalizeDir 保持兼容。
     */
    private static boolean parseFields(String body, Light out, boolean rawCameraDir) {
        if (body == null || out == null) return false;
        boolean any = false;
        String[] parts = body.split("[,;\\s]+");
        for (String part : parts) {
            int eq = part.indexOf('=');
            if (eq < 0) eq = part.indexOf(':');
            if (eq < 0) continue;
            String key = part.substring(0, eq).replace("\"", "").trim().toLowerCase();
            int val = parseInt(part.substring(eq + 1).replace("\"", "").trim());
            if (val == Integer.MIN_VALUE) continue;
            if (key.equals("dir") || key.equals("direction") || key.equals("c")) {
                out.dir = rawCameraDir ? cameraDirToSlot(val) : normalizeDir(val);
            } else if (key.equals("status") || key.equals("trafficlightstatus")
                    || key.equals("d")) {
                out.status = val;
                any = true;
            } else if (key.equals("countdown") || key.equals("countdowns")
                    || key.equals("redlightcountdownseconds") || key.equals("e")) {
                out.seconds = val;
                any = true;
            }
        }
        return any;
    }

    /** m662：巡航多方向灯组，固定三格（0 左 / 1 直 / 2 右），供 UI 直接读。 */
    public static final class DirLights {
        public final Light[] slots = {new Light(), new Light(), new Light()};
        public boolean any;

        public void clear() {
            any = false;
            for (int i = 0; i < 3; i++) {
                slots[i].dir = -1;
                slots[i].status = -1;
                slots[i].seconds = -1;
            }
        }
    }

    /**
     * m662：解析 lightsData JSON 数组（高德 9.1 定制版巡航广播）：
     * {@code [{"status":1,"countdown":12,"dir":1,...},{"status":0,"countdown":9,"dir":2,...}]}。
     * 也兼容多个 CameraLightInfo{} 文本；每个对象按原始 direction 映射到三灯位。
     * 纯 Java，不依赖 org.json，离线可断言。
     */
    public static boolean parseLightsArray(String text, DirLights out) {
        if (text == null || out == null) return false;
        out.clear();
        boolean found = false;
        Matcher cm = CAMERA_INFO.matcher(text);
        while (cm.find()) {
            Light one = new Light();
            if (parseFields(cm.group(1), one, true)) {
                putSlot(out, one);
                found = true;
            }
        }
        if (!found) {
            Matcher om = Pattern.compile("\\{([^{}]*)\\}").matcher(text);
            while (om.find()) {
                Light one = new Light();
                if (parseFields(om.group(1), one, true)) {
                    putSlot(out, one);
                    found = true;
                }
            }
        }
        if (!found && text.indexOf('{') < 0) {
            // 裸键值单灯，兼容旧格式
            Light one = new Light();
            if (parseFields(text, one, true)) {
                putSlot(out, one);
                found = true;
            }
        }
        return found && out.any;
    }

    private static void putSlot(DirLights out, Light one) {
        if (one.dir < 0 || one.dir > 2) return;
        if (one.status < 0 && one.seconds < 0) return;
        Light dst = out.slots[one.dir];
        dst.dir = one.dir;
        if (one.status >= 0) dst.status = one.status; // 高德原始 0=红，必须保留
        if (one.seconds >= 0) dst.seconds = one.seconds;
        out.any = true;
    }

    private static int parseInt(String s) {
        if (s == null || s.length() == 0) return Integer.MIN_VALUE;
        try {
            return Integer.parseInt(s);
        } catch (Throwable t) {
            return Integer.MIN_VALUE;
        }
    }

    /**
     * m662：CameraLightInfo 原始 direction → 三灯位。
     * 原始编号：0 掉头 / 1 左 / 2 直 / 3 右；斜向 5~8 按左右归位，未知回直行兜底。
     */
    public static int cameraDirToSlot(int raw) {
        if (raw == 1 || raw == 5 || raw == 6) return 0; // 左 / 左前左后
        if (raw == 2 || raw == 4) return 1;             // 直行
        if (raw == 3 || raw == 7 || raw == 8) return 2; // 右 / 右前右后
        return -1;                                      // 0 = 高德浮窗不画方向
    }

    /**
     * m662：CameraLightInfo 原始灯态（高德浮窗 TYPE_BGS：0 红、1/2 绿）→
     * 本工程 normalizeLightStatus 的输入口径（1 红 / 4 绿）。
     */
    public static int normalizeCameraStatus(int raw) {
        if (raw == 0) return 1;
        if (raw == 1 || raw == 2 || raw == 4) return 4;
        return raw;
    }

    /** 高德方向 → 绘制侧三灯位（0 左 / 1 直 / 2 右）。 */
    public static int normalizeDir(int raw) {
        if (raw == 1) return 0;                 // 左
        if (raw == 4) return 1;                 // 直行
        if (raw == 2 || raw == 3) return 2;     // 右
        // 掉头 0 / 斜向 5~8 / 未知 999 都归到直行格，至少能显示灯态
        if (raw == 0 || (raw >= 5 && raw <= 8)) return 1;
        return -1;
    }
}
