param([string]$Port = 'COM26')
$ErrorActionPreference = 'Stop'
$serialPort = New-Object System.IO.Ports.SerialPort $Port,115200
$serialPort.ReadTimeout = 2000
try {
    $serialPort.DtrEnable = $true
    $serialPort.Open()
    Start-Sleep -Milliseconds 300
    $serialPort.DiscardInBuffer()
    $serialPort.Write('?')
    $serialPort.ReadLine()
} finally {
    if ($serialPort.IsOpen) { $serialPort.Close() }
    $serialPort.Dispose()
}
