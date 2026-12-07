"""`doctor profile`: wire the optimization lab to the official server (server journey), the client lockstep
(client journey) or headless Mesa (render journey), with the phase clock and JFR when asked, the frame journey's
per-phase analysis, and the static checkup of build B for the report."""

import json
from pathlib import Path

import lab_metrics
import names
import phases
import profile_lab
import profiling
from pack_input import load_pack


def apply_lab(args):
    if args.lab:
        for key, value in profile_lab.load_lab(args.lab).items():
            setattr(args, key, value)
        args.phases = args.phases in (True, "on")
        args.flame = args.flame in (True, "on")
    if not (args.a and args.b):
        raise ValueError("profile needs builds A and B, or --lab FILE")
    if args.journey in ("client", "render"):
        args.phases = True  # frame times come from the phase clock
        if args.flame and args.journey == "client":  # ClientstepMain fails closed on threads it did not start
            raise ValueError("flame graphs need the server or render journey: the client lockstep refuses "
                             "JFR's threads")
    if (getattr(args, "scene", None) or getattr(args, "focus", None)) and args.journey != "render":
        raise ValueError("scene and focus belong to the render journey")
    if args.baseline:
        path = Path(args.baseline)
        path = path / "profile.json" if path.is_dir() else path
        data = json.loads(path.read_text())
        if data.get("format") != "worldline-profile" or data.get("version") != 1:
            raise ValueError(f"{path} is not a worldline-profile 1 file")
        args.baseline_profile = data


def options_for(args, side):
    def options(directory):
        out = []
        if args.phases:
            out.append(phases.agent_option(side, directory))
        if args.flame:
            out += profiling.jvm_options(directory)
        return out
    return options if (args.phases or args.flame) else None


def owner_rows(pack):
    return [(m.id, m.archive, m.loader) for m in pack.mods if Path(m.archive).is_file()]


def journey_bounds(args):
    """(first, last) tick of the frame journey in the run's own tick numbers: the lockstep script's ticks, or
    the render driver's journey steps."""
    import journey
    import journey_render
    if args.journey == "render":
        return 0, journey_render.JOURNEY_TICKS - 1
    return journey.SETUP_TICKS + 1, args.ticks


def journey_metrics(analysis):
    """Per-run metrics of the frame journey, judged like every other metric: each phase's p50 and p99, and
    each transition's worst frame."""
    out = {}
    for row in analysis["phases"]:
        out[f"journey.{row['name']}.p50Ms"] = row["p50Ms"]
        out[f"journey.{row['name']}.p99Ms"] = row["p99Ms"]
    for row in analysis["transitions"]:
        out[f"transition.{row['to']}.worstMs"] = row["worstMs"]
    return out


def extra_for(args, side, packs):
    """EXTRA_FN for profile_lab.run: phase-clock metrics, JFR attribution and folded stacks of one run, on a
    client or render journey its frames (`journey-frames 1`) and their per-phase metrics, and on a render journey
    the driver's per-frame render health."""
    tables = {k: profiling.owners(owner_rows(p)) for k, p in packs.items()}
    ids = {k: {m.id for m in p.mods} for k, p in packs.items()}
    frames, classes = names.table(side) if args.flame else ({}, {})
    args.frame_names, args.class_names = frames, classes

    def extra(trial, label):
        metrics, attribution, folded, ticks, frames = {}, None, "", None, ""
        clock = trial.directory / "phases.txt"
        if args.phases:
            if not clock.is_file():
                raise RuntimeError(f"the phase clock wrote nothing: {clock}")
            parsed = phases.parse(clock.read_text())
            summary = phases.summarize(parsed)
            ticks = [sum(r[3:]) / 1e6 for r in parsed["records"]]
            if summary["unmatched"]:
                print(f"note: phase rules matched no method for {', '.join(summary['unmatched'])}")
            metrics = lab_metrics.sample_metrics({}, summary)
        if args.journey in ("client", "render"):
            import journey_render
            import labtools
            first, last = journey_bounds(args)
            frames = journey_render.frames_text(trial.directory, first, last)
            metrics.update(journey_metrics(labtools.frames(frames, journey_render.PHASE_TICKS)))
            ticks = [float(l.split()[2]) / 1e6 for l in frames.splitlines() if l.startswith("f ")
                     and 0 <= int(l.split()[1]) < journey_render.JOURNEY_TICKS] or ticks
        health = None
        if args.journey == "render" and (trial.directory / "journey.health").is_file():
            import health_verdict
            import render_health
            health = health_verdict.judge(render_health.parse((trial.directory / "journey.health").read_text()),
                                          tables[label])
        if args.flame:
            parsed = profiling.parse(profiling.digest(trial.directory))
            attribution = profiling.attribute(parsed, tables[label], side, ids[label])
            folded = profiling.folded(parsed, tables[label], side, ids[label], frames)
        return {"metrics": metrics, "attribution": attribution, "folded": folded, "ticks": ticks,
                "frames": frames, "health": health}
    return extra


def client_measure(trial):
    """A client or render run's frame times (ms, warm-up dropped) from the phase clock; extra_for replaces them
    with the journey's frames."""
    clock = trial.directory / "phases.txt"
    frames = [sum(r[3:]) / 1e6 for r in phases.parse(clock.read_text())["records"]] if clock.is_file() else []
    return {"ok": trial.returncode == 0 and trial.trace.is_file(), "ticks": frames, "tickMs": 0.0, "bootMs": 0}


def run(args, out_dir, base_report):
    import client_trial
    import journey
    import journey_render
    import probes
    import runtime_checks
    import runtime_trial
    import scripts
    apply_lab(args)
    a, b = load_pack(args.a, args.base), load_pack(args.b, args.base)
    if not a.base:
        raise ValueError("profile needs --base VARIANT (the loader both builds run on)")
    args.out = str(out_dir(args, "profile", getattr(args, "name", "") or Path(args.a).stem, Path(args.b).stem))
    args.base_report = lambda: base_report(load_pack(args.b, args.base))  # B as given, without the inspector
    side = args.journey
    if side == "server":
        script = Path(args.script).read_text() if args.script else \
            scripts.Inputs().script(scripts.header(a.base, args.ticks))
        if "modloadermp" in a.base:  # the inspector's tick lines time every tick
            inspector = probes.inspector(a.base, Path(args.out) / "inspector")
            a.mods.append(inspector)
            b.mods.append(inspector)
    elif side == "client":
        script = Path(args.script).read_text() if args.script else journey.script(a.base)
    else:
        focus = tuple(float(v) for v in args.focus.split()) if getattr(args, "focus", None) else \
            journey.RENDER_FOCUS
        scene_text = Path(args.scene).read_text() if getattr(args, "scene", None) else journey.scene(focus)
        script = f"ticks {journey_render.JOURNEY_TICKS}\n"
        poses_text = journey.render_poses(focus)
    args.ticks = next((int(line.split()[1]) for line in script.splitlines() if line.startswith("ticks ")),
                      args.ticks)
    options = options_for(args, side)
    roots = "server" if side == "server" else "client"  # the render journey runs the client's frame roots
    extra = extra_for(args, roots, {"A": a, "B": b}) if (args.phases or args.flame) else None

    def trial(pack, label, with_options=True):
        ids = [m.id for m in pack.mods]
        directory = Path(args.out) / label
        if side == "render":
            return journey_render.run(pack, pack.base, directory, scene_text, poses_text,
                                      options=options if with_options else None)
        runner = runtime_trial.run if side == "server" else client_trial.run
        return runner(pack.base, runtime_trial.as_pack(pack, ids), directory, script,
                      options=options if with_options else None)

    def plain(pack, label):
        return trial(pack, label, False)

    measure = runtime_checks.measure if side == "server" else client_measure
    return profile_lab.run(a, b, args, trial, measure, extra, plain if options else None)
