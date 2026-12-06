"""Exercise report semantics by mutating private copies of frozen Worldline observations."""
import hashlib
import os
from pathlib import Path
import tempfile
import unittest

from trace_diff import compare, render

ROOT = Path(__file__).resolve().parents[2]
LOCK = ROOT / "evidence/b1.7.3/vanilla/server-simulation/m1-world.trace"
CLIENT = ROOT / "evidence/b1.7.3/vanilla/client-simulation/basics.trace"
WIRE = ROOT / "evidence/b1.7.3/vanilla/wire/session.trace"
SAVE = ROOT / "evidence/b1.7.3/vanilla/saves/fresh-world.digest"


class TraceDiffTest(unittest.TestCase):
    def edit(self, path, modify):
        lines = path.read_text().splitlines(keepends=True)
        modify(lines)
        with tempfile.TemporaryDirectory() as temp:
            change = Path(temp, "observed")
            change.write_text("".join(lines))
            return compare(path, change, 1)

    def test_server_field_and_context(self):
        def mutate(lines):
            i = next(i for i, s in enumerate(lines) if s.startswith("b "))
            parts = lines[i].split()
            parts[-1] = str(int(parts[-1]) ^ 1)
            lines[i] = " ".join(parts) + "\n"
        report = self.edit(LOCK, mutate)
        self.assertEqual(set(report["first"]["fields"]), {"meta"})
        self.assertEqual(report["differingRows"], 1)
        self.assertEqual(len(report["first"]["expectedContext"]), 3)
        self.assertEqual(len(report["propagation"]["blocks"]), 1)

    def test_client_key_input_precedes_tick(self):
        def mutate(lines):
            i = lines.index("i key forward down\n")
            lines[i] = "i key forward up\n"
        report = self.edit(CLIENT, mutate)
        self.assertEqual(report["first"]["tick"], 3)
        self.assertEqual(report["differingRows"], 1)
        self.assertIn("tick 3", render(report))

    def test_wire_quoted_payload_and_propagation(self):
        def mutate(lines):
            i = next(i for i, line in enumerate(lines) if 'str="WirePlayer"' in line)
            lines[i] = lines[i].replace('str="WirePlayer"', 'str="two words"')
            i = next(i for i, line in enumerate(lines) if " BlockChange " in line)
            lines[i] = lines[i].replace("block=0:0", "block=1:0")
        r = self.edit(WIRE, mutate)
        self.assertEqual(r["first"]["fields"], {"str": {"expected": '"WirePlayer"', "observed": '"two words"'}})
        self.assertEqual(r["first"]["tick"], 2)
        self.assertEqual(len(r["propagation"]["packets"]), 2)
        self.assertIn("(10,70,8)", r["propagation"]["blocks"])

    def test_saves_deletion_does_not_shift_other_chunks(self):
        def mutate(lines):
            del lines[next(i for i, line in enumerate(lines) if line.startswith("chunk "))]
        r = self.edit(SAVE, mutate)
        self.assertEqual(r["differingRows"], 1)
        self.assertIsNone(r["first"]["tick"])
        self.assertIsNotNone(r["first"]["observed"])
        self.assertTrue(r["first"]["observedContext"])
        self.assertEqual(len(r["propagation"]["chunks"]), 1)
        self.assertIn("region/", next(iter(r["propagation"]["chunks"])))

    def test_match_and_eof(self):
        self.assertTrue(compare(WIRE, WIRE)["matched"])
        r = self.edit(SAVE, lambda rows: rows.__setitem__(-1, rows[-1].rstrip("\n")))
        self.assertEqual(set(r["first"]["fields"]), {"lineEnding"})

    def test_different_formats(self):
        with self.assertRaisesRegex(ValueError, "formats differ"):
            compare(SAVE, WIRE)

    @unittest.skipUnless(os.environ.get("WORLDLINE_DIFF_TERRAIN"), "local m111 overworld trace not supplied")
    def test_frozen_terrain_column(self):
        p = Path(os.environ["WORLDLINE_DIFF_TERRAIN"])
        pins = (ROOT / "evidence/b1.7.3/vanilla/worldgen/digests.sha256").read_text().splitlines()
        expected = next(row.split()[2] for row in pins if row.startswith("m111 0 "))
        self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(), expected)

        def mutate(lines):
            i = next(i for i, line in enumerate(lines) if line.startswith("-4 -4 "))
            fields = lines[i].split()
            fields[3] = "meta=" + "f" * 64
            lines[i] = " ".join(fields) + "\n"

        r = self.edit(p, mutate)
        self.assertEqual(set(r["first"]["fields"]), {"meta"})
        self.assertIsNone(r["first"]["tick"])
        self.assertIn("0 -4 -4", r["propagation"]["chunks"])


if __name__ == "__main__":
    unittest.main()
