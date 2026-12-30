package com.yftech.carmanager;

/**
 * 远峰车辆设置 JNI 桥 —— 从原车 VehicleCenter.odex 反编译还原（m347）。
 *
 * <p>方法名/参数/返回值与原类逐字一致：JNI 符号按名字查找，差一个字符就绑不上。
 * 包名保持 {@code com.yftech.carmanager}（与 CarControl 同样做法，已实证可加载）。
 *
 * <p>只为读车控原生亮度（{@link #getBrightness()}）而搬。set* 一概不搬，避免误改车上设置。
 */
final class CarSetupJNI {

    private static volatile boolean sLoaded;
    private static volatile String sLoadError = "未尝试";

    static {
        try {
            System.loadLibrary("carservice2-jni");
            sLoaded = true;
        } catch (Throwable t) {
            sLoadError = "loadLibrary: " + t;
            try {
                System.load("/system/lib/libcarservice2-jni.so");
                sLoaded = true;
                sLoadError = "";
            } catch (Throwable t2) {
                sLoadError = sLoadError + " | System.load: " + t2;
            }
        }
    }

    static boolean loaded() { return sLoaded; }

    static String loadError() { return sLoadError; }

    native boolean deInit();
    native boolean getAEBEnable();
    native boolean getASSEnable();
    native boolean getAutoCloseWindowEnable();
    native boolean getAutoHoldEnable();
    native boolean getAutoUnlockEnable();
    native boolean getBSDAndLCAEnable();
    native int getBrightness();
    native int getBrightnessByDisplayMode(int a0);
    native int getCarLampDelay();
    native boolean getCentralLockEnable();
    native boolean getChairMemoPosEnable();
    native boolean getChildLockEnable();
    native int getDefaultParkMode();
    native boolean getDesignatedDrivingEnable();
    native int getDesignatedDrivingSpeed();
    native boolean getDisplayAutoEnable();
    native int getDisplayMode();
    native int getEPSMode();
    native boolean getEPSSettingEnable();
    native int getESCMode();
    native boolean getFCWEnable();
    native int getFCWSensitivity();
    native boolean getFRAAEnable();
    native boolean getFaceRecognitionEnable();
    native int getFollowLampDelay();
    native boolean getFrontNozzleHeatEnable();
    native boolean getHDCEnable();
    native int getLDWMode();
    native int getLDWSensitivity();
    native boolean getLSEBEnable();
    native boolean getLongDistanceModeEnable();
    native boolean getODWEnable();
    native boolean getOutNoiseSimulateEnable();
    native boolean getParalieEnable();
    native boolean getPassengerAirbagEnable();
    native boolean getPeristalsisModeEnable();
    native boolean getRBEnable();
    native boolean getRCOLWEnable();
    native boolean getRTCAEnable();
    native boolean getRWEnable();
    native int getRearviewMirrorMode();
    native int getRemoteKeyUnlockMode();
    native boolean getSDWEnable();
    native int getSeatHeatLevel(int a0);
    native int getSeatMassLevel(int a0);
    native int getSeatVentiLevel(int a0);
    native boolean getTSREnable();
    native boolean getValetParkingEnable();
    native int getValetParkingSpeed();
    native int getWelcomeLampDelay();
    native boolean getWirelessChargeEnable();
    native boolean getWirelessChargeState();
    native boolean init();
    native boolean removeListener(int a0);
    native boolean requestListener(CarSetup.CarSetupListener a0, int a1, int a2);
    native boolean sendMediaVolume(int a0);
    native boolean setAEBEnable(boolean a0);
    native boolean setASSEnable(boolean a0);
    native boolean setAutoCloseWindowEnable(boolean a0);
    native boolean setAutoHoldEnable(boolean a0);
    native boolean setAutoUnlockEnable(boolean a0);
    native boolean setBSDAndLCAEnable(boolean a0);
    native boolean setBrightness(int a0);
    native boolean setBrightnessByDisplayMode(int a0, int a1);
    native boolean setCarLampDelay(int a0);
    native boolean setCentralLockEnable(boolean a0);
    native boolean setChairMemoPosEnable(boolean a0);
    native boolean setChildLockEnable(boolean a0);
    native boolean setDefaultParkMode(int a0);
    native boolean setDesignatedDrivingEnable(boolean a0);
    native boolean setDesignatedDrivingSpeed(int a0);
    native boolean setDisplayAutoEnable(boolean a0);
    native boolean setDisplayMode(int a0);
    native boolean setEPSMode(int a0);
    native boolean setESCMode(int a0);
    native boolean setFCWEnable(boolean a0);
    native boolean setFCWSensitivity(int a0);
    native boolean setFRAAEnable(boolean a0);
    native boolean setFaceRecognitionEnable(boolean a0);
    native boolean setFollowLampDelay(int a0);
    native boolean setFrontNozzleHeatEnable(boolean a0);
    native boolean setHDCEnable(boolean a0);
    native boolean setLDWMode(int a0);
    native boolean setLDWSensitivity(int a0);
    native boolean setLSEBEnable(boolean a0);
    native boolean setLongDistanceModeEnable(boolean a0);
    native boolean setODWEnable(boolean a0);
    native boolean setOutNoiseSimulateEnable(boolean a0);
    native boolean setParalieEnable(boolean a0);
    native boolean setPassengerAirbagEnable(boolean a0);
    native boolean setPeristalsisModeEnable(boolean a0);
    native boolean setRBEnable(boolean a0);
    native boolean setRCOLWEnable(boolean a0);
    native boolean setRTCAEnable(boolean a0);
    native boolean setRWEnable(boolean a0);
    native boolean setRearviewMirrorMode(int a0);
    native boolean setRemoteKeyUnlockMode(int a0);
    native boolean setSDWEnable(boolean a0);
    native boolean setSeatHeatLevel(int a0, int a1);
    native boolean setSeatMassLevel(int a0, int a1);
    native boolean setSeatVentiLevel(int a0, int a1);
    native boolean setTSREnable(boolean a0);
    native boolean setValetParkingEnable(boolean a0);
    native boolean setValetParkingSpeed(int a0);
    native boolean setWelcomeLampDelay(int a0);
    native boolean setWirelessChargeEnable(boolean a0);
}
