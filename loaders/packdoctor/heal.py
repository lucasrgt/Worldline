"""pack-doctor heal WORLD --from OLD --to NEW: rewrite a copy of a Beta world from OLD's ids to NEW's. Blocks and
their metadata, item stacks in every inventory (chunks, tile entities, entities, level.dat and player files),
TileEntity and entity ids. Ids the map cannot place are counted and left as they are; nothing is guessed."""

from collections import Counter
import json
from pathlib import Path
import shutil

import nbt

HEAL = "pack-doctor-heal"


def _parse_meta(raw, base_ids):
    """Parse 'id:meta' -> ('newId:newMeta' | 'newMeta' | int) into {(old_id, old_meta_or_none): (new_id, new_meta)}."""
    rules = {}
    for k, v in raw.items():
        id_s, meta_s = str(k).split(":", 1)
        old_id = int(id_s)
        old_meta = None if meta_s == "*" else int(meta_s)
        if isinstance(v, str) and ":" in v:
            new_id_s, new_meta_s = v.split(":", 1)
            new_id, new_meta = int(new_id_s), int(new_meta_s)
        else:
            new_id, new_meta = base_ids.get(old_id, old_id), int(v)
        rules[(old_id, old_meta)] = (new_id, new_meta)
    return rules


class Healer:
    def __init__(self, mapping):
        self.blocks = {int(k): int(v) for k, v in mapping["blocks"].items()}
        self.items = {int(k): int(v) for k, v in mapping["items"].items()}
        self.block_meta = _parse_meta(mapping.get("blockMeta", {}), self.blocks)
        self.item_meta = _parse_meta(mapping.get("itemMeta", {}), self.items)
        self.entities = dict(mapping["entities"])
        self.tiles = dict(mapping["tiles"])
        gone = mapping["unmapped"]
        self.lost_blocks = {r["id"] for r in gone if r["kind"] == "block" and r["id"] is not None and "meta" not in r}
        self.lost_items = {r["id"] for r in gone if r["kind"] == "item" and r["id"] is not None and "meta" not in r}
        self.lost_block_meta = {(r["id"], r["meta"]) for r in gone if r["kind"] == "block" and "meta" in r}
        self.lost_item_meta = {(r["id"], r["meta"]) for r in gone if r["kind"] == "item" and "meta" in r}
        self.lost_names = {r["key"] for r in gone if r["kind"] in ("entity", "tile")}
        self.changed, self.unmapped = Counter(), Counter()
        self.samples = []

    def lost(self, kind, ident, where):
        self.unmapped[f"{kind} {ident}"] += 1
        if len(self.samples) < 50:
            self.samples.append({"kind": kind, "id": str(ident), "at": where})

    def resolve_block(self, ident, meta):
        rule = self.block_meta.get((ident, meta)) or self.block_meta.get((ident, None))
        if rule is not None:
            return rule[0], rule[1] & 15
        return self.blocks.get(ident, ident), meta

    def resolve_item(self, ident, dmg):
        if 0 < ident < 256:
            rule = self.block_meta.get((ident, dmg)) or self.block_meta.get((ident, None))
            if rule is not None:
                return rule[0], rule[1]
            return self.blocks.get(ident, ident), dmg
        rule = self.item_meta.get((ident, dmg)) or self.item_meta.get((ident, None))
        if rule is not None:
            return rule[0], rule[1]
        return self.items.get(ident, ident), dmg

    def stack(self, tag, where):
        ident = tag.value["id"].value
        dmg_tag = tag.value.get("Damage")
        dmg = dmg_tag.value if dmg_tag is not None else 0
        new_id, new_dmg = self.resolve_item(ident, dmg)
        moved = False
        if new_id != ident:
            tag.value["id"].value = new_id
            self.changed["stacks"] += 1
            moved = True
        if new_dmg != dmg:
            if dmg_tag is not None:
                dmg_tag.value = new_dmg
            else:
                tag.value["Damage"] = nbt.Tag(nbt.SHORT, new_dmg)
            self.changed["stack damage"] += 1
            moved = True
        if not moved:
            if 0 < ident < 256 and (ident, dmg) in self.lost_block_meta:
                self.lost("item", f"{ident}:{dmg}", where)
            elif ident >= 256 and (ident, dmg) in self.lost_item_meta:
                self.lost("item", f"{ident}:{dmg}", where)
            elif ident in (self.lost_blocks if 0 < ident < 256 else self.lost_items):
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
            new_id, _ = self.resolve_block(falling.value & 255, 0)
            if new_id != (falling.value & 255):
                falling.value = new_id if new_id < 128 else new_id - 256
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
        data = level.value["Data"].value if "Data" in level.value else None
        cx, cz = level.value["xPos"].value, level.value["zPos"].value
        for index, value in enumerate(blocks):
            meta = 0 if data is None else (data[index >> 1] & 0x0F if (index & 1) == 0 else (data[index >> 1] >> 4) & 0x0F)
            new_id, new_meta = self.resolve_block(value, meta)
            moved = False
            if new_id != value:
                blocks[index] = new_id
                self.changed["blocks"] += 1
                moved = True
            if data is not None and new_meta != meta:
                slot = data[index >> 1]
                data[index >> 1] = (slot & 0xF0) | new_meta if (index & 1) == 0 else (slot & 0x0F) | (new_meta << 4)
                self.changed["block metadata"] += 1
                moved = True
            if not moved:
                if (value, meta) in self.lost_block_meta:
                    where = f"{label} {cx * 16 + (index >> 11)} {index & 127} {cz * 16 + (index >> 7 & 15)}"
                    self.lost("block", f"{value}:{meta}", where)
                elif value in self.lost_blocks:
                    where = f"{label} {cx * 16 + (index >> 11)} {index & 127} {cz * 16 + (index >> 7 & 15)}"
                    self.lost("block", value, where)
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
    meta_map = getattr(args, "meta_map", None)
    if args.map:
        mapping = json.loads(Path(args.map).read_text())
        if mapping.get("format") != idmap.FORMAT:
            raise ValueError(f"{args.map} is not a {idmap.FORMAT} file")
    elif args.old and args.new:
        mapping = static_map(args)
    elif meta_map:
        mapping = idmap.empty(args.old or "old", args.new or "new", "static")
    else:
        raise ValueError("heal requires --from and --to, --map, or --meta-map")
    if meta_map:
        idmap.merge_meta(mapping, json.loads(Path(meta_map).read_text()))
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
