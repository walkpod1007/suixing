# 從安裝到第一句問答

[圖文版](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/) · [表冠練習](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/practice.html) · [回到專案](https://github.com/walkpod1007/suixing)

## 先選你需要的功能

| 目的 | 需要 |
| --- | --- |
| 先在手機試翻譯、錄音、文字預覽 | 安裝隨行。錄音需另行允許手機麥克風 |
| 眼鏡的小視窗問答 | 手機裝隨行、Spare 和 Gemini，Spare 能連到 RayNeo iO |
| 五行全螢幕、自動續問與文字投放 | 加裝自己的 [field 小程式](workshop.md) |
| 日語或英語雙語字幕 | 加裝 [caption 小程式](workshop.md#captions)，屬實驗功能 |
| 持續步行轉向 | field 或 turn，加上[受限 Google Routes 金鑰](#routes)及使用期間精確位置 |

開發時使用 Pixel 9 與 RayNeo iO，1.0.1 公開版另以 Android 模擬器驗證。Spare 的 [Android 版說明](https://spare.cool/io/)列出 Android 12 以上。隨行本身宣告最低 API 26，提供 arm64-v8a 和 x86_64。請以整套組合的需求為準。

## 安裝手機 App

<a href="https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/#install"><img src="../web/phone.svg" width="135" height="135" alt="用手機掃描前往公開安裝指南"></a>

在電腦閱讀時，可用手機相機掃描上面的 QR Code，接著在手機開啟 [LIFE-OS 安裝指南](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/#install)。這個連結只開啟說明頁。

在 [GitHub Releases](https://github.com/walkpod1007/suixing/releases/tag/v1.0.1) 展開 Assets，取得 `RayNeo-Field.apk` 與 `SHA256SUMS`。App 名稱是「隨行」，套件為 `com.dog3c.field`。APK 約 226 MiB，包含本機語音辨識與日英翻譯資源。建議預留足夠儲存空間。

| 檢查項目 | v1.0.1（37） |
| --- | --- |
| APK 的 SHA-256 | `cbe855668e18bb39033801ea79ddc5c9c70bc35d63a464c567c8d20cdb547a06` |
| 簽章憑證的 SHA-256 | `834ef5cef2991f76a92ce28bd0266b3687ba52f96b007f212e865517c0cea3db` |

可在 PowerShell 執行 `Get-FileHash ./RayNeo-Field.apk -Algorithm SHA256`。macOS 用 `shasum -a 256 RayNeo-Field.apk`，Linux 用 `sha256sum RayNeo-Field.apk`。有 Android SDK 的使用者可另用 `apksigner verify --verbose --print-certs RayNeo-Field.apk` 檢查簽章。比對不符請停止安裝。

確認來源後開啟 APK，依手機系統提示完成安裝。保留系統防護。若不信任來源、裝置政策禁止側載，或不接受權限，請先停下。沒有手機也可以用[網頁練習](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/practice.html)熟悉表冠。若曾安裝自行簽署的版本，請先核對憑證、備份需要的紀錄。移除 App 會一併移除本機資料。

第一次打開不必先授予所有權限。先進入「即時翻譯」，點選英文或日文的試譯例句。試譯不開啟麥克風。

## 接上 RayNeo iO

1. 在 Android 手機裝好 [Spare](https://spare.cool/io/)，依官方安裝指引完成配對。已經配好的眼鏡可直接沿用。隨行不提供刷機工具。
2. 在隨行點「設定眼鏡連線」或首頁右上角的狀態，往下找到「啟動眼鏡連線」。同意附近裝置以建立前景服務。若想看到控制通知也可允許通知。這不會開啟「收看通知」。
3. 按「第一次設定 · 複製連線資料」。這行含本機位址和隨機通行碼。**只貼到同一支手機的 Spare**，不要貼進工坊、聊天或問題回報。換機或重裝後請重新複製。
4. 到 Spare「我的 → 開發者 → 第三方 Agent」。若已有自己的 Agent，先在自己信任的安全位置保留原設定。貼上整行、測試連線，開啟「由 Agent 直接回答」和「允許 Agent 主動推送」。詳見 [Spare Agent 協定](https://spare.cool/io/agent/)。
5. 喚醒眼鏡，長按原本的語音鍵說「測試連線」。看到「隨行已接上眼鏡」表示 Spare 已把文字交給手機。這句不需要 Gemini。此時不用填小程式 ID。

## 連續問 Gemini

先登入 [Gemini Android App](https://play.google.com/store/apps/details?id=com.google.android.apps.bard)，確認能問答。回到隨行「眼鏡連線」，閱讀 Gemini 文字顯示的說明。若願意，親自啟用 Android 無障礙服務「隨行 · Gemini 文字顯示」。這個權限能讀取並操作其他 App 畫面，詳見[權限說明](privacy.md)與 [Android 受限制的設定](https://support.google.com/android/answer/12623953?hl=zh-Hant)。

保持手機解鎖，讓 Gemini 在前景。Spare 和隨行保留在背景。第一次可先問「札幌在哪裡？」。若要五行畫面，依[工坊教學](workshop.md)加裝 field，在眼鏡的應用列表單擊開啟「隨行」。眼鏡首頁快捷鍵由 Spare 控制。

| 動作 | 在「隨行」小程式內 |
| --- | --- |
| 雙擊表冠 | 開始或恢復聽寫。看到「請說」再開口 |
| 說到一半停頓 | 看到「接著說」時還有約三秒可以補充，雙擊提前送出 |
| 回答結束 | 末頁顯示「請說」後可接著問「那裡冬天會下雪嗎？」。收音中身旁的聲音也可能被辨識 |
| 轉動表冠 | 回看原句、手動換頁。長回答約每 7.6 秒自動換頁 |
| 單擊或說「結束對話」 | 暫停聽寫。在「接著說」時單擊會取消未送出的片段。約 15 秒沒有文字也會停聽 |
| 長按表冠約三秒 | 退出小程式。手機錄音與導航請在手機停止 |

同日會嘗試接回標有日期的對話，請保留標題。若 Gemini 有草稿、登入或確認畫面，先在手機處理。看不到圖表時可補問「用一段話說明剛才的圖」。服務改版或帳戶設定可能影響成功率。

<a id="routes"></a>
## 綠幕錄影

本節適用於有「開始綠幕錄影」按鈕的開發版。公開版 1.0.1 仍用原來的鏡片重播與手動匯出。

1. 先接上眼鏡，讓隨行的連線通知保持開啟。回到隨行首頁，按「開始綠幕錄影」。第一次會先說明錄影範圍與相簿備份，確認後才開始。下次只要按一下。
2. 在眼鏡提問、翻譯或查看箭頭。手機可留在背景，請保持解鎖。第一個收到的畫面才是影片起點。翻看的頁面也會入鏡。
3. 回首頁按「停止錄影」，或在隨行的連線通知停止。等「製作影片」完成。鎖定手機、停止連線、經過 20 分鐘或累積 3,600 次畫面變化都會自動停止。沒有收到畫面時不會輸出空白影片。
4. Android 10 以上會把影片存到相簿的 `Movies/隨行`。Google 相簿可從「珍藏」的裝置資料夾尋找，或從首頁「我的影片」按「開啟相簿影片」。若寫入相簿失敗，可從 App 副本再按「存到手機相簿」。Android 8、9 請用「匯出」選資料夾。

綠幕 MP4 使用 1088 × 448、H.264、固定每秒 30 格。剪輯時把它疊在實景上層，用色度去背吸取純綠背景，保留白字、黑色描邊和箭頭。影片沒有音軌，也不含相機畫面、整支手機螢幕或眼鏡系統選單。它依隨行寫出的畫面與時間重建，無法證明眼鏡當時有亮屏或收到每個畫面。

「我的影片」另有黑底綠字與 10 秒虛構示範，預設只留在 App。刪除 App 副本不會刪除相簿和其他匯出檔。

## Google 地圖和步行箭頭

說「打開 Google 地圖」即可請手機叫出 Maps。若手機在背景，可在「眼鏡連線 → 背景開啟地圖與 App」選擇申請 Android 配件關聯。鎖屏或背景限制時請解鎖並點手機上的提示。

要讓鏡片持續顯示下一個路口，採用 Google Routes API 步行路線。

1. 在自己的 Google Cloud 專案啟用 Routes API，檢查[用量和帳務](https://developers.google.com/maps/documentation/routes/usage-and-billing)。可能收費，請先設預算和用量控制。
2. 依 [Google Maps Platform 安全指南](https://developers.google.com/maps/api-security-best-practices)使用專用金鑰，限制為 Routes API 與自己的 Android 套件、簽章。使用此發行版時，套件為 `com.dog3c.field`，**簽章 SHA-1** 為 `6D:06:63:9E:C2:2A:B3:D3:38:C2:82:F4:8A:E2:2D:65:5B:CD:77:97`。自己編譯時請換成自己的憑證。請勿提交金鑰。
3. 在手機「眼鏡連線 → 進階設定 → Google Maps」加入路線金鑰並允許使用期間的精確位置。先播放示範，確認小程式能看到箭頭。
4. 在安全處停下後說「導航到台北車站」，於手機核對目的地與規劃再開始。提示跟著鏡片移動，不會錨定真實路面。步行中以現場號誌及環境為準，勿在駕車時使用。
5. 結束時說「結束導航」或在手機按停止，確認手機已停止定位。關掉鏡片不等於結束路線。

## 排查順序

- **沒有本機測試回答**　先在 Spare 看眼鏡是否在線，再回隨行啟動連線。確認第三方 Agent、直接回答和主動推送，重新複製手機內部連線資料。
- **有測試回答但沒有 Gemini 文字**　確認登入、解鎖、無障礙授權、Gemini 在前景及無未送草稿。畫面改版時可先在手機查看已送出的問題，避免重送。
- **只有小視窗**　在眼鏡打開「隨行」，核對該私人專案的 ID。開啟小程式後可從手機看「上次連入」。更換 ID 須重新啟動眼鏡連線。
- **只看到原文**　檢查 Spare 即時字幕的原語言、手機接收狀態、字幕小程式 ID 和解鎖狀態。日英翻譯模型無法代替原語言聽寫。
- **想停用**　在手機關閉持續錄音、鏡片錄影、字幕接收與導航，暫停眼鏡連線。在 Spare 關閉第三方 Agent 或還原自己的設定，再依需要關閉 Android 的無障礙和通知存取。普通藍牙配對可保留。
