# Only test packages on a clean, dedicated x86_64 AVD. Never invoke on personal hardware.
if(!$PanelOnly -or $package -ne 'com.dog3c.fielddemo' -or $fake -ne 'com.dog3c.fielddemotest' -or
   $Serial -notmatch '^emulator-\d+$' -or (Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1' -or
   (Invoke-AvdCommand @('shell','getprop','ro.hardware')).Trim() -ne 'ranchu'){throw 'Isolated AVD required'}
function Get-NoticeCount {
  $record=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field usage') -join ''
  $sent=[regex]::Match($record,'deliveredToSpare=(\d+)')
  if(!$sent.Success){throw 'Missing demo service'}
  return [int]$sent.Groups[1].Value
}
function Send-LocalNotice([int]$Number) {
  Invoke-AvdCommand @('shell','am','start','-W','-n',"$fake/.MapActivity",'--ei','demo_notice',"$Number")|Out-Null
  Start-Sleep -Milliseconds 1350
}
function Read-LocalNotice([string]$Expected) {
  $event=''
  for($i=0;$i -lt 24;$i++){
    $line=$readEvent.ReadLine()
    if($null -eq $line){throw 'Event stream ended'}
    if($line.StartsWith('event: ')){$event=$line.Substring(7)}
    if($line.StartsWith('data: ')){
      $data=$line.Substring(6)|ConvertFrom-Json
      Assert-FieldTest ($event -eq 'spare.notify') 'only the notification event is used'
      Assert-FieldTest ($data.title -ceq 'Field ASR fixtu…') 'long source name is limited to 16 characters including the ellipsis'
      $actual=[string]$data.body
      if($Expected -eq '範例行程　下午碰面'){
        # Mobile ICU and JDK regexes have different definitions of whitespace.
        Assert-FieldTest ($actual -cmatch '^範例行程[ \u3000]下午碰面$') 'public fixture title and body'
      }else{
        Assert-FieldTest ($actual -ceq $Expected) "simulated notification matches $Expected"
      }
      return
    }
  }
  throw 'No notification event'
}
$component="$package/$package.LensNotices"
$listenerBefore=(Invoke-AvdCommand @('shell','settings','get','secure','enabled_notification_listeners')) -join ''
if($listenerBefore.Contains($component)){throw 'Use an AVD without existing demo access'}
$noticeClient=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
try {
  $channel=$noticeClient.GetStream();$channel.ReadTimeout=5800
  $request=[Text.Encoding]::ASCII.GetBytes("GET /v1/spare/events HTTP/1.1"+"`r`n"+"Host: 127.0.0.1:$port"+"`r`n"+"Authorization: Bearer $cred"+"`r`n`r`n")
  $channel.Write($request,0,$request.Length)
  $readEvent=[IO.StreamReader]::new($channel,[Text.Encoding]::UTF8)
  Assert-FieldTest ($readEvent.ReadLine().Contains('200 OK')) 'notification sink is the mock lens'
  Invoke-AvdCommand @('shell','pm','grant',$fake,'android.permission.POST_NOTIFICATIONS')
  Start-ToolUI '3'
  Press-ToolButton '收看通知' 3
  Press-ToolButton 'Field ASR fixture' 2
  Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('前往 Android 授權')) 'source check alone never enables notifications'
  Exit-PanelEntry
  Invoke-AvdCommand @('shell','cmd','notification','allow_listener',$component)
  Start-Sleep -Milliseconds 1850
  $prior=Get-NoticeCount
  Send-LocalNotice 1
  Assert-FieldTest ((Get-NoticeCount) -eq $prior) 'Android access alone never sends a notification'
  Start-ToolUI '3'
  Press-ToolButton '收看通知' 3
  Press-ToolButton '開始收看所選通知'
  Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('停止收看')) 'app requires second explicit switch'
  Send-LocalNotice 2
  Read-LocalNotice '有新通知'
  Start-ToolUI '3'
  Press-ToolButton '收看通知' 3
  Press-ToolButton '只顯示 App 名稱'
  Press-ToolButton '顯示摘要'
  Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('公開通知  ·  顯示摘要')) 'public preview was confirmed'
  Start-Sleep -Milliseconds 10200
  Send-LocalNotice 3
  Read-LocalNotice '範例行程　下午碰面'
  Start-Sleep -Milliseconds 10200
  Send-LocalNotice 4
  Read-LocalNotice '有新通知'
  Start-Sleep -Milliseconds 10200
  Send-LocalNotice 5
  Read-LocalNotice '有新通知'
  Start-Sleep -Milliseconds 10200
  Send-LocalNotice 6
  Assert-FieldTest ((Get-NoticeCount) -eq ($prior+4)) 'ongoing notice is not forwarded'
  Start-ToolUI '3'
  Press-ToolButton '收看通知' 3
  Press-ToolButton '停止收看'
  Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('只顯示 App 名稱')) 'stopping resets private preview'
  Send-LocalNotice 3
  Assert-FieldTest ((Get-NoticeCount) -eq ($prior+4)) 'nothing sent after stop'
}finally{
  $noticeClient.Dispose()
  Invoke-AvdCommand @('shell','cmd','notification','disallow_listener',$component)
  Send-LocalNotice 9
  $null=Read-FieldEndpoint 'panel_reset'
}
$after=(Invoke-AvdCommand @('shell','settings','get','secure','enabled_notification_listeners')) -join ''
Assert-FieldTest (!$after.Contains($component)) 'removed fixture notification access'
# The synthetic microphone is installed only in this test build.
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.RECORD_AUDIO')
Assert-FieldTest ((Read-FieldEndpoint 'capture_init') -match 'value=ready') 'reset fixture audio'
Start-ToolUI '3'
Press-PanelEntry '持續錄音'
Press-ToolButton '持續錄音至手動停止'
Start-Sleep -Seconds 6
Assert-FieldTest ((Read-FieldEndpoint 'capture_kind') -match 'value=continuous') 'ongoing mode reaches recorder'
Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_HOME')
Start-Sleep -Seconds 3
Assert-FieldTest ((Read-FieldEndpoint 'capture_running') -match 'value=active1') 'ongoing mode continues in background'
Invoke-AvdCommand @('shell','am','start','-W','-n',"$package/.MainActivity")|Out-Null
Start-Sleep -Milliseconds 760
Press-PanelEntry '持續錄音'
Assert-FieldTest ((Read-FieldEndpoint 'capture_tap_stop') -match 'value=clicked') 'user may stop ongoing mode'
for($i=0;$i -lt 16;$i++){if((Read-FieldEndpoint 'capture_running') -match 'value=idle1'){break}; Start-Sleep -Milliseconds 480}
Assert-FieldTest ((Read-FieldEndpoint 'capture_verify') -match 'value=exact_audio') 'decrypted continuous segments match synthetic input'
$null=Read-FieldEndpoint 'capture_erase'
Start-ToolUI '3'
Press-ToolButton '自訂起始面板' 3
Press-PanelEntry '持續錄音，設為起始頁'
Press-ToolButton '完成' 1
Invoke-AvdCommand @('shell','am','force-stop',$package)
Invoke-AvdCommand @('shell','am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-n',"$package/.MainActivity")|Out-Null
Start-Sleep -Milliseconds 700
$selectedPage=(Get-ToolTree).OuterXml
Assert-FieldTest ($selectedPage.Contains('尚未收音') -and $selectedPage.Contains('持續錄音至手動停止')) 'cold start resumes selected page without opening mic'
$null=Read-FieldEndpoint 'panel_reset'
