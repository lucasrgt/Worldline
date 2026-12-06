"""Identify a save oracle rejecting a candidate before a final digest exists."""
from hashlib import sha256
import re


def observation(source, line, control, candidate):
    return {"line": line, "tick": None, "source": source, "control": control, "candidate": candidate}


def case_assertion(folder, runner_lines):
    for name in ("seed.log", "observation.log"):
        source = "candidate/" + name
        log = folder / source
        message = f"saves oracle failed: save twin failed (exit 1, log {log.resolve()}):"
        if message not in runner_lines or not log.is_file():
            continue
        raw = log.read_bytes()
        lines = raw.decode(errors="replace").splitlines()
        crashes = [i for i, text in enumerate(lines) if text.startswith('Exception in thread "main" ')]
        if not crashes:
            continue
        for index in range(crashes[-1] + 1, len(lines) - 2):
            line = lines[index]
            failure = re.fullmatch(r"Caused by: java\.lang\.IllegalStateException: (.+)", line)
            if not failure or not re.fullmatch(
                r"\s+at Saves(?:B173|125)Cases\.require\(Saves(?:B173|125)Cases\.java:\d+\)", lines[index + 1]
            ):
                continue
            caller = re.fullmatch(r"\s+at (Saves(?:B173|125)\w*Cases\.\w+)\(\w+\.java:\d+\)", lines[index + 2])
            if caller and any(s.startswith("\tat SavesCases.execute(") for s in lines[index + 3:]):
                check = caller.group(1)
                first = observation(source, index + 1, f"{check} completed in the pinned control",
                                    f"{check}: {failure.group(1)}")
                return first, {"kind": "case-assertion", "log_sha256": sha256(raw).hexdigest()}
    return None


def valid_sector(start, count, size):
    return count > 0 and start >= 2 and (start + count) * 4096 <= size


def region_rejection(folder, runner_lines):
    if not runner_lines:
        return None
    match = re.fullmatch(r"saves oracle failed: invalid chunk sector (\d+)\+(\d+)", runner_lines[-1])
    if not match:
        return None
    start, count = map(int, match.groups())
    identified = None
    world = folder / "candidate/run/world"
    regions = sorted(list(world.rglob("*.mcr")) + list(world.rglob("*.mca")))
    for path in regions:
        candidate_bytes = path.stat().st_size
        if valid_sector(start, count, candidate_bytes):
            continue
        relative = path.relative_to(world)
        control_path = folder / "control/run/world" / relative
        if not control_path.is_file():
            continue
        with path.open("rb") as stream, control_path.open("rb") as ref:
            candidate, control = stream.read(4096), ref.read(4096)
        if len(candidate) != 4096 or len(control) != 4096:
            continue
        for index in range(0, 4096, 4):
            word = int.from_bytes(candidate[index:index + 4], "big")
            other = int.from_bytes(control[index:index + 4], "big")
            if not word or word == other or (word >> 8, word & 255) != (start, count):
                continue
            if other and not valid_sector(other >> 8, other & 255, control_path.stat().st_size):
                continue
            slot = index // 4
            first = observation("runner.log", len(runner_lines),
                                f"{relative} slot {slot} offset={other >> 8} sectors={other & 255}",
                                f"{relative} slot {slot} invalid offset={start} sectors={count}")
            if identified is not None:
                return None  # The inspector message alone cannot identify which of two headers failed first.
            evidence = {"kind": "invalid-region-sector", "file": str(relative), "slot": slot,
                        "file_bytes": candidate_bytes, "candidate_header_sha256": sha256(candidate).hexdigest(),
                        "control_header_sha256": sha256(control).hexdigest()}
            identified = first, evidence
    return identified


def find(folder):
    lines = (folder / "runner.log").read_text(errors="replace").splitlines()
    return case_assertion(folder, lines) or region_rejection(folder, lines)
