# Coda · 安卓车机版

把 iOS/macOS 上的 SwiftUI 音乐客户端 **Coda** 移植成 Android 原生车机应用：横屏 1920×720，Kotlin + Jetpack Compose + Media3(ExoPlayer)。

上游：https://github.com/Wow-CaiCai/Coda （Swift / SwiftUI，AGPL-3.0）。本仓库是独立重写的 Android 实现，**不含**上游源码副本。

## 界面截图

**车机版 · 1920×720**

![车机 1920×720 首页](docs/screenshots/car-1920x720.jpg)

**平板横屏 · 2560×1600**

![平板横屏 2560×1600 首页](docs/screenshots/tablet-landscape-2560x1600.jpg)

<table>
<tr>
<td align="center" width="50%"><img src="docs/screenshots/tablet-portrait-1600x2560.jpg" width="380" alt="平板竖屏 1600×2560 首页"><br><b>平板竖屏 · 1600×2560</b></td>
<td align="center" width="50%"><img src="docs/screenshots/phone-1080x2400.jpg" width="240" alt="手机 1080×2400 首页"><br><b>手机版 · 1080×2400</b></td>
</tr>
</table>

## 运行形态

| 项 | 值 |
| --- | --- |
| 目标设备 | Android 车机 / 横屏大屏 |
| 设计分辨率 | 1920×720（也适配 1280×720、1920×1080，按 dp 等比） |
| minSdk / targetSdk | 26 / 36 |
| 方向 | 固定横屏 |
| 包名 | `com.coda.music` |

## 车机布局

整体是三段式：左侧固定栏 + 主内容区 + 底部悬浮播放条，主内容区滚动时不被播放条遮挡。

```
┌───────────────┬────────────────────────────────────────────┐
│ 侧栏 332dp    │ 主内容区（推荐 / 探索 / 账户 / 库 / 详情…） │
│ 身份行 50dp   │                                            │
│ 音乐 / 我的   │  卡片 178dp、圆角 22                        │
│ 创建的歌单    │                                            │
│ 收藏的歌单    │                                            │
├───────────────┴────────────────────────────────────────────┤
│ 悬浮播放条 74dp：封面 44｜标题/歌手｜进度｜9 个圆形按钮      │
└────────────────────────────────────────────────────────────┘
```

- 侧栏 332dp：身份行 50dp（38dp 平台头像 + 平台名 + 在线点 + chevron，右侧 44dp 设置齿轮），下面「音乐 / 我的」两组入口，再往下是「创建的歌单」「收藏的歌单」。
- 平台切换浮层：贴着侧栏展开，宽 268dp，44dp 一行，5 个平台 + 「登录 / 管理账号」，当前平台用强调色标出。
- 主内容区：推荐页是卡片网格（178dp 方卡、圆角 22、底部黑色渐隐 + 标题/副标题），其它页为列表与详情页，内容底部留 74dp 给播放条。
- 悬浮播放条：左侧曲目块，中间进度条与时间，右侧 9 个按钮——收藏星、上一首、播放/暂停、下一首、音量、输出设备、歌词、队列、更多。
- 登录 sheet：居中卡片，宽约 380dp；顶部 5 个平台图标切换器（22dp 品牌图标 + 短名），下面是通道切换（QQ / 微信）、二维码、状态文字、刷新二维码、取消。
- 图标统一走内嵌图标字体（SF 命名），尺寸 13 / 16 / 17 / 20 / 22 / 24 dp，不依赖系统图标集。

## 功能对照

「mac 端」指上游 SwiftUI 实现，「Android 端」指本仓库实现。

| 功能 | mac 端 | Android 端 | 状态 |
| --- | --- | --- | --- |
| 侧栏导航（推荐 / 探索 / 账户 / 库） | `SidebarView` | `CarShell` 侧栏 | 完成 |
| 平台身份行 + 平台切换 | `AccountSwitcher` | 身份行 + 平台浮层 | 完成 |
| 登录（扫码） | `LoginSheet` + 插件 `login` | `LoginScreen`：5 平台、QQ/微信通道、二维码轮询 | 完成 |
| 多账号 | `AccountStore` | 本地账户表，按平台隔离 | 完成 |
| 推荐页卡片网格 | `HomeView` | `HomeScreen`（178dp 卡片网格） | 完成 |
| 搜索 | `SearchView` | `SearchScreen` + 搜索历史 | 完成 |
| 歌单 / 专辑 / 歌手详情 | `Detail*View` | `DetailScreens` | 完成 |
| 正在播放 | `NowPlayingView` | `NowPlayingScreen`（封面 / 歌词 / 输出设备 / 队列） | 完成 |
| 歌词 | `LyricsView` | `LyricsPane` + LRC 解析 | 完成 |
| 底部播放条 | `PlayerBar` | `CarPlayerBar`（9 按钮布局一致） | 完成 |
| 播放引擎 | AVPlayer | Media3 ExoPlayer + `PlaybackService` | 完成 |
| 输出设备按钮 | `PlaybackDeviceButton` | 播放条 + 正在播放页（本机扬声器图标） | 简化（不做 AirPlay） |
| 听歌报告 | `ListeningReportView` | `ListeningReportScreen` | 完成 |
| 设置页 | `SettingsView` | `SettingsScreens`（账号 / 缓存 / 插件 / 关于） | 完成 |
| 插件（`.codaplugin`） | `PluginManager` | `PluginManager` + 隐藏 WebView 跑 JS（`assets/plugin`） | 完成 |
| 插件源（https 索引） | `PluginIndexesView` | `PluginIndexesScreen` + `PluginIndexRepository` | 完成 |
| 插件可更新提示 | `PluginsView` 可更新区 + 设置红点 | 插件页「可更新」区 + 设置红点 | 完成 |
| 自定义源（LX 脚本） | `CustomSourcesView` | `CustomSourcesScreen` + `lx/` 运行时（`assets/lx`） | 完成 |
| 下载 / 本地音乐 | `DownloadManager` | `DownloadManager` + `LocalMusicScanner` | 完成 |
| 音乐云盘 | 云盘列表 | 侧栏入口 + 列表 | 简化 |
| AutoMix（CoreML 混音） | CoreML | — | 未移植（无等价模型） |
| iCloud 同步 | CloudKit | — | 未移植（改为本地文件存储） |
| 加密音频（qmc 等） | 内置解密 | — | 不支持 |
| CarPlay / Live Activity / App Intents | Apple 平台能力 | — | 不适用 |

插件与音乐源都是运行时由用户自行安装的内容，本仓库只提供宿主与 SDK 桥接（`assets/plugin/prelude.js`、`assets/lx/prelude.js`），不含任何插件包或音源脚本。

## 构建

需要 JDK 17 与 Gradle 9.5.0（AGP 9.3.0）。工程关闭内置 Kotlin（`android.builtInKotlin=false`），并允许中文/空格路径（`android.overridePathCheck=true`）。

```bash
export JAVA_HOME=/path/to/jdk-17

gradle -p CodaAndroid :app:assembleDebug

# 产物
CodaAndroid/app/build/outputs/apk/debug/app-debug.apk
```

要点：

- `local.properties` 不入库，按本机 SDK 路径自行生成（`sdk.dir=...`）。
- 首次构建下载 Media3 / Compose / Coil 依赖，之后增量构建约数秒。
- debug 包用调试签名，仅供测试；发布请自行配置 release keystore，签名文件与口令一律不要提交。
- 必须用 JDK 17；AGP 9.3 对 JDK 21 的兼容性未验证。

## 许可

- 本移植沿用上游许可：**AGPL-3.0**（GNU Affero General Public License v3.0）。完整文本见 `LICENSE` 或 https://www.gnu.org/licenses/agpl-3.0.txt 。
- 上游项目 Wow-CaiCai/Coda 采用 AGPL-3.0；本仓库是其衍生作品，分发、修改或通过网络提供服务时，需同样以 AGPL-3.0 开放对应源码。
- 各音乐平台的名称、图标、商标归各自权利人所有；仓库内的平台图标仅用于标识登录来源，不表示任何官方关联或授权。
- 插件与音源脚本由第三方作者提供，其许可与合规性由使用者自行确认。

## 仓库与分发约定

- 仓库只放 Android 工程源码（`CodaAndroid/`）、图标资源与文档。
- **不入库**：插件安装包（`*.codaplugin`）、LX 音乐源脚本（`lx_sources/`、`*.lx.js`）、示例插件、APK/IPA 等构建产物、`dist/`、上游源码副本、调试截图与中间产物（`docs/screenshots/` 下的文档配图除外）。
- **不入库**：签名密钥、证书、口令、Token、`local.properties`，以及任何个人账号信息与本机绝对路径。
- 分发 APK 时同样不带插件包与音源脚本，避免把第三方内容随包扩散；插件与源由用户在应用内自行添加。
- 本仓库不收集任何用户数据；登录态 Cookie 只保存在设备本地，卸载即清。

因此克隆本仓库得到的是「干净的宿主 + UI 实现」：能编译、能出包、能跑 UI 与播放，但**开箱没有可用的音乐平台能力**——插件与音源需要你自己在应用内安装。

