. "$PSScriptRoot\spoken-common.ps1"
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_COARSE_LOCATION')
Invoke-AvdCommand @('shell','pm','grant',$package,'android.permission.ACCESS_FINE_LOCATION')
Assert-FieldTest ((Read-FieldEndpoint 'routes_on') -match 'value=ready') 'test route provider active'
try {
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
  Invoke-AvdCommand @('emu','geo','fix','1','1','12','10','1')|Out-Null
  $ready=Wait-Card 728
  Assert-FieldTest ($ready.r1.Contains('示範公園') -and $ready.r2.Contains('公尺') -and $ready.r4.Contains('開始步行')) 'distance and start prompt on the same lens ticket'
  Wait-Walk READY 1 'false'
  Get-FieldScreen 'spoken-preview'
  Assert-Resume 728
  $guidance=Ask-Walk 729 '開始步行' 'n'
  Wait-Walk GUIDING 1 'true'
  Invoke-AvdCommand @('emu','geo','fix','1','1','12','10','1')|Out-Null
  for($j=0;$j -lt 18;$j++){
    Start-Sleep -Milliseconds 350
    $mark=Read-WalkCard ("hud/"+(9500+$j*4))
    if($mark.r1 -eq '右轉'){break}
  }
  Assert-FieldTest ($mark.r1 -eq '右轉' -and $mark.r2.Contains('120') -and $mark.r3.Contains('示範路')) 'live arrow and road, no phone tap'
  Get-FieldScreen 'spoken-walk'
  $end=Ask-Walk 730 '結束導航'
  Wait-Walk IDLE 1 'false'
  Assert-FieldTest ($end.r0.Contains('已停止') -and (Read-FieldGemini) -match 'submitted=1 returned=1 .*saved=1') 'voice stop releases GPS, navigation bypasses Gemini'
  $follow=Ask-Walk 731 '我是說現在。'
  Assert-FieldTest ($follow.r0.Contains('同一個對話') -and (Read-FieldGemini) -match 'submitted=2 returned=2 continued=1 saved=2') 'resume the original Gemini conversation'
  Assert-Resume 731
} finally {
  $null=Read-FieldEndpoint 'routes_off'
}
