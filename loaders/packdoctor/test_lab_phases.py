"""Optimization lab phase 2 on synthetic data: the phase clock agent on a stand-in loop, its record parser,
per-metric verdicts and the baseline regression mode, lab-file keys and the client journey (no game run)."""

from pathlib import Path
import subprocess
import tempfile
import unittest

import journey
import lab_metrics
import phases
from profile_lab import ORDER, Sample, load_lab

HERE = Path(__file__).resolve().parent


def clock_text(records, matched=None):
    names = ["other", "entities", "tile-entities"]
    matched = matched or {n: 1 for n in names}
    lines = ["phaseclock-out 1", "phases " + " ".join(names)]
    lines += [f"matched {n} {matched[n]}" for n in names]
    lines += ["r " + " ".join(str(v) for v in r) for r in records]
    return "\n".join(lines) + "\n"


class PhaseClockAgent(unittest.TestCase):
    def test_times_methods_and_call_sites_without_changing_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            agent, runtime = phases.build(tmp / "build")
            subprocess.run(["javac", "-d", str(tmp / "cls"), str(HERE / "fixtures/phaseclock/LabRoot.java")], check=True)
            conf = tmp / "clock.conf"
            conf.write_text("\n".join([
                "phaseclock 1", f"runtime {runtime}", f"out {tmp / 'phases.txt'}", "phase slow", "phase tail-spin",
                "root LabRoot tickWorld ()V open", "root LabRoot tickTail ()V close",
                "method LabRoot slow ()V slow", "call LabRoot tickTail ()V LabRoot spin (J)V tail-spin"]) + "\n")
            java = "java"
            plain = subprocess.run([java, "-Xmx256m", "-cp", str(tmp / "cls"), "LabRoot"],
                                   capture_output=True, text=True, check=True).stdout
            timed = subprocess.run([java, "-Xmx256m", f"-javaagent:{agent}={conf}", "-cp", str(tmp / "cls"),
                                    "LabRoot"], capture_output=True, text=True, check=True).stdout
            self.assertEqual(plain, timed)
            parsed = phases.parse((tmp / "phases.txt").read_text(), skip=2)
            self.assertEqual(parsed["phases"], ["other", "slow", "tail-spin"])
            self.assertEqual(parsed["matched"], {"other": 2, "slow": 1, "tail-spin": 1})
            summary = phases.summarize(parsed)
            self.assertEqual(summary["records"], 23)
            self.assertAlmostEqual(summary["phases"]["slow"]["meanMs"], 3.0, delta=0.6)
            self.assertAlmostEqual(summary["phases"]["tail-spin"]["meanMs"], 1.0, delta=0.4)
            self.assertAlmostEqual(summary["phases"]["other"]["meanMs"], 1.0, delta=0.4)
            self.assertAlmostEqual(summary["total"]["meanMs"], 5.0, delta=1.0)


class PhaseClockMarks(unittest.TestCase):
    def test_marks_tie_records_to_ticks(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            agent, runtime = phases.build(tmp / "build")
            subprocess.run(["javac", "-d", str(tmp / "cls"), str(HERE / "fixtures/phaseclock/LabRoot.java")], check=True)
            conf = tmp / "clock.conf"
            conf.write_text("\n".join([
                "phaseclock 1", f"runtime {runtime}", f"out {tmp / 'phases.txt'}",
                "root LabRoot tickWorld ()V open", "root LabRoot tickTail ()V close",
                "mark LabRoot tickWorld ()V"]) + "\n")
            subprocess.run(["java", "-Xmx256m", f"-javaagent:{agent}={conf}", "-cp", str(tmp / "cls"), "LabRoot"],
                           capture_output=True, text=True, check=True)
            parsed = phases.parse((tmp / "phases.txt").read_text(), skip=2)
            self.assertEqual(parsed["marked"], 1)
            self.assertEqual(parsed["marks"], list(range(3, 26)))
            self.assertEqual(len(parsed["records"][0]), 4)  # alloc, gc, gc ms, other
            self.assertEqual(phases.tick_of_records(parsed, 24)[:2], [2, 3])

    def test_side_configs_name_their_marks(self):
        self.assertIn("mark net/minecraft/client/Minecraft k ()V", phases.config("client", "o", "r"))
        self.assertIn("mark PackJourneyMain step (I)V", phases.config("render", "o", "r"))
        self.assertNotIn("mark ", phases.config("server", "o", "r"))
        self.assertEqual(phases.tick_of_records({"marks": []}, 9), [])


class PhaseRecords(unittest.TestCase):
    def test_parse_and_summarize(self):
        records = [[2048, 0, 0, 1_000_000, 2_000_000, 500_000]] * 9 + [[1024, 1, 4, 1_000_000, 9_000_000, 500_000]]
        out = phases.summarize(phases.parse(clock_text(records), skip=0))
        self.assertAlmostEqual(out["phases"]["entities"]["meanMs"], 2.7)
        self.assertEqual(out["phases"]["entities"]["p99Ms"], 9.0)
        self.assertAlmostEqual(out["allocKbPerRecord"], 1.9)
        self.assertAlmostEqual(out["gcPer1000"], 100.0)
        self.assertEqual(out["unmatched"], [])

    def test_unmatched_rules_and_bad_files(self):
        out = phases.summarize(phases.parse(clock_text([], {"other": 2, "entities": 0, "tile-entities": 1})))
        self.assertEqual(out["unmatched"], ["entities"])
        with self.assertRaises(ValueError):
            phases.parse("phaseclock-out 2\n")
        with self.assertRaises(ValueError):
            phases.parse(clock_text([[1, 2, 3]]), skip=0)

    def test_config_lists_every_rule(self):
        text = phases.config("server", Path("/x/phases.txt"), Path("/x/rt.jar"))
        self.assertIn("call dj e ()V jh g_ ()V tile-entities", text)
        self.assertIn("root OfficialLockstepWorlds tickTail ()V close", text)
        self.assertEqual(phases.phase_names("client")[:2], ["other", "world"])


def samples(metric, a, b, rounds=2, jitter=0.0):
    out = []
    for r in range(1, rounds + 1):
        for i, side in enumerate(ORDER):
            value = (a if side == "A" else b) * (1 + jitter * (i % 2))
            s = Sample(side, r, "h", [1.0], 1.0, 1)
            s.metrics[metric] = value
            out.append(s)
    return out


class MetricVerdicts(unittest.TestCase):
    def test_phase_win_is_robust(self):
        row = lab_metrics.verdict(samples("phase.tile-entities.meanMs", 4.0, 0.5, jitter=0.02),
                                  "phase.tile-entities.meanMs")
        self.assertEqual(row["cost"], "robust")
        self.assertAlmostEqual(row["deltaMs"], -3.5, delta=0.1)

    def test_within_noise_is_contextual_and_tiny_is_negligible(self):
        self.assertEqual(lab_metrics.verdict(samples("m.meanMs", 2.0, 1.98, jitter=0.05), "m.meanMs")["cost"],
                         "contextual")
        self.assertEqual(lab_metrics.verdict(samples("m.meanMs", 0.001, 0.0005), "m.meanMs")["cost"], "negligible")
        self.assertEqual(lab_metrics.table(samples("gcPer1000", 0.0, 0.0))[0]["cost"], "negligible")

    def test_drift_between_rounds_counts_as_noise(self):
        s = samples("m.meanMs", 2.0, 2.0)
        for x in s:
            x.metrics["m.meanMs"] *= 1.10 if x.round == 2 else 1.0
            x.metrics["m.meanMs"] *= 1.05 if x.side == "B" else 1.0
        row = lab_metrics.verdict(s, "m.meanMs")
        self.assertAlmostEqual(row["noise"], 0.10, places=3)
        self.assertEqual(row["cost"], "contextual")

    def test_one_round_is_never_robust(self):
        self.assertEqual(lab_metrics.verdict(samples("m.meanMs", 4.0, 1.0, rounds=1), "m.meanMs")["cost"],
                         "contextual")

    def test_mixed_rounds_are_inconclusive(self):
        s = samples("m.meanMs", 2.0, 1.0)
        for x in s:
            if x.side == "B" and x.round == 2:
                x.metrics["m.meanMs"] = 3.0
        self.assertEqual(lab_metrics.verdict(s, "m.meanMs")["cost"], "inconclusive")

    def test_regression_marks(self):
        old = [{"metric": "a.meanMs", "b": 2.0, "noise": 0.02}, {"metric": "b.meanMs", "b": 2.0, "noise": 0.02},
               {"metric": "c.meanMs", "b": 2.0, "noise": 0.02}]
        new = [{"metric": "a.meanMs", "b": 1.0, "noise": 0.02}, {"metric": "b.meanMs", "b": 3.0, "noise": 0.02},
               {"metric": "c.meanMs", "b": 2.01, "noise": 0.02}, {"metric": "d.meanMs", "b": 1.0, "noise": 0.0}]
        marks = [row["baseline"] for row in lab_metrics.regression(new, old)]
        self.assertEqual(marks, ["better", "worse", "same", "new"])

    def test_sample_metrics_from_clock(self):
        clock = phases.summarize(phases.parse(clock_text([[1024, 0, 0, 1, 2, 3]]), skip=0))
        metrics = lab_metrics.sample_metrics({"tickMs": 1.5}, clock)
        self.assertEqual(metrics["tickMs"], 1.5)
        self.assertIn("phase.tile-entities.p99Ms", metrics)


class LabKeysAndJourney(unittest.TestCase):
    def write(self, text):
        directory = Path(tempfile.mkdtemp())
        (directory / "x.lab").write_text(text)
        return directory / "x.lab"

    def test_new_keys(self):
        lab = load_lab(self.write("worldline-lab 1\nbase m\na v1\nb v2\njourney client\nphases on\nflame off\n"))
        self.assertEqual((lab["journey"], lab["phases"], lab["flame"]), ("client", "on", "off"))
        for bad in ("journey both", "phases yes", "flame maybe", "phase on"):
            with self.assertRaises(ValueError):
                load_lab(self.write(f"worldline-lab 1\nbase m\na v1\nb v2\n{bad}\n"))

    def test_render_keys(self):
        lab = load_lab(self.write("worldline-lab 1\nbase m\na v1\nb v2\njourney render\nscene my.scene\n"
                                  "focus 0.5 70 4.5\n"))
        self.assertEqual(lab["journey"], "render")
        self.assertTrue(Path(lab["scene"]).is_absolute())
        self.assertEqual(Path(lab["scene"]).name, "my.scene")
        with self.assertRaises(ValueError):
            load_lab(self.write("worldline-lab 1\nbase m\na v1\nb v2\nfocus 1 2\n"))

    def test_lockstep_journey_poses_every_tick(self):
        lines = journey.inputs()
        self.assertTrue(all(line.startswith("@ ") for line in lines))
        first = journey.SETUP_TICKS + 1
        self.assertEqual(sum(f"@ {first} " in line for line in lines), 2)
        self.assertEqual(sum(" tp " in line and int(line.split()[1]) >= first for line in lines), 400)
        self.assertEqual(sum(" look " in line and int(line.split()[1]) >= first for line in lines), 400)
        self.assertIn("@ 1 weather rain", lines)
        self.assertIn("@ 1 " + journey.wall(), lines)
        self.assertLess(max(int(line.split()[1]) for line in lines), journey.ticks())

    def test_render_scene_matches_the_journey(self):
        scene = journey.scene().splitlines()
        first = journey.render_poses().splitlines()[2].split()
        self.assertEqual(scene[0], "render-scene 1")
        self.assertIn("camera " + " ".join(first[3:8]), scene)
        self.assertIn("spawner -3 64 4 Pig", scene)
        self.assertIn("mob Cow 3.5 64.0 11.5 200", scene)
        self.assertIn("fill -24 63 -16 24 63 32 1 0", scene)
        self.assertEqual(first[1:3], ["0", "static"])
        self.assertEqual(len([l for l in journey.render_poses().splitlines() if l.startswith("pose ")]), 400)


if __name__ == "__main__":
    unittest.main()
