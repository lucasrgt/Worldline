"""Measure a mapped twin against a frozen official observation. Run from the repository root."""
import argparse
import hashlib
import json
import os
from pathlib import Path
from collections import Counter
import subprocess
import re
import tempfile

import domain_catalog
import save_rejection
import wire_rejection

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
CASES = {
    "wool-metadata": ("saves", "roundtrip-reload"),
    "extra-rng": ("lockstep", "block-physics"),
    "scheduled-order": ("lockstep", "mp-redstone-pistons"),
    "writer-order": ("wire", "single"),
    "chunk-nibble": ("wire", "single"),
    "entity-id": ("lockstep", "m1-world"),
    "light-order": ("lockstep", "block-physics"),
    "scheduled-delay": ("lockstep", "block-physics"),
    "spawn-math": ("lockstep", "players-actions"),
    "skip-chunk-save": ("saves", "scripted-world"),
    "rounded-nbt": ("saves", "roundtrip-reload"),
    "late-sound": ("clientstep", "feel-steps"),
}
CASES.update({name: (domain, case) for name, (domain, case, _) in domain_catalog.DEFECTS.items()})
CROSS_DOMAIN = tuple(name for name, (domain, _) in CASES.items() if domain != "lockstep")
EXTENDED = ("entity-id", "light-order", "scheduled-delay", "spawn-math", "skip-chunk-save",
            "rounded-nbt", "writer-order", "chunk-nibble")
OBSERVATIONS = {
    "wool-metadata": "Read a previously colored block after an unmodified reload.",
    "extra-rng": "Record the generator state and first block position consuming a draw.",
    "scheduled-order": "Observe competing updates to the same cell and the resulting block state.",
    "late-sound": "Record the sound event name and its delivery tick.",
    "entity-id": "Observe the spawned entity ID and the next allocation at the spawn boundary.",
    "light-order": "Observe the order of queued light regions and intermediate sky/block-light samples.",
    "scheduled-delay": "Record due and execution ticks for the same block update.",
    "spawn-math": "Observe the Math.random generator state across a successful non-player living spawn.",
    "skip-chunk-save": "Observe which chunk was written, then inspect it after an unmodified reload.",
    "rounded-nbt": "Read the raw float bits at a known entity or tile NBT path after saving.",
    "writer-order": "Record per-direction queue departure order before packet normalization.",
    "chunk-nibble": "Compare the metadata nibble after decompressing the outgoing chunk.",
}
OBSERVATIONS.update({name: item[2] for name, item in domain_catalog.DEFECTS.items()})
ENTRY = {
    "terrain": ["tools/harness/terrain/TerrainOracle.java"],
    "wire": ["tools/harness/wire/WireOracle.java"],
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
    subprocess.run(["javac", "-J-Xmx1g", "-d", classes, *sorted(HERE.glob("*Hooks.java"))], check=True)
    subprocess.run(["jar", "cf", folder / "hooks.jar", "-C", classes,
                    "MutationHooks.class", "-C", classes, "CatalogHooks.class", "-C", classes, "DomainHooks.class"], check=True)


def digest(value):
    return hashlib.sha256(value).hexdigest()


def difference(left, right):
    tick = None
    a, b = left.splitlines(keepends=True), right.splitlines(keepends=True)
    for index in range(max(len(a), len(b))):
        old = a[index].decode().rstrip("\n") if index < len(a) else None
        new = b[index].decode().rstrip("\n") if index < len(b) else None
        line = old if old is not None else new
        if line and line.startswith("t "):
            tick = line.split()[1]
        elif line:
            tagged = re.search(r"(?:^|\s)t=(\d+)(?:\s|$)", line)
            if tagged:
                tick = tagged.group(1)
        if a[index:index + 1] != b[index:index + 1]:
            return {"line": index + 1, "tick": tick, "control": old, "candidate": new}
    raise ValueError("different observations have no differing lines")


def run(mutant, case, folder):
    domain, _ = CASES[mutant]
    ev = ROOT / "tools/harness" / domain / "evidence"
    if domain == "lockstep" and case == "light-pair":
        ev = ROOT / "evidence/b1.7.3/vanilla/lighting"
    pinned = ev / (case + (".digest" if domain == "saves" else ".sha256"))
    if domain == "wire":
        if case not in ("single", "multi"):
            raise ValueError("wire cases are single and multi")
        if case == "multi":
            ev /= "b1.7.3-multi"
        pinned = ev / "session.sha256"
        trace, state = (ev / "session.trace").read_bytes(), (ev / "client-state.txt").read_bytes()
        if digest(trace) != pinned.read_text().strip() or digest(state) != (ev / "client-state.sha256").read_text().strip():
            raise ValueError("wire reference does not match its frozen digests")
        expected = digest(trace + state)
    elif domain == "terrain":
        entries = domain_catalog.terrain_manifest(ev)
        if case not in entries:
            raise ValueError("unknown frozen terrain case: " + case)
        pinned, expected = entries[case]
    else:
        expected = digest(pinned.read_bytes()) if domain == "saves" else pinned.read_text().strip()
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder),
               WORLDLINE_SENSITIVITY_MUTANT=mutant, WORLDLINE_SENSITIVITY_SHA256=expected)
    command = ["java", "-Xmx1g", *ENTRY[domain], "sensitivity-" + case]
    if domain == "wire" and case == "multi":
        command.append("--multi")
    result = dict(game="b1.7.3", domain=domain, case=case, mutant=mutant, status="inconclusive",
                  expected=expected, reference=str(pinned.relative_to(ROOT)))
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    return classify(folder, result, proc.returncode)


def classify(folder, result, exit_code):
    result = dict(result)
    control_path = folder / "control/observation"
    if not control_path.is_file():
        result["reason"] = f"oracle exited {exit_code} before a control observation"
        return result
    control = control_path.read_bytes()
    result["control"] = digest(control)
    if result["control"] != result["expected"]:
        result["reason"] = "unmodified mapped control diverged from pin"
        return result
    logs = []
    for path in sorted((folder / "candidate").glob("*.log")):
        with path.open(errors="replace") as log:
            logs.extend(line.rstrip() for line in log if line.startswith("SENSITIVITY_"))
    sites = [s for s in logs if s.startswith("SENSITIVITY_INSTALLED ")]
    activations = [s for s in logs if s.startswith("SENSITIVITY_EXERCISED ")]
    witness = activations[0] if activations else None
    armed = ("SENSITIVITY_ARMED " + result["mutant"]) in logs
    result.update(armed=armed, installed=sites, activation=witness)
    if not armed:
        result["reason"] = "candidate agent startup was not observed"
        return result
    if len(activations) > 1:
        result["reason"] = f"expected one intervention, saw {len(activations)}"
        return result
    if exit_code:
        if exit_code == 1 and witness and sites:
            rejected = None
            if result["domain"] == "saves":
                rejected = save_rejection.find(folder)
            elif result["domain"] == "wire":
                if result["mutant"] == "wire-time":
                    rejected = wire_rejection.find(folder)
                elif result["mutant"] == "wire-prechunk-z":
                    rejected = wire_rejection.prechunk(folder)
            if rejected:
                first, evidence = rejected
                result.update(status="detected", first=first, rejection=evidence)
                return result
        result["reason"] = "oracle exited " + str(exit_code)
        return result
    candidate = (folder / "candidate/observation").read_bytes()
    result["candidate"] = digest(candidate)
    if not witness:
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
    names = {"detected": "detected", "survived": "exercised-equal",
             "not-exercised": "not-activated", "inconclusive": "inconclusive"}
    rows = [dict(row, classification=names[row["status"]]) for row in rows]
    gaps = []
    for mutant in dict.fromkeys(row["mutant"] for row in rows):
        counts = Counter(row["status"] for row in rows if row["mutant"] == mutant)
        if not (counts["inconclusive"] or counts["survived"] or counts["not-exercised"]):
            continue
        if counts["inconclusive"]:
            priority = "repair-control"
        elif counts["survived"]:
            priority = "unobserved" if not counts["detected"] else "case-specific"
        else:
            priority = "exercise"
        gaps.append(dict(mutant=mutant, priority=priority, counts=counts, next_observation=OBSERVATIONS[mutant]))
    priorities = ("repair-control", "unobserved", "case-specific", "exercise")
    gaps.sort(key=lambda gap: (priorities.index(gap["priority"]), -gap["counts"]["survived"], gap["mutant"]))
    survivors = [domain_catalog.survivor(row, OBSERVATIONS[row["mutant"]]) for row in rows if row["status"] == "survived"]
    data = {"schema": "worldline.sensitivity.v1", "cases": rows, "gaps": gaps, "survivors": survivors}
    statuses = ["detected", "survived", "not-exercised", "inconclusive"]
    gap_table = ["\t".join(["priority", "mutant", *statuses, "next_observation"])]
    for gap in gaps:
        fields = [gap["priority"], gap["mutant"], *(str(gap["counts"][key]) for key in statuses),
                  gap["next_observation"]]
        gap_table.append("\t".join(fields))
    columns = ("game", "domain", "mutant", "case", "activation", "reason", "next_observation")
    survivor_table = ["\t".join(columns)]
    for row in survivors:
        survivor_table.append("\t".join(str(row[col]).replace("\t", " ").replace("\n", " ") for col in columns))
    table = ["game\tdomain\tmutant\tcase\tstatus\tline\ttick\tobservation"]
    for row in rows:
        first = row.get("first", {})
        if first:
            sides = (first.get("control"), first.get("candidate"))
            observation = " -> ".join("<absent>" if side is None else side for side in sides)
            if "source" in first:
                observation = first["source"] + ": " + observation
        else:
            observation = row.get("reason") or row.get("activation") or "-"
        fields = [row["game"], row["domain"], row["mutant"], row["case"], row["status"],
                  first.get("line", "-"), first.get("tick") or "-", observation]
        table.append("\t".join(str(f).replace("\t", " ").replace("\n", " ") for f in fields))
    for name, body in [("atlas-sensitivity.json", json.dumps(data, indent=2)), ("sensitivity.tsv", "\n".join(table)),
                       ("sensitivity-gaps.tsv", "\n".join(gap_table)),
                       ("sensitivity-survivors.tsv", "\n".join(survivor_table))]:
        temp = directory / (name + ".tmp")
        temp.write_text(body + "\n")
        temp.replace(directory / name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mutant", choices=[*CASES, "all", "extended", "cross-domain"])
    select = parser.add_mutually_exclusive_group()
    select.add_argument("--case", action="append", help="a frozen scenario from the mutant's domain (repeatable)")
    select.add_argument("--suite", action="store_true", help="run every frozen root scenario for the selected domain")
    args = parser.parse_args()
    if args.case and (args.mutant not in CASES or any(not re.fullmatch("[a-z0-9-]+", n) for n in args.case)):
        parser.error("--case needs one mutant and frozen case names")
    if args.case and len(set(args.case)) != len(args.case):
        parser.error("duplicate case")
    runs = ROOT / ".worldline/sensitivity"
    runs.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix="run-", dir=runs))
    build(directory)
    rows = []
    selected = {"all": tuple(CASES), "extended": EXTENDED, "cross-domain": CROSS_DOMAIN}.get(args.mutant, (args.mutant,))
    for mutant in selected:
        domain, default = CASES[mutant]
        ev = ROOT / "tools/harness" / domain / "evidence"
        ext = ".digest" if domain == "saves" else ".sha256"
        cases = sorted(p.stem for p in ev.glob("*" + ext)) if args.suite else args.case or [default]
        if domain == "terrain" and args.suite:
            cases = sorted(domain_catalog.terrain_manifest(ev))
        if domain == "wire" and args.suite:
            cases = ["single", "multi"]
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
