"""Readers for Worldline verify reports, receipts, contracts and per-mod JaCoCo XML."""
import json
import re
from pathlib import Path
import xml.etree.ElementTree as ET


def properties(path):
    out = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.lstrip().startswith(("#", "!")) or not line.strip():
            continue
        name, separator, value = line.partition("=")
        if not separator or name.strip() in out:
            raise ValueError(f"invalid or duplicate property in {path}: {name}")
        out[name.strip()] = value.strip()
    return out


def check(group, case, status, source, detail="", **more):
    if status not in ("passed", "failed", "skipped"):
        raise ValueError(f"unsupported status: {status}")
    game, variant, domain = group
    return dict(game=game, variant=variant, domain=domain, case=case, status=status,
                source=source, detail=detail, **more)


def verify(path):
    data = json.loads(Path(path).read_text())
    if data["schema"] != 2 or data["status"] not in ("passed", "failed"):
        raise ValueError("unsupported repository verify report")
    group = ("repository", data["profile"], "verification")
    checks = [check(group, stage["name"], stage["status"], "gate", elapsedMs=stage["elapsed_ms"])
              for stage in data["stages"]]
    if data["status"] == "failed" and not any(row["status"] == "failed" for row in checks):
        checks.append(check(group, "verification", "failed", "gate", data.get("error") or "Failed"))
    return checks


def receipt(path):
    data = properties(path)
    group = [data[key] for key in ("game", "variant", "domain")]
    if data["schema"] == "1":
        passed, failed, replayed = [int(data[key]) for key in ("passed", "failed", "replayed")]
        if min(passed, failed, replayed) < 0 or passed + failed != replayed:
            raise ValueError("inconsistent protocol receipt totals")
        return [check(group, "protocol replay", "failed" if failed else "passed", "protocol receipt",
                      f"{passed}/{replayed} replayed rows passed", commit=data["commit"])]
    if data["schema"] != "2" or data["mode"] not in ("full", "seal"):
        raise ValueError("unsupported evidence receipt")
    hashes = {key[5:]: value for key, value in data.items() if key.startswith("case.")}
    if len(hashes) != int(data["cases"]) or any(not re.fullmatch("[0-9a-f]{64}", value)
                                               for value in [data["evidence.sha256"], *hashes.values()]):
        raise ValueError("invalid receipt case count or digest")
    proof = dict(commit=data["commit"], evidenceSha256=data["evidence.sha256"], mode=data["mode"])
    if data["mode"] == "seal":
        return [check(group, data["command"], "skipped", "seal receipt", data["result"], **proof)]
    result = data["result"].strip()
    ratios = re.findall(r"(\d+)/(\d+)", result)
    state = "skipped"
    if re.search(r"\b(?:fail(?:ed|ure)?|mismatch|diverged)\b", result, re.I) or any(a != b for a, b in ratios):
        state = "failed"
    elif result == "passed" or (result.endswith(" MATCH") and ratios):
        state = "passed"
    return [check(group, name, state, data["command"] + " receipt", data["result"],
                  **proof, **({"caseSha256": digest} if digest else {}))
            for name, digest in (hashes.items() or [(data["command"], None)])]


def coverage(mod, path):
    root = ET.parse(path).getroot()
    if root.tag != "report":
        raise ValueError("expected a JaCoCo report")
    counters = {}
    for counter in root.findall("counter"):
        name = counter.attrib["type"]
        covered, missed = [int(counter.attrib[key]) for key in ("covered", "missed")]
        if min(covered, missed) < 0 or name in counters:
            raise ValueError("invalid JaCoCo counter")
        counters[name] = {"covered": covered, "total": covered + missed}
    if not counters:
        raise ValueError("missing report-level JaCoCo counters")
    return {"mod": mod, "counters": counters}


def contract(path):
    data = properties(path)
    if data["schema"] != "worldline.playtest.contract.v1" or data["expect"] not in ("vanilla", "frozen", "delta"):
        raise ValueError("unsupported Playtest contract")
    return {key: data[key] for key in ("id", "scenario", "subject", "expect", "observe")}
