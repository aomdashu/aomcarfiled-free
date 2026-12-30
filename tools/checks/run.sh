#!/usr/bin/env bash
# 零依赖验收脚本：只用本机 JDK 编译 + 运行，不联网、不装 junit、不连模拟器。
#
# 为什么不用 JUnit/Robolectric：本机 gradle 缓存里没有这两个包（已核查），
# 而本工程的构建前提是「离线可重复」。所以检查用纯 JDK 直跑，
# 被测类必须是不依赖 Android 的纯 Java（农历、GuardPolicy）；
# 部分套件编译要挂 android.jar（被测类 import 了 android.*），
# 但被测的纯函数不碰 Context / 桩方法，运行期不会被触发。
#
# 跑法：
#   bash tools/checks/run.sh                     全量（当前 33 套）
#   bash tools/checks/run.sh MediaShapeCheck     只跑指定套件（可用空格分隔多个）
#
# 退出码 0 = 全绿；非 0 = 有用例失败（可直接接进 CI 或 pre-push）。
#
# ── m354 性能改造（用户「优化开发流程」）────────────────────────────
#
# 改之前的实测：全量 38 秒，而其中「运行」只占 0.13 秒/套 ——
# 也就是说 97% 的时间花在**编译**上。原实现每套各跑一次 javac，每次
# 都通过 -sourcepath 重新解析全部 6.3 万行源码，34 套 = 解析了 34 遍
# 同一份源码。这是纯重复劳动。
#
# 现在拆成**两次批量编译**（按是否挂 android.jar 分组），再一次编译
# 覆盖所有套件，之后逐个 java 运行。编译次数 34 → 2。
#
# 另一个改动：支持在命令行指定套件。改一个纯函数时没必要跑全量 ——
# 配合批量编译，内循环从 38 秒降到约 3 秒。

set -u
cd "$(dirname "$0")/../.." || exit 1

# m646：换机器时用 BB 统一覆盖工具链根（JDK_BIN/ANDROID_JAR 仍可单独覆盖）。
BB="${BB:-C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env}"
JDK_BIN="${JDK_BIN:-$BB/jdk-17.0.2/bin}"
ANDROID_JAR="${ANDROID_JAR:-$BB/android-sdk/platforms/android-33/android.jar}"
OUT="build/checks"
mkdir -p "$OUT" docs

# ---- 套件清单 ----
# 需要挂 android.jar 才能编译的套件（被测类 import 了 android.*）。
# 数组形式，新增套件时只改这一处，别再在循环里堆 if —— m336 那次
# 复制整条 for 行导致 do 重复、套数变 0，就是散着写换来的。
NEED_JAR=" LyricTimelineP3Check RegistryMigrateCheck LrcCheck LyricMetaPolicyCheck MediaLyricsCheck GardenBarPolicyCheck NavCardBandsCheck MediaShapeCheck "

ALL_SUITES="LunarCheck GuardPolicyCheck RegistryMigrateCheck LrcCheck LyricMetaPolicyCheck AppInfoCheck PageSwitchOverlapCheck CardPairSizingCheck SegmentSizingCheck WeatherCacheCheck SpeedFixPolicyCheck MediaLyricsCheck LyricLineLayoutCheck TimeCardSizingCheck PageMotionPolicyCheck DayNightPolicyCheck RuntimeLogCoreCheck NavLightPolicyCheck MusicFxCheck LaunchCoverCheck MusicStripCheck MediaSourcePolicyCheck WeatherIconCodeCheck MusicLaunchCheck MediaTransportPolicyCheck WeatherIconSizingCheck NavCardBandsCheck GardenDockAlphaCheck PlayButtonCheck MapResizePolicyCheck WeatherTextPolicyCheck WeatherHeaderPolicyCheck GardenBarPolicyCheck MediaShapeCheck NavTextBlockCheck MediaControlsGeometryCheck NotificationTextPolicyCheck LyricTimePolicyCheck NavProtocolP7Check LocalLrcPolicyCheck LyricTimelineP3Check KuwoProtocolCheck NotificationProgressCheck BigTimeAlphaCheck LyricLayoutCheck MediaRowCoverCheck BitmapFitCheck NavColumnReflowCheck GripSizingCheck ChromeExitDirectionCheck ClockStyleCheck ClockStyleThumbCheck ClockCenteredLayoutCheck WeatherFitCheck KeyMapPolicyCheck GesturePolicyCheck StripPolicyCheck ImmersivePolicyCheck PrivilegePolicyCheck RootGateCheck AutoTaskPolicyCheck BootListPolicyCheck NetDiskAccountPolicyCheck NetDiskProviderPolicyCheck NetDiskFilePolicyCheck WallpaperDecodePolicyCheck WallpaperFolderPolicyCheck NetDiskPathPolicyCheck NetDiskDownloadProgressCheck NightSceneCheck DockSettingsSplitCheck ReverseGeoCheck WeatherFieldsCheck LyricInkCheck KeyMapInjectCheck Api23GuardCheck MediaNarrowCheck ButtonTokensCheck IconGridCheck SettingsIconsCheck SettingsTransitionCheck SceneFrameRateCheck WallpaperRotateCheck AccessibilityHealCheck GardenCruiseCheck NavReturnHomeCheck CameraLightCheck SceneClockCheck HomeRebuildCheck ShellTimeoutCheck"

# ---- 选定要跑的套件 ----
if [ $# -gt 0 ]; then
    SUITES="$*"
    # 标记「局部模式」：结尾据此跳过台账写入（见下方说明）。
    SUITES_FILTERED=1
else
    SUITES="$ALL_SUITES"
    SUITES_FILTERED=""
fi

# ---- 一次批量编译（按 jar 与否分两组）----
# 编译产物落 build/checks；同一个 -d 目录，先编纯的、再编要 jar 的。
CP_OUT="$(cygpath -m "$PWD")/$OUT"
CP_JAR="$CP_OUT;$(cygpath -m "$ANDROID_JAR")"

compile_group() {  # $1=标签 $2=classpath $3...=套件名
    local tag="$1" cp="$2"; shift 2
    [ $# -eq 0 ] && return 0
    local srcs=""
    local s
    for s in "$@"; do
        [ -f "tools/checks/$s.java" ] || { echo "!! 找不到 tools/checks/$s.java"; return 2; }
        srcs="$srcs tools/checks/$s.java"
    done
    echo "== 编译 $tag（$# 套）=="
    # shellcheck disable=SC2086
    "$JDK_BIN/javac" -encoding UTF-8 -nowarn -d "$OUT" \
        -classpath "$cp" -sourcepath app/src/main/java $srcs
}

PLAIN="" ; JARRED=""
for s in $SUITES; do
    case "$NEED_JAR" in
        *" $s "*) JARRED="$JARRED $s" ;;
        *)        PLAIN="$PLAIN $s" ;;
    esac
done

rc_compile=0
# shellcheck disable=SC2086
compile_group "纯 Java" "$CP_OUT" $PLAIN || rc_compile=1
# shellcheck disable=SC2086
compile_group "挂 android.jar" "$CP_JAR" $JARRED || rc_compile=1

if [ $rc_compile -ne 0 ]; then
    echo
    echo "!! 批量编译失败 —— 下面逐套重编以定位是哪一套（这一步很慢，只在出错时跑）"
    for s in $SUITES; do
        case "$NEED_JAR" in
            *" $s "*) cp_use="$CP_JAR" ;;
            *)        cp_use="$CP_OUT" ;;
        esac
        if ! "$JDK_BIN/javac" -encoding UTF-8 -d "$OUT" -classpath "$cp_use" \
                -sourcepath app/src/main/java "tools/checks/$s.java" 2>"$OUT/$s.err"; then
            echo "   ✗ $s 编译失败："
            sed 's/^/       /' "$OUT/$s.err" | head -8
        fi
    done
    exit 1
fi
echo

# ---- 逐个运行 ----
RECORDS=""
rc_total=0

for SUITE in $SUITES; do
    LOG="$OUT/$SUITE.txt"
    echo "== $SUITE =="
    case "$NEED_JAR" in
        *" $SUITE "*) cp_run="$CP_JAR" ;;
        *)            cp_run="$CP_OUT" ;;
    esac
    "$JDK_BIN/java" -Dfile.encoding=UTF-8 -cp "$cp_run" "$SUITE" > "$LOG" 2>&1
    RC=$?
    cat "$LOG"

    # SUMMARY 行由被测类自己打印：SUMMARY <suite> <passed> <failed>
    # 跑挂的话没有 SUMMARY，合成一条失败记录，别让台账少一套
    LINE=$(grep "^SUMMARY" "$LOG" | tail -1)
    KEY=$(echo "$SUITE" | sed 's/Check$//' | tr 'A-Z' 'a-z')
    if [ -z "$LINE" ]; then
        LINE="SUMMARY $KEY 0 1"
        [ "$RC" -eq 0 ] && RC=1
    elif ! echo "$LINE" | grep -Eq '^SUMMARY[[:space:]]+[a-z0-9_]+[[:space:]]+[0-9]+[[:space:]]+[0-9]+[[:space:]]*$'; then
        # 格式门禁（m367）：历史上有两套检查印成「SUMMARY 10 通过 / 0 失败」，
        # 下面按空格切第 2/3 段转 int 失败 → 整套记录被静默吞掉，台账里留下
        # {"name": "10", "passed": 通过} 这种脏记录，整份 checks.json 直接
        # 解析不了。宁可显式记一条失败并喊出来，也不许安静地丢掉一套。
        echo "!! SUMMARY 格式不合法，已记失败: $LINE"
        LINE="SUMMARY $KEY 0 1"
        [ "$RC" -eq 0 ] && RC=1
    fi
    # m717 兜底：不依赖被测类自觉 exit，直接看 SUMMARY 的 failed 字段。
    # 历史上有 17 套检查忘了写 System.exit(1)，断言失败却仍被判通过，
    # 这比单个断言失效严重：它让「全部通过」这句话本身不可信。
    SUMMARY_FAILED=$(echo "$LINE" | awk '{print $4}')
    case "$SUMMARY_FAILED" in
        ''|*[!0-9]*) : ;;
        *) [ "$SUMMARY_FAILED" -gt 0 ] && RC=1 ;;
    esac
    RECORDS="$RECORDS$LINE
"
    [ "$RC" -eq 0 ] || rc_total=1
done

# ---- 汇总 docs/checks.json ----
# 只在全量模式写台账。
#
# 为什么：指定套件时若也覆写，会把台账缩成那一两套 —— 之后有人看
# docs/checks.json 会以为"全部就这些且都过了"，比没有台账更误导。
# 局部验证的结论只属于当次终端输出，不该污染持久记录。
if [ $# -gt 0 ] && [ -n "${SUITES_FILTERED:-}" ]; then
    echo
    COUNT=$(echo "$SUITES" | wc -w)
    if [ $rc_total -eq 0 ]; then
        echo "== 全部通过（$COUNT 套，局部模式未写台账）=="
    else
        echo "== 存在失败用例（$COUNT 套，局部模式未写台账）=="
    fi
    exit $rc_total
fi

NOW=$(date +%Y-%m-%dT%H:%M:%S%z)
{
  echo "{"
  echo "  \"generated_at\": \"$NOW\","
  echo "  \"suites\": ["
  first=1
  printf '%s' "$RECORDS" | while IFS=' ' read -r _ name p f; do
    [ -n "$name" ] || continue
    [ $first -eq 0 ] && echo ","
    first=0
    if [ "$f" = "0" ]; then ok=true; else ok=false; fi
    printf '    {"name": "%s", "passed": %s, "failed": %s, "ok": %s}' "$name" "$p" "$f" "$ok"
  done
  echo ""
  echo "  ],"
  echo "  \"all_green\": $([ $rc_total -eq 0 ] && echo true || echo false)"
  echo "}"
} > docs/checks.json

echo
COUNT=$(echo "$SUITES" | wc -w)
if [ $rc_total -eq 0 ]; then
    echo "== 全部通过（$COUNT 套）==（台账已写 docs/checks.json）"
else
    echo "== 存在失败用例（$COUNT 套）==（台账已写 docs/checks.json）"
fi
exit $rc_total
