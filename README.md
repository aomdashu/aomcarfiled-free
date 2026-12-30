# 傲桌面-免费版（aomcarfiled-free）

面向 **Android 6.0+（API 23）** 车机的超轻量、零第三方依赖桌面应用。

- **包名**：`cn.aomcarfiled.free`
- **当前版本**：`0.4.0-free-m777`（`versionCode 693`）
- **Release 体积**：约 **522 KB**
- **开源协议**：[GNU General Public License v3.0 (GPL-3.0)](LICENSE)

## 保留功能
- **3 套桌面布局**：`地图+音乐卡`、`地图+时间卡`、`一主二卡`（默认）
- **基础桌面体验**：悬浮高德地图位（支持比例拖动）、时间/表盘卡、音乐与歌词卡、天气、应用抽屉、悬浮球、旧版负一屏
- **图片壁纸 & 程序化昼夜场景壁纸**

## 构建说明

环境要求：
- JDK 17
- Gradle 7.6.4（与 AGP 7.4.2 匹配）
- Android SDK `compileSdk 33` / `buildTools 33.0.2`

构建命令：
```bash
gradle --no-daemon assembleDebug
gradle --no-daemon assembleRelease
```

### 签名配置（可选）
开源仓库不包含签名私钥。如需打出已签名 Release 包，请在环境变量或 `local.properties` 中配置：
```properties
KEYSTORE_PATH=/path/to/your.jks
KEYSTORE_PASSWORD=your_store_password
KEY_ALIAS=your_alias
KEY_PASSWORD=your_key_password
```

## 开源协议
本项目基于 [GPL-3.0](LICENSE) 协议开源。
