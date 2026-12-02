"""A frozen string alone cannot establish that an executable produced it."""
import json
import tempfile
import unittest
from pathlib import Path

import protocol_candidate as replay


class CandidateSignalsTest(unittest.TestCase):
    def test_candidate_plans_resolve_only_supported_smokes(self):
        _, rows = replay.catalog()
        for case in ("m20-server-bootstrap", "m121-fixed-seed-region", "m324-furnace-rest-smelts", "m338-furnace-fuel-set", "m370-remaining-furnace-smelts",
                     "m318-gold-diamond-tool-crafts", "m323-iron-tool-crafts", "m347-gold-diamond-hoes",
                     "m563-nether-exit-create-set", "m24-play-pose", "m25-player-movement", "m48-inventory-observation",
                     "m49-held-item-peer", "m50-drop-held-item", "m51-dropped-item-spawn", "m52-item-collection",
                     "m53-held-block-placement", "m54-chest-window", "m55-accepted-personal-transaction",
                     "m59-chest-transfer"):
            self.assertTrue(replay.runnable(rows[case]))
        for case in ("m147-piston-push-limit", "m501-sw-entity-item-grounding", "p29-server-list-ping"):
            self.assertFalse(replay.runnable(rows[case]))
        with self.assertRaises(ValueError):
            replay.runnable(dict(rows["m324-furnace-rest-smelts"], runner="Run"))

    def test_specialized_signal_comes_from_the_child(self):
        _, rows = replay.catalog()
        for case, prefix in (("m324-furnace-rest-smelts", "WORLDLINE_M324_SMELT="),
                             ("m318-gold-diamond-tool-crafts", "WORLDLINE_M318_CRAFT="),
                             ("m24-play-pose", "WORLDLINE_M24_OBSERVED=")):
            row = rows[case]
            with tempfile.TemporaryDirectory() as tmp:
                base = Path(tmp)
                directory = base / case
                directory.mkdir()
                sig = "WORLDLINE_" + case.split("-")[0].upper() + "_SIGNATURE="
                (directory / "child.log").write_text(prefix + row["expectedSignal"] + "\n"
                                                     + sig + row["expectedSignature"] + "\n")
                self.assertEqual("INTERNAL_CONTROL", replay.result(row, base, "PASS", "")["status"])
                (directory / "launch-123.json").write_text(json.dumps(dict(
                    pid=123, executable=str(base / "candidate"), directory=str(directory))))
                self.assertEqual("PASS", replay.result(row, base, "PASS", "")["status"])
                (directory / "child.log").write_text(sig + row["expectedSignature"] + "\n")
                self.assertEqual("ERROR", replay.result(row, base, "PASS", "")["status"])

    def test_two_process_scenarios_require_both_launches(self):
        _, rows = replay.catalog()
        for case_id, marker in (("m20-server-bootstrap", "WORLDLINE_M20_OBSERVED="),
                                ("m121-fixed-seed-region", "WORLDLINE_M121_REGION="),
                                ("m59-chest-transfer", "WORLDLINE_M59_OBSERVED=")):
            row = rows[case_id]
            signature = "WORLDLINE_" + case_id.split("-")[0].upper() + "_SIGNATURE="
            with tempfile.TemporaryDirectory() as tmp:
                base = Path(tmp)
                case = base / case_id
                case.mkdir()
                (case / "child.log").write_text(marker + row["expectedSignal"] + "\n"
                                                + signature + row["expectedSignature"] + "\n")
                for pid, status in ((1001, "ERROR"), (1002, "PASS")):
                    (case / f"launch-{pid}.json").write_text(json.dumps(dict(
                        pid=pid, executable=str(base / "candidate"), directory=str(case))))
                    self.assertEqual(status, replay.result(row, base, "PASS", "")["status"])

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
            timing = case / "timing.properties"
            timing.write_text("queueWaitMs=150000\nchildRunMs=20\ntimeoutSeconds=120\ntimeoutExpired=false\n")
            receipt = replay.result(row, base, "PASS", "")
            self.assertEqual(("PASS", "150000", "20"), (receipt["status"], receipt["queueWaitMs"], receipt["childRunMs"]))
            with self.assertRaises(ValueError):
                replay.result(row, base, "FAIL", "timed out after 120s")
            log.write_text(lines[1] + "\n")
            self.assertEqual("ERROR", replay.result(row, base, "PASS", "")["status"])
            marker.rename(marker.with_suffix(".failed"))
            with self.assertRaises(ValueError):
                replay.result(row, base, "PASS", "")


if __name__ == "__main__":
    unittest.main()
