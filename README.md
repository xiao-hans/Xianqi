<h1 align="center">弦栖 · Xianqi</h1>

<p align="center">为自己的音乐而留一处安静的空间。</p>

<p align="center">本地曲库 · 无账号 · 无广告<br/>Android · HarmonyOS · iOS（开发中）</p>

---

## 项目介绍

弦栖是一款独立音乐播放器，优先提供本地曲库管理、离线播放、歌词与音效体验。Android 是当前主要实现平台；HarmonyOS 和 iOS 的宿主与共享界面正在推进。在线目录需遵守音源授权，功能状态见下文。

## 核心功能

- 曲库整理：本地文件与目录导入、搜索、艺人 / 专辑浏览、收藏、歌单。
- 播放体验：队列、随机和循环、LRC 歌词、后台媒体会话、定时关闭。
- 个性化：倍速、均衡器、低音增强、主题强调色和深浅外观。
- 持久化：恢复上次队列和位置，保留曲库、进度及设置。
- 在线检索与播放加速：搜索按批次渐进呈现并防止首屏跳动；并发闸门（总上限 12、前台保留 4）与源健康度排序；取消请求时断连并复用连接会话；内存 TTL 缓存与下一首预解析；Android 128MB 流式磁盘缓存。

## 快速开始

在仓库根目录（Windows PowerShell）执行单元测试、Android Debug 构建与 Lint 检查：

```powershell
.\gradlew.bat :shared:jvmTest :ui:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

**前置环境**：
- JDK 17 与 Android SDK 36（`minSdk 31`），在仓库根目录 `local.properties` 配置 `sdk.dir` 或设置环境变量 `ANDROID_HOME`。
- Gradle 8.14.3（由 Wrapper 管理，见 [gradle/wrapper/gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties)），依赖与工具链版本见 [gradle/libs.versions.toml](gradle/libs.versions.toml)。首次构建需访问 CPF Maven、Google Maven 与 Maven Central。
- 如需生成本地回归音频，额外准备 Python 3 与带 `libmp3lame` 的 FFmpeg，并运行：

```powershell
python tools/samples.py
```

[tools/samples.py](tools/samples.py) 会在 `build/samples/` 生成 12、19、31 秒三段原创测试音频（WAV、MP3 与 `sha256.json`），仅用于本机回归测试。

## 功能详解

### Android（Android 12 / API 31 及以上）

- **本地曲库导入与整理**：通过系统文档选择器（SAF）多选音频或递归扫描目录（支持 `mp3`、`m4a`、`flac`、`wav`、`ogg`、`aac`、`opus`），按文档 URI 去重，读取标题、艺人、专辑、时长与内嵌封面；支持按艺人/专辑浏览、多词搜索、排序、编辑元数据与多选批量操作。
- **歌词与播放控制**：目录导入自动配对同名 `.lrc` 文件，也支持手动导入歌词与偏移微调；提供后台 Media3 播放服务与系统媒体会话、列表/单曲循环、随机播放、队列管理（下一首播放、入队、移出、清空）以及定时关闭（播完当前曲目或 15/30/60 分钟）。
- **音效与外观**：提供 0.75x–2.0x 倍速播放、跳过静音、5 段均衡器（60Hz / 230Hz / 910Hz / 3.6k / 14k，支持预设与自定义频段）与低音增强；提供浅色/深色/跟随系统外观、6 种主题强调色（翡翠绿、晴空蓝、琥珀金、绯樱红、暮光紫、极简墨）以及液态玻璃界面组件。
- **持久化与自检**：曲库、收藏、歌单、队列、播放历史、进度与全部设置持久化在 SQLite（v4）；重新打开应用时恢复上次队列与位置并保持暂停；设置页提供本地文件可用性检查与本机诊断摘要。

### HarmonyOS 与 iOS

- **HarmonyOS ARM64 与 iOS ARM64**：已接入共享 UI 入口与平台宿主，包含系统音频文件选择、进程内单例原生播放引擎（`AVPlayer` / `createAVPlayer`）、在线目录检索与 HTTP 流式播放（含请求取消与连接复用）；系统媒体会话与本地 SQLite 持久化尚未接入。

## 构建与安装

### Android 模拟器安装与仪器测试

先运行 `adb devices -l` 确认测试模拟器序列号，再构建仪器测试包并安装：

```powershell
.\gradlew.bat :app:assembleDebugAndroidTest

$serial = '<测试模拟器序列号>'
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial shell mkdir -p /sdcard/Music/Xianqi
adb -s $serial push build/samples/a.mp3 build/samples/b.mp3 build/samples/c.mp3 /sdcard/Music/Xianqi/
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $serial shell am instrument -w com.xianqi.music.test/androidx.test.runner.AndroidJUnitRunner
adb -s $serial shell am start -n com.xianqi.music/.MainActivity
```

### HarmonyOS ARM64

需要 DevEco Studio（HarmonyOS SDK `5.0.5(17)` 至 `6.0.0(20)`）及与当前 Compose Multiplatform 版本匹配的 `compose.har`。[tools/build-hap.ps1](tools/build-hap.ps1) 会将 `libxianqiui.so` 复制到 CMake `thirdparty/` 目录，再调用 `ohpm install` 与 Hvigor 组装未签名调试 HAP：

```powershell
.\gradlew.bat :ui:linkDebugSharedOhosArm64
.\tools\build-hap.ps1 -ComposeHar '<compose.har 路径>' -DevEco '<DevEco Studio 安装目录>'
```

### iOS ARM64（iOS 16.0+）

在 Windows 上可先编译设备与模拟器 KLIB：

```powershell
.\gradlew.bat :ui:compileKotlinIosArm64 :ui:compileKotlinIosSimulatorArm64
```

在 Apple Silicon Mac 上链接 `XianqiUI` 框架并编译 Xcode 工程（待 macOS 实测）：

```sh
sh ./gradlew :ui:linkDebugFrameworkIosSimulatorArm64
xcodebuild -project iosApp/Xianqi.xcodeproj -scheme Xianqi -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' ARCHS=arm64 build
```

## 使用与数据边界

- **去重与搜索**：Android 按文档 URI 合并重复导入的本地音频；若系统文档提供方拒绝持久授权，应用不会写入失效引用并提示重新选择。搜索在后台线程执行，带防抖并丢弃过期结果。
- **歌单与队列隔离**：编辑收藏或歌单不会隐式改写当前播放队列。仅在用户显式点播曲库、收藏或歌单时，服务校验曲目集合并替换队列。
- **播放会话校验**：共享状态每次选曲递增 `generation`，异步回调同时校验队列项 ID 与 `generation`，旧曲目的迟到回调会被丢弃；界面退出仅解绑服务，不销毁应用播放会话。
- **首方目录契约**：[catalog/v1/schema.json](catalog/v1/schema.json) 采用 JSON Schema draft 2020-12，要求根对象包含 `version: 1` 与 `tracks` 数组，每条曲目必填 `id`、`title`、`artist`、`assetKey` 与 URI 格式的 `licenseUrl`，可选 `attribution` 与正整数 `durationMs`，且拒绝未声明字段。`shared/` 中的 `CatalogValidator` 与之对应。
- **版权与仓库边界**：`assetKey` 仅标识自有或明确获授权的资源；音频文件、权利文件、密钥与签名材料不纳入仓库；应用不提供第三方音源离线下载。

## 项目结构

| 路径 | 职责与边界 |
| --- | --- |
| [shared/](shared/) | 平台无关的曲库模型（`Track`、`Library`、`LibraryEdit`）、LRC 歌词解析（`LrcParser`）、播放模式与音效设置（`AppSettings`、`EqPreset`、`SleepTimerState`）、首方目录校验器（`CatalogValidator`）、队列与状态归约器（`PlaybackState`）、渐进搜索与 `net/` 并发闸门/源健康度/TTL 缓存及 JVM 测试。 |
| [backdrop/](backdrop/) | 本地 KMP 液态玻璃光学引擎模块，在 Android（AGSL）与 iOS/HarmonyOS（Skiko SkSL）共享 `drawBackdrop`、`layerBackdrop`、`lens`、`blur`、`vibrancy`、`Highlight`、`Shadow` API。 |
| [ui/](ui/) | Compose Multiplatform 共享页面、主题与 `glass/` 液态玻璃组件库，以及 iOS / HarmonyOS 宿主桥接入口；仅展示状态并发出用户意图，不直接访问数据库或播放器。 |
| [app/](app/) | Android 应用宿主（`0.4.0`），通过 Media3 `PlaybackService` 持有单个播放器，负责 SAF 授权、目录扫描、系统音效、`QueueStore`（SQLite v4）、`HttpTransport`、`MediaAudioCache` 及仪器测试。 |
| [harmony/](harmony/) | HarmonyOS ArkTS 与 C++ 原生桥接工程（`0.1.0`），含单例 `AVPlayer` 与 RCP 会话复用。 |
| [iosApp/](iosApp/) | iOS SwiftUI 与 Xcode 宿主工程（`0.1.0`），含单例 `AVPlayer` 与流式资源加载器。 |
| [catalog/v1/schema.json](catalog/v1/schema.json) | 首方音乐目录 v1 的 JSON Schema 契约。 |
| [tools/](tools/) | 本地回归音频生成脚本 [samples.py](tools/samples.py) 与 HarmonyOS HAP 打包脚本 [build-hap.ps1](tools/build-hap.ps1)。 |

## 当前状态（2026-12-19）

| 平台 | 已验证 | 待验证 |
| --- | --- | --- |
| Android（`0.4.0`，API 31–36） | JVM/UI 单元测试（`shared` 38 项、`ui` 29 项）、Android Lint（0 问题）、Debug APK 与仪器测试构建（含 `NetworkAccelerationTest` 3 项，其中 2 项需 `-e livePlayback true`），以及模拟器下的导入、搜索、收藏、歌单、歌词、音效、主题与强停恢复。 | 真机出声与首声耗时、真机/耳机音效听感、音频焦点与中断（来电/拔耳机/蓝牙）、锁屏长播。 |
| HarmonyOS ARM64（`0.1.0`） | 编译 `libxianqiui.so` 并打包未签名调试 HAP。 | 签名安装、渲染、文件访问、原生播放与后台任务。 |
| iOS ARM64（`0.1.0`，iOS 16.0+） | 在 Windows 上编译设备与模拟器 KLIB。 | macOS 链接框架、Xcode 编译安装、原生播放与后台能力。 |
| 在线目录 | `catalog/v1/schema.json` 与 `CatalogValidator` 已就绪；已接入用户指定的在线检索与流式播放，含渐进搜索、并发闸门、源健康度、缓存与取消断连。 | 音源授权审核与版权范围确认。 |

## License 与第三方许可

- [backdrop/](backdrop/) 模块源自 `Kyant0/AndroidLiquidGlass` 2.0.2，采用 Apache License 2.0，完整许可文本见 [backdrop/LICENSE](backdrop/LICENSE)。
