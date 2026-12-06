import base64
from html.parser import HTMLParser
import json
from pathlib import Path
import struct
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zlib

from playtest_report import main
from report_inputs import receipt

ROOT = Path(__file__).resolve().parents[2]
RECEIPT = ROOT / "evidence/1.2.5/vanilla/protocol/receipts/verify.properties"
CLIENT = ROOT / "evidence/b1.7.3/vanilla/client-simulation/basics.trace"


def png(path, width, rgba):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, 1, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(b"\x00" + bytes(rgba))) + chunk(b"IEND", b""))


class Images(HTMLParser):
    def __init__(self):
        super().__init__()
        self.images = []

    def handle_starttag(self, tag, attrs):
        if tag == "img":
            self.images.append(dict(attrs)["src"])


class ReportTest(unittest.TestCase):
    def test_bundle_with_failing_trace_and_passing_receipt(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            bad = root / "bad.trace"
            bad.write_bytes(CLIENT.read_bytes().replace(b"i key forward down", b"i key forward up", 1))
            contract = root / "item.contract"
            contract.write_text("schema=worldline.playtest.contract.v1\nid=item\nscenario=pick\n"
                                "subject=probe:item\nexpect=delta\nobserve=inventory@player\n")
            xml = root / "coverage.xml"
            xml.write_text('<report><package><counter type="LINE" covered="1" missed="0"/></package>'
                           '<counter type="LINE" covered="4" missed="1"/></report>')
            result = main(["--out", str(root), "--receipt", str(RECEIPT), "--contract", str(contract),
                           "--coverage", "probe", str(xml), "--trace", "b1.7.3", "vanilla", "client-simulation",
                           "case", "control", "<script>alert(1)</script>", str(CLIENT), str(bad)])
            self.assertEqual(result, 3)
            output = json.loads((root / "report.json").read_text())
            self.assertEqual(output["coverage"][0]["counters"]["LINE"], {"covered": 4, "total": 5})
            self.assertEqual(output["contracts"][0]["observe"], "inventory@player")
            self.assertEqual(output["checks"][-1]["diff"]["first"]["tick"], 3)
            self.assertEqual(ET.parse(root / "junit.xml").getroot().get("failures"), "1")
            html = (root / "index.html").read_text()
            self.assertNotIn("<script>", html)
            self.assertIn("&lt;script&gt;", html)

    def test_inconclusive_or_incomplete_receipt(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "receipt.properties"
            original = RECEIPT.read_text()
            for result, status in [("1/2 official MATCH", "failed"), ("unknown", "skipped")]:
                path.write_text(original.replace("13/13 scenarios, 2/2 official MATCH", result))
                self.assertEqual({r["status"] for r in receipt(path)}, {status})

    def test_alpha_and_dimensions(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            a, b = root / "a.png", root / "b.png"
            png(a, 1, [200, 40, 30, 255])
            png(b, 2, [200, 40, 30, 254, 0, 0, 0, 0])
            self.assertEqual(main(["--out", str(root), "--frame", "b1.7.3", "vanilla", "drawScreen", str(a), str(b)]), 3)
            row = json.loads((root / "report.json").read_text())["checks"][0]
            self.assertEqual(row["frame"]["changedPixels"], 2)
            self.assertEqual(row["frame"]["maxChannelDifference"], 255)
            parser = Images()
            parser.feed((root / "index.html").read_text())
            self.assertEqual(len(parser.images), 3)
            for value in parser.images:
                self.assertTrue(base64.b64decode(value.removeprefix("data:image/png;base64,")).startswith(b"\x89PNG"))


if __name__ == "__main__":
    unittest.main()
