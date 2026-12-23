param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$root = Join-Path $projectRoot '.tools/wch'
New-Item -ItemType Directory -Force -Path $root | Out-Null
$sdkZip = Join-Path $root 'CH583EVT.ZIP'
$sdkHash = '808DEE95858E476067BEFFED269FE3B19B92DF70BCDB4291183FF9E3C1C74F4D'
if (!(Test-Path -LiteralPath $sdkZip)) {
    Invoke-WebRequest 'https://raw.githubusercontent.com/WeActStudio/WeActStudio.WCH-BLE-Core/ec2b04f0b47958b621b340502231b4bebc6013bb/SDK/CH583EVT.ZIP' -OutFile $sdkZip
}
if ((Get-FileHash -LiteralPath $sdkZip -Algorithm SHA256).Hash -ne $sdkHash) { throw 'Unexpected WCH SDK archive hash.' }
if (!(Test-Path -LiteralPath (Join-Path $root 'sdk/EVT/EXAM/BLE/LIB/LIBCH58xBLE.a'))) {
    Expand-Archive -LiteralPath $sdkZip -DestinationPath (Join-Path $root 'sdk') -Force
}
$compilerRoot = Join-Path $root 'gcc8'
$compilerCommit = '8ee4117c75e131974d47ddaba2c77c2a520ecae4'
if (!(Test-Path -LiteralPath $compilerRoot)) {
    & git init $compilerRoot
    if ($LASTEXITCODE -ne 0) { throw 'Toolchain checkout initialization failed.' }
    & git -C $compilerRoot fetch --depth 1 https://github.com/Community-PIO-CH32V/toolchain-riscv-windows.git $compilerCommit
    if ($LASTEXITCODE -ne 0) { throw 'Toolchain download failed.' }
    & git -C $compilerRoot checkout --detach FETCH_HEAD
    if ($LASTEXITCODE -ne 0) { throw 'Toolchain checkout failed.' }
}
$actualCommit = & git -C $compilerRoot rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $actualCommit.Trim() -ne $compilerCommit) { throw 'Unexpected toolchain revision; existing directory was preserved.' }
& (Join-Path $compilerRoot 'bin/riscv-none-embed-gcc.exe') --version
if ($LASTEXITCODE -ne 0) { throw 'RISC-V compiler unavailable.' }
Write-Output 'CH582F build dependencies ready.'
