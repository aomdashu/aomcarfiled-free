# -*- coding: utf-8 -*-
# m75：昼夜同步高德增强——
# ①每条广播打 leghome.AmapDayNight 诊断日志（真车 logcat 可确认发了什么）
# ②补三组载荷变体（EXTRA_EXTERNAL_DAY_NIGHT_MODE / externalDayNightMode /
#   is_day 布尔）③HomeActivity.onResume 补一次当前模式同步——覆盖高德进程
#  被杀重启后丢失模式、以及桌面后台期间错过的翻转。
import os

R = os.path.dirname(os.path.abspath(__file__))

def patch(path, edits):
    p = os.path.join(R, path)
    raw = open(p, 'rb').read().decode('utf-8')
    crlf0 = raw.count('\r\n'); bare0 = raw.count('\n') - crlf0
    style = '\r\n' if crlf0 > bare0 else '\n'
    s = raw.replace('\r\n', '\n')
    s = s.replace('\r', '')
    for i, (old, new) in enumerate(edits):
        found = s.count(old)
        assert found == 1, path + ' edit#' + str(i) + ' 命中 ' + str(found) + ': ' + old[:60].replace('\n', '\\n')
        s = s.replace(old, new)
    open(p, 'wb').write(s.replace('\n', style).encode('utf-8'))
    print('[OK]', path, len(edits), 'edits')

# ========== 1) AmapDayNight：载荷变体 + 诊断日志 ==========
patch('app/src/main/java/cn/wayecai/leghome/compat/AmapDayNight.java', [
('''    /** night=true 同步夜间、false 同步日间。返回是否至少发出了一条广播。 */
    public static boolean sync(Context c, boolean night) {
        if (!installed(c)) return false;
        boolean sent = false;
        // ① 标准协议 KEY_TYPE=10019：三种载荷变体并发（字段名各版本不一）
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("is_day", night ? 0 : 1));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("day_night_mode", night ? 1 : 0));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("EXTRA_DAY_NIGHT_MODE", night ? 1 : 0));
        // ② 挖到的两个独立动作通道
        sent |= send(c, new Intent("gaei.action.DAY_NIGHT_ACTION")
                .putExtra("day_night", night ? 1 : 0));
        sent |= send(c, new Intent("fly.android.navi.daynightmode")
                .putExtra("mode", night ? 1 : 0));
        return sent;
    }''',
'''    /** night=true 同步夜间、false 同步日间。返回是否至少发出了一条广播。 */
    public static boolean sync(Context c, boolean night) {
        if (!installed(c)) return false;
        boolean sent = false;
        // ① 标准协议 KEY_TYPE=10019：载荷变体并发（字段名各版本不一），
        //    每条都打日志——真车 logcat -s leghome.AmapDayNight 即可核对
        //    「发了什么、高德认没认」（用户反馈「同步昼夜给高德没有生效」的诊断口）。
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("is_day", night ? 0 : 1)
                .putExtra("isDay", night));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("day_night_mode", night ? 1 : 0));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("EXTRA_DAY_NIGHT_MODE", night ? 1 : 0));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("KEY_TYPE", TYPE_DAY_NIGHT)
                .putExtra("EXTRA_EXTERNAL_DAY_NIGHT_MODE", night ? 1 : 0));
        // ② 挖到的两个独立动作通道 + 外部昼夜读写器键名
        sent |= send(c, new Intent("gaei.action.DAY_NIGHT_ACTION")
                .putExtra("day_night", night ? 1 : 0));
        sent |= send(c, new Intent("fly.android.navi.daynightmode")
                .putExtra("mode", night ? 1 : 0));
        sent |= send(c, new Intent(ACTION_RECV)
                .putExtra("externalDayNightMode", night ? 2 : 1));
        android.util.Log.i("leghome.AmapDayNight",
                "sync night=" + night + " sent=" + sent);
        return sent;
    }'''),
])

# ========== 2) HomeActivity.onResume：补一次当前模式同步 ==========
patch('app/src/main/java/cn/wayecai/leghome/HomeActivity.java', [
('''        cn.wayecai.leghome.data.NavCardStore.register(this);   // m60：高德导航广播
        applyChrome();''',
'''        cn.wayecai.leghome.data.NavCardStore.register(this);   // m60：高德导航广播
        // m75：回桌面补一次昼夜同步——覆盖高德进程被杀重启后丢模式、以及桌面
        // 在后台期间错过的昼夜翻转（AmapDayNight.sync 内部自带开关与安装判断）
        cn.wayecai.leghome.compat.AmapDayNight.sync(this, NightMode.isNight(this));
        applyChrome();'''),
])

# ========== 3) 版本号 ==========
patch('app/build.gradle', [
('''        versionCode 68
        versionName "0.4.0-m74"''',
'''        versionCode 69
        versionName "0.4.0-m75"'''),
])

print('m75 落盘')
