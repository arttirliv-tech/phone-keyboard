"""Package the official license texts for the current release."""
import argparse
import hashlib
import zipfile
from pathlib import Path
from release_files import ROOT, distribution_files, license_files


def pack(output, files):
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path, name in sorted(files, key=lambda item: item[1]):
            info = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, path.read_bytes())
    digest = hashlib.sha256(output.read_bytes()).hexdigest()
    Path(str(output) + '.sha256').write_text(digest + '  ' + output.name + '\n', encoding='ascii')
    print(output.name, output.stat().st_size, 'bytes')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--licenses-only', action='store_true')
    args = parser.parse_args()
    pack(ROOT / 'dist/PhoneKeyboard-licenses.zip',
         [(p, 'licenses/' + p.relative_to(ROOT / 'dist/licenses').as_posix()) for p in license_files()]
         + [(ROOT / 'LICENSE', 'LICENSE-PhoneKeyboard.txt')])
