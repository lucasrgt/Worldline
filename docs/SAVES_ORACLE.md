# Save-format oracle (Milestone M5)

The save-format oracle drives the official Minecraft Beta 1.7.3 dedicated server world and
persistence classes headlessly with seeded randomness, no wall clock influence on simulation, and
no network or worker threads, then hashes and extracts value-free NBT schemas from every file in
the resulting world directory. Lazuli implements Beta 1.7.3 persistence against the frozen
`saves-digest 1` evidence and `saves-schema 1` specifications produced here.

```text
java tools/harness/saves/SavesOracle.java verify                  # run all 4 cases x 4 processes
java tools/harness/saves/SavesOracle.java freeze                  # regenerate frozen evidence
java tools/harness/saves/SavesOracle.java fresh-world             # run one case x 4 processes
java tools/harness/saves/SavesOracle.java scripted-world          # run one case x 4 processes
java tools/harness/saves/SavesOracle.java roundtrip-reload        # runs Case 2 then Case 3
java tools/harness/saves/SavesOracle.java autosave-unload-reload  # run one case x 4 processes
```

Every command runs each case in **4 separate JVM processes**: two mapped processes
(`MappedSavesMain`, compiled against the RetroMCP-recompiled server in
`local/workspaces/b1.7.3/minecraft_server/bin`) and two official processes (`OfficialSavesMain`,
compiled against the untouched official server JAR pinned by
`artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is checked before every run).
All 4 processes must produce byte-identical `saves-digest 1` outputs, byte-identical schema
listings, and (for Case 3) a byte-identical `roundtrip-diff.txt`; any divergence fails hard.

`SavesOracle.java` is a standalone JEP 330 single-file entry point compatible with JDK 21.0.13
with zero extra JVM flags. It compiles the launcher, mapped twin, official twin, and pure-JDK
inspector into `.worldline/saves/classes/` (`-Xlint:all -Werror`), extracts non-class resources
from the official JAR for the mapped twin, and delegates to `SavesRunner`.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/saves/SavesOracle.java` | Standalone JDK 21 JEP 330 entry point and builder |
| `tools/harness/saves/launcher/` | `SavesLauncher` and ASM `SavesRewriter` (`new Random()` seeding) |
| `tools/harness/saves/common/` | Name-independent `SavesGame`, `SavesRandom`, `SavesSeeds`, `SavesCases`, `SavesDriver`, `SavesRegionScan` |
| `tools/harness/saves/mapped/` | RetroMCP-mapped `MappedSavesGame`, `MappedSavesWorldOps`, `MappedSavesNet`, `MappedSavesMain` |
| `tools/harness/saves/official/` | Untouched-JAR `OfficialSavesGame`, `OfficialSavesWorldOps`, `OfficialSavesNet`, `OfficialSavesMain` |
| `tools/harness/saves/inspector/` | Standalone Beta 1.7.3 `NbtModel`, `NbtCodec`, `RegionInspector`, `SchemaCollector`, `WorldDigest`, `RoundTripDiff`, `SavesEvidence`, `SavesRunner` |
| `tools/harness/saves/evidence/` | Committed frozen `.digest` files, `roundtrip-diff.txt`, and `schemas/*.schema` |

No official JARs, class files, decompiled sources, or game-produced save binaries (`level.dat`,
`*.mcr`, `players/*.dat`, `session.lock`) are ever committed; all scratch runs live under the
gitignored `.worldline/saves/` directory.

## Deterministic configuration and cases

All cases share fixed seeds (`WORLD_SEED=17320110707`, `RAND_SEED=17320110701`,
`DIST_SEED=17320110702`, `MATH_SEED=17320110703`, `ENTITY_SEED=17320110704`,
`CONTAINER_SEED=17320110705`), `server.properties` with `view-distance=3` (the minimum vanilla
`PlayerManager` radius, giving a 7x7 player chunk window), `difficultySetting=1`,
`spawnPeacefulMobs=true`, and `setAllowedSpawnTypes(false, false)` (keeping scripted mobs alive
without uncontrolled natural spawns).

### Case 1: `fresh-world`

Creates an Overworld (`WorldServer`, dimension `0`), preloads a 5x5 chunk area (`-32..32` step 16)
around the generated spawn point with lighting drained, runs `saveWorld(true, null)`, and closes
`RegionFileCache`. Produces `session.lock`, `level.dat` (no `level.dat_old` on a single save),
`region/r.0.0.mcr` (28 chunks: 25 preloaded plus 3 touched by `generateSpawnPoint`), and empty
`data/` and `players/` directories.

### Case 2: `scripted-world`

Creates both the Overworld (`WorldServer`, dim `0`) and the Nether (`WorldServerMulti`, dim `-1`)
sharing one `SaveOldDir`, preloads Overworld chunks `[-2..1] x [-2..1]` and Nether chunks
`[-1..0] x [-1..0]` (covering all 4 region quadrants `r.-1.-1.mcr`, `r.-1.0.mcr`, `r.0.-1.mcr`,
`r.0.0.mcr` in both dimensions), sets Overworld time to `18000`, builds flat platforms, places
scripted blocks, TileEntities, Entities, and a logged-in player, drains lighting in both
dimensions, and saves in vanilla `MinecraftServer` order (`savePlayerStates()`,
`overworld.saveWorld(true, null)`, `nether.saveWorld(true, null)`, `RegionFileCache.func_22122_a()`).

Explicit edge cases covered in `scripted-world`:

- **Negative coordinates**: blocks at `(-1, 70, -1)`, `(-16, 70, -16)` (red wool), `(-17, 70, -17)`
  (blue wool), `(-17, 70, -16)` (gold block); empty Chest at `(-2, 81, -2)`; dropped Item at
  `(-1.5, 81.5, -1.5)`; player `"tester"` at `(-3.25, 81.0, 4.75)` with bed spawn `(-4, 81, 4)`;
  Nether blocks/items at `(-1, 64, -1)` and `(-2.5, 65.5, -2.5)`; negative region files
  `r.-1.-1.mcr`, `r.-1.0.mcr`, `r.0.-1.mcr` in both Overworld and `DIM-1`.
- **Chunk borders**: `(15, 70, 0)` and `(16, 70, 0)` across `x=15|16`; `(0, 70, -1)` and
  `(0, 70, 0)` across `z=-1|0`; `(-1, 70, 0)` across `x=-1|0`; Nether `(0, 64, 0)` / `(-1, 64, -1)`.
- **Height extremes (`Y=0` and `Y=127`)**: Overworld `(2, 0, 2)` obsidian, `(2, 127, 2)` glowstone,
  `(-1, 0, -1)` diamond block, `(-1, 127, -1)` lapis block; Nether `(1, 0, 1)` obsidian,
  `(1, 127, 1)` glowstone.
- **TileEntities**:
  - `Chest` at `(2, 81, 2)`: sparse inventory with empty slots, stack size at 64 (`Cobblestone x64`
    in slot 0, `Lapis Dye (351, dmg=4) x64` in slot 13), item damage values (`Iron Pickaxe dmg=42`
    in slot 2, `Red Wool (35, dmg=14) x16` in slot 5, `Diamond Sword dmg=100` in boundary slot 26);
    plus empty `Chest` at `(-2, 81, -2)` (exercising empty `Items` list wire type `TAG_Byte`) and
    Nether `Chest` at `(2, 65, 2)` (`Glowstone Dust x64`, damaged `Flint & Steel dmg=11`).
  - `Furnace`: active lit furnace (`id=62`) at `(4, 81, 2)` with input (`Iron Ore x12`), fuel
    (`Coal x8`), output (`Iron Ingot x3`), `BurnTime=1200`, `CookTime=135`; plus idle furnace
    (`id=61`) at `(4, 81, 4)` with empty fuel/output slots.
  - `Sign`: standing sign at `(6, 81, 2)` with empty lines and an exact 15-character max-length
    line (`["", "123456789012345", "", "Worldline M5"]`); second standing sign at `(7, 81, 2)` with
    a 20-character line (`["ABCDEFGHIJKLMNOPQRST", "", "Over-15 test", ""]`) to test Beta 1.7.3's
    on-load truncation in Case 3.
  - `MobSpawner` at `(8, 81, 2)`: `EntityId="Skeleton"`, `Delay=140`.
  - Additional persistent Beta 1.7.3 TileEntities: `Trap` (Dispenser at `(10, 81, 2)` with sparse
    slots 0 and 8), `Music` (Note Block at `(10, 81, 4)` with `note=12`), `RecordPlayer` (Jukebox
    at `(10, 81, 6)` with `Record=2256`).
- **Entities**:
  - `Item`: damaged Diamond Pickaxe (`dmg=15, age=25, pickup=10`) at `(2.5, 81.5, 6.5)`,
    Cobblestone x64 (`age=12, pickup=5`) at `(-1.5, 81.5, -1.5)`, and Nether Netherrack x32 at
    `(-2.5, 65.5, -2.5)`.
  - `Arrow`: `(4.5, 81.5, 6.5)` with motion `(0.4, 0.1, -0.2)`, `player=true`, `shake=2`.
  - `Minecart`: all three Beta 1.7.3 variants — rideable (`Type=0`), chest (`Type=1` with sparse
    `Items` including stack of 64 and damaged Iron Sword), and furnace (`Type=2` with `Fuel=900`,
    `PushX=0.25`, `PushZ=-0.15`).
  - Mobs: saddled `Pig` (`Health=8`), `Skeleton` (`Health=16`), `Zombie` (`Health=18`), and Nether
    `PigZombie` (`Health=20`).
- **Player (`players/tester.dat`)**: saved via `ServerConfigurationManager.savePlayerStates()` ->
  `PlayerNBTManager.writePlayerData`: sparse main inventory (slots 0, 2, 8, 35 with empty gaps,
  damaged Iron Pickaxe `dmg=73`, Blue Wool `dmg=11`, stacks of 64), sparse armor slots (boots slot
  100 `dmg=12`, empty leggings slot 101, diamond chestplate slot 102 `dmg=55`, leather helmet slot
  103 `dmg=5`), health `17`, fallDistance `1.5`, position, motion, rotation, and bed spawn
  (`SpawnX=-4, SpawnY=81, SpawnZ=4`).

### Case 3: `roundtrip-reload`

Copies each twin run's own Case 2 `world/` directory into a fresh run directory and launches a
**brand-new JVM process** with fresh server instances (`WorldServer` + `WorldServerMulti`), scans
every present chunk from `region/*.mcr` and `DIM-1/region/*.mcr` in sorted `(cx, cz)` order, loads
each chunk via `ChunkProviderServer.loadChunk`, marks it modified via `Chunk.setChunkModified()`
(required because `Chunk.needsSaving(true)` otherwise skips unmodified loaded chunks), reloads and
logs in `"tester"` via `readPlayerDataFromFile` + `playerLoggedIn`, and saves cleanly in identical
order. `RoundTripDiff` compares Case 2 and Case 3 across every file, region, chunk, and NBT tag.

### Case 4: `autosave-unload-reload`

Creates an Overworld, preloads spawn chunks (`-32..32`), places an active smelting Furnace and
logged-in player `"anchor"` (without armor or bed spawn, exercising optional player fields) near
spawn, and preloads a distant 2x2 chunk patch at `(farCx..farCx+1, farCz..farCz+1)` where
`farCx = (spawnX >> 4) + 12` (192 blocks from spawn, outside `ChunkProviderServer.func_374_c`'s
128-block spawn unload guard) populated with a Chest, Sign, Pig, and dropped Item:

1. Ticks **45 ticks**, naturally triggering vanilla tick-40 autosave (`World.autosavePeriod = 40`,
   `saveWorld(false, null)` — which saves `level.dat` and the first 24 modified chunks into
   `region/r.0.0.mcr` sectors `2..25`). Verifies `world/level.dat` exists on disk.
2. Queues all 4 distant chunks for unload via `func_374_c`, ticks 1 tick (running
   `ChunkProviderServer.func_361_a()` -> `onChunkUnload()` -> `saveChunk()` into sectors `26..29`),
   and asserts `!chunkExists(farCx, farCz)`.
3. Reloads `(farCx, farCz)` from disk via `loadChunk`, asserts `chunkExists(farCx, farCz)`, places
   a Gold Block inside the reloaded chunk, ticks 4 more ticks (50 ticks total), and saves cleanly
   (rotating tick-40 `level.dat` to `level.dat_old`, rewriting `(15, 16)` in place at sector `29`,
   and saving remaining chunks into sectors `30..56`).

## Digest format (`saves-digest 1`)

Lines are UTF-8 separated by `\n`, sorted by normalized `/` relative path:

```text
saves-digest 1
case <case-name>
dirs <dir-count>
files <file-count>
chunks <present-chunk-count>
dir <rel-dir>
...
file <rel-path> category=<cat> size=<bytes> raw_mode=<mode> raw_sha256=<hex> nbt_sha256=<hex|->
chunk <cx> <cz> sector=<off> count=<n> ts=<normalized|zero> comp=<1|2> comp_len=<bytes> comp_sha256=<hex> nbt_sha256=<hex>
...
end <total-line-count>
```

### File categories and raw-byte modes

| Category | Paths | `raw_mode` | `nbt_sha256` |
| --- | --- | --- | --- |
| `session.lock` | `session.lock` | `normalized(session.lock)` (8B positive BE long verified, zeroed) | `-` |
| `level.dat` | `level.dat`, `level.dat_old` | `normalized(Data.LastPlayed)` (verified GZIP + lossless wire parse; `Data.LastPlayed` zeroed in wire order and re-gzipped) | Canonical NBT SHA-256 with `Data.LastPlayed=0` |
| `player.dat` | `players/*.dat` | `exact` (exact on-disk GZIP bytes!) | Canonical NBT SHA-256 (unmodified) |
| `region` | `region/r.*.mcr`, `DIM-1/region/r.*.mcr` | `normalized(region-timestamps)` (4096B alignment + `ts > 0` iff present verified; Sector 1 bytes `4096..8191` zeroed) | `-` (per-chunk on following `chunk` lines) |
| `data` | `data/*.dat` | `exact` (auto-detects GZIP vs uncompressed NBT such as `idcounts.dat`) | Canonical NBT SHA-256 |

### Canonical NBT encoding

1. Every parsed NBT stream is first verified lossless against raw wire bytes
   (`Arrays.equals(decompressed, parsed.encode(false))`) with zero trailing bytes allowed.
2. Canonical encoding serializes the root named tag (`[type:u8][name:writeUTF][payload]`) with:
   - `TAG_Compound (10)`: entries sorted lexicographically by key (`String.compareTo`), terminated
     by `TAG_End (0)`.
   - `TAG_List (9)`: exact `elementType` byte preserved verbatim (including `1 = TAG_Byte` for
     empty Beta 1.7.3 lists), 4-byte BE count, elements in exact list order.
   - `TAG_Float (5)` / `TAG_Double (6)`: raw IEEE-754 bit patterns (`floatToRawIntBits` /
     `doubleToRawLongBits`), preserving signed zeros and NaN payloads.
   - `TAG_String (8)`: Java Modified UTF-8 (`DataOutput.writeUTF`), matching `NBTTagString`.
   - `TAG_Byte (1)`, `TAG_Short (2)`, `TAG_Int (3)`, `TAG_Long (4)`, `TAG_Byte_Array (7)`: exact
     big-endian Beta 1.7.3 wire encoding.

## Schema listings (`saves-schema 1`)

Readable, **value-free** NBT specifications committed under `tools/harness/saves/evidence/schemas/`:

```text
# saves-schema 1
# target: <target>
<key-path> <tag-type>[ (empty:<empty-list-elem-type>)][ (optional)]
```

- Only key paths and exact NBT tag types are recorded — never runtime values.
- `(empty:TAG_Byte)` documents that empty instances of that list were observed with wire element
  type `TAG_Byte (1)`.
- `(optional)` marks paths present in some observed instances of that target and absent in others
  (e.g. `Data.Player` in `level.dat`, `SpawnX/Y/Z` in `player.dat`, `Items`/`Fuel`/`PushX`/`PushZ`
  in `entity-Minecart`, `Items[].*` in `tile-Chest` due to the empty chest).

### Committed schema files (17 total)

| File | Scope |
| --- | --- |
| `level.dat.schema` | `level.dat` and `level.dat_old` (`Data.*` including optional `Data.Player.*`) |
| `player.dat.schema` | `players/*.dat` (`EntityPlayer` + `InventoryPlayer` slots 0..35 & 100..103 + optional bed spawn) |
| `chunk.schema` | Chunk root (`Level.*`; delegates `Entities[]` and `TileEntities[]` to per-`id` schemas) |
| `tile-Chest.schema` | `TileEntityChest` (`id="Chest"`, empty and populated `Items`) |
| `tile-Furnace.schema` | `TileEntityFurnace` (`id="Furnace"`, `BurnTime`, `CookTime`, `Items`) |
| `tile-Sign.schema` | `TileEntitySign` (`id="Sign"`, `Text1..Text4`) |
| `tile-MobSpawner.schema` | `TileEntityMobSpawner` (`id="MobSpawner"`, `EntityId`, `Delay`) |
| `tile-Trap.schema` | `TileEntityDispenser` (`id="Trap"`, `Items`) |
| `tile-Music.schema` | `TileEntityNote` (`id="Music"`, `note`) |
| `tile-RecordPlayer.schema` | `TileEntityRecordPlayer` (`id="RecordPlayer"`, `Record` written only when `> 0`) |
| `entity-Item.schema` | `EntityItem` (`id="Item"`, `Age`, `Health`, nested `Item` stack) |
| `entity-Arrow.schema` | `EntityArrow` (`id="Arrow"`, tile coords, `inTile`, `inData`, `inGround`, `shake`, `player`) |
| `entity-Minecart.schema` | `EntityMinecart` (`id="Minecart"`, `Type` + optional chest `Items` & furnace `Fuel`/`PushX`/`PushZ`) |
| `entity-Pig.schema` | `EntityPig` (`id="Pig"`, `Saddle`) |
| `entity-Skeleton.schema` | `EntitySkeleton` (`id="Skeleton"`) |
| `entity-Zombie.schema` | `EntityZombie` (`id="Zombie"`) |
| `entity-PigZombie.schema` | `EntityPigZombie` (`id="PigZombie"`, `Anger`) |

### Key Beta 1.7.3 format quirks for Lazuli

- **Empty `TAG_List` element type is `TAG_Byte (1)`**, not `TAG_End (0)` (`NBTTagList.writeTagContents`).
- **Player armor slots** are stored in the same `Inventory` list as main inventory with `Slot`
  bytes `100` (boots), `101` (leggings), `102` (chestplate), `103` (helmet); empty slots are omitted.
- **No entity UUIDs**: Beta 1.7.3 entities do not serialize UUIDs or runtime `entityId`.
- **Players are excluded from chunk `Entities`**: `EntityPlayer` has no `EntityList` mapping so
  `Entity.addEntityID` returns `false`.
- **Region coordinate mapping**: `rx = cx >> 5`, `rz = cz >> 5` (arithmetic right shift / floor div
  by 32); local slot index `(cx & 31) + (cz & 31) * 32` (`-1 & 31 == 31`).
- **Chunk compression**: `RegionFile.getChunkDataOutputStream` always writes compression type `2`
  (zlib / RFC 1950 `DeflaterOutputStream`); `getChunkDataInputStream` also accepts type `1` (gzip).
- **`data/` compression split**: `MapStorage` writes `data/idcounts.dat` as **uncompressed** NBT
  and `data/map_*.dat` as **GZIP-compressed** NBT.

## Determinism hazards and normalizations

Every source of nondeterminism in the Beta 1.7.3 server was audited directly in the decompiled
source and bytecode:

| Hazard | Location | Treatment |
| --- | --- | --- |
| `World.distHashCounter = new Random().nextInt()` | `World` (`dj`) site 0 | Rewritten by `SavesRewriter` -> `DIST_SEED + worldIndex` (`0` Overworld, `1` Nether) |
| `World.rand = new Random()` | `World` (`dj`) site 1 | Rewritten -> `RAND_SEED + worldIndex` |
| `Entity.rand = new Random()` | `Entity` (`lq`) | Rewritten -> `ENTITY_SEED + entityId` |
| `BlockChest` / `BlockFurnace` / `BlockDispenser` RNGs | `e`, `lz`, `pa` | Rewritten -> `CONTAINER_SEED + blockID` |
| `Item.itemRand`, `TileEntityDispenser.dispenserRandom`, `Explosion.ExplosionRNG` | `ej`, `ak`, `kh` | Rewritten -> `CONTAINER_SEED - 1 / -2 / -3` |
| Other no-arg `new Random()` (`MapGenBase`, noise, `Teleporter`, etc.) | Game classes | Rewritten -> `new Random(0)` |
| `Math.random()` (`EntityItem`, `EntityLiving`, etc.) | `java.lang.Math` | JVM-wide holder reseeded to `MATH_SEED` before world creation |
| Static counters (`Entity.nextEntityID`, `NextTickListEntry.nextTickEntryID`) | Static fields | Fresh isolated JVM process per twin run |
| `PlayerNBTManager` session timestamp (`System.currentTimeMillis()`) | `session.lock` (8B BE long) | Verified `> 0` and 8 bytes, normalized to 8 zero bytes in `saves-digest 1` |
| `WorldInfo.LastPlayed = System.currentTimeMillis()` | `level.dat`, `level.dat_old` | Verified `TAG_Long > 0`, normalized to `0L` for both `nbt_sha256` and re-gzipped `raw_sha256` |
| `RegionFile` chunk timestamp `(int)(currentTimeMillis / 1000L)` | `.mcr` Sector 1 (`4096..8191`) | Verified `ts > 0` iff chunk present and `ts == 0` iff absent; Sector 1 zeroed for `raw_sha256`, reported as `ts=normalized` |
| `World.lockTimestamp`, `RegionFile.lastModified` | In-memory only | Never written to disk |
| GZIP / zlib stream headers | `GZIPOutputStream`, `DeflaterOutputStream` | Fixed deterministic headers on JDK 21 (MTIME=0, no wall clock); `players/*.dat` and every chunk `comp_sha256` are exact unnormalized hashes |
| `HashMap` / `HashSet` iteration (`NBTTagCompound`, `Chunk.chunkTileEntityMap`) | Game + JDK | Value-based keys; pinned strictly to JDK 21 (oracle refuses any other feature release) |
| Entity UUIDs | N/A | Absent in Beta 1.7.3 |

## Round-trip stability findings (Case 2 vs Case 3)

Comparing `scripted-world` (Case 2) against cold-reloaded `roundtrip-reload` (Case 3) in
`tools/harness/saves/evidence/roundtrip-diff.txt` (verified identical across all 4 processes) shows
that **7 of 12 files are 100% identical** and reveals **two genuine vanilla Beta 1.7.3 round-trip
non-idempotencies** plus three notable persistence behaviors:

### Stable across round-trip (7 files, 0 differences)

- **`players/tester.dat`**: 100% byte-for-byte identical (raw GZIP bytes and canonical NBT).
- **All 4 Nether region files (`DIM-1/region/r.-1.-1.mcr`, `r.-1.0.mcr`, `r.0.-1.mcr`,
  `r.0.0.mcr`)**: 100% identical normalized raw bytes, sector layout, zlib payloads, and canonical
  NBT — proving chunks whose NBT does not change round-trip bit-identically through `ChunkLoader`,
  `DeflaterOutputStream`, and `RegionFile.write`.
- **`level.dat`** and **`session.lock`**: 100% identical after timestamp normalization.
- **All Overworld terrain, lighting, heightmaps, entities, and TileEntities except Sign 2**:
  identical (`Blocks`, `Data`, `SkyLight`, `BlockLight`, `HeightMap`, `TerrainPopulated`, all
  `Entities`, and `Chest`, `Furnace`, `Sign` 1, `MobSpawner`, `Trap`, `Music`, `RecordPlayer`).

### Genuine vanilla Beta 1.7.3 round-trip differences (5 files)

1. **`WorldServerMulti` `WorldInfo` desynchronization (`level.dat_old` + 51 Overworld chunks)**:
   In Beta 1.7.3, `WorldServerMulti` (`eg`) shares only `MapStorage` (`field_28105_z`) with the
   Overworld, NOT `WorldInfo` (unlike later `DerivedWorldInfo`). When `scripted-world` saves
   Overworld (`SpawnX=60, SpawnZ=66, Time=18000, Data.Player`) and then Nether (`SpawnX=42,
   SpawnZ=55, Time=0`, no player), Nether overwrites `level.dat` and pushes Overworld's `WorldInfo`
   into `level.dat_old`. On Case 3 reload, both dimensions load `level.dat` (Nether's `WorldInfo`),
   so Overworld's `SpawnX/Z` and `Time` reset (`60->42`, `66->55`, `18000->0`), changing
   `level.dat_old` and rewriting `Level.LastUpdate: 18000 -> 0` in all 51 Overworld chunks.
2. **`TileEntitySign.readFromNBT` 15-character truncation (`region/r.0.0.mcr`, chunk `0 0`)**:
   `TileEntitySign.writeToNBT` writes strings of any length, so Sign 2 at `(7, 81, 2)` wrote
   `Text1 = "ABCDEFGHIJKLMNOPQRST"` (20 chars) in Case 2. On reload in Case 3,
   `TileEntitySign.readFromNBT` truncates any line longer than 15 characters via `substring(0, 15)`,
   so re-saving produces `Level.TileEntities[5].Text1 = "ABCDEFGHIJKLMNO"` (and shrinks chunk
   `(0, 0)`'s zlib payload from `3805` to `3797` bytes in place at sector `2`). Sign 1 (exact 15
   characters and empty lines) round-trips unchanged.

### Additional persistence behaviors documented from Beta 1.7.3

- **`Data.SizeOnDisk` lags by one save**: `World.saveWorld()` calls `saveLevel()` *before*
  `chunkProvider.saveChunks()`, which is what adds `RegionFile.getSizeDelta()` to `SizeOnDisk`.
  Consequently `SizeOnDisk` is `0` on a world's first save and only appears on subsequent saves
  (which is why `MinecraftServer.stopServer()`'s loop accidentally saves twice, and why Case 4's
  post-autosave `level.dat` reflects disk growth).
- **In-place sector rewrites retain trailing slack bytes**: When `RegionFile.write` overwrites a
  chunk that fits in its existing sector count (`var6 != 0 && var7 == var8`), it writes
  `4 + 1 + comp_len` bytes without zeroing bytes beyond the new end of payload.
- **Transient fields not stored in NBT**: `EntityItem.delayBeforeCanPickup`,
  `EntityArrow.ticksInGround` / `ticksInAir` / `owner`, and `TileEntityFurnace.currentItemBurnTime`
  (recomputed from slot 1 fuel on load via `getItemBurnTime`) are not serialized.

## Frozen evidence

All frozen evidence files live under `tools/harness/saves/evidence/` and are verified against 4
fresh JVM processes (2 mapped + 2 official) by `java tools/harness/saves/SavesOracle.java verify`:

| Evidence file | Contents | Frozen SHA-256 |
| --- | --- | --- |
| `fresh-world.digest` | Case 1 (3 files, 28 chunks) | `8e28e13c84e0033d5e0326b6086fbb757a8a68e5f18fdf1614d48c118ae22f5e` |
| `scripted-world.digest` | Case 2 (12 files, 55 chunks, Overworld + `DIM-1`) | `39ac6db3ba17c20c7d2d5ba482cbdb36389bebd253bbb5c5610728e41a35dde6` |
| `roundtrip-reload.digest` | Case 3 (12 files, 55 chunks, cold reload + re-save) | `5c493e95b7b98aa2b5ef7211eaadce2982afd95e242a86059bf21327db180082` |
| `autosave-unload-reload.digest` | Case 4 (5 files, 55 chunks, tick-40 autosave + unload + reload) | `a3917cb8f31fce29ba220581bf314a5d8fe583109ee9b22fb5300e87407b4841` |
| `roundtrip-diff.txt` | Case 2 vs Case 3 field-level diff (7 identical, 5 diff) | `a16a4978365e99d2c0492e99999639586ab84f50a6aae3e3c1bfd56da1e3267a` |
| `schemas/*.schema` | 17 value-free `saves-schema 1` specifications | Verified byte-for-byte across 4 processes |
