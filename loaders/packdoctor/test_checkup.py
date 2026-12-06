"""Static checks and the report on first-party fixtures: every planted problem is found once per mod involved,
the per-author export holds only that author's data, and the baseline comparison marks new, known and fixed."""

import json
from pathlib import Path
import re
import tempfile
import unittest

import fixtures
from pack_doctor import main

SCRATCH = tempfile.TemporaryDirectory(prefix="pack-doctor-test-")
BUILT = {}


def setUpModule():
    BUILT.update(fixtures.build(Path(SCRATCH.name) / "fixtures"))


def tearDownModule():
    SCRATCH.cleanup()


def check(manifest, out, *extra):
    code = main(["check", str(manifest), "--vanilla", str(BUILT["vanilla"]), "--out", str(out), *extra])
    return code, json.loads((out / "report.json").read_text())


class StaticChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.out = Path(SCRATCH.name) / "pack"
        cls.code, cls.report = check(BUILT["pack"], cls.out)

    def titles(self, mod):
        return sorted(f["check"] for f in self.report["findings"] if f["mod"] == mod)

    def test_exit_code_and_verdicts(self):
        self.assertEqual(self.code, 1)
        self.assertEqual({m["id"]: m["verdict"] for m in self.report["mods"]},
                         dict.fromkeys(["pd-alpha", "pd-beta", "pd-gamma", "pd-mixa", "pd-mixb"], "broken"))

    def test_each_planted_problem(self):
        self.assertEqual(self.titles("pd-alpha"), ["class-overlap.base-class", "registry.block-collision",
                                                    "registry.tile-collision"])
        self.assertEqual(self.titles("pd-beta"), ["class-overlap.base-class", "registry.block-collision",
                                                   "registry.tile-collision"])
        self.assertEqual(self.titles("pd-gamma"), ["dependencies.java-level", "dependencies.missing",
                                                    "registry.block-collision"])
        self.assertEqual(self.titles("pd-mixa"), ["class-overlap.mixin-target", "dependencies.missing"])
        self.assertEqual(self.titles("pd-mixb"), ["class-overlap.mixin-target"])

    def test_sites_severities_and_links(self):
        by = {(f["mod"], f["check"]): f for f in self.report["findings"]}
        block = by["pd-beta", "registry.block-collision"]
        self.assertEqual((block["class"], block["method"], block["severity"]), ("PdBetaBlock", "<init>()V", "broken"))
        self.assertEqual(block["related"], [by["pd-alpha", "registry.block-collision"]["id"]])
        self.assertIn("MLProp blockId default", " ".join(by["pd-alpha", "registry.block-collision"]["evidence"]))
        self.assertEqual(by["pd-gamma", "dependencies.missing"]["severity"], "info")
        self.assertEqual(by["pd-mixa", "dependencies.missing"]["severity"], "broken")
        vanilla = by["pd-gamma", "registry.block-collision"]
        self.assertEqual((vanilla["title"], vanilla["severity"]), ("replaces the official block with id 1", "warning"))
        self.assertTrue(all(re.fullmatch(r"PD-[A-Z]+-[0-9a-f]{10}", f["id"]) for f in self.report["findings"]))

    def test_config_moves_an_id(self):
        code, report = check(BUILT["configured"], Path(SCRATCH.name) / "configured")
        self.assertEqual((code, report["findings"]), (0, []))

    def test_contract_evidence_is_current(self):
        def portable(value):
            if isinstance(value, dict):
                return {k: portable(v) for k, v in value.items() if k != "sha256"}
            return [portable(v) for v in value] if isinstance(value, list) else value
        sample = json.loads((fixtures.HERE / "report.json").read_text())
        self.assertEqual(portable(self.report), portable(sample), "run fixtures.py --sample")

    def test_page_is_self_contained(self):
        page = (self.out / "report.html").read_text()
        self.assertNotRegex(page, r"(?i)(src|href)=\"(https?:)?//")
        self.assertIn("default-src 'none'", page)
        embedded = re.search(r'<script type="application/json" id="report-data">(.*?)</script>', page, re.S)[1]
        self.assertEqual(json.loads(embedded.replace("<\\/", "</")), self.report)


class Diff(unittest.TestCase):
    def test_moved_id_and_map(self):
        out = Path(SCRATCH.name) / "diff"
        code = main(["diff", str(BUILT["old"]), str(BUILT["new"]), "--vanilla", str(BUILT["vanilla"]),
                     "--out", str(out)])
        self.assertEqual(code, 1)
        mapping = json.loads((out / "idmap.json").read_text())
        self.assertEqual((mapping["blocks"], mapping["items"], mapping["unmapped"]), ({"200": 201}, {}, []))
        report = json.loads((out / "diff.json").read_text())
        moved = [f for f in report["findings"] if f["check"] == "diff.id-moved"]
        self.assertEqual([f["title"] for f in moved], ["block PdAlphaBlock moved from 200 to 201"])
        self.assertEqual(moved[0]["repro"]["command"], "pack-doctor heal WORLD --from OLD --to NEW")
        self.assertIn("diff.archive", {f["check"] for f in report["findings"]})


class Exports(unittest.TestCase):
    def test_author_export_drops_everything_else(self):
        out = Path(SCRATCH.name) / "author"
        _, report = check(BUILT["pack"], out)
        self.assertEqual(main(["report", str(out / "report.json"), "--author", "Fixture Author B"]), 0)
        scoped = json.loads((out / "authors/report-Fixture-Author-B.json").read_text())
        self.assertEqual([m["id"] for m in scoped["mods"]], ["pd-beta", "pd-mixb"])
        self.assertEqual({f["mod"] for f in scoped["findings"]}, {"pd-beta", "pd-mixb"})
        page = (out / "authors/report-Fixture-Author-B.html").read_text()
        for absent in ("Fixture Author A", "pd-alpha.jar", "pd-gamma", "PdMixinA"):
            self.assertNotIn(absent, page)
        ids = {f["id"] for f in scoped["findings"]}
        self.assertTrue(all(set(f["related"]) <= ids for f in scoped["findings"]))
        self.assertEqual(main(["report", str(out / "report.json"), "--author", "Nobody"]), 2)

    def test_baseline_marks_new_known_and_fixed(self):
        old = Path(SCRATCH.name) / "baseline-old"
        check(BUILT["old"], old)
        _, report = check(BUILT["pack"], Path(SCRATCH.name) / "baseline-new", "--baseline", str(old / "report.json"))
        self.assertEqual({f["status"] for f in report["findings"]}, {"new"})
        later = Path(SCRATCH.name) / "baseline-later"
        _, again = check(BUILT["old"], later, "--baseline",
                         str(Path(SCRATCH.name) / "baseline-new/report.json"))
        self.assertEqual(again["findings"], [])
        self.assertEqual({f["mod"] for f in again["fixed"]}, {"pd-alpha", "pd-beta", "pd-gamma", "pd-mixa", "pd-mixb"})
        self.assertTrue(all(f["status"] == "fixed" for f in again["fixed"]))
        _, same = check(BUILT["pack"], Path(SCRATCH.name) / "baseline-same", "--baseline",
                        str(Path(SCRATCH.name) / "baseline-new/report.json"))
        self.assertEqual({f["status"] for f in same["findings"]}, {"known"})


if __name__ == "__main__":
    unittest.main()
