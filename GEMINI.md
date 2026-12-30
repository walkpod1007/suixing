# 隨行 1.1.0-beta.8（45）

本分支以 [beta.7 的 PR #6](https://github.com/walkpod1007/suixing/pull/6) 為起點。版本見 [AndroidManifest.xml](android/AndroidManifest.xml)。請先看 [beta.8 的設定、實戴缺口與更新條件](docs/beta8.md)，公開安裝包另見 [Releases](https://github.com/walkpod1007/suixing/releases)。

## 從哪裡開始

- [連續對話](android/src/Talk.java)在距上一輪未滿 24 小時時嘗試找回原串，跨午夜適用。隨行保留 7 天加密問答，接近估算 20 萬 token 時用近期摘錄交接。原生 Gemini 需要手機解鎖、無障礙服務與可讀取的文字回覆。
- [全螢幕隨行](glasses/field)支援停頓選擇、接續聆聽、步行路線與錄音面板。手機待命使用 Hello RayNeo。Hey RayNeo 交由眼鏡原生功能處理。請勿據文字重播結果判斷真機喚醒率。
- 說「導航到台北車站」可進入 [Google 步行指引](android/src/WalkService.java)。確認定位新鮮且估計誤差不超過 25 公尺才顯示方向，請留意實際路況。
- [隨行翻譯](glasses/translate)和[隨行錄音](glasses/record)是新增的獨立入口。使用者需自行建置、授權並填入自己的小程式 ID。開啟錄音入口可直接啟動手機收音，請先取得在場者同意。
- 「字幕翻譯」使用分段聽寫。[隨行字幕](glasses/caption)另用 Spare 即時字幕訂閱，搭配手機主動同意接收，定稿後傳譯。這兩個入口需分開實測。
- 首頁預設錄透明綠字 MOV。我的影片仍可選黑底和綠幕 MP4，舊版 MP4 可用 [本機轉檔工具](web/transparent.html)。三種格式都只重建隨行送出的內容。

## 驗證

先依 [開發指南](docs/development.md) 設定 JDK、Node.js 與當地的 org.json，核對 [測試套件](tests/phone-suite.json) 指定的 SHA-256。在專案根目錄執行以下命令，最後一項需要本機測試用的連接埠 18791。

    node tools/check-handoff.mjs --phone /path/to/json.jar
    node tests/dedicated-apps.mjs
    python tests/soak-report-test.py
    node tests/soak-beta5-24h.mjs --field /path/to/json.jar

這些測試重播模擬輸入與手機回覆。43 小時是模擬時間，無需連接手機、登入 Google 或開始真實行程。完整測試涵蓋跨午夜、超過 24 小時、長對話交接、改目的地、錄音面板、分段翻譯等情境。

## 版本差異與實戴項目

舊版 field 收到快速送出和 9 秒停頓的提示時，可能仍在約 6 秒送出。只更新 APK 無法套用所有眼鏡端改動。請分別記錄 Android 版本、工坊建置版號和進入方式，核對第二句是否自動收音、字幕能否連續更新、定位變差時能否暫停並恢復指引。

依 [貢獻指南](CONTRIBUTING.md) 從此版本另開分支。範例 ID 只用於測試。避免提交工坊網址、個人 ID、金鑰、配對資料、私人問答與錄音。安裝與權限請看[使用說明](docs/install.md)和[隱私說明](docs/privacy.md)。
