"""Readings of official runs without the game: registry lines, crash triage, recipe conflicts, the round trip,
group-testing samples, the runtime id map, the corpus script and the integrity comparison."""

from pathlib import Path
import tempfile
import unittest

import idmap
import integrity
import nbt
import runtime_checks
from runtime_trial import Trial
import scripts
from test_heal import MAP, world

REGISTRY = ["r block 1 minecraft:stone uu", "r block 213 pd-shift:shiftBlock WorldlineShiftBlock",
            "r item 12020 pd-shift:shiftItem WorldlineShiftItem", "r tile - pd-shift:ShiftTE WorldlineShiftTile",
            "r entity 112 pd-shift:ShiftWalker WorldlineShiftEntity"]
FACTS = {"pd-shift": [{"classes": ["WorldlineShiftBlock", "pd/Helper"], "overrides": [],
                       "claims": [{"kind": "smelting", "value": {"literal": 213}}]}]}


def trial(folder, trace, log="", returncode=0):
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "result.trace").write_text("\n".join(trace) + "\n")
    (folder / "result.trace.log").write_text(log)
    (folder / "driver.log").write_text("")
    return Trial(folder, folder / "result.trace", folder / "result.trace.log", returncode, 1.0, 400.0)


class Readings(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_registry_lines(self):
        rows = scripts.registry(REGISTRY)
        self.assertEqual(rows[1], {"kind": "block", "id": 213, "ns": "pd-shift", "key": "shiftBlock",
                                   "class": "WorldlineShiftBlock"})
        self.assertIsNone(rows[3]["id"])

    def test_boot_cause_names_the_mod_frame(self):
        log = ("Exception in thread \"main\" java.lang.IllegalArgumentException: Slot 213 is already occupied\n"
               "\tat na.<init>(na.java)\n\tat WorldlineShiftBlock.<init>(WorldlineShiftBlock.java)\n")
        failed = trial(self.root / "boot", ["seeds 1"], log, 1)
        self.assertFalse(runtime_checks.booted(failed))
        self.assertEqual(runtime_checks.cause(failed, FACTS)[:4],
                         ("java.lang.IllegalArgumentException", "Slot 213 is already occupied", "pd-shift",
                          "WorldlineShiftBlock"))
        found = runtime_checks.boot_findings(failed, ["pd-shift"], FACTS)
        self.assertEqual((found[0]["category"], found[0]["method"]), ("crash", "<init>"))

    def test_harness_refusals_are_not_pack_crashes(self):
        log = ("Caused by: java.lang.IllegalArgumentException: loader and mod lines are ID SHA256: X 00\n"
               "\tat LockstepScript.require(LockstepScript.java)\n")
        self.assertIn("loader and mod lines", runtime_checks.harness_problem(trial(self.root / "h", [], log, 1)))
        crash = "java.lang.RuntimeException: boom\n\tat WorldlineShiftBlock.<init>(X.java)\n"
        self.assertIsNone(runtime_checks.harness_problem(trial(self.root / "c", ["setup time=0"], crash, 1)))
        wrapped = ("Caused by: java.lang.IllegalStateException: ModLoader.Init failed\n"
                   "\tat LockstepLoaderHooks.call(LockstepLoaderHooks.java:222)\n"
                   "Caused by: java.lang.IllegalArgumentException: Slot 211 is already occupied\n"
                   "\tat na.<init>(SourceFile:244)\n\tat WorldlinePdMlmpCollABlock.<init>(X.java:3)\n")
        self.assertIsNone(runtime_checks.harness_problem(trial(self.root / "w", [], wrapped, 1)))

    def test_recipe_and_furnace_conflicts(self):
        log = ("PACKDOCTOR recipe shaped-1 213:0 12020:1:0\nPACKDOCTOR recipe shaped-1 213:0 4:1:0\n"
               "PACKDOCTOR furnace 213 12021:1:0\n")
        rows = scripts.registry(REGISTRY + ["r item 12021 pd-other:otherItem OtherItem"])
        found = runtime_checks.recipes(trial(self.root / "r", ["end 1"], log), rows, FACTS)
        self.assertEqual(sorted(f["check"] for f in found), ["runtime.furnace-replaced", "runtime.recipe-conflict"])

    def test_round_trip_flags_a_changed_tile(self):
        saved = world(self.root / "saved", 213, 12020, "ShiftTE")
        tile = nbt.Region(saved / "region/r.0.0.mcr").chunks[0][1]["Level"]["TileEntities"].value[0]
        good = f"te 5 70 3 ShiftTE {nbt.trace_hash(tile)}"
        rows = scripts.registry(REGISTRY)
        same = runtime_checks.round_trip(saved, trial(self.root / "a", ["h 0 0 0", good, "t 1"]), rows)
        changed = runtime_checks.round_trip(saved, trial(self.root / "b", ["h 0 0 0", "te 5 70 3 ShiftTE 0", "t 1"]),
                                            rows)
        self.assertEqual((same, [f["check"] for f in changed]), ([], ["runtime.round-trip"]))

    def test_group_testing_samples(self):
        base = trial(self.root / "base", ["h 0 0 a", "end 1"], "PACKDOCTOR tick 9 1000000\nPACKDOCTOR boot-ms 100\n")
        heavy = trial(self.root / "heavy", ["h 0 0 b", "end 1"], "PACKDOCTOR tick 9 9000000\nPACKDOCTOR boot-ms 100\n")
        a, b = runtime_checks.measure(base), runtime_checks.measure(heavy)
        self.assertTrue(runtime_checks.costly(b, a))
        self.assertFalse(runtime_checks.costly(a, a))
        found = runtime_checks.cost_findings("pd-shift", b, a)
        self.assertEqual(sorted(f["check"] for f in found), ["runtime.tick-cost", "runtime.worldgen"])
        self.assertEqual(runtime_checks.cost_row("pd-shift", b, a, 3)["tickMs"], 8.0)


class Integrity(unittest.TestCase):
    def test_runtime_map_pairs_by_class(self):
        old = scripts.registry(REGISTRY)
        new = scripts.registry([line.replace("213", "214").replace("12020", "12030").replace("ShiftTE", "ShiftTile")
                                for line in REGISTRY])
        mapping = idmap.from_runtime("old", "new", old, new)
        self.assertEqual((mapping["blocks"], mapping["items"], mapping["tiles"], mapping["unmapped"]),
                         ({"213": 214}, {"12020": 12030}, {"ShiftTE": "ShiftTile"}, []))
        gone = idmap.from_runtime("old", "new", old, new[:1])
        self.assertEqual({r["kind"] for r in gone["unmapped"]}, {"block", "item", "tile", "entity"})

    def test_corpus_places_every_meta_and_fills_chests(self):
        inputs = integrity.corpus(scripts.registry(REGISTRY), ["pd-shift"])
        text = inputs.script(["lockstep-script 3"])
        self.assertEqual(text.count(" set "), 17)
        self.assertIn("set -4 ~1 0 1 0", text)
        self.assertIn("/give probe 12020 1", text)
        self.assertIn("/give probe 1 1", text)
        self.assertIn("pset 0 2 0 -2 54 0", text)
        self.assertTrue(text.rstrip().endswith("/save-all"))

    def test_corpus_places_vanilla_metadata_variants_and_catches_override(self):
        rows = scripts.registry(REGISTRY + [
            "r block 17 minecraft:log uu",
            "r block 35 minecraft:cloth uu",
            "r block 44 minecraft:slab uu",
        ])
        inputs = integrity.corpus(rows, ["pd-shift"])
        text = inputs.script(["lockstep-script 3"])
        self.assertEqual(text.count(" set "), 16 + 1 + 3 + 16 + 4)
        for meta in range(16):
            self.assertRegex(text, rf"set -\d+ ~1 \d+ 35 {meta}\b")
        for meta in range(3):
            self.assertRegex(text, rf"set -\d+ ~1 \d+ 17 {meta}\b")
        self.assertIn("pitem 0 0 0 0 35 1 14", text)
        self.assertIn("pset 0 2 1 -2 0 0", text)
        # Overwriting vanilla block 35 in a world must be reported by semantic()
        root = Path(tempfile.mkdtemp(prefix="pd-van-"))
        self.addCleanup(lambda: __import__("shutil").rmtree(root, ignore_errors=True))
        w = world(root / "w", 35, 12020, "ShiftTE")
        overwritten = [l.replace("35 minecraft:cloth", "35 pd-other:badCloth") for l in (
            REGISTRY + ["r block 17 minecraft:log uu", "r block 35 minecraft:cloth uu", "r block 44 minecraft:slab uu"])]
        meaning = integrity.semantic(w, rows, scripts.registry(overwritten))
        self.assertIn("cell 35: minecraft:cloth -> pd-other:badCloth", meaning)

    def test_differences_and_meaning(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        old = world(root / "old", 213, 12020, "ShiftTE")
        self.assertEqual(integrity.differences(old, world(root / "same", 213, 12020, "ShiftTE")), [])
        changed = integrity.differences(old, world(root / "new", 214, 12030, "ShiftTile"))
        self.assertTrue(any("TileEntities" in path for path in changed))
        rows = scripts.registry(REGISTRY)
        meaning = integrity.semantic(old, rows, rows[:1])
        self.assertIn("cell 213: pd-shift:shiftBlock -> nothing", meaning)
        self.assertEqual(MAP["blocks"], {"213": 214})


if __name__ == "__main__":
    unittest.main()
