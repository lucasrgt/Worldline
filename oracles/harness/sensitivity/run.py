"""Measure a mapped twin against a frozen official observation. Run from the repository root."""
import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import threading

import atlas_catalog
import atlas_rejections
import domain_catalog
import protocol_b173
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
OBSERVATIONS.update({name: item[4] for name, item in atlas_catalog.ATLAS_EXTRA.items()})
ENTRY = {
    "terrain": ["oracles/worldgen/TerrainOracle.java"],
    "wire": ["oracles/wire/WireOracle.java"],
    "saves": ["oracles/saves/SavesOracle.java"],
    "lockstep": ["gate/Gate.java", "--server-lockstep"],
    "lighting": ["gate/Gate.java", "--server-lockstep"],
    "clientstep": ["oracles/client-simulation/ClientLockstep.java"],
    "render": ["oracles/rendering/RenderOracle.java"],
    "census": ["census/functional/recorder/EntityItemCensus.java"],
    "protocol125": ["oracles/protocol/protocol125/Protocol29Oracle.java"],
}


def atlas_items():
    items = [
        (m, "b1.7.3", dom, atlas_catalog.ATLAS_LEGACY_CASE_OVERRIDES.get(m, case))
        for m, (dom, case) in CASES.items()
    ]
    items.append(("light-order", "b1.7.3", "lighting", "light-pair"))
    for m, (game, dom, case, _, _) in atlas_catalog.ATLAS_EXTRA.items():
        items.append((m, game, dom, case))
    return items


def agent_sources():
    sources = []
    for source in (ROOT / "oracles/server-simulation/agent", HERE / "agent"):
        found = sorted(source.glob("*.java"))
        if not found:
            raise FileNotFoundError(f"no agent source in {source}")
        sources += found
    return sources


def build(folder):
    classes = folder / "agent-classes"
    classes.mkdir()
    exports = ["--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
               "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED"]
    javac, twin = "javac", os.environ.get("WORLDLINE_TWIN_JAVA")
    if twin and (Path(twin) / "lib/tools.jar").is_file():  # a Java 8 twin: its own javac, which has no modules
        javac, exports = str(Path(twin) / "bin/javac"), ["-XDignore.symbol.file"]
    subprocess.run([javac, "-J-Xmx1g", *exports, "-d", classes, HERE.parent / "HexDigest.java",
                    *agent_sources()], check=True)
    manifest = folder / "manifest"
    manifest.write_text("Premain-Class: AtlasAgent\n")
    subprocess.run(["jar", "cfm", folder / "lockstep-agent.jar", manifest, "-C", classes, "."], check=True)
    hook_classes = folder / "hook-classes"
    hook_classes.mkdir()
    subprocess.run([javac, "-J-Xmx1g", "-d", hook_classes, *sorted(HERE.glob("*Hooks.java"))], check=True)
    subprocess.run(["jar", "cf", folder / "hooks.jar", "-C", hook_classes, "."], check=True)


def digest(value):
    return hashlib.sha256(value).hexdigest()


def difference(left, right):
    tick = None
    a, b = left.splitlines(keepends=True), right.splitlines(keepends=True)
    for index in range(max(len(a), len(b))):
        old = a[index].decode(errors="replace").rstrip("\n") if index < len(a) else None
        new = b[index].decode(errors="replace").rstrip("\n") if index < len(b) else None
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


# Recorder folder name to its evidence domain under evidence/<game>/vanilla/.
DOMAINS = {"lockstep": "server-simulation", "lighting": "lighting", "clientstep": "client-simulation",
           "saves": "saves", "terrain": "worldgen", "wire": "wire", "render": "rendering"}


def evidence_dir(game, domain):
    return ROOT / "evidence" / game / "vanilla" / DOMAINS[domain]


def _pin_and_command(game, domain, case):
    if domain == "lockstep":
        ev = evidence_dir(game, "lockstep")
        if game == "b1.7.3" and (ROOT / "evidence/b1.7.3/vanilla/lighting" / f"{case}.sha256").is_file():
            ev = ROOT / "evidence/b1.7.3/vanilla/lighting"
        pinned = ev / f"{case}.sha256"
        expected = pinned.read_text().strip()
        cmd = ["java", "-Xmx1g", *ENTRY["lockstep"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        return pinned, expected, cmd
    if domain == "lighting":
        ev = ROOT / "evidence/b1.7.3/vanilla/lighting"
        pinned = ev / f"{case}.sha256"
        return pinned, pinned.read_text().strip(), ["java", "-Xmx1g", *ENTRY["lighting"], "sensitivity-" + case]
    if domain == "clientstep":
        ev = evidence_dir(game, "clientstep")
        pinned = ev / f"{case}.sha256"
        if not pinned.is_file():
            pinned = ev / "connect" / f"{case}.sha256"
        cmd = ["java", "-Xmx1g", *ENTRY["clientstep"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        return pinned, pinned.read_text().strip(), cmd
    if domain == "seams":
        pinned = ROOT / "evidence" / game / "vanilla/client-seams" / f"{case}.sha256"
        cmd = ["java", "-Xmx1g", *ENTRY["clientstep"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        return pinned, pinned.read_text().strip(), cmd
    if domain == "wire":
        if case not in ("single", "multi", "rare", "rare-multi", "crowd"):
            raise ValueError("unknown wire session: " + case)
        ev = evidence_dir(game, "wire")
        if case != "single":
            ev = ev / case
        pinned = ev / "session.sha256"
        trace, state = (ev / "session.trace").read_bytes(), (ev / "client-state.txt").read_bytes()
        if digest(trace) != pinned.read_text().strip() or digest(state) != (ev / "client-state.sha256").read_text().strip():
            raise ValueError("wire reference does not match its frozen digests")
        cmd = ["java", "-Xmx1g", *ENTRY["wire"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        if case != "single":
            cmd.extend(["--session", case])
        return pinned, digest(trace + state), cmd
    if domain == "saves":
        ev = evidence_dir(game, "saves")
        pinned = ev / f"{case}.digest"
        cmd = ["java", "-Xmx1g", *ENTRY["saves"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        return pinned, digest(pinned.read_bytes()), cmd
    if domain == "terrain":
        ev = evidence_dir(game, "terrain")
        entries = atlas_catalog.terrain_manifest_for(ev, game)
        if case not in entries:
            raise ValueError("unknown frozen terrain case: " + case)
        pinned, expected = entries[case]
        cmd = ["java", "-Xmx1g", *ENTRY["terrain"], "sensitivity-" + case]
        if game == "1.2.5":
            cmd.extend(["--game", "1.2.5"])
        return pinned, expected, cmd
    if domain == "render":
        ev = ROOT / "evidence/b1.7.3/vanilla/rendering"
        pinned = ev / ("client-options.txt" if case == "options" else f"{case}.evidence")
        return pinned, digest(pinned.read_bytes()), ["java", "-Xmx1g", *ENTRY["render"], "sensitivity-" + case]
    if domain == "census":
        pinned, expected = atlas_catalog.census_expected(ROOT)
        return pinned, expected, ["java", "-Xmx1g", *ENTRY["census"], "sensitivity-" + case]
    if domain == "protocol" and game == "1.2.5":
        pinned, expected = atlas_catalog.protocol_125_expected(ROOT, case)
        return pinned, expected, ["java", "-Xmx1g", *ENTRY["protocol125"], "sensitivity-" + case]
    raise ValueError(f"unsupported target {game}/{domain}")


def run(mutant, case, folder, game=None, domain=None, control=None):
    if game is None or domain is None:
        if mutant in CASES:
            domain, _ = CASES[mutant]
            game = "b1.7.3"
        else:
            game, domain, _, _, _ = atlas_catalog.ATLAS_EXTRA[mutant]
    if control:
        os.environ["WORLDLINE_SENSITIVITY_CONTROL"] = str(control)
    else:
        os.environ.pop("WORLDLINE_SENSITIVITY_CONTROL", None)
    if domain == "protocol" and game == "b1.7.3":
        pinned, expected, exit_code = protocol_b173.run_b173(ROOT, mutant, case, folder)
        result = dict(game=game, domain=domain, case=case, mutant=mutant, status="inconclusive",
                      expected=expected, reference=str(pinned.relative_to(ROOT)))
        return classify(folder, result, exit_code)
    pinned, expected, command = _pin_and_command(game, domain, case)
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder),
               WORLDLINE_SENSITIVITY_MUTANT=mutant, WORLDLINE_SENSITIVITY_SHA256=expected)
    for k in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"):
        env.pop(k, None)
    result = dict(game=game, domain=domain, case=case, mutant=mutant, status="inconclusive",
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
    starts = logs.count("SENSITIVITY_ARMED " + result["mutant"])
    armed = starts > 0
    result.update(armed=armed, installed=sites, activation=witness)
    if not armed:
        result["reason"] = "candidate agent startup was not observed"
        return result
    if len(activations) > starts:  # a scenario that restarts its server arms one agent per JVM
        result["reason"] = f"expected one intervention, saw {len(activations)}"
        return result
    if exit_code:
        if exit_code == 1 and witness and sites:
            rejected = None
            if result["domain"] == "saves":
                rejected = save_rejection.find(folder)
            elif result["domain"] == "wire":
                if result["mutant"] in ("wire-time", "wire125-time"):
                    rejected = wire_rejection.find(folder)
                elif result["mutant"] in ("wire-prechunk-z", "wire125-prechunk-z"):
                    rejected = wire_rejection.prechunk(folder)
                if rejected is None:
                    rejected = atlas_rejections.wire_error(folder)
            elif result["domain"] == "protocol" and result.get("game") == "b1.7.3":
                rejected = atlas_rejections.protocol_b173(folder, result["case"])
            elif result["domain"] == "protocol" and result.get("game") == "1.2.5":
                rejected = atlas_rejections.protocol_125(folder, result["case"])
            elif result["domain"] == "census":
                rejected = atlas_rejections.census(folder)
            elif result["domain"] == "clientstep":
                rejected = atlas_rejections.clientstep(folder)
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


def _select_work(args):
    if args.mutant == "atlas":
        work = atlas_items()
        if args.game:
            work = [w for w in work if w[1] == args.game]
        if args.domain:
            work = [w for w in work if w[2] == args.domain]
        return work
    selected = {"all": tuple(CASES), "extended": EXTENDED, "cross-domain": CROSS_DOMAIN}.get(args.mutant, (args.mutant,))
    work = []
    for mutant in selected:
        if mutant in CASES:
            domain, default = CASES[mutant]
            game = "b1.7.3"
        else:
            game, domain, default, _, _ = atlas_catalog.ATLAS_EXTRA[mutant]
        if args.suite:
            ev = evidence_dir(game, domain)
            ext = ".digest" if domain == "saves" else ".sha256"
            cases = sorted(p.stem for p in ev.glob("*" + ext))
            if domain == "terrain":
                cases = sorted(atlas_catalog.terrain_manifest_for(ev, game))
            if domain == "wire":
                cases = ["single", "multi"]
        else:
            cases = args.case or [default]
        for case in cases:
            work.append((mutant, game, domain, case))
    return work


def main():
    all_mutants = list(CASES) + list(atlas_catalog.ATLAS_EXTRA)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mutant", choices=[*all_mutants, "all", "extended", "cross-domain", "atlas"])
    select = parser.add_mutually_exclusive_group()
    select.add_argument("--case", action="append", help="a frozen scenario from the mutant's domain (repeatable)")
    select.add_argument("--suite", action="store_true", help="run every frozen root scenario for the selected domain")
    parser.add_argument("--game", choices=["b1.7.3", "1.2.5"], help="filter atlas by game")
    parser.add_argument("--domain", help="filter atlas by domain")
    parser.add_argument("--out", type=Path, help="output parent directory (under .worldline/sensitivity or local/reports/sensitivity-atlas)")
    parser.add_argument("--jobs", type=int, default=1, help="parallel mutant workers (1..4, bounded by GameSlots)")
    args = parser.parse_args()
    if args.case and (args.mutant not in all_mutants or any(not re.fullmatch("[a-z0-9-]+", n) for n in args.case)):
        parser.error("--case needs one mutant and frozen case names")
    if args.case and len(set(args.case)) != len(args.case):
        parser.error("duplicate case")
    if args.jobs < 1 or args.jobs > 4:
        parser.error("--jobs must be 1..4")
    runs = (ROOT / args.out) if args.out and not args.out.is_absolute() else (args.out or ROOT / ".worldline/sensitivity")
    runs.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix="run-", dir=runs))
    build(directory)
    work = _select_work(args)
    rows = []

    locks = defaultdict(threading.Lock)

    def lock_key(domain):
        return "lockstep" if domain == "lighting" else domain

    def exec_one(item):
        mutant, game, domain, case = item
        slug = f"{game}--{domain}--{mutant}--{case}"
        folder = directory / slug
        folder.mkdir()
        for jar in ["lockstep-agent.jar", "hooks.jar"]:
            (folder / jar).hardlink_to(directory / jar)
        with locks[lock_key(domain)]:
            try:
                return run(mutant, case, folder, game=game, domain=domain)
            except (OSError, ValueError, RuntimeError) as error:
                return dict(game=game, domain=domain, case=case, mutant=mutant,
                            status="inconclusive", reason=str(error))

    if args.jobs == 1:
        for item in work:
            row = exec_one(item)
            rows.append(row)
            print(json.dumps(row), flush=True)
            write_atlas(directory, rows)
    else:
        ordered = [None] * len(work)
        by_lock = defaultdict(list)
        for idx, item in enumerate(work):
            by_lock[lock_key(item[2])].append((idx, item))
        interleaved = []
        while any(by_lock.values()):
            for key in list(by_lock):
                if by_lock[key]:
                    interleaved.append(by_lock[key].pop(0))
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            futs = {pool.submit(exec_one, item): idx for idx, item in interleaved}
            for fut in as_completed(futs):
                idx = futs[fut]
                ordered[idx] = fut.result()
                print(json.dumps(ordered[idx]), flush=True)
                write_atlas(directory, [r for r in ordered if r is not None])
        rows = ordered
        write_atlas(directory, rows)
    print(f"ATLAS_DIR={directory}", flush=True)
    return int(any(r["status"] == "inconclusive" for r in rows))


if __name__ == "__main__":
    raise SystemExit(main())
