"""A frozen string alone cannot establish that an executable produced it."""
import json
import tempfile
import unittest
from pathlib import Path

import protocol_candidate as replay


class CandidateSignalsTest(unittest.TestCase):
    def test_frozen_control_needs_a_launch_and_both_signals(self):
        _, cases = replay.catalog()
        row = cases["m111-fixed-seed-terrain"]
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            case = base / row["case"]
            case.mkdir()
            lines = [f"WORLDLINE_M111_TERRAIN={row['expectedSignal']}",
                     f"WORLDLINE_M111_SIGNATURE={row['expectedSignature']}"]
            log = case / "child.log"
            log.write_text("\n".join(lines) + "\n")
            self.assertEqual("INTERNAL_CONTROL", replay.result(row, base, "PASS", "")["status"])
            marker = case / "launch-123.json"
            marker.write_text("{}")
            with self.assertRaises(ValueError):
                replay.result(row, base, "PASS", "")
            marker.write_text(json.dumps(dict(pid=123, executable=str(base / "candidate"), directory=str(case))))
            self.assertEqual("PASS", replay.result(row, base, "PASS", "")["status"])
            log.write_text(lines[1] + "\n")
            self.assertEqual("ERROR", replay.result(row, base, "PASS", "")["status"])
            marker.rename(marker.with_suffix(".failed"))
            with self.assertRaises(ValueError):
                replay.result(row, base, "PASS", "")


if __name__ == "__main__":
    unittest.main()
