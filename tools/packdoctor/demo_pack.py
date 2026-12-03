"""The first-party Pack Doctor demo on the official server: the ModLoaderMP probe with version 1 or 2 of the
ID-shift probe, checked at runtime, diffed, and carried across the ID shift by integrity and heal.

    python3 tools/packdoctor/demo_pack.py [check|diff|integrity|all]
"""

import json
from pathlib import Path
import sys

from facts import ROOT
from pack_doctor import main as doctor
from pack_input import pin_lines
import probes

BASE = "modloadermp+probe"
OUT = ROOT / "local/pack-doctor/demo"


def manifests():
    """demo-old.json and demo-new.json under OUT: the probe and its config with each shift build."""
    OUT.mkdir(parents=True, exist_ok=True)
    probe_id, digest = next(line.split("=", 1)[1].split("@") for line in pin_lines(BASE) if line.startswith("mod.1="))
    (probe,) = (ROOT / "local/mods" / digest).iterdir()
    config = ROOT / "mods/probes/modloader/config/mod_WorldlineProbe.cfg"
    paths = {}
    for version, name in ((1, "demo-old"), (2, "demo-new")):
        shift = probes.shift(BASE, version, OUT)
        body = {"name": name, "base": BASE,
                "mods": [{"id": probe_id, "archive": str(probe), "sha256": digest, "author": "Worldline"},
                         {"id": "worldline-shift", "archive": str(shift), "author": "Worldline"}],
                "config": {"mod_WorldlineProbe.cfg": {"file": str(config)}}}
        paths[name] = OUT / f"{name}.json"
        paths[name].write_text(json.dumps(body, indent=2) + "\n")
    return paths


def main(argv):
    step = argv[0] if argv else "all"
    paths = manifests()
    codes = []
    if step in ("check", "all"):
        codes.append(doctor(["check", str(paths["demo-old"]), "--runtime", "--out", str(OUT / "check")]))
    if step in ("diff", "all"):
        codes.append(doctor(["diff", str(paths["demo-old"]), str(paths["demo-new"]), "--out", str(OUT / "diff")]))
    if step in ("integrity", "all"):
        codes.append(doctor(["integrity", str(paths["demo-old"]), str(paths["demo-new"]), "--base", BASE,
                             "--out", str(OUT / "integrity")]))
    print("exit codes", codes)
    return 0 if all(code in (0, 1) for code in codes) else 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
