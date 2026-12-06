"""Verify opt-in diagnostic observation keys close blind spots without moving frozen hashes."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

import atlas_catalog
import light_campaign
import run


def strip_tiles_projection(trace, original, overlay):
    """Drop only te/te- lines and restore script and end headers; must match the frozen pin."""
    sha = hashlib.sha256()
    removed = 0
    with trace.open("rb") as lines:
        for number, line in enumerate(lines, 1):
            if number == 2:
                if line != b"script " + overlay.encode() + b"\n":
                    raise ValueError("official trace names the wrong diagnostic script")
                line = b"script " + original.encode() + b"\n"
            elif line.startswith(b"te ") or line.startswith(b"te- "):
                removed += 1
                continue
            elif line.startswith(b"end "):
                if line != f"end {number}\n".encode() or next(lines, None) is not None:
                    raise ValueError("incorrect trace length")
                sha.update(f"end {number - removed}\n".encode())
                return sha.hexdigest(), removed
            sha.update(line)
    raise ValueError("official trace has no terminator")


def strip_terrain_entities(data):
    """Drop only trailing entities=<count>/<hash> tokens; must match the frozen terrain pin."""
    count = 0
    out = []
    for line in data.splitlines(keepends=True):
        updated, n = re.subn(rb" entities=(?:0|[1-9][0-9]*/[0-9a-f]{16})(\n?)$", rb"\1", line)
        count += n
        out.append(updated)
    return hashlib.sha256(b"".join(out)).hexdigest(), count


def probe_observe_tiles(output):
    script = run.ROOT / "evidence/b1.7.3/vanilla/server-simulation/mp-blocks-containers-world.script"
    original = script.read_bytes()
    magic, rest = original.split(b"\n", 1)
    observed = magic + b"\nobserve-tiles 1\n" + rest
    folder = output / "observe-tiles--srv-b173-furnace-tick"
    folder.mkdir()
    for jar in ("hooks.jar", "lockstep-agent.jar"):
        (folder / jar).hardlink_to(output / jar)
    (folder / "observed.script").write_bytes(observed)
    pin = script.with_suffix(".sha256").read_text().strip()
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder),
               WORLDLINE_SENSITIVITY_MUTANT="srv-b173-furnace-tick")
    for k in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"):
        env.pop(k, None)
    cmd = ["java", "-Xmx1g", *run.ENTRY["lockstep"], "sensitivity-light-profile"]
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(cmd, cwd=run.ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    official = folder / "official/observation"
    legacy, removed = strip_tiles_projection(official, run.digest(original), run.digest(observed))
    if legacy != pin:
        raise ValueError(f"observe-tiles legacy projection {legacy} != frozen {pin}")
    row = dict(game="b1.7.3", domain="lockstep", case="mp-blocks-containers-world",
               mutant="srv-b173-furnace-tick", optInKey="observe-tiles 1",
               status="inconclusive", expected=run.digest(official.read_bytes()),
               reference=str(official), legacyPin=pin, tileLines=removed)
    return run.classify(folder, row, proc.returncode)


def probe_observe_light(output):
    script = run.ROOT / "evidence/b1.7.3/vanilla/server-simulation/block-physics.script"
    folder = output / "observe-light--light-order"
    folder.mkdir()
    for jar in ("hooks.jar", "lockstep-agent.jar"):
        (folder / jar).hardlink_to(output / jar)
    row = light_campaign.observe(script, folder)
    row["optInKey"] = "observe-light-updates 1"
    return row


def probe_terrain_entities(output):
    entries = atlas_catalog.terrain_manifest_for(run.ROOT / "evidence/1.2.5/vanilla/worldgen", "1.2.5")
    pinned, pin = entries["real-start-m111-o"]
    folder = output / "observe-entities--terrain125-worldgen-mobs"
    folder.mkdir()
    for jar in ("hooks.jar", "lockstep-agent.jar"):
        (folder / jar).hardlink_to(output / jar)
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder),
               WORLDLINE_SENSITIVITY_MUTANT="terrain125-worldgen-mobs",
               WORLDLINE_TERRAIN_ENTITIES="1")
    for k in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"):
        env.pop(k, None)
    cmd = ["java", "-Xmx1g", *run.ENTRY["terrain"], "sensitivity-real-start-m111-o", "--game", "1.2.5"]
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(cmd, cwd=run.ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    official_bytes = (folder / "official/observation").read_bytes()
    legacy, chunks = strip_terrain_entities(official_bytes)
    if legacy != pin:
        raise ValueError(f"observe-entities legacy projection {legacy} != frozen {pin}")
    row = dict(game="1.2.5", domain="terrain", case="real-start-m111-o",
               mutant="terrain125-worldgen-mobs", optInKey="WORLDLINE_TERRAIN_ENTITIES=1",
               status="inconclusive", expected=run.digest(official_bytes),
               reference=str(folder / "official/observation"), legacyPin=pin, entityChunks=chunks)
    return run.classify(folder, row, proc.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=run.ROOT / ".worldline/sensitivity")
    args = parser.parse_args()
    out_parent = args.out if args.out.is_absolute() else (run.ROOT / args.out)
    out_parent.mkdir(parents=True, exist_ok=True)
    output = Path(tempfile.mkdtemp(prefix="optin-probes-", dir=out_parent))
    run.build(output)
    results = []
    for fn in (probe_observe_tiles, probe_observe_light, probe_terrain_entities):
        row = fn(output)
        results.append(row)
        print(json.dumps(row), flush=True)
    (output / "optin-probes.json").write_text(json.dumps({"probes": results}, indent=2) + "\n")
    print(f"PROBES_DIR={output}", flush=True)
    return int(any(r["status"] != "detected" for r in results))


if __name__ == "__main__":
    raise SystemExit(main())
