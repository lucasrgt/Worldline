"""The optimization lab's verdicts on synthetic samples (no game run)."""

import unittest

from profile_lab import ORDER, Sample, judge


def samples(a_ms, b_ms, rounds=2, hash_a="h", hash_b="h", activated=True, jitter=0.0):
    out = []
    for r in range(1, rounds + 1):
        for i, side in enumerate(ORDER):
            base = a_ms if side == "A" else b_ms
            value = base * (1 + jitter * (i % 2))
            out.append(Sample(side, r, hash_a if side == "A" else hash_b, [value] * 50, 300.0, 1000,
                              activated if side == "B" else True))
    return out


class ProfileVerdicts(unittest.TestCase):
    def test_faster_and_identical_is_robust(self):
        v = judge(samples(10.0, 8.0, jitter=0.01))
        self.assertEqual((v.behaviour, v.cost), ("identical", "robust"))
        self.assertAlmostEqual(v.tick_change, -0.2, places=2)

    def test_change_within_noise_is_contextual(self):
        v = judge(samples(10.0, 9.9, jitter=0.05))
        self.assertEqual(v.cost, "contextual")

    def test_mixed_direction_is_inconclusive(self):
        s = samples(10.0, 9.0)
        for x in s:
            if x.side == "B" and x.round == 2:
                x.ticks_ms = [11.0] * 50
        self.assertEqual(judge(s).cost, "inconclusive")

    def test_behaviour_change_is_reported(self):
        v = judge(samples(10.0, 8.0, hash_b="other"), "line 3: a | b")
        self.assertEqual(v.behaviour, "changed")
        self.assertTrue(any("not an optimization" in n for n in v.notes))

    def test_unstable_scenario(self):
        s = samples(10.0, 8.0)
        s[0].trace_hash = "drift"
        v = judge(s)
        self.assertEqual((v.behaviour, v.cost), ("unstable", "inconclusive"))

    def test_inactive_fast_path_never_counts(self):
        v = judge(samples(10.0, 8.0, activated=False), activation_wanted=True)
        self.assertEqual((v.activation, v.cost), ("inactive", "inconclusive"))

    def test_failed_run(self):
        s = samples(10.0, 8.0)
        s[1].ok = False
        self.assertEqual(judge(s).behaviour, "failed")


if __name__ == "__main__":
    unittest.main()
