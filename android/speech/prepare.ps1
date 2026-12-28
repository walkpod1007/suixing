param([Parameter(Mandatory)][string]$BuildRoot)
$ErrorActionPreference='Stop'
$cache=$env:FIELD_SPEECH_CACHE
if(!$cache){$cache=Join-Path $env:LOCALAPPDATA 'RayNeo-Field\offline-stt'}
[void][IO.Directory]::CreateDirectory($cache)
function Get-FieldSpeechFile([string]$Name,[string]$Url,[string]$Digest) {
  $out=Join-Path $cache $Name
  if(!(Test-Path -LiteralPath $out)){
    $temporary=$out+'.'+[Guid]::NewGuid().ToString('N')+'.download'
    try{
      Invoke-WebRequest -Uri $Url -OutFile $temporary -MaximumRetryCount 2 -ErrorAction Stop
      if((Get-FileHash -LiteralPath $temporary).Hash -ne $Digest){throw "Unverified download $Name"}
      [IO.File]::Move($temporary,$out)
    }finally{
      if(Test-Path -LiteralPath $temporary){Remove-Item -LiteralPath $temporary}
    }
  }
  if((Get-FileHash -LiteralPath $out -Algorithm SHA256).Hash -ne $Digest){throw "Incorrect speech dependency $Name"}
  return $out
}
$aar=Get-FieldSpeechFile 'android.aar' 'https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar' 'AB2F8B91AC8051561AA325546B35FED9A68B36B8121BAC5C6FB927525C4ADFAD'
$model=Get-FieldSpeechFile 'mandarin.zip' 'https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip' '3AF8B0E7E0F835AE9D414CE5DF580237A3CFB08D586C9FBBB0F7FF29AD5B14BA'
$wake=Get-FieldSpeechFile 'english.zip' 'https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip' '30F26242C4EB449F948E42CB302DD7A686CB29A3423A8367F99FF41780942498'
$assets=Join-Path $BuildRoot 'assets\speech'
[void][IO.Directory]::CreateDirectory($assets)
Copy-Item -LiteralPath $model,$wake,"$PSScriptRoot\NOTICE","$PSScriptRoot\..\opencc\LICENSE.txt" -Destination $assets
$z=[IO.Compression.ZipFile]::OpenRead($aar)
try{
  foreach($abi in @('arm64-v8a','x86_64')){
    [void][IO.Directory]::CreateDirectory("$BuildRoot\lib\$abi")
    $entry=$z.GetEntry("jni/$abi/libvosk.so")
    if(!$entry){throw "Missing Vosk ABI $abi"}
    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,"$BuildRoot\lib\$abi\libvosk.so")
  }
}finally{$z.Dispose()}
