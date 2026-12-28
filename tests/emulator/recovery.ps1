# This script is sourced only from run.ps1 on the isolated Gemini fixture.
if(!$RecoveryOnly -or !$GeminiOnly){throw 'Use run.ps1 -RecoveryOnly'}
. "$PSScriptRoot\spoken-common.ps1"
function Test-InterruptedDraft {
  # Navigation inside an activity need not change the window ID. After the
  # editor has been filled, switch the last user row before the Send click.
  Send-FixtureAction 'swap_on_input'
  $blocked=Invoke-FieldDemo '繼續聊日本。'
  $after=Read-FieldGemini
  Assert-FieldTest ($blocked -match '沒有送出' -and $after -match 'submitted=1 returned=1' -and $after -match 'saved=1 ') "no send into a changed thread ($after)"
  Send-FixtureAction 'restore_window'
  Send-FixtureAction 'swap_reply'
  $blocked=Invoke-FieldDemo '換個地方看雪。'
  Assert-FieldTest ($blocked -match '沒有送出' -and (Read-FieldGemini) -match 'submitted=1 returned=1') 'same question with a different completed reply is a different thread'
  Send-FixtureAction 'restore_window'
  Send-FixtureAction 'swap_after_input'
  $lateSwap=Invoke-FieldDemo '輸入後才換串。'
  $afterAnimation=Read-FieldGemini
  Assert-FieldTest ($lateSwap -match '沒有送出' -and $afterAnimation -match 'submitted=1 returned=1') "a delayed thread switch cancels Send ($afterAnimation)"
  Send-FixtureAction 'restore_window'
  Send-FixtureAction 'leave_on_input'
  $blocked=Invoke-FieldDemo '輸入到一半離開。'
  $left=Read-FieldGemini
  # Android may retire the old window before our last check or reject the
  # actual click. Both statuses must match the message and retain the draft.
  $changed=$blocked -match '沒有送出' -and $left -match 'result=before_send '
  $rejected=$blocked -match '未送出這句' -and $left -match 'result=not_sent '
  Assert-FieldTest (($changed -or $rejected) -and $left -match 'submitted=1 returned=1' -and $left -match 'saved=1 ') "leaving before the click reports an unsent draft ($left)"
  Send-FixtureAction 'restore_window'
  Assert-FieldTest ((Invoke-FieldDemo '不要蓋掉草稿。') -match '未傳送的內容' -and (Read-FieldGemini) -match 'submitted=1 returned=1') 'a pending draft stays under user control'
  Send-FixtureAction 'drop_draft'
}
function Test-ConversationRecovery {
  $snow='日本有下雪嗎？'
  $later='我是說現在。'
  $same='同一個對話，問的是日本目前有沒有下雪。'
  $first=Invoke-FieldDemo $snow
  Assert-FieldTest ($first -ceq '日本有些地區冬季會下雪。') 'start a synthetic daily thread'
  $original=Read-FieldGemini
  Assert-FieldTest ($original -match 'submitted=1 returned=1' -and $original -match 'saved=1 ') 'first receipt archived once'

  # Reuse one thread and one saved receipt across all four interruptions.
  # Do not rebuild, relaunch or clear the mock chat between repetitions.
  for($trial=1;$trial -le $RecoveryRepeats;$trial++){
    Write-Host "Interruption group $trial of $RecoveryRepeats"
    Test-InterruptedDraft
  }
  Send-FixtureAction 'refuse_send'
  $refused=Invoke-FieldDemo '模擬 Android 拒絕傳送。'
  $afterRefusal=Read-FieldGemini
  Assert-FieldTest ($refused -match '未送出這句' -and $afterRefusal -match 'result=not_sent ' -and $afterRefusal -match 'submitted=1 returned=1' -and $afterRefusal -match 'saved=1 ') "rejected click never retried ($afterRefusal)"
  Assert-FieldTest ((Invoke-FieldDemo '保留未送出的句子。') -match '未傳送的內容' -and (Read-FieldGemini) -match 'submitted=1 returned=1') 'rejected click leaves the draft in place'
  Send-FixtureAction 'drop_draft'
  Assert-FieldTest ((Invoke-FieldDemo '繼續剛才的話題' 'listen') -match '請說' -and (Read-FieldGemini) -match 'submitted=1 returned=1') 'the resume cue never creates a Gemini turn'
  Assert-FieldTest ((Invoke-FieldDemo $later) -ceq $same) 'the original receipt still permits a follow-up'

  if($RecoveryRepeats -gt 1){
    $result=Read-FieldGemini
    Assert-FieldTest ($result -match 'submitted=2 returned=2 ' -and $result -match 'saved=2 ') "only two requested turns despite $($RecoveryRepeats*4) interruptions ($result)"
  }

  # The next submit is accepted, then the foreground app changes before
  # the prompt is mounted. Recover its receipt, never retry the question.
  $null=Read-FieldEndpoint 'history_wipe'
  Send-FixtureAction 'leave_after_send'
  $lost=Invoke-FieldDemo $snow
  Assert-FieldTest ($lost -match '離開 Gemini' -and (Read-FieldEndpoint 'history_count') -match 'value=0\b') 'no answer archived on a foreground interruption'
  Assert-FieldTest ((Read-FieldGemini) -match 'submitted=3 returned=2') 'unconfirmed send never resubmitted'
  Send-FixtureAction 'restore_window'
  Assert-FieldTest ((Invoke-FieldDemo $later) -ceq $same) 'resume at the matching first prompt after interruption'
  Assert-FieldTest ((Read-FieldGemini) -match 'submitted=4 returned=3' -and (Read-FieldEndpoint 'history_day') -match 'value=named_1') 'recovered the original part and verified its name'

  # A late textual result with a rich card and a Stop button must take
  # priority over the empty-card hint, even if a footer is already mounted.
  $late=Invoke-FieldDemo '圖卡文字晚到。' 'listen'
  Assert-FieldTest ($late -ceq '晚到的答案，札幌正在下雪。') 'no early fallback while a rich reply is generating'
  $saved=Read-FieldEndpoint 'history_count'
  Assert-FieldTest ($saved -match 'value=2\b') 'only the two completed exchanges were archived'
  $clock=[Diagnostics.Stopwatch]::StartNew()
  $visual=Invoke-FieldDemo '只回天氣圖卡。' 'listen'
  Assert-FieldTest ($visual -match '圖卡' -and $visual -match '文字' -and $visual -notmatch '按鈕|複製|模擬地圖' -and $clock.Elapsed.TotalSeconds -lt 20) 'finished visual without accessible text gives a bounded notice'
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -ceq $saved) 'the notice is never saved as a Gemini answer'
  Send-FixtureAction 'blank_window'
  Assert-FieldTest ((Invoke-FieldDemo $later) -ceq $same) 'visual receipt reopens the exact same thread'
  $lens=Ask-Walk 601 '圖卡有操作按鈕。'
  $notice=$lens.r0+$lens.r1+$lens.r2+$lens.r3+$lens.r4
  Assert-FieldTest ($notice -match '圖卡' -and $notice -match '文字' -and $notice -notmatch '開啟模擬地圖|複製|按鈕') 'a clickable card label is never a spoken answer'
  Assert-Resume 601
  $next=Ask-Walk 602 $later
  # Empty rows are transmitted as a single ASCII space. Compare all five rows.
  $rendered=($next.r0+$next.r1+$next.r2+$next.r3+$next.r4).TrimEnd(' ')
  Assert-FieldTest ($rendered -ceq $same) "full-screen follow-up after a visual only ($($next.info))"
  Assert-Resume 602
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=4\b' -and (Read-FieldGemini) -match 'submitted=9 ') 'two interfaces, no invisible retransmits or fake history'

  # The very first exchange after a cold start can also be media-only.
  $null=Read-FieldEndpoint 'history_wipe'
  $graphic=Invoke-FieldDemo '只回天氣圖卡。' 'listen'
  Assert-FieldTest ($graphic -match '沒有可讀文字' -and (Read-FieldEndpoint 'history_day') -match 'value=named_1') 'a graphic-only opening still has a verified title'
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=0\b') 'no made-up first answer'
  Send-FixtureAction 'blank_window'
  $spoken=Invoke-FieldDemo '請用文字說明。' 'listen'
  Assert-FieldTest ($spoken -ceq '剛才的圖卡顯示札幌有雪。') 'ask for a text explanation after reopening a card-only conversation'
  Assert-FieldTest ((Read-FieldEndpoint 'history_count') -match 'value=1\b' -and (Read-FieldGemini) -match 'submitted=11 ') 'the user requested a single new explanation'
  $window=Read-FieldEndpoint 'history_window'
  Assert-FieldTest ($window -match 'value=window_verified') "nine dates, exact seven-day expiry, page order, phone-only entries and fresh start ($window)"
}
try{Test-ConversationRecovery}finally{$null=Read-FieldEndpoint 'history_wipe'}
