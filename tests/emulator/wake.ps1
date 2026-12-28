# Only the signed test package on a disposable AVD. FixtureMic feeds the
# real native keyword decoder. CaptureService also receives synthetic PCM.
. "$PSScriptRoot\spoken-common.ps1"
. "$PSScriptRoot\ui-controls.ps1"
function Get-KeywordStatus {
  (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field keyword') -join ''
}
function Wait-KeywordStatus([string]$Pattern,[int]$Count=40){
  for($k=0;$k -lt $Count;$k++){
    $state=Get-KeywordStatus
    if($state -match $Pattern){return}
    Start-Sleep -Milliseconds 240
  }
  throw "Expected $Pattern. Saw $state"
}
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.RECORD_AUDIO')
Assert-FieldTest ((Read-FieldEndpoint 'capture_init') -match 'value=ready') 'dry test only'
$null=Read-FieldEndpoint 'native_fixture'
$events=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
try{
  $ch=$events.GetStream();$ch.ReadTimeout=16000
  $lineBreak=[Environment]::NewLine
  $req=[Text.Encoding]::ASCII.GetBytes((@("GET /v1/spare/events HTTP/1.1","Host: 127.0.0.1:$port","Authorization: Bearer $cred","","") -join $lineBreak))
  $ch.Write($req,0,$req.Length)
  $reader=[IO.StreamReader]::new($ch,[Text.Encoding]::UTF8)
  Assert-FieldTest ($reader.ReadLine() -match '200 OK') 'isolated Spare event socket'
  while(($line=$reader.ReadLine()) -ne ': ready'){if($null -eq $line){throw 'missing ready'}}
  Start-ToolUI '3'
  Assert-FieldTest ((Get-KeywordStatus) -match 'active=false input=false triggers=0 requested=0') 'permission and connection alone leave listener off'
  $null=Invoke-FieldDemo '錄音'
  Press-ToolButton '啟用眼鏡聲控錄音' 2
  Press-ToolButton '僅啟用聲控'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_voice') -match 'enabled' -and (Get-KeywordStatus) -match 'active=false input=false') 'enabling recording does not enable wake'
  Start-ToolUI '3'
  Press-ToolButton '開啟 Hello RayNeo 待命' 3
  Press-ToolButton '取消'
  Assert-FieldTest ((Get-KeywordStatus) -match 'active=false input=false') 'decline standby'
  Press-ToolButton '開啟 Hello RayNeo 待命' 2
  Press-ToolButton '開始待命'
  Wait-KeywordStatus 'active=true input=true'
  Get-FieldScreen 'phone-standby'
  $notification=(Invoke-AvdCommand @('shell','cmd','notification','list')|Select-String -SimpleMatch "|$package|147|") -join ''
  Assert-FieldTest ([bool]$notification) 'ongoing microphone notification'
  while(($line=$reader.ReadLine()) -ne 'event: spare.say'){if($null -eq $line){throw 'no keyword event'}}
  $payload=$reader.ReadLine()
  Assert-FieldTest ($payload -match '"listen":true' -and $payload -match '請說' -and $payload -notmatch 'station|radio|neo') 'only a listen request crosses the local event connection'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_wake') -match 'value=keyword') 'negative speech including Hello Radio did not trigger'
  Wait-KeywordStatus 'active=true input=false triggers=1 requested=1'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle0' -and (Read-FieldEndpoint 'capture_left') -match 'value=0') 'no file or recorded audio in standby'
  Assert-FieldTest ((Invoke-FieldDemo '我要導航' 'listen') -match '要去哪') 'an awake lens can enter voice navigation'
  Assert-FieldTest ((Invoke-FieldDemo '取消導航' 'end') -match '已取消') 'cancel with no map request'
  Wait-KeywordStatus 'active=true input=true triggers=1 requested=1' 55
  Assert-FieldTest ((Invoke-FieldDemo '開始持續錄音' 'end') -match '已開始錄音') 'recording can take over from standby'
  Wait-KeywordStatus 'active=true input=false triggers=1 requested=1'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'active1') 'the recorder alone owns the microphone'
  Assert-FieldTest ((Invoke-FieldDemo '停止錄音' 'end') -match '停止收音') 'stop hands the mic back'
  Start-ToolUI '3'
  Wait-KeywordStatus 'active=true input=true triggers=1 requested=1' 65
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle1') 'wake resumes without another recording'
  Press-ToolButton '關閉 Hello RayNeo 待命' 3
  Wait-KeywordStatus 'active=false input=false triggers=1 requested=1'
  Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle1') 'manual stop, no second activation'
  # A phone can go dark after consenting to local standby. The decoder may
  # still hear a keyword, but it must never open a remote microphone then.
  Press-ToolButton '開啟 Hello RayNeo 待命' 2
  Press-ToolButton '開始待命'
  Wait-KeywordStatus 'active=true input=true triggers=1 requested=1'
  try{
    Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_SLEEP')|Out-Null
    Wait-KeywordStatus 'active=true input=false triggers=2 requested=1' 58
    Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'idle1') 'sleeping phone hears no recording command'
    Assert-FieldTest ((Get-KeywordStatus) -match 'triggers=2 requested=1') 'keyword while locked cannot initiate a glasses turn'
  }finally{
    Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_WAKEUP')|Out-Null
    Start-Sleep -Milliseconds 600
    Invoke-AvdCommand @('shell','input','swipe','453','1680','455','348','380')|Out-Null
    Start-Sleep -Milliseconds 600
  }
  Press-ToolButton '關閉 Hello RayNeo 待命' 3
  Wait-KeywordStatus 'active=false input=false triggers=2 requested=1'
  Assert-FieldTest ((Get-KeywordStatus) -match 'requested=1') 'unlock does not retry the missed wake request'
} finally {$events.Close()}
