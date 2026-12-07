"""`journey render`: one run of the frame journey on headless Mesa llvmpipe through PackRenderTrial and
PackJourneyMain, and the `journey-frames 1` text of a run (frames tied to journey ticks by the phase clock's marks)
for worldline.profiling.JourneyFrames."""

import os
from pathlib import Path
import subprocess
import time

import client_render
from official_server import encoded_property
import phases
import runtime_trial

PHASE_TICKS = 40
JOURNEY_TICKS = 10 * PHASE_TICKS


def run(pack, base, directory, scene_text, poses_text, options=None, timeout=1800):
    """Run the journey for PACK (a pack_input pack) on client variant BASE in DIRECTORY; a runtime_trial.Trial
    whose trace is journey.trace. OPTIONS(directory) gives the lab's extra JVM options."""
    directory = Path(directory).resolve()
    directory.mkdir(parents=True, exist_ok=True)
    loaders = client_render._resolve_loader_overlays(base)
    if loaders is None:
        raise ValueError(f"the render journey needs a jar-mod client base; {base} launches through Knot")
    overlays = client_render._prepare_pack_tree(pack, set(), directory)
    every = list(reversed(overlays)) + loaders
    props = ["driver.main=PackJourneyMain", f"overlays.count={len(every)}"]
    props += [f"overlay.{i}={encoded_property(str(p))}" for i, p in enumerate(every)]
    (directory / "pack.properties").write_text("\n".join(props) + "\n", encoding="ascii")
    if options:
        (directory / "jvm.options").write_text("".join(o + "\n" for o in options(directory)))
    scene = directory / "lab-journey.scene"
    scene.write_text(scene_text)
    Path(f"{scene}.journey").write_text(poses_text)
    tools, runner_classes = client_render._driver()
    started, peak = time.monotonic(), 0.0
    with (directory / "driver.log").open("wb") as log:
        process = subprocess.Popen(
            ["java", "-Xmx1g", "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
             "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED",
             "-cp", os.pathsep.join(map(str, (tools, runner_classes))), "PackRenderTrial", str(directory),
             str(directory / "pack.properties"), str(scene)],
            cwd=client_render.ROOT, stdout=log, stderr=subprocess.STDOUT)
        while process.poll() is None:
            peak = max(peak, runtime_trial.peak_rss(process.pid))
            if time.monotonic() - started > timeout:
                process.kill()
            time.sleep(0.5)
    return runtime_trial.Trial(directory, directory / "journey.trace", directory / "render.log",
                               process.returncode, time.monotonic() - started, peak)


def timing(directory):
    """{tick: (tick_ns, frame_ns, finish_ns)} from a render run's journey.timing ({} without one)."""
    path = Path(directory) / "journey.timing"
    if not path.is_file():
        return {}
    lines = path.read_text().splitlines()
    if not lines or lines[0] != "journey-timing 1":
        raise ValueError(f"{path}: not a journey-timing 1 file")
    return {int(c[1]): tuple(int(v) for v in c[2:5]) for c in (l.split() for l in lines[1:]) if c[0] == "t"}


def frames_text(directory, first_tick, last_tick):
    """`journey-frames 1` text of one run: the phase clock's render phases per frame (ticks from its marks,
    aligned so the last record falls on LAST_TICK and shifted so FIRST_TICK is journey tick 0), plus the game
    tick and glFinish columns of a render run. Frames outside the journey keep negative or late ticks; the
    analysis ignores them."""
    clock = Path(directory) / "phases.txt"
    if not clock.is_file():
        raise RuntimeError(f"the phase clock wrote nothing: {clock}")
    parsed = phases.parse(clock.read_text(), skip=0)
    ticks = phases.tick_of_records(parsed, last_tick)
    if not ticks:
        raise RuntimeError(f"{clock} has no marks: frames cannot be tied to journey ticks")
    measured = timing(directory)
    names = list(parsed["phases"]) + (["game-tick", "gl-finish"] if measured else [])
    lines = ["journey-frames 1", "render " + " ".join(names)]
    for tick, record in zip(ticks, parsed["records"]):
        cells = list(record[3:])
        if measured:
            if tick - first_tick not in measured:
                continue
            tick_ns, frame_ns, finish_ns = measured[tick - first_tick]
            cells += [tick_ns, finish_ns]
            total = tick_ns + frame_ns + finish_ns
        else:
            total = sum(cells)
        lines.append(f"f {tick - first_tick} {total} " + " ".join(map(str, cells)))
    return "\n".join(lines) + "\n"
