# Disposable x86_64 AVD only. All fixtures use separate package IDs and keys.
[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$Adb,
  [Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
  [Parameter(Mandatory)][string]$Jdk,
  [Parameter(Mandatory)][string]$BuildTools,
  [Parameter(Mandatory)][string]$PlatformJar,
  [Parameter(Mandatory)][string]$Ndk,
  [Parameter(Mandatory)][string]$Python,
  [Parameter(Mandatory)][string]$TempRoot,
  [string]$Screens,
  [string]$SpeechFixture,
  [switch]$InterpreterOnly,
  [switch]$PanelOnly,
  [switch]$DeckOnly,
  [switch]$DeckFilm,
  [switch]$ReuseDeck,
  [switch]$GeminiOnly,
  [switch]$RecoveryOnly,
  [switch]$GreenOnly,
  [switch]$NavigationOnly,
  [switch]$VoiceOnly,
  [switch]$WakeOnly,
  [ValidateRange(0,2000)][int]$SoakTurns=0,
  [ValidateRange(0,120)][int]$SoakCadence=6,
  [switch]$SlowCard,
  [ValidateRange(1,8)][int]$RecoveryRepeats=1
)
$ErrorActionPreference='Stop'
if($PSBoundParameters.ContainsKey('RecoveryRepeats') -and !$RecoveryOnly){
  throw 'Use -RecoveryRepeats only with -RecoveryOnly'
}
if($RecoveryOnly){
  if($SoakTurns -or $DeckOnly -or $PanelOnly -or $InterpreterOnly -or $VoiceOnly -or $WakeOnly -or $NavigationOnly -or $GreenOnly -or $SlowCard){
    throw 'Use -RecoveryOnly on its own'
  }
  $GeminiOnly=$true
}
if($GreenOnly -and ($WakeOnly -or $VoiceOnly -or $NavigationOnly -or $DeckOnly -or $SoakTurns -or $PanelOnly -or $InterpreterOnly)){throw 'Choose one isolated film fixture'}
if($WakeOnly -and (!$Screens -or $SoakTurns -or $DeckOnly -or $PanelOnly -or $InterpreterOnly -or $VoiceOnly -or $NavigationOnly)){throw 'Use -WakeOnly with a separate screen folder'}
if($NavigationOnly -or $VoiceOnly){
  if($SoakTurns -or $DeckOnly -or $PanelOnly -or $InterpreterOnly -or ($NavigationOnly -and $VoiceOnly)){throw 'Choose one isolated voice fixture'}
  $GeminiOnly=$true
}
if($DeckFilm -and !$DeckOnly){throw '-DeckFilm requires -DeckOnly on the synthetic Android fixture'}
if($ReuseDeck -and !$DeckOnly){throw '-ReuseDeck is only for repeating UI checks against the just-built demo.'}
if($DeckOnly -and (!$GeminiOnly -or !$Screens -or $PanelOnly -or $InterpreterOnly -or $SoakTurns)){throw 'Use -DeckOnly with -GeminiOnly and a new -Screens folder'}
if($SoakTurns -and (!$GeminiOnly -or !$Screens -or $PanelOnly -or $InterpreterOnly)){throw 'Use -GeminiOnly and a new -Screens folder for the endurance test'}
if($PSVersionTable.PSVersion.Major -lt 7){throw 'Use PowerShell 7'}
function Invoke-AvdCommand([string[]]$Arguments) {
  & $Adb -s $Serial @Arguments
  if($LASTEXITCODE){throw 'AVD command failed'}
}
function Invoke-ToolChecked([string]$File,[string[]]$Arguments){
  & $File @Arguments
  if($LASTEXITCODE){throw "Fixture build failed in $File"}
}
function Assert-FieldTest($Ok,[string]$Name){
  if(!$Ok){throw "Failed $Name"}
  Write-Host "PASS $Name"
}
Assert-FieldTest ((Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -eq '1') 'virtual device'
Assert-FieldTest ((Invoke-AvdCommand @('shell','getprop','ro.hardware')).Trim() -eq 'ranchu') 'AVD hardware'
$root=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$test=Join-Path ([IO.Path]::GetFullPath($TempRoot)) ('run-'+[Guid]::NewGuid().ToString('N').Substring(0,9))
$keys=Join-Path ([IO.Path]::GetFullPath($TempRoot)) 'emulator-only-keys'
$fixture=Join-Path $test 'fixture'
$package='com.dog3c.fielddemo'
$fake='com.dog3c.fielddemotest'
if($Screens){
  if($PSVersionTable.PSVersion -lt [Version]'7.4'){throw 'PowerShell 7.4+ is required for PNG output'}
  New-Item -ItemType Directory -Force -Path $Screens | Out-Null
}
function Get-FieldScreen([string]$Name){
  if(!$Screens){return}
  Start-Sleep -Milliseconds 780
  if(!(Invoke-AvdCommand @('shell','dumpsys','window') | Select-String 'mCurrentFocus=.*com\.dog3c\.fielddemo/.*(Main|Walk|Talk|Capture|Interpret|Film|Panel|Notice)Activity')){
    throw "Unexpected fixture window for $Name"
  }
  & $Adb -s $Serial exec-out screencap -p > "$Screens\$Name.png"
  if($LASTEXITCODE){throw 'Fixture screenshot failed'}
  Write-Host "Saved $Name"
}
function Show-FieldPage([string]$Name,[string]$Screen){
  Invoke-AvdCommand @('shell','am','start','-W','-a',"fixture.$Name",'-n',"$package/.MainActivity")|Out-Null
  Get-FieldScreen $Screen
}
$port=28791
if($ReuseDeck){
  foreach($app in @($package,$fake)){
    if(!((Invoke-AvdCommand @('shell','pm','path',$app)) -match '^package:/data/app/')){throw "Missing isolated fixture $app"}
  }
  Write-Host 'Repeating UI checks against installed emulator fixtures. Rebuild for release verification.'
}else{
New-Item -ItemType Directory -Path $test,"$fixture\src","$fixture\classes","$fixture\dex" -Force | Out-Null
Copy-Item -LiteralPath "$root\android" -Destination $test -Recurse
Copy-Item -LiteralPath "$root\LICENSE" -Destination $test
Copy-Item -LiteralPath "$PSScriptRoot\MiniMax.java","$PSScriptRoot\GoogleRoutes.java","$PSScriptRoot\TestEndpoint.java","$PSScriptRoot\FixtureMic.java" -Destination "$test\android\src" -Force
if($DeckOnly){Copy-Item -LiteralPath "$PSScriptRoot\DeckFixture.java" -Destination "$test\android\src"}
Copy-Item -LiteralPath "$PSScriptRoot\..\voice\AndroidManifest.xml" -Destination $fixture
Copy-Item -LiteralPath "$PSScriptRoot\..\voice\res" -Destination $fixture -Recurse
Get-ChildItem -Path "$PSScriptRoot\..\voice" -Filter '*.java' | Copy-Item -Destination "$fixture\src"
& "$PSScriptRoot\synthesize.ps1" -File "$test\android\sample.pcm" -WithStop:$VoiceOnly
if($WakeOnly){& "$PSScriptRoot\synthesize.ps1" -File "$test\android\wake.pcm" -Wake}
$files=Get-ChildItem "$test\android",$fixture -Recurse -File | Where-Object Extension -In '.java','.c','.xml','.ps1'
foreach($f in $files){
  $s=[IO.File]::ReadAllText($f.FullName).Replace('com.dog3c.field',$package).Replace('com.google.android.apps.maps',$fake).Replace('com.google.android.apps.bard',$fake).Replace('com.google.android.googlequicksearchbox',$fake)
  $s=$s.Replace('Java_com_dog3c_field_Launcher_', 'Java_com_dog3c_fielddemo_Launcher_')
  $s=$s.Replace('Java_com_dog3c_field_OfflineVoice_', 'Java_com_dog3c_fielddemo_OfflineVoice_')
  $s=$s.Replace('Java_com_dog3c_field_PocketTranslator_', 'Java_com_dog3c_fielddemo_PocketTranslator_')
  if($f.Name -eq 'AgentServer.java'){$s=$s.Replace('PORT=18791','PORT='+$port)}
  if($f.Name -eq 'CaptureService.java'){
    $s=$s.Replace('AudioRecord','FixtureMic')
    if(!$s.Contains('new FixtureMic.Builder()') -or $s.Contains('AudioRecord')){throw 'The emulator may never open an audio input'}
  }
  if($f.Name -eq 'WakeService.java'){
    $s=$s.Replace('import android.media.AudioRecord;','').Replace('AudioRecord','FixtureMic').Replace('CaptureService.microphone(this)','FixtureMic.wake(this)')
    if(!$s.Contains('FixtureMic.wake(this)') -or $s.Contains('AudioRecord')){throw 'The wake test cannot open an audio input'}
  }
  if($f.Name -eq 'CaptureActivity.java'){
    $s=$s.Replace('visible=true;Actions.visible=true;','visible=true;FixtureMic.visible=this;Actions.visible=true;')
    $s=$s.Replace('  private void back(){','  boolean clickStopFixture(){return stop.isShown()&&stop.isEnabled()&&stop.performClick();} private void back(){')
  }
  if($f.Name -eq 'build.ps1'){
    if($WakeOnly){
      $s=$s.Replace('  [void][IO.Directory]::CreateDirectory("$runDir\assets\spare-io")','  Copy-Item -LiteralPath "$PSScriptRoot\wake.pcm" -Destination "$runDir\assets\wake.pcm"'+[Environment]::NewLine+'  [void][IO.Directory]::CreateDirectory("$runDir\assets\spare-io")')
    }
    $s=$s.Replace('  [void][IO.Directory]::CreateDirectory("$runDir\assets\spare-io")','  Copy-Item -LiteralPath "$PSScriptRoot\sample.pcm" -Destination "$runDir\assets\sample.pcm"'+[Environment]::NewLine+'  [void][IO.Directory]::CreateDirectory("$runDir\assets\spare-io")')
  }
  # Screenshots are only enabled in the isolated package, built with synthetic providers.
  if($Screens -and $f.Name -in 'MainActivity.java','WalkActivity.java','TalkActivity.java','CaptureActivity.java','FieldPage.java'){
    if(!$s.Contains('package com.dog3c.fielddemo;')){throw 'Expected demo app'}
    $s=[regex]::Replace($s,'(?<!\.)getWindow\(\)\.addFlags\(WindowManager\.LayoutParams\.FLAG_SECURE\);','')
    if($f.Name -eq 'MainActivity.java'){
      if($DeckOnly){
        $s=$s.Replace('super.onNewIntent(i);setIntent(i);','super.onNewIntent(i);setIntent(i);if(DeckFixture.run(this,i.getAction()))return;')
        $s=$s.Replace('if(args==null||!java.util.Arrays.asList(args).contains("field-test-controls")){','if(args!=null&&java.util.Arrays.asList(args).contains("field-deck-test")){DeckFixture.describe(this,out);return;}if(args==null||!java.util.Arrays.asList(args).contains("field-test-controls")){')
        if(!$s.Contains('DeckFixture.describe(')){throw 'Missing isolated deck observer'}
      }
      $s=$s.Replace('super.onNewIntent(i);setIntent(i);','super.onNewIntent(i);setIntent(i);if("fixture.talk".equals(i.getAction())){talks();return;}if(i.getAction()!=null&&i.getAction().matches("fixture[.][0-5]")){change(i.getAction().charAt(8)-48);return;}')
    }
  }
  if($Screens -and $f.Name -eq 'LensDeck.java' -and $s.Contains('package com.dog3c.fielddemo;')){
    $s=$s.Replace('d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);','')
  }
  if($Screens -and $f.Name -eq 'NoteToGemini.java' -and $s.Contains('package com.dog3c.fielddemo;')){
    $s=$s.Replace('dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);','')
  }
  if($f.Name -eq 'LinkService.java'){$s=$s.Replace('workshop=readWorkshop(Assistant.prefs(this));','workshop=new WorkshopApps("dev.fixture.field","dev.fixture.caption","test.nav","dev.fixture.talk");')}
  if($f.Name -eq 'AndroidManifest.xml' -and $f.Directory.Name -eq 'android'){
    $s=$s.Replace('</application>','<provider android:name=".TestEndpoint" android:exported="true" android:permission="android.permission.DUMP" android:authorities="com.dog3c.fielddemo.test"/></application>')
  }
  [IO.File]::WriteAllText($f.FullName,$s)
}
& "$test\android\build.ps1" -Jdk $Jdk -BuildTools $BuildTools -PlatformJar $PlatformJar -SigningDir $keys -Upstream "$root\spare-io" -Python $Python -Ndk $Ndk -TempRoot "$test\build"
$java="$Jdk\bin\java.exe"
$jar="$Jdk\bin\jar.exe"
Invoke-ToolChecked "$BuildTools\aapt2.exe" @('compile','--dir',"$fixture\res",'-o',"$fixture\res.zip")
Invoke-ToolChecked "$BuildTools\aapt2.exe" @('link','-I',$PlatformJar,'--manifest',"$fixture\AndroidManifest.xml",'--java',"$fixture\src",'-o',"$fixture\raw.apk","$fixture\res.zip")
Invoke-ToolChecked "$Jdk\bin\javac.exe" @('--release','8','-encoding','UTF-8','-classpath',$PlatformJar,'-d',"$fixture\classes","$fixture\src\VoiceActivity.java","$fixture\src\MapActivity.java","$fixture\src\GeminiFixture.java","$fixture\src\ComposeFixture.java","$fixture\src\com\dog3c\fielddemotest\R.java")
Invoke-ToolChecked $jar @('cf',"$fixture\classes.jar",'-C',"$fixture\classes",'.')
Invoke-ToolChecked $java @('-cp',"$BuildTools\lib\d8.jar",'com.android.tools.r8.D8','--release','--lib',$PlatformJar,'--min-api','26','--output',"$fixture\dex","$fixture\classes.jar")
Invoke-ToolChecked $jar @('uf',"$fixture\raw.apk",'-C',"$fixture\dex",'classes.dex')
Invoke-ToolChecked "$BuildTools\zipalign.exe" @('-f','4',"$fixture\raw.apk","$fixture\aligned.apk")
Invoke-ToolChecked $java @('-jar',"$BuildTools\lib\apksigner.jar",'sign','--ks',"$keys\hud-local.p12",'--ks-pass',"file:$keys\hud-local.pass",'--ks-key-alias','hud-local','--out',"$fixture\fixture.apk","$fixture\aligned.apk")
Invoke-AvdCommand @('install','-r',"$fixture\fixture.apk")
Invoke-AvdCommand @('install','-r',"$test\release\RayNeo-Field.apk")
}
function Read-FieldEndpoint([string]$Method){
  return (Invoke-AvdCommand @('shell','content','call','--uri',"content://$package.test",'--method',$Method)) -join ''
}
function Start-FieldDemo {
  Invoke-AvdCommand @('shell','am','start','-W','-n',"$package/.MainActivity")|Out-Null
  Start-Sleep -Milliseconds 750
}
function Invoke-FieldDemo([string]$Utterance,[string]$Expect=''){
  $body=@{stream=$true;messages=@(@{role='user';content=$Utterance})}|ConvertTo-Json -Compress
  $r=Invoke-WebRequest -Uri "$base/v1/chat/completions" -Headers $headers -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 165
  Assert-FieldTest ($r.Content -match 'data: \[DONE\]') 'SSE end marker'
  if($Expect){Assert-FieldTest (($r.Content -match 'end_conversation') -eq ($Expect -eq 'end')) "native conversation $Expect"}
  $parts=foreach($line in ($r.Content -split "\n")){
    if($line.StartsWith('data: {"choices"')){($line.Substring(6)|ConvertFrom-Json).choices[0].delta.content}
  }
  $complete=$parts -join ''
  return $complete -replace '(?s)^你說　.*?\n\n',''
}
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.BLUETOOTH_CONNECT')
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.POST_NOTIFICATIONS')
Invoke-AvdCommand @('shell','am','force-stop',$fake)
Assert-FieldTest ((Read-FieldEndpoint 'routes_off') -match 'value=off') 'clear test route credential'
$null=Read-FieldEndpoint 'api_fixture'
if($Screens){$null=Read-FieldEndpoint 'empty_demo_notes'}
$null=Read-FieldEndpoint 'enable'
$null=Read-FieldEndpoint 'default'
Assert-FieldTest ((Read-FieldEndpoint 'fixture') -match 'value=ok') 'Keystore save and read'
$cred=[regex]::Match((Read-FieldEndpoint 'token'),'value=([A-Za-z0-9_-]{43})').Groups[1].Value
Assert-FieldTest ($cred.Length -eq 43) 'isolated credential'
Start-FieldDemo
$local=(Invoke-AvdCommand @('forward','tcp:0',"tcp:$port")).Trim()
if($local -notmatch '^[0-9]+$'){throw 'Could not allocate ADB local forward'}
$base="http://127.0.0.1:$local"
$headers=@{Host="127.0.0.1:$port";Authorization="Bearer $cred";'X-Spare-Protocol'='1'}
try{
  $bad=Invoke-WebRequest -Uri "$base/v1/spare/agent" -Headers @{Host=$headers.Host} -SkipHttpErrorCheck -TimeoutSec 5
  Assert-FieldTest ($bad.StatusCode -eq 401) 'anonymous denied'
  $hello=Invoke-RestMethod -Uri "$base/v1/spare/agent" -Headers $headers -TimeoutSec 5
  $trace=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
  Assert-FieldTest ($trace.Contains("dictionary=true")) 'traditional dictionary packaged'
  Assert-FieldTest ($trace.Contains("listener=false")) 'maps do not read notifications'
  Assert-FieldTest ($hello.protocol -eq 1 -and $hello.capabilities -contains 'events') 'Spare handshake'
  if($GreenOnly){
    if(!$Screens){throw 'GreenOnly requires a new Screens folder'}
    $null=Read-FieldEndpoint 'native_fixture'
    . "$PSScriptRoot\ui-controls.ps1"
    . "$PSScriptRoot\movie-tools.ps1"
    . "$PSScriptRoot\green.ps1"
    return
  }
  if($WakeOnly){. "$PSScriptRoot\wake.ps1";return}
  if($PanelOnly){
    if(!$Screens){throw 'Panel controls require isolated fixture screens'}
    $null=Read-FieldEndpoint 'native_fixture'
    Assert-FieldTest ((Read-FieldEndpoint 'panel_reset') -match 'value=cleared') 'isolated controls cleared'
    . "$PSScriptRoot\ui-controls.ps1"
    . "$PSScriptRoot\panel.ps1"
    . "$PSScriptRoot\notifications.ps1"
    return
  }
  if(!$GeminiOnly){
  . "$PSScriptRoot\interpreter.ps1"
  if($Screens){. "$PSScriptRoot\tools.ps1"}
  if($Screens){. "$PSScriptRoot\subtitle-film.ps1"}
  if($SpeechFixture){. "$PSScriptRoot\speech.ps1"}
  if($Screens){. "$PSScriptRoot\direct.ps1"}
  if($InterpreterOnly){return}
  Assert-FieldTest ($hello.model -ceq 'MiniMax-M3.1-Flash') 'model defaults to Flash'
  Assert-FieldTest ((Invoke-FieldDemo '目前用什麼模型？') -cmatch 'M3\.1 Flash') 'local model lookup'
  Assert-FieldTest ((Invoke-FieldDemo '測試選用模型') -ceq 'MiniMax-M3.1-Flash') 'assistant uses Flash'
  $null=Read-FieldEndpoint 'm4'
  Assert-FieldTest ((Invoke-FieldDemo '測試選用模型') -ceq 'MiniMax-M4') 'assistant uses optional M4'
  $client=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
  try {
    $stream=$client.GetStream();$stream.ReadTimeout=4000
    $req=[Text.Encoding]::ASCII.GetBytes(("GET /v1/spare/events HTTP/1.1"+[Environment]::NewLine+"Host: 127.0.0.1:$port"+[Environment]::NewLine+"Authorization: Bearer $cred"+[Environment]::NewLine+[Environment]::NewLine))
    $stream.Write($req,0,$req.Length)
    $buf=New-Object byte[] 2048;$n=$stream.Read($buf,0,$buf.Length)
    Assert-FieldTest ([Text.Encoding]::UTF8.GetString($buf,0,$n).Contains("200 OK")) 'Spare event stream'
    Assert-FieldTest ((Invoke-FieldDemo '翻成日文，請問車站在哪裡？') -eq '駅はどこですか？') 'streamed fixture translation'
    $two=@()
    foreach($question in @('台湾的首都是哪里？','日本的首都是哪里？')){
      $two+=@{role='user';content=$question}
      $body=@{stream=$true;messages=$two;spare=@{session='avd';turn=[int](($two.Count+1)/2)}}|ConvertTo-Json -Compress -Depth 6
      $talk=Invoke-WebRequest -Uri "$base/v1/chat/completions" -Headers $headers -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
      $events=foreach($line in ($talk.Content -split "\n")){if($line.StartsWith('data: {')){$line.Substring(6)|ConvertFrom-Json}}
      $cards=@($events|Where-Object type -eq 'show_card')
      $prompt=if($two.Count -eq 1){'台灣的首都是哪裡？'}else{'日本的首都是哪裡？'}
      $reply=if($two.Count -eq 1){'台北市。'}else{'東京。'}
      $spoken=($events|Where-Object choices|ForEach-Object {$_.choices[0].delta.content}) -join ''
      Assert-FieldTest ($cards.Count -eq 0 -and $talk.Content -notmatch 'progress|spare.notify') 'no static lens overlay'
      Assert-FieldTest ($spoken -ceq ('你說　'+$prompt+[Text.Encoding]::UTF8.GetString([byte[]](10,10))+$reply)) 'full current transcript and answer in scrolling order'
      $two+=@{role='assistant';content=$reply}
    }
    Assert-FieldTest ((Invoke-FieldDemo '記筆記，明天帶相機電池') -match '已存到手機') 'device note'
    $savedNote=[regex]::Match((Read-FieldEndpoint 'check_demo_note'),'value=([0-9a-f-]{36}_[0-9]+)_([0-9]+)')
    Assert-FieldTest ($savedNote.Success) 'saved note has expected text and origin'
    Assert-FieldTest ((Invoke-FieldDemo '導航到台北車站') -match '已請 Google 地圖') 'route in foreground'
    for($n=0;$n -lt 10;$n++){
      Start-Sleep -Milliseconds 350
      $map=(Invoke-AvdCommand @('shell','dumpsys','window') | Select-String 'mCurrentFocus=.*fielddemotest.*MapActivity')
      if($null -ne $map){break}
    }
    Assert-FieldTest ($null -ne $map) 'test-only destination activity'
    $result=(Invoke-AvdCommand @('logcat','-d','-s','FieldFixture:I') | Select-Object -Last 1)
    Assert-FieldTest ($result -match 'PASS walking navigation') 'destination, mode and navigation URL'
    Assert-FieldTest ((Invoke-FieldDemo '測試導航箭頭') -match '示範') 'start an offline route preview'
    $navHeaders=$headers.Clone()
    $navHeaders['X-Spare-App']='test.nav'
    $snapshot=Invoke-RestMethod -Uri "$base/v1/spare/app/turn/1" -Headers $navHeaders -TimeoutSec 5
    Assert-FieldTest ($snapshot.tag -eq '1' -and $snapshot.mode -eq 'demo' -and $snapshot.dir -eq '3' -and $snapshot.dist -eq '120 公尺' -and $snapshot.road -eq '示範路') 'glasses request pulls the first step'
    Assert-FieldTest ((Invoke-FieldDemo '下一個轉彎') -match '示範.*右轉') 'local turn lookup'
    # The first frame lasts five device seconds. Host sleep alone does not
    # guarantee the emulator has advanced its handler by the same interval.
    Start-Sleep -Milliseconds 2600
    $frames=1
    do {
      Start-Sleep -Milliseconds 480
      $snapshot=Invoke-RestMethod -Uri "$base/v1/spare/app/turn/2" -Headers $navHeaders -TimeoutSec 5
      $frames++
    } while($snapshot.dist -eq '120 公尺' -and $frames -lt 12)
    Assert-FieldTest ($snapshot.tag -eq '2' -and $snapshot.dist -eq '90 公尺') 'update the same lens screen'
    $routeTrace=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
    Assert-FieldTest ($routeTrace -match 'deliveredToSpare=0' -and $routeTrace -match "demoFrames=$frames appOpen=true") 'no notification-based directions'
    $null=Read-FieldEndpoint 'stopdemo'
    Start-Sleep -Milliseconds 250
    $snapshot=Invoke-RestMethod -Uri "$base/v1/spare/app/turn/3" -Headers $navHeaders -TimeoutSec 5
    Assert-FieldTest ($snapshot.dir -eq '0' -and !$snapshot.road) 'clear on navigation end'
    Invoke-AvdCommand @('shell','am','force-stop',$fake)
    Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_HOME')
    Start-Sleep -Milliseconds 550
    Assert-FieldTest ((Invoke-FieldDemo '導航到台北車站') -match '通知') 'background route handoff'
    $note=Invoke-AvdCommand @('shell','dumpsys','notification')|Select-String 'NotificationRecord.*pkg=com.dog3c.fielddemo.*id=89'
    Assert-FieldTest ($null -ne $note) 'action notification exists'
    Assert-FieldTest ((Read-FieldEndpoint 'routes_on') -match 'value=ready') 'isolated route key, Keystore'
    Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_COARSE_LOCATION')
    Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_FINE_LOCATION')
    Start-FieldDemo
    function Read-FieldState {
      return (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field walk') -join ''
    }
    function Wait-FieldPhase([string]$Phase,[int]$Attempts=30){
      for($i=0;$i -lt $Attempts;$i++){
        $line=Read-FieldState
        if($line.Contains("state=$Phase ")){return $line}
        if($line -match 'status=(no_location|no_fix|fixture|permission|network|foreground)'){break}
        Start-Sleep -Milliseconds 350
      }
      throw "Expected $Phase, saw $line"
    }
    function Invoke-FieldControl([string]$Label){
      $xml=(Invoke-AvdCommand @('exec-out','uiautomator','dump','/dev/tty')) -join ''
      $match=[regex]::Match($xml,'(?s)<hierarchy.+?</hierarchy>')
      if(!$match.Success){throw 'No AVD view tree'}
      $tree=[xml]$match.Value
      $nodes=@($tree.SelectNodes("//node[@package='$package' and @text='$Label' and @clickable='true' and @enabled='true']"))
      Assert-FieldTest ($nodes.Count -eq 1) "visible control $Label"
      $m=[regex]::Matches($nodes[0].bounds,'\d+')
      $x=[math]::Floor(([int]$m[0].Value+[int]$m[2].Value)/2);$y=[math]::Floor(([int]$m[1].Value+[int]$m[3].Value)/2)
      Invoke-AvdCommand @('shell','input','tap',"$x","$y")
    }
    function Send-FieldPosition([string]$X,[string]$Y){
      Invoke-AvdCommand @('emu','geo','fix',$X,$Y,'12','10','1')|Out-Null
    }
    function Read-LensFrame([int]$Number){
      return Invoke-RestMethod -Uri "$base/v1/spare/app/turn/$Number" -Headers $navHeaders -TimeoutSec 5
    }
    function Wait-LensDistance([string]$Distance,[int]$Number){
      for($i=0;$i -lt 25;$i++){
        $frame=Read-LensFrame $Number
        if($frame.dist -eq $Distance){return $frame}
        Start-Sleep -Milliseconds 320
      }
      throw "Expected $Distance, state $(Read-FieldState), lens $($frame.dir), $($frame.dist)"
    }
    . "$PSScriptRoot\live.ps1"
    Send-FieldPosition '1' '1'
    Assert-FieldTest ((Invoke-FieldDemo '步行導航到示範公園') -match '確認規劃') 'confirm first, no direct location'
    Assert-FieldTest ((Read-FieldState) -match 'keySet=true precise=true state=IDLE .*apiCalls=0 gps=false') 'permission alone does not start GPS'
    Assert-FieldTest ((Invoke-FieldDemo '開始步行') -match '確認規劃') 'cannot bypass initial destination confirmation'
    $nativeClient=[Net.Http.HttpClient]::new()
    try{
      foreach($k in $headers.Keys){$nativeClient.DefaultRequestHeaders.Add([string]$k,[string]$headers[$k])}
      $body38=@{stream=$true;messages=@(@{role='user';content='確認規劃'})}|ConvertTo-Json -Compress
      $pending38=$nativeClient.PostAsync("$base/v1/chat/completions",[Net.Http.StringContent]::new($body38,[Text.Encoding]::UTF8,'application/json'))
      $null=Wait-FieldPhase 'LOCATING'
      Get-FieldScreen 'walk-confirm'
      Send-FieldPosition '1' '1'
      $nativePreview=$pending38.GetAwaiter().GetResult().Content.ReadAsStringAsync().GetAwaiter().GetResult()
      Assert-FieldTest ($nativePreview -match '正在定位' -and $nativePreview -match '示範公園' -and $nativePreview -match '開始步行' -and $nativePreview -notmatch 'end_conversation') 'native preview returns over original voice stream and listens again'
    }finally{$nativeClient.Dispose()}
    $ready=Wait-FieldPhase 'READY'
    Assert-FieldTest ($ready -match 'apiCalls=1 gps=false') 'one plan, pause location at preview'
    Assert-FieldTest ((Read-LensFrame 4).dir -eq '0') 'nothing projected before start'
    Assert-FieldTest ((Read-ActivePage 'hud/776').r1 -eq '路線已備妥') 'live view asks for route confirmation'
    Get-FieldScreen 'walk-ready'
    Assert-FieldTest ((Invoke-FieldDemo '開始步行') -match '已開始步行') 'confirm walking by glasses'
    Assert-FieldTest ((Wait-FieldPhase 'GUIDING') -match 'apiCalls=1 gps=true') 'walking foreground service'
    Send-FieldPosition '1' '1'
    $arrow=Wait-LensDistance '120 公尺' 5
    Assert-FieldTest ($arrow.dir -eq '3' -and $arrow.mode -eq 'route' -and $arrow.road -eq '示範路') 'GPS to next right turn'
    $overview=Read-ActivePage 'hud/778'
    Assert-FieldTest ($overview.r2.Contains('全程剩餘') -and $overview.r3.Contains('%')) 'tap for full walk progress without calling Google again'
    $joinedArrow=Read-ActivePage 'hud/776'
    Assert-FieldTest ($joinedArrow.info -match '^000000003[0-9]{4}0000n$' -and $joinedArrow.r2 -eq '120 公尺' -and $joinedArrow.r0.Contains('Google Maps')) 'Google turn on same chat page'
    Get-FieldScreen 'walk'
    Start-Sleep -Milliseconds 3000
    Send-FieldPosition '1' '1.00009'
    $arrow=Wait-LensDistance '110 公尺' 6
    Assert-FieldTest ($arrow.tag -eq '6' -and $arrow.dir -eq '3') 'walking changes distance, no second API request'
    Assert-FieldTest ((Invoke-FieldDemo '下一個轉彎') -match '110 公尺後右轉') 'voice and lens agree'
    Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_HOME')
    Start-Sleep -Milliseconds 400
    Send-FieldPosition '1' '1.00018'
    $arrow=Wait-LensDistance '100 公尺' 7
    Assert-FieldTest ($arrow.dir -eq '3') 'location while activity is in background'
    Send-FieldPosition '1.00065' '1.00018'
    $arrow=Wait-LensDistance '' 8
    Assert-FieldTest ($arrow.dir -eq '0' -and !$arrow.road) 'position mismatch hides direction'
    $dropped=Read-ActivePage 'hud/780'
    Assert-FieldTest ($dropped.info -match '^000000000[0-9]{4}0000n$' -and $dropped.r2 -notmatch '公尺') 'live page removes stale arrow off course'
    Assert-FieldTest ((Invoke-FieldDemo '結束導航') -match '已停止步行') 'stop via voice'
    Assert-FieldTest ((Wait-FieldPhase 'IDLE') -match 'status=ended apiCalls=1 gps=false') 'stop removes GPS'
    Assert-FieldTest ((Read-ActivePage 'hud/782').info.EndsWith('z')) 'clear projection after walk'
    Assert-FieldTest ((Read-LensFrame 9).mode -eq 'idle') 'no pending road or stale arrow'
    Assert-FieldTest ((Read-FieldEndpoint 'routes_off') -match 'value=off') 'remove test key without removing MiniMax'
    Assert-FieldTest ((Read-FieldEndpoint 'fixture') -match 'value=ok') 'keys independent'
  }finally{$client.Close()}
  Assert-FieldTest ((Read-FieldEndpoint 'history_seed') -match 'value=saved') 'save two encrypted exchange records'
  Invoke-AvdCommand @('shell','am','force-stop',$package)
  Start-FieldDemo
  Assert-FieldTest ((Invoke-FieldDemo '目前用什麼模型？') -cmatch 'M4') 'model choice survives restart'
  $null=Read-FieldEndpoint 'default'
  Assert-FieldTest ((Invoke-FieldDemo '測試選用模型') -ceq 'MiniMax-M3.1-Flash') 'return to Flash'
  $now=[int]([regex]::Match((Invoke-FieldDemo '今天的筆記'),'[0-9]+').Value)
  $restoredNote=[regex]::Match((Read-FieldEndpoint 'check_demo_note'),'value=([0-9a-f-]{36}_[0-9]+)_([0-9]+)')
  Assert-FieldTest ($restoredNote.Success -and $restoredNote.Groups[1].Value -eq $savedNote.Groups[1].Value) 'note and total count survive process restart even across midnight'
  Assert-FieldTest ($now -eq [int]$restoredNote.Groups[2].Value) 'today count matches the local calendar date'
  Assert-FieldTest ((Read-FieldEndpoint 'fixture') -match 'value=ok') 'key survives process restart'
  Assert-FieldTest ((Read-FieldEndpoint 'history_verify') -match 'value=verified') 'history decrypt, expiry, handoff and deletion after restart'
  }
  $null=Read-FieldEndpoint 'native_fixture'
  $null=Read-FieldEndpoint 'history_wipe'
  $hello=Invoke-RestMethod -Uri "$base/v1/spare/agent" -Headers $headers -TimeoutSec 5
  Assert-FieldTest ($hello.model -eq 'Gemini-Pixel') 'native Gemini is default without a developer API'
  if($Screens -and !$GeminiOnly){. "$PSScriptRoot\panel.ps1"}
  if(!$DeckOnly){Assert-FieldTest ((Invoke-FieldDemo '這是權限測試') -match 'Gemini 文字顯示') 'never fallback to MiniMax if access disabled'}
  $enabled=(Invoke-AvdCommand @('shell','settings','get','secure','accessibility_enabled')).Trim()
  $services=(Invoke-AvdCommand @('shell','settings','get','secure','enabled_accessibility_services')).Trim()
  if($enabled -notin '0','null' -or $services -notin 'null',''){throw 'Use a dedicated, empty AVD'}
  try {
    # Only on the test-only ranchu AVD verified above. This never changes a physical device.
    Invoke-AvdCommand @('shell','settings','put','secure','enabled_accessibility_services',"$package/$package.LensAccess")
    Invoke-AvdCommand @('shell','settings','put','secure','accessibility_enabled','1')
    Start-Sleep -Milliseconds 1300
    function Read-FieldGemini {
      return (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field gemini') -join ''
    }
    function Read-DailyState {
      return (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field daily') -join ''
    }
    function Send-FixtureAction([string]$Action) {
      Invoke-AvdCommand @('shell','am','start','-W','--activity-single-top','-a','android.intent.action.MAIN','--ez',$Action,'true','-n',"$fake/.GeminiFixture")|Out-Null
      Start-Sleep -Milliseconds 620
    }
    Assert-FieldTest ((Read-FieldGemini).Contains('enabled=true')) 'the test service is connected only to the fake app'
    Start-FieldDemo
    if($SoakTurns){. "$PSScriptRoot\continuity.ps1";return}
    if($RecoveryOnly){. "$PSScriptRoot\recovery.ps1";return}
    if($DeckOnly){. "$PSScriptRoot\deck.ps1";return}
    if($NavigationOnly){. "$PSScriptRoot\navigation.ps1";return}
    if($VoiceOnly){. "$PSScriptRoot\voice.ps1";return}
    $first=Invoke-FieldDemo '日本有下雪嗎？'
    Assert-FieldTest ($first -eq '日本有些地區冬季會下雪。') "new user and answer matched, $(Read-FieldGemini)"
    Assert-FieldTest ((Read-DailyState) -match 'named=1') "date title verified, $(Read-DailyState)"
    Send-FixtureAction 'blank_window'
    $second=Invoke-FieldDemo '不是啦，我是說現在。'
    Assert-FieldTest ($second -eq '同一個對話，問的是日本目前有沒有下雪。') "original thread continues, $(Read-FieldGemini)"
    Assert-FieldTest ((Read-FieldGemini) -match 'opens=1 submitted=2 returned=2 continued=1 saved=2') 'no replay and no duplicate send'
    Assert-FieldTest ((Read-DailyState) -match 'restored=1') 'blank foreground recovered the exact daily conversation'
    Send-FixtureAction 'untitled'
    $null=Read-FieldEndpoint 'history_name_pending'
    Assert-FieldTest ((Read-FieldEndpoint 'history_find') -match 'value=ok') 'repair a verified thread without a title'
    Assert-FieldTest (((Read-FieldEndpoint 'history_day') -match 'value=named_1') -and ((Read-FieldGemini) -match 'opens=1 submitted=2 returned=2')) 'title repair never submits a prompt'
    # Navigation and stream fixtures are prepared by the full test only.
    if($Screens -and !$GeminiOnly){
      $null=Read-FieldEndpoint 'routes_on'
      $demoLink=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
      try{
        $conn=$demoLink.GetStream();$conn.ReadTimeout=4000
        $conn.Write($req,0,$req.Length)
        if(!$conn.Read($buf,0,$buf.Length)){throw 'No simulated glasses'}
        Start-FieldDemo
        Show-FieldPage 3 'home'
        Invoke-AvdCommand @('shell','input','swipe','740','1640','740','420','350')
        Get-FieldScreen 'phone-question'
        Show-FieldPage 'talk' 'history'
        Show-FieldPage 4 'glasses'
        Invoke-AvdCommand @('shell','input','swipe','740','1640','740','420','350')
        Get-FieldScreen 'connection'
        Show-FieldPage 5 'settings'
        Show-FieldPage 0 'translate'
        Show-FieldPage 1 'notes'
        Show-FieldPage 2 'route'
        Assert-FieldTest ((Read-FieldEndpoint 'route_entry') -match 'value=active') 'selecting the route tab accepts the next place'
        Invoke-AvdCommand @('shell','input','swipe','740','1640','740','420','350')
        $null=Read-LensFrame 10
        Get-FieldScreen 'lensidle'
        $null=Invoke-FieldDemo '測試導航箭頭'
        $null=Read-LensFrame 11
        Get-FieldScreen 'lens'
        $null=Read-FieldEndpoint 'stopdemo'
      }finally{
        $demoLink.Close()
        $null=Read-FieldEndpoint 'routes_off'
      }
    }
    Send-FixtureAction 'compose_draft'
    Assert-FieldTest ((Invoke-FieldDemo '不要覆蓋草稿') -match '未傳送') 'unrelated draft stays intact'
    Assert-FieldTest ((Read-FieldGemini) -match 'submitted=2 returned=2') 'nothing sent over an unsent draft'
    Send-FixtureAction 'drop_draft'
    Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=2') 'two exchanges, no draft, no partial text'
    $null=Invoke-FieldDemo '/new'
    Start-FieldDemo
    # In the full run this resumes the last route tab after an app switch.
    # A foreground return must never silently arm another place prompt.
    if($Screens -and !$GeminiOnly){
      Assert-FieldTest ((Read-FieldEndpoint 'route_entry') -match 'value=off') 'returning to an old tab does not capture a follow-up'
    }
    $third=Invoke-FieldDemo '我是說現在。'
    Assert-FieldTest ($third -eq '交接後仍記得日本下雪。') "explicit new with handoff, $(Read-FieldGemini)"
    Assert-FieldTest ((Read-FieldGemini) -match 'saved=3 rollovers=1 storageError=false') 'native handover persisted'
    $null=Invoke-FieldDemo '/fresh'
    Start-FieldDemo
    $fourth=Invoke-FieldDemo '我是說現在。'
    Assert-FieldTest ($fourth -eq '失去上文') 'explicit blank conversation carries no context'
    Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=4') 'blank thread leaves the archive intact'
    $rich=Invoke-FieldDemo '測試札幌的天氣圖。'
    Assert-FieldTest ($rich -eq '札幌目前有雪。氣溫為攝氏 1.5 度。') "rich card, no Copy, complete answer exactly once, $(Read-FieldGemini)"
    $early=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field native') -join ''
    Assert-FieldTest ($early -match 'earlyChunks=[1-9]') 'weather text reached the stream before the card finished'
    Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=5') 'only one completed exchange for the weather result'
    if($SlowCard){
      $late=Invoke-FieldDemo '模擬慢速天氣查詢。'
      Assert-FieldTest ($late -eq $rich) "no early timeout on a 56 second generation, $(Read-FieldGemini)"
      Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=6') 'slow reply saved once'
    }
    $rh=$headers.Clone()
    $rh['X-Spare-App']='dev.fixture.talk'
    $url="$base/v1/spare/app/talk"
    $start=Invoke-RestMethod -Uri "$url/0.0" -Headers $rh -TimeoutSec 6
    Assert-FieldTest ($start.mode -eq 'done' -and $start.rows[0] -match '札幌') 'reader opens last lens reply without submitting a prompt'
    $newReader="$base/v1/spare/app"
    $restored=Invoke-RestMethod -Uri "$newReader/read/1" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($restored.mode -eq 'done' -and $restored.tag -eq '1' -and $restored.r0 -eq $start.rows[0] -and $restored.info -eq '99999000200020002') 'flat fields return the same encrypted reply and ticket'
    $encoded=Invoke-RestMethod -Uri "$url/0%2E0" -Headers $rh -TimeoutSec 6
    $one=Invoke-RestMethod -Uri "$url/1" -Headers $rh -TimeoutSec 6
    Assert-FieldTest ($start.rows[0] -eq $encoded.rows[0] -and $one.rows[0] -eq $start.rows[0]) 'the three supported open cursor encodings return the same reply'
    $body=@{app=$rh['X-Spare-App'];arg='72';text='日本有下雪嗎？'}|ConvertTo-Json -Compress
    $flat=Invoke-RestMethod -Headers $rh -Method Post -Uri "$newReader/speak" -Body ([Text.Encoding]::UTF8.GetBytes($body)) -ContentType 'application/json' -TimeoutSec 5
    Assert-FieldTest ($flat.mode -eq 'wait' -and $flat.tag -eq '72' -and $flat.r0 -eq '日本有下雪嗎？') 'current workshop speech format includes the full first line'
    $ack=Invoke-RestMethod -Headers $rh -Method Post -Uri $url -Body ([Text.Encoding]::UTF8.GetBytes($body)) -ContentType 'application/json' -TimeoutSec 5
    Assert-FieldTest ($ack.mode -eq 'wait' -and $ack.rows[0] -eq '日本有下雪嗎？') 'four-line reader first displays the wearer text'
    for($j=0;$j -lt 16;$j++){
      Start-Sleep -Milliseconds 620
      $readback=Invoke-RestMethod -Uri "$url/72.0" -Headers $rh -TimeoutSec 5
      if($readback.mode -in 'error','done'){break}
    }
    Assert-FieldTest ($readback.mode -eq 'done' -and $readback.rows[0] -eq '日本有些地區冬季會下雪。') "reader delivered a native reply, $(Read-FieldGemini)"
    $prior=Invoke-RestMethod -Uri "$url/72.1" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($prior.rows[0] -eq '日本有下雪嗎？') 'crown back returns to original'
    $number=Invoke-RestMethod -Uri "$url/720002" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($number.rows[0] -eq $prior.rows[0] -and $number.key -eq '72' -and $number.pg -eq '1') 'numeric page gets the same question'
    $after=Invoke-RestMethod -Uri "$newReader/read/1000720001" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($after.r0 -eq $readback.rows[0] -and $after.tag -eq '1000720001' -and $after.info -eq '00072000200020002') 'workshop reply with a fresh tag'
    $lensAck=Invoke-RestMethod -Uri "$newReader/seen/2" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($lensAck.ack -eq '1') 'display receipt is content free'
    # An error may be shown to the original reader, but must not become
    # the landing page on a new #21 open. Use only a synthetic draft.
    Send-FixtureAction 'compose_draft'
    $badBody=@{app=$rh['X-Spare-App'];arg='73';text='草稿測試'}|ConvertTo-Json -Compress
    $null=Invoke-RestMethod -Headers $rh -Method Post -Uri "$newReader/say5" -Body ([Text.Encoding]::UTF8.GetBytes($badBody)) -ContentType 'application/json' -TimeoutSec 5
    for($i=0;$i -lt 12;$i++){
      Start-Sleep -Milliseconds 400
      $failure=Invoke-RestMethod -Uri "$newReader/front/730001" -Headers $rh -TimeoutSec 5
      if($failure.info.EndsWith('e')){break}
    }
    Assert-FieldTest ($failure.info.EndsWith('e') -and $failure.r0.Contains('未傳送')) 'failed prompt appears on the originating ticket only'
    $newOpen=Invoke-RestMethod -Uri "$newReader/front/1000000001" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($newOpen.info.EndsWith('d') -and $newOpen.r0.Contains('日本')) 'fresh open replaces failed prompt with the last successful reply'
    Send-FixtureAction 'drop_draft'
    $null=Read-FieldEndpoint 'history_wipe'
    Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=0') 'history erase'
    Assert-FieldTest ((Invoke-RestMethod -Uri "$url/0.0" -Headers $rh -TimeoutSec 5).mode -eq 'idle') 'erased lens content cannot resurface'
    Assert-FieldTest ((Read-FieldEndpoint 'history_previous_day') -match 'value=ready') 'synthetic prior day requires a new date'
    Assert-FieldTest ((Invoke-RestMethod -Uri "$url/0.0" -Headers $rh -TimeoutSec 5).mode -eq 'idle') 'yesterday cannot appear at wake'
    $midnight=Invoke-FieldDemo '我是說現在。'
    Assert-FieldTest ($midnight -eq '交接後仍記得日本下雪。') "first prompt after local midnight includes relevant context, $(Read-FieldGemini)"
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_1') 'exactly the new day title'
    Send-FixtureAction 'blank_window'
    Send-FixtureAction 'hide_title'
    $before=Read-FieldGemini
    Assert-FieldTest ((Invoke-FieldDemo '日期標題不見了') -match '沒有另開') 'missing title cannot silently create another conversation'
    Send-FixtureAction 'duplicate_title'
    Assert-FieldTest ((Invoke-FieldDemo '日期標題重複了') -match '沒有另開') 'ambiguous titles cannot receive a message'
    Assert-FieldTest ((Read-FieldGemini) -eq $before.Replace('result=ok','result=today_missing')) 'no send or new chat on an uncertain match'
    Send-FixtureAction 'restore_title'
    Send-FixtureAction 'pager'
    Send-FixtureAction 'old_drawer'
    $recover=Read-FieldEndpoint 'history_find'
    $who=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field restore') -join ''
    Assert-FieldTest ($recover -match 'value=ok') "a previously open sidebar and a nested daily title can be recovered. $recover $who"
    Assert-FieldTest ((Read-FieldGemini) -eq $before) 'recovering an offscreen pager never sends a question'
    Assert-FieldTest ((Invoke-FieldDemo '我是說現在。') -match '同一個對話') 'only the visible composer inside the correct daily chat receives the follow-up'
    Send-FixtureAction 'reset_pager'
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_1') 'recovery keeps part 1'
    Assert-FieldTest ((Read-FieldEndpoint 'history_limit') -match 'value=ready') 'large local estimate requests handoff'
    Assert-FieldTest ((Invoke-FieldDemo '我是說現在。') -match '交接後') 'over budget automatically hands off'
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_2') 'automatic handoff increments the part only once'
    Assert-FieldTest ((Invoke-FieldDemo '我是說現在。') -match '同一個對話') 'next same-day query stays on the new part'
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_2') 'new-part estimate reset'
    $beforeTranslation=Read-FieldEndpoint 'history_count'
    $null=Invoke-FieldDemo '/new'
    $null=Invoke-FieldDemo '翻成日文，早安。'
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_3') 'a translation may be the first prompt after manual handoff'
    $afterTranslation=Read-FieldEndpoint 'history_count'
    Send-FixtureAction 'blank_window'
    $rejoined=Invoke-FieldDemo '我是說現在。'
    Assert-FieldTest ($rejoined -match '同一個對話') "a translation consumes the pending handoff, no duplicate new chat, $(Read-FieldGemini)"
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_3') 'the next question reuses the translated conversation'
    $preCount=[int]([regex]::Match($afterTranslation,'value=([0-9]+)').Groups[1].Value)
    Assert-FieldTest ($beforeTranslation -eq $afterTranslation -and $preCount -gt 0 -and ((Read-FieldEndpoint 'history_count') -match ('value='+($preCount+1)+'\b'))) 'translation is never added to the seven-day archive'
    # Crossing a process boundary loses the in-memory reader, but never the
    # encrypted completed answer or the identity of the dedicated daily thread.
    Send-FixtureAction 'blank_window'
    $oldPid=(Invoke-AvdCommand @('shell','pidof',$package)).Trim()
    Assert-FieldTest ((Read-FieldEndpoint 'restart_fixture') -match 'value=restarting') 'request synthetic process loss'
    Start-Sleep -Milliseconds 1500
    Start-FieldDemo
    Assert-FieldTest ((Invoke-AvdCommand @('shell','pidof',$package)).Trim() -ne $oldPid) 'a new process is running'
    for($k=0;$k -lt 14 -and !((Read-FieldGemini).Contains('enabled=true'));$k++){Start-Sleep -Milliseconds 500}
    Assert-FieldTest ((Read-FieldEndpoint 'history_day') -match 'value=named_3') 'restart retains the selected date title and part'
    $previous=Invoke-RestMethod -Uri "$url/0.0" -Headers $rh -TimeoutSec 6
    Assert-FieldTest ($previous.mode -eq 'done' -and $previous.rows[0] -match '同一個對話' -and ((Read-FieldGemini) -match 'submitted=0')) 'wake after process restart restores encrypted text without a new prompt'
    Assert-FieldTest ((Read-FieldGemini) -match 'enabled=true') 'fixture accessibility connected after restart'
    Assert-FieldTest ((Invoke-FieldDemo '我是說現在。') -match '同一個對話') "resume native thread after restart, $(Read-FieldGemini)"
    Assert-FieldTest (((Read-FieldGemini) -match 'opens=0 submitted=1 returned=1 continued=1') -and ((Read-DailyState) -match 'restored=1')) 'same-day restart never opens another chat'
    $localBody=@{app=$rh['X-Spare-App'];arg='95';text='测试连线。'}|ConvertTo-Json -Compress
    $null=Invoke-RestMethod -Headers $rh -Method Post -Uri "$newReader/speak" -Body ([Text.Encoding]::UTF8.GetBytes($localBody)) -ContentType 'application/json' -TimeoutSec 5
    Start-Sleep -Milliseconds 1200
    $testAnswer=Invoke-RestMethod -Uri "$newReader/read/1000950001" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($testAnswer.r0 -eq '隨行已接上眼鏡。' -and ((Read-FieldGemini) -match 'submitted=1 returned=1')) 'Simplified Chinese connection check stays local'
    $compactAddr="$newReader/say5"
    $handsFree=@{app=$rh['X-Spare-App'];arg='96';text='我是說現在。'}|ConvertTo-Json -Compress
    $opening=Invoke-RestMethod -Headers $rh -Method Post -Uri $compactAddr -Body ([Text.Encoding]::UTF8.GetBytes($handsFree)) -ContentType 'application/json' -TimeoutSec 5
    Assert-FieldTest ($opening.tag -eq '96' -and $opening.info.EndsWith('w') -and $opening.r0 -eq '我是說現在。' -and $opening.r4 -eq ' ') 'compact reader starts with the new question'
    for($i=0;$i -lt 35;$i++){
      Start-Sleep -Milliseconds 520
      $five=Invoke-RestMethod -Uri "$newReader/lines/1000960001" -Headers $rh -TimeoutSec 5
      if($five.info.EndsWith('d')){break}
    }
    Assert-FieldTest ($five.info -eq '00096000200020002d' -and $five.r0 -match '同一個對話') 'five-line lens finishes on the same daily thread'
    $grant1=Invoke-RestMethod -Uri "$newReader/ready/96" -Headers $rh -TimeoutSec 5
    $grant2=Invoke-RestMethod -Uri "$newReader/ready/96" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($grant1.allow -eq '96' -and $grant2.allow -eq '0') 'automatic follow-up is only issued once for this completed reply'
    $finish=@{app=$rh['X-Spare-App'];arg='97';text='結束對話。'}|ConvertTo-Json -Compress
    $paused=Invoke-RestMethod -Headers $rh -Method Post -Uri $compactAddr -Body ([Text.Encoding]::UTF8.GetBytes($finish)) -ContentType 'application/json' -TimeoutSec 5
    $held=Invoke-RestMethod -Uri "$newReader/lines/1" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($paused.info.EndsWith('s') -and $held.r0 -eq $five.r0 -and ((Read-FieldGemini) -match 'opens=0 submitted=2 returned=2 continued=2')) 'local pause leaves the answer on the lens without sending the stop command to Gemini'
    function Send-VoicePiece([string]$Action,[int]$Id,[string]$Piece=""){
      $data=@{app=$rh['X-Spare-App'];arg=$Id.ToString()}
      if($Action -eq 'part'){$data.text=$Piece}
      $bytes=[Text.Encoding]::UTF8.GetBytes(($data|ConvertTo-Json -Compress))
      return Invoke-RestMethod -Headers $rh -Method Post -Uri "$newReader/$Action" -Body $bytes -ContentType 'application/json' -TimeoutSec 6
    }
    $beforeJoin=Read-FieldEndpoint 'history_count'
    $draft=Send-VoicePiece part 351 '我是說'
    Assert-FieldTest ($draft.info -eq '00351000100010002p' -and $draft.r0 -eq '我是說') 'first dictation shows local text immediately'
    Start-Sleep -Milliseconds 2350
    $more=Send-VoicePiece part 100351 '現在。'
    Assert-FieldTest ($more.r0 -eq '我是說現在。' -and $more.info -eq '00351000200020003p' -and ((Read-FieldGemini) -match 'submitted=2 returned=2')) 'a 2.35 second pause is not submitted as a question'
    Assert-FieldTest ($beforeJoin -eq (Read-FieldEndpoint 'history_count')) 'unsent pieces remain outside history'
    Start-Sleep -Milliseconds 3200
    $combined=Send-VoicePiece finish 200351
    Assert-FieldTest ($combined.info.EndsWith('w') -and $combined.r0 -eq '我是說現在。') 'end of quiet window sends the whole sentence'
    for($i=0;$i -lt 32;$i++){
      Start-Sleep -Milliseconds 500
      $joined=Invoke-RestMethod -Uri "$newReader/lines/3510001" -Headers $rh -TimeoutSec 5
      if($joined.info.EndsWith('d')){break}
    }
    $replayed=Send-VoicePiece finish 200351
    $timing=@(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService") | Where-Object { $_.Trim().StartsWith('Field timing ') })
    Assert-FieldTest ($timing.Count -eq 1 -and $timing[0].Trim() -match '^Field timing available=true lastPartToCommitMs=(\d+) workMs=(\d+) submitMs=(\d+) sourceTextMs=(\d+) previewMs=(\d+) spareWriteMs=(\d+) finishMs=(\d+) failed=false$') 'timing has numbers and status only'
    $ms=@(1..7 | ForEach-Object { [long]$Matches[$_] })
    Assert-FieldTest ($ms[0] -ge 3200 -and $ms[1] -le $ms[2] -and $ms[2] -le $ms[3] -and $ms[3] -le $ms[4] -and $ms[4] -le $ms[5] -and $ms[4] -le $ms[6]) 'last speech, send, Gemini text, preview, Spare write and completion stay on the same turn'
    Write-Output $timing[0].Trim()
    Assert-FieldTest ($joined.r0 -match '同一個對話' -and $replayed.r0 -eq $joined.r0 -and ((Read-FieldGemini) -match 'opens=0 submitted=3 returned=3 continued=3')) 'a retry does not send a second question'
    $againPermit=Invoke-RestMethod -Uri "$newReader/ready/351" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($againPermit.allow -eq '351') 'automatic follow-up still works after joining pieces'
    $null=Send-VoicePiece part 358 '不要送這一句'
    $null=Send-VoicePiece discard 358
    $late=Send-VoicePiece finish 100358
    Assert-FieldTest ($late.info.EndsWith('e') -and ((Read-FieldGemini) -match 'submitted=3 returned=3')) 'cancelled audio fragments are not sent'
    $null=Send-VoicePiece part 361 '测试。'
    $null=Send-VoicePiece part 100361 '连线。'
    $null=Send-VoicePiece finish 200361
    Start-Sleep -Milliseconds 1100
    $localComplete=Invoke-RestMethod -Uri "$newReader/lines/3610001" -Headers $rh -TimeoutSec 5
    Assert-FieldTest ($localComplete.r0 -eq '隨行已接上眼鏡。' -and ((Read-FieldGemini) -match 'submitted=3 returned=3')) 'local test split by the recognizer stays local'
    $null=Send-VoicePiece part 365 '測試影片標題。'
    $null=Send-VoicePiece finish 100365
    $previewSeen=$false
    $gateBlocked=$false
    for($i=0;$i -lt 45;$i++){
      Start-Sleep -Milliseconds 410
      $video=Invoke-RestMethod -Uri "$newReader/front/3650001" -Headers $rh -TimeoutSec 5
      if($video.info.EndsWith('l') -and $video.r0 -eq '動物園的一天' -and !$previewSeen){
        $previewSeen=$true
        $gateBlocked=(Invoke-RestMethod -Uri "$newReader/ready/365" -Headers $rh -TimeoutSec 5).allow -eq '0'
      }
      if($video.info.EndsWith('d')){break}
    }
    Assert-FieldTest ($previewSeen -and $gateBlocked) 'stable unpunctuated title visible before follow-up is allowed'
    Assert-FieldTest ($video.info.EndsWith('d') -and $video.r0 -eq '動物園的一天，示範頻道') 'no early completion while Gemini Stop is visible'
    Assert-FieldTest ((Invoke-RestMethod -Uri "$newReader/ready/365" -Headers $rh -TimeoutSec 5).allow -eq '365') 'hands-free input only after the Stop control vanishes'
    $null=Send-VoicePiece part 367 '測試長句預覽。'
    $null=Send-VoicePiece finish 100367
    $clauseSeen=$false
    $gateBlocked=$false
    for($i=0;$i -lt 54;$i++){
      Start-Sleep -Milliseconds 300
      $clause=Invoke-RestMethod -Uri "$newReader/front/3670001" -Headers $rh -TimeoutSec 5
      if($clause.info.EndsWith('l') -and $clause.r0 -eq '札幌位於日本北海道，' -and !$clauseSeen){
        $clauseSeen=$true
        $gateBlocked=(Invoke-RestMethod -Uri "$newReader/ready/367" -Headers $rh -TimeoutSec 5).allow -eq '0'
      }
      if($clause.info.EndsWith('d')){break}
    }
    Assert-FieldTest ($clauseSeen -and $gateBlocked) 'stable first clause precedes the period without activating dictation'
    $joined=(0..4 | ForEach-Object { $clause.("r"+$_).Trim() }) -join ''
    Assert-FieldTest ($clause.info.EndsWith('d') -and $joined -ceq '札幌位於日本北海道，可以搭乘列車前往附近車站。') 'the completed answer is not duplicated or clipped'
    Assert-FieldTest ((Invoke-RestMethod -Uri "$newReader/ready/367" -Headers $rh -TimeoutSec 5).allow -eq '367') 'only the complete turn releases hands-free follow-up'
    $null=Invoke-FieldDemo '/new'
    Assert-FieldTest ((Invoke-FieldDemo '日本有下雪嗎？') -ceq '日本有些地區冬季會下雪。') 'the new question, not an older follow-up in the handoff, selects the reply'
    Assert-FieldTest ((Invoke-FieldDemo '我是說現在。') -match '同一個對話') 'follow-up after a new topic stays in the active conversation'
    $null=Read-FieldEndpoint 'history_wipe'
  }finally{
    Invoke-AvdCommand @('shell','settings','delete','secure','enabled_accessibility_services')|Out-Null
    if($enabled -eq 'null'){Invoke-AvdCommand @('shell','settings','delete','secure','accessibility_enabled')|Out-Null}
    else{Invoke-AvdCommand @('shell','settings','put','secure','accessibility_enabled','0')}
    Invoke-AvdCommand @('shell','am','force-stop',$fake)
  }
}finally{
  Invoke-AvdCommand @('forward','--remove',"tcp:$local")
  Invoke-AvdCommand @('shell','am','force-stop',$package)
}
