"""Combinatorial pooling behaviour matrix tests: sublinear scaling and singleton/pair/group isolation."""

import unittest

import group_matrix


class GroupMatrix(unittest.TestCase):
    def test_healthy_pack_runs_sublinear_pools(self):
        mods = [f"m{i:02d}" for i in range(16)]
        matrix = group_matrix.analyze(mods, lambda closed, _lbl: (True, "ok"))
        self.assertEqual(matrix["pairCount"], 120)
        self.assertEqual(matrix["poolCount"], 8)
        self.assertEqual(matrix["runCount"], 9)
        self.assertLess(matrix["sublinearRatio"], 0.1)
        self.assertEqual(matrix["isolatedSingles"], [])
        self.assertEqual(matrix["isolatedPairs"], [])
        self.assertEqual(matrix["isolatedGroups"], [])
        self.assertEqual(matrix["outcomes"], dict.fromkeys(mods, "ok"))

    def test_isolates_singleton_in_32_mods(self):
        mods = [f"m{i:02d}" for i in range(32)]
        matrix = group_matrix.analyze(mods, lambda closed, _lbl: ("m17" not in closed, "boom"))
        self.assertEqual(matrix["isolatedSingles"], [["m17"]])
        self.assertEqual(matrix["isolatedPairs"], [])
        self.assertLess(matrix["runCount"], 16)
        self.assertEqual(matrix["outcomes"]["m17"], "single-fail")

    def test_isolates_non_complement_pair_in_32_mods(self):
        mods = [f"m{i:02d}" for i in range(32)]

        def eval_fn(closed, _lbl):
            return not ({"m03", "m19"} <= set(closed)), "slot collision"

        matrix = group_matrix.analyze(mods, eval_fn)
        self.assertEqual(matrix["isolatedSingles"], [])
        self.assertEqual(matrix["isolatedPairs"], [["m03", "m19"]])
        self.assertLess(matrix["runCount"], 30)  # vs 496 pairwise checks
        self.assertEqual((matrix["outcomes"]["m03"], matrix["outcomes"]["m19"]), ("pair-fail", "pair-fail"))

    def test_isolates_bitwise_complement_pair_in_32_mods(self):
        mods = [f"m{i:02d}" for i in range(32)]

        def eval_fn(closed, _lbl):
            return not ({"m00", "m31"} <= set(closed)), "complement collision"

        matrix = group_matrix.analyze(mods, eval_fn)
        self.assertTrue(all(p["passed"] for p in matrix["pools"]))
        self.assertEqual(matrix["isolatedPairs"], [["m00", "m31"]])
        self.assertLess(matrix["runCount"], 30)  # vs 496 pairwise checks

    def test_isolates_multiple_simultaneous_defects(self):
        mods = [f"m{i:02d}" for i in range(32)]
        bad_pairs = ({"m02", "m14"}, {"m21", "m29"})

        def eval_fn(closed, _lbl):
            s = set(closed)
            if "m11" in s:
                return False, "bad single"
            for p in bad_pairs:
                if p <= s:
                    return False, "pair clash"
            return True, "ok"

        matrix = group_matrix.analyze(mods, eval_fn)
        self.assertEqual(matrix["isolatedSingles"], [["m11"]])
        self.assertEqual(matrix["isolatedPairs"], [["m02", "m14"], ["m21", "m29"]])
        self.assertLess(matrix["runCount"], 60)  # sublinear vs 496 pairs

    def test_isolates_group_defect_and_respects_dependency_closure(self):
        mods = [f"m{i:02d}" for i in range(16)]
        deps = {"m05": ["m01"]}

        def closure(subset):
            out = set(subset)
            for m in list(out):
                out.update(deps.get(m, ()))
            return out

        def eval_fn(closed, _lbl):
            s = set(closed)
            if {"m01", "m08", "m12"} <= s:
                return False, "triple interaction"
            return True, "ok"

        matrix = group_matrix.analyze(mods, eval_fn, closure)
        self.assertEqual(matrix["isolatedSingles"], [])
        self.assertEqual(matrix["isolatedPairs"], [])
        self.assertEqual(matrix["isolatedGroups"], [["m01", "m08", "m12"]])
        findings = group_matrix.matrix_findings(matrix, {}, closure)
        self.assertEqual(len(findings), 3)
        self.assertTrue(all(f["check"] == "runtime.group-regression" for f in findings))

    def test_pair_findings_share_root(self):
        mods = ["alpha", "beta", "gamma", "delta"]
        matrix = group_matrix.analyze(mods, lambda c, _l: not ({"alpha", "delta"} <= set(c)))
        detail = {frozenset(["alpha", "delta"]): ("Slot 210 occupied", None, "-", "-")}
        findings = group_matrix.matrix_findings(matrix, detail, lambda s: set(s))
        self.assertEqual(len(findings), 2)
        self.assertEqual(findings[0]["check"], "runtime.pair-regression")
        self.assertEqual(findings[0]["root"], findings[1]["root"])
        self.assertIn("Slot 210 occupied", findings[0]["title"])


if __name__ == "__main__":
    unittest.main()
