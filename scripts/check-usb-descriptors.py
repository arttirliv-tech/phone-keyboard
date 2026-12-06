"""Validate the shared CH573F/CH582F composite descriptor without touching hardware."""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
source = (root / 'firmware/ch582f/usb_device.c').read_text()


def array(name):
    body = re.search(r'\b' + name + r'\[\]\s*=\s*\{(.*?)\};', source, re.S)[1]
    body = re.sub(r'//[^\n]*', '', body)
    body = re.sub(r'sizeof\((\w+)\)', lambda m: str(len(array(m[1]))), body)
    return bytes(int(item.strip(), 0) for item in body.split(',') if item.strip())


config = array('configDescriptor')
assert len(config) == int.from_bytes(config[2:4], 'little') == 125
assert config[:2] == bytes([9, 2]) and config[4] == 4
descriptors = []
offset = 0
while offset < len(config):
    size = config[offset]
    assert size >= 2 and offset + size <= len(config), f'Invalid descriptor at {offset}'
    descriptors.append(config[offset:offset + size])
    offset += size
interfaces = {}
current = None
addresses = set()
for desc in descriptors:
    if desc[1] == 4:
        assert len(desc) == 9 and desc[3] == 0 and desc[2] not in interfaces
        current = {'descriptor': desc, 'endpoints': [], 'functional': []}
        interfaces[desc[2]] = current
    elif desc[1] == 5:
        assert len(desc) == 7 and desc[2] not in addresses
        addresses.add(desc[2]); current['endpoints'].append(desc)
    elif desc[1] == 0x24:
        current['functional'].append(desc)
assert set(interfaces) == {0, 1, 2, 3}
assert [interfaces[i]['descriptor'][5] for i in range(4)] == [3, 3, 2, 10]
for face in interfaces.values():
    assert len(face['endpoints']) == face['descriptor'][4]
assert next(d for d in descriptors if d[1] == 0x0B) == bytes([8, 0x0B, 2, 2, 2, 2, 1, 0])
assert bytes([5, 0x24, 6, 2, 3]) in interfaces[2]['functional'], 'CDC union must bind 2 -> 3'
assert bytes([5, 0x24, 1, 0, 3]) in interfaces[2]['functional'], 'Call management data interface'
assert bytes([4, 0x24, 2, 2]) in interfaces[2]['functional'], 'Line coding/control support'
assert interfaces[2]['endpoints'] == [bytes([7, 5, 0x84, 3, 8, 0, 16])]
assert {d[2] for d in interfaces[3]['endpoints']} == {3, 0x83}
assert all(d[3] == 2 and int.from_bytes(d[4:6], 'little') == 64 for d in interfaces[3]['endpoints'])
assert all(d[3] == 3 for i in (0, 1) for d in interfaces[i]['endpoints'])
assert "'firmware/ch582f'" in (root / 'scripts/build-ch573f.ps1').read_text()
print('PASS: CH573F/CH582F shared 125-byte descriptor, 4 interfaces, HID separation, CDC IAD/union, endpoints and packet sizes. No hardware accessed.')
