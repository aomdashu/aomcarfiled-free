package cn.aomcarfiled.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 在线歌词仓库（M5）。
 *
 * 三条铁律，全都写在验收口径里：
 *  · **只发歌名/歌手/时长** —— 隐私边界。搜出来靠时长匹配（±durToleranceMs），
 *    不上传设备标识，不碰任何会员/登录态；
 *  · **规则外置成 assets/lyric_rules.json** —— 接口非官方、随时会变，改端点
 *    改字段路径只动 JSON，不改代码。引擎只认 schema：search（一次请求出候选列表）
 *    + lyric（直取 or versions→download 两段，酷狗那种多版本流程）；
 *  · **失败静默降级到"本地无歌词"** —— 断网/404/超时/字段变了都只是这一首没词，
 *    UI 永远没有错误态，下一首自愈。
 *
 * 2G 红线：单后台线程（Executors.newSingleThreadExecutor），只在换歌时发起网络，
 * LRC 进内存的 ArrayList，不做磁盘缓存不做常驻连接；回调统一 post 到主线程。
 *
 * "本地"滚动：整首 LRC 一次拿回，滚动只查 MediaBridge.nowPosition()（见
 * lineAt），不依赖任何在线接口在线。
 */
public final class LyricsRepo {

    /** 一行歌词。t = 行起点 ms（已按时间升序）。 */
    public static final class Line {
        public final long t;
        public final String s;
        Line(long t, String s) { this.t = t; this.s = s; }

        /** m596：给"整句词"（通知词）造一条临时 Line，桌面/负一屏共用渲染器要用。 */
        public static Line of(long t, String s) {
            return new Line(t, s == null ? "" : s);
        }
    }

    /** 换版本菜单里的一行：一个来源的一个候选。 */
    public static final class Version {
        public final String sourceId, sourceLabel, title, artist;
        public final long durMs;
        final Map<String, String> vars;   // 下载模板的变量（id / vextra / hash…）
        Version(String sid, String sl, String t, String a, long d, Map<String, String> v) {
            sourceId = sid; sourceLabel = sl; title = t; artist = a; durMs = d; vars = v;
        }
    }

    public static final class State {
        public String songKey = "";      // 锁定的歌（title|artist|dur）
        public String sourceLabel = "";  // 当前词的来源（"酷狗"…）
        public String versionTag = "";   // 正在用的具体版本（sourceId+标题），换版本菜单的"正在用"标记
        public List<Line> lines = null;  // null = 没词（含失败/未取/被隐藏）
        public boolean fetching;
        public boolean hidden;           // 这首在用户的"不显示"歌单里
        public int versionCount;         // 可换的版本数（菜单角标用）
        private int generation;

        /** 隐藏、恢复、切歌各自换代，旧网络请求即使成功也不能覆盖用户的新选择。 */
        public int beginRequest(String key, boolean hide) {
            generation++;
            songKey = key;
            hidden = hide;
            fetching = !hide;
            versionCount = 0;
            clearLines();
            return generation;
        }

        public int beginVersionRequest() {
            if (hidden) return -1;
            generation++;
            fetching = true;
            clearLines();
            return generation;
        }

        public boolean accepts(int request, String key) {
            return request == generation && !hidden && songKey.equals(key);
        }

        public void hide() {
            generation++;
            hidden = true;
            fetching = false;
            versionCount = 0;
            clearLines();
        }

        public void restart() {
            generation++;
            hidden = false;
            fetching = false;
            // 同一首恢复后必须重新取词，不能继续命中 maybeFetch 的已处理键。
            songKey = "";
            versionCount = 0;
            clearLines();
        }

        private void clearLines() {
            lines = null;
            sourceLabel = "";
            versionTag = "";
        }
    }

    public interface Listener { void onLyricsChanged(); }

    private static final State S = new State();
    private static final List<Listener> LS = new ArrayList<>();
    // m730：2 线程 daemon 池替代单线程，避免切歌时新曲被上一首超时请求阻塞在队列里。
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "lyrics-fetch");
        t.setDaemon(true);
        return t;
    });
    // m730：轻量内存 LRU 缓存（最多 16 首，仅存解析后的行列表），回放/切回近期歌曲零等待。
    private static final int CACHE_MAX = 16;
    private static final class CachedLyric {
        final List<Line> lines;
        final String sourceLabel;
        final String versionTag;
        CachedLyric(List<Line> lines, String sourceLabel, String versionTag) {
            this.lines = lines;
            this.sourceLabel = sourceLabel;
            this.versionTag = versionTag;
        }
    }
    private static final Map<String, CachedLyric> CACHE =
            new java.util.LinkedHashMap<String, CachedLyric>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, CachedLyric> eldest) {
                    return size() > CACHE_MAX;
                }
            };
    /**
     * 主线程 Handler 惰性创建 —— 不能放 <clinit>：tools/checks 的 LrcCheck 在 JVM 上
     * 直跑本类，静态初始化一碰 Looper 就会撞 android.jar 的桩（"Stub!"）。
     * fire() 首次调用才建，纯逻辑用例永远走不到那里。
     */
    private static Handler MAIN;
    /** 本会话内"这首歌用户选过哪个版本"：songKey → version 标识。 */
    private static final Map<String, String> PICKED = new HashMap<>();
    private static JSONObject sRules;
    private static List<Version> sVersions = Collections.emptyList();

    private LyricsRepo() {}

    public static State state() { return S; }

    /**
     * m362：冷启动时 MediaSession 还没连上（position==0）时，从偏好快照推算的歌词位置。
     * -1 = 没有可用快照；一旦 MediaBridge 给了真实位置就不再用它。
     */
    private static long sRestoredPos = -1;
    private static long sRestoredAt;
    private static String sRestoredKey = "";

    /** 给 LyricWidget 取位置：有真实 position 时它自己会传，这里只提供降级值。 */
    public static long restoredPosition(MediaBridge.State st) {
        if (st.position > 0 || sRestoredPos < 0) return -1;
        String key = st.title + "|" + st.artist;
        if (!key.equals(sRestoredKey)) return -1;
        // 快照给的是恢复那一刻的位置，之后按真实时间外推，别停在那句不动。
        return sRestoredPos + (android.os.SystemClock.elapsedRealtime() - sRestoredAt);
    }

    /** 只在每首歌第一次进入 maybeFetch 时尝试恢复一次。 */
    private static boolean sRestoreTried;
    private static void tryRestorePosition(Context c, MediaBridge.State st) {
        if (sRestoreTried || st.position > 0 || st.title.length() == 0) return;
        sRestoreTried = true;
        try {
            LyricTimePolicy.Pos p = LyricTimePolicy.decodePos(Prefs.lyricPosition(c));
            long est = LyricTimePolicy.restorePos(p, st.title + "|" + st.artist,
                    System.currentTimeMillis(), st.duration);
            if (est >= 0) {
                sRestoredPos = est;
                sRestoredAt = android.os.SystemClock.elapsedRealtime();
                sRestoredKey = st.title + "|" + st.artist;
            }
        } catch (Throwable ignore) {
        }
    }

    public static void addListener(Listener l) {
        synchronized (LS) { if (!LS.contains(l)) LS.add(l); }
    }

    public static void removeListener(Listener l) {
        synchronized (LS) { LS.remove(l); }
    }

    /** 广播状态变化。名字不能叫 notify —— Object.notify() 是 static 语境下的死坑。 */
    private static void fire() {
        if (MAIN == null) MAIN = new Handler(Looper.getMainLooper());
        Listener[] ls;
        synchronized (LS) { ls = LS.toArray(new Listener[0]); }
        MAIN.post(() -> {
            for (Listener l : ls) {
                try { l.onLyricsChanged(); } catch (Throwable ignore) { }
            }
        });
    }

    // ------------------------------------------------------------ 取词流程

    /**
     * 心跳入口（LyricWidget / 菜园 tick 里调）：歌变了就异步重取。
     * 同一首只取一轮；切歌可立即使上一首的慢网请求失效。
     */
    public static void maybeFetch(Context c) {
        MediaBridge.State st = MediaBridge.state();
        if (!st.available || st.title.length() == 0) return;
        tryRestorePosition(c, st);   // m362：无真实位置时从快照接着唱
        String key = st.title + "|" + st.artist + "|" + st.duration;
        final int request;
        final boolean hidden;
        synchronized (S) {
            if (key.equals(S.songKey)) return;
            hidden = isHidden(c, key);
            request = S.beginRequest(key, hidden);
            resetLineHysteresis();   // m365：换歌重置行滞回，别沿用上一首的索引
        }
        sVersions = Collections.emptyList();
        fire();
        if (hidden) return;
        final Context app = c.getApplicationContext();
        // MediaBridge 的 State 会原地更新；后台必须用本次请求的曲目快照。
        final String title = st.title, artist = st.artist, picked = PICKED.get(key);
        final long duration = st.duration;
        POOL.execute(() -> fetchAll(app, key, title, artist, duration, picked, request));
    }

    /** 后台线程：逐源搜索 → 汇总版本 → 按"已选 > 时长最接近"下载一首。 */
    private static void fetchAll(Context app, String key, String title, String artist,
                                 long want, String pickedId, int request) {
        if (!isCurrentRequest(request, key)) return;
        // m730：优先命中近期内存 LRU 缓存（回放/切回零延迟），手动指定版本时跳过以按新版本取词。
        if (pickedId == null) {
            CachedLyric cached;
            synchronized (CACHE) { cached = CACHE.get(key); }
            if (cached != null && !cached.lines.isEmpty()) {
                synchronized (S) {
                    if (!S.accepts(request, key)) return;
                    S.lines = cached.lines;
                    S.sourceLabel = cached.sourceLabel;
                    S.versionTag = cached.versionTag;
                    S.versionCount = 0;
                    S.fetching = false;
                }
                fire();
                return;
            }
        }
        // m364（P4）：先扫本地缓存——播放器早下载好了歌词，离线零延迟；
        // 只有本地找不到才联网。扫描在后台线程，命中后仍用 accepts 校验防切歌旧请求回写。
        try {
            java.io.File ext = android.os.Environment.getExternalStorageDirectory();
            // m560：自定义歌词目录优先（歌名.lrc / 歌名-歌手.lrc 精确命中），再回落播放器缓存。
            String local = LocalLrcScanner.findAnyWithDir(
                    ext == null ? "/sdcard" : ext.getAbsolutePath(),
                    title, artist, Prefs.lyricDir(app));
            if (local != null) {
                // m656：歌词源开头的「歌名 - 歌手」元数据行不占歌词位。
                List<Line> localLines = LyricMetaPolicy.stripLeadingMeta(parseLrc(local), title, artist);
                if (!localLines.isEmpty()) {
                    synchronized (CACHE) { CACHE.put(key, new CachedLyric(localLines, "本地缓存", "local")); }
                    synchronized (S) {
                        if (!S.accepts(request, key)) return;
                        S.lines = localLines;
                        S.sourceLabel = "本地缓存";
                        S.versionTag = "local";
                        S.versionCount = 0;
                        S.fetching = false;
                    }
                    fire();
                    return;
                }
            }
        } catch (Throwable ignore) {
            // 本地扫描失败不能挡住联网取词
        }
        List<Version> all = new ArrayList<>();
        String kwTpl = optString(sRules(app), "keyword", "{artist} {title}");
        long tol = optLong(sRules(app), "durToleranceMs", 3000);
        String kw = tpl(kwTpl, kv(
                "artist", artist.length() > 0 ? artist : "",
                "title", title));
        try { kw = URLEncoder.encode(kw, "UTF-8"); } catch (Throwable ignore) { }

        JSONArray srcs = sRules(app).optJSONArray("sources");
        final String pickedId2 = pickedId;
        List<Line> lines = null;
        Version used = null;
        if (srcs != null) {
            // m730：按源早返回——首家命中有效歌词立即上屏并停止后续源搜索，
            // 不再等全部源与多版本列表都请求完才开始下载第一份歌词。
            // 用户手动选过某源版本时仍优先走完整收集以便精准命中。
            for (int i = 0; i < srcs.length(); i++) {
                if (!isCurrentRequest(request, key)) return;
                JSONObject src = srcs.optJSONObject(i);
                if (src == null || !src.optBoolean("enabled", false)) continue;
                List<Version> one = new ArrayList<>();
                try {
                    collectVersions(app, src, kw, want, tol, one);
                } catch (Throwable t) {
                    // 单源失败不拖垮别的源：这一家这轮没词而已
                }
                if (one.isEmpty()) continue;
                all.addAll(one);
                if (pickedId2 != null) continue;
                Collections.sort(one, (a, b) ->
                        Long.compare(Math.abs(a.durMs - want), Math.abs(b.durMs - want)));
                for (Version v : one) {
                    if (!isCurrentRequest(request, key)) return;
                    lines = download(app, v);
                    if (lines != null) lines = LyricMetaPolicy.stripLeadingMeta(lines, title, artist);
                    if (lines != null && !lines.isEmpty()) { used = v; break; }
                }
                if (used != null) break;
            }
        }
        if (used == null && !all.isEmpty() && pickedId2 != null) {
            List<Version> sorted = new ArrayList<>(all);
            Collections.sort(sorted, (a, b) -> {
                boolean pa = (a.sourceId + ":" + a.title + ":" + a.artist).equals(pickedId2);
                boolean pb = (b.sourceId + ":" + b.title + ":" + b.artist).equals(pickedId2);
                if (pa != pb) return pa ? -1 : 1;
                return Long.compare(Math.abs(a.durMs - want), Math.abs(b.durMs - want));
            });
            for (Version v : sorted) {
                if (!isCurrentRequest(request, key)) return;
                lines = download(app, v);
                if (lines != null) lines = LyricMetaPolicy.stripLeadingMeta(lines, title, artist);
                if (lines != null && !lines.isEmpty()) { used = v; break; }
            }
        }
        if (!isCurrentRequest(request, key)) return;
        if (used != null) {
            String tag = used.sourceId + ":" + used.title + ":" + used.artist;
            synchronized (CACHE) { CACHE.put(key, new CachedLyric(lines, used.sourceLabel, tag)); }
        }
        synchronized (S) {
            if (!S.accepts(request, key)) return;
            sVersions = all;
            S.fetching = false;
            S.versionCount = all.size();
            if (used != null) {
                S.lines = lines;
                S.sourceLabel = used.sourceLabel;
                S.versionTag = used.sourceId + ":" + used.title + ":" + used.artist;
            }
        }
        if (used == null) {
            android.util.Log.i("leghome.Lyrics", "no lrc for [" + title + "] candidates=" + all.size());
        }
        fire();
    }

    private static boolean isCurrentRequest(int request, String key) {
        synchronized (S) { return S.accepts(request, key); }
    }

    /** 一家源：搜索（一次）→ 时长过滤 → （酷狗型）再列版本。 */
    private static void collectVersions(Context app, JSONObject src, String kw,
                                        long want, long tol, List<Version> out) {
        JSONObject se = src.optJSONObject("search");
        if (se == null) return;
        String body = http(tpl(se.optString("url"), kv("kw", kw)), headers(se));
        if (body == null) return;
        JSONArray items = walkArr(body, se.optString("items", ""));
        if (items == null) return;

        String idF = se.optString("id", "id"), tF = se.optString("title", "title"),
                aF = se.optString("artist", "artist"), dF = se.optString("duration", "");
        String unit = se.optString("durationUnit", "ms");
        String strip = se.optString("idStrip", "");
        boolean direct = src.optJSONObject("lyric").optString("url", "").length() > 0;

        int taken = 0;
        for (int i = 0; i < items.length() && taken < 8; i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String id = str(it, idF); if (strip.length() > 0 && id.startsWith(strip)) {
                id = id.substring(strip.length());
            }
            String t = str(it, tF), a = str(it, aF);
            long d = dF.length() == 0 ? 0 : optLong(it, dF, 0);
            if ("s".equals(unit)) d *= 1000L;
            if (want > 0 && d > 0 && Math.abs(d - want) > tol) continue;
            Map<String, String> vars = kv("id", id, "durMs", String.valueOf(d));
            if (direct) {
                // 直取型：候选本身就是版本
                out.add(new Version(src.optString("id"), src.optString("label"),
                        t, a, d, vars));
                taken++;
            } else {
                // 酷狗型：候选要再查一遍版本列表（一个 hash 可能配多张 LRC）
                JSONObject ly = src.optJSONObject("lyric");
                JSONObject vs = ly.optJSONObject("versions");
                if (vs == null) continue;
                String vbody = http(tpl(vs.optString("url"), vars), headers(vs));
                JSONArray cand = vbody == null ? null : walkArr(vbody, vs.optString("items", ""));
                if (cand == null) continue;
                for (int j = 0; j < cand.length() && taken < 8; j++) {
                    JSONObject cv = cand.optJSONObject(j);
                    if (cv == null) continue;
                    Map<String, String> v2 = new HashMap<>(vars);
                    v2.put("vid", str(cv, vs.optString("id", "id")));
                    v2.put("vextra", str(cv, vs.optString("extra", "")));
                    v2.put("vtitle", str(cv, vs.optString("title", tF)));
                    v2.put("vartist", str(cv, vs.optString("artist", aF)));
                    out.add(new Version(src.optString("id"), src.optString("label"),
                            v2.get("vtitle").length() > 0 ? v2.get("vtitle") : t,
                            v2.get("vartist").length() > 0 ? v2.get("vartist") : a,
                            d, v2));
                    taken++;
                }
            }
        }
    }

    /** 下载一个版本的 LRC 并解析。失败返回 null（静默）。 */
    private static List<Line> download(Context app, Version v) {
        try {
            JSONArray srcs = sRules(app).optJSONArray("sources");
            JSONObject src = null;
            for (int i = 0; i < srcs.length(); i++) {
                JSONObject s = srcs.optJSONObject(i);
                if (s != null && v.sourceId.equals(s.optString("id"))) { src = s; break; }
            }
            if (src == null) return null;
            JSONObject ly = src.optJSONObject("lyric");
            JSONObject step = ly.optJSONObject("download");
            if (step == null) step = ly;                       // 直取型
            String body = http(tpl(step.optString("url"), v.vars), headers(step));
            if (body == null) return null;
            String type = step.optString("type", "text");
            String lrc;
            if ("lrclist".equals(type)) {
                return fromLrcList(walkArr(body, step.optString("lrc", "")));
            }
            String raw = walkStr(body, step.optString("lrc", ""));
            if (raw == null || raw.length() == 0) return null;
            if ("base64".equals(type)) {
                raw = new String(Base64.decode(raw, Base64.DEFAULT), "UTF-8");
            }
            lrc = raw;
            List<Line> lines = parseLrc(lrc);
            if (lines.isEmpty()) {
                android.util.Log.i("leghome.Lyrics", "parse empty! raw head: "
                        + lrc.substring(0, Math.min(80, lrc.length())).replace('\n', ' '));
            }
            return lines.isEmpty() ? null : lines;
        } catch (Throwable t) {
            android.util.Log.i("leghome.Lyrics", "dl err: " + t);
            return null;
        }
    }

    // ------------------------------------------------------------ 公开操作

    /** 换版本菜单的数据。异步重列（打开菜单时先给缓存的，回来刷新）。 */
    public static List<Version> versions() { return sVersions; }

    public static void pickVersion(Context c, Version v) {
        final int request;
        final String key;
        synchronized (S) {
            if (S.hidden) return;
            key = S.songKey;
            request = S.beginVersionRequest();
        }
        fire();
        PICKED.put(key, v.sourceId + ":" + v.title + ":" + v.artist);
        final Context app = c.getApplicationContext();
        POOL.execute(() -> {
            if (!isCurrentRequest(request, key)) return;
            List<Line> lines = download(app, v);
            synchronized (S) {
                if (!S.accepts(request, key)) return;
                S.fetching = false;
                if (lines != null && !lines.isEmpty()) {
                    S.lines = lines;
                    S.sourceLabel = v.sourceLabel;
                    S.versionTag = v.sourceId + ":" + v.title + ":" + v.artist;
                }
            }
            fire();
        });
    }

    /** "这首不显示"：持久歌单（title|artist 键，50 首封顶）。 */
    public static void hideThis(Context c) {
        String key = S.songKey;
        String cur = Prefs.lyricHidden(c);
        if (key.length() == 0 || containsHidden(cur, key)) return;
        List<String> l = new ArrayList<>();
        for (String s : cur.split("\n")) if (s.length() > 0) l.add(s);
        l.add(key);
        while (l.size() > 50) l.remove(0);
        StringBuilder sb = new StringBuilder();
        for (String s : l) sb.append(s).append('\n');
        Prefs.setLyricHidden(c, sb.toString());
        synchronized (S) { S.hide(); }
        sVersions = Collections.emptyList();
        fire();
    }

    public static void unhideThis(Context c) {
        String key = S.songKey;
        String cur = Prefs.lyricHidden(c);
        if (key.length() == 0) return;
        StringBuilder sb = new StringBuilder();
        for (String s : cur.split("\n")) {
            if (s.length() > 0 && !s.equals(key)) sb.append(s).append('\n');
        }
        Prefs.setLyricHidden(c, sb.toString());
        synchronized (S) { S.restart(); }
        sVersions = Collections.emptyList();
        fire();
        maybeFetch(c);
    }

    public static void nudgeOffset(Context c, int stepMs) {
        sRestoredPos = -1;   // m362：用户手动对时后不再用旧快照位置
        Prefs.setLyricOffsetMs(c, Prefs.lyricOffsetMs(c) + stepMs);
        fire();     // 刷新"当前 +xxx ms"的菜单文案
    }

    private static boolean containsHidden(String joined, String key) {
        for (String s : joined.split("\n")) if (s.equals(key)) return true;
        return false;
    }

    private static boolean isHidden(Context c, String key) {
        return containsHidden(Prefs.lyricHidden(c), key);
    }

    // ------------------------------------------------------------ 滚动定位（纯逻辑，checks 可测）

    /** 当前播放到的行。posMs 已含用户对时偏移（调用方传 position - offset）。 */
    public static int lineAt(List<Line> lines, long posMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int lo = 0, hi = lines.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).t <= posMs) { ans = mid; lo = mid + 1; }
            else hi = mid - 1;
        }
        return ans;
    }

    /**
     * m365：带滞回的行定位——相邻行切换 <1.2s 时保持上一句，防边界反复跳。
     * 状态集中在这里，两个消费点（桌面卡/负一屏）共用，避免各记一份不同步。
     */
    private static int sStableLine = -1;
    private static long sStableChangedAt;
    private static long sStableSongAt = -1;

    public static int lineAtStable(List<Line> lines, long posMs, long nowMs) {
        int idx = lineAt(lines, posMs);
        if (idx < 0) { sStableLine = -1; return -1; }
        if (idx == sStableLine) return idx;
        boolean keep = LyricTimePolicy.keepPreviousLine(sStableLine >= 0, nowMs,
                sStableChangedAt, LyricTimePolicy.LINE_SWITCH_MIN_MS);
        if (keep && sStableLine >= 0 && sStableLine < lines.size()) return sStableLine;
        sStableLine = idx;
        sStableChangedAt = nowMs;
        return idx;
    }

    /** 换歌时重置滞回状态，防新歌沿用上一句的索引。 */
    public static void resetLineHysteresis() {
        sStableLine = -1;
        sStableChangedAt = 0;
    }

    /**
     * 解析 LRC：[mm:ss.xx]（可多标签——副歌重复段的同一句词挂多个时间点），
     * 忽略 ti/ar/by/offset 元数据行，内容为空的行不进列表。
     * 第一版只吃行首一个标签，`[00:05][00:25]副歌` 的第二个标签会被当成词
     * 画出来 —— LrcCheck 抓的正是这个。
     */
    public static List<Line> parseLrc(String lrc) {
        List<Line> out = new ArrayList<>();
        if (lrc == null || lrc.length() == 0) return out;
        // m365：[offset:+500] 文件整体偏移；酷我缓存格式 [12345,678]歌词。
        java.util.regex.Matcher om = java.util.regex.Pattern
                .compile("\\[offset:\\s*([+\\-]?\\d+)\\]").matcher(lrc);
        long fileOff = 0;
        if (om.find()) { try { fileOff = Long.parseLong(om.group(1)); } catch (Throwable ignore) {} }
        java.util.regex.Pattern kuwo = java.util.regex.Pattern
                .compile("^\\[(\\d+),(\\d+)\\](.*)$");
        for (String raw : lrc.split("\n")) {
            String line = raw.trim();
            if (line.length() == 0) continue;
            java.util.regex.Matcher km = kuwo.matcher(line);
            if (km.find()) {
                try {
                    long ms = Long.parseLong(km.group(1));
                    String tt = km.group(3).trim();
                    if (tt.length() > 0 && !isProductionInfo(tt)) out.add(new Line(ms + fileOff, tt));
                } catch (Throwable ignore) {}
                continue;
            }
            if (line.charAt(0) != '[') continue;
            List<Long> times = new ArrayList<>();
            String text = line;
            while (text.length() > 0 && text.charAt(0) == '[') {
                if (text.length() > 1) {
                    char c1 = text.charAt(1);
                    if (c1 >= 'a' && c1 <= 'z') break;   // [ti:] 等元数据
                }
                int close = text.indexOf(']');
                if (close < 0) break;
                long t = parseTag(text.substring(1, close));
                if (t < 0) break;
                times.add(t);
                text = text.substring(close + 1);
            }
            text = text.trim();
            if (times.isEmpty() || text.length() == 0) continue;
            if (isProductionInfo(text)) continue;   // m365：制作信息不当歌词，对唱保留
            for (long t : times) out.add(new Line(t + fileOff, text));
        }
        Collections.sort(out, (a, b) -> Long.compare(a.t, b.t));
        return out;
    }

    /** m365：男女对唱「男：…」是歌词不是制作信息，别一刀切删掉。 */
    static boolean isRoleLine(String t) {
        if (t == null) return false;
        String[] roles = {"男", "女", "合", "童", "对唱", "合唱", "独唱",
                "所有人", "众人", "全体", "旁白", "朗诵", "齐唱", "男声", "女声", "男女"};
        for (int i = 0; i < roles.length; i++) {
            String r = roles[i];
            if (t.startsWith(r + "：") || t.startsWith(r + ":")
                    || t.startsWith(r + " ") || t.startsWith("【" + r + "】")) return true;
        }
        return false;
    }

    /** m365：明确的制作信息/广告行不进歌词，保留对唱与正常带冒号的歌词。 */
    static boolean isProductionInfo(String t) {
        if (t == null || t.length() == 0) return true;
        if (isRoleLine(t)) return false;
        String low = t.toLowerCase(java.util.Locale.US);
        String[] heads = {"作词", "作曲", "编曲", "混音", "制作人", "监制", "出品",
                "词：", "曲：", "演唱：", "原唱：", "发行：", "统筹：", "录音：",
                "op:", "sp:", "isrc:", "音乐总监:"};
        for (int i = 0; i < heads.length; i++) if (low.startsWith(heads[i])) return true;
        if (low.contains("@") && low.length() < 60) return true;
        if ((low.contains("：") || low.contains(":")) && low.length() < 45) return true;
        int dun = 0;
        for (int i = 0; i < low.length(); i++) if (low.charAt(i) == '、') dun++;
        return dun >= 3;
    }

    /** [mm:ss] / [mm:ss.xx] / [mm:ss.xxx] → ms；不合法返回 -1。 */
    public static long parseTag(String tag) {
        String[] p = tag.split(":");
        if (p.length < 2) return -1;
        try {
            long ms = Long.parseLong(p[0].trim()) * 60000L
                    + Math.round(Double.parseDouble(p[1].trim()) * 1000.0);
            if (p.length >= 3) ms += Long.parseLong(p[2].trim());
            return ms;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 酷我 lrclist 型：[{"lineTime":"12.34","lineLyric":"…"}]。 */
    private static List<Line> fromLrcList(JSONArray arr) {
        List<Line> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            try {
                double s = Double.parseDouble(o.optString("lineTime", "-1"));
                String tx = o.optString("lineLyric", "").trim();
                if (s >= 0 && tx.length() > 0) out.add(new Line((long) (s * 1000.0), tx));
            } catch (Throwable ignore) { }
        }
        Collections.sort(out, (a, b) -> Long.compare(a.t, b.t));
        return out;
    }

    // ------------------------------------------------------------ 网络 / JSON 基元

    /** 时长匹配（纯逻辑）：目标为 0 视为不筛。 */
    public static boolean durMatch(long a, long b, long tolMs) {
        return b <= 0 || a <= 0 || Math.abs(a - b) <= tolMs;
    }

    private static String http(String url, Map<String, String> headers) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) (new URL(url)).openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(3500);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 6) carfiled-lyrics");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            int code = conn.getResponseCode();
            if (code != 200) return null;
            // m243：第三方歌词端点异常时可能吐回整页 HTML 而不是几 KB 的 LRC，
            // 设 512KB 上限掐断，防止 2G 车机被一次异常响应拖死。
            // Content-Length 只做快速预检；chunked 传输不带这个头，主防线是 readText 的读时计数。
            if (HttpBody.oversized(conn, 512 * 1024)) return null;
            try (InputStream in = conn.getInputStream()) {
                return HttpBody.readText(in, 512 * 1024);
            }
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignore) { }
        }
    }

    /** 模板变量替换：{kw} {id} {vid} {vextra} {durMs}…没有的变量替换为空串。 */
    private static String tpl(String s, Map<String, String> vars) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s);
        int from;
        while ((from = sb.indexOf("{")) >= 0) {
            int to = sb.indexOf("}", from);
            if (to < 0) break;
            String k = sb.substring(from + 1, to);
            String v = vars.containsKey(k) ? vars.get(k) : "";
            sb.replace(from, to + 1, v == null ? "" : v);
        }
        return sb.toString();
    }

    private static Map<String, String> kv(String... pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return m;
    }

    private static Map<String, String> headers(JSONObject step) {
        JSONObject h = step.optJSONObject("headers");
        if (h == null) return null;
        Map<String, String> m = new HashMap<>();
        java.util.Iterator<String> it = h.keys();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, h.optString(k, ""));
        }
        return m;
    }

    /**
     * 点路径取节点：{"result":{"songs":[…]}} + "result.songs" → JSONArray；
     * 数字段 = 数组下标。取不到返回 null，不抛。
     */
    private static Object walk(String body, String path) {
        try {
            Object cur = new JSONObject(body);
            return walk(cur, path);
        } catch (Throwable t) {
            try {
                return walk(new JSONArray(body), path);
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    private static Object walk(Object cur, String path) {
        /*
         * String 进来先包成 JSON 根节点。不能省：walkStr(body,…) 的 body 静态类型
         * 是 Object，重载解析会落到本方法——没有这一段，整段响应文本进字段循环
         * 直接 return null，"probe 有词、download 没词"就是它（LrcCheck 测不出，
         * 因为单测不经过 http+walk 组合）。
         */
        if (cur instanceof String) {
            String s = (String) cur;
            try {
                cur = new JSONArray(s);
            } catch (Throwable t) {
                try {
                    cur = new JSONObject(s);
                } catch (Throwable t2) {
                    return null;
                }
            }
        }
        if (path == null || path.length() == 0) return cur;
        for (String seg : path.split("\\.")) {
            if (cur == null) return null;
            try {
                if (cur instanceof JSONObject) {
                    cur = ((JSONObject) cur).opt(seg);
                } else if (cur instanceof JSONArray) {
                    int i = Integer.parseInt(seg);
                    cur = ((JSONArray) cur).opt(i);
                } else return null;
            } catch (Throwable t) {
                return null;
            }
        }
        return cur;
    }

    private static JSONArray walkArr(String body, String path) {
        Object o = walk(body, path);
        return o instanceof JSONArray ? (JSONArray) o : null;
    }

    private static String walkStr(Object node, String path) {
        Object o = walk(node, path);
        if (o instanceof String) return (String) o;
        // netease 的 id / duration 是 JSON 数字，直接取会得 null → URL 拼空串
        if (o instanceof Number) return String.valueOf(o);
        if (o instanceof Boolean) return String.valueOf(o);
        return null;
    }

    private static String str(JSONObject o, String path) {
        String s = walkStr(o, path);
        if (s == null) return "";
        // 酷我字段带 HTML 实体（Hold&nbsp;Me&nbsp;Tight），原样进标题会画进桌面
        return s.replace("&nbsp;", " ").replace("&amp;", "&").trim();
    }

    private static long optLong(Object node, String path, long def) {
        Object o = walk(node, path);
        if (o instanceof Number) return ((Number) o).longValue();
        if (o instanceof String) {
            try { return Long.parseLong(((String) o).trim()); } catch (Throwable ignore) { }
        }
        return def;
    }

    private static String optString(JSONObject o, String k, String def) {
        String s = o == null ? null : o.optString(k, null);
        return s == null ? def : s;
    }

    /** 规则只读一次；坏 JSON 返回空对象（所有源都 disabled = 静默没词）。 */
    private static JSONObject sRules(Context c) {
        if (sRules != null) return sRules;
        try {
            // m243：规则文件本地只读一次，256KB 上限纯属防御性统一口径。
            try (InputStream in = c.getAssets().open("lyric_rules.json")) {
                sRules = new JSONObject(HttpBody.readText(in, 256 * 1024));
            }
        } catch (Throwable t) {
            sRules = new JSONObject();
        }
        return sRules;
    }
}
