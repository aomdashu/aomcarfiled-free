#!/usr/bin/env bash
# 一条命令跑完「从代码到装机确认」的整轮验收（m354）。
#
# 改之前的流程（每轮手动敲 7 条命令，漏一条就可能误判）：
#   1. gradle assembleDebug
#   2. adb install -r
#   3. adb logcat -c
#   4. adb shell am force-stop
#   5. adb shell am start -n .../.SelfCheckActivity
#   6. sleep 45          ← 实际只需 0.3~1.1 秒，每轮白等 44 秒
#   7. adb logcat -d | grep SUMMARY / grep crash
#
# 而且第 6 步的 sleep 是**拍脑袋**的：自检冷启动实测 0.3~1.1 秒就打印
# SUMMARY，sleep 45 有 97% 是空等。现在改成轮询，见到 SUMMARY 立刻返回。
#
# 跑法：
#   bash tools/verify.sh                     全量离线检查 + 装 debug 包 + 静默自检（仅打 FAIL/SUMMARY）
#   bash tools/verify.sh --suites A,B        只跑指定离线套件（逗号或空格分隔）+ 编/装/静默自检
#   bash tools/verify.sh --skip-checks       跳过离线检查（只想快速看装机结果）
#   bash tools/verify.sh --no-install        只跑离线检查 + 编译，不连模拟器
#   bash tools/verify.sh --release           装 release 包（R8 会改资源，发布批次才用）
#   bash tools/verify.sh --filter m724       自检只额外打印匹配关键词的行
#   bash tools/verify.sh --verbose           自检打印全部 PASS/INFO 行
#   bash tools/verify.sh --stop-carlife      跑自检前先停掉抢前台的 CarLife
#
# m554 流程优化 —— 减少重复打包：
#   ① 缓存统一：GRADLE_USER_HOME 固定在 build_env/gradle-home，与 AGENTS.md 一致，
#     不再和手动编译各用一套缓存（此前每批白编一次）。
#   ② 日常只编 debug：默认 assembleDebug；release 只有 --release 才编（发布批次）。
#   ③ 编码过程中想早发现编译错，用 compileDebugJavaWithJavac（~5s，不打包不 dex），
#     别在中间步骤就 assemble；全部改完再跑本脚本 assemble 一次即可。
#
# 退出码 0 = 全绿；非 0 = 有任一环节失败。**任何一步失败立即退出**，
# 不会出现"编译失败但后面还是装了旧包然后自检通过"这种假绿。

set -u
cd "$(dirname "$0")/.." || exit 1

# m646：换一台笔记本/车机时用 BB 覆盖工具链根，不再绑死本机用户名。
# 不设 BB 时默认走原路径（本机行为不变）。
BB="${BB:-C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env}"
export JAVA_HOME="$BB/jdk-17.0.2"
export ANDROID_HOME="$BB/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
# m554 流程优化：统一 GRADLE_USER_HOME 到 build_env 内那份（与 AGENTS.md §3.1 一致）。
# 此前 verify.sh 用 F:/AI开发/DSH/_build_cache/gradle-home（620M），手动/文档用 C 盘
# build_env/gradle-home（1.2G）——同一份源码两套缓存各编一遍，谁也用不上谁的增量，
# 每批白编一次。旧 F 盘目录保留不删（回滚方便），但所有脚本一律走 C 盘这一处。
GRADLE_USER_HOME="${GRADLE_USER_HOME:-C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/gradle-home}"
export GRADLE_USER_HOME
LD_CONSOLE="${LD_CONSOLE:-C:/leidian/LDPlayer9/ldconsole.exe}"
if [ -x "$BB/android-sdk/platform-tools/adb.exe" ]; then
    ADB="$BB/android-sdk/platform-tools/adb.exe"
elif [ -x "C:/leidian/LDPlayer9/adb.exe" ]; then
    ADB="C:/leidian/LDPlayer9/adb.exe"
else
    ADB="adb"
fi
DEV="${DEV:-emulator-5554}"
PKG="cn.aomcarfiled"

SKIP_CHECKS=0
NO_INSTALL=0
QUIET_CHECK=1
CHECK_FILTER=""
CHECK_SUITES=""
STOP_CARLIFE=0
VARIANT="debug"
while [ $# -gt 0 ]; do
    case "$1" in
        --skip-checks)  SKIP_CHECKS=1 ;;
        --no-install)   NO_INSTALL=1 ;;
        --verbose)      QUIET_CHECK=0 ;;
        --stop-carlife) STOP_CARLIFE=1 ;;
        --release)      VARIANT="release" ;;
        --filter)       shift; CHECK_FILTER="${1:-}" ;;
        --filter=*)     CHECK_FILTER="${1#*=}" ;;
        --suites)       shift; CHECK_SUITES="${1//,/ }" ;;
        --suites=*)     CHECK_SUITES="${1#*=}"; CHECK_SUITES="${CHECK_SUITES//,/ }" ;;
        *) echo "未知参数：$1"; exit 2 ;;
    esac
    shift
done

if [ "$VARIANT" = "release" ]; then
    APK="app/build/outputs/apk/release/aomcarfiled-v3.apk"
    TASK="assembleRelease"
else
    APK="app/build/outputs/apk/debug/aomcarfiled-v3-debug.apk"
    TASK="assembleDebug"
fi

fmt() { printf '\n\033[1m── %s ──\033[0m\n' "$1"; }

T0=$(date +%s)

# ────────────────── 1+2. 离线检查与编译（并行）──────────────────
#
# 这两步互不依赖：离线检查是纯 javac 编译到 build/checks，Gradle 编到
# app/build —— 目录不同、读同一份源码、都不写源码。
#
# 实测串行 7s + 14s = 21s，并行 14.6s，省 6.4s。
# 为什么编译不能更快：daemon 模式热编译只要 6.3s，但**进程永不退出**
# （即使重定向到文件也一样），会把自动化脚本卡死，只能保持 --no-daemon。
fmt "1+2/4 离线检查 ∥ 编译 $TASK"
S=$(date +%s)

CHECK_LOG=$(mktemp)
BUILD_LOG=$(mktemp)
CHECK_RC=0

if [ $SKIP_CHECKS -eq 0 ]; then
    # shellcheck disable=SC2086
    ( bash tools/checks/run.sh $CHECK_SUITES > "$CHECK_LOG" 2>&1; echo "RC=$?" >> "$CHECK_LOG" ) &
    CHECK_PID=$!
    CHECKS_STARTED=1
else
    CHECKS_STARTED=0
fi

"$BB/gradle-7.6.4/bin/gradle.bat" --no-daemon "$TASK" > "$BUILD_LOG" 2>&1
BUILD_RC=$?

[ $CHECKS_STARTED -eq 1 ] && wait $CHECK_PID

ELAPSED=$(( $(date +%s) - S ))

# ---- 编译结果 ----
# PowerShell/Gradle 的 exit code 不可靠（deprecation 警告会让它返回 1），
# 只认输出里的 BUILD SUCCESSFUL —— 工程既有约定。
if ! grep -q "BUILD SUCCESSFUL" "$BUILD_LOG"; then
    grep -E "错误|error:|BUILD FAILED" "$BUILD_LOG" | head -20
    echo "!! 编译失败"
    rm -f "$CHECK_LOG" "$BUILD_LOG"
    exit 1
fi
echo "   编译 BUILD SUCCESSFUL"

# ---- 离线检查结果 ----
if [ $CHECKS_STARTED -eq 1 ]; then
    COUNT=$(grep -c '^SUMMARY' "$CHECK_LOG")
    FAILED=$(grep -c '^FAIL' "$CHECK_LOG")
    grep -E '^FAIL' "$CHECK_LOG" | head -20
    echo "   离线检查 套数=$COUNT 失败=$FAILED"
    # run.sh 对编译失败是「静默跳过」：套数变少时输出和全绿一样干净。
    # 局部 --suites 模式不校验全量下限 33。
    if [ -z "$CHECK_SUITES" ] && [ "$COUNT" -lt 33 ]; then
        echo "!! 套数不足 33（实际 $COUNT）—— 有套件编译失败被静默跳过，查 build/checks/*.err"
        rm -f "$CHECK_LOG" "$BUILD_LOG"
        exit 1
    fi
    if ! grep -q '^RC=0' "$CHECK_LOG" || [ "$FAILED" -ne 0 ]; then
        echo "!! 离线检查未通过"
        rm -f "$CHECK_LOG" "$BUILD_LOG"
        exit 1
    fi
fi
echo "   （并行耗时 ${ELAPSED}s）"
rm -f "$CHECK_LOG" "$BUILD_LOG"

if [ ! -f "$APK" ]; then
    echo "!! 找不到产物 $APK"
    exit 1
fi

if [ $NO_INSTALL -eq 1 ]; then
    fmt "已完成（--no-install，总耗时 $(( $(date +%s) - T0 ))s）"
    echo "   产物：$APK"
    echo "   版本：$(grep -E 'versionName' app/build.gradle | head -1 | sed 's/.*"\(.*\)".*/\1/')"
    exit 0
fi

# ─────────────────────────── 3. 装机 ───────────────────────────
fmt "3/4 装机（$DEV，本地雷电模拟器）"
if ! "$ADB" -s "$DEV" get-state >/dev/null 2>&1; then
    echo "!! 设备 $DEV 不在线"
    if [ -x "$LD_CONSOLE" ]; then
        echo "   雷电模拟器状态："
        "$LD_CONSOLE" list2 2>/dev/null | sed 's/^/     /'
        echo "   可手动启动：\"$LD_CONSOLE\" launch --index 0"
    fi
    exit 1
fi
S=$(date +%s)
if ! "$ADB" -s "$DEV" install -r "$APK" 2>&1 | grep -q "Success"; then
    echo "!! 装机失败"
    exit 1
fi
echo "   Success （$(( $(date +%s) - S ))s）"

# ─────────────────────────── 4. 自检 ───────────────────────────
fmt "4/4 自检"

if [ $STOP_CARLIFE -eq 1 ]; then
    "$ADB" -s "$DEV" shell am force-stop com.baidu.carlifevehicle >/dev/null 2>&1 || true
fi

"$ADB" -s "$DEV" shell am force-stop "$PKG" 2>/dev/null
sleep 0.4
"$ADB" -s "$DEV" logcat -c 2>/dev/null
sleep 0.2

SC_ARGS=""
[ $QUIET_CHECK -eq 1 ] && SC_ARGS="$SC_ARGS --ez quiet true"
[ -n "$CHECK_FILTER" ] && SC_ARGS="$SC_ARGS --es filter $CHECK_FILTER"

S=$(date +%s)
# shellcheck disable=SC2086
"$ADB" -s "$DEV" shell am start -n "$PKG/.SelfCheckActivity" $SC_ARGS >/dev/null 2>&1

# 轮询等 SUMMARY（每轮只调一次 logcat -d，节省 adb 往返与耗时）。
SUMMARY=""
STALL=0
LAST_LINES=-1
for _ in $(seq 1 60); do
    SC_LOG=$("$ADB" -s "$DEV" logcat -d -s aomcarfiled.SelfCheck:I 2>/dev/null)
    SUMMARY=$(printf '%s\n' "$SC_LOG" | grep "SUMMARY" | tail -1)
    [ -n "$SUMMARY" ] && break
    LINES=$(printf '%s\n' "$SC_LOG" | grep -c .)
    if [ "$LINES" -eq "$LAST_LINES" ]; then
        STALL=$((STALL + 1))
    else
        STALL=0
        LAST_LINES=$LINES
    fi
    # 连续 18 轮（约 7~10 秒）无新行 = 卡住
    [ $STALL -ge 18 ] && break
    sleep 0.4
done
ELAPSED=$(( $(date +%s) - S ))
if [ -z "$SUMMARY" ]; then
    echo "   日志停止增长（$LAST_LINES 行）或超时，判定自检卡住"
fi

if [ -z "$SUMMARY" ]; then
    echo "   仍无 SUMMARY，主动重启自检一次……"
    "$ADB" -s "$DEV" shell am force-stop "$PKG" 2>/dev/null
    sleep 0.8
    "$ADB" -s "$DEV" logcat -c 2>/dev/null
    sleep 0.3
    # shellcheck disable=SC2086
    "$ADB" -s "$DEV" shell am start -n "$PKG/.SelfCheckActivity" $SC_ARGS >/dev/null 2>&1
    for _ in $(seq 1 60); do
        SC_LOG=$("$ADB" -s "$DEV" logcat -d -s aomcarfiled.SelfCheck:I 2>/dev/null)
        SUMMARY=$(printf '%s\n' "$SC_LOG" | grep "SUMMARY" | tail -1)
        [ -n "$SUMMARY" ] && break
        sleep 0.4
    done
fi

if [ -z "$SUMMARY" ]; then
    echo "!! 未等到 SUMMARY —— 自检没跑完（已重启一次仍无结果）"
    echo "   已捕获 $(printf '%s\n' "${SC_LOG:-}" | grep -c .) 行自检日志，最后 3 行："
    printf '%s\n' "${SC_LOG:-}" | tail -3 | sed 's/^/     /'
    "$ADB" -s "$DEV" logcat -d 2>/dev/null | grep -E "FATAL EXCEPTION" -A 12 | head -25
    exit 1
fi
# 静默模式下只额外打印 FAIL 行与 filter 命中行，省上下文 token
if [ $QUIET_CHECK -eq 1 ]; then
    printf '%s\n' "$SC_LOG" | grep -E "FAIL |PASS " | sed 's/^.*aomcarfiled.SelfCheck: /   /' | head -30
fi
echo "   ${SUMMARY#*aomcarfiled.SelfCheck: } （${ELAPSED}s）"

# 扫 crash / ANR。这一条独立于 SUMMARY：自检可能全过但别的组件在崩。
CRASH=$("$ADB" -s "$DEV" logcat -d 2>/dev/null \
    | grep -E "FATAL EXCEPTION|ANR in|has died" | head -5)
if [ -n "$CRASH" ]; then
    echo "!! logcat 有 crash / ANR："
    echo "$CRASH" | sed 's/^/   /'
    exit 1
fi
echo "   logcat 无 FATAL / ANR"

# SUMMARY 里若有失败，run 也算失败（自检打印 "SUMMARY 374 通过 / 0 失败"）
if echo "$SUMMARY" | grep -qE "/ [1-9][0-9]* 失败|[1-9][0-9]* 失败"; then
    echo "!! 自检有失败用例"
    exit 1
fi

fmt "全部通过（总耗时 $(( $(date +%s) - T0 ))s）"
echo "   产物：$APK"
echo "   版本：$(grep -E 'versionName' app/build.gradle | head -1 | sed 's/.*"\(.*\)".*/\1/')"
