param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$sourceRoot = Join-Path $projectRoot 'windows-flasher/ch582f'
$buildRoot = Join-Path $projectRoot 'build/ch582f'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
New-Item -ItemType Directory -Force -Path $buildRoot | Out-Null
$source = Join-Path $sourceRoot 'Ch582Isp.cs'
$tests = Join-Path $sourceRoot 'RomConfigTests.cs'
$testExe = Join-Path $buildRoot 'RomConfigTests.exe'
& $compiler /nologo /platform:x64 /main:PhoneKeyboard.Wch.RomConfigTests "/out:$testExe" $source $tests
if ($LASTEXITCODE -ne 0) { throw 'ROM configuration tests did not compile.' }
& $testExe
if ($LASTEXITCODE -ne 0) { throw 'ROM configuration tests failed.' }
$exe = Join-Path $buildRoot 'Ch582RomConfig.exe'
& $compiler /nologo /platform:x64 /optimize+ "/out:$exe" $source
if ($LASTEXITCODE -ne 0) { throw 'ROM configuration helper did not compile.' }
$dll = Join-Path $projectRoot '.tools/wch/wchisp/wchisp-win-x64/CH375DLL64.dll'
if (!(Test-Path -LiteralPath $dll)) { throw 'CH375DLL64.dll from the WCH driver package is required beside the helper.' }
Copy-Item -LiteralPath $dll -Destination $buildRoot -Force
Write-Output $exe
