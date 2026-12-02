"""Measure a mapped twin against a frozen official observation. Run from the repository root."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import re
import tempfile

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
CASES = {
    "wool-metadata": ("saves", "roundtrip-reload"),
    "extra-rng": ("lockstep", "block-physics"),
    "scheduled-order": ("lockstep", "mp-redstone-pistons"),
    "late-sound": ("clientstep", "feel-steps"),
}
ENTRY = {
    "saves": ["tools/harness/saves/SavesOracle.java"],
    "lockstep": ["tools/harness/Gate.java", "--server-lockstep"],
    "clientstep": ["tools/harness/clientstep/ClientLockstep.java"],
}


def build(folder):
    classes = folder / "agent-classes"
    classes.mkdir()
    exports = ["--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
               "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED"]
    agent_sources = sorted((HERE.parent / "lockstep/agent").glob("*.java"))
    subprocess.run(["javac", "-J-Xmx1g", *exports, "-d", classes, HERE.parent / "HexDigest.java",
                    *agent_sources], check=True)
    manifest = folder / "manifest"
    manifest.write_text("Premain-Class: LockstepAgent\n")
    subprocess.run(["jar", "cfm", folder / "lockstep-agent.jar", manifest, "-C", classes, "."], check=True)
    subprocess.run(["javac", "-J-Xmx1g", "-d", classes, HERE / "MutationHooks.java"], check=True)
    subprocess.run(["jar", "cf", folder / "hooks.jar", "-C", classes,
                    "MutationHooks.class"], check=True)


def digest(value):
    return hashlib.sha256(value).hexdigest()


def difference(left, right):
    tick = None
    a, b = left.splitlines(keepends=True), right.splitlines(keepends=True)
    for index in range(max(len(a), len(b))):
        old = a[index].decode().rstrip("\n") if index < len(a) else None
        new = b[index].decode().rstrip("\n") if index < len(b) else None
        if old and old.startswith("t "):
            tick = old.split()[1]
        if a[index:index + 1] != b[index:index + 1]:
            return {"line": index + 1, "tick": tick, "control": old, "candidate": new}
    raise ValueError("different observations have no differing lines")


def run(mutant, case, folder):
    domain, _ = CASES[mutant]
    ev = ROOT / "tools/harness" / domain / "evidence"
    pinned = ev / (case + (".digest" if domain == "saves" else ".sha256"))
    expected = digest(pinned.read_bytes()) if domain == "saves" else pinned.read_text().strip()
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder),
               WORLDLINE_SENSITIVITY_MUTANT=mutant, WORLDLINE_SENSITIVITY_SHA256=expected)
    command = ["java", "-Xmx1g", *ENTRY[domain], "sensitivity-" + case]
    result = dict(game="b1.7.3", domain=domain, case=case, mutant=mutant, status="inconclusive",
                  expected=expected, reference=str(pinned.relative_to(ROOT)))
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    if proc.returncode:
        result["reason"] = "oracle exited " + str(proc.returncode)
        return result
    control = (folder / "control/observation").read_bytes()
    result["control"] = digest(control)
    if result["control"] != expected:
        result["reason"] = "unmodified mapped control diverged from pin"
        return result
    candidate = (folder / "candidate/observation").read_bytes()
    result["candidate"] = digest(candidate)
    logs = []
    for path in sorted((folder / "candidate").glob("*.log")):
        with path.open(errors="replace") as log:
            logs.extend(line.rstrip() for line in log if line.startswith("SENSITIVITY_"))
    sites = [s for s in logs if s.startswith("SENSITIVITY_INSTALLED ")]
    witness = next((s for s in logs if s.startswith("SENSITIVITY_EXERCISED ")), None)
    armed = ("SENSITIVITY_ARMED " + mutant) in logs
    result.update(armed=armed, installed=sites, activation=witness)
    if not armed:
        result["reason"] = "candidate agent startup was not observed"
    elif not witness:
        result["status"] = "not-exercised" if candidate == control else "inconclusive"
        if candidate != control:
            result["reason"] = "changed without an activation witness"
    elif candidate == control:
        result["status"] = "survived"
    else:
        result.update(status="detected", first=difference(control, candidate))
    return result


def write_atlas(directory, rows):
    # Publish only complete rows. An interrupted campaign retains its completed case reports.
    data = {"schema": "worldline.sensitivity.v1", "cases": rows}
    table = ["game\tdomain\tmutant\tcase\tstatus\tline\ttick\tobservation"]
    for row in rows:
        first = row.get("first", {})
        observation = first.get("control") or first.get("candidate") or row.get("reason", "-")
        fields = [row["game"], row["domain"], row["mutant"], row["case"], row["status"],
                  first.get("line", "-"), first.get("tick") or "-", observation]
        table.append("\t".join(str(f).replace("\t", " ").replace("\n", " ") for f in fields))
    for name, body in [("atlas-sensitivity.json", json.dumps(data, indent=2)), ("sensitivity.tsv", "\n".join(table))]:
        temp = directory / (name + ".tmp")
        temp.write_text(body + "\n")
        temp.replace(directory / name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mutant", choices=[*CASES, "all"])
    select = parser.add_mutually_exclusive_group()
    select.add_argument("--case", action="append", help="a frozen scenario from the mutant's domain (repeatable)")
    select.add_argument("--suite", action="store_true", help="run every frozen root scenario for the selected domain")
    args = parser.parse_args()
    if args.case and (args.mutant == "all" or any(not re.fullmatch("[a-z0-9-]+", n) for n in args.case)):
        parser.error("--case needs one mutant and frozen case names")
    if args.case and len(set(args.case)) != len(args.case):
        parser.error("duplicate case")
    runs = ROOT / ".worldline/sensitivity"
    runs.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix="run-", dir=runs))
    build(directory)
    rows = []
    for mutant in CASES if args.mutant == "all" else [args.mutant]:
        domain, default = CASES[mutant]
        ev = ROOT / "tools/harness" / domain / "evidence"
        ext = ".digest" if domain == "saves" else ".sha256"
        cases = sorted(p.stem for p in ev.glob("*" + ext)) if args.suite else args.case or [default]
        for case in cases:
            folder = directory / (mutant + "--" + case)
            folder.mkdir()
            for jar in ["lockstep-agent.jar", "hooks.jar"]:
                (folder / jar).hardlink_to(directory / jar)
            print(f"{mutant} {case} {folder}", flush=True)
            try:
                row = run(mutant, case, folder)
            except (OSError, ValueError) as error:
                row = dict(game="b1.7.3", domain=domain, case=case, mutant=mutant,
                           status="inconclusive", reason=str(error))
            rows.append(row)
            print(json.dumps(row), flush=True)
            write_atlas(directory, rows)
    return int(any(r["status"] == "inconclusive" for r in rows))


if __name__ == "__main__":
    raise SystemExit(main())
