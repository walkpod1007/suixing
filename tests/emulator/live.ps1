# Sourced only in the signed, isolated emulator fixture. No real app, route or audio.
$chatApp='dev.fixture.talk'
$activeHeaders=$headers.Clone()
$activeHeaders['X-Spare-App']=$chatApp
function Read-ActivePage([string]$Path){
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Path" -Headers $activeHeaders -TimeoutSec 6
}
function Send-ActivePage([string]$Path,[string]$Key,[string]$Words=''){
  $payload=@{app=$chatApp;arg=$Key}
  if($Words){$payload.text=$Words}
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Path" -Headers $activeHeaders -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))) -TimeoutSec 10
}
function Get-ActiveChange([int]$Number,[string]$Phrase,[string]$Mode){
  $part=Send-ActivePage 'part' $Number $Phrase
  Assert-FieldTest ($part.info.EndsWith('p')) "draft for $Phrase"
  $first=Send-ActivePage 'commit' (100000+$Number)
  if($first.info.EndsWith($Mode)){return $first}
  for($round=0;$round -lt 8;$round++){
    Start-Sleep -Milliseconds 290
    $frame=Read-ActivePage ("front/"+($Number*10000+1))
    if($frame.info.EndsWith($Mode)){return $frame}
  }
  throw "Expected mode $Mode, got $($frame.info) $($frame.r0)"
}
function Wait-FieldCapture([string]$Expected,[int]$Max=24){
  for($i=0;$i -lt $Max;$i++){
    $status=Read-FieldEndpoint 'capture_check'
    if($status.Contains("value=$Expected")){return}
    Start-Sleep -Milliseconds 350
  }
  throw "Missing $Expected in $status"
}
function Wait-FieldSpeech {
  $partial=$null
  for($n=1;$n -lt 85;$n++){
    $v=Read-ActivePage ("hud/"+(401+2*$n))
    if($v.info.EndsWith('z')){
      if($n -le 8 -and !$partial){Start-Sleep -Milliseconds 380;continue}
      throw "Capture ended before transcription. $(Read-FieldEndpoint 'capture_running')"
    }
    if($v.r2.Trim() -or $v.r3.Trim()){$partial=$v}
    if($partial -and [int]$v.info.Substring(5,4) -gt 0){return $v}
    Start-Sleep -Milliseconds 420
  }
  throw "No transcript. $(Read-FieldEndpoint 'capture_running')"
}
Assert-FieldTest ((Read-FieldEndpoint 'capture_init') -match 'value=ready') 'synthetic microphone fixture ready'
$live=Get-ActiveChange 610 '測試導航箭頭' 'n'
Assert-FieldTest ($live.r0 -match '示範' -and $live.r1 -match '右轉' -and $live.r2 -match '120 公尺') 'voice to live turn without app switch'
Assert-FieldTest ((Read-ActivePage 'front/1').info.EndsWith('n')) 'reopen while walking'
$null=Read-FieldEndpoint 'stopdemo'
Start-Sleep -Milliseconds 250
Assert-FieldTest ((Read-ActivePage 'hud/112').info.EndsWith('z')) 'end immediately removes sample route'
$begin=Get-ActiveChange 611 '开始即时笔记' 'b'
Assert-FieldTest ($begin.info.StartsWith('006110000')) 'lens notebook activated without a phone microphone'
$line=Send-ActivePage 'pad' 400100611 '明天早上在台北车站集合'
Assert-FieldTest ($line.r2 -match '台北車站') 'Traditional Chinese lens notebook'
$duplicate=Send-ActivePage 'pad' 400100611 '明天早上在台北车站集合'
Assert-FieldTest ($duplicate.info -eq $line.info) 'retry does not append a duplicate'
$line=Send-ActivePage 'pad' 400200611 '導航到公園'
Assert-FieldTest ($line.info.EndsWith('b') -and $line.r3.Contains('導航到公園')) 'notebook contents never become navigation commands'
Assert-FieldTest ((Read-FieldEndpoint 'capture_erase') -match 'in_use') 'cannot delete active text session'
$ended=Send-ActivePage 'pad' 400300611 '结束笔记。'
Assert-FieldTest ($ended.info.EndsWith('z') -and $ended.r0.Contains('2 段')) 'spoken stop and count'
Wait-FieldCapture 'two_notes'
$begin=Get-ActiveChange 612 '開始即時筆記' 'b'
$ended=Send-ActivePage 'seal' 612
Assert-FieldTest ($ended.info.EndsWith('z')) 'one tap ends an empty note without a new record'
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0') 'no phone microphone or audio permission for lens dictation'
$cap=Get-ActiveChange 613 '開始錄音' 'c'
Assert-FieldTest ($cap.info.StartsWith('00000') -and $cap.r1 -eq '尚未收音') 'voice opens a preparation screen only'
Get-FieldScreen 'capture-ready'
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0') 'permission is not a request to record'
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.RECORD_AUDIO')
Start-Sleep -Milliseconds 400
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0') 'grant alone cannot start recording'
Invoke-FieldControl '開始錄音＋即時筆記'
$live=Wait-FieldSpeech
Assert-FieldTest ($live.r0 -match '錄音中' -and $live.info.EndsWith('c') -and $live.info -notmatch '^00000') 'offline Vosk rolling text and timer on lens'
Get-FieldScreen 'capture-live'
$liveKey=[int]$live.info.Substring(0,5)
$null=Send-ActivePage 'endrec' ($liveKey%99998+1)
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'active1') 'old stop cannot touch a different recording'
Assert-FieldTest ((Read-FieldEndpoint 'capture_erase') -match 'in_use') 'cannot delete active audio'
$endrec=Send-ActivePage 'endrec' $liveKey
Assert-FieldTest ($endrec.info.EndsWith('z') -and $endrec.r0 -match '停止') 'current tap stops recording'
Wait-FieldCapture 'exact_audio'
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle1') 'encrypted audio matches the synthetic PCM including last block'
Assert-FieldTest ((Read-ActivePage 'hud/701').info.EndsWith('z')) 'clear stopped recording'
Get-FieldScreen 'capture-history'
$tree=[xml][regex]::Match(((Invoke-AvdCommand @('exec-out','uiautomator','dump','/dev/tty')) -join ''),'(?s)<hierarchy.+?</hierarchy>').Value
$playNode=$tree.SelectSingleNode("//node[@package='$package' and contains(@text,'可播放')]/parent::node")
if(!$playNode){throw 'No recording in history'}
$bounds=[regex]::Matches($playNode.bounds,'\d+')
$midX=[math]::Floor(([int]$bounds[0].Value+[int]$bounds[2].Value)/2)
$midY=[math]::Floor(([int]$bounds[1].Value+[int]$bounds[3].Value)/2)
Invoke-AvdCommand @('shell','input','tap',"$midX","$midY")
Get-FieldScreen 'capture-detail'
if($Screens){
  Press-ToolButton '交給 Gemini 整理'
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '逐字稿.*開啟草稿') 'Gemini draft is editable and requires approval'
  Get-FieldScreen 'note-preview'
  Press-ToolButton '取消'
  Assert-FieldTest ((Get-ToolTree).OuterXml -match '播放錄音') 'cancelling draft keeps the private original'
  Press-ToolButton '交給 Gemini 整理'
  Press-ToolButton '開啟草稿'
  Assert-FieldTest ((Get-ToolTree).OuterXml -match 'Fixture received one text draft') 'only the selected text reaches the offline receiver, no sound or other note'
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')|Out-Null
  Start-Sleep -Milliseconds 680
}
Invoke-FieldControl '播放錄音'
Start-Sleep -Milliseconds 500
$nowPlaying=(Invoke-AvdCommand @('exec-out','uiautomator','dump','/dev/tty')) -join ''
Assert-FieldTest ($nowPlaying.Contains('停止播放')) 'AudioTrack plays the decrypted blocks in a silent AVD'
Invoke-FieldControl '刪除這則紀錄'
Invoke-FieldControl '刪除'
Wait-FieldCapture 'two_notes'
Assert-FieldTest ((Read-FieldEndpoint 'capture_left') -match 'value=2\b') 'confirmed deletion cascades to text and sound'
Invoke-FieldControl '只做即時筆記，不存錄音'
$live=Wait-FieldSpeech
Assert-FieldTest ($live.r0.Contains('即時筆記')) 'live phone text without saving audio'
# The constantly changing waveform need never become idle. Click the real view on the main
# thread of this emulator-only Activity and require visibility, focus and an enabled control.
Assert-FieldTest ((Read-FieldEndpoint 'capture_tap_stop') -match 'value=clicked') 'press enabled Stop button in live activity'
Wait-FieldCapture 'text_only'
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle2') 'text-only recording has zero PCM blocks'
Assert-FieldTest ((Invoke-FieldDemo '今天有幾則筆記') -match '另有 2 份即時紀錄') 'daily count includes two sessions after deleting the audio'
Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')
Start-FieldDemo
$navigationHome=Get-ActiveChange 614 '導航' 'd'
Assert-FieldTest ($navigationHome.r0 -eq '隨行導航' -and $navigationHome.r1.Contains('去哪裡') -and (Read-FieldState) -match 'apiCalls=0 gps=false') 'navigation alone asks for the place without GPS'
Get-FieldScreen 'walk-home'
$named=Get-ActiveChange 615 'Gemini，幫我步行導航到示範公園' 'd'
Assert-FieldTest ($named.r0.Contains('示範公園') -and (Read-FieldState) -match 'apiCalls=0 gps=false') 'Gemini vocative routes explicitly, awaits confirmation by voice'
