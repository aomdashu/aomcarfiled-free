# -*- coding: utf-8 -*-
"""m103：地图卡片删除「地图位」标题文字。

只动 MapSlotView 的 onDraw：删掉那行标题及其独占的 Paint，
把「点一下打开 XX」上移到原标题位置，悬浮窗警告跟着上移一行。
背景 / 虚线边 / 纸飞机 / 点击与长按行为全部不变。
"""
import io

P = 'app/src/main/java/cn/wayecai/leghome/widget/MapSlotView.java'
b = io.open(P, 'rb').read()
s = b.decode('utf-8').replace('\r\n', '\n')

subs = [
(
''' * 所以这块的视觉必须诚实：虚线边、写"地图位"、标出它会拉起哪个应用，
 * 而不是画一张假装有地图的底图。
''',
''' * 所以这块的视觉必须诚实：虚线边、纸飞机标识、标出它会拉起哪个应用，
 * 而不是画一张假装有地图的底图。m103 起不再写"地图位"三个字：高德浮窗
 * 收起时那行字像没做完的占位符，用户真正需要知道的只是"点一下打开谁"。
'''
),
('    private final Paint title;\n', ''),
('        title = Ui.paint(c, 13, Ui.TEXT_DIM, 2);\n', ''),
(
'        // 矮卡让它按高度收一点，别把下面「地图位」那行顶出去。\n',
'        // 矮卡让它按高度收一点，别把下面的提示行顶出去。\n'
),
(
'''        Paint.Align old = title.getTextAlign();
        title.setTextAlign(Paint.Align.CENTER);
        hint.setTextAlign(Paint.Align.CENTER);
        warn.setTextAlign(Paint.Align.CENTER);
        cv.drawText("地图位", cx, ty, title);
        if (roomy) {
            String line = appLabel.length() > 0
                    ? "点一下打开 " + appLabel
                    : "点一下挑地图";
            cv.drawText(line, cx, ty + Ui.dpf(getContext(), 19), hint);
''',
'''        Paint.Align old = hint.getTextAlign();
        hint.setTextAlign(Paint.Align.CENTER);
        warn.setTextAlign(Paint.Align.CENTER);
        if (roomy) {
            String line = appLabel.length() > 0
                    ? "点一下打开 " + appLabel
                    : "点一下挑地图";
            cv.drawText(line, cx, ty, hint);
'''
),
(
'''                cv.drawText("悬浮窗未授权 · 长按这里去开启", cx,
                        ty + Ui.dpf(getContext(), 38), warn);
''',
'''                cv.drawText("悬浮窗未授权 · 长按这里去开启", cx,
                        ty + Ui.dpf(getContext(), 19), warn);
'''
),
('        title.setTextAlign(old);\n', '        hint.setTextAlign(old);\n'),
]

for old, new in subs:
    n = s.count(old)
    assert n == 1, 'anchor count %d for %r' % (n, old[:48])
    s = s.replace(old, new, 1)

assert 'cv.drawText("地图位"' not in s
assert 'title.' not in s and 'Paint title' not in s
io.open(P, 'wb').write(s.replace('\n', '\r\n').encode('utf-8'))
print('MapSlotView patched, lines', s.count('\n') + 1, 'bytes', len(s.encode('utf-8')))
