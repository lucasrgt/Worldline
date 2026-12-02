"""Reconcile a normalizer clock rejection with both pre-normalization captures."""
import csv
from hashlib import sha256
import re


def stream(path):
    with path.open() as source:
        records = csv.reader(source, delimiter="\t")
        if next(records, None) != ["client", "sequence", "tick", "packet", "value"]:
            raise ValueError("invalid clock capture")
        rows = {}
        state = {}
        violation = None
        for line, (peer, sequence, tick, packet, value) in enumerate(records, 2):
            sequence, tick, packet, value = map(int, (sequence, tick, packet, value))
            prev_sequence, last_time = state.get(peer, (-1, -1))
            if sequence <= prev_sequence or packet not in (4, 9) or tick < 0:
                raise ValueError("invalid clock stream")
            if packet == 9:
                last_time = -1
            else:
                rows[peer, sequence, tick] = line, value
                if violation is None and (value < 0 or value < last_time):
                    violation = peer, sequence, tick, value
                last_time = value
            state[peer] = sequence, last_time
        return rows, violation


def find(folder):
    log = (folder / "runner.log").read_text(errors="replace")
    failures = re.findall(r'^Exception in thread "main" java.lang.IllegalStateException: invalid UpdateTime sequence: (-?\d+)\n'
                          r'\s+at WireNormalizer\.checkTime\(WireNormalizer\.java:\d+\)', log, re.M)
    if len(failures) != 1:
        return None
    paths = [folder / arm / "clock.tsv" for arm in ("control", "candidate")]
    try:
        baseline, reference_failure = stream(paths[0])
        changed, violation = stream(paths[1])
    except (ValueError, OSError):
        return None
    if reference_failure or not violation or violation[3] != int(failures[0]):
        return None
    peer, stop, _, _ = violation
    for key, (line, candidate) in changed.items():
        name, sequence, tick = key
        if name != peer or sequence > stop:
            continue
        if key not in baseline:
            return None
        _, expected = baseline[key]
        if expected != candidate:
            first = dict(source="candidate/clock.tsv", line=line, tick=tick,
                         control=f"{name} S2C #{sequence} UpdateTime={expected}",
                         candidate=f"{name} S2C #{sequence} UpdateTime={candidate}")
            return first, dict(kind="wire-time-regression", rejected_sequence=stop,
                               control_sha256=sha256(paths[0].read_bytes()).hexdigest(),
                               candidate_sha256=sha256(paths[1].read_bytes()).hexdigest())
    return None
