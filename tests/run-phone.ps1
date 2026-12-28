param([Parameter(Mandatory)][string]$Jdk,[Parameter(Mandatory)][string]$Tmp)
$ErrorActionPreference='Stop'
$src=Join-Path (Split-Path -Parent $PSScriptRoot) 'android\src'
New-Item -ItemType Directory -Path $Tmp -Force | Out-Null
$lib=Join-Path $Tmp 'json.jar'
if(!(Test-Path -LiteralPath $lib)){
  Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar' -OutFile $lib
}
if((Get-FileHash -LiteralPath $lib).Hash -ne '3EA61B2A06E31EDF1C91134FE9106B0EBB16628BE169F3DB75BC7A2B06B45796'){throw 'Dependency checksum mismatch'}
& "$Jdk\bin\javac.exe" -encoding UTF-8 -cp $lib -d $Tmp "$src\CaptionWire.java" "$src\InterpretText.java" "$src\TravelTerms.java" "$src\LensShot.java" "$src\WordPieces.java" "$PSScriptRoot\translation\TextModelTest.java" "$src\Command.java" "$src\NativeSpeech.java" "$src\VoiceRoute.java" "$src\WakePhrase.java" "$src\NavStep.java" "$src\WalkRoute.java" "$src\WalkFix.java" "$src\Talk.java" "$PSScriptRoot\TalkTest.java" "$PSScriptRoot\WalkRouteTest.java" "$PSScriptRoot\NativeSpeechTest.java" "$src\WorkshopApps.java" "$src\AgentServer.java" "$src\LensReader.java" "$src\LiveFrame.java" "$src\AudioPipe.java" "$src\NoticePolicy.java" "$src\HomePanel.java" "$src\Model.java" "$src\Taiwan.java" "$src\ModelStream.java" "$PSScriptRoot\PhoneTest.java"
if($LASTEXITCODE){throw 'Compile failed'}
& "$Jdk\bin\java.exe" '-Dfile.encoding=UTF-8' -cp "$lib;$Tmp" com.dog3c.field.PhoneTest "$src\..\opencc\tw.tsv"
if($LASTEXITCODE){throw 'Tests failed'}
& "$Jdk\bin\javac.exe" -encoding UTF-8 -cp "$lib;$Tmp" -d $Tmp "$PSScriptRoot\LensScenario.java"
if($LASTEXITCODE){throw 'Frame fixture compile failed'}
& "$Jdk\bin\java.exe" -cp "$lib;$Tmp" com.dog3c.field.LensScenario "$Tmp\pages.txt"
if($LASTEXITCODE){throw 'Frame export failed'}
$expected=[IO.File]::ReadAllText("$PSScriptRoot\geometry\pages.txt").Replace("`r`n","`n")
if([IO.File]::ReadAllText("$Tmp\pages.txt") -cne $expected){throw 'Render the changed fixture on Spare before refreshing screenshots'}
& "$Jdk\bin\javac.exe" -encoding UTF-8 -cp "$lib;$Tmp" -d $Tmp "$src\MiniMax.java" "$PSScriptRoot\transport\Context.java" "$PSScriptRoot\transport\Vault.java" "$PSScriptRoot\transport\TransportTest.java"
if($LASTEXITCODE){throw 'Transport fixtures did not compile'}
& "$Jdk\bin\java.exe" '-Dfile.encoding=UTF-8' -cp "$lib;$Tmp" com.dog3c.field.TransportTest
if($LASTEXITCODE){throw 'Transport checks failed'}
$apk=Join-Path (Split-Path -Parent $PSScriptRoot) 'release\RayNeo-Field.apk'
if(Test-Path -LiteralPath $apk){
  & "$Jdk\bin\java.exe" '-Dfile.encoding=UTF-8' -cp "$lib;$Tmp" com.dog3c.field.TextModelTest $apk "$PSScriptRoot\translation"
  if($LASTEXITCODE){throw 'Token reference tests failed'}
}else{Write-Warning 'Run again after creating the APK to compare its vocabularies with SentencePiece.'}
