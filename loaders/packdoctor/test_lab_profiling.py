"""Optimization lab attribution on synthetic JFR digests: mods by archive and by Mixin handler, the hook a mod
was entered through, TileEntity and entity types, allocation and GC, folded stacks, flame graphs, the report
section and its per-author scoping, and one-archive targets (no game run)."""

from pathlib import Path
import tempfile
import unittest
from types import SimpleNamespace
from zipfile import ZipFile

import journey_render
import lab_run
import labtools
import pack_input
import profile_report
import profiling
import report_page
from profile_lab import Sample, Verdict

ROOT = "OfficialLockstepWorlds.tickWorld:()V"
TE = "dj.e:()V"
DIGEST = "\n".join([
    "jfr-digest 1",
    "duration-ms 4000",
    f"s 60 main {ROOT}|{TE}|SlowTE.g_:()V|SlowTE.spin:(J)V",
    f"s 30 main {ROOT}|{TE}|dj.a:(Llq;Z)V|xy.m_:()V",
    f"s 10 main {ROOT}|dj.h:()V|dj.handler$zza000$fastmod$onTick:()V",
    "s 500 JFR_Periodic_Tasks java.lang.Thread.run:()V",
    f"a 4096 main SlowTE {ROOT}|{TE}|SlowTE.g_:()V",
    f"a 1024 main xy {ROOT}|{TE}|dj.a:(Llq;Z)V|xy.m_:()V",
    "g G1_Young 2.5",
    "g G1_Young 1.5",
]) + "\n"


def owner_table():
    return {"SlowTE": "slowmod", "mod_Slow": "slowmod", "ModLoader": "loader:modloader"}


class Attribution(unittest.TestCase):
    def setUp(self):
        self.parsed = profiling.parse(DIGEST)
        self.att = profiling.attribute(self.parsed, owner_table(), "server", {"slowmod", "fastmod"})

    def test_only_tick_root_samples_count(self):
        self.assertEqual(self.att["samples"], 100)

    def test_mods_by_archive_and_mixin_name_with_hooks(self):
        self.assertAlmostEqual(self.att["mods"]["slowmod"]["share"], 0.6)
        self.assertEqual(self.att["mods"]["slowmod"]["hooks"], {TE: 60})
        self.assertAlmostEqual(self.att["mods"]["fastmod"]["share"], 0.1)
        self.assertIn("dj.handler$zza000$fastmod$onTick:()V", self.att["mods"]["fastmod"]["hooks"])

    def test_types_and_memory(self):
        types = {(t["kind"], t["class"]): t for t in self.att["types"]}
        self.assertAlmostEqual(types[("tile-entity", "SlowTE")]["share"], 0.6)
        self.assertEqual(types[("tile-entity", "SlowTE")]["owner"], "slowmod")
        self.assertAlmostEqual(types[("entity", "xy")]["share"], 0.3)
        self.assertAlmostEqual(self.att["allocByMod"]["slowmod"], 0.8)
        self.assertEqual(self.att["gc"], {"count": 2, "pauseMs": 4.0, "maxPauseMs": 2.5})

    def test_folded_and_flame(self):
        folded = profiling.folded(self.parsed, owner_table(), "server", (), {TE: "World.tickEntities"})
        self.assertIn("minecraft:World.tickEntities;slowmod:SlowTE.g_;slowmod:SlowTE.spin 60", folded)
        self.assertNotIn("JFR_Periodic", folded)
        hidden = DIGEST.replace("dj.h:()V", "java.lang.invoke.LambdaForm$MH.0x00007efddc00f800.invoke:()V")
        self.assertIn("LambdaForm$MH.0x.invoke", profiling.folded(profiling.parse(hidden), owner_table(), "server"))
        svg = labtools.flame(folded + "harness:<b> 1\n", "Build A")
        self.assertTrue(svg.startswith("<svg"))
        self.assertIn("&lt;b&gt;", svg)
        self.assertGreaterEqual(svg.count("<rect"), 5)

    def test_bad_digest_fails_closed(self):
        with self.assertRaises(ValueError):
            profiling.parse("jfr-digest 2\n")


def args(**extra):
    base = dict(name="lab", base="modloadermp", journey="server", a="builds/a", b="builds/b", rounds=1, ticks=10)
    return SimpleNamespace(**{**base, **extra})


def clock_and_timing(directory, slow_tick=None):
    """A render run's phases.txt (marks, a pre-journey record) and journey.timing over 400 journey steps."""
    lines = ["phaseclock-out 1", "phases other world entities", "matched other 2", "matched world 1",
             "matched entities 1", "marked 1", "r 0 0 0 1 1 1 0"]
    timing = ["journey-timing 1"]
    for tick in range(400):
        world = 9_000_000 if tick == slow_tick else 3_000_000
        lines.append(f"r 100 0 0 1000000 {world} 2000000 {tick + 1}")
        timing.append(f"t {tick} 4000000 {world + 3_000_000} 1000000")
    (directory / "phases.txt").write_text("\n".join(lines) + "\n")
    (directory / "journey.timing").write_text("\n".join(timing + ["renderer llvmpipe"]) + "\n")


class JourneyFrames(unittest.TestCase):
    def test_render_frames_join_clock_and_timing(self):
        with tempfile.TemporaryDirectory() as tmp:
            clock_and_timing(Path(tmp), slow_tick=320)
            text = journey_render.frames_text(tmp, 0, 399)
        lines = text.splitlines()
        self.assertEqual(lines[1], "render other world entities game-tick gl-finish")
        self.assertEqual(lines[2], "f 0 11000000 1000000 3000000 2000000 4000000 1000000")
        self.assertEqual(len(lines), 402)  # the pre-journey record has no journey tick
        analysis = labtools.frames(text, 40)
        metrics = lab_run.journey_metrics(analysis)
        self.assertAlmostEqual(metrics["journey.static.p50Ms"], 11.0)
        self.assertAlmostEqual(metrics["transition.chunk-teleports.worstMs"], 17.0)
        teleport = next(t for t in analysis["transitions"] if t["to"] == "chunk-teleports")
        self.assertEqual(teleport["cause"], "world")

    def test_frames_without_marks_fail_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "phases.txt").write_text("phaseclock-out 1\nphases other\nmatched other 1\nr 0 0 0 5\n")
            with self.assertRaises(RuntimeError):
                journey_render.frames_text(tmp, 0, 399)


class ReportSection(unittest.TestCase):
    def section(self):
        parsed = profiling.parse(DIGEST)
        att = profiling.attribute(parsed, owner_table(), "server", {"slowmod", "fastmod"})
        folded = profiling.folded(parsed, owner_table(), "server", ())
        with tempfile.TemporaryDirectory() as tmp:
            clock_and_timing(Path(tmp))
            plain = journey_render.frames_text(tmp, 0, 399)
            clock_and_timing(Path(tmp), slow_tick=320)
            slow = journey_render.frames_text(tmp, 0, 399)
        runs = [{"side": "A", "attribution": att, "folded": folded, "frames": plain},
                {"side": "B", "attribution": att, "folded": folded, "frames": slow}]
        samples = [Sample(side, 1, "h", [1.0], 1.0, 1, metrics={"phase.tile-entities.meanMs": v})
                   for side, v in (("A", 3.0), ("B", 0.2), ("B", 0.2), ("A", 3.1))]
        verdict = Verdict("identical", "robust", -0.5, 0.01, -0.4, 0.0, 0.0, "n/a", [])
        return profile_report.section(args(), verdict, samples, runs)

    def test_section_has_every_part(self):
        p = self.section()
        self.assertEqual(p["verdict"]["behaviour"], "identical")
        self.assertEqual(p["metrics"][0]["metric"], "phase.tile-entities.meanMs")
        self.assertEqual({m["side"] for m in p["mods"]}, {"a", "b"})
        self.assertIn("<svg", p["flame"]["b"]["svg"])
        rows = {(r["side"], r["mod"], r["phase"]): r["share"] for r in p["modPhases"]}
        self.assertAlmostEqual(rows[("a", "slowmod", "tile-entities")], 0.6)
        self.assertAlmostEqual(rows[("b", "fastmod", "other")], 0.1)
        self.assertAlmostEqual(next(m for m in p["mods"] if m["mod"] == "slowmod")["allocMBps"], 0.001024)
        self.assertEqual([r["name"] for r in p["journey"]["a"]["phases"]][-1], "recovery")
        self.assertEqual(p["journey"]["b"]["render"][-2:], ["game-tick", "gl-finish"])
        worst = {t["to"]: t["worstMs"] for t in p["journey"]["b"]["transitions"]}
        self.assertAlmostEqual(worst["chunk-teleports"], 17.0)
        self.assertEqual(len(p["journey"]["a"]["series"]), 400)

    def test_author_scope_relabels_other_mods(self):
        scoped = profile_report.for_author(self.section(), {"fastmod"})
        self.assertEqual({m["mod"] for m in scoped["mods"]}, {"fastmod"})
        self.assertNotIn("SlowTE", scoped["flame"]["a"]["folded"])
        self.assertIn("other-mod:-", scoped["flame"]["a"]["folded"])
        self.assertFalse(any(t["owner"] == "slowmod" for t in scoped["types"]))
        self.assertEqual({r["mod"] for r in scoped["modPhases"]}, {"fastmod"})
        self.assertIn("journey", scoped)

    def test_page_carries_the_section(self):
        report = profile_report.minimal(args())
        report["profile"] = self.section()
        page = report_page.html(report)
        self.assertIn("window.profileSection", page)
        self.assertIn("Optimization lab", page)
        self.assertIn("modPhases", page)
        self.assertIn("window.journeyCharts", page)


class Targets(unittest.TestCase):
    def test_one_archive_is_a_pack_of_one_mod(self):
        with tempfile.TemporaryDirectory() as tmp:
            jar = Path(tmp) / "Coral Reef-1.1.jar"
            with ZipFile(jar, "w") as out:
                out.writestr("mod_Coral.class", b"\xca\xfe\xba\xbe")
            pack = pack_input.load_pack(jar)
            self.assertEqual(len(pack.mods), 1)
            self.assertEqual(pack.mods[0].archive, jar.resolve())


if __name__ == "__main__":
    unittest.main()
