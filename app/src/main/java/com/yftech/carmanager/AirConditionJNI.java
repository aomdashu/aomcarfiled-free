package com.yftech.carmanager;

import android.util.Log;

/**
 * 远峰车机空调 JNI 桥 —— 原车 libcarservice2-jni.so 的 Java 侧声明。
 *
 * <p>这个类的方法名必须与 so 里的 JNI 符号**逐字对应**（`Java_..._AirConditionJNI_xxx`）。
 * 反编译确认原实现用的就是 `com/yftech/carmanager/AirConditionJNI`，所以这里做了两件事：
 * <ol>
 *   <li>方法名、参数、返回值与原类完全一致（一个不差，否则 RegisterNatives 对不上）</li>
 *   <li>类名放在 cn.aomcarfiled.compat.yf 下，避开系统同名类</li>
 * </ol>
 *
 * <p>关于符号匹配：JNI 有两种绑定方式——
 * 静态查找（符号名含完整包名）和 {@code RegisterNatives}（JNI_OnLoad 里动态注册）。
 * 如果原 so 用的是静态查找，改了包名就会找不到实现；这时需要靠 {@link #load()} 里的
 * 失败信息判断。**这一点只能在真车实测**，见 load() 的注释。
 */
final class AirConditionJNI {

    private static final String TAG = "YfAirConditionJNI";

    /** so 名（原实现 System.loadLibrary("carservice2-jni")）。 */
    private static final String LIB_NAME = "carservice2-jni";
    /** 绝对路径兜底：普通应用私有目录找不到时，直接从这个公共路径加载。 */
    private static final String LIB_PATH = "/system/lib/libcarservice2-jni.so";

    private static volatile boolean sLoaded;
    private static volatile String sLoadError = "未尝试";

    static {
        load();
    }

    /** 在类初始化时加载一次。失败不抛，记下原因供上层判断（避免整个桌面进程崩）。 */
    private static void load() {
        // 第一条路：标准 loadLibrary，让 linker 走系统库搜索路径。
        try {
            System.loadLibrary(LIB_NAME);
            sLoaded = true;
            sLoadError = "";
            Log.i(TAG, "loadLibrary(" + LIB_NAME + ") ok");
            return;
        } catch (Throwable t) {
            Log.w(TAG, "loadLibrary failed: " + t);
            sLoadError = "loadLibrary: " + t;
        }
        // 第二条路：绝对路径。某些 ROM 不给普通应用走 /system/lib 的搜索路径。
        try {
            System.load(LIB_PATH);
            sLoaded = true;
            sLoadError = "";
            Log.i(TAG, "System.load(" + LIB_PATH + ") ok");
            return;
        } catch (Throwable t) {
            Log.w(TAG, "System.load failed: " + t);
            sLoadError = sLoadError + " | System.load: " + t;
        }
        sLoaded = false;
        Log.e(TAG, "carservice2-jni unavailable: " + sLoadError);
    }

    static boolean loaded() { return sLoaded; }

    static String loadError() { return sLoadError; }

    /**
     * 试探性调用：so 加载成功 ≠ 符号能对上。
     *
     * <p>如果 so 里是 JNI_OnLoad + RegisterNatives 注册的，而注册时写死了
     * `com/yftech/carmanager/AirConditionJNI` 这个名字，那我们这个类调用任何 native
     * 方法都会抛 {@code UnsatisfiedLinkError: No implementation found}。
     * 这个探测就是用来区分"库没加载"和"符号对不上"这两种情况。
     *
     * @return null 表示一切正常；否则返回错误描述
     */
    static String probe() {
        if (!sLoaded) return "库未加载: " + sLoadError;
        try {
            boolean on = new AirConditionJNI().isEnable();
            return null;
        } catch (Throwable t) {
            return "符号未绑定: " + t;
        }
    }

    // ------------------------------------------------------------------
    // native 声明 —— 与原类逐字一致，改动任何一个都会导致符号找不到
    // ------------------------------------------------------------------

    native boolean init();

    native boolean deInit();

    native boolean syncData();

    native boolean isEnable();

    native boolean enable(boolean on);

    native boolean getAutoEnable();

    native boolean setAutoEnable(boolean on);

    native int getACWorkMode();

    native boolean setACWorkMode(int mode);

    native int getTemperature(int position);

    native boolean setTemperature(int position, int value);

    native boolean incTemperature(int position);

    native boolean decTemperature(int position);

    native int getFrontFanSpeed();

    native boolean setFrontFanSpeed(int speed);

    native int getFrontBlowerMode();

    native boolean setFrontBlowerMode(int mode);

    native int getCycleMode();

    native boolean setCycleMode(int mode);

    native boolean getFrontDefog();

    native boolean setFrontDefog(boolean on);

    native boolean getRearDefog();

    native boolean setRearDefog(boolean on);

    native boolean getAutoDefogEnable();

    native boolean setAutoDefogEnable(boolean on);

    native boolean getAutoDefogState();

    native boolean getSyncState();

    native boolean setSyncState(boolean on);

    native int getSeatHeaterValue(int position);

    native boolean setSeatHeaterValue(int position, int level);

    native int getPM2p5Value(int position);

    native int getAQSValue();

    native boolean getAQSEnable();

    native boolean getAIUEnable();

    native boolean getFragranceSystemEnable();

    native boolean setFragranceSystemEnable(boolean on);

    native boolean getFragranceSystemState();

    native boolean getNegativeIonGeneratorEnable();

    native boolean setNegativeIonGeneratorEnable(boolean on);

    native boolean getNegativeIonGeneratorState();

    native int getElecSwingFlap(int position);

    native boolean setElecSwingFlap(int position, int state);

    native boolean sendKeyPress(int key, int action);

    native boolean requestListener(AirCondition.AirConditionListener listener, int event, int key);

    native boolean removeListener(int key);

    /**
     * AQS 开关设置。
     *
     * <p>反编译的原类里**没有** setAQSEnable 的 native 声明（只有 getAQSEnable），
     * 但协议里存在 AQSEnableChange 事件。这里不臆造符号——改成走按键码，
     * 与原车 UI 点一下"AQS"按钮等价。
     */
    boolean setAQSEnableCompat(boolean on) {
        return sendKeyPress(AirCondition.KEY_AQS_MODE, AirCondition.AIR_KEY_ACTION_PREEED);
    }
}
