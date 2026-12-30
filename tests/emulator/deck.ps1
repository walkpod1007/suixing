# Local Android QA. No connection to real Spare or Gemini and no microphone.
if(!$DeckOnly -or !$GeminiOnly -or !$Screens -or $package -cne 'com.dog3c.fielddemo' -or $fake -cne 'com.dog3c.fielddemotest' -or $Serial -notmatch '^emulator-\d+$' -or $base -notmatch '^http://127\.0\.0\.1:\d+$' -or
    (Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1'){throw 'Use the isolated test application and Android emulator'}
function Invoke-DeckAction([string]$Label){
  Invoke-AvdCommand @('shell','am','start','-W','-a',"fixture.$Label",'-n',"$package/.MainActivity")|Out-Null
  Start-Sleep -Milliseconds 600
}
function Read-DeckState {
  (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String '^.*Field (projection|probe|daily|gemini|usage|replay) ')-join ' '
}
function Invoke-DeckFilm([bool]$Start){
  # UIAutomator and the simulated accessibility reader share Android's test automation slot.
  # Pause only the dedicated test service, with no turn or microphone in progress.
  $previous=(Invoke-AvdCommand @('shell','settings','get','secure','enabled_accessibility_services')).Trim()
  if($previous -cne "$package/$package.LensAccess" -or $package -cne 'com.dog3c.fielddemo' -or (Read-FieldGemini) -notmatch 'enabled=true phase=idle'){throw 'Expected idle demo reader only'}
  try{
    Invoke-AvdCommand @('shell','settings','delete','secure','enabled_accessibility_services')|Out-Null
    Start-Sleep -Milliseconds 600
    Start-FieldDemo
    Start-ToolUI '4'
    Press-ToolButton '鏡片錄影    ·    MOV 與 MP4' 2
    if($Start){
      Press-ToolButton '黑底綠字'
      Press-ToolButton '開始鏡片錄影'
      Press-ToolButton '開始錄影'
    }else{Press-ToolButton '停止並儲存影片'}
    Start-ToolUI '3'
  }finally{
    Invoke-AvdCommand @('shell','settings','put','secure','enabled_accessibility_services',$previous)|Out-Null
    Invoke-AvdCommand @('shell','settings','put','secure','accessibility_enabled','1')|Out-Null
  }
  for($i=0;$i -lt 12;$i++){
    if((Read-FieldGemini) -match 'enabled=true'){return}
    Start-Sleep -Milliseconds 600
  }
  throw 'Test reader did not reconnect'
}
function Read-DeckView {
  $tag=(Invoke-AvdCommand @('shell','dumpsys','activity',"$package/.MainActivity",'field-deck-test')|Select-String '^Deck ')-join ''
  if(!$tag){throw 'Test activity state unavailable'}
  $tag
}
function Read-DeckRelay([string]$Skip=''){
  $eventType=''
  for($n=0;$n -lt 32;$n++){
    $wire=$lines.ReadLine()
    if($null -eq $wire){throw 'Fixture event stream closed'}
    if($wire.StartsWith('event: ')){$eventType=$wire}
    if(!$wire.StartsWith('data: ')){continue}
    $signal=$wire.Substring(6)
    $data=$signal|ConvertFrom-Json
    $id=$data.values.relay
    if($eventType -cne 'event: spare.data' -or $data.app -cne $deckHeaders['X-Spare-App'] -or $id -notmatch '^9[89]\d{3}$' -or
       $signal -match '札幌|日本|取消|listen|body|text' -or @($data.values.PSObject.Properties).Count -ne 1){throw 'Unexpected data in display event'}
    if($id -ne $Skip){return $id}
  }
  throw 'No new relay'
}
function Send-DeckVoice([string]$Action,[int]$Key,[string]$Text=''){
  $content=@{app=$deckHeaders['X-Spare-App'];arg=$Key.ToString()}
  if($Text){$content.text=$Text}
  $encoded=[Text.Encoding]::UTF8.GetBytes(($content|ConvertTo-Json -Compress))
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Action" -Method Post -Headers $deckHeaders -Body $encoded -ContentType 'application/json' -TimeoutSec 8
}
$deckHeaders=$headers.Clone();$deckHeaders['X-Spare-App']='dev.fixture.field'
$socket=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
try{
  $network=$socket.GetStream();$network.ReadTimeout=8500
  $request=[Text.Encoding]::ASCII.GetBytes(("GET /v1/spare/events HTTP/1.1" + [Environment]::NewLine + "Host: 127.0.0.1:$port" + [Environment]::NewLine + "Authorization: Bearer $cred" + [Environment]::NewLine + [Environment]::NewLine))
  $network.Write($request,0,$request.Length)
  $lines=[IO.StreamReader]::new($network,[Text.Encoding]::UTF8)
  if(!($lines.ReadLine().Contains("200 OK"))){throw 'no test event stream'}
  Start-FieldDemo
  Show-FieldPage 3 'start'
  Invoke-DeckAction 'ui.display_mode'
  Invoke-DeckAction 'unsend'
  Invoke-DeckAction 'ui.lens_submit'
  $withdrawn=Read-DeckRelay
  Assert-FieldTest ((Read-DeckView) -match 'stage=queued scene=cancel cancel=True text=cancel') 'pending control matches the displayed text'
  Assert-FieldTest ((Read-DeckRelay) -ceq $withdrawn) 'retry contains the original reference only'
  Get-FieldScreen 'pending'
  Invoke-DeckAction 'ui.lens_withdraw'
  Assert-FieldTest ((Read-DeckView) -match 'stage=draft scene=cancel cancel=False text=cancel') 'withdrawing preserves the local draft'
  $cancelled=Invoke-RestMethod -Uri "$base/v1/spare/app/front/1" -Headers $deckHeaders
  $late=Invoke-RestMethod -Uri "$base/v1/spare/app/seen/$withdrawn" -Headers $deckHeaders
  Assert-FieldTest ($late.ack -ceq '0' -and !$cancelled.info.StartsWith($withdrawn) -and $cancelled.r0 -notmatch '取消這一則' -and (Read-DeckState) -match 'projection state=none') 'old push cannot recall withdrawn text'
  Invoke-DeckAction 'decktext'
  Invoke-AvdCommand @('shell','input','swipe','210','480','210','1810','335')|Out-Null
  Get-FieldScreen 'draft'
  Assert-FieldTest ((Read-DeckState) -match 'projection state=none') 'preview only before the tap'
  Invoke-DeckAction 'ui.lens_advance'
  Get-FieldScreen 'later'
  Invoke-DeckAction 'ui.lens_previous'
  Invoke-DeckAction 'ui.lens_expand'
  Get-FieldScreen 'read'
  Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')|Out-Null
  Invoke-DeckAction 'ui.lens_submit'
  Assert-FieldTest ((Read-DeckState) -match 'projection state=queued') 'explicit send issued one page reference'
  $ref=Read-DeckRelay $withdrawn
  Assert-FieldTest ($ref -ne $withdrawn) 'new reference, no cached content, no microphone'
  $page=Invoke-RestMethod -Uri "$base/v1/spare/app/front/1" -Headers $deckHeaders
  Assert-FieldTest ($page.info.StartsWith($ref) -and $page.r0.StartsWith('明天早上九點') -and $page.info.EndsWith('d')) 'original phone text reached full-screen reader'
  $lastPage=[int]$page.info.Substring(9,4)
  $received=''
  for($n=1;$n -le $lastPage;$n++){
    $arg=[int]$ref*10000+$n+1
    $page=Invoke-RestMethod -Uri "$base/v1/spare/app/front/$arg" -Headers $deckHeaders
    $received+=($page.r0+$page.r1+$page.r2+$page.r3+$page.r4).Trim()
  }
  Assert-FieldTest ($lastPage -gt 2 -and $received -ceq ('明天早上九點，在札幌車站北口碰面。記得帶上雨傘和暖暖包。抵達後沿著地下通道往大通公園走，再找間安靜的小店吃早餐。'*5)) "complete $lastPage-page display, no clipping"
  Assert-FieldTest ((Read-DeckState) -match 'projection state=fetched') 'writing bytes alone is not a lens receipt'
  $ack=Invoke-RestMethod -Uri "$base/v1/spare/app/seen/$ref" -Headers $deckHeaders
  Assert-FieldTest ($ack.ack -ceq '1' -and (Read-DeckState) -match 'projection state=read') 'matching foreground lens app receipt'
  Assert-FieldTest ((Read-DeckState) -match 'submitted=0 returned=0' -and (Read-DeckState) -match 'replay active=false') 'no model or recording in direct mode'
  Start-Sleep -Milliseconds 1500
  Get-FieldScreen 'ack'
  Invoke-DeckAction 'ui.question_mode'
  Invoke-DeckAction 'ui.display_mode'
  Assert-FieldTest ((Read-DeckView) -match 'stage=read scene=sample cancel=False text=sample') 'receipt and exact draft survive changing the editor'
  Invoke-DeckAction 'ui.question_mode'
  Show-FieldPage 4 'check'
  Invoke-DeckAction 'ui.test_dialogue'
  Get-FieldScreen 'probe'
  Invoke-DeckAction 'ui.test_fixed_text'
  for($a=0;$a -lt 58;$a++){
    Start-Sleep -Milliseconds 850
    $status=Read-DeckState
    if($status -match 'test=same_chat_ok'){break}
  }
  Assert-FieldTest ($status -match 'test=same_chat_ok' -and $status -match 'checked=3 named=true' -and $status -match 'submitted=3 returned=3') "three-step Android diagnostic $status"
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=0\}') 'diagnostic excluded from history'
  Assert-FieldTest ((Read-FieldEndpoint 'history_day') -notmatch 'value=named_') 'main day title untouched'
  Start-FieldDemo
  Show-FieldPage 3 'after-test'
  Send-FixtureAction 'blank_window'
  Start-FieldDemo
  Invoke-DeckAction '4'
  Invoke-DeckAction 'ui.test_dialogue'
  Invoke-DeckAction 'ui.test_fixed_text'
  for($a=0;$a -lt 60;$a++){
    Start-Sleep -Milliseconds 850
    $status=Read-DeckState
    if($status -match 'test=same_chat_ok' -and $status -match 'submitted=6 returned=6'){break}
  }
  Assert-FieldTest ($status -match 'checked=3 named=true restored=1' -and $status -match 'opens=1 submitted=6 returned=6 continued=5') 'return to named test chat after a blank Gemini view'
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=0\}') 'repeat probes do not leak to normal history'
  $scriptOptions=@('--field')
  if($DeckFilm){
    . "$PSScriptRoot\ui-controls.ps1"
    . "$PSScriptRoot\movie-tools.ps1"
    $null=Read-FieldEndpoint 'movie_reset'
    Invoke-DeckFilm $true
    Assert-FieldTest ((Read-FieldGemini) -match 'enabled=true' -and (Read-FieldEndpoint 'movie_status') -match 'record_0\b') 'recording the synthetic dialogue only'
    Invoke-DeckAction 'ui.display_mode'
    Invoke-DeckAction 'intro'
    Invoke-DeckAction 'ui.lens_submit'
    $ref=Read-DeckRelay $ref
    Assert-FieldTest ((Read-DeckState) -match 'projection state=queued') 'film title queued through the normal display button'
    Invoke-DeckAction 'decktext'
    Invoke-DeckAction 'ui.question_mode'
    $scriptOptions+='--snow'
  }
  $payload=@{package=$package;serial=$Serial;port=[int]$local;key=$cred}|ConvertTo-Json -Compress
  $payload | node "$PSScriptRoot\lens-roundtrip.mjs" @scriptOptions
  if($LASTEXITCODE){throw 'Android and lens script integration failed'}
  $status=Read-DeckState
  Assert-FieldTest ($status -match 'submitted=10 returned=10' -and $status -match 'continued=8 saved=4' -and $status -match 'opens=2 ' -and $status.Contains("replay active=$($DeckFilm.ToString().ToLowerInvariant())")) 'one fresh daily chat, four genuine test-provider results after separate probe'
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=4\}') 'four answers and no double commits'
  if($DeckFilm){
    Write-Host ('Synthetic frames '+(Read-FieldEndpoint 'movie_status'))
    Assert-FieldTest ((Read-FieldEndpoint 'movie_finish') -match 'value=saving') 'stop after the final displayed page'
    Wait-FieldMovie 1
    Get-FieldMovie 'conversation'
    $null=Read-FieldEndpoint 'movie_reset'
  }
  Start-FieldDemo
  Show-FieldPage 3 'long-answer'
  # A phone response is newer than the glasses response. Render its actual
  # first page, including after changing editors. A new voice turn wins again.
  Invoke-DeckAction 'question'
  Invoke-DeckAction 'ui.lens_submit'
  for($a=0;$a -lt 40;$a++){
    Start-Sleep -Milliseconds 720
    $status=Read-DeckState
    if($status -match 'submitted=11 returned=11' -and $status -match 'projection state=queued'){break}
  }
  Assert-FieldTest ($status -match 'submitted=11 returned=11' -and $status -match 'projection state=queued') "phone answer automatically offered to the lens $status"
  $ref2=Read-DeckRelay $ref
  $answer=Invoke-RestMethod -Uri "$base/v1/spare/app/front/1" -Headers $deckHeaders
  Assert-FieldTest ($answer.info.StartsWith($ref2) -and $answer.r0 -ceq '日本有些地區冬季會下雪。') 'text returned to lens after a phone question'
  $noMic=Invoke-RestMethod -Uri "$base/v1/spare/app/ready/$ref2" -Headers $deckHeaders
  Assert-FieldTest ($noMic.allow -eq '0') 'a projected phone reply cannot open the microphone'
  $ack=Invoke-RestMethod -Uri "$base/v1/spare/app/seen/$ref2" -Headers $deckHeaders
  Start-FieldDemo
  Show-FieldPage 3 'phone-reply'
  $view=Read-DeckView
  Assert-FieldTest ($view -match 'stage=read scene=winter cancel=False text=question storedAnswer=True') "newer phone answer takes priority $view"
  Invoke-DeckAction 'ui.display_mode'
  Assert-FieldTest ((Read-DeckView) -match 'stage=draft scene=sample cancel=False text=sample') 'direct draft kept separate from a new reply'
  Invoke-DeckAction 'ui.question_mode'
  Assert-FieldTest ((Read-DeckView) -match 'stage=read scene=winter cancel=False text=question') 'switching back cannot resurrect an older reply'
  $source=Send-DeckVoice 'part' 38012 '我是說現在。'
  Assert-FieldTest ($source.info.EndsWith('p') -and $source.r0 -ceq '我是說現在。') 'lens dictated follow-up to phone question'
  $waiting=Send-DeckVoice 'commit' 138012
  Assert-FieldTest ($waiting.info.EndsWith('w')) 'accepted exactly one new lens turn'
  for($n=0;$n -lt 55;$n++){
    Start-Sleep -Milliseconds 1020
    $reply=Invoke-RestMethod -Uri "$base/v1/spare/app/front/380120001" -Headers $deckHeaders
    if($reply.info.EndsWith('d')){break}
  }
  # Empty rows in the Agent protocol are padded with a single space.
  $assembled=($reply.r0+$reply.r1+$reply.r2+$reply.r3+$reply.r4).TrimEnd()
  Assert-FieldTest ($reply.info.StartsWith('38012') -and $assembled -ceq '同一個對話，問的是日本目前有沒有下雪。') 'Android retains the topic across input devices'
  Start-FieldDemo
  Show-FieldPage 3 'lens-follow'
  $view=Read-DeckView
  Assert-FieldTest ($view -match 'stage=glasses scene=follow') "newer glasses answer takes priority $view"
  Assert-FieldTest ((Read-DeckState) -match 'submitted=12 returned=12' -and (Read-FieldEndpoint 'history_count') -match 'value=6\}') 'two additional submissions across input modes'
  Invoke-DeckAction 'draft'
  $null=Read-FieldEndpoint 'history_wipe'
  Start-Sleep -Milliseconds 550
  Assert-FieldTest ((Read-DeckView) -match 'scene=other cancel=False text=new storedAnswer=False') 'clearing history clears the preview without deleting an unsent draft'
  Invoke-DeckAction 'ui.lens_clear'
  Assert-FieldTest ((Read-DeckView) -match 'scene=other cancel=False text=empty storedAnswer=False') 'clear button removes input and stale preview'
}finally{$socket.Dispose()}
