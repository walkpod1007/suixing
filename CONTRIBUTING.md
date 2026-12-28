# 一起開發隨行

先從 [安裝原理與建置](docs/development.md) 或 [鏡片模擬器](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/preview.html) 開始。眼鏡與手機功能分開編譯，可先在沒有實機和帳號的環境測試。

## 先找到對應的模組

| 你想改善的體驗 | 從哪裡看 | 可以先驗證什麼 |
| --- | --- | --- |
| 同一天連續問 Gemini | [Gemini](android/src/Gemini.java)、[LensAccess](android/src/LensAccess.java)、[DayBook](android/src/DayBook.java)、[Talk](android/src/Talk.java) | 首句、追問、省略主詞、跨午夜、錯誤標題、恢復後只送一次 |
| 表冠、收音、分頁與字體 | [field](glasses/field)、[LensReader](android/src/LensReader.java) | `node tests/talk-lens.mjs --field`，檢查長回答、停頓和末頁續聽 |
| 日英翻繁中 | [caption](glasses/caption)、[Interpretation](android/src/Interpretation.java)、[PocketTranslator](android/src/PocketTranslator.java) | `node tests/caption.mjs` 和 `-VoiceOnly`。把聽寫、傳到手機、本機翻譯與回到鏡片分開記錄 |
| 說地點和步行轉向 | [VoiceRoute](android/src/VoiceRoute.java)、[VoicePlan](android/src/VoicePlan.java)、[turn](glasses/turn)、[GoogleRoutes](android/src/GoogleRoutes.java) | `-NavigationOnly` 和 `node tests/lens.mjs`。用虛構路線測試改口、預覽和箭頭。切回舊頁後的追問應該接回 Gemini |
| 綠幕和相簿 | [HomeRecorder](android/src/HomeRecorder.java)、[LensMovie](android/src/LensMovie.java)、[MovieAlbum](android/src/MovieAlbum.java) | `-GreenOnly`。確認首頁起停、每秒 30 格、無聲、相簿與 App 副本一致、無畫面不產生空片 |
| 待命和錄音 | [WakeService](android/src/WakeService.java)、[WakePhrase](android/src/WakePhrase.java)、[VoiceRecording](android/src/VoiceRecording.java)、[CaptureService](android/src/CaptureService.java) | `-WakeOnly` 和 `-VoiceOnly`。分別驗證開關、近音、權限、收音交接、停止及通知。測試只用合成音訊 |
| 安裝說明與網站 | [web](web)、[網頁測試](tests/web.cjs) | 手機和桌面尺寸、工坊 ID 留在瀏覽器、[實測清單](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/check.html) |

## 並行修改的方式

1. 一般修正以 `main` 為起點。接續未合併的測試功能時，請從對應 PR 的最新提交另開工作分支。詳見[目前交接](GEMINI.md)。有寫入權限可直接推分支，其他人可從個人 fork 提交 Pull Request。一次處理一個可驗證的行為，先在議題或 PR 寫明會動到哪些模組。
2. 若要改手機與鏡片之間的訊息格式，請一起檢查 [AgentServer](android/src/AgentServer.java)、對應的 SpareScript 和 [互通測試](tests/wire-interop.mjs)。盡量讓仍在使用上一版小程式的人可逐步升級。
3. 依 [開發指南](docs/development.md) 執行相關測試。更動小程式要同步重建網站使用的範例。可在 PR 列出未測範圍，區分真機、Android 模擬器、工坊模擬器與網頁示意。
4. 需要眼鏡實測時，用自己的 [工坊私人專案](docs/workshop.md)。測試用 `dev.fixture.*` 識別碼保留在倉庫，個人的專案 ID 填在手機上。送審上架和發布簽章 APK 為兩個獨立步驟。

## 可直接使用的測試回報

用手機打開[六項清單](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/check.html)，填寫後可複製簡短摘要。請另外註明 Android、隨行、Spare、眼鏡應用的版本，以及失敗的步驟。以「札幌在哪裡？」和「那裡冬天會下雪嗎？」等虛構例句重現。

請只提交必要的原始碼和測試資料。避免上傳真實問題、通行碼、API 金鑰、簽章私鑰、工坊開發者網址、完整通知、錄音、地址或含帳戶資訊的截圖。[資料與權限](docs/privacy.md) · [授權和上游](THIRD_PARTY.md)
