"""Second Atlas campaign: run each first-party defect against the frozen cases of its domain until one
detects it. Run from the repository root with JDK 21 on PATH.

    python3 oracles/harness/sensitivity/sweep.py --out local/reports/sensitivity-atlas/sweep
    python3 oracles/harness/sensitivity/sweep.py --out DIR --domain lockstep --game 1.2.5 --shard 0/3

A defect is detected by the first case whose candidate observation differs (or whose oracle rejects
it with a matched first-party diagnostic). It survives when it activates in some case and no case
detects it, and is not activated when no case ever reaches it. Rows append to rows.jsonl, so a rerun
of the same --out resumes. A case's control is run once and verified against its pin; later
candidates of that case reuse the verified observation (WORLDLINE_SENSITIVITY_CONTROL).
"""
import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import tempfile
import threading

import atlas_catalog
import atlas_lazuli
import run as atlas

LEGACY_CLASS = {
    "wool-metadata": "nbt-tag", "extra-rng": "rng-draw", "scheduled-order": "scheduled-order",
    "writer-order": "packet-order", "chunk-nibble": "dropped-packet-field", "entity-id": "swapped-field",
    "light-order": "light-order", "scheduled-delay": "off-by-one-tick", "spawn-math": "rng-draw",
    "skip-chunk-save": "dropped-write", "rounded-nbt": "nbt-tag", "late-sound": "sound-delay",
    "client-swing": "swapped-field", "client-wheel": "swapped-field", "client-jump": "swapped-field",
    "client-pitch": "sound-param", "client-damage": "swapped-field", "wire-time": "off-by-one-tick",
    "wire-spawn-y": "dropped-packet-field", "wire-health": "dropped-packet-field",
    "wire-prechunk-z": "dropped-packet-field", "save-stack-count": "nbt-tag", "save-time": "off-by-one-tick",
    "save-key-order": "nbt-key-order", "terrain-decoration-rng": "rng-draw",
}
LIMIT = {("b1.7.3", "protocol"): 24, ("b1.7.3", "render"): 20}
KEEP = re.compile(r"(\.log|observation|runner\.log)$")


def items():
    """(mutant, game, domain, default case, defect class) for every Atlas and lz defect."""
    out = []
    for mutant, game, domain, case in atlas.atlas_items():
        klass = atlas_catalog.ATLAS_EXTRA[mutant][3] if mutant in atlas_catalog.ATLAS_EXTRA \
            else LEGACY_CLASS.get(mutant, "worldgen-feature")
        out.append((mutant, game, domain, case, klass))
    for mutant, (game, domain, case, klass, _) in atlas_lazuli.LAZULI.items():
        out.append((mutant, game, domain, case, klass))
    return out


def observation(mutant):
    for table in (atlas_lazuli.LAZULI, atlas_catalog.ATLAS_EXTRA):
        if mutant in table:
            return table[mutant][4]
    return atlas.OBSERVATIONS.get(mutant, "-")


class Campaign:
    def __init__(self, out, names=None, limit=None):
        self.limit = limit
        self.out = out
        self.controls = out / "controls"
        self.controls.mkdir(parents=True, exist_ok=True)
        self.rows_path = out / "rows.jsonl"
        self.lock = threading.Lock()
        self.done = {}
        self.names = names
        if self.rows_path.is_file():
            for line in self.rows_path.read_text().splitlines():
                row = json.loads(line)
                self.done[(row["mutant"], row["game"], row["domain"], row["case"])] = row
        jars = out / "jars"
        if not (jars / "lockstep-agent.jar").is_file():
            temp = Path(tempfile.mkdtemp(prefix="build-", dir=out))
            atlas.build(temp)
            jars.mkdir(exist_ok=True)
            for jar in ("lockstep-agent.jar", "hooks.jar"):
                shutil.copy(temp / jar, jars / jar)
            shutil.rmtree(temp)

    def broken(self, game, domain, case):
        return (self.controls / f"{game}--{domain}--{case}.failed").is_file()

    def one(self, mutant, game, domain, case):
        key = (mutant, game, domain, case)
        if key in self.done:
            return self.done[key]
        slug = f"{game}--{domain}--{mutant}--{case}"
        folder = self.out / "runs" / slug
        if folder.exists():
            shutil.rmtree(folder)
        folder.mkdir(parents=True)
        for jar in ("lockstep-agent.jar", "hooks.jar"):
            (folder / jar).hardlink_to(self.out / "jars" / jar)
        cache = self.controls / f"{game}--{domain}--{case}.observation"
        try:
            row = atlas.run(mutant, case, folder, game=game, domain=domain, control=cache if cache.is_file() else None)
        except (OSError, ValueError, RuntimeError) as error:
            row = dict(game=game, domain=domain, case=case, mutant=mutant, status="inconclusive", reason=str(error))
        if str(row.get("reason", "")).endswith("before a control observation"):
            (self.controls / f"{game}--{domain}--{case}.failed").write_text(row["reason"] + "\n")
        control = folder / "control/observation"
        if not cache.is_file() and control.is_file() and row.get("control") == row.get("expected"):
            shutil.copy(control, cache)
        prune(folder)
        with self.lock:
            self.done[key] = row
            with self.rows_path.open("a") as rows:
                rows.write(json.dumps(row) + "\n")
        print(json.dumps({k: row.get(k) for k in ("mutant", "game", "domain", "case", "status")}), flush=True)
        return row

    def sweep(self, item):
        mutant, game, domain, default, klass = item
        names = [default] if self.names == ["default"] else self.names or atlas_lazuli.ordered(mutant, default, atlas_lazuli.cases(atlas.ROOT, game, domain),
                                                   min(LIMIT.get((game, domain), 9999), self.limit or 9999))
        rows, activated = [], 0
        for case in names:
            if self.broken(game, domain, case) and (mutant, game, domain, case) not in self.done:
                continue  # its unmodified control fails: no evidence either way
            row = self.one(mutant, game, domain, case)
            rows.append(row)
            activated += bool(row.get("activation"))
            if row["status"] == "detected":
                break
            if mutant in atlas_lazuli.NORMALIZED and activated >= 3:
                break
            failed = [r for r in rows if not str(r.get("reason", "")).endswith("before a control observation")]
            if len(failed) >= 3 and all(r["status"] == "inconclusive" for r in failed[-3:]):
                break  # a broken arm, not evidence: stop and report it
        return summarize(item, rows, len(names))


def prune(folder):
    for path in sorted(folder.rglob("*"), key=lambda p: len(p.parts), reverse=True):
        if path.is_file() and not KEEP.search(path.name) or path.is_file() and path.stat().st_size > 8 << 20:
            path.unlink()
        elif path.is_dir() and not any(path.iterdir()):
            path.rmdir()


def summarize(item, rows, planned):
    mutant, game, domain, default, klass = item
    usable = [r for r in rows if not str(r.get("reason", "")).endswith("before a control observation")]
    rows = usable or rows
    detected = [r for r in rows if r["status"] == "detected"]
    active = [r for r in rows if r.get("activation")]
    if detected:
        status = "detected"
    elif active and any(r["status"] == "survived" for r in rows):
        status = "survived"
    elif all(r["status"] == "not-exercised" for r in rows):
        status = "not-activated"
    else:
        status = "inconclusive"
    first = detected[0] if detected else (active[0] if active else rows[0])
    return dict(mutant=mutant, game=game, domain=domain, defect_class=klass, status=status,
                case=first["case"], cases_run=len(rows), cases_planned=planned, activated=len(active),
                survived=sum(r["status"] == "survived" for r in rows),
                not_exercised=sum(r["status"] == "not-exercised" for r in rows),
                inconclusive=sum(r["status"] == "inconclusive" for r in rows),
                activation=(active[0]["activation"] if active else None), first=first.get("first"),
                reason=first.get("reason"), next_observation=observation(mutant))


def write(out, summaries):
    summaries = sorted(summaries, key=lambda s: (s["game"], s["domain"], s["mutant"]))
    (out / "sweep.json").write_text(json.dumps({"schema": "worldline.sensitivity.sweep.v1",
                                                "defects": summaries}, indent=2) + "\n")
    cols = ("game", "domain", "mutant", "defect_class", "status", "case", "cases_run", "cases_planned",
            "activated", "survived", "not_exercised", "inconclusive")
    lines = ["\t".join(cols)] + ["\t".join(str(s[c]) for c in cols) for s in summaries]
    (out / "sweep.tsv").write_text("\n".join(lines) + "\n")
    per = defaultdict(lambda: defaultdict(int))
    for s in summaries:
        per[(s["game"], s["domain"])][s["status"]] += 1
    table = ["game\tdomain\tdefects\tdetected\tsurvived\tnot-activated\tinconclusive"]
    for (game, domain), counts in sorted(per.items()):
        total = sum(counts.values())
        table.append("\t".join(map(str, (game, domain, total, counts["detected"], counts["survived"],
                                          counts["not-activated"], counts["inconclusive"]))))
    (out / "domains.tsv").write_text("\n".join(table) + "\n")


def merge(out, work, folders):
    """Summaries of the selected defects from rows recorded by several campaigns (each case once)."""
    rows = {}
    for folder in folders:
        for line in (folder / "rows.jsonl").read_text().splitlines():
            row = json.loads(line)
            rows.setdefault((row["mutant"], row["game"], row["domain"]), {})[row["case"]] = row
    summaries = []
    for item in work:
        found = rows.get(item[:3])
        if found:
            ordered = sorted(found.values(), key=lambda r: r["status"] != "detected")
            summaries.append(summarize(item, ordered, len(found)))
    write(out, summaries)
    print(f"merged {len(summaries)} of {len(work)} defects into {out}")
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, required=True, help="campaign directory (resumes when it exists)")
    parser.add_argument("--game", choices=["b1.7.3", "1.2.5"])
    parser.add_argument("--domain")
    parser.add_argument("--mutant", help="regular expression over mutant names")
    parser.add_argument("--case", action="append", help="run only these cases (verification of a new case); 'default' runs each defect's default case")
    parser.add_argument("--limit", type=int, help="at most this many cases per defect (default: every case)")
    parser.add_argument("--shard", default="0/1", help="K/N: this process takes every Nth defect")
    parser.add_argument("--jobs", type=int, default=1, help="domains swept at once (1..8)")
    parser.add_argument("--list", action="store_true", help="print the selected defects and exit")
    parser.add_argument("--merge", type=Path, nargs="+", help="campaign directories whose rows.jsonl to combine into --out")
    args = parser.parse_args()
    k, n = (int(x) for x in args.shard.split("/"))
    work = [i for i in items() if (not args.game or i[1] == args.game) and (not args.domain or i[2] == args.domain)
            and (not args.mutant or re.search(args.mutant, i[0]))]
    work = sorted(work, key=lambda i: (i[2], i[1], i[0]))[k::n]
    if args.list:
        for item in work:
            print("\t".join(item))
        return 0
    out = args.out if args.out.is_absolute() else atlas.ROOT / args.out
    out.mkdir(parents=True, exist_ok=True)
    if args.merge:
        return merge(out, work, args.merge)
    campaign = Campaign(out, args.case, args.limit)
    locks = defaultdict(threading.Lock)
    summaries = []

    def task(item):
        with locks["lockstep" if item[2] == "lighting" else item[2]]:
            return campaign.sweep(item)

    with ThreadPoolExecutor(max_workers=max(1, min(args.jobs, 8))) as pool:
        for future in as_completed([pool.submit(task, item) for item in work]):
            summaries.append(future.result())
            write(out, summaries)
    write(out, summaries)
    print(f"SWEEP_DIR={out}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
