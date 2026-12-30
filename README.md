<p align="center"><img alt="隨行眼鏡標誌" src="web/glasses.svg" width="90"></p>

# 隨行 Suixing

把 Android 手機裡的 Gemini 回答帶到 RayNeo iO 鏡片上。先問「札幌在哪裡？」，再問「那裡冬天會下雪嗎？」。在全螢幕小程式裡，只要一開始雙擊表冠，之後看到「請說」就能繼續問。

**[鏡片示範](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/preview.html)　·　[安裝圖解](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/#install)　·　[下載 Android 版](https://github.com/walkpod1007/suixing/releases/tag/v1.0.1)　·　[試按表冠](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/practice.html)　·　[準備小程式](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/workshop.html)**

![隨行在工坊模擬器的繁體中文分頁回答，五行正文和自動翻頁提示](preview/field-answer.png)

*鏡片模擬示範使用虛構問答。可下載[隨行重建的無聲示範影片](preview/sapporo.mp4)，影片呈現送出的文字，與實際鏡片可能有差異。*

## 第一次使用

已經裝好了？用手機開啟[六項實測清單](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/check.html)，先測本機連線與免按鍵追問。想一起開發可看[測試分支交接](GEMINI.md)，或依[模組分工與測試入口](CONTRIBUTING.md)找到程式碼。

以 **Pixel 9、RayNeo iO、Spare Android** 為測試組合。建議使用 Android 12 以上的 64 位元手機。其他機種、語言或 Gemini 版本的畫面可能不同。這個專案目前只提供 Android 版。

1. 在同一支手機安裝 [Spare](https://spare.cool/io/) 並配對眼鏡。登入 [Gemini App](https://play.google.com/store/apps/details?id=com.google.android.apps.bard)，確認能在手機提問。
2. 從發行頁取得 `RayNeo-Field.apk` 和 `SHA256SUMS`，依[安裝指南](docs/install.md)核對檔案。打開隨行的「即時翻譯」可先試譯日文和英文例句。
3. 點「設定眼鏡連線」，啟動連線後點「第一次設定 · 複製連線資料」。**這整行是手機內部通行碼，只能貼到同一支手機上的 Spare。**
4. 在 Spare「我的 → 開發者 → 第三方 Agent」貼上整行，開啟「由 Agent 直接回答」及「允許 Agent 主動推送」。長按語音鍵說「測試連線」，看到「隨行已接上眼鏡」代表基本通道正常。
5. 要用 Gemini 問答，先閱讀[資料與權限說明](docs/privacy.md)，再自行決定是否開啟「隨行 · Gemini 文字顯示」無障礙服務。保持手機解鎖，讓 Gemini 在前景。長按眼鏡語音鍵問一句話。

到這裡就能用 Spare 內建小視窗。**全螢幕連續對話要再安裝眼鏡小程式。** 這些小程式尚未在工坊商店上架。請在自己的私人專案編譯，再把工坊分配的 ID 填進手機「眼鏡連線 → 設定眼鏡小程式 ID」。[查看詳細步驟](docs/workshop.md)

## 功能和必要條件

此分支為 **1.1.0-beta.8（45）開發版**，接續 [beta.7（44）](https://github.com/walkpod1007/suixing/pull/6)。首頁錄影保留透明背景和綠色字形。若手機仍是 beta.7，可以把原有 MP4 分享給 Android 的[隨行透明綠字](overlay/README.md)，或用電腦開啟[離線轉檔頁](web/transparent.html)。上方下載按鈕仍連到公開版 1.0.1。[兩版差異、字幕設定與實測範圍](docs/beta8.md) · [聲控口令](docs/install.md#用聲音操作隨行)

| 想做什麼 | 怎麼用 | 需要什麼 |
| --- | --- | --- |
| 直接問 Gemini | 保留原句與回答，在距上一輪未滿 24 小時時嘗試接回原串 | Spare + 解鎖手機 + 原生 Gemini 文字介面。免 Gemini API 金鑰 |
| 自動續問 | 先單擊進入「隨行」，雙擊開始，看到「請說」直接追問。單擊暫停，回轉看原句，長按三秒退出 | [field 全螢幕小程式](glasses/field) |
| 長對話 | 手機加密保留七天，估算接近 20 萬 token 時帶近期摘錄交接。可在紀錄選 `/new` | 這是本機估算。Gemini 帳戶的紀錄另行管理 |
| 打開地圖 | 說「打開 Google 地圖」 | Google Maps。背景開啟可能需授權配件或點通知 |
| 本機喚醒 | 手機首頁手動開啟待命。說「Hello RayNeo」，等「請說」再下指令 | 手機麥克風、常駐通知、Spare 事件連線。預設關閉，待命聲音不留存 |
| 看步行箭頭 | 說「導航到台北車站」。若有確認提示，再說「確認規劃」和「開始步行」 | [自己的受限 Routes API 金鑰](docs/install.md#routes)、精確位置與 field 或 [turn](glasses/turn)。可能計費 |
| 日英翻繁中 | 說「開始自動翻譯」，每段定稿後依日文或英文原文翻成繁中 | 兩組翻譯模型在手機離線執行。原文須由 Spare 聽寫正確 |
| 鏡片雙語字幕 | 手機選日文或英文並同意接收，Spare 同語言開本機字幕，眼鏡打開「隨行字幕」。上方先顯示原文，下方持續換成繁中 | [caption](glasses/caption) 使用眼鏡收音。Spare 交付定稿後才傳譯，實際環境收音仍待實戴驗證 |
| 記筆記與錄音 | 「開始即時筆記」只收文字。首次在手機啟用聲控後，可說「開始錄音」或「開始持續錄音」，說「停止錄音」結束 | 使用手機麥克風錄音，請先取得同意。可挑選逐字稿交給 Gemini 整理 |
| 投放文字與錄影 | 按首頁「開始透明錄影」和「停止錄影」。在「我的影片」可預覽、匯出或選舊版 MP4 | [透明綠字 MOV](docs/beta8.md) 重建隨行送出的文字和箭頭。不含聲音與實景，部分相簿無法直接播放 |
| 自訂與通知 | 排列手機四個入口，選擇要看的通知來源 | 通知存取預設關閉，預設勾選零個 App |

<p align="center">
<img src="web/chat.webp" alt="手機對話與投放" width="22%">
<img src="web/maps.webp" alt="虛構步行路線" width="22%">
<img src="web/translate.webp" alt="日文離線試譯" width="22%">
<img src="web/notes.webp" alt="手動開始的模擬錄音" width="22%">
</p>

*Android 模擬器畫面。測試資料、定位路線與對話均為範例。*

## 原理

```text
RayNeo iO  ←→  Spare Android  ←→  隨行（同一支手機，僅限本機的 Agent）
                                       ├─ Gemini App 的文字畫面
                                       ├─ 翻譯模型、筆記、錄影和通知篩選
                                       └─ Google Maps 與選用的 Routes API
```

Spare 目前仍負責配對、藍牙、眼鏡聽寫和顯示。手機不必連回家中的電腦。Gemini 模式使用 App 的文字對話，無法使用 Gemini Live 的音訊串流，也不會在失敗時切換到付費服務。MiniMax 需另外設定自己的金鑰才能使用。

- [安裝、實用口令與排錯](docs/install.md)
- [用自己的工坊帳號編譯和安裝](docs/workshop.md)
- [資料流與各項權限](docs/privacy.md)
- [製作過程、編譯、測試與已知限制](docs/development.md)
- [1.0.1 發行說明](docs/release.md)

## 授權與來源

獨立社群專案，供個人非商業使用。與 RayNeo、Spare 或 Google 無官方合作關係。請保留[第三方授權和修改說明](THIRD_PARTY.md)。根目錄的 [MIT 文件](LICENSE) 保留原有 3C Dog HUD 的授權，Spare 的啟動器與衍生部分另依 [PolyForm Noncommercial 1.0.0](spare-io/LICENSE) 及[商標規定](spare-io/TRADEMARKS.md)處理。

Required Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)
