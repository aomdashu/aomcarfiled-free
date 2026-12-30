package com.yftech.carmanager;

/**
 * m367 真车排查：验证「注册监听后服务端会不会把亮度推给我们」。
 *
 * <h3>为什么要单独试这一手</h3>
 * 真车实测（2026-12-02，IHU01）确认 {@code CarSetup.getBrightness()} 恒为 0，
 * 而系统 {@code SCREEN_BRIGHTNESS} 是 175。日志给出的线索是：
 * <pre>
 * CarSetupService(native): notifyData,type:80,arg1:1,arg2:0 (cpid=1347)
 * CarSetupService(native): notifyData,type:40000,... (cpid=1311) no listen
 * </pre>
 * 即服务端按 cpid 分发，而分发列表里只有原车 {@code com.yftech.vehiclecenter}（1347）。
 * 我们的进程从未出现，所以 native 侧缓存永远是初始值 0。
 *
 * <p>还剩一种可能没排除：**服务端可能要求先 registListener 才纳入分发**。
 * 现有代码只调了 {@code init()}，没调过 {@code requestListener}。本类就为验证这一条。
 *
 * <h3>为什么必须实现全部 43 个回调</h3>
 * so 在 init/注册时对整张回调表逐个 {@code GetMethodID}，少一个就抛
 * {@code NoSuchMethodError}，ART 在 JNI 边界不允许 pending exception → SIGABRT
 * 整个进程（CarControl 在 m347 已实际踩过，m367 release 包又因 keep 缺失复发过一次）。
 * 所以这里 43 个一个不省，全部照 {@link CarSetup.CarSetupListener} 逐个实现。
 *
 * <h3>只读</h3>
 * 只注册监听、读回调，不调任何 set*。对车况零副作用。
 */
public final class CarSetupProbe implements CarSetup.CarSetupListener {

    private static final String TAG = "YfCarSetupProbe";

    /** 最近一次收到的回调名（跨探测保留，便于下次查看）。 */
    private static volatile String sLastEvent = "";

    /** 收到过的事件总数，用来判断「注册了但一个都不推」还是「推了但值没变」。 */
    private static volatile int sEventCount = 0;

    /** 保留引用，避免被 GC —— 服务端只持有弱引用时会静默失效。 */
    private static volatile CarSetupProbe sKept;

    private static volatile int sLastBrightness = -1;

    private static void note(String name, Object v) {
        sEventCount++;
        sLastEvent = name + "=" + v;
        android.util.Log.i(TAG, "callback " + name + "=" + v);
    }

    public static String lastEvent() { return sLastEvent; }

    public static int eventCount() { return sEventCount; }

    public static int lastBrightness() { return sLastBrightness; }

    /**
     * 注册亮度与车灯信息两路监听，然后立刻读一次值。
     *
     * @return 人类可读的结论（同时写日志）
     */
    public static String registerAndRead() {
        StringBuilder sb = new StringBuilder();
        CarSetup cs;
        try {
            cs = CarSetup.getInstance();
        } catch (Throwable t) {
            return "getInstance 异常: " + t;
        }
        boolean initOk;
        try {
            initOk = cs.init();
        } catch (Throwable t) {
            return "init 异常: " + t;
        }
        sb.append("init()=").append(initOk);

        if (!initOk) {
            // init 都没成功的话注册也没意义，但照样试一次，把异常记下来
            sb.append("（init 返回 false，仍尝试注册以取证）");
        }

        CarSetupProbe probe = new CarSetupProbe();
        sKept = probe;
        try {
            cs.requestListener(probe, CarSetup.Event_BrightnessChange);
            sb.append(" · 已注册 BrightnessChange(0x8000000)");
        } catch (Throwable t) {
            sb.append(" · 注册亮度监听异常: ").append(t);
        }
        try {
            cs.requestListener(probe, CarSetup.Event_CarLampInfoChange);
            sb.append(" · 已注册 CarLampInfoChange(0x40000000)");
        } catch (Throwable t) {
            sb.append(" · 注册车灯监听异常: ").append(t);
        }

        // 注册后立刻读：区分「注册即生效（服务端同步回填）」与「要等推送」
        int imm;
        try {
            imm = cs.getBrightness();
        } catch (Throwable t) {
            imm = -999;
        }
        sb.append(" · 注册后立即 getBrightness=").append(imm);
        sb.append(" · 已收事件数=").append(sEventCount);
        sb.append(" · 最近事件=").append(sLastEvent.length() == 0 ? "（无）" : sLastEvent);
        android.util.Log.i(TAG, sb.toString());
        return sb.toString();
    }

    // ------------------------------------------------------------ 43 个回调

    public void onAEBEnableChange(boolean a0) { note("AEBEnable", a0); }

    public void onAutoCloseWindowEnable(boolean a0) { note("AutoCloseWindowEnable", a0); }

    public void onAutoHoldEnableChange(boolean a0) { note("AutoHoldEnable", a0); }

    public void onAutoUnlockEnable(boolean a0) { note("AutoUnlockEnable", a0); }

    public void onBSDAndLCAEnableChange(boolean a0) { note("BSDAndLCAEnable", a0); }

    public void onBrightnessChange(int a0) {
        sLastBrightness = a0;
        note("Brightness", a0);
    }

    public void onCentralLockChange(boolean a0) { note("CentralLock", a0); }

    public void onChildLockChange(boolean a0) { note("ChildLock", a0); }

    public void onDaytimeRunningLightEnable(boolean a0) { note("DaytimeRunningLightEnable", a0); }

    public void onDefaultParkMode(int a0) { note("DefaultParkMode", a0); }

    public void onDesignatedDrivingEnableChange(boolean a0) { note("DesignatedDrivingEnable", a0); }

    public void onDesignatedDrivingSpeedChange(int a0) { note("DesignatedDrivingSpeed", a0); }

    public void onDisplayModeChange(int a0, boolean a1) { note("DisplayMode", a0 + "," + a1); }

    public void onEPSModeChange(boolean a0, int a1) { note("EPSMode", a0 + "," + a1); }

    public void onESCModeChange(int a0) { note("ESCMode", a0); }

    public void onFCWEnableChange(boolean a0) { note("FCWEnable", a0); }

    public void onFCWSensitivity(int a0) { note("FCWSensitivity", a0); }

    public void onFRAAEnable(boolean a0) { note("FRAAEnable", a0); }

    public void onFaceRecognitionEnable(boolean a0) { note("FaceRecognitionEnable", a0); }

    public void onFrontNozzleHeatEnable(boolean a0) { note("FrontNozzleHeatEnable", a0); }

    public void onHDCEnableChange(boolean a0) { note("HDCEnable", a0); }

    public void onLDWModeChange(int a0, int a1) { note("LDWMode", a0 + "," + a1); }

    public void onLSEBEnable(boolean a0) { note("LSEBEnable", a0); }

    public void onLampInfoChange(int a0, int a1) { note("LampInfo", a0 + "," + a1); }

    public void onLongDistanceModeEnableChange(boolean a0) { note("LongDistanceModeEnable", a0); }

    public void onODWEnable(boolean a0) { note("ODWEnable", a0); }

    public void onOutNoiseSimulateEnableChange(boolean a0) { note("OutNoiseSimulateEnable", a0); }

    public void onParalieEnable(boolean a0) { note("ParalieEnable", a0); }

    public void onPassengerAirbagEnable(boolean a0) { note("PassengerAirbagEnable", a0); }

    public void onPeristalsisModeEnableChange(boolean a0) { note("PeristalsisModeEnable", a0); }

    public void onRBEnable(boolean a0) { note("RBEnable", a0); }

    public void onRCOLWEnable(boolean a0) { note("RCOLWEnable", a0); }

    public void onRTCAEnableChange(boolean a0) { note("RTCAEnable", a0); }

    public void onRWEnable(boolean a0) { note("RWEnable", a0); }

    public void onRemoteKeyUnlockMode(int a0) { note("RemoteKeyUnlockMode", a0); }

    public void onSDWEnable(boolean a0) { note("SDWEnable", a0); }

    public void onSeatInfoChange(int a0, int a1) { note("SeatInfo", a0 + "," + a1); }

    public void onSwitchInfoChange(int a0, int a1) { note("SwitchInfo", a0 + "," + a1); }

    public void onTSREnableChange(boolean a0) { note("TSREnable", a0); }

    public void onTopLightEnable(boolean a0) { note("TopLightEnable", a0); }

    public void onValetParkingEnableChange(boolean a0) { note("ValetParkingEnable", a0); }

    public void onValetParkingSpeedChange(int a0) { note("ValetParkingSpeed", a0); }

    public void onWirelessChargeEnable(boolean a0, boolean a1) { note("WirelessCharge", a0 + "," + a1); }
}
