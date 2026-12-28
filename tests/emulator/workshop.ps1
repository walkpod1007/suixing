# Companion to without-host.ps1. Only use on a fresh, disposable emulator.
[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$Adb,
  [Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
  [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_.-]+$')][string]$TestAvd
)
$ErrorActionPreference='Stop'
$package='com.dog3c.field'
function Invoke-AvdCommand([string[]]$Arguments){
  & $Adb -s $Serial @Arguments
  if($LASTEXITCODE){throw 'AVD command failed'}
}
function Assert-Workshop([bool]$Ok,[string]$Label){
  if(!$Ok){throw "Failed $Label"}
  Write-Host "PASS $Label"
}
Assert-Workshop (((Invoke-AvdCommand @('emu','avd','name')) | Select-Object -First 1).Trim() -ceq $TestAvd) 'dedicated AVD'
Assert-Workshop ((Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -eq '1') 'Android emulator'
Assert-Workshop ((Invoke-AvdCommand @('shell','pm','list','packages')) -notcontains 'package:cool.spare.glass') 'no real connection'
. "$PSScriptRoot\ui-controls.ps1"
function Open-WorkshopDialog {
  Invoke-AvdCommand @('shell','am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-n',"$package/.MainActivity")|Out-Null
  Start-Sleep -Milliseconds 850
  Press-ToolButton '設定眼鏡連線' 1
  Press-ToolButton '設定眼鏡小程式 ID' 1
}
function Set-WorkshopInput([int]$Number,[string]$Text){
  $node=(Get-ToolTree).SelectNodes("//node[@package='$package' and @class='android.widget.EditText']")[$Number]
  if(!$node){throw 'no ID field'}
  $bounds=[regex]::Matches($node.bounds,'\d+')
  $x=[int](([int]$bounds[0].Value+[int]$bounds[2].Value)/2)
  $y=[int](([int]$bounds[1].Value+[int]$bounds[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$x","$y")
  Start-Sleep -Milliseconds 470
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_MOVE_END')
  Invoke-AvdCommand @('shell','input','keycombination','113','29')
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_DEL')
  if($Text){Invoke-AvdCommand @('shell','input','text',$Text)}
  $keyboard=Invoke-AvdCommand @('shell','dumpsys','input_method')
  if($keyboard -match 'mInputShown=true'){Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')}
  Start-Sleep -Milliseconds 460
}
try {
  Open-WorkshopDialog
  $tree=Get-ToolTree
  Assert-Workshop ($tree.SelectNodes("//node[@class='android.widget.EditText']").Count -eq 4) 'four separate ID fields'
  Assert-Workshop (!$tree.OuterXml.Contains('dev.')) 'no preconfigured ID'
  Set-WorkshopInput 0 'dev.fixture.field'
  Press-ToolButton '儲存'
  Assert-Workshop ((Get-ToolTree).OuterXml.Contains('請核對')) 'rejects template ID'
  Set-WorkshopInput 0 'dev.feeder.reader'
  Set-WorkshopInput 1 'dev.feeder.reader'
  Press-ToolButton '儲存'
  Assert-Workshop ((Get-ToolTree).OuterXml.Contains('請核對')) 'rejects reusing an ID'
  Set-WorkshopInput 1 'dev.feeder.captions'
  Press-ToolButton '儲存'
  Assert-Workshop ((Get-ToolTree).OuterXml.Contains('隨行　·　全螢幕')) 'saved app ID'
  Invoke-AvdCommand @('shell','am','force-stop',$package)
  Open-WorkshopDialog
  $text=(Get-ToolTree).OuterXml
  Assert-Workshop ($text.Contains('dev.feeder.reader') -and $text.Contains('dev.feeder.captions')) 'read IDs after restart'
  Set-WorkshopInput 0 ''
  Set-WorkshopInput 1 ''
  Press-ToolButton '儲存'
  Assert-Workshop ((Get-ToolTree).OuterXml.Contains('Spare 原生語音框')) 'clear IDs and return to native voice'
} finally {
  Invoke-AvdCommand @('shell','am','force-stop',$package)
}
