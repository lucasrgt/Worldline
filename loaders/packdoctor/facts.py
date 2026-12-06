"""Static facts of every archive in a pack, from ModScan's pack-facts command, cached by archive digests."""

from hashlib import sha256
import json
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / "local/pack-doctor/cache"


def java():
    home = os.environ.get("JAVA_HOME")
    return str(Path(home) / "bin/java") if home else "java"


def pack_facts(pack, vanilla=None):
    """Units grouped by mod id. VANILLA overrides the official JARs as (client, server) paths."""
    sides = {m.id: m.side or ("server" if pack.base else "") for m in pack.mods}  # every base is a server variant
    args = [f"{m.id}{'@' + sides[m.id] if sides[m.id] in ('client', 'server') else ''}={m.archive}"
            for m in pack.mods]
    key = sha256("\n".join([*args, *(m.sha256 for m in pack.mods), str(vanilla), source_stamp()]).encode())
    CACHE.mkdir(parents=True, exist_ok=True)
    out = CACHE / f"facts-{key.hexdigest()[:20]}.json"
    if not out.is_file():
        command = [java(), str(ROOT / "census/mod-surface/modscan/ModScan.java"), "pack-facts", "--out", str(out)]
        if vanilla:
            command += ["--vanilla-client", str(vanilla[0]), "--vanilla-server", str(vanilla[1])]
        result = subprocess.run(command + args, cwd=ROOT, capture_output=True, text=True)
        if result.returncode:
            raise RuntimeError("ModScan pack-facts failed: " + (result.stderr or result.stdout).strip()[-2000:])
    units = {}
    for unit in json.loads(out.read_text())["units"]:
        units.setdefault(unit["mod"], []).append(unit)
    return units


def source_stamp():
    tool = ROOT / "census/mod-surface/modscan/tool"
    return ";".join(f"{p.name}:{p.stat().st_size}:{p.stat().st_mtime_ns}" for p in sorted(tool.glob("PackFacts*.java")))
