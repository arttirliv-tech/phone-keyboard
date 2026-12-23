param([switch]$SkipTests)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$sourceRoot = Join-Path $projectRoot 'windows-flasher'
$buildRoot = Join-Path $projectRoot 'build/flasher'
$outputRoot = Join-Path $projectRoot 'dist/windows'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework/v4.0.30319/csc.exe'
if (-not (Test-Path -LiteralPath $compiler)) { throw 'C# compiler from .NET Framework 4.x was not found.' }
New-Item -ItemType Directory -Force -Path $buildRoot,$outputRoot | Out-Null
& (Join-Path $PSScriptRoot 'backup-flasher.ps1') -OutputDirectory $outputRoot
if (-not $SkipTests) { & (Join-Path $PSScriptRoot 'test-winusb-protocol.ps1') }
& (Join-Path $PSScriptRoot 'build-ch582f-flasher.ps1')
& (Join-Path $PSScriptRoot 'build-ch573f-flasher.ps1')
$ch573Firmware = Join-Path $projectRoot 'dist/ch573f/PhoneKeyboard-CH573F.bin'
$ch573Helper = Join-Path $projectRoot 'dist/ch573f/PhoneKeyboard-CH573F-Flasher.exe'
$ch573Metadata = Get-Content -Raw (Join-Path $projectRoot 'dist/ch573f/build-info.json') | ConvertFrom-Json
$ch573Hash = (Get-FileHash -LiteralPath $ch573Firmware).Hash
if ($ch573Metadata.platform -ne 'ch573f' -or $ch573Hash -ne $ch573Metadata.binarySHA256) { throw 'CH573F firmware hash mismatch.' }
$ch573HelperHash = (Get-FileHash -LiteralPath $ch573Helper).Hash
$chFirmware = Join-Path $projectRoot 'dist/ch582f/PhoneKeyboard-CH582F.bin'
$chHelper = Join-Path $projectRoot 'dist/ch582f/PhoneKeyboard-CH582F-Flasher.exe'
$chMetadata = Get-Content -Raw (Join-Path $projectRoot 'dist/ch582f/build-info.json') | ConvertFrom-Json
if ($chMetadata.firmwareVersion -notmatch '^\d+\.\d+\.\d+-[a-z0-9.]+$') { throw 'Invalid CH582F firmware version.' }
$chHash = (Get-FileHash -LiteralPath $chFirmware).Hash
if ($chHash -ne $chMetadata.binarySHA256) { throw 'CH582F firmware hash mismatch.' }
$chHelperHash = (Get-FileHash -LiteralPath $chHelper).Hash
$metadata = Get-Content -Raw -LiteralPath (Join-Path $projectRoot 'dist/build-info.json') | ConvertFrom-Json
$firmware = Join-Path $projectRoot ('dist/PhoneKeyboard-fw{0}.uf2' -f $metadata.firmwareVersion)
$hash = (Get-FileHash -LiteralPath $firmware -Algorithm SHA256).Hash
if ($hash -ne $metadata.uf2SHA256) { throw 'Firmware SHA-256 differs from dist/build-info.json.' }
if ($metadata.firmwareVersion -notmatch '^\d+\.\d+(\.\d+)?$' -or [string]$metadata.protocol -notmatch '^\d+$') { throw 'Invalid firmware metadata.' }
$generated = Join-Path $buildRoot 'EmbeddedFirmware.cs'
@"
namespace PhoneKeyboardFlasher {
    internal static class EmbeddedFirmware {
        internal const string Version = "$($metadata.firmwareVersion)";
        internal const int Protocol = $($metadata.protocol);
        internal const string Sha256 = "$hash";
    }
    internal static class EmbeddedWchHelper {
        internal const string Version = "$($chMetadata.firmwareVersion)";
        internal const string FirmwareHash = "$chHash";
        internal const string ExeHash = "$chHelperHash";
    }
    internal static class EmbeddedCh573Helper {
        internal const string Version = "$($ch573Metadata.firmwareVersion)";
        internal const string FirmwareHash = "$ch573Hash";
        internal const string ExeHash = "$ch573HelperHash";
    }
}
"@ | Set-Content -LiteralPath $generated -Encoding UTF8
$output = Join-Path $outputRoot 'PhoneKeyboard-Flasher.exe'
& (Join-Path $PSScriptRoot 'build-windows-icon.ps1')
$sources = @((Join-Path $sourceRoot 'FlasherCore.cs'), (Join-Path $sourceRoot 'BoardProfiles.cs'), (Join-Path $sourceRoot 'BootWaitService.cs'), (Join-Path $sourceRoot 'Ch582Runner.cs'), (Join-Path $sourceRoot 'Ch573Runner.cs'), (Join-Path $sourceRoot 'WindowsBoardTransport.cs'), (Join-Path $sourceRoot 'Program.cs'), $generated)
& $compiler /nologo /target:winexe /platform:anycpu /optimize+ /codepage:65001 "/out:$output" "/win32icon:$(Join-Path $projectRoot 'assets/branding/phonekeyboard.ico')" "/resource:$(Join-Path $projectRoot 'assets/branding/phonekeyboard.ico'),PhoneKeyboard.ico" "/win32manifest:$(Join-Path $sourceRoot 'app.manifest')" "/resource:$firmware,PhoneKeyboard.uf2" "/resource:$chFirmware,PhoneKeyboard.CH582.bin" "/resource:$chHelper,PhoneKeyboard.CH582.exe" "/resource:$ch573Firmware,PhoneKeyboard.CH573.bin" "/resource:$ch573Helper,PhoneKeyboard.CH573.exe" /reference:System.Windows.Forms.dll /reference:System.Drawing.dll /reference:System.Management.dll $sources
if ($LASTEXITCODE -ne 0) { throw 'Flasher compilation failed.' }
if (-not $SkipTests) {
    $testOutput = Join-Path $buildRoot 'FlasherTests.exe'
    & $compiler /nologo /target:exe /codepage:65001 "/out:$testOutput" (Join-Path $sourceRoot 'FlasherCore.cs') (Join-Path $sourceRoot 'BoardProfiles.cs') (Join-Path $sourceRoot 'BootWaitService.cs') (Join-Path $sourceRoot 'tests/FlasherTests.cs')
    if ($LASTEXITCODE -ne 0) { throw 'Flasher tests compilation failed.' }
    & $testOutput $firmware $hash
    if ($LASTEXITCODE -ne 0) { throw 'Flasher tests failed.' }
    $uiTestOutput = Join-Path $buildRoot 'FlasherUiSmoke.exe'
    & $compiler /nologo /target:exe /codepage:65001 "/out:$uiTestOutput" /reference:System.Windows.Forms.dll /reference:System.Drawing.dll (Join-Path $sourceRoot 'tests/FlasherUiSmoke.cs')
    if ($LASTEXITCODE -ne 0) { throw 'UI smoke test compilation failed.' }
    & $uiTestOutput $output $firmware (Join-Path $buildRoot 'preview.png') $chFirmware $ch573Firmware
    if ($LASTEXITCODE -ne 0) { throw 'UI smoke test failed.' }
}
Copy-Item -LiteralPath (Join-Path $sourceRoot 'README.md') -Destination (Join-Path $outputRoot 'PhoneKeyboard-Flasher-README.txt') -Force

[ordered]@{ flasherVersion='1.4.2'; platforms=@{ nrf52840=@{ firmware=$metadata.firmwareVersion; sha256=$hash }; ch573f=@{ firmware=$ch573Metadata.firmwareVersion; sha256=$ch573Hash; helperSHA256=$ch573HelperHash }; ch582f=@{ firmware=$chMetadata.firmwareVersion; sha256=$chHash; helperSHA256=$chHelperHash } }; bundledThirdPartyTools=$false; bundledDrivers=$false; usb=@{ winusb='Windows 10/11 x64'; ch375=@{ service='CH375_A64'; driverVersions=@('3.3.2022.08','3.6.2026.04'); api='DeviceIoControl'; vendorDll=$false; hardwareValidation='pending' } } } | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $outputRoot 'build-info.json') -Encoding utf8
$digest = Get-FileHash -LiteralPath $output -Algorithm SHA256
('{0}  PhoneKeyboard-Flasher.exe' -f $digest.Hash) | Set-Content -LiteralPath ($output + '.sha256') -Encoding ascii
Get-Item -LiteralPath $output | Select-Object FullName,Length
$digest | Format-List
