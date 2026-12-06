"""Tests for demo_probe_pairs: catalog integrity, 1.2.5 base PIN resolution, and pair runner checks."""

from pathlib import Path
import tempfile
import unittest

import demo_probe_pairs
from facts import ROOT
import fixtures
from pack_input import pin_lines


class ProbePairDemoTests(unittest.TestCase):
    def test_catalog_descriptors_and_bases_exist(self):
        self.assertGreaterEqual(len(demo_probe_pairs.PAIRS), 10)
        for spec in demo_probe_pairs.PAIRS:
            if spec["base"]:
                lines = pin_lines(spec["base"])
                self.assertTrue(any(l.startswith("loader.") for l in lines), spec["base"])
            for mod in [*spec["mods"], *(spec["client"] or ())]:
                descriptor = ROOT / "artifacts/mods" / f"{mod}.properties"
                self.assertTrue(descriptor.is_file(), f"missing descriptor: {descriptor}")

    def test_pin_lines_resolves_b173_and_125(self):
        b173 = pin_lines("modloadermp")
        mc125 = pin_lines("forge-1.2.5")
        self.assertTrue(any(line.startswith("game=b1.7.3") for line in b173))
        self.assertTrue(any(line.startswith("game=1.2.5") for line in mc125))

    def test_run_pairs_detects_match_and_mismatch_on_fixtures(self):
        with tempfile.TemporaryDirectory(prefix="pack-doctor-pairs-") as tmp:
            root = Path(tmp)
            built = fixtures.build(root / "fixtures")
            pairs = [
                demo_probe_pairs.pair(
                    "alpha-beta-pair",
                    "",
                    (built["loader"], built["alpha"], built["beta"]),
                    1,
                    [("class-overlap.base-class", "broken"),
                     ("registry.tile-collision", "broken")],
                ),
                demo_probe_pairs.pair(
                    "mixin-pair",
                    "",
                    (built["loader"], built["mixa"], built["mixb"]),
                    1,
                    [("class-overlap.mixin-target", "broken"),
                     ("dependencies.missing", "broken")],
                ),
            ]
            code, summary = demo_probe_pairs.run_pairs(
                pairs, root / "out", vanilla=built["vanilla"], use_paths=True)
            self.assertEqual(code, 0, summary)
            self.assertTrue(summary["passed"])
            self.assertTrue((root / "out/summary.json").is_file())
            bad_expectation = [
                demo_probe_pairs.pair(
                    "bad-expect",
                    "",
                    (built["loader"], built["alpha"], built["beta"]),
                    0,
                    [],
                )
            ]
            bad_code, bad_summary = demo_probe_pairs.run_pairs(
                bad_expectation, root / "bad", vanilla=built["vanilla"], use_paths=True)
            self.assertEqual(bad_code, 1)
            self.assertFalse(bad_summary["passed"])
