# Windows desktop text-to-speech renders fixed public examples directly into a byte stream.
# No microphone, audio output or network is used.
param([Parameter(Mandatory)][string]$File,[switch]$WithStop,[switch]$Wake)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Speech
$tts=[System.Speech.Synthesis.SpeechSynthesizer]::new()
$out=[IO.MemoryStream]::new()
try{
  $language=if($Wake){'^en-'}else{'^zh-'}
  $voice=$tts.GetInstalledVoices()|Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.Name -match $language }|Select-Object -First 1
  if(!$voice){throw "A local Windows TTS voice matching $language is required for the isolated audio fixture"}
  $tts.SelectVoice($voice.VoiceInfo.Name)
  $layout=[System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
  $phrases=@('明天早上八點，在台北車站見面。','記得帶雨傘，下午可能會下雨。','晚上一起吃飯。')
  if($WithStop){$phrases=@('明天早上八點，在台北車站見面。','停止錄音。','結束錄音。')}
  if($Wake){$phrases=@('Hello Radio.','Where is the nearest station?','Hello Ray Neo.')}
  foreach($phrase in $phrases){
    $tts.SetOutputToAudioStream($out,$layout)
    $tts.Speak($phrase)
    $tts.SetOutputToNull()
    $out.Write([byte[]]::new(32000),0,32000)
  }
  if($out.Length -lt 100000 -or $out.Length % 2){throw 'Unexpected test voice format'}
  [IO.File]::WriteAllBytes($File,$out.ToArray())
}finally{$tts.Dispose();$out.Dispose()}
