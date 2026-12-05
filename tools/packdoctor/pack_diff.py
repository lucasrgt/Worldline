"""pack-doctor diff OLD NEW: every registration that moved, vanished or collides, the class and config changes
per mod, the OLD-to-NEW id map for heal, and (with --minimize) the smallest pack change that moves an id."""

from hashlib import sha256
import json
from pathlib import Path
import subprocess
import sys

import checkup
from facts import ROOT, pack_facts
from findings import finding, split_site
import idmap
from pack_input import load_pack, minimizer_manifest
from registry import pack_tables
import report_data
import report_page
import triage

HERE = Path(__file__).resolve().parent


def _base_key(mod, row):
    return (mod, row["kind"], row.get("type", row["key"]))


def _group_rows(tables, multi):
    groups = {}
    for mod, entries in tables.items():
        for row in entries:
            base = _base_key(mod, row)
            stem = base + (row["key"],) if base in multi else base
            groups.setdefault(stem, []).append(row)
    return groups


def registry_changes(old_tables, new_tables):
    """(moved, vanished, added) registrations, paired by mod, kind and registered class: a moved row has a new
    numeric id, or a new name for a TileEntity or entity."""
    seen = {}
    for tables in (old_tables, new_tables):
        local = {}
        for mod, entries in tables.items():
            for row in entries:
                base = _base_key(mod, row)
                local[base] = local.get(base, 0) + 1
        for base, n in local.items():
            seen[base] = max(seen.get(base, 0), n)
    multi = {base for base, n in seen.items() if n > 1}
    old_groups, new_groups = _group_rows(old_tables, multi), _group_rows(new_tables, multi)
    moved, vanished, added = [], [], []
    for k in sorted(old_groups.keys() | new_groups.keys()):
        old_rows = list(old_groups.get(k, ()))
        new_rows = list(new_groups.get(k, ()))
        if k[0:3] in multi:
            rem_old = []
            for row in old_rows:
                match = next((i for i, nr in enumerate(new_rows)
                              if (nr["id"], nr["key"]) == (row["id"], row["key"])), None)
                if match is not None:
                    new_rows.pop(match)
                else:
                    rem_old.append(row)
            old_rows = rem_old
        pairs = min(len(old_rows), len(new_rows))
        for i in range(pairs):
            if (old_rows[i]["id"], old_rows[i]["key"]) != (new_rows[i]["id"], new_rows[i]["key"]):
                moved.append((old_rows[i], new_rows[i]))
        vanished.extend(old_rows[pairs:])
        added.extend(new_rows[pairs:])
    return moved, vanished, added


def class_changes(old_pack, new_pack, old_facts, new_facts):
    out = []
    for mod in sorted({m.id for m in old_pack.mods} & {m.id for m in new_pack.mods}):
        a, b = old_pack.mod(mod), new_pack.mod(mod)
        if a.loader or a.sha256 == b.sha256:
            continue
        before = {c for u in old_facts.get(mod, []) for c in u["classes"]}
        after = {c for u in new_facts.get(mod, []) for c in u["classes"]}
        base_a = {o["class"]: o["sha256"] for u in old_facts.get(mod, []) for o in u["overrides"]}
        base_b = {o["class"]: o["sha256"] for u in new_facts.get(mod, []) for o in u["overrides"]}
        edits = sorted(c for c in base_a.keys() | base_b.keys() if base_a.get(c) != base_b.get(c))
        out.append(finding("diff.archive", "class-overlap", "info", mod, "archive changed between the packs",
                           root=f"archive:{mod}:{a.sha256}:{b.sha256}",
                           evidence=[f"{Path(a.archive).name} -> {Path(b.archive).name}",
                                     f"classes added {len(after - before)}, removed {len(before - after)}",
                                     "official classes with new edits: " + (", ".join(edits) or "none")],
                           fix="No action: listed so the registry changes below have their cause."))
    names = sorted(old_pack.config.keys() | new_pack.config.keys())
    for name in names:
        left = old_pack.config_text(name) if name in old_pack.config else None
        right = new_pack.config_text(name) if name in new_pack.config else None
        if left == right:
            continue
        keys = sorted(k for k in (left or {}).keys() | (right or {}).keys() if (left or {}).get(k) != (right or {}).get(k))
        out.append(finding("diff.config", "dependencies", "info", "pack", f"config {name} changed",
                           root=f"config:{name}", evidence=[f"{k}: {(left or {}).get(k, '-')} -> "
                                                            f"{(right or {}).get(k, '-')}" for k in keys],
                           fix="No action: listed so the registry changes have their cause."))
    return out


WORLD_KINDS = ("block", "item", "entity", "tile", "packet", "entity-mp")
SAVED = ("Beta saves store block and item ids by number and tile entities and entities by name, so worlds saved "
         "on the old pack lose or change them")


def registry_findings(moved, vanished):
    out = []
    moved = [(a, b) for a, b in moved if a["kind"] in WORLD_KINDS]
    vanished = [r for r in vanished if r["kind"] in WORLD_KINDS]
    for before, after in moved:
        cls, method = split_site(after["site"])
        renamed = before["key"] != after["key"]
        saved = after["kind"] in ("block", "item") or renamed
        was, now = (before["key"], after["key"]) if renamed else (before["id"], after["id"])
        out.append(finding("diff.id-moved", "registry" if saved else "network", "broken" if saved else "warning",
                           after["mod"], f"{after['kind']} {after['type']} moved from {was} to {now}",
                           root=f"moved:{after['mod']}:{after['kind']}:{after['type']}:{after['key']}:{after['id']}",
                           cls=cls, method=method,
                           evidence=[f"old: {before['key']} {'' if before['id'] is None else before['id']} "
                                     f"({before['how']})",
                                     f"new: {after['key']} {'' if after['id'] is None else after['id']} "
                                     f"({after['how']})",
                                     SAVED if saved else "saves keep entities by name; clients and servers must "
                                     "still agree on the numeric id"],
                           repro={"steps": ["Save a world with this registration on the old pack.",
                                            "Load it on the new pack: the cells and stacks keep the old id."],
                                  "command": "pack-doctor heal WORLD --from OLD --to NEW"},
                           fix="Keep the old id in the new version, or ship the id map so pack-doctor heal can "
                               "rewrite worlds."))
    for row in vanished:
        cls, method = split_site(row["site"])
        out.append(finding("diff.id-vanished", "registry", "broken", row["mod"],
                           f"{row['kind']} {row['key']} ({row['id']}) is gone in the new pack",
                           root=f"vanished:{row['mod']}:{row['kind']}:{row['key']}:{row['id']}",
                           cls=cls, method=method,
                           evidence=["No registration in the new pack matches its class or name."],
                           fix="Keep a placeholder registration, or tell players the blocks and items are lost."))
    return out


def main(args):
    old_pack, new_pack = load_pack(args.old, args.base), load_pack(args.new, args.base)
    vanilla = (Path(args.vanilla).resolve(),) * 2 if getattr(args, "vanilla", None) else None
    old_facts, new_facts = pack_facts(old_pack, vanilla), pack_facts(new_pack, vanilla)
    checkup.mark_providers(old_pack, old_facts)
    checkup.mark_providers(new_pack, new_facts)
    old_tables, _, era = pack_tables(old_pack, old_facts, vanilla)
    new_tables, _, _ = pack_tables(new_pack, new_facts, vanilla)
    moved, vanished, added = registry_changes(old_tables, new_tables)
    findings, mods, checks, _ = checkup.run(new_pack, None, None, vanilla)
    findings = [f for f in findings if f["category"] in ("registry", "network", "recipes")]
    findings += registry_findings(moved, vanished) + class_changes(old_pack, new_pack, old_facts, new_facts)
    checks = [checkup.check("registry-diff", "registry", "Registrations that moved, vanished or collide")]
    out = Path(args.out).resolve() if args.out else ROOT / "local/pack-doctor/diffs" / f"{old_pack.name}-vs-{new_pack.name}"
    mapping = idmap.from_static(old_pack.name, new_pack.name, moved, vanished)
    out.mkdir(parents=True, exist_ok=True)
    (out / "idmap.json").write_text(json.dumps(mapping, indent=2, sort_keys=True) + "\n")
    rules = triage.load_rules(args.suppressions) if getattr(args, "suppressions", None) else ()
    report = report_data.build(new_pack, era, mods, checks, findings, rules=rules)
    report["pack"]["name"] = f"{old_pack.name} -> {new_pack.name}"
    page = report_page.write(out, report, "diff")
    counted = [len([r for r in rows if (r[0] if isinstance(r, tuple) else r)["kind"] in WORLD_KINDS])
               for rows in (moved, vanished, added)]
    print("{} moved, {} vanished, {} added; ".format(*counted) + f"{page}; {out / 'idmap.json'}")
    if args.minimize and moved:
        return minimize(args, old_pack, new_pack, moved[0][1], out)
    return 1 if moved or vanished else 0


def minimize(args, old_pack, new_pack, row, out):
    """Hand the first moved registration to the minimizer: the observation is its registry line."""
    if not args.base:
        raise ValueError("--minimize needs --base VARIANT for the official server run")
    lines = [line for line in (ROOT / "evidence/b1.7.3" / args.base / "server-simulation").glob("*.script")]
    header = [l for l in sorted(lines)[0].read_text().splitlines() if not l.startswith(("@", "#"))]
    script = out / "registry.script"
    script.write_text("\n".join("ticks 1" if l.startswith("ticks ") else l for l in header) + "\n")
    cls = row["key"]
    pattern = rf"r {row['kind']} (\d+) [^ ]+ (?:[^ ]*/)?{cls}"
    command = [sys.executable, str(HERE / "doctor.py"), str(minimizer_manifest(old_pack, out / "old.json")),
               str(minimizer_manifest(new_pack, out / "new.json")), str(Path(args.minimize).resolve()), str(script),
               "--observer", sys.executable, str(HERE / "official_server.py"), args.base, pattern]
    print("minimizing the move of", cls, "with", " ".join(command[-4:]))
    return subprocess.run(command, cwd=ROOT).returncode
