import json
from collections import Counter
from pathlib import Path
import tempfile
import unittest

import domain_catalog
import run


class DomainCatalogTest(unittest.TestCase):
    def test_published_terrain_selectors_do_not_collide(self):
        pins = domain_catalog.terrain_manifest(run.ROOT / "evidence/b1.7.3/vanilla/worldgen")
        for key in ("gen-1-o", "gen-1-n", "real-start-m111-o", "nether-real-start-m111-n", "taiga2-ceiling-o"):
            path, digest = pins[key]
            self.assertIn(digest, path.read_text())
        self.assertEqual(Counter(run.CASES[k][0] for k in run.CROSS_DOMAIN),
                         dict(clientstep=6, wire=6, saves=6, terrain=6))

    def test_witness_and_zero_difference_are_reported_per_case(self):
        row = dict(game="b1.7.3", domain="saves", mutant="save-key-order", case="fresh-world",
                   status="survived", activation="two tags swapped", control="a" * 64, candidate="a" * 64)
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            run.write_atlas(base, [row, dict(row, case="second")])
            detailed = json.loads((base / "atlas-sensitivity.json").read_text())["survivors"]
            self.assertEqual([item["case"] for item in detailed], ["fresh-world", "second"])
            self.assertTrue(all("save digest" in item["reason"] for item in detailed))
            self.assertEqual(len((base / "sensitivity-survivors.tsv").read_text().splitlines()), 3)
