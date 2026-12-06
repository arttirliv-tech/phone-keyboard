"""Offline PE parser tests; synthetic DLL fixtures never execute code."""
import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('inspect_ch375_api', Path(__file__).parents[1]/'inspect-ch375-api.py')
api = importlib.util.module_from_spec(spec)
spec.loader.exec_module(api)


class ApiTests(unittest.TestCase):
    def fixture(self, names=api.REQUIRED, machine=0x8664):
        data = bytearray(2048)
        def put(fmt, at, value): struct.pack_into(fmt, data, at, value)
        data[:2] = b'MZ'; put('<I', 0x3c, 0x80); data[0x80:0x84] = b'PE\0\0'
        put('<H', 0x84, machine); put('<H', 0x86, 1); put('<H', 0x94, 240)
        put('<H', 0x96, 0x2000); put('<H', 0x98, 0x20b)
        put('<I', 0x108, 0x1000)
        put('<I', 0x194, 0x1000); put('<I', 0x198, 1536); put('<I', 0x19c, 0x200)
        put('<I', 0x218, len(names)); put('<I', 0x220, 0x1040)
        at = 0x300
        for index, name in enumerate(names):
            put('<I', 0x240+4*index, at+0xe00)
            raw = name.encode()+b'\0'; data[at:at+len(raw)] = raw; at += len(raw)
        return data

    def inspect(self, data):
        with tempfile.TemporaryDirectory() as folder:
            dll = Path(folder)/'CH375DLL64.dll'; dll.write_bytes(data)
            return api.inspect(dll)

    def test_missing(self):
        with tempfile.TemporaryDirectory() as folder:
            with self.assertRaises(FileNotFoundError): api.inspect(Path(folder)/'absent.dll')

    def test_wrong_architecture(self):
        with self.assertRaisesRegex(ValueError, 'architecture'): self.inspect(self.fixture(machine=0x14c))

    def test_missing_export(self):
        with self.assertRaisesRegex(ValueError, 'CH375SetExclusive'): self.inspect(self.fixture(names=api.REQUIRED[:-1]))

    def test_valid(self):
        result = self.inspect(self.fixture())
        self.assertFalse(result['loaded']); self.assertFalse(result['hardware_tested'])
        self.assertEqual(result['exports'], list(api.REQUIRED))

    def test_malformed(self):
        for data in (b'', b'MZ', self.fixture()[:0x300]):
            with self.subTest(length=len(data)), self.assertRaises(ValueError): self.inspect(data)


if __name__ == '__main__': unittest.main()
