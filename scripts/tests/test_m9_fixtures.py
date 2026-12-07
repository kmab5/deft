import base64
import runpy
import struct
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile
import zlib
from pathlib import Path


class DeviceFixtureTest(unittest.TestCase):
    def test_plain_and_zipped_harbors_embed_the_same_visible_png(self):
        create = runpy.run_path(str(Path(__file__).resolve().parents[1] / "m9-fixtures.py"))["create"]
        with tempfile.TemporaryDirectory() as temporary:
            folder = Path(temporary) / "books"
            create(folder)
            with zipfile.ZipFile(folder / "Return.fb2.zip") as archive:
                sources = ((folder / "Harbor.fb2").read_bytes(), archive.read("return.fb2"))
            for source in sources:
                root = ET.fromstring(source)
                image = root.find(".//{*}body//{*}image")
                target = image.attrib["{http://www.w3.org/1999/xlink}href"][1:]
                data = base64.b64decode(root.find(f"{{*}}binary[@id='{target}']").text)
                width, height = struct.unpack(">II", data[16:24])
                self.assertGreaterEqual(width, 240)
                self.assertGreaterEqual(height, 120)
                offset = 8
                pixels = bytearray()
                while offset < len(data):
                    size = int.from_bytes(data[offset:offset + 4], "big")
                    chunk = data[offset + 4:offset + 8 + size]
                    self.assertEqual(zlib.crc32(chunk), int.from_bytes(data[offset+8+size:offset+12+size], "big"))
                    if chunk[:4] == b"IDAT":
                        pixels.extend(chunk[4:])
                    offset += size + 12
                self.assertTrue(zlib.decompress(pixels))
