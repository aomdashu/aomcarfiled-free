package com.yftech.carmanager;

/**
 * 远峰车辆设置 —— 从原车 VehicleCenter.odex 反编译还原（m347）。
 *
 * <h3>为什么搬这个类</h3>
 * 用户要「原车大灯接口」。实测 {@code CarControl.getFrontLightEnabled()} 读的是**配置项**
 * （灯确实亮着时仍返回 false），不能当昼夜判据。而这台车的车控系统自己就用
 * {@link #getBrightness()} 表示亮度，m306 实测「开灯 175→50」正是同一个物理动作 ——
 * 所以车控原生亮度比读 {@code Settings.System} 更直接、更可信。
 *
 * <h3>接口必须补全 43 个回调</h3>
 * so 在 {@code init()} 里对整张回调表逐个 {@code GetMethodID}，少一个就 SIGABRT
 * 整个进程（CarControl 那次已实际踩过）。所以这里按原车
 * {@code CarSetup.smali} 逐条照抄 43 个，不做精简。
 *
 * <p>set* 方法一律不转发：本类只用于读，避免误改车上设置。
 */
public final class CarSetup {

    private static CarSetup sInstance;

    private final CarSetupJNI jni;

    private CarSetup() {
        jni = new CarSetupJNI();
        init();
    }

    public static synchronized CarSetup getInstance() {
        if (sInstance == null) sInstance = new CarSetup();
        return sInstance;
    }

    /** so 是否加载成功。上层先判它，避免每个 get 都抛 UnsatisfiedLinkError。 */
    public static boolean available() { return CarSetupJNI.loaded(); }

    public static String loadError() { return CarSetupJNI.loadError(); }

    public boolean init() { return jni.init(); }

    public void requestListener(CarSetupListener l, int event) {
        if (l == null) return;
        jni.requestListener(l, event, l.hashCode());
    }

    public void removeListener(CarSetupListener l) {
        if (l == null) return;
        jni.removeListener(l.hashCode());
    }

    /**
     * 事件掩码：亮度变化。
     *
     * <p>值取自原车 {@code CarSetup$Event.smali}：{@code BrightnessChange = 0x8000000}。
     * （第一版误按顺序猜成 0x2，已按 smali 修正 —— 这类常量必须抄原件。）
     */
    public static final int Event_BrightnessChange = 0x8000000;

    /**
     * 事件掩码：车灯信息变化。
     *
     * <p>值取自原车 {@code CarSetup$Event.smali}：{@code CarLampInfoChange = 0x40000000}。
     * 这是本车「灯光」维度唯一的事件位，配套回调 {@code onLampInfoChange(int, int)}。
     * 载荷含义尚未验证，保留待查。
     */
    public static final int Event_CarLampInfoChange = 0x40000000;

    // ---- 只读 getter（仅搬需要的）----

    /** 车控原生亮度。m306 实测开灯时车机自己把它从 175 压到 50。 */
    public int getBrightness() { return jni.getBrightness(); }

    public int getBrightnessByDisplayMode(int displayMode) { return jni.getBrightnessByDisplayMode(displayMode); }

    public int getDisplayMode() { return jni.getDisplayMode(); }

    public boolean getDisplayAutoEnable() { return jni.getDisplayAutoEnable(); }

    public int getCarLampDelay() { return jni.getCarLampDelay(); }

    public int getFollowLampDelay() { return jni.getFollowLampDelay(); }

    public int getWelcomeLampDelay() { return jni.getWelcomeLampDelay(); }

    /** 回调接口：与原车 CarSetup\ 逐字一致（43 个）。 */
    public interface CarSetupListener {
        void onAEBEnableChange(boolean a0);
        void onAutoCloseWindowEnable(boolean a0);
        void onAutoHoldEnableChange(boolean a0);
        void onAutoUnlockEnable(boolean a0);
        void onBSDAndLCAEnableChange(boolean a0);
        void onBrightnessChange(int a0);
        void onCentralLockChange(boolean a0);
        void onChildLockChange(boolean a0);
        void onDaytimeRunningLightEnable(boolean a0);
        void onDefaultParkMode(int a0);
        void onDesignatedDrivingEnableChange(boolean a0);
        void onDesignatedDrivingSpeedChange(int a0);
        void onDisplayModeChange(int a0, boolean a1);
        void onEPSModeChange(boolean a0, int a1);
        void onESCModeChange(int a0);
        void onFCWEnableChange(boolean a0);
        void onFCWSensitivity(int a0);
        void onFRAAEnable(boolean a0);
        void onFaceRecognitionEnable(boolean a0);
        void onFrontNozzleHeatEnable(boolean a0);
        void onHDCEnableChange(boolean a0);
        void onLDWModeChange(int a0, int a1);
        void onLSEBEnable(boolean a0);
        void onLampInfoChange(int a0, int a1);
        void onLongDistanceModeEnableChange(boolean a0);
        void onODWEnable(boolean a0);
        void onOutNoiseSimulateEnableChange(boolean a0);
        void onParalieEnable(boolean a0);
        void onPassengerAirbagEnable(boolean a0);
        void onPeristalsisModeEnableChange(boolean a0);
        void onRBEnable(boolean a0);
        void onRCOLWEnable(boolean a0);
        void onRTCAEnableChange(boolean a0);
        void onRWEnable(boolean a0);
        void onRemoteKeyUnlockMode(int a0);
        void onSDWEnable(boolean a0);
        void onSeatInfoChange(int a0, int a1);
        void onSwitchInfoChange(int a0, int a1);
        void onTSREnableChange(boolean a0);
        void onTopLightEnable(boolean a0);
        void onValetParkingEnableChange(boolean a0);
        void onValetParkingSpeedChange(int a0);
        void onWirelessChargeEnable(boolean a0, boolean a1);
    }
}
