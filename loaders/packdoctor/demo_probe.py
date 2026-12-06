"""Minimize configuration changes with two first-party ModLoaderMP probes on an official saved world."""

from pathlib import Path
import json
import os
from zipfile import ZipFile, ZipInfo
import subprocess
import sys
import tempfile

from official_server import HERE, ROOT


def build_companion(run, pin, probe):
    loader_hash = next(
        row.rsplit("@", 1)[1] for row in pin.splitlines() if row.startswith("loader.1=")
    )
    (loader,) = (ROOT / "local/mods" / loader_hash).iterdir()
    classes = run / "companion-classes"
    classes.mkdir()
    classpath = os.pathsep.join(
        map(str, [probe, loader, ROOT / "local/artifacts/minecraft-b1.7.3-server.jar"])
    )
    subprocess.run(
        [
            "javac",
            "-J-Xmx1g",
            "--release",
            "8",
            "-cp",
            classpath,
            "-d",
            classes,
            HERE / "probe/mod_WorldlineDoctor.java",
        ],
        check=True,
    )
    archive = run / "worldline-probe-z-doctor.jar"
    with ZipFile(archive, "w") as jar:
        for path in sorted(classes.glob("*.class")):
            jar.writestr(ZipInfo(path.name), path.read_bytes())
    return archive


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
    companion = build_companion(run, pin, jar)
    companion_id = "worldline-doctor-probe"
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
        "\n".join(lines) + f"\n@ 1 set 4 102 4 {companion_id}:worldlineDoctorMarker 0\n"
    )
    # The second mod places the first mod's block above the marker.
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
            "mods": [
                dict(id=mod, archive=str(jar), sha256=digest),
                dict(id=companion_id, archive=str(companion), requires=[mod]),
            ],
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
