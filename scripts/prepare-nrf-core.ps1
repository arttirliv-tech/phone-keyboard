param([string]$SourceArchive)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
if(!$SourceArchive){$SourceArchive=Join-Path $root 'dist/PhoneKeyboard-fw0.6-sources.zip'}
$core=Join-Path $root '.tools/sketchbook/hardware/adafruit/nrf52'
if(!(Test-Path -LiteralPath (Join-Path $core 'platform.txt'))){
    $env:PK_CORE_ARCHIVE=$SourceArchive
    $env:PK_CORE_TARGET=$core
    @'
from pathlib import Path
import os,zipfile
out=Path(os.environ['PK_CORE_TARGET']).resolve()
with zipfile.ZipFile(os.environ['PK_CORE_ARCHIVE']) as z:
 for n in z.namelist():
  marker='/adafruit-nrf52-core-1.7.0/'
  if marker not in n or n.endswith('/'):continue
  rel=n.split(marker,1)[1]
  if rel.startswith('libraries/Adafruit_nRFCrypto/'):continue
  p=out/rel
  assert p.resolve().is_relative_to(out)
  p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(z.read(n))
'@ | python -
    if($LASTEXITCODE -ne 0){throw 'Core extraction failed'}
}
foreach($name in @('BLESecurity.h','BLESecurity.cpp')){
    $path=Join-Path $core "libraries/Bluefruit52Lib/src/$name"
    $text=[IO.File]::ReadAllText($path)
    $text=$text.Replace('#ifdef NRF_CRYPTOCELL','#if defined(NRF_CRYPTOCELL) && !defined(PHONEKEYBOARD_DISABLE_CRYPTOCELL)')
    if($text -notmatch 'PHONEKEYBOARD_DISABLE_CRYPTOCELL'){throw "Expected security guard missing: $name"}
    [IO.File]::WriteAllText($path,$text,[Text.UTF8Encoding]::new($false))
}
Write-Output 'Core prepared with compile-time exclusion of CryptoCell/LESC.'
