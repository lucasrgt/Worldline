"""Opt-in observation keys that close blind spots of the full-evidence sweep (sweep.py).

Each probe runs the official twin with the key, checks that stripping the key's tokens gives back
the frozen pin byte for byte, then runs the unmodified mapped control and the candidate against the
official observation. Run from the repository root with JDK 21 on PATH:

    python3 oracles/harness/sensitivity/sweep_probes.py --out local/reports/sensitivity-atlas/sweep-probes
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

import atlas_catalog
import run

TERRAIN = {"1.2.5": "evidence/1.2.5/vanilla/worldgen", "b1.7.3": "evidence/b1.7.3/vanilla/worldgen"}
NOISE = (("1.2.5", "terrain125-lz-fma"), ("b1.7.3", "terrain-b173-lz-fma"))


def strip_noise(data):
    """Drop only trailing noise=<doubles>/<hash> tokens; must match the frozen terrain pin."""
    count, out = 0, []
    for line in data.splitlines(keepends=True):
        updated, n = re.subn(rb" noise=[1-9][0-9]*/[0-9a-f]{16}(\n?)$", rb"\1", line)
        count += n
        out.append(updated)
    return hashlib.sha256(b"".join(out)).hexdigest(), count


def probe_terrain_noise(output, game, mutant, case="real-start-m111-o"):
    _, pin = atlas_catalog.terrain_manifest_for(run.ROOT / TERRAIN[game], game)[case]
    folder = output / f"observe-noise--{mutant}"
    folder.mkdir()
    for jar in ("hooks.jar", "lockstep-agent.jar"):
        (folder / jar).hardlink_to(output / jar)
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder), WORLDLINE_SENSITIVITY_MUTANT=mutant,
               WORLDLINE_TERRAIN_NOISE="1")
    for k in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "WORLDLINE_SENSITIVITY_CONTROL"):
        env.pop(k, None)
    cmd = ["java", "-Xmx1g", *run.ENTRY["terrain"], "sensitivity-" + case, "--game", game]
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(cmd, cwd=run.ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    official = (folder / "official/observation").read_bytes()
    legacy, chunks = strip_noise(official)
    if legacy != pin:
        raise ValueError(f"observe-noise projection {legacy} != frozen {pin}")
    row = dict(game=game, domain="terrain", case=case, mutant=mutant, optInKey="WORLDLINE_TERRAIN_NOISE=1",
               status="inconclusive", expected=run.digest(official), reference=str(folder / "official/observation"),
               legacyPin=pin, noiseChunks=chunks)
    return run.classify(folder, row, proc.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=run.ROOT / ".worldline/sensitivity")
    args = parser.parse_args()
    parent = args.out if args.out.is_absolute() else run.ROOT / args.out
    parent.mkdir(parents=True, exist_ok=True)
    output = Path(tempfile.mkdtemp(prefix="sweep-probes-", dir=parent))
    run.build(output)
    results = []
    for game, mutant in NOISE:
        row = probe_terrain_noise(output, game, mutant)
        results.append(row)
        print(json.dumps(row), flush=True)
    (output / "sweep-probes.json").write_text(json.dumps({"probes": results}, indent=2) + "\n")
    print(f"PROBES_DIR={output}", flush=True)
    return int(any(r["status"] != "detected" for r in results))


if __name__ == "__main__":
    raise SystemExit(main())
