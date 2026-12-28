# Synthetic, two voice transports, no live account, microphone or route.
. "$PSScriptRoot\spoken-common.ps1"
function Get-TranslationLines($packet){return ($packet.r0+$packet.r1+$packet.r2+$packet.r3)}
$greeting=Ask-Walk 751 'Hey RayNeo，開始連續對話'
Assert-FieldTest ($greeting.r0.Contains('請說')) 'voice starts listening in the field reader'
Assert-Resume 751
$snow=Ask-Walk 752 '日本有下雪嗎？'
Assert-FieldTest ($snow.r0.Contains('日本')) 'a real fixture reply after opening the local prompt'
Assert-Resume 752
$null=Send-WalkPhrase 'part' 753 '開始自動翻譯'
$auto=Send-WalkPhrase 'commit' 100753
Assert-FieldTest ($auto.info.EndsWith('b') -and $auto.r0.Contains('日英自動')) 'one voice command starts the interpreter'
$where=Send-WalkPhrase 'pad' 400100753 'Excuse me, where is the nearest train station?'
Assert-FieldTest ((Get-TranslationLines $where) -match '最近.*站') 'English to Traditional Chinese'
$when=Send-WalkPhrase 'pad' 400200753 '次の電車は何時に出発しますか？'
Assert-FieldTest ((Get-TranslationLines $when) -match '幾點.*出發') 'Japanese next, without switching manually'
$quoted=Send-WalkPhrase 'pad' 400300753 '開始錄音'
Assert-FieldTest ($quoted.info.EndsWith('b') -and (Get-TranslationLines $quoted) -match '未辨認') 'a quoted recording command never executes'
$fixed=Send-WalkPhrase 'pad' 400400753 '切換到英文'
Assert-FieldTest ($fixed.r0.Contains('英文')) 'fixed language by voice'
$again=Send-WalkPhrase 'pad' 400500753 '切換成自動翻譯'
Assert-FieldTest ($again.r0.Contains('日英自動')) 'automatic mode restored'
$off=Send-WalkPhrase 'pad' 400600753 '停止翻譯'
Assert-FieldTest ($off.info.EndsWith('z')) 'stop from field interpreter'
Assert-FieldTest ((Invoke-FieldDemo '開始自動翻譯' 'listen') -match '日英自動') 'native automatic translator entry'
Assert-FieldTest ((Invoke-FieldDemo 'こんにちは' 'listen') -match '你好|您好') 'native Japanese'
Assert-FieldTest ((Invoke-FieldDemo 'Could you please speak more slowly?' 'listen') -match '慢') 'native English'
Assert-FieldTest ((Invoke-FieldDemo '導航到示範公園' 'listen') -match '未辨認') 'translated dictation cannot call Maps'
Assert-FieldTest ((Invoke-FieldDemo '開始錄音' 'listen') -match '未辨認') 'translated dictation cannot launch the microphone'
Assert-FieldTest ((Invoke-FieldDemo '結束翻譯' 'end') -match '已結束') 'native end'
Assert-FieldTest ((Invoke-FieldDemo '開始自動翻譯' 'listen') -match '日英自動') 'can start again on the same native channel'
Assert-FieldTest ((Invoke-FieldDemo '停止翻譯' 'end') -match '已結束') 'native mode released'
Assert-FieldTest ((Read-FieldGemini) -match 'submitted=1 returned=1 .*saved=1') 'no translated content submitted to Gemini'
$status38=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
Assert-FieldTest ($status38 -match 'android=0' -and $status38 -match 'apiCalls=0 gps=false') 'no unintended side effects'
Assert-FieldTest ((Invoke-FieldDemo '開始連續對話' 'listen') -match '請說') 'native conversation entry'
Assert-FieldTest ((Invoke-FieldDemo '我是說現在。' 'listen') -match '同一個對話') 'same daily Gemini conversation across voice surfaces'
Assert-FieldTest ((Read-FieldGemini) -match 'submitted=2 returned=2 continued=1 saved=2') 'no duplicate question or new thread'
Assert-FieldTest ((Invoke-FieldDemo '停止連續對話' 'end') -match '好') 'native explicit stop'
# Small native dialog uses Spare's session and ordinal, with no user history required.
function Invoke-Fragment([string]$Words,[int]$Order,[string]$Session='synthetic-dialog'){
  $here=$headers.Clone()
  $here['X-Spare-Session']=$Session
  $json=@{stream=$true;messages=@(@{role='user';content=$Words});spare=@{session=$Session;turn=$Order;purpose='voice'}}|ConvertTo-Json -Compress -Depth 4
  $answer=Invoke-WebRequest -Uri "$base/v1/chat/completions" -Headers $here -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($json)) -TimeoutSec 120
  Assert-FieldTest ($answer.Content -match 'data: \[DONE\]') 'partial SSE finished so native microphone can reopen'
  return $answer.Content
}
function Read-FragmentStatus(){
  return (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
}
$hold=Invoke-Fragment '我想問一下。' 1
Assert-FieldTest ($hold -match 'keep_listening' -and $hold -match '接著說' -and $hold -notmatch 'end_conversation') 'native auto hold for incomplete question'
Assert-FieldTest ((Invoke-Fragment '如果我明天' 2) -match 'keep_listening') 'hold an additional half sentence'
Assert-FieldTest ((Invoke-Fragment '取消' 3) -match '沒有送出') 'native cancellation'
Assert-FieldTest ((Invoke-Fragment '請幫我' 4) -match 'keep_listening') 'second draft'
Assert-FieldTest ((Invoke-Fragment '開始錄音' 5) -match '指令請單獨') 'native incomplete cannot trigger microphone'
Assert-FieldTest ((Invoke-Fragment 'Hello RayNeo，先聽我說' 6) -match '說完了') 'manual opener with the wake phrase'
Assert-FieldTest ((Invoke-Fragment '日本' 7) -match 'keep_listening') 'manual first part'
Assert-FieldTest ((Invoke-Fragment '有下雪嗎？' 8) -match 'keep_listening') 'manual second part'
Assert-FieldTest ((Read-FieldGemini) -match 'submitted=2 returned=2 continued=1 saved=2') 'no drafts in Gemini'
$final=Invoke-Fragment 'Hello RayNeo，說完了' 9
Assert-FieldTest ($final -match '日本有下雪嗎' -and $final -notmatch 'keep_listening|尚未錄音') 'manual sends combined text once'
Assert-FieldTest ((Read-FieldGemini) -match 'submitted=3 returned=3 continued=2 saved=3') 'exactly one additional model answer'
Assert-FieldTest ((Read-FragmentStatus) -match 'Field phrases pending=false held=6 joined=1 expired=0 cancelled=2') 'cancellation and commit diagnostics'
# Android's UIAutomation temporarily replaces accessibility services. Stop
# the fixture's own service before driving the recording opt-in controls.
Invoke-AvdCommand @('shell','settings','delete','secure','enabled_accessibility_services')|Out-Null
Invoke-AvdCommand @('shell','settings','put','secure','accessibility_enabled','0')|Out-Null
. "$PSScriptRoot\ui-controls.ps1"
function Wait-MicState([string]$expected,[int]$limit=40){
  for($n=0;$n -lt $limit;$n++){
    if((Read-FieldEndpoint 'capture_running').Contains("value=$expected")){return}
    Start-Sleep -Milliseconds 300
  }
  throw "Missing synthetic mic state $expected"
}
Start-FieldDemo
Assert-FieldTest ((Read-FieldEndpoint 'capture_init') -match 'value=ready') 'setup synthetic recording'
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.RECORD_AUDIO')
try{
  Assert-FieldTest ((Invoke-FieldDemo '開始錄音' 'end') -match '尚未錄音') 'first use needs personal opt-in'
  Start-Sleep -Milliseconds 550
  Get-FieldScreen 'voice-optin'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0') 'mic permission is not voice consent'
  Press-ToolButton '啟用眼鏡聲控錄音' 2
  Press-ToolButton '取消'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_voice') -match 'disabled') 'decline stays off'
  Press-ToolButton '啟用眼鏡聲控錄音' 2
  Press-ToolButton '僅啟用聲控'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_voice') -match 'enabled' -and (Read-FieldEndpoint 'capture_running') -match 'idle0') 'separate opt-in, still idle'
  $null=Invoke-FieldDemo '錄音'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0') 'ambiguous noun only opens screen'
  $live=Ask-Walk 756 '開始錄音' 'c'
  Wait-MicState 'active1'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_kind') -match 'limited') 'explicit lens start defaults to thirty minutes'
  Get-FieldScreen 'voice-recording'
  Wait-MicState 'idle1' 55
  Assert-FieldTest ((Read-FieldEndpoint 'capture_check') -match 'exact_audio') 'offline speech stop and decrypted synthetic audio match'
  $always=Invoke-FieldDemo '開始持續錄音' 'end'
  Assert-FieldTest ($always -match '已開始錄音' -and (Read-FieldEndpoint 'capture_kind') -match 'continuous') 'native start continuous, reporting confirmed mic only'
  Assert-FieldTest ((Invoke-FieldDemo '停止錄音' 'end') -match '停止收音') 'native stop'
  Wait-MicState 'idle2'
  Press-ToolButton '關閉眼鏡聲控錄音' 2
  $null=Invoke-FieldDemo '開始錄音'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle2' -and (Read-FieldEndpoint 'capture_voice') -match 'disabled') 'revocation takes effect immediately'
}finally{
  if((Read-FieldEndpoint 'capture_running') -match 'active'){$null=Read-FieldEndpoint 'capture_tap_stop'}
}
