#!/usr/bin/env bash
# 临时脚本：按 clock_style 逐档截图（m442 排查用，不进版本库流程）
# 遵循 AGENTS.md §3.5：force-stop → cp → am start 必须串在同一条 adb shell 里，否则新进程会读旧值
set -u
ADB="C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/android-sdk/platform-tools/adb.exe"
PKG=cn.aomcarfiled
DEV=emulator-5554
PREF=/data/data/$PKG/shared_prefs/legacy_home.xml
OUT=${OUT:-shots/m442}
mkdir -p "$OUT" _tmp_prefs

# 1) 先取一份干净副本
"$ADB" -s $DEV exec-out run-as $PKG cat $PREF > _tmp_prefs/base.xml 2>/dev/null
echo "取到 prefs: $(wc -c < _tmp_prefs/base.xml) bytes"

for st in "$@"; do
  # 2) 本地改样式值（python 处理，避免 sed 引号问题）
  PYTHONIOENCODING=utf-8 python - "$st" <<'PY'
import sys, io, re
st = sys.argv[1]
src = io.open('_tmp_prefs/base.xml', encoding='utf-8').read()
out = re.sub(r'(name="clock_style" value=")\d+(")', r'\g<1>%s\g<2>' % st, src)
if 'name="clock_style"' not in out:
    out = out.replace('</map>', '    <int name="clock_style" value="%s" />\n</map>' % st)
io.open('_tmp_prefs/set.xml', 'w', encoding='utf-8', newline='').write(out)
PY

  # 3) push 到临时目录
  "$ADB" -s $DEV push _tmp_prefs/set.xml /data/local/tmp/lp.xml >/dev/null 2>&1

  # 4) force-stop → cp → start 串成一条 shell（压过 launcher 自动拉起的竞态）
  "$ADB" -s $DEV shell "am force-stop $PKG; run-as $PKG cp /data/local/tmp/lp.xml $PREF; am start -n $PKG/.HomeActivity >/dev/null 2>&1"
  sleep 8

  got=$("$ADB" -s $DEV shell "run-as $PKG grep -o 'clock_style. value=.[0-9].' $PREF" | tr -d '\r')
  "$ADB" -s $DEV shell screencap -p /sdcard/st$st.png
  "$ADB" -s $DEV pull /sdcard/st$st.png "$OUT/style_$st.png" >/dev/null 2>&1
  echo "style=$st  落盘[$got] -> $OUT/style_$st.png"
done
