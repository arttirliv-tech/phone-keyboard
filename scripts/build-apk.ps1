param([switch]$Offline, [string]$SigningKeystore)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$androidRoot = Join-Path $projectRoot 'android'
$versionsPath = Join-Path $androidRoot 'version.properties'
$versionLines = ConvertFrom-StringData (Get-Content -LiteralPath $versionsPath -Raw)
$versionName = $versionLines.versionName
$buildNumber = [int]$versionLines.nextBuild
if ($versionName -notmatch '^\d+\.\d+\.\d+$') { throw 'versionName must be x.y.z' }
$apkDirectory = Join-Path $projectRoot 'apk'
New-Item -ItemType Directory -Force -Path $apkDirectory | Out-Null
do {
    $apkPath = Join-Path $apkDirectory "PhoneKeyboard-v$versionName-build$buildNumber.apk"
    if (-not (Test-Path -LiteralPath $apkPath)) { break }
    $buildNumber++
} while ($true)
if($buildNumber -lt 1 -or $buildNumber -gt 2100000000) { throw 'versionCode must be 1..2100000000' }

$jdkPath = 'C:\Program Files\Android\Android Studio\jbr'
if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) { $jdkPath = $env:JAVA_HOME }
if (-not (Test-Path -LiteralPath (Join-Path $jdkPath 'bin/javac.exe'))) { throw 'Set JAVA_HOME to a JDK 17+ directory' }
$env:JAVA_HOME = $jdkPath
$sdkPath = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
if ($env:ANDROID_HOME) { $sdkPath = $env:ANDROID_HOME }
$sdkProperty = $sdkPath.Replace('\','/')
"sdk.dir=$sdkProperty" | Set-Content -LiteralPath (Join-Path $androidRoot 'local.properties') -Encoding ascii

$signingRoot = Join-Path $projectRoot 'signing'
$keystorePath = Join-Path $signingRoot 'phonekeyboard-debug.keystore'
if ($SigningKeystore) {
    $keystorePath = (Resolve-Path -LiteralPath $SigningKeystore -ErrorAction Stop).Path
} elseif (-not (Test-Path -LiteralPath $keystorePath)) {
    $sharedKeystore = Join-Path (Split-Path -Parent $projectRoot) 'WiFiKeyboard/signing/phonekeyboard-debug.keystore'
    if (Test-Path -LiteralPath $sharedKeystore) { $keystorePath = $sharedKeystore }
}
if (-not (Test-Path -LiteralPath $keystorePath)) {
    if(Get-ChildItem -LiteralPath $apkDirectory -Filter '*.apk') { throw 'Signing key is missing. Use -SigningKeystore or restore the original key in ../WiFiKeyboard/signing; do not create a new key for an existing app.' }
    New-Item -ItemType Directory -Force -Path $signingRoot | Out-Null
    & (Join-Path $jdkPath 'bin/keytool.exe') -genkeypair -noprompt -keystore $keystorePath `
        -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 `
        -validity 10000 -dname 'CN=PhoneKeyboard Development, O=PhoneKeyboard, C=RU'
    if ($LASTEXITCODE -ne 0) { throw 'Could not generate development signing key' }
}
Push-Location -LiteralPath $androidRoot
try {
    $arguments = @('--no-daemon', '--console=plain', "-PappVersionCode=$buildNumber", "-PphonekeyboardKeystore=$keystorePath", 'assembleRelease', 'testReleaseUnitTest', 'lintRelease')
    if ($Offline) { $arguments += '--offline' }
    & './gradlew.bat' @arguments
    if ($LASTEXITCODE -ne 0) { throw 'Android build or lint failed' }
} finally { Pop-Location }
$sourceApk = Join-Path $androidRoot 'app/build/outputs/apk/release/app-release.apk'
if (-not (Test-Path -LiteralPath $sourceApk)) { throw 'APK output missing' }
Copy-Item -LiteralPath $sourceApk -Destination $apkPath
@("versionName=$versionName", "nextBuild=$($buildNumber + 1)") | Set-Content -LiteralPath $versionsPath -Encoding ascii
$hash = Get-FileHash -LiteralPath $apkPath
"$($hash.Hash)  $([System.IO.Path]::GetFileName($apkPath))" | Set-Content -LiteralPath "$apkPath.sha256" -Encoding ascii
$apksigner = Join-Path $sdkPath 'build-tools/35.0.1/apksigner.bat'
if (-not (Test-Path -LiteralPath $apksigner)) { throw 'Android build-tools 35.0.1 apksigner is required.' }
$signature = & $apksigner verify --print-certs $apkPath 2>&1
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
$certificate = [regex]::Match(($signature -join "`n"), 'certificate SHA-256 digest: ([0-9a-f]{64})').Groups[1].Value
if (-not $certificate) { throw 'APK signing certificate not found.' }
$repo = 'arttirliv-tech/phone-keyboard'
$flasherVersion = (Get-Content -Raw -LiteralPath (Join-Path $projectRoot 'dist/windows/build-info.json') | ConvertFrom-Json).flasherVersion
$tag = "v$flasherVersion-android-build$buildNumber"
[ordered]@{
    applicationId = 'com.phonekeyboard.app'
    versionName = $versionName
    versionCode = $buildNumber
    minSdk = 23
    apk = [IO.Path]::GetFileName($apkPath)
    size = (Get-Item -LiteralPath $apkPath).Length
    sha256 = $hash.Hash.ToLowerInvariant()
    certificateSha256 = $certificate
    repository = $repo
    releaseTag = $tag
    releaseUrl = "https://github.com/$repo/releases/tag/$tag"
} | ConvertTo-Json | Set-Content -LiteralPath ([IO.Path]::ChangeExtension($apkPath, '.json')) -Encoding utf8
Write-Output "APK: $apkPath"
Write-Output "SHA256: $($hash.Hash)"
