# -*- coding: utf-8 -*-
"""m310 文档三段：CHANGELOG 头 + README 第 2 行 + DEV-SUMMARY 3ej218 节。"""
import io
import os

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

CHANGELOG_ENTRY = """## 2026-12-01（音乐组件重做成三形态 + 左滑切歌词模式 · m310 开发版）

### 需求

用户给了一张三格设计稿：「重新定义音乐组件，123 三种布局，增加一个左滑卡片变成歌词模式卡片」。

确认过的三点：
- 旧卡（mini 小卡 / lyric 歌词卡）**合并进 media**，自动迁移；
- 左滑**循环**切换三形态；
- 歌词模式底部按设计稿改成**上一首 / 暂停 / 下一首**（图上画的是随机/循环，用户选了前者）。

### 合并：三张卡 → 一个组件的三种看法

改前是三个独立组件，职责是"补丁式分工"：

| 组件 | 原来的定位 |
| --- | --- |
| `MediaCard`（media） | 组合卡：媒体 + 歌词 + 控件 |
| `MiniMediaCard`（mini） | 矮格也能操作播放器 |
| `LyricCard`（lyric） | 词可以单独去窄列 |

用户要的是**同一个播放器的三种看法**，而"我要哪种"本来就该由卡片按空间和手势决定。

m310 起 `media` 一个 id 挂三形态，`WidgetRegistry.migrate` 把 mini/lyric **折回 media**
（返回 null 会让那张卡整个消失；折回则是"它变成了同一个播放器的另一种看法"，内容一字不少）。

### 三形态

```
① FULL  完整竖卡：工具行 → 大封面 → 歌名/歌手 + 歌词双行 → 进度条 → 底部三键
② ROW    横向窄卡：左小封面 → 歌名/歌手 → 右侧小控制组 → 进度条（一行式）
③ LYRIC  歌词模式：当前句大标题 → 两句副行 → 进度条 → 小封面+歌名 / 三键
```

**形状自动、模式手动** —— 这是本批最重要的一个取舍：

- ①② 由**尺寸**决定（≥200dp 完整卡，压矮了横排）。拖白条是高频动作，不该每拖一次
  再选一次形态。
- ③ 由**左滑**触发并**落盘**。那是语义切换（我要看词），不是改大小；
  自动推断做不到也不该做。

口径抽成纯函数 `data/MediaShape`（`autoFor` / `resolve` / `nextOnSwipeLeft` /
`nextOnSwipeRight` / `persists`），离线 31 条断言逐个守边界值和循环互逆。

### 左滑手势：为什么不与既有手势打架

桌面已有三条横向手势：右滑进负一屏、拖分隔条、拖卡片换位。卡片内部子 View
（MediaWidget/MediaControls）只处理点击，横向滑动目前**无人认领**。

判据是「水平位移 > 竖直位移 × 1.5」—— 明确偏水平才认。纵向滑动留给切视频壁纸（m307）
和拖卡换位；斜向手交给宿主，避免"拖卡拖到一半突然换了形态"。

只在判定成立之后才 `requestDisallowInterceptTouchEvent`，不消费 DOWN ——
子 View 的"点封面打开音乐应用"一字不变。

### 落地时实测修掉的三处

1. **歌词模式封面吃掉半张卡**：第一版给 media 0.8 权重，封面仍占上半张（≈150px），
   歌词挤成右上角一小团。改成 **52dp 固定窄带**（歌词拿走剩余高度）——
   权重会随卡高浮动，封面就越长越大；固定高度才能保证比例恒定。
2. **compact 模式不画歌名**：`MediaWidget` 在 compact 下 `return`，而形态 2/3 都需要歌名。
   新增 `setBandMode(boolean)` 与 `compact` **拆开**：compact 管"怎么排"（横排/字号），
   bandMode 管"要不要画歌名"。合成一个布尔会让旧的横排紧凑档突然冒出歌名、挤掉两键。
3. **歌名压在封面上**：`if (compact) coverX = (w - s) / 2f` 把封面强行居中，
   而 row 分支的 `rowTextX` 仍按"封面在左"算。bandMode 下跳过居中即解决。

### 装车踩到的一处断言不匹配

自检三条（紧凑媒体封面放大 / 三键或两键 / 恢复 200 净高退出紧凑档）通过反射调
`applySegments(int)`，而内部实现已改成 `applyShape(w,h)` → `NoSuchMethodException` 全红。
**那是断言没跟上，不是功能坏了**：保留一个语义等同的 `applySegments(int)` 入口
（高度就是决定形态的唯一输入）。

另两条断言验的是**旧紧凑档设计**（封面按宽度比例吃 1/3、窄卡只留两键、隐藏进度）——
那是"空间不够时的妥协"被当成设计。设计稿形态 2 要的是**三键齐全 + 固定控件宽度**，
断言按新契约重写（控件宽 108~168dp、三键全命中、歌词退场）。

### 改动文件

| 文件 | 改动 |
| --- | --- |
| `data/MediaShape.java` | 新增（三形态纯函数口径） |
| `data/Prefs.java` | 新增 `media_lyric_mode` 读写 |
| `card/MediaCard.java` | 重写为三形态（共用同一批子 View，切形态不 new 不建位图） |
| `widget/MediaWidget.java` | 新增 `setBandMode`；bandMode 下不居中封面、照常画歌名 |
| `widget/LyricWidget.java` | 新增 `setAlign` / `setLines`（形态可压过用户偏好） |
| `data/LyricLineLayout.java` | 新增 `fixed()`（歌词模式用固定行数，不走按高度自塞） |
| `widget/WidgetRegistry.java` | mini/lyric 折回 media |
| `CheckTimeMedia.java` | 三条态断言按新契约重写 |
| `tools/checks/MediaShapeCheck.java` | 新增（31 条） |
| `tools/checks/RegistryMigrateCheck.java` | mini/lyric 断言反转 |

### 验证

- 已编译：`BUILD SUCCESSFUL`（`versionCode 246` / `0.4.0-m310`）
- 离线检查通过：**31 套 / 717 条，0 失败**（新增 mediashape 31 条）
- 装机自检：**306 / 0**
- 三形态逐个截图确认：
  - `shots/m310/shape_full.png` 完整卡（封面 + 歌名 + 歌词 + 进度 + 三键）
  - `shots/m310/shape_row4.png` 横排（小封面 + 歌名 + 三键，一行式）
  - `shots/m310/lyric_v2.png` 歌词模式（三行分层、当前句放大、顶部小封面+歌名）
- 左滑实测：`media_lyric_mode` 由 false → true 落盘，重启后仍保持歌词模式
- `logcat` 无 `FATAL EXCEPTION` / `ANR in` / `has died`

### 边界（如实记录）

- 左滑循环顺序是 `FULL → LYRIC → ROW → FULL`，不按编号排：完整卡上左滑动机几乎一定是
  "我要看词"；ROW 上左滑多半是想回完整卡，所以先回 FULL 再进 LYRIC。
- 歌词模式强制三行（当前句 + 后两句）且居中，**压过用户的歌词对齐偏好** ——
  那是设计稿的结构要求，不是偏好问题。完整卡/横排仍尊重偏好。
- 极矮的横排（约 57dp）三键仍齐全，键半径会缩到下限；再矮就没试过。
- `MediaFxView`（粒子）只在完整卡与歌词模式出现，横排窄条上整块隐藏（纯噪声且挡文字）。
"""

README_LINE = (
    "2026-12-01 m310：音乐组件重做成**一个组件三形态**（用户给三格设计稿「重新定义音乐组件，123 三种布局，"
    "增加一个左滑卡片变成歌词模式卡片」）。①FULL 完整竖卡 ②ROW 横向窄卡 ③LYRIC 歌词模式；"
    "旧 mini/lyric 两卡**合并进 media** 并由 `WidgetRegistry.migrate` 折回（返回 null 会让卡整个消失）。"
    "核心取舍是**形状自动、模式手动**：①②由尺寸决定（≥200dp 完整、压矮横排，拖白条是高频动作不该每拖一次再选一次），"
    "③由左滑触发并落盘（语义切换不是改大小，自动推断做不到）。口径抽成纯函数 `data/MediaShape`，新增 31 条离线断言守边界与循环互逆。"
    "左滑判据「水平位移 > 竖直位移×1.5」且不消费 DOWN，与右滑进负一屏/拖分隔条/拖卡换位/切视频壁纸互不打架。"
    "实测修掉三处：歌词模式封面吃半张卡（0.8 权重→52dp 固定窄带，权重会随卡高浮动、固定高才比例恒定）；"
    "compact 下 MediaWidget 不画歌名（新增 `setBandMode` 与 compact **拆开**——compact 管怎么排、bandMode 管要不要画歌名，"
    "合并会让旧横排档冒歌名挤掉两键）；歌名压封面（`if(compact) coverX=居中` 与 row 的 rowTextX 打架）。"
    "另修断言不匹配：自检反射调 `applySegments(int)` 而实现已改 `applyShape(w,h)` → NoSuchMethodException 全红（断言没跟上、非功能坏）；"
    "另有两条验的是旧紧凑档「封面按比例吃 1/3、窄卡只留两键」，那是妥协被当设计——按设计稿改成「三键齐全 + 控件宽 108~168dp」。"
    "离线 31 套 717 条全绿；自检 306/0；三形态装机截图逐个确认；左滑落盘且重启保持；crash 0。"
)

DEV_SECTION = """## 3ej218 · m310 音乐组件三形态（完整 / 横排 / 歌词）+ 左滑切换

| 项 | 之前 | 现在 |
| --- | --- | --- |
| 组件数 | media / mini / lyric 三个独立卡 | **一个 media 挂三形态** |
| 形态切换 | 只随尺寸自动伸缩（同一布局的缩放） | 尺寸自动切 ①②，左滑切 ③ |
| 歌词模式 | 无 | 当前句大标题 + 两句副行 + 顶部小封面歌名 |
| 旧卡 | mini/lyric 原样通过 | 折回 media，桌面数据不丢 |

### 一、为什么会"重新定义"，而不是加一个形态

用户的原话是「重新定义音乐组件，123 三种布局」。设计稿里三种形态是**三种不同的信息组织**，
不是同一种布局的缩放：

```
①  封面是主角：大图在上、歌名歌手、歌词双行、进度条、三键沉底
②  一行式：小封面、歌名、右侧小控制组，横向排
③  词是主角：当前句放大居中、后两句弱化，封面缩成顶部一条提示
```

而改前的 `MediaCard` 只有「按高度切三段」：≥200dp 全档、120~200dp 去掉歌词、<120dp 竖排紧凑。
那是**同一套结构的伸缩**，与设计稿的三种组织方式不是一回事。

### 二、合并三张卡，而不是再加第四种形态

改前是三个独立组件，各自的定位都是"补丁"：

- `MiniMediaCard`：矮格也能操作播放器
- `LyricCard`：词可以单独摆到窄列

它们的共同点是**共享全部数据**（同一个 `MediaBridge`）、**共享全部绘制积木**
（`MediaWidget` / `MediaControls` / `LyricWidget`）。拆成三张卡的代价是让用户自己选
"我要哪种"，而这件事本来就该由卡片按空间和手势决定。

合并后 `WidgetRegistry.migrate` 把 mini/lyric 折回 media。为什么不是返回 null：
那会让用户桌上那张卡**整个消失**（"我的音乐卡不见了"）；折回是"它变成了同一个播放器的
另一种看法"，内容一字不少。

### 三、形状自动、模式手动 —— 本批最关键的取舍

这是唯一需要真正想清楚的地方：

| | ①② 尺寸派生 | ③ 用户手势 |
| --- | --- | --- |
| 触发 | 卡片多高 | 左滑 |
| 性质 | 环境的产物 | 语义选择（我要看词） |
| 是否落盘 | **不需要** | **需要** |

**为什么 ①② 不能落盘**：拖白条改大小是高频动作。如果每次都把"现在是什么形态"记下来，
下次打开读到 FULL、卡片却只有 120dp，就得到「用户选了完整卡但放不下」这种自相矛盾的状态。
所以 `MediaShape.persists()` 只对 LYRIC 返回 true，Prefs 里也只存 `media_lyric_mode` 一个布尔。

**为什么 ③ 不能自动推断**：「这张卡够不够高」和「用户现在想看词还是想看封面」是两件
正交的事。能自动推断前者，推不了后者。

### 四、左滑循环顺序不是按编号排的

```
FULL → LYRIC → ROW → FULL
```

- 完整卡上左滑，动机几乎一定是"我想看词" → 直接进 LYRIC
- ROW 上左滑多半是"这卡太小了，我想回完整" → 先回 FULL，而不是跳进 LYRIC
  （LYRIC 在极矮时排不下大标题）

`nextOnSwipeRight` 显式写出来而不是"左滑三次"：循环顺序一改，两个方向会静默失配；
显式写两处，改的时候必须同步改 —— 这种"必须同步"的重复比隐式推导安全。
离线断言里有一条 `左滑与右滑严格互逆` 专门守这个。

### 五、落地时实测修掉的三处（都不是设计问题，是实现细节）

**① 歌词模式封面吃掉半张卡**

第一版给 media `0.8` 权重、lyric `2.2`。实测封面仍占上半张（≈150px），歌词被挤成
右上角一小团 —— 与设计稿"当前句是主标题"完全相反。

根因：**权重是比例的，会随卡高浮动**。改成 `52dp` 固定窄带：
封面高度恒定，歌词拿走剩余的全部高度。设计稿要的是"封面只是提示这是哪首"，
不是"封面和词按 0.8:2.2 分"。

**② `compact` 下不画歌名**

`MediaWidget.onDraw` 末尾有一句 `if (compact) return;` —— 既有语义是"卡片压矮了，
把文字空间让给播放控件"。而形态 2、3 都需要歌名。

新增 `setBandMode(boolean)`，与 `compact` **拆开**：

- `compact` 管**怎么排**（横排/字号）
- `bandMode` 管**要不要画歌名**

合成一个布尔会怎样：旧的横排紧凑档会突然冒出歌名、把两键挤掉 —— 那是另一处回归。

**③ 歌名压在封面上**

`if (compact) coverX = (w - s) / 2f` 把封面强行居中，而 row 分支的 `rowTextX`
仍按"封面在左"计算 → 文字画在封面上。bandMode 下跳过居中即解决。

**三个问题的共同点：`compact` 这个既有开关承担了两件不同的事。**
一旦新需求要"只用其中一件"，就必须把它拆开 —— 继续加条件判断只会越来越难读。

### 六、装车踩到的一处断言不匹配（值得记下来）

自检三条通过反射调 `applySegments(int)`：找 → 套 → 量。而内部实现已改成
`applyShape(w, h)`，反射找不到方法，三条直接 `NoSuchMethodException` 全红。

**这不是功能坏了，是断言没跟上。**两种修法：

- 改断言去反射新签名 —— 但它需要宽高两个参数，而断言手上只有高度
- 保留一个语义等同的 `applySegments(int)` —— 高度本来就是决定形态的唯一输入

选了后者。**"反射式断言"天然脆弱**：它把内部方法名变成了外部契约，
重命名重构就会误报。这一点以后要留意。

另两条断言更麻烦：它们验的是**旧紧凑档的设计**（封面按宽度比例吃 1/3、
窄卡只留两键、隐藏进度条）。那是"空间不够时的妥协"被当成了设计。
设计稿形态 2 要的是**三键齐全 + 控件宽固定 108~168dp**，断言按新契约重写。

### 验证

| 项 | 结果 |
| --- | --- |
| 编译 | `BUILD SUCCESSFUL`（versionCode 246 / 0.4.0-m310） |
| 离线检查 | **31 套 / 717 条，0 失败**（新增 mediashape 31 条） |
| 自检 | **306 / 0** |
| 完整卡 | 封面 + 歌名 + 歌词 + 进度 + 三键 |
| 横排卡 | 小封面 + 歌名 + 三键，一行式 |
| 歌词模式 | 三行分层、当前句放大、顶部小封面+歌名 |
| 左滑落盘 | `media_lyric_mode` false→true，重启后保持 |
| crash / ANR | 空 |

### 教训

**「重新定义」类需求，先确认它要改的是"结构"还是"外观"。**

设计稿三种形态是三种信息组织方式，而旧代码只有一套结构的伸缩。如果按"加一个形态"
去理解，就会在旧的伸缩逻辑上叠条件，越叠越乱 —— 实际做的是把三个组件**合并**
成一个、内部换一套结构。

第二个：**一个布尔开关承担两件事时，新需求要拆它，不能继续加条件。**
`compact` 同时管"怎么排"和"要不要画文字"，形态 2/3 只需要前者，于是必须拆。
继续写 `if (compact && !isLyric && !isRow)` 这种，读的人已经无法预测行为了。
"""


def write_crlf(path, text, bom):
    data = text.replace("\r\n", "\n").replace("\n", "\r\n")
    enc = "utf-8-sig" if bom else "utf-8"
    with io.open(path, "w", encoding=enc, newline="") as f:
        f.write(data)


def main():
    p = os.path.join(ROOT, "CHANGELOG.md")
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        old = f.read()
    write_crlf(p, CHANGELOG_ENTRY + old, bom=False)
    print("CHANGELOG ok")

    p = os.path.join(ROOT, "README.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        lines = f.read().replace("\r\n", "\n").split("\n")
    assert lines[0].startswith("# 傲哈桌面"), lines[0][:40]
    lines.insert(1, README_LINE)
    write_crlf(p, "\n".join(lines), bom=True)
    print("README ok, line2 starts:", lines[1][:30])

    p = os.path.join(ROOT, "docs", "DEV-SUMMARY.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        old = f.read().replace("\r\n", "\n")
    write_crlf(p, old.rstrip("\n") + "\n\n" + DEV_SECTION, bom=True)
    print("DEV-SUMMARY ok")


if __name__ == "__main__":
    main()
