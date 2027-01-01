# 从源码构建拾帧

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
- 版本固定在 [yt-dlp 2026.12.12](https://pypi.org/project/yt-dlp/2026.12.12/) 和 [yt-dlp-ejs 0.9.0](https://pypi.org/project/yt-dlp-ejs/0.9.0/)。[youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 的 Maven Central 0.18.1 组件提供 Python、QuickJS 和 FFmpeg 运行文件。构建输入及 SHA-256 见准备脚本。上游版本及对应许可适用，见 [许可说明](licenses/)。依赖包含 GPL 组件，对外分发需处理相应源码和许可义务。
- [平台解析器清单](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md) 供参考。目录用于匹配链接和查看使用方式，实际能力以具体分享页返回内容为准。
- 素材制作记录在 [docs/ASSETS.md](ASSETS.md)。

## 发布应用内更新

1. 保持包名不变，提高 `versionCode` 并同步三段式 `versionName`。运行 `./gradlew :app:testDebugUnitTest :app:assembleRelease`，使用与旧版相同的签名证书签署 APK。签名密钥不进入版本库。
2. 创建 GitHub Release 草稿。以 2.2.0 为例，标签为 `v2.2.0`，附件为 `shizheng-v2.2.0-arm64-v8a.apk`。如果同时发布通用版本，第二个附件命名为 `shizheng-v2.2.0-universal.apk`。
3. 说明按 `## 简体中文`、`## 繁體中文`、`## English` 分段。对比本地 SHA-256 和 GitHub 附件摘要后，将草稿发布为最新正式版。
4. 在低版本测试设备中选择「设置 → 检查更新」，验证下载进度、取消和重试、安装授权、系统确认，以及更新后再次检查的结果。自行编译的版本若签名不同，不能直接安装本仓库的更新。
5. 若要维护独立发行版，请将 `engine/GitHubUpdates.kt` 中的仓库和安装包命名规则指向自己的发布渠道，并维护自己的签名。
