# Only run with a disposable, English, 1080x2400 AOSP API 35 AVD.
# Both packages must already be installed. No ADB grants or microphone use.
[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$Adb,
  [Parameter(Mandatory)][ValidatePattern('^emulator-\d+$')][string]$Serial,
  [Parameter(Mandatory)][string]$OutDir
)
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$OutputEncoding=[Text.UTF8Encoding]::new($false)
function Invoke-AvdCommand([string[]]$Arguments){
  & $Adb -s $Serial @Arguments
  if($LASTEXITCODE){throw 'Fixture ADB command failed'}
}
function Assert-Overlay([bool]$Condition,[string]$Step){
  if(!$Condition){throw "Failed $Step"}
  Write-Output "PASS $Step"
}
if($PSVersionTable.PSVersion.Major -lt 7){throw 'Use PowerShell 7'}
Assert-Overlay ((Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -eq '1') 'virtual device'
Assert-Overlay ((Invoke-AvdCommand @('shell','getprop','ro.hardware')).Trim() -eq 'ranchu') 'AVD hardware'
Assert-Overlay ((Invoke-AvdCommand @('shell','wm','size') -join '') -match '1080x2400$') 'phone layout'
$base='com.dog3c.field'
$overlay='com.dog3c.lensalpha'
$info=Invoke-AvdCommand @('shell','dumpsys','package',$base)
Assert-Overlay ([bool]($info -match 'versionName=1\.1\.0-beta\.7\s*$')) 'beta.7'
$info=Invoke-AvdCommand @('shell','dumpsys','package',$overlay)
Assert-Overlay ([bool]($info -match 'versionName=1\.0\.0\s*$') -and !($info -match 'android\.permission\.')) 'permission-free helper'
$root=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
. (Join-Path $root 'tests/emulator/ui-controls.ps1')
if(Test-Path -LiteralPath $OutDir){throw 'Choose a fresh output directory'}
[void][IO.Directory]::CreateDirectory($OutDir)
function Get-OverlayNames {
  Invoke-AvdCommand @('shell','ls','-1','/sdcard/Movies/隨行') |
    Where-Object {$_ -match '^Suixing-alpha-\d{8}-\d{6}-\d{3}\.mov$'}
}
function Select-OverlayApp {
  $node=(Get-ToolTree).SelectSingleNode("//node[@package='com.android.intentresolver' and @text='隨行透明綠字']")
  if(!$node){throw 'No target in AOSP Sharesheet'}
  $n=[regex]::Matches($node.bounds,'\d+')
  $x=[int](([int]$n[0].Value+[int]$n[2].Value)/2)
  $y=[int](([int]$n[1].Value+[int]$n[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$x","$y")|Out-Null
  Start-Sleep -Milliseconds 720
}
foreach($mode in @('black','green')){
  $package=$base
  $button=if($mode -eq 'black'){'黑底綠字'}else{'剪輯綠幕'}
  $library=if($mode -eq 'black'){'黑底綠字'}else{'綠幕 30 fps'}
  $summary=if($mode -eq 'black'){'黑底綠字'}else{'白字綠幕'}
  foreach($id in @($base,$overlay)){Invoke-AvdCommand @('shell','am','force-stop',$id)|Out-Null}
  Invoke-AvdCommand @('shell','am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-n',"$base/.MainActivity")|Out-Null
  Press-ToolButton '我的影片'
  Press-ToolButton $button
  Press-ToolButton '製作 10 秒示範影片'
  for($i=0;$i -lt 24;$i++){
    $doc=Get-ToolTree
    if($doc.OuterXml.Contains('示範影片已完成')){break}
    Start-Sleep -Milliseconds 250
  }
  $demo=$doc.SelectSingleNode("//node[@package='$base' and starts-with(@text,'示範 · ')]")
  Assert-Overlay ($doc.OuterXml.Contains('示範影片已完成') -and $demo -and $demo.text.Contains($library)) "created $mode demo"
  Press-ToolButton '存到手機相簿' 1
  Press-ToolButton '分享影片' 1
  Select-OverlayApp
  $package=$overlay
  $doc=Get-ToolTree
  Assert-Overlay ($doc.OuterXml.Contains('已選擇一支影片') -and !$doc.OuterXml.Contains('透明影片已就緒')) "wait for user $mode"
  Press-ToolButton '轉成透明綠字'
  for($i=0;$i -lt 25;$i++){
    $doc=Get-ToolTree
    if($doc.OuterXml.Contains('透明影片已就緒')){break}
    Start-Sleep -Milliseconds 250
  }
  $note=$doc.SelectSingleNode("//node[@package='$overlay' and contains(@text,'1080 × 440')]")
  Assert-Overlay ($note -and $note.text.Contains($summary) -and $note.text.Contains('00:10') -and $note.text.Contains('5 個畫面')) "preview $mode"
  $before=@(Get-OverlayNames)
  Press-ToolButton '存到手機相簿'
  $doc=Get-ToolTree
  $added=@(Get-OverlayNames | Where-Object {$_ -notin $before})
  Assert-Overlay ($added.Count -eq 1 -and $doc.OuterXml.Contains('已存到手機相簿')) "save once $mode"
  Invoke-AvdCommand @('pull',"/sdcard/Movies/隨行/$($added[0])",(Join-Path $OutDir "$mode.mov"))|Out-Null
}
