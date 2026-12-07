"""Render health on a stand-in GL (no game, no Mesa): the probe agent on the synthetic faulty renderer in phase and
deep mode, the record parser, the verdicts and culprits, the per-author scoping and the report section."""

from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile

import health_run
import health_verdict
import render_health
import report_page

HERE = Path(__file__).resolve().parent
FIXTURE = HERE / "fixtures/renderhealth"
OWNERS = {"LeakyHud": "leaky-hud", "BadEnum": "bad-enum", "Thrower": "thrower"}


def run_fixture(tmp, deep):
    classes = tmp / "classes"
    if not classes.is_dir():
        subprocess.run(["javac", "-d", str(classes), str(FIXTURE / "org/lwjgl/opengl/GL11.java"),
                        str(FIXTURE / "HealthFrame.java"), str(FIXTURE / "HealthMain.java")], check=True)
        with zipfile.ZipFile(tmp / "base.jar", "w") as jar:
            jar.write(classes / "HealthFrame.class", "HealthFrame.class")
    out = tmp / ("deep" if deep else "phase")
    out.mkdir()
    options = render_health.options(out, deep=deep, base=[tmp / "base.jar"], skip=["HealthMain"],
                                    table=health_run.FAKE_TABLE, roots=health_run.FAKE_ROOTS, build_root=tmp / "b")
    run = lambda extra: subprocess.run(["java", "-Xmx256m", *extra, "-cp", str(classes), "HealthMain"],
                                       capture_output=True, text=True, check=True).stdout
    same = run([]) == run(options)
    return render_health.parse((out / "health.txt").read_text()), same


class Agent(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        tmp = Path(cls.tmp.name)
        cls.deep, cls.deep_same = run_fixture(tmp, True)
        cls.phase, cls.phase_same = run_fixture(tmp, False)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_deep_run_detects_and_attributes_every_fault(self):
        health = health_verdict.judge(self.deep, OWNERS)
        for check, passed in health_run.expectations(health, self.deep_same):
            self.assertTrue(passed, check)
        self.assertEqual(health["culprits"][0]["owner"], "leaky-hud")
        self.assertTrue(health["culprits"][0]["first"])
        thrown = {t["type"]: t for t in health["throws"]}
        self.assertEqual(thrown["java.lang.IllegalStateException"]["firstFrame"], 5)
        self.assertEqual(thrown["java.lang.IllegalStateException"]["message"], "fake render failure")
        self.assertTrue(thrown["java.lang.IllegalStateException"]["trace"][0].startswith("Thrower.draw("))
        self.assertIn(("bad-enum", "error"), {(c["owner"], c["kind"]) for c in health["culprits"]})

    def test_phase_run_names_the_phase(self):
        self.assertTrue(self.phase_same)
        self.assertEqual(self.phase["sites"], {})
        health = health_verdict.judge(self.phase, OWNERS)
        self.assertEqual(health["verdicts"], ["leaking", "erroring", "throwing"])
        gui = next(p for p in health["phases"] if p["phase"] == "gui")
        self.assertEqual(gui["errors"], {"GL_INVALID_ENUM": 40})
        self.assertEqual(gui["uneven"], 39)  # frame 5 threw out of the GUI phase
        self.assertEqual(health["culprits"][0]["where"], "phase gui")
        self.assertEqual([t["where"] for t in health["throws"]], ["escaped"])
        self.assertEqual(health["frames"], 40)
        self.assertEqual(self.phase["matched"], {"other": 1, "world": 1, "gui": 1})
        self.assertEqual(health["unmatched"], [])


def records(frames, counts=""):
    head = "renderhealth-out 1\nphases other world\nstacks modelview projection texture attrib\ngl ok\n"
    return head + "".join(f"f {i} {' '.join(map(str, s))} {' '.join(map(str, e))} 0 0\n" for i, s, e in frames) \
        + counts + f"frames {len(frames)}\n"


class Verdicts(unittest.TestCase):
    def test_clean_run(self):
        frames = [(i, (1, 1, 1, 0), (1, 1, 1, 0)) for i in range(5)]
        health = health_verdict.judge(render_health.parse(records(frames)))
        self.assertEqual(health["verdicts"], ["clean"])
        self.assertEqual(health["culprits"], [])

    def test_leak_outside_every_phase_and_saturation(self):
        frames = [(i, (min(32, 1 + i), 1, 1, 0), (min(32, 2 + i), 1, 1, 0)) for i in range(40)]
        health = health_verdict.judge(render_health.parse(records(frames, "c 9 31 e other - 1283\n")))
        leak = health["leaks"][0]
        self.assertEqual((leak["stack"], leak["from"], leak["to"], leak["firstFrame"]), ("modelview", 1, 32, 0))
        self.assertEqual(leak["ratePerFrame"], 1.0)
        self.assertEqual(health["verdicts"], ["leaking", "erroring"])
        self.assertEqual(health["culprits"][0]["where"], "frame root, outside every phase")
        self.assertIn("leaking: modelview stack 1 -> 32 from frame 0, 1.00 per frame", health_verdict.lines(health))

    def test_balanced_push_across_two_frames_is_not_a_leak(self):
        frames = [(0, (1, 1, 1, 0), (2, 1, 1, 0)), (1, (2, 1, 1, 0), (1, 1, 1, 0))]
        self.assertEqual(health_verdict.judge(render_health.parse(records(frames)))["verdicts"], ["clean"])

    def test_bad_files(self):
        with self.assertRaises(ValueError):
            render_health.parse("renderhealth-out 2\n")

    def test_owners_from_a_mods_folder(self):
        with tempfile.TemporaryDirectory() as tmp:
            with zipfile.ZipFile(Path(tmp) / "Leaky Mod.zip", "w") as jar:
                jar.writestr("a/b/Hud.class", b"")
            (Path(tmp) / "loose/c").mkdir(parents=True)
            (Path(tmp) / "loose/c/D.class").write_bytes(b"")
            self.assertEqual(health_verdict.owners_from_folder(tmp), {"a.b.Hud": "Leaky Mod", "c.D": "loose"})


class Report(unittest.TestCase):
    def test_section_scoping_and_page(self):
        frames = [(i, (1 + i, 1, 1, 0), (2 + i, 1, 1, 0)) for i in range(3)]
        counts = "site 0 method LeakyHud.draw()V\nc 3 0 s 0 modelview 1\n" \
            "c 1 2 x caught java.lang.Error Other.run(O.java:1)\n  m boom\n  at Other.run(O.java:1)\n"
        parsed = render_health.parse(records(frames, "").replace("gl ok\n", "gl ok\n" + counts))
        run = dict(health_verdict.judge(parsed, {"LeakyHud": "leaky-hud", "Other": "other-mod"}), label="Probe agent")
        scoped = health_verdict.for_author({"runs": [run], "proof": None}, {"leaky-hud"})["runs"][0]
        self.assertEqual({c["owner"] for c in scoped["culprits"]}, {"leaky-hud"})
        self.assertEqual(scoped["throws"], [])
        page = report_page.html({"pack": {"name": "p", "era": "b1.7.3", "base": "-"}, "scope": None,
                                 "baseline": None, "health": {"runs": [run], "proof": None}})
        self.assertIn("window.healthSection", page)
        self.assertIn("Render health", page)

    def test_sample_spreads_frames_and_proof_compares_hashes(self):
        text = "camera-journey 1\n" + "".join(f"pose {t} p 0 0 0 0 0\n" for t in range(10))
        self.assertEqual([l.split()[1] for l in health_run.sample(text, 4).splitlines()[1:]], ["0", "2", "5", "7"])
        with tempfile.TemporaryDirectory() as tmp:
            a, b = Path(tmp) / "a", Path(tmp) / "b"
            a.write_text("frame 0 static aa\nframe 1 static bb\n")
            b.write_text("frame 0 static aa\nframe 1 static cc\n")
            self.assertTrue(health_run.proof_of(a, a)["identical"])
            self.assertEqual(health_run.proof_of(a, b)["firstDifference"], "frame 1 static bb | frame 1 static cc")


if __name__ == "__main__":
    unittest.main()
