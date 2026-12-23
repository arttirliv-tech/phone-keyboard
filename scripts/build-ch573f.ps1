param([switch]$Fetch, [switch]$UsbOnly, [switch]$BleManual)
$ErrorActionPreference = 'Stop'
if ($UsbOnly -and $BleManual) { throw 'Choose one diagnostic mode.' }
$projectRoot = Split-Path -Parent $PSScriptRoot
if ($Fetch) { & (Join-Path $PSScriptRoot 'setup-ch573f.ps1') }
$sdk = Join-Path $projectRoot '.tools/wch/sdk573/EVT/EXAM'
$toolchain = Join-Path $projectRoot '.tools/wch/gcc8/bin'
$gcc = Join-Path $toolchain 'riscv-none-embed-gcc.exe'
$gpp = Join-Path $toolchain 'riscv-none-embed-g++.exe'
if (!(Test-Path -LiteralPath $gcc) -or !(Test-Path -LiteralPath $sdk)) { throw 'Run scripts/setup-ch573f.ps1 first.' }
$buildRoot = Join-Path $projectRoot 'build/ch573f'
$outputRoot = Join-Path $projectRoot 'dist/ch573f'
if ($UsbOnly) {
    $buildRoot = Join-Path $projectRoot 'build/ch573f/usb-diagnostic'
    $outputRoot = Join-Path $buildRoot 'dist'
}
if ($BleManual) {
    $buildRoot = Join-Path $projectRoot 'build/ch573f/ble-diagnostic'
    $outputRoot = Join-Path $buildRoot 'dist'
}
$sourceRoot = Join-Path $projectRoot 'firmware/ch582f'
New-Item -ItemType Directory -Force -Path $buildRoot,$outputRoot | Out-Null
$includePaths = @((Join-Path $projectRoot 'firmware/ch573f'), $sourceRoot, (Join-Path $projectRoot 'firmware/PhoneKeyboard'), "$sdk/SRC/StdPeriphDriver/inc", "$sdk/SRC/RVMSIS", "$sdk/BLE/LIB", "$sdk/BLE/HAL/include")
$flags = @('-march=rv32imac', '-DPK_CH573=1', '-mabi=ilp32', '-msmall-data-limit=8', '-Os', '-g', '-ffunction-sections', '-fdata-sections', '-fno-common', '-Wall', '-Wextra', '-Wno-unused-parameter', '-DBLE_MEMHEAP_SIZE=5120', '-DBLE_SNV_ADDR=0x7C00', '-DCENTRAL_MAX_CONNECTION=0', '-DHAL_SLEEP=0', '-DHAL_LED=0', '-DHAL_KEY=0')
foreach ($include in $includePaths) { $flags += "-I$include" }
$flags += '-DINT_SOFT=1'
if ($UsbOnly) { $flags += '-DPK_USB_ONLY=1' }
if ($BleManual) { $flags += '-DPK_BLE_MANUAL=1' }
$sources = @(Get-ChildItem -LiteralPath $sourceRoot -File | Where-Object Extension -in '.c','.cpp' | ForEach-Object FullName)
$sources = @($sources | Where-Object { [IO.Path]::GetFileName($_) -ne 'ble_hal.c' })
$sources += (Join-Path $projectRoot 'firmware/ch573f/ble_hal.c')
$sources += @(Get-ChildItem -LiteralPath "$sdk/SRC/StdPeriphDriver" -Filter '*.c' | ForEach-Object FullName)
$sources += "$sdk/SRC/RVMSIS/core_riscv.c", "$sdk/SRC/Startup/startup_CH573.S"
$objects = @()
foreach ($source in $sources) {
    $obj = Join-Path $buildRoot ([IO.Path]::GetFileName($source) + '.o')
    $compiler = $gcc
    $languageFlags = @('-std=gnu11')
    if ([IO.Path]::GetExtension($source) -eq '.cpp') { $compiler = $gpp; $languageFlags = @('-std=gnu++11','-fno-exceptions','-fno-rtti','-fno-use-cxa-atexit') }
    elseif ([IO.Path]::GetExtension($source) -eq '.S') { $languageFlags = @() }
    $sourceFlags = @()
    if ([IO.Path]::GetExtension($source) -ne '.S') { $sourceFlags += @('-include', (Join-Path $projectRoot 'firmware/ch573f/compat.h')) }
    # Keep generic helpers in flash, but clock switching must execute from RAM.
    if ([IO.Path]::GetFileName($source) -eq 'CH57x_sys.c') { $sourceFlags += '-D__HIGH_CODE=' }
    & $compiler @flags @languageFlags @sourceFlags -c $source -o $obj
    if ($LASTEXITCODE -ne 0) { throw "Compilation failed: $source" }
    if ([IO.Path]::GetFileName($source) -eq 'CH57x_sys.c') {
        & (Join-Path $toolchain 'riscv-none-embed-objcopy.exe') --rename-section '.text.SetSysClock=.highcode.SetSysClock' $obj
        if ($LASTEXITCODE -ne 0) { throw 'Failed to preserve RAM clock-switch routine.' }
    }
    $objects += $obj
}
# CH573F: 18 KiB SRAM at 0x20003800; reserve 2 KiB stack.
$linker = Get-Content -Raw -LiteralPath "$sdk/SRC/Ld/Link.ld"
$linker = $linker -replace '__stack_size = 512;', '__stack_size = 2048;'
$linker = $linker -replace '(\s+\.stack\b)', "`n.noinit (NOLOAD) : { . = ALIGN(4); *(.noinit); _pk_ram_end = .; } >RAM`n`$1"
if ($linker -notmatch '_pk_ram_end') { throw 'Cannot reserve retained fault record in SDK linker script.' }
$linker += "`nASSERT(_pk_ram_end <= ORIGIN(RAM) + LENGTH(RAM) - 2048, `"CH573F SRAM overflow: reserve 2KB stack`")`n"
$linkerPath = Join-Path $buildRoot 'Link.ld'
$linker | Set-Content -LiteralPath $linkerPath -Encoding ascii
$elf = Join-Path $buildRoot 'PhoneKeyboard-CH573F.elf'
$map = Join-Path $buildRoot 'PhoneKeyboard-CH573F.map'
& $gcc @flags -nostartfiles --specs=nano.specs --specs=nosys.specs "-T$linkerPath" "-Wl,-Map=$map,--gc-sections,--print-memory-usage,--defsym=BB_IRQHandler=BB_IRQLibHandler,--defsym=LLE_IRQHandler=LLE_IRQLibHandler,-u,BB_IRQLibHandler,-u,LLE_IRQLibHandler" @objects "-L$sdk/SRC/StdPeriphDriver" "-L$sdk/BLE/LIB" '-Wl,--start-group' -lCH57xBLE -lISP573 -lc -lm -lgcc '-Wl,--end-group' -o $elf
if ($LASTEXITCODE -ne 0) { throw 'CH573F link failed.' }
foreach ($format in @('ihex','binary')) {
    $extension = if ($format -eq 'ihex') { 'hex' } else { 'bin' }
    & (Join-Path $toolchain 'riscv-none-embed-objcopy.exe') -O $format $elf (Join-Path $outputRoot "PhoneKeyboard-CH573F.$extension")
    if ($LASTEXITCODE -ne 0) { throw 'Firmware conversion failed.' }
}
& (Join-Path $toolchain 'riscv-none-embed-size.exe') $elf
$binary = Join-Path $outputRoot 'PhoneKeyboard-CH573F.bin'
$hash = (Get-FileHash -LiteralPath $binary -Algorithm SHA256).Hash
$version = [regex]::Match((Get-Content -Raw -LiteralPath (Join-Path $sourceRoot 'platform.h')), '#define PK_FW_VERSION "([^"]*ch573f[^"]*)"').Groups[1].Value
[ordered]@{ platform='ch573f'; firmwareVersion=$version; protocol=4; binarySHA256=$hash; applicationStart='0x00000000'; applicationMaxExclusive='0x00070000'; usbVid='1A86'; usbPid='8040'; usbProduct='PhoneKeyboard CH573F'; status='development; hardware verification recorded separately'; ramBytes=18432; stackReserveBytes=2048; bleClock='HSE timer, LSI RTC; sleep disabled' } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $outputRoot 'build-info.json') -Encoding utf8
Write-Output "CH573F firmware: $binary"
Write-Output "SHA256: $hash"
