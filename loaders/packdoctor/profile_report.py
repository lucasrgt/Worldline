"""The optimization lab's results inside the Doctor report: the `profile` section of report.json (verdict,
per-metric table, mod attribution by phase, type attribution, GC, the frame journey, flame graphs), its CLI lines,
and its per-author scoping."""

from collections import Counter
import json
from pathlib import Path

import labtools
import lab_metrics
import report_data
import report_page

SIDES = (("A", "a"), ("B", "b"))


def merged(runs, side):
    """Average shares over the runs of one side, the summed folded stacks and the mean GC pressure."""
    mine = [r for r in runs if r["side"] == side and r["attribution"]]
    folded = Counter()
    for r in runs:
        if r["side"] == side:
            for line in (r["folded"] or "").splitlines():
                stack, _, count = line.rpartition(" ")
                folded[stack] += int(count)
    if not mine:
        return None, "".join(f"{k} {v}\n" for k, v in sorted(folded.items()))
    n = len(mine)
    mods, alloc, rate, types, gc, by_phase = Counter(), Counter(), Counter(), Counter(), Counter(), Counter()
    hooks = {}
    for r in mine:
        att = r["attribution"]
        for mod, row in att["mods"].items():
            mods[mod] += row["share"] / n
            hooks.setdefault(mod, Counter()).update(row["hooks"])
            for phase, share in row.get("phases", {}).items():
                by_phase[(mod, phase)] += share / n
        for mod, share in att["allocByMod"].items():
            alloc[mod] += share / n
        for mod, mbps in att.get("allocMBpsByMod", {}).items():
            rate[mod] += mbps / n
        for row in att["types"]:
            types[(row["kind"], row["class"], row["owner"])] += row["share"] / n
        gc.update({k: v / n for k, v in att["gc"].items()})
    return dict(mods=mods, alloc=alloc, rate=rate, hooks=hooks, types=types, gc=gc, phases=by_phase), \
        "".join(f"{k} {v}\n" for k, v in sorted(folded.items()))


def pooled_frames(runs, side):
    """One `journey-frames 1` text with every frame of SIDE's runs ('' when none ran the journey)."""
    head, rows = [], []
    for r in runs:
        if r["side"] == side and r.get("frames"):
            lines = r["frames"].splitlines()
            head = head or lines[:2]
            rows += [line for line in lines[2:] if line.startswith("f ")]
    return "\n".join(head + rows) + "\n" if head else ""


def journey_section(runs, phase_ticks=40):
    """{'a': analysis, 'b': analysis} of the frame journey over each build's runs, or None."""
    out = {}
    for side, key in SIDES:
        text = pooled_frames(runs, side)
        if text:
            out[key] = labtools.frames(text, phase_ticks)
            out[key]["render"] = text.splitlines()[1].split()[1:]
    return out or None


def label(frame, names):
    """A frame for people: its Feather name when known, else Class.method without the descriptor."""
    return names.get(frame) or frame.split(":", 1)[0]


def section(args, verdict, samples, runs, names=None):
    """The report's `profile` object."""
    names = names or {}
    classes = getattr(args, "class_names", None) or {}
    metrics = lab_metrics.table(samples)
    if getattr(args, "baseline_profile", None):
        lab_metrics.regression(metrics, args.baseline_profile["metrics"])
    v = verdict.__dict__
    profile = {
        "lab": {"name": getattr(args, "name", "") or "-", "base": args.base, "journey": args.journey,
                "a": str(args.a), "b": str(args.b), "rounds": args.rounds, "ticks": args.ticks},
        "verdict": {"behaviour": v["behaviour"], "cost": v["cost"], "tickChange": v["tick_change"],
                    "noise": v["noise"], "p99Change": v["p99_change"], "rssChangeMb": v["rss_change_mb"],
                    "bootChangeMs": v["boot_change_ms"], "activation": v["activation"], "notes": v["notes"],
                    "instrumentation": v["instrumentation"]},
        "metrics": metrics, "mods": [], "modPhases": [], "types": [], "gc": [], "flame": {},
        "journey": journey_section(runs),
    }
    for side, key in SIDES:
        att, folded = merged(runs, side)
        if folded:
            title = f"Build {side}: {Path(str(getattr(args, side.lower()))).name}"
            profile["flame"][key] = {"folded": folded, "svg": labtools.flame(folded, title)}
        if not att:
            continue
        for mod, share in att["mods"].most_common():
            top = [label for label, _ in att["hooks"][mod].most_common(3)]
            profile["mods"].append({"mod": mod, "side": key, "share": share,
                                    "allocShare": att["alloc"].get(mod, 0.0), "allocMBps": att["rate"].get(mod, 0.0),
                                    "hooks": [label(h, names) for h in top]})
        for (mod, phase), share in sorted(att["phases"].items(), key=lambda kv: (-kv[1], kv[0])):
            profile["modPhases"].append({"side": key, "mod": mod, "phase": phase, "share": share})
        for (kind, cls, owner), share in att["types"].most_common(25):
            profile["types"].append({"side": key, "kind": kind, "class": classes.get(cls, cls), "owner": owner,
                                     "share": share})
        profile["gc"].append({"side": key, "count": att["gc"]["count"], "pauseMs": att["gc"]["pauseMs"],
                              "maxPauseMs": att["gc"]["maxPauseMs"]})
    return profile


def build(args, verdict, samples, runs):
    """The Doctor report of build B (its static checkup when cmd_profile made one) with the profile section."""
    base = args.base_report() if hasattr(args, "base_report") else minimal(args)
    base.update({"profile": section(args, verdict, samples, runs, getattr(args, "frame_names", None))})
    health = [dict(r["health"], label=f"Build {r['side']}, frame probe") for r in runs if r.get("health")]
    first = {}
    for run in health:  # the first run of each build: every run draws the same frames
        first.setdefault(run["label"], run)
    if first:
        base["health"] = {"runs": list(first.values()), "proof": None}
    base["samples"] = [dict(s.__dict__, ticks_ms=None, tickMedianMs=s.tick_median(), tickP99Ms=s.tick_p99())
                       for s in samples]
    return base


def minimal(args):
    return {"format": report_data.FORMAT, "version": 1,
            "pack": {"name": getattr(args, "name", "") or Path(str(args.b)).name, "base": args.base or "-",
                     "era": "b1.7.3", "mods": 0},
            "scope": None, "categories": [], "mods": [], "checks": [], "findings": [], "suppressed": [],
            "fixed": [], "costs": [], "baseline": None}


def write(out, report):
    """profile.json (with every run), report.json and report.html (without the runs), flame SVGs and folded."""
    out.mkdir(parents=True, exist_ok=True)
    # profile.json is the lab's own file (every run's samples), not part of the report format
    raw = dict(format="worldline-profile", version=1, metrics=report["profile"]["metrics"],
               verdict=report["profile"]["verdict"], samples=report.pop("samples"))
    (out / "profile.json").write_text(json.dumps(raw, indent=1) + "\n")
    for key, entry in report["profile"]["flame"].items():
        (out / f"flame-{key}.folded").write_text(entry["folded"])
        (out / f"flame-{key}.svg").write_text(entry["svg"])
    return report_page.write(out, report)


def phase_lines(report):
    """CLI lines for the metrics whose change is robust or contextual, and every baseline mark."""
    out = []
    phases = [r for r in report["profile"]["metrics"] if r["metric"].startswith("phase.") and
              r["metric"].endswith(".meanMs")]
    if phases:
        top = max(phases, key=lambda r: abs(r["deltaMs"]))
        out.append(f"largest phase change: {top['metric'].split('.')[1]} {top['deltaMs']:+.3f} ms ({top['cost']})")
    for row in report["profile"]["metrics"]:
        mark = f"  baseline: {row['baseline']}" if "baseline" in row else ""
        if row["cost"] == "robust" or mark:
            out.append(f"{row['metric']}: {row['a']:.3f} -> {row['b']:.3f} ({row['change']:+.1%}, "
                       f"noise {row['noise']:.1%}) {row['cost']}{mark}")
    return out


def for_author(profile, keep):
    """The profile for an author whose mods are KEEP: other mods' rows go, and their frames in the flame graphs
    are relabelled `other-mod`, so nothing about another author's code stays in the data."""
    def visible(owner):
        return owner in keep or not owner or owner in ("minecraft", "jdk", "harness", "mixin") or \
            owner.startswith("loader:")

    out = dict(profile, mods=[m for m in profile["mods"] if m["mod"] in keep],
               modPhases=[r for r in profile.get("modPhases", []) if r["mod"] in keep],
               types=[t for t in profile["types"] if visible(t["owner"])], flame={})
    for key, entry in profile["flame"].items():
        lines = []
        for line in entry["folded"].splitlines():
            stack, _, count = line.rpartition(" ")
            frames = [f if visible(f.split(":", 1)[0]) else "other-mod:-" for f in stack.split(";")]
            lines.append(";".join(frames) + " " + count)
        folded = "\n".join(lines) + "\n"
        out["flame"][key] = {"folded": folded, "svg": labtools.flame(folded, f"Build {key.upper()}")}
    return out
