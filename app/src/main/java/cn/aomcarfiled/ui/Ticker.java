package cn.aomcarfiled.ui;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;

/**
 * 全局心跳。
 *
 * 为什么不让每个组件自己 postDelayed：6 个组件各自 1s 重绘就是 6 个定时器，
 * 车机上常年运行会积出唤醒次数。统一一个 1s tick，组件自己决定要不要 invalidate。
 *
 * 用 SystemClock.elapsedRealtime() 而不是 currentTimeMillis()：改系统时间不会让时钟乱跳。
 */
public final class Ticker {

    public interface Listener {
        /** @param nowElapsed SystemClock.elapsedRealtime() */
        void onTick(long nowElapsed);
    }

    private static final ArrayList<Listener> S = new ArrayList<>();
    private static Handler sHandler;
    private static boolean sRunning;
    private static long sInterval = 1000L;

    private static final Runnable LOOP = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            // 反向拷贝：回调里可能 add/remove
            Listener[] ls;
            synchronized (S) {
                ls = S.toArray(new Listener[0]);
            }
            for (Listener l : ls) {
                try {
                    l.onTick(now);
                } catch (Throwable ignore) {
                    // 单个组件异常不能拖垮整条心跳
                }
            }
            if (sRunning) sHandler.postDelayed(this, sInterval);
        }
    };

    private Ticker() {}

    public static void add(Listener l) {
        synchronized (S) {
            if (S.contains(l)) return;
            S.add(l);
        }
        ensureRunning();
    }

    public static void remove(Listener l) {
        synchronized (S) {
            S.remove(l);
        }
    }

    private static void ensureRunning() {
        if (sRunning) return;
        sRunning = true;
        sHandler = new Handler(Looper.getMainLooper());
        sHandler.post(LOOP);
    }

    /** Activity 不可见时停表，省电。 */
    public static void pause() {
        sRunning = false;
        if (sHandler != null) sHandler.removeCallbacks(LOOP);
    }

    public static void resume() {
        if (sRunning) return;
        ensureRunning();
    }
}
