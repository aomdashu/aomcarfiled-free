package com.yftech.carmanager;

/**
 * 远峰车机空调接口 —— 从原车 /system/app/VehicleCenter 反编译还原。
 *
 * <p>来源与授权：2026-11-30 用户明确同意「可以搬 smali，这是原车的，车机不会再更新」。
 * 车机固件不再升级，所以这里对私有 so 的依赖没有"升级失效"风险。
 *
 * <p>为什么原样照搬而不是重写一套：真实逻辑全在 {@link AirConditionJNI} 的 native 方法里，
 * 上层这一层只是**逐个转发**。自己另写一套反而要猜 ABI，跟着原实现走最稳。
 * 类名包名改到 cn.aomcarfiled.compat.yf 下，避免与系统里同名类冲突。
 *
 * <p>线程约定：原实现里 incTemperature/decTemperature 是 synchronized，
 * 这里保持一致 —— 它们读-改-写温度档位，并发调用会跳档。
 */
public final class AirCondition {

    private static final String TAG = "AirCondition";

    // ---- 空调总开关 / 模式 ----
    public static final int AC_MODE_MANUAL = 0x0;
    public static final int AC_MODE_AUTO = 0x1;

    // ---- 工作模式 ----
    public static final int AC_WORK_MODE_CONFORT = 0x0;
    public static final int AC_WORK_MODE_ECONOMIC = 0x1;
    public static final int AC_WORK_MODE_AIRING = 0x2;

    // ---- 出风模式 ----
    public static final int BLOWER_MODE_OFF = 0x0;
    public static final int BLOWER_MODE_AUTO = 0x1;
    public static final int BLOWER_MODE_DEFROST = 0x2;
    public static final int BLOWER_MODE_FOOT = 0x3;
    public static final int BLOWER_MODE_FOOT_DEFROST = 0x4;
    public static final int BLOWER_MODE_FACE_FOOT = 0x5;
    public static final int BLOWER_MODE_FACE = 0x6;
    public static final int BLOWER_MODE_FRONT_DEFOG = 0x9;
    public static final int BLOWER_MODE_FACE_WINDOW = 0xd;
    public static final int BLOWER_MODE_FACE_FOOT_WINDOW = 0xe;

    // ---- 内外循环 ----
    public static final int CYCLE_MODE_INNER = 0x0;
    public static final int CYCLE_MODE_OUTER = 0x1;
    public static final int CYCLE_MODE_AUTO = 0x2;

    // ---- 电动摆风 ----
    public static final int ELEC_SWING_FLAP_STATE_INVALID = 0x0;
    public static final int ELEC_SWING_FLAP_STATE_CLOSE = 0x1;
    public static final int ELEC_SWING_FLAP_STATE_FLAP = 0x2;
    public static final int ELEC_SWING_FLAP_STATE_WING = 0x3;

    // ---- 温度/座椅/PM2.5 的位置参数 ----
    public static final int POSITION_FRONT_LEFT = 0x0;
    public static final int POSITION_FRONT_RIGHT = 0x1;
    public static final int POSITION_REAR = 0x2;
    public static final int POSITION_OUT_SIDE = 0x3;

    public static final int PM2P5_POSITION_OUTER = 0x0;
    public static final int PM2P5_POSITION_INNER = 0x1;

    // ---- 座椅加热档位 ----
    public static final int SEAT_HEATER_OFF = 0x0;
    public static final int SEAT_HEATER_LEVEL1 = 0x1;
    public static final int SEAT_HEATER_LEVEL2 = 0x2;
    public static final int SEAT_HEATER_LEVEL3 = 0x3;
    public static final int SEAT_HEATER_AUTO = 0x4;

    // ---- 按键码（sendKeyPress 用） ----
    public static final int KEY_UNKNOWN = 0x0;
    public static final int KEY_ON_OFF = 0x1;
    public static final int KEY_DRIVE_TEMPERATURE_INC = 0x2;
    public static final int KEY_DRIVE_TEMPERATURE_DEC = 0x3;
    public static final int KEY_PASS_TEMPERATURE_INC = 0x4;
    public static final int KEY_PASS_TEMPERATURE_DEC = 0x5;
    public static final int KEY_DUAL_TEMPERATURE = 0x6;
    public static final int KEY_FAN_SPEED_INC = 0x7;
    public static final int KEY_FAN_SPEED_DEC = 0x8;
    public static final int KEY_FAN_BLOWER_MODE = 0x9;
    public static final int KEY_AUTO_MODE = 0xa;
    public static final int KEY_FRONT_DEFOG = 0xb;
    public static final int KEY_REAR_DEFOG = 0xc;
    public static final int KEY_AC_MODE = 0xd;
    public static final int KEY_CYCLE_MODE = 0xe;
    public static final int KEY_ION_MODE = 0xf;
    public static final int KEY_AQS_MODE = 0x10;

    // ---- 按键动作 ----
    public static final int AIR_KEY_ACTION_NO_ACTION = 0x0;
    public static final int AIR_KEY_ACTION_PREEED = 0x1;
    public static final int KEY_ACTION_FACE = 0x1;
    public static final int KEY_ACTION_FACE_AND_FOOT = 0x2;
    public static final int KEY_ACTION_FOOT = 0x3;
    public static final int KEY_ACTION_FOOT_AND_DEFROST = 0x4;

    public static final String SERVICE_NAME = "com.yftech.AirConditionService";

    private static AirCondition sInstance;

    private final AirConditionJNI jni;

    private AirCondition() {
        jni = new AirConditionJNI();
        init();
    }

    public static synchronized AirCondition getInstance() {
        if (sInstance == null) sInstance = new AirCondition();
        return sInstance;
    }

    /** so 是否加载成功。调用方先用它判一次，避免后续每个 get 都抛 UnsatisfiedLinkError。 */
    public static boolean available() {
        return AirConditionJNI.loaded();
    }

    /**
     * 完整可诊断探测：区分「库没加载」和「符号对不上」。
     *
     * @return null = 可用；否则是具体原因（会同时打进设置页的诊断串）
     */
    public static String probe() {
        return AirConditionJNI.probe();
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    public boolean init() { return jni.init(); }

    public boolean deInit() { return jni.deInit(); }

    public boolean syncData() { return jni.syncData(); }

    // ------------------------------------------------------------------
    // 读
    // ------------------------------------------------------------------

    public boolean isEnable() { return jni.isEnable(); }

    public boolean getAutoEnable() { return jni.getAutoEnable(); }

    public int getACWorkMode() { return jni.getACWorkMode(); }

    public int getTemperature(int position) { return jni.getTemperature(position); }

    public int getFrontFanSpeed() { return jni.getFrontFanSpeed(); }

    public int getFrontBlowerMode() { return jni.getFrontBlowerMode(); }

    public int getCycleMode() { return jni.getCycleMode(); }

    public boolean getFrontDefog() { return jni.getFrontDefog(); }

    public boolean getRearDefog() { return jni.getRearDefog(); }

    public boolean getAutoDefogEnable() { return jni.getAutoDefogEnable(); }

    public boolean getAutoDefogState() { return jni.getAutoDefogState(); }

    public boolean getSyncState() { return jni.getSyncState(); }

    public int getSeatHeaterValue(int position) { return jni.getSeatHeaterValue(position); }

    public int getPM2p5Value(int position) { return jni.getPM2p5Value(position); }

    public int getAQSValue() { return jni.getAQSValue(); }

    public boolean getAQSEnable() { return jni.getAQSEnable(); }

    public boolean getAIUEnable() { return jni.getAIUEnable(); }

    public boolean getFragranceSystemEnable() { return jni.getFragranceSystemEnable(); }

    public boolean getFragranceSystemState() { return jni.getFragranceSystemState(); }

    public boolean getNegativeIonGeneratorEnable() { return jni.getNegativeIonGeneratorEnable(); }

    public boolean getNegativeIonGeneratorState() { return jni.getNegativeIonGeneratorState(); }

    public int getElecSwingFlap(int position) { return jni.getElecSwingFlap(position); }

    // ------------------------------------------------------------------
    // 写
    // ------------------------------------------------------------------

    public boolean enable(boolean on) { return jni.enable(on); }

    public boolean setAutoEnable(boolean on) { return jni.setAutoEnable(on); }

    public boolean setACWorkMode(int mode) { return jni.setACWorkMode(mode); }

    public boolean setTemperature(int position, int value) {
        return jni.setTemperature(position, value);
    }

    /**
     * 升温一档 / 降温一档。
     *
     * <p>原实现是 synchronized，这里保持：它们是"读当前档位→±1→写回"，
     * 并发调用会互相覆盖导致跳档。
     */
    public synchronized boolean incTemperature(int position) {
        return jni.incTemperature(position);
    }

    public synchronized boolean decTemperature(int position) {
        return jni.decTemperature(position);
    }

    public boolean setFrontFanSpeed(int speed) { return jni.setFrontFanSpeed(speed); }

    public boolean setFrontBlowerMode(int mode) { return jni.setFrontBlowerMode(mode); }

    public boolean setCycleMode(int mode) { return jni.setCycleMode(mode); }

    public boolean setFrontDefog(boolean on) { return jni.setFrontDefog(on); }

    public boolean setRearDefog(boolean on) { return jni.setRearDefog(on); }

    public boolean setAutoDefogEnable(boolean on) { return jni.setAutoDefogEnable(on); }

    public boolean setSyncState(boolean on) { return jni.setSyncState(on); }

    public boolean setSeatHeaterValue(int position, int level) {
        return jni.setSeatHeaterValue(position, level);
    }

    /**
     * AQS 开关。
     *
     * <p>原车类里**只有** getAQSEnable()，没有 setAQSEnable()（反编译逐个方法核对过）。
     * 协议里存在 AQSEnableChange 事件说明状态会变，但改它的入口在原车就是按键。
     * 所以这里不臆造 native 符号，走 sendKeyPress(KEY_AQS_MODE) —— 与用户在车机上点一下等价。
     */
    public boolean setAQSEnable(boolean on) { return jni.setAQSEnableCompat(on); }

    public boolean setFragranceSystemEnable(boolean on) { return jni.setFragranceSystemEnable(on); }

    public boolean setNegativeIonGeneratorEnable(boolean on) {
        return jni.setNegativeIonGeneratorEnable(on);
    }

    public boolean setElecSwingFlap(int position, int state) {
        return jni.setElecSwingFlap(position, state);
    }

    public boolean sendKeyPress(int key, int action) { return jni.sendKeyPress(key, action); }

    // ------------------------------------------------------------------
    // 监听
    // ------------------------------------------------------------------

    /** 订阅全部事件。event 传 0xFFFFFFFF 表示全收（与系统实现一致）。 */
    public void requestListener(AirConditionListener listener, int event) {
        if (listener == null) return;
        jni.requestListener(listener, event, listener.hashCode());
    }

    public void removeListener(AirConditionListener listener) {
        if (listener == null) return;
        jni.removeListener(listener.hashCode());
    }

    /** 回调接口，与原车 AirCondition$AirConditionListener 完全一致。 */
    public interface AirConditionListener {
        void onEnableChange(boolean on);
        void onAutoEnableChange(boolean on);
        void onACWorkModeChange(int mode);
        void onTemperatureChange(int position, int value);
        void onFrontFanSpeedChange(int speed);
        void onFrontBlowerModeChange(int mode);
        void onFrontDefog(boolean on);
        void onRearDefog(boolean on);
        void onAutoDefogChange(boolean enable, boolean state);
        void onSyncStateChange(boolean on);
        void onCycleModeChange(int mode);
        void onSeatHeaterChange(int position, int level);
        void onPM2p5Change(int value);
        void onAQSChange(int value);
        void onAQSEnable(boolean on);
        void onAIUEnable(boolean on);
        void onFragranceSystemChange(boolean enable, boolean state);
        void onNIGChange(boolean enable, boolean state);
        void onElecSwingFlapChange(int position, int state);
        void onDisplayCmd(int cmd);
    }
}
