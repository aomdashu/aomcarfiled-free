# -*- coding: utf-8 -*-
"""m587b：单段包名 aomcarfiled 被 Manifest Merger 拒绝，退回 cn.aomcarfiled。

实测报错（AGP manifest merger 硬约束）：
  Package name 'aomcarfiled' ... should contain at least one '.' (dot) character

规则：
  · 包/类引用 aomcarfiled[.X] → cn.aomcarfiled[.X]
  · 源码路径 java/aomcarfiled → java/cn/aomcarfiled
  · **日志 tag 保持 aomcarfiled.SelfCheck 不前缀**（tag 是短名，不是包名；
    verify.sh 的 logcat -s 也是这个串，跟着包名加 cn. 反而更难读）
"""
import os, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
JAVA = os.path.join(ROOT, 'app', 'src', 'main', 'java')
SHORT = b'aomcarfiled'
FULL = b'cn.aomcarfiled'
TAG = b'aomcarfiled.SelfCheck'
GUARD = b'@@SELFCHECK_TAG@@'

# ---- 1. 目录：java/aomcarfiled → java/cn/aomcarfiled ----
src = os.path.join(JAVA, SHORT.decode())
dst = os.path.join(JAVA, 'cn', SHORT.decode())
if os.path.isdir(src):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    if os.path.exists(dst):
        raise SystemExit('目标已存在：' + dst)
    shutil.move(src, dst)
    print('目录迁移：java/aomcarfiled → java/cn/aomcarfiled')
elif not os.path.isdir(dst):
    raise SystemExit('找不到源码目录')

# ---- 2. 文本：全仓活动文件 ----
def walk(path, exts):
    for base, dirs, files in os.walk(path):
        dirs[:] = [d for d in dirs if d not in ('.git', 'build')]
        for f in files:
            if f.endswith(exts):
                yield os.path.join(base, f)

targets = list(walk(JAVA, ('.java',)))
targets += list(walk(os.path.join(ROOT, 'app', 'src', 'main', 'res'), ('.xml',)))
targets += list(walk(os.path.join(ROOT, 'tools'), ('.java', '.sh', '.ps1')))
targets += [os.path.join(ROOT, 'app', 'build.gradle'),
            os.path.join(ROOT, 'app', 'proguard-rules.pro'),
            os.path.join(ROOT, 'app', 'src', 'main', 'AndroidManifest.xml'),
            os.path.join(ROOT, 'build_apk.sh'),
            os.path.join(ROOT, 'README.md'),
            os.path.join(ROOT, 'AGENTS.md'),
            os.path.join(ROOT, 'docs', 'DEV-SUMMARY.md')]

changed = hits = 0
for p in targets:
    if not os.path.isfile(p) or 'patch' in p.split(os.sep):
        continue
    b = open(p, 'rb').read()
    if FULL in b:
        raise SystemExit('已含 %s，不要重复执行：%s' % (FULL.decode(), p))
    n = b.count(SHORT)
    if not n:
        continue
    b = b.replace(TAG, GUARD).replace(SHORT, FULL).replace(GUARD, TAG)
    # 路径形态（app/src/main/java/aomcarfiled/...）在目录迁移后必须跟着改
    b = b.replace(b'java/' + SHORT + b'/', b'java/' + FULL + b'/')
    open(p, 'wb').write(b)
    changed += 1
    hits += n
print('文本替换：%d 个文件，%d 处' % (changed, hits))
