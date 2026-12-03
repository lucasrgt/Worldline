"""pack-doctor heal WORLD --from OLD --to NEW: rewrite a copy of a Beta world from OLD's ids to NEW's. Blocks and
their metadata, item stacks in every inventory (chunks, tile entities, entities, level.dat and player files),
TileEntity and entity ids. Ids the map cannot place are counted and left as they are; nothing is guessed."""

from collections import Counter
import json
from pathlib import Path
import shutil

import nbt

HEAL = "pack-doctor-heal"


class Healer:
    def __init__(self, mapping):
        self.blocks = {int(k): int(v) for k, v in mapping["blocks"].items()}
        self.items = {int(k): int(v) for k, v in mapping["items"].items()}
        self.entities = dict(mapping["entities"])
        self.tiles = dict(mapping["tiles"])
        gone = mapping["unmapped"]
        self.lost_blocks = {r["id"] for r in gone if r["kind"] == "block" and r["id"] is not None}
        self.lost_items = {r["id"] for r in gone if r["kind"] == "item" and r["id"] is not None}
        self.lost_names = {r["key"] for r in gone if r["kind"] in ("entity", "tile")}
        self.changed, self.unmapped = Counter(), Counter()
        self.samples = []

    def lost(self, kind, ident, where):
        self.unmapped[f"{kind} {ident}"] += 1
        if len(self.samples) < 50:
            self.samples.append({"kind": kind, "id": str(ident), "at": where})

    def stack(self, tag, where):
        ident = tag.value["id"].value
        table, lost = (self.blocks, self.lost_blocks) if 0 < ident < 256 else (self.items, self.lost_items)
        if ident in table and table[ident] != ident:
            tag.value["id"].value = table[ident]
            self.changed["stacks"] += 1
        elif ident in lost:
            self.lost("item", ident, where)

    def walk(self, tag, where, kind=""):
        """Rewrite every stack, entity and tile entity id below TAG."""
        if tag.type == nbt.LIST:
            for index, item in enumerate(tag.value):
                self.walk(item, f"{where}[{index}]", kind)
            return
        if tag.type != nbt.COMPOUND:
            return
        entries = tag.value
        ident = entries.get("id")
        if ident is not None and ident.type == nbt.SHORT and "Count" in entries:
            self.stack(tag, where)
        elif ident is not None and ident.type == nbt.STRING and kind:
            table = self.tiles if kind == "tile" else self.entities
            if ident.value in table:
                ident.value = table[ident.value]
                self.changed["tiles" if kind == "tile" else "entities"] += 1
            elif ident.value in self.lost_names:
                self.lost(kind, ident.value, where)
        falling = entries.get("Tile")
        if kind == "entity" and falling is not None and falling.type == nbt.BYTE:
            new = self.blocks.get(falling.value & 255)
            if new is not None:
                falling.value = new if new < 128 else new - 256
                self.changed["falling blocks"] += 1
        for name, child in entries.items():
            if name in ("Entities", "TileEntities"):
                for index, item in enumerate(child.value):
                    self.walk(item, f"{where}.{name}[{index}]", "tile" if name == "TileEntities" else "entity")
            elif child.type in (nbt.LIST, nbt.COMPOUND):
                self.walk(child, f"{where}.{name}", kind if name in ("Item", "Items", "Riding") else "")

    def chunk(self, root, label):
        level = root.value["Level"]
        blocks = level.value["Blocks"].value
        cx, cz = level.value["xPos"].value, level.value["zPos"].value
        for index, value in enumerate(blocks):
            if value in self.blocks and self.blocks[value] != value:
                blocks[index] = self.blocks[value]
                self.changed["blocks"] += 1
            elif value in self.lost_blocks:
                self.lost("block", value, f"{label} {cx * 16 + (index >> 11)} {index & 127} {cz * 16 + (index >> 7 & 15)}")
        self.walk(level, label)


def heal(world, mapping, out):
    """Copy WORLD to OUT/world and rewrite the copy; return the heal report."""
    world, target = Path(world).resolve(strict=True), Path(out).resolve() / "world"
    if target == world or world in target.parents:
        raise ValueError("heal writes a copy: choose an output outside the world")
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(world, target)
    healer = Healer(mapping)
    for dimension, path in nbt.regions(target):
        region = nbt.Region(path)
        for index, (_, root) in sorted(region.chunks.items()):
            healer.chunk(root, f"dim {dimension} {path.name} chunk {index}")
        region.save()
    for path in [target / "level.dat", *sorted((target / "players").glob("*.dat"))]:
        if path.is_file():
            name, root = nbt.read_file(path)
            healer.walk(root, path.name, "")
            nbt.write_file(path, name, root)
    return {"format": HEAL, "version": 1, "world": world.name, "from": mapping["from"], "to": mapping["to"],
            "changed": dict(sorted(healer.changed.items())), "unmapped": dict(sorted(healer.unmapped.items())),
            "samples": healer.samples, "healed": target.name}


def main(args):
    import idmap
    if args.map:
        mapping = json.loads(Path(args.map).read_text())
        if mapping.get("format") != idmap.FORMAT:
            raise ValueError(f"{args.map} is not a {idmap.FORMAT} file")
    else:
        mapping = static_map(args)
    out = Path(args.out).resolve() if args.out else Path(args.world).resolve().parent / (Path(args.world).name + "-healed")
    report = heal(args.world, mapping, out)
    (out / "heal.json").write_text(json.dumps(report, indent=2, sort_keys=True) + "\n")
    print(f"changed {report['changed'] or 'nothing'}; unmapped {report['unmapped'] or 'nothing'}; {out / 'world'}")
    return 3 if report["unmapped"] else 0


def static_map(args):
    from facts import pack_facts
    import idmap
    from pack_diff import registry_changes
    from pack_input import load_pack
    from registry import pack_tables
    old, new = load_pack(args.old, args.base), load_pack(args.new, args.base)
    tables = [pack_tables(p, pack_facts(p))[0] for p in (old, new)]
    moved, vanished, _ = registry_changes(*tables)
    return idmap.from_static(old.name, new.name, moved, vanished)
