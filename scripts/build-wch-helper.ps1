param([ValidateSet('573','582')][string]$Chip)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$source=Join-Path $root "windows-flasher/ch${Chip}f"
$build=Join-Path $root "build/ch${Chip}f"
$dist=Join-Path $root "dist/ch${Chip}f"
New-Item -ItemType Directory -Force $build | Out-Null
$compiler=Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$firmware=Join-Path $dist "PhoneKeyboard-CH${Chip}F.bin"
$metadata=Get-Content -LiteralPath (Join-Path $dist 'build-info.json') -Raw | ConvertFrom-Json
$hash=(Get-FileHash -LiteralPath $firmware).Hash
if($hash -ne $metadata.binarySHA256){throw 'Firmware hash mismatch'}
$generated=Join-Path $build "EmbeddedCh$Chip.cs"
@"
[assembly: System.Reflection.AssemblyVersion("1.4.1.0")]
namespace PhoneKeyboard.Wch { internal static class EmbeddedCh$Chip {
internal const string Version="$($metadata.firmwareVersion)";
internal const string FirmwareHash="$hash";
} }
"@ | Set-Content -LiteralPath $generated -Encoding utf8
$shared=@('NativeTransport.cs','UsbDevices.cs','Ch375Transport.cs','IspProbe.cs','WinUsbTransport.cs','IspFlashProtocol.cs') | ForEach-Object {Join-Path $root ('windows-flasher/usb/'+$_)}
$protocol=Join-Path $source "Ch${Chip}Isp.cs"
$tests=Join-Path $build 'RomConfigTests.exe'
& $compiler /nologo /platform:x64 /codepage:65001 /main:PhoneKeyboard.Wch.RomConfigTests "/out:$tests" $protocol (Join-Path $source 'RomConfigTests.cs') $shared
if($LASTEXITCODE -ne 0){throw 'ROM tests compilation failed'}
& $tests
if($LASTEXITCODE -ne 0){throw 'ROM tests failed'}
$output=Join-Path $dist "PhoneKeyboard-CH${Chip}F-Flasher.exe"
& $compiler /nologo /platform:x64 /optimize+ /codepage:65001 /main:PhoneKeyboard.Wch.FlashApp "/out:$output" /reference:System.Management.dll "/resource:$firmware,Firmware.bin" $protocol (Join-Path $source 'FlashApp.cs') $generated $shared
if($LASTEXITCODE -ne 0){throw 'USB helper compilation failed'}
& $output --self-test
if($LASTEXITCODE -ne 0){throw 'Embedded firmware check failed'}
$digest=(Get-FileHash -LiteralPath $output).Hash
"$digest  $([IO.Path]::GetFileName($output))" | Set-Content -LiteralPath ($output+'.sha256') -Encoding ascii
Write-Output "Automatic WinUSB / CH375 CH${Chip}F helper built without vendor DLL or external programming executable."
