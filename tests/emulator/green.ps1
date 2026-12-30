# Only run on the disposable test AVD. All content below is artificial.
if($package -cne 'com.dog3c.fielddemo' -or $Serial -notmatch '^emulator-\d+$' -or
    (Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1'){throw 'Emulator only'}
$movieReader=$headers.Clone()
$movieReader['X-Spare-App']='dev.fixture.field'
function Send-MovieInput([string]$Path,[int]$Number,[string]$Words=''){
  $payload=@{app='dev.fixture.field';arg=$Number.ToString()}
  if($Words){$payload.text=$Words}
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Path" -Headers $movieReader -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))) -TimeoutSec 18
}
function Read-MoviePanel([string]$Name){
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Name" -Headers $movieReader -TimeoutSec 6
}
function Stop-MovieHome {
  $tree=Get-ToolTree
  $node=$tree.SelectSingleNode("//node[@package='$package' and starts-with(@text,'停止錄影') and @clickable='true' and @enabled='true']")
  if(!$node){throw 'No Home stop control'}
  $n=[regex]::Matches($node.bounds,'\d+')
  $x=[math]::Floor(([int]$n[0].Value+[int]$n[2].Value)/2)
  $y=[math]::Floor(([int]$n[1].Value+[int]$n[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$x","$y")|Out-Null
}
$null=Read-FieldEndpoint 'movie_reset'
Start-ToolUI '3'
Get-FieldScreen 'home'
Press-ToolButton '開始透明錄影'
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'idle_0') 'not recording before first approval'
Press-ToolButton '取消'
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'idle_0') 'cancel leaves recorder off'
Press-ToolButton '開始透明錄影'
Press-ToolButton '開始錄影'
Start-Sleep -Milliseconds 420
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'start from home, never replay old answers'
$null=Send-MovieInput 'part' 833 '未提交的草稿'
$null=Send-MovieInput 'discard' 833
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'no draft in the Gallery'
$null=Send-MovieInput 'part' 834 '測試連線'
$null=Send-MovieInput 'commit' 100834
Start-Sleep -Milliseconds 850
$answer=Read-MoviePanel 'front/8340001'
Assert-FieldTest ($answer.r0.Contains('隨行已接上眼鏡')) 'committed question and response'
Get-FieldScreen 'active'
$null=Send-MovieInput 'part' 835 '開始英文翻譯'
$start=Send-MovieInput 'commit' 100835
Assert-FieldTest ($start.info.EndsWith('b')) 'voice starts translation during filming'
Start-Sleep -Milliseconds 730
$words=Send-MovieInput 'pad' 400100835 'Where is the train station?'
Assert-FieldTest ($words.info.EndsWith('b') -and ($words.r0+$words.r1+$words.r2+$words.r3).Contains('站')) 'bilingual subtitle'
Start-Sleep -Milliseconds 1200
$null=Send-MovieInput 'seal' 835
Get-FieldScreen 'translation'
$null=Invoke-FieldDemo '測試連線'
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_6\b') 'native Spare question and answer recorded too'
$galleryLink=[Net.Sockets.TcpClient]::new('127.0.0.1',[int]$local)
try{
  $stream=$galleryLink.GetStream();$stream.ReadTimeout=5000
  $req=[Text.Encoding]::ASCII.GetBytes(("GET /v1/spare/events HTTP/1.1"+[Environment]::NewLine+"Host: 127.0.0.1:$port"+[Environment]::NewLine+"Authorization: Bearer $cred"+[Environment]::NewLine+[Environment]::NewLine))
  $stream.Write($req,0,$req.Length)
  $buf=New-Object byte[] 2048;$n=$stream.Read($buf,0,$buf.Length)
  Assert-FieldTest ([Text.Encoding]::UTF8.GetString($buf,0,$n).Contains("200 OK")) 'Spare event stream'
  $navHeaders=$headers.Clone();$navHeaders['X-Spare-App']='test.nav'
  $null=Invoke-FieldDemo '測試導航箭頭'
  Start-Sleep -Milliseconds 550
  $before=Read-FieldEndpoint 'movie_status'
  $arrow=Invoke-RestMethod -Uri "$base/v1/spare/app/turn/97" -Headers $navHeaders -TimeoutSec 5
  Assert-FieldTest ($arrow.dir -eq '3' -and $before -ne (Read-FieldEndpoint 'movie_status')) 'standalone navigation arrow recorded'
  Get-FieldScreen 'arrow'
}finally{
  $null=Read-FieldEndpoint 'stopdemo'
  $galleryLink.Close()
}
Stop-MovieHome
Wait-FieldMovie 1
Assert-FieldTest ((Read-FieldEndpoint 'movie_receipt') -match 'value=same') 'album receipt still points at this private copy, no duplicate publish'
Get-FieldMovie 'home-alpha' 'mov'
Get-FieldScreen 'saved'
$file=Invoke-AvdCommand @('shell','ls','-1t','/sdcard/Movies/隨行')|Where-Object {$_ -match '^Suixing-alpha_[0-9]{13}_[a-f0-9]{8}\.mov$'}|Select-Object -First 1
if(!$file){throw 'Missing Movies/隨行 album file'}
Invoke-AvdCommand @('pull',"/sdcard/Movies/隨行/$file","$Screens\album-alpha.mov") | Out-Null
Assert-FieldTest ((Get-FileHash "$Screens\home-alpha.mov").Hash -ceq (Get-FileHash "$Screens\album-alpha.mov").Hash) 'gallery matches private replay byte for byte'
$rows=Invoke-AvdCommand @('shell','content','query','--uri','content://media/external/video/media','--projection','_display_name:is_pending:relative_path:mime_type')
Assert-FieldTest ($rows -match ([regex]::Escape($file)+'.*is_pending=0.*Movies/隨行/.*video/quicktime')) 'system media library indexes the finished video'
Press-ToolButton '我的影片'
Get-FieldScreen 'library'
Press-ToolButton '預覽' 1
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('格紋預覽')) 'alpha player defaults to transparent checkerboard'
Press-ToolButton '切換底色'
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('深色預覽')) 'dark preview'
Press-ToolButton '切換底色'
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('淺色預覽')) 'light preview'
Press-ToolButton '重播'
Press-ToolButton '完成'
Test-FieldMovieExport 'home-alpha' '透明綠字' 'mov'
Invoke-AvdCommand @('shell','input','swipe','516','560','516','1720','360')|Out-Null
Start-Sleep -Milliseconds 600
Press-ToolButton '白字綠幕'
Press-ToolButton '製作 10 秒示範影片'
Wait-FieldMovie 2
Get-FieldMovie 'green-demo'
Press-ToolButton '黑底綠字'
Press-ToolButton '製作 10 秒示範影片'
Wait-FieldMovie 3
Get-FieldMovie 'black-demo'
Invoke-AvdCommand @('shell','input','keyevent','KEYCODE_BACK')|Out-Null
Start-Sleep -Milliseconds 480
Press-ToolButton '開始透明錄影'
Assert-FieldTest ((Read-FieldEndpoint 'movie_status') -match 'record_0') 'a later tap starts immediately'
Stop-MovieHome
Wait-FieldMovie 3
Assert-FieldTest ((Get-ToolTree).OuterXml.Contains('未收到畫面')) 'empty recordings explain why no file exists'
