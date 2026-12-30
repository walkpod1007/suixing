# PowerShell 7 on Windows. This builds only com.dog3c.lensalpha.
[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$Jdk,
  [Parameter(Mandatory)][string]$BuildTools,
  [Parameter(Mandatory)][string]$PlatformJar,
  [Parameter(Mandatory)][string]$SigningDir,
  [Parameter(Mandatory)][string]$OutputDir,
  [switch]$CreateNewIdentity
)
$ErrorActionPreference='Stop'
function Invoke-LensBuild([string]$Program,[string[]]$Arguments) {
  & $Program @Arguments
  if($LASTEXITCODE -ne 0){throw ('Build failed in '+[IO.Path]::GetFileName($Program))}
}
$root=Split-Path -Parent $PSScriptRoot
$java=Join-Path $Jdk 'bin\java.exe'
$jar=Join-Path $Jdk 'bin\jar.exe'
$aapt=Join-Path $BuildTools 'aapt2.exe'
$align=Join-Path $BuildTools 'zipalign.exe'
$signer=Join-Path $BuildTools 'lib\apksigner.jar'
$key=Join-Path $SigningDir 'lens-alpha.p12'
$pass=Join-Path $SigningDir 'lens-alpha.pass'
$signRoot=[IO.Path]::GetFullPath($SigningDir)
if($signRoot.StartsWith([IO.Path]::GetFullPath($root)+'\',[StringComparison]::OrdinalIgnoreCase) -or
   $signRoot -eq $root){throw 'Keep the signing folder outside this repository.'}
if($CreateNewIdentity){
  if(Test-Path -LiteralPath $SigningDir){throw 'Refusing to replace an existing signing folder.'}
  New-Item -ItemType Directory -Path $SigningDir -ErrorAction Stop|Out-Null
  $user=[Security.Principal.WindowsIdentity]::GetCurrent().User
  $acl=[Security.AccessControl.DirectorySecurity]::new()
  $acl.SetAccessRuleProtection($true,$false)
  $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($user,'FullControl','ContainerInherit, ObjectInherit','None','Allow'))
  Set-Acl -LiteralPath $SigningDir -AclObject $acl
  $buffer=[Security.Cryptography.RandomNumberGenerator]::GetBytes(36)
  try{[IO.File]::WriteAllText($pass,[Convert]::ToBase64String($buffer),[Text.UTF8Encoding]::new($false))}
  finally{[Array]::Clear($buffer,0,$buffer.Length)}
  Invoke-LensBuild (Join-Path $Jdk 'bin\keytool.exe') @('-genkeypair','-noprompt','-keystore',$key,'-storetype','PKCS12','-storepass:file',$pass,'-alias','lens-alpha','-dname','CN=Suixing Local Overlay','-keyalg','RSA','-keysize','3072','-validity','7300')
}
if(!(Test-Path -LiteralPath $key) -or !(Test-Path -LiteralPath $pass)){throw 'Use the existing lens-alpha identity or request an initial identity in a new private directory.'}
$work=Join-Path ([IO.Path]::GetTempPath()) ('suixing-alpha-'+[guid]::NewGuid().ToString('N'))
$target=Join-Path $OutputDir 'Suixing-LensAlpha.apk'
if(Test-Path -LiteralPath $target){throw 'Use an unused output directory.'}
foreach($dir in @($OutputDir,"$work\res\drawable","$work\gen","$work\classes","$work\dex","$work\assets")){
  [void][IO.Directory]::CreateDirectory($dir)
}
Copy-Item -LiteralPath "$PSScriptRoot\res\drawable\overlay_icon.xml","$root\android\res\drawable\glasses.xml" -Destination "$work\res\drawable"
Copy-Item -LiteralPath "$root\LICENSE" -Destination "$work\assets\LICENSE.txt"
# The same MOV muxer as the full Android app, without any app services.
$source=[IO.File]::ReadAllText("$root\android\src\AlphaMovie.java")
[IO.File]::WriteAllText("$work\gen\AlphaMovie.java",$source.Replace('package com.dog3c.field;','package com.dog3c.lensalpha;'),[Text.UTF8Encoding]::new($false))
Invoke-LensBuild $aapt @('compile','--dir',"$work\res",'-o',"$work\res.zip")
Invoke-LensBuild $aapt @('link','-I',$PlatformJar,'--manifest',"$PSScriptRoot\AndroidManifest.xml",'--java',"$work\gen",'-o',"$work\raw.apk","$work\res.zip")
$sources=@(Get-ChildItem -LiteralPath "$PSScriptRoot\src","$work\gen" -Recurse -File -Filter '*.java' | ForEach-Object {$_.FullName})
Invoke-LensBuild (Join-Path $Jdk 'bin\javac.exe') (@('--release','8','-encoding','UTF-8','-classpath',$PlatformJar,'-d',"$work\classes")+$sources)
Invoke-LensBuild $jar @('cf',"$work\classes.jar",'-C',"$work\classes",'.')
Invoke-LensBuild $java @('-cp',"$BuildTools\lib\d8.jar",'com.android.tools.r8.D8','--release','--lib',$PlatformJar,'--min-api','29','--output',"$work\dex","$work\classes.jar")
Invoke-LensBuild $jar @('uf',"$work\raw.apk",'-C',"$work\dex",'classes.dex','-C',$work,'assets')
Invoke-LensBuild $align @('-f','-P','16','4',"$work\raw.apk","$work\aligned.apk")
Invoke-LensBuild $java @('-jar',$signer,'sign','--ks',$key,'--ks-pass',("file:"+[IO.Path]::GetFullPath($pass)),'--ks-key-alias','lens-alpha','--v4-signing-enabled','false','--out',"$work\signed.apk","$work\aligned.apk")
Invoke-LensBuild $java @('-jar',$signer,'verify','--verbose',"$work\signed.apk")
Invoke-LensBuild $align @('-c','-P','16','4',"$work\signed.apk")
$info=& $aapt dump badging "$work\signed.apk"
if($LASTEXITCODE -or !($info -match "^package: name='com\.dog3c\.lensalpha'") -or ($info -match '^(uses-permission|application-debuggable)')){throw 'Unexpected package or permissions'}
Copy-Item -LiteralPath "$work\signed.apk" -Destination $target
$sum=(Get-FileHash -Algorithm SHA256 -LiteralPath $target).Hash.ToLower()
[IO.File]::WriteAllText("$OutputDir\SHA256SUMS",$sum+'  Suixing-LensAlpha.apk'+[Environment]::NewLine,[Text.Encoding]::ASCII)
Write-Output ('Suixing-LensAlpha.apk  '+(Get-Item -LiteralPath $target).Length+' bytes. No requested permissions.')
