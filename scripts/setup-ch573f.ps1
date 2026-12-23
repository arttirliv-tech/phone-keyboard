$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$root = Join-Path $projectRoot '.tools/wch'
New-Item -ItemType Directory -Force $root | Out-Null
$archive = Join-Path $root 'CH573EVT.ZIP'
if (!(Test-Path -LiteralPath $archive)) { Invoke-WebRequest 'https://file.wch.cn/download/file?id=337' -OutFile $archive }
if ((Get-FileHash -LiteralPath $archive).Hash -ne '6AAD780DEB540211FF8E4992C3900235E29FAD786D583C45CC69E9C421D88B98') { throw 'CH573 SDK 2.6 archive checksum mismatch.' }
if (!(Test-Path -LiteralPath (Join-Path $root 'sdk573/EVT/EXAM/BLE/LIB/libCH57xBLE.a'))) {
    Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $root 'sdk573') -Force
}
if (!(Test-Path -LiteralPath (Join-Path $root 'gcc8/bin/riscv-none-embed-gcc.exe'))) { & (Join-Path $PSScriptRoot 'setup-ch582f.ps1') }
$revision = & git -C (Join-Path $root 'gcc8') rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $revision.Trim() -ne '8ee4117c75e131974d47ddaba2c77c2a520ecae4') { throw 'Unexpected RISC-V compiler revision.' }
