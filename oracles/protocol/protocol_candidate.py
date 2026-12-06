#!/usr/bin/env python3
"""Replay selected frozen protocol signals and attest the candidate executable used by each smoke."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / ".worldline/external-conformance"
COLUMNS = ("game", "case", "status", "launches", "expectedSignature", "observedSignature",
           "expectedSignal", "observedSignal", "runner", "detail", "queueWaitMs", "childRunMs", "timeoutSeconds")


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def launch():
    """Keep the actual server PID, stdin, stdout and working directory seen by the adapter."""
    run = BASE / os.environ["WORLDLINE_PROTOCOL_CAPTURE"]
    case = Path(os.environ["WORLDLINE_PROTOCOL_CASE_DIR"])
    work = Path.cwd()
    if case.parent != run or not case.is_dir():
        raise ValueError("candidate was not assigned a recorded smoke")
    pid = os.getpid()
    witness = case / f"launch-{pid}.json"
    if witness.exists():
        witness = case / f"launch-{pid}-{os.urandom(8).hex()}.json"
    binary = run / "candidate"
    witness.write_text(json.dumps(dict(pid=pid, directory=str(work), executable=str(binary))) + "\n")
    try:
        os.execv(str(binary), [str(binary)])
    except OSError:
        witness.rename(witness.with_suffix(".failed"))
        raise


def catalog():
    suites, rows = {}, {}
    for game in ("b1.7.3", "1.2.5"):
        path = ROOT / "evidence" / game / "vanilla/protocol/suite.tsv"
        suites[game] = sha(path)
        with path.open() as stream:
            data = csv.reader((line for line in stream if not line.startswith("#")), delimiter="\t")
            next(data)
            for case, runner, sig, signal in data:
                if case in rows or not re.fullmatch(r"[a-z0-9-]+", case) or not re.fullmatch(r"[a-f0-9]{64}", sig):
                    raise ValueError("invalid frozen protocol case " + case)
                rows[case] = dict(game=game, case=case, runner=runner, expectedSignature=sig, expectedSignal=signal)
    return suites, rows


def adapter(row):
    return ROOT / "oracles/protocol/adapters" / (row["case"] + ".properties")


def runnable(row):
    if row["game"] != "b1.7.3":
        return False
    if row["runner"] == "DataDrivenCycle":
        return True
    plan = adapter(row)
    if not plan.is_file():
        return False
    if f"runner.source=oracles/protocol/runners/{row['runner']}.java" not in plan.read_text().splitlines():
        raise ValueError("external adapter disagrees with frozen runner for " + row["case"])
    return True


def unsupported_reason(row):
    if row["game"] == "1.2.5":
        return "official-only Protocol 29 runner"
    reasons = {
        "Run": "worldline/control backend and mapped official oracle; no candidate process adapter",
        "NativeInventoryRenderCycle": "mapped native-state oracle; no candidate process adapter",
        "CompositeCycle": "no external plan for this composite scenario's frozen observations",
        "PistonPushLimitCycle": "two piston boundary fixtures; no external scenario adapter",
        "AtlasCycle": "three seed atlas renders; no external scenario adapter",
    }
    return reasons.get(row["runner"], "no external smoke adapter for " + row["runner"])


def result(row, out, raw_status, detail):
    case = out / row["case"]
    launches = 0
    for witness in case.glob("launch-*.json"):
        info = json.loads(witness.read_text())
        pid = info.get("pid")
        if (not isinstance(pid, int) or pid <= 0 or witness.stem.split("-")[1] != str(pid)
                or info.get("executable") != str(out / "candidate")
                or not Path(info.get("directory", "")).is_absolute()):
            raise ValueError("invalid launch witness for " + row["case"])
        launches += 1
    if list(case.glob("launch-*.failed")):
        raise ValueError("failed to exec staged candidate")
    properties = ROOT / "evidence/b1.7.3/vanilla/protocol/smokes" / row["case"] / "smoke.properties"
    log = case / "child.log"
    lines = properties.read_text().splitlines()
    if adapter(row).is_file():
        lines.extend(adapter(row).read_text().splitlines())
    definition = dict(line.split("=", 1) for line in lines if "=" in line)
    signal_key = "cycle.signal.prefix" if "cycle.signal.prefix" in definition else "cycle.signal.prefix.1"
    observed = {"signal": (definition[signal_key], []), "signature": (definition["cycle.signature.prefix"], [])}
    if log.exists():
        with log.open(errors="replace") as stream:
            for line in stream:
                for prefix, items in observed.values():
                    if line.startswith(prefix):
                        items.append(line.rstrip("\r\n")[len(prefix):])
    sig, signal = (observed[p][1] for p in ("signature", "signal"))
    if len(sig) > 1 or len(signal) > 1:
        raise ValueError("ambiguous child signals in " + row["case"])
    sig, signal = next(iter(sig), ""), next(iter(signal), "")
    timing = {}
    recorded = case / "timing.properties"
    if recorded.is_file():
        timing = dict(line.split("=", 1) for line in recorded.read_text().splitlines())
        expired = timing.pop("timeoutExpired")
        if (expired == "true") != detail.startswith("timed out after"):
            raise ValueError("child timeout measurement disagrees with the adapter verdict")
        if any(not timing[key].isdigit() for key in ("queueWaitMs", "childRunMs", "timeoutSeconds")):
            raise ValueError("invalid protocol smoke timing")
    if raw_status == "PASS" and (sig != row["expectedSignature"] or signal != row["expectedSignal"]):
        status, detail = "ERROR", "reported pass disagrees with frozen signal or signature"
    elif raw_status == "PASS" and launches and "candidate.launches" in definition and launches != int(definition["candidate.launches"]):
        status, detail = "ERROR", "launch count disagrees with the scenario"
    elif launches:
        status = "PASS" if raw_status == "PASS" else "TIMEOUT" if detail.startswith("timed out after") else "FAIL"
    else:
        status = "INTERNAL_CONTROL" if raw_status == "PASS" else "UNOBSERVED"
    return dict(row, status=status, launches=launches, observedSignature=sig, observedSignal=signal,
                detail=detail, **timing)


def save(directory, rows):
    path = directory / "protocol.tsv"
    with path.with_suffix(".new").open("w") as stream:
        table = csv.DictWriter(stream, fieldnames=COLUMNS, delimiter="\t", lineterminator="\n")
        table.writeheader()
        table.writerows(sorted(rows, key=lambda r: (r["game"], r["case"])))
    path.with_suffix(".new").replace(path)


def batch(out, cases, env, rows, keep_worlds):
    (out / "selection.txt").write_text("".join(c["case"] + "\n" for c in cases))
    selected = {r["case"]: r for r in cases}
    cmd = ["java", "-Xmx1g", "tools/harness/Gate.java", "--external-conformance", "selection"]
    with (out / "gate.log").open("a") as log, subprocess.Popen(
            cmd, env=env, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as proc:
        for line in proc.stdout:
            log.write(line)
            log.flush()
            if line.startswith("WORLDLINE_EXTERNAL_CONFORMANCE="):
                case, status, detail = line.rstrip("\r\n").split("=", 1)[1].split("\t", 2)
                if status not in ("PASS", "FAIL"):
                    raise ValueError("unknown adapter result " + status)
                scored = result(selected.pop(case), out, status, detail)
                rows.append(scored)
                save(out, rows)
                print(case, scored["status"], scored["launches"], flush=True)
                workspace = out / case / "run"
                if not keep_worlds and workspace.is_dir():
                    shutil.rmtree(workspace)
        rc = proc.wait()
    if selected or rc not in (0, 1):
        raise ValueError(f"adapter exited {rc} with {len(selected)} cases unreported; see {out / 'gate.log'}")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("executable", type=Path, help="absolute or relative path to the candidate dedicated server")
    cli.add_argument("--case", action="append", help="frozen case ID (repeatable); default scores both suites")
    cli.add_argument("--selection", type=Path, help="newline-delimited frozen case IDs")
    cli.add_argument("--output", type=Path, help="also copy the final protocol.tsv to this path")
    cli.add_argument("--keep-worlds", action="store_true", help="retain scenario worlds after collecting logs")
    args = cli.parse_args()
    suites, all_rows = catalog()
    requested = list(args.case or [])
    if args.selection:
        requested.extend(args.selection.read_text().splitlines())
    ids = requested if args.case or args.selection else list(all_rows)
    if not ids or len(set(ids)) != len(ids) or set(ids) - all_rows.keys():
        cli.error("empty, duplicate, or unknown protocol case in selection")
    executable = args.executable.resolve(strict=True)
    if not executable.is_file() or not os.access(executable, os.X_OK):
        cli.error("candidate must be an executable file")
    BASE.mkdir(parents=True, exist_ok=True)
    out = Path(tempfile.mkdtemp(prefix="replay-", dir=BASE))
    print(out, flush=True)
    binary = out / "candidate"
    shutil.copyfile(executable, binary)
    binary.chmod(0o555)
    env = dict(os.environ, WORLDLINE_EXTERNAL_SERVER=str(Path(__file__).resolve()),
               WORLDLINE_PROTOCOL_CAPTURE=out.name, WORLDLINE_PRODUCT_ROOT=str(out / "products/classes"))
    if env.get("WORLDLINE_QUALIFY_COMPILE_ONLY") == "1":
        cli.error("compile-only is not a candidate observation")
    metadata = dict(worldline=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
                    executable=str(executable), sha256=sha(binary), suites=suites, selection=ids,
                    timeoutSeconds=env.get("WORLDLINE_EXTERNAL_TIMEOUT_SECONDS", "120"))
    metadata["candidatePlans"] = {case: sha(adapter(all_rows[case])) for case in ids if adapter(all_rows[case]).is_file()}
    (out / "run.json").write_text(json.dumps(metadata, indent=2) + "\n")
    rows, scenarios = [], []
    for case in ids:
        row = all_rows[case]
        if runnable(row):
            scenarios.append(row)
        else:
            rows.append(dict(row, status="UNSUPPORTED", launches=0, detail=unsupported_reason(row)))
    save(out, rows)
    for i in range(0, len(scenarios), 24):
        batch(out, scenarios[i:i + 24], env, rows, args.keep_worlds)
    if sha(binary) != metadata["sha256"]:
        raise ValueError("staged candidate changed during replay")
    for case, expected in metadata["candidatePlans"].items():
        if sha(adapter(all_rows[case])) != expected:
            raise ValueError("candidate plan changed during replay: " + case)
    if args.output:
        shutil.copyfile(out / "protocol.tsv", args.output)
    return int(any(row["status"] != "PASS" for row in rows))


if __name__ == "__main__":
    if "WORLDLINE_PROTOCOL_CASE_DIR" in os.environ and len(sys.argv) == 1:
        launch()
    else:
        sys.exit(main())
