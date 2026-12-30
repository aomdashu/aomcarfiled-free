package cn.aomcarfiled.data;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import cn.aomcarfiled.SettingsActivity;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 可启动应用清单。
 *
 * 用 MAIN/LAUNCHER 隐式查询而不是 getInstalledApplications：
 * 后者会把服务、Provider 之类的壳应用也列进来，用户点开是白屏。
 *
 * 排序用 Collator(CHINA)，中文会按拼音排，而不是按 UTF-16 码点乱序。
 */
public final class AppRepository {

    /** 「重启桌面」虚拟项的 cls 标记（并非真实 Activity）。 */
    public static final String RESTART_CLS = "__restart_launcher__";

    public static final class App {
        public final String pkg;
        public final String cls;
        public final String label;
        public final Drawable icon;
        public final boolean original;

        App(String pkg, String cls, String label, Drawable icon, boolean original) {
            this.pkg = pkg;
            this.cls = cls;
            this.label = label;
            this.icon = icon;
            this.original = original;
        }

        public ComponentName component() {
            return new ComponentName(pkg, cls);
        }
    }

    private static List<App> sAll;
    private static final Map<String, App> sByPkg = new HashMap<>();

    private AppRepository() {}

    /** 原车应用更新后仍属原车，不能因为升级包位于data分区就归入个人应用。 */
    public static boolean isOriginalApp(int flags) {
        return (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }

    public static synchronized List<App> all(Context c) {
        if (sAll != null) return sAll;

        Context app = c.getApplicationContext();
        PackageManager pm = app.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> ris;
        try {
            ris = pm.queryIntentActivities(main, 0);
        } catch (Throwable t) {
            ris = new ArrayList<>();
        }

        List<App> out = new ArrayList<>(ris.size());
        String self = app.getPackageName();
        for (ResolveInfo ri : ris) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            String cls = ri.activityInfo.name;
            if (TextUtils.isEmpty(pkg) || TextUtils.isEmpty(cls)) continue;
            // 桌面本体所有入口都不进应用列表（2026-11-07 用户要求隐藏本身图标）：
            // 原来只挡「全部应用」页防套娃，现在连 HomeActivity 的 carfiled 入口一起收，
            // 设置入口由下面的「桌面设置」虚拟项承担。
            if (pkg.equals(self)) continue;

            CharSequence lb = ri.loadLabel(pm);
            String label = lb == null ? pkg : lb.toString().trim();
            if (label.length() == 0) label = pkg;

            Drawable icon;
            try {
                icon = ri.loadIcon(pm);
            } catch (Throwable t) {
                icon = null;
            }
            // m57：有用户替换图（files/app_icons/<pkg>.png）时优先用替换图
            icon = AppIcons.load(app, pkg, icon);
            ApplicationInfo info = ri.activityInfo.applicationInfo;
            out.add(new App(pkg, cls, label, icon, isOriginalApp(info == null ? 0 : info.flags)));
        }

        // 桌面设置虚拟入口：点击走通用 launch（同进程允许启动未导出页）；
        // 优先直接解码 assets/brand_logo.webp（192×192 无损），避免 mdpi（160dpi）
        // 车机上 loadIcon 只拿到 48×48 再放大到 96px 导致发糊；失败再回落清单启动图标。
        // 长按菜单在抽屉侧按包名豁免，防止对本体发起卸载。
        try {
            Drawable icon = null;
            try (java.io.InputStream in = app.getAssets().open("brand_logo.webp")) {
                Bitmap bmp = android.graphics.BitmapFactory.decodeStream(in);
                if (bmp != null) {
                    icon = new BitmapDrawable(app.getResources(), bmp);
                }
            } catch (Throwable ignore) {
            }
            if (icon == null) {
                PackageManager pmSelf = app.getPackageManager();
                icon = pmSelf.getApplicationInfo(self, 0).loadIcon(pmSelf);
            }
            out.add(new App(self, SettingsActivity.class.getName(), "桌面设置",
                    AppIcons.load(app, self, icon), false));
        } catch (Throwable ignore) {
        }

        // 「重启桌面」虚拟入口（用户 2026-11-25 要求）：彻底杀进程再拉起，
        // 用特殊 cls 标记区分于「桌面设置」；点击在 launch() 里转给 LauncherRestart。
        // 图标程序化画一个环形箭头，不新增 png 资源（离线源码树无 R 类）。
        out.add(new App(self, RESTART_CLS, "重启桌面", restartIcon(), false));

        final Collator coll = Collator.getInstance(Locale.CHINA);
        Collections.sort(out, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                int r = coll.compare(a.label, b.label);
                if (r != 0) return r;
                return a.pkg.compareTo(b.pkg);
            }
        });

        sAll = out;
        sByPkg.clear();
        for (App a : out) sByPkg.put(a.pkg, a);
        return sAll;
    }

    public static App byPackage(Context c, String pkg) {
        all(c);
        return sByPkg.get(pkg);
    }

    /**
     * m531：本桌面应用自身，供「高级功能 → 应用沉浸」页单独补一项。
     *
     * <p>为什么不直接改 {@link #all(Context)}：那里有一条用户早前明确要求的决策——
     * 桌面本体不进应用列表（防「全部应用」页套娃），所以 all() 里按 self 过滤掉了。
     * 应用沉浸页却需要能把桌面也设为沉浸，两者诉求相反；在这里单独从 PackageManager
     * 解析本应用 LAUNCHER 入口构造 App，应用抽屉不受影响，只有沉浸页显式调用这个方法。
     */
    public static App selfForImmersive(Context c) {
        Context app = c.getApplicationContext();
        PackageManager pm = app.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String self = app.getPackageName();
        List<ResolveInfo> ris;
        try {
            ris = pm.queryIntentActivities(main, 0);
        } catch (Throwable t) {
            return null;
        }
        for (ResolveInfo ri : ris) {
            if (ri == null || ri.activityInfo == null) continue;
            if (!self.equals(ri.activityInfo.packageName)) continue;
            CharSequence lb = ri.loadLabel(pm);
            String label = lb == null ? self : lb.toString().trim();
            if (label.length() == 0) label = self;
            Drawable icon;
            try {
                icon = AppIcons.load(app, self, ri.loadIcon(pm));
            } catch (Throwable t) {
                icon = null;
            }
            ApplicationInfo info = ri.activityInfo.applicationInfo;
            return new App(self, ri.activityInfo.name, label, icon,
                    isOriginalApp(info == null ? 0 : info.flags));
        }
        return null;
    }

    /**
     * 「重启桌面」图标：程序化画一个**电源符号**（m291 用户提供参考图替换环形箭头）。
     *
     * 参考图是标准的 IEC 60417-5009 电源键：深色圆角方底 + 白色开口圆环 +
     * 一根竖直短线从缺口伸进圆心。语义上比环形箭头更贴「重启」——环形箭头
     * 容易和"刷新/同步"混淆，而电源符号在车机上是通用语汇。
     *
     * 为什么仍然程序化绘制而不是加 png：离线源码树没有 R 类，assets 也不必为
     * 一个图标扩容（同 m125 加此图标时的既有理由）。96px 画布，AppGridView
     * 按格子缩放。
     *
     * 几何口径（照参考图比例）：
     *   底     圆角方，24% 内缩留白，圆角 = 边长 22%
     *   圆环   居中，直径 = 边长 46%，缺口在上方 60°（左右各 30°）
     *   竖线   从圆环顶边向上 14%，线宽与圆环同
     */
    /**
     * m769：重新绘制「重启桌面」图标，192×192 超采样画布，与方案 3 飞翼「A」徽标
     * （桌面设置）保持同一套深曜石金属 + 极光蓝视觉语言，告别旧版 96px 灰底电源符。
     */
    private static Drawable restartIcon() {
        int s = 192;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // m773：底板与 assets/brand_logo.webp（192×192 满框无外边距）严格对齐。
        RectF plate = new RectF(0f, 0f, 192f, 192f);
        float rx = 42f;

        // 1. 深曜石金属圆角底板（纵向微渐变）
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(
                0f, 0f, 0f, 192f,
                0xFF212836, 0xFF0E121B,
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRoundRect(plate, rx, rx, p);

        // 2. 顶部极光蓝环境柔光（与桌面设置图标呼应）
        p.setShader(new android.graphics.RadialGradient(
                96f, 52f, 102f,
                0x363B82F6, 0x003B82F6,
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRoundRect(plate, rx, rx, p);
        p.setShader(null);

        // 3. 细腻内高光描边（增强车机暗底质感）
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.4f);
        p.setColor(0x2EFFFFFF);
        cv.drawRoundRect(new RectF(1.2f, 1.2f, 190.8f, 190.8f), rx - 1.2f, rx - 1.2f, p);

        // 4. 环形重启箭头（经典 ↻：缺口在右下 2 点~3 点之间，箭头在右上顺时针指向右下）
        // 必须重置为不透明纯白，否则 Skia 会沿用上一步描边的 0x2E alpha 乘到 Shader 上！
        float cx = 96f, cy = 96f, rad = 44f;
        RectF ring = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(16f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new android.graphics.LinearGradient(
                cx - rad, cy + rad, cx + rad, cy - rad,
                new int[]{0xFF60A5FA, 0xFFE0F2FE, 0xFFFFFFFF},
                new float[]{0f, 0.45f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawArc(ring, 15f, 290f, false, p);

        // 5. 锐利箭头（落在弧尾 305° / -55° 处，顺时针切线方向 = +35°）
        double tipAngle = Math.toRadians(-55.0);
        float ax = (float) (cx + Math.cos(tipAngle) * rad);
        float ay = (float) (cy + Math.sin(tipAngle) * rad);
        android.graphics.Path arrow = new android.graphics.Path();
        cv.save();
        cv.translate(ax, ay);
        cv.rotate(35f);
        arrow.moveTo(22f, 0f);
        arrow.lineTo(-14f, -20f);
        arrow.lineTo(-14f, 20f);
        arrow.close();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        cv.drawPath(arrow, p);
        cv.restore();

        // 6. 中心极光蓝圆点（呼应「桌面设置」蓝斜杠）
        p.setColor(0xFF3B82F6);
        cv.drawCircle(cx, cy, 10f, p);
        p.setColor(0xFFDBEAFE);
        cv.drawCircle(cx - 2.2f, cy - 2.2f, 3f, p);

        return new BitmapDrawable(b);
    }

    /** 包名失效（卸载）后重新扫。 */
    public static synchronized void invalidate() {
        sAll = null;
        sByPkg.clear();
    }

    public static boolean launch(Context c, App a) {
        if (a == null) return false;
        // 「重启桌面」虚拟项：不启动 Activity，转给 LauncherRestart 杀进程重来。
        if (RESTART_CLS.equals(a.cls)) {
            return cn.aomcarfiled.compat.LauncherRestart.restart(c);
        }
        // 桌面本体虚拟入口（桌面设置）：MAIN/LAUNCHER+NEW_TASK 的显式启动在 MuMu 上
        // 被 ROM 静默吞掉——START 受理但 Activity 永不 Displayed（2026-11-07 实测）。
        // 本体的未导出页必须用普通 Intent 启动，与应用页"桌面设置"标签同一条已验证路径。
        if (a.pkg.equals(c.getPackageName())) {
            try {
                SettingsActivity.open(c);
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(a.component());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean launchPackage(Context c, String pkg) {
        App a = byPackage(c, pkg);
        if (a != null) return launch(c, a);
        // 应用列表里没有（比如它没有 LAUNCHER 入口），退回包名启动
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 解析一个隐式 intent 的首选应用，用于 Dock 栏里的「电话/短信/浏览器/设置」。 */
    public static Intent resolve(Intent probe) {
        return probe;
    }

    public static App pick(Context c, String action, String dataScheme) {
        all(c);
        Intent i = new Intent(action);
        if (dataScheme != null) i.setData(android.net.Uri.parse(dataScheme));
        List<ResolveInfo> ris = c.getPackageManager().queryIntentActivities(i, 0);
        if (ris == null || ris.isEmpty()) return null;
        for (ResolveInfo ri : ris) {
            if (ri.activityInfo == null) continue;
            App a = sByPkg.get(ri.activityInfo.packageName);
            if (a != null) return a;
        }
        return null;
    }
}
