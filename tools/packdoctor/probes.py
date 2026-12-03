"""Build the first-party probe mods Pack Doctor adds to runtime checks: the ModLoaderMP inspector and the two
versions of the ID-shift probe used by world integrity. Both compile against the base variant's ModLoaderMP and
the local official server JAR, which never leave local/."""

import os
from pathlib import Path
import subprocess
from zipfile import ZipFile, ZipInfo

from facts import ROOT
from pack_input import ModInput, pin_lines
from pack_model import file_hash

HERE = Path(__file__).resolve().parent / "probe"
INSPECTOR = "worldline-pack-inspector"
SHIFT = {1: {"BLOCK": 213, "ITEM": 12020, "ENTITY": 112, "TILE": "WorldlineShiftTE"},
         2: {"BLOCK": 214, "ITEM": 12030, "ENTITY": 113, "TILE": "WorldlineShiftTile"}}


def compile_mod(base, sources, out, name):
    loader = next(line.rsplit("@", 1)[1] for line in pin_lines(base) if line.startswith("loader.1="))
    (archive,) = (ROOT / "local/mods" / loader).iterdir()
    server = ROOT / "local/artifacts/minecraft-b1.7.3-server.jar"
    classes = out / (name + "-classes")
    classes.mkdir(parents=True, exist_ok=True)
    subprocess.run(["javac", "-J-Xmx1g", "--release", "8", "-nowarn", "-cp",
                    os.pathsep.join(map(str, (archive, server))), "-d", str(classes), *map(str, sources)], check=True)
    jar = out / f"{name}.jar"
    with ZipFile(jar, "w") as target:
        for path in sorted(classes.glob("*.class")):
            target.writestr(ZipInfo(path.name), path.read_bytes())
    return jar


def inspector(base, out):
    jar = compile_mod(base, [HERE / "mod_WorldlinePackInspector.java"], out, INSPECTOR)
    return ModInput(INSPECTOR, jar, file_hash(jar))


def shift(base, version, out):
    """Version 1 or 2 of the ID-shift probe as a jar under OUT."""
    ids = SHIFT[version]
    generated = out / f"shift-{version}-src"
    generated.mkdir(parents=True, exist_ok=True)
    (generated / "WorldlineShiftIds.java").write_text(
        "/** Generated ids of one ID-shift probe build. */\nfinal class WorldlineShiftIds {\n"
        f"    static final String VERSION = \"{version}\";\n    static final String TILE = \"{ids['TILE']}\";\n"
        + "".join(f"    static final int {k} = {v};\n" for k, v in ids.items() if k != "TILE") + "}\n")
    return compile_mod(base, [HERE / "shift/mod_WorldlineShift.java", generated / "WorldlineShiftIds.java"],
                       out, f"worldline-shift-{version}")
