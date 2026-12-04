"""Authenticate first-party oracle rejections across saves, wire, protocol, and census."""
from hashlib import sha256
import re


def obs(source, line, control, candidate):
    return {"line": line, "tick": None, "source": source, "control": control, "candidate": candidate}


def protocol_b173(folder, smoke_id):
    log = (folder / "runner.log").read_text(errors="replace")
    lines = log.splitlines()
    pattern = re.compile(rf"^WORLDLINE_EXTERNAL_CONFORMANCE={re.escape(smoke_id)}\tFAIL\t(.+)$")
    for idx, line in enumerate(lines, 1):
        m = pattern.match(line)
        if m:
            first = obs("runner.log", idx, f"{smoke_id} PASS (frozen signature)",
                        f"{smoke_id} FAIL: {m.group(1)}")
            return first, {"kind": "protocol-b173-rejection", "smoke": smoke_id,
                           "log_sha256": sha256(log.encode("utf-8")).hexdigest()}
    return None


def protocol_125(folder, scenario_id):
    log = (folder / "runner.log").read_text(errors="replace")
    lines = log.splitlines()
    for idx, line in enumerate(lines, 1):
        m = re.match(r"^protocol29 runner failed: (.+)$", line)
        if m:
            first = obs("runner.log", idx, f"{scenario_id} matched frozen trace",
                        f"{scenario_id} rejected: {m.group(1)}")
            return first, {"kind": "protocol-125-rejection", "scenario": scenario_id,
                           "log_sha256": sha256(log.encode("utf-8")).hexdigest()}
    return None


def census(folder):
    log = (folder / "runner.log").read_text(errors="replace")
    lines = log.splitlines()
    for idx, line in enumerate(lines, 1):
        if "CensusConfig.require" in line or "fuel burn mismatch" in line or "census sensitivity failed" in line:
            first = obs("runner.log", idx, "census matched frozen 14 TSVs", line.strip())
            return first, {"kind": "census-assertion",
                           "log_sha256": sha256(log.encode("utf-8")).hexdigest()}
    return None


def clientstep(folder):
    log_path = folder / "candidate/observation.log"
    if not log_path.is_file():
        return None
    raw = log_path.read_text(errors="replace")
    lines = raw.splitlines()
    for idx, line in enumerate(lines, 1):
        if "ClientstepScript.require" in line and idx > 1:
            prev = lines[idx - 2].strip()
            first = obs("candidate/observation.log", idx - 1,
                        "clientstep script completed matching pin", prev)
            return first, {"kind": "clientstep-script-assertion",
                           "log_sha256": sha256(raw.encode("utf-8")).hexdigest()}
    return None


def wire_error(folder):
    log = (folder / "runner.log").read_text(errors="replace")
    lines = log.splitlines()
    for idx, line in enumerate(lines, 1):
        if any(tok in line for tok in ("WireNormalizer.", "OfficialClientOps.failTimeout",
                                       "wire errors:", "IllegalStateException:", "EOFException")):
            first = obs("runner.log", idx, "wire session completed matching pin", line.strip())
            return first, {"kind": "wire-rejection",
                           "log_sha256": sha256(log.encode("utf-8")).hexdigest()}
    return None
