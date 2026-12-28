# Only called in run.ps1 after the disposable AVD, app id and token were checked.
if(!$Screens -or $Serial -notmatch '^emulator-[0-9]+$' -or $package -cne 'com.dog3c.fielddemo'){throw 'AVD only'}
function Read-DirectHome {
  Invoke-RestMethod -Uri "$base/v1/spare/app/front/1000000001" -Headers $intHeaders -TimeoutSec 10
}
function Read-DirectStats {
  return ((Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' ')
}
function Select-DirectMode([string]$Label){
  Press-ToolButton $Label
  Press-ToolButton '下一句直接翻譯'
  $stats=Read-DirectStats
  Assert-FieldTest ($stats -match 'interpreter active=false .*prepared=true') 'preparing does not start a microphone or translate'
  $prompt=Read-DirectHome
  Assert-FieldTest ($prompt.info.EndsWith('z') -and $prompt.r0.Contains($Label) -and $prompt.r1.Contains('雙擊')) "reader opens with the $Label prompt"
}
Start-ToolUI '0'
Press-ToolButton '眼鏡即時翻譯    ›'
Select-DirectMode '日文'
Get-FieldScreen 'translate-prepared'
if($SlowCard){
  Start-Sleep -Milliseconds 13000
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '尚未收到聽寫原文') 'the exact user-reported empty dictation state gets a diagnosis'
  Get-FieldScreen 'translate-no-text'
}
$part1=Invoke-InterpretSegment 'part' 1641 'すみません、'
$part2=Invoke-InterpretSegment 'part' 101641 '東京駅はどこですか？'
Assert-FieldTest ($part1.info.EndsWith('p') -and $part2.info.EndsWith('p')) 'direct mode preserves the pause and join phase'
$sentence=Invoke-InterpretSegment 'commit' 201641
Assert-FieldTest ($sentence.info -ceq '01641000000060001b' -and $sentence.tag -eq '201641') 'the first sentence is #21 frame 0 with the original voice key'
Assert-FieldTest ((Read-InterpretWords $sentence) -match 'すみません、東京駅はどこですか？.*東京.*站.*哪') 'Japanese without a trigger translated from two recognized pieces'
Get-FieldScreen 'translate-first'
$another=Test-InterpretedText 1 1641 '次の電車は何時に出発しますか？' '幾點.*出發'
$null=Invoke-InterpretSegment 'seal' 1641
Start-Sleep -Milliseconds 750
Select-DirectMode '英文'
$null=Invoke-InterpretSegment 'part' 1642 'When does the next train leave?'
$en0=Invoke-InterpretSegment 'commit' 101642
Assert-FieldTest ($en0.info -ceq '01642000000060002b' -and (Read-InterpretWords $en0) -match 'When does the next train leave\?.*(列車|電車|火車)') 'English without a trigger starts with a bilingual frame'
$null=Test-InterpretedText 1 1642 'Could you please speak more slowly?' '慢'
$null=Invoke-InterpretSegment 'seal' 1642
Start-Sleep -Milliseconds 700
Select-DirectMode '日文'
$null=Invoke-InterpretSegment 'part' 1643 '打開地圖'
Press-ToolButton '取消下一句直譯'
$cancelled=Invoke-InterpretSegment 'commit' 101643
Assert-FieldTest ($cancelled.info.EndsWith('z') -and $cancelled.r0.Contains('取消')) 'cancel in mid-sentence never dispatches a phone command'
$null=Invoke-InterpretSegment 'part' 1644 '測試題'
Press-ToolButton '下一句直接翻譯'
$switched=Invoke-InterpretSegment 'commit' 101644
Assert-FieldTest ($switched.info.EndsWith('z') -and $switched.r0.Contains('切換')) 'changed purpose drops an already-open chat draft'
$null=Invoke-InterpretSegment 'part' 1645 '打開地圖'
$wrong=Invoke-InterpretSegment 'commit' 101645
Assert-FieldTest ($wrong.info.EndsWith('b') -and (Read-InterpretWords $wrong) -match '未辨認出日文') 'unrecognized speech is handled locally and cannot open Maps'
$null=Invoke-InterpretSegment 'seal' 1645
Start-Sleep -Milliseconds 700
Select-DirectMode '英文'
$null=Invoke-InterpretSegment 'part' 1646 '開始日文翻譯'
$voiceMode=Invoke-InterpretSegment 'commit' 101646
Assert-FieldTest ($voiceMode.info.EndsWith('b') -and $voiceMode.r0.Contains('日文')) 'the explicit language command remains usable after phone selection'
$null=Invoke-InterpretSegment 'seal' 1646
Start-Sleep -Milliseconds 700
Select-DirectMode '日文'
try {
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_SLEEP')|Out-Null
  Start-Sleep -Seconds 2
  Assert-FieldTest ((Read-DirectStats) -match 'interpreter active=false .*prepared=false') 'lock releases pending translation'
}finally{
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_WAKEUP')|Out-Null
  Start-Sleep -Milliseconds 600
  Invoke-AvdCommand @('shell','input','swipe','455','1680','453','345','370')|Out-Null
  Start-Sleep -Milliseconds 600
}
$clean=Read-DirectHome
Assert-FieldTest (!$clean.info.EndsWith('b') -and !$clean.r0.Contains('繁中')) 'after lock a fresh reader does not start listening'
$stats=Read-DirectStats
Assert-FieldTest ($stats -match 'submitted=0 returned=0' -and $stats -match 'android=0' -and $stats -match 'direct=3\b') 'direct conversations make no Gemini submissions or Android launches'
Start-ToolUI '3'
