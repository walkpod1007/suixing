# Exercise the real subtitle endpoints, model and private movie library with
# synthetic finalized lines. Never run against a personal package or device.
if(!$Screens -or $Serial -notmatch '^emulator-[0-9]+$' -or $package -cne 'com.dog3c.fielddemo'){throw 'AVD only'}
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '3'
Press-ToolButton '開始透明錄影'
Press-ToolButton '開始錄影'
Start-Sleep -Milliseconds 450
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0\b') 'no content at the start of a subtitle recording'
Start-ToolUI '0'
Press-ToolButton '眼鏡即時翻譯    ›'
$segments=@()
$jaLines=@('こんにちは','すみません、東京駅はどこですか？','次の電車は何時に出発しますか？','ありがとうございます')
$enLines=@('When does the next train leave?','Could you please speak more slowly?','Can I pay by credit card?')
$meaning=@('你好','東京.*站.*哪','幾點.*出發|何時.*出發','謝謝','火車|班車|列車|電車','慢','信用卡')
foreach($langCode in @('ja','en')){
  $armName=if($langCode -eq 'ja'){'日文'}else{'英文'}
  $lines=if($langCode -eq 'ja'){$jaLines}else{$enLines}
  Press-ToolButton $armName
  Press-ToolButton '連續字幕　·　眼鏡收音'
  Press-ToolButton '同意接收'
  $confirm=Get-TestSubtitleStatus 26441
  Assert-FieldTest ($confirm.allow -ceq '26441' -and $confirm.lang -ceq $langCode) "subtitle start is visible for $langCode"
  $sequence=0
  foreach($line in $lines){
    Start-Sleep -Milliseconds 1850
    $sequence++
    $clock=[Diagnostics.Stopwatch]::StartNew()
    $frame=Send-TestCaption 'line' $line $langCode -Paced
    $clock.Stop()
    $rendered=Read-InterpretWords $frame
    $idx=$segments.Count
    Assert-FieldTest ($frame.info.StartsWith('99999'+$sequence.ToString('D4')) -and $frame.info.EndsWith('b') -and $frame.tag -ceq $frame.testPackets[-1] -and $rendered.StartsWith($line)) "original and tag survive full round trip $idx"
    Assert-FieldTest ($rendered.Substring($line.Length) -match $meaning[$idx] -and $frame.r4 -match '單擊結束') "bilingual subtitle on the lens $idx"
    $segments+=@{lang=$langCode;line=$line;reply=$frame;ms=$frame.testMs;packets=$frame.testPackets}
    Write-Host "Paced caption $idx via $($frame.testPackets.Count) packets in $($frame.testMs) ms"
  }
  Start-Sleep -Milliseconds 1200
  $stopped=Send-TestCaption 'end' 'stop'
  Assert-FieldTest ($stopped.info.EndsWith('z') -and (Get-TestSubtitleStatus 9995).allow -eq '0') "subtitle consent closed after $langCode"
  Start-Sleep -Milliseconds 760
}
# Only the seven actual bilingual frames belong in the movie. Probe and
# close replies, including a rejected stray final, must leave it untouched.
$ignoredAfter=Send-TestCaption 'line' 'Hello'
Assert-FieldTest ($ignoredAfter.info.EndsWith('z') -and (Read-FieldEndpoint 'movie_status') -match 'record_7\b') 'seven bilingual frames, no control packets or late captions'
$segments|ConvertTo-Json -Depth 5|Set-Content -LiteralPath "$Screens\subtitle-frames.json" -Encoding utf8NoBOM
Start-ToolUI '4'
Press-ToolButton '鏡片錄影    ·    MOV 與 MP4' 1
Press-ToolButton '停止並儲存影片'
Wait-FieldMovie 1
Get-FieldMovie 'subtitle-replay' 'mov'
Assert-FieldTest ((Read-FieldEndpoint 'movie_receipt') -match 'value=same') 'caption recording saved to the system gallery'
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '3'
