package com.yftech.carmanager;

/**
 * 远峰车辆控制 —— 从原车 VehicleCenter.odex 反编译还原。
 *
 * <p>用户 2026-11-30 明确授权：「可以搬 smali，这是原车的，车机不会再更新」。
 * 搬它的理由：这是本车机上**唯一**能拿到大灯真实开关状态的接口（
 * {@link #getFrontLightEnabled()}），比 m306 用屏幕亮度间接推断准得多。
 *
 * <p>同款做法已被验证：嘟嘟桌面 PRO-哈弗专享 也是把 com.yftech.carmanager 整包打进
 * 自己的 dex、加载系统 libcarservice2-jni.so 来用，它是普通三方应用，跑得通。
 *
 * <p>本类逐方法转发到 {@link CarControlJNI}，逻辑与原实现一致，未做任何改写。
 */
public final class CarControl {

    private static final String TAG = "CarControl";

    private static CarControl sInstance;

    private final CarControlJNI jni;

    private CarControl() {
        jni = new CarControlJNI();
        init();
    }

    public static synchronized CarControl getInstance() {
        if (sInstance == null) sInstance = new CarControl();
        return sInstance;
    }

    /** so 是否加载成功。上层先判它，避免每个 get 都抛 UnsatisfiedLinkError。 */
    public static boolean available() { return CarControlJNI.loaded(); }

    public static String loadError() { return CarControlJNI.loadError(); }

    /**
     * 事件掩码：前大灯开关变化。
     *
     * <p>值与原车 {@code CarControl$Event.FrontLightEnabledChange = 0x20} 一致
     * （从 {@code CarControl$Event.smali} 抄出，勿手改）。
     * 传给 {@link #requestListener(CarControlListener, int)} 的第二参。
     */
    public static final int Event_FrontLightEnabledChange = 0x20;

    /** 事件掩码：日行灯变化（原车 {@code Event.DaytimeRunningLightChange = 0x8}）。 */
    public static final int Event_DaytimeRunningLightChange = 0x8;

    /** 事件掩码：顶灯变化（原车 {@code Event.TopLightEnabledChange = 0x10}）。 */
    public static final int Event_TopLightEnabledChange = 0x10;

    /** 事件掩码：近光灯延时变化（原车 {@code Event.LowBeamDelayChange = 0x4}）。 */
    public static final int Event_LowBeamDelayChange = 0x4;

    /** 事件掩码：寻车灯类型变化（原车 {@code Event.SeekLampTypeChange = 0x1}）。 */
    public static final int Event_SeekLampTypeChange = 0x1;

    // ---- 监听：hashCode 作标识，与原实现一致 ----

    public void requestListener(CarControlListener l, int event) {
        if (l == null) return;
        jni.requestListener(l, event, l.hashCode());
    }

    public void removeListener(CarControlListener l) {
        if (l == null) return;
        jni.removeListener(l.hashCode());
    }

    public static final int ATMOSPHERE_LAMP_TYPE_DRIVE = 0x0;
    public static final int ATMOSPHERE_LAMP_TYPE_MUSIC = 0x1;
    public static final int BACKDOOR_STATE_CLOSE_ENABLE = 0x5;
    public static final int BACKDOOR_STATE_MEMORY_HEIGHT = 0x3;
    public static final int BACKDOOR_STATE_OPENED_HEIGHT = 0x1;
    public static final int BACKDOOR_STATE_OPEN_STATE = 0x0;
    public static final int BACKDOOR_STATE_WORK_STATE = 0x4;
    public static final int BACKDOOR_STATE__MEMORY_ENABLE = 0x2;
    public static final int CHARGE_INFO_TYPE_BATTERY_PERCENTAGE = 0xa;
    public static final int CHARGE_INFO_TYPE_CHARGE_ENABLE_STATE = 0xc;
    public static final int CHARGE_INFO_TYPE_CHARGE_STATE = 0x0;
    public static final int CHARGE_INFO_TYPE_FAST_CHARGE_CON_STATE = 0x2;
    public static final int CHARGE_INFO_TYPE_FAST_CHARGE_FINISH_STATE = 0x4;
    public static final int CHARGE_INFO_TYPE_FAST_CHARGE_PORT_ENABLE = 0x1;
    public static final int CHARGE_INFO_TYPE_FAST_CHARGE_STATE = 0x3;
    public static final int CHARGE_INFO_TYPE_REMAIN_TIME = 0xb;
    public static final int CHARGE_INFO_TYPE_SLOW_CHARGE_CON_STATE = 0x6;
    public static final int CHARGE_INFO_TYPE_SLOW_CHARGE_CURRENT = 0x8;
    public static final int CHARGE_INFO_TYPE_SLOW_CHARGE_FINISH_STATE = 0x9;
    public static final int CHARGE_INFO_TYPE_SLOW_CHARGE_PORT_ENABLE = 0x5;
    public static final int CHARGE_INFO_TYPE_SLOW_CHARGE_STATE = 0x7;
    public static final int CHARGE_PARAM_TYPE_FAST = 0x1;
    public static final int CHARGE_PARAM_TYPE_FAST_CHARGE_PERCENT = 0x3;
    public static final int CHARGE_PARAM_TYPE_FAST_CHARGE_TYPE = 0x2;
    public static final int CHARGE_PARAM_TYPE_SLOW = 0x0;
    public static final int CHARGE_PORT_TYPE_FAST = 0x0;
    public static final int CHARGE_PORT_TYPE_SLOW = 0x1;
    public static final int CHARGE_STATE_OFF = 0x0;
    public static final int CHARGE_STATE_ON = 0x1;
    public static final int FAST_CHARGE_PARAM_FAST = 0x0;
    public static final int FAST_CHARGE_PARAM_MIDDLE = 0x1;
    public static final int FAST_CHARGE_PARAM_SLOW = 0x2;
    public static final int FAST_CHARGE_TYPE_PERCENT = 0x1;
    public static final int FAST_CHARGE_TYPE_TIME = 0x0;
    public static final int FEEDBACK_LIGHT_ONLY = 0x1;
    public static final int FEEDBACK_LIGHT_SOUND = 0x0;
    public static final int LOW_BEAM_TYPE_120 = 0x4;
    public static final int LOW_BEAM_TYPE_30 = 0x1;
    public static final int LOW_BEAM_TYPE_60 = 0x2;
    public static final int LOW_BEAM_TYPE_90 = 0x3;
    public static final int LOW_BEAM_TYPE_OFF = 0x0;
    public static final int MAINTAIN_MODE_ENABLE = 0x1;
    public static final int MAINTAIN_MODE_OPERATION_ENABLE = 0x0;
    public static final int MFDP_STATE_TYPE_AC_ENABLE = 0x5;
    public static final int MFDP_STATE_TYPE_HOME = 0x4;
    public static final int MFDP_STATE_TYPE_PRIVATE_MODE = 0x2;
    public static final int MFDP_STATE_TYPE_SCREEN_PROTECT = 0x3;
    public static final int MFDP_STATE_TYPE_USB = 0x0;
    public static final int MFDP_STATE_TYPE_VR = 0x1;
    public static final int MFDP_STATE_VALUE_HOME_OFF = 0x0;
    public static final int MFDP_STATE_VALUE_HOME_ON = 0x0;
    public static final int MFDP_STATE_VALUE_PRIVATE_MODE_OFF = 0x0;
    public static final int MFDP_STATE_VALUE_PRIVATE_MODE_ON = 0x1;
    public static final int MFDP_STATE_VALUE_SCREEN_PROTECT_OFF = 0x0;
    public static final int MFDP_STATE_VALUE_SCREEN_PROTECT_ON = 0x1;
    public static final int MFDP_STATE_VALUE_USB_MOUNTED = 0x1;
    public static final int MFDP_STATE_VALUE_USB_UNMOUNTED = 0x0;
    public static final int MFDP_STATE_VALUE_VR_DEALING = 0x3;
    public static final int MFDP_STATE_VALUE_VR_INVALID = 0x5;
    public static final int MFDP_STATE_VALUE_VR_RECORDING = 0x2;
    public static final int MFDP_STATE_VALUE_VR_SLEEP = 0x1;
    public static final int OUT_BACK_MIRROR_TYPE_AUTO_DROP = 0x1;
    public static final int OUT_BACK_MIRROR_TYPE_AUTO_FOLD = 0x0;
    public static final int OUT_BACK_MIRROR_TYPE_DROP_ANGLE = 0x2;
    public static final int OUT_SPEAKER_TYPE_ENGINE_SOUND = 0x3;
    public static final int OUT_SPEAKER_TYPE_LOCATING_EFFECT = 0x0;
    public static final int OUT_SPEAKER_TYPE_LOCK_FEEDBACK = 0x2;
    public static final int OUT_SPEAKER_TYPE_REVERSE = 0x5;
    public static final int OUT_SPEAKER_TYPE_SEEK_FEEDBACK = 0x1;
    public static final int OUT_SPEAKER_TYPE_SPORT_MODE = 0x4;
    public static final int OUT_SPEAKER_TYPE_TALK = 0x6;
    public static final int OUT_SPEAKER_TYPE_VOLUME = 0x7;
    public static final int ROAD_TYPE_CITY_FREEWAY = 0x2;
    public static final int ROAD_TYPE_COUNTRY_ROAD = 0x6;
    public static final int ROAD_TYPE_COUNTRY_TOWN_INTER_ROAD = 0xa;
    public static final int ROAD_TYPE_EXPRESSWAY = 0x1;
    public static final int ROAD_TYPE_MINOR_ROAD = 0x7;
    public static final int ROAD_TYPE_NATIONAL_HIGHWAY = 0x3;
    public static final int ROAD_TYPE_ORDINARY_ROAD = 0x9;
    public static final int ROAD_TYPE_PATH = 0xb;
    public static final int ROAD_TYPE_PROVINCIAL_ROAD = 0x4;
    public static final int ROAD_TYPE_TOWNSHIP_ROAD = 0x8;
    public static final int ROAD_TYPE_UNKNOWN = 0x0;
    public static final int ROAD_TYPE_URBAN_MAIN_ROAD = 0x5;
    public static final int SEEK_LAMP_TYPE_LOW_BEAM = 0x1;
    public static final int SEEK_LAMP_TYPE_WARNING_LAMP = 0x2;
    public static final int SLOW_CHARGE_PARAM_16A = 0x0;
    public static final int SLOW_CHARGE_PARAM_32A = 0x1;
    public static final int SUN_ROOF_ACTION_CLOSE = 0x1;
    public static final int SUN_ROOF_ACTION_OPEN = 0x0;
    public static final int SUN_ROOF_ACTION_STOP = 0x6;
    public static final int SUN_ROOF_ACTION_SUNSHADE_CLOSE = 0x5;
    public static final int SUN_ROOF_ACTION_SUNSHADE_OPEN = 0x4;
    public static final int SUN_ROOF_ACTION_UPWARP_CLOSE = 0x3;
    public static final int SUN_ROOF_ACTION_UPWARP_OPEN = 0x2;
    public static final int SUN_ROOF_STATE_ANTIPINCH_IN_PARTIALLY_SLIDE = 0x4;
    public static final int SUN_ROOF_STATE_ANTIPINCH_IN_VENT = 0x2;
    public static final int SUN_ROOF_STATE_FULLY_CLOSE = 0x3;
    public static final int SUN_ROOF_STATE_FULLY_OPEN = 0x6;
    public static final int SUN_ROOF_STATE_PARTIALLY_SLIDE = 0x5;
    public static final int SUN_ROOF_STATE_TILT_UP = 0x0;
    public static final int SUN_ROOF_STATE_UNINITIALIZED = 0x7;
    public static final int SUN_ROOF_STATE_VENT_AREA = 0x1;
    public static final int SUN_SHADE_STATE_FIRST_HALF_OF_SLIDE = 0x1;
    public static final int SUN_SHADE_STATE_FULLY_CLOSE = 0x3;
    public static final int SUN_SHADE_STATE_FULLY_OPEN = 0x6;
    public static final int SUN_SHADE_STATE_HALF_OPEN = 0x4;
    public static final int SUN_SHADE_STATE_SECOND_HALF_OF_SLIDE = 0x2;
    public static final int SUN_SHADE_STATE_UNINITIALIZED = 0x7;
    public static final int WINDOW_ACTION_CLOSE = 0x1;
    public static final int WINDOW_ACTION_HALF_OPEN = 0x3;
    public static final int WINDOW_ACTION_OPEN = 0x2;
    public static final int WINDOW_POSITION_FRONT_LEFT = 0x0;
    public static final int WINDOW_POSITION_FRONT_RIGHT = 0x1;
    public static final int WINDOW_POSITION_REAR_LEFT = 0x2;
    public static final int WINDOW_POSITION_REAR_RIGHT = 0x3;
    public static final int WINDOW_STATE_FULL_CLOSED = 0x0;
    public static final int WINDOW_STATE_FULL_OPENED = 0x2;
    public static final int WINDOW_STATE_HALF_OPENED = 0x1;
    public static final int WINDOW_STATE_INVALID_VALUE = 0x3;

    public boolean deInit() {
        return jni.deInit();
    }

    public boolean getAtmosphereLampEnabled(int a0) {
        return jni.getAtmosphereLampEnabled(a0);
    }

    public int getAtmosphereLampType() {
        return jni.getAtmosphereLampType();
    }

    public boolean getBackDoorEnabled() {
        return jni.getBackDoorEnabled();
    }

    public int getBackDoorOpenedHeight() {
        return jni.getBackDoorOpenedHeight();
    }

    public boolean getCarWindowParkingState() {
        return jni.getCarWindowParkingState();
    }

    public int getCarWindowState(int a0) {
        return jni.getCarWindowState(a0);
    }

    public boolean getChargeEnable() {
        return jni.getChargeEnable();
    }

    public int getChargeInfo(int a0) {
        return jni.getChargeInfo(a0);
    }

    public int getChargeParam(int a0) {
        return jni.getChargeParam(a0);
    }

    public boolean getChargePortEnabled(int a0) {
        return jni.getChargePortEnabled(a0);
    }

    public boolean getDaytimeRunningLightEnabled() {
        return jni.getDaytimeRunningLightEnabled();
    }

    public int getFCMandTSROperatingStatus() {
        return jni.getFCMandTSROperatingStatus();
    }

    public int getFCMandTSRSignType() {
        return jni.getFCMandTSRSignType();
    }

    public int getFCMandTSRSpeedLimit(int a0) {
        return jni.getFCMandTSRSpeedLimit(a0);
    }

    public boolean getFrontLightEnabled() {
        return jni.getFrontLightEnabled();
    }

    public boolean getLogoLampEnable() {
        return jni.getLogoLampEnable();
    }

    public int getLowBeamDelay() {
        return jni.getLowBeamDelay();
    }

    public boolean getMaintainModeEnable() {
        return jni.getMaintainModeEnable();
    }

    public boolean getMaintainModeOperationEnable() {
        return jni.getMaintainModeOperationEnable();
    }

    public boolean getOilFillerEnabled() {
        return jni.getOilFillerEnabled();
    }

    public int getOutBackMirror(int a0) {
        return jni.getOutBackMirror(a0);
    }

    public int getOutSpeakersValue(int a0) {
        return jni.getOutSpeakersValue(a0);
    }

    public boolean getPowerHandle() {
        return jni.getPowerHandle();
    }

    public int getSeekLampType() {
        return jni.getSeekLampType();
    }

    public int getSunRoofAction() {
        return jni.getSunRoofAction();
    }

    public boolean getSunRoofAutoCloseEnable() {
        return jni.getSunRoofAutoCloseEnable();
    }

    public int getSunRoofState() {
        return jni.getSunRoofState();
    }

    public int getSunShadeState() {
        return jni.getSunShadeState();
    }

    public boolean getTopLightEnabled() {
        return jni.getTopLightEnabled();
    }

    public boolean getTractionMode() {
        return jni.getTractionMode();
    }

    public boolean getTurnAssLampEnable() {
        return jni.getTurnAssLampEnable();
    }

    public int getYRSLongitAcce() {
        return jni.getYRSLongitAcce();
    }

    public boolean init() {
        return jni.init();
    }

    public boolean resetDoorWindowSetting() {
        return jni.resetDoorWindowSetting();
    }

    public boolean resetFactoryData() {
        return jni.resetFactoryData();
    }

    public boolean resetLightSoundSetting() {
        return jni.resetLightSoundSetting();
    }

    public boolean resetTPMS() {
        return jni.resetTPMS();
    }

    public int setAtmosphereLampActual(int a0, int a1, int a2, int a3, int a4) {
        return jni.setAtmosphereLampActual(a0, a1, a2, a3, a4);
    }

    public boolean setAtmosphereLampConfig(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7) {
        return jni.setAtmosphereLampConfig(a0, a1, a2, a3, a4, a5, a6, a7);
    }

    public boolean setAtmosphereLampEnabled(int a0, boolean a1) {
        return jni.setAtmosphereLampEnabled(a0, a1);
    }

    public boolean setAtmosphereLampParam(int a0, int a1, int a2, int a3, int a4, int a5, int a6) {
        return jni.setAtmosphereLampParam(a0, a1, a2, a3, a4, a5, a6);
    }

    public boolean setAtmosphereLampType(int a0) {
        return jni.setAtmosphereLampType(a0);
    }

    public boolean setBackDoorEnabled(boolean a0) {
        return jni.setBackDoorEnabled(a0);
    }

    public boolean setBackDoorOpenedHeight(int a0) {
        return jni.setBackDoorOpenedHeight(a0);
    }

    public boolean setCarWindow(int a0, int a1) {
        return jni.setCarWindow(a0, a1);
    }

    public boolean setCarWindowParkingState(boolean a0) {
        return jni.setCarWindowParkingState(a0);
    }

    public boolean setChargeEnable(boolean a0) {
        return jni.setChargeEnable(a0);
    }

    public boolean setChargeParam(int a0, int a1) {
        return jni.setChargeParam(a0, a1);
    }

    public boolean setChargePortEnabled(int a0, boolean a1) {
        return jni.setChargePortEnabled(a0, a1);
    }

    public boolean setDaytimeRunningLightEnabled(boolean a0) {
        return jni.setDaytimeRunningLightEnabled(a0);
    }

    public boolean setFrontLightEnabled(boolean a0) {
        return jni.setFrontLightEnabled(a0);
    }

    public boolean setLogoLampEnable(boolean a0) {
        return jni.setLogoLampEnable(a0);
    }

    public boolean setLowBeamDelay(int a0) {
        return jni.setLowBeamDelay(a0);
    }

    public boolean setMFDPState(int a0, int a1) {
        return jni.setMFDPState(a0, a1);
    }

    public boolean setMaintainModeEnable(boolean a0) {
        return jni.setMaintainModeEnable(a0);
    }

    public boolean setNaviCountryCode(int a0) {
        return jni.setNaviCountryCode(a0);
    }

    public boolean setNaviCurrentRoadType(int a0) {
        return jni.setNaviCurrentRoadType(a0);
    }

    public boolean setNaviLocationData(int a0, int a1, int a2, int a3) {
        return jni.setNaviLocationData(a0, a1, a2, a3);
    }

    public boolean setNaviSpeedLimit(int a0, int a1, int a2) {
        return jni.setNaviSpeedLimit(a0, a1, a2);
    }

    public boolean setNaviTrigger(int a0) {
        return jni.setNaviTrigger(a0);
    }

    public boolean setOilFillerEnabled(boolean a0) {
        return jni.setOilFillerEnabled(a0);
    }

    public boolean setOutBackMirror(int a0, int a1) {
        return jni.setOutBackMirror(a0, a1);
    }

    public boolean setOutSpeakersValue(int a0, int a1) {
        return jni.setOutSpeakersValue(a0, a1);
    }

    public boolean setPowerHandle(boolean a0) {
        return jni.setPowerHandle(a0);
    }

    public boolean setSeekLampType(int a0) {
        return jni.setSeekLampType(a0);
    }

    public boolean setSunRoof(int a0) {
        return jni.setSunRoof(a0);
    }

    public boolean setSunRoofAutoCloseEnable(boolean a0) {
        return jni.setSunRoofAutoCloseEnable(a0);
    }

    public boolean setSunShade(boolean a0) {
        return jni.setSunShade(a0);
    }

    public boolean setTopLightEnabled(boolean a0) {
        return jni.setTopLightEnabled(a0);
    }

    public boolean setTractionMode(boolean a0) {
        return jni.setTractionMode(a0);
    }

    public boolean setTurnAssLampEnable(boolean a0) {
        return jni.setTurnAssLampEnable(a0);
    }

    /**
     * 回调接口：与原车 {@code CarControl$CarControlListener} **逐字一致**。
     *
     * <h3>m347：为什么必须补齐 27 个方法</h3>
     *
     * 真车实测（首次接进自检时进程 SIGABRT）拿到 ART 的原话：
     * <pre>
     * JNI DETECTED ERROR IN APPLICATION: JNI GetMethodID called with pending exception
     * java.lang.NoSuchMethodError: no non-static method
     * "Lcom/yftech/carmanager/CarControl$CarControlListener;.onAtmosphereLampEnabledChange(IZ)V"
     *   at Java_com_yftech_carmanager_CarControlJNI_init
     * </pre>
     *
     * 关键事实：so 在 {@code init()} 里对**整张回调表**逐个 {@code GetMethodID}。
     * 只要少一个方法、或某个签名差一位，ART 直接 abort 整个进程
     * （不是抛 Java 异常，try/catch 拦不住 —— 所以必须在编译期就把接口对齐）。
     *
     * 原先只搬了 8 个（灯光相关那几条），init 必然崩。现按原车 smali
     * （{@code CarControl$CarControlListener.smali}）逐条补齐 27 个，方法名与参数表
     * 全部照抄，不做任何"精简/改名"。
     *
     * <h3>搬 smali 的教训</h3>
     * 接口不是"需要哪条抄哪条"——**整张表就是 ABI**。少一条整进程挂。
     */
    public interface CarControlListener {
        void onAtmosphereLampEnabledChange(int a0, boolean a1);
        void onAtmosphereLampTypeChange(int a0);
        void onBackDoorStateChange(int a0, int a1);
        void onCarWindowChange(int a0, int a1);
        void onCarWindowParkingState(boolean a0);
        void onChargeInfoChange(int a0, int a1);
        void onChargeParamChange(int a0, int a1);
        void onChargePortEnabledChange(int a0, boolean a1);
        void onDaytimeRunningLightChange(boolean a0);
        void onFCMandTSRDataChange(int a0, int a1);
        void onFrontLightEnabledChange(boolean a0);
        void onInputKeyDataChange(int a0, int a1);
        void onLogoLampStateChange(boolean a0);
        void onLowBeamDelayChange(int a0);
        void onMaintainModeChange(int a0, boolean a1);
        void onOilFillerEnabledChange(boolean a0);
        void onOutBackMirrorChange(int a0, int a1);
        void onOutSpeakersValueChange(int a0, int a1);
        void onPowerHandleStateChange(boolean a0);
        void onSeekLampTypeChange(int a0);
        void onSunRoofActionChange(int a0);
        void onSunRoofAutoCloseEnable(boolean a0);
        void onSunRoofStateChange(int a0);
        void onSunShadeChange(int a0);
        void onTopLightEnabledChange(boolean a0);
        void onTractionModeChange(boolean a0);
        void onTurnAssLampEnabledChange(boolean a0);
    }
}
