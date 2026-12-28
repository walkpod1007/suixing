# Real Android lifecycle, synthetic dictation and a local walking provider.
# Never run on a physical device or with production keys.
if($package -cne 'com.dog3c.fielddemo' -or $fake -cne 'com.dog3c.fielddemotest' -or
   $Serial -notmatch '^emulator-\d+$' -or (Invoke-AvdCommand @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1'){throw 'Emulator only'}
$glasses=$headers.Clone()
$glasses['X-Spare-App']='dev.fixture.field'
function Read-WalkCard([string]$Path){
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Path" -Headers $glasses -TimeoutSec 8
}
function Send-WalkPhrase([string]$Operation,[int]$Number,[string]$Phrase=''){
  $payload=@{app=$glasses['X-Spare-App'];arg="$Number"}
  if($Phrase){$payload.text=$Phrase}
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Operation" -Headers $glasses -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))) -TimeoutSec 12
}
function Get-WalkState {
  (Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field walk') -join ''
}
function Wait-Card([int]$Id,[string]$Kind='d',[int]$Tries=35){
  for($j=0;$j -lt $Tries;$j++){
    $r=Read-WalkCard ("front/"+(10000*$Id+1))
    if($r.info.EndsWith($Kind)){return $r}
    if($r.info.EndsWith('e')){break}
    Start-Sleep -Milliseconds 250
  }
  throw "Wanted $Kind on $Id. Got $($r.info) $($r.r0) $($r.r1) $(Get-WalkState)"
}
function Ask-Walk([int]$Id,[string]$Line,[string]$Kind='d'){
  $chunks=$Line.Split('|')
  for($k=0;$k -lt $chunks.Count;$k++){
    $draft=Send-WalkPhrase 'part' ($Id+100000*$k) $chunks[$k]
    if(!$draft.info.EndsWith('p')){throw "Draft rejected: $($draft.info)"}
  }
  $null=Send-WalkPhrase 'commit' ($Id+100000*$chunks.Count)
  return Wait-Card $Id $Kind
}
function Assert-Resume([int]$Id){
  Assert-FieldTest ((Read-WalkCard "ready/$Id").allow -eq "$Id" -and (Read-WalkCard "ready/$Id").allow -eq '0') "exactly one automatic follow-up on $Id"
}
function Wait-Walk([string]$State,[int]$Calls,[string]$Location){
  for($t=0;$t -lt 30;$t++){
    $status=Get-WalkState
    if($status -match "state=$State .*apiCalls=$Calls gps=$Location"){return}
    Start-Sleep -Milliseconds 225
  }
  throw "Expected $State, calls $Calls, GPS $Location. Saw $status"
}
