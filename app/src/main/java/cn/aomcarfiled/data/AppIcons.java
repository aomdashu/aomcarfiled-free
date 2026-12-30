package cn.aomcarfiled.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;

/**
 * m57：应用图标替换——每个应用一张自定义图（files/app_icons/<包名>.png），
 * 应用列表渲染时优先取用（{@link AppRepository#all} 里包一层）。
 *
 * 内置三颗来自 assets/app_icons（用户 2026-11-14 提供的原车风格图），设备导入
 * 走有界解码（长边 ≤256px，m55 的「大图卡死」教训直接复用），PNG 保透明。
 * 内存里按包名缓存解码结果；替换/恢复时只失效对应包名，下次 load 重读文件。
 */
public final class AppIcons {

    public static final String ASSET_SETTINGS = "app_icons/builtin_settings.png";
    public static final String ASSET_CAR = "app_icons/builtin_car.png";
    public static final String ASSET_APPS = "app_icons/builtin_apps.png";

    private static final int MAX_EDGE = 256;
    private static final HashMap<String, Bitmap> CACHE = new HashMap<>();

    private AppIcons() {
    }

    /** 该应用是否有替换图（决定菜单里显不显示「恢复默认图标」）。 */
    public static boolean has(Context c, String pkg) {
        File f = file(c, pkg);
        return f != null && f.isFile() && f.length() > 0;
    }

    /** 有替换图返回它，否则原样返回 fallback（应用列表渲染入口）。 */
    public static Drawable load(Context c, String pkg, Drawable fallback) {
        Bitmap bmp = cached(c, pkg);
        if (bmp == null || bmp.isRecycled()) return fallback;
        return new BitmapDrawable(c.getResources(), bmp);
    }

    /** 内置图标：assets 里的图直接拷为该应用的替换图（同规格落盘）。 */
    public static boolean setFromAsset(Context c, String pkg, String asset) {
        try (InputStream in = c.getAssets().open(asset)) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (o.inSampleSize * 2) >= MAX_EDGE
                    && o.inSampleSize < (1 << 20)) o.inSampleSize *= 2;
            Bitmap bmp;
            try (InputStream in2 = c.getAssets().open(asset)) {
                bmp = BitmapFactory.decodeStream(in2, null, o);
            }
            if (bmp == null) return false;
            boolean ok = save(c, pkg, bmp);
            bmp.recycle();
            return ok;
        } catch (Exception | OutOfMemoryError ignored) {
            return false;
        }
    }

    /** 从设备选图导入：有界解码 → 统一缩到 256 长边 → PNG 落盘。 */
    public static boolean importFromUri(Context c, String pkg, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream bin = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(bin, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (o.inSampleSize * 2) >= MAX_EDGE
                    && o.inSampleSize < (1 << 20)) o.inSampleSize *= 2;
            Bitmap bmp;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, o);
            }
            if (bmp == null) return false;
            boolean ok = save(c, pkg, bmp);
            bmp.recycle();
            return ok;
        } catch (Exception | OutOfMemoryError ignored) {
            return false;
        }
    }

    /** 恢复默认：删替换文件 + 失效缓存。 */
    public static boolean clear(Context c, String pkg) {
        File f = file(c, pkg);
        synchronized (CACHE) { CACHE.remove(pkg); }
        return f == null || !f.exists() || f.delete();
    }

    private static Bitmap cached(Context c, String pkg) {
        synchronized (CACHE) {
            Bitmap hit = CACHE.get(pkg);
            if (hit != null && !hit.isRecycled()) return hit;
            CACHE.remove(pkg);
            File f = file(c, pkg);
            if (f == null || !f.isFile()) return null;
            Bitmap bmp = BitmapFactory.decodeFile(f.getPath());
            if (bmp == null) return null;
            CACHE.put(pkg, bmp);
            return bmp;
        }
    }

    /** 统一规格落盘：长边 ≤256px、PNG 保透明；缓存失效待下次按文件重读。 */
    private static boolean save(Context c, String pkg, Bitmap src) {
        File f = file(c, pkg);
        if (f == null) return false;
        int w = src.getWidth(), h = src.getHeight();
        Bitmap out = src;
        if (Math.max(w, h) > MAX_EDGE) {
            float scale = MAX_EDGE / (float) Math.max(w, h);
            out = Bitmap.createScaledBitmap(src,
                    Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
        }
        File dir = f.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) {
            if (out != src) out.recycle();
            return false;
        }
        boolean ok;
        try (FileOutputStream stream = new FileOutputStream(f)) {
            ok = out.compress(Bitmap.CompressFormat.PNG, 100, stream);
            stream.getFD().sync();
        } catch (Exception | OutOfMemoryError ignored) {
            ok = false;
        }
        if (out != src) out.recycle();
        if (ok) {
            synchronized (CACHE) { CACHE.remove(pkg); }
        }
        return ok;
    }

    /** 替换图路径；包名做域名校验（[a-zA-Z0-9._]+）防路径穿越。 */
    private static File file(Context c, String pkg) {
        if (pkg == null || !pkg.matches("[a-zA-Z0-9._]+")) return null;
        return new File(new File(c.getFilesDir(), "app_icons"), pkg + ".png");
    }
}
