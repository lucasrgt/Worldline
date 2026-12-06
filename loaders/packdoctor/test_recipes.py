"""Static shaped crafting recipe conflict tests: duplicates, mirrors, trimmed patterns, wildcard shadows, and probes."""

import json
from pathlib import Path
import tempfile
import unittest

import checkup
import fixtures
from facts import ROOT
from pack_doctor import main
from pack_input import ModInput, Pack


STUB_STACK = """\
public final class fy {
    public final int itemID;
    public final int stackSize;
    public final int itemDamage;
    public fy(na b) { this(b, 1, 0); }
    public fy(na b, int c) { this(b, c, 0); }
    public fy(na b, int c, int d) { this.itemID = 0; this.stackSize = c; this.itemDamage = d; }
    public fy(ej i) { this(i, 1, 0); }
    public fy(ej i, int c) { this(i, c, 0); }
    public fy(ej i, int c, int d) { this.itemID = 0; this.stackSize = c; this.itemDamage = d; }
    public fy(int id, int c, int d) { this.itemID = id; this.stackSize = c; this.itemDamage = d; }
}
"""

STUB_CRAFTING = """\
public final class ey {
    public static void a(fy out, Object... args) {}
}
"""

STUB_LOADER = """\
public final class ModLoader {
    public static void RegisterBlock(na b) {}
    public static void AddRecipe(fy out, Object... args) {}
    public static void addRecipe(fy out, Object... args) {}
}
"""

STUB_VANILLA_RECIPES = """\
public final class VanillaRecipes {
    public static final na plank = new na(5);
    public static final ej coal = new ej(7);
    public static final na cloth = new na(35);
    public static void init() {
        ey.a(new fy(plank, 1), "##", "##", Character.valueOf('#'), plank);
    }
}
"""

STUB_REGISTRY = """\
package net.modificationstation.stationapi.api.recipe;
public final class CraftingRegistry {
    public static void addShapedRecipe(Object out, Object... args) {}
}
"""


def _build_jar(root, name, sources, classpath, release="8"):
    src_dir = root / "src" / name
    src_dir.mkdir(parents=True, exist_ok=True)
    paths = []
    for rel, code in sources.items():
        path = src_dir / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(code)
        paths.append(path)
    cls_dir = root / "classes" / name
    fixtures.javac(paths, cls_dir, classpath, release)
    return fixtures.jar(root / f"{name}.jar", cls_dir)


class ShapedRecipeChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory(prefix="pd-recipe-test-")
        cls.root = Path(cls.tmp.name)
        stubs_dir = cls.root / "classes/stubs"
        stubs_src = cls.root / "src/stubs"
        stubs_root = fixtures.HERE / "stubs"
        for p in stubs_root.rglob("*.java"):
            dst = stubs_src / p.relative_to(stubs_root)
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_text(p.read_text())
        (stubs_src / "fy.java").write_text(STUB_STACK)
        (stubs_src / "ey.java").write_text(STUB_CRAFTING)
        (stubs_src / "VanillaRecipes.java").write_text(STUB_VANILLA_RECIPES)
        fixtures.javac(sorted(stubs_src.rglob("*.java")), stubs_dir, [], "8")
        cls.vanilla = fixtures.jar(cls.root / "vanilla.jar", stubs_dir)

        loader_src = cls.root / "src/loader"
        loader_src.mkdir(parents=True, exist_ok=True)
        (loader_src / "ModLoader.java").write_text(STUB_LOADER)
        pkg_dir = loader_src / "net/modificationstation/stationapi/api/recipe"
        pkg_dir.mkdir(parents=True, exist_ok=True)
        (pkg_dir / "CraftingRegistry.java").write_text(STUB_REGISTRY)
        loader_cls = cls.root / "classes/loader"
        fixtures.javac(sorted(loader_src.rglob("*.java")), loader_cls, [stubs_dir], "8")
        cls.loader = fixtures.jar(cls.root / "loader.jar", loader_cls)
        cls.cp = [stubs_dir, loader_cls]

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def _run_pack(self, name, mod_sources):
        mods = [{"id": mid, "archive": _build_jar(self.root, f"{name}-{mid}", {f"{mid}.java": src}, self.cp).name,
                 "side": "server"} for mid, src in mod_sources.items()]
        manifest = self.root / f"{name}.json"
        manifest.write_text(json.dumps({
            "name": name, "loaders": [{"id": "loader", "archive": self.loader.name}], "config": {}, "mods": mods
        }, indent=2))
        out = self.root / f"out-{name}"
        code = main(["check", str(manifest), "--vanilla", str(self.vanilla), "--out", str(out)])
        return code, json.loads((out / "report.json").read_text())

    def test_exact_and_mirrored_and_trimmed_duplicates(self):
        _, report = self._run_pack("dups", {
            "ModA": (
                "public class ModA {\n"
                "  public static final ej outA = new ej(500);\n"
                "  public ModA() {\n"
                "    ModLoader.AddRecipe(new fy(outA, 1), \"## \", \" # \", \"   \","
                " Character.valueOf('#'), VanillaRecipes.plank);\n"
                "  }\n}\n"
            ),
            "ModB": (
                "public class ModB {\n"
                "  public static final ej outB = new ej(501);\n"
                "  public ModB() {\n"
                "    ModLoader.addRecipe(new fy(outB, 1), \"##\", \"# \","
                " Character.valueOf('#'), VanillaRecipes.plank);\n"
                "  }\n}\n"
            ),
        })
        shaped = [f for f in report["findings"] if f["check"] == "recipes.shaped-conflict"]
        self.assertEqual(len(shaped), 2)
        self.assertEqual(shaped[0]["related"], [shaped[1]["id"]])
        self.assertIn("horizontal mirror", " ".join(shaped[0]["evidence"]))

    def test_wildcard_shadow_vs_disjoint_subtypes(self):
        _, shadow = self._run_pack("shadow", {
            "ModWild": (
                "public class ModWild {\n"
                "  public static final ej outW = new ej(502);\n"
                "  public ModWild() {\n"
                "    ModLoader.AddRecipe(new fy(outW, 1), \"#\", \"#\","
                " Character.valueOf('#'), VanillaRecipes.cloth);\n"
                "  }\n}\n"
            ),
            "ModRed": (
                "public class ModRed {\n"
                "  public static final ej outR = new ej(503);\n"
                "  public ModRed() {\n"
                "    ModLoader.AddRecipe(new fy(outR, 1), \"#\", \"#\","
                " Character.valueOf('#'), new fy(VanillaRecipes.cloth, 1, 14));\n"
                "  }\n}\n"
            ),
        })
        self.assertEqual(sum(f["check"] == "recipes.shaped-shadow" for f in shadow["findings"]), 2)

        _, clean = self._run_pack("subtypes", {
            "ModRedOnly": (
                "public class ModRedOnly {\n"
                "  public static final ej outR = new ej(504);\n"
                "  public ModRedOnly() {\n"
                "    ModLoader.AddRecipe(new fy(outR, 1), \"#\", \"#\","
                " Character.valueOf('#'), new fy(VanillaRecipes.cloth, 1, 14));\n"
                "  }\n}\n"
            ),
            "ModBlueOnly": (
                "public class ModBlueOnly {\n"
                "  public static final ej outB = new ej(505);\n"
                "  public ModBlueOnly() {\n"
                "    ModLoader.AddRecipe(new fy(outB, 1), \"#\", \"#\","
                " Character.valueOf('#'), new fy(VanillaRecipes.cloth, 1, 11));\n"
                "  }\n}\n"
            ),
        })
        self.assertEqual([f for f in clean["findings"] if f["category"] == "recipes"], [])

    def test_string_array_crafting_registry_and_vanilla_override(self):
        _, report = self._run_pack("stapi_van", {
            "ModPatA": (
                "import net.modificationstation.stationapi.api.recipe.CraftingRegistry;\n"
                "public class ModPatA {\n"
                "  public static final ej outA = new ej(506);\n"
                "  public ModPatA() {\n"
                "    String[] pat = {\"X \", \"XX\"};\n"
                "    CraftingRegistry.addShapedRecipe(new fy(outA, 1), pat,"
                " Character.valueOf('X'), VanillaRecipes.coal);\n"
                "  }\n}\n"
            ),
            "ModPatB": (
                "public class ModPatB {\n"
                "  public static final ej outB = new ej(507);\n"
                "  public ModPatB() {\n"
                "    ModLoader.AddRecipe(new fy(outB, 1), \"X\", \"XX\","
                " Character.valueOf('X'), VanillaRecipes.coal);\n"
                "  }\n}\n"
            ),
            "ModVan": (
                "public class ModVan {\n"
                "  public static final ej outV = new ej(508);\n"
                "  public ModVan() {\n"
                "    ModLoader.AddRecipe(new fy(outV, 1), \"##\", \"##\","
                " Character.valueOf('#'), VanillaRecipes.plank);\n"
                "  }\n}\n"
            ),
        })
        shaped = {(f["mod"], f["check"]): f for f in report["findings"] if f["check"].startswith("recipes.shaped")}
        self.assertIn(("ModPatA", "recipes.shaped-conflict"), shaped)
        self.assertIn(("ModPatB", "recipes.shaped-conflict"), shaped)
        self.assertIn("official crafting pattern", shaped[("ModVan", "recipes.shaped-conflict")]["title"])

    def test_first_party_recipe_probes_when_installed(self):
        if not (ROOT / "local/mods").is_dir():
            self.skipTest("local/mods not present")

        def from_prop(name):
            txt = dict(l.split("=", 1) for l in (ROOT / f"artifacts/mods/{name}.properties").read_text().splitlines()
                       if "=" in l)
            sha = txt["expected.sha256"].strip()
            mod_dir = ROOT / "local/mods" / sha
            if not mod_dir.is_dir():
                self.skipTest(f"missing {sha}")
            (jar_path,) = mod_dir.iterdir()
            return ModInput(name, jar_path, sha, side=txt.get("side", "server"))

        for label, a, b in (
            ("mlmp", "worldline-probe-pd-mlmp-recipe-a-server", "worldline-probe-pd-mlmp-recipe-b-server"),
            ("stapi", "worldline-probe-pd-stationapi-recipe-a", "worldline-probe-pd-stationapi-recipe-b"),
            ("forge", "worldline-probe-pd-forge125-recipe-a-server", "worldline-probe-pd-forge125-recipe-b-server"),
        ):
            pack = Pack(label, [from_prop(a), from_prop(b)], [], {})
            findings, _, _, _ = checkup.run(pack)
            conflicts = [f for f in findings if f["check"] == "recipes.shaped-conflict"]
            self.assertEqual(sorted(f["mod"] for f in conflicts), sorted([a, b]))
