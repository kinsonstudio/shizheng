<p align="center"><strong>简体中文</strong> &nbsp; · &nbsp; <a href="README.zh-Hant.md">繁體中文</a> &nbsp; · &nbsp; <a href="README.en.md">English</a></p>

<p align="center"><img src="docs/images/banner.svg" width="100%" alt="FramePick · KinsonStudio" /></p>

<h1 align="center">拾帧</h1>
<p align="center">粘贴一段分享文案，把视频和抖音图集保存到手机。</p>
<p align="center"><a href="https://kinsonstudio.xyz/shizheng/"><strong>官网下载页</strong></a> &nbsp; · &nbsp; <a href="https://kinsonstudio.xyz/shizheng/shizheng-v2.3.0-arm64-v8a.apk"><strong>下载 2.3.0 APK</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases/download/v2.3.0/shizheng-v2.3.0-arm64-v8a.apk"><strong>GitHub 备用下载</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases"><strong>版本记录</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/issues"><strong>问题反馈</strong></a></p>
<p align="center"><code>v2.3.0</code> &nbsp; <code>Android 10+</code> &nbsp; <code>arm64-v8a</code> &nbsp; <code>Kotlin · Jetpack Compose</code></p>

## 从链接到相册

1. 打开一条有权保存的公开作品，复制链接或通过系统分享菜单发送给拾帧。整段文案、B 站 BV 号都可以直接粘贴。
2. 选择画质和保存位置，点 **一键无水印下载** 或 **保存图文**。抖音短链接会在展开后识别作品类型。
3. 在 **下载** 里查看进度、重试、播放和分享。打开图集可以左右滑动，复制文案，或把整组图片发给朋友。

| 功能 | 使用方式 |
| --- | --- |
| 平台目录 | 搜索 58 个平台入口，包括抖音、哔哩哔哩、快手、TikTok 和 YouTube。也可粘贴视频直链。 |
| 本地去水印 | 在手机上识别角标，或手动画框填补、裁边。编辑结果另存为副本，保留原视频。 |
| 保存位置 | 视频写入 `Movies/拾帧`，图集写入 `Pictures/拾帧`。也可统一存到 `Download/拾帧`。 |
| 语言与外观 | **设置 → 语言** 可选择跟随系统、简体中文、繁體中文或 English。未支持的系统语言默认显示简体中文。支持深色模式和减少透明度。 |

## YouTube 与下载日志

- 支持单条视频、Shorts 和 youtu.be。拾帧先以游客方式运行 yt-dlp。解析失败或找不到公开格式时，自动切换到内置的 [NewPipeExtractor 0.27.3](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.3) 再解析一次。无需额外安装。遇到登录、真人验证、限流或访问限制时停止。
- 打开 **设置 → YouTube 解析与保存**，也可点失败任务的 **处理**。在 YouTube 官方页面登录并查看原视频。要保存自己上传的作品，按 [YouTube 官方说明](https://support.google.com/youtube/answer/56100?hl=zh-Hans) 下载后，选择 **导入已下载的视频**。支持 MP4 和 WebM。
- 浏览器或 YouTube 应用管理账号。拾帧不会读取密码、Cookie 或登录令牌。登录不会自动授权公开解析，重试仍可能被拒绝。
- **设置 → 下载日志** 可筛选失败或 YouTube 事件、复制当前结果和清空日志。只保留最近 120 条，不含视频标题、链接、文件路径、账号或服务端原文。关闭历史记录会清空旧日志，之后只在内存里保留。

## 在应用内更新

**设置 → 检查更新 → 下载更新 → 安装**

从 2.2.1 起，拾帧只从 [KinsonStudio 官网](https://kinsonstudio.xyz/shizheng/) 获取更新说明和安装包。下载面板显示进度条、百分比和文件大小，收起后可在设置中继续查看。应用校验大小、SHA-256、包名、版本和签名后，点 **安装** 即可打开 Android 安装确认页。首次安装可能需要系统授权。

> 2.2.0 的内置更新仍访问 GitHub。也可以直接从官网下载新版覆盖安装。2.1.0 及更早版本需手动安装一次。此版本沿用原调试签名，不同签名的 APK 无法直接覆盖。

## 使用范围与隐私

仅供学习，请只处理自己创作或获授权的内容。平台目录表示能够识别链接，实际可用性取决于作品、网络和站点规则。登录、付费、受保护的内容和直播录制不在支持范围内。自动识别可能漏检，复杂背景填补后可能留痕。

链接在本机解析，应用直接访问来源站点和媒体服务器。只有主动粘贴时才读取剪贴板。历史记录可关闭，清除记录会删除保存在记录中的图文文案，已保存的媒体文件会保留。检查更新仅请求 kinsonstudio.xyz，不会提交作品链接。

## 开发者资料

用 Android Studio 打开仓库根目录，安装 JDK 17 与 Android SDK 37。使用 `./gradlew :app:testDebugUnitTest :app:assembleDebug` 运行测试并生成调试包。

[使用手册](docs/GUIDE.md) · [编译与发布](docs/BUILD.md) · [界面设计](docs/DESIGN.md) · [验证记录](docs/TESTS.md) · [第三方许可](docs/licenses/)

界面使用 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)。媒体处理使用 [yt-dlp](https://github.com/yt-dlp/yt-dlp)、FFmpeg、ML Kit 等组件。感谢各项目的贡献者。

---

<p align="center"><a href="https://github.com/kinsonstudio">KinsonStudio</a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng">FramePick</a></p>
