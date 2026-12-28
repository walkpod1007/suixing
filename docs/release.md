# 隨行 1.0.1

Android 版本代碼 37，套件名稱 `com.dog3c.field`。首個提供自訂工坊專案 ID 的公開版。

## 下載哪一個？

| [發行頁資產](https://github.com/walkpod1007/suixing/releases/tag/v1.0.1) | 用途 |
| --- | --- |
| `RayNeo-Field.apk` | Android 安裝包，約 226 MiB，內含日英翻譯與中文語音模型 |
| `Suixing-Workshop.zip` | 自用小程式原始碼與離線工具。需在 Spare 創意工坊編譯 |
| `SHA256SUMS` | 以上發行檔的 SHA-256 校驗值 |
| Source code | GitHub 自動提供的完整版本原始碼，不含已簽章 APK |

**[開始安裝](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/#install) · [工坊操作](workshop.md) · [資料與權限](privacy.md)**

## 這一版的重點

- 同機 Agent 連接 Spare 與 Android 原生 Gemini，支援當日續問、加密七天紀錄及估算長度交接。
- 全螢幕五行繁中、語句停頓合併、回答後續聽、表冠回看與讀回今天的回答。
- 打開 Google 地圖、選用 Routes 步行箭頭、日英文字翻譯、實驗性雙語字幕、即時筆記、手機錄音、指定通知、文字投放、無聲 MP4 與自訂起始面板。
- 公開版移除開發者個人的小程式識別碼。預設使用 Spare 原生語音框，只有明確設定的受信任 ID 可取得小程式資料。既有私人測試者更新前請記下自己的 ID。更新後請在「眼鏡連線 → 設定眼鏡小程式 ID」重新填入。

## 已知條件

手機仍需安裝 Spare。首頁快捷鍵由 Spare 指派。全螢幕需要自行建立私人小程式。原生 Gemini 是文字操作，手機要解鎖且 Gemini 能在前景運作。切換帳號、對話標題改名、未送草稿及畫面改版都可能中斷續問。字幕傳譯要等原文定稿，長句可能截斷或延遲。

以先前 Pixel 9 配合 RayNeo iO 的實測為基礎，這次發行檔另經隔離 Android 模擬器檢查。日英離線例句、工坊 ID 設定與模擬封包測試通過。新用戶自建工坊帳號、不同機種和連續戶外實戴仍待回報。

[第三方授權與聲明](../THIRD_PARTY.md) · [測試方法](development.md)

Required Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)
