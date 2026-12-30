# 隨行的製作與驗證

[回到首頁](../README.md) · [問答速度與預覽測試](answer-latency.md) · [使用自己的工坊帳號](workshop.md) · [安裝手冊](install.md)

## 怎麼組成第一版

1. **手機入口**　將 Spare io 的可用啟動器前端移植成 Android 的一列選單。繪圖和點擊透過 [launcher.c](../android/native/launcher.c) 與 [Launcher.java](../android/src/Launcher.java) 互通。主頁、文字投放、模型、語音停頓秒數、紀錄及權限由 Android 控制。上游來源和限制見 [THIRD_PARTY.md](../THIRD_PARTY.md)。
2. **眼鏡連線**　Spare 保留已配對裝置的控制權。[LinkService](../android/src/LinkService.java) 啟動只綁本機的 [AgentServer](../android/src/AgentServer.java)，依 [Spare Agent Protocol](https://spare.cool/io/agent/) 處理聊天、事件及眼鏡小程式請求。通行碼只在使用者的手機產生。[WorkshopApps](../android/src/WorkshopApps.java) 負責區分全螢幕、字幕、導航與舊版眼鏡入口。公用 APK 不預先授權任何私人工坊專案。
3. **把文字帶回鏡片**　[Gemini](../android/src/Gemini.java) 和 [LensAccess](../android/src/LensAccess.java) 透過 Android 的可讀取文字介面找到編輯區與本輪新回答。選用 Gemini 時，手機必須解鎖並可讓該 App 出現在前景。遇到純圖卡元件、既有草稿、Workspace 外部操作確認或無法識別的對話狀態時，會回傳本機提示請使用者確認，絕不自動代按確認或改送付費模型。
4. **接續上一句**　[Talk](../android/src/Talk.java) 以距上次問答 24 小時為界規劃對話，優先復原專屬日期標題，並管理估算長度與交接。[TalkStore](../android/src/TalkStore.java) 保存最近七天的加密問答。交接使用仍有效的近期摘錄，並預留新回答的空間。依照估算切換對話，無法直接取得 Gemini 帳戶的 token 計量。
5. **鏡片畫面**　[隨行小程式](../glasses/field/main.ss) 在眼鏡上管理按鍵、聽寫、分頁和亮屏。[LensReader](../android/src/LensReader.java) 管理原句、回答與進度。五行正文採用一致的 18 像素配置，下方保留狀態與頁碼。答覆和導航有自己的頁面。手機投放的推送事件只帶頁面代號，由開啟的小程式再取內容。
6. **本機功能與 Google 服務分工**　[翻譯](../android/src/PocketTranslator.java) 使用本機 ONNX 推論和 OpenCC。眼鏡字幕與口譯定稿後按順序傳送，並與手機控制口令嚴格隔離。手機錄音使用 [CaptureService](../android/src/CaptureService.java) 和 Vosk。鏡片錄影由 [LensMovie](../android/src/LensMovie.java) 依已送出的頁面製作。步行路線由 [GoogleRoutes](../android/src/GoogleRoutes.java) 取得，手機再依定位更新目前的指示；行事曆、Gmail、Keep、提醒事項、搜尋與天氣問答則交由已登入的 Pixel 原生 Gemini App 處理。
7. **做成別人能用的版本**　每個人以自己的工坊專案 ID、手機通行碼、Google 帳戶及選用的 API 金鑰設定。工坊未上架也能先用 Spare 內建語音框。網站提供不開麥克風的示範、按鍵練習和離線封裝工具。

## 本機編譯 APK

目前提供 Windows x64 建置腳本，沒有 Gradle 專案。建議 PowerShell 7.4+、JDK 21、Android SDK Platform 35、Build Tools 35.0.1、NDK r30、Python 3.9+ 和 Pillow。使用 Node.js 執行額外的網站與鏡片測試。請安裝完整 NDK，包含 sysroot 標頭。

1. 安裝 Android SDK/NDK 和 JDK，設定 `JAVA_HOME`、`ANDROID_HOME` 及 `ANDROID_NDK_HOME` 指向各自的安裝目錄。確認 PowerShell 可找到 `python`。
2. 在專案根目錄執行下列命令，依實際的 SDK 位置調整路徑。

```powershell
python -m pip install Pillow
$Jdk = $env:JAVA_HOME
$Sdk = $env:ANDROID_HOME
$BuildTools = Join-Path $Sdk 'build-tools\35.0.1'
$Platform = Join-Path $Sdk 'platforms\android-35\android.jar'
$Python = (Get-Command python -CommandType Application | Select-Object -First 1).Source
$Private = Join-Path $env:LOCALAPPDATA 'Suixing\my-signing'
$Output = Join-Path $env:TEMP 'Suixing\build'
$Options = @{
  Jdk = $Jdk
  BuildTools = $BuildTools
  PlatformJar = $Platform
  Ndk = $env:ANDROID_NDK_HOME
  Python = $Python
  SigningDir = $Private
  TempRoot = $Output
}
& ./android/build.ps1 @Options
```

腳本透過 aapt2、javac、D8 及 NDK 編譯，抓取固定版本模型、核對 SHA-256、完成對齊與簽章驗證，輸出 `release/RayNeo-Field.apk` 和 `release/SHA256SUMS`。外部資源清單見 [翻譯模型](../android/translation/sources.json) 與 [Vosk](../android/speech/prepare.ps1)。第一次編譯需要網路和數 GB 暫存空間。後續可重用 `FIELD_SPEECH_CACHE` 與 `FIELD_TRANSLATION_CACHE`。

首次建置會在指定的私人目錄建立自己的簽章與密碼檔。請把該目錄限制於自己、妥善備份，且始終放在工作樹外。自行建置的簽章與本專案提供的 APK 不同。請勿把任何簽章、服務金鑰、桌面連線設定或個人對話提交至版本庫。若要設定 Google 的 Android 限制，請改用你自己的簽章指紋。

## 可以重跑的測試

若只要確認接手的版本是否可用，先在根目錄跑 `node tools/check-handoff.mjs`。這條指令只需 Node.js，會以兩個測試版本的合成紀錄重播鏡片邏輯，並掃過全螢幕六秒內的多種停頓與可調停頓秒數。已備好 JDK 與快取的 org.json 時，執行 `node tools/check-handoff.mjs --phone /path/to/json.jar` 可額外驗證手機純 Java 邏輯、版面與傳輸。依 [phone-suite.json](../tests/phone-suite.json) 的版本和雜湊核對依賴。這些測試不會安裝 APK，也不會開啟 ADB。

在上述 PowerShell 環境中執行。手機測試會抓取核對過校驗碼的測試用 JSON 套件。語音與網路回覆使用測試資料。翻譯詞表核對需要先建置 APK。

```powershell
$Tmp = Join-Path $env:TEMP 'Suixing\unit'
& ./tests/run-phone.ps1 -Jdk $Jdk -Tmp $Tmp
node tests/talk-lens.mjs --field
node tests/talk-lens.mjs
node tests/lens.mjs
node tests/caption.mjs
node tests/practice.mjs
node tests/wire-interop.mjs $Jdk $Tmp
node tests/lens-continuity.mjs --field tests/emulator/release-36.csv 720
node tests/lens-continuity.mjs --field tests/emulator/beta-40.csv 720
python tests/emulator/continuity-report.py tests/emulator/beta-40.csv --turns 720
python tests/optics.py
python tests/soak-report-test.py
```

`release-36.csv` 和 `beta-40.csv` 分別是先前版本和 [beta.3](qa-beta3.md) 的模擬紀錄，只含輪次、情境代碼、計時、記憶體和狀態。這裡重播的是眼鏡程式的邏輯，無需網路、Gemini 帳號或實際錄音。光學測試核對已保存的模擬截圖，不能取代實際佩戴。

### 實體手機非破壞式健檢與 4 小時續航觀測

當實體 Pixel 9 以 USB 連接開發機並開啟 ADB 時，請勿執行模擬器專用的 `tests/emulator/run.ps1`。改用唯讀觀測腳本 [phone-soak.ps1](../tools/phone-soak.ps1)：

```powershell
pwsh ./tools/phone-soak.ps1 -AuditOnly
pwsh ./tools/phone-soak.ps1 -Build -Install -DurationMinutes 240
```

腳本只驗證 `com.dog3c.field` 正式套件、無障礙與連線狀態，每 15 秒擷取 `LinkService` 數值計數器、記憶體 PSS 與電池溫度寫入工作樹外的 `%LOCALAPPDATA%\Suixing\soak-*`。中途可拔除 USB 戴著 RayNeo iO 到戶外實測步行定位與語音問答，接回後會自動繼續取樣並由 [soak-report.py](../tools/soak-report.py) 產生無個資 Markdown／JSON 驗收報告。

### 隔離 Android 模擬器

只在新建、無私人資料的 Android 15 x86_64 AVD 使用，先由 Android Studio 建立並啟動。以 `adb devices` 找出該 AVD 的序號，填入自己的名稱和序號。以下程式需 Android SDK Platform-Tools。不要使用個人手機。

```powershell
$Adb = Join-Path $Sdk 'platform-tools\adb.exe'
$Serial = 'emulator-5554'
$Avd = 'SuixingTest'
& ./tests/emulator/without-host.ps1 -Adb $Adb -Serial $Serial -TestAvd $Avd
& ./tests/emulator/workshop.ps1 -Adb $Adb -Serial $Serial -TestAvd $Avd
```

前者驗證發行檔本身的雜湊、首次啟動、無連線語意、離線試譯與權限。後者驗證小程式 ID 留白、範例與重複值、重啟及清空。使用全新的模擬器，第二次驗證同一份已安裝 APK 可以加上 `-ResumeSameBuild`。

完整模擬服務測試要額外安裝 Windows 中文語音與本機媒體處理工具。腳本會安裝獨立的測試套件、以虛構資料測試通知與無障礙服務、保存測試圖。使用後確認測試服務已結束。測試套件不能交給一般使用者。

```powershell
$Mock = Join-Path $env:TEMP 'Suixing\fixture'
$Screens = Join-Path $Mock 'screens'
& ./tests/emulator/run.ps1 -Adb $Adb -Serial $Serial -Jdk $Jdk -BuildTools $BuildTools -PlatformJar $Platform -Ndk $env:ANDROID_NDK_HOME -Python $Python -TempRoot $Mock -Screens $Screens
```

### 核對綠幕與相簿

在上面的模擬器指令加上 `-GreenOnly`，並給一個全新的 `-Screens` 資料夾。測試會在模擬器按首頁的錄影鍵、送出虛構原生問答和鏡片頁、停止、比對系統媒體庫副本、製作兩種示範、再測一次空錄影。可在裝有 PyAV 與 NumPy 的測試環境執行 `python tests/emulator/check-green.py $Screens`，檢查每一格的時間、背景與檔案內容。這些測試不會操作真實手機或讀取個人相簿。

### 核對聲控與收音交接

用同一個隔離模擬器依序跑以下情境。每次在上面的 `run.ps1` 指令加一種參數並改用全新的 `-Screens` 路徑。測試版會替換麥克風來源，真人不用開口。請勿把測試版裝到個人手機。

| 參數 | 驗收項目 |
| --- | --- |
| `-RecoveryOnly` | 測試輸入後在相同視窗立即或稍後換串、送出前後切換 App、保留未傳草稿、重新接回尚未命名的對話。檢查圖卡、跨入口追問和歷史筆數。再在模擬器測試資料庫寫入九天的虛構資料，檢查分頁、只在手機看的答案、`/fresh` 和七天到期前後的交接摘錄。這段檢查使用模擬時間戳，不會調整系統時鐘。 |
| `-RecoveryOnly -RecoveryRepeats 6` | 不清除第一題，在同一串連跑 6 組中斷。每組包含立即換串、相同問題換答案、延遲換串和離開畫面。24 次中斷後，另測按鈕拒絕、接回原串和一次追問。此時應只送出、收到並保存兩輪。接著繼續其餘恢復測試。重複次數可選 1 到 8，預設為 1。 |
| `-VoiceOnly` | 用模擬 Gemini 畫面追問，測試首頁小框的未完句、明示長句、取消、組句後只送一次，以及逐段自動翻譯日文和英文。驗證翻譯內容不會啟動指令、麥克風權限和錄音同意分開、明確說開始後才有音檔，並檢查本機語音停止與解密後的合成音訊。 |
| `-NavigationOnly` | 在可拋棄的 AVD 暫時設定三個測試定位來源，驗證口述地點、改口、取消、38 公尺概略預覽、6 公尺引導、降級與恢復、逾時停止。結束時移除測試來源並恢復原有的模擬定位設定。只使用虛構路線，沒有向 Google 送出地點。 |
| `-WakeOnly` | 另需 Windows 英文語音。先送入相似的 Hello Radio 和路人問句，最後送入 Hello Ray Neo。檢查只發出一次開麥請求、待命時沒有音檔、啟動錄音會釋放麥克風、停止後恢復待命，以及手動關閉。 |

完整回歸可另外加上 `-SlowCard` 試驗較慢的圖文回覆。測試涵蓋 Android 介面和本機處理，實際戶外發音、Spare 聽寫語言、系統限制與原生 Gemini 畫面仍需要用配對眼鏡驗收。

### 首頁小框、全螢幕與韌體按鍵邊界

[NativeSpeech](../android/src/NativeSpeech.java) 處理 [Spare Agent](https://spare.cool/io/agent/) 已經分好的句子。首頁小框收到半句時會立刻回傳簡短「接著說。」並結束本輪 SSE（不再重複捲動半句原話），要求續聽 45 秒（寬鬆／長考模式為 60 秒），讓藍牙麥克風盡快重開。用同一個 session 的新片段組句並透過 `NativeSpeech.merge` 消除跨段重疊辨識，只讓一般提問通過。不要用延遲送出 SSE 的方式等使用者繼續說，麥克風要在回覆結束後才能重開。

若 Spare 把開頭喚醒詞也交過來，使用 [Command.speechBody](../android/src/Command.java) 辨識長句口令。手動「先聽我說」模式保留刻意重複的字詞；在手機把「語音停頓等待」設為 9 秒或 12 秒時，首頁小框也會對第一人稱背景陳述句自動暫存一輪等待問題下半句。

[全螢幕 field](../glasses/field/main.ss) 走獨立的 part 和 commit 流程，依手機設定保留 4 / 6 / 9 / 12 秒（預設 6 秒，與舊版小程式標頭相容），收到新語音就取消倒數。空白收音回報只可在這段時間內於 350 毫秒後重開一次，避免背景無限重試；連續即時翻譯則享有 120 秒單段續聽視窗。依據 [SpareScript API 規範](../spare-io/API.md)，`keys` 權限只能在小程式已開啟於前景時接收單擊、雙擊與表冠事件；眼鏡首頁錶盤的雙擊與系統喚醒由韌體與 Spare 掌管，工坊觸發器亦不允許自動開啟麥克風，因此首頁喚醒仍透過 Spare 原生入口或 Pixel 本機 `Hello RayNeo` 待命進入。

[WalkFix](../android/src/WalkFix.java) 只在當次步行期間使用手機的單調時鐘。預覽和行走各自檢查樣本，概略起點不能當作行走位置。無法取得位置時檢查 Field fixes 的來源數、收到及丟棄的筆數、估計誤差；全螢幕 `field` 與新版獨立 `turn` 皆會顯示無箭頭的誤差與等待提示。Field phrases 只列出暫存、接續、逾時、取消次數與停頓秒數設定。請勿把對話、地址或座標加入診斷輸出。

### 核對連續追問與換日

完整模擬器測試會先用虛構的前一天對話驗證交接。另可在同一個專用 AVD 跑長時間測試。下例做 30 輪，若要驗證真正跨過裝置本地午夜的行為，可依當時的裝置時間加長輪數。每次要用新的輸出目錄。所有回覆都來自測試用的 Android 畫面，無需登入 Google，也不會開啟真實麥克風。

```powershell
$Turns = 30
$Run = Join-Path $Mock ('continuity-' + [Guid]::NewGuid().ToString('N'))
& ./tests/emulator/run.ps1 -Adb $Adb -Serial $Serial -Jdk $Jdk -BuildTools $BuildTools -PlatformJar $Platform -Ndk $env:ANDROID_NDK_HOME -Python $Python -TempRoot $Mock -Screens $Run -GeminiOnly -SoakTurns $Turns -SoakCadence 5
$Metrics = Join-Path $Run 'continuity.csv'
python tests/emulator/continuity-report.py $Metrics --turns $Turns
node tests/lens-continuity.mjs --field $Metrics $Turns
```

當聽寫、手機處理或產生回答的過程跨過午夜，測試會比對本輪在手機建立的日期。隔天只問「我是說現在」時，需要從交接摘錄接回日本下雪的話題。結果包含續聽次數、畫面重新開啟、日期切換與模擬延遲，沒有問答內容。數字反映測試用畫面的行為，不能用來估算真實 Gemini 的回覆速度。

### 靜態網站和工坊工具

- 只發布 `web/` 內的靜態頁面與媒體。安裝包另放 GitHub Releases。網站主頁見 [LIFE-OS 安裝指南](https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/)。
- 編輯 `glasses/` 後，執行 `node tools/build-kit.mjs` 以及 `node glasses/practice.mjs --write` 重建工坊資料與練習。使用 sharp 時，另執行 `node tools/build-preview.cjs` 重建 35 張鏡片模擬圖的無損預覽。手動開啟 `web/index.html` 即可離線瀏覽。用本機檔案打開 `web/workshop.html` 可產生配好 ID 的 ZIP，公開網址則顯示可複製的設定和原始碼。
- 網頁測試使用 Node.js、Playwright 和 Chrome 或 Chromium。令 `CHROME_BIN` 指向瀏覽器執行檔，並確認 `require('playwright')` 能在 Node.js 使用。若沒有 Playwright，可以在測試資料夾外的臨時目錄安裝並用 `NODE_PATH` 指定其 node_modules。

```powershell
$env:SUIXING_QA = Join-Path $env:TEMP 'Suixing\web-tests'
node tests/web.cjs
python tests/workshop-zip.py $env:SUIXING_QA local
node tests/web.cjs 'https://dev.life-os.work/pub/chatgpt-gallery/suixing-gg6vb1pgf6sap2op/'
```

測試會開啟無登入狀態的瀏覽器、檢查九種寬度與切換操作、驗證工坊產生結果及練習的雙擊流程。示範影片和所有網站截圖只用於說明，不是手機錄屏或真實鏡片照片。
