# This file is sourced by run.ps1 on a disposable emulator. No notification access is requested.
function Press-PanelEntry([string]$Description) {
  $node=(Get-ToolTree).SelectSingleNode("//node[@package='$package' and @content-desc='$Description' and @clickable='true' and @enabled='true']")
  if(!$node){throw "Missing panel control $Description"}
  $b=[regex]::Matches($node.bounds,'\d+')
  $x=[math]::Floor(([int]$b[0].Value+[int]$b[2].Value)/2)
  $y=[math]::Floor(([int]$b[1].Value+[int]$b[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$x","$y")|Out-Null
  Start-Sleep -Milliseconds 500
}
function Exit-PanelEntry {
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')|Out-Null
  Start-Sleep -Milliseconds 660
}
Start-ToolUI '3'
$initialTree=(Get-ToolTree).OuterXml
foreach($desc in @('Gemini','地圖導航','即時翻譯','持續錄音')){
  Assert-FieldTest $initialTree.Contains(('content-desc="'+$desc+'"')) "home launcher $desc"
}
Press-ToolButton '收看通知' 3
$offPanel=(Get-ToolTree).OuterXml
Assert-FieldTest ($offPanel.Contains('未開啟') -and $offPanel.Contains('只顯示 App 名稱') -and $offPanel.Contains('已選 0')) 'no sources or content preview selected by default'
Get-FieldScreen 'notifications'
Exit-PanelEntry
Press-ToolButton '自訂起始面板' 3
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('Gemini，目前起始頁')) 'Gemini is the initial panel'
Get-FieldScreen 'panel'
Press-PanelEntry '持續錄音，設為起始頁'
Press-PanelEntry '即時翻譯往前移'
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('持續錄音，目前起始頁')) 'panel start target persisted'
Press-ToolButton '完成' 1
$ordered=(Get-ToolTree).OuterXml
Assert-FieldTest ($ordered.IndexOf('content-desc="即時翻譯"') -gt 0 -and $ordered.IndexOf('content-desc="即時翻譯"') -lt $ordered.IndexOf('content-desc="地圖導航"')) 'launcher reorders immediately'
Press-PanelEntry '即時翻譯'
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('連續字幕　·　眼鏡收音')) 'reordered translation slot opens translator'
Exit-PanelEntry
Press-PanelEntry '持續錄音'
$micIdle=(Get-ToolTree).OuterXml
Assert-FieldTest ($micIdle.Contains('持續錄音至手動停止') -and $micIdle.Contains('尚未收音')) 'microphone requires separate confirmation'
Get-FieldScreen 'continuous'
Exit-PanelEntry
Press-ToolButton '自訂起始面板' 3
Press-ToolButton '恢復預設順序與起始頁'
Press-ToolButton '完成' 1
$reset=(Get-ToolTree).OuterXml
Assert-FieldTest ($reset.IndexOf('content-desc="地圖導航"') -gt 0 -and $reset.IndexOf('content-desc="地圖導航"') -lt $reset.IndexOf('content-desc="即時翻譯"')) 'restore default launcher'
