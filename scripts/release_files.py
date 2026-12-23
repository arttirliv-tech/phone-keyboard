"""The current user distribution, shared by packaging, publication and releases."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPOSITORY = 'arttirliv-tech/phone-keyboard'
FLASHER_VERSION = '1.4.2'
LEGACY_LICENSES = {'Adafruit-nRFCrypto-MIT.txt', 'ARM-nrf_cc310-LICENSE.txt',
                   'Rust-COPYRIGHT.txt', 'Rust-LICENSE-MIT.txt', 'wchisp-LICENSE-SELECTION.md'}


def latest_metadata():
    return max((json.loads(p.read_text(encoding='utf-8-sig')) for p in (ROOT / 'apk').glob('*.json')),
               key=lambda item: item['versionCode'])


def license_files():
    return sorted(p for p in (ROOT / 'dist/licenses').rglob('*') if p.is_file()
                  and p.name not in LEGACY_LICENSES and 'Rust-standard-library' not in p.parts)


def distribution_files(metadata=None):
    metadata = metadata or latest_metadata()
    apk = 'apk/' + metadata['apk']
    names = ['LICENSE', 'docs/publication/README.md', 'docs/licenses.md', 'docs/flashing.md',
             'docs/ble-security.md', 'docs/app-updates.md', 'docs/windows-usb-drivers.md',
             'docs/mouse.md', 'docs/text-templates.md', 'docs/protocol-v2.md',
             'docs/usb-pairing-diagnostics.md', 'docs/nrf-source-build.txt', 'docs/flasher-source-build.txt',
             apk, apk + '.sha256', apk[:-4] + '.json', 'apk/LICENSES.txt',
             'dist/PhoneKeyboard-fw0.6.uf2', 'dist/PhoneKeyboard-fw0.6-sources.zip',
             'dist/PhoneKeyboard-fw0.6-sources.zip.sha256',
             'dist/PhoneKeyboard-flasher-1.4.2-sources.zip',
             'dist/PhoneKeyboard-flasher-1.4.2-sources.zip.sha256',
             'dist/PhoneKeyboard-licenses.zip', 'dist/PhoneKeyboard-licenses.zip.sha256',
             'dist/build-info.json', 'dist/LICENSES.txt',
             'dist/windows/PhoneKeyboard-Flasher.exe', 'dist/windows/PhoneKeyboard-Flasher.exe.sha256',
             'dist/windows/build-info.json', 'dist/windows/PhoneKeyboard-Flasher-README.txt', 'dist/windows/LICENSES.txt']
    for chip in ('573', '582'):
        names += [f'dist/ch{chip}f/PhoneKeyboard-CH{chip}F.bin',
                  f'dist/ch{chip}f/build-info.json', f'dist/ch{chip}f/LICENSES.txt']
    return names + [p.relative_to(ROOT).as_posix() for p in license_files()]


def release_assets(metadata=None):
    names = distribution_files(metadata)
    assets = [ROOT / n for n in names if n.endswith(('.apk', '.exe', '.uf2', '.bin', '.zip', '.sha256'))]
    metadata = metadata or latest_metadata()
    assets.append(ROOT / 'apk' / (metadata['apk'][:-4] + '.json'))
    assets.append(ROOT / 'dist/windows/PhoneKeyboard-Flasher-README.txt')
    assert [p.name for p in assets if p.suffix.lower() == '.exe'] == ['PhoneKeyboard-Flasher.exe']
    assert len({p.name for p in assets}) == len(assets), 'Duplicate release asset names'
    return assets
