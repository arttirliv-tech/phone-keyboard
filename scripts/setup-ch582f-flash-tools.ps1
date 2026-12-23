param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$root = Join-Path $projectRoot '.tools/wch'
New-Item -ItemType Directory -Force -Path $root | Out-Null
$archive = Join-Path $root 'wchisp-win-x64.zip'
if (!(Test-Path -LiteralPath $archive)) {
    Invoke-WebRequest 'https://api.github.com/repos/ch32-rs/wchisp/releases/assets/752112674' -Headers @{ Accept='application/octet-stream' } -OutFile $archive
}
if ((Get-FileHash -LiteralPath $archive).Hash -ne '39779B2B0BAED44A16B486A07F337591FD2A91E8445C1DB5B970E2D8946B1492') { throw 'Unexpected wchisp archive; this build pins the 2026-11-15 artifact.' }
$toolRoot = Join-Path $root 'wchisp'
Expand-Archive -LiteralPath $archive -DestinationPath $toolRoot -Force
$driverPackage = Join-Path $root 'CH372DRV.EXE'
if (!(Test-Path -LiteralPath $driverPackage)) {
    Invoke-WebRequest 'https://raw.githubusercontent.com/WeActStudio/WeActStudio.WCH-BLE-Core/ec2b04f0b47958b621b340502231b4bebc6013bb/Tools/CH372DRV.EXE' -OutFile $driverPackage
}
if ((Get-FileHash -LiteralPath $driverPackage).Hash -ne '704C9174A5E19E4AF762AED0E3511A1A13778114DDB67620DC4A3A8879520EB9') { throw 'Unexpected WCH driver archive.' }
$sevenZip = Join-Path $env:ProgramFiles '7-Zip/7z.exe'
if (!(Test-Path -LiteralPath $sevenZip)) { throw '7-Zip is needed to extract the WCH DLL when building; the finished EXE includes it.' }
$destination = Join-Path $toolRoot 'wchisp-win-x64'
& $sevenZip e $driverPackage "-o$destination" CH375DLL64.dll -y | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'WCH DLL extraction failed.' }
if ((Get-FileHash -LiteralPath (Join-Path $destination 'CH375DLL64.dll')).Hash -ne '99A6E045BE6FCB24B5A63583D856E377A4035B778D21F440FBA7C8A62EE7FAB1') { throw 'Unexpected WCH DLL.' }
Write-Output 'CH582F flashing tools extracted. This script does not install a Windows driver.'
