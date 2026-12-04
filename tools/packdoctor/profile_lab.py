"""Optimization lab: compare two builds of a mod or pack (A and B) on the official server with the same script.

Each round runs A, B, B, A (counterbalanced, so warm-up and machine drift fall on both sides). Every run gives
its trace hash and per-tick times. The verdict has two parts:
- behaviour: identical when every run of A and B produced the same trace, changed otherwise (with the first
  differing trace line), unstable when two runs of the same build disagree;
- cost: robust when every round moves the same way and the median change is larger than twice the noise,
  contextual when the direction holds but the change is within the noise, inconclusive otherwise.
An optional activation pattern must appear in every B run's log, so a fast path that never ran cannot count."""

from dataclasses import dataclass, field
from hashlib import sha256
import json
from pathlib import Path
import re
from statistics import median

ORDER = ("A", "B", "B", "A")


@dataclass
class Sample:
    side: str
    round: int
    trace_hash: str
    ticks_ms: list
    rss_mb: float
    boot_ms: int
    activated: bool = True
    ok: bool = True

    def tick_median(self):
        return median(self.ticks_ms) if self.ticks_ms else 0.0

    def tick_p99(self):
        if not self.ticks_ms:
            return 0.0
        ordered = sorted(self.ticks_ms)
        return ordered[min(len(ordered) - 1, int(0.99 * len(ordered)))]


@dataclass
class Verdict:
    behaviour: str
    cost: str
    tick_change: float
    noise: float
    p99_change: float
    rss_change_mb: float
    boot_change_ms: float
    activation: str
    notes: list = field(default_factory=list)


LAB_KEYS = {"name", "base", "a", "b", "rounds", "ticks", "script", "activation"}


def load_lab(path):
    """A declarative lab file: a `worldline-lab 1` header, then `key value` lines (# comments). Paths are
    relative to the file. Unknown keys fail closed."""
    path = Path(path).resolve()
    lines = [l.strip() for l in path.read_text().splitlines() if l.strip() and not l.strip().startswith("#")]
    if not lines or lines[0] != "worldline-lab 1":
        raise ValueError(f"{path}: the first line must be 'worldline-lab 1'")
    lab = {}
    for line in lines[1:]:
        key, _, value = line.partition(" ")
        if key not in LAB_KEYS or not value.strip():
            raise ValueError(f"{path}: unknown or empty key: {line}")
        if key in lab:
            raise ValueError(f"{path}: duplicate key: {key}")
        lab[key] = value.strip()
    for key in ("a", "b", "base"):
        if key not in lab:
            raise ValueError(f"{path}: missing key: {key}")
    for key in ("a", "b", "script"):
        if key in lab:
            lab[key] = str((path.parent / lab[key]).resolve())
    for key in ("rounds", "ticks"):
        if key in lab:
            lab[key] = int(lab[key])
    return lab


def relative(new, old):
    return (new - old) / old if old else 0.0


def judge(samples, first_difference=None, activation_wanted=False):
    """The verdict for SAMPLES (both sides, every round)."""
    a = [s for s in samples if s.side == "A"]
    b = [s for s in samples if s.side == "B"]
    notes = []
    if not a or not b or not all(s.ok for s in samples):
        return Verdict("failed", "inconclusive", 0.0, 0.0, 0.0, 0.0, 0.0, "n/a",
                       ["a run failed; see its directory"])
    hashes_a, hashes_b = {s.trace_hash for s in a}, {s.trace_hash for s in b}
    if len(hashes_a) > 1 or len(hashes_b) > 1:
        behaviour = "unstable"
        notes.append("runs of the same build disagree: the scenario is not deterministic")
    elif hashes_a == hashes_b:
        behaviour = "identical"
    else:
        behaviour = "changed"
        notes.append("first trace difference: " + (first_difference or "unknown"))
    activation = "n/a"
    if activation_wanted:
        activation = "active" if all(s.activated for s in b) else "inactive"
        if activation == "inactive":
            notes.append("the activation pattern was missing from a B run: the optimized path did not run")
    rounds = sorted({s.round for s in samples})
    changes = []
    for r in rounds:
        ra = median(s.tick_median() for s in a if s.round == r)
        rb = median(s.tick_median() for s in b if s.round == r)
        changes.append(relative(rb, ra))
    spreads = [relative(max(x), min(x)) for x in
               ([s.tick_median() for s in a if s.round == r] for r in rounds) if len(x) > 1 and min(x)]
    spreads += [relative(max(x), min(x)) for x in
                ([s.tick_median() for s in b if s.round == r] for r in rounds) if len(x) > 1 and min(x)]
    noise = median(spreads) if spreads else 0.0
    change = median(changes)
    same_way = all(c < 0 for c in changes) or all(c > 0 for c in changes)
    if activation == "inactive" or behaviour in ("unstable", "failed"):
        cost = "inconclusive"
    elif same_way and abs(change) > 2 * noise:
        cost = "robust"
    elif same_way:
        cost = "contextual"
    else:
        cost = "inconclusive"
    if behaviour == "changed" and cost == "robust":
        notes.append("the cost moved, but so did behaviour: this is a change, not an optimization")
    p99 = relative(median(s.tick_p99() for s in b), median(s.tick_p99() for s in a))
    rss = median(s.rss_mb for s in b) - median(s.rss_mb for s in a)
    boot = median(s.boot_ms for s in b) - median(s.boot_ms for s in a)
    return Verdict(behaviour, cost, change, noise, p99, rss, boot, activation, notes)


def first_difference(trace_a, trace_b):
    """The first line where two traces differ, as 'line N: A | B'."""
    with Path(trace_a).open(errors="replace") as fa, Path(trace_b).open(errors="replace") as fb:
        for number, (la, lb) in enumerate(zip(fa, fb), 1):
            if la != lb:
                return f"line {number}: {la.strip()[:120]} | {lb.strip()[:120]}"
    return "one trace is a prefix of the other"


def trace_hash(path):
    path = Path(path)
    return sha256(path.read_bytes()).hexdigest() if path.is_file() else ""


def sample_of(side, round_, trial, measured, pattern):
    activated = bool(re.search(pattern, trial.log_text())) if pattern else True
    ticks = [t for t in measured.get("ticks", [])] or ([measured["tickMs"]] if measured.get("tickMs") else [])
    return Sample(side, round_, trace_hash(trial.trace), ticks, trial.rss_mb, measured.get("bootMs", 0),
                  activated, bool(measured.get("ok")) and trial.returncode == 0)


def run(pack_a, pack_b, args, trial_fn, measure_fn):
    """Run the rounds with TRIAL_FN(pack, label) -> Trial and MEASURE_FN(trial) -> dict; write the report."""
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    samples, trials = [], {}
    for round_ in range(1, args.rounds + 1):
        for index, side in enumerate(ORDER):
            trial = trial_fn(pack_a if side == "A" else pack_b, f"r{round_}-{index}-{side}")
            trials.setdefault(side, trial)
            samples.append(sample_of(side, round_, trial, measure_fn(trial), args.activation))
    difference = None
    if {s.trace_hash for s in samples if s.side == "A"} != {s.trace_hash for s in samples if s.side == "B"}:
        difference = first_difference(trials["A"].trace, trials["B"].trace)
    verdict = judge(samples, difference, bool(args.activation))
    report = {"verdict": verdict.__dict__,
              "samples": [{**s.__dict__, "ticks_ms": None, "tickMedianMs": s.tick_median(),
                           "tickP99Ms": s.tick_p99()} for s in samples]}
    (out / "profile.json").write_text(json.dumps(report, indent=1) + "\n")
    print(summary(verdict))
    return 0 if verdict.behaviour != "failed" else 1


def summary(v):
    lines = [f"behaviour: {v.behaviour}", f"cost: {v.cost}  tick {v.tick_change:+.1%} (noise {v.noise:.1%}), "
             f"p99 {v.p99_change:+.1%}, RSS {v.rss_change_mb:+.0f} MB, boot {v.boot_change_ms:+.0f} ms",
             f"activation: {v.activation}"]
    return "\n".join(lines + [f"note: {n}" for n in v.notes])
