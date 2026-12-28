# Run only via run.ps1 with -GeminiOnly. Two isolated Android packages. No external model or microphone.
if(!$GeminiOnly -or $package -cne 'com.dog3c.fielddemo' -or $fake -cne 'com.dog3c.fielddemotest' -or
  $Serial -notmatch '^emulator-\d+$' -or $base -notmatch '^http://127\.0\.0\.1:\d+$' -or
  (Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1' -or
  (Invoke-AvdCommand @('shell','getprop','ro.hardware')).Trim() -ne 'ranchu'){throw 'Emulator only'}
$reader=$headers.Clone()
$reader['X-Spare-App']='dev.fixture.field'
$rootPath="$base/v1/spare/app"
function Read-PanelMessage([string]$Query){
  Invoke-RestMethod -Headers $reader -Uri "$rootPath/$Query" -TimeoutSec 9
}
function Send-PanelMessage([string]$Name,[int]$Ticket,[string]$Source=''){
  $fields=@{app=$reader['X-Spare-App'];arg=$Ticket.ToString()}
  if($Source){$fields.text=$Source}
  $encoded=[Text.Encoding]::UTF8.GetBytes(($fields|ConvertTo-Json -Compress))
  Invoke-RestMethod -Uri "$rootPath/$Name" -Headers $reader -Body $encoded -Method Post -ContentType 'application/json' -TimeoutSec 9
}
function Read-DemoPss{
  $value=Invoke-AvdCommand @('shell','dumpsys','meminfo',$package) | Select-String 'TOTAL PSS:\s*(\d+)' | Select-Object -First 1
  if($value){return [int]$value.Matches[0].Groups[1].Value}
  return 0
}
$progressFile=Join-Path $Screens 'continuity.csv'
if(Test-Path -LiteralPath $progressFile){throw 'Please use a fresh directory'}
$runClock=[Diagnostics.Stopwatch]::StartNew()
$permits=0;$reopens=0;$lastDay='';$boundaries=0
for($round=1;$round -le $SoakTurns;$round++){
  $roundClock=[Diagnostics.Stopwatch]::StartNew()
  $id=11000+$round
  $beginDay=(Invoke-AvdCommand @('shell','date','+%F')).Trim()
  $newDateVisible=$lastDay -ne '' -and $beginDay -ne $lastDay
  $pattern=if($round -eq 1){'first'}elseif($newDateVisible){'midnight'}elseif($round%29 -eq 0){'title'}elseif($round%13 -eq 0){'card'}elseif($round%7 -eq 0){'pause'}else{'follow'}
  $q='我是說現在。'
  $expect='同一個對話，問的是日本目前有沒有下雪。'
  if($pattern -eq 'first'){$q='日本有下雪嗎？';$expect='日本有些地區冬季會下雪。'}
  if($pattern -eq 'card'){$q='測試札幌的天氣圖。';$expect='札幌目前有雪。氣溫為攝氏 1.5 度。'}
  if($pattern -eq 'title'){$q='測試影片標題。';$expect='動物園的一天，示範頻道'}
  if($round -eq 2){Send-FixtureAction 'stress_rows'}
  $blanked=$round%11 -eq 0 -and !$newDateVisible
  if($blanked){Send-FixtureAction 'blank_window'}
  if($pattern -eq 'pause'){
    $f=Send-PanelMessage part $id '我是說'
    if(!$f.info.EndsWith('p') -or $f.r0 -ne '我是說'){throw "First phrase $round"}
    Start-Sleep -Milliseconds 2350
    $f=Send-PanelMessage part (100000+$id) '現在。'
    if(!$f.info.EndsWith('p') -or $f.r0 -ne $q){throw "Partial join $round"}
    Start-Sleep -Milliseconds 3010
    $f=Send-PanelMessage commit (200000+$id)
  }else{
    $f=Send-PanelMessage part $id $q
    if(!$f.info.EndsWith('p') -or $f.r0 -cne $q){throw "Transcript $round"}
    Start-Sleep -Milliseconds 1150
    $f=Send-PanelMessage commit (100000+$id)
  }
  if(!$f.info.EndsWith('w') -or $f.r0 -cne $q -or $f.info.Substring(0,5) -ne "$id"){throw "Wrong opening $round"}
  $stream=$false
  $timer=[Diagnostics.Stopwatch]::StartNew()
  do{
    Start-Sleep -Milliseconds 1050
    $f=Read-PanelMessage "front/$($id*10000+1)"
    if($f.info.Substring(0,5) -ne "$id"){throw "Cursor $round"}
    $kind=$f.info.Substring(17,1)
    if($kind -eq 'l'){
      $stream=$true
      if((Read-PanelMessage "ready/$id").allow -ne '0'){throw "Premature follow-up $round"}
    }
    if($kind -notin @('l','d','w') -or $timer.Elapsed.TotalSeconds -gt 82){throw "Read failed $round kind=$kind $(Read-FieldGemini)"}
  }while($kind -ne 'd')
  $replyMs=$timer.ElapsedMilliseconds
  # Dictation may start before midnight, while the Android turn starts after it.
  # Use the stored turn date if this exchange straddled the date boundary.
  $endDay=(Invoke-AvdCommand @('shell','date','+%F')).Trim()
  $day=$beginDay
  if($endDay -ne $beginDay){
    $day=[regex]::Match((Read-FieldEndpoint 'history_last_day'),'value=(\d{4}-\d{2}-\d{2})').Groups[1].Value
    if($day -notin @($beginDay,$endDay)){throw "Invalid saved day at turn $round"}
  }
  $nextDay=$lastDay -ne '' -and $day -ne $lastDay
  $lastDay=$day
  if($nextDay){
    $boundaries++
    # Do not supply the topic again. The fixture must find it in the handoff.
    if($q -eq '我是說現在。'){$expect='交接後仍記得日本下雪。'}
    if($day -eq $endDay -and (Read-FieldEndpoint 'history_day') -notmatch 'value=named_1\b'){throw "Wrong day title at turn $round"}
  }
  $reopened=$blanked -and !$nextDay
  if($reopened){$reopens++}
  if(($f.r0+$f.r1+$f.r2+$f.r3+$f.r4).Trim() -cne $expect){throw "Context mismatch $round"}
  if($pattern -eq 'pause'){
    $retry=Send-PanelMessage commit (200000+$id)
    if($retry.info -cne $f.info -or $retry.r0 -cne $f.r0){throw "Mismatched retry $round"}
  }
  if((Read-PanelMessage "ready/$id").allow -ne "$id" -or (Read-PanelMessage "ready/$id").allow -ne '0'){throw "Wrong continuation grant $round"}
  if($round%10 -eq 0){
    $orig=Read-PanelMessage "front/$($id*10000+2)"
    if($orig.r0 -cne $q -or $orig.info.Substring(5,4) -ne "0001"){throw "Original prompt not preserved $round"}
  }
  if($round%8 -eq 0 -or $day -ne $endDay){
    # Read the original before a cold open: the latter must clear yesterday.
    $frozen=Read-PanelMessage 'front/1'
    $reopenDay=(Invoke-AvdCommand @('shell','date','+%F')).Trim()
    $same=$frozen.info -ceq $f.info -and $frozen.r0 -ceq $f.r0
    $idle=$frozen.info -ceq '00000000100010001i'
    if($day -ne $endDay){
      if(!$idle){throw "Cold open exposed yesterday's turn $round"}
    }elseif(!$same){
      # The clock can also roll during the open or just before Android commits.
      $recovered=$beginDay -ne $day -and $frozen.info.StartsWith('99999') -and $frozen.r0 -ceq $f.r0
      if(!($idle -and $reopenDay -ne $day) -and !$recovered){throw "Unexpected replay $round"}
    }
    if((Read-PanelMessage "ready/$id").allow -ne '0'){throw "Replay renewed a turn $round"}
  }
  $permits++
  $status=Read-FieldGemini
  if($status -notmatch "submitted=$round returned=$round " -or $status -notmatch "continued=$($round-1-$boundaries) saved=$round rollovers=$boundaries storageError=false"){throw "Duplicate submission or history $round $status"}
  $pss=if($round -eq 1 -or $round%10 -eq 0 -or $round -eq $SoakTurns){Read-DemoPss}else{0}
  $event=if($nextDay){'midnight'}else{$pattern}
  [pscustomobject]@{round=$round;type=$event;elapsedMs=$runClock.ElapsedMilliseconds;afterSendMs=$replyMs;readback=$reopened;stream=$stream;pssKb=$pss;permits=$permits} | Export-Csv -LiteralPath $progressFile -Append -Encoding utf8
  if($round%10 -eq 0 -or $round -eq $SoakTurns){Write-Host "Validated round $round, opens $reopens, memory $pss KiB, total $($runClock.Elapsed)"}
  $left=($SoakCadence*1000)-$roundClock.ElapsedMilliseconds
  if($round -lt $SoakTurns -and $left -gt 0){Start-Sleep -Milliseconds $left}
}
Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match "value=$SoakTurns\}") "exactly $SoakTurns completed exchanges saved"
Assert-FieldTest ((Read-DailyState) -match "restored=$reopens\b") "reopened $reopens times"
Assert-FieldTest ($permits -eq $SoakTurns) "one follow-up per turn"
$null=Read-FieldEndpoint 'history_wipe'
