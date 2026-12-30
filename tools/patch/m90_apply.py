# -*- coding: utf-8 -*-
"""m90：三卡布局单击小白条切换组件位置失效。

用户指令：「三卡布局单击小白条切换组件位置功能失效」

实测复现（MuMu，1280x720 横屏，layout_preset_l=thirds，widgets=time,media）：
  点音乐|时间之间的白条 → 偏好确实被写成 widgets=media,time（swapSlots 成功），
  但屏幕纹丝不动，仍是「地图 | 音乐 | 时钟」。

根因：LayoutPreset.slotIds 的 thirds 分支把顺序写死成 {"media","time"}。
swapSlots 改的是 Prefs.widgets 的列表顺序，populate/applyLayout 再调 slotIds
时又被固定顺序盖回去，等于白改。

修法：thirds 的两个槽位仍是「媒体 + 时间」这两张固定卡，但**先后跟随组件
列表里的出现顺序**。缺一张时仍回固定位（媒体缺失 → 第一格留空、时间仍在
第二格），与既有「删除固定卡保留空位」自检同口径。

红线：两个文件都是纯 CRLF、无 BOM，全程二进制读写。
"""
import io
import sys

def load(p):
    raw = io.open(p, "rb").read()
    assert raw[:3] != b"\xef\xbb\xbf", p + " 带 BOM，停手"
    text = raw.decode("utf-8")
    crlf = text.count("\r\n")
    bare = text.count("\n") - crlf
    assert crlf > 0 and bare == 0, p + " 行尾不纯（裸 LF %d）" % bare
    return text

def save(p, text):
    io.open(p, "wb").write(text.encode("utf-8"))

P = "app/src/main/java/cn/wayecai/leghome/widget/LayoutPreset.java"
S = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"

text = load(P)


def rep(old, new, tag):
    global text
    old = old.replace("\n", "\r\n")
    new = new.replace("\n", "\r\n")
    n = text.count(old)
    if n != 1:
        sys.exit("锚点[%s]命中 %d 次，停手" % (tag, n))
    text = text.replace(old, new)
    print("ok", tag)


# ---- 1. slotIds：thirds 顺序跟随列表 ----
rep(
    """        if ("duo".equals(id) || "thirds".equals(id)) {
            String[] fixed = "thirds".equals(id) ? new String[]{"media", "time"}
                    : new String[]{"media"};
            for (int i = 0; i < count && i < fixed.length; i++) {
                if (available == null || contains(available, fixed[i])) order[i] = fixed[i];
            }
            return order;
        }
""",
    """        if ("duo".equals(id)) {
            if (count > 0 && (available == null || contains(available, "media"))) {
                order[0] = "media";
            }
            return order;
        }
        if ("thirds".equals(id)) {
            /*
             * 三卡布局的两格固定是「媒体 + 时间」这两张卡，但**先后跟着组件列表
             * 走**：格间白条单击/拖动换位就是靠这一条落地的。
             *
             * 2026-11-14 用户报「三卡布局单击小白条切换组件位置失效」：上一版这里
             * 写死 {"media","time"}，swapSlots 明明把列表改成了 media,time（磁盘上
             * 能看到），populate 再调本方法又被固定顺序盖回原位 —— 屏幕上纹丝不动。
             *
             * 缺一张时仍回固定位：媒体缺失 → 第一格留空、时间留在第二格，
             * 和「删除固定卡保留空位」同一口径，不会让时间卡突然跳到自己不熟的格子。
             */
            boolean hasMedia = available == null || contains(available, "media");
            boolean hasTime = available == null || contains(available, "time");
            if (available != null && hasMedia && hasTime) {
                int at = 0;
                for (String cid : available) {
                    if (at == count) break;
                    if ("media".equals(cid) || "time".equals(cid)) order[at++] = cid;
                }
            } else {
                if (hasMedia && count > 0) order[0] = "media";
                if (hasTime && count > 1) order[1] = "time";
            }
            return order;
        }
""",
    "slotIds-thirds-order",
)

# ---- 2. layoutThirds 头注释 ----
rep(
    """     * 时间大卡。横屏三格横排（格0=地图位），竖屏三行纵排；格间小白条
     * 可拖可点。两张卡固定编排 media/time，列表里没有就留空格。
""",
    """     * 时间大卡。横屏三格横排（格0=地图位），竖屏三行纵排；格间小白条
     * 可拖可点：拖=改格权重，单击=对调相邻两卡（两卡的先后见 slotIds）。
     * 格0 永远是地图位，不参与对调；列表里缺卡就留在固定格。
""",
    "layoutThirds-comment",
)

save(P, text)

# ---- 3. 自检断言改口径 ----
text = load(S)
rep(
    """        ok("默认列表三卡创建媒体和时间", "不再重复使用时间View",
                java.util.Arrays.equals(new String[]{"media", "time"},
                        LayoutPreset.byId("thirds").slotIds(2, defaultIds)), null);
""",
    """        ok("默认列表三卡按列表顺序取媒体和时间", "两张都在时不再把媒体钉在第一格",
                java.util.Arrays.equals(new String[]{"time", "media"},
                        LayoutPreset.byId("thirds").slotIds(2, defaultIds)), null);
        ok("三卡白条换位后编排跟随列表", "单击/拖动白条写回的列表顺序必须真的换位",
                java.util.Arrays.equals(new String[]{"media", "time"},
                        LayoutPreset.byId("thirds").slotIds(2,
                                new String[]{"media", "time", "sys"})), null);
""",
    "selfcheck-thirds-order",
)
save(S, text)
print("done")
