param([Parameter(Mandatory)][string]$Jdk,[Parameter(Mandatory)][string]$Tmp)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$spec=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'phone-suite.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$classes=@($spec.sources|ForEach-Object {Join-Path $root $_})
$ext=if([IO.Path]::PathSeparator -eq ';'){'.exe'}else{''}
$java=Join-Path $Jdk "bin/java$ext"
$javac=Join-Path $Jdk "bin/javac$ext"
New-Item -ItemType Directory -Path $Tmp -Force | Out-Null
$lib=Join-Path $Tmp 'json.jar'
if(!(Test-Path -LiteralPath $lib)){
  Invoke-WebRequest -Uri $spec.jsonJar -OutFile $lib
}
if((Get-FileHash -LiteralPath $lib).Hash -ne $spec.sha256){throw 'Dependency checksum mismatch'}
$classPath=$lib+[IO.Path]::PathSeparator+$Tmp
& $javac -encoding UTF-8 -cp $lib -d $Tmp @classes
if($LASTEXITCODE){throw 'Compile failed'}
& $java '-Dfile.encoding=UTF-8' -cp $classPath com.dog3c.field.PhoneTest (Join-Path $root 'android/opencc/tw.tsv')
if($LASTEXITCODE){throw 'Tests failed'}
& $java -cp $classPath com.dog3c.field.LensScenario (Join-Path $Tmp 'pages.txt')
if($LASTEXITCODE){throw 'Frame export failed'}
$expected=[IO.File]::ReadAllText((Join-Path $PSScriptRoot 'geometry/pages.txt')).Replace("`r`n","`n")
if([IO.File]::ReadAllText((Join-Path $Tmp 'pages.txt')) -cne $expected){throw 'Render the changed fixture on Spare before refreshing screenshots'}
& $java '-Dfile.encoding=UTF-8' -cp $classPath com.dog3c.field.TransportTest
if($LASTEXITCODE){throw 'Transport checks failed'}
$apk=Join-Path (Split-Path -Parent $PSScriptRoot) 'release\RayNeo-Field.apk'
if(Test-Path -LiteralPath $apk){
  & $java '-Dfile.encoding=UTF-8' -cp $classPath com.dog3c.field.TextModelTest $apk (Join-Path $PSScriptRoot 'translation')
  if($LASTEXITCODE){throw 'Token reference tests failed'}
}else{Write-Warning 'Run again after creating the APK to compare its vocabularies with SentencePiece.'}
