"""Inspect a user-obtained WCH DLL without loading code, opening USB, or installing drivers.

The flasher's direct CH375 transport does not use this DLL. This is a research/diagnostic
tool for the former DLL API, not an assertion of runtime or licence compatibility.
"""
import argparse
import hashlib
import json
from pathlib import Path
import struct

REQUIRED = ('CH375OpenDevice', 'CH375CloseDevice', 'CH375GetDeviceDescr',
            'CH375ReadData', 'CH375WriteData', 'CH375SetTimeoutEx',
            'CH375GetVersion', 'CH375GetDeviceName', 'CH375SetExclusive')


def inspect(path):
    data = Path(path).read_bytes()

    def number(fmt, offset):
        try:
            return struct.unpack_from(fmt, data, offset)[0]
        except (struct.error, OverflowError):
            raise ValueError('Truncated PE file') from None

    if data[:2] != b'MZ':
        raise ValueError('Not a Windows PE DLL')
    pe = number('<I', 0x3c)
    if data[pe:pe+4] != b'PE\0\0':
        raise ValueError('Invalid PE signature')
    machine = number('<H', pe+4)
    if machine != 0x8664 or number('<H', pe+24) != 0x20b:
        raise ValueError(f'Wrong DLL architecture: machine 0x{machine:04X}; expected AMD64 PE32+')
    if not number('<H', pe+22) & 0x2000:
        raise ValueError('PE is not a DLL')
    sections = pe+24+number('<H', pe+20)

    def offset(rva):
        for index in range(number('<H', pe+6)):
            at = sections+40*index
            start, size = number('<I', at+12), number('<I', at+16)
            if start <= rva < start+size:
                result = number('<I', at+20)+rva-start
                if result < len(data):
                    return result
        raise ValueError('Invalid PE RVA')

    export_rva = number('<I', pe+24+112)
    if not export_rva:
        raise ValueError('DLL has no exports')
    export = offset(export_rva)
    names = number('<I', export+24)
    if names > 65536:
        raise ValueError('Invalid PE export count')
    table = offset(number('<I', export+32))
    exports = []
    for index in range(names):
        at = offset(number('<I', table+index*4))
        end = data.find(b'\0', at, min(at+256, len(data)))
        if end < 0:
            raise ValueError('Invalid PE export name')
        exports.append(data[at:end].decode('ascii'))
    missing = sorted(set(REQUIRED)-set(exports))
    if missing:
        raise ValueError('Missing API exports: '+', '.join(missing))
    return {'path': str(Path(path).resolve()), 'sha256': hashlib.sha256(data).hexdigest().upper(),
            'machine': 'AMD64', 'required_exports': list(REQUIRED),
            'exports': exports, 'loaded': False, 'hardware_tested': False}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('dll', type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(inspect(args.dll), indent=2))
    except (OSError, ValueError) as error:
        parser.exit(1, str(error)+'\n')
