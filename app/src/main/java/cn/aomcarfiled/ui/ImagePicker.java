package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

/**
 * 统一的「挑一张图 / 挑一个视频」入口（m199 抽取）。
 *
 * <p>为什么要有这个类：此前工程里有四处各写一套的选图代码 ——
 * {@link WallpaperSettings}、{@link BallSettings}、{@code settings/Pages}、
 * {@code AppDrawerActivity}。只有壁纸那处接了应用内兜底，另外三处在真车上
 * 直接弹一句 Toast 就没了下文（车机 ROM 普遍没有 DocumentsUI，用户反馈
 * 「没法选择」就是这么来的）。同一个动作写四遍、三种文案、三种行为，
 * 修一次要改四处，漏一处就是这次的 bug。
 *
 * <p>降级顺序固定为三级，四级出口恒存在：
 * <ol>
 *   <li>{@code ACTION_OPEN_DOCUMENT} —— 优先，能给持久读权限</li>
 *   <li>{@code ACTION_GET_CONTENT} —— 老 ROM 只实现了这个</li>
 *   <li>{@link FilePickerActivity} —— 应用内自绘选择器，ROM 什么都没有时唯一出路</li>
 * </ol>
 *
 * <p>为什么不用 {@code queryIntentActivities} 预判：探测结果与真正
 * {@code startActivityForResult} 的成败并不总是一致（有些 ROM 能查到 Activity
 * 但一启动就抛，也有的探测为空却能起）。直接试、抛了才降级，比预判更准，
 * 也省掉一次跨进程查询（2G 车机上这个开销不白给）。
 *
 * <p>线程与内存：纯同步短路径，不起线程、不持引用、不缓存 Intent。
 * 调用方要的东西都在回调里，本类不保存任何状态。
 */
public final class ImagePicker {

  /** 图片 / 视频两种媒体，决定 MIME 与应用内选择器的过滤表。 */
  public static final String IMAGE = "image";
  public static final String VIDEO = "video";

  private ImagePicker() {}

  /**
   * 起选择器。三级降级全部失败时（理论上只剩 FilePickerActivity 起不来）
   * 才提示，且提示语统一由本类给，不再各写一句。
   *
   * @param activity    宿主 Activity，必须能收 {@code onActivityResult}
   * @param kind        {@link #IMAGE} 或 {@link #VIDEO}
   * @param multiple    是否允许多选（仅图片走轮播时用得上）
   * @param limit       多选上限，单选传 1
   * @param requestCode 结果请求码，由调用方自行分发
   */
  public static void pick(Activity activity, String kind, boolean multiple,
                          int limit, int requestCode) {
    if (activity == null) return;
    String mime = VIDEO.equals(kind) ? "video/*" : "image/*";

    Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    open.setType(mime);
    open.addCategory(Intent.CATEGORY_OPENABLE);
    open.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
    open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    if (start(activity, open, requestCode)) return;

    // 第一级失败原地改 Action 复用同一个 Intent：老 ROM 上 GET_CONTENT
    // 往往就是 OPEN_DOCUMENT 的实现体，改个动作比新建对象省事也省分配。
    open.setAction(Intent.ACTION_GET_CONTENT);
    if (start(activity, open, requestCode)) return;

    builtin(activity, kind, multiple, limit, requestCode);
  }

  /**
   * 只挑图片的便捷重载 —— 四处调用点里三处都是这个形态。
   */
  public static void pickImage(Activity activity, int requestCode) {
    pick(activity, IMAGE, false, 1, requestCode);
  }

  /**
   * m553：直接用应用内自绘文件管理器选图片/视频，跳过系统两级。
   *
   * <p>为什么单独给壁纸页一个入口：目标车机 ROM 没有 DocumentsUI / 文件管理器，
   * ACTION_OPEN_DOCUMENT / ACTION_GET_CONTENT 要么起不来、要么起来了返回空白页——
   * 壁纸是最高频的选图场景，直接走那个一定能用的自绘页，省得用户先撞一次空白。
   * 图标/头像等其它选图仍走 {@link #pick} 的三级降级（那里系统选择器够用）。
   */
  public static void pickLocal(Activity activity, String kind, boolean multiple,
                               int limit, int requestCode) {
    if (activity == null) return;
    builtin(activity, kind, multiple, limit, requestCode);
  }

  /** 一级尝试：起了就返回 true，抛 RuntimeException 视为该级不可用。 */
  private static boolean start(Activity activity, Intent intent, int requestCode) {
    try {
      activity.startActivityForResult(intent, requestCode);
      return true;
    } catch (RuntimeException noPicker) {
      // ActivityNotFoundException / SecurityException 都归到这里：
      // 对调用方而言语义一样 —— 这条路走不通，换下一条。
      return false;
    }
  }

  /** 兜底：应用内自绘选择器。它是最后一级，起不来才提示用户。 */
  private static void builtin(Activity activity, String kind, boolean multiple,
                              int limit, int requestCode) {
    Intent pick = new Intent(activity, FilePickerActivity.class);
    pick.putExtra(FilePickerActivity.EXTRA_KIND, kind);
    pick.putExtra(FilePickerActivity.EXTRA_MULTI, multiple);
    pick.putExtra(FilePickerActivity.EXTRA_LIMIT, limit);
    try {
      activity.startActivityForResult(pick, requestCode);
    } catch (RuntimeException e) {
      // 走到这儿说明连自绘页都起不来（几乎只可能是宿主进程自身异常），
      // 提示语保持与旧版一致，避免用户看到陌生措辞。
      Toast.makeText(activity, "无法打开文件浏览页", Toast.LENGTH_SHORT).show();
    }
  }
}
