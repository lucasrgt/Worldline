"""pack-doctor integrity OLD NEW --base VARIANT: build a corpus world on OLD (every mod block in every metadata
value, every mod item in chests and player inventories, every mod entity), load and save it on NEW and diff it at
the NBT level; then heal the corpus with the runtime ID map and prove it equal to the corpus built on NEW, both
loaded, ticked and saved on NEW."""

from collections import Counter
import json
import shutil
from pathlib import Path
import tempfile

from facts import ROOT, pack_facts
from checkup import check
from findings import finding
import heal
import idmap
from pack_input import load_pack
import nbt
import report_data
import report_page
import runtime
import scripts

VOLATILE = {"LastUpdate", "LastPlayed", "SizeOnDisk"}
# Stable non-falling, non-flowing, non-decaying vanilla blocks and their metadata variants for the corpus.
VANILLA_CORPUS = (
    (1, (0,)), (4, (0,)), (5, (0,)), (17, (0, 1, 2)), (20, (0,)), (24, (0,)),
    (35, tuple(range(16))), (43, (0, 1, 2, 3)), (44, (0, 1, 2, 3)),
    (45, (0,)), (48, (0,)), (49, (0,)), (53, (0, 1, 2, 3)),
    (67, (0, 1, 2, 3)), (87, (0,)), (89, (0,)),
)


def corpus(rows, mods):
    """The same logical inputs on either pack: entries in class order, plus vanilla blocks and metadata."""
    mine = sorted((r for r in rows if r["ns"] in mods), key=lambda r: (r["kind"], r["class"]))
    inputs = scripts.Inputs()
    vanilla_blocks = {r["id"] for r in rows if r["ns"] == "minecraft" and r["kind"] == "block" and r["id"] is not None}
    v_cells = [(vid, meta) for vid, metas in VANILLA_CORPUS if vid in vanilla_blocks for meta in metas]
    if v_cells:
        inputs.place([(-4 - 2 * (idx % 8), 0 if idx < 8 else 10 + 2 * (idx // 8), vid, meta)
                      for idx, (vid, meta) in enumerate(v_cells)])
    blocks = [r for r in mine if r["kind"] == "block"]
    for meta in range(16):
        inputs.place([(2 * i, 2 * meta, r["id"], meta) for i, r in enumerate(blocks)])
    inputs.spawn([r["key"] for r in mine if r["kind"] == "entity"], row=-8)
    v_items = [vid for vid, _ in VANILLA_CORPUS if vid in vanilla_blocks]
    v_meta_items = [(vid, meta) for vid, meta in ((35, 14), (17, 2), (44, 2)) if vid in vanilla_blocks]
    items = [r["id"] for r in mine if r["kind"] == "item"] + [r["id"] for r in blocks] + v_items
    stacks = [(ident, None) for ident in items] + [(vid, meta) for vid, meta in v_meta_items]
    for start in range(0, len(stacks), 36):
        client, _ = inputs.login()
        inputs.pickup_pen(client)
        for ident, damage in stacks[start:start + 36]:
            if damage is None:
                inputs.at(f"chat {client} /give {scripts.PLAYERS[client]} {ident} 1", 2)
            else:
                inputs.at(f"pitem {client} 0 0 0 {ident} 1 {damage}", 2)
        inputs.tick += 45
        inputs.chest(client, 2, -2 - client, range(9, 36))
    inputs.save()
    return inputs


def flatten(tag, path, out):
    if tag.type == nbt.COMPOUND:
        for key, child in tag.value.items():
            if key not in VOLATILE:
                flatten(child, f"{path}.{key}" if path else key, out)
    elif tag.type == nbt.LIST:
        for index, child in enumerate(tag.value):
            flatten(child, f"{path}[{index}]", out)
    else:
        out[path] = bytes(tag.value) if tag.type == nbt.BYTES else tag.value


def world_paths(world):
    """Every NBT value of a saved world as path -> value, by chunk, level.dat and player file."""
    values = {}
    for dimension, path in nbt.regions(world):
        for index, (_, root) in nbt.Region(path).chunks.items():
            level = root.value["Level"].value
            flatten(root, f"dim{dimension}/chunk {level['xPos'].value},{level['zPos'].value}", values)
    for path in [Path(world) / "level.dat", *sorted((Path(world) / "players").glob("*.dat"))]:
        if path.is_file():
            flatten(nbt.read_file(path)[1], path.name, values)
    return values


def differences(left, right):
    a, b = world_paths(left), world_paths(right)
    return sorted(k for k in a.keys() | b.keys() if a.get(k) != b.get(k))


def semantic(world, old_rows, new_rows):
    """What the numeric ids of a world saved on OLD mean on NEW: cells and stacks whose registration changes."""
    def table(rows, kind):
        return {r["id"]: f"{r['ns']}:{r['key']}" for r in rows if r["kind"] == kind and r["id"] is not None}
    old_blocks, new_blocks = table(old_rows, "block"), table(new_rows, "block")
    old_items, new_items = {**old_blocks, **table(old_rows, "item")}, {**new_blocks, **table(new_rows, "item")}
    changes = Counter()

    def note(kind, ident, before, after):
        if before.get(ident) != after.get(ident):
            changes[f"{kind} {ident}: {before.get(ident, 'nothing')} -> {after.get(ident, 'nothing')}"] += 1

    def stacks(tag):
        if tag.type == nbt.COMPOUND:
            ident = tag.value.get("id")
            if ident is not None and ident.type == nbt.SHORT and "Count" in tag.value:
                note("stack", ident.value, old_items, new_items)
            for child in tag.value.values():
                stacks(child)
        elif tag.type == nbt.LIST:
            for child in tag.value:
                stacks(child)

    for _, path in nbt.regions(world):
        for _, (_, root) in nbt.Region(path).chunks.items():
            for value, count in Counter(root.value["Level"].value["Blocks"].value).items():
                if value in old_blocks and old_blocks[value] != new_blocks.get(value):
                    changes[f"cell {value}: {old_blocks[value]} -> {new_blocks.get(value, 'nothing')}"] += count
            stacks(root)
    for path in [Path(world) / "level.dat", *sorted((Path(world) / "players").glob("*.dat"))]:
        if path.is_file():
            stacks(nbt.read_file(path)[1])
    return changes


def summary(paths):
    """Differences grouped by chunk or file and by what they touch: blocks, tile entities, entities, slots."""
    groups = Counter()
    for path in paths:
        scope = path.split(".", 1)[0]
        part = ("blocks" if ".Blocks" in path or ".Data" in path else "tile entity" if "TileEntities" in path
                else "entity" if "Entities" in path else "slot" if "Inventory" in path or "Items" in path else "other")
        groups[f"{scope}: {part}"] += 1
    return groups


def main(args):
    old_pack, new_pack = load_pack(args.old, args.base), load_pack(args.new, args.base)
    out = Path(args.out).resolve() if args.out else Path(tempfile.mkdtemp(prefix="integrity-", dir=ROOT / "local/pack-doctor"))
    out.mkdir(parents=True, exist_ok=True)
    for stale in ("old", "new", "healed"):  # each run directory is new; an earlier integrity run is replaced
        if (out / stale).exists():
            shutil.rmtree(out / stale)
    old = runtime.Runner(old_pack, pack_facts(old_pack), out / "old", 2, inspect=False)
    new = runtime.Runner(new_pack, pack_facts(new_pack), out / "new", 2, inspect=False)
    old_ids, new_ids = runtime.mods_of(old_pack), runtime.mods_of(new_pack)
    head = scripts.header(old_pack.base, 4)
    rows = {}
    for side, runner, ids in (("old", old, old_ids), ("new", new, new_ids)):
        boot = runner.trial(ids, scripts.Inputs().script(head), "boot")
        if not runtime.runtime_checks.booted(boot):
            raise RuntimeError(f"the {side} pack does not boot; run pack-doctor check --runtime on it")
        rows[side] = scripts.registry(boot.lines("r "))
    mapping = idmap.from_runtime(old_pack.name, new_pack.name, rows["old"], rows["new"])
    if getattr(args, "meta_map", None):
        idmap.merge_meta(mapping, json.loads(Path(args.meta_map).read_text()))
    (out / "idmap.json").write_text(json.dumps(mapping, indent=2, sort_keys=True) + "\n")

    def build(runner, ids, side):
        inputs = corpus(rows[side], ids)
        script = inputs.script([l for l in head if not l.startswith("ticks ")] + [f"ticks {inputs.tick + 1}"])
        return runner.trial(ids, script, "corpus").directory / "world"

    def cycle(world, label, runner=new, ids=new_ids):
        """Load WORLD on RUNNER's pack, tick and save."""
        inputs = scripts.Inputs()
        inputs.login()
        inputs.save()
        script = inputs.script([l for l in head if not l.startswith("ticks ")] + [f"ticks {inputs.tick + 1}"])
        return runner.trial(ids, script, label, world).directory / "world"

    old_world, new_world = build(old, old_ids, "old"), build(new, new_ids, "new")
    # The same load and save on OLD separates what the pack change does from what the ticks do.
    lost = differences(cycle(old_world, "old-on-old", old, old_ids), cycle(old_world, "old-on-new"))
    meaning = semantic(old_world, rows["old"], rows["new"])
    healed = heal.heal(old_world, mapping, out / "healed")
    proof = differences(cycle(out / "healed/world", "healed-on-new"), cycle(new_world, "direct-on-new"))
    (out / "heal.json").write_text(json.dumps(healed, indent=2, sort_keys=True) + "\n")
    findings = integrity_findings(mapping, lost, meaning, healed, proof, new_ids)
    detail = (f"{len(lost)} NBT values of the old corpus differ between a load and save on the old and on the new "
              "pack; the healed "
              f"corpus {'equals' if not proof else 'differs from'} the corpus built on the new pack")
    checks = [check("world-integrity", "saves", "Corpus world across the two packs, healed and proven", "runtime",
                    "ran", detail)]
    report = report_data.build(new_pack, "b1.7.3", [], checks, findings)
    report["pack"]["name"] = f"{old_pack.name} -> {new_pack.name}"
    page = report_page.write(out, report, "integrity")
    print(f"old corpus, old vs new pack: {len(lost)} NBT values differ; healed vs direct: "
          f"{'equal' if not proof else f'{len(proof)} values differ'}; {page}")
    return 0 if not proof else 1


def integrity_findings(mapping, lost, meaning, healed, proof, mods):
    out = []
    for change, count in sorted(meaning.items()):
        mod = change.split(": ", 1)[1].split(":", 1)[0]
        out.append(finding("integrity.meaning", "saves", "broken", mod if mod in mods else next(iter(mods), "pack"),
                           f"{change} ({count} in the corpus)", root=f"meaning:{change}", kind="runtime",
                           evidence=["the numeric id saved on the old pack names this registration on the new pack"],
                           repro={"steps": ["Load the old corpus world on the new pack."],
                                  "command": "pack-doctor integrity OLD NEW --base VARIANT"},
                           fix="Heal the world with the id map, or keep the old id."))
    groups = summary(lost)
    owners = sorted({c.split(": ", 1)[1].split(":", 1)[0] for c in meaning} & set(mods)) or ["pack"]
    if lost:
        mod = owners[0]
        out.append(finding("integrity.old-on-new", "saves", "broken", mod,
                           f"a world saved on the old pack changes in {len(lost)} NBT values on the new pack",
                           root="integrity:lost", kind="runtime", evidence=[f"{k}: {v}" for k, v in sorted(groups.items())][:40],
                           repro={"steps": ["Build the corpus world on the old pack.", "Load and save it on the new pack."],
                                  "command": "pack-doctor integrity OLD NEW --base VARIANT"},
                           fix="Ship the id map and heal worlds, or keep the old ids."))
    if healed["unmapped"]:
        out.append(finding("integrity.unmapped", "saves", "warning", owners[0],
                           f"{sum(healed['unmapped'].values())} values have no id in the new pack", root="integrity:unmapped",
                           kind="runtime", evidence=[f"{k}: {v}" for k, v in healed["unmapped"].items()],
                           fix="Heal reports these and leaves them as they are."))
    if proof:
        out.append(finding("integrity.proof", "saves", "broken", owners[0],
                           f"the healed world differs from the world built on the new pack in {len(proof)} values",
                           root="integrity:proof", kind="runtime", evidence=proof[:20],
                           fix="Extend the id map: these values are not covered."))
    return out
