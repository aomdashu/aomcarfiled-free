package com.yftech.carmanager;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;

/**
 * 原车大灯接口只读探针（m347）。
 *
 * <h3>为什么要单独一层探测</h3>
 * 用户要的是「原车大灯接口」，而 {@link CarControl#getFrontLightEnabled()} 就是本车机上
 * **唯一**能直接读到大灯真实开关状态的接口（从原车 VehicleCenter.odex 反编译还原，
 * 用户 2026-11-30 已授权搬 smali）。静态分析已经确认三件事：
 * <ol>
 *   <li>{@code /system/lib/libcarservice2-jni.so} 在车上（1.87 MB，root:root 644 可读）</li>
 *   <li>so 的导出符号里有 {@code Java_com_yftech_carmanager_CarControlJNI_getFrontLightEnabled}</li>
 *   <li>{@code yfcarinfo} / {@code yfcarsetup} / {@code yfcarcontrol} 三个系统服务都在跑</li>
 * </ol>
 * 但还剩一件**静态分析看不出来**的事：so 能不能被普通三方应用 {@code dlopen} 加载 ——
 * 它可能在 {@code JNI_OnLoad} 里校验调用者 uid / 包名。这一条只能上车实测。
 *
 * <h3>为什么结果要写文件</h3>
 * 车机的 logcat 环形缓冲很小，而自检一轮要打 360+ 行。实测两次都是「刚看到探测开头，
 * 结论就被冲掉了」。写 {@code /sdcard/light_probe.txt} 才不会丢证据 —— 这个文件
 * 用 adb 直接拉，不依赖日志。
 *
 * <h3>为什么只读</h3>
 * 只调 {@code init()} 与几个 getter。所有 {@code set*} 一概不碰：
 * 那是真的会去动车上灯光/车窗/尾门的，探测阶段绝不允许有副作用。
 */
public final class LightProbe {

    private static final String TAG = "YfLightProbe";

    /**
     * 结论落盘文件名（在应用私有 files 目录下）。
     *
     * <p>为什么不用 {@code /sdcard}：Android 6.0 上写外部存储要
     * {@code WRITE_EXTERNAL_STORAGE} 运行时授权，桌面进程拿不到，
     * 真车实测报 {@code EACCES (Permission denied)}。私有目录零权限。
     */
    public static final String FILE_NAME = "light_probe.txt";

    private static volatile String sLast = "未探测";

    private LightProbe() { }

    /** 最近一次探测结论（设置页/自检页直接显示这一行）。 */
    public static String last() { return sLast; }

    /**
     * 结论落盘的实际路径（自检断言要查它）。
     *
     * <p>为什么不用 {@code /sdcard}：Android 6.0 上写外部存储要
     * {@code WRITE_EXTERNAL_STORAGE} 运行时授权，桌面进程没有该权限，
     * 实测报 {@code EACCES (Permission denied)}。应用私有目录无需任何权限。
     * 读法：{@code adb exec-out run-as cn.aomcarfiled cat <path>}。
     */
    public static String outPath() {
        try {
            java.io.File dir = sAppDir;
            if (dir == null) return "/data/data/cn.aomcarfiled/files/" + FILE_NAME;
            return new File(dir, FILE_NAME).getAbsolutePath();
        } catch (Throwable t) {
            return "/data/data/cn.aomcarfiled/files/" + FILE_NAME;
        }
    }

    private static volatile java.io.File sAppDir;

    /** 读 Settings.System 做对照用；没有 Context 时为 null。 */
    private static volatile android.content.Context sApp;    /**
     * 跑一遍完整只读探测，返回人类可读的结论，并写入 {@link #FILE_NAME}。
     *
     * <p>全程 try/catch：native 层抛 {@code UnsatisfiedLinkError} 时捕获成文字结论，
     * 不让它带崩桌面进程。
     */
    public static String run() {
        return run(null);
    }

    /**
     * @param ctx 提供时用 {@code ctx.getFilesDir()} 落盘（推荐）；
     *            为 null 时退回写死路径，仅作没有 Context 时的兜底。
     */
    public static String run(android.content.Context ctx) {
        if (ctx != null && sAppDir == null) {
            try {
                sApp = ctx.getApplicationContext();
                sAppDir = sApp.getFilesDir();
            } catch (Throwable ignored) { }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("=== 原车大灯接口探测 ").append(now()).append(" ===\n");

        // 第 1 关：so 加载
        boolean loaded = CarControl.available();
        sb.append("① so 加载: ").append(loaded ? "成功" : "失败");
        if (!loaded) {
            sb.append("\n   原因: ").append(CarControl.loadError());
            sb.append("\n   结论: 走不通。保持 m306 屏幕亮度方案，并把本条写进文档。\n");
            return finish(sb);
        }
        sb.append("\n");

        // 第 2 关：符号绑定 + 初始化。
        // getInstance() 的构造器里会调 init()，所以这一步既验符号也验服务就绪。
        CarControl cc = null;
        try {
            cc = CarControl.getInstance();
            sb.append("② 单例/init: 成功（构造器内已调 init）\n");
        } catch (Throwable t) {
            sb.append("② 单例/init: 异常 ").append(brief(t)).append("\n");
            sb.append("   结论: so 加载了但符号没绑上，多为包名/类名不匹配。\n");
            sb.append("   注意: so 写死了 Java_com_yftech_carmanager_CarControlJNI_*，\n");
            sb.append("   类必须是 com.yftech.carmanager.CarControlJNI。\n");
            return finish(sb);
        }

        // 第 3 关：真实读数。全部只读 getter，无副作用。
        sb.append("③ 真实读数:\n");
        appendRead(sb, "前大灯 getFrontLightEnabled", new BoolRead() {
            public boolean read(CarControl c) { return c.getFrontLightEnabled(); }
        }, cc);
        appendRead(sb, "日行灯 getDaytimeRunningLightEnabled", new BoolRead() {
            public boolean read(CarControl c) { return c.getDaytimeRunningLightEnabled(); }
        }, cc);
        appendInt(sb, "近光灯延时 getLowBeamDelay", new IntRead() {
            public int read(CarControl c) { return c.getLowBeamDelay(); }
        }, cc);
        appendInt(sb, "氛围灯类型 getAtmosphereLampType", new IntRead() {
            public int read(CarControl c) { return c.getAtmosphereLampType(); }
        }, cc);
        appendRead(sb, "顶灯 getTopLightEnabled", new BoolRead() {
            public boolean read(CarControl c) { return c.getTopLightEnabled(); }
        }, cc);

        sb.append("\n④ 判定: 上面「前大灯」若给出了 true/false（不是异常），");
        sb.append("这条接口就可以作为昼夜主判据。\n");

        // 第 4 关：车控原生亮度（m347 新增）。
        // 实测 getFrontLightEnabled() 在灯确实亮着时仍返回 false —— 它读的是配置项。
        // 而 CarSetup.getBrightness() 是车控自己用亮度表示的那个值：m306 实测
        // 「开灯 175→50」正是同一个物理动作，所以它比读 Settings.System 更直接。
        sb.append("\n⑤ 车控原生亮度 CarSetup.getBrightness():\n");
        try {
            if (!CarSetup.available()) {
                sb.append("   so 加载失败: ").append(CarSetup.loadError()).append("\n");
            } else {
                CarSetup cs = CarSetup.getInstance();
                sb.append("   getBrightness = ").append(cs.getBrightness()).append("\n");
                sb.append("   getDisplayMode = ").append(cs.getDisplayMode()).append("\n");
                sb.append("   getDisplayAutoEnable = ").append(cs.getDisplayAutoEnable()).append("\n");
                // 同时给出 settings 口径做对照，两者应同步（m306 实测 175↔50）
                int sys = -1;
                try {
                    if (sApp != null) {
                        sys = android.provider.Settings.System.getInt(
                                sApp.getContentResolver(),
                                android.provider.Settings.System.SCREEN_BRIGHTNESS, -1);
                    }
                } catch (Throwable ignored) { }
                sb.append("   对照 Settings.SCREEN_BRIGHTNESS = ").append(sys).append("\n");
                sb.append("   → 若两者数值同量级/同步变化，车控亮度即可作大灯判据\n");

                /*
                 * m367 真车补测：注册监听能否让服务端开始给我们推数据。
                 *
                 * 上一轮实测 getBrightness 恒 0，而服务端 notifyData 的 cpid 表里
                 * 只有原车 vehiclecenter(1347)。剩下的可能是「要先 registListener
                 * 才纳入分发」，所以这里再试一手。43 个回调已在
                 * CarSetupProbe 里逐个实现（少一个会 SIGABRT）。
                 */
                sb.append("\n   [补测] 注册监听后是否开始推送:\n");
                try {
                    sb.append("   ").append(CarSetupProbe.registerAndRead()).append("\n");
                } catch (Throwable t) {
                    sb.append("   注册探针异常: ").append(brief(t)).append("\n");
                }
            }
        } catch (Throwable t) {
            sb.append("   异常: ").append(brief(t)).append("\n");
        }

        /*
         * 第 5 关：事件监听（FrontLightEnabledChange）。
         *
         * 这里**绝不能 Thread.sleep 等回调**：本方法由 SelfCheckActivity 在
         * onCreate 的主线程里同步调用，睡 12 秒就是一次现成的 ANR
         * （实测自检卡住不推进就是这类阻塞导致的）。
         * 所以只注册、不等待：回调一旦到来由 sLastEvent 异步记录，
         * 下次进自检时能看到上一条。
         */
        sb.append("\n⑥ 事件监听（FrontLightEnabledChange=0x20）:\n");
        try {
            CarControlListenerProbe listener = new CarControlListenerProbe();
            cc.requestListener(listener, CarControl.Event_FrontLightEnabledChange);
            sListener = listener;
            sb.append("   requestListener 已注册（不阻塞等待，避免 ANR）\n");
            String prev = sLastEvent;
            sb.append("   上次收到的回调: ").append(prev.length() == 0 ? "（无）" : prev).append("\n");
            sb.append("   注册期间 getFrontLightEnabled = ").append(cc.getFrontLightEnabled()).append("\n");
        } catch (Throwable t) {
            sb.append("   监听异常: ").append(brief(t)).append("\n");
        }
        return finish(sb);
    }

    /** 保留监听器引用，避免被 GC；回调写入 {@link #sLastEvent}。 */
    private static volatile CarControlListenerProbe sListener;

    /** 最近一次收到的车控回调（跨探测保留，便于下次查看）。 */
    private static volatile String sLastEvent = "";

    /**
     * 监听器实现 27 个回调，但只有大灯那条记日志。
     *
     * <p>必须实现全部 27 个：so 在 init 时会对整张表 GetMethodID，
     * 少一个就 abort（见 CarControl.CarControlListener 的注释）。
     */
    public static final class CarControlListenerProbe implements CarControl.CarControlListener {
        final StringBuilder events = new StringBuilder();

        private void note(String name, Object v) {
            events.append(name).append("=").append(v).append(" ; ");
            sLastEvent = name + "=" + v + " @" + now();
            android.util.Log.i(TAG, "callback " + name + "=" + v);
        }

        public void onAtmosphereLampEnabledChange(int a0, boolean a1) { note("AtmosphereLampEnabled", a0 + "," + a1); }
        public void onAtmosphereLampTypeChange(int a0) { note("AtmosphereLampType", a0); }
        public void onBackDoorStateChange(int a0, int a1) { note("BackDoorState", a0 + "," + a1); }
        public void onCarWindowChange(int a0, int a1) { note("CarWindow", a0 + "," + a1); }
        public void onCarWindowParkingState(boolean a0) { note("CarWindowParking", a0); }
        public void onChargeInfoChange(int a0, int a1) { note("ChargeInfo", a0 + "," + a1); }
        public void onChargeParamChange(int a0, int a1) { note("ChargeParam", a0 + "," + a1); }
        public void onChargePortEnabledChange(int a0, boolean a1) { note("ChargePortEnabled", a0 + "," + a1); }
        public void onDaytimeRunningLightChange(boolean a0) { note("DaytimeRunningLight", a0); }
        public void onFCMandTSRDataChange(int a0, int a1) { note("FCMandTSRData", a0 + "," + a1); }
        public void onFrontLightEnabledChange(boolean a0) { note("FrontLightEnabled", a0); }
        public void onInputKeyDataChange(int a0, int a1) { note("InputKeyData", a0 + "," + a1); }
        public void onLogoLampStateChange(boolean a0) { note("LogoLampState", a0); }
        public void onLowBeamDelayChange(int a0) { note("LowBeamDelay", a0); }
        public void onMaintainModeChange(int a0, boolean a1) { note("MaintainMode", a0 + "," + a1); }
        public void onOilFillerEnabledChange(boolean a0) { note("OilFillerEnabled", a0); }
        public void onOutBackMirrorChange(int a0, int a1) { note("OutBackMirror", a0 + "," + a1); }
        public void onOutSpeakersValueChange(int a0, int a1) { note("OutSpeakersValue", a0 + "," + a1); }
        public void onPowerHandleStateChange(boolean a0) { note("PowerHandleState", a0); }
        public void onSeekLampTypeChange(int a0) { note("SeekLampType", a0); }
        public void onSunRoofActionChange(int a0) { note("SunRoofAction", a0); }
        public void onSunRoofAutoCloseEnable(boolean a0) { note("SunRoofAutoCloseEnable", a0); }
        public void onSunRoofStateChange(int a0) { note("SunRoofState", a0); }
        public void onSunShadeChange(int a0) { note("SunShade", a0); }
        public void onTopLightEnabledChange(boolean a0) { note("TopLightEnabled", a0); }
        public void onTractionModeChange(boolean a0) { note("TractionMode", a0); }
        public void onTurnAssLampEnabledChange(boolean a0) { note("TurnAssLampEnabled", a0); }
    }

    private interface BoolRead { boolean read(CarControl c); }

    private interface IntRead { int read(CarControl c); }

    private static void appendRead(StringBuilder sb, String label, BoolRead r, CarControl cc) {
        sb.append("   ").append(label).append(" = ");
        try {
            sb.append(r.read(cc));
        } catch (Throwable t) {
            sb.append("异常 ").append(brief(t));
        }
        sb.append("\n");
    }

    private static void appendInt(StringBuilder sb, String label, IntRead r, CarControl cc) {
        sb.append("   ").append(label).append(" = ");
        try {
            sb.append(r.read(cc));
        } catch (Throwable t) {
            sb.append("异常 ").append(brief(t));
        }
        sb.append("\n");
    }

    /** 异常信息压成一行，避免把整个堆栈写进结论。 */
    private static String brief(Throwable t) {
        String s = t.getClass().getSimpleName() + ": " + t.getMessage();
        if (s.length() > 120) s = s.substring(0, 120) + "…";
        return s.replace('\n', ' ');
    }

    private static String now() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(new java.util.Date());
    }

    /** 落盘 + 记日志 + 返回结论。落盘失败不影响返回值（看 logcat 也能拿到）。 */
    private static String finish(StringBuilder sb) {
        String out = sb.toString();
        sLast = out;
        Log.i(TAG, out);
        String path = outPath();
        try {
            File f = new File(path);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fos = new FileOutputStream(f, false);
            OutputStreamWriter w = new OutputStreamWriter(fos, "UTF-8");
            w.write(out);
            w.close();
            Log.i(TAG, "已写入 " + path);
        } catch (Throwable t) {
            Log.w(TAG, "写 " + path + " 失败: " + t);
        }
        return out;
    }
}
