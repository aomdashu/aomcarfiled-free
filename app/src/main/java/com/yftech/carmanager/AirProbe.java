package com.yftech.carmanager;

import android.util.Log;

import java.lang.reflect.Method;

/**
 * 空调接口可用性诊断 —— 一次跑完，把结论写进日志和设置页。
 *
 * <p>为什么需要这一层：搬 smali 之后有三道坎，任何一道过不去都表现为
 * "点了没反应"，而三道的排查方向完全不同：
 * <ol>
 *   <li><b>库没加载</b>（dlopen 失败）→ 路径/权限问题</li>
 *   <li><b>库加载了但符号找不到</b>（RegisterNatives 写死了原包名）→ 要把类名搬回
 *       {@code com.yftech.carmanager} 才能对上</li>
 *   <li><b>都通了但返回空/异常</b> → 可能 so 内部校验调用者 uid</li>
 * </ol>
 * 这三种情况如果只看到"不工作"，在车上根本没法查。所以把探测做成一步到位的诊断。
 */
public final class AirProbe {

    private static final String TAG = "YfAirProbe";

    private static volatile String sLast = "未探测";

    private AirProbe() { }

    /** 最近一次探测结论（设置页直接显示这一行）。 */
    public static String last() { return sLast; }

    /**
     * 跑一遍完整探测，返回人类可读的结论。
     *
     * <p>全程 try/catch：任何一步抛异常都记进结论，不让它带崩桌面进程。
     */
    public static String run() {
        StringBuilder sb = new StringBuilder();

        // 第 1 关：so 加载
        boolean loaded = AirConditionJNI.loaded();
        sb.append("库").append(loaded ? "已加载" : "未加载");
        if (!loaded) {
            sb.append("：").append(AirConditionJNI.loadError());
            sLast = sb.toString();
            Log.e(TAG, sLast);
            return sLast;
        }

        // 第 2 关：符号绑定（调用任一 native 方法看会不会 UnsatisfiedLinkError）
        String symErr = AirConditionJNI.probe();
        if (symErr != null) {
            sb.append(" · 符号未绑定：").append(symErr);
            sLast = sb.toString();
            Log.e(TAG, sLast);
            return sLast;
        }
        sb.append(" · 符号已绑定");

        // 第 3 关：真实读数
        try {
            AirCondition ac = AirCondition.getInstance();
            sb.append(" · 开关=").append(ac.isEnable());
            sb.append(" 温度FL=").append(ac.getTemperature(AirCondition.POSITION_FRONT_LEFT));
            sb.append(" 风量=").append(ac.getFrontFanSpeed());
            sb.append(" 循环=").append(ac.getCycleMode());
            sb.append(" PM2.5内=").append(ac.getPM2p5Value(AirCondition.PM2P5_POSITION_INNER));
        } catch (Throwable t) {
            sb.append(" · 读数异常：").append(t);
        }

        sLast = sb.toString();
        Log.i(TAG, sLast);
        return sLast;
    }

    /**
     * 逐个调用无参 native 方法，统计哪些符号真的绑上了。
     *
     * <p>这是"符号对不上"最直接的证据：
     * 如果全部抛 {@code UnsatisfiedLinkError: No implementation found}，说明 so 的
     * RegisterNatives 写死了原包名 {@code com.yftech.carmanager.AirConditionJNI}，
     * 我们的 {@code com.yftech.carmanager.AirConditionJNI} 对不上，
     * 需要把类搬回原包名。
     *
     * <p>只调无参的 int/boolean getter：它们没有副作用，调错了也就是读个值。
     * 带参数的 set 方法一概不碰，避免误改车上空调状态。
     */
    public static String symbolReport() {
        int ok = 0, fail = 0;
        String firstErr = null;
        AirConditionJNI jni = new AirConditionJNI();
        for (Method m : AirConditionJNI.class.getDeclaredMethods()) {
            if ((m.getModifiers() & java.lang.reflect.Modifier.NATIVE) == 0) continue;
            if (m.getParameterTypes().length != 0) continue;
            Class<?> rt = m.getReturnType();
            if (rt != int.class && rt != boolean.class) continue;
            try {
                m.setAccessible(true);
                m.invoke(jni);
                ok++;
            } catch (Throwable t) {
                fail++;
                if (firstErr == null) {
                    Throwable cause = t.getCause() != null ? t.getCause() : t;
                    firstErr = m.getName() + " -> " + cause.getClass().getSimpleName();
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("无参 native 符号 绑定").append(ok).append("个/失败").append(fail).append("个");
        if (firstErr != null) sb.append("，例如 ").append(firstErr);
        return sb.toString();
    }
}
