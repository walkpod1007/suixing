. "$PSScriptRoot\ui-controls.ps1"
. "$PSScriptRoot\movie-tools.ps1"
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '0'
Press-ToolButton '眼鏡即時翻譯    ›'
Press-ToolButton '日文'
Press-ToolButton '試譯日文例句　›' 1
Start-Sleep -Seconds 2
Assert-FieldTest ((Get-ToolTree).OuterXml -match '請問東京車站在哪裡') 'phone demo runs the Japanese model'
Get-FieldScreen 'translate-ja'
Press-ToolButton '英文'
Press-ToolButton '試譯英文例句　›' 1
Start-Sleep -Seconds 2
Assert-FieldTest ((Get-ToolTree).OuterXml -match '最近的火車站在哪裡') 'phone demo runs the English model'
Get-FieldScreen 'translate-en'
Press-ToolButton '日文'
function Send-SubtitlePacket([string]$Route,[string]$Value){
  if([Text.Encoding]::UTF8.GetByteCount($Value) -gt 10){throw 'Argument exceeds wearable limit'}
  $subHeaders=$headers.Clone()
  $subHeaders['X-Spare-App']='dev.fixture.caption'
  $body=@{app=$subHeaders['X-Spare-App'];arg=$Value}|ConvertTo-Json -Compress
  Invoke-RestMethod -Uri "$base/v1/spare/app/caption/$Route" -Method Post -Headers $subHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 16
}
function Send-TestCaption([string]$Kind,[string]$Value,[string]$Language='ja',[switch]$Paced){
  if($Kind -eq 'end'){return Send-SubtitlePacket 'end' 'stop'}
  $wire=& node "$PSScriptRoot\wire.mjs" $Language $Value
  if($LASTEXITCODE -or !$wire){throw 'Missing SpareScript wire data'}
  $packets=@($wire|ConvertFrom-Json)
  $transfer=[Diagnostics.Stopwatch]::StartNew()
  for($j=0;$j -lt $packets.Count;$j++){
    if($j -gt 0 -and $Paced){Start-Sleep -Milliseconds 1200}
    $response=Send-SubtitlePacket 'part' $packets[$j]
    if($response.info.EndsWith('z') -or $response.info.EndsWith('k')){return $response}
    if($response.tag -cne $packets[$j]){throw "No echo for part $j"}
    if($j -lt $packets.Count-1 -and $response.info -cne ('99999'+($j+1).ToString('D4')+'00000000s')){throw "Missing receipt $j"}
  }
  $transfer.Stop()
  $response|Add-Member -NotePropertyName testPackets -NotePropertyValue $packets
  $response|Add-Member -NotePropertyName testMs -NotePropertyValue $transfer.ElapsedMilliseconds
  return $response
}
$denied=Send-TestCaption 'line' 'こんにちは'
Assert-FieldTest ($denied.info.EndsWith('z')) 'optional caption subscription requires a separate opt-in'
function Get-TestSubtitleStatus([int]$Id){
  $s=$headers.Clone()
  $s['X-Spare-App']='dev.fixture.caption'
  Invoke-RestMethod -Uri "$base/v1/spare/app/caption/ready/$Id" -Headers $s -TimeoutSec 10
}
Assert-FieldTest ((Get-TestSubtitleStatus 7162).allow -eq '0') 'no caption data before the user chooses a session'
Press-ToolButton '接收即時字幕'
Press-ToolButton '取消'
Assert-FieldTest ((Get-TestSubtitleStatus 7163).allow -eq '0') 'cancel leaves caption input shut'
Press-ToolButton '接收即時字幕'
Press-ToolButton '同意接收'
Start-Sleep -Milliseconds 700
Assert-FieldTest ((Send-TestCaption 'line' 'こんにちは').info.EndsWith('z')) 'caption source waits for the wearable confirmation'
Get-FieldScreen 'subtitle-ready'
if($SlowCard){
  Start-Sleep -Milliseconds 12900
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '還沒收到眼鏡確認') 'idle subtitle channel names the missing wearable handshake'
  Get-FieldScreen 'subtitle-missing-link'
}
$okay=Get-TestSubtitleStatus 7164
Assert-FieldTest ($okay.allow -eq '7164' -and $okay.lang -eq 'ja' -and $okay.pack -eq '2') 'ready token matches the visible choice'
if($SlowCard){
  Start-Sleep -Milliseconds 800
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '還沒收到第一句原文') 'a linked but silent caption source is visibly different'
  Get-FieldScreen 'subtitle-waiting'
}
$skip=Send-SubtitlePacket 'part' 'an'
Assert-FieldTest ($skip.info -ceq '99999000100000000s') 'early packet cannot become a subtitle'
if($SlowCard){
  Start-Sleep -Milliseconds 750
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '這一句已收到 1 段') 'a partial sentence has a transfer status only'
}
$skipped=Send-SubtitlePacket 'part' 'Cバス'
Assert-FieldTest ($skipped.info.EndsWith('z') -and $skipped.r0 -match '不完整') 'a dropped fragment does not translate a partial'
$native=Send-TestCaption 'line' 'すみません、東京駅はどこですか？'
Assert-FieldTest ($native.info.StartsWith('999990001') -and $native.r1.Contains('東京車站')) 'translate opted-in native subtitles through a separate local path'
Get-FieldScreen 'subtitle-first'
$plain=Send-TestCaption 'line' '切換到英文'
Assert-FieldTest ($plain.info.StartsWith('999990002') -and $plain.r1.Contains('未辨認出日文')) 'native caption cannot issue a voice command'
$endSub=Send-TestCaption 'end' 'stop'
Assert-FieldTest ($endSub.info.EndsWith('z') -and $endSub.r0.Contains('已結束')) 'end caption session'
$off=Send-TestCaption 'line' 'こんにちは'
Assert-FieldTest ($off.info.EndsWith('z')) 'no further native captions after stop'
Assert-FieldTest ((Get-TestSubtitleStatus 7165).allow -eq '0') 'the previous session cannot re-arm the phone'
Start-Sleep -Milliseconds 700
Press-ToolButton '英文'
Press-ToolButton '接收即時字幕'
Press-ToolButton '同意接收'
$englishSub=Get-TestSubtitleStatus 7166
Assert-FieldTest ($englishSub.lang -eq 'en') 'English native captions selected'
$second=Send-TestCaption 'line' 'When does the next train leave?' 'en'
Assert-FieldTest ($second.info.StartsWith('999990001') -and $second.r1 -match '列車|火車|電車') 'English caption translated with restarted numbering'
Get-FieldScreen 'subtitle-english'
Press-ToolButton '停止接收字幕'
Assert-FieldTest ((Get-TestSubtitleStatus 7167).allow -eq '0') 'phone stop immediately withdraws caption permission'
Start-ToolUI '4'
Press-ToolButton '鏡片錄影    ·    預覽與匯出 MP4' 1
Get-FieldScreen 'movie-home'
Press-ToolButton '製作 10 秒示範影片'
Wait-FieldMovie 1
Get-FieldMovie 'sample-replay'
Press-ToolButton '開始鏡片錄影'
Press-ToolButton '開始錄影'
Start-Sleep -Milliseconds 400
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'explicit start only and no historical replay'
$example=Start-LensInterpretation 891 '開始英文翻譯'
Start-Sleep -Milliseconds 1100
$first=Test-InterpretedText 1 891 'When does the next train leave?' '火車|班車|列車|電車'
Get-FieldScreen 'movie-recording'
$second=Test-InterpretedText 2 891 'Could you please speak more slowly?' '慢'
$duplicate=Invoke-InterpretSegment 'pad' 400200891 'Could you please speak more slowly?'
$closed=Invoke-InterpretSegment 'seal' 891
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_3') 'only actual new visible frames are retained'
Press-ToolButton '停止並儲存影片'
Wait-FieldMovie 2
Get-FieldMovie 'dictation-replay'
Get-FieldScreen 'movie-library'
Press-ToolButton '預覽' 2
Start-Sleep -Seconds 1
Assert-FieldTest ((Get-ToolTree).OuterXml -match '重播' ) 'replay opens'
Press-ToolButton '完成'
# Choose Android's document destination in the disposable AVD. This file can
# contain only synthetic subtitles. Compare it with the original byte for byte.
Press-ToolButton '匯出' 2
Start-Sleep -Milliseconds 1000
$tree=Get-ToolTree
$save=$tree.SelectSingleNode("//node[contains(@package,'documentsui') and @enabled='true' and @clickable='true' and (contains(@resource-id,'button1') or @text='SAVE' or @text='Save' or @text='儲存')]")
if(!$save){throw ('System save button not found: '+(($tree.SelectNodes("//node[@clickable='true']")|ForEach-Object {$_.'resource-id'+'  '+$_.text}) -join ', '))}
$points=[regex]::Matches($save.bounds,'\d+')
$sx=[math]::Floor(([int]$points[0].Value+[int]$points[2].Value)/2)
$sy=[math]::Floor(([int]$points[1].Value+[int]$points[3].Value)/2)
Invoke-AvdCommand @('shell','input','tap',"$sx","$sy")|Out-Null
Start-Sleep -Milliseconds 1300
$actual=Invoke-AvdCommand @('shell','ls','-1t','/sdcard/Download')|Where-Object {$_ -match '^隨行-鏡片重播-\d{8}-\d{6}\.mp4$'} |Select-Object -First 1
if(!$actual){throw 'Expected a new replay in temporary emulator Download directory'}
& $Adb -s $Serial exec-out cat "/sdcard/Download/$actual" > "$Screens\export-check.mp4"
Assert-FieldTest ((Get-FileHash -LiteralPath "$Screens\export-check.mp4").Hash -ceq (Get-FileHash -LiteralPath "$Screens\dictation-replay.mp4").Hash) 'exported MP4 matches local replay'
Press-ToolButton '刪除' 1
Press-ToolButton '刪除'
Wait-FieldMovie 1
Start-ToolUI '4'
Press-ToolButton '鏡片錄影    ·    預覽與匯出 MP4' 1
Press-ToolButton '開始鏡片錄影'
Press-ToolButton '開始錄影'
Start-Sleep -Milliseconds 440
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'second recording starts with empty memory'
$room=Start-LensInterpretation 898 '開始日文翻譯'
$jpSaved=Test-InterpretedText 1 898 'こんにちは' '你好'
try{
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_SLEEP')|Out-Null
  Start-Sleep -Seconds 2
  Wait-FieldMovie 2
  $locked=Invoke-InterpretSegment 'pad' 400200898 'こんにちは'
  Assert-FieldTest ($locked.info.EndsWith('k')) 'locked Pixel rejects late recognized words'
}finally{
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_WAKEUP')|Out-Null
  Start-Sleep -Milliseconds 600
  Invoke-AvdCommand @('shell','input','swipe','453','1680','455','348','380')|Out-Null
  Start-Sleep -Milliseconds 600
}
$released=Invoke-InterpretSegment 'pad' 400200898 'こんにちは'
Assert-FieldTest ($released.info.EndsWith('z') -and $released.r0.Contains('翻譯')) 'unlock cannot resume an expired interpreter'
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '3'
