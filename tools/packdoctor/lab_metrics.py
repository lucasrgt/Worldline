"""Per-metric verdicts of the optimization lab: each phase's time, the tick or frame total, allocation and GC
pressure, judged over the counterbalanced rounds exactly as the tick verdict is, plus the regression mode that
marks each metric better, worse or the same against an earlier profile."""

from statistics import median

FLOOR_MS = 0.01  # below this on both sides a phase is negligible: relative noise there means nothing
FLOOR_OTHER = 1e-9  # counts and sizes: only an exact zero on both sides is negligible


def floor_of(key):
    return FLOOR_MS if key.endswith("Ms") else FLOOR_OTHER


def relative(new, old):
    return (new - old) / old if old else 0.0


def values(samples, key):
    """{(side, round): [value]} of METRIC KEY over SAMPLES that measured it."""
    out = {}
    for s in samples:
        if key in s.metrics:
            out.setdefault((s.side, s.round), []).append(s.metrics[key])
    return out


def noise_of(groups):
    """The larger of the median spread between runs of one build in one round and the spread of one build's
    round medians across rounds (machine drift that a single round cannot see)."""
    spreads = [relative(max(v), min(v)) for v in groups.values() if len(v) > 1 and min(v) > 0]
    within = median(spreads) if spreads else 0.0
    between = []
    for side in ("A", "B"):
        rounds = [median(v) for (s, _), v in groups.items() if s == side]
        if len(rounds) > 1 and min(rounds) > 0:
            between.append(relative(max(rounds), min(rounds)))
    return max([within] + between)


def verdict(samples, key, floor=FLOOR_MS):
    """{'a', 'b', 'deltaMs', 'change', 'noise', 'cost'} of one metric (lower is better), or None."""
    groups = values(samples, key)
    rounds = sorted({r for side, r in groups if (("A", r) in groups and ("B", r) in groups)})
    if not rounds:
        return None
    a = median(v for (side, _), vs in groups.items() if side == "A" for v in vs)
    b = median(v for (side, _), vs in groups.items() if side == "B" for v in vs)
    changes = [relative(median(groups[("B", r)]), median(groups[("A", r)])) for r in rounds]
    change, noise = median(changes), noise_of(groups)
    same_way = all(c < 0 for c in changes) or all(c > 0 for c in changes)
    if max(abs(a), abs(b)) < floor:
        cost = "negligible"
    elif same_way and abs(change) > 2 * noise and len(rounds) > 1:
        cost = "robust"  # one round cannot show that the direction holds
    elif same_way:
        cost = "contextual"
    else:
        cost = "inconclusive"
    return {"a": a, "b": b, "deltaMs": b - a, "change": change, "noise": noise, "cost": cost}


def metric_keys(samples):
    keys = []
    for s in samples:
        keys += [k for k in s.metrics if k not in keys]
    return keys


def table(samples):
    """[{'metric', ...verdict}] for every metric any sample measured, in first-seen order."""
    rows = []
    for key in metric_keys(samples):
        row = verdict(samples, key, floor_of(key))
        if row:
            rows.append({"metric": key, **row})
    return rows


def regression(current, baseline, side="b"):
    """Mark each metric row of CURRENT better, worse or same against the same metric in BASELINE (profile.json
    tables), comparing build SIDE of both. The change must exceed twice the larger noise and the floor."""
    earlier = {row["metric"]: row for row in baseline}
    for row in current:
        old = earlier.get(row["metric"])
        if old is None:
            row["baseline"] = "new"
            continue
        new_value, old_value = row[side], old[side]
        change = relative(new_value, old_value)
        floor = floor_of(row["metric"])
        threshold = 2 * max(row["noise"], old["noise"])
        if abs(new_value - old_value) < floor or abs(change) <= threshold:
            mark = "same"
        else:
            mark = "better" if change < 0 else "worse"
        row.update({"baseline": mark, "baselineChange": change})
    return current


def sample_metrics(measured, clock=None):
    """The metrics of one run: tickMs from the inspector, and from the phase clock (when it ran) each
    phase's mean and p99 in ms per record, the record total, allocation and GC pressure."""
    out = {}
    if measured.get("tickMs"):
        out["tickMs"] = measured["tickMs"]
    if clock:
        for name, row in clock["phases"].items():
            out[f"phase.{name}.meanMs"] = row["meanMs"]
            out[f"phase.{name}.p99Ms"] = row["p99Ms"]
        out["total.meanMs"] = clock["total"]["meanMs"]
        out["total.p99Ms"] = clock["total"]["p99Ms"]
        out["allocKbPerRecord"] = clock["allocKbPerRecord"]
        out["gcPer1000"] = clock["gcPer1000"]
        out["gcMsPer1000"] = clock["gcMsPer1000"]
    return out
