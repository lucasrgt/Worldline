"""`doctor profile`: wire the optimization lab to the official server (server journey) or the client lockstep
(client journey), with the phase clock and JFR when asked, and the static checkup of build B for the report."""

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
    if args.journey == "client":
        args.phases = True  # frame times come from the phase clock
        if args.flame:  # ClientstepMain fails closed on any thread the game did not start, JFR's included
            raise ValueError("flame graphs need the server journey: the client lockstep refuses JFR's threads")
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


def extra_for(args, side, packs):
    """EXTRA_FN for profile_lab.run: phase-clock metrics, JFR attribution and folded stacks of one run."""
    tables = {k: profiling.owners(owner_rows(p)) for k, p in packs.items()}
    ids = {k: {m.id for m in p.mods} for k, p in packs.items()}
    frames, classes = names.table(side) if args.flame else ({}, {})
    args.frame_names, args.class_names = frames, classes

    def extra(trial, label):
        metrics, attribution, folded, ticks = {}, None, "", None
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
        if args.flame:
            parsed = profiling.parse(profiling.digest(trial.directory))
            attribution = profiling.attribute(parsed, tables[label], side, ids[label])
            folded = profiling.folded(parsed, tables[label], side, ids[label], frames)
        return metrics, attribution, folded, ticks
    return extra


def client_measure(trial):
    """A client run's frame times (ms, warm-up dropped) from the phase clock; the journey always runs it."""
    clock = trial.directory / "phases.txt"
    frames = [sum(r[3:]) / 1e6 for r in phases.parse(clock.read_text())["records"]] if clock.is_file() else []
    return {"ok": trial.returncode == 0 and trial.trace.is_file(), "ticks": frames, "tickMs": 0.0, "bootMs": 0}


def run(args, out_dir, base_report):
    import client_trial
    import journey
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
    else:
        script = Path(args.script).read_text() if args.script else journey.script(a.base)
    args.ticks = next((int(line.split()[1]) for line in script.splitlines() if line.startswith("ticks ")),
                      args.ticks)
    options = options_for(args, side)
    extra = extra_for(args, side, {"A": a, "B": b}) if (args.phases or args.flame) else None

    def trial(pack, label, with_options=True):
        ids = [m.id for m in pack.mods]
        directory = Path(args.out) / label
        runner = runtime_trial.run if side == "server" else client_trial.run
        return runner(pack.base, runtime_trial.as_pack(pack, ids), directory, script,
                      options=options if with_options else None)

    def plain(pack, label):
        return trial(pack, label, False)

    measure = runtime_checks.measure if side == "server" else client_measure
    return profile_lab.run(a, b, args, trial, measure, extra, plain if options else None)
