# Only called by run.ps1 after verifying the disposable Android emulator.
$intHeaders=$headers.Clone()
$intHeaders['X-Spare-App']='dev.fixture.talk'
function Invoke-InterpretSegment([string]$Operation,[int]$Tag,[string]$Voice=''){
  $payload=@{app=$intHeaders['X-Spare-App'];arg=$Tag.ToString()}
  if($Voice){$payload.text=$Voice}
  Invoke-RestMethod -Uri "$base/v1/spare/app/$Operation" -Method Post -Headers $intHeaders -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))) -TimeoutSec 17
}
function Start-LensInterpretation([int]$Key,[string]$Trigger){
  $first=Invoke-InterpretSegment 'part' $Key $Trigger
  Assert-FieldTest ($first.info.EndsWith('p')) 'local interpreting trigger recognized'
  $next=Invoke-InterpretSegment 'commit' (100000+$Key)
  Assert-FieldTest ($next.info.EndsWith('b') -and $next.r0.Contains('繁中')) "continuous glasses mode for $Trigger"
  return $next
}
function Read-InterpretWords($Message){
  return (@($Message.r0,$Message.r1,$Message.r2,$Message.r3) -join '').Trim()
}
function Test-InterpretedText([int]$Order,[int]$Key,[string]$Text,[string]$Pattern){
  $tag=400000000+$Order*100000+$Key
  $t=[Diagnostics.Stopwatch]::StartNew()
  $reply=Invoke-InterpretSegment 'pad' $tag $Text
  $t.Stop()
  $s=Read-InterpretWords $reply
  Write-Host "Offline example in $($t.ElapsedMilliseconds) ms  $s"
  Assert-FieldTest ($reply.tag -eq "$tag" -and $reply.info.Substring(5,4) -eq $Order.ToString('D4') -and $reply.info.EndsWith('b')) 'monotone reply to wearable dictation'
  Assert-FieldTest ($s -match $Pattern) "translation contains $Pattern"
  foreach($row in @($reply.r0,$reply.r1,$reply.r2,$reply.r3,$reply.r4)){
    if([Text.Encoding]::UTF8.GetByteCount($row) -gt 63){throw 'Frame width exceeded'}
  }
  return $reply
}
$jp=Start-LensInterpretation 871 '開始日文翻譯'
Assert-FieldTest ($jp.r0 -match '日文') 'Japanese source'
$one=Test-InterpretedText 1 871 'すみません、東京駅はどこですか？' '東京.*站.*哪'
$repeat=Invoke-InterpretSegment 'pad' 400100871 'すみません、東京駅はどこですか？'
Assert-FieldTest ($one.info -ceq $repeat.info -and $one.r2 -ceq $repeat.r2) 'recognition replay is idempotent'
$second=Test-InterpretedText 2 871 'この近くにコンビニはありますか？' '附近.*便'
$ignored=Test-InterpretedText 3 871 '打開相機' '未辨認出日文'
$inactive=Invoke-InterpretSegment 'seal' 871
Assert-FieldTest ($inactive.info.EndsWith('z') -and $inactive.r0.Contains('翻譯')) 'crown exits interpreter'
$english=Start-LensInterpretation 872 '開始英文翻譯'
Assert-FieldTest ($english.r0 -match '英文') 'English source'
$e1=Test-InterpretedText 1 872 'Excuse me, where is the nearest train station?' '最近.*站'
$e2=Test-InterpretedText 2 872 'Could you please speak more slowly?' '慢'
$switched=Invoke-InterpretSegment 'pad' 400300872 '切換到日文'
Assert-FieldTest ($switched.r0.Contains('日文') -and $switched.info.EndsWith('b')) 'switch without a new conversation'
$jp3=Test-InterpretedText 4 872 '次の電車は何時に出発しますか？' '幾點.*出發'
$finished=Invoke-InterpretSegment 'pad' 400500872 '結束翻譯'
Assert-FieldTest ($finished.info.EndsWith('z')) 'speech exits interpreter'
$counts=(Invoke-AvdCommand @('shell','dumpsys','activity','service',"$package/.LinkService")) -join ' '
Assert-FieldTest ($counts -match 'interpreter active=false language= translated=5 skipped=1' -and $counts -match 'android=0') 'no Android command or duplicate sentence execution'
Assert-FieldTest ($counts -match 'submitted=0 returned=0') 'no Gemini prompt'
# Additional public travel phrases exercise the embedded language models. Do
# not compare exact wording when multiple translations are acceptable.
$travel=Start-LensInterpretation 876 '開始日文翻譯'
$jpPhrases=@('いくらですか？','ゆっくり話してください。','一番近い駅はどこですか？','カードで支払えますか？','明日は雨が降ります。','この電車は京都に行きますか？','二人分お願いします。','バスは午後3時に出発します。')
$enPhrases=@('How much is this?','Where can I buy a ticket?','Will it rain tomorrow?','Can I pay by card?','The next train leaves at 3:30.','There are two seats left.','This bus does not go to the airport.','Could you tell me where to change trains?')
function Check-TravelWords([int]$Order,[string]$Original){
  $part=Invoke-InterpretSegment 'pad' (400000876+100000*$Order) $Original
  $joined=Read-InterpretWords $part
  Write-Host ("Travel phrase: "+$joined)
  $meaning=@{
    1='多少錢';3='近.*車站';4='可以刷卡';5='明天.*雨';6='京都';7='兩人份';8='下午.*3點'
    10='多少錢';11='票';12='明天.*雨';13='可以刷卡';14='3點半|3:30';15='兩個座位';16='不.*機場';17='換.*車'
    18='不能刷信用卡';19='不能付現';21='不能刷信用卡';22='三人份';23='4張車票';24='兩瓶水'
  }
  if($meaning.ContainsKey($Order)){Assert-FieldTest ($joined.Substring($Original.Length).Trim() -match $meaning[$Order]) "travel meaning $Order"}
  Assert-FieldTest ($part.info.EndsWith('b') -and $joined.StartsWith($Original) -and $joined.Substring($Original.Length) -match '[一-龥]' -and $joined -notmatch '這句不確定|請分句|無法載入|未辨認出|逾時') "interpreter travel phrase $Order"
}
$seqTravel=0
foreach($example in $jpPhrases){$seqTravel++;Check-TravelWords $seqTravel $example}
$seqTravel++
$switched=Invoke-InterpretSegment 'pad' (400000876+100000*$seqTravel) '切換到英文'
foreach($example in $enPhrases){$seqTravel++;Check-TravelWords $seqTravel $example}
Check-TravelWords 18 "We don't accept credit cards."
Check-TravelWords 19 'We cannot accept cash.'
$null=Invoke-InterpretSegment 'pad' 402000876 '切換到日文'
Check-TravelWords 21 'クレジットカードは使えません。'
Check-TravelWords 22 '三人前をください。'
Check-TravelWords 23 '切符を４枚お願いします。'
Check-TravelWords 24 'お水二本ください。'
Assert-FieldTest ((Invoke-InterpretSegment 'seal' 876).info.EndsWith('z')) 'travel phrase test ended'
