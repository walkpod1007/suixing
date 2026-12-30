<#
.SYNOPSIS
  Non-destructive real-phone ADB readiness check, optional local build/install,
  and 4-hour privacy-safe endurance & field telemetry monitor for Suixing (com.dog3c.field).

.DESCRIPTION
  Never installs synthetic demo packages (com.dog3c.fielddemo), never injects taps or fake audio,
  and never logs user speech, replies, locations, Workshop IDs, or bearer tokens.
  Tolerates temporary USB unplugging so you can walk outdoors wearing RayNeo iO to test
  WalkFix GPS accuracy and NativeSpeech continuation, then plug back in to capture counters.

.EXAMPLE
  pwsh ./tools/phone-soak.ps1 -AuditOnly
  pwsh ./tools/phone-soak.ps1 -RunTests -Build -Install -DurationMinutes 240
#>
[CmdletBinding()]
param(
  [string]$Serial = '',
  [string]$Adb = '',
  [string]$Jdk = '',
  [string]$Sdk = '',
  [string]$BuildTools = '',
  [string]$PlatformJar = '',
  [string]$Ndk = '',
  [string]$Python = '',
  [string]$SigningDir = (Join-Path $env:LOCALAPPDATA 'Suixing\my-signing'),
  [string]$OutDir = '',
  [ValidateRange(1, 1440)][int]$DurationMinutes = 240,
  [ValidateRange(5, 300)][int]$IntervalSeconds = 15,
  [switch]$RunTests,
  [switch]$Build,
  [switch]$Install,
  [switch]$AuditOnly,
  [switch]$AllowEmulator,
  [switch]$NoReconnectWait
)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Package = 'com.dog3c.field'

function Resolve-FirstExisting([string[]]$Candidates) {
  foreach ($c in $Candidates) {
    if ($c -and (Test-Path -LiteralPath $c)) { return [IO.Path]::GetFullPath($c) }
  }
  return ''
}

function Resolve-SdkRoot {
  if ($Sdk -and (Test-Path -LiteralPath $Sdk)) { return [IO.Path]::GetFullPath($Sdk) }
  return Resolve-FirstExisting @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
  )
}

function Resolve-AdbPath([string]$SdkRoot) {
  if ($Adb -and (Test-Path -LiteralPath $Adb)) { return [IO.Path]::GetFullPath($Adb) }
  $cmd = Get-Command adb.exe, adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($cmd) { return $cmd.Source }
  if ($SdkRoot) {
    $candidate = Join-Path $SdkRoot 'platform-tools\adb.exe'
    if (Test-Path -LiteralPath $candidate) { return $candidate }
  }
  throw '找不到 adb.exe。請安裝 Android SDK Platform-Tools 或傳入 -Adb 路徑。'
}

function Resolve-JdkRoot {
  if ($Jdk -and (Test-Path -LiteralPath (Join-Path $Jdk 'bin\javac.exe'))) { return [IO.Path]::GetFullPath($Jdk) }
  $candidates = @($env:JAVA_HOME, 'C:\Program Files\Android\Android Studio\jbr')
  foreach ($dir in @('C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Java', 'C:\Program Files\Microsoft')) {
    if (Test-Path -LiteralPath $dir) {
      $found = Get-ChildItem -LiteralPath $dir -Directory -Filter 'jdk*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
      if ($found) { $candidates += $found.FullName }
    }
  }
  $javacCmd = Get-Command javac.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($javacCmd) { $candidates += (Split-Path -Parent (Split-Path -Parent $javacCmd.Source)) }
  foreach ($c in $candidates) {
    if ($c -and (Test-Path -LiteralPath (Join-Path $c 'bin\javac.exe'))) { return [IO.Path]::GetFullPath($c) }
  }
  throw '找不到 JDK (javac.exe)。請設定 JAVA_HOME 或傳入 -Jdk。'
}

function Resolve-PythonPath {
  if ($Python -and (Test-Path -LiteralPath $Python)) { return $Python }
  $py = Get-Command python.exe, python -CommandType Application -ErrorAction SilentlyContinue |
    Where-Object { $_.Source -notmatch 'WindowsApps\\python' } | Select-Object -First 1
  if (!$py) { $py = Get-Command python.exe, python -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1 }
  if ($py) { return $py.Source }
  throw '找不到 Python 3。請確認 python 在 PATH 中或傳入 -Python。'
}

$SdkRoot = Resolve-SdkRoot
$PythonBin = Resolve-PythonPath

if ($RunTests) {
  $JdkRoot = Resolve-JdkRoot
  $UnitTmp = Join-Path $env:TEMP 'Suixing\unit'
  Write-Host '==> [1/4] 執行手機端與鏡片離線測試套件...' -ForegroundColor Cyan
  & (Join-Path $Root 'tests\run-phone.ps1') -Jdk $JdkRoot -Tmp $UnitTmp
  $nodeCmd = Get-Command node.exe, node -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($nodeCmd) {
    Push-Location $Root
    try {
      & $nodeCmd.Source 'tools/build-kit.mjs'
      if ($LASTEXITCODE -ne 0) { throw 'build-kit.mjs 失敗' }
    } finally { Pop-Location }
    foreach ($script in @(
      @('tests/talk-lens.mjs', '--field'),
      @('tests/talk-lens.mjs'),
      @('tests/lens.mjs'),
      @('tests/caption.mjs'),
      @('tests/practice.mjs'),
      @('tests/wire-interop.mjs', $JdkRoot, $UnitTmp),
      @('tests/lens-continuity.mjs', '--field', 'tests/emulator/release-36.csv', '720')
    )) {
      Push-Location $Root
      try {
        & $nodeCmd.Source @script
        if ($LASTEXITCODE -ne 0) { throw "Node 測試失敗: $($script -join ' ')" }
      } finally { Pop-Location }
    }
  } else {
    Write-Warning '未找到 node，略過 SpareScript 離線模擬測試。'
  }
  Push-Location $Root
  try {
    & $PythonBin 'tests/optics.py'
    if ($LASTEXITCODE -ne 0) { throw 'optics.py 測試失敗' }
    & $PythonBin 'tests/soak-report-test.py'
    if ($LASTEXITCODE -ne 0) { throw 'soak-report-test.py 測試失敗' }
  } finally { Pop-Location }
  Write-Host 'PASS 所有本機單元、通訊、光學與觀測報表測試通過。' -ForegroundColor Green
}

if ($Build) {
  $JdkRoot = Resolve-JdkRoot
  if (!$SdkRoot) { throw '找不到 Android SDK。請設定 ANDROID_HOME 或傳入 -Sdk。' }
  if (!$BuildTools) {
    $bt = Get-ChildItem -LiteralPath (Join-Path $SdkRoot 'build-tools') -Directory -ErrorAction SilentlyContinue |
      Sort-Object Name -Descending | Select-Object -First 1
    if (!$bt) { throw '在 Android SDK 下找不到 build-tools。' }
    $BuildTools = $bt.FullName
  }
  if (!$PlatformJar) {
    $p35 = Join-Path $SdkRoot 'platforms\android-35\android.jar'
    if (Test-Path -LiteralPath $p35) { $PlatformJar = $p35 }
    else {
      $plat = Get-ChildItem -LiteralPath (Join-Path $SdkRoot 'platforms') -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
      if ($plat) { $PlatformJar = Join-Path $plat.FullName 'android.jar' }
    }
  }
  if (!$Ndk) {
    if ($env:ANDROID_NDK_HOME -and (Test-Path -LiteralPath $env:ANDROID_NDK_HOME)) { $Ndk = $env:ANDROID_NDK_HOME }
    elseif (Test-Path -LiteralPath (Join-Path $SdkRoot 'ndk')) {
      $ndkDir = Get-ChildItem -LiteralPath (Join-Path $SdkRoot 'ndk') -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
      if ($ndkDir) { $Ndk = $ndkDir.FullName }
    }
  }
  if (!$Ndk -or !(Test-Path -LiteralPath $Ndk)) { throw '找不到 Android NDK。請設定 ANDROID_NDK_HOME 或傳入 -Ndk。' }
  $NodeCmd = Get-Command node.exe, node -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($NodeCmd) {
    Push-Location $Root
    try { & $NodeCmd.Source 'tools/build-kit.mjs' } finally { Pop-Location }
  }
  Write-Host '==> [2/4] 編譯並簽章 RayNeo-Field.apk...' -ForegroundColor Cyan
  $BuildTmp = Join-Path $env:TEMP 'Suixing\build'
  & (Join-Path $Root 'android\build.ps1') -Jdk $JdkRoot -BuildTools $BuildTools -PlatformJar $PlatformJar -Ndk $Ndk -Python $PythonBin -SigningDir $SigningDir -TempRoot $BuildTmp
  Push-Location $Root
  try {
    & $PythonBin 'tools/package-release.py'
    if ($LASTEXITCODE -ne 0) { throw 'package-release.py 封裝失敗' }
  } finally { Pop-Location }
}

$AdbBin = Resolve-AdbPath $SdkRoot

function Get-ConnectedDevices {
  $lines = & $AdbBin devices
  $list = @()
  foreach ($line in $lines) {
    if ($line -match '^(\S+)\s+(device|unauthorized|offline)\b') {
      $id = $Matches[1]
      $st = $Matches[2]
      if (!$AllowEmulator -and $id -match '^emulator-\d+$') { continue }
      $list += [PSCustomObject]@{ Serial = $id; State = $st }
    }
  }
  return $list
}

$devices = @(Get-ConnectedDevices)
if ($Serial) {
  $chosen = $devices | Where-Object { $_.Serial -eq $Serial } | Select-Object -First 1
  if (!$chosen) { throw "找不到指定的 ADB 裝置序號: $Serial" }
} else {
  $ready = @($devices | Where-Object { $_.State -eq 'device' })
  if ($ready.Count -eq 1) {
    $chosen = $ready[0]
    $Serial = $chosen.Serial
  } elseif ($ready.Count -gt 1) {
    throw ("偵測到多支手機 (" + (($ready | ForEach-Object { $_.Serial }) -join ', ') + ")，請以 -Serial 指定。")
  } elseif ($devices.Count -gt 0) {
    throw ("偵測到手機 $($devices[0].Serial) 狀態為 $($devices[0].State)，請先在手機螢幕點選「允許 USB 偵錯」。")
  } else {
    throw '目前未偵測到已開啟 ADB 的實體手機。請確認 USB 傳輸線與「USB 偵錯」已開啟。'
  }
}
if ($chosen.State -ne 'device') {
  throw "裝置 $Serial 目前狀態為 $($chosen.State)，請先在手機確認授權 USB 偵錯。"
}

function Invoke-Phone([string[]]$ArgsList) {
  $out = & $AdbBin -s $Serial @ArgsList 2>&1
  if ($LASTEXITCODE -ne 0) { return $null }
  return ($out -join "`n")
}

if (!$AllowEmulator) {
  $qemu = (Invoke-Phone @('shell', 'getprop', 'ro.kernel.qemu')).Trim()
  if ($qemu -eq '1') { throw '此腳本預設針對實體手機；若要在模擬器執行請加上 -AllowEmulator。' }
}

if ($Install) {
  Write-Host '==> [3/4] 核對校驗碼並安裝 APK 至手機...' -ForegroundColor Cyan
  $apk = Join-Path $Root 'release\RayNeo-Field.apk'
  $sums = Join-Path $Root 'release\SHA256SUMS'
  if (!(Test-Path -LiteralPath $apk)) { throw "找不到 $apk，請先加上 -Build 編譯或放入發行版 APK。" }
  $hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
  if (Test-Path -LiteralPath $sums) {
    $expected = ((Get-Content -LiteralPath $sums -Raw).Trim() -split '\s+')[0]
    if ($expected -and $expected -ne $hash) { throw 'release/RayNeo-Field.apk 與 SHA256SUMS 不符，已中止安裝。' }
  }
  $installOut = (& $AdbBin -s $Serial install -r $apk 2>&1) -join "`n"
  if ($LASTEXITCODE -ne 0 -or $installOut -notmatch 'Success') {
    if ($installOut -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
      throw '手機上既有隨行 APK 的簽章與本次本機簽章不同。為保護你手機內的七天對話與連線設定，腳本不會自動解除安裝；請先備份紀錄並在手機手動移除舊版後再執行 -Install。'
    }
    throw "ADB 安裝失敗: $installOut"
  }
  $remotePath = ((Invoke-Phone @('shell', 'pm', 'path', $Package)) -split "`n" | Select-Object -First 1).Replace('package:', '').Trim()
  if ($remotePath) {
    $remoteSha = ((Invoke-Phone @('shell', 'sha256sum', $remotePath)).Trim() -split '\s+')[0]
    if ($remoteSha -ne $hash) { throw '手機端已安裝 APK 的 SHA-256 與本機不一致。' }
  }
  Write-Host "PASS 已成功安裝並驗證 SHA-256 ($($hash.Substring(0,12))...)。" -ForegroundColor Green
}

function ConvertTo-SafeToken([string]$Value, [string]$Fallback = 'none') {
  if ([string]::IsNullOrWhiteSpace($Value)) { return $Fallback }
  $clean = ($Value.Trim() -replace '[^A-Za-z0-9_-]', '_')
  if ($clean.Length -gt 32) { $clean = $clean.Substring(0, 32) }
  if ([string]::IsNullOrWhiteSpace($clean)) { return $Fallback }
  return $clean
}

function Get-MatchValue([string]$Text, [string]$Pattern, [string]$Default = '0') {
  if (!$Text) { return $Default }
  $m = [regex]::Match($Text, $Pattern)
  if ($m.Success) { return $m.Groups[1].Value }
  return $Default
}

function ConvertTo-Flag([string]$Val) {
  if ($Val -eq 'true' -or $Val -eq '1') { return '1' }
  return '0'
}

Write-Host '==> 實機 ADB 連線與隨行環境健檢...' -ForegroundColor Cyan
$model = (Invoke-Phone @('shell', 'getprop', 'ro.product.model')).Trim()
$sdkVer = (Invoke-Phone @('shell', 'getprop', 'ro.build.version.sdk')).Trim()
$relVer = (Invoke-Phone @('shell', 'getprop', 'ro.build.version.release')).Trim()
$abi = (Invoke-Phone @('shell', 'getprop', 'ro.product.cpu.abi')).Trim()
$pkgs = Invoke-Phone @('shell', 'pm', 'list', 'packages')
$hasSuixing = $pkgs -match "(?m)^package:$([regex]::Escape($Package))\s*$"
$hasSpare = $pkgs -match '(?m)^package:cool\.spare\.glass\s*$'
$hasGemini = $pkgs -match '(?m)^package:com\.google\.android\.apps\.bard\s*$'
$hasMaps = $pkgs -match '(?m)^package:com\.google\.android\.apps\.maps\s*$'

$verName = '未安裝'
$verCode = '0'
$grantedPerms = @()
if ($hasSuixing) {
  $pkgDump = Invoke-Phone @('shell', 'dumpsys', 'package', $Package)
  $verName = Get-MatchValue $pkgDump 'versionName=([^\s]+)' 'unknown'
  $verCode = Get-MatchValue $pkgDump 'versionCode=(\d+)' '0'
  foreach ($perm in @('BLUETOOTH_CONNECT', 'POST_NOTIFICATIONS', 'ACCESS_FINE_LOCATION', 'RECORD_AUDIO')) {
    if ($pkgDump -match "android\.permission\.$perm`: granted=true") { $grantedPerms += $perm }
  }
}
$accServices = (Invoke-Phone @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services')).Trim()
$lensEnabled = $accServices -match "$([regex]::Escape($Package))/.*LensAccess"
$svcDump = if ($hasSuixing) { Invoke-Phone @('shell', 'dumpsys', 'activity', 'service', "$Package/.LinkService") } else { '' }
$linkLive = (Get-MatchValue $svcDump 'Field link [^\n]*\blive=(true|false)' 'false') -eq 'true'
$linkRun = (Get-MatchValue $svcDump 'Field link [^\n]*\brunning=(true|false)' 'false') -eq 'true'

Write-Host ("  裝置型號     : {0} (Android {1} / API {2} / {3})" -f $model, $relVer, $sdkVer, $abi)
Write-Host ("  隨行版本     : {0} ({1})" -f $verName, $verCode)
Write-Host ("  必要夥伴 App : Spare={0} · Gemini={1} · GoogleMaps={2}" -f $hasSpare, $hasGemini, $hasMaps)
Write-Host ("  Gemini 無障礙: {0}" -f ($(if ($lensEnabled) { '已啟用 (LensAccess)' } else { '未啟用' })))
Write-Host ("  已授權權限   : {0}" -f ($(if ($grantedPerms.Count) { $grantedPerms -join ', ' } else { '尚未授權執行期權限' })))
Write-Host ("  眼鏡連線服務 : running={0} · live={1}" -f $linkRun, $linkLive)

if (!$hasSuixing) {
  throw '手機尚未安裝 com.dog3c.field。可加上 -Build -Install 編譯並安裝目前分支。'
}
if ($AuditOnly) {
  Write-Host '健檢完成 (-AuditOnly)。' -ForegroundColor Green
  return
}

if (!$OutDir) {
  $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
  $OutDir = Join-Path $env:LOCALAPPDATA "Suixing\soak-$stamp"
}
[void][IO.Directory]::CreateDirectory([IO.Path]::GetFullPath($OutDir))
$CsvPath = Join-Path $OutDir 'phone-soak.csv'
$JsonPath = Join-Path $OutDir 'summary.json'
$MdPath = Join-Path $OutDir 'verdict.md'

$Columns = @(
  'sample','elapsedSec','connected','pid','pssKb','batteryPct','tempTenthC',
  'unlocked','linkRunning','linkLive','turns','modelOk','androidReq','failed',
  'sentEvents','geminiEnabled','geminiPhase','geminiResult','submitted','returned',
  'continued','saved','rollovers','storageError','firstTextMs','totalMs',
  'phrasePending','phraseHeld','phraseJoined','phraseExpired','phraseCancelled','pauseSec','dailyNamed','dailyRestored',
  'walkState','walkStatus','walkApiCalls','walkGps','fixSources','fixFused',
  'fixReceived','fixDiscarded','fixMeters','interpActive','interpTranslated',
  'subEnabled','subLinked','subPackets','subInvalid','wakeActive','wakeTriggers',
  'filmActive','filmUpdates','crashCount'
)
$Utf8NoBom = [Text.UTF8Encoding]::new($false)
[IO.File]::WriteAllText($CsvPath, ($Columns -join ',') + "`n", $Utf8NoBom)

$TargetSeconds = $DurationMinutes * 60
$Watch = [Diagnostics.Stopwatch]::StartNew()
$SampleIndex = 0
$NextCheckpointSec = 900

Write-Host ("==> [4/4] 開始實機持續觀測（目標 {0} 分鐘 / {1:N1} 小時，每 {2} 秒取樣）" -f $DurationMinutes, ($DurationMinutes / 60.0), $IntervalSeconds) -ForegroundColor Cyan
Write-Host ("    輸出目錄（工作樹外，不含私人對話或座標）: {0}" -f $OutDir)
Write-Host '    提示：若需拔線至戶外實戴測試步行定位與收音，腳本會自動等候重連並累計時數；按 Ctrl+C 可隨時結束並輸出報告。'

try {
  while ($true) {
    $SampleIndex++
    $ElapsedSec = [int][Math]::Floor($Watch.Elapsed.TotalSeconds)
    $online = (@(Get-ConnectedDevices | Where-Object { $_.Serial -eq $Serial -and $_.State -eq 'device' }).Count -gt 0)

    if (!$online) {
      if ($NoReconnectWait) {
        Write-Warning "USB 連線已中斷 (-NoReconnectWait)，結束取樣。"
        break
      }
      $offlineVals = @(
        $SampleIndex, $ElapsedSec, 0, 0, 0, -1, -1,
        0, 0, 0, 0, 0, 0, 0,
        0, 0, 'offline', 'offline', 0, 0,
        0, 0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 6, 0, 0,
        'OFFLINE', 'offline', 0, 0, 0, 0,
        0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 0,
        0, 0, 0
      )
      [IO.File]::AppendAllText($CsvPath, (($offlineVals | ForEach-Object { "$_" }) -join ',') + "`n", $Utf8NoBom)
      Write-Host ("[{0,5}s / {1}%] USB 暫時離線（戶外實戴中），等候重新接回..." -f $ElapsedSec, [Math]::Min(100, [int]($ElapsedSec * 100 / $TargetSeconds))) -ForegroundColor Yellow
    } else {
      $pidRaw = (Invoke-Phone @('shell', 'pidof', $Package))
      $appPid = if ($pidRaw -and $pidRaw.Trim() -match '^(\d+)') { $Matches[1] } else { '0' }
      $pssKb = '0'
      if ($appPid -ne '0') {
        $memOut = Invoke-Phone @('shell', 'dumpsys', 'meminfo', $Package)
        $pssKb = Get-MatchValue $memOut 'TOTAL(?:\s+PSS)?:\s+(\d+)' '0'
      }
      $batOut = Invoke-Phone @('shell', 'dumpsys', 'battery')
      $batPct = Get-MatchValue $batOut '(?m)^\s*level:\s*(\d+)' '-1'
      $batTemp = Get-MatchValue $batOut '(?m)^\s*temperature:\s*(\d+)' '-1'
      $winOut = Invoke-Phone @('shell', 'dumpsys', 'window', 'policy')
      $isUnlocked = if ($winOut -match 'mInputRestricted=false' -and $winOut -notmatch 'showing=true') { '1' } else { '0' }

      $dump = Invoke-Phone @('shell', 'dumpsys', 'activity', 'service', "$Package/.LinkService")
      $crashOut = Invoke-Phone @('shell', 'logcat', '-d', '-b', 'crash')
      $crashes = if ($crashOut) { ([regex]::Matches($crashOut, "Process:\s+$([regex]::Escape($Package))\b")).Count } else { 0 }

      $rowVals = @(
        $SampleIndex,
        $ElapsedSec,
        1,
        $appPid,
        $pssKb,
        $batPct,
        $batTemp,
        $isUnlocked,
        (ConvertTo-Flag (Get-MatchValue $dump 'Field link [^\n]*\brunning=(true|false)' 'false')),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field link [^\n]*\blive=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field usage [^\n]*\bturns=(\d+)' '0'),
        (Get-MatchValue $dump 'Field usage [^\n]*\bmodelOK=(\d+)' '0'),
        (Get-MatchValue $dump 'Field usage [^\n]*\bandroid=(\d+)' '0'),
        (Get-MatchValue $dump 'Field usage [^\n]*\bfailed=(\d+)' '0'),
        (Get-MatchValue $dump 'Field usage [^\n]*\bdeliveredToSpare=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field gemini [^\n]*\benabled=(true|false)' 'false')),
        (ConvertTo-SafeToken (Get-MatchValue $dump 'Field gemini [^\n]*\bphase=([^\s]+)' 'idle') 'idle'),
        (ConvertTo-SafeToken (Get-MatchValue $dump 'Field gemini [^\n]*\bresult=([^\s]+)' 'none') 'none'),
        (Get-MatchValue $dump 'Field gemini [^\n]*\bsubmitted=(\d+)' '0'),
        (Get-MatchValue $dump 'Field gemini [^\n]*\breturned=(\d+)' '0'),
        (Get-MatchValue $dump 'Field gemini [^\n]*\bcontinued=(\d+)' '0'),
        (Get-MatchValue $dump 'Field gemini [^\n]*\bsaved=(\d+)' '0'),
        (Get-MatchValue $dump 'Field gemini [^\n]*\brollovers=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field gemini [^\n]*\bstorageError=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field native [^\n]*\bfirstTextMs=(\d+)' '0'),
        (Get-MatchValue $dump 'Field native [^\n]*\btotalMs=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field phrases [^\n]*\bpending=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field phrases [^\n]*\bheld=(\d+)' '0'),
        (Get-MatchValue $dump 'Field phrases [^\n]*\bjoined=(\d+)' '0'),
        (Get-MatchValue $dump 'Field phrases [^\n]*\bexpired=(\d+)' '0'),
        (Get-MatchValue $dump 'Field phrases [^\n]*\bcancelled=(\d+)' '0'),
        (Get-MatchValue $dump 'Field phrases [^\n]*\bpauseSec=(\d+)' '6'),
        (Get-MatchValue $dump 'Field daily [^\n]*\bnamed=(\d+)' '0'),
        (Get-MatchValue $dump 'Field daily [^\n]*\brestored=(\d+)' '0'),
        (ConvertTo-SafeToken (Get-MatchValue $dump 'Field walk [^\n]*\bstate=([^\s]+)' 'IDLE') 'IDLE'),
        (ConvertTo-SafeToken (Get-MatchValue $dump 'Field walk [^\n]*\bstatus=([^\s]+)' 'idle') 'idle'),
        (Get-MatchValue $dump 'Field walk [^\n]*\bapiCalls=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field walk [^\n]*\bgps=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field fixes [^\n]*\bsources=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field fixes [^\n]*\bfused=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field fixes [^\n]*\breceived=(\d+)' '0'),
        (Get-MatchValue $dump 'Field fixes [^\n]*\bdiscarded=(\d+)' '0'),
        (Get-MatchValue $dump 'Field fixes [^\n]*\bmeters=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field interpreter [^\n]*\bactive=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field interpreter [^\n]*\btranslated=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field subtitles [^\n]*\benabled=(true|false)' 'false')),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field subtitles [^\n]*\blinked=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field subtitles [^\n]*\bpackets=(\d+)' '0'),
        (Get-MatchValue $dump 'Field subtitles [^\n]*\binvalid=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field keyword [^\n]*\bactive=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field keyword [^\n]*\btriggers=(\d+)' '0'),
        (ConvertTo-Flag (Get-MatchValue $dump 'Field replay [^\n]*\bactive=(true|false)' 'false')),
        (Get-MatchValue $dump 'Field replay [^\n]*\bupdates=(\d+)' '0'),
        $crashes
      )
      [IO.File]::AppendAllText($CsvPath, (($rowVals | ForEach-Object { "$_" }) -join ',') + "`n", $Utf8NoBom)

      if ($SampleIndex -eq 1 -or ($ElapsedSec -ge $NextCheckpointSec)) {
        while ($ElapsedSec -ge $NextCheckpointSec) { $NextCheckpointSec += 900 }
        $pct = [Math]::Min(100, [int]($ElapsedSec * 100 / $TargetSeconds))
        Write-Host ("[{0,5}s / {1,3}%] PSS={2}KiB · 電量={3}% · live={4} · 分段(暫存{5}/合併{6}) · 定位({7}, 誤差{8}m) · Gemini(送{9}/續{10})" -f `
          $ElapsedSec, $pct, $pssKb, $batPct, $rowVals[9], $rowVals[27], $rowVals[28], $rowVals[34], $rowVals[42], $rowVals[18], $rowVals[20])
      }
    }

    if ($ElapsedSec -ge $TargetSeconds) { break }
    $remainMs = [Math]::Max(250, ($TargetSeconds * 1000) - [int]$Watch.ElapsedMilliseconds)
    Start-Sleep -Milliseconds ([Math]::Min($IntervalSeconds * 1000, $remainMs))
  }
} finally {
  if (Test-Path -LiteralPath $CsvPath) {
    $lineCount = (Get-Content -LiteralPath $CsvPath).Count
    if ($lineCount -gt 1) {
      Write-Host "`n==> 產生實機續航與指標摘要報告..." -ForegroundColor Cyan
      & $PythonBin (Join-Path $Root 'tools\soak-report.py') $CsvPath --json $JsonPath --markdown $MdPath
      Write-Host ("報告已寫入:`n  Markdown: {0}`n  JSON    : {1}`n  CSV     : {2}" -f $MdPath, $JsonPath, $CsvPath) -ForegroundColor Green
    }
  }
}
