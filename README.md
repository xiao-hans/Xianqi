# 弦栖 · Xianqi

弦栖是面向 Android、鸿蒙和 iOS 的独立音乐播放器。首版先做本地曲库，再接入通过授权审核的免费独立音乐源。默认无账号、无广告。

## 当前进度

| 平台 | 已有能力 | 还需验证 |
| --- | --- | --- |
| Android 12 及以上 | `0.4.0 (4)`：灯影同款 Liquid Glass UI（本地 `:backdrop` KMP 光学折射、45° 高光、弹簧阻尼动效、6 色主题球与声波进度条）、本地去重曲库、文件夹扫描与 `.lrc` 自动配对、同步歌词与偏移微调、黑胶旋转播放页、5 段均衡器/低音增强/倍速/跳过静音、搜索排序、多选批量操作、收藏、歌单管理、队列管理、定时关闭、浅色/深色/跟随系统主题、文件可用性检查、本机诊断、系统媒体会话、SQLite v4 迁移与进度恢复 | 已在 MuMu 索引 0（`emulator-5554`）完成 `0.4.0 (4)` 全链路构建、Lint 零问题、仪器测试、强停冷启动持久化及 12 张实拍截屏视觉验收。真机首声、音频中断和锁屏长播待验。 |
| 鸿蒙 ARM64 | Compose 页面、ArkTS 壳和原生桥接。可构建未签名调试 HAP。 | 签名安装、渲染、文件访问、原生播放和后台任务待验。 |
| iOS ARM64 | SwiftUI 壳和 Compose 入口。Windows 上已编译设备与模拟器 KLIB。 | 需在 Mac 上链接框架，用 Xcode 构建并验证播放。 |

Android 按文档 URI 合并重复导入的本地音频，并读取标题、艺人、专辑、内嵌封面与时长；文件夹导入自动配对同名 `.lrc` 歌词。搜索在后台线程执行，支持防抖和过期结果丢弃。编辑收藏和歌单不隐式改写当前播放队列。用户显式点播曲库、收藏或歌单时，服务校验曲目集合并替换播放队列。设置（循环、随机、排序、外观主题、主题强调色、倍速、跳过静音、均衡器预设与自定义频段、低音增强）、播放历史与进度均持久化在 SQLite v4。重新打开时，播放器恢复设置、主题色、队列和最近保存的位置，保持暂停。

`shared` 已内置首方目录契约校验器 `CatalogValidator`（对应 `catalog/v1/schema.json`）及音源可用性枚举，但在线源仍保持关闭。Audius 待核准，Jamendo 仅作非商业候补。应用不提供第三方离线下载。

## Android 本地验证

准备 JDK 17 或 18、Android SDK 36、Python 3 和带 libmp3lame 的 FFmpeg。在本机 `local.properties` 中指定 `sdk.dir`，或设置 `ANDROID_HOME`。依赖版本见 [版本目录](gradle/libs.versions.toml)。首次构建需要访问 CPF Maven 仓库、Google Maven 和 Maven Central。

在仓库根目录运行 PowerShell 命令。

```powershell
python tools/samples.py
.\gradlew.bat tasks --all
.\gradlew.bat :shared:jvmTest :ui:testDebugUnitTest :app:assembleDebug :app:lintDebug
.\gradlew.bat :app:assembleDebugAndroidTest
```

[样例生成脚本](tools/samples.py) 在 `build/samples/` 生成 12、19、31 秒三段原创测试音频。脚本检查 MP3 解码长度并保存 WAV、MP3 和 SHA-256 清单。音频只用于本机回归。

安装时指定独立测试模拟器的序列号。先用 `adb devices -l` 核实目标。

```powershell
$serial = '<测试模拟器序列号>'
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial shell mkdir -p /sdcard/Music/Xianqi
adb -s $serial push build/samples/a.mp3 build/samples/b.mp3 build/samples/c.mp3 /sdcard/Music/Xianqi/
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $serial shell am instrument -w com.xianqi.music.test/androidx.test.runner.AndroidJUnitRunner
adb -s $serial shell am start -n com.xianqi.music/.MainActivity
```

1. 点击「添加音乐」，打开设备存储中的 `Music/Xianqi`，多选三首。若提供方拒绝持久授权，应用会提示重新选择。重复导入同一文件时，曲库保持一条记录。
2. 测试搜索筛选、收藏切换和歌单编辑（新建、重命名、加歌、移动、移除）。确认编辑歌单不改动当前播放队列。
3. 播放 A，切到 B，拖动后暂停。记录进度。切到后台，用系统媒体控件切歌。
4. 强制停止后重开应用。检查收藏、歌单、队列顺序、当前歌曲、进度和暂停状态。

## 鸿蒙和 iOS 构建

鸿蒙使用 DevEco Studio、ARM64 工具链和与 CPF 匹配的 `compose.har`。本机需单独准备有权使用的 HAR。[打包脚本](tools/build-hap.ps1) 将共享库复制到 CMake 的 `thirdparty/` 目录，并调用 OHPM 和 Hvigor。默认不签名。

```powershell
.\gradlew.bat :ui:linkDebugSharedOhosArm64
.\tools\build-hap.ps1 -ComposeHar '<compose.har 路径>' -DevEco '<DevEco Studio 安装目录>'
.\gradlew.bat :ui:compileKotlinIosArm64 :ui:compileKotlinIosSimulatorArm64
```

在 Apple Silicon Mac 上运行以下命令。Xcode 构建阶段通过 Gradle 嵌入 `XianqiUI`。此流程待 macOS 实测。

```sh
sh ./gradlew :ui:linkDebugFrameworkIosSimulatorArm64
xcodebuild -project iosApp/Xianqi.xcodeproj -scheme Xianqi -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' ARCHS=arm64 build
```

## 模块与数据边界

- [shared](shared/) 保存平台无关的曲库模型（`Track`、`ArtistGroup`、`AlbumGroup`、`Playlist`、`PlaylistItem`、`Library`、`LibraryEdit`）、同步歌词解析（`LrcParser`）、播放模式/音效/设置（`RepeatMode`、`ThemeMode`、`TrackSort`、`SleepTimerOption`、`EqPreset`、`AppSettings`、`SleepTimerState`）、首方目录契约校验器（`CatalogValidator`）、队列和播放状态。每次选曲生成新一代标识。只有队列项 ID 和 generation 都匹配时，共享状态才接受回调。
- [backdrop](backdrop/) 是本地 KMP 液态玻璃光学引擎模块（源自 Apache-2.0 的 `Kyant0/AndroidLiquidGlass` 2.0.2），在 Android（AGSL）与 iOS/鸿蒙（Skiko SkSL）三端共享 `drawBackdrop`、`layerBackdrop`、`lens`、`blur`、`vibrancy`、`Highlight`、`Shadow` API。
- [ui](ui/) 展示状态并发送用户操作，不直接访问数据库或播放器。`glass/` 子包提供灯影同款 Liquid Glass 设计体系（`XianqiGlassTheme`、6 色 `ThemeAccent`、`GlassPage`、`GlassSideRail`、`GlassBottomDock`、`GlassSurface`、`GlassChip`、`LiquidToggle`、`LiquidSegmentedControl`、`LiquidProgressSlider`、`LiquidModalContainer`、`ThemeAccentOrb`）。
- [app](app/) 通过 Media3 服务持有单个播放器，管理文件授权和 SQLite 快照。页面退出时解除绑定。平台壳另见 [harmony](harmony/) 和 [iosApp](iosApp/)。
- [首方目录 v1](catalog/v1/schema.json) 使用 JSON Schema draft 2020-12。根对象包含 `version: 1` 和 `tracks` 数组。曲目必填 `id`、`title`、`artist`、`assetKey` 和 URI 格式的 `licenseUrl`。可选字段为 `attribution` 和正整数 `durationMs`。根对象和曲目都拒绝未声明字段。
- `assetKey` 只标识自有或明确授权的资源。第三方授权、缓存和下载权限分别审核。音频、权利文件、密钥和签名材料不入库。
- `docs/` 和 `AGENTS.md` 是本机工作记录。构建和运行不依赖这些文件。
