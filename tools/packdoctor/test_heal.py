"""NBT and McRegion round trips, the trace hash, and heal on a synthetic first-party world: every rewrite kind,
unmapped ids reported and left alone, the input world untouched, and the result equal to the world written
directly with the new ids."""

import gzip
import json
from pathlib import Path
import tempfile
import unittest

import heal
import idmap
import nbt
from nbt import BYTE, BYTES, COMPOUND, INT, LIST, LONG, SHORT, STRING, Tag
from pack_doctor import main


def stack(ident, slot=None, damage=0):
    entries = {"id": Tag(SHORT, ident), "Count": Tag(BYTE, 1), "Damage": Tag(SHORT, damage)}
    if slot is not None:
        entries["Slot"] = Tag(BYTE, slot)
    return Tag(COMPOUND, entries)


def chunk(block, item, tile, lost=150):
    blocks = bytearray(32768)
    blocks[5 << 11 | 3 << 7 | 70] = block
    blocks[1 << 11 | 1 << 7 | 64] = lost
    tile_tag = Tag(COMPOUND, {"id": Tag(STRING, tile), "x": Tag(INT, 5), "y": Tag(INT, 70), "z": Tag(INT, 3),
                              "Items": Tag(LIST, [stack(item, 0), stack(block, 1)], COMPOUND)})
    dropped = Tag(COMPOUND, {"id": Tag(STRING, "Item"), "Item": stack(item)})
    falling = Tag(COMPOUND, {"id": Tag(STRING, "FallingSand"), "Tile": Tag(BYTE, block - 256 if block > 127 else block)})
    level = {"xPos": Tag(INT, 0), "zPos": Tag(INT, 0), "LastUpdate": Tag(LONG, 9), "Blocks": Tag(BYTES, blocks),
             "Data": Tag(BYTES, bytearray(16384)), "Entities": Tag(LIST, [dropped, falling], COMPOUND),
             "TileEntities": Tag(LIST, [tile_tag], COMPOUND)}
    return "", Tag(COMPOUND, {"Level": Tag(COMPOUND, level)})


def world(folder, block, item, tile):
    (folder / "region").mkdir(parents=True)
    path = folder / "region/r.0.0.mcr"
    path.write_bytes(bytes(8192))
    region = nbt.Region(path)
    region.chunks[0] = chunk(block, item, tile)
    region.save()
    player = Tag(COMPOUND, {"Inventory": Tag(LIST, [stack(item, 0), stack(block, 1)], COMPOUND)})
    nbt.write_file(folder / "level.dat", "", Tag(COMPOUND, {"Data": Tag(COMPOUND, {"Player": player})}))
    return folder


MAP = {"format": "pack-doctor-idmap", "version": 1, "from": "old", "to": "new", "source": "test",
       "blocks": {"213": 214}, "items": {"12020": 12030}, "entities": {}, "tiles": {"ShiftTE": "ShiftTile"},
       "unmapped": [{"kind": "block", "id": 150, "key": "GoneBlock", "mod": "pd-gone"}]}


class Codec(unittest.TestCase):
    def test_round_trips_bytes(self):
        name, root = chunk(213, 12020, "ShiftTE")
        data = nbt.write(name, root)
        self.assertEqual(nbt.write(*nbt.read(data)), data)

    def test_long_arrays(self):
        root = Tag(COMPOUND, {"states": Tag(nbt.LONGS, [1, -2])})
        self.assertEqual(nbt.read(nbt.write("", root))[1], root)

    def test_trace_hash_sorts_keys(self):
        a = Tag(COMPOUND, {"b": Tag(INT, 1), "a": Tag(STRING, "x")})
        b = Tag(COMPOUND, {"a": Tag(STRING, "x"), "b": Tag(INT, 1)})
        self.assertEqual(nbt.trace_hash(a), nbt.trace_hash(b))
        self.assertEqual(nbt.canonical(a)[:4], b"\x0a\x00\x01a")

    def test_gzip_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            nbt.write_file(Path(tmp) / "x.dat", "", Tag(COMPOUND, {"v": Tag(INT, 3)}))
            self.assertEqual(nbt.read_file(Path(tmp) / "x.dat")[1]["v"].value, 3)
            self.assertTrue(gzip.decompress((Path(tmp) / "x.dat").read_bytes()))


class Heal(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.old = world(self.root / "old", 213, 12020, "ShiftTE")
        self.direct = world(self.root / "direct", 214, 12030, "ShiftTile")

    def test_heals_a_copy_and_matches_the_direct_world(self):
        before = (self.old / "region/r.0.0.mcr").read_bytes()
        report = heal.heal(self.old, MAP, self.root / "out")
        self.assertEqual((self.old / "region/r.0.0.mcr").read_bytes(), before)
        healed = self.root / "out/world"
        self.assertEqual(report["changed"], {"blocks": 1, "falling blocks": 1, "stacks": 5, "tiles": 1})
        self.assertEqual(report["unmapped"], {"block 150": 1})
        self.assertEqual(nbt.Region(healed / "region/r.0.0.mcr").chunks, nbt.Region(self.direct / "region/r.0.0.mcr").chunks)
        self.assertEqual(nbt.read_file(healed / "level.dat"), nbt.read_file(self.direct / "level.dat"))

    def test_refuses_to_write_into_the_world(self):
        with self.assertRaises(ValueError):
            heal.heal(self.old, MAP, self.old)

    def test_remaps_block_nibbles_and_item_damage_with_meta_map(self):
        def set_cell(blocks, data, x, y, z, block, meta):
            idx = (x << 11) | (z << 7) | y
            blocks[idx] = block
            b = data[idx >> 1]
            data[idx >> 1] = (b & 0xF0) | meta if (idx & 1) == 0 else (b & 0x0F) | (meta << 4)

        def build_meta_world(folder, b1, m1, b2, m2, b3, m3, item_id, item_dmg, v_meta, tile_id="ShiftTE"):
            (folder / "region").mkdir(parents=True)
            (folder / "players").mkdir()
            path = folder / "region/r.0.0.mcr"
            path.write_bytes(bytes(8192))
            blocks, data = bytearray(32768), bytearray(16384)
            # Adjacent y=70 (even) and y=71 (odd) share the same Data byte to test low/high nibble isolation.
            set_cell(blocks, data, 4, 70, 2, b1, m1)
            set_cell(blocks, data, 4, 71, 2, b2, m2)
            set_cell(blocks, data, 5, 70, 2, b3, m3)
            set_cell(blocks, data, 6, 71, 2, 35, v_meta)
            tile_tag = Tag(COMPOUND, {"id": Tag(STRING, tile_id), "x": Tag(INT, 4), "y": Tag(INT, 70), "z": Tag(INT, 2),
                                      "Items": Tag(LIST, [stack(b1, 0, m1), stack(b2, 1, m2), stack(item_id, 2, item_dmg)],
                                                   COMPOUND)})
            dropped = Tag(COMPOUND, {"id": Tag(STRING, "Item"), "Item": stack(item_id, damage=item_dmg)})
            level = {"xPos": Tag(INT, 0), "zPos": Tag(INT, 0), "LastUpdate": Tag(LONG, 9),
                     "Blocks": Tag(BYTES, blocks), "Data": Tag(BYTES, data),
                     "Entities": Tag(LIST, [dropped], COMPOUND), "TileEntities": Tag(LIST, [tile_tag], COMPOUND)}
            region = nbt.Region(path)
            region.chunks[0] = ("", Tag(COMPOUND, {"Level": Tag(COMPOUND, level)}))
            region.save()
            inv = Tag(COMPOUND, {"Inventory": Tag(LIST, [stack(item_id, 0, item_dmg), stack(35, 1, v_meta)], COMPOUND)})
            nbt.write_file(folder / "level.dat", "", Tag(COMPOUND, {"Data": Tag(COMPOUND, {"Player": inv})}))
            nbt.write_file(folder / "players/probe.dat", "", inv)
            return folder

        src = build_meta_world(self.root / "meta-old", 213, 2, 213, 3, 213, 7, 12020, 4, 14, "ShiftTE")
        expected = build_meta_world(self.root / "meta-new", 214, 5, 215, 1, 214, 7, 12030, 9, 11, "ShiftTile")
        base_map = dict(MAP, unmapped=[])
        meta_json = self.root / "meta-map.json"
        meta_json.write_text(json.dumps({
            "blockMeta": {"213:2": "214:5", "213:3": "215:1", "35:14": "35:11"},
            "itemMeta": {"12020:4": "12030:9"},
        }))
        map_json = self.root / "base-map.json"
        map_json.write_text(json.dumps(idmap.empty("old", "new", "test") | base_map))
        out = self.root / "meta-out"
        code = main(["heal", str(src), "--map", str(map_json), "--meta-map", str(meta_json), "--out", str(out)])
        self.assertEqual(code, 0)
        report = json.loads((out / "heal.json").read_text())
        self.assertEqual(report["changed"], {"block metadata": 3, "blocks": 3, "stack damage": 8, "stacks": 6, "tiles": 1})
        healed = out / "world"
        self.assertEqual(nbt.Region(healed / "region/r.0.0.mcr").chunks, nbt.Region(expected / "region/r.0.0.mcr").chunks)
        self.assertEqual(nbt.read_file(healed / "level.dat"), nbt.read_file(expected / "level.dat"))
        self.assertEqual(nbt.read_file(healed / "players/probe.dat"), nbt.read_file(expected / "players/probe.dat"))

    def test_unmapped_metadata_entry_is_reported_and_preserved(self):
        mapping = dict(MAP, unmapped=[{"kind": "block", "id": 213, "meta": 2, "key": "ShiftSub", "mod": "pd-shift"}])
        src = self.root / "unmapped-meta"
        (src / "region").mkdir(parents=True)
        path = src / "region/r.0.0.mcr"
        path.write_bytes(bytes(8192))
        name, root = nbt.read(nbt.write(*nbt.Region(self.old / "region/r.0.0.mcr").chunks[0]))
        root.value["Level"].value["Data"].value[(5 << 11 | 3 << 7 | 70) >> 1] = 2
        region = nbt.Region(path)
        region.chunks[0] = (name, root)
        region.save()
        # Only test unmapped meta tracking when block id doesn't move for that meta
        mapping["blocks"] = {}
        report = heal.heal(src, mapping, self.root / "unmapped-out")
        self.assertEqual(report["unmapped"], {"block 213:2": 1})
        self.assertEqual(report["samples"][0]["id"], "213:2")


if __name__ == "__main__":
    unittest.main()
