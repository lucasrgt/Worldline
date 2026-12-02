"""A rejected game invariant needs a valid control, activation and evidence of the failure."""
import hashlib
from pathlib import Path
import tempfile
import unittest

import run

HEADER = "SENSITIVITY_ARMED skip-chunk-save\nSENSITIVITY_INSTALLED net/minecraft/src/ChunkProviderServer sites=1\n"
WITNESS = "SENSITIVITY_EXERCISED skipped chunk save at 16,16\n"
TRACE = (
    'Exception in thread "main" java.lang.reflect.InvocationTargetException\n'
    "Caused by: java.lang.IllegalStateException: unloaded chest item lost\n"
    "\tat SavesB173Cases.require(SavesB173Cases.java:199)\n"
    "\tat SavesB173WorldCases.chunkUnloadSaveReload(SavesB173WorldCases.java:68)\n"
    "\tat SavesCases.execute(SavesCases.java:39)\n"
)


class SaveRejectionTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        for arm in ("control", "candidate"):
            (self.root / arm / "run/world/region").mkdir(parents=True)
        self.control = self.root / "control/observation"
        self.control.write_bytes(b"authenticated digest\n")
        self.log = self.root / "candidate/observation.log"
        self.log.write_text(HEADER + WITNESS + TRACE)
        self.runner = self.root / "runner.log"
        self.runner.write_text(f"saves oracle failed: save twin failed (exit 1, log {self.log.resolve()}):\n")
        self.base = dict(domain="saves", mutant="skip-chunk-save", status="inconclusive",
                         expected=hashlib.sha256(self.control.read_bytes()).hexdigest())

    def outcome(self):
        return run.classify(self.root, self.base, 1)

    def test_terminating_case_assertion(self):
        row = self.outcome()
        self.assertEqual("detected", row["status"])
        self.assertEqual("case-assertion", row["rejection"]["kind"])
        self.assertEqual("candidate/observation.log", row["first"]["source"])
        self.assertNotIn("candidate", row)
        self.assertIn("unloaded chest item lost", row["first"]["candidate"])

    def test_unrelated_crash_or_unauthenticated_failure(self):
        for text in (HEADER + TRACE, HEADER + WITNESS * 2 + TRACE,
                     HEADER + WITNESS + TRACE.replace("SavesB173Cases.require", "Other.require"),
                     HEADER + WITNESS + TRACE + 'Exception in thread "main" java.lang.OutOfMemoryError\n'):
            with self.subTest(text=text):
                self.log.write_text(text)
                self.assertEqual("inconclusive", self.outcome()["status"])
        self.log.write_text(HEADER + WITNESS + TRACE)
        self.control.write_text("different control")
        self.assertEqual("inconclusive", self.outcome()["status"])

    def test_inspector_and_region_must_agree(self):
        self.log.write_text(HEADER + WITNESS)
        self.runner.write_text("saves oracle failed: invalid chunk sector 99+0\n")
        for arm, word in (("control", 2 * 256 + 1), ("candidate", 99 * 256)):
            path = self.root / arm / "run/world/region/r.0.0.mcr"
            path.write_bytes(word.to_bytes(4, "big") + bytes(3 * 4096 - 4))
        row = self.outcome()
        self.assertEqual("detected", row["status"])
        self.assertEqual("invalid-region-sector", row["rejection"]["kind"])
        self.assertIn("offset=2 sectors=1", row["first"]["control"])
        self.runner.write_text("saves oracle failed: invalid chunk sector 98+0\n")
        self.assertEqual("inconclusive", self.outcome()["status"])
        self.runner.write_text("saves oracle failed: invalid chunk sector 99+0\n")
        for arm in ("control", "candidate"):
            path = self.root / arm / "run/world/region/r.0.0.mcr"
            path.with_name("r.1.0.mcr").write_bytes(path.read_bytes())
        self.assertEqual("inconclusive", self.outcome()["status"])
        self.runner.write_text("saves oracle failed: disk full\n")
        self.assertEqual("inconclusive", self.outcome()["status"])


if __name__ == "__main__":
    unittest.main()
