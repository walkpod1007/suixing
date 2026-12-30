# Only loaded by run.ps1 in the isolated test build after tools.ps1.
# No external services, permissions or real microphones are used.
if(!$Screens -or $package -cne 'com.dog3c.fielddemo' -or $Serial -notmatch '^emulator-[0-9]+$'){
  throw 'Provide -Screens and use the virtual package only'
}
$spoken=Get-Content -LiteralPath $SpeechFixture -Raw -Encoding utf8|ConvertFrom-Json
Assert-FieldTest ($spoken.source -ceq 'synthetic-spare-1' -and $spoken.rows.Count -eq 14) 'synthetic speech fixture'
$phrases=@()
for($sint=0;$sint -lt 14;$sint++){
  $example=$spoken.rows[$sint]
  if($example.i -ne $sint -or $example.text -isnot [string] -or $example.text.Length -gt 80 -or !$example.text){throw 'Invalid synthetic text'}
  $phrases+=$example.text
}
$expected=@('東京.*站.*哪','幾點.*出發|何時.*出發','[二兩2].*成人|成人.*[二兩2]','可以刷信用卡','慢','火車|班車|列車|電車','慢','可以刷信用卡','機場','最近.*站')
$seen=@{}
function Confirm-SpokenTranslation([int]$Index,[int]$Order){
  $prev=Invoke-InterpretSegment 'pad' (400000907+100000*$Order) $phrases[$Index]
  $both=Read-InterpretWords $prev
  Assert-FieldTest ($prev.info.EndsWith('b') -and $both.StartsWith($phrases[$Index])) "spoken sample on lens $Index"
  $target=$both.Substring($phrases[$Index].Length).Trim()
  Write-Host "Observed $Index   $target"
  $seen[$Index]=$target
  Assert-FieldTest ($target -match '[一-龥]' -and $target -notmatch '這句不確定|請分句|無法載入|未辨認出|逾時') "spoken sample reached offline model $Index"
  foreach($line in @($prev.r0,$prev.r1,$prev.r2,$prev.r3,$prev.r4)){
    if([Text.Encoding]::UTF8.GetByteCount($line) -gt 63){throw 'Spare row overflow'}
  }
}
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '4'
Press-ToolButton '鏡片錄影    ·    MOV 與 MP4' 1
Press-ToolButton '黑底綠字'
Press-ToolButton '開始鏡片錄影'
Press-ToolButton '開始錄影'
Start-Sleep -Milliseconds 480
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'speech replay starts empty'
$jpSpeech=Start-LensInterpretation 907 $phrases[10]
Assert-FieldTest ($jpSpeech.r0.Contains('日文')) 'spoken Japanese trigger'
Start-Sleep -Milliseconds 1500
foreach($idx in 0..4){
  Confirm-SpokenTranslation $idx ($idx+1)
  Start-Sleep -Milliseconds 2300
}
$enSpeech=Invoke-InterpretSegment 'pad' 400600907 $phrases[12]
Assert-FieldTest ($enSpeech.r0.Contains('英文')) 'spoken switch to English'
Start-Sleep -Milliseconds 1500
foreach($idx in 5..9){
  Confirm-SpokenTranslation $idx ($idx+2)
  Start-Sleep -Milliseconds 2400
}
$lastSpeech=Invoke-InterpretSegment 'pad' 401200907 $phrases[13]
Assert-FieldTest ($lastSpeech.info.EndsWith('z')) 'spoken translation stop'
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_12\b') '12 real Android updates from the synthetic fixture'
Press-ToolButton '停止並儲存影片'
Wait-FieldMovie 1
Get-FieldMovie 'speech-replay'
$enSpeech=Start-LensInterpretation 908 $phrases[11]
Assert-FieldTest ($enSpeech.r0.Contains('英文')) 'spoken English trigger'
$null=Invoke-InterpretSegment 'seal' 908
$noSend=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
Assert-FieldTest ($noSend -match 'submitted=0 returned=0' -and $noSend -match 'android=0') 'spoken samples are isolated from Gemini and Android commands'
foreach($idx in 0..9){
  Assert-FieldTest ($seen[$idx] -match $expected[$idx]) "expected translation of speech $idx"
}
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '3'
