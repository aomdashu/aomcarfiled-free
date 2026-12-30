package cn.aomcarfiled.ui;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.File;

import cn.aomcarfiled.AppDrawerActivity;
import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.compat.Overlay;
import cn.aomcarfiled.data.Prefs;

/** 独立小白点：没有巡检、服务或大图缓存，只响应页面生命周期和用户触摸。 */
public final class FloatingBall {
    private static FloatingBall instance;
    private static boolean homeVisible = true;
    private final Context context;
    private final WindowManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DisplayMetrics screen = new DisplayMetrics();
    private BallView view;
    private WindowManager.LayoutParams params;
    private boolean attached;
    private Bitmap icon;
    private int style;
    private boolean iconDirty = true;

    private final Runnable showTask = new Runnable() {
        @Override public void run() { update(false); }
    };
    private final Runnable idleTask = new Runnable() {
        @Override public void run() {
            if (attached && view != null) view.setAlpha(Prefs.ballIdleAlpha(context) / 100f);
        }
    };
    private final ComponentCallbacks configuration = new ComponentCallbacks() {
        @Override public void onConfigurationChanged(Configuration config) {
            if (attached) { view.cancelGesture(); place(); updateWindow(); }
        }
        @Override public void onLowMemory() { }
    };

    private FloatingBall(Context value) {
        context = value.getApplicationContext();
        manager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    /** 默认关闭时连实例也不创建；跨自家页面的短暂停顿不会让小白点闪一下。 */
    public static void sync(Context context, boolean isHomeVisible) {
        homeVisible = isHomeVisible;
        if (instance == null) {
            if (!Prefs.ballEnabled(context) || !Overlay.canDraw(context)) return;
            instance = new FloatingBall(context);
        }
        instance.handler.removeCallbacks(instance.showTask);
        if (!Prefs.ballEnabled(context) || !Overlay.canDraw(context)) {
            instance.hide(!Prefs.ballEnabled(context));
            return;
        }
        if (isHomeVisible && !Prefs.ballAlways(context)) instance.hide(false);
        else instance.handler.postDelayed(instance.showTask, 180L);
    }

    /** 设置改变后立即同步，重新加载的自定义图标仍然最多只有一张128px小图。 */
    public static void refresh(Context context) {
        if (instance == null) {
            if (!Prefs.ballEnabled(context) || !Overlay.canDraw(context)) return;
            instance = new FloatingBall(context);
        }
        instance.handler.removeCallbacks(instance.showTask);
        instance.iconDirty = true;
        instance.update(true);
    }

    private void update(boolean reloadIcon) {
        if (!Prefs.ballEnabled(context) || !Overlay.canDraw(context) || manager == null
                || (homeVisible && !Prefs.ballAlways(context))) {
            hide(!Prefs.ballEnabled(context));
            return;
        }
        if (reloadIcon || iconDirty || view == null) loadIcon();
        if (view == null) view = new BallView(context);
        if (params == null) {
            params = new WindowManager.LayoutParams();
            params.type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            params.format = PixelFormat.TRANSLUCENT;
            // FLAG_NOT_TOUCH_MODAL：部分车机固件上只给 NOT_FOCUSABLE 时，
            // 窗口矩形连同周围一片的触摸会被本窗口吃掉（球周围点不动）。
            // 明确声明窗口外触摸直接交给后面的窗口，球自身照常收点击。
            // 保留 LAYOUT_IN_SCREEN（本项目球位置 clamp 避让 Dock，不需要越界）。
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.gravity = Gravity.TOP | Gravity.LEFT;
        }
        place();
        try {
            if (!attached) {
                manager.addView(view, params);
                attached = true;
                context.registerComponentCallbacks(configuration);
            } else manager.updateViewLayout(view, params);
            view.setContentDescription("小白点：点击" + BallSettings.actionLabel(Prefs.ballClick(context))
                    + "，长按" + BallSettings.actionLabel(Prefs.ballLongClick(context)));
            view.invalidate();
            wake();
        } catch (RuntimeException ignored) { hide(false); }
    }

    private void place() {
        manager.getDefaultDisplay().getRealMetrics(screen);
        int size = Math.max(1, Math.min(Ui.dp(context, Prefs.ballSize(context)),
                Math.min(screen.widthPixels, screen.heightPixels)));
        params.width = params.height = size;
        params.x = Math.round(Prefs.ballX(context) * Math.max(0, screen.widthPixels - size));
        params.y = Math.round(Prefs.ballY(context) * Math.max(0, screen.heightPixels - size));
    }

    private void updateWindow() {
        if (!attached) return;
        try { manager.updateViewLayout(view, params); }
        catch (RuntimeException ignored) { hide(false); }
    }

    private void hide(boolean releaseIcon) {
        handler.removeCallbacks(showTask);
        handler.removeCallbacks(idleTask);
        if (view != null) view.cancelGesture();
        if (attached) {
            try { context.unregisterComponentCallbacks(configuration); } catch (RuntimeException ignored) { }
            try { manager.removeView(view); } catch (RuntimeException ignored) { }
            attached = false;
        }
        if (releaseIcon) {
            if (icon != null) icon.recycle();
            icon = null;
            view = null;
        }
    }

    private void loadIcon() {
        iconDirty = false;
        if (icon != null) icon.recycle();
        icon = null;
        style = Prefs.ballIcon(context);
        if (style != 3) return;
        File file = new File(context.getFilesDir(), BallSettings.ICON_FILE);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        options.inSampleSize = BallSettings.sample(options.outWidth, options.outHeight);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try { icon = BitmapFactory.decodeFile(file.getPath(), options); }
        catch (RuntimeException ignored) { }
    }

    private void wake() {
        handler.removeCallbacks(idleTask);
        if (attached && view != null) {
            view.setAlpha(1f);
            handler.postDelayed(idleTask, 3500L);
        }
    }

    private void perform(int action) {
        if (action == 0 || action == 3) {
            boolean success = action == 0 ? GlobalActions.back() : GlobalActions.recents();
            if (success) return;
            if (false) {
                Toast.makeText(context, "本机暂时无法执行此系统动作", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(context, "请在无障碍中开启carfiled桌面返回后重试", Toast.LENGTH_SHORT).show();
            open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } else if (action == 1) GlobalActions.home(context);
        else if (action == 2) open(new Intent(context, AppDrawerActivity.class));
        else open(new Intent(Settings.ACTION_SETTINGS));
    }

    private void open(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { context.startActivity(intent); }
        catch (RuntimeException ignored) {
            Toast.makeText(context, "系统不支持此操作", Toast.LENGTH_SHORT).show();
        }
    }

    private final class BallView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF image = new RectF();
        private final Path clip = new Path();
        private final int slop;
        private float downX, downY;
        private int startX, startY;
        private boolean dragged, held, cancelled;
        private final Runnable longPress = new Runnable() {
            @Override public void run() {
                if (cancelled || dragged || !attached) return;
                held = true;
                perform(Prefs.ballLongClick(context));
            }
        };

        BallView(Context value) {
            super(value);
            slop = ViewConfiguration.get(value).getScaledTouchSlop();
            setClickable(true);
            setOnClickListener(v -> perform(Prefs.ballClick(context)));
        }

        void cancelGesture() { removeCallbacks(longPress); cancelled = true; }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            float pad = Math.min(width, height) * 0.12f;
            image.set(pad, pad, width - pad, height - pad);
            clip.reset();
            clip.addCircle(width / 2f, height / 2f, width * 0.46f, Path.Direction.CW);
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE51A202A);
            canvas.drawCircle(cx, cy, r * 0.94f, paint);
            if (icon != null && !icon.isRecycled()) {
                paint.setColor(0xFFFFFFFF);
                int save = canvas.save();
                canvas.clipPath(clip);
                canvas.drawBitmap(icon, null, image, paint);
                canvas.restoreToCount(save);
                return;
            }
            paint.setColor(0xF5FFFFFF);
            if (style == 1) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2, r * 0.15f));
                canvas.drawCircle(cx, cy, r * 0.48f, paint);
            } else if (style == 2) {
                paint.setStrokeWidth(Math.max(2, r * 0.14f));
                paint.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawLine(cx + r * 0.2f, cy - r * 0.4f, cx - r * 0.2f, cy, paint);
                canvas.drawLine(cx - r * 0.2f, cy, cx + r * 0.2f, cy + r * 0.4f, paint);
            } else canvas.drawCircle(cx, cy, r * 0.42f, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    cancelGesture();
                    cancelled = dragged = held = false;
                    handler.removeCallbacks(idleTask);
                    setAlpha(1f);
                    downX = event.getRawX(); downY = event.getRawY();
                    startX = params.x; startY = params.y;
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    cancelGesture();
                    wake();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (cancelled || held) return true;
                    float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                    if (dx * dx + dy * dy > slop * slop) {
                        dragged = true;
                        removeCallbacks(longPress);
                    }
                    if (dragged) {
                        params.x = Math.max(0, Math.min(screen.widthPixels - params.width, Math.round(startX + dx)));
                        params.y = Math.max(0, Math.min(screen.heightPixels - params.height, Math.round(startY + dy)));
                        updateWindow();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(longPress);
                    if (!cancelled && !held) {
                        float upX = event.getRawX() - downX, upY = event.getRawY() - downY;
                        if (upX * upX + upY * upY > slop * slop) dragged = true;
                        if (dragged) {
                            params.x = Math.max(0, Math.min(screen.widthPixels - params.width, Math.round(startX + upX)));
                            params.y = Math.max(0, Math.min(screen.heightPixels - params.height, Math.round(startY + upY)));
                            updateWindow();
                        }
                    }
                    if (dragged) {
                        Prefs.setBallPosition(context, params.x / (float) Math.max(1, screen.widthPixels - params.width),
                                params.y / (float) Math.max(1, screen.heightPixels - params.height));
                    } else if (!cancelled && !held) performClick();
                    wake();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    cancelGesture();
                    wake();
                    return true;
                default: return true;
            }
        }
    }
}
