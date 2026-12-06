---
title: Saves
description: The save-format recorder: how the official servers write region, level and player files, the saves-digest and saves-schema formats, and the save cases.
status: stable
since: 2.0
---

# Saves

The save-format oracle drives the official Minecraft Beta 1.7.3 dedicated server world and
persistence classes headlessly through the server's **real** save paths (`ConsoleCommandHandler`
`save-all`, `MinecraftServer.stopServer()`, and `MinecraftServer.doTick()` -> `World.tick()`
in-tick autosave) with seeded randomness, no wall clock influence on simulation, and no network
sockets or worker threads, then hashes and extracts value-free NBT schemas from every file in
the resulting world directory. Lazuli implements Beta 1.7.3 persistence against the frozen
`saves-digest 1`, `saves-index 1`, `saves-roundtrip-diff 1`, and `saves-schema 1` evidence
produced here.

```text
java tools/harness/saves/SavesOracle.java verify                      # run 27 cases x 4 processes
java tools/harness/saves/SavesOracle.java freeze                      # regenerate frozen evidence
java tools/harness/saves/SavesOracle.java coverage                    # JaCoCo 0.8.12 over 32 b1.7.3 classes (set WORLDLINE_SAVES_COVERAGE_TWIN=official|both)
java tools/harness/saves/SavesOracle.java fresh-world                 # save-path=save-all
java tools/harness/saves/SavesOracle.java fresh-world-stop            # save-path=stop
java tools/harness/saves/SavesOracle.java scripted-world              # save-path=save-all
java tools/harness/saves/SavesOracle.java scripted-world-stop         # save-path=stop
java tools/harness/saves/SavesOracle.java roundtrip-reload            # scripted-world -> reload (save-all)
java tools/harness/saves/SavesOracle.java roundtrip-reload-stop       # scripted-world-stop -> reload (stop)
java tools/harness/saves/SavesOracle.java autosave-unload-reload      # save-path=autosave
java tools/harness/saves/SavesOracle.java level-dat-old-missing       # autosave -> missing level.dat fallback
java tools/harness/saves/SavesOracle.java level-dat-old-corrupt       # scripted-stop -> corrupt level.dat fallback
java tools/harness/saves/SavesOracle.java corrupt-region-recovery     # corrupt/truncated .mcr + gzip/sector reuse
java tools/harness/saves/SavesOracle.java chunk-unload-save-reload    # save-path=unload (OW + DIM-1)
java tools/harness/saves/SavesOracle.java nether-regions              # DIM-1 regions + TE/entities/player (stop)
java tools/harness/saves/SavesOracle.java nether-regions-reload       # nether-regions -> cold reload (stop)
java tools/harness/saves/SavesOracle.java multi-player-sessions       # 4 players login/logout/sleep/corrupt .dat
java tools/harness/saves/SavesOracle.java session-lock-contention     # save-path=lock-guard (MinecraftException)
java tools/harness/saves/SavesOracle.java alpha-to-mcregion-convert   # save-path=convert (Alpha -> McRegion)
java tools/harness/saves/SavesOracle.java maps-worldsaveddata         # data/idcounts.dat + data/map_*.dat
java tools/harness/saves/SavesOracle.java maps-worldsaveddata-reload  # maps reload + scale clamp + 16x16 resize
java tools/harness/saves/SavesOracle.java tile-entities-edge-values   # 8 b1.7.3 TileEntities at edge values
java tools/harness/saves/SavesOracle.java tile-entities-edge-reload   # cold reload & guard audit of 8 TEs
java tools/harness/saves/SavesOracle.java level-dat-atomic-swap       # mid-swap level.dat_new + error catches
java tools/harness/saves/SavesOracle.java region-edge-limits          # sector grow/hole reuse + 255-sector limit
java tools/harness/saves/SavesOracle.java region-cache-eviction       # >256 distinct .mcr files -> RegionFileCache eviction
java tools/harness/saves/SavesOracle.java all-entities-roundtrip      # all 23 concrete b1.7.3 entity types (stop)
java tools/harness/saves/SavesOracle.java all-entities-reload         # cold reload & type audit of all 23 entities
java tools/harness/saves/SavesOracle.java nbt-edge-and-guards         # NBTTag* missing/wrong-type/equality + region/file guards
java tools/harness/saves/SavesOracle.java maps-bounds-and-sync        # MapData/MapInfo bounds, icon clamp, dirty-column sync
```

Every command runs each case in **4 separate JVM processes**: two mapped processes
(`MappedSavesMain`, compiled against the RetroMCP-recompiled server in
`local/workspaces/b1.7.3/minecraft_server/bin`) and two official processes (`OfficialSavesMain`,
compiled against the untouched official server JAR pinned by
`artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is checked before every run).
Processes launch in sequential pairs of 2 by default (configurable via `WORLDLINE_SAVES_JOBS=1..2`,
capped at `-Xmx1g` each, with `DISPLAY` and `WAYLAND_DISPLAY` unset). All 4 processes must produce
byte-identical `saves-digest 1` outputs, byte-identical schema listings, and byte-identical
`roundtrip-diff*.txt` reports; any divergence fails hard.

`SavesOracle.java` is a standalone JEP 330 single-file entry point compatible with JDK 21.0.13
with zero extra JVM flags. It compiles the launcher, mapped twin, official twin, and pure-JDK
inspector into `.worldline/saves/classes/` (`-Xlint:all -Werror`), extracts non-class resources
from the official JAR for the mapped twin, and delegates to `SavesRunner`.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/saves/SavesOracle.java` | Standalone JDK 21 JEP 330 entry point and builder |
| `tools/harness/saves/launcher/` | `SavesLauncher` and ASM `SavesRewriter` (`new Random()` seeding) |
| `tools/harness/saves/common/` | Name-independent `SavesGame`, `SavesPersistExt`, `SavesRandom`, `SavesSeeds`, `SavesCases`, `SavesB173*Cases`, `SavesPersistCases`, `SavesUpgradeBlocksSeed`, `SavesFixtures`, `SavesDriver`, `SavesRegionScan`, `SavesMcRegionSeed`, `SavesAlphaSeed`, `SavesCorruptRegionSeed` |
| `tools/harness/saves/mapped/` | RetroMCP-mapped `MappedSavesGame`, `MappedSavesWorldOps`, `MappedSavesGapOps`, `MappedSavesInspectOps`, `MappedSavesPersistOps`, `MappedSavesNbtProbeOps`, `MappedSavesNet`, `MappedSavesMain` |
| `tools/harness/saves/official/` | Untouched-JAR `OfficialSavesGame`, `OfficialSavesWorldOps`, `OfficialSavesGapOps`, `OfficialSavesInspectOps`, `OfficialSavesPersistOps`, `OfficialSavesNbtProbeOps`, `OfficialSavesNet`, `OfficialSavesMain` |
| `tools/harness/saves/inspector/` | Standalone `NbtModel`, `NbtCodec`, `RegionInspector`, `SchemaCollector`, `WorldDigest`, `RoundTripDiff`, `RoundTripDiffSummary`, `SavesEvidence`, `SavesCoverage`, `SavesOfficialCoverage`, `SavesGameVersion`, `SavesRunner` |
| `evidence/b1.7.3/vanilla/saves/` | Committed frozen `.digest` files, `roundtrip-diff*.txt`, `index.txt`, and `schemas/*.schema` |

No official JARs, class files, decompiled sources, or game-produced save binaries (`level.dat`,
`*.mcr`, `players/*.dat`, `session.lock`) are ever committed; all scratch runs live under the
gitignored `.worldline/saves/` directory.

## Beta 1.7.3 real server save paths

Inspection of every caller of `World.saveWorld`, `ServerConfigurationManager.savePlayerStates`,
`IPlayerFileData.writePlayerData`, and `RegionFileCache.func_22122_a` in both the untouched
official JAR and RetroMCP-mapped bytecode confirms that Beta 1.7.3 has **exactly three**
world-saving code paths. Every oracle case invokes one of them directly through the real server
classes (never via a manual harness `saveWorld` loop) and records `save-path=<path>` in both its
`.digest` header and `evidence/index.txt`:

1. **`save-path=save-all`** (`ConsoleCommandHandler.handleCommand` / `mc.a(af)`):
   Invoked by queuing `"save-all"` via `MinecraftServer.addCommand("save-all", server)` and
   draining `MinecraftServer.commandLineParser()`. Logs `CONSOLE: Forcing save..`, calls
   `configManager.savePlayerStates()`, then loops `i = 0 .. worldMngr.length - 1` calling
   `worldMngr[i].saveWorld(true, null)` (Overworld `WorldServer`, then Nether `WorldServerMulti`),
   and logs `CONSOLE: Save complete.`. Does **not** call `WorldServer.func_30006_w()`
   (`RegionFileCache` stays open while the server runs).
2. **`save-path=stop`** (`MinecraftServer.stopServer` / `g()`):
   Invoked by queuing `"stop"` via `addCommand` + `commandLineParser()` (running
   `ConsoleCommandHandler` -> `initiateShutdown()`) followed by private `MinecraftServer.stopServer()`
   via reflection. Logs `Stopping server`, calls `configManager.savePlayerStates()`, then loops
   `i = 0 .. worldMngr.length - 1`: for each non-null entry, calls `saveServerWorld()` (`f()`),
   which *itself* loops `j = 0 .. worldMngr.length - 1` calling `worldMngr[j].saveWorld(true, null)`
   **and** `worldMngr[j].func_30006_w()` (`SaveOldDir.func_22093_e()` -> `RegionFileCache.func_22122_a()`).
   On a 2-world server the exact vanilla execution sequence is:
   `savePlayerStates()` -> Pass 1: `OW.saveWorld`, `OW.closeCache`, `N.saveWorld`, `N.closeCache`
   -> Pass 2: `OW.saveWorld`, `OW.closeCache`, `N.saveWorld`, `N.closeCache`.
3. **`save-path=autosave`** (`MinecraftServer.doTick` / `h()` -> `World.tick` / `dj.h()`):
   In Beta 1.7.3, `MinecraftServer.doTick()` does **not** have a `tickCount % 900 == 0` autosave
   (the only caller of `saveServerWorld()` in Beta 1.7.3 is `stopServer()`; `tickCount % 900` was
   introduced in a later Minecraft version). Instead, in-tick autosave lives in `World.tick()`
   (`World.autosavePeriod = 40`): every tick calls `ChunkProviderServer.func_361_a()` (unloading
   and saving up to 100 queued chunks), and whenever `(worldTime + 1) % 40 == 0` calls
   `this.saveWorld(false, null)` (writing `level.dat` before `worldTime` increments, rotating any
   previous `level.dat` to `level.dat_old`, and saving at most **24** modified chunks per cycle).
   In-tick autosave does not write `players/*.dat`; player files are only written by
   `savePlayerStates()` (`save-all` / `stop`) or `ServerConfigurationManager.playerLoggedOut()`.

A real server reads console commands only in `commandLineParser` at the end of `doTick`, and
neither version has a shutdown hook, so a real `save-all` or `stop` always follows at least one tick
(world tick, entity updates, pending block ticks, the network and tracker tail). The oracle does the
same: `save-all` and `stop` are queued with `addCommand` and run by the `doTick` that follows, and
`stop` then calls `stopServer` as `run()` does once the loop ends. So every `save-all` and `stop`
case saves the state one tick after its fixture was built, and a round-trip reload ticks once more
before its own save.

### Large round-trip diffs

A `roundtrip-diff*.txt` of more than 1,000 lines is not committed whole. `freeze` writes the whole
diff to the gitignored `local/evidence/<game>/vanilla/saves/` and commits a summary in its place
(`RoundTripDiffSummary`):

```text
saves-roundtrip-diff-summary 1
full sha256=<SHA-256 of the whole diff> lines=<line count> local=<path of the whole diff>
<every top-level line of the diff: before, after, file-identical, file-diff, summary>
  count <kind> <tag path with list indices folded to []> [<tag type>] <lines>
```

The `count` lines follow the `file-diff` line they belong to, one per kind (`chunk-diff`,
`tag-value-diff`, `tag-added`, ...) and tag path. `index.txt` keeps the SHA-256 of the whole diff.
`verify` renders the run's diff into a summary and requires it to equal the committed one, which
carries the hash. When the whole diff is present under `local/`, it must also have the committed
hash and equal the run line for line, so a change is reported at its first differing line.

## Deterministic configuration and cases

All cases share fixed seeds (`WORLD_SEED=17320110707`, `RAND_SEED=17320110701`,
`DIST_SEED=17320110702`, `MATH_SEED=17320110703`, `ENTITY_SEED=17320110704`,
`CONTAINER_SEED=17320110705`), `server.properties` with `view-distance=3` (the minimum vanilla
`PlayerManager` radius, giving a 7x7 player chunk window), the spawn settings `startServer` and
`initWorld` read from it (`spawn-monsters` and `spawn-animals` are unset, so both are true:
`difficultySetting=1` (1.2.5: the `difficulty` default, 1), `spawnPeacefulMobs=true`,
`setAllowedSpawnTypes(true, true)`; natural spawning runs in the ticks a case runs), and the standard 2-slot `server.worldMngr` array
(`worldMngr[0]` = `WorldServer` dim `0`, `worldMngr[1]` = `WorldServerMulti` dim `-1` sharing one
`SaveOldDir`), matching `MinecraftServer.initWorld()` even when `allow-nether=false`.

| Case | `save-path` | `allow-nether` | Purpose |
| --- | --- | --- | --- |
| `fresh-world` | `save-all` | `false` | Fresh spawn preload saved via `ConsoleCommandHandler` `save-all` |
| `fresh-world-stop` | `stop` | `false` | Same fresh world shut down via `MinecraftServer.stopServer()` |
| `scripted-world` | `save-all` | `true` | Full Overworld + Nether fixture saved via `save-all` |
| `scripted-world-stop` | `stop` | `true` | Same full fixture shut down via `MinecraftServer.stopServer()` |
| `roundtrip-reload` | `save-all` | `true` | Cold-JVM reload of `scripted-world`, re-saved via `save-all` |
| `roundtrip-reload-stop` | `stop` | `true` | Cold-JVM reload of `scripted-world-stop`, re-saved via `stop` |
| `autosave-unload-reload` | `autosave` | `false` | 200 real `doTick()` ticks: tick-40..200 autosaves, unload/reload, `playerLoggedOut` |
| `level-dat-old-missing` | `save-all` | `false` | Deletes `level.dat` from `autosave-unload-reload`; verifies `level.dat_old` (`Time=159`) fallback |
| `level-dat-old-corrupt` | `save-all` | `true` | Truncates `level.dat` on `scripted-world-stop`; verifies `level.dat_old` (`Time=18001`, spawn `60,66`) fallback |
| `corrupt-region-recovery` | `save-all` | `false` | Corrupt sector/length/comp/zlib/gzip, missing `Level`/`Blocks`, valid GZIP chunk, sector shrink/grow, `<4096B` `.mcr` reinit |
| `chunk-unload-save-reload` | `unload` | `true` | Explicit `func_374_c` + `func_361_a` unload saving dirty OW + `DIM-1` chunks, spawn unload guard, reload without `save-all` |
| `nether-regions` | `stop` | `true` | Real `DIM-1/region/*.mcr` across 4 quadrants with Nether TileEntities, `PigZombie`, `Ghast`, Minecart, `dim=-1` player |
| `nether-regions-reload` | `stop` | `true` | Cold-JVM reload of `nether-regions`, verifying Sign truncation, spawner (`Delay=119`), and `dim=-1` player state |
| `multi-player-sessions` | `save-all` | `true` | 4 players (`alice`, `bob`, `carol`, `dave`) across logout/login, bed wake-up, `dim=-1`, missing & corrupt `.dat` recovery |
| `session-lock-contention` | `lock-guard` | `false` | Overwritten & truncated `session.lock`: `save-all` (`doTick` log+abort), chunk unload, `stopServer`, and truncated lock guards |
| `alpha-to-mcregion-convert` | `convert` | `true` | Real `SaveConverterMcRegion.isOldSaveType` + `converMapToMCRegion` over Alpha base-36 OW + `DIM-1` chunk directories |
| `maps-worldsaveddata` | `save-all` | `true` | `MapStorage`/`MapData`/`ItemMap` creating `data/idcounts.dat`, `map_0.dat`, `map_1.dat` across OW + Nether holders |
| `maps-worldsaveddata-reload` | `save-all` | `true` | Cold reload of maps & `idcounts.dat` (`map_2`), cache hit, missing `map_99`, scale clamp (`9->4`, `-2->0`), `16x16` resize |
| `tile-entities-edge-values` | `stop` | `false` | All 8 vanilla b1.7.3 TileEntities at boundary values (empty/exact/over-15 signs, full/double chests, max/min/idle furnaces, full/empty dispensers, clamped note blocks, jukeboxes, spawners, moving `Piston`) |
| `tile-entities-edge-reload` | `stop` | `false` | Cold-JVM reload of `tile-entities-edge-values`, recording verified post-reload state of all 24 TileEntity fixtures in `guard` lines |
| `level-dat-atomic-swap` | `save-all` | `false` | Synchronous `level.dat_new` inspection mid-swap (with `level.dat` absent), rename cleanup, `RegionFile` unaligned quirk & wrong-location guard |
| `region-edge-limits` | `save-all` | `false` | Sector `1->2`/`3->1` grow & hole reuse plus `RegionFile` 255-sector / 1 MB chunk overflow guard |
| `region-cache-eviction` | `save-all` | `false` | Opens `260` distinct `.mcr` region files through `RegionFileCache` to trigger the `>= 256` eviction & close path |
| `all-entities-roundtrip` | `stop` | `false` | Spawns and persists all 23 instantiable Beta 1.7.3 entity types (including powered `Creeper`, sheared `Sheep`, tamed/angry `Wolf`, `Painting`, `PrimedTnt`, `FallingSand`, `Boat`, `Slime`, `Giant`, `Monster`, `Snowball`) |
| `all-entities-reload` | `stop` | `false` | Cold-JVM reload of `all-entities-roundtrip`, auditing that all 23 concrete entity types survive round-trip |
| `nbt-edge-and-guards` | `save-all` | `false` | `NBTTagCompound.get*` missing/wrong-type defaults, `NBTBase.createTagOfType`/`getTagName`, `NBTTagList`/`NBTTagString` edges, `ChunkFile.compareTo` ties, `SaveFormatOld` directory errors, and `4096<=len<8192` truncated `.mcr` guard |
| `maps-bounds-and-sync` | `save-all` | `false` | `MapData` off-map icon clamping (`±63`), `updateMPMapData` pixel/icon packets, out-of-bounds width/height guards, and `MapInfo` dirty-column sync flush |

### Cases 1 & 1-stop: `fresh-world` (`save-all`) and `fresh-world-stop` (`stop`)

Initializes a fresh server with `allow-nether=false`, preloads a 5x5 Overworld chunk area
(`-32..32` step 16) around the generated spawn point (`60, 64, 66`) with lighting drained, and
saves via `save-all` (`fresh-world`) or `stopServer()` (`fresh-world-stop`). Both produce 5 files
and 28 Overworld chunks: `session.lock`, `region/r.0.0.mcr` (25 preloaded + 3 touched by Overworld
`generateSpawnPoint`), an empty 8192-byte header-only `DIM-1/region/r.0.0.mcr` (created when
`WorldServerMulti`'s `generateSpawnPoint` checks Nether chunks via `McRegionChunkLoader.loadChunk`
without marking them modified), `level.dat` (Nether `WorldInfo`, `SizeOnDisk=0`), and
`level.dat_old` (Overworld `WorldInfo`: `SizeOnDisk=0` under `save-all`, `SizeOnDisk=122880`
under `stopServer()` Pass 2).

### Cases 2 & 2-stop: `scripted-world` (`save-all`) and `scripted-world-stop` (`stop`)

Initializes Overworld and Nether (`allow-nether=true`), preloads Overworld chunks
`[-2..1] x [-2..1]` and Nether chunks `[-1..0] x [-1..0]` (covering all 4 region quadrants
`r.-1.-1.mcr`, `r.-1.0.mcr`, `r.0.-1.mcr`, `r.0.0.mcr` in both dimensions), sets the time to
`18000` the way the console `time set 18000` does (every world, through `World.func_32005_b` /
1.2.5 `advanceTime`, which shifts the pending block ticks with it), builds flat platforms, places scripted blocks, TileEntities, Entities, and logged-in
player `"tester"`, drains lighting in both dimensions, and saves via `save-all` (`scripted-world`)
or `stopServer()` (`scripted-world-stop`).

Explicit edge cases covered in `scripted-world` and `scripted-world-stop`:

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
    on-load truncation in Cases 3 / 3-stop.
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

### Cases 3 & 3-stop: `roundtrip-reload` (`save-all`) and `roundtrip-reload-stop` (`stop`)

Copies each twin run's own Case 2 (`scripted-world` or `scripted-world-stop`) `world/` directory
into a fresh run directory and launches a **brand-new JVM process** with fresh server instances
(`WorldServer` + `WorldServerMulti`), scans every present chunk from `region/*.mcr` and
`DIM-1/region/*.mcr` in sorted `(cx, cz)` order, loads each chunk via
`ChunkProviderServer.loadChunk`, marks it modified via `Chunk.setChunkModified()` (required
because `Chunk.needsSaving(true)` otherwise skips unmodified loaded chunks), reloads and logs in
`"tester"` via `readPlayerDataFromFile` + `playerLoggedIn`, and re-saves using the matching real
save path (`save-all` for `roundtrip-reload`, `stopServer()` for `roundtrip-reload-stop`).
`RoundTripDiff` generates `roundtrip-diff.txt` and `roundtrip-diff-stop.txt`.

### Case 4: `autosave-unload-reload` (`autosave`)

Initializes a fresh server with `allow-nether=false` (so `MinecraftServer.doTick()` ticks only
Overworld and leaves `DIM-1/region/r.0.0.mcr` untouched as an 8192-byte empty header), preloads
spawn chunks (`-32..32`), places an active smelting Furnace and logged-in player `"anchor"`
(without armor or bed spawn, exercising optional player fields) near spawn, and preloads a
distant 2x2 chunk patch at `(farCx..farCx+1, farCz..farCz+1)` where `farCx = (spawnX >> 4) + 12`
(`(15..16, 16..17)`, 192 blocks from spawn, outside `ChunkProviderServer.func_374_c`'s 128-block
spawn unload guard) populated with a Chest, Sign, Pig, and dropped Item. Executes **zero** direct
`saveWorld`, `save-all`, or `stopServer` calls:

1. Runs **45** real `MinecraftServer.doTick()` ticks, triggering tick-40 `World.tick()` autosave
   (`saveWorld(false, null)` -> writes `level.dat` with `Time=39, SizeOnDisk=0` and the first 24
   modified chunks into `region/r.0.0.mcr` sectors `2..25`). Asserts `level.dat` exists and
   `level.dat_old` does not yet exist.
2. Queues all 4 distant chunks for unload via `func_374_c`, runs tick **46** via `doTick()`
   (running `ChunkProviderServer.func_361_a()` -> `onChunkUnload()` -> `saveChunk()` into sectors
   `26..29` with `LastUpdate=45`), and asserts `!chunkExists(farCx, farCz)`.
3. Reloads `(farCx, farCz)` = `(15, 16)` from disk via `loadChunk`, asserts `chunkExists`, places
   a Gold Block (`id=41`) inside the reloaded chunk, and runs **154** more `doTick()` ticks (200
   ticks total, hitting ticks 80, 120, 160, and 200 in-tick autosaves). By tick 200, all 55 chunks
   have been persisted solely by in-tick autosave/unload (tick-200 saves 22 dirty chunks < the
   24-chunk cap, including rewriting `(15, 16)` in place at sector `29` with the Gold Block and
   persisting the Furnace after completing its first smelted Iron Ingot), `level.dat` records
   `Time=199, SizeOnDisk=233472`, and `level.dat_old` holds tick-160's `Time=159, SizeOnDisk=217088`.
4. Disconnects `"anchor"` via real `ServerConfigurationManager.playerLoggedOut()` (`fc.e(dl)`),
   writing `players/anchor.dat` through the player-disconnect path without touching `level.dat` or
   any region file.

### Cases 5–17: Beta 1.7.3 persistence gap cases

1. **`level.dat_old` fallback (`level-dat-old-missing`, `level-dat-old-corrupt`):**
   Exercises both `SaveFormatOld.getWorldInfo()` and `PlayerNBTManager.loadWorldInfo()` when
   `level.dat` is missing (falling back to `autosave-unload-reload`'s `level.dat_old`, `Time=159`),
   when `level.dat` is truncated GZIP (falling back to `scripted-world-stop`'s Overworld
   `level.dat_old`, `Time=18001`, spawn `(60, 64, 66)`), plus empty and double-corrupt directory
   probes returning `null`.
2. **Corrupt/truncated region recovery (`corrupt-region-recovery`):**
   Constructs a deterministic `.mcr` covering every `RegionFile.getChunkDataInputStream()` /
   `McRegionChunkLoader.loadChunk()` / `RegionFile.write()` branch: out-of-range sector header
   `(99 << 8) | 0`, negative/oversized length, unknown compression byte `9`, corrupt zlib payload,
   corrupt GZIP payload, valid type-1 GZIP chunk (preserving marker Gold Block), missing `Level`
   compound, missing `Blocks` array, omitted optional lists (preserving marker Diamond Block),
   non-compound root tag, sector shrink (`2 -> 1` reuse) + multi-sector grow (`1 -> 2`), and a
   truncated `<4096B` region file (`r.1.0.mcr`) cleanly reinitialized to an `8192B` header.
3. **Explicit chunk-unload persistence (`chunk-unload-save-reload`, `save-path=unload`):**
   Queues spawn and distant chunks in Overworld (`(16,16)`, `(17,16)`, `(-16,-16)`) and Nether
   (`(16,16)`) via `ChunkProviderServer.func_374_c()` and ticks once at `worldTime=0 -> 1` (no
   tick-40 autosave, no `save-all`/`stop`): verifies the 128-block spawn unload guard keeps spawn
   loaded while dirty far chunks unload via `func_361_a()` -> `saveChunk()`, reload with blocks,
   `Chest`, `Sign`, and `Pig` intact, and re-unload after modification.
4. **Nether region round-trips (`nether-regions`, `nether-regions-reload`):**
   Populates 6 `DIM-1` chunks across all 4 region quadrants (`r.-1.-1.mcr`..`r.0.0.mcr`) with
   Nether blocks, `Chest` (populated + empty), active `Furnace`, over-15 `Sign`, `MobSpawner`
   (`PigZombie`, `Delay=120 -> 119` on save tick), `Trap`, `Music`, `RecordPlayer`, `PigZombie`,
   `Ghast`, dropped `Item`, chest `Minecart`, and `dim=-1` player `"netherwalker"` (`health=16`,
   `fire=40` unchanged across tick 1 due to `EntityPlayerMP.ticksOfInvuln=60` and packet-driven
   `onUpdateEntity()`), then cold-reloads and re-saves.
5. **Multi-player sessions (`multi-player-sessions`):**
   Drives 4 players (`alice`, `bob`, `carol`, `dave`) across `playerLoggedIn`, `playerLoggedOut`,
   and `readPlayerDataFromFile`: full armor + bed spawn + fire/air/health mutation (`alice`),
   `Sleeping=1` waking cleanly to `sleeping=false sleepTimer=0` at a real bed block on reload
   (`bob`), Nether `dim=-1` without bed spawn (`carol`), and missing + corrupt truncated
   `players/dave.dat` recovery followed by a `Sleeping=1` save (`dave`).
6. **`session.lock` contention (`session-lock-contention`, `save-path=lock-guard`):**
   Overwrites `session.lock` with a competing future timestamp (`oldTs + 60000`) and verifies all
   four vanilla Beta 1.7.3 lock-guard paths:
   - `"save-all"` inside `doTick()` -> `commandLineParser()` throws `MinecraftException`
     (`"The save is being accessed from another location, aborting"`), which `MinecraftServer.doTick()`
     catches and logs as `WARNING: Unexpected exception while parsing console command` while
     aborting the save before dirty blocks reach disk (`DoTickLogged:MinecraftException:...`).
   - Chunk unload inside `doTick()` -> `World.tick()` -> `McRegionChunkLoader.saveChunk()` throws
     uncaught `MinecraftException`.
   - `MinecraftServer.stopServer()` -> `saveServerWorld()` throws uncaught `MinecraftException`.
   - A 4-byte truncated `session.lock` throws uncaught
     `MinecraftException("Failed to check session lock, aborting")`.
7. **Alpha / Beta-1.2 pre-McRegion conversion (`alpha-to-mcregion-convert`, `save-path=convert`):**
   Constructs a deterministic Alpha chunk-directory world (`0/0/c.0.0.dat`, `1r/0/c.-1.0.dat`,
   `0/1r/c.0.-1.dat`, `1r/1r/c.-1.-1.dat`, plus `DIM-1/0/0/c.0.0.dat` and `DIM-1/1r/1r/c.-1.-1.dat`,
   `version=0`, at most 1 chunk per region so `ChunkFile.compareTo`'s region-only tie-break is
   filesystem-independent), runs `SaveConverterMcRegion.isOldSaveType()` and
   `converMapToMCRegion()`, confirms old folders are deleted and `level.dat` upgrades to `19132`,
   then boots the server and verifies converted Overworld/Nether blocks and `Chest` contents.
8. **Maps & `MapStorage` (`maps-worldsaveddata`, `maps-worldsaveddata-reload`):**
   Allocates map IDs (`0`, `1` -> `2` after reload via uncompressed `data/idcounts.dat`), populates
   `data/map_0.dat` and `data/map_1.dat` (exercising `ItemMap` holding in OW + Nether, `MapData`,
   `MapInfo`, `MapCoord`, and `MapStorage.setData` replacement), then cold-reloads with cached
   lookup, missing `map_99`, and edge fixtures (`map_3` scale `9 -> 4` + `16x16 -> 128x128`
   centered resize; `map_4` scale `-2 -> 0`).
9. **Boundary TileEntity NBT round-trips (`tile-entities-edge-values`, `tile-entities-edge-reload`):**
   Round-trips all **8** vanilla Beta 1.7.3 TileEntity types at boundary values and records every
   reloaded state in `guard` lines: `Sign` (4 empty lines, exact 1/14/15/15, wall sign 4 over-15
   lines truncated to 15), `Chest` (empty, full 27-slot, full+sparse double chest), `Furnace`
   (max burn `20000 -> 19999` with `cook=198 -> 199` and `Gold Ingot x63` output, min active burn
   `2 -> 1` with `cook=0 -> 1`, idle empty), `Trap` (full 9-slot & empty), `Music` (`note=0/24` +
   out-of-range `30 -> 24`, `-5 -> 0` clamping + transient `previousRedstoneState -> false`),
   `RecordPlayer` (`2256`, `2257`, `0` omitting `Record`), `MobSpawner` (`Skeleton:0`,
   `Creeper:799`, `Spider:-1`, `Zombie:32767`), and moving `Piston` (block 36, `1:0:3:true:0.5`).

## Digest and index formats (`saves-digest 1`, `saves-index 1`)

Every `.digest` file uses UTF-8 lines separated by `\n`, sorted by normalized `/` relative path:

```text
saves-digest 1
case <case-name>
save-path=<save-all|stop|autosave|unload|lock-guard|convert>
dirs <dir-count>
files <file-count>
chunks <present-chunk-count>
dir <rel-dir>
...
file <rel-path> category=<cat> size=<bytes> raw_mode=<mode> raw_sha256=<hex> nbt_sha256=<hex|->
chunk <cx> <cz> sector=<off> count=<n> ts=<normalized|zero> comp=<1|2> comp_len=<bytes> comp_sha256=<hex> nbt_sha256=<hex>
...
guard <key>=<value>   # optional case-specific recovery/lock/reload verification lines
end <total-line-count>
```

`evidence/b1.7.3/vanilla/saves/index.txt` (`saves-index 1`) indexes every case and round-trip diff
with its `save-path=` tag and frozen SHA-256, and is verified alongside every `.digest` file.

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

Readable, **value-free** NBT specifications committed under `evidence/b1.7.3/vanilla/saves/schemas/`:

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

### Committed schema files (<!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> total)

Includes all 5 core world/player/map schemas, all **8** vanilla Beta 1.7.3 TileEntity schemas, and all **23** instantiable Beta 1.7.3 Entity schemas (`Arrow`, `Boat`, `Chicken`, `Cow`, `Creeper`, `FallingSand`, `Ghast`, `Giant`, `Item`, `Minecart`, `Monster`, `Painting`, `Pig`, `PigZombie`, `PrimedTnt`, `Sheep`, `Skeleton`, `Slime`, `Snowball`, `Spider`, `Squid`, `Wolf`, `Zombie`). Core and representative schemas:

| File | Scope |
| --- | --- |
| `level.dat.schema` | `level.dat` and `level.dat_old` (`Data.*` including optional `Data.Player.*`) |
| `player.dat.schema` | `players/*.dat` (`EntityPlayer` + `InventoryPlayer` slots 0..35 & 100..103 + optional bed spawn) |
| `chunk.schema` | Chunk root (`Level.*`; delegates `Entities[]` and `TileEntities[]` to per-`id` schemas) |
| `data-idcounts.schema` | `data/idcounts.dat` (uncompressed NBT: `map` `TAG_Short`) |
| `data-map.schema` | `data/map_*.dat` (`data.{colors,dimension,height,scale,width,xCenter,zCenter}`) |
| `tile-Chest.schema` | `TileEntityChest` (`id="Chest"`, empty and populated `Items`) |
| `tile-Furnace.schema` | `TileEntityFurnace` (`id="Furnace"`, `BurnTime`, `CookTime`, optional/empty `Items`) |
| `tile-Sign.schema` | `TileEntitySign` (`id="Sign"`, `Text1..Text4`) |
| `tile-MobSpawner.schema` | `TileEntityMobSpawner` (`id="MobSpawner"`, `EntityId`, `Delay`) |
| `tile-Trap.schema` | `TileEntityDispenser` (`id="Trap"`, optional/empty `Items`) |
| `tile-Music.schema` | `TileEntityNote` (`id="Music"`, `note`) |
| `tile-Piston.schema` | `TileEntityPiston` (`id="Piston"`, `blockId`, `blockData`, `facing`, `progress`, `extending`) |
| `tile-RecordPlayer.schema` | `TileEntityRecordPlayer` (`id="RecordPlayer"`, optional `Record` written only when `> 0`) |
| `entity-Item.schema` | `EntityItem` (`id="Item"`, `Age`, `Health`, nested `Item` stack) |
| `entity-Arrow.schema` | `EntityArrow` (`id="Arrow"`, tile coords, `inTile`, `inData`, `inGround`, `shake`, `player`) |
| `entity-Minecart.schema` | `EntityMinecart` (`id="Minecart"`, `Type` + optional chest `Items` & furnace `Fuel`/`PushX`/`PushZ`) |
| `entity-Creeper.schema` | `EntityCreeper` (`id="Creeper"`, natural spawn in `autosave-unload-reload`) |
| `entity-Ghast.schema` | `EntityGhast` (`id="Ghast"`, spawned in `nether-regions`) |
| `entity-Pig.schema` | `EntityPig` (`id="Pig"`, `Saddle`) |
| `entity-PigZombie.schema` | `EntityPigZombie` (`id="PigZombie"`, `Anger`) |
| `entity-Sheep.schema` | `EntitySheep` (`id="Sheep"`, `Sheared`, `Color`, natural spawn) |
| `entity-Skeleton.schema` | `EntitySkeleton` (`id="Skeleton"`) |
| `entity-Spider.schema` | `EntitySpider` (`id="Spider"`, natural spawn) |
| `entity-Squid.schema` | `EntitySquid` (`id="Squid"`, natural spawn) |
| `entity-Zombie.schema` | `EntityZombie` (`id="Zombie"`) |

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

Every source of nondeterminism in the Beta 1.7.3 server was audited directly in the bytecode:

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

## Round-trip stability findings (`save-all` and real `stop`)

Each save now follows one tick, and the reload ticks once more before its own save, so the diffs
also carry one tick of game dynamics: `Level.LastUpdate` and `Data.Time` one higher, moved and
aged entities, furnace and spawner timers, and in 1.2.5 every pending block tick's `t` one lower
(about 18,700 `Level.TileTicks[].t` lines, which is why the 1.2.5 diffs are committed as
summaries). The findings below were recorded before that change and name only what the
serializer adds.

Comparing `scripted-world` vs `roundtrip-reload` (`roundtrip-diff.txt`, `save-path=save-all`) and
`scripted-world-stop` vs `roundtrip-reload-stop` (`roundtrip-diff-stop.txt`, `save-path=stop`)
shows that in **both** save paths **7 of 12 files are 100% identical** and confirms **two genuine
vanilla Beta 1.7.3 round-trip non-idempotencies** — including definitive confirmation of the
Nether `Time=0` overwrite under real `MinecraftServer.stopServer()`:

### Stable across round-trip (7 files, 0 differences in both `save-all` and `stop`)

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

1. **`WorldServerMulti` `WorldInfo` desynchronization — CONFIRMED REAL under BOTH `save-all` and
   `stopServer()` (`level.dat_old` + 51 Overworld chunks)**:
   In Beta 1.7.3, `WorldServerMulti` (`eg`) copies only `MapStorage` (`field_28105_z`) from the
   Overworld, NOT `WorldInfo` (unlike later `DerivedWorldInfo`).
   - Under **`save-all`** (`ConsoleCommandHandler`), `worldMngr` is saved in index order `[0, 1]`:
     Overworld writes `level.dat`, then Nether writes `level.dat` (rotating Overworld into
     `level.dat_old`). Both have `SizeOnDisk=0` because `saveLevel()` precedes `saveChunks()`.
   - Under **real `stopServer()`** (`MinecraftServer.stopServer()`), the outer loop over
     `worldMngr` calls `saveServerWorld()` **twice**, and each `saveServerWorld()` loops `[0, 1]`
     calling `saveWorld(true, null)` then `func_30006_w()` (`RegionFileCache.func_22122_a()`).
     Pass 2 therefore STILL ends with Overworld (`worldMngr[0]`) followed by Nether
     (`worldMngr[1]`)! Consequently:
     - `level.dat` is **still** overwritten last by Nether's `WorldInfo` (`SpawnX=42, SpawnZ=55,
       Time=0`, no `Data.Player`, `SizeOnDisk=16384`).
     - `level.dat_old` holds Overworld's Pass-2 `WorldInfo` (`SpawnX=60, SpawnZ=66, Time=18000,
       Data.Player=tester`, `SizeOnDisk=241664`).
     - On cold reload (`roundtrip-reload-stop`), both dimensions load `level.dat` (Nether's
       `WorldInfo`), so Overworld loses `SpawnX` (`60 -> 42`), `SpawnZ` (`66 -> 55`), `Time`
       (`18000 -> 0`), **and** `SizeOnDisk` (`241664 -> 16384`), changing `level.dat_old` and
       rewriting `Level.LastUpdate: 18000 -> 0` in all 51 Overworld chunks.
   - **Verdict**: `"the Nether's WorldServerMulti overwrites level.dat with Time=0"` is **100% real
     vanilla Beta 1.7.3 dedicated server behavior**, NOT an artifact of the earlier single-pass
     sequence — and real `stopServer()` additionally causes Overworld's `Data.SizeOnDisk`
     (`241664`) to reset to Nether's `Data.SizeOnDisk` (`16384`) on cold reload.
2. **`TileEntitySign.readFromNBT` 15-character truncation (`region/r.0.0.mcr`, chunk `0 0`)**:
   `TileEntitySign.writeToNBT` writes strings of any length, so Sign 2 at `(7, 81, 2)` wrote
   `Text1 = "ABCDEFGHIJKLMNOPQRST"` (20 chars) in Case 2 / 2-stop. On reload in Case 3 / 3-stop,
   `TileEntitySign.readFromNBT` truncates any line longer than 15 characters via `substring(0, 15)`,
   so re-saving produces `Level.TileEntities[5].Text1 = "ABCDEFGHIJKLMNO"` (shrinking chunk
   `(0, 0)`'s zlib payload from `3805` to `3797` bytes in place at sector `2`). Sign 1 (exact 15
   characters and empty lines) round-trips unchanged.

### Additional persistence behaviors documented from Beta 1.7.3

- **`Data.SizeOnDisk` lags by one save AND loses Nether header deltas during `stopServer()`**:
  `World.saveWorld()` calls `saveLevel()` *before* `chunkProvider.saveChunks()`, which is what adds
  `RegionFile.getSizeDelta()` to `WorldInfo.sizeOnDisk`. Thus `SizeOnDisk=0` on a world's first
  save (`save-all`), and becomes non-zero on Pass 2 of `stopServer()` or on subsequent tick-40
  autosaves. Furthermore, inside `MinecraftServer.saveServerWorld()` Pass 1, calling
  `overworld.func_30006_w()` (`RegionFileCache.func_22122_a()`) closes and clears the shared static
  region cache *before* Nether saves its chunks, discarding the uncollected `8192`-byte header
  `sizeDelta` from the 4 newly created `DIM-1/region/*.mcr` files. When Nether re-opens those
  already-8192-byte files, `sizeDelta` starts at `0`, so Nether records `SizeOnDisk=16384`
  (`4 * 4096` chunk sectors) instead of `49152` (`4 * 12288`), while Overworld records the full
  `241664` (`57344 + 73728 + 45056 + 65536`).
- **In-place sector rewrites retain trailing slack bytes**: When `RegionFile.write` overwrites a
  chunk that fits in its existing sector count (`var6 != 0 && var7 == var8`), it writes
  `4 + 1 + comp_len` bytes without zeroing bytes beyond the new end of payload.
- **Transient fields not stored in NBT**: `EntityItem.delayBeforeCanPickup`,
  `EntityArrow.ticksInGround` / `ticksInAir` / `owner`, and `TileEntityFurnace.currentItemBurnTime`
  (recomputed from slot 1 fuel on load via `getItemBurnTime`) are not serialized.

## Fidelity to a real server

Every remaining difference between the save-format oracle harness and launching the official
Beta 1.7.3 server via `java -jar minecraft_server.jar nogui` is listed below together with why it
does not alter the saved format or bytes under test:

| Area | Real Beta 1.7.3 server | Oracle harness | Why saved bytes are unaffected |
| --- | --- | --- | --- |
| Entry point & startup (`main` / `startServer`) | Calls `StatList.func_27092_a()` at offset 0 (running `Block`/`Item` `<clinit>`), loads `server.properties` (`server-ip`, `online-mode`, `spawn-animals`, `pvp`, `allow-flight`, `server-port`, `spawn-monsters`), starts `ThreadCommandReader` (stdin), `ConsoleLogManager.init()` (`server.log`), `ServerGUI` (unless `nogui`/headless), and `SaveConverterMcRegion.isOldSaveType`. | Calls `StatList.func_27092_a()` (`gg.a()`) first (checked by `ServerMainCensusCheck`), loads the same `server.properties` defaults, and constructs `MinecraftServer`, `ConsoleCommandHandler`, `PropertyManager`, `ServerConfigurationManager`, `EntityTracker[2]`, `SaveOldDir`, `WorldServer` (`0`), and `WorldServerMulti` (`-1`). `alpha-to-mcregion-convert` invokes `SaveConverterMcRegion` directly. | Only UI/stdin/`server.log` startup side effects are skipped; none touch `world/` save files. |
| Spawn-area preload (`initWorld`) | Preloads a 196-block radius (`25 x 25` chunks) in Overworld (and Nether if `allow-nether=true`). | Preloads smaller deterministic chunk windows (`5 x 5` around spawn in `fresh-world*` and `autosave-unload-reload`, `4 x 4` OW + `2 x 2` Nether in `scripted-world*`). | Uses the exact same `ChunkProviderServer.loadChunk` + `while (func_6156_d())` loop; the smaller window is a declared test-case input that covers all 4 region quadrants without multi-minute preloads. |
| Natural mob spawning | `setAllowedSpawnTypes(spawn-monsters, spawn-animals)` (`difficultySetting=1`, both `true` by default) | Identical (`difficultySetting=1`, `spawnPeacefulMobs=true`, `setAllowedSpawnTypes(true, true)` from `server.properties`). | Natural spawning runs identically in both twins during every tick under seeded RNG. |
| RNG (`new Random()` & `Math.random()`) | Unseeded `java.util.Random` and `Math.random()`. | ASM `SavesRewriter` -> `SavesRandom` deterministic seeds per site; `Math.random()` reseeded via reflection. | Identical `java.util.Random` algorithm and data structures; only fixes RNG outputs deterministically so 4 isolated JVMs produce identical worlds. |
| Tick scheduling (`run()` loop) | Wall-clock 50 ms accumulator (`System.currentTimeMillis()`, `Thread.sleep(1)`), invoking `doTick()`. | Invokes real private `MinecraftServer.doTick()` directly for an exact tick count (200 ticks in `autosave-unload-reload`). | World simulation and `World.tick()` autosave depend solely on tick count (`worldTime`), not wall-clock sleep timing; the 3 wall-clock timestamps that reach disk (`session.lock`, `Data.LastPlayed`, `.mcr` Sector 1) are verified and normalized in `saves-digest 1`. |
| Networking (`NetworkListenThread` / `NetServerHandler`) | Opens a TCP `ServerSocket`, spawns `NetworkAcceptThread`, and reads/writes player packets. | Allocates `NetworkListenThread` via `Unsafe` with empty `pendingConnections`/`playerList` (so `doTick()` runs real `handleNetworkListenThread()` with zero sockets) and uses socketless packet-sink `NetServerHandler` subclasses. | Outbound packets and socket threads never mutate `level.dat`, `players/*.dat`, or `.mcr` serialization. |
| `save-all` command | `ThreadCommandReader` calls `server.addCommand("save-all", server)`; `doTick()` drains `commandLineParser()`. | Calls `server.addCommand("save-all", server)` (or `"stop"`) and runs one real `doTick()`, whose `commandLineParser()` runs it; `stop` then calls `stopServer()`. | Runs the `ConsoleCommandHandler.handleCommand` `"save-all"` bytecode after the tick's world and entity updates, as a live server does; `RegionFile.write` uses unbuffered `RandomAccessFile` and `RegionFile.close()` only closes the FD, so exiting after `save-all` matches a live post-`save-all` disk snapshot. |
| `stop` shutdown | Console `"stop"` sets `serverRunning = false`; `run()` exits its loop and calls private `stopServer()`, `serverStopped = true`, `System.exit(0)`. | Queues `"stop"` via `addCommand` + `commandLineParser()`, then invokes private `MinecraftServer.stopServer()` via reflection and exits with `System.exit(0)`. | Executes 100% of `ConsoleCommandHandler` `"stop"` and `MinecraftServer.stopServer()` (including the double `saveServerWorld()` and per-world `func_30006_w()` calls). |
| `autosave-unload-reload` termination | Live server continues running after tick-200 autosave and player disconnect. | Exits after tick 200 and `ServerConfigurationManager.playerLoggedOut("anchor")` without calling `RegionFileCache.func_22122_a()`. | Matches a live disk snapshot right after tick 200 + disconnect; `RegionFile.write` writes directly to unbuffered `RandomAccessFile`, and `RegionFile.close()` writes zero bytes. |
| `roundtrip-reload*` chunk dirtying | Unmodified loaded chunks are skipped by `Chunk.needsSaving(true)` on re-save. | Calls `Chunk.setChunkModified()` on each reloaded chunk before saving. | Deliberate test-case action so every loaded chunk is actually re-serialized through `ChunkLoader.storeChunkInCompound` and `RegionFile.write` to verify round-trip stability. |

## Frozen evidence

All frozen evidence files live under `evidence/b1.7.3/vanilla/saves/` (bound in
`evidence/b1.7.3/vanilla/saves/PIN`,
`evidence.sha256=`<!-- worldline:value pin.b173.vanilla.saves.evidence_sha256 -->8e7400e9771bd05f59a3eb6f5a573910fa43398b3ecd9198b911c0353ee23641<!-- /worldline:value -->,
`qualified.commit=`<!-- worldline:value pin.b173.vanilla.saves.qualified_commit -->92f5f4dec<!-- /worldline:value -->, <!-- worldline:value manifest.b173.vanilla.saves.evidence_files -->66<!-- /worldline:value --> files in `evidence/manifest.properties`, clean-tree 4/4 receipt
in `evidence/b1.7.3/vanilla/saves/receipts/verify.properties`) and are verified from a cold start
against 4 fresh JVM processes (2 mapped + 2 official) by
`java tools/harness/saves/SavesOracle.java verify`:

| Evidence file | Save path | Contents | Frozen SHA-256 |
| --- | --- | --- | --- |
| `fresh-world.digest` | `save-all` | Case 1 (5 files, 28 OW chunks + empty `DIM-1` header) | `17149332f898957b58eaf0c3d8e0ed334d5a4f592776f1a973d1f8af98e85441` |
| `fresh-world-stop.digest` | `stop` | Case 1-stop (5 files, 28 OW chunks, OW `SizeOnDisk=122880` in `level.dat_old`) | `9841e3b80959846c3f84f50b360487ff9bfa69852824ec11f3653a7248afc0f1` |
| `scripted-world.digest` | `save-all` | Case 2 (12 files, 55 chunks, Overworld + `DIM-1`, `SizeOnDisk=0`) | `dc7f03e2749468996c70f4b66075353537dc5d7864d7976ca9bd987bfac80c5d` |
| `scripted-world-stop.digest` | `stop` | Case 2-stop (12 files, 55 chunks, `SizeOnDisk=16384` / `241664`) | `4493fb6b3f8b2bdb1d7a20a0fe9d53e2d08ef13eafa168c39e77ade528329bc9` |
| `roundtrip-reload.digest` | `save-all` | Case 3 (12 files, 55 chunks, cold reload + `save-all`) | `839cbb9be6151b6c1916231df63d2ed637d5405988acbde76392b5c9014c2050` |
| `roundtrip-reload-stop.digest` | `stop` | Case 3-stop (12 files, 55 chunks, cold reload + `stopServer`) | `1533d5c9acede55be2dba827632bc22668590a2ec81e9fc4a03318e265e38201` |
| `autosave-unload-reload.digest` | `autosave` | Case 4 (6 files, 55 chunks, 200 ticks, tick-40..200 autosaves + unload/reload + `playerLoggedOut`) | `9fce6a075271c6722a044a0b876369ba1ef860ea02e23aea3c6acf783e93b4aa` |
| `level-dat-old-missing.digest` | `save-all` | Missing `level.dat` -> `level.dat_old` (`Time=159`) fallback + `save-all` | `ef048f8f622b5beaea4c539b2503c078e4e418d47cb1893437b1573a5d62807e` |
| `level-dat-old-corrupt.digest` | `save-all` | Corrupt `level.dat` -> `level.dat_old` (`Time=18001`, spawn `60,66`) fallback + `save-all` | `4ecb24d7e1f4c1566bf6e1b34622ab5642a29790d3f66c73f290272c2fc3c95f` |
| `corrupt-region-recovery.digest` | `save-all` | Corrupt/truncated `.mcr` recovery, valid GZIP read, sector shrink/grow, `<4096B` reinit + 11 guard checks | `e881fe9e52c4823e3bcd1c60c9332136156b7ff826893e1af97b675712aaf120` |
| `chunk-unload-save-reload.digest` | `unload` | Explicit `func_374_c` + `func_361_a` unload save & reload across OW + `DIM-1` (no `save-all`/`stop`) | `33013f4cfddd50889d6f8f32cc8b97617185382a6752a0177c8c6e1fe7b46bdb` |
| `nether-regions.digest` | `stop` | `DIM-1/region/*.mcr` across 4 quadrants (TileEntities, `PigZombie`, `Ghast`, Minecart, `netherwalker`) | `008829c6f1800a5e2470e7786393a71c363e73c9a705db81ee4b77134bed2109` |
| `nether-regions-reload.digest` | `stop` | Cold reload of `nether-regions` verifying Sign truncation, `MobSpawner[PigZombie:119]`, `dim=-1` player | `2b89eaed4dbcbc548887eeb15bc141cbce354a503520c13eeeeb3e3465ccf9c9` |
| `multi-player-sessions.digest` | `save-all` | 4 players (`alice`, `bob`, `carol`, `dave`) logout/login, bed wake-up, `dim=-1`, missing/corrupt `.dat` | `d8c36d8d83c8af04bababd0ae65d3665c2ce9a6ba28336dcea01251393247b46` |
| `session-lock-contention.digest` | `lock-guard` | Contended & truncated `session.lock` guards (`save-all` doTick log+abort, unload, `stop`, truncated) | `b1fa4199993d3bd0a91c47bb216daaa7391e2bc2411d5ab6ca66e71540859b02` |
| `alpha-to-mcregion-convert.digest` | `convert` | Alpha/Beta-1.2 base-36 OW + `DIM-1` conversion to McRegion (`version=19132`) + post-conversion boot | `ebf5389264890344ead58f37807ad4f1bd1c2bde2e3d8419f62c3b4744315dbd` |
| `maps-worldsaveddata.digest` | `save-all` | `data/idcounts.dat` + `data/map_0.dat` + `data/map_1.dat` across OW + Nether map holders | `c95f975856e8fdfc7586077010e3b07f47d45a28d1f7ac9bae24597dbc404bcf` |
| `maps-worldsaveddata-reload.digest` | `save-all` | Cold reload of maps & `idcounts.dat` (`map_2`), scale clamping (`9->4`, `-2->0`), `16x16` resize | `7eeb82a0dd4e5fa12a2777aede526c90b0e68cd9eafa841eb572f09830535459` |
| `tile-entities-edge-values.digest` | `stop` | 8 vanilla b1.7.3 TileEntities at boundary values (including moving `Piston`) | `89f1187f6811871fa93ead53722c45326eba98991a6ee78803a6ff5ef67588e5` |
| `tile-entities-edge-reload.digest` | `stop` | Cold reload & 24-fixture guard audit of 8 vanilla b1.7.3 TileEntity types | `918982137055248e3fbc31cb40700bbbc32328fa169bdfdedd9da62bc94e1a26` |
| `level-dat-atomic-swap.digest` | `save-all` | Synchronous `level.dat_new` inspection mid-swap (with `level.dat` absent), rename cleanup, `RegionFile` unaligned quirk & wrong-location guard | `be6ba27951249d3ff3adf2365ef08bfbe328bffe5a1d744c11c30e07d233aeae` |
| `region-edge-limits.digest` | `save-all` | 1->2/3->1 sector grow & hole reuse plus `RegionFile` 255-sector / 1 MB chunk overflow guard | `69bc6b17fa8a18546f7087077eb2fa61a5435907e0563d69d653c3227468addd` |
| `region-cache-eviction.digest` | `save-all` | Opens `260` distinct `.mcr` files to trigger `RegionFileCache`'s `>= 256` eviction & close path | `fd94d625c836752ad3283304f7d8bb6c4727fea285f2aa3bdedc8303cf443e7f` |
| `all-entities-roundtrip.digest` | `stop` | All 23 instantiable Beta 1.7.3 entity types saved cleanly via `stopServer()` | `1e34db887da399d3bc846dcbb8ddfd98b56488c219a30d76ccec15f4945fb632` |
| `all-entities-reload.digest` | `stop` | Cold-JVM reload auditing that all 23 concrete Beta 1.7.3 entity types survive round-trip | `0f0f6af46c0f1b173b846a137e7ce71a51105d8e4a7756c372cd1732d3472d01` |
| `nbt-edge-and-guards.digest` | `save-all` | `NBTTag*` missing/wrong-type defaults, `NBTBase` tag dispatch/names, `ChunkFile` ties, `SaveFormatOld`, `short5000` `.mcr` guard | `f5a1616d7e062fb16165d73858f52f501b05c404fc88418ba47d8ca786e4995b` |
| `maps-bounds-and-sync.digest` | `save-all` | `MapData` off-map icon clamping (`±63`), `updateMPMapData` pixel/icon packets, out-of-bounds guards, `MapInfo` dirty-column sync | `bd8935fe70bcd92159fce350ff90bb9f20629978e041b7a085556df3e3ecd4cc` |
| `roundtrip-diff.txt` | `save-all` | Case 2 vs Case 3 field-level diff (182 lines, 2 identical, 10 diff; committed whole) | `2da99d7606e95c34489d10b3b0520c83f6a7f7513a3d1ac00ca36f60f4b00620` |
| `roundtrip-diff-stop.txt` | `stop` | Case 2-stop vs Case 3-stop diff (183 lines, 2 identical, 10 diff; committed whole) | `05015e5af79a270afadb5e6e1e6dee71b1931e738eb3342b10f039ba290ef138` |
| `index.txt` | all | `saves-index 1` manifest of <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases + 2 diffs, `save-path=` tags, and SHA-256 hashes | `a1a68f924c43649abfc38a2b072c749e2ef07afad770f71209013bf0ba45c59d` |
| `schemas/*.schema` | all | <!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> value-free `saves-schema 1` specifications (5 core, 8 TileEntities, all 23 instantiable Entities) | Verified byte-for-byte across 4 processes |

### JaCoCo 0.8.12 saves coverage (Beta 1.7.3 mapped twin and official server, 32 classes)

Measured by `WORLDLINE_SAVES_JOBS=2 WORLDLINE_SAVES_COVERAGE_TWIN=both java -Xmx1g tools/harness/saves/SavesOracle.java coverage`
across <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases vs the prior 22-case baseline (`308 / 365 = 84.4%` reachable branches). Reachable
denominators subtract the <!-- worldline:value cov.b173.saves.dead_b -->45<!-- /worldline:value --> mechanically proved dead branches (<!-- worldline:value cov.b173.saves.dead_m -->15<!-- /worldline:value --> dead methods: `28` branches;
plus `17` dead branch guards: `ChunkLoader` +4, `RegionFile` +6, `MapStorage` +5, `MapData` +2)
verified directly from official bytecode in `tools/harness/subsystems/unreachable.tsv` (<!-- worldline:value unreachable.rows -->1,769<!-- /worldline:value --> rows
total across all 4 official JARs):

| Twin / Scope (32 classes) | Lines (22 -> <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases) | Branches (22 -> <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases) | Instructions (22 -> <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases) |
| --- | ---: | ---: | ---: |
| **Mapped twin (raw)** | `1,062 ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.lines.comma -->1,090 / 1,209<!-- /worldline:value --> (`87.8% ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.lines.pct -->90.2%<!-- /worldline:value -->) | `308 ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.comma -->354 / 408<!-- /worldline:value --> (`75.5% ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.pct -->86.8%<!-- /worldline:value -->) | `4,438 ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.instructions.comma -->4,536 / 4,959<!-- /worldline:value --> (`89.5% ->` <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.instructions.pct -->91.5%<!-- /worldline:value -->) |
| **Mapped twin (reachable)** | `1,062 -> 1,090 / 1,116` (`95.2% -> 97.7%`) | `308/365 ->` <!-- worldline:value cov.b173.saves.reach_branches_pct -->354 / 363 (97.5%)<!-- /worldline:value --> (`84.4% ->` <!-- worldline:value cov.b173.saves.reach_branches.pct -->97.5%<!-- /worldline:value -->) | `4,438 -> 4,536 / 4,601` (`96.5% -> 98.6%`) |
| **Official server JAR (raw)** | <!-- worldline:value pin.b173.vanilla.saves.cov.official.lines.ratio_pct -->1,041 / 1,157 (90.0%)<!-- /worldline:value --> | <!-- worldline:value pin.b173.vanilla.saves.cov.official.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value --> | <!-- worldline:value pin.b173.vanilla.saves.cov.official.instructions.ratio_pct -->4,708 / 5,253 (89.6%)<!-- /worldline:value --> |
| **Official server JAR (reachable)** | n/a | **<!-- worldline:value pin.b173.vanilla.saves.cov.official.reachable.branches.ratio_pct -->354 / 363 (97.5%)<!-- /worldline:value -->** | n/a |

Both the untouched official server JAR and the RetroMCP-mapped twin cover the exact same `354 / 408`
raw branches (`354 / 363 = 97.52%` reachable) across all 32 classes:

| Class | Mapped Lines | Official Lines | Raw Branches (Mapped = Official) | Dead B | Reachable Branches |
| --- | ---: | ---: | ---: | ---: | ---: |
| `ChunkFile` | 20 / 20 (100.0%) | 19 / 19 (100.0%) | 4 / 4 (100.0%) | 0 | 4 / 4 (100.0%) |
| `ChunkFilePattern` | 5 / 5 (100.0%) | 3 / 3 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `ChunkFolderPattern` | 7 / 7 (100.0%) | 5 / 5 (100.0%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) |
| `ChunkLoader` | 60 / 131 (45.8%) | 56 / 127 (44.1%) | 22 / 54 (40.7%) | 30 | 22 / 24 (91.7%) |
| `CompressedStreamTools` | 14 / 15 (93.3%) | 12 / 13 (92.3%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) |
| `McRegionChunkLoader` | 36 / 38 (94.7%) | 36 / 38 (94.7%) | 8 / 8 (100.0%) | 0 | 8 / 8 (100.0%) |
| `MinecraftException` | 2 / 2 (100.0%) | 2 / 2 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `PlayerNBTManager` | 103 / 115 (89.6%) | 96 / 108 (88.9%) | 26 / 28 (92.9%) | 2 | 26 / 26 (100.0%) |
| `RegionFile` | 143 / 149 (96.0%) | 143 / 149 (96.0%) | 68 / 74 (91.9%) | 6 | 68 / 68 (100.0%) |
| `RegionFileCache` | 31 / 34 (91.2%) | 28 / 30 (93.3%) | 10 / 12 (83.3%) | 0 | 10 / 12 (83.3%) |
| `RegionFileChunkBuffer` | 7 / 7 (100.0%) | 7 / 7 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `SaveConverterMcRegion` | 87 / 87 (100.0%) | 73 / 73 (100.0%) | 22 / 22 (100.0%) | 0 | 22 / 22 (100.0%) |
| `SaveFormatOld` | 28 / 31 (90.3%) | 26 / 29 (89.7%) | 12 / 12 (100.0%) | 0 | 12 / 12 (100.0%) |
| `SaveOldDir` | 13 / 13 (100.0%) | 13 / 13 (100.0%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) |
| `WorldInfo` | 100 / 100 (100.0%) | 99 / 99 (100.0%) | 8 / 8 (100.0%) | 0 | 8 / 8 (100.0%) |
| `MapCoord` / `MapData` / `MapDataBase` (3 classes) | 92 / 92 (100.0%) | 85 / 85 (100.0%) | 50 / 52 (96.2%) | 2 | 50 / 50 (100.0%) |
| `MapInfo` | 44 / 46 (95.7%) | 43 / 45 (95.6%) | 20 / 22 (90.9%) | 0 | 20 / 22 (90.9%) |
| `MapStorage` | 91 / 99 (91.9%) | 85 / 91 (93.4%) | 32 / 40 (80.0%) | 5 | 32 / 35 (91.4%) |
| `NBTBase` + 11 `NBTTag*` (12 classes) | 207 / 218 (95.0%) | 202 / 213 (94.8%) | 66 / 66 (100.0%) | 0 | 66 / 66 (100.0%) |
| **TOTAL (32 classes)** | **<!-- worldline:value pin.b173.vanilla.saves.cov.mapped.lines.ratio_pct -->1,090 / 1,209 (90.2%)<!-- /worldline:value -->** | **1,041 / 1,157 (90.0%)** | **<!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.saves.dead_b -->45<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.saves.reach_branches_pct -->354 / 363 (97.5%)<!-- /worldline:value -->** |

#### Remaining uncovered reachable branches in Beta 1.7.3 (<!-- worldline:value cov.b173.saves.rem_reach_branches -->9<!-- /worldline:value --> branches)

| Class | Site | Missed | Why it stays uncovered |
| --- | --- | ---: | --- |
| `RegionFileCache` | `func_22123_a` L23, `func_22122_a` L49 | 2 | `SoftReference<RegionFile>.get() == null` only triggers when the JVM garbage collector reclaims soft references under heap pressure; cannot be forced deterministically without flaky GC/OOM harnesses. |
| `MapStorage` | `func_28178_a` L30, `func_28175_a` L84, `func_28174_b` L106, `func_28173_a` L142 (`3` net after `5` dead `File != null` guards in `unreachable.tsv`) | 3 | `if (this.field_28180_a != null)` checks against a null `ISaveHandler`; every real dedicated-server `World` passes a non-null `SaveOldDir`. |
| `ChunkLoader` | `loadChunkIntoWorldFromCompound` L177, L189 (`Entities != null`, `TileEntities != null`) | 2 | Defensive null checks on `NBTTagCompound.getTagList(...)`, which always allocates and returns a non-null `NBTTagList` when absent or mismatched. |
| `MapInfo` | `func_28118_a` L43, L45 | 2 | Wire-sync player-icon array diff when `field_28121_g.length != var2.length` or an icon byte changes at equal length between 5-tick sync intervals; not part of on-disk persistence. |

## Vanilla quirks exposed

- **`RegionFile.<init>` `4096 <= length < 8192` `IndexOutOfBoundsException` (b1.7.3 & 1.2.5):** A region file sized between 1 and 2 sectors (e.g. `5000` bytes) skips the `< 4096` header-reinitialization branch, computes `nSectors = (int)(length / 4096) = 1`, and throws `IndexOutOfBoundsException` at `sectorFree.set(1, false)` (`truncOob=1` in `nbt-edge-and-guards`).

- **`RegionFile.<init>` unaligned padding bug (b1.7.3 & 1.2.5):** When `(dataFile.length() & 4095L) != 0`, `RegionFile` loops `dataFile.write(0)` without calling `seek(dataFile.length())`, overwriting header bytes `0..remainder-1` instead of appending (`unaligned_len=8195`, `hdr0=120` in `level-dat-atomic-swap`).
- **`McRegionChunkLoader` / `AnvilChunkLoader` wrong-location bug (b1.7.3 & 1.2.5):** Updating a mismatched chunk position calls `rootTag.setInteger("xPos", x)` on the outer root compound instead of `Level`, so reloaded chunks retain their stale `xPosition` (`wrong_loc_x=99`).
- **`TileEntityBrewingStand` `ingredientID` reset (1.2.5):** `readFromNBT`/`writeToNBT` do not persist `ingredientID`; `BrewTime > 0` initialized or reloaded without matching `ingredientID` resets `BrewTime` to `0` on its first tick, whereas starting at `BrewTime=0` with a brewable potion (`373:16` Awkward Potion) transitions naturally to `BrewTime=400`.
- **`BlockEndPortal.onBlockAdded` non-Overworld guard (1.2.5):** Placing block `119` in `worldType != 0` while `!BlockEndPortal.bossDefeated` removes the portal block immediately.

## Client `options.txt` persistence

World saves above exercise the dedicated server persistence stack. Client configuration
persistence (`options.txt`, written and parsed by `net.minecraft.src.GameSettings` / `kv`) is
verified by the client twin harness under `tools/harness/render/`:

```text
java -Xmx1g tools/harness/render/RenderOracle.java options-verify
```

It runs 4 separate fresh windowless JVMs (`official-save`, `official-reload`, `mapped-save`,
`mapped-reload`), mutates all 15 persisted options and all 10 key bindings through the real
`GameSettings` setters, saves `options.txt`, reloads it in a cold JVM, re-saves to confirm
round-trip byte idempotency, and checks against the frozen evidence under
`evidence/b1.7.3/vanilla/rendering/`:

- `client-options.txt`: exact 25-line `options.txt` (`sha256=18dd0e4b6f279e8edc458512c4a4cd00a2a4932b41964c869c69ebf22ed8063f`).
- `client-options.schema`: `client-options-schema 1` documenting exact key order, types, defaults,
  valid ranges, `lastServer` colon-to-underscore encoding, and non-persisted runtime flags
  (`hideGUI`, `thirdPersonView`, `showDebugInfo`, `smoothCamera`).
- `client-options.evidence`: 4/4 twin match digest (`reloaded_state_sha256=cfe96d79052482c9570e4b791799d9bf6fd59e506adc25976f12a6664222566f`).

See [rendering](rendering.md) for the full schema breakdown and JaCoCo coverage
(`GameSettings` `93.8%` lines, `88.5%` branches).

---

## Minecraft 1.2.5 Anvil Saves Oracle (`--game 1.2.5`)

Passing `--game 1.2.5` switches `SavesOracle` onto **Minecraft 1.2.5** Anvil persistence
(`artifacts/minecraft-1.2.5-server.properties`, SHA-256
`19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1`; mapped twin
`local/workspaces/1.2.5/minecraft_server/bin`), while keeping every Beta 1.7.3 digest and schema
byte-identical (default `--game b1.7.3`).

### Commands (`--game 1.2.5`)

```text
java -Xmx1g tools/harness/saves/SavesOracle.java verify --game 1.2.5
java -Xmx1g tools/harness/saves/SavesOracle.java freeze --game 1.2.5
java -Xmx1g tools/harness/saves/SavesOracle.java coverage --game 1.2.5
java -Xmx1g tools/harness/saves/SavesOracle.java mcregion-upgrade --game 1.2.5
```

### Anvil format extensions and 1.2.5 cases (<!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases)

The 1.2.5 Anvil NBT schemas mods inspect are machine-checked by declarative contracts under
`contracts/formats/` (`anvil-chunk-nbt`, `anvil-entity-nbt`, `anvil-tile-entity-nbt`,
`anvil-itemstack-nbt`, `anvil-level-dat-nbt`, `anvil-player-dat-nbt`, `anvil-map-data-nbt`, plus
`saves-schema`; see [contracts](contracts.md)).

- **Anvil `.mca` & NBT extensions:** `NbtModel`/`NbtCodec` add `TAG_Int_Array (11)` for
  `Level.HeightMap`. `RegionInspector` validates `Level.Sections` (`Y`, `Blocks`, optional `Add`,
  `Data`, `BlockLight`, `SkyLight`) and `Level.Biomes` (`byte[256]`) across `region/*.mca`,
  `DIM-1/region/*.mca`, and `DIM1/region/*.mca`. `WorldDigest` also inspects `level.dat_mcr`
  backups (without polluting `level.dat.schema`) and `data/*.dat` (`idcounts.dat` uncompressed,
  `map_*.dat` GZIP).
- **1.2.5 scripted world coverage (`scripted-world`, `scripted-world-stop`, `roundtrip-reload`,
  `roundtrip-reload-stop`):**
  - **256-block height:** blocks placed at `Y=0, 127, 140, 200, 255` in Overworld and `Y=250` in
    The End, exercising `ExtendedBlockStorage` section sparsity (`Y=0..15`).
  - **11 vanilla 1.2.5 TileEntities:** `Chest` (with enchanted Diamond Sword + empty chest),
    `Furnace` (active & idle), `Sign` (15-char and 20-char over-limit truncation), `MobSpawner`,
    `Trap` (Dispenser), `Music` (Note Block), `RecordPlayer` (Jukebox), `EnchantTable`, `Cauldron`
    (Brewing Stand with `BrewTime` + potions), `Piston` (moving piston with `blockId`, `blockData`,
    `facing`, `extending`, `progress`), and `Airportal` (End Portal).
  - **Scheduled ticks (`Level.TileTicks`):** pending repeater and sand ticks in Overworld and
    Nether, round-tripped through `AnvilChunkLoader`.
  - **41 Entity schemas (`entity-*.schema`):** covers every instantiable vanilla Minecraft 1.2.5
    entity type (`Arrow`, `Blaze`, `Boat`, `CaveSpider`, `Chicken`, `Cow`, `Creeper`,
    `EnderCrystal`, `EnderDragon`, `Enderman`, `EyeOfEnderSignal`, `FallingSand`, `Fireball`,
    `Ghast`, `Giant`, `Item`, `LavaSlime`, `Minecart`, `MushroomCow`, `Ozelot`, `Painting`, `Pig`,
    `PigZombie`, `PrimedTnt`, `Sheep`, `Silverfish`, `Skeleton`, `Slime`, `SmallFireball`,
    `SnowMan`, `Snowball`, `Spider`, `Squid`, `ThrownEnderpearl`, `ThrownExpBottle`,
    `ThrownPotion`, `Villager`, `VillagerGolem`, `Wolf`, `XPOrb`, `Zombie`; `Mob` and `Monster`
    are abstract in 1.2.5).
  - **1.2.5 Player (`players/*.dat`):** `foodLevel`, `foodSaturationLevel`,
    `foodExhaustionLevel`, `foodTickTimer`, `XpLevel`, `XpTotal`, `XpP`, `playerGameType`,
    `abilities` (`flying`, `mayfly`, `instabuild`, `invulnerable`), `Inventory[].tag.ench[]`, and
    `ActiveEffects[]` (`Id`, `Amplifier`, `Duration`).
  - **`WorldSavedData` (`data/idcounts.dat`, `data/map_0.dat`):** `MapData` is the only
    `WorldSavedData` subclass in vanilla Minecraft 1.2.5 (`VillageCollection` does not extend
    `WorldSavedData` and no `data/villages.dat` exists in 1.2.5).
- **McRegion -> Anvil upgrade (`mcregion-upgrade`, `mcregion-upgrade-flat`, `save-path=convert`):** Writes a deterministic
  McRegion (`version=19132`, `generatorName=default_1_1`) multi-dimension seed world
  (`region/r.0.0.mcr`, `region/r.-1.-1.mcr`, `DIM-1/region/r.0.0.mcr`, `DIM1/region/r.0.0.mcr`,
  including TileEntities and TileTicks), runs Minecraft 1.2.5's real `AnvilSaveConverter`
  (`isOldMapFormat` + `convertMapFormat` -> `level.dat` v19133 `generatorName=default`,
  `level.dat_mcr` backup, `.mca` files with `WorldChunkManager`/`WorldChunkManagerHell` biomes),
  then boots the 1.2.5 server against the upgraded world. `mcregion-upgrade-flat` exercises
  `WorldType.FLAT` (`generatorName=flat`), `TAG_Int LastUpdate` legacy conversion, pre-existing
  `.mca` file skip, and corrupt `.mcr` recovery.
- **1.2.5 edge, entity, cache & full-block upgrade cases (`level-dat-old-missing`,
  `level-dat-old-corrupt`, `level-dat-atomic-swap`, `corrupt-region-recovery`,
  `region-edge-limits`, `chunk-unload-save-reload`, `nether-end-regions`,
  `nether-end-regions-reload`, `multi-player-sessions`, `session-lock-contention`,
  `maps-worldsaveddata`, `maps-worldsaveddata-reload`, `tile-entities-edge-values`,
  `tile-entities-edge-reload`, `region-cache-eviction`, `all-entities-roundtrip`,
  `all-entities-reload`, `nbt-edge-and-guards`, `maps-bounds-and-sync`,
  `mcregion-upgrade-full-blocks`):**
  Mirrors Beta 1.7.3 edge, lock contention, atomic swap, sector grow/hole reuse & 255-sector limit,
  `>= 256` `RegionFileCache` eviction, multi-player, maps & dirty-column sync, 11-TileEntity reload,
  and all-41-entity cold-reload suites on Anvil, plus `.mca` `GZIP` compression, `Sections[].Add`,
  `DIM1` End dimension persistence, `AnvilChunkLoader` queue overlap, `NBTTag*` equality/hash/copy/
  wrong-type defaults, `WorldInfo` `default_1_1` & `generatorVersion` edges, and
  `mcregion-upgrade-full-blocks` upgrading all `0..255` block IDs and `0..15` data values across
  `Y=0..127` with `level.dat_mcr` backup & missing-`region/` edges.

### Additional 1.2.5 determinism findings

- **`World.scheduledTickSet` Java 8+ `HashSet` treeification:** `World.getPendingBlockUpdates`
  iterates `World.scheduledTickSet` (`HashSet<NextTickListEntry>`) to write `Level.TileTicks`.
  `NextTickListEntry.hashCode` is computed from position and block id, but it keeps only `x` mod 16
  and `z` mod 16384, so bins grow past eight entries and turn into trees (the server lockstep's
  `LockstepTickProbe` counts them), and `NextTickListEntry` (`sc`) declares raw
  `implements Comparable`, so equal hashes in a tree bin are ordered by `System.identityHashCode`.
  Both 1.2.5 twins keep the game's `HashSet` and run with
  `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2` (`SavesGameVersion.jvmOptions`, declared as
  `jvm.options` in the PIN), which makes every identity hash 1, so `TileTicks` come out in the same
  order in every process.
- **`ThreadedFileIOBase` drain:** Both 1.2.5 twins call `waitForFinish()` after every `doTick()`,
  `save-all`, and `stopServer()` so queued `AnvilChunkLoader` writes flush deterministically to
  `.mca` before exit (`System.exit(0)` terminates the non-daemon `"File IO Thread"`).
- **`ChunkCoordIntPair` `Comparable` and `PlayerUsageSnooper` no-op:** Applied via `SavesRewriter`
  identically to `TerrainOracle` and `ServerLockstep`.

### Vanilla 1.2.5 round-trip persistence findings

Comparing `scripted-world` vs `roundtrip-reload` (`roundtrip-diff.txt`) and `scripted-world-stop`
vs `roundtrip-reload-stop` (`roundtrip-diff-stop.txt`) shows **13 of 18 files are 100%
byte-identical** (all 4 Nether `.mca`, all 4 End `.mca`, `data/idcounts.dat`, `data/map_0.dat`,
`players/tester.dat`, `level.dat`, `session.lock`) and documents two genuine vanilla 1.2.5
behaviors:

1. **3-world `WorldServerMulti` cascade (`level.dat_old` + Overworld `Level.LastUpdate`):**
   `worldMngr` saves `[0]=Overworld`, `[1]=Nether`, `[2]=The End` in order (and `stopServer()`
   loops `saveServerWorld()` 3 times). Because neither Nether nor The End shares Overworld's
   `WorldInfo`, **The End** (`Time=0`, `SpawnY=50` from `WorldProviderEnd.getAverageGroundLevel`)
   overwrites `level.dat` last, rotating Nether (`SpawnY=64`) into `level.dat_old`. On cold reload,
   all three worlds read The End's `level.dat`, changing `level.dat_old` `Data.SpawnY: 64 -> 50`
   and rewriting Overworld chunks' `Level.LastUpdate: 18000 -> 0`. Unlike Beta 1.7.3,
   `Data.SizeOnDisk` remains `0` even across `stopServer()` because `AnvilChunkLoader` never adds
   `RegionFile.getSizeDelta()` to `WorldInfo`.
2. **`TileEntitySign.readFromNBT` 15-character truncation:** Sign 2's `Text1` truncates
   `"ABCDEFGHIJKLMNOPQRST" -> "ABCDEFGHIJKLMNO"` on reload in chunk `(0, 0)`.

### Frozen 1.2.5 evidence (`evidence/1.2.5/vanilla/saves/`)

Schema-2 PIN: `evidence/1.2.5/vanilla/saves/PIN`
(`evidence.sha256=`<!-- worldline:value pin.125.vanilla.saves.evidence_sha256 -->4b1301d13f68dce3298f56f97ecae1294b704b760157c9c25e1bb791de1e4572<!-- /worldline:value -->,
`qualified.commit=`<!-- worldline:value pin.125.vanilla.saves.qualified_commit -->92f5f4dec<!-- /worldline:value -->, <!-- worldline:value manifest.125.vanilla.saves.evidence_files -->89<!-- /worldline:value --> files in `evidence/manifest.properties`, <!-- worldline:value saves.125.schemas -->57<!-- /worldline:value --> `saves-schema 1`
files under `schemas/`, clean-tree 4/4 receipt in
`evidence/1.2.5/vanilla/saves/receipts/verify.properties`).

| Evidence file | Save path | Frozen SHA-256 |
| --- | --- | --- |
| `fresh-world.digest` | `save-all` | `76a747b4fe07e37fe2ad048ab3d4c2649af465078eff9000d47d52b61dfd9430` |
| `fresh-world-stop.digest` | `stop` | `e32d4b837752a55309b3acb1f0fbc7200b765c70746c0550e4242228d6a65807` |
| `scripted-world.digest` | `save-all` | `f2b14513b91f3421718b393dd2727b330c63d05087c06d81b5fd9a631090c654` |
| `scripted-world-stop.digest` | `stop` | `d6e1680b4e58b1a8b9f7ce40183f2be073d0aaaca605565d18fd90db0a9fdd3c` |
| `roundtrip-reload.digest` | `save-all` | `225d76aab27e54a2afb2094425961dfd445b079bac3bd651a87570f13429c167` |
| `roundtrip-reload-stop.digest` | `stop` | `20472ba541dc84fb87e491e1e45f454b7142022f3b251693fd5491232cbb9dd5` |
| `autosave-unload-reload.digest` | `autosave` | `b1511364ebfd75f8dd9255dcd2d3357360ba027cd4defe54201869a7f2cf4a9e` |
| `mcregion-upgrade.digest` | `convert` | `5326bc42d4c90d6f59eab1d0068d9d825f38d08db932e4faa87b317667de150e` |
| `level-dat-old-missing.digest` | `save-all` | `d6d4a51001f2fe813dee4ed697dc5cab381b138717010a4e6f1c1c61b7abfac3` |
| `level-dat-old-corrupt.digest` | `save-all` | `6059471827d43b3cf1fd4161243a6e6abe59c3127732ac990e16b86f228babb2` |
| `level-dat-atomic-swap.digest` | `save-all` | `b94d39e2f3746a4b62d7a8e7902a09302a85ee6a0b4d250c129c6c8ea6ea63e2` |
| `corrupt-region-recovery.digest` | `save-all` | `daa3f9922274769ecb70f7036442f7741e25017d898345105de22229c94c0572` |
| `region-edge-limits.digest` | `save-all` | `e4ae5e5392bdccc59902ac92f7ee99bb1c17883e0469cba7a062ca5c66a6a159` |
| `chunk-unload-save-reload.digest` | `unload` | `24997080e1ba40204dea8edda1736836ac8fcaf6bed445ffc3f7523a43001f49` |
| `nether-end-regions.digest` | `stop` | `4e74f2db5975501bf3ba96acb6175088604480eddba6b1ff49bef427fc972e3e` |
| `nether-end-regions-reload.digest` | `stop` | `05647169354d619696c127c58e68594f30c1097400e8366494aa81e19e335324` |
| `multi-player-sessions.digest` | `save-all` | `9f6a86f8e90065e3dea492143bd44865f771b84c8fbad9a945671cf2173e3cda` |
| `session-lock-contention.digest` | `lock-guard` | `8a441d79b32b771eabac7caf32fed9701c8578b91d081de92904f07b5f093fe1` |
| `maps-worldsaveddata.digest` | `save-all` | `a0584aed30e27cd1da584dace1eb2888953114be87a880e4680d8c4190976a06` |
| `maps-worldsaveddata-reload.digest` | `save-all` | `bfdd231a443bee929fbacf324a3b6a8eec64129df8605aed2dc58559f1f0215d` |
| `tile-entities-edge-values.digest` | `stop` | `91edc8f2671c3dddadbe682f8c997b9db3269a0269de5746b23aedc211c7ad29` |
| `tile-entities-edge-reload.digest` | `stop` | `96f334ab41f759553a9e1d60850b6d0cab31dcf6df352a7c3c5f2e8f0647c1f6` |
| `mcregion-upgrade-flat.digest` | `convert` | `e1205fdec522edf0c6302b96e5741596e9f115d56b0f1659dd48033ef92e4189` |
| `region-cache-eviction.digest` | `save-all` | `8c2aaeb50aa61a00cc31296d86732dd330dc4205aee1b6b1cf515810b9ca2a5c` |
| `all-entities-roundtrip.digest` | `stop` | `e26a78cb9a45cc9750c0ff0eea6c26412f794fcf96f52dfcf959c4825547695c` |
| `all-entities-reload.digest` | `stop` | `8b7fbfd358d03212fae638b53fe1d4e681e9ce11ce1bf249160387f54aa620ee` |
| `nbt-edge-and-guards.digest` | `save-all` | `6c34670f90dacfae6e5ee1fe600bdb652c07e6ffc1d2035bd750c9e5b201692a` |
| `maps-bounds-and-sync.digest` | `save-all` | `ecb3987d820a5ed9bb399b9c6c1f4879dfd742c7cb561f715656e147d3c6b5dc` |
| `mcregion-upgrade-full-blocks.digest` | `convert` | `79c42d5eda90aee7ce9a0884de1bb9b6789acfb22ef65499f8a97afb31202b29` |
| `roundtrip-diff.txt` | `save-all` | `d489c0c0085425399ad652802ccc3791ebd103dfec444db6a9489e80be7e6b4e` |
| `roundtrip-diff-stop.txt` | `stop` | `7778b5fb61eba6b5159906e8e50426a7281b04b58f6c59700837fae64fdd5681` |
| `index.txt` | all | `755ab46e2b74088f992ac09515ffb934a6e35c0a801fe76816d19cb02503a0e5` |

Both `roundtrip-diff*.txt` files are summaries (see [Large round-trip diffs](#large-round-trip-diffs));
the SHA-256 above is the whole diff's, kept under `local/evidence/1.2.5/vanilla/saves/`.

### JaCoCo 0.8.12 saves coverage (Minecraft 1.2.5 mapped twin and official server, 34 classes)

Measured by `WORLDLINE_SAVES_JOBS=2 WORLDLINE_SAVES_COVERAGE_TWIN=both java -Xmx1g tools/harness/saves/SavesOracle.java coverage --game 1.2.5`
across <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases vs the prior 23-case baseline (`424 / 550 = 77.1%` reachable branches). Reachable
denominators subtract the <!-- worldline:value cov.125.saves.dead_b -->29<!-- /worldline:value --> mechanically proved dead branches (<!-- worldline:value cov.125.saves.dead_m -->9<!-- /worldline:value --> dead methods; `29` dead
branch guards: `NBTBase` +7, `RegionFile` +6, `MapStorage` +5, `NBTTagIntArray` +4, `NBTTagString`
+4, `MapData` +2, `AnvilChunkLoader` +1) in `tools/harness/subsystems/unreachable.tsv`:

| Twin / Scope (34 classes) | Lines (23 -> <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases) | Branches (23 -> <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases) | Instructions (23 -> <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases) |
| --- | ---: | ---: | ---: |
| **Mapped twin (raw)** | `1,337 ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.lines.comma -->1,401 / 1,494<!-- /worldline:value --> (`89.5% ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.lines.pct -->93.8%<!-- /worldline:value -->) | `424 ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.comma -->518 / 562<!-- /worldline:value --> (`75.4% ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.pct -->92.2%<!-- /worldline:value -->) | `5,867 ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.instructions.comma -->6,149 / 6,539<!-- /worldline:value --> (`89.7% ->` <!-- worldline:value pin.125.vanilla.saves.cov.mapped.instructions.pct -->94.0%<!-- /worldline:value -->) |
| **Mapped twin (reachable)** | n/a | **`424/550 ->` <!-- worldline:value cov.125.saves.reach_branches_pct -->518 / 533 (97.2%)<!-- /worldline:value -->** | n/a |
| **Official server JAR (raw)** | <!-- worldline:value pin.125.vanilla.saves.cov.official.lines.ratio_pct -->1,366 / 1,458 (93.7%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.saves.cov.official.branches.ratio_pct -->518 / 562 (92.2%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.saves.cov.official.instructions.ratio_pct -->6,342 / 6,805 (93.2%)<!-- /worldline:value --> |
| **Official server JAR (reachable)** | n/a | **<!-- worldline:value pin.125.vanilla.saves.cov.official.reachable.branches.ratio_pct -->518 / 533 (97.2%)<!-- /worldline:value -->** | n/a |

Both the untouched official server JAR and the RetroMCP-mapped twin cover the exact same `518 / 562`
raw branches (`518 / 533 = 97.19%` reachable) across all 34 classes:

| Class | Mapped Lines | Official Lines | Raw Branches (Mapped = Official) | Dead B | Reachable Branches |
| --- | ---: | ---: | ---: | ---: | ---: |
| `AnvilChunkLoader` | 182 / 186 (97.8%) | 170 / 174 (97.7%) | 64 / 70 (91.4%) | 1 | 64 / 69 (92.8%) |
| `AnvilChunkLoaderPending` | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `AnvilConverterData` | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `AnvilSaveConverter` | 91 / 94 (96.8%) | 90 / 94 (95.7%) | 35 / 36 (97.2%) | 0 | 35 / 36 (97.2%) |
| `AnvilSaveConverterFileFilter` | 4 / 4 (100.0%) | 2 / 2 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `AnvilSaveHandler` | 19 / 21 (90.5%) | 19 / 21 (90.5%) | 4 / 4 (100.0%) | 0 | 4 / 4 (100.0%) |
| `ChunkLoader` | 68 / 69 (98.6%) | 69 / 71 (97.2%) | 29 / 30 (96.7%) | 0 | 29 / 30 (96.7%) |
| `CompressedStreamTools` | 14 / 24 (58.3%) | 12 / 21 (57.1%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) |
| `NibbleArrayReader` | 9 / 9 (100.0%) | 11 / 11 (100.0%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) |
| `RegionFile` | 143 / 149 (96.0%) | 143 / 149 (96.0%) | 70 / 76 (92.1%) | 6 | 70 / 70 (100.0%) |
| `RegionFileCache` | 29 / 32 (90.6%) | 26 / 28 (92.9%) | 10 / 12 (83.3%) | 0 | 10 / 12 (83.3%) |
| `RegionFileChunkBuffer` | 7 / 7 (100.0%) | 7 / 7 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `SaveFormatOld` | 23 / 26 (88.5%) | 21 / 24 (87.5%) | 8 / 8 (100.0%) | 0 | 8 / 8 (100.0%) |
| `SaveHandler` | 105 / 113 (92.9%) | 98 / 106 (92.5%) | 26 / 26 (100.0%) | 0 | 26 / 26 (100.0%) |
| `ThreadedFileIOBase` | 34 / 38 (89.5%) | 34 / 38 (89.5%) | 12 / 12 (100.0%) | 0 | 12 / 12 (100.0%) |
| `WorldInfo` | 134 / 135 (99.3%) | 133 / 134 (99.3%) | 17 / 18 (94.4%) | 0 | 17 / 18 (94.4%) |
| `MapStorage` | 91 / 99 (91.9%) | 85 / 91 (93.4%) | 32 / 40 (80.0%) | 5 | 32 / 35 (91.4%) |
| `WorldSavedData` | 8 / 8 (100.0%) | 8 / 8 (100.0%) | 0 / 0 (n/a) | 0 | 0 / 0 (n/a) |
| `MapCoord` / `MapData` (2 classes) | 84 / 84 (100.0%) | 77 / 77 (100.0%) | 50 / 52 (96.2%) | 2 | 50 / 50 (100.0%) |
| `MapInfo` | 44 / 46 (95.7%) | 43 / 45 (95.6%) | 20 / 22 (90.9%) | 0 | 20 / 22 (90.9%) |
| `NBTBase` + 12 `NBTTag*` (13 classes) | 284 / 342 (83.0%) | 290 / 348 (83.3%) | 137 / 152 (90.1%) | 15 | 137 / 137 (100.0%) |
| **TOTAL (34 classes)** | **1,401 / 1,494 (93.8%)** | **1,366 / 1,458 (93.7%)** | **518 / 562 (92.2%)** | **29** | **518 / 533 (97.2%)** |

#### Remaining uncovered reachable branches in Minecraft 1.2.5 (`15` branches)

| Class | Site | Missed | Why it stays uncovered |
| --- | --- | ---: | --- |
| `AnvilChunkLoader` | `loadChunk` L29, `func_48463_a` L90 | 2 | Loop fallthrough when `field_48467_b.contains(pos)` is true without a matching entry in `field_48469_a`; invariant-impossible because both structures are mutated together under `synchronized(field_48468_c)`. |
| `AnvilChunkLoader` | `func_48465_a` L257, L269, L281 (`Entities`/`TileEntities`/`TileTicks` `!= null`) | 3 | Defensive null checks on `NBTTagCompound.getTagList(...)`, which always returns a non-null `NBTTagList` when absent or mismatched. (`writeNextIO` L116 `var1 != null` is already proved dead in `unreachable.tsv`.) |
| `MapStorage` | `loadData` L30, `saveData` L84, `loadIdCounts` L106, `getUniqueDataId` L142 (`3` net after `5` dead `File != null` guards in `unreachable.tsv`) | 3 | `if (this.saveHandler != null)` null guards; every real dedicated-server `World` passes a non-null `AnvilSaveHandler`. |
| `RegionFileCache` | `createOrLoadRegionFile` L23, `clearRegionFileReferences` L49 | 2 | `SoftReference<RegionFile>.get() == null` only triggers under JVM heap reclamation; cannot be forced deterministically without flaky GC/OOM harnesses. |
| `MapInfo` | `func_28118_a` L43, L45 | 2 | Wire-sync player-icon array diff when icon count changes or an icon byte changes at equal length between 5-tick sync intervals; not part of on-disk persistence. |
| `WorldInfo` | `<init>(NBTTagCompound)` L35 | 1 | `if (var1.hasKey("generatorVersion"))` false edge when `generatorName` resolves to a versioned `WorldType` (`func_48453_c() == true`) while `generatorVersion` is absent. |
| `ChunkLoader` | `convertToAnvilFormat` L99 | 1 | Defensive `if (var0.tileTicks != null)` false edge during McRegion-to-Anvil conversion (`ChunkLoader.load` sets `tileTicks = nbt.getTagList("TileTicks")`, which always returns a non-null `NBTTagList`). |
| `AnvilSaveConverter` | `func_48498_c` L72 | 1 | `if (!var2.exists())` inside the `level.dat_mcr` backup helper invoked immediately after `convertMapFormat` has read `level.dat` from `var2`; requires concurrent external deletion of the world directory mid-conversion. |
