package cn.aomcarfiled;

import android.app.Activity;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

/**
 * m702：**debug 专用**的假播放器（release 变体不存在，见 app/src/debug/AndroidManifest.xml）。
 *
 * <h3>为什么需要它</h3>
 *
 * 歌词「换句重建 + 500ms 滚动」这两条分支，只有在播放进度真正推进时才走到。
 * 实测这台模拟器上唯一可用的播放器（酷我车机版）虽然 {@code AudioTrack state=started}
 * 确实在出声，但它上报的 {@code PlaybackState.position} 恒为 0、updated 时间戳冻结：
 *
 * <pre>
 *   state=3, position=0, updated=75054482   ← 隔 3 秒重读一模一样
 * </pre>
 *
 * {@code MediaBridge.nowPosition()} 因此推不动（轮询每次把外推值覆盖回 0），
 * 歌词索引恒定在第 0 句 —— 帧耗采样只能测到"静态歌词"，测不到滚动与换句。
 *
 * <h3>它怎么工作</h3>
 *
 * 建一个自己持有的 {@link MediaSession}，每 200ms 把 position 往前推 200ms
 * （60 秒循环），state 报 PLAYING。{@link cn.aomcarfiled.data.MediaBridge} 的轮询
 * 走 {@code MediaSessionManager.getActiveSessions}，看到的就是"一个在正常播放的会话"，
 * 于是歌词照常滚动 —— 被验证的是产品代码，不是替身。
 *
 * <h3>用法</h3>
 *
 * <pre>
 *   adb shell am start -n cn.aomcarfiled/.DebugMediaStubActivity
 *   adb shell am force-stop cn.aomcarfiled    // 收工
 * </pre>
 *
 * 起来之后自己 finish()，会话留在静态字段里继续上报；进程被 HOME 保活，
 * 所以桌面歌词卡能看到它。**故意不播音频**：验证的是歌词排版与滚动，不是声音。
 */
public class DebugMediaStubActivity extends Activity {

    private static final String TAG = "aomcarfiled.DebugMedia";
    private static final long DURATION_MS = 60_000L;
    private static final long TICK_MS = 200L;

    /*
     * 静态持有：Activity finish 之后会话要继续活着。进程被系统回收时一起没，
     * 这正是我们要的语义（不需要跨进程持久化）。
     */
    private static MediaSession session;
    private static Handler handler;
    private static long startedAt;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (session == null) return;
            long pos = (SystemClock.elapsedRealtime() - startedAt) % DURATION_MS;
            PlaybackState st = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_SEEK_TO)
                    .setState(PlaybackState.STATE_PLAYING, pos, 1f,
                            SystemClock.elapsedRealtime())
                    .build();
            session.setPlaybackState(st);
            Log.d(TAG, "pos=" + pos);
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (session == null) {
            session = new MediaSession(this, "aom-debug-player");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                    | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setMetadata(new MediaMetadata.Builder()
                    // 歌名与 sdcard 上的测试 LRC 同名，走 LyricsRepo 的本地命中路径
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "天龙八部之宿敌")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, DURATION_MS)
                    .build());
            session.setActive(true);
            handler = new Handler(Looper.getMainLooper());
            startedAt = SystemClock.elapsedRealtime();
            handler.post(tick);
            Log.d(TAG, "session started");
        } else {
            Log.d(TAG, "session already running");
        }
        finish();
    }
}
