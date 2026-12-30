#!/usr/bin/env bash
# ============================================================
#  legacy 桌面 · 一键打包
#
#  用法：
#    ./build_apk.sh            # debug
#    ./build_apk.sh release    # release（同一把 legacy key 签名）
#    ./build_apk.sh clean
#
#  产物：app/build/outputs/apk/{debug,release}/*.apk
# ============================================================
set -e
cd "$(dirname "$0")"

MODE="${1:-debug}"

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  :
elif [ -x "C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/jdk-17.0.2/bin/javac.exe" ]; then
  export JAVA_HOME="C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/jdk-17.0.2"
else
  echo "[错误] 找不到 JDK 17。设置 JAVA_HOME 后重试。"; exit 1
fi
echo "[1/4] JAVA_HOME = $JAVA_HOME"

if [ -z "$ANDROID_HOME" ] && [ -d "C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/android-sdk" ]; then
  export ANDROID_HOME="C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/android-sdk"
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"
[ -d "$ANDROID_HOME" ] || { echo "[错误] 找不到 Android SDK。"; exit 1; }
echo "[2/4] SDK        = $ANDROID_HOME"

if [ -x "C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/gradle-7.6.4/bin/gradle" ]; then
  GRADLE="C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/gradle-7.6.4/bin/gradle"
  # m554 流程优化：与 verify.sh / AGENTS.md 统一到 build_env/gradle-home 这一处缓存，
  # 避免手动打包和 verify 各编一遍。允许外部已设的 GRADLE_USER_HOME 覆盖。
  export GRADLE_USER_HOME="${GRADLE_USER_HOME:-C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/gradle-home}"
else
  GRADLE=$(command -v gradle || true)
fi
[ -n "$GRADLE" ] || { echo "[错误] 找不到 Gradle。"; exit 1; }
echo "[3/4] Gradle     = $GRADLE"

case "$MODE" in
  clean)   TASK="clean" ;;
  release) TASK="assembleRelease" ;;
  *)       TASK="assembleDebug" ;;
esac

echo "[4/4] $TASK"
"$GRADLE" --no-daemon "$TASK"

echo
echo "=============================================="
find app/build/outputs/apk -name "*.apk" -printf "%p  %s bytes\n" 2>/dev/null || true
echo "=============================================="
