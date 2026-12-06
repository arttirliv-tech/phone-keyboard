param([string]$OutputDirectory = '')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (!$OutputDirectory) { $OutputDirectory = Join-Path $projectRoot 'dist/windows' }
$exe = Join-Path $OutputDirectory 'PhoneKeyboard-Flasher.exe'
if (!(Test-Path -LiteralPath $exe)) { return }
$hash = (Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash
$version = [Diagnostics.FileVersionInfo]::GetVersionInfo((Resolve-Path -LiteralPath $exe).Path).FileVersion
if (!$version) { $version = 'unknown' }
$version = $version -replace '[^a-zA-Z0-9._-]', '_'
$folder = Join-Path $OutputDirectory 'backup'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$stem = 'PhoneKeyboard-Flasher-v{0}-{1}' -f $version,$hash.Substring(0,12).ToLowerInvariant()
$savedExe = Join-Path $folder ($stem + '.exe')
if (!(Test-Path -LiteralPath $savedExe)) {
    [IO.File]::Copy((Resolve-Path -LiteralPath $exe).Path, $savedExe, $false)
}
if ((Get-FileHash -LiteralPath $savedExe -Algorithm SHA256).Hash -ne $hash) {
    throw 'Backup SHA-256 mismatch. Existing flasher must not be overwritten.'
}
('{0}  {1}' -f $hash,[IO.Path]::GetFileName($savedExe)) | Set-Content -LiteralPath ($savedExe + '.sha256') -Encoding ascii
foreach ($name in @('README.txt','build-info.json','verification.txt')) {
    $source = Join-Path $OutputDirectory $name
    $saved = Join-Path $folder ($stem + '.' + $name)
    if ((Test-Path -LiteralPath $source) -and !(Test-Path -LiteralPath $saved)) {
        [IO.File]::Copy((Resolve-Path -LiteralPath $source).Path, $saved, $false)
    }
}
Write-Output ('Previous flasher backed up and verified: ' + $savedExe)
