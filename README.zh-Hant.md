<p align="center"><a href="README.md">简体中文</a> &nbsp; · &nbsp; <strong>繁體中文</strong> &nbsp; · &nbsp; <a href="README.en.md">English</a></p>

<p align="center"><img src="docs/images/banner.svg" width="100%" alt="FramePick · KinsonStudio" /></p>

<h1 align="center">拾幀</h1>
<p align="center">貼上一段分享文字，將影片與抖音圖文儲存到手機。</p>
<p align="center"><a href="https://kinsonstudio.xyz/shizheng/"><strong>官網下載頁</strong></a> &nbsp; · &nbsp; <a href="https://kinsonstudio.xyz/shizheng/shizheng-v2.3.0-arm64-v8a.apk"><strong>下載 2.3.0 APK</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases/download/v2.3.0/shizheng-v2.3.0-arm64-v8a.apk"><strong>GitHub 備用下載</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/releases"><strong>版本記錄</strong></a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng/issues"><strong>問題回報</strong></a></p>
<p align="center"><code>v2.3.0</code> &nbsp; <code>Android 10+</code> &nbsp; <code>arm64-v8a</code> &nbsp; <code>Kotlin · Jetpack Compose</code></p>

## 從連結到相簿

1. 開啟一則獲授權的公開作品，複製連結，或透過系統分享選單傳送至拾幀。也可以直接貼上整段分享文字或 B 站 BV 號。
2. 選擇畫質和儲存位置，點 **一鍵下載無浮水印影片** 或 **儲存圖文**。拾幀會展開抖音短連結，判斷作品類型。
3. 在 **下載** 查看進度、重試、播放或分享。開啟相簿後，可以左右滑動瀏覽、複製說明文字，或分享整組相片。

| 功能 | 使用方式 |
| --- | --- |
| 平台列表 | 搜尋 58 個平台入口，包括抖音、嗶哩嗶哩、快手、TikTok 和 YouTube。也可貼上影片直連。 |
| 本機去浮水印 | 在手機上辨識浮水印，或手動框選填補、裁邊。編輯結果會另存副本，保留原始影片。 |
| 儲存位置 | 影片放在 `Movies/拾帧`，圖文相片放在 `Pictures/拾帧`。也可統一存入 `Download/拾帧`。 |
| 語言與外觀 | **設定 → 語言** 可選擇跟隨系統、简体中文、繁體中文或 English。其他系統語言預設顯示簡體中文。支援深色模式與減少透明度。 |

## YouTube 與下載記錄檔

- 支援單支影片、Shorts 和 youtu.be。拾幀先以訪客身分執行 yt-dlp。解析失敗或找不到公開格式時，自動切換至內建的 [NewPipeExtractor 0.27.3](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.3) 再解析一次。不需另外安裝。遇到登入、真人驗證、流量限制或存取限制時停止。
- 開啟 **設定 → YouTube 解析與儲存**，也可點失敗工作的 **處理**。在官方頁面登入並查看原影片。請依 [YouTube 官方說明](https://support.google.com/youtube/answer/56100?hl=zh-Hant) 下載自己上傳的影片，然後選擇 **匯入已下載的影片**。支援 MP4 及 WebM。
- 帳號由瀏覽器或 YouTube 管理。拾幀不讀取密碼、Cookie 或登入權杖。登入不會自動授權公開解析，重試仍可能遭拒。
- **設定 → 下載記錄檔** 可篩選失敗或 YouTube 事件、複製及清除。只保留最近 120 筆，不含標題、連結、檔案路徑、帳號或伺服器原文。關閉歷程記錄時會清除舊記錄，之後只保留在記憶體。

## 在應用程式內更新

**設定 → 檢查更新 → 下載更新 → 安裝**

從 2.2.1 起，拾幀只從 [KinsonStudio 官網](https://kinsonstudio.xyz/shizheng/) 取得更新說明和安裝檔。下載面板顯示進度條、百分比與檔案大小，收起後仍可在設定中查看。應用程式驗證大小、SHA-256、套件名稱、版本與簽章後，點 **安裝** 即可開啟 Android 安裝確認畫面。首次安裝可能需要系統授權。

> 2.2.0 的內建更新仍連線至 GitHub。也可直接從官網下載新版覆蓋安裝。2.1.0 及更早的版本需手動安裝一次。此版本沿用原偵錯簽章，不同簽章的 APK 無法直接覆蓋。

## 使用範圍與隱私

僅供學習，請只處理自己的作品或已取得授權的內容。平台列表代表可辨識連結，能否儲存取決於作品、網路和網站規則。不支援需登入、付費、受保護的內容及直播錄製。自動辨識可能遺漏浮水印，複雜背景填補後可能留下痕跡。

拾幀在裝置上解析連結，直接連線至來源網站與媒體伺服器。只有主動貼上時才會讀取剪貼簿。可關閉或清除歷程記錄。清除後，圖文說明也會移除，已儲存的媒體檔案會保留。檢查更新只會連線至 kinsonstudio.xyz，不會傳送作品連結。

## 開發者資料

以 Android Studio 開啟專案根目錄，安裝 JDK 17 與 Android SDK 37。執行 `./gradlew :app:testDebugUnitTest :app:assembleDebug` 測試並建立偵錯版。

[使用手冊](docs/GUIDE.md) · [建置與發布](docs/BUILD.md) · [介面設計](docs/DESIGN.md) · [驗證紀錄](docs/TESTS.md) · [第三方授權](docs/licenses/)

介面採用 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)。媒體處理使用 [yt-dlp](https://github.com/yt-dlp/yt-dlp)、FFmpeg 和 ML Kit 等元件。感謝各專案的貢獻者。

---

<p align="center"><a href="https://github.com/kinsonstudio">KinsonStudio</a> &nbsp; · &nbsp; <a href="https://github.com/kinsonstudio/shizheng">FramePick</a></p>
