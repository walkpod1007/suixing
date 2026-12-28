# 隨行開發交接

目前這支分支是 **1.1.0-beta.3（40）**。它接續 [PR #4](https://github.com/walkpod1007/suixing/pull/4) 的 `1f38b54`。公開下載版仍以 [Releases](https://github.com/walkpod1007/suixing/releases) 為準。測試手機先前使用的 beta.2（39）配全螢幕 field #8，這批修正只需更新 Android 端。

[PR #1 換日](https://github.com/walkpod1007/suixing/pull/1) 和 [PR #2 綠幕](https://github.com/walkpod1007/suixing/pull/2) 都已包含在 [PR #3 聲控](https://github.com/walkpod1007/suixing/pull/3) 的歷史，#4 接續 #3。從 `fix/conversation-recovery` 的最新提交另開工作分支即可，無需重複挑選先前提交。若已合併，先比對主線的版本與歷史。

## 從哪裡接手

- [首頁語音](android/src/NativeSpeech.java) 會收到 Spare 切好的文字，辨識「先聽我說」「說完了」，同一段一般提問才可合併。現在也處理喚醒詞和口令被聽成同一句的情況。只有自動接話會消除完整重說的未完開頭。
- [全螢幕](glasses/field/main.ss) 自己管理聽寫、表冠與頁面。18 px 五行、句中約 6 秒、答完約 25 秒。小框和全螢幕的訊息都經 [AgentServer](android/src/AgentServer.java) 送到 [LinkService](android/src/LinkService.java)。
- [Gemini](android/src/Gemini.java) 用手機原生 App。由 [LensAccess](android/src/LensAccess.java) 比對本輪文字，連續確認同一視窗、對話、草稿與傳送按鈕至少 320 毫秒，點擊前重讀前景，再用 [DayBook](android/src/DayBook.java) 接回當天那串。晚到的文字要等生成結束。只有確認完成且無正文的圖卡才給本機提示。
- [TalkStore](android/src/TalkStore.java) 保存最近七天的加密問答。約 20 萬 token 為 [本機估算](android/src/Talk.java)。`/new` 帶交接摘錄，`/fresh` 開空白對話。未完成的問題、圖卡提示及翻譯命令不當成已完成問答。
- [步行](android/src/WalkFix.java) 的轉彎距離與定位誤差是兩個數值。粗定位僅可預覽，誤差在 25 公尺內且符合路線才可指引。定位和路線只在主動確認後取得。

## 無手機時先跑這一條

在專案根目錄使用 Node.js 24，無需安裝 npm 套件。

```sh
node tools/check-handoff.mjs
```

涵蓋 field、舊 talk、導航和字幕。會檢查全螢幕的 480 組語句停頓，並各自重播 [beta.3](tests/emulator/beta-40.csv) 和 [舊版](tests/emulator/release-36.csv) 的 720 輪合成測試計時。兩份資料各自開始一次對話。另有 JDK 21 時，可設定 `JAVA_HOME`，把 [phone-suite.json](tests/phone-suite.json) 指定的 org.json JAR 放在工作樹外，再加上 `--phone` 與該檔路徑。執行前會核對 SHA-256。這個模式會在本機回環位址測試通訊與語句辨識，不會呼叫雲端模型。

Android 另見 [開發與驗證](docs/development.md)。先在無帳號的測試 AVD 跑 `-RecoveryOnly`、`-VoiceOnly` 和 `-NavigationOnly`，每次選一組。若要在同一對話接連測 24 次切換，請用 `-RecoveryOnly -RecoveryRepeats 6`。恢復測試也涵蓋九天的合成資料、七天到期與換串。完整回歸可加 `-SlowCard`。測試包使用假的 Gemini、位置及音訊來源，只適用測試模擬器。

## 這次測過什麼

可先看 [beta.3 模擬驗收紀錄](docs/qa-beta3.md)。Android 程式碼以 `0bb7380` 為準。這次只補上測試與文件，尚未在實際 Pixel 和 RayNeo 上驗收 beta.3。

## 下一個最有用的驗收

1. 在模擬器重現切換對話。填完問題、尚未按傳送時，立即換串、延遲 255 毫秒換串或退到背景，送出次數都應保持不變。傳送成功才換 App，回來後只接受匹配的上一句，不得補送。前景核對與點擊是兩次 Android 操作，仍需在實機驗證切換動畫和操作時機。
2. 先回圖卡、6 秒後文字才出現時，確認鏡片收到文字且不會搶先續聽。只回圖卡時確認只出現提示，按鈕名稱和提示都不混入問答。
3. 實機另驗證首頁小框是否漏掉開頭、非安靜環境的誤判、Pixel 回收 Gemini 後能否找到原串，以及實際步行時何時收起或恢復箭頭。模擬結果無法取代這些測試。

保留預設原生 Gemini、故障不切付費 API、個人授權及 [隱私範圍](docs/privacy.md)。測試請用虛構問答與路線，分享版本、入口、耗時和計數即可。公開報告、程式和 APK 都不含私人專案 ID、金鑰、錄音、位置或真實對話。
