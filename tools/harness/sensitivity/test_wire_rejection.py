from pathlib import Path
import tempfile
import unittest

import wire_rejection


class WireClockTest(unittest.TestCase):
    def test_requires_matching_rejection_and_control_clock(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            lines = "client\tsequence\ttick\tpacket\tvalue\nC1\t2\t1\t4\t5\nC1\t9\t5\t4\t5\n"
            for name in ("control", "candidate"):
                (root / name).mkdir()
                (root / name / "clock.tsv").write_text(lines)
            log = root / "runner.log"
            log.write_text('Exception in thread "main" java.lang.IllegalStateException: invalid UpdateTime sequence: 5\n'
                           '\tat WireNormalizer.checkTime(WireNormalizer.java:150)\n')
            self.assertIsNone(wire_rejection.find(root))
            candidate = root / "candidate/clock.tsv"
            candidate.write_text(lines.replace("1\t4\t5", "1\t4\t6"))
            first, detail = wire_rejection.find(root)
            self.assertEqual(first["tick"], 1)
            self.assertEqual(detail["rejected_sequence"], 9)
            candidate.write_text(candidate.read_text().replace("C1\t9", "C1\t4\t2\t9\t0\nC1\t9"))
            self.assertIsNone(wire_rejection.find(root))
            (root / "control/clock.tsv").unlink()
            self.assertIsNone(wire_rejection.find(root))

    def test_chunk_timeout_requires_corresponding_wire_bytes_and_coordinates(self):
        header = "client\tsequence\ttick\tfields\traw_sha256\n"
        fields = "C1\t6\t6\tcx=0 cz=0 load=true\t"
        timeout = ("Caused by: java.lang.IllegalStateException: timed out waiting for overworld-chunks-49 "
                   "after 400 steps waiting for chunks\n\tat OfficialClientOps.failTimeout(OfficialClientOps.java:80)")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for arm in ("control", "candidate"):
                (root / arm).mkdir()
            log = root / "runner.log"
            log.write_text(timeout)
            (root / "control/prechunk.tsv").write_text(header + fields + "a" * 64 + "\n")
            candidate = root / "candidate/prechunk.tsv"
            changed = fields.replace("cz=0", "cz=1")
            for value, digest in [(changed, "a"), (changed.replace("cx=0", "cx=1"), "b"), (fields, "b")]:
                candidate.write_text(header + value + digest * 64 + "\n")
                self.assertIsNone(wire_rejection.prechunk(root))
            candidate.write_text(header + changed + "b" * 64 + "\n")
            first, detail = wire_rejection.prechunk(root)
            self.assertEqual(first["tick"], 6)
            self.assertEqual(detail["candidate_packet_sha256"], "b" * 64)
            log.write_text(timeout.replace("overworld-chunks-49", "player-spawn"))
            self.assertIsNone(wire_rejection.prechunk(root))
