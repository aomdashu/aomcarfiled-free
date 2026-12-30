# -*- coding: utf-8 -*-
"""m587：包名 cn.wayecai.leghome → aomcarfiled（applicationId + Java 包 + HOME 组件同步）。

为什么整批字节替换而不是逐文件改：
  · 全仓 223 个 java 的 package 行、226 处 import、28 处反射字符串、11 处 Manifest
    相对类名、proguard、verify.sh、离线检查套件，全是同一个 ASCII 串；
  · 按字节替换能原样保留 BOM / CRLF / 编码，不会把某个文件改成"全文件重排"的巨 diff。

不动的范围（历史档案，改了反而是伪造）：
  tools/patch/m*.py（历次补丁的原始文本）、CHANGELOG 旧条目、交付_m347_* 、build/backup_*。
"""
import os, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
JAVA = os.path.join(ROOT, 'app', 'src', 'main', 'java')
OLD = b'cn.wayecai.leghome'
NEW = b'aomcarfiled'
OLD_TAG = b'leghome.SelfCheck'
NEW_TAG = b'aomcarfiled.SelfCheck'

# ---- 1. 源码目录迁移：java/cn/wayecai/leghome/** → java/aomcarfiled/** ----
src_dir = os.path.join(JAVA, 'cn', 'wayecai', 'leghome')
dst_dir = os.path.join(JAVA, 'aomcarfiled')
moved = 0
if os.path.isdir(src_dir):
    os.makedirs(dst_dir, exist_ok=True)
    for name in os.listdir(src_dir):
        s, d = os.path.join(src_dir, name), os.path.join(dst_dir, name)
        if os.path.exists(d):
            raise SystemExit('目标已存在，中止：' + d)
        shutil.move(s, d)
        moved += 1
    # 清掉空掉的 cn/wayecai、cn（只在真的空了才删）
    for p in (src_dir, os.path.join(JAVA, 'cn', 'wayecai'), os.path.join(JAVA, 'cn')):
        if os.path.isdir(p) and not os.listdir(p):
            os.rmdir(p)
print('目录迁移：%d 项 → app/src/main/java/aomcarfiled' % moved)

# ---- 2. 文本替换的目标文件 ----
def walk(path, exts):
    for base, dirs, files in os.walk(path):
        dirs[:] = [d for d in dirs if d not in ('.git', 'build', 'backup_m577')]
        for f in files:
            if f.endswith(exts):
                yield os.path.join(base, f)

targets = []
targets += list(walk(JAVA, ('.java',)))
targets += list(walk(os.path.join(ROOT, 'app', 'src', 'main', 'res'), ('.xml',)))
targets += list(walk(os.path.join(ROOT, 'tools', 'checks'), ('.java',)))
targets += [os.path.join(ROOT, 'app', 'src', 'main', 'AndroidManifest.xml'),
            os.path.join(ROOT, 'app', 'build.gradle'),
            os.path.join(ROOT, 'app', 'proguard-rules.pro'),
            os.path.join(ROOT, 'tools', 'verify.sh'),
            os.path.join(ROOT, 'build_apk.sh'),
            os.path.join(ROOT, 'README.md'),
            os.path.join(ROOT, 'AGENTS.md'),
            os.path.join(ROOT, 'docs', 'DEV-SUMMARY.md')]
targets += [p for p in (os.path.join(ROOT, 'tools', n) for n in os.listdir(os.path.join(ROOT, 'tools')))
            if p.endswith('.py')]

changed, hits = 0, 0
for p in targets:
    if not os.path.isfile(p):
        continue
    with open(p, 'rb') as f:
        b = f.read()
    o = b
    n1 = b.count(OLD); n2 = b.count(OLD_TAG)
    if not n1 and not n2:
        continue
    b = b.replace(OLD_TAG, NEW_TAG).replace(OLD, NEW)
    with open(p, 'wb') as f:
        f.write(b)
    changed += 1; hits += n1 + n2
print('文本替换：%d 个文件，%d 处' % (changed, hits))

# ---- 3. 收尾自检：还有没有漏掉的 ----
left = []
for p in list(walk(JAVA, ('.java',))) + [os.path.join(ROOT, 'app', 'src', 'main', 'AndroidManifest.xml')]:
    with open(p, 'rb') as f:
        if OLD in f.read():
            left.append(os.path.relpath(p, ROOT))
print('残留 cn.wayecai.leghome：%d 个文件' % len(left))
for x in left[:10]:
    print('  ' + x)
