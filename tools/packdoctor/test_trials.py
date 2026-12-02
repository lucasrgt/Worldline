"""Observe failures, invalid selections and successful reductions through the real report writer."""
from pathlib import Path
import json
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

from doctor import Session
from pack_model import Model


class TrialReports(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.world = self.root / "world"
        self.world.mkdir()
        self.script = self.root / "action"
        self.script.write_text("place")
        old = dict(mods={}, order=[], config={"probe": {"properties": {"id": "210"}}})
        new = dict(mods={}, order=[], config={"probe": {"properties": {"id": "211"}}})
        self.model = Model(old, new)

    def session(self, body):
        command = self.root / "observer.py"
        command.write_text("import sys, json\nfrom pathlib import Path\n" + body)
        run = self.root / "run"
        run.mkdir()
        return Session(self.model, run, self.world, self.script, [sys.executable, str(command)])

    def check_reports(self, session, statuses):
        for trial, status in zip(session.trials.values(), statuses, strict=True):
            base = session.directory / trial["directory"] / "playtest"
            data = json.loads((base / "report.json").read_text())
            self.assertEqual(data["checks"][0]["status"], status)
            self.assertEqual(ET.parse(base / "junit.xml").getroot().get("tests"), "1")
            self.assertIn("Playtest", (base / "index.html").read_text())

    def test_endpoints(self):
        session = self.session('d=json.loads(Path(sys.argv[1]).read_text())\n'
                               'Path(d["observation"]).write_text(json.dumps(d["pack"]["config"]))')
        self.assertEqual(session.analyze()["solution"], (0,))
        self.check_reports(session, ["passed","passed"])
        self.assertEqual([t["reproducesNew"] for t in session.trials.values()], [False, True])

    def test_invalid(self):
        session = self.session("sys.exit(77)")
        with self.assertRaisesRegex(RuntimeError, "loader"):
            session.analyze()
        self.check_reports(session, ["skipped","skipped"])

    def test_missing(self):
        session = self.session("")
        with self.assertRaisesRegex(RuntimeError, "without writing"):
            session.analyze()
        self.check_reports(session, ["failed"])
