param([string]$Port = 'COM26')
$ErrorActionPreference = 'Stop'
$serialPort = New-Object System.IO.Ports.SerialPort $Port,115200
try {
    $serialPort.DtrEnable = $true
    $serialPort.Open()
    Start-Sleep -Milliseconds 150
    # Supported by PhoneKeyboard firmware 0.2+: enter the existing UF2 bootloader.
    $serialPort.Write('B')
    Start-Sleep -Milliseconds 100
} finally {
    try { if($serialPort.IsOpen) { $serialPort.Close() } } catch {}
    $serialPort.Dispose()
}
Start-Sleep -Seconds 2
[System.IO.DriveInfo]::GetDrives() | ForEach-Object { '{0} {1}' -f $_.Name,$_.VolumeLabel }
