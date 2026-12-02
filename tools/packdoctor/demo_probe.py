"""Minimize configuration changes with the first-party ModLoaderMP probe on an official saved world."""

from pathlib import Path
import json
import subprocess
import sys
import tempfile

from official_server import HERE, ROOT


def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: demo_probe.py WORLD_DIR")
    world = Path(sys.argv[1]).resolve(strict=True)
    (ROOT / "local/pack-doctor").mkdir(parents=True, exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="probe-inputs-", dir=ROOT / "local/pack-doctor"))
    variant = "modloadermp+probe"
    pin = (ROOT / "evidence/b1.7.3" / variant / "server-simulation/PIN").read_text()
    mod, digest = next(
        line.split("=", 1)[1].split("@")
        for line in pin.splitlines()
        if line.startswith("mod.1=")
    )
    (jar,) = (ROOT / "local/mods" / digest).iterdir()
    source = (
        ROOT / "evidence/b1.7.3" / variant / "server-simulation/probe-surfaces.script"
    ).read_text()
    lines = [
        line
        for line in source.splitlines()
        if not line.startswith(("@", "spawn ", "#"))
    ]
    lines = ["ticks 3" if line.startswith("ticks ") else line for line in lines]
    script = run / "set-probe.script"
    script.write_text(
        "\n".join(lines) + f"\n@ 1 set 4 103 4 {mod}:worldlineProbeBlock 0\n"
    )
    # The observer looks only at the result of that set at y=103.
    base = {
        "probeBlockId": "210",
        "probeItemId": "12010",
        "probeEntityId": "110",
        "probePacketType": "1",
        "probeOreYBase": "32",
    }
    for name, props in (
        ("old", base),
        (
            "new",
            dict(base, probeBlockId="211", probePacketType="3", probeOreYBase="33"),
        ),
    ):
        data = {
            "mods": [dict(id=mod, archive=str(jar), sha256=digest)],
            "config": {"mod_WorldlineProbe.cfg": {"properties": props}},
        }
        (run / (name + ".json")).write_text(json.dumps(data))
    subprocess.run(
        [
            sys.executable,
            HERE / "doctor.py",
            run / "old.json",
            run / "new.json",
            world,
            script,
            "--observer",
            sys.executable,
            HERE / "official_server.py",
            variant,
            r"b -?\d+ 103 -?\d+ (\d+) 0",
        ],
        check=True,
    )


if __name__ == "__main__":
    main()
