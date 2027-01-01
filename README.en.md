<p align="center"><a href="README.md">简体中文</a> &nbsp; · &nbsp; <a href="README.zh-Hant.md">繁體中文</a> &nbsp; · &nbsp; <strong>English</strong></p>

<p align="center"><img src="docs/images/banner.svg" width="100%" alt="FramePick · KinsonStudio" /></p>

<h1 align="center">FramePick</h1>
<p align="center">Paste a shared link to save videos and Douyin photo posts on Android.</p>
<p align="center"><a href="https://kinsonstudio.xyz/shizheng/"><strong>Official site</strong></a> &nbsp; · &nbsp; <a href="https://kinsonstudio.xyz/shizheng/shizheng-v2.3.0-arm64-v8a.apk"><strong>Download 2.3.0 APK</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases/download/v2.3.0/shizheng-v2.3.0-arm64-v8a.apk"><strong>GitHub mirror</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases"><strong>Releases</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/issues"><strong>Report an issue</strong></a></p>
<p align="center"><code>v2.3.0</code> &nbsp; <code>Android 10+</code> &nbsp; <code>arm64-v8a</code> &nbsp; <code>Kotlin · Jetpack Compose</code></p>

## From a link to your gallery

1. Copy the link to a public post you have permission to save, or share it directly to FramePick. A full share message or a Bilibili BV ID works, too.
2. Choose the quality and destination. Tap **Save without watermark** or **Save photos**. FramePick expands Douyin short links to identify the post type.
3. Open **Downloads** to track progress, retry, play or share. Swipe through a photo post in its original order, copy the caption or share the whole set.

| Feature | How it works |
| --- | --- |
| Site directory | Search 58 entries, including Douyin, Bilibili, Kuaishou, TikTok and YouTube. You can also paste a direct video URL. |
| Edit local video | Detect watermarks on your phone, fill selected areas or crop edges. Edits are saved as a copy alongside the original. |
| Storage | Videos go to `Movies/拾帧` and photos to `Pictures/拾帧`. You can also save both to `Download/拾帧`. |
| Language and appearance | Under **Settings → Language**, follow the system or choose 简体中文, 繁體中文 or English. Unsupported system languages fall back to Simplified Chinese. Dark mode and reduced transparency are available. |

## YouTube and diagnostic logs

- FramePick handles single videos, Shorts and youtu.be links as a guest. If yt-dlp cannot parse the video or find a public format, the bundled [NewPipeExtractor 0.27.3](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.3) tries once. Sign-in requests, human verification, rate limits and access restrictions stop the attempt.
- Open **Settings → YouTube extraction and saving** or choose **Options** on a failed task. Sign in on YouTube to view the original. Follow [YouTube’s instructions](https://support.google.com/youtube/answer/56100?hl=en) to download your own uploads, then select **Import a downloaded video** for MP4 or WebM.
- The browser or YouTube handles credentials. FramePick does not read passwords, cookies or login tokens. Public retries do not inherit browser authorization and may still fail.
- **Settings → Download logs** lets you filter failures or YouTube events, copy the visible results and clear the log. The latest 120 events exclude titles, URLs, paths, account data and raw server messages. Turning off history clears previous logs and keeps new events only in memory.

## In-app updates

**Settings → Check for updates → Download update → Install**

Starting with 2.2.1, FramePick checks for updates and downloads APKs only from the [KinsonStudio website](https://kinsonstudio.xyz/shizheng/). The download panel shows progress, percentage and file size. Close it to keep tracking progress in Settings. FramePick verifies the file size, SHA-256, package name, version and signature. Tap **Install** to confirm in Android. The first installation may require permission.

> The updater in 2.2.0 still uses GitHub. You can also install the official APK directly over 2.2.0. Versions up to 2.1.0 require one manual installation. This build uses the previous debug certificate. Builds signed with other keys cannot update this installation.

## Scope and privacy

For learning and personal use with content you own or have permission to process. The directory lists recognized links. Availability depends on the post, network and site rules. Sign-in, paid content, protected media and live recording are unsupported. Automatic detection can miss marks, and filling a complex background may leave artifacts.

FramePick parses links locally and connects directly to media sites and their servers. Clipboard access happens when you tap Paste. You can disable or clear history. Clearing it removes saved captions while keeping your media files. Update checks contact only kinsonstudio.xyz without sending post URLs.

## Build and contribute

Open the project root in Android Studio with JDK 17 and Android SDK 37. Run `./gradlew :app:testDebugUnitTest :app:assembleDebug` to test and build a debug APK.

[User guide (中文)](docs/GUIDE.md) · [Build and release (中文)](docs/BUILD.md) · [Design (中文)](docs/DESIGN.md) · [Test notes (中文)](docs/TESTS.md) · [Third-party licenses](docs/licenses/)

The interface uses [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass). Media tools include [yt-dlp](https://github.com/yt-dlp/yt-dlp), FFmpeg and ML Kit. Thanks to their contributors.

---

<p align="center"><a href="https://github.com/kinsonstudio">KinsonStudio</a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng">FramePick</a></p>
