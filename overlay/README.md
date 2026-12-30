# 隨行透明綠字

讓已經在用 [隨行 beta.7](https://github.com/walkpod1007/suixing/pull/6) 的人直接在 Android 把鏡片 MP4 做成可疊入實景的綠字透明影片。這個小工具的套件是 `com.dog3c.lensalpha`，可以和原本的隨行並存。它不會更改眼鏡配對、連線或對話。

## 在手機試一次

1. 在隨行的「我的影片」選「黑底綠字」，按「製作 10 秒示範影片」。也可以使用已錄好的黑底綠字或白字綠幕 MP4。想保留較接近原本字重的線條，建議黑底綠字。
2. 找到剛才的影片。還沒有「分享影片」時，先按「存到手機相簿」。從「分享影片」選「隨行透明綠字」。也可以直接打開工具，按「選擇 MP4」挑一支手機裡的原檔。
3. 按「轉成透明綠字」。處理時請保持工具開啟。取消只會捨棄這次的轉檔。完成後可以播放、拖動時間軸、切換格紋或深淺底色檢查字緣。
4. 選「存到手機相簿」寫入 `Movies/隨行`，或「另存檔案」自行選位置。存入相簿後可按「分享透明影片」。離開前先儲存想保留的結果。
5. 在支援 QuickTime PNG 與透明通道的剪輯軟體，把 MOV 放在實景影片上層。格紋僅供預覽。若相簿顯示黑底或無法播放，可在工具內先預覽，或把原始 MOV 複製到電腦檢查。傳訊軟體轉成一般 MP4 可能丟失透明度。

**格式與限制**　輸入為隨行原始無聲 H.264 MP4，1088 × 448，最長約 20 分鐘、240 MB。輸出為 1080 × 440、無聲、可變畫面時長的 PNG RGBA MOV，最多 3,600 個畫面。輸入經過有損壓縮，特別細的筆畫或很小的變動可能有差異。錄影重建手機送出的文字和箭頭，沒有拍攝眼前的景物。若要在電腦轉換，另有[單檔網頁](../web/transparent.html)。

**隱私**　Android 10 以上。Manifest 沒有要求權限，只使用 Android 分享或系統選擇器交給它的單一影片。按下轉檔才開啟內容。程式不使用網路、麥克風、無障礙服務或整個相簿的讀取權。暫存檔放在專屬快取，換片或關閉後清除，異常退出時會在下次啟動清理。相簿與自行指定的儲存服務仍可能依系統設定同步。錄製及分享他人文字前請先取得同意。

## 建置

在 Windows 上使用 PowerShell 7、本機 JDK、Android SDK Build Tools 35 與 API 35 的 android.jar。以下從儲存庫根目錄執行。第一次自行建立此工具的更新簽章時才使用 `-CreateNewIdentity`，它會要求全新的私有目錄。其後沿用同一個目錄並省略該參數。輸出選新的空目錄。請保留自己的簽署材料，放在儲存庫之外且不要上傳。

```powershell
$bt = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
$platform = Join-Path $env:ANDROID_HOME 'platforms/android-35/android.jar'
$privateDir = Join-Path $env:LOCALAPPDATA 'Suixing/LensAlphaSigning'
$out = Join-Path $env:TEMP ('alpha-out-' + [guid]::NewGuid().ToString('N'))
./overlay/build.ps1 -Jdk $env:JAVA_HOME -BuildTools $bt -PlatformJar $platform -SigningDir $privateDir -OutputDir $out -CreateNewIdentity
```

建置會重用主程式的 `AlphaMovie.java`、眼鏡圖示和授權檔。APK 獨立簽署，輸出前驗證套件名稱、簽名、對齊及權限清單。這個簽章只供透明綠字小工具更新，不能用來更新主程式。

## 用無私人資料的示範驗證

準備空白、沒有帳號的 Android 15 AOSP 模擬器，1080 × 2400、英文系統、螢幕已解鎖。預先安裝隨行 1.1.0-beta.7（44）與此工具 1.0.0，保持預設字級和顯示比例。先在模擬器確認兩個 App 皆能啟動。下列測試只接受模擬器，會停止這兩個測試用 App，再重新開啟。它會在模擬器相簿保留兩組虛構問答與箭頭樣片，不啟動收音或行程。

```powershell
$adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
$samples = Join-Path $env:TEMP ('alpha-check-' + [guid]::NewGuid().ToString('N'))
./overlay/tests/share.ps1 -Adb $adb -Serial emulator-5554 -OutDir $samples
python ./overlay/tests/check.py $samples
```

把範例序號換成測試模擬器。Python 需要 PyAV 和 NumPy。測試涵蓋兩種示範、Android 分享選單、手動開始、相簿輸出、像素顏色、柔邊、透明度與停留時間。如有用相同兩支 MP4 在網頁版匯出的 MOV，可附加 `--black-reference <檔案>` 與 `--green-reference <檔案>` 比對。另請手動試選檔、另存、取消、超過限制和非隨行影片。
