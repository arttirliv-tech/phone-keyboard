param(
    [string]$Path = '',
    [string]$ReportPath = '',
    [switch]$UpdateSignatures
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (!$Path) { $Path = Join-Path $projectRoot 'dist/windows/PhoneKeyboard-Flasher.exe' }
if (!$ReportPath) { $ReportPath = Join-Path $projectRoot 'build/flasher/defender-scan.json' }
$report = [ordered]@{
    checkedAtUtc = [DateTime]::UtcNow.ToString('o')
    status = 'error'
    file = [IO.Path]::GetFileName($Path)
    sha256 = $null
    signatureVersion = $null
    scanExitCode = $null
    scanOutput = @()
}
try {
    if ($env:OS -ne 'Windows_NT') { throw 'Microsoft Defender scan requires Windows.' }
    if ($UpdateSignatures) { Update-MpSignature -ErrorAction Stop }
    $state = Get-MpComputerStatus -ErrorAction Stop
    $report.signatureVersion = $state.AntivirusSignatureVersion
    $report.signatureUpdatedAtUtc = $state.AntivirusSignatureLastUpdated.ToUniversalTime().ToString('o')
    if (!$state.AMServiceEnabled -or !$state.AntivirusEnabled -or !$state.RealTimeProtectionEnabled) {
        throw 'Microsoft Defender and real-time protection must be enabled.'
    }
    if ($state.AntivirusSignatureLastUpdated -lt (Get-Date).AddDays(-2)) {
        throw 'Defender signatures are older than 48 hours. Run with -UpdateSignatures.'
    }
    $file = (Resolve-Path -LiteralPath $Path -ErrorAction Stop).Path
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw 'Expected a single release executable.' }
    $before = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
    $report.sha256 = $before
    $platform = Join-Path $env:ProgramData 'Microsoft/Windows Defender/Platform'
    $scanner = Get-ChildItem -LiteralPath $platform -Directory -ErrorAction Stop |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName 'MpCmdRun.exe' } |
        Where-Object { Test-Path -LiteralPath $_ } |
        Select-Object -First 1
    if (!$scanner) { throw 'Microsoft Defender command-line scanner was not found.' }
    # This applies to this custom scan only: exclusions are ignored and detections
    # are reported without remediation. Real-time protection remains enabled.
    $report.scanOutput = @(& $scanner -Scan -ScanType 3 -File $file -DisableRemediation 2>&1 | ForEach-Object { "$_" })
    $report.scanExitCode = $LASTEXITCODE
    if ($LASTEXITCODE -ne 0) { throw 'Defender found a threat or could not complete the scan. Publication is blocked.' }
    if ((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $before) {
        throw 'The executable changed during the scan. Publication is blocked.'
    }
    $report.status = 'clean'
} catch {
    $report.error = $_.Exception.Message
} finally {
    $parent = Split-Path -Parent ([IO.Path]::GetFullPath($ReportPath))
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    $report | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $ReportPath -Encoding utf8
}
if ($report.status -ne 'clean') { throw $report.error }
Write-Output ('Defender: no threats found; SHA-256 {0}; signatures {1}' -f $report.sha256,$report.signatureVersion)
