[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$Jdk,
  [Parameter(Mandatory)][string]$BuildTools,
  [Parameter(Mandatory)][string]$PlatformJar,
  [Parameter(Mandatory)][string]$SigningDir,
  [string]$Ndk = $env:ANDROID_NDK_HOME,
  [string]$Python = 'python.exe',
  [string]$Upstream = (Join-Path (Split-Path -Parent $PSScriptRoot) 'spare-io'),
  [string]$TempRoot = (Join-Path $PSScriptRoot 'build')
)
$ErrorActionPreference = 'Stop'
function Invoke-BuildProgram([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw ("Build tool failed: " + [IO.Path]::GetFileName($Program) + " (" + $LASTEXITCODE + ")") }
}
$runDir = Join-Path $TempRoot ([guid]::NewGuid().ToString('N').Substring(0,8))
$publish = Join-Path (Split-Path -Parent $PSScriptRoot) 'release'
$classes = Join-Path $runDir 'classes'
$resources = Join-Path $runDir 'java'
$dex = Join-Path $runDir 'dex'
foreach ($folder in @($runDir,$publish,$classes,$resources,$dex,$SigningDir)) {
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetFullPath($folder))
}
$sign = Join-Path $SigningDir 'hud-local.p12'
$pwdFile = Join-Path $SigningDir 'hud-local.pass'
$apk = Join-Path $publish 'RayNeo-Field.apk'
$java = Join-Path $Jdk 'bin\java.exe'
$jar = Join-Path $Jdk 'bin\jar.exe'
$aapt = Join-Path $BuildTools 'aapt2.exe'
$apksigner = Join-Path $BuildTools 'lib\apksigner.jar'
if (!(Test-Path -LiteralPath $PlatformJar -PathType Leaf)) {throw 'Set PlatformJar to the Android SDK platform android.jar'}
if ((Test-Path -LiteralPath $sign) -and !(Test-Path -LiteralPath $pwdFile)) {throw 'The signing key password is missing.'}
$prior = $env:DOG3C_LOCAL_APK_PASS
try {
  if (!(Test-Path -LiteralPath $pwdFile)) {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {$rng.GetBytes($bytes)} finally {$rng.Dispose()}
    [IO.File]::WriteAllText($pwdFile,[Convert]::ToBase64String($bytes),[Text.Encoding]::ASCII)
  }
  $env:DOG3C_LOCAL_APK_PASS = [IO.File]::ReadAllText($pwdFile).Trim()
  if (!(Test-Path -LiteralPath $sign)) {
    Invoke-BuildProgram (Join-Path $Jdk 'bin\keytool.exe') @('-genkeypair','-noprompt','-keystore',$sign,'-storetype','PKCS12','-storepass:env','DOG3C_LOCAL_APK_PASS','-alias','hud-local','-dname','CN=3C Dog HUD Local Development','-keyalg','RSA','-keysize','3072','-validity','7300')
  }
  Invoke-BuildProgram $aapt @('compile','--dir',(Join-Path $PSScriptRoot 'res'),'-o',"$runDir\res.zip")
  Invoke-BuildProgram $aapt @('link','-I',$PlatformJar,'--manifest',(Join-Path $PSScriptRoot 'AndroidManifest.xml'),'--java',$resources,'-o',"$runDir\raw.apk","$runDir\res.zip")
  $sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src'),$resources -File -Filter '*.java' -Recurse | ForEach-Object {$_.FullName})
  Invoke-BuildProgram (Join-Path $Jdk 'bin\javac.exe') (@('--release','8','-encoding','UTF-8','-classpath',$PlatformJar,'-d',$classes) + $sources)
  Invoke-BuildProgram $jar @('cf',"$runDir\classes.jar",'-C',$classes,'.')
  Invoke-BuildProgram $java @('-cp',"$BuildTools\lib\d8.jar",'com.android.tools.r8.D8','--release','--lib',$PlatformJar,'--min-api','26','--output',$dex,"$runDir\classes.jar")
  $front = Join-Path $Upstream 'firmware\apps\frontend-v1'
  $clang = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe'
  & "$PSScriptRoot\speech\prepare.ps1" -BuildRoot $runDir
  Invoke-BuildProgram $Python @('-B','-X','utf8',"$PSScriptRoot\translation\prepare.py",$runDir)
  Invoke-BuildProgram $Python @('-X','utf8','-B',"$front\backend-lvgl\host\gen_host_icons.py",'--box','44','--out',"$runDir\host_icons.h")
  foreach ($abi in @('arm64-v8a','x86_64')) {
    $triple = if($abi -eq 'arm64-v8a'){'aarch64-linux-android26'}else{'x86_64-linux-android26'}
    [void][IO.Directory]::CreateDirectory("$runDir\lib\$abi")
    Invoke-BuildProgram $clang @("--target=$triple",'-std=c11','-O2','-fPIC','-shared','-fvisibility=hidden','-Wl,-z,max-page-size=16384','-Wl,-z,defs','-Wl,-soname,libfieldvoice.so',"$PSScriptRoot\native\speech.c",'-L',"$runDir\lib\$abi",'-lvosk','-o',"$runDir\lib\$abi\libfieldvoice.so")
    Invoke-BuildProgram $clang @("--target=$triple",'-std=c11','-O2','-fPIC','-shared','-fvisibility=hidden','-Wl,-z,max-page-size=16384','-Wl,-z,defs','-Wl,-soname,libfieldmt.so','-I',"$runDir\headers","$PSScriptRoot\native\translate.c",'-L',"$runDir\lib\$abi",'-lonnxruntime','-o',"$runDir\lib\$abi\libfieldmt.so")
    Invoke-BuildProgram $clang @("--target=$triple",'-std=c11','-DSG_LANG_ZH_TW','-DFIELD_COMPACT=1','-O2','-fPIC','-shared','-fvisibility=hidden','-Wl,-z,max-page-size=16384','-Wl,-z,defs','-Wl,-soname,libfield.so','-I',$front,'-I',$runDir,"$front\fe_pages.c","$front\fe_state.c","$PSScriptRoot\native\launcher.c",'-o',"$runDir\lib\$abi\libfield.so")
  }
  [void][IO.Directory]::CreateDirectory("$runDir\assets\spare-io")
  Copy-Item -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) 'LICENSE') -Destination "$runDir\assets\Suixing-LICENSE.txt"
  foreach ($doc in @('LICENSE','NOTICE','TRADEMARKS.md')) {
    Copy-Item -LiteralPath "$Upstream\$doc" -Destination "$runDir\assets\spare-io"
  }
  [void][IO.Directory]::CreateDirectory("$runDir\assets\opencc")
  foreach ($file in @('tw.tsv','LICENSE.txt','NOTICE')) {
    Copy-Item -LiteralPath "$PSScriptRoot\opencc\$file" -Destination "$runDir\assets\opencc"
  }
  Invoke-BuildProgram $jar @('uf',"$runDir\raw.apk",'-C',$dex,'classes.dex','-C',$runDir,'lib','-C',$runDir,'assets')
  Invoke-BuildProgram (Join-Path $BuildTools 'zipalign.exe') @('-f','-P','16','4',"$runDir\raw.apk","$runDir\aligned.apk")
  Invoke-BuildProgram $java @('-jar',$apksigner,'sign','--ks',$sign,'--ks-pass','env:DOG3C_LOCAL_APK_PASS','--ks-key-alias','hud-local','--v4-signing-enabled','false','--out',"$runDir\signed.apk","$runDir\aligned.apk")
  Invoke-BuildProgram $java @('-jar',$apksigner,'verify','--verbose','--print-certs',"$runDir\signed.apk")
  Invoke-BuildProgram (Join-Path $BuildTools 'zipalign.exe') @('-c','-P','16','4',"$runDir\signed.apk")
  $meta = & $aapt dump badging "$runDir\signed.apk"
  if ($LASTEXITCODE -ne 0 -or !($meta -match 'com.dog3c.field.MainActivity')) {throw 'Missing Android launcher'}
  $meta | Where-Object { $_ -match '^(package|sdkVersion|targetSdkVersion|uses-permission|launchable-activity):' }
  Copy-Item -LiteralPath "$runDir\signed.apk" -Destination $apk -Force
  $checksum = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
  [IO.File]::WriteAllText((Join-Path $publish 'SHA256SUMS'),$checksum+'  RayNeo-Field.apk'+[char]10,[Text.Encoding]::ASCII)
  Write-Host 'Signed APK available in release.'
} finally {
  $env:DOG3C_LOCAL_APK_PASS=$prior
}
