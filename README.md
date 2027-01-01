# 拾帧 2.1.0 · 视频和抖音图文

Android Studio 工程，Kotlin + Jetpack Compose。当前调试安装包面向 Android 10 及以上的 arm64-v8a 手机。安装包与 2.0.0 使用同一调试签名，可以直接覆盖安装。

## 保存视频和图文

1. 在平台打开单条公开作品，复制链接，或者通过系统分享菜单发送给拾帧。输入框可粘贴整段文案，也可输入 B 站 BV 号。含多条地址时只取第一条。
2. 点「一键无水印下载」。识别到图文长链接时，按钮显示「保存图文」。抖音短链会在展开后区分视频和图文。
3. 打开「下载」看进度、取消、重试、播放或分享。图文按发布顺序编号，点「看图」左右滑动查看原图，可复制文案、分享当前图片或分享整组。文案保留在本地任务记录里，清空记录前请先复制需要的文案。
4. 选择系统相册时，视频保存在 `Movies/拾帧`，图文保存在 `Pictures/拾帧`。选择下载文件夹时保存在 `Download/拾帧`。清理记录不会删除已保存的视频或图片。

首页右上角「使用帮助」中的「填入示例链接」使用 [MDN 的 CC0 花朵视频](https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4)。首次打开下载组件会在本地解包约 120 MB，处理视频需要临时文件和成品空间。无线网限制只作用于网络下载。

## 水印处理

- 视频先筛选公开播放源，再选画质。抖音识别分享文案和短链，支持分享页播放器新增的 logo_name 样式字段。只有带水印的公开版本可用时，作品在应用内暂存，自动识别、填补并复查。无法定位时，点「下载 → 框选」手动处理。暂存视频存放在私有缓存，清除记录会一起删除，缓存失效时重新获取。抖音图集读取展示图，保留顺序，不取作者头像或带水印的下载图。缺图时整组报错，避免保存缺页图集。
- 抖音、TikTok、快手视频会额外在设备上抽帧，用随包提供的中文文字识别模型定位边缘平台标志、账号文字，合并最多四个位置。检出后填补这些位置并重新编码，普通播放源未检出时保留播放文件。抖音图片按张识别，未检出时保留图片原格式，识别到水印的图片另存为 JPEG。使用的是静态图片，不下载图文背景音乐和实况片段。
- 已有文件可从「本地去水印」选择，或从视频记录的「⋯ → 视频去水印」处理。自动识别、框选填补、裁边保留均另存副本。若角标移动到不同角落，可拖动进度条，分别框住多处。裁边模式框住要保留的画面，框外将被去掉。
- 自动识别依赖抽样画面，可能漏掉纯图标、半透明小字或不断移动的水印，也可能误认画面中的平台文字。填补区域在全片生效，背景复杂时可能有痕迹。裁边会改变尺寸。视频处理后为 H.264 MP4，保留第一条音轨（如有）。已被遮挡的原始像素无法保证恢复。
- [设计说明](docs/DESIGN.md) 与 [设备验证记录](docs/TESTS.md) 随源码提供。

## 适用范围

- 目录有 58 个国内外平台入口，区分站点适配与通用网页识别。每个平台、每个作品、每个网络环境的可用性不同。未在目录中列入小红书。
- B 站、抖音、快手、TikTok 可读取公开分享页的视频信息。YouTube 与其他多站点由内置的 yt-dlp 等组件处理。站点规则随时可能变化，公开页面不代表授权下载。
- 支持普通 MP4、WebM 直链，尝试处理未加密的 HLS 点播与 DASH 分离音视频。不支持登录、验证码、付费或 DRM 限制的内容，也不支持直播录制、批量抓取个人主页。分享文案含多条链接时只处理第一条。
- 只保存自己创作或获得许可的视频，遵守所在地区法规、平台条款及创作者授权。
- 仅在用户主动操作后读取分享链接。应用会直接请求视频来源及其 CDN，无自建中转，不导入浏览器登录凭据。记录开启时原始 URL 可能含分享参数，保存在手机应用私有目录。可在设置中关闭记录或清除。卸载应用不会主动删除已发布到系统媒体库的内容。

## 编译

安装 Android SDK 37.0 和 JDK 17。在 Android Studio 中使用 Open 选择含 `settings.gradle` 的目录并同步，选择 app 后运行。命令行也可使用以下命令。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
python3 tools/verify_glass.py
python3.11 -IBS tools/test_clean.py  # 完整画面测试需安装 ffmpeg 和 ffprobe
```

若从压缩包解压后在 macOS 终端看到多个 SDK 路径冲突的提示，可在当前终端会话中使用以下命令。Android Studio 打开项目时也会生成对应的本机 `local.properties`，该文件没有打入源码包。

```sh
unset ANDROID_SDK_ROOT
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :app:assembleDebug
```

项目包含 Gradle Wrapper 8.13、Android Gradle Plugin 8.13.0、Kotlin 2.2.21 以及 arm64-v8a 所需的运行组件。Gradle 构建不会自动从第三方服务器下载解析脚本。发布版需自行创建自己的签名密钥。要额外支持其他 ABI，可在安装 Python 3 后执行以下命令，再编译 APK。

```sh
python3 tools/prepare_runtime.py --abis arm64-v8a armeabi-v7a x86_64
```

- `app/src/main/java/studio/kinson/framepick/` 包含原生界面、状态、前台任务和媒体库写入。解析入口位于 `app/src/main/assets/engine/bridge.py`，公开分享页适配位于同目录的 `pages.py`，图集位于 `album.py`，视频编码位于 `repair.py`。识别与图片修复在 `engine/MarkReader.kt`。
- 界面直接使用 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass/tree/e09a0cb02de6d566c9de0070fcd3329d759ea005) 的标签栏、按钮、开关、滑杆和手势源码，配合 Backdrop 2.0.0。识别组件为 [ML Kit 中文文字识别](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) 16.0.1，模型随 APK 打包。
- 版本固定在 [yt-dlp 2026.12.12](https://pypi.org/project/yt-dlp/2026.12.12/) 和 [yt-dlp-ejs 0.9.0](https://pypi.org/project/yt-dlp-ejs/0.9.0/)。[youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 的 Maven Central 0.18.1 组件提供 Python、QuickJS 和 FFmpeg 运行文件。构建输入及 SHA-256 见准备脚本。上游版本及对应许可适用，见 docs/licenses。依赖包含 GPL 组件，对外分发需处理相应源码和许可义务。
- [平台解析器清单](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md) 供参考。目录用于匹配链接和查看使用方式，实际能力以具体分享页返回内容为准。
- 素材制作记录在 [docs/ASSETS.md](docs/ASSETS.md)。
