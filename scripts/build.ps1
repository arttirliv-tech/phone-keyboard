$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
& (Join-Path $PSScriptRoot 'prepare-nrf-core.ps1')
$toolRoot = Join-Path $projectRoot '.tools'
$coreRoot = Join-Path $toolRoot 'sketchbook/hardware/adafruit/nrf52'
$gccRoot = Join-Path $toolRoot 'arm-gcc/gcc-arm-none-eabi-9-2019-q4-major-win32'
$cmsisRoot = Join-Path $toolRoot 'CMSIS/ARM.CMSIS.5.7.0'

# Add a GPIO-neutral profile: no Feather external flash or NeoPixel power pins.
Copy-Item -LiteralPath 'board/phonekeyboard' -Destination (Join-Path $coreRoot 'variants') -Recurse -Force
$boardLines = Get-Content -LiteralPath (Join-Path $coreRoot 'boards.txt') |
    Where-Object { $_ -match '^feather52840\.' }
$customLines = $boardLines -replace '^feather52840\.', 'phonekeyboard.'
$customLines = $customLines -replace 'phonekeyboard.name=.*', 'phonekeyboard.name=Pro Micro nRF52840 PhoneKeyboard'
$customLines = $customLines -replace 'phonekeyboard.build.board=.*', 'phonekeyboard.build.board=NRF52840_PHONEKEYBOARD'
$customLines = $customLines -replace 'phonekeyboard.build.variant=.*', 'phonekeyboard.build.variant=phonekeyboard'
$customLines = $customLines -replace 'phonekeyboard.build.usb_manufacturer=.*', 'phonekeyboard.build.usb_manufacturer="DIY"'
$customLines = $customLines -replace 'phonekeyboard.build.usb_product=.*', 'phonekeyboard.build.usb_product="PhoneKeyboard"'
$customLines | Set-Content -LiteralPath (Join-Path $coreRoot 'boards.local.txt') -Encoding ascii

$config = @{
    directories = @{
        data = (Join-Path $toolRoot 'arduino-data')
        downloads = (Join-Path $toolRoot 'downloads')
        user = (Join-Path $toolRoot 'sketchbook')
    }
}
$config | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $toolRoot 'arduino-cli.yaml')
New-Item -ItemType Directory -Force -Path 'build','dist' | Out-Null
& (Join-Path $toolRoot 'arduino-cli/arduino-cli.exe') compile `
    --config-file (Join-Path $toolRoot 'arduino-cli.yaml') `
    --fqbn 'adafruit:nrf52:phonekeyboard:softdevice=s140v6,debug=l0,debug_output=serial' `
    --build-property "runtime.tools.arm-none-eabi-gcc.path=$gccRoot" `
    --build-property "runtime.tools.CMSIS-5.7.0.path=$cmsisRoot" `
    --build-property 'compiler.cpp.extra_flags=-DPHONEKEYBOARD_DISABLE_CRYPTOCELL=1' `
    --build-property 'compiler.c.extra_flags=-DPHONEKEYBOARD_DISABLE_CRYPTOCELL=1' `
    --build-property 'recipe.objcopy.zip.pattern=' `
    --build-path (Join-Path $projectRoot 'build') `
    --warnings default 'firmware/PhoneKeyboard'
if ($LASTEXITCODE -ne 0) { throw 'Firmware compilation failed' }
python (Join-Path $coreRoot 'tools/uf2conv/uf2conv.py') -f 0xADA52840 -c `
    -o 'dist/PhoneKeyboard.uf2' 'build/PhoneKeyboard.ino.hex'
if ($LASTEXITCODE -ne 0) { throw 'UF2 conversion failed' }
Copy-Item -LiteralPath 'build/PhoneKeyboard.ino.hex' -Destination 'dist/PhoneKeyboard.hex' -Force
Copy-Item -LiteralPath 'dist/PhoneKeyboard.uf2' -Destination 'dist/PhoneKeyboard-fw0.6.uf2' -Force
Get-FileHash -LiteralPath 'dist/PhoneKeyboard.uf2'

$map=Get-Content -LiteralPath (Join-Path $projectRoot 'build/PhoneKeyboard.ino.map') -Raw
if($map -match 'libnrf_cc310|Adafruit_nRFCrypto'){throw 'Excluded crypto library still appears in link map'}
Write-Output 'Link map verified: no libnrf_cc310 or Adafruit_nRFCrypto.'
