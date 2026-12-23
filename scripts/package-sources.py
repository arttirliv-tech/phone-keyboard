"""Build matching source packages from the prepared local core and tracked sources."""
from pathlib import Path
import argparse, hashlib, zipfile
from release_files import license_files

parser = argparse.ArgumentParser()
parser.add_argument("--flasher-only", action="store_true")
args = parser.parse_args()

root = Path(__file__).resolve().parents[1]

def pack(name, files):
    output = root / 'dist' / name
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for path, arc in sorted(files, key=lambda item: item[1]):
            info = zipfile.ZipInfo(arc, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            z.writestr(info, path.read_bytes())
    digest = hashlib.sha256(output.read_bytes()).hexdigest().upper()
    Path(str(output)+'.sha256').write_text(digest+'  '+name+'\n', encoding='ascii')
    print(name, output.stat().st_size)

def tree(folder, prefix):
    return [(p, prefix+p.relative_to(folder).as_posix()) for p in folder.rglob('*') if p.is_file()]

if not args.flasher_only:
    core = root / '.tools/sketchbook/hardware/adafruit/nrf52'
    assert (core/'platform.txt').exists(), 'Run prepare-nrf-core.ps1 first'
    pre = 'PhoneKeyboard-fw0.6-sources/'
    files = []
    for p in core.rglob('*'):
        if not p.is_file(): continue
        rel = p.relative_to(core)
        if any(part in ('.git', 'Adafruit_nRFCrypto') for part in rel.parts): continue
        if p.suffix.lower() in ('.a', '.hex', '.uf2', '.exe', '.dll', '.pyc'): continue
        files.append((p, pre+'adafruit-nrf52-core-1.7.0/'+rel.as_posix()))
    for folder in ['firmware/PhoneKeyboard', 'board/phonekeyboard']:
        arc = 'licenses' if folder == 'dist/licenses' else folder
        files += tree(root/folder, pre+arc+'/')
    for name in ['LICENSE', 'scripts/build.ps1', 'scripts/prepare-nrf-core.ps1']:
        files.append((root/name, pre+name))
    files += [(p, pre+'licenses/'+p.relative_to(root/'dist/licenses').as_posix()) for p in license_files()]
    files.append((root/'docs/nrf-source-build.txt', pre+'README-SOURCES.txt'))
    pack('PhoneKeyboard-fw0.6-sources.zip', files)


pre = 'PhoneKeyboard-flasher-1.4.2-sources/'
files = tree(root/'windows-flasher', pre+'windows-flasher/')
for name in ['LICENSE','scripts/build-wch-helper.ps1','scripts/build-ch573f-flasher.ps1',
             'scripts/build-ch582f-flasher.ps1','scripts/build-flasher.ps1','scripts/build-windows-icon.ps1',
             'scripts/backup-flasher.ps1','scripts/test-winusb-protocol.ps1',
             'scripts/inspect-ch375-api.py','scripts/tests/test_inspect_ch375_api.py',
             'scripts/release_files.py','scripts/package-sources.py','scripts/package-distribution.py',
             'docs/windows-usb-drivers.md',
             'docs/licenses.md','dist/windows/LICENSES.txt']:
    files.append((root/name, pre+name))
files += tree(root/'assets/branding', pre+'assets/branding/')
files += tree(root/'assets/docs', pre+'assets/docs/')
files += [(p, pre+'licenses/'+p.relative_to(root/'dist/licenses').as_posix()) for p in license_files()]
for chip in ('573','582'):
    for name in (f'PhoneKeyboard-CH{chip}F.bin','build-info.json'):
        files.append((root/f'dist/ch{chip}f'/name,pre+f'dist/ch{chip}f/'+name))
for name in ['PhoneKeyboard-fw0.6.uf2','build-info.json']:
    files.append((root/'dist'/name, pre+'dist/'+name))
files.append((root/'docs/flasher-source-build.txt', pre+'README-SOURCES.txt'))
pack('PhoneKeyboard-flasher-1.4.2-sources.zip', files)
