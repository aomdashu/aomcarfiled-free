#!/usr/bin/env bash
# 快速验证脚本：设定一组偏好 → 重启桌面 → 截图
# 用法： ./shot.sh <输出名> [key=value ...]
#   ./shot.sh m3-21-dock-left dock_side=left
set -e
export PATH="$PATH:/c/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/android-sdk/platform-tools"
S=emulator-5554
adb start-server >/dev/null 2>&1
adb -s $S wait-for-device

NAME="$1"; shift
cd "$(dirname "$0")"

xml="<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name=\"layout_preset_l\">wall</string>"
for kv in "$@"; do
  k="${kv%%=*}"; v="${kv#*=}"
  # 纯数字写成 <int>：SharedPreferences 按类型读，写错类型会 ClassCastException
  case "$v" in
    ''|*[!0-9-]*) xml="$xml
    <string name=\"$k\">$v</string>" ;;
    *)            xml="$xml
    <int name=\"$k\" value=\"$v\" />" ;;
  esac
done
xml="$xml
</map>"

adb -s $S install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null 2>&1
adb -s $S shell "run-as cn.wayecai.leghome sh -c 'cat > shared_prefs/legacy_home.xml'" <<< "$xml"
adb -s $S shell am force-stop cn.wayecai.leghome
adb -s $S shell am start -n cn.wayecai.leghome/.HomeActivity >/dev/null 2>&1
sleep 3
adb -s $S exec-out screencap -p > "shots/$NAME.png"
echo "shots/$NAME.png"
