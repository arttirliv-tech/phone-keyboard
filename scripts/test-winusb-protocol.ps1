$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$build=Join-Path $root 'build/open-transport'
New-Item -ItemType Directory -Force $build | Out-Null
$compiler=Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$output=Join-Path $build 'WinUsbProtocolTests.exe'
$files=@('windows-flasher/ch573f/Ch573Isp.cs','windows-flasher/usb/NativeTransport.cs','windows-flasher/usb/UsbDevices.cs','windows-flasher/usb/Ch375Transport.cs','windows-flasher/usb/IspProbe.cs','windows-flasher/usb/WinUsbTransport.cs','windows-flasher/usb/IspFlashProtocol.cs','windows-flasher/tests/WinUsbProtocolTests.cs') | ForEach-Object {Join-Path $root $_}
& $compiler /nologo /platform:x64 /codepage:65001 /main:PhoneKeyboard.Wch.WinUsbProtocolTests "/out:$output" $files
if($LASTEXITCODE -ne 0){throw 'Protocol tests compilation failed'}
& $output
if($LASTEXITCODE -ne 0){throw 'Protocol tests failed'}
$transportOutput=Join-Path $build 'UsbTransportTests.exe'
& $compiler /nologo /platform:x64 /codepage:65001 /main:PhoneKeyboard.Wch.UsbTransportTests "/out:$transportOutput" $files (Join-Path $root 'windows-flasher/tests/UsbTransportTests.cs')
if($LASTEXITCODE -ne 0){throw 'USB transport tests compilation failed'}
& $transportOutput
if($LASTEXITCODE -ne 0){throw 'USB transport tests failed'}
