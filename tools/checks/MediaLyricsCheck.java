import cn.aomcarfiled.data.LyricPolicy;
import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.data.MediaBridge;

import java.lang.reflect.Method;

/** 离线回归真实媒体状态比较、歌词请求生命周期与通知元数据过滤。 */
public final class MediaLyricsCheck {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        MediaBridge.State before = new MediaBridge.State();
        before.available = before.permitted = before.playing = true;
        before.title = "歌名";
        before.artist = "歌手";
        before.pkg = "player";
        MediaBridge.State after = new MediaBridge.State();
        after.available = after.permitted = after.playing = true;
        after.title = "歌名";
        after.artist = "歌手";
        after.pkg = "player";
        Method same = MediaBridge.State.class.getDeclaredMethod("sameAs", MediaBridge.State.class);
        same.setAccessible(true);
        check((Boolean) same.invoke(before, after), "相同媒体快照无需刷新");
        after.duration = 210000L;
        check(!(Boolean) same.invoke(before, after), "曲名不变但补齐时长仍需刷新");
        before.duration = 210000L;
        after.position = 3000L;
        check((Boolean) same.invoke(before, after), "单纯播放进度推进保留轻量更新路径");

        LyricsRepo.State state = new LyricsRepo.State();
        String a = "歌A|歌手|210000", b = "歌B|歌手|180000";
        int first = state.beginRequest(a, false);
        check(state.fetching && state.accepts(first, a), "当前请求可以提交歌词");
        state.lines = LyricsRepo.parseLrc("[00:01]已下载歌词");
        state.sourceLabel = "来源";
        state.versionTag = "版本";
        state.versionCount = 2;
        state.hide();
        check(state.hidden && !state.fetching && state.lines == null
                && state.sourceLabel.isEmpty() && state.versionCount == 0,
                "隐藏立即清词、词源和候选状态");
        check(!state.accepts(first, a), "隐藏后到达的成功回包不能恢复歌词");
        check(state.beginVersionRequest() == -1 && state.hidden,
                "隐藏状态不能绕过开关下载另一版本");
        state.restart();
        check(!state.hidden && !state.fetching && !a.equals(state.songKey),
                "取消隐藏清理已处理键，允许为同一首重新取词");
        int restored = state.beginRequest(a, false);
        check(state.accepts(restored, a) && !state.accepts(first, a),
                "同一首恢复的新请求有效，隐藏前的旧回包仍失效");
        int secondSong = state.beginRequest(b, false);
        check(!state.accepts(restored, a) && state.accepts(secondSong, b),
                "快速切歌不会把上一首的歌词回写到当前歌");
        int version = state.beginVersionRequest();
        check(!state.accepts(secondSong, b) && state.accepts(version, b),
                "选版本后原搜索请求不能覆盖用户版本");
        state.hide();
        check(!state.accepts(version, b), "换版本请求也服从随后发生的隐藏操作");
        int hiddenSong = state.beginRequest(a, true);
        check(state.hidden && !state.fetching && !state.accepts(hiddenSong, a),
                "回到持久隐藏歌单中的曲目不发起或接收歌词请求");

        check(pick("歌手", "专辑", "").isEmpty(), "普通媒体通知的歌手和专辑不当歌词");
        check(pick(" 歌手 ", "", "").isEmpty(), "歌手字段前后空格不影响过滤");
        check(pick("歌名", "", "").isEmpty(), "通知中的曲名不能占用歌词位");
        check(pick("歌手", "下一句歌词", "").equals("下一句歌词"),
                "过滤歌手后继续查找真正的副标题歌词");
        check(pick("正文歌词", "副标题歌词", "滚动歌词").equals("滚动歌词"),
                "真实 ticker 歌词保留原优先级");
        check(pick("正文歌词", "", "正在播放：歌名").equals("正文歌词"),
                "状态 ticker 不会挡住正文歌词");
        check(pick("01:23/04:05", "真正歌词", "").equals("真正歌词"),
                "时间进度文案不当歌词");
        check(pick("我想念歌手唱过的歌", "", "").equals("我想念歌手唱过的歌"),
                "包含歌手名字的真正歌词不误删");
        check(LyricPolicy.pick("歌名", "Singer", "专辑", "歌名", "singer", "", "").isEmpty(),
                "英文歌手的大小写差异不当歌词");
        check(LyricPolicy.pick(null, null, null, null, null, null, null).isEmpty(),
                "空通知字段安全降级");

        System.out.println("SUMMARY medialyrics " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    private static String pick(String text, String sub, String ticker) {
        return LyricPolicy.pick("歌名", "歌手", "专辑", "歌名", text, sub, ticker);
    }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
