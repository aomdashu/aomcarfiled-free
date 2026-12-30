package com.yftech.carmanager;

import android.util.Log;

/**
 * 远峰车辆控制 JNI 桥 —— 从原车 VehicleCenter.odex 反编译还原，用户已授权。
 *
 * <p>方法名/参数/返回值与原类逐字一致：JNI 符号按名字查找，差一个字符就绑不上。
 * 包名保持 com.yftech.carmanager 原样（与嘟嘟桌面 PRO-哈弗专享 的做法一致，已实证可用）。
 */
final class CarControlJNI {

    private static final String TAG = "YfCarControlJNI";
    private static volatile boolean sLoaded;
    private static volatile String sLoadError = "未尝试";

    static {
        try {
            System.loadLibrary("carservice2-jni");
            sLoaded = true;
            sLoadError = "";
            Log.i(TAG, "loadLibrary(carservice2-jni) ok");
        } catch (Throwable t) {
            Log.w(TAG, "loadLibrary failed: " + t);
            sLoadError = "loadLibrary: " + t;
            try {
                System.load("/system/lib/libcarservice2-jni.so");
                sLoaded = true;
                sLoadError = "";
                Log.i(TAG, "System.load ok");
            } catch (Throwable t2) {
                sLoadError = sLoadError + " | System.load: " + t2;
                Log.e(TAG, "carservice2-jni unavailable: " + sLoadError);
            }
        }
    }

    static boolean loaded() { return sLoaded; }

    static String loadError() { return sLoadError; }

    native boolean deInit();
    native boolean getAtmosphereLampEnabled(int a0);
    native int getAtmosphereLampType();
    native int getAtmosphereLampValues(int a0);
    native boolean getBackDoorEnabled();
    native int getBackDoorOpenedHeight();
    native boolean getCarWindowParkingState();
    native int getCarWindowState(int a0);
    native boolean getChargeEnable();
    native int getChargeInfo(int a0);
    native int getChargeParam(int a0);
    native boolean getChargePortEnabled(int a0);
    native boolean getDaytimeRunningLightEnabled();
    native int getFCMandTSROperatingStatus();
    native int getFCMandTSRSignType();
    native int getFCMandTSRSpeedLimit(int a0);
    native boolean getFrontLightEnabled();
    native boolean getLogoLampEnable();
    native int getLowBeamDelay();
    native boolean getMaintainModeEnable();
    native boolean getMaintainModeOperationEnable();
    native boolean getOilFillerEnabled();
    native int getOutBackMirror(int a0);
    native int getOutSpeakersValue(int a0);
    native boolean getPowerHandle();
    native int getSeekLampType();
    native int getSunRoofAction();
    native boolean getSunRoofAutoCloseEnable();
    native int getSunRoofState();
    native int getSunShadeState();
    native boolean getTopLightEnabled();
    native boolean getTractionMode();
    native boolean getTurnAssLampEnable();
    native int getYRSLongitAcce();
    native boolean init();
    native boolean removeListener(int a0);
    native boolean requestListener(CarControl.CarControlListener a0, int a1, int a2);
    native boolean resetDoorWindowSetting();
    native boolean resetFactoryData();
    native boolean resetLightSoundSetting();
    native boolean resetTPMS();
    native int setAtmosphereLampActual(int a0, int a1, int a2, int a3, int a4);
    native boolean setAtmosphereLampConfig(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7);
    native boolean setAtmosphereLampEnabled(int a0, boolean a1);
    native boolean setAtmosphereLampParam(int a0, int a1, int a2, int a3, int a4, int a5, int a6);
    native boolean setAtmosphereLampType(int a0);
    native boolean setAtmosphereLampValues(int a0, int a1, int a2);
    native boolean setBackDoorEnabled(boolean a0);
    native boolean setBackDoorOpenedHeight(int a0);
    native boolean setCarWindow(int a0, int a1);
    native boolean setCarWindowParkingState(boolean a0);
    native boolean setChargeEnable(boolean a0);
    native boolean setChargeParam(int a0, int a1);
    native boolean setChargePortEnabled(int a0, boolean a1);
    native boolean setDaytimeRunningLightEnabled(boolean a0);
    native boolean setFrontLightEnabled(boolean a0);
    native boolean setLogoLampEnable(boolean a0);
    native boolean setLowBeamDelay(int a0);
    native boolean setMFDPState(int a0, int a1);
    native boolean setMaintainModeEnable(boolean a0);
    native boolean setNaviCountryCode(int a0);
    native boolean setNaviCurrentRoadType(int a0);
    native boolean setNaviLocationData(int a0, int a1, int a2, int a3);
    native boolean setNaviSpeedLimit(int a0, int a1, int a2);
    native boolean setNaviTrigger(int a0);
    native boolean setOilFillerEnabled(boolean a0);
    native boolean setOutBackMirror(int a0, int a1);
    native boolean setOutSpeakersValue(int a0, int a1);
    native boolean setPowerHandle(boolean a0);
    native boolean setSeekLampType(int a0);
    native boolean setSunRoof(int a0);
    native boolean setSunRoofAutoCloseEnable(boolean a0);
    native boolean setSunShade(boolean a0);
    native boolean setTopLightEnabled(boolean a0);
    native boolean setTractionMode(boolean a0);
    native boolean setTurnAssLampEnable(boolean a0);
}
