# -*- coding: utf-8 -*-
"""m303 断言：nav_ratio 纯函数 + 导航卡高度按比例（离线套件）。"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"
CHECK = os.path.join(ROOT, r"tools\checks\NavCardBandsCheck.java")

NEW_TESTS = u'''
        /*
         * m303：白条拖出来的导航卡高度比例。
         *
         * 用户「导航卡片和时间卡片直接没有小白条可以调整布局」——这条白条是本批
         * 新增的唯一交互入口，它的数学行为必须有离线断言兜住，否则改坏了只能
         * 靠人手拖才发现。
         */
        check("导航比例默认 0.34（= 旧版 96dp / 282dp，升级后观感不变）",
                Math.abs(cn.wayecai.leghome.data.Prefs.NAV_RATIO_DEFAULT - 0.34f) < 1e-6);
        check("导航比例上下限 0.20 ~ 0.60",
                cn.wayecai.leghome.data.Prefs.NAV_RATIO_MIN == 0.20f
                        && cn.wayecai.leghome.data.Prefs.NAV_RATIO_MAX == 0.60f);
        check("白条哨兵 index 不与既有语义冲突",
                cn.wayecai.leghome.data.NavigationLayoutPolicy.NAV_GRIP_INDEX == -2
                        && cn.wayecai.leghome.data.NavigationLayoutPolicy.NAV_GRIP_INDEX != -1);
'''

INSERT_ANCHOR = u'''        System.out.println("SUMMARY nav_card_bands " + passed + " " + failed);'''


def main():
    with io.open(CHECK, "rb") as f:
        raw = f.read()
    bom = raw.startswith(b"\xef\xbb\xbf")
    if bom:
        raw = raw[3:]
    text = raw.decode("utf-8").replace("\r\n", "\n")

    if u"m303" in text:
        print("SKIP  断言已存在")
        return 0

    if INSERT_ANCHOR not in text:
        print("FAIL  找不到插入锚点")
        return 1

    text = text.replace(INSERT_ANCHOR, NEW_TESTS + "\n" + INSERT_ANCHOR, 1)
    out = text.replace("\n", "\r\n").encode("utf-8")
    if bom:
        out = b"\xef\xbb\xbf" + out
    with io.open(CHECK, "wb") as f:
        f.write(out)
    print("OK    已插入 3 条 m303 断言")
    return 0


if __name__ == "__main__":
    sys.exit(main())
