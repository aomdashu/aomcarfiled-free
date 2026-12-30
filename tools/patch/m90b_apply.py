# -*- coding: utf-8 -*-
"""m90b：把 dash / thirds 的「固定双卡编排」收成一个 helper。

m90 先只改了 thirds。复查时发现 dash 是同一个缺陷（slotIds 写死 time,media，
长按把卡拖到另一格同样会被盖回去），只是它没有格间白条、用户还没撞上。
两处语义本来就一致，收成 pairOrder()：
  - 两张都在 → 先后跟随组件列表（换位才落得下去）
  - 缺一张   → 回固定位、缺的那格留空

顺带订正 HomeActivity#onSwapRows 的注释：thirds 的 grip index 0 是地图缝
（layoutThirds 里 Grip(land, i)，i 从 0 起），减 1 得 -1 自然跳过，
不是"段号含地图"。

三个文件都是纯 CRLF、无 BOM。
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

P = "app/src/main/java/cn/wayecai/leghome/widget/LayoutPreset.java"
H = "app/src/main/java/cn/wayecai/leghome/HomeActivity.java"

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


# ---- dash 分支改成 helper ----
rep(
    """        if ("dash".equals(id)) {
            String[] fixed = {"time", "media"};
            for (int i = 0; i < count && i < fixed.length; i++) {
                if (available == null || contains(available, fixed[i])) order[i] = fixed[i];
            }
            return order;
        }
""",
    """        if ("dash".equals(id)) {
            pairOrder(order, count, available, "time", "media");
            return order;
        }
""",
    "dash-pair",
)

# ---- thirds 分支内部改成 helper，保留 m90 的注释 ----
rep(
    """            boolean hasMedia = available == null || contains(available, "media");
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
""",
    """            pairOrder(order, count, available, "media", "time");
            return order;
""",
    "thirds-pair",
)

# ---- 新增 helper ----
rep(
    """    private static boolean contains(String[] ids, String wanted) {
        if (ids != null) for (String cid : ids) if (wanted.equals(cid)) return true;
        return false;
    }
""",
    """    private static boolean contains(String[] ids, String wanted) {
        if (ids != null) for (String cid : ids) if (wanted.equals(cid)) return true;
        return false;
    }

    /**
     * 固定双卡版式的槽位编排（dash 与 thirds）。
     *
     * 两张卡都在时**先后跟随组件列表**：单击格间白条、长按把卡拖到另一格，
     * 都是先改列表顺序再重建，编排必须随之变化，否则交换等于白做。
     * 缺一张时回固定位、缺的那格留空 —— 不让剩下的卡跳到自己不熟的格子。
     */
    private static void pairOrder(String[] order, int count, String[] available,
                                  String first, String second) {
        boolean hasFirst = available == null || contains(available, first);
        boolean hasSecond = available == null || contains(available, second);
        if (available != null && hasFirst && hasSecond) {
            int at = 0;
            for (String cid : available) {
                if (at == count) break;
                if (first.equals(cid) || second.equals(cid)) order[at++] = cid;
            }
        } else {
            if (hasFirst && count > 0) order[0] = first;
            if (hasSecond && count > 1) order[1] = second;
        }
    }
""",
    "pairOrder-helper",
)

io.open(P, "wb").write(text.encode("utf-8"))

text = load(H)
rep(
    """            public void onSwapRows(int index) {
                // 三等分/条三套缝上点一下：对调相邻两卡（这些版式无编排，
                // 列表序即槽位序）。松手不重排几何——卡内容互换即可。
                // 三卡的段号含地图，不能拿它直接交换全局组件列表中的其他卡。
                if ("thirds".equals(preset.id)) index--;
                if (index >= 0) swapSlots(index, index + 1);
            }
""",
    """            public void onSwapRows(int index) {
                // 格间白条点一下：对调相邻两卡（列表序即槽位序），松手不重排几何。
                // 三卡布局的格0 是地图位、它的缝 grip index 就是 0，减 1 落成 -1
                // 自然跳过：地图不参与换位，只换右边那两张卡。
                if ("thirds".equals(preset.id)) index--;
                if (index >= 0) swapSlots(index, index + 1);
            }
""",
    "onSwapRows-comment",
)
io.open(H, "wb").write(text.encode("utf-8"))
print("done")
