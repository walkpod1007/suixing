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
function Get-FieldMovie([string]$Name){
  if(!$Screens){return}
  & $Adb -s $Serial exec-out content read --uri "content://$package.test/movie" > "$Screens\$Name.mp4"
  if($LASTEXITCODE -ne 0){throw "Movie output failed"}
  $file=Get-Item -LiteralPath "$Screens\$Name.mp4"
  Assert-FieldTest ($file.Length -gt 1600) "playable test output $Name"
}
