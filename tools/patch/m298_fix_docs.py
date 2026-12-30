# -*- coding: utf-8 -*-
"""修复 DEV-SUMMARY 里被转义吞掉的 5 行验证条目（反引号变反斜杠、v/a 被吞）。"""
import io

P = r"F:\AI开发\DSH\傲桌面-CarFileD\docs\DEV-SUMMARY.md"

GOOD = (
    u"- 编译 `BUILD SUCCESSFUL`；装机 `Success`，`versionName=0.4.0-m298`。\r\n"
    u"- 自检 **301 通过 / 0 失败**（m297 的 295 + 5 条视频指针 + 1 条诊断串格式）。\r\n"
    u"- 离线 **30 套 / 681 条全绿**（677 + 4 条退避断言）。台账 `docs/checks.json` 已写。\r\n"
    u"- 灯光广播链路实测：`am broadcast -a xy.xygala.lamplet --ei lamplet_state 1`\r\n"
    u"  → `headlights=ON src=灯光广播 xy.xygala.lamplet=1`。\r\n"
    u"- 诊断串实测输出：`车况服务包不存在 · 查询未执行 · 回调0次`。\r\n"
    u"- FATAL / ANR 0。\r\n"
)

with io.open(P, "rb") as f:
    raw = f.read()
has_bom = raw.startswith(b"\xef\xbb\xbf")
if has_bom:
    raw = raw[3:]
t = raw.decode("utf-8")

lines = t.split("\r\n")
# 定位「### 验证」块：从本批 3ej206 的验证标题（最后一个）到「### 教训」
start = None
for i in range(len(lines) - 1, -1, -1):
    if lines[i].strip() == "### 验证":
        start = i
        break
assert start is not None, "验证标题未找到"
end = None
for i in range(start + 1, len(lines)):
    if lines[i].strip() == "### 教训":
        end = i
        break
assert end is not None, "教训标题未找到"

print("替换行 %d..%d（原 %d 行）" % (start + 2, end, end - start - 2))
new_lines = lines[: start + 2] + GOOD.split("\r\n")[:-1] + [""] + lines[end:]
t = "\r\n".join(new_lines)

data = t.encode("utf-8")
if has_bom:
    data = b"\xef\xbb\xbf" + data
with io.open(P, "wb") as f:
    f.write(data)
print("done")
