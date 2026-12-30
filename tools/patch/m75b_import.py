# -*- coding: utf-8 -*-
# m75 修正：NightMode 导入锚点改 MediaBridge（NavCardStore 是 FQN 引用无 import）。
import os

R = os.path.dirname(os.path.abspath(__file__))

p = os.path.join(R, 'app/src/main/java/cn/wayecai/leghome/HomeActivity.java')
raw = open(p, 'rb').read().decode('utf-8')
crlf0 = raw.count('\r\n'); bare0 = raw.count('\n') - crlf0
style = '\r\n' if crlf0 > bare0 else '\n'
s = raw.replace('\r\n', '\n').replace('\r', '')

old = 'import cn.wayecai.leghome.data.MediaBridge;'
new = 'import cn.wayecai.leghome.data.MediaBridge;\nimport cn.wayecai.leghome.data.NightMode;'
found = s.count(old)
assert found == 1, found
s = s.replace(old, new)
open(p, 'wb').write(s.replace('\n', style).encode('utf-8'))
print('[OK] NightMode import 补齐')
