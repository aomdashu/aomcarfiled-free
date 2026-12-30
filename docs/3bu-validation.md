# 3bu 验证记录 · 2026-11-06

本批修复三卡白条不跟手、第二条不能右缩，以及一主2卡时间卡缩小尾段空白。

## 检查

| 检查 | 结果 |
|---|---|
| 离线检查 | 6 套 128 项通过：6+11+19+21+27+44，台账 checks.json |
| 最终 debug 装机自检 | 49 项通过、0 失败，shots/3bu-selfcheck.txt |
| debug / release | 构建通过，release lintVital 通过 |
| 两包签名 / minSdk | apksigner API 23 校验 Verifies，v1/v2=true；minSdk=23 |
| 应用标识 / dex | cn.wayecai.leghome；均仅 classes.dex |
| 最终 crash 缓冲 | 空，shots/3bu-crash.txt |
| 原配置恢复 | 完整 XML 节点比较差异 0，shots/3bu-original-prefs.xml |
| 真车 / 真实旋转交互 | 未验；竖屏几何与纯换算已覆盖 |

## 三卡实际拖动

旧包从等宽三段开始，第二白条向右输入 80px 后，边界反向左移约 50px；
旧图：`../shots/3bu-before-right-drag.png`。

最终版本的实际 View 宽度如下（px，扣除两条格间缝）：

| 操作 | 地图 | 音乐 | 时间 |
|---|---:|---:|---:|
| 开始 | 371 | 370 | 371 |
| 第二条右拖 80px | 371 | 450 | 291 |
| 第二条拖到右限位 | 371 | 531 | 210 |
| 第一条右拖 40px | 411 | 491 | 210 |
| 第一条左拖 40px | 371 | 531 | 210 |

210px / 密度地板 1.75 = 120dp，与原定最小宽一致。
证据：`../shots/3bu-geometry.json`、`3bu-second-right-limit.png`。
另一次第二条右拖 80px 后重启，三个矩形完全相同：
`../shots/3bu-restart-geometry.json`（identical=true）。

## 时间卡拖动尾段

使用独立 `DOWN → MOVE → 截图 → MOVE → 截图 → UP`，确认不是只修松手结果：

- 时间卡从槽高 215px 的简档向上拖 30px，未松手时宿主已 INVISIBLE、零高，
  音乐从 y=14 铺到 y=706；内部顶边恢复白条可见。
- 同一手势反向 MOVE 后时间/日期/天气恢复，未出现空白宿主。
- UP 仍按最新权重执行原简/全档吸附并落盘。

证据：`../shots/3bu-time-closed-held.png`、`3bu-time-closed-held.txt`、
`3bu-time-restored-held.png`。

## 重排与性能范围

时间卡的 150ms 补测回调不再重新安排自己；只在 padding 真变时改 padding。
同档宽变只更新有差异的盘高，音乐卡只跨 120/200dp 时调整结构。
MuMu 抽查 66 帧：当前口径 janky=0，legacy 口径 11/66；P50=5ms、P90=18ms、
P95=20ms、P99=23ms。记录 `../shots/3bu-gfxinfo.txt`，不据此承诺真车帧率。

## APK

| 包 | 字节数 | SHA-256 |
|---|---:|---|
| dist/legacy-home-m3-debug.apk | 241091 | 747140E0495BA1E5BC086FF1B3724EC945B46130A826CB9307C54D3BCCBB4DC0 |
| dist/legacy-home-m7-release.apk | 196783 | F560B3F3BFB5BEC83D84E943141A813D2AD964580AAD22DBA1622164A8794BE0 |

签名/清单原始核验：`3bu-apk-verification.json`。模拟器安装本轮 debug，配置恢复原样；
release 已构建核验，供用户安装。WorkBuddy 原仓库未修改。
