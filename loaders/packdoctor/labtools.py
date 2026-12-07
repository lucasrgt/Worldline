"""The optimization lab's Java tools (worldline.profiling: CameraJourney, JourneyFrames, FlameGraph, LabCommand),
compiled once per source under local/pack-doctor/labtools and run as `LabCommand` processes."""

from hashlib import sha256
import json
from pathlib import Path
import subprocess
import tempfile

from facts import ROOT

SOURCE = ROOT / "platform/profiling/src/main/java/worldline/profiling"
NAMES = ("CameraJourney", "JourneyFrames", "FlameGraph", "LabCommand")
BUILD = ROOT / "local/pack-doctor/labtools"


def classes(root=BUILD):
    sources = [SOURCE / f"{name}.java" for name in NAMES]
    key = sha256(b"".join(p.read_bytes() for p in sources)).hexdigest()[:16]
    out = Path(root) / key
    if not (out / "worldline/profiling/LabCommand.class").is_file():
        out.mkdir(parents=True, exist_ok=True)
        subprocess.run(["javac", "-J-Xmx1g", "-nowarn", "--release", "8", "-d", str(out), *map(str, sources)],
                       check=True, capture_output=True)
    return out


def run(*args):
    """LabCommand ARGS; its standard output."""
    done = subprocess.run(["java", "-Xmx1g", "-cp", str(classes()), "worldline.profiling.LabCommand",
                           *map(str, args)], check=True, capture_output=True, text=True)
    return done.stdout


def journey_args(focus, **options):
    return [*focus, *(f"{k.replace('_', '-')}={v}" for k, v in sorted(options.items()))]


def poses(focus, **options):
    return run("journey", "poses", *journey_args(focus, **options))


def script(focus, first, **options):
    return run("journey", "script", *journey_args(focus, first=first, **options)).splitlines()


def occluder(focus, **options):
    return [int(v) for v in run("journey", "occluder", *journey_args(focus, **options)).split()]


def frames(text, phase_ticks):
    """The JourneyFrames analysis of `journey-frames 1` TEXT."""
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "frames.txt"
        path.write_text(text)
        return json.loads(run("frames", phase_ticks, path))


def flame(folded, title):
    """An SVG flame graph of FOLDED stacks."""
    with tempfile.TemporaryDirectory() as tmp:
        source, out = Path(tmp) / "in.folded", Path(tmp) / "out.svg"
        source.write_text(folded)
        run("flame", source, title, out)
        return out.read_text()
