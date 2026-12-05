"""Optimization lab attribution on synthetic JFR digests: mods by archive and by Mixin handler, the hook a mod
was entered through, TileEntity and entity types, allocation and GC, folded stacks, flame graphs, the report
section and its per-author scoping, and one-archive targets (no game run)."""

from pathlib import Path
import tempfile
import unittest
from types import SimpleNamespace
from zipfile import ZipFile

import flame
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
        svg = flame.svg(folded + "harness:<b> 1\n", "Build A")
        self.assertTrue(svg.startswith("<svg"))
        self.assertIn("&lt;b&gt;", svg)
        self.assertGreaterEqual(svg.count("<rect"), 5)

    def test_bad_digest_fails_closed(self):
        with self.assertRaises(ValueError):
            profiling.parse("jfr-digest 2\n")


def args(**extra):
    base = dict(name="lab", base="modloadermp", journey="server", a="builds/a", b="builds/b", rounds=1, ticks=10)
    return SimpleNamespace(**{**base, **extra})


class ReportSection(unittest.TestCase):
    def section(self):
        parsed = profiling.parse(DIGEST)
        att = profiling.attribute(parsed, owner_table(), "server", {"slowmod", "fastmod"})
        folded = profiling.folded(parsed, owner_table(), "server", ())
        runs = [{"side": "A", "attribution": att, "folded": folded},
                {"side": "B", "attribution": att, "folded": folded}]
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

    def test_author_scope_relabels_other_mods(self):
        scoped = profile_report.for_author(self.section(), {"fastmod"})
        self.assertEqual({m["mod"] for m in scoped["mods"]}, {"fastmod"})
        self.assertNotIn("SlowTE", scoped["flame"]["a"]["folded"])
        self.assertIn("other-mod:-", scoped["flame"]["a"]["folded"])
        self.assertFalse(any(t["owner"] == "slowmod" for t in scoped["types"]))

    def test_page_carries_the_section(self):
        report = profile_report.minimal(args())
        report["profile"] = self.section()
        page = report_page.html(report)
        self.assertIn("window.profileSection", page)
        self.assertIn("Optimization lab", page)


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
