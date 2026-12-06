"""Optimization lab: compare two builds of a mod or pack (A and B) on the official server with the same script.

Each round runs A, B, B, A (counterbalanced, so warm-up and machine drift fall on both sides). Every run gives
its trace hash and per-tick times. The verdict has two parts:
- behaviour: identical when every run of A and B produced the same trace, changed otherwise (with the first
  differing trace line), unstable when two runs of the same build disagree;
- cost: robust when every round moves the same way and the median change is larger than twice the noise,
  contextual when the direction holds but the change is within the noise, inconclusive otherwise.
An optional activation pattern must appear in every B run's log, so a fast path that never ran cannot count.
With the phase clock or JFR on, every run also gives per-phase, allocation and GC metrics, judged the same way
(lab_metrics), and a mod and type attribution with a flame graph (profiling, flame)."""

from dataclasses import dataclass, field
from hashlib import sha256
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
    metrics: dict = field(default_factory=dict)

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
    instrumentation: str = "n/a"


LAB_KEYS = {"name", "base", "a", "b", "rounds", "ticks", "script", "activation", "journey", "phases", "flame",
            "scene", "focus"}
LAB_CHOICES = {"journey": ("server", "client", "render"), "phases": ("on", "off"), "flame": ("on", "off")}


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
    for key, choices in LAB_CHOICES.items():
        if key in lab and lab[key] not in choices:
            raise ValueError(f"{path}: {key} must be one of {', '.join(choices)}: {lab[key]}")
    if "focus" in lab and len(lab["focus"].split()) != 3:
        raise ValueError(f"{path}: focus takes X Y Z: {lab['focus']}")
    for key in ("a", "b", "script", "scene"):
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


# Trace lines that name the build rather than describe what it did: the run script's hash (the script lists the
# archives) and the archive lines. Two builds of a mod always differ there, so behaviour is compared without them.
BUILD_LINES = ("script ", "mod ")


def behaviour_lines(path):
    with Path(path).open(errors="replace") as source:
        for number, line in enumerate(source, 1):
            if not line.startswith(BUILD_LINES):
                yield number, line


def first_difference(trace_a, trace_b):
    """The first behaviour line where two traces differ, as 'line N: A | B'."""
    for (number, la), (_, lb) in zip(behaviour_lines(trace_a), behaviour_lines(trace_b)):
        if la != lb:
            return f"line {number}: {la.strip()[:120]} | {lb.strip()[:120]}"
    return "one trace is a prefix of the other"


def trace_hash(path):
    """SHA-256 of a trace's behaviour lines (BUILD_LINES left out), or '' when the run wrote none."""
    path = Path(path)
    if not path.is_file():
        return ""
    digest = sha256()
    for _, line in behaviour_lines(path):
        digest.update(line.encode())
    return digest.hexdigest()


def sample_of(side, round_, trial, measured, pattern):
    activated = bool(re.search(pattern, trial.log_text())) if pattern else True
    ticks = [t for t in measured.get("ticks", [])] or ([measured["tickMs"]] if measured.get("tickMs") else [])
    return Sample(side, round_, trace_hash(trial.trace), ticks, trial.rss_mb, measured.get("bootMs", 0),
                  activated, bool(measured.get("ok")) and trial.returncode == 0)


def neutrality(verdict, samples, plain):
    """Compare one run of A without the phase clock and JFR (PLAIN, a Trial) with the instrumented A runs."""
    hashes = {s.trace_hash for s in samples if s.side == "A"}
    verdict.instrumentation = "neutral" if hashes == {trace_hash(plain.trace)} else "changed"
    if verdict.instrumentation == "changed":
        verdict.notes.append("the uninstrumented run of A wrote a different trace: the measurement is not neutral")


def run(pack_a, pack_b, args, trial_fn, measure_fn, extra_fn=None, plain_fn=None):
    """Run the rounds with TRIAL_FN(pack, label) -> Trial, MEASURE_FN(trial) -> dict and, with the phase clock
    or JFR on, EXTRA_FN(trial, side) -> {metrics, attribution, folded, ticks, frames} and one PLAIN_FN(pack, label)
    run of A without them; write profile.json and the page."""
    import profile_report
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    samples, trials, runs = [], {}, []
    for round_ in range(1, args.rounds + 1):
        for index, side in enumerate(ORDER):
            trial = trial_fn(pack_a if side == "A" else pack_b, f"r{round_}-{index}-{side}")
            trials.setdefault(side, trial)
            sample = sample_of(side, round_, trial, measure_fn(trial), args.activation)
            if extra_fn:
                extra = extra_fn(trial, side)
                sample.metrics.update(extra["metrics"])
                if extra["ticks"]:  # the phase clock's roots, or the journey's frames: no harness time between
                    sample.ticks_ms = extra["ticks"]
                runs.append({"side": side, "attribution": extra["attribution"], "folded": extra["folded"],
                             "frames": extra.get("frames", ""), "health": extra.get("health")})
            samples.append(sample)
    difference = None
    if {s.trace_hash for s in samples if s.side == "A"} != {s.trace_hash for s in samples if s.side == "B"}:
        difference = first_difference(trials["A"].trace, trials["B"].trace)
    verdict = judge(samples, difference, bool(args.activation))
    if plain_fn:
        neutrality(verdict, samples, plain_fn(pack_a, "plain-A"))
    report = profile_report.build(args, verdict, samples, runs)
    page = profile_report.write(out, report)
    print(summary(verdict))
    for line in profile_report.phase_lines(report):
        print(line)
    print(page)
    return 0 if verdict.behaviour != "failed" else 1


def summary(v):
    lines = [f"behaviour: {v.behaviour}", f"cost: {v.cost}  tick {v.tick_change:+.1%} (noise {v.noise:.1%}), "
             f"p99 {v.p99_change:+.1%}, RSS {v.rss_change_mb:+.0f} MB, boot {v.boot_change_ms:+.0f} ms",
             f"activation: {v.activation}", f"instrumentation: {v.instrumentation}"]
    return "\n".join(lines + [f"note: {n}" for n in v.notes])
