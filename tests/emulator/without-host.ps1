# Installation and controls on a fresh, explicitly named test emulator ONLY.
# The signed APK never gets camera, contacts, microphone, notification or location access.
[CmdletBinding()]
param(
 [Parameter(Mandatory)][string]$Adb,
 [Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
 [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_.-]+$')][string]$TestAvd,
 [switch]$ResumeSameBuild
)
$ErrorActionPreference='Stop'
$package='com.dog3c.field'
function Invoke-AvdCommand([string[]]$Arguments) {
  & $Adb -s $Serial @Arguments
  if($LASTEXITCODE){throw 'AVD command failed'}
}
function Assert-Release([bool]$Check,[string]$Label){
  if(!$Check){throw "Failed $Label"}
  Write-Host "PASS $Label"
}
Assert-Release (((Invoke-AvdCommand @('emu','avd','name'))|Select-Object -First 1).Trim() -ceq $TestAvd) 'dedicated AVD name'
Assert-Release ((Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -eq '1') 'Android emulator'
Assert-Release ((Invoke-AvdCommand @('shell','getprop','ro.hardware')).Trim() -eq 'ranchu') 'ranchu hardware'
Assert-Release ((Invoke-AvdCommand @('shell','getprop','ro.product.cpu.abi')).Trim() -eq 'x86_64') 'x86 test device'
$apps=Invoke-AvdCommand @('shell','pm','list','packages')
$present=$apps -contains "package:$package"
Assert-Release (!$present -or $ResumeSameBuild) 'fresh AVD or explicitly resumed test'
Assert-Release ($apps -notcontains 'package:cool.spare.glass' -and $apps -notcontains 'package:com.rayneo.venus.pub') 'Spare and RayNeo AI are absent'
Assert-Release ((Invoke-AvdCommand @('shell','settings','get','secure','enabled_accessibility_services')).Trim() -in 'null','') 'empty test accessibility state'
$root=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$apk="$root\release\RayNeo-Field.apk"
$checksum=(Get-FileHash -LiteralPath $apk).Hash.ToLower()
Assert-Release ((Get-Content "$root\release\SHA256SUMS" -Raw).Trim() -ceq "$checksum  RayNeo-Field.apk") 'signed package digest'
. "$PSScriptRoot\ui-controls.ps1"
function Select-Entry([string]$Label){
  $list=Get-ToolTree
  $button=$list.SelectSingleNode("//node[@package='$package' and @content-desc='$Label' and @clickable='true']")
  if(!$button){throw "Missing release control $Label"}
  $bounds=[regex]::Matches($button.bounds,'\d+')
  $px=[int](([int]$bounds[0].Value+[int]$bounds[2].Value)/2)
  $py=[int](([int]$bounds[1].Value+[int]$bounds[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$px","$py")|Out-Null
  Start-Sleep -Milliseconds 620
}
function Back-ToPanel {
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')|Out-Null
  Start-Sleep -Milliseconds 540
}
function Verify-NoAccess {
  $dump=(Invoke-AvdCommand @('shell','dumpsys','package',$package)) -join ' '
  Assert-Release ($dump -notmatch '(RECORD_AUDIO|ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION|BLUETOOTH_CONNECT|POST_NOTIFICATIONS): granted=true') 'sensitive runtime permissions remain off'
  $notices=(Invoke-AvdCommand @('shell','settings','get','secure','enabled_notification_listeners')) -join ' '
  Assert-Release (!$notices.Contains("$package/")) 'no notification listener enabled for this package'
}
if(!$present){Invoke-AvdCommand @('install',$apk)}
$path=(Invoke-AvdCommand @('shell','pm','path',$package) | Select-Object -First 1).Replace('package:','').Trim()
if(!$path.StartsWith('/data/app/') -or !$path.EndsWith('/base.apk')){throw 'Unexpected package path'}
$installed=((Invoke-AvdCommand @('shell','sha256sum',$path)) -split '\s+')[0]
Assert-Release ($installed -ceq $checksum) 'exact installed bytes match the signed package'
try {
  Verify-NoAccess
  Invoke-AvdCommand @('shell','am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-n',"$package/.MainActivity")|Out-Null
  Start-Sleep -Milliseconds 1350
  $landing=(Get-ToolTree).OuterXml
  Assert-Release ($landing.Contains('設定眼鏡連線') -and $landing.Contains('Gemini · Pixel') -and !$landing.Contains('眼鏡通道已接上')) 'does not claim an eyewear connection'
  Assert-Release ($landing.Contains('放大閱讀') -and $landing.Contains('開始透明錄影') -and $landing.Contains('我的影片')) 'reader and film controls on the home screen'
  # On a 420 dpi phone the voice controls fill the remainder of the first
  # viewport. Check both tabs in their own viewport before switching editors.
  $controls=$landing
  for($i=0;$i -lt 2 -and !$controls.Contains('只投文字');$i++){
    Invoke-AvdCommand @('shell','input','swipe','712','1820','708','968','360')|Out-Null
    Start-Sleep -Milliseconds 520
    $controls=(Get-ToolTree).OuterXml
  }
  Assert-Release ($controls.Contains('只投文字') -and $controls.Contains('問 Gemini')) 'both editors are available offline'
  Press-ToolButton '只投文字'
  $sample='Snow01'+'NearTheStation'*19+'End99'
  # The text test only uses this signed package on the verified virtual device.
  $edit=(Get-ToolTree).SelectSingleNode("//node[@package='$package' and @resource-id='$package`:id/lens_composer' and @focused='true']")
  if(!$edit){throw 'Direct composer not focused'}
  Invoke-AvdCommand @('shell','input','text',$sample)|Out-Null
  Start-Sleep -Milliseconds 500
  Invoke-AvdCommand @('shell','input','swipe','660','340','660','1630','340')|Out-Null
  Start-Sleep -Milliseconds 450
  $firstPage=(Get-ToolTree).OuterXml
  Assert-Release ($firstPage.Contains('文字預覽') -and $firstPage.Contains('Snow01') -and !$firstPage.Contains('已排入投放')) 'local preview alone cannot send'
  Select-Entry '下一頁'
  $secondPage=(Get-ToolTree).OuterXml
  Assert-Release ($secondPage.Contains('上一頁') -and $secondPage -ne $firstPage) 'user can turn the page offline'
  Press-ToolButton '放大閱讀'
  $expanded=(Get-ToolTree).OuterXml
  Assert-Release ($expanded.Contains('投放內容') -and $expanded.Contains('End99')) 'full local message can be read in large type'
  Press-ToolButton '完成'
  Press-ToolButton '問 Gemini' 2
  Assert-Release (!((Get-ToolTree).OuterXml.Contains('Snow01'))) 'projection never populates the question editor'
  Invoke-AvdCommand @('shell','input','swipe','660','350','660','1690','350')|Out-Null
  Start-Sleep -Milliseconds 600
  Select-Entry '即時翻譯'
  Assert-Release ((Get-ToolTree).OuterXml.Contains('可離線試譯')) 'independent translator entry'
  Press-ToolButton '英文'
  Press-ToolButton '試譯英文例句　›' 1
  Start-Sleep -Seconds 2
  Assert-Release ((Get-ToolTree).OuterXml.Contains('最近的火車站在哪裡')) 'signed English model without the companion'
  Press-ToolButton '日文'
  Press-ToolButton '試譯日文例句　›' 1
  Start-Sleep -Seconds 2
  Assert-Release ((Get-ToolTree).OuterXml.Contains('請問東京車站在哪裡')) 'signed Japanese model without the companion'
  Back-ToPanel
  Select-Entry '持續錄音'
  Assert-Release ((Get-ToolTree).OuterXml.Contains('尚未收音')) 'recording remains off'
  Back-ToPanel
  Select-Entry '地圖導航'
  Assert-Release ((Get-ToolTree).OuterXml.Contains('開啟 Google 地圖')) 'map form opens without starting guidance'
  Back-ToPanel
  Press-ToolButton '收看通知' 3
  Assert-Release ((Get-ToolTree).OuterXml.Contains('已選 0')) 'zero preselected notification sources'
  Verify-NoAccess
}finally{
  Invoke-AvdCommand @('shell','am','force-stop',$package)
  # Leave installation in the disposable AVD only. No uninstall or data removal.
}
