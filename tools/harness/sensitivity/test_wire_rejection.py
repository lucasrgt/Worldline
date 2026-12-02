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
