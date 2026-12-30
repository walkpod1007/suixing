# Shared by the screen tests on a disposable virtual device only.
if($package -cne 'com.dog3c.fielddemo' -or $Serial -notmatch '^emulator-[0-9]+$'){throw 'Emulator only'}
function Wait-FieldMovie([int]$N){
  for($i=0;$i -lt 80;$i++){
    $report=Read-FieldEndpoint 'movie_status'
    if($report.Contains('idle_')){break}
    Start-Sleep -Milliseconds 325
  }
  Assert-FieldTest ($report -match ("idle_"+$N+'\b')) "expected $N complete movie(s) $report"
}
function Get-FieldMovie([string]$Name,[ValidateSet('mp4','mov')][string]$Format='mp4'){
  if(!$Screens){return}
  # A short-lived shell stream can drop the last packets on Windows. Let
  # adbd finish the file first, then use its binary sync protocol and a hash.
  $remote='/data/local/tmp/suixing-'+[guid]::NewGuid().ToString('N')+'.'+$Format
  try{
    $digest=Invoke-AvdCommand @('shell',"umask 077; content read --uri content://$package.test/movie > $remote && sha256sum $remote")
    Invoke-AvdCommand @('pull',$remote,"$Screens\$Name.$Format") | Out-Null
    $check=(Get-FileHash -Algorithm SHA256 -LiteralPath "$Screens\$Name.$Format").Hash
    Assert-FieldTest ($digest -match ('^'+$check+'\s')) "intact replay $Name"
  }finally{
    Invoke-AvdCommand @('shell','rm','-f',$remote) | Out-Null
  }
  $file=Get-Item -LiteralPath "$Screens\$Name.$Format"
  Assert-FieldTest ($file.Length -gt 1600) "playable test output $Name"
}

function Test-FieldMovieExport([string]$Reference,[ValidateSet("透明綠字","黑底綠字")][string]$Style,[ValidateSet("mov","mp4")][string]$Format){
  # Choose Android's document destination in the disposable AVD. This file can
  # contain only synthetic subtitles. Compare it with the original byte for byte.
  Press-ToolButton '匯出' 2
  Start-Sleep -Milliseconds 1000
  $tree=Get-ToolTree
  $save=$tree.SelectSingleNode("//node[contains(@package,'documentsui') and @enabled='true' and @clickable='true' and (contains(@resource-id,'button1') or @text='SAVE' or @text='Save' or @text='儲存')]")
  if(!$save){throw ('System save button not found: '+(($tree.SelectNodes("//node[@clickable='true']")|ForEach-Object {$_.'resource-id'+'  '+$_.text}) -join ', '))}
  $points=[regex]::Matches($save.bounds,'\d+')
  $sx=[math]::Floor(([int]$points[0].Value+[int]$points[2].Value)/2)
  $sy=[math]::Floor(([int]$points[1].Value+[int]$points[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$sx","$sy")|Out-Null
  Start-Sleep -Milliseconds 1300
  $actual=Invoke-AvdCommand @('shell','ls','-1t','/sdcard/Download')|Where-Object {$_ -match ('^隨行-'+$Style+'-\d{8}-\d{6}\.'+$Format+'$')} |Select-Object -First 1
  if(!$actual){throw 'Expected a new replay in temporary emulator Download directory'}
  Invoke-AvdCommand @('pull',"/sdcard/Download/$actual","$Screens\export-check.$Format") | Out-Null
  Assert-FieldTest ((Get-FileHash -LiteralPath "$Screens\export-check.$Format").Hash -ceq (Get-FileHash -LiteralPath "$Screens\$Reference.$Format").Hash) "exported $Format matches local replay"
}
