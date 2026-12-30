package cn.aomcarfiled.compat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

import cn.aomcarfiled.data.Prefs;

/**
 * m446：控制中心长条钮点击后的**唯一出口** —— 直接打开原车控制中心界面。
 *
 * <h4>为什么不再弹自绘宫格（用户「控制中心按钮放弃弹窗，改为按钮，到时候直接
 * 打开原车控制中心界面」）</h4>
 *
 * m163 起这颗长条钮弹的是 {@code ControlCenterMenu} 的 2×2 宫格（WiFi / 蓝牙 /
 * 热点 / 音量），m292 又把四格从"就地切换"改成"跳系统设置页"。问题是：
 *
 * <ul>
 *   <li>宫格只是原车控制中心的一个**劣化复制** —— 原车面板有空调、座椅、灯光、
 *       车窗等一整片功能，我们这四格永远追不上；</li>
 *   <li>m292 之后每一格都只是"跳设置页"，那宫格这一层就完全多余了：
 *       点一次钮弹窗、再点一次才跳转，比直接跳转多一步；</li>
 *   <li>车机上的系统面板权限在它自己手上，我们跳过去永远有效。</li>
 * </ul>
 *
 * 所以整层弹窗（{@code ControlCenterMenu} + 全屏拦截层 + 定位/收起逻辑）全部删除，
 * 长条钮点击即启动目标界面。
 *
 * <h4>目标为什么是"可配置 + 多候选"，而不是写死一个组件名</h4>
 *
 * m645 在真车（哈弗 H6 远峰 j6headunit）上抓到原车设置组件的真名：
 * {@code com.yftech.settings/.SettingsActivity}（"车辆 / 连接 / 显示 / 声音 / 系统"
 * 那排 tab，"连接"页里就是 WLAN / 热点 / 蓝牙开关，即用户说的"控制中心/热点界面"）。
 * 此前兜底走 {@code android.settings.SETTINGS} 打开的是**原生 Android 设置**
 * （com.android.settings），与远峰定制设置是两个不同 App，所以按钮一直打开错的应用。
 *
 * 仍保留三层降级，因为不同车型/ROM 的定制设置组件名不同：
 *
 * <pre>
 *   ① 用户在设置里填了自定义组件 → 直接启动它
 *   ② 否则按 {@link #CANDIDATES} 依次探测已安装的原车设置 → 启动第一个可用的
 *   ③ 都不可用 → 系统设置首页（永远有效）
 * </pre>
 *
 * 把真名加进 {@link #CANDIDATES} 而不是写死唯一目标，是为了让其它 ROM 仍能降级到
 * 系统设置，而不是变成"点了没反应"的按钮。
 *
 * <h4>为什么探测用 PackageManager 而不是 try/catch 启动</h4>
 *
 * 这里与 {@code ui/ImagePicker} 的结论**相反**，理由是场景不同：
 * ImagePicker 是"同一个 action 有多个 Activity 都能响应，谁真正能起不确定"，
 * 那种情况下探测与真实 startActivity 不一致（本工程实测过）。
 * 而这里是"**精确组件名**是否存在"，{@code getComponentEnabledSetting} /
 * {@code getActivityInfo} 给的是确定答案，探测反而更准 —— 不会出现
 * "先启动一个错的、用户看到闪一下再跳另一个"。
 */
public final class ControlCenterLauncher {

    private ControlCenterLauncher() {
    }

    /**
     * 原车控制中心的候选组件（按优先级）。
     *
     * <p>m645 实测：远峰 j6headunit 上"控制中心/热点界面"是真名
     * {@code com.yftech.settings/.SettingsActivity} 的"连接"页，不是原生设置。
     * 这行放在第一位，其它 ROM 探测不到时继续降级到系统设置首页。
     */
    private static final String[] CANDIDATES = {
            "com.yftech.settings/.SettingsActivity",
    };

    /**
     * 打开原车控制中心。
     *
     * @return true = 确实启动了某个界面；false = 连系统设置都没能打开
     *         （调用方据此决定要不要提示，别静默失败）
     */
    public static boolean open(Context c) {
        if (c == null) return false;

        // ① 用户在设置里指定的组件优先
        String custom = Prefs.controlCenterComponent(c);
        if (custom != null && custom.length() > 0 && launchComponent(c, custom)) return true;

        // ② 内置候选
        for (String comp : CANDIDATES) {
            if (launchComponent(c, comp)) return true;
        }

        // ③ 系统设置首页兜底：ACTION_SETTINGS 在所有 Android 上都有
        return launchAction(c, Settings.ACTION_SETTINGS);
    }

    /**
     * 精确组件启动。组件不存在/被禁用/启动抛异常都返回 false，交给下一层。
     *
     * <p>为什么先 {@code getActivityInfo} 再 start：这样"不存在"是**确定**的，
     * 不会出现启动失败后用户看到一次闪屏。包名解析失败（格式不对）也走这条。
     */
    private static boolean launchComponent(Context c, String flat) {
        ComponentName cn = parse(flat);
        if (cn == null) return false;
        try {
            c.getPackageManager().getActivityInfo(cn, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return false;   // 没装 / 名字不对 —— 这是正常降级路径，不记日志
        }
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(cn);
        // 原车面板多数是 launcher 型单例 Activity，NEW_TASK 必须有（从非 Activity 上下文启动时）。
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** action 启动（系统设置首页）。 */
    private static boolean launchAction(Context c, String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * "包名/类名" 或 "包名/.类名" → ComponentName；格式不对返回 null。
     *
     * <p>为什么自己解析而不依赖 {@code ComponentName.unflattenFromString}：
     * 那个方法对空串、无斜杠、只有包名等情况的返回值不够直观（会返回 null 或
     * 半个组件），而设置页允许用户手输，需要把"格式不对"和"不存在"分开处理。
     */
    static ComponentName parse(String flat) {
        if (flat == null) return null;
        String s = flat.trim();
        int slash = s.indexOf('/');
        if (slash <= 0 || slash == s.length() - 1) return null;
        String pkg = s.substring(0, slash);
        String cls = s.substring(slash + 1);
        if (pkg.indexOf('.') < 0) return null;          // 包名至少带一个点
        if (cls.startsWith(".")) cls = pkg + cls;        // .Foo 是包内简写
        return new ComponentName(pkg, cls);
    }
}
