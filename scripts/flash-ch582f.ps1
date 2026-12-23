param([string]$Firmware = '')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (!$Firmware) { $Firmware = Join-Path $projectRoot 'dist/ch582f/PhoneKeyboard-CH582F.bin' }
$Firmware = (Resolve-Path -LiteralPath $Firmware).Path
$metadataPath = Join-Path (Split-Path -Parent $Firmware) 'build-info.json'
$metadata = Get-Content -Raw -LiteralPath $metadataPath | ConvertFrom-Json
if ($metadata.platform -ne 'ch582f' -or $metadata.applicationStart -ne '0x00000000' -or $metadata.applicationMaxExclusive -ne '0x00070000') { throw 'Not a CH582F application image.' }
if ([IO.Path]::GetExtension($Firmware) -ne '.bin') { throw 'Only the verified CH582F BIN is accepted, never Nordic UF2/HEX.' }
if ((Get-FileHash -LiteralPath $Firmware -Algorithm SHA256).Hash -ne $metadata.binarySHA256) { throw 'Firmware SHA-256 mismatch.' }
$size = (Get-Item -LiteralPath $Firmware).Length
if ($size -lt 256 -or [math]::Ceiling($size / 1024.0) * 1024 + 1024 -gt 0x70000) { throw 'Image exceeds CH582F application flash.' }
$tool = Join-Path $projectRoot '.tools/wch/wchisp/wchisp-win-x64/wchisp.exe'
$probe = @(& $tool probe 2>&1)
if ($LASTEXITCODE -ne 0 -or ($probe -join "`n") -notmatch 'Found 1 USB device\b') { throw 'Connect exactly one CH582F in BOOT/B22 mode.' }
$info = @(& $tool info --chip CH582 2>&1)
if ($LASTEXITCODE -ne 0 -or ($info -join "`n") -notmatch 'Chip: CH582\[0x8216\]') { throw 'Connected device is not the verified CH582 model. No flash was changed.' }
$backupDir = Join-Path $projectRoot ('backup/ch582f/' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
$info | Set-Content -LiteralPath (Join-Path $backupDir 'bootloader-info.txt') -Encoding utf8
& $tool eeprom dump (Join-Path $backupDir 'dataflash-before.bin')
if ($LASTEXITCODE -ne 0) { throw 'DataFlash backup failed; firmware was not written.' }
if ((Get-Item -LiteralPath (Join-Path $backupDir 'dataflash-before.bin')).Length -ne 32768) { throw 'Incomplete DataFlash backup.' }
if (($info -join "`n") -match 'bootloader ver\): 02\.40') {
    & (Join-Path $PSScriptRoot 'build-ch582f-rom-config.ps1')
    & (Join-Path $projectRoot 'build/ch582f/Ch582RomConfig.exe') protect
    if ($LASTEXITCODE -ne 0) { throw 'ROM 2.40 configuration check failed; no erase attempted.' }
}
Write-Output ('Flashing PhoneKeyboard ' + $metadata.firmwareVersion + ' on CH582F. Leave USB connected.')
& $tool flash $Firmware --no-reset
if ($LASTEXITCODE -ne 0) { throw 'Programming/verification failed. Re-enter BOOT/B22 to retry.' }
& $tool verify $Firmware
if ($LASTEXITCODE -ne 0) { throw 'Independent Flash verification failed; board remains in ISP.' }
& $tool reset
if ($LASTEXITCODE -ne 0) { throw 'Flash verified; reconnect USB without BOOT to start the application.' }
Write-Output 'Flash verified twice and restart requested. Check USB enumeration and ? status separately.'
