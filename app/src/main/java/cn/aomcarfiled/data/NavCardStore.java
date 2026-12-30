package cn.aomcarfiled.data;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * m60：高德车机版「标准广播」协议 → 导航卡片状态（键名与高德开放协议/格律
 * 桌面一致，机制从格律桌面 v0.34 安装包反查得到）。HomeActivity 注册本接收器；
 * 导航中高德持续发 AUTONAVI_STANDARD_BROADCAST_SEND，这里解析成 NavState 供
 * ClockWidget 在导航时替换表盘时钟（用户：「导航时替换表盘时钟」）。
 *
 * 键名：ICON / NEW_ICON（int 转向编号 2..20，一整套，见 NavTurnArrows；
 * 少数版本才下发 byte[] PNG）、
 * SEG_REMAIN_DIS(_AUTO)（分段剩余「16米」）、NEXT_ROAD_NAME（「无名道路」）、
 * CUR_ROAD_NAME（「非机动车道」）、ROUTE_REMAIN_DIS(_AUTO)（全程剩余「1.5公里」）、
 * ETA_TEXT / ROUTE_REMAIN_TIME_AUTO（预计到达）、CUR_SPEED / LIMITED_SPEED
 * （红圈车速）、EXTRA_TMC_SEGMENT（JSON，含 routeRemainTrafficLightNum「还有3个」）。
 *
 * m354：EXTRA_DRIVE_WAY（车道信息）原有解析与渲染已整体删除 —— 用户要求删除
 * 导航卡的车道提示一行及其素材，这个键不再读取、不再续命。
 *
 * m84：KEY_TYPE=60073 是**红绿灯分片**（trafficLightStatus 1红/2黄/4绿、
 * redLightCountDownSeconds 统一倒计时初值、greenLightLastSecond 绿灯总时长）；
 * 10001 分片顶层直发 routeRemainTrafficLightNum。读秒按「一次初值 + 本地
 * 时钟递减」实现，见 countdownSeconds()（对齐格律桌面 v0.34 的 Wb）。
 *
 * m106（用户：「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」）：
 * 高德 60073 广播比它自己的红绿灯浮窗恒定滞后两秒（8 帧连拍实证：
 * 广播 20 / 桌面 19 / 浮窗 18），读秒统一走 NavLightPolicy 的 2s 相位补偿；m106
 * 原每 2s 发 RECV=12404 主动重取，m221 学格律改为纯被动（不再发 RECV），靠
 * FRESH_MS=12s 长窗 + 本地时钟逐秒递减兜底，读完 0 后 1.5s 回落中性环，不造假值。
 *
 * m108（用户：「导航卡片增加黄灯，避免丢失」）：实机 6 场景注入复现三条吞黄灯
 * 路径 —— ① 黄 3s 经 m106 的 2s 相位补偿只剩 1s；② 黄灯不带读秒时 lightSec=-1，
 * 绘制侧 counting=false 回落中性限速环；③ 明确无读秒的广播把 lightStatus 清 0。
 * 现改为「灯态黏住 + 黄灯 3s 保底窗口」：明确无读秒只清读秒、黄灯态留住；灯态
 * 切换且本条无读秒时丢掉上一盏灯的初值；新增 visibleLightStatus() 让绘制侧在
 * 保底窗口内即使无读秒仍画黄盘。m106 的 2s 相位补偿与 2s 主动重取一律不动。
 *
 * m116（用户：「导航卡片在红绿灯切换过程中空白，不显示黄灯」）：m108 只保住了
 * 黄盘本身，实机注入仍能看到两处 —— ① 黄盘中间空着（无读秒，圈内什么都不画）；
 * ② 高德每秒仍在报黄灯，但 lightSec=-1 进不了续约分支，3s 保底到点就把黄盘
 * 换成限速 60。现在黄灯同值心跳也续 lightAt（YELLOW_MAX_SAME 条配额），并把
 * 「圈内画什么」收口到 ringNumber()，绘制侧不再各算一套。
 *
 * 导航无更新超过新鲜窗口即视为结束（m87 起 5s；m221 同步格律 v0.37 改回
 * 12s；active() 转 false，时钟自动恢复）；解析全部容错，键缺失/类型不对只留空
 * 字段，绝不让广播把桌面炸掉。
 *
 * m221（用户：「同步 1 和 2」=同步格律桌面导航卡的两项差异）：① FRESH_MS 5s→12s，
 * 完全对齐格律（const #2ee0=12000ms）；② 移除 m106 的 RECV 主动请求链，学格律
 * 纯被动（格律全 dex 无 AUTONAVI_STANDARD_BROADCAST_RECV，靠长超时兜底）。读秒
 * 显示仍有本地时钟自刷新（ClockWidget.nextLightFrameMs）+ 1Hz 广播双通道，不受
 * 影响。悬浮导航时高德退后台、广播被系统拉长/暂停的场景，不再因 5s 短窗闪卡。
 */
public final class NavCardStore {

    public static final String ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND";
    /**
     * m662：高德车机 9.1 小熊猫增强版在巡航浮窗刷新灯组时发的自定义广播
     * （Cruise91.onWrapper）：KEY_TYPE=60073，lightsData 是 JSON 数组，
     * 每项 {status,countdown,dir,waitNum,showType}；这是当前高德版本里
     * 唯一带多方向巡航灯的数据源（标准 10001 不分发这些字段）。
     */
    public static final String ACTION_CRUISE_LIGHTS =
            "com.littlepanda.action.AMAP_CRUISE_TRAFFIC_LIGHT";
    /**
     * m665：参考「9.1全兼容昼夜共存版_巡航天气格律定制协议」高德的格律巡航灯协议：
     * action=com.zx.carlauncher.CRUISE_LIGHTS，extras：
     * lights=[{dir,status,countdown,round}]、count、cruise=1、CUR_SPEED、ts。
     * 该 APK 目前 setPackage("com.zx.carlauncher")，若目标不是格律包需把
     * setPackage 改成 cn.aomcarfiled 或去掉；launcher 侧这里先按动作接住。
     */
    public static final String ACTION_ZX_CRUISE_LIGHTS = "com.zx.carlauncher.CRUISE_LIGHTS";
    /**
     * 新鲜窗口。m87：12s→5s（用户嫌导航结束卡片收得慢）；m221：同步格律 v0.37
     * 改回 12s，抗悬浮导航退后台的广播抖动；最迟 12.25s（+250ms 过期 ping）收起。
     */
    private static final long FRESH_MS = 12000L;

    /**
     * m239：KEY_TYPE=10019 = 高德导航状态分片，状态值放 EXTRA_STATE。
     * 协议实证：amap-companion AmapConstants.KEY_TYPE_NAVIGATION_STATE 与
     * 高德 APK 内 Auto3D.onReceive 反汇编（getIntExtra("KEY_TYPE",-1) 后
     * getIntExtra("EXTRA_STATE",-1)）。取值见 {@link #applyNavState(int)}。
     */
    private static final int KEY_TYPE_NAV_STATE = 10019;

    /**
     * m106：链路相位补偿量。高德广播值比它自己的浮窗领先两秒生成（8 帧
     * 连拍实证），所以「收到广播」要当成「拿到 2s 前的权威值」。
     * 口径在 NavLightPolicy.LAG_MS，绘制与自检共用，不再有 m100 的 900ms
     * 权威窗口（那个窗口只能让读数紧跟广播，消不掉广播自身的滞后）。
     */
    public static final long LIGHT_LAG_MS = NavLightPolicy.LAG_MS;

    /** m106 曾每 2s 主动请求；m221 学格律纯被动后不再使用，仅留常量兼容旧引用。 */
    public static final long LIGHT_REFRESH_MS = NavLightPolicy.REFRESH_MS;

    /**
     * m100：灯态过期宽限 5s → 1.5s。旧口径要等「初值 + 5s」才回落中性环，
     * 读完 0 之后还会挂着一个「0」好几秒（读秒到 0 → 显示 0，等到初值 + 5s
     * 才消失），观感就是「红绿灯卡住了」。激进同步：读完 0 只保留 1.5s
     * 宽限，仍没有新广播就立刻回落限速中性环，不造假数字。
     */
    private static final long LIGHT_GRACE_MS = NavLightPolicy.GRACE_MS;

    /**
     * m100：同值续命上限。高德正常是逐秒递减（每条都是新值），但定位丢失 /
     * 路口数据卡住时也可能把同一个秒数反复重发。全盘信任就会让数字永远停在
     * 第一个值上（观感「卡住了」），所以同一个 (灯态, 秒数) 最多续 3 条，第 4 条
     * 起交给本地时钟递减，最终由 LIGHT_GRACE_MS 兜底回落。
     */
    private static final int LIGHT_MAX_SAME = 3;

    /** 一条导航快照（字段不可变，换值整条替换，读侧无锁）。 */
    public static final class NavState {
        public final long at;
        public final Bitmap icon;        // 少数版本下发的 byte[] PNG 转向图
        /** m79：高德 ICON / NEW_ICON 的 int 转向编号，-1 = 本条广播未带。 */
        public final int turnIcon;
        public final String segRemain;   // 「16米」
        public final String nextRoad;    // 「无名道路」
        public final String curRoad;     // 「非机动车道」
        public final String routeRemain; // 「1.5公里」
        public final String eta;         // 「预计00:15到达」
        public final int curSpeed, limitSpeed, lights;
        /** m71：红绿灯倒计时（秒，-1 = 无数据）——TMC JSON 的
         *  greenLightLastSecond / redLightCountDownSeconds。 */
        public final int greenSec, redSec;
        /** m84：灯态（0 无 / 1 红 / 2 黄 / 3 绿）、读秒初值与到达时刻。
         *  高德只在灯态开始时给一次初值，之后由本地时钟逐秒递减。 */
        public final int lightStatus, lightSec;
        public final long lightAt;
        /** m100：同一个 (灯态, 秒数) 连续收到的条数，用于同值续命上限。 */
        public final int lightHits;

        NavState(long at, Bitmap icon, int turnIcon, String segRemain, String nextRoad,
                 String curRoad, String routeRemain, String eta, int curSpeed,
                 int limitSpeed, int lights, int greenSec, int redSec,
                 int lightStatus, int lightSec, long lightAt, int lightHits) {
            this.at = at;
            this.icon = icon;
            this.turnIcon = turnIcon;
            this.segRemain = segRemain;
            this.nextRoad = nextRoad;
            this.curRoad = curRoad;
            this.routeRemain = routeRemain;
            this.eta = eta;
            this.curSpeed = curSpeed;
            this.limitSpeed = limitSpeed;
            this.lights = lights;
            this.greenSec = greenSec;
            this.redSec = redSec;
            this.lightStatus = lightStatus;
            this.lightSec = lightSec;
            this.lightAt = lightAt;
            this.lightHits = lightHits;
        }

        /** m63：内容等值（不含 at）——心跳同值广播不再触发重绘。 */
        boolean sameContent(NavState o) {
            if (o == null) return false;
            return icon == o.icon && turnIcon == o.turnIcon
                    && segRemain.equals(o.segRemain) && nextRoad.equals(o.nextRoad)
                    && curRoad.equals(o.curRoad) && routeRemain.equals(o.routeRemain)
                    && eta.equals(o.eta) && curSpeed == o.curSpeed
                    && limitSpeed == o.limitSpeed && lights == o.lights
                    && greenSec == o.greenSec && redSec == o.redSec
                    && lightStatus == o.lightStatus && lightSec == o.lightSec;
        }
    }

    private static volatile NavState sState = new NavState(
            0L, null, -1, "", "", "", "", "", 0, 0, -1, -1, -1, 0, -1, 0L, 0);
    /** m662：巡航多方向灯（左/直/右），与单灯 sState 并行，只由巡航灯广播写入。 */
    private static final int[] sDirStatus = new int[3];
    private static final int[] sDirSec = { -1, -1, -1 };
    private static final long[] sDirAt = new long[3];

    /**
     * m677（用户「负一屏导航卡片增加车道引导」）：车道数据独立于 NavState 维护 ——
     * 高德 EXTRA_DRIVE_WAY 是独立分片（1Hz 心跳大多不带），必须沿用上一份，
     * 否则每来一条普通广播就把车道抹掉、车道条一闪一闪。用静态字段而非塞进
     * NavState 构造参数，避免改动 4 处构造点，与三灯位 sDirStatus 同一模式。
     */
    private static volatile int[] sLaneIcons = null;
    private static volatile boolean[] sLaneAdvised = null;

    /** 车道图标码 0..48（drive_way_lane_Back_icon），无数据返回 null。 */
    public static int[] laneIcons() { return sLaneIcons; }

    /** 各车道是否推荐（trafficLaneAdvised）；null = 全部推荐。 */
    public static boolean[] laneAdvised() { return sLaneAdvised; }

    /**
     * m677：解析车道分片。带 EXTRA_DRIVE_WAY / drive_way_info_json 才重解析；
     * enabled=false 或 info 为空 = 清空。解析失败保留上一份，不因一条坏广播抹掉车道条。
     */
    private static void applyLane(Intent intent) {
        String driveWay = intent.getStringExtra("EXTRA_DRIVE_WAY");
        if (driveWay == null || driveWay.length() == 0) {
            driveWay = intent.getStringExtra("drive_way_info_json");
        }
        if (driveWay == null || driveWay.length() == 0) return;
        try {
            JSONObject lane = new JSONObject(driveWay.trim());
            boolean enabled = lane.optBoolean("drive_way_enabled", true);
            JSONArray info = lane.optJSONArray("drive_way_info");
            if (!enabled || info == null || info.length() == 0) {
                sLaneIcons = null;
                sLaneAdvised = null;
                return;
            }
            int n = Math.min(info.length(), 8);   // 格律桌面最多 8 车道
            int[] icons = new int[n];
            boolean[] advised = new boolean[n];
            boolean anyAdvised = false;
            for (int i = 0; i < n; i++) {
                JSONObject item = info.optJSONObject(i);
                int code = item == null ? 1 : item.optInt("drive_way_lane_Back_icon",
                        item.optInt("trafficLaneIcon", item.optInt("trafficLaneType", 1)));
                icons[i] = code;
                if (item != null && item.has("trafficLaneAdvised")) {
                    advised[i] = item.optBoolean("trafficLaneAdvised", false);
                    anyAdvised = true;
                }
            }
            sLaneIcons = icons;
            sLaneAdvised = anyAdvised ? advised : null;
        } catch (Throwable badLane) {
            android.util.Log.w("leghome.NavCard", "parse lane json failed: " + badLane);
        }
    }
    /**
     * m239：高德 KEY_TYPE=10019 的导航状态。协议实证（Auto3D.onReceive 反汇编）：
     * 8 开始导航 / 9 结束导航 / 24 进入巡航 / 25 退出巡航 / 5 模拟导航，
     * 另有 3 前台 / 4 后台等与导航无关的状态。
     */
    /**
     * m419（用户「导航卡片在非导航下依旧显示」）：巡航态硬闸。
     *
     * <p>为什么在内容判据之外还要这一个 boolean：m419 已把 curRoad 从「有导航
     * 内容」里剔除，这是主要修法；但部分定制版高德在巡航态仍会带
     * SEG_REMAIN_DIS（前方路口距离，给电子狗播报用），内容判据会因此误判。
     * 10019 的 24/25（进入/退出巡航）是权威信号，两者互为兜底。
     *
     * <p>为什么是锁存而不是随时间过期：巡航可以持续很久，若按时间失效，
     * 巡航途中每隔十几秒就会重新亮一次卡。只有 5/8 能解锁 —— 那是真正
     * 开始导航的唯一入口。
     */
    private static volatile boolean sCruising = false;

    /**
     * m685：导航态**锁存**（用户「导航模式有足够空间放一行歌词，当前卡什么了」）。
     *
     * <h4>为什么不能直接读 sLastNavState</h4>
     *
     * 旧实现 {@code isNavigating() = sLastNavState == 5 || 8} 读的是**最后一条**
     * 10019 广播的原始值。但高德的 10019 分片是 1Hz 交替到达的，实测序列：
     * <pre>
     *   51 → 4 → 8 → 4 → 51 …
     * </pre>
     * 只有 8/5 表示「开始导航/模拟导航」，3 前台 / 4 后台 / 40 / 51 等与导航无关。
     * 于是导航过程中只要来一条 4，{@code isNavigating()} 立刻变 false ——
     * 歌词门槛从 172 弹回 200，174dp 的卡马上判「空间不够」，歌词**一闪就没**。
     * 模拟器实测：发 8 后歌词 44.6dp 正常；紧跟一条 4，歌词区直接归零。
     *
     * <h4>为什么用锁存而不是「忽略 3/4」的临时判断</h4>
     *
     * 与 {@link #sCruising} 同构：只有真正开始导航（5/8）置真，只有真正结束
     * （9 结束 / 24 进巡航 / 25 退巡航）置假，其它状态一律**保持原值**。
     * 这样 1Hz 的噪声广播不会打断导航态，也不必给每个状态码都列一张对照表
     * —— 状态码还会随高德版本增加，漏列一个就又回到「一闪就没」。
     *
     * <p>注意：本字段只服务**歌词门槛判定**，不参与「导航卡该不该显示」
     * （那个仍由 10001 路线分片的新鲜内容判据决定，见 m390）。所以引入它
     * 不会让导航卡在非导航时冒出来。
     */
    private static volatile boolean sNavigating = false;
    private static volatile int sLastNavState = -1;
    private static final ArrayList<WeakReference<Runnable>> LISTENERS = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static BroadcastReceiver sReceiver;
    // m221：原 m106 的 sApp / sRefreshScheduled / sLastRefreshAt 只服务 RECV
    // 主动请求链，学格律纯被动后整条移除；读秒显示走本地时钟，不依赖这些字段。

    private NavCardStore() {
    }

    /**
     * m307：自检专用「临时按非导航态求值」的闸门（计数式，可嵌套）。
     *
     * <h4>为什么需要它</h4>
     *
     * 自检里有一批**基础几何**断言（竖屏地图在上、三卡极端权重、多卡白条跟手、
     * 拖地图白条藏高德），它们描述的是「没有导航卡时」的版式。而 {@code frame()}
     * 一旦发现 {@link #active} 为真，就会走 {@code applyNav} 把宿主上沿下移、
     * 多插一条导航白条 —— 这些断言必然红。
     *
     * <h4>为什么这不是「让测试变绿」</h4>
     *
     * 2026-12-01 实测：同一条自检，高德在导航时 **300/6**、停掉高德后 **306/0**，
     * 6 条失败项全部相同、且与任何代码改动无关（用纯净 m306 交付包对照也一样）。
     * 也就是说基线本身是「环境相关」的 —— 一台正在导航的车永远跑不出 306/0，
     * 而这种红并不指向任何缺陷。把「基础几何」与「导航几何」分开度量才是正解：
     * 导航几何另有 {@code m247/m303/m305} 那几条断言专管。
     *
     * <h4>边界</h4>
     *
     * 只有自检进程会调它，线上路径一次都不会走进来（计数恒为 0 时行为逐字节不变）；
     * 用完必须 {@link #endCheckSuppress}，否则会在本次自检内一直判非导航。
     */
    private static int sCheckSuppress = 0;

    /** 进入「按非导航态求值」区段（与 {@link #endCheckSuppress} 成对使用）。 */
    public static void beginCheckSuppress() {
        sCheckSuppress++;
    }

    /** 退出该区段；多余的调用不会把计数压成负数。 */
    public static void endCheckSuppress() {
        if (sCheckSuppress > 0) sCheckSuppress--;
    }

    /** 导航进行中 = 12s 内收到过真正的路线分片；同时受设置开关门控。 */
    public static boolean active(Context c) {
        if (!Prefs.navReplaceClock(c)) return false;
        return activeByContent();
    }

    /**
     * m629：只按「路线分片的新鲜内容」判，不掺主页那个「导航时替换时钟」开关。
     *
     * <p>为什么分出这一支：主页的导航卡是被 {@code navReplaceClock} 管的（用户可以把
     * 「导航时用导航卡替换时钟」关掉），但负一屏那张卡跟替换时钟没关系 —— 它有自己的
     * 开关（garden_cruise_card）。要是在负一屏也套 navReplaceClock，用户关掉主页那个
     * 开关后，负一屏会莫名其妙跟着不显示，两件事被一个开关绑死。
     *
     * <p>判据本身与主页完全一致：巡航态一律不亮（m419）、只认 12s 内的路线分片且真的
     * 带路线内容（m390）。上一版负一屏用的是 isGuiding()（10019 的 5/8 或巡航锁存），
     * 而真车导航时高德未必按这两个值发 10019 —— 这就是「主页亮、负一屏不亮」的根因。
     */
    /**
     * m636（用户「巡航卡片是左车速，右边最多三灯」）：巡航态也能显示这张卡。
     *
     * <p>为什么要单独一支：`activeByContent()` 里有 m419 的硬否决「巡航一律不亮」——
     * 那条针对的是**导航卡**（巡航时高德 1Hz 推路名/距离，导航卡会空着挂出来）。
     * 现在用户要的是巡航**另有一套内容**（车速 + 路口三灯），不存在空卡问题，
     * 所以巡航走自己的判据：在巡航、且真的有灯态或车速可画。
     *
     * <p>m419 的意图（非导航时不许挂一张空导航卡）仍然满足：这条分支只在有内容时才成立。
     */
    public static boolean cruiseActive() {
        if (sCheckSuppress > 0) return false;
        NavState s = sState;
        long now = SystemClock.elapsedRealtime();
        boolean hasLight = visibleLightAt(s.lightStatus, s.lightSec,
                now - s.lightAt) > 0;
        if (hasLight || hasDirLights()) return true;
        /*
         * m663：当前高德车机 9.1 巡航时 10019 不发 24/25（实测是 13/14/40 等），
         * sCruising 恒 false；旧闸 if (!sCruising) return false 把负一屏巡航卡
         * 一起挡掉了。10001 持续带 CUR_SPEED 且没有路线内容就是巡航证据，
         * 用 12s 新鲜窗口兜底；导航仍由 activeByContent() 负责。
         */
        if (now - s.at >= FRESH_MS) return false;
        return s.curSpeed > 0;
    }

    public static boolean activeByContent() {
        if (sCheckSuppress > 0) return false;
        /*
         * m419：巡航态一律不亮卡。
         *
         * 放在新鲜度判定之前：巡航期间 at 可能一直很新（高德 1Hz 推路名/距离），
         * 靠后面那道闸拦不住。这一条是状态级的否决，优先于一切内容判据。
         */
        /*
         * m640（用户「地图启动导航，导航卡片存在不启动的情况，需要重启桌面才显示」）：
         * 巡航否决由「无条件」收窄成「巡航且没有路线内容」。
         *
         * 原来的 `if (sCruising) return false;` 是个**只有重启才能解开的锁**：
         * 10019 的 9/24/25 把 sCruising 锁成 true，而真车实测还会发 51/50/4 这类
         * 不认识的值（既不锁存也不解锁，见 NavGate 日志）。于是：先被 24/25 锁住、
         * 之后启动导航却没收到 5/8 → sCruising 永远 true → 卡片永远不亮，
         * 桌面重启（静态位归零）才恢复。
         *
         * 为什么这样收窄不破坏 m419：m419 要拦的是「巡航时高德 1Hz 推路名/距离、
         * 导航卡空着挂出来」。而 `hasRouteContent` 只认**规划路线才产生**的五项
         * （分段剩余 / 全程剩余 / 下一段路名 / ETA / 转向箭头，curRoad 与车速都排除），
         * 巡航态这五项高德一概不发 —— 所以巡航期间这一条与原来等价，
         * 只在「锁存错了、其实真在导航」时放行。
         */
        NavState s = sState;
        long now = SystemClock.elapsedRealtime();
        boolean content = hasRouteContent(s);
        /*
         * m652（用户「主页导航卡在巡航状态下被异常唤醒，变成空卡片」）：
         * 巡航否决恢复为**无条件**。m640 曾把它收窄成「巡航且无路线内容」，
         * 但真车巡航时高德仍 1Hz 推路名/距离（实测 24 + seg=39米/road=锡拉胡同
         * → content=true），于是主页导航卡被点亮，而它画的是「转向箭头+距离+路名」
         * ——巡航态这些是电子狗残值，用户看到的就是空卡/异常卡。
         *
         * 真导航开始会发 5/8 把 sCruising 清成 false（applyNavState），所以
         * 「无条件巡航否决」不会挡住真导航；巡航内容交给负一屏那套（车速+三灯），
         * 两张卡各管各的状态，互不干扰。m640 担心的「错误锁存」属于异常 ROM，
         * 优先级低于本批用户明确要的「巡航不亮主页卡」。
         */
        if (sCruising) return false;
        /*
         * m390（用户：「行车状态重启桌面会异常显示导航卡片，但是因为不是导航
         * 模式，只会显示空白」）：旧判据把 10019 的 5/8 当"开始导航"的权威——
         * 状态点亮后路线分片还没来，卡片就带着空字段挂着，正是空白卡的来源。
         *
         * 逆向实证（2026-12-04）：格律桌面 v0.38（Kc.java）**完全不处理 10019**，
         * 点亮导航卡唯一途径是收到真正的 10001 路线分片，12s 无分片自动收卡；
         * 嘟嘟桌面虽处理 10019 但点亮码只认 8/10，且其 UI 是常驻 widget 的内外
         * 层切换，不靠它起卡。两家都不存在"状态点亮空卡"这条路。
         *
         * 现在向格律口径看齐：**显示判定只认路线分片的新鲜内容**。
         * 10019 降级为辅助信号——只保留 37/38 昼夜透传与 9/24/25 巡航锁存，
         * 不再
         * 单独决定显示。重启桌面后内存态归零，卡片必不显示；高德若真在导航，
         * 10001 分片 1Hz 到达，等下一条（≤1s）即恢复——格律同款体验。
         */
        boolean on = activeBy(now - s.at, content);
        logGate(on, now - s.at, content);
        return on;
    }

    /**
     * m640（用户「地图启动导航，导航卡片存在不启动的情况，需要重启桌面才显示」）：
     * 只在**判定结果或关键输入变化**时打一条，用来定位「为什么没亮」。
     *
     * <p>为什么必须留在正式包里：这个现象只在真车出现（模拟器伪造广播永远能亮），
     * 而真车抓不到现场就只能靠用户复现时的一条 logcat。每条只在变化时输出，
     * 不会有刷屏成本。
     *
     * <p>看三个量就能定性：
     * <ul>
     *   <li>{@code ageMs > 12000} → 路线分片压根没到（或字段对不上，at 没续）；</li>
     *   <li>{@code cruising=true} → 10019 的 9/24/25 锁存住了，导航期间也没被 5/8 解开；</li>
     *   <li>{@code content=false} → 分片到了但不算「路线内容」（curRoad 与车速不算，见 m419）。</li>
     * </ul>
     */
    private static void logGate(boolean on, long ageMs, boolean content) {
        String sig = on + "/" + (ageMs >= FRESH_MS) + "/" + content + "/" + sCruising
                + "/" + sLastNavState;
        if (sig.equals(sLastGateSig)) return;
        sLastGateSig = sig;
        android.util.Log.i("aomcarfiled.NavGate", "active=" + on + " ageMs=" + ageMs
                + " fresh=" + (ageMs >= 0 && ageMs < FRESH_MS) + " content=" + content
                + " cruising=" + sCruising + " navState=" + sLastNavState
                + " seg=" + sState.segRemain + " road=" + sState.nextRoad
                + " spd=" + sState.curSpeed);
    }

    /** 上一次判定签名（只在变化时打日志）。 */
    private static volatile String sLastGateSig = "";

    /** m239：是否带「真正的导航内容」。距离/路名/ETA/转向任一有值即算。 */
    private static boolean hasRouteContent(NavState s) {
        return hasRouteContent(s.segRemain, s.routeRemain, s.curRoad,
                s.nextRoad, s.eta, s.turnIcon);
    }

    /**
     * m239：纯函数口径，供 navCardHarness 之类的自检直接断言。
     * 车速与红绿灯**不算**导航内容 —— 巡航态两者都有，靠它们判会把巡航当导航。
     *
     * <p>m419（用户「导航卡片在非导航下依旧显示」）：**当前路名 curRoad 也不算**。
     * 高德在未开导航的巡航态同样 1Hz 推 CUR_ROAD_NAME（当前所处道路，供电子狗
     * 播报用），旧口径把它算作「有内容」，于是车停着没导航、卡片却一直挂着。
     *
     * <p>现在只认**规划路线才产生**的信息：分段剩余距离、全程剩余、下一段路名、
     * ETA、转向箭头。这五项巡航态高德一概不发，巡航因此天然不满足判据。
     *
     * <p>curRoad 参数保留在签名里而不是删掉：调用方（active() 与自检）按位置
     * 传参，删参数会让所有调用点错位，收益只有"少一个入参"，不值。
     * 它现在只作历史占位，不参与判定 —— 用 @Deprecated 标注正是为了让下一个
     * 改这里的人先看到「它已经不影响结果」。
     */
    public static boolean hasRouteContent(String segRemain, String routeRemain,
                                          @Deprecated String curRoad, String nextRoad,
                                          String eta, int turnIcon) {
        /*
         * m661（用户「当前巡航，但是主页的导航卡片不应该显示」）：实测高德巡航
         * 1Hz 的 10001 分片带 ICON=0，旧口径 turnIcon >= 0 把 0 当成转向内容，
         * 即使 seg/route/next/eta 全空也会点亮主页导航卡。协议里 ICON/NEW_ICON
         * 有效编号是 2..20（0/1 未使用），因此只有 >= 2 才算路线内容。
         */
        return (segRemain != null && segRemain.length() > 0)
                || (routeRemain != null && routeRemain.length() > 0)
                || (nextRoad != null && nextRoad.length() > 0)
                || (eta != null && eta.length() > 0)
                || turnIcon >= 2;
    }

    /**
     * m390：active() 的纯函数口径（格律式：只认路线分片的新鲜内容），
     * 自检直接断言，不必伪造广播。
     *
     * @param contentAgeMs 距最后一条路线分片的毫秒数（-1 = 未来时刻，按已过期处理）
     * @param hasContent   快照里是否有路线内容
     * @return 卡片此刻是否应显示
     *
     * <p>m247/m250 的 known/stateAgeMs/navigating 三参数旧签名已删除——
     * 10019 不再参与显示判定（m390）。保留"已收到状态广播后残留分片不再
     * 点亮"的旧契约则由新机制天然满足：任何分片想点亮卡片，必须真的带
     * 路线内容且 12s 内到达；巡航态只有路名等字段时，
     * hasNavPayload 不认、at 不续、hasRouteContent 为 false，卡不亮。
     */
    public static boolean activeBy(long contentAgeMs, boolean hasContent) {
        if (contentAgeMs < 0L || contentAgeMs >= FRESH_MS) return false;
        return hasContent;
    }

    /**
     * m247：结束导航时清空快照。
     *
     * at 打到 12s 之前，active() 第一道新鲜度闸立刻拦掉，卡片当帧就收，
     * 不必等 12s 窗口自然过期。icon 保留是因为位图可复用，清掉会闪空箭头。
     *
     * 注意：这里**不能**改成「开始导航也用」。开始导航时清空路线字段会让
     * hasRouteContent() 立刻为 false，卡片反而起不来——开始导航只清瞬时量，
     * 见 apply() 里 5/8 分支。
     */
    private static NavState blankState(Bitmap icon) {
        return new NavState(SystemClock.elapsedRealtime() - FRESH_MS - 1000L,
                icon, -1, "", "", "", "", "", 0, 0, -1, -1, -1,
                0, -1, 0L, 0);
    }

    /**
     * m542：10019 只保留两件真正生效的事——37/38 昼夜透传、9/24/25 巡航锁存
     * 与 5/8 解锁。
     *
     * <p>m390 起显示判定收口到 10001 路线分片的新鲜内容，本方法不再折算导航
     * 开关；sNavigating / sNavStateKnown / sNavStateAt 三个字段随之删除
     * （它们此后恒为 false / 0，m308 的"4 且导航中"续命分支是死代码，调试面板
     * 三行也恒失真）。原值 sLastNavState 仍记录，供调试面板 LastState 显示。
     *
     * <p>37/38 的历史根因（保留备查）：高德实际用本 action + 10019 + EXTRA_STATE
     * 回传昼夜（37 日 / 38 夜），不是 receiver_test + EXTRA_DAY_NIGHT_MODE；
     * 野菜 2.1.7 Lm/a.onReceive 印证。m239 曾把它们当"与导航无关"丢掉。
     * 另外 3 前台 / 4 后台不能推断"不在导航"，否则高德刚报 8、下一拍报 3
     * 会把卡片自己关掉——现在这些码一律不改状态。
     */
    public static void applyNavState(int state) {
        if (state == 37 || state == 38) {
            cn.aomcarfiled.compat.AmapDayNightState.acceptStateExtra(state == 38);
        }
        // 巡航态硬闸：9/24/25 锁存，只有 5/8（真正开始导航）解锁。
        if (state == 9 || state == 24 || state == 25) {
            sCruising = true;
        } else if (state == 5 || state == 8) {
            sCruising = false;
        }
        /*
         * m685：导航态锁存 —— 与上面巡航锁存**方向相反**（5/8 置真、9/24/25 置假），
         * 其它状态（3/4/40/51…）一律不动。旧实现直接读 sLastNavState，被 1Hz
         * 噪声广播打成 false，歌词一闪就没。
         */
        if (state == 5 || state == 8) {
            sNavigating = true;
        } else if (state == 9 || state == 24 || state == 25) {
            sNavigating = false;
        }
        /*
         * m640：10019 的状态变化单独记一条 —— 巡航锁存（9/24/25）与解锁（5/8）
         * 是「卡片亮不亮」最可能的分叉点，必须能在真车日志里看到序列。
         */
        if (state != sLastNavState || sLastStateLog != state) {
            sLastStateLog = state;
            android.util.Log.i("aomcarfiled.NavGate", "navState=" + state
                    + " cruising=" + sCruising);
        }
        sLastNavState = state;
    }

    /** m640：上一次记录的 10019 状态（只为去重日志）。 */
    private static int sLastStateLog = -1;

    /** m641：上一次记「广播到达」的时间（5 秒限流）。 */
    private static long sLastArriveLog;
    private static long sLastNavLogAt;

    /**
     * 是否处于巡航态（10019 的 24/25 锁存，5/8 解锁）。
     *
     * <p>m625：负一屏巡航卡片要用它当显示闸 —— 巡航态高德会下发车速与前方路口灯态，
     * 平峰态这两个字段是残值，照着画就会出现「没开导航却显示红绿灯 3 秒」。
     */
    public static boolean isCruising() {
        return sCruising;
    }

    /**
     * 是否处于导航态（10019 的 5 模拟导航 / 8 开始导航）。
     *
     * <p>m628（用户「负一屏的巡航卡片也得支持导航模式」）：巡航卡原来只认巡航态，
     * 导航中反而不显示 —— 而导航时高德同样在下发路口灯态与车速，这两种"在引导"
     * 的状态对卡片来说没有区别，所以显示闸改成「巡航或导航」。
     *
     * <p>只看 5/8 两个值：9 结束导航之后 state 会停在 9，24/25 是巡航的另一条线，
     * 都不该被当成"正在导航"。
     */
    public static boolean isNavigating() {
        // m685：读锁存值，不再读"最后一条广播"——后者被 1Hz 噪声分片打成 false。
        return sNavigating;
    }

    /** 是否处于"在引导"状态（巡航或导航）—— 卡片显示闸用它。 */
    public static boolean isGuiding() {
        return sCruising || isNavigating();
    }

    public static NavState state() {
        return sState;
    }

    /** m84：灯态（0 无 / 1 红 / 2 黄 / 3 绿）；与 countdownSeconds() 配套。 */
    public static int lightStatus() {
        return sState.lightStatus;
    }

    /**
     * m84/m100/m106/m499：本地读秒。m100 的 900ms 权威窗口在 m106 被相位
     * 补偿取代，m499 按本机实测把补偿方向由「减 2s」改为「加 2s」：
     * 广播值比高德浮窗小两秒，读数统一走 NavLightPolicy.countdownAt，
     * 广播刚到就显示 sec+2（与高德浮窗同拍）。
     * 广播停顿（隧道 / 卡顿 / 高德限流）时仍按本地时钟逐秒递减；超过
     * 「初值 + 1.5s」没有新广播返回 -1，圈退回中性限速环，不显示假读秒。
     */
    public static int countdownSeconds() {
        NavState s = sState;
        long elapsed = SystemClock.elapsedRealtime() - s.lightAt;
        return NavLightPolicy.countdownAt(s.lightStatus, s.lightSec, elapsed);
    }

    /**
     * m108：绘制侧可见灯态。黄灯即使无读秒 / 读秒读完，从最近一条黄灯广播起
     * YELLOW_HOLD_MS 内仍返回 2，避免「高德报了黄灯、桌面却显示中性限速环」。
     * 红/绿与过期回落口径不变；纯函数见 NavLightPolicy.visibleStatus。
     */
    public static int visibleLightStatus() {
        NavState s = sState;
        return NavLightPolicy.visibleStatus(s.lightStatus, s.lightSec,
                SystemClock.elapsedRealtime() - s.lightAt);
    }

    /** m662：三灯位里是否至少有一盏在可见窗口内（左 0 / 直 1 / 右 2）。 */
    public static boolean hasDirLights() {
        long now = SystemClock.elapsedRealtime();
        for (int i = 0; i < 3; i++) {
            if (NavLightPolicy.visibleStatusNoLag(sDirStatus[i], sDirSec[i],
                    now - sDirAt[i]) > 0) return true;
        }
        return false;
    }

    /** m662：某个方向灯位的可见灯态（0 无 / 1 红 / 2 黄 / 3 绿）。 */
    public static int dirVisibleStatus(int slot) {
        if (slot < 0 || slot > 2) return 0;
        return NavLightPolicy.visibleStatusNoLag(sDirStatus[slot], sDirSec[slot],
                SystemClock.elapsedRealtime() - sDirAt[slot]);
    }

    /** m662：某个方向灯位的读秒（-1 无读秒）。m676 改无补偿，与高德浮窗同拍。 */
    public static int dirCountdownSeconds(int slot) {
        if (slot < 0 || slot > 2) return -1;
        return NavLightPolicy.countdownAtNoLag(sDirStatus[slot], sDirSec[slot],
                SystemClock.elapsedRealtime() - sDirAt[slot]);
    }

    /** m108：纯函数口径，供离线/装机自检直接断言。 */
    public static int visibleLightAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.visibleStatus(status, sec, elapsedMs);
    }

    /** m116：圈内内容哨兵值（绘制侧直接用，与 NavLightPolicy 同一份口径）。 */
    public static final int RING_DASH = NavLightPolicy.RING_DASH;
    public static final int RING_BLANK = NavLightPolicy.RING_BLANK;

    /**
     * m116：圈内数字口径 —— 有灯有读秒给秒数、有灯无读秒给 RING_DASH(-1)、
     * 无灯给限速、什么都没有给 RING_BLANK(-2)。纯函数，绘制与自检共用。
     * m238：绘制侧已改为「无灯态整环不画」，但口径本身保持四态不变，
     * 这套纯函数仍是唯一事实源（自检继续覆盖）。
     */
    public static int ringNumber(int light, int cd, int limit) {
        return NavLightPolicy.ringNumber(light, cd, limit);
    }

    /** m108：当前黄灯保底剩余毫秒（其它灯态恒 0），供绘制侧排「到期回落」那一帧。 */
    public static long lightHoldMs() {
        NavState s = sState;
        return NavLightPolicy.isYellow(s.lightStatus)
                ? NavLightPolicy.yellowHoldRemaining(
                        SystemClock.elapsedRealtime() - s.lightAt) : 0L;
    }

    /** m100/m106：纯函数口径，委托 NavLightPolicy 供离线/装机自检共用。 */
    public static int countdownAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.countdownAt(status, sec, elapsedMs);
    }

    /** m100/m106：距下一次「数字真的要变」还有多少毫秒，无有效读秒 -1。 */
    public static long nextTickMs() {
        NavState s = sState;
        if (s.lightStatus <= 0 || s.lightSec < 0) return -1L;
        return NavLightPolicy.nextTickAt(s.lightStatus, s.lightSec,
                SystemClock.elapsedRealtime() - s.lightAt);
    }

    /** m100/m106：{@link #nextTickMs()} 的纯函数口径。 */
    public static long nextTickAt(int status, int sec, long elapsedMs) {
        return NavLightPolicy.nextTickAt(status, sec, elapsedMs);
    }

    /** 绘制方订阅：广播到达时主线程回调（弱引用，remove 时顺带清已回收项）。 */
    public static void addListener(Runnable r) {
        synchronized (LISTENERS) {
            LISTENERS.add(new WeakReference<>(r));
        }
    }

    public static void removeListener(Runnable r) {
        synchronized (LISTENERS) {
            for (int i = LISTENERS.size() - 1; i >= 0; i--) {
                Runnable run = LISTENERS.get(i).get();
                if (run == null || run == r) LISTENERS.remove(i);
            }
        }
    }

    /** m60：过期 ping——广播停止后没人再触发重绘，导航卡会一直挂着；最后一条
     *  广播后 FRESH_MS + 250ms（m221 起为 12.25s）补一次回调，ClockWidget 重读
     *  active() 即恢复时钟。 */
    private static final Runnable EXPIRE_PING = new Runnable() {
        @Override public void run() { notifyUi(); }
    };

    // m221：删除 m106 的 LIGHT_REFRESH / ensureRefresh（RECV=12404 主动请求 +
    // 2s 强制校准）。格律 v0.37 全 dex 无 RECV、纯被动收广播；我方读秒显示有
    // ClockWidget.nextLightFrameMs 本地时钟自刷新 + 高德 1Hz 广播双通道，不受影响。

    private static void notifyUi() {
        MAIN.post(new Runnable() {
            @Override public void run() {
                synchronized (LISTENERS) {
                    for (int i = 0; i < LISTENERS.size(); i++) {
                        Runnable r = LISTENERS.get(i).get();
                        if (r != null) r.run();
                    }
                }
            }
        });
    }

    /** HomeActivity 生命周期里注册/注销（应用上下文挂接收器）。 */
    public static void register(Context c) {
        if (sReceiver != null) return;
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                try {
                    /*
                     * m641（用户「当前启动导航没有启动导航卡片」）：
                     * 记一条"广播到底有没有到达"。5 秒限流，1Hz 分片也只留一条。
                     *
                     * <p>为什么必须记：定位"卡片不亮"分两种根因，靠这条一眼分开——
                     * 日志里**没有** arrive= → receiver 没收到（filter/注册问题）；
                     * 有 arrive= 但 active=false → 判定问题（看同一条的 content/cruising）。
                     */
                    long t = SystemClock.elapsedRealtime();
                    if (t - sLastArriveLog >= 5000) {
                        sLastArriveLog = t;
                        android.util.Log.i("aomcarfiled.NavGate",
                                "arrive=" + intent.getAction() + " type="
                                        + intent.getIntExtra("KEY_TYPE", -1)
                                        + " payload=" + hasNavPayload(intent));
                    }
                    apply(intent);
                } catch (Throwable ignored) {
                    // 单条广播解析失败绝不上抛：导航数据是可再生的，丢一条不要紧
                }
            }
        };
        sReceiver = r;
        IntentFilter filter = new IntentFilter(ACTION);
        filter.addAction(ACTION_CRUISE_LIGHTS);
        filter.addAction(ACTION_ZX_CRUISE_LIGHTS);
        c.getApplicationContext().registerReceiver(r, filter);
        startPull(c.getApplicationContext());   // m363：覆盖 m221，导航卡在场时主动拉分片
    }

    /** m363：导航卡在场时每 6s 主动向高德拉一次分片；只拉一次就把任务停掉。 */
    private static boolean sPulling;
    private static Runnable sPullTask;
    private static void startPull(final Context c) {
        if (sPulling) return;
        sPulling = true;
        sPullTask = new Runnable() {
            @Override public void run() {
                if (!sPulling) return;
                try { cn.aomcarfiled.compat.AmapNavRefresh.requestSlices(c); } catch (Throwable ignore) {}
                if (sPulling) MAIN.postDelayed(this, 6000L);
            }
        };
        MAIN.post(sPullTask);
    }

    private static void stopPull() {
        sPulling = false;
        if (sPullTask != null) MAIN.removeCallbacks(sPullTask);
        sPullTask = null;
    }

    public static void unregister(Context c) {
        stopPull();   // m363：任务独立于 receiver，必须在 early-return 之前停
        if (sReceiver == null) return;
        try {
            c.getApplicationContext().unregisterReceiver(sReceiver);
        } catch (Throwable ignored) {
        }
        sReceiver = null;
        MAIN.removeCallbacks(EXPIRE_PING);
    }

    private static void apply(Intent intent) {
        // m62：车载高德的键值形态随版本不同——距离/时间可能发 String（_AUTO
        // 预组文案）也可能发 int（米/秒），车速可能 int 也可能字符串。双形态容错。
        // m63：高德按 KEY_TYPE **分片**广播（导航总览 / 电子眼车速 / TMC / 车道
        // 各自一条、交替到达）——整条替换会让卡片在两组内容间反复切换（用户
        // 反馈）。改为按字段合并：本条广播带哪个字段就更新哪个，其余沿用上一条。
        NavState old = sState;
        /*
         * m239：先处理 KEY_TYPE=10019 的导航状态（独立分片，1Hz 与其它分片交替）。
         * 这是「卡片该不该出现」的权威判据——8 开始导航 / 9 结束导航 /
         * 24 进入巡航 / 25 退出巡航 / 5 模拟导航。协议实证见 Auto3D.onReceive
         * 反汇编（先 getIntExtra(KEY_TYPE) 再 getIntExtra(EXTRA_STATE)）。
         * 收到 9/24/25 时立刻把状态清空并通知，卡片当帧就收，不等 12s 过期窗口。
         */
        int keyType = intent.getIntExtra("KEY_TYPE", -1);
        if (keyType == KEY_TYPE_NAV_STATE && intent.hasExtra("EXTRA_STATE")) {
            int navState = intent.getIntExtra("EXTRA_STATE", -1);
            applyNavState(navState);
            if (navState == 9 || navState == 24 || navState == 25) {
                // 导航/巡航结束：清空快照，active() 立刻转 false。
                sState = blankState(old.icon);
                notifyUi();
                android.util.Log.i("leghome.NavCard",
                        "nav state=" + navState + " → 结束导航，卡片收起");
                return;
            }
            /*
             * m247（用户：「保证导航开始、导航中、导航结束、重新进入导航的状态
             * 转换正确」）：开始导航（5 模拟 / 8 真导航）时清掉**瞬时量**。
             *
             * 为什么不清路线字段：8 到达后高德通常还要几十到几百 ms 才发第一条
             * 10001 路线分片。若此时把 segRemain / curRoad 一起清空，
             * hasRouteContent() 立刻变 false，active() 第三道闸把卡片拦住 ——
             * 用户看到的现象是「点了开始导航，卡片反而消失了」。
             * 路线字段本身会被下一条分片覆盖，留着无害。
             *
             * 真正要清的是**不会自动刷新的瞬时量**：灯态与读秒（上一趟的红灯
             * 读秒会原样顶在新导航里）、车速与限速（新路段还没报之前显示的是
             * 上一个路段的值）。转向 icon 保留，清掉会闪一帧空箭头。
             */
            if (navState == 5 || navState == 8) {
                sState = new NavState(old.at, old.icon, old.turnIcon,
                        old.segRemain, old.nextRoad, old.curRoad, old.routeRemain, old.eta,
                        0, 0, -1, -1, -1, 0, -1, 0L, 0);
                notifyUi();
            }
            android.util.Log.i("leghome.NavCard",
                    "nav state=" + navState);
        }
        // m239：10019 状态分片本身不带路线内容，继续往下合并其它字段（车辆其它
        // 分片可能与它同时到达）。但末尾的 at 续命逻辑会因 hasNavPayload 判定
        // 而只认真正的路线分片，不会因状态广播把卡片一直吊住。

        // m79：协议实证——高德 ICON / NEW_ICON 是 **int 转向编号**（2..20
        // 一整套，见 widget/NavTurnArrows），不是 PNG 字节流。旧实现只按
        // byte[] 读，转向参数永远拿不到，卡片只能画恒定兜底箭头。
        // 少数定制版本仍可能下发 byte[] PNG，两种形态都兼容。
        int turn = old.turnIcon;
        if (intent.hasExtra("NEW_ICON")) {
            int v = anyInt(intent, -1, "NEW_ICON");
            if (v >= 0) turn = v;
        }
        if (intent.hasExtra("ICON")) {
            int v = anyInt(intent, -1, "ICON");
            if (v >= 0) turn = v;   // ICON 是 switchIcon 后的标准编号，优先
        }
        Bitmap icon = old.icon;
        try {
            byte[] raw = intent.getByteArrayExtra("NEW_ICON");
            if (raw == null || raw.length == 0) raw = intent.getByteArrayExtra("ICON");
            if (raw != null && raw.length > 0) {
                Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                if (b != null) icon = b;
            }
        } catch (Throwable ignored) {
            // int 形态下 getByteArrayExtra 返回 null；个别 ROM 可能抛 ClassCast
        }
        String seg = textOr(intent, old.segRemain, "SEG_REMAIN_DIS_AUTO", "SEG_REMAIN_DIS",
                "SEG_REMAIN_DIS_METER", "SEG_REMAIN_DIS_M");
        String route = textOr(intent, old.routeRemain, "ROUTE_REMAIN_DIS_AUTO", "ROUTE_REMAIN_DIS",
                "ROUTE_REMAIN_DIS_METER", "ROUTE_REMAIN_DIS_M");
        String next = textOr(intent, old.nextRoad, "NEXT_ROAD_NAME", "NEXT_ROAD");
        String cur = textOr(intent, old.curRoad, "CUR_ROAD_NAME", "CUR_ROAD");
        String eta = intent.getStringExtra("ETA_TEXT");
        if (eta == null || eta.length() == 0) {
            if (hasAny(intent, "ROUTE_REMAIN_TIME_AUTO", "ROUTE_REMAIN_TIME", "ROUTE_REMAIN_TIME_SEC")) {
                int etaSec = anyInt(intent, -1, "ROUTE_REMAIN_TIME_AUTO",
                        "ROUTE_REMAIN_TIME", "ROUTE_REMAIN_TIME_SEC");
                eta = etaSec > 0 ? "预计" + formatArrival(etaSec) + "到达" : old.eta;
            } else {
                eta = old.eta;
            }
        }
        int curSpeed = hasAny(intent, "CUR_SPEED", "CUR_SPEED_VALUE")
                ? intOr(intent, old.curSpeed, "CUR_SPEED", "CUR_SPEED_VALUE") : old.curSpeed;
        int limit = hasAny(intent, "LIMITED_SPEED", "LIMIT_SPEED")
                ? intOr(intent, old.limitSpeed, "LIMITED_SPEED", "LIMIT_SPEED") : old.limitSpeed;
        int lights = old.lights;
        int greenSec = old.greenSec, redSec = old.redSec;
        int lightStatus = old.lightStatus, lightSec = old.lightSec;
        long lightAt = old.lightAt;
        // m84：10001 分片把「还有 N 个红绿灯」放在**顶层 extra**，旧实现
        // 只在 EXTRA_TMC_SEGMENT 的 JSON 里找，真车上永远拿不到。
        if (hasAny(intent, "routeRemainTrafficLightNum")) {
            int n = anyInt(intent, lights, "routeRemainTrafficLightNum");
            if (n >= 0) lights = n;
        }
        String tmc = intent.getStringExtra("EXTRA_TMC_SEGMENT");
        if (tmc != null && tmc.length() > 0) {
            try {
                JSONObject json = new JSONObject(tmc.trim());
                lights = json.optInt("routeRemainTrafficLightNum", lights);
                // m71：红绿灯倒计时（出灯数据源）
                greenSec = json.optInt("greenLightLastSecond", greenSec);
                redSec = json.optInt("redLightCountDownSeconds", redSec);
                if (json.has("trafficLightStatus")) {
                    lightStatus = normalizeLightStatus(
                            json.optInt("trafficLightStatus", 0));
                }
            } catch (Throwable notObject) {
                try {
                    JSONArray arr = new JSONArray(tmc.trim());
                    lights = arr.length();
                } catch (Throwable ignored) {
                }
            }
        } else if (hasAny(intent, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM")) {
            lights = intOr(intent, old.lights, "ROUTE_REMAIN_TRAFFIC_LIGHT_NUM",
                    "REMAIN_TRAFFIC_LIGHT_NUM", "TRAFFIC_LIGHT_NUM");
        }
        // m84：60073 红绿灯分片是**顶层 extra**，而且每条都要读。m71 旧代码
        // 只在 redSec<0 时读一次，第一次拿到 30 之后所有 30→29→28 的后续
        // 分片全被吞掉 —— 这就是用户说的「红绿灯不会计数」的直接代码根因。
        if (hasAny(intent, "trafficLightStatus", "TRAFFIC_LIGHT_STATUS")) {
            lightStatus = normalizeLightStatus(anyInt(intent, lightStatus,
                    "trafficLightStatus", "TRAFFIC_LIGHT_STATUS"));
        }
        /*
         * m652（用户「负一屏不读取巡航红绿灯」）：真车巡航多方向灯走定制高德的
         * lightsData / CameraLightInfo{...} 新字段（见逆向分析报告 §4.2），不是 m84 老字段。
         * 顶层 extra 可能是 String（正则/JSON）或 Bundle/数组；这里先接最常见的文本形态，
         * 解析出的 status/countdown 喂进与老协议完全相同的口径（normalizeLightStatus +
         * lightSec），因此下游读秒/黄灯黏住/重绘逻辑一行不用改。
         */
        boolean cameraPayload = false;
        cn.aomcarfiled.data.CameraLightPolicy.Light cam =
                new cn.aomcarfiled.data.CameraLightPolicy.Light();
        // 兼容 String / Bundle / 数组 / JSON：一律取 Object 再 toString()
        // （与 companion 的 safeExtra → String.valueOf 同口径），parseText 对
        // CameraLightInfo{} 正则与 JSON 键值都能扫。
        String camText = "";
        android.os.Bundle extras = intent.getExtras();
        if (extras != null) {
            String[] camKeys = {"lightsData", "LIGHTS_DATA", "CameraLightInfo",
                    "cameraLightInfo", "cameraLightInfoWrapper", "cameraLightInfos",
                    "cameraLights", "lightInfos", "trafficLights", "TRAFFIC_LIGHTS"};
            for (String ck : camKeys) {
                Object cv = extras.get(ck);
                if (cv != null) {
                    camText = String.valueOf(cv);
                    if (camText.length() > 0) break;
                }
            }
        }
        /*
         * m662：高德车机 9.1 小熊猫增强版在巡航浮窗刷新灯组时发
         * com.littlepanda.action.AMAP_CRUISE_TRAFFIC_LIGHT（KEY_TYPE=60073），
         * lightsData 为 JSON 数组；一条广播可带左/直/右多盏灯。标准 10001 只带
         * 电子狗/单灯字段，读不到巡航多方向灯，所以这里单独接这一支。
         */
        // m665：格律协议把灯组放在 lights 键（不是 lightsData），单独取一次。
        if (ACTION_ZX_CRUISE_LIGHTS.equals(intent.getAction()) && extras != null) {
            Object lv = extras.get("lights");
            if (lv != null) camText = String.valueOf(lv);
        }
        boolean customLightAction = ACTION_CRUISE_LIGHTS.equals(intent.getAction())
                || ACTION_ZX_CRUISE_LIGHTS.equals(intent.getAction());
        CameraLightPolicy.DirLights dirLights = null;
        boolean clearDirLights = false;
        if (customLightAction) {
            boolean clear = extras != null && (extras.getBoolean("clearLights", false)
                    || extras.getBoolean("EXTRA_CLEAR_LIGHTS", false));
            if (!clear && camText.length() > 0) {
                dirLights = new CameraLightPolicy.DirLights();
                if (CameraLightPolicy.parseLightsArray(camText, dirLights)) {
                    cameraPayload = true;
                    for (int di = 0; di < 3; di++) {
                        CameraLightPolicy.Light dl = dirLights.slots[di];
                        if (dl.status >= 0 || dl.seconds >= 0) {
                            cam.dir = di;
                            cam.status = dl.status;
                            cam.seconds = dl.seconds;
                            break;
                        }
                    }
                    if (cam.status >= 0) {
                        lightStatus = normalizeLightStatus(
                                CameraLightPolicy.normalizeCameraStatus(cam.status));
                    }
                    if (cam.seconds >= 0) {
                        lightSec = cam.seconds;
                        redSec = cam.seconds;
                    }
                }
            } else {
                clearDirLights = true;
            }
        } else if (camText.length() > 0) {
            // m665：标准/内部广播若带多灯文本（cameraLightInfoWrapper 里多个
            // CameraLightInfo{}，或 JSON 数组），也按三方向解析；单灯文本仍走
            // 原 parseText 路径，保持旧版兼容。
            int first = camText.indexOf("CameraLightInfo{");
            boolean multiText = camText.trim().startsWith("[")
                    || (first >= 0 && camText.indexOf("CameraLightInfo{", first + 1) >= 0);
            if (multiText) {
                CameraLightPolicy.DirLights parsed = new CameraLightPolicy.DirLights();
                if (CameraLightPolicy.parseLightsArray(camText, parsed)) {
                    dirLights = parsed;
                    cameraPayload = true;
                    for (int di = 0; di < 3; di++) {
                        CameraLightPolicy.Light dl = parsed.slots[di];
                        if (dl.status >= 0 || dl.seconds >= 0) {
                            cam.dir = di;
                            cam.status = dl.status;
                            cam.seconds = dl.seconds;
                            break;
                        }
                    }
                    if (cam.status >= 0) {
                        lightStatus = normalizeLightStatus(
                                CameraLightPolicy.normalizeCameraStatus(cam.status));
                    }
                    if (cam.seconds >= 0) {
                        lightSec = cam.seconds;
                        redSec = cam.seconds;
                    }
                }
            }
            if (!cameraPayload && CameraLightPolicy.parseText(camText, cam)) {
                cameraPayload = true;
                if (cam.status > 0) {
                    lightStatus = normalizeLightStatus(cam.status);
                }
                if (cam.seconds >= 0) {
                    lightSec = cam.seconds;
                    redSec = cam.seconds;   // 红绿共用读秒初值，与 m84 一致
                }
            }
        }
        boolean hasRed = hasAny(intent, "redLightCountDownSeconds",
                "RED_LIGHT_COUNTDOWN_SECONDS");
        boolean hasGreen = hasAny(intent, "greenLightLastSecond",
                "GREEN_LIGHT_LAST_SECOND");
        // -2 = 本条没带这个键，-1 = 带了但明确无读秒。
        int redVal = hasRed ? anyInt(intent, -1, "redLightCountDownSeconds",
                "RED_LIGHT_COUNTDOWN_SECONDS") : -2;
        int greenVal = hasGreen ? anyInt(intent, -1, "greenLightLastSecond",
                "GREEN_LIGHT_LAST_SECOND") : -2;
        if (redVal >= 0) redSec = redVal;
        if (greenVal >= 0) greenSec = greenVal;
        if (redVal >= 0) {
            lightSec = redVal;      // 格律桌面：红绿灯共用这一个倒计时字段
        } else if (greenVal >= 0) {
            lightSec = greenVal;
        } else if (hasRed || hasGreen) {
            // m108：明确下发「无读秒」时只清读秒基准，黄灯态必须留住。
            // 实机复现：黄灯 + redLightCountDownSeconds=-1 会把 lightStatus 清 0，
            // 桌面直接回落中性限速环，整段黄灯丢失。红/绿/无灯沿用 m84 口径清 0。
            lightSec = -1;
            lightStatus = NavLightPolicy.statusOnNoCountdown(lightStatus);
        } else if (!cameraPayload && NavLightPolicy.dropStaleCountdown(
                lightStatus, old.lightStatus, false)) {
            // m108：灯态变了而本条没带自己的读秒，不许沿用上一盏灯的初值
            //（绿 30 → 黄却不带读秒时会显示 28 这种假数字）。黄灯改由保底窗口
            // 维持黄盘，圈内留空，不造假值。
            // m652：新字段 CameraLightInfo 已在上面带入自己的 countDown，
            // 这里不能再用「老协议没带读秒」的规则把它清掉。
            lightSec = -1;
        }
        // 兼容不下发灯态的旧版高德：只读秒字段时按字段名判红 / 绿。
        if (lightStatus <= 0 && lightSec >= 0) {
            if (redSec > 0) lightStatus = 1;
            else if (greenSec > 0) lightStatus = 3;
        }
        /*
         * m100（用户：「更加激进的同步高德红绿灯信息」）——两处收紧：
         *
         * ① 计时基准：m84 是「灯态或初值变了才重置」，同值心跳不重置，读秒
         *    交给本地时钟走。高德实测 1 条/秒且逐秒递减，但网络/分片抖动
         *    会让某条迟到几十毫秒，本地取整就会先把 30 走成 29，等真值 29
         *    到了又停住 —— 观感「慢半拍」。现在只要这条分片带了灯态/读秒
         *    载荷就续基准（同值 = 高德此刻仍在报这个数），读数以广播为准。
         * ② 重绘：带灯态的广播一条都不省（见方法末尾 notifyUi 条件）。
         */
        boolean lightPayload = cameraPayload || hasRed || hasGreen
                || hasAny(intent, "trafficLightStatus", "TRAFFIC_LIGHT_STATUS");
        boolean lightChanged = lightStatus != old.lightStatus || lightSec != old.lightSec;
        /*
         * m116：黄灯「黏住」的判据。高德多数版本黄灯不带读秒（lightSec=-1），
         * 原来这个组合被续约分支的门槛 `lightSec >= 0` 挡在外面 —— 高德每秒
         * 仍在报黄，本地 lightAt 却停在第一条上，YELLOW_HOLD_MS 一到就回落
         * 中性限速环。黄灯没有数字可钉，不存在 m100「数据卡住数字定格」的
         * 风险，所以单独给配额。
         */
        boolean yellowSticky = NavLightPolicy.isYellow(lightStatus) && lightSec < 0;
        long now = SystemClock.elapsedRealtime();
        if (customLightAction) {
            if (!clearDirLights && dirLights != null && dirLights.any) {
                for (int i = 0; i < 3; i++) {
                    CameraLightPolicy.Light dl = dirLights.slots[i];
                    if (dl.status >= 0 || dl.seconds >= 0) {
                        sDirStatus[i] = dl.status >= 0
                                ? normalizeLightStatus(
                                        CameraLightPolicy.normalizeCameraStatus(dl.status))
                                : 0;
                        sDirSec[i] = dl.seconds;
                    } else {
                        sDirStatus[i] = 0;
                        sDirSec[i] = -1;
                    }
                    sDirAt[i] = now;
                }
            } else {
                for (int i = 0; i < 3; i++) {
                    sDirStatus[i] = 0;
                    sDirSec[i] = -1;
                    sDirAt[i] = now;
                }
            }
        }
        int lightHits = old.lightHits;
        if (lightChanged) {
            lightHits = 1;                       // 新灯态 / 新初值 = 新一轮
            lightAt = now;
        } else if (lightPayload && (lightSec >= 0 || yellowSticky)) {
            // 同值心跳：也算「高德此刻仍在报这个数」，续基准；但同一对
            // (灯态, 秒数) 最多续 LIGHT_MAX_SAME 条，防止数据卡住时数字定格。
            // 已经过期又被同值广播叫醒的，按新一轮算（否则永远回不来）。
            // m116：黄灯无读秒走 YELLOW_MAX_SAME 配额 —— 黄灯没有数字可定格，
            // 让它跟着高德的心跳一直黏到改灯态那一帧。
            boolean expired = countdownAt(old.lightStatus, old.lightSec,
                    now - old.lightAt) < 0;
            int quota = yellowSticky ? NavLightPolicy.YELLOW_MAX_SAME : LIGHT_MAX_SAME;
            lightHits = yellowSticky ? Math.min(lightHits + 1, quota + 1)
                    : (expired ? 1 : lightHits + 1);
            if (lightHits <= quota) lightAt = now;
        }
        // m87：旧状态是否已过期（卡片此刻显示的是表盘）。导航心跳内容常常一字
        // 不变，若只靠 sameContent 判定就永远不会通知重绘 —— 过期后重新进入导航
        // 会停在表盘上不出卡。所以「从过期态重新拿到导航载荷」也必须通知一次。
        /*
         * m677：车道分片 EXTRA_DRIVE_WAY 解析（m354 曾按用户要求删除，
         * 本批按「负一屏导航卡片增加车道引导」新需求恢复）。独立分片，
         * 只在带载荷时重解析，其余心跳沿用上一份。
         */
        int[] laneBefore = sLaneIcons;
        applyLane(intent);
        boolean laneChanged = sLaneIcons != laneBefore;
        boolean wasExpired = now - old.at >= FRESH_MS;
        // m79：只有真正带导航内容的分片才刷新活跃时间。高德后台持续发
        // GPS 定位 / 状态类同 action 广播（KEY_TYPE 10019、12205 等；
        // 60073 是 m84 实证的红绿灯分片，已纳入 hasNavPayload），
        // 旧实现每条都刷新 at，导航结束后卡片仍被吊住显示占位文字，
        // 观感就是「没拿到导航参数」。无关分片仍可合并字段，但不续命。
        boolean navPayload = hasNavPayload(intent);
        long at = navPayload ? now : old.at;
        sState = new NavState(at, icon, turn,
                seg, next, cur, route, eta, curSpeed, limit, lights, greenSec, redSec,
                lightStatus, lightSec, lightAt, lightHits);
        boolean contentChanged = !sState.sameContent(old);
        // m774：仅在导航内容变化、过期重激活或每 15s 心跳打一次日志，减少双核车机 1Hz 字符串拼接与 IO 开销。
        if (contentChanged || (navPayload && wasExpired) || now - sLastNavLogAt >= 15_000L) {
            sLastNavLogAt = now;
            android.util.Log.i("leghome.NavCard",
                    "type=" + intent.getIntExtra("KEY_TYPE", -1)
                            + " seg=" + seg + " route=" + route
                            + " next=" + next + " cur=" + cur
                            + " eta=" + eta + " spd=" + curSpeed + "/" + limit
                            + " lights=" + lights + " turn=" + turn
                            + " light=" + lightStatus + "/" + lightSec
                            + " cd=" + NavLightPolicy.countdownAt(lightStatus, lightSec, 0L)
                            + " icon=" + (icon != null));
        }
        // m79：无关分片既不续 at，也不重置过期 ping；否则后台持续发 GPS /
        // 状态广播时 ping 被无限后推，导航结束后卡片一直挂着不恢复时钟。
        if (navPayload) {
            MAIN.removeCallbacks(EXPIRE_PING);
            MAIN.postDelayed(EXPIRE_PING, FRESH_MS + 250);
        }
        if (contentChanged || (navPayload && wasExpired)
                || customLightAction || laneChanged
                || (lightPayload && (lightSec >= 0 || yellowSticky))) {
            // m63：心跳同值广播不重绘；m87：过期后重新导航必重绘；
            // m100：带灯态的广播每条都重绘，读数永远跟着最新一条广播走。
            notifyUi();
        }
        // m221：原 m106 的 2s 主动重取（ensureRefresh）已移除，学格律纯被动；
        // 读秒由 ClockWidget 本地时钟自刷新 + 高德 1Hz 广播驱动，无需请求。
    }

    /** m79：判断本条广播是否带导航内容，决定是否给 active() 续命。 */
    /**
     * m79：判断本条广播是否带导航内容，决定是否给 active() 续命。
     * <p>m239（用户：「导航卡片只在高德导航时显示」）：**车速、限速、红绿灯数
     * 都不再算导航内容**。高德在未开导航的巡航态同样 1Hz 推这几项，旧实现靠它们
     * 续命，桌面就一直挂着导航卡。现在只认路线类字段（距离/路名/ETA/转向）。
     *
     * <p>m354：车道是导航专属分片，但用户要求删除车道提示一行及其素材，
     * EXTRA_DRIVE_WAY / drive_way_info_json 不再续命 —— 否则一条只带车道的广播
     * （巡航态也可能推）会把已结束的导航卡重新吊住。
     */
    private static boolean hasNavPayload(Intent intent) {
        /*
         * m419：CUR_ROAD_NAME / CUR_ROAD 从续命载荷里剔除。
         *
         * 为什么必须一起改：hasNavPayload 决定「这条广播要不要给 s.at 续命」，
         * 而 active() 的第一道闸就是 s.at 的新鲜度。只改 hasRouteContent 不改
         * 这里，巡航广播仍会把 at 续上，12s 窗口永不失效 —— 内容判据再严也被
         * 「时间一直在刷新」衬托成"刚刚有导航"，卡片照样挂着。
         *
         * 路名仍会被解析进 NavState 供绘制使用（导航中显示当前路名有用），
         * 只是不再作为"导航正在发生"的证据。
         */
        return hasAny(intent, "ICON", "NEW_ICON",
                "SEG_REMAIN_DIS", "SEG_REMAIN_DIS_AUTO", "SEG_REMAIN_DIS_METER",
                "SEG_REMAIN_DIS_M", "ROUTE_REMAIN_DIS", "ROUTE_REMAIN_DIS_AUTO",
                "ROUTE_REMAIN_DIS_METER", "ROUTE_REMAIN_DIS_M",
                "NEXT_ROAD_NAME", "NEXT_ROAD",
                "ETA_TEXT", "ROUTE_REMAIN_TIME_AUTO", "ROUTE_REMAIN_TIME",
                "ROUTE_REMAIN_TIME_SEC");
    }

    /** m84：格律桌面 Wb.a(II)V 的原始 trafficLightStatus 归一化：
     *  1 = 红、4 = 绿、其它正数 = 黄 / 过渡、<=0 = 无灯。 */
    private static int normalizeLightStatus(int raw) {
        if (raw <= 0) return 0;
        if (raw == 1) return 1;
        if (raw == 4) return 3;
        return 2;
    }

    /** m63：键组里任一键存在即真（区分「没带」与「带了空值」）。 */
    private static boolean hasAny(Intent intent, String... keys) {
        for (String key : keys) {
            if (intent.hasExtra(key)) return true;
        }
        return false;
    }

    /** m63：按字段合并取值——键组里任一键带上数据就用它，全缺沿用 fallback。 */
    private static String textOr(Intent intent, String fallback, String... keys) {
        for (String key : keys) {
            if (!intent.hasExtra(key)) continue;
            String v = intent.getStringExtra(key);
            if (v != null && v.length() > 0) return v;
            int m = intent.getIntExtra(key, -1);
            if (m > 0) return formatDistance(m);
        }
        return fallback;
    }

    private static int intOr(Intent intent, int fallback, String... keys) {
        for (String key : keys) {
            if (!intent.hasExtra(key)) continue;
            int v = intent.getIntExtra(key, Integer.MIN_VALUE);
            if (v != Integer.MIN_VALUE) return v;
            String sv = intent.getStringExtra(key);
            if (sv != null && sv.length() > 0) {
                try {
                    return Integer.parseInt(sv.trim());
                } catch (Throwable ignored) {
                }
            }
        }
        return fallback;
    }

    /** m62：米 → 「16米 / 1.5公里」（1km 以下取整米，以上一位小数公里）。 */
    private static String formatDistance(int meters) {
        if (meters >= 1000) {
            return (Math.round(meters / 100f) / 10f) + "公里";
        }
        return meters + "米";
    }

    /** m87：剩余秒数 → 真正的「预计到达时刻」。
     *
     *  ROUTE_REMAIN_TIME_AUTO 给的是**剩余时长**（秒），不是钟点。旧实现
     *  直接把它当钟点拼成「预计16:00到达」—— 剩余 16 分钟会被读成下午
     *  四点。m87 起改成「当前时刻 + 剩余时长」，取整到分。
     *  静态 Calendar 复用，广播回调里不分配对象。 */
    private static String formatArrival(int remainSec) {
        sEtaCal.setTimeInMillis(System.currentTimeMillis() + remainSec * 1000L);
        int hh = sEtaCal.get(java.util.Calendar.HOUR_OF_DAY);
        int mm = sEtaCal.get(java.util.Calendar.MINUTE);
        return (hh < 10 ? "0" : "") + hh + ":" + (mm < 10 ? "0" : "") + mm;
    }

    private static final java.util.Calendar sEtaCal = java.util.Calendar.getInstance();

    /** m363：整型键多形态——委托纯函数策略，规则可离线断言。 */
    private static int anyInt(Intent intent, int fallback, String... keys) {
        return NavBundlePolicy.gInt(intentSource(intent), fallback, keys);
    }

    /** 把 Intent 包成 NavBundlePolicy.Source；只在此处碰 android.jar。 */
    static NavBundlePolicy.Source intentSource(final Intent intent) {
        return new NavBundlePolicy.Source() {
            @Override public Object get(String key) {
                try { android.os.Bundle b = intent.getExtras(); return b == null ? null : b.get(key); } catch (Throwable t) { return null; }
            }
        };
    }
}
