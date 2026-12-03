"""NBT and McRegion round trips, the trace hash, and heal on a synthetic first-party world: every rewrite kind,
unmapped ids reported and left alone, the input world untouched, and the result equal to the world written
directly with the new ids."""

import gzip
from pathlib import Path
import tempfile
import unittest

import heal
import nbt
from nbt import BYTE, BYTES, COMPOUND, INT, LIST, LONG, SHORT, STRING, Tag


def stack(ident, slot=None):
    entries = {"id": Tag(SHORT, ident), "Count": Tag(BYTE, 1), "Damage": Tag(SHORT, 0)}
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


if __name__ == "__main__":
    unittest.main()
