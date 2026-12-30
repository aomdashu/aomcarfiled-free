# 免费版轻度保护：开启 R8 名字混淆（生成 mapping.txt 供排查崩溃栈），保留 -dontoptimize 确保行为零变化。
# -dontobfuscate
-dontoptimize

# ---------------------------------------------------------------------------
# m346：保住自检反射调用的目标方法
#
# 背景：release 用 R8 裁剪（-dontobfuscate 保住了名字，但未引用的方法仍会被删）。
# 自检里有一批"建出真 View、反射调内部方法再量几何"的断言，比如：
#     MediaControls.applySegments(int)
#     MediaCard.applySegments(int)
# 这些方法**只在自检里通过反射调用**，业务代码不碰，静态分析判为未使用 → 删除。
# 结果：debug 包自检全绿，release 包一片 NoSuchMethodException（实测 24 条）。
#
# R8 会把 usage.txt 里删掉的东西列出来，用 -keep 加回来即可。
# 只保自检用到的这几个，不整体关裁剪 —— 包体积仍是发布级。
# ---------------------------------------------------------------------------
-keepclassmembers class cn.aomcarfiled.widget.MediaControls {
    void applySegments(int);
}
-keepclassmembers class cn.aomcarfiled.card.MediaCard {
    void applySegments(int);
}

# 同上：自检反射读的私有常量（WallpaperController.THUMB_EDGE）
-keepclassmembers class cn.aomcarfiled.ui.WallpaperController {
    static final int THUMB_EDGE;
}


# ---------------------------------------------------------------------------
# m367 真车实测新增：原车车控回调表必须整张保留
#
# 背景（这是 release 包上必崩、debug 包完全看不出来的典型）：
#   libcarservice2-jni.so 在 CarControlJNI.init() 里对 CarControlListener 的
#   **整张方法表**逐个 GetMethodID，少一个就抛 NoSuchMethodError —— 而 ART 在
#   JNI 调用边界上不允许有 pending exception，于是直接 SIGABRT 掉整个进程
#   （不是 Java 异常，try/catch 拦不住）。
#
# 实测（2026-12-02，IHU01 / Android 6.0.1）：
#   debug 包自检 372 通过 / 2 失败；同一份源码的 release 包一进自检就
#   `Fatal signal 6 (SIGABRT)`，Abort message 为
#     no non-static method "...CarControlListener;.onTurnAssLampEnabledChange(Z)V"
#     with unexpected pending exception: NoSuchMethodError: ...onSeekLampTypeChange(I)V
#   即：R8 按"没人调用"把 27 个回调里的大部分删了，只留下 LightProbe 实际
#   覆写调用的那几个 —— 静态分析看不见"native 会反射调用"，这是 R8 的盲区。
#
# 为什么用 -keepclassmembers 而不是 -keep：
#   -keep 会连带保留整个接口的可见性/名字，但我们本来 -dontobfuscate，
#   需要的只是**方法不被删**。用 members 粒度最小，不影响其它裁剪。
#
# 为什么两个接口都要保：CarSetup 走同一条 native 路径（43 个回调），
# 只要有人调 CarSetup.getInstance() 就会以同样方式崩，症状一模一样。
# 漏保一个 = 换一处崩，排查成本极高，所以宁可多保这一份。
# ---------------------------------------------------------------------------
-keepclassmembers interface com.yftech.carmanager.CarControl$CarControlListener {
    *;
}
-keepclassmembers interface com.yftech.carmanager.CarSetup$CarSetupListener {
    *;
}
# CarControl / CarSetup 本身由 LightProbe 直接引用，类必留；但它们的内部类
# （Listener 实现类）同样可能只被 native 用到，一并保住。
-keep class com.yftech.carmanager.** { *; }
