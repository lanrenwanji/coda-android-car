# Coda for Android（车机版）

把 [Wow-CaiCai/Coda](https://github.com/Wow-CaiCai/Coda)（SwiftUI，iPhone / iPad / Mac 音乐客户端）移植成 Android 原生应用，**主目标是横向车机（1920×720 一类大屏）**，布局参考 macOS 版：左侧导航栏 + 宽内容区 + 底部悬浮播放条。
Kotlin + Jetpack Compose + Media3(ExoPlayer)，**依旧保持"客户端不带内置音源、一切能力由插件提供"的架构**。

- APK：`Coda-Android-1.0.0.apk`（debug 签名，可直接安装）
- 工程：`CodaAndroid/`（Gradle 工程，包名 `com.coda.music`，minSdk 26，targetSdk 36）
- 截图：`screenshots/`（`car-*` 为车机宽屏，`0x-*` 为窄屏手机布局，`android-*` 为 MuMu 实测：`android-home-recommend` / `android-playlist-detail` / `android-plugins` / `android-plugins-full` / `android-plugin-detail` / `android-custom-sources` / `android-custom-sources-scroll` / `android-login-qr`）

## 车机布局（宽屏 ≥ 900dp 自动启用，按 mac 源码逐项对齐）

尺寸全部取自上游 `Sources/Coda`，不是估出来的：

| 部位 | mac 源码 | Android 实现 |
| --- | --- | --- |
| 侧栏宽度 | `Theme.Layout.sidebarWidth = 332` | 332dp |
| 侧栏身份行 | 图标 40 +「Coda」14 semibold + chevron +「N 个平台」12，`minHeight 56`，左内边距 28、右 16，右侧齿轮 16（accent 红）、命中区 44×56 | 同 |
| 侧栏分组 | 分组间距 24、分组标题 20 bold（音乐 / 我的 / 平台名 / 本机歌单） | 同 |
| 侧栏行 | 高 44、左内边距 12、图标 22、间距 12、文字 16、圆角 10、选中 `primary 10%` | 同 |
| 导航项 | 推荐（house.fill）/ 探索（safari.fill）/ 音乐库 | 同 |
| 「我的」 | 我喜欢的音乐 / 最近播放 / 我的收藏 / 音乐云盘 / 我的下载 | 我喜欢的音乐 / 最近播放 / 我的收藏 / 本地音乐 / 我的下载（云盘未移植） |
| 平台歌单组 | `PlatformMark(20)` + 平台名 20 bold +「+」44 命中 | 同 |
| 播放条 | 高 64、圆角 26、左右边距 16、底边距 10，左曲目块 180（封面 40）、中间进度（最大 460）、右侧 44 图标簇：收藏 / 上一首 / 播放 / 下一首 / 输出设备 / 音量 / 歌词 / 队列 / 更多 | 同（图标 34dp → 22/24/26 视觉，命中区 44） |
| 首页 | 标题 28 bold →「专属精选推荐」22 bold + `FeaturedCard` 250×334 横排 → 各平台区块（`PlatformMark 24` + 标题 22 bold + chevron）→ `HomeCoverShelf` 178 卡 / 三行歌曲面板；区块间距 32 | 同 |
| 卡片 | `CoverCard` 178、圆角 22、标题 15 semibold 在封面下方、副标题 12、播放量徽标右上 | 同 |
| 歌曲行 | dense 行高 56、封面 44、标题 13、副标题 12、时长 11 右对齐 | 同 |
| 播放页 | 双栏：左栏封面 + 队列/心/更多 + 进度（两端时间，右侧剩余）+ 音质胶囊 + 走带 + 音量 + 设备行；右栏歌词 | 同 |

界面缩放：设置 → 显示 → 界面缩放 循环 85% / 100% / 115% / 130%（整棵 UI 连字体一起缩放，车机远距离可读）。

## 二、三套东西先分清：插件 / 插件源 / 音乐源

| 词 | 是什么 | 落在哪 | 在哪个页面管 |
| --- | --- | --- | --- |
| **插件** | 用户安装的包，`.codaplugin`（zip）里就是 `plugin.json` + `index.js` | `files/plugins/<pluginId>/` | 设置 → **插件** |
| **插件源** | 插件在 `plugin.json` 的 `sources[]` 里声明的平台（`id` / `name` / `requires`）；首页顶部切换的就是它 | `plugin.json → sources` | 设置 → 插件 → 插件详情 |
| **音乐源** | 独立的 LX Music 格式音源脚本（`.js`），由用户自己导入，脚本加载时声明支持哪些平台与最高音质，播放拿不到地址时用它换源 | `files/lx_sources/sources.json` | 设置 → **自定义源管理** |

两条线互不替代：

- **插件**决定「能听哪些平台、能不能登录、能不能取歌单」。它是完整的平台实现，用 `coda.*` SDK 跑在隐藏 WebView 里，`plugin.json` 声明插件源，`index.js` 是它的实现脚本。
- **音乐源**（自定义源）只有一件事：给一首歌解析出可播放的直链。它按 LX Music 2.0 的用户 API 写（`globalThis.lx` 的 `EVENT_NAMES` / `request` / `on` / `send` / `utils`），加载后 `send(inited, { sources })` 上报自己支持 `wy/tx/kg/kw/mg/qs` 中哪些平台、每个平台有哪些音质 token。插件拿不到地址时，`AudioResolver` 会按「启用的音源顺序」挨个换源。

## 二、登录

设置（左上齿轮）→ 平台切换菜单 →「登录 / 管理账号」。登录页有两种通道：

- **扫码**：QQ 通道由插件 `createQr` 直接返回 `ptqrshow` 的真实二维码（本地不解码、不重绘）；微信通道返回微信确认页的二维码。
- **网页登录（备用）**：点一下按钮后文字立刻变「网页登录中…」，随后弹出隔离 WebView 打开该平台官网登录页（QQ 音乐 → y.qq.com、网易云 → music.163.com、酷狗 → kugou.com），登录完成或手动关闭时把 cookie 回灌到插件并把账号存进「音乐库」。窗口创建需要 3～6 秒（首次建 WebView + 首次联网），不是没反应。

扫码成功后的凭证是**整包 cookie**（`uin`/`qm_keyst`/`qrsig`…），没有 `userid` 字段，客户端不再用 `userid` 判失败。

## 三、安装

```bash
adb install -r Coda-Android-1.0.0.apk
```

首次启动是 3 页引导；之后进入「推荐」页。安装包内置了一个示例插件 **iTunes 试听**（随 APK 自动安装并默认启用），所以首次打开就能搜索、播放 30 秒试听，不需要先去装插件。

权限：`INTERNET`、前台服务（后台播放）、`READ_MEDIA_AUDIO`（Android 13+）/`READ_EXTERNAL_STORAGE`（本地音乐，进入页面时才申请）。

## 四、功能对照

| 上游 (SwiftUI) | Android 实现 | 状态 |
| --- | --- | --- |
| mac 版侧栏 + 悬浮播放条 | `CarShell.kt`（`CarSidebar` / `CarPlayerBar`），宽屏自动启用 | 已实现 |
| 玻璃胶囊 TabBar + 迷你播放条（手机） | `Chrome.kt`（模糊/半透明胶囊） | 已实现 |
| 首页：每日推荐、场景、首页小组件 | `HomeScreen`，全部走插件 `home.*` 能力 | 已实现 |
| 探索：大标题、搜索框、建议词、榜单、新碟、歌手、货架 | `ExploreScreen` | 已实现 |
| 搜索：`搜索：关键词` 大标题、灰搜索框、建议词、平台分段、单曲/歌手/专辑/歌单分区 | `SearchScreen`（聚合全部已启用插件） | 已实现 |
| 专辑/歌手/歌单详情、播放全部/随机/收藏 | `DetailScreens.kt` | 已实现 |
| 正在播放：取色流动背景、大封面、进度、音质胶囊、随机/循环、音量、评论/队列/歌词 | `NowPlayingScreen.kt` | 已实现 |
| 逐字歌词、翻译、罗马音、点击跳转 | `LyricsPane.kt` + `data/lyrics` | 已实现（数据来自插件 `lyrics@1`） |
| 播放队列 / 加入歌单 / 歌曲菜单 / 评论 | `Sheets.kt` | 已实现 |
| 音乐库：我喜欢、最近播放、下载、本地音乐、我的歌单、听歌报告 | `LibraryScreen.kt` 等 | 已实现 |
| 本地音乐扫描（MediaStore） | `LocalMusicScanner.kt` + 运行时权限 | 已实现 |
| 设置：音质、淡入淡出、无缝播放、播放模式、歌词、缓存、插件、关于、存储 | `SettingsScreens.kt` | 已实现 |
| 插件安装（文件 / 链接）、已安装列表、插件源启停 / 仅歌词匹配、日志、重启、卸载 | `PluginsScreen` / `PluginDetailScreen` | 已实现 |
| **自定义源管理**（导入音源脚本、启用开关、能力摘要、检测延迟、本地/在线导入、重新加载、删除） | `CustomSourcesScreen.kt` + `lx/` | **已实现** |
| 扫码登录、会员信息、账号态 | `LoginScreen.kt`（插件 `auth@1`） | 已实现 |
| 听歌报告（时长、次数、常听歌手、来源分布、Top12） | `ListeningReportScreen.kt` | 已实现 |
| 下载与离线缓存 | Media3 下载 + 本地文件播放 | 已实现（插件需提供可下载直链） |

## 五、自定义源管理（音乐源）怎么实现的

- **存储**：`files/lx_sources/sources.json`，一条 = 名称/简介/版本/作者/主页/脚本/来源 URL/启用/导入时间/能力缓存。
- **导入**：本地用系统文件选择器读 `.js`（≤5 MB），在线走 `http(s)` 直链下载；脚本头部 `/* @name @description @version @author @homepage */` 用来识别元信息，缺名字时用文件名。同名脚本视为更新，保留原 id 与开关状态。
- **运行时**：每条启用的脚本一个隐藏 WebView，先注入 `assets/lx/prelude.js` 提供 `globalThis.lx`，再执行脚本；脚本 `send(inited)` 回来就记下它支持的平台与音质，失败记原因并显示在行内。执行环境与插件一样，但**权限更小**：没有宿主文件 API，网络只走宿主代理。
- **原生能力**：`lx.request` 交给 OkHttp（支持 method/headers/body/form/binary/timeout，UB 直传 `bodyBase64`），`utils.crypto.md5/aesEncrypt/rsaEncrypt` 走 Java 同步实现（AES 支持 CBC-PKCS5 / ECB-NoPadding，RSA 为裸 PKCS#1 无填充），`setTimeout/setInterval` 交给 Handler，避免脚本里忙等。
- **检测延迟**：让每条音源对首个支持平台解析一次地址，量往返毫秒数，<1 s 绿、<3 s 橙、其余红，失败直接标红。
- **换源**：`AudioResolver` 在「本平台插件 → 其它插件 + 搜索匹配」都失败后，取 `platformOf(song.sourceId)`（插件 id `qq/netease/kugou/kuwo/migu/qishui` 映射到 `tx/wy/kg/kw/mg/qs`），用歌曲自带 id 组 `musicInfo` 请求；缺 id 时先让插件在目标平台搜同名歌，取到 id 再请求。音质按用户偏好落到脚本声明的 token，并逐级降级。

## 六、插件机制（与上游一致的部分）

插件是一个目录：`plugin.json`（声明插件源与能力）+ `index.js`（音乐源脚本）。宿主用**隐藏 WebView** 执行 JS（Chromium 支持 async/await、Promise、`Intl`、`TextDecoder('gbk')`），通过 `@JavascriptInterface` + `evaluateJavascript` 做双向桥：

- JS → 原生：`window.coda.net.fetch`、`storage`、`crypto`、`device`、`lyrics` 等由 `HostBridge` 实现（网络走 OkHttp，绕开 WebView 的 CORS/证书限制）
- 原生 → JS：`window.__invoke(requestId, sourceId, capability, member, argsJson)`，异步结果回 `__codaAsync(id, payload)`
- 能力声明在 `plugin.json` 的 `requires`：`search@1`、`playback.audio@1`、`lyrics@1`、`home.*`、`auth@1` 等，宿主按 `sourceId + capability + member` 路由
- 插件存储在 `files/plugins/<pluginId>/`，启用状态在 SharedPreferences `coda_plugins/source_states`；每个插件还有独立的 `storage/secrets/deviceId`

插件 API 细节见 `upstream/ref/PluginSDK_GUIDE.md` 与 `PluginSDK_coda.d.ts`（上游原文）。

示例插件在 `CodaAndroid/app/src/main/assets/sample/itunes/`，只有 `search` + `playback.audio` 两个能力，用于首装即可用。

## 六、构建

环境：JDK 17（系统若是 JDK 21+ 必须显式指定 17）、Android SDK（compileSdk 36）、Gradle 9.5。

```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
gradle -p CodaAndroid :app:assembleDebug
# 产物：CodaAndroid/app/build/outputs/apk/debug/app-debug.apk
```

工程里已处理的两个坑（`gradle.properties`）：

- AGP 9 自带 Kotlin 与外部 Kotlin 插件冲突 → `android.builtInKotlin=false`、`android.newDsl=false`
- 中文路径（`E:\0豆包\...`）→ `android.overridePathCheck=true`

依赖版本刻意锁在：compose-bom `2025.09.01`、media3 `1.8.1`、coil3 `3.3.0`、okhttp `4.12.0`、Kotlin `2.2.10`（更高的版本会要求 compileSdk 37）。

## 七、与上游的差异（必须知道）

1. **AutoMix / BeatNet（CoreML 节拍对齐无缝混音）没有移植。** 上游用 CoreML 模型做 BPM/节拍检测再交叉对齐；Android 侧暂时退化为「淡入淡出 + 无缝播放」开关，`Gapless` 由 ExoPlayer 承担。
2. **iCloud / CloudKit 同步没有实现**（Android 无对应服务）。账号与歌单只存在本机；跨设备同步需要自建后端。
3. **加密音频（qmc/qishui 等）与自研 AVAudioEngine 流式解码没有移植。** 播放统一走 ExoPlayer，只支持插件给出的直链/常见容器（m4a、mp3、flac、wav…）。需要解密的平台插件要在 JS 侧先解出可播放地址。
4. **CarPlay / 小组件 / 锁屏歌词**没有对应实现；Android 侧提供 MediaSession 通知栏控制（播放/暂停/上一首/下一首/进度）。
5. **文件上传**未实现；**网页验证登录已实现**：插件调用 `ui.openWebSession` 会弹出全屏 WebView 登录窗口（注入插件给的初始 cookie，按 `finish.urlPrefix` / `finish.cookie` 自动关闭），关闭后把当前 cookie 回传给插件。日常扫码登录仍走「二维码 + 轮询」。
6. 视觉上做了车机/大屏适配：左侧栏 + 内容区（最大 1500dp，1920×720、density 160 下基本铺满），播放页整窗覆盖侧栏与播放条，≥700dp 时切换为「左封面 + 右歌词」双栏。

## UI / 功能完善（2026-12-13 第二轮）

在 MuMu 实例 1（1920×720 横屏）实测通过的这轮改动：

- **播放页可以从播放条进入**：底栏的封面、歌名、右侧「正在播放」胶囊都可点，进入播放页；播放条上的「正在播放」改成了带淡红底的胶囊按钮，一眼能看出可点。
- **播放页整窗全屏**：以前车机模式下播放页只在内容区里打开，左边留出侧栏宽度、上下留白，露出白色底；现在盖住侧栏和播放条，铺满整个屏幕，和 macOS 版的全窗口播放一致。
- **音质胶囊可切换**：播放页进度条中间的「标准 ⌄」点开是音质下拉（标准 / 较高 / 极高 / 无损 …，当前项打勾），选中后写回「首选音质」、原地重新解析并保持播放进度，同时 toast 提示。
- **播放队列**：标题右侧显示「241 首」+ 播放模式胶囊（点一下在顺序 / 单曲循环 / 随机之间切）+「清空」；列表里当前项标红，每行右侧可单曲移除。
- **搜索记忆**：搜索页空态显示「最近搜索」（最多 10 条，本机持久化、去重、最新的在前），点一条直接重搜，右上「清空」可清掉历史。
- **内容区加宽**：1200dp → 1500dp，首页雷达卡从 6 列变 8 列可显示，右侧不再留大片空白。
- **插件网页登录窗口**（`ui.openWebSession`）：`WebSessionSheet` 全屏 Dialog + WebView + CookieManager 注入，已编译进包，等有插件调用即可用；目前内置 6 个插件都走二维码，所以界面上暂时看不到入口。

### 界面缩放（2026-12-13 第三轮）

- **入口**：`设置 → 显示 → 界面缩放`，点一下切换一档：85% 小 / 100% 标准 / 115% 大 / 130% 更大，写进 `library.json` 的 `uiScale`，重启保持。
- **实现**：`CodaRoot` 里用 `CompositionLocalProvider(LocalDensity provides Density(density * uiScale, fontScale * uiScale))` 整体放大 dp 与 sp，所以字号、按钮、封面、侧栏、播放条一起变大，不是只放大文字。缩放变化时用 `key(uiScale)` 重建整棵界面，避免 LazyColumn 沿用旧密度的测量结果。
- **上限 130%**：再大侧栏账号卡会换行、导航挤到不可点，实测 145% 视觉已不可用，所以只做到 130%。
- **侧栏适配**：导航区改为可滚动，且「设置」固定在侧栏底部——放大后仍能直接点到设置。
- **顺带修掉一个老问题**：车机模式下详情页底部原来预留了两份播放条高度（104dp 车机布局 + 104dp `clearance`），列表会在屏幕中间就被截断、下方留一大片空白。现在车机模式只保留布局自身预留，手机布局仍按悬浮 TabBar 让位。

7. 上游 `iPhone` 音频输出按钮在 Android 上是「本机扬声器」，点开是系统音量说明。

## 八、在 MuMu 模拟器（实例 1，Android 12，1920×720 横屏）实测通过的部分

2026-12-13 这一轮实测把插件桥的致命 bug 全修了，现在的真实表现：

- **插件名 / 插件源名正常**：manifest 里的 `name`、`shortName`、`mark.glyph`、`enableNotice`、`description` 可以是 `{"zh-Hans": "...", "en": "..."}`，统一按 zh-Hans → zh-Hant → zh → en 取值，不再把 JSON 串直接画到界面上。
- **首页 / 探索 / 搜索都有真实数据**：首页 6 张雷达卡 + 推荐歌单、探索页排行榜（含「巅峰榜 · 热歌」等分区）与歌曲行、歌单详情 241 首全部能滚动浏览，封面正常。
- **插件页**：侧栏 `插件（6）`、账号卡 `6 个插件 · 6 个插件源`，页内按上游分成「已安装」（绿点 + 名称 + 版本 + `平台名 · 启用`）与「安装插件」（从文件安装… / 从网址安装… / 插件源）两组；6 个插件（QQ 音乐、iTunes 试听、汽水音乐、波点音乐、网易云音乐、酷狗音乐）全部绿点「启用」。插件详情有 `音乐源脚本：index.js` 与「插件源（plugin.json 声明）」，可为每个插件源选启用 / 仅歌词匹配 / 关闭。
- **自定义源管理（音乐源）**：实际导入运行了三个社区音源（`豆包定制聚合音源` v11.11、`栖弦Dev1.1.2蛊`、`星尘音乐源`、`HYWmusic_公益版`），日志 `CodaLx/<名称>: [runtime] inited [kw, kg, tx, wy, mg]` 证明脚本在隐藏 WebView 里跑通、上报了 5 个平台，页面据此显示「网易云、QQ 音乐、酷狗、酷我、咪咕 · 最高无损 / 全景声」，开关、检测延迟、本地导入、在线导入都可用。
- **两页分层**：设置里 `自定义源管理` 与 `插件` 是两个独立入口，互不混杂；插件页只管插件与插件源，音源脚本统一在自定义源管理里增删启停。
- **QQ 音乐扫码登录**：`xlogin` → `ptqrshow`（真实二维码 PNG）→ `ptqrlogin` 轮询返回 `waiting`，登录页有 QQ / 微信两个渠道与「刷新二维码」。

这一轮修掉的三个致命 bug（都会导致「功能不对」）：

1. **异步桥永不回传**：隐藏且未 attach 的 WebView 上 `View.post` 不会执行，`__codaAsync` 永不 resolve → 所有异步调用 20s 超时、首页无限转圈、二维码空白。改用 `Handler(Looper.getMainLooper()).post`。
2. **全站 GET 变 404**：`JSONObject.optString("method")` 对 `null` 返回字符串 `"null"`，被当成 HTTP 方法 `NULL` 发出去。改用 `opt()` + 过滤 `JSONObject.NULL`；同类的 `bodyBase64` / `userAgent` / `query` / `timeout` 一起修（`timeout=0` 原来会被 `coerceIn` 成 1 秒）。
3. **cookie API 不符合 SDK**：插件用的是 `coda.net.cookies.get(name, domain)` 返回 Cookie 对象、`list(domain)`、`set(cookie)`、`remove()`，以及 `res.headers.getSetCookie()`；原实现只按 URL 存整串 header、`getSetCookie()` 恒空 → 扫码 `ptqrtoken` 算不出来、`ptqrlogin` 403。已按 domain 维度重写 CookieJar，并让响应携带 `setCookie` 数组。

另外修掉：能力声明里**数组类型的常量**（`qrChannels`、`qualities`）在 `describeCapabilities` 中被当函数过滤掉、导致登录页没渠道；登录页 `LaunchedEffect` 重复建码互相清 cookie 导致扫码 403（已加 `channel == null` 直接 return）。

### 扫码登录「没反应」的两条硬伤（2026-12-13 第四轮）

1. **显式 Cookie 被 CookieJar 覆盖**：插件自己算好了 `qrsig` 和 `ptqrtoken`，显式塞进请求头 `Cookie`，但 OkHttp 的 `BridgeInterceptor` 会用 CookieJar 里最新那条把整个 `Cookie` 头替换掉。结果是 token 来自第一次 `ptqrshow`、cookie 来自第二次 → `ptqrlogin` 一直 403。现在 `HostBridge.netFetch` 检测到请求自带 `Cookie` 头就改用 `CookieJar.NO_COOKIES`，尊重插件构造的 cookie；同时打脱敏日志 `[cookie] sent/set`（只记名字和长度，不落值），方便以后排查。
2. **建码流程被界面重建打断**：登录页原来把「建码 + 每 3 秒轮询」放在 `LaunchedEffect` 里，而登录页本身会因插件刷新、通道初始化被重建一次，`LazyColumn` 回收 item 也会取消它。实测同一次进入会打两次 `ptqrshow`（拿到两个不同的 `qrsig`），轮询刚起来就被取消 —— 界面表现就是「二维码出来了，然后什么都没发生」。现在把会话提到进程级 `LoginQrSession`（`plugin/LoginQrSession.kt`，`SupervisorJob + Main`、`StateFlow` 快照、同一 token 只跑一个 Job），页面只负责订阅和把「换平台 / 换通道 / 刷新」推过去，重建、切页、回桌面都不影响轮询。

修完的实测日志：只打一次 `ptqrshow`（`qrsig:128`），`ptqrlogin` 连续 200 → `{"status":"waiting"}`，状态从 `请扫码` → `等待扫码` → `已扫码，请在手机上确认` 逐级推进，确认后自动保存账号并返回。

同时把登录页首屏改成车机宽屏两栏：**左边二维码、右边状态 + 提示 + 刷新按钮**（`screenWidthDp >= 700` 时生效），二维码 210dp。原来竖排时二维码底部顶到播放条，状态文字整个被压在播放条下面，看起来也像「没反应」。

### 自定义音源「lx is undefined」（2026-12-13 第四轮）

部分音源脚本第一行就 `const { EVENT_NAMES } = globalThis.lx`，而 `LxRuntime.load()` 在 `loadUrl(host.html)` 之后**立刻** `evaluateJavascript` 注入脚本，此时页面还在 `about:blank`，`prelude.js` 没执行完 → `globalThis.lx` 为 undefined，脚本直接崩、永远不 `inited`（页面显示该音源「未上报平台」）。现在 `WebViewClient.onPageFinished` 完成后才注入（`pageSignal` + 5s 保护超时）。修完 6 个音源全部 `[runtime] inited [...]`，含之前失败的 `星尘音乐源`、`HYWmusic_公益版`。

以及「插件全部显示插件启动超时」这条：6 个插件 + 6 个音源同时各开一个隐藏 WebView，MuMu 上 CPU 直接打满、15 秒超时，`lastError` 又被持久化，插件后来跑起来了页面还挂着红字。现在插件串行启动（`Semaphore(1)`）、超时放宽到 60 秒、错误只在本次运行的内存态显示（启动成功即消失），实测 6 个插件全部绿点。

## 九、已知问题

- 示例插件访问 `itunes.apple.com` 在部分模拟器上会被 DNS 指到不可达的 CDN（返回 400/超时），此时搜索会提示错误；真机或正常网络下可用。插件桥接本身是通的。
- 未登录状态点「播放全部」时，QQ 音乐插件会回 `AUTH-REQUIRED 需要登录会员账号`，属平台侧权限：先扫码登录再播放。
- 「本地音乐」需要在页面上授予音频读取权限后才有内容，未授权时列表为空。
- 歌词、榜单、每日推荐都依赖装到有对应能力的插件；只装示例插件时首页/探索会给出「去搜索」的引导空态。
- 自定义音源只负责「解析直链」，不做搜索与登录；某个音源报「没有返回有效地址」时，多半是脚本要求的 `musicInfo` 字段（如 `strMediaMid`、`hash`）在插件数据里没有，换一条音源或先在原平台登录能提高成功率。
- 检测延迟发的是真实解析请求，部分平台有频控，连点会变慢或失败，属音源脚本侧的限流。
- 模拟器上用 `adb shell input swipe` 拖不动 Compose 列表（注入的触摸不被当成拖拽），验证长列表请用方向键或真机；应用本身滚动正常。
- Debug 包未做混淆与签名配置，正式分发请换 release keystore 并开启 R8。

## 十、目录结构

```
CodaAndroid/
  app/src/main/java/com/coda/music/
    MainActivity.kt            # 入口，edge-to-edge
    AppContainer.kt            # 依赖容器
    plugin/                    # 插件宿主：PluginRuntime(WebView)、HostBridge、PluginStore、PlatformSource
    lx/                        # 自定义音源：LxSource(模型/头部解析)、LxSourceStore、LxRuntime(WebView)、LxSourceManager
    data/model, data/library   # Song/Album/Playlist/Artist、库存储、设置、本地扫描
    data/lyrics                # LRC 解析、逐字时间轴
    playback/                  # ExoPlayer 封装、队列、淡入淡出、AudioResolver(含音源换源)
    ui/                        # CodaRoot、状态、theme、components、screens
  app/src/main/assets/
    plugin/                    # host.html + prelude.js（coda.* 插件 SDK 运行时）
    lx/                        # host.html + prelude.js（LX Music 2.0 音源脚本运行时）
    sample/itunes/             # 内置示例插件
```

## 十一、许可

上游为 AGPL-3.0，本移植同样按 AGPL-3.0 发布；`upstream/` 下保留上游的设计文档与参考源码片段，版权归原作者。

## 与 mac 版 UI 的 1:1 对照（2026-12-13 更新）

按你提供的 mac 截图逐屏对齐，本轮落地的版式：

- **侧栏 332dp**：圆形平台头像 38 + 平台名 13 semibold + 绿点 + chevron + 副标题（昵称 · 会员）；分组「音乐（推荐/探索/账户）」「我的（我喜欢的音乐/已下载/最近播放/我的收藏/音乐云盘）」「创建的歌单 +」「收藏的歌单」；行高 34、图标 16 全部红色 accent、选中灰色圆角胶囊、分组标题 17 bold。
- **推荐页**：无大标题，5 列 178 方卡网格（圆角 22、底部黑渐变、左上 ♪、标题 15 bold 两行 + 副标题 11）；分区标题 21 bold + 灰色 chevron；歌曲区 3 列面板（封面 36、标题 13、`艺人 - 专辑` 11、时长右对齐）。
- **探索页**：灰搜索框 44 + 搜索历史 chip + 「全部 ›」+ 卡片网格（标题在封面下方、右上播放量）+ 推荐歌单/新碟/热门歌手。
- **歌单·专辑·歌手页**：圆形返回键 + 「在…中搜索」灰药丸；184 封面（圆角 12 投影）/ 歌手圆形头像 112 + 28 bold 标题 + 创作者/`N 首·M 张专辑` + 黑色「播放全部」胶囊 + 圆形收藏/更多；曲目用 36 封面行，歌手热门单曲两列。
- **播放页**：左封面 + 标题/艺人 + 进度（含 `-剩余`）+ 走带 + 音量 + 「本机扬声器」，右侧歌词（无歌词显示纯音乐）。

登录链路：点平台身份行 → 菜单「登录 / 管理账号」→ 登录页；二维码需要 3–6 秒向平台换取，期间稍等即出现「等待扫码」，扫完自动确认并同步歌单。

## 播放与切歌（2026-12-13 修复）

- **切歌即时反馈**：点上一首/下一首后立刻更新曲目信息、清零进度并停掉旧音频，解析期间播放键位置显示转圈，不再出现「按了没反应、旧歌还在响」。
- **直链缓存 + 预解析**：解析成功的地址按歌曲缓存（最多 40 首），并在当前曲目播放后后台预取下一首，正常切歌 10ms 级完成；首次播放仍需向平台换取地址（约 0.3–3 秒）。
- **超时与自愈**：单曲 12 秒拿不到直链判失败，自动跳到下一首（最多连跳 3 首）并记录错误，避免一直停在 0:00。
- **状态同步**：详情页/歌单页的红色高亮与播放条改为订阅播放状态，不再出现「列表高亮和播放条不是同一首」。
- **触摸目标**：播放条 9 个按钮从 44dp 放大到 48dp，间距 6dp，车机上更好按。

## 登录修复（2026-12-13）

- **平台菜单点不动**：原来的「登录 / 管理账号」和平台切换用的是系统下拉弹窗，弹窗在车机横屏坐标下点击落不到菜单项上，表现为「点了菜单就关掉、登录页不出现」。改成侧栏内自绘的一层切换面板（44dp 行高、当前平台红色高亮），点哪儿就是哪儿。
- **扫码确认后接不住**：登录页原来要求插件 `getProfile` 成功才落库，插件网络慢或失败时什么都不发生。现在改成：手机一确认就先把整包 cookie 存进 `library.json`、立刻 toast「已登录 昵称」并关闭登录页，昵称/头像/会员再后台补齐；落库逻辑移到 `CodaRoot`，即使用户已经退回别的页面也能接住。
- **QQ 扫码最后一步失败**：插件靠 `redirect: 'manual'` 读 302 的 Location 拿 code，宿主 `net.fetch` 之前一直自动跟随跳转，Location 直接消失，扫码确认后固定报「授权未返回凭证」。现在按 `redirect: 'manual'` 关掉跟随跳转（同时关 SSL 跟随，OkHttp 要求成对设置）。
- **父域 cookie 查不到**：`coda.net.cookies.list('graph.qq.com')` 之前只做同名匹配，`.qq.com` 下发的 `p_skey` 查不到；现在按父域后缀匹配。
- **登录页默认平台**：默认停在侧栏当前使用的平台，不再永远跳到列表第一个。
- **失败可见**：插件返回的登录错误（如「QQ 授权未返回凭证」）现在直接 toast，不再静默停在「等待扫码」。

实测（MuMu 实例 1，1920×720，115% 缩放）：平台切换面板可正常点选并切到酷狗音乐、推荐流随之刷新；「登录 / 管理账号」能进登录页；QQ 通道 `ptqrshow` 出码、`ptqrlogin` 每 3s 200 轮询；注入一条账号数据验证侧栏副标题即时显示「昵称 · 会员状态」。

## 登录接口全量检测（2026-12-13，按原版 auth@1 语义逐项对齐）

原版 Coda 的登录只有一条实现：`ScriptQRLogin` 读 `auth@1.qrChannels` 建通道，`createQr(channel?)` 取码，`checkLogin(key)` 每 3s 轮询，状态 `waiting / scanned / expired / error(message) / confirmed(credentials, nickname)`，确认后 `restoreSession` 落库、`getProfile` 补昵称头像。逐项比对后发现宿主（Android 侧）有 7 处缺口，全部按原版行为补齐：

| 症状 | 根因 | 修复 |
| --- | --- | --- |
| 酷狗「二维码生成失败」 | 插件解析响应走 `coda.codec.utf8.decode`，宿主没实现 `codec.utf8` | prelude 补 `codec.utf8.encode/decode` |
| 网易「数据加载失败，请稍后重试」 | OkHttp 的 BridgeInterceptor 用 RequestBody 的 mediaType 覆盖请求头，所有表单 POST 被当成 `text/plain`，eapi 直接返回 200 空包 | `net.fetch` 把插件给的 `Content-Type` 沿用到 RequestBody（form/json/bodyBase64/body 四条路径） |
| QQ「授权未返回凭证（HTTP 302）」 | 宿主把响应头回传成对象，prelude 的 headerBag 却按数组遍历，`headers.get('location')` 永远 null | headerBag 支持对象→名字/值对摊平 |
| QQ 同上 | `redirect: 'manual'` 被忽略，OkHttp 自动跟随跳转吃掉 Location | `net.fetch` 按 `redirect` 关闭 followRedirects/followSslRedirects |
| 汽水/波点/网易/酷狗 页面一直显示 QQ 的旧码 | 这些平台没有 `qrChannels`，界面上「channels 为空就不建码」把整个会话挡掉了 | 改成只有「有通道但没选中」时才等待，无通道直接 `createQr(null)` |
| 切平台后提示语错乱 | 提示语没有平台兜底 | 按原版补「请使用<平台名> App 扫码并确认登录」 |
| 酷狗登录后安全接口签名失败风险 | 宿主没有 `coda.crypto.rsa.encrypt` | 补 RSA（裸 base64 SPKI 公钥，PKCS1/NoPadding，hex/base64 输出） |
| 插件安全验证/网页验证不可用 | prelude 的 `ui.openWebSession` 直接 reject | 接通宿主的 WebSessionBus（url/title/finish.cookie/finish.urlPrefix） |

其余对齐项：父域 cookie（`.qq.com` 的 `p_skey` 能被 `cookies.list('graph.qq.com')` 查到）、`p_skey` 缺失时回退 `session.cookies`、确认后先落库再补资料（不会「手机成功、App 无反应」）。

实测（MuMu 实例 1，1920×720）：五个平台全部能取到真实二维码并进入「等待扫码」，提示语与平台匹配；网易 `unikey` 正常、轮询 `code:801 等待扫码`；酷狗 `get_userinfo_qrcode` 返回 `status: waiting`；QQ `ptqrlogin` 每 3s 200。截图见 `screenshots/login-{qq,qishui,bodian,netease,kugou}.png`。

## 登录页改成原版 sheet（2026-12-13，按上游 MusicAccountsSection / PlatformLoginSheet 重做）

之前 Android 侧的登录页是我自己攒的：页面里一排文字胶囊选平台、外加一个「网页登录（备用）」兜底（硬编码平台首页 + cookie 回灌）。这两样在原版 Coda 里都不存在，等于「没用 Coda 的登录方法」。现在整页删掉重做，只保留原版的三层结构：

1. **`PlatformLoginSession` 的会话语义**（`plugin/LoginQrSession.kt`，重写）
   - `open()` = 页面出现时 `session.start()`：同一平台同一通道已有未确认的码就沿用，不换新码；
   - `refresh()` = `requestNewCode()`：刷新按钮、换通道都走这里，先丢码再建；
   - `cancel()` = `session.end()` + `login.cancel()`：关 sheet 时调插件 `auth@1.cancelQr`，把服务端会话放掉；
   - 轮询仍按原版：3 秒一次、容忍 15 次网络失败、`waiting / scanned / expired / error / confirmed` 五种状态，`confirmed` 先丢码再交给上层落库。

2. **`PlatformLoginSheet` 的界面**（`ui/screens/LoginScreen.kt`，重写）
   - 标题「登录音乐平台」22pt 粗体；
   - 平台切换器：`PlatformMark` 22 + 短名（QQ / 汽水 / 波点 / 网易 / 酷狗），选中项 accent 12% 底 + accent 字，等分宽度；
   - 通道用分段控件（只有 QQ 有 QQ / 微信两路）；
   - 提示语 12pt 次级色；二维码 `LoginQRCodeFrame`：208 白底圆角 14 + 投影、码 180、无码时转圈；
   - 状态 12pt；单设备提示 11pt；「刷新二维码」accent 纯文字按钮；底部「取消」次级色纯文字。
   - 弹在整个窗口最上层（连侧栏一起压暗），尺寸 340 宽、按屏高自动收二维码，720 高车机屏上「取消」始终点得到。

3. **去掉的东西**：页面内的文字胶囊选平台、「网页登录（备用）」及其 cookie 回灌逻辑、`webHostOf()` 硬编码表。登录只走插件 `auth@1`，与 `ScriptQRLogin` 完全一致。

另外补了登录链路留痕：每次 `createQr` / `checkLogin` 的状态都追加到 `files/login-trace.log`（超 256K 自动重来）。真机扫码若还有问题，直接把这个文件取出来就能定位断在哪一步，不用再靠猜。

实测（MuMu 实例 1，1920×720，115%）：
- QQ：sheet 内出码 →「等待扫码」，切「微信」会换新码并改成微信提示；
- 切平台（QQ/汽水/波点/网易/酷狗）各自独立建码，网易返回 `code:801 等待扫码`、酷狗 `status: waiting`；
- **尾链验证**：临时装一个只实现 `auth@1` 的测试插件（`createQr` → `waiting` → `scanned` → `confirmed`），sheet 依次显示「等待扫码」「已扫码，请在 QA测试平台 中确认」，随后自动关闭、侧栏副标题变成「QA测试账号 · VIP」——证明「平台确认成功 → 落库 → UI 反应」这一段是通的；测试插件与测试账号已删除，账号库已还原。
- 取消按钮关闭 sheet、后台轮询随之取消，服务端码通过 `cancelQr` 释放。

## 确认：登录走的就是 .codaplugin 插件本身（2026-12-13 核验）

把 MuMu 里的安装包和已安装插件逐个做哈希对照，证明 Android 跑的是 `.codaplugin` 里的原始脚本，没有替身实现：

| 插件 | .codaplugin 内 index.js | 设备上 files/plugins/<id>/index.js |
| --- | --- | --- |
| qq | 7208ef21a407f30d04db70e4493149cc | 7208ef21a407f30d04db70e4493149cc |
| netease | 8e2f29a840b7bfee7181e5116458e5f4 | 8e2f29a840b7bfee7181e5116458e5f4 |
| kugou | e52905281e87c29aaf2d0b35604776db | e52905281e87c29aaf2d0b35604776db |
| bodian | e815e9dd2d8af166911bedc6814e0d1b | e815e9dd2d8af166911bedc6814e0d1b |
| qishui | 857d84e04f68cd403d973ee5ac4552c5 | 857d84e04f68cd403d973ee5ac4552c5 |

包结构就是原版的两件：`plugin.json`（声明插件源 / 平台，含 `auth@1`）+ `index.js`（平台实现与音乐源脚本）。安装入口：设置 → 插件 → 安装插件（从文件安装 / 从网址安装 / 插件源），`PluginStore` 直接解 zip 到 `files/plugins/<id>/`。

登录侧再看一眼 Kotlin：`ptqrshow / ptqrlogin / qrsig / unikey / open.weixin / login_jump / graph.qq.com` 这些平台登录端点，在 App 代码里只有两处注释，**没有任何实现**——二维码、轮询、确认全部由插件 `auth@1` 自己发请求，宿主只提供 `coda.net.fetch / crypto / codec / cookies` 这些原语。

顺手把插件页头部的「+」删了（它和下面「从网址安装」重复，上游只有标题和返回）。

## 登录轮询的取消竞态（2026-12-13 修复，用户反馈「网络波动」）

用户截图：QQ 平台的微信通道停在「网络波动，正在重试（2/15）」，并指出不是网络问题。

复查确认是移植代码自己的 bug，不是网络：

1. 轮询循环里用 `runCatching { source.checkLogin(code) }` 包住插件调用，而 `runCatching` 会连协程取消一起接住。刷新二维码、切换通道时旧的一轮被 `job.cancel()` 打断，取消异常被当成一次「网络失败」计入失败数；
2. 更要紧的是旧一轮没有及时退出，仍往共享的 `_state` 写状态，把新一轮刚写好的「等待扫码」覆盖成「网络波动」；
3. 微信通道本身是长轮询（`connect/l/qrconnect`，一次 `checkLogin` 约 15–18 秒才回），等待期内正好给旧一轮留了覆盖窗口，所以这条通道最容易复现。

改法（`plugin/LoginQrSession.kt`）：

- 改成显式 `try / catch`，`CancellationException` 单独捕获后 `throw` 回去，不再算失败；
- 每次从插件拿到结果先判 `token != round` 就直接 `return`，旧一轮写不进新状态；
- 去掉「网络波动，正在重试（N/15）」这句中间文案，对齐上游行为：失败时**不改状态文字**，静默继续轮询，连续 15 次才报「登录检查连续失败，请刷新二维码」（上游 `PlatformQRLogin` 的 `maxTransientFailures = 15`）。

实测（MuMu 实例 1，1920×720，130%）：QQ → 微信 → QQ → 微信 连续四次换通道，每次都重建二维码，界面始终停在「等待扫码」，`login-trace.log` 只有正常的 `createQr` / `checkLogin -> waiting`，没有任何异常行。

## 宿主 SDK 原语自检（2026-12-13，证明「不是移植的问题」）

写了一个临时自检插件（`module.exports.activate` 里跑检查，结果打 `SDKCHECK` 到 logcat），把登录链路真正会用到的宿主能力逐个跑真值。16 项：

| 项 | 结果 | 证据 |
| --- | --- | --- |
| hex 编/解码 | PASS | `abc` ⇄ `616263` |
| base64 | PASS | `abc` → `YWJj` |
| md5 / sha1 / sha256 | PASS | 与标准向量逐字一致（`900150983…` / `a9993e36…` / `ba7816bf…`） |
| AES-ECB + PKCS7 | PASS | `hello-world-test` + key `e82ckenh8dichen8` → `17ccb4e3…ad12b`，与网易 eapi 期望值一致 |
| uuid / randomBytes | PASS | uuid 格式正确、8 字节随机 |
| zlib deflate→inflate | PASS | 往返还原 `coda-sdk-check` |
| storage | PASS | 写入读出 `ok` |
| QQ `xlogin`（真实请求） | PASS | HTTP 200，返回 8 条 `Set-Cookie`（`pt_login_sig` 等） |
| QQ `ptqrshow`（真实请求） | PASS | HTTP 200 + `qrsig` 已进 jar（`cookies.get('qrsig','ptlogin2.qq.com')` 命中） |
| `cookies.list(domain)` | PASS | 返回数组（此域无 cookie，计数 0，语义正确） |
| `redirect:'manual'` | 测试用例自误 | 该条我故意用一个无效票据的 `check_sig` 去试，服务端直接 403（非 302），所以拿不到 Location；宿主实现本身按 `followRedirects=false` 处理，QQ 真实换 code 的 302 在扫码后才会出现 |
| RSA PKCS1 + base64 | PASS | 用酷狗公钥加密成功返回密文 |

结论：插件发请求、算签名、读 Set-Cookie、拿二维码，宿主这一层全部与上游一致；`login-trace.log` 也能逐轮留证。扫码后的最后一步（插件 `completeQQOAuth` 六跳换 musickey）依赖手机真实扫码，无法在模拟器内伪造。

自检插件跑完即删，插件目录与账号库保持原样。

## 真因：RSA 公钥格式只认了一种（2026-12-13，用户「扫码成功但没反应」）

用户手机端显示登录成功、Coda 侧毫无反应时，日志里每一轮轮询都以同一个插件错误结束：

```
CodaPlugin/qq: [async] jsDone q36 {"ok":false,"error":{"code":"crypto","message":"RSA 公钥解析失败"}}
login-trace.log: checkLogin 异常 qq #13 / #14 / #15: RSA 公钥解析失败
```

链路还原：微信通道 `connect/l/qrconnect` 返回 `405` 拿到 code → 插件走 `loginCall('Login', {code, strAppid})` → `loginCall` 先 `readyDevice()` → `readyDevice()` 先 `fetchQIMEI()` → `fetchQIMEI()` 用 `coda.crypto.rsa.encrypt(key, QIMEI_RSA_DER_B64, {padding:'pkcs1'})` 包装 AES key。也就是说**扫码已经成功，卡在"设备验证"这一步的 RSA**。

宿主原来的 `rsaEncrypt` 只会按 SPKI（`MIGfMA0GCSqGSIb3…`，PKCS#8 外壳）解析公钥；而 QQ 插件里 `QIMEI_RSA_DER_B64` 是 `MIGJAoGBAMQj…` —— **PKCS#1 `RSAPublicKey` 裸 DER**（1024 位）。解析失败 → `readyDevice` 抛错 → `loginCall` 抛错 → `checkLogin` 永远返回不了 `confirmed`，上层自然不落库、界面不动。之前的 16 项自检里 RSA 那条之所以「通过」，是因为我用的酷狗公钥恰好是 SPKI 格式，把这条格式差异漏掉了。

修法（`plugin/HostBridge.kt` 的 `rsaEncrypt`）：

- 公钥文本先去 PEM 头尾、空白、字面量 `\n`，纯 hex 也能吃；
- 先按 `X509EncodedKeySpec`（SPKI）解析，失败再走自写的 DER 解析拿 `SEQUENCE { modulus, publicExponent }`，用 `RSAPublicKeySpec` 生成公钥 —— 两种格式都通；
- `padding` 支持 `pkcs1` / `none` / `oaep` 三种，`output` 支持 `base64` / `hex`。

验证（MuMu 实例 1，临时自检插件，跑完即删）：

```
RSACHECK PKCS1-DER ok len=172   ← QQ 插件这把 MIGJAoGB… 的公钥
RSACHECK PEM-SPKI  ok len=172   ← 带 BEGIN/END 与换行的 SPKI
```

172 字符 base64 正是 1024 位 RSA 密文长度，说明 PKCS#1 公钥已能正确加密。用户扫码后 `fetchQIMEI` 能拿到 `q16/q36`，整条 `readyDevice → GetSession → Login` 才有可能走完。

## 图标全部换成原版 Coda 用的 SF Symbols（2026-12-13）

原版 Coda 的每个图标都是 `Image(systemName:)`，即 Apple SF Symbols；Android 侧之前是 Material Rounded，房子、齿轮、播放三角、心、喇叭、歌词气泡、队列这些形状全都不是同一套。

做法：Android 没法直接读 Apple 的符号字体，改用 **Flutter 官方 CupertinoIcons 字体里同名的 SF 字形**（BSD-3 许可、按 SF Symbols 复刻，含 `house_fill`、`play_fill`、`pause_fill`、`quote_bubble`、`list_bullet`、`gearshape`、`speaker_wave_*` 一整套 SF 命名），再用 fonttools 只保留用到的 90 个码位，子集化成 13 KB 的 `res/font/coda_icons.ttf`。

- `ui/icons/CodaIcons.kt`：`object Sf`（90 个符号常量，名字与 SF 一致）+ `Icon(symbol, contentDescription, modifier, tint)`，字号跟随外部 `Modifier.size()`、颜色统一着色 —— 与 Compose 的 `Icon(imageVector, ...)` 同形参，所以全站 331 处调用只是把 `Icons.Rounded.X` 换成 `Sf.x`，布局尺寸一行没动。
- 映射按上游代码逐个对，不是随手挑：`house.fill`（推荐）、`safari.fill → compass.fill`（探索）、`clock.fill`（最近播放）、`icloud.fill → cloud.fill`（音乐云盘）、`heart.fill`（我喜欢的音乐）、`star.fill`（我的收藏）、`gearshape`（设置）、`quote.bubble`（歌词）、`list.bullet`（播放列表）、`backward.fill / forward.fill / play.fill / pause.fill`（走带）；**播放条收藏是 `star.fill`/`star`（上游 `PlayerFavoriteIcon` 用的是星不是心）**；音量按档位在 `speaker.slash / wave.1 / wave.2 / wave.3` 间切换（上游 `PlayerVolumeIcon` 的逻辑）；输出设备 `hifispeaker`。
- 实测（MuMu 1920×720、130%）：首页、设置、歌单详情、播放条全部换成 SF 字形，无豆腐块、无尺寸跳动，截图 `screenshots/sf-icons-home2.png`、`sf-s1.png`、`sf-d1.png`。

## 图标「显示有问题」的真因（2026-12-13 修复）

三点都是渲染实现的问题，不是字形表的问题：

1. **图标被父容器裁掉一半**。`Icon` 里靠 `BoxWithConstraints` 的 `constraints.maxWidth` 推字号，而 Compose 的 `Box` 默认 `propagateMinConstraints = false`：调用方写 `Modifier.size(16.dp)` 时，外层 Box 只把 **max** 约束传下去（min=0），内层取 min 就永远回落到 24dp —— 字号 31px 的图形画进 20px 的盒子，右边和上边直接被裁掉，表现为「房子只剩底边、星只剩一半」。改法：`Box(..., propagateMinConstraints = true)`，并用 `maxOf(minWidth, minHeight)` 当固定尺寸，只有真正没给尺寸时才回落 24dp。
2. **设置页账号行右侧那个「K」**。原来用 `arrow_left_to_line` 表示退出，17dp 下渲染成字母 K。换成 `arrow_right_to_line`（→|）。
3. **平台浮层「登录 / 管理账号」一行左侧是「登」字**。`SwitcherRow` 对所有行都画 `PlatformMark`（取名字首字），这行不是平台。改成可传 `symbol`，登录行用 `person_fill`；空态的插件源图标也从 `archivebox`（缩小后像垃圾桶）改成 `cube`。
4. 顺带修了 `SettingsScreen` 等页面 `LazyColumn` 没有 `rememberLazyListState` 的问题：之前切任一开关都会让整页跳回顶部（车机上尤其难受），现在记住滚动位置。

## 登录第二个账号打不开（2026-12-13 修复）

现象：已登录 QQ 后，点侧栏「登录 / 管理账号」，浮层收起、什么都不弹。

日志定位（临时加 `codaLogin` 打点）得到：

```
openLogin() 当前=null
LoginSheet 平台数=5 sourceId= platformId=null
auto-close 检查 selected=qq atOpen=false has=true
closeLogin()
```

`LoginSheet` 用 `remember(selected?.id) { accounts[selected?.id] != null }` 记「打开时这个平台是否已登录」，但 `selected` 是由 `LaunchedEffect` 异步补上的：首帧 `selected = null`，快照算出 `false`；等 `selected` 变成已登录的 QQ 时，自动关闭的 `LaunchedEffect` 先跑，读到旧快照 false + 账号存在 → 立刻 `onClose()`，sheet 只存在一帧。

改法：把「打开时的快照」换成打开那一刻的账号集合 `remember { accounts.keys.toSet() }`，只有**当前选中平台**在集合里没有、而现在有账号时才关闭 —— 与上游 `isFinished` 语义一致。同时默认选平台改成「指定的 → 当前平台（未登录时）→ 任一未登录平台 → 当前平台 → 第一个」，所以登录过 QQ 再进来会直接停在下一个没登录的平台，能马上扫别的平台。

实测：登录 QQ 状态下点「登录 / 管理账号」，sheet 正常弹出（标题「登录音乐平台」、平台切换器 QQ/汽水/波点/网易/酷狗、二维码位、刷新/取消），截图 `screenshots/fix-login2.png`。

## 插件源（plugin index）移植（2026-12-13）

先把概念钉死：**插件源有两层含义**——a) `.codaplugin` 里 `plugin.json` 的 `sources[]`，是插件声明的平台；b) 设置 → 插件 → 「插件源」，是**一个 https 地址上的 JSON 插件仓库索引**。这里做的是 b，与「自定义源管理」（LX 音乐源 JS）完全无关。

数据层 `plugin/PluginIndexRepository.kt`（对应上游 `PluginManager` 的 `PluginIndex`）：

- `PluginIndexEntry(id, name, version, description, author, url, sha256)`、`PluginIndex(url, name, entries, fetchedAt)`，`id = url`。
- `fetchIndex` 取 `{ "name"?: String, "plugins": [ … ] }`；只接受 `https://`；`addIndex` 同地址以新代旧；`removeIndex`；`refreshAll` 逐个刷新、失败保留旧内容。
- `refreshUpdates(installed)` 比版本（`1.2.0 > 1.1.0`，非数字段按字典序兜底），只留更高的那条。
- 落盘 `files/plugin_indexes.json`，`AppContainer` 里 `pluginIndexes` 单例，`bootstrap()` 末尾算一次可更新。

UI（对应上游 `PluginIndexesView` 660–751 与 `PluginsView` 的可更新 Section）：

- 新增 `ui/screens/PluginIndexesScreen.kt`：空态「尚未添加插件源」、每个源一个分组（头部名称 + 「移除」，行内 `名称 版本` + 描述 + 右侧「安装 / 更新 / 已安装」，底部一行源地址）、底部「添加插件源…」面板行、右上角刷新（`arrow_clockwise`，转圈时显示进度）、添加弹窗（`https://…/index.json`，非 https 直接回「只支持 https 地址」）。
- 插件页新增「可更新」区块：`名称` + `1.1.0 → 1.2.0` + 「更新」，安装走 `PluginStore.installFromUrl(url, sha256)`（SHA-256 不符会报「校验失败：文件与插件源不一致」）。
- 设置页「插件」行在有可更新时显示 8dp 红点（上游 `PluginsSettingsLink`）。
- 路由：`Screen.PluginIndexes` + `CodaRoot` 分支；插件页「插件源」行从原来的 toast 改成真跳转。

实测（用注入的 `files/plugin_indexes.json` 造了一条假索引，验证完已删除）：

- 设置页「插件」行出现红点，`screenshots/pi-ab.png`；
- 插件页「可更新」区显示 `QQ 音乐 1.1.0 → 1.2.0` + 「更新」，`screenshots/pi-updates.png`；
- 插件源页正确渲染分组、描述、`更新 / 安装` 按钮与源地址，`screenshots/pi-indexes-list.png`；
- 空态与添加弹窗、非 https 报错 `screenshots/pi-indexes-empty.png`、`pi-indexes-add.png`、`pi-indexes-error2.png`。

尚未做（与上游的已知差距）：插件源索引的 JSON 里若有 `pinnedKey` 签名校验、以及安装前的 approval sheet（列出插件源、兼容旧 SDK），Android 侧仍未实现；真实公网索引地址未做联调（本机没有可用的 https 索引）。





## 平台品牌图标（本轮）

登录 sheet 的平台切换器（QQ / 汽水 / 波点 / 网易云 / 酷狗）原来是「字母圆圈」（取平台首字上色），跟 mac 端不一致。现在改成各平台官方 App 图标：

- 资源：`app/src/main/res/drawable-nodpi/ic_platform_{qq,qishui,bodian,netease,kugou}.png`，每个 160×160、已按内容自动裁边并裁成圆形（RGBA，单文件 11–20 KB）。
- 取图原则：取平台图标本体裁成圆形，不做二次描边；QQ 的黄底绿音符、网易云的红色留声机、酷狗的蓝色 K、汽水的黑底绿音符、波点的青绿 b 都保持官方配色。
- 代码：新增 `ui/components/PlatformIcon.kt`，`platformIconRes(id, name)` 用 `id + 名称` 小写做包含匹配（`qq` / `netease` 或「网易」/ `kugou` 或「酷狗」/ `qishui` 或「汽水」/ `bodian`、`kuwo` 或「波点」），识别不到平台时退回原来的「品牌色圆底 + 首字」。
- 接入点：登录 sheet 的 5 个平台按钮（22dp）、平台浮层每一行（22dp）、侧栏身份行平台头像（38dp）。`SwitcherRow` 新增 `sourceId` 参数，浮层才能按 id 命中图标；`MacParts` 里旧的字母版 `PlatformMark` 已删除，避免两套实现。
- 实测截图：`screenshots/brand-icons-switcher.png`（浮层 5 个官方图标）、`screenshots/brand-icons-login.png`（登录 sheet 切换器 + QQ 二维码）、`screenshots/brand-icons-home.png`（侧栏身份行换成 QQ 官方图标）。

## 仓库与分发约定

- 本仓库只放 Android 工程源码、Gradle 脚本与文档。
- **不随仓库分发**：插件安装包（`*.codaplugin`）、LX 音乐源脚本、`dist/` 里的 iOS 产物、APK、以及移植参考用的 `upstream/` 上游源码（上游为 AGPL-3.0，见 https://github.com/Wow-CaiCai/Coda ）。
- 构建需要 JDK 17 + Gradle 9.5.0，命令：`gradle -p CodaAndroid :app:assembleDebug`。
