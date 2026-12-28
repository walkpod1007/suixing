# 第三方元件與使用範圍

本專案沿用下列元件，請保留其授權、來源及聲明。完整組合供個人非商業使用。根目錄 [LICENSE](LICENSE) 是原有 3C Dog HUD 工具的 MIT 文件，各元件適用的條款分開列出。

## 啟動器與顯示

Required Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)

- [Spare io 原始版本](https://github.com/owenc1122/spare-io/tree/94279190b7177f12bad7595473888ebc9675d65b) 的前端子集保存於 [spare-io](spare-io)。[PolyForm Noncommercial 1.0.0](spare-io/LICENSE) · [NOTICE](spare-io/NOTICE) · [商標說明](spare-io/TRADEMARKS.md)。
- 透過 [Android 繪圖轉接](android/native/launcher.c) 使用啟動器的版面、動畫與部分功能圖示，編入 `fe_pages.c` 和 `fe_state.c`。加入繁體字串、單列四項入口與觸控操作。隨行使用自己的 App 名稱和眼鏡標誌。上游授權未授予 Spare 名稱、標誌或 App 圖示的品牌使用權。
- 不包含 RayNeo 韌體、Spare 手機 App、裝置執行環境或工坊編譯器。原生 App、雲端服務和工坊仍各自適用其使用條款。

## 離線處理

| 元件 | 使用方式 | 授權、修改與版本來源 |
| --- | --- | --- |
| OpenCC 1.4.2 | 擷取字典並轉成 TSV，用於繁中與臺灣用字 | [Apache 2.0](android/opencc/LICENSE.txt) · [說明](android/opencc/NOTICE) |
| Vosk Android 0.3.75、vosk-model-small-cn-0.22、vosk-model-small-en-us-0.15 | 手機中文錄音逐字稿和選用的英文喚醒詞 | [Apache 2.0 與來源](android/speech/NOTICE) · [固定校驗值](android/speech/prepare.ps1) |
| MarianMT 與 OPUS-MT | 日文、英文翻中文，保留 ONNX 模型，轉換詞表 | [來源與聲明](android/translation/NOTICE) · [固定版本和校驗碼](android/translation/sources.json) |
| ONNX Runtime Android 1.22.0 | 手機本機推論 | [Microsoft 授權](https://github.com/microsoft/onnxruntime/blob/v1.22.0/LICENSE) 與隨 APK 附上的 ThirdPartyNotices |

Android 建置會驗證外部檔案的 SHA-256。APK 的 `assets/` 中包含 Suixing、Spare io、OpenCC、語音和翻譯所需的授權與聲明。發行附檔不含簽章私鑰或模型服務金鑰。

網站封面採 AI 生成的札幌意象。應用程式截圖、工坊模擬畫面及示範電影使用虛構資料，供操作說明使用。
