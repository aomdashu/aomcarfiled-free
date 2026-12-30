# -*- coding: utf-8 -*-
"""
m298（2026-11-30）：两件事。

一、视频壁纸 index / file 双源漂移（笔记本侧实车抓到 index=0 但 file 指向第 2 条）
    把 wall_video_file 改成 wall_video_index 的**投影**，唯一事实源 = 列表 + 下标。
    另加 repairVideoPointers() 收敛历史漂移（幂等）。

二、哈弗大灯链路「绑不上」与「回调不来」不可区分（真车排查卡点）
    bindService 失败 / 服务迟迟不连 / 连上又断，三种情况现在都静默躺在日志里。
    加指数退避重绑 + 诊断计数，statusText() 直接说出卡在哪一步。

跑法：python tools/patch/m298_apply.py
幂等：重复跑不会叠加改动（每处替换都校验"目标串存在且旧串不再存在"）。
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

EDITS = []  # (相对路径, 说明, 旧串, 新串)


def add(path, why, old, new):
    EDITS.append((path, why, old, new))


# ============================================================ 一、WallpaperStore
WS = r"app\src\main\java\cn\wayecai\leghome\data\WallpaperStore.java"

add(WS, "videoFile 改为 index 的投影",
    '    public static String videoFile(Context c) { return prefs(c).getString("wall_video_file", ""); }\r\n',
    '''    /**
     * 当前视频的相对路径 —— m298 起是**派生值**（以 wall_video_index 为准）。
     *
     * <h4>为什么不再当独立字段读</h4>
     *
     * 笔记本侧实车抓到一次 `wall_video_index=0` 但 `wall_video_file` 指向第 2 个视频。
     * 两个字段各写各的，必然漂移：`setVideoIndex` 只动 index、`importVideo` 只动 file、
     * `removeVideoAt` 两个都动但用的是**删前**的 index。
     *
     * 真车 UI 上没有一处读 file，所以漂移平时看不见；但只要有一条路径读它
     * （备份恢复、老版本数据、清缓存后重建），就会播出与「当前选中」不同的那一条。
     *
     * 现在 file 是 index 的**投影**：videoList()[videoIndex()]。唯一事实源是
     * 列表 + 下标；file 仍会被 setVideoIndex 同步落盘，但只作为快照供迁移/备份读。
     *
     * 列表为空时才回落到 legacy 单文件字段 —— 那是「一条视频」时代的格式，
     * 列表化之后由 videoList() 自己把它并成单项，这里只在列表真为空时露头。
     */
    public static String videoFile(Context c) {
        List<String> list = videoList(c);
        if (!list.isEmpty()) {
            int idx = videoIndex(c);
            if (idx >= 0 && idx < list.size()) return list.get(idx);
        }
        return rawVideoFile(c);
    }

    /** legacy 单文件字段原文。只在 {@link #videoFile} 的回落分支与 videoList() 内使用。 */
    private static String rawVideoFile(Context c) {
        return prefs(c).getString("wall_video_file", "");
    }
''')

add(WS, "videoList 的 legacy 兜底改走 rawVideoFile（否则与 videoFile 递归）",
    '''        if (out.isEmpty()) {\r
            String legacy = videoFile(c);\r
''',
    '''        if (out.isEmpty()) {\r
            // m298：这里必须读原文而不是 videoFile()——后者现在会反过来调 videoList()。\r
            String legacy = rawVideoFile(c);\r
''')

add(WS, "setVideoIndex 同步 file 快照",
    '''    public static void setVideoIndex(Context c, int index) {\r
        prefs(c).edit().putInt("wall_video_index", Math.max(0, index)).apply();\r
    }\r
''',
    '''    /**
     * m298：下标与 file 快照**同一笔事务**落盘。
     *
     * 旧实现只写 index，file 停在最后一次 import 的那条 —— 用户切到第 1 条，
     * file 还指着第 3 条。UI 全走 index 所以看不出来，但备份恢复后就会播错。
     * 同时把 index 收敛进 [0, size-1]：越界下标读出来本来也是 clamp 的，
     * 落盘成非法值只会让下一个读者再 clamp 一次。
     */
    public static void setVideoIndex(Context c, int index) {\r
        List<String> list = videoList(c);\r
        int next = list.isEmpty() ? 0 : Math.max(0, Math.min(list.size() - 1, index));\r
        android.content.SharedPreferences.Editor edit = prefs(c).edit()\r
                .putInt("wall_video_index", next);\r
        if (!list.isEmpty()) edit.putString("wall_video_file", list.get(next));\r
        edit.apply();\r
    }\r
\r
    /**\r
     * m298：收敛历史漂移（index 越界、file 快照与 index 不符）。幂等。\r
     *\r
     * 只修指向关系，不动列表本身 —— 用户选的是哪条视频这个事实必须保留。\r
     *\r
     * @return 是否真的改过值（自检与设置页都用它判断"要不要提示"）\r
     */\r
    public static boolean repairVideoPointers(Context c) {\r
        List<String> list = videoList(c);\r
        if (list.isEmpty()) return false;\r
        android.content.SharedPreferences p = prefs(c);\r
        int idx = p.getInt("wall_video_index", 0);\r
        int fixed = Math.max(0, Math.min(list.size() - 1, idx));\r
        String want = list.get(fixed);\r
        boolean changed = fixed != idx || !want.equals(rawVideoFile(c));\r
        if (changed) {\r
            p.edit().putInt("wall_video_index", fixed)\r
                    .putString("wall_video_file", want).apply();\r
        }\r
        return changed;\r
    }\r
''')

# removeVideoAt 里的 index 收敛也要按「删后」列表算，并同步 file
add(WS, "removeVideoAt 用删后列表收敛 index 并同步 file",
    '''        String removed = list.remove(index);\r
        android.content.SharedPreferences.Editor edit = prefs(c).edit()\r
                .putString("wall_video_files", jsonOf(list))\r
                .putInt("wall_video_index", Math.max(0, Math.min(list.size() - 1, videoIndex(c))));\r
''',
    '''        String removed = list.remove(index);\r
        /*\r
         * m298：这里原来用 `videoIndex(c)` 收敛，而它在 list 已被 remove 之后又去\r
         * prefs 里读了一次**旧列表**做的 clamp —— 删第 0 条时，旧 index=0、旧列表\r
         * 长度还是删前的，clamp 结果仍是 0，看似没事；但删的是**当前条之前**的条目时\r
         * 下标就该前移一位，它没移，于是"删掉第 1 条之后自动跳到第 2 条"。\r
         * 直接用删后的 list 长度收敛，并且把 file 快照一起对齐。\r
         */\r
        int fixedIndex = Math.max(0, Math.min(list.size() - 1, index));\r
        android.content.SharedPreferences.Editor edit = prefs(c).edit()\r
                .putString("wall_video_files", jsonOf(list))\r
                .putInt("wall_video_index", fixedIndex);\r
        if (!list.isEmpty()) edit.putString("wall_video_file", list.get(fixedIndex));\r
''')

add(WS, "removeVideoAt 删空时 index 归零（旧代码留 0 但 file 已 remove，属半清）",
    '''        if (list.isEmpty()) edit.remove("wall_video_file");\r
''',
    '''        if (list.isEmpty()) edit.remove("wall_video_file").putInt("wall_video_index", 0);\r
''')

# ============================================================ 二、DayNightPolicy 重试退避纯函数
DNP = r"app\src\main\java\cn\wayecai\leghome\data\DayNightPolicy.java"

add(DNP, "新增车况服务重绑退避纯函数",
    '''    /** 大灯开 = 夜间；无信号（null）= 日间。m285 去掉 fallback。 */\r
''',
    '''    /**\r
     * m298：车况服务重绑的退避间隔（毫秒）。纯函数，离线可断言。\r
     *\r
     * <h4>为什么需要退避而不是死绑一次</h4>\r
     *\r
     * 真车开机时序里桌面往往比德赛西威车况服务起得早，`bindService` 那一刻服务\r
     * 还没被 AMS 拉起，`onServiceConnected` 永远不来 —— 旧实现绑一次就放弃，\r
     * 于是整趟行程大灯都是"无信号"。服务被低内存杀掉再拉起也一样。\r
     *\r
     * 取 1s 起、每次翻倍、封顶 30s：开机场景里服务通常在 5~15 秒内就绪，前四次\r
     * 覆盖得够密；封顶 30s 保证长时间没服务的车（非哈弗/非德赛西威）不会持续\r
     * 拿 Binder 事务打扰 system_server。\r
     *\r
     * @param attempt 第几次重试，从 1 开始；非法值按第一次算\r
     */\r
    public static long serviceRetryDelayMs(int attempt) {\r
        int n = attempt < 1 ? 1 : Math.min(attempt, 16);\r
        long delay = 1000L << (n - 1);\r
        return Math.min(delay, 30000L);\r
    }\r
\r
    /** 大灯开 = 夜间；无信号（null）= 日间。m285 去掉 fallback。 */\r
''')

# ============================================================ 三、HavalHeadlights 重绑 + 诊断
HH = r"app\src\main\java\cn\wayecai\leghome\compat\HavalHeadlights.java"

add(HH, "补 Handler / Looper import",
    '''import android.os.Binder;\r
import android.os.IBinder;\r
import android.os.Parcel;\r
''',
    '''import android.os.Binder;\r
import android.os.Handler;\r
import android.os.IBinder;\r
import android.os.Looper;\r
import android.os.Parcel;\r
''')

add(HH, "新增重绑状态字段",
    '''    private static LightCallback sCallback;\r
    private static BroadcastReceiver sReceiver;\r
\r
    private HavalHeadlights() { }\r
''',
    '''    private static LightCallback sCallback;\r
    private static BroadcastReceiver sReceiver;\r
\r
    /*\r
     * m298：可观测的连接状态。\r
     *\r
     * 真车上「大灯无信号」有两种完全不同的原因，排查方向相反：\r
     *   ⓐ 绑不上（服务没起/包没装/被拒）→ 日志里只有一句 bindService returned false\r
     *   ⓑ 绑上了但回调不来（事务号/权限/服务端不实现该 func）→ 有 connected 但没回调\r
     * 旧实现两者在日志里都是"没有后续输出"，在车机上只能靠猜。\r
     * 现在把「走到哪一步、试了几次、查询读过几个值、回调来过几发」直接摊在设置页。\r
     */\r
    private static final Handler MAIN = new Handler(Looper.getMainLooper());\r
    /** 退避重试上限。8 次覆盖 1+2+4+8+16+30+30+30 ≈ 121 秒，够跨过开机冷启窗口。 */\r
    private static final int MAX_RETRY = 8;\r
    private static volatile String sBindState = "未开始";\r
    private static volatile int sRetryAttempt = 0;\r
    private static volatile int sCallbacks = 0;\r
    private static volatile int sQueryValues = -1;   // -1 = 还没查过\r
\r
    private HavalHeadlights() { }\r
''')

add(HH, "statusText 带诊断后缀",
    '''        return "已接入：" + sSource + " · 大灯" + (v ? "开 → 夜间" : "关 → 日间");\r
    }\r
''',
    '''        return "已接入：" + sSource + " · 大灯" + (v ? "开 → 夜间" : "关 → 日间")\r
                + diagnoseSuffix();\r
    }\r
\r
    /**\r
     * m298：把「卡在哪一步」说清楚。\r
     *\r
     * 只写事实，不做推断：连接状态原样给出，尝试次数、查询读到的值个数、\r
     * 回调来过几发都是真实计数。用户拿这一行就能判断该找谁。\r
     */\r
    private static String diagnoseSuffix() {\r
        return " · 车况服务" + sBindState\r
                + (sRetryAttempt > 0 ? "(已重试" + sRetryAttempt + "次)" : "")\r
                + " · 查询" + (sQueryValues < 0 ? "未执行" : sQueryValues + "个值")\r
                + " · 回调" + sCallbacks + "次";\r
    }\r
''')

add(HH, "无信号分支也带诊断",
    '''        if (v == null) {\r
            return "无信号（未检测到德赛西威车况服务 / 未收到灯光广播）；此档判为日间，不伪造大灯状态";\r
        }\r
''',
    '''        if (v == null) {\r
            return "无信号（未检测到德赛西威车况服务 / 未收到灯光广播）；此档判为日间，不伪造大灯状态"\r
                    + diagnoseSuffix();\r
        }\r
''')

add(HH, "start 重置重试计数",
    '''        sApp = app;\r
        sStarted = true;\r
        registerBroadcast(app);\r
        bindCarInfo(app);\r
    }\r
''',
    '''        sApp = app;\r
        sStarted = true;\r
        sRetryAttempt = 0;\r
        registerBroadcast(app);\r
        bindCarInfo(app);\r
    }\r
''')

add(HH, "stop 取消待执行的重绑",
    '''        sConn = null;\r
        sBinder = null;\r
        sCallback = null;\r
        sStarted = false;\r
    }\r
''',
    '''        MAIN.removeCallbacks(REBIND);\r
        sConn = null;\r
        sBinder = null;\r
        sCallback = null;\r
        sStarted = false;\r
        sBindState = "未开始";\r
    }\r
''')

add(HH, "bindCarInfo：状态记录 + 失败重试 + 断开重连",
    '''    private static void bindCarInfo(Context app) {\r
        if (!installed(app)) {\r
            Log.i(TAG, "carinfo package absent: " + DayNightPolicy.CARINFO_PKG);\r
            return;\r
        }\r
        sConn = new ServiceConnection() {\r
            @Override public void onServiceConnected(ComponentName name, IBinder service) {\r
                sBinder = service;\r
                Log.i(TAG, "carinfo connected " + name.flattenToShortString());\r
                queryInitial(service);\r
                registerCallback(service);\r
            }\r
\r
            @Override public void onServiceDisconnected(ComponentName name) {\r
                sBinder = null;\r
                // 服务断开即不再声称持有真实读数；等重连重新取初值。\r
                sOn = null;\r
                sSource = "无信号";\r
                Log.i(TAG, "carinfo disconnected");\r
                Context c = sApp;\r
                if (c != null) NightMode.vehicleSignalChanged(c);\r
            }\r
        };\r
        Intent i = new Intent();\r
        i.setComponent(new ComponentName(DayNightPolicy.CARINFO_PKG,\r
                DayNightPolicy.CARINFO_SERVICE));\r
        try {\r
            if (!app.bindService(i, sConn, Context.BIND_AUTO_CREATE)) {\r
                Log.w(TAG, "bindService returned false");\r
            }\r
        } catch (Throwable t) {\r
            Log.w(TAG, "bind carinfo failed", t);\r
        }\r
    }\r
''',
    '''    /**\r
     * m298：绑定车况服务；失败或超时按退避重排（见 DayNightPolicy.serviceRetryDelayMs）。\r
     *\r
     * 三条失败路径现在都通向同一个重排入口：\r
     *   · 包没装   → 不重试（非哈弗/非德赛西威车型，重试纯属空转）\r
     *   · bind 返回 false / 抛异常 → 立即重排\r
     *   · 返回 true 但约定时间内没等到 onServiceConnected → 由 BIND_TIMEOUT 重排\r
     *     （bindService 返回 true 只代表"请求已交给 AMS"，服务起不来时它照样返回 true，\r
     *      这是旧实现最坑的一点：日志里连一句失败都没有）\r
     */\r
    private static void bindCarInfo(Context app) {\r
        if (!installed(app)) {\r
            sBindState = "包不存在";\r
            Log.i(TAG, "carinfo package absent: " + DayNightPolicy.CARINFO_PKG);\r
            return;\r
        }\r
        sBindState = "绑定中";\r
        if (sConn != null) {\r
            try { app.unbindService(sConn); } catch (Throwable ignore) { }\r
            sConn = null;\r
        }\r
        sConn = new ServiceConnection() {\r
            @Override public void onServiceConnected(ComponentName name, IBinder service) {\r
                sBinder = service;\r
                sBindState = "已连接";\r
                sRetryAttempt = 0;\r
                MAIN.removeCallbacks(REBIND);\r
                MAIN.removeCallbacks(BIND_TIMEOUT);\r
                Log.i(TAG, "carinfo connected " + name.flattenToShortString());\r
                queryInitial(service);\r
                registerCallback(service);\r
            }\r
\r
            @Override public void onServiceDisconnected(ComponentName name) {\r
                sBinder = null;\r
                sBindState = "已断开";\r
                // 服务断开即不再声称持有真实读数；等重连重新取初值。\r
                sOn = null;\r
                sSource = "无信号";\r
                sRetryAttempt = 0;\r
                Log.i(TAG, "carinfo disconnected");\r
                Context c = sApp;\r
                if (c != null) NightMode.vehicleSignalChanged(c);\r
                scheduleRebind("服务断开");\r
            }\r
        };\r
        Intent i = new Intent();\r
        i.setComponent(new ComponentName(DayNightPolicy.CARINFO_PKG,\r
                DayNightPolicy.CARINFO_SERVICE));\r
        try {\r
            if (!app.bindService(i, sConn, Context.BIND_AUTO_CREATE)) {\r
                Log.w(TAG, "bindService returned false");\r
                sBindState = "绑定失败";\r
                scheduleRebind("bind 返回 false");\r
            } else {\r
                scheduleBindTimeout();\r
            }\r
        } catch (Throwable t) {\r
            Log.w(TAG, "bind carinfo failed", t);\r
            sBindState = "绑定异常";\r
            scheduleRebind("bind 抛异常");\r
        }\r
    }\r
\r
    /**\r
     * bindService 返回 true 之后等 onServiceConnected 的窗口。\r
     *\r
     * 取 4 秒：正常车机上 CarInfoService 是常驻系统服务，AMS 拉起在百毫秒级；\r
     * 4 秒还没到说明它没在跑（开机早期或已被杀），此时重试才有意义。\r
     * 窗口内到达则 onServiceConnected 自己 removeCallbacks。\r
     */\r
    private static final long BIND_TIMEOUT_MS = 4000L;\r
\r
    private static final Runnable BIND_TIMEOUT = new Runnable() {\r
        @Override public void run() {\r
            if (!sStarted || sBinder != null) return;\r
            Log.w(TAG, "carinfo connect timeout (" + BIND_TIMEOUT_MS + "ms)");\r
            sBindState = "连接超时";\r
            scheduleRebind("连接超时");\r
        }\r
    };\r
\r
    private static void scheduleBindTimeout() {\r
        MAIN.removeCallbacks(BIND_TIMEOUT);\r
        MAIN.postDelayed(BIND_TIMEOUT, BIND_TIMEOUT_MS);\r
    }\r
\r
    /** 排一次重绑；超过 MAX_RETRY 就停手并如实记状态。须在主线程调用。 */\r
    private static void scheduleRebind(String why) {\r
        if (!sStarted) return;\r
        if (sRetryAttempt >= MAX_RETRY) {\r
            sBindState = "放弃（" + why + "，" + MAX_RETRY + "次均失败）";\r
            Log.w(TAG, "carinfo give up after " + MAX_RETRY + " retries: " + why);\r
            return;\r
        }\r
        sRetryAttempt++;\r
        long delay = DayNightPolicy.serviceRetryDelayMs(sRetryAttempt);\r
        Log.i(TAG, "carinfo rebind #" + sRetryAttempt + " in " + delay + "ms (" + why + ")");\r
        MAIN.removeCallbacks(REBIND);\r
        MAIN.postDelayed(REBIND, delay);\r
    }\r
\r
    private static final Runnable REBIND = new Runnable() {\r
        @Override public void run() {\r
            Context c = sApp;\r
            if (c == null || !sStarted) return;\r
            bindCarInfo(c);\r
        }\r
    };\r
''')

add(HH, "queryInitial 记录读到几个值",
    '''            int[] values = reply.createIntArray();\r
            if (values != null && values.length > 0) {\r
''',
    '''            int[] values = reply.createIntArray();\r
            sQueryValues = values == null ? 0 : values.length;\r
            if (values != null && values.length > 0) {\r
''')

add(HH, "回调计数",
    '''            if (code == 1) {\r
                data.enforceInterface(DayNightPolicy.CARINFO_CALLBACK_IFACE);\r
''',
    '''            if (code == 1) {\r
                data.enforceInterface(DayNightPolicy.CARINFO_CALLBACK_IFACE);\r
                sCallbacks++;\r
''')

# ============================================================ 执行
def main():
    changed = 0
    problems = []
    for rel, why, old, new in EDITS:
        path = os.path.join(ROOT, rel)
        with io.open(path, "r", encoding="utf-8", newline="") as f:
            text = f.read()
        if new in text and old not in text:
            print("SKIP  (已应用) %s :: %s" % (os.path.basename(rel), why))
            continue
        if old not in text:
            problems.append("%s :: %s  —— 目标串未找到" % (os.path.basename(rel), why))
            continue
        if text.count(old) != 1:
            problems.append("%s :: %s  —— 目标串出现 %d 次（要求唯一）"
                            % (os.path.basename(rel), why, text.count(old)))
            continue
        text = text.replace(old, new)
        with io.open(path, "w", encoding="utf-8", newline="") as f:
            f.write(text)
        changed += 1
        print("OK    %s :: %s" % (os.path.basename(rel), why))

    print("\n改动 %d 处" % changed)
    if problems:
        print("\n未完成：")
        for p in problems:
            print("  " + p)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
