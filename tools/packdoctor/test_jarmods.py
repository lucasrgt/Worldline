"""First-party compiled Java tests for jar-mod resolution, ID Resolver, block-ID expansion, providers, and triage."""

import json
from pathlib import Path
import re
import shutil
import tempfile
import unittest

import fixtures
from pack_doctor import main

STUBS = fixtures.HERE / "stubs"
LOADER = fixtures.HERE / "loader"


def compile_jar(root, name, sources, deps, jar_name=None):
    src_dir = root / "src" / name
    src_dir.mkdir(parents=True, exist_ok=True)
    for fname, body in sources.items():
        (src_dir / fname).write_text(body)
    cls_dir = root / "classes" / name
    fixtures.javac(sorted(src_dir.glob("*.java")), cls_dir, deps, "8")
    return fixtures.jar(root / (jar_name or f"{name}.jar"), cls_dir), cls_dir


def mod_src(cls, body=""):
    return f'public class {cls} extends BaseMod {{ public String Version() {{ return "1"; }} public {cls}() {{ {body} }} }}\n'


class JarModResolutionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory(prefix="pack-doctor-jarmod-")
        cls.root = Path(cls._tmp.name)
        cls.stubs_cls = cls.root / "classes/stubs"
        cls.loader_cls = cls.root / "classes/loader"
        vanilla_src = cls.root / "src/vanilla"
        shutil.copytree(STUBS, vanilla_src)
        (vanilla_src / "na.java").write_text(
            "public class na {\n"
            "  public static na[] blocks = new na[256];\n"
            "  public static final na stone = new na(1);\n"
            "  public na(int id) { blocks[id] = this; }\n"
            "}\n"
        )
        (vanilla_src / "ej.java").write_text(
            "public class ej {\n"
            "  public static ej[] items = new ej[32000];\n"
            "  public static final ej shovel = new ej(0);\n"
            "  public ej(int id) { items[id + 256] = this; }\n"
            "}\n"
        )
        fixtures.javac(sorted(vanilla_src.rglob("*.java")), cls.stubs_cls, [], "8")
        fixtures.javac(sorted(LOADER.glob("*.java")), cls.loader_cls, [cls.stubs_cls], "8")
        cls.vanilla = fixtures.jar(cls.root / "vanilla-server.jar", cls.stubs_cls)

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def run_check(self, manifest, out_name, *extra):
        out = self.root / "out" / out_name
        code = main(["check", str(manifest), "--vanilla", str(self.vanilla), "--out", str(out), *extra])
        return code, json.loads((out / "report.json").read_text()), (out / "report.html").read_text()

    def test_replaced_block_and_item_ignore_vanilla_claims_only(self):
        d = self.root / "case_vanilla"
        d.mkdir(parents=True, exist_ok=True)
        jm, _ = compile_jar(d, "jm_na_ej", {
            "na.java": (
                "public class na {\n"
                "  public static na[] blocks = new na[256];\n"
                "  public static final na stone = new na(1);\n"
                "  public static final na custom = new na(201);\n"
                "  public na(int id) { blocks[id] = this; }\n"
                "}\n"
            ),
            "ej.java": (
                "public class ej {\n"
                "  public static ej[] items = new ej[32000];\n"
                "  public static final ej shovel = new ej(0);\n"
                "  public ej(int id) { items[id + 256] = this; }\n"
                "}\n"
            ),
            "mod_IdRes.java": mod_src("mod_IdRes", "new na(200);"),
        }, [self.loader_cls])
        other, _ = compile_jar(d, "mod_other", {"mod_Other.java": mod_src("mod_Other", "new na(201);")},
                               [self.stubs_cls, self.loader_cls])
        evil, _ = compile_jar(d, "mod_evil", {"mod_Evil.java": mod_src("mod_Evil", "new na(1);")},
                              [self.stubs_cls, self.loader_cls])

        m1 = fixtures.write_jarmod_pack(d / "p1.json", "vanilla-carrier", [("jm", jm, "jarmod")])
        code, rep, _ = self.run_check(m1, "vanilla_1")
        self.assertEqual((code, [f["check"] for f in rep["findings"]]), (0, []))

        m2 = fixtures.write_jarmod_pack(d / "p2.json", "vanilla-carrier-2",
                                        [("jm", jm, "jarmod"), ("other", other, "mods"), ("evil", evil, "mods")])
        code, rep, _ = self.run_check(m2, "vanilla_2")
        self.assertEqual(code, 1)
        by_check = [(f["mod"], f["check"], f["title"]) for f in rep["findings"]]
        self.assertIn(("jm", "registry.block-collision", "block id 201 is claimed 2 times"), by_check)
        self.assertIn(("evil", "registry.block-collision", "replaces the official block with id 1"), by_check)
        self.assertFalse(any("256" in f["title"] for f in rep["findings"]))

    def test_overwritten_jarmod_claims_dropped_and_last_jarmod_wins(self):
        d = self.root / "case_chain"
        d.mkdir(parents=True, exist_ok=True)
        j1, _ = compile_jar(d, "j1", {
            "xq.java": "public class xq { public int value() { return 1; } }\n",
            "mod_Chain.java": mod_src("mod_Chain", "new na(205); new ej(12050);"),
        }, [self.stubs_cls, self.loader_cls])
        j2, _ = compile_jar(d, "j2", {
            "xq.java": "public class xq { public int value() { return 2; } }\n",
            "mod_Chain.java": mod_src("mod_Chain", "new na(206);"),
        }, [self.stubs_cls, self.loader_cls])
        other, _ = compile_jar(d, "other", {"mod_Other.java": mod_src("mod_Other", "new na(205); new ej(12050);")},
                               [self.stubs_cls, self.loader_cls])
        m = fixtures.write_jarmod_pack(
            d / "chain.json", "chain", [("j1", j1, "jarmod"), ("j2", j2, "jarmod"), ("other", other, "mods")])
        code, rep, _ = self.run_check(m, "chain")
        self.assertEqual(code, 1)
        self.assertEqual([f for f in rep["findings"] if f["category"] == "registry"], [])
        base = [f for f in rep["findings"] if f["check"] == "class-overlap.base-class"]
        self.assertTrue(all("install order makes j2 win" in f["evidence"] for f in base))
        dup = [f for f in rep["findings"] if f["check"] == "class-overlap.duplicate-class"]
        self.assertEqual(len(dup), 2)
        self.assertTrue(all("last jar-mod in install order makes j2 win" in f["evidence"] for f in dup))

    def test_jarmod_agent_single_mods_and_multi_mods_fallback(self):
        d = self.root / "case_agent"
        d.mkdir(parents=True, exist_ok=True)
        mods_main, _ = compile_jar(d, "mods_main", {
            "mod_Main.java": mod_src("mod_Main", "new na(207);"),
            "Helper.java": "public class Helper { public static int v() { return 1; } }\n",
        }, [self.stubs_cls, self.loader_cls])
        jar_patch, _ = compile_jar(d, "jar_patch", {
            "mod_Main.java": mod_src("mod_Main", "new na(208);"),
            "Helper.java": "public class Helper { public static int v() { return 2; } }\n",
        }, [self.stubs_cls, self.loader_cls])
        other_208, _ = compile_jar(d, "other_208", {"mod_Other208.java": mod_src("mod_Other208", "new na(208);")},
                                   [self.stubs_cls, self.loader_cls])
        p1 = fixtures.write_jarmod_pack(
            d / "agent1.json", "agent1",
            [("mods-main", mods_main, "mods"), ("jar-patch", jar_patch, "jarmod"), ("other", other_208, "mods")],
            agent="jarmod-agent")
        code, rep, _ = self.run_check(p1, "agent_1")
        self.assertEqual(code, 1)
        self.assertEqual([f for f in rep["findings"] if f["category"] == "registry"], [])
        dups = [f for f in rep["findings"] if f["check"] == "class-overlap.duplicate-class"]
        self.assertEqual({f["severity"] for f in dups}, {"broken"})
        self.assertTrue(all("priority over jar-mods" in " ".join(f["evidence"]) for f in dups))

        mods_a, _ = compile_jar(d, "mods_a", {
            "SharedJar.java": "public class SharedJar { public SharedJar() { new na(211); } }\n",
            "ModsOnly.java": "public class ModsOnly { public ModsOnly() { new na(212); } }\n",
            "xq.java": "public class xq { public int value() { return 11; } }\n",
        }, [self.stubs_cls])
        mods_b, _ = compile_jar(d, "mods_b", {
            "SharedJar.java": "public class SharedJar { public SharedJar() { new na(213); } }\n",
            "ModsOnly.java": "public class ModsOnly { public ModsOnly() { new na(214); } }\n",
            "xq.java": "public class xq { public int value() { return 12; } }\n",
        }, [self.stubs_cls])
        jar_fb, _ = compile_jar(d, "jar_fb", {
            "SharedJar.java": "public class SharedJar { public SharedJar() { new na(215); } }\n",
        }, [self.stubs_cls])
        probe_win, _ = compile_jar(d, "probe_win", {
            "mod_Probe.java": mod_src("mod_Probe", "new na(215); new na(212);"),
        }, [self.stubs_cls, self.loader_cls])
        p2 = fixtures.write_jarmod_pack(
            d / "agent2.json", "agent2",
            [("jar-fb", jar_fb, "jarmod"), ("mods-a", mods_a, "mods"), ("mods-b", mods_b, "mods"),
             ("probe", probe_win, "mods")],
            agent="jarmod-agent")
        _, rep2, _ = self.run_check(p2, "agent_2")
        reg_titles = {f["title"] for f in rep2["findings"] if f["category"] == "registry"}
        self.assertEqual(reg_titles, {"block id 215 is claimed 2 times", "block id 212 is claimed 2 times"})
        base_xq = [f for f in rep2["findings"] if f["check"] == "class-overlap.base-class"]
        self.assertTrue(all("fallback to the official JAR" in " ".join(f["evidence"]) for f in base_xq))

    def test_idresolver_remapping_and_block_id_expansion(self):
        d = self.root / "case_idr"
        d.mkdir(parents=True, exist_ok=True)
        bie_na, _ = compile_jar(d, "bie_na", {
            "na.java": (
                "public class na {\n"
                "  public static na[] blocks = new na[32000];\n"
                "  public static final na stone = new na(1);\n"
                "  public na(int id) { blocks[id] = this; }\n"
                "}\n"
            ),
        }, [])
        m1, _ = compile_jar(d, "m1", {"mod_One.java": mod_src("mod_One", "new na(200); new ej(12000);")},
                            [self.stubs_cls, self.loader_cls])
        m2, _ = compile_jar(d, "m2", {"mod_Two.java": mod_src("mod_Two", "new na(200); new ej(12000);")},
                            [self.stubs_cls, self.loader_cls])
        m3, _ = compile_jar(d, "m3", {"mod_Three.java": mod_src("mod_Three", "new na(200);")},
                            [self.stubs_cls, self.loader_cls])
        m_oob, _ = compile_jar(d, "m_oob", {"mod_Oob.java": mod_src("mod_Oob", "new na(32000);")},
                               [self.stubs_cls, self.loader_cls])
        m_high, _ = compile_jar(d, "m_high", {"mod_High.java": mod_src("mod_High", "new na(850); new na(31999);")},
                                [self.stubs_cls, self.loader_cls])

        p_nobie = fixtures.write_jarmod_pack(d / "nobie.json", "nobie", [("high", m_high, "mods")])
        code_no, rep_no, _ = self.run_check(p_nobie, "nobie")
        self.assertEqual(code_no, 1)
        self.assertEqual(len([f for f in rep_no["findings"] if f["check"] == "registry.block-range"]), 2)

        (d / "IDResolver.txt").write_text("INFO: IDResolver - Loading saved ID 852 for Block na from mod_Three.\n")
        cfg = {
            "config/IDResolverknownIDs.properties": {"properties": {
                "BlockID.na|mod_Two|200": "851",
                "ItemID.ej|mod_Two|12256": "12260",
            }},
            "IDResolver.txt": {"file": "IDResolver.txt"},
        }
        p_ok = fixtures.write_jarmod_pack(
            d / "idr.json", "idr",
            [("bie", bie_na, "jarmod"), ("m1", m1, "mods"), ("m2", m2, "mods"),
             ("m3", m3, "mods"), ("high", m_high, "mods")],
            config=cfg)
        code_ok, rep_ok, _ = self.run_check(p_ok, "idr_ok")
        self.assertEqual((code_ok, rep_ok["findings"]), (0, []))
        self.assertEqual(rep_ok["checks"][0]["detail"], "block ids 1..31999")

        p_oob = fixtures.write_jarmod_pack(d / "oob.json", "oob", [("bie", bie_na, "jarmod"), ("oob", m_oob, "mods")])
        code_oob, rep_oob, _ = self.run_check(p_oob, "idr_oob")
        self.assertEqual(code_oob, 1)
        self.assertEqual([f["check"] for f in rep_oob["findings"]], ["registry.block-range"])
        self.assertIn("outside 1..31999", rep_oob["findings"][0]["title"])

        p_old = fixtures.write_jarmod_pack(d / "diff_old.json", "old", [("m2", m2, "mods")])
        p_new = fixtures.write_jarmod_pack(d / "diff_new.json", "new", [("m2", m2, "mods")], config=cfg)
        diff_out = self.root / "out/diff_idr"
        self.assertEqual(main(["diff", str(p_old), str(p_new), "--vanilla", str(self.vanilla),
                               "--out", str(diff_out)]), 1)
        idmap = json.loads((diff_out / "idmap.json").read_text())
        self.assertEqual((idmap["blocks"], idmap["items"]), ({"200": 851}, {"12256": 12260}))

    def test_loaders_vs_provider_and_patch_mods_and_identical_bytes(self):
        d = self.root / "case_providers"
        d.mkdir(parents=True, exist_ok=True)
        pure_ml, _ = compile_jar(d, "pure_ml", {"ModLoader.java": "public class ModLoader { public static int a = 1; }\n"}, [])
        pure_mlmp, _ = compile_jar(d, "pure_mlmp", {
            "ModLoader.java": "public class ModLoader { public static int a = 2; }\n",
            "ModLoaderMp.java": "public class ModLoaderMp {}\n",
        }, [])
        id_res, _ = compile_jar(d, "id_res", {
            "IDResolver.java": "public class IDResolver { public int ver() { return 1; } }\n",
            "mod_IDResolver.java": mod_src("mod_IDResolver"),
        }, [self.loader_cls])
        bie_prov, _ = compile_jar(d, "bie_prov", {
            "IDResolver.java": "public class IDResolver { public int ver() { return 2; } }\n",
            "mod_IDResolver.java": mod_src("mod_IDResolver"),
            "ModLoader.java": "public class ModLoader { public static int a = 3; }\n",
        }, [self.loader_cls])
        main_mod, _ = compile_jar(d, "main_mod", {
            "mod_Main.java": mod_src("mod_Main"),
            "Target.java": "public class Target { public int x() { return 1; } }\n",
            "SameLib.java": "public class SameLib { public int y() { return 7; } }\n",
        }, [self.loader_cls])
        patch_only, _ = compile_jar(d, "patch_only", {"Target.java": "public class Target { public int x() { return 2; } }\n"}, [])
        same_lib, _ = compile_jar(d, "same_lib", {"SameLib.java": "public class SameLib { public int y() { return 7; } }\n"}, [])
        p = fixtures.write_jarmod_pack(
            d / "prov.json", "prov",
            [("ml", pure_ml, "jarmod"), ("mlmp", pure_mlmp, "jarmod"),
             ("idres", id_res, "jarmod"), ("bie", bie_prov, "jarmod"),
             ("main", main_mod, "mods"), ("patch", patch_only, "jarmod"),
             ("lib", same_lib, "mods")],
            agent="jarmod-agent")
        code, rep, _ = self.run_check(p, "providers")
        self.assertEqual(code, 1)
        self.assertEqual({m["id"] for m in rep["mods"]}, {"idres", "bie", "main", "patch", "lib"})
        by_mod_check = {(f["mod"], f["check"]): f for f in rep["findings"]}
        self.assertIn(("idres", "class-overlap.duplicate-class"), by_mod_check)
        self.assertIn(("bie", "class-overlap.duplicate-class"), by_mod_check)
        self.assertEqual(by_mod_check[("patch", "class-overlap.duplicate-class")]["severity"], "broken")
        self.assertEqual(by_mod_check[("lib", "class-overlap.duplicate-class")]["severity"], "info")

    def test_suppressions_triage_cli_and_html(self):
        d = self.root / "case_triage"
        d.mkdir(parents=True, exist_ok=True)
        built = fixtures.build(d / "pack")
        code, base_rep, _ = self.run_check(built["pack"], "triage_base")
        self.assertEqual(code, 1)

        rules = [
            {"check": "class-overlap.*", "triage": "suppressed", "note": "intentional patch chain"},
            {"mod": ["pd-alpha", "pd-beta"], "category": "registry", "action": "suppress", "note": "remapped"},
            {"mod": "pd-mixa", "check": "dependencies.missing", "action": "suppress", "note": "optional"},
            {"mod": "pd-gamma", "check": "registry.block-collision", "action": "suppress", "note": "intentional"},
            {"mod": "pd-gamma", "check": "dependencies.java-level", "triage": "confirmed", "note": "needs java 8 build"},
        ]
        sup_file = d / "suppressions.json"
        sup_file.write_text(json.dumps({"rules": rules}, indent=2))

        sup_out = self.root / "out/triage_applied"
        code2 = main(["check", str(built["pack"]), "--vanilla", str(self.vanilla),
                      "--suppressions", str(sup_file), "--out", str(sup_out)])
        self.assertEqual(code2, 1)
        rep2 = json.loads((sup_out / "report.json").read_text())
        self.assertEqual([f["id"] for f in rep2["findings"] if f["severity"] == "broken"],
                         [f["id"] for f in base_rep["findings"]
                          if f["mod"] == "pd-gamma" and f["check"] == "dependencies.java-level"])
        confirmed = [f for f in rep2["findings"] if f["triage"] == "confirmed"]
        self.assertEqual(len(confirmed), 1)
        self.assertEqual(confirmed[0]["note"], "needs java 8 build")
        self.assertEqual({m["id"]: m["verdict"] for m in rep2["mods"]},
                         {"pd-alpha": "ok", "pd-beta": "ok", "pd-gamma": "broken", "pd-mixa": "ok", "pd-mixb": "ok"})
        self.assertGreaterEqual(len(rep2["suppressed"]), 8)
        self.assertTrue(all(f["triage"] == "suppressed" for f in rep2["suppressed"]))

        sup_all = d / "sup_all.json"
        sup_all.write_text(json.dumps(rules + [
            {"id": confirmed[0]["id"], "triage": "suppressed", "note": "accepted java 17"},
        ]))
        self.assertEqual(main(["check", str(built["pack"]), "--vanilla", str(self.vanilla),
                               "--suppressions", str(sup_all), "--out", str(self.root / "out/triage_zero")]), 0)

        re_out = self.root / "out/retriaged"
        self.assertEqual(main(["triage", str(self.root / "out/triage_base/report.json"),
                               "--suppressions", str(sup_file), "--out", str(re_out)]), 0)
        re_rep = json.loads((re_out / "report.json").read_text())
        self.assertEqual(len(re_rep["suppressed"]), len(rep2["suppressed"]))
        html_page = (re_out / "report.html").read_text()
        self.assertIn("Triaged", html_page)
        self.assertIn("Suppressed", html_page)
        self.assertIn("needs java 8 build", html_page)
        embedded = json.loads(re.search(r'<script type="application/json" id="report-data">(.*?)</script>',
                                        html_page, re.S)[1].replace("<\\/", "</"))
        self.assertEqual(embedded, re_rep)

        self.assertEqual(main(["report", str(re_out / "report.json"), "--author", "Fixture Author B"]), 0)
        author_b = json.loads((re_out / "authors/report-Fixture-Author-B.json").read_text())
        self.assertEqual({f["mod"] for f in author_b["suppressed"]}, {"pd-beta", "pd-mixb"})
        author_html = (re_out / "authors/report-Fixture-Author-B.html").read_text()
        for absent in ("Fixture Author A", "pd-alpha.jar", "pd-gamma", "PdMixinA"):
            self.assertNotIn(absent, author_html)

    def test_diff_disambiguates_shared_registration_types(self):
        d = self.root / "case_diff_multi"
        d.mkdir(parents=True, exist_ok=True)
        shared_old, _ = compile_jar(d, "shared_old", {
            "ItemShared.java": "public class ItemShared extends ej { public ItemShared(int id) { super(id); } }\n",
            "mod_Shared.java": (
                "public class mod_Shared extends BaseMod {\n"
                "  public static ItemShared alpha = new ItemShared(500);\n"
                "  public static ItemShared beta = new ItemShared(501);\n"
                "  public static ItemShared gamma = new ItemShared(502);\n"
                '  public String Version() { return "1"; }\n'
                "}\n"
            ),
        }, [self.stubs_cls, self.loader_cls])
        shared_new, _ = compile_jar(d, "shared_new", {
            "ItemShared.java": "public class ItemShared extends ej { public ItemShared(int id) { super(id); } }\n",
            "mod_Shared.java": (
                "public class mod_Shared extends BaseMod {\n"
                "  public static ItemShared alpha = new ItemShared(500);\n"
                "  public static ItemShared gamma = new ItemShared(601);\n"
                '  public String Version() { return "1"; }\n'
                "}\n"
            ),
        }, [self.stubs_cls, self.loader_cls])
        p_old = fixtures.write_jarmod_pack(d / "old.json", "old", [("shared", shared_old, "mods")])
        p_new = fixtures.write_jarmod_pack(d / "new.json", "new", [("shared", shared_new, "mods")])
        diff_out = self.root / "out/diff_multi"
        self.assertEqual(main(["diff", str(p_old), str(p_new), "--vanilla", str(self.vanilla),
                               "--out", str(diff_out)]), 1)
        idmap = json.loads((diff_out / "idmap.json").read_text())
        self.assertEqual(idmap["items"], {"757": 857})
        self.assertEqual([(u["kind"], u["id"]) for u in idmap["unmapped"]], [("item", 758)])


if __name__ == "__main__":
    unittest.main()
