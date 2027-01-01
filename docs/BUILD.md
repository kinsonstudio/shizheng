# 从源码构建拾帧

安装 Android SDK 37.0 和 JDK 17。在 Android Studio 中使用 Open 选择含 `settings.gradle` 的目录并同步，选择 app 后运行。命令行也可使用以下命令。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
python3 tools/verify_glass.py
python3.11 -IBS tools/test_youtube.py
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

## 备用解析组件

安装包包含独立命令行程序 `assets/engine/newpipe.jar`，运行时不从网络下载可执行代码。普通构建不需要重新编译这个组件。程序源码、依赖源码、许可证和重建步骤见 [PublicResolver](../tools/public-resolver/)。发布前可使用 JDK 17、Android SDK 37.0、Python 3.11、FFmpeg 和 ffprobe 执行以下检查。

```sh
python3.11 -IBS tools/public-resolver/build.py --verify
```

## 发布应用内更新

从 2.2.1 起，应用仅访问 [官网更新清单](https://kinsonstudio.xyz/shizheng/update.json) 和同目录版本化的 APK。GitHub Releases 保留同步副本，供旧版和手动下载使用。

1. 同时递增 `app/build.gradle` 里的 `versionName` 和 `versionCode`。在 `web/release-notes.md` 中按简体中文、繁體中文、English 三段填写更新记录。
2. 执行单元测试并构建 Release。用与上一版本相同的证书签名，妥善保管私钥。2.3.0 沿用历史调试证书以便覆盖安装。
3. 用 Python 3.11 及以上版本运行以下命令。输出目录需要为空。脚本通过 Android SDK 核对包名、版本、架构和签名，再生成下载页、静态资源、安装包和 `update.json`。

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
python3.11 tools/prepare_release.py path/to/signed.apk \
  --build-tools "$ANDROID_HOME/build-tools/36.0.0" --out build/shizheng
```

4. 将输出文件放到官网 `/shizheng/`，先上传 APK 与静态资源，再原子替换页面和清单。保留旧版 APK 供已开始的下载使用。核对公开 HTTPS 地址直接返回 200，按清单的 `size` 和 `sha256` 复核下载结果。应用会拒绝重定向和其他来源。
5. 推送源码，以同一提交创建 GitHub Release 草稿。标签如 `v2.2.1`，上传同一份 `shizheng-v2.2.1-arm64-v8a.apk`。核对附件摘要后发布为最新正式版。
6. 用低版本测试设备检查下载进度、取消和重试、系统安装确认及安装后再次检查更新。独立分发时应替换 `engine/ServerUpdates.kt` 和发布脚本中的官网地址、自己的证书指纹及网页链接。
