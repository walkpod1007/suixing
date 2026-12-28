. "$PSScriptRoot\spoken-common.ps1"
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_COARSE_LOCATION')
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_FINE_LOCATION')
Assert-FieldTest ((Read-FieldEndpoint 'routes_on') -match 'value=ready') 'test route provider active'
# Override the disposable AVD's default fix for a reproducible stream of
# Android LocationManager callbacks. No real phone or location is accepted.
$providerNames=@()
$priorMode=Invoke-AvdCommand @('shell','appops','get','com.android.shell','android:mock_location')
$restoreMode='default'
if(($priorMode -join ' ') -match 'MOCK_LOCATION: (\w+)'){$restoreMode=$Matches[1]}
function Send-FixtureLocation([string]$Source,[int]$Accuracy){
  Invoke-AvdCommand @('shell','cmd','location','providers','set-test-provider-location',$Source,'--location','1,1','--accuracy',"$Accuracy")|Out-Null
}
try {
  Invoke-AvdCommand @('shell','appops','set','com.android.shell','android:mock_location','allow')|Out-Null
  foreach($provider in 'gps','fused','network'){
    Invoke-AvdCommand @('shell','cmd','location','providers','add-test-provider',$provider)|Out-Null
    $providerNames+=$provider
    Invoke-AvdCommand @('shell','cmd','location','providers','set-test-provider-enabled',$provider,'true')|Out-Null
  }
  $chat=Ask-Walk 721 '日本有下雪嗎？'
  Assert-FieldTest ($chat.r0.Contains('日本') -and (Read-FieldGemini).Contains('submitted=1 returned=1')) 'one completed Gemini question'
  Assert-Resume 721
  $prompt=Ask-Walk 722 '我想要導航'
  Assert-FieldTest ($prompt.r1.Contains('去哪裡')) 'voice enters destination prompt from a conversation'
  Assert-Resume 722
  $name=Ask-Walk 723 '台北車站'
  Assert-FieldTest ($name.r0.Contains('台北車站') -and $name.r2.Contains('確認規劃')) 'bare spoken place, no phone input'
  Assert-Resume 723
  $changed=Ask-Walk 724 '改去示範公園'
  Assert-FieldTest ($changed.r0.Contains('示範公園') -and !$changed.r0.Contains('台北車站')) 'replace the place by voice'
  Assert-Resume 724
  $cancel=Ask-Walk 725 '取消導航'
  Assert-FieldTest ($cancel.r0.Contains('取消')) 'cancel before any location or external search'
  $stale=Ask-Walk 726 '確認規劃'
  Assert-FieldTest ($stale.r0.Contains('還沒有')) 'discarded agreement cannot be replayed'
  Wait-Walk IDLE 0 'false'
  Assert-FieldTest ((Read-FieldGemini) -match 'submitted=1 returned=1 .*saved=1') 'no navigation speech in model history'
  # A fresh AVD has no companion grant. Bring the app to the foreground to test
  # the same visible, while-in-use GPS service as a paired phone.
  Start-FieldDemo
  $direct=Ask-Walk 727 'Gemini，幫我導航到|示範公園。'
  Assert-FieldTest ($direct.r0.Contains('示範公園') -and $direct.r2.Contains('確認規劃')) 'combined utterance, one prompt'
  Assert-Resume 727
  Wait-Walk IDLE 0 'false'
  $waiting=Ask-Walk 728 '確認規劃' 'l'
  Assert-FieldTest ($waiting.r1.Contains('定位') -and (Read-WalkCard 'ready/728').allow -eq '0') 'no listening during location lookup'
  Wait-Walk LOCATING 0 'true'
  $null=Send-WalkPhrase 'commit' 100728
  function Wait-LocationLabel([string]$Label){
    for($p=0;$p -lt 12;$p++){
      $packet=Read-WalkCard 'front/7280001'
      if($packet.r2.Contains($Label)){return $packet}
      Start-Sleep -Milliseconds 225
    }
    $meter=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")|Select-String 'Field fixes') -join ' '
    throw "Expected $Label during fixture. $(Get-WalkState) $meter $($packet.r0) $($packet.r1) $($packet.r2) $($packet.r3) $($packet.info)"
  }
  Assert-FieldTest ((Read-FieldEndpoint 'fixture_fix_old') -match 'queued') 'queue synthetic stale observation'
  $bad=Wait-LocationLabel '新的位置'
  Assert-FieldTest ($bad.r2.Contains('新的位置') -and $bad.r3.Contains('已等')) 'expired fix never plans, next update is visible on the same voice ticket'
  Send-FixtureLocation 'network' 101
  Assert-FieldTest ((Wait-LocationLabel '101 公尺').r2.Contains('101 公尺')) 'very poor accuracy visible without a turn'
  Send-FixtureLocation 'fused' 38
  $partial=Wait-LocationLabel '38 公尺'
  Assert-FieldTest ($partial.r2.Contains('38 公尺') -and $partial.r2.Contains('核對起點')) 'live uncertainty measured, no first arrow'
  Get-FieldScreen 'spoken-acquiring'
  Wait-Walk LOCATING 0 'true'
  Start-Sleep -Milliseconds 2890
  Send-FixtureLocation 'gps' 38
  $ready=Wait-Card 728
  Assert-FieldTest ($ready.r1.Contains('示範公園') -and $ready.r2.Contains('公尺') -and $ready.r4.Contains('開始步行')) 'distance and start prompt on the same lens ticket'
  Wait-Walk READY 1 'false'
  Assert-FieldTest ($ready.r3.Contains('38 公尺') -and $ready.r3.Contains('待定位穩定')) 'estimated start explicitly labeled'
  Assert-FieldTest ((Read-WalkCard 'hud/770').r1.Contains('概略起點')) 'coarse preview cannot show a confident first direction'
  Get-FieldScreen 'spoken-preview'
  Assert-Resume 728
  $guidance=Ask-Walk 729 '開始步行' 'n'
  Wait-Walk GUIDING 1 'true'
  Send-FixtureLocation 'gps' 38
  Start-Sleep -Milliseconds 360
  $weak=Read-WalkCard 'hud/772'
  Assert-FieldTest ($weak.r2.Contains('38 公尺') -and $weak.r1.Contains('暫停') -and $weak.info.EndsWith('n')) 'weak signal after confirmation cannot advance directions'
  Send-FixtureLocation 'fused' 6
  for($j=0;$j -lt 18;$j++){
    Start-Sleep -Milliseconds 350
    $mark=Read-WalkCard ("hud/"+(9500+$j*4))
    if($mark.r1 -eq '右轉'){break}
  }
  Assert-FieldTest ($mark.r1 -eq '右轉' -and $mark.r2.Contains('120') -and $mark.r3.Contains('示範路')) 'live arrow and road, no phone tap'
  $quality=Read-WalkCard 'hud/774'
  Assert-FieldTest ($quality.r3.Contains('誤差約 6 m')) 'walk progress includes the estimate from this turn'
  Send-FixtureLocation 'network' 92
  Start-Sleep -Milliseconds 200
  Assert-FieldTest ((Read-WalkCard 'hud/780').r1.Contains('右轉')) 'a weaker second provider cannot blink out a fresh fused arrow'
  Get-FieldScreen 'spoken-walk'
  $null=Read-FieldEndpoint 'fixture_fix_speed'
  Start-Sleep -Milliseconds 150
  Assert-FieldTest ((Read-WalkCard 'hud/776').r2.Contains('移動速度過快')) 'pause directions on excess speed'
  Start-Sleep -Milliseconds 900
  Send-FixtureLocation 'fused' 6
  Start-Sleep -Milliseconds 320
  Assert-FieldTest ((Read-WalkCard 'hud/774').r1.Contains('右轉')) 'return to route without a second request'
  Start-Sleep -Milliseconds 8350
  $expired=Read-WalkCard 'hud/784'
  Assert-FieldTest ($expired.r1.Contains('暫停') -and $expired.r2 -notmatch '120' -and $expired.info -match '^000000000') 'eight seconds without a fresh fix removes the arrow'
  Send-FixtureLocation 'gps' 7
  Start-Sleep -Milliseconds 300
  Assert-FieldTest ((Read-WalkCard 'hud/788').r1.Contains('右轉')) 'fresh position after stale data resumes the same trip'
  $end=Ask-Walk 730 '結束導航'
  Wait-Walk IDLE 1 'false'
  Assert-FieldTest ($end.r0.Contains('已停止') -and (Read-FieldGemini) -match 'submitted=1 returned=1 .*saved=1') 'voice stop releases GPS, navigation bypasses Gemini'
  $follow=Ask-Walk 731 '我是說現在。'
  Assert-FieldTest ($follow.r0.Contains('同一個對話') -and (Read-FieldGemini) -match 'submitted=2 returned=2 continued=1 saved=2') 'resume the original Gemini conversation'
  Assert-Resume 731
  Start-FieldDemo
  $null=Ask-Walk 732 '導航到示範公園'
  $null=Ask-Walk 733 '確認規劃' 'l'
  Wait-Walk LOCATING 1 'true'
  Send-FixtureLocation 'network' 95
  $lost=Wait-Card 733 'e' 203
  Assert-FieldTest (($lost.r0+$lost.r1+$lost.r2).Contains('45 秒')) 'bounded location timeout with reason'
  Wait-Walk IDLE 1 'false'
  Assert-FieldTest ((Get-WalkState).Contains('status=no_fix')) 'unusable radius never starts an extra Routes request'
  Get-FieldScreen 'spoken-timeout'
} finally {
  try{
    foreach($provider in $providerNames){Invoke-AvdCommand @('shell','cmd','location','providers','remove-test-provider',$provider)|Out-Null}
  }finally{Invoke-AvdCommand @('shell','appops','set','com.android.shell','android:mock_location',$restoreMode)|Out-Null}
  $null=Read-FieldEndpoint 'routes_off'
}
