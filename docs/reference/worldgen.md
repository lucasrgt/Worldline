---
title: Worldgen
description: Deterministic Minecraft Beta 1.7.3 Overworld and Nether worldgen oracle covering declared origin-halo grids, full MinecraftServer.initWorld real starts, 20-seed biome completeness, and JaCoCo 0.8.12 coverage.
status: stable
since: 2.0
---

# Worldgen

The worldgen oracle runs the official Minecraft Beta 1.7.3 dedicated-server chunk generators and
populators headlessly with no network, no wall clock, no worker threads, and every no-arg
`java.util.Random` seeded deterministically, across both the **Overworld** (`dimension 0`) and the
**Nether** (`dimension -1`). It freezes per-chunk digests of every generated plane as evidence for
Lazuli.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release). Every JVM runs with
`-Xmx1g`, with `DISPLAY` and `WAYLAND_DISPLAY` unset, and at most **2 game JVM processes** active
concurrently (mapped pair first, then official pair; set `WORLDLINE_EXTERNAL_JOBS=1` to run game
JVMs strictly sequentially):

```text
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify            # all 61 traces x 4 procs + m111/m121 check
java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze            # verify base digests & freeze additive suites
java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze real-start # freeze one additive suite (origin-halo|real-start|targeted)
java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage          # JaCoCo 0.8.12 coverage across all 42 worldgen classes
java -Xmx1g tools/harness/terrain/TerrainOracle.java generate-20       # run 20 seeds from master seed (both dims)
java -Xmx1g tools/harness/terrain/TerrainOracle.java run SEED DIM      # run one origin-halo (seed, dim) across 4 procs
java -Xmx1g tools/harness/terrain/TerrainOracle.java real-start SEED   # run one real-start Overworld+Nether across 4 procs
java -Xmx1g tools/harness/terrain/TerrainOracle.java check-m111        # verify seed 17320110707 dim 0 against m111/m121
```

Every case runs in **4 separate fresh JVM processes** (2 mapped, then 2 official):

- 2 **mapped** processes (`MappedTerrainMain`, compiled against the RetroMCP-recompiled server in
  `local/workspaces/b1.7.3/minecraft_server/bin`, plus non-class resources extracted from the
  official server JAR);
- 2 **official** processes (`OfficialTerrainMain`, compiled directly against the untouched official
  server JAR named by `artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is verified on
  every run).

All 4 processes must exit `0` and emit **byte-identical** `terrain-trace 1` files (`Files.mismatch
== -1`). Two runs per twin prove run-to-run determinism; mapped against official proves the driver
does not depend on decompiler artifacts or field/method mapping errors. Agreed traces are left in
`.worldline/terrain/` during a run (never committed; delete scratch output after verification).

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/terrain/TerrainOracle.java` | JDK 21 single-file entry point; compiles `runner/` + `HexDigest` (`-J-Xmx1g`) and launches `TerrainRunner` (`-Xmx1g`, headless) |
| `tools/harness/terrain/runner/` | CLI orchestrator (`TerrainRunner`), twin compiler/JAR verifier (`TerrainBuilder`), bounded twin executor (`TerrainTwinExec`, max 2 concurrent `-Xmx1g` JVMs), seed/case parser (`TerrainSeeds`), m111/m121 cross-checker (`TerrainCrossCheck`), JaCoCo 0.8.12 mapped-twin coverage (`TerrainCoverage`, `TerrainCoverageReport`), headless process utilities (`TerrainProcess`) |
| `tools/harness/terrain/launcher/` | `URLClassLoader` (`TerrainLauncher`, parent = platform) and JDK-internal ASM rewriter (`TerrainRewriter`) |
| `tools/harness/terrain/common/` | Shared driver (`TerrainDriver`), config (`TerrainConfig`), twin contract (`TerrainGame`), `TerrainRandom`, reflection helper (`TerrainReflect`), m111/m121 metrics (`TerrainM111Metrics`) |
| `tools/harness/terrain/mapped/` | RetroMCP mapped-name `TerrainGame` and main class |
| `tools/harness/terrain/official/` | Untouched official-JAR obfuscated `TerrainGame` and main class |
| `evidence/b1.7.3/vanilla/worldgen/` | Committed frozen seed plans and trace SHA-256 digests: untouched base `seeds.txt` / `digests.sha256`, additive `origin-halo-seeds.txt` / `origin-halo-digests.sha256`, `real-start-seeds.txt` / `real-start-digests.sha256`, and `targeted-cases.txt` / `targeted-digests.sha256` |

## Generation, population, and lighting modes

### 1. Declared load-sequence mode (`origin-halo` and targeted regions)

For each `(seed, dimension)` in `seeds.txt`, `origin-halo-seeds.txt`, and `targeted-cases.txt`:

1. **Pre-written `level.dat` (no spawn walk).** Before constructing `WorldServer`, the driver writes
   a minimal vanilla `level.dat` via `SaveOldDir.func_22094_a(WorldInfo)` with `RandomSeed = seed`
   and `Spawn = (0, 64, 0)`. `World.<init>` therefore skips `generateSpawnPoint()`. `WorldServer` is
   constructed directly for `dimension` (`0` -> `WorldProviderSurface` / `ChunkProviderGenerate` /
   `WorldChunkManager`; `-1` -> `WorldProviderHell` / `ChunkProviderHell` / `WorldChunkManagerHell`)
   with `difficultySetting = 0`, `setAllowedSpawnTypes(false, false)`, and `spawnPeacefulMobs =
   false`.
2. **Fixed load halo and loop order.** The default `origin-halo` target region is `9 x 9` chunks
   (`[-4..4] x [-4..4]`, 81 chunks) loaded through a `13 x 13` chunk halo (`[-6..6] x [-6..6]`, 169
   chunks, 2-chunk margin on all four sides) in `(cx outer ascending, cz inner ascending)` order,
   draining `while (world.func_6156_d()) {}` after each `loadChunk`.
3. **Population guarantees.** Every target chunk in `[-4..4] x [-4..4]` has all four contributing
   populators (`(cx-1, cz-1)`, `(cx-1, cz)`, `(cx, cz-1)`, `(cx, cz)`) and all eight neighbors
   populated and lit; the driver asserts `isTerrainPopulated == true` for every recorded chunk.
4. **Zero simulation ticks.** No `World.tick()` runs.

### 2. Real server start mode (`real-start-<name>`, `nether-real-start-<name>`)

Real-start cases mirror the exact official bytecode of `MinecraftServer.initWorld` (`a(il, String,
long)` verified via `javap -c` against `minecraft-b1.7.3-server.jar`) with **no pre-written
`level.dat`**:

1. **Sequential world construction (Overworld then Nether).** Inside one server setup with a single
   `SaveOldDir(directory, "world", true)` and default `PropertyManager` (`spawn-animals=true`,
   `spawn-monsters=true`, `allow-nether=true`):
   - `worldMngr[0] = new WorldServer(server, save, "world", 0, seed)`: because `level.dat` does not
     exist, `World.<init>` runs `generateSpawnPoint()` with `World.rand` (seeded to `RAND_SEED =
     1L`), walking random `(x, z)` steps of `rand.nextInt(64) - rand.nextInt(64)` until
     `WorldProviderSurface.canCoordinateBeSpawn` finds `Block.sand`. It does **not** save
     `level.dat` to disk.
   - `worldMngr[1] = new WorldServerMulti(server, save, "world", -1, seed, worldMngr[0])`: because
     `level.dat` is still absent on disk during `initWorld`, `World.<init>` also runs
     `generateSpawnPoint()` on the Nether using `WorldProviderHell.canCoordinateBeSpawn` (first
     column where `getFirstUncoveredBlock` above `y = 63` is an opaque non-bedrock block) with its
     own seeded `World.rand`, loading Nether spawn-walk chunks and setting an independent Nether
     spawn coordinate.
   - Each world attaches `WorldManager`, sets `difficultySetting = 1`, `setAllowedSpawnTypes(true,
     true)`, and updates `configManager.setPlayerManager(worldMngr)`.
2. **Exact 196-block preload loop (Overworld first, then Nether).** Bytecode `sipush 196` runs:

   ```text
   for dimIndex in {0, 1}:
     spawn = worldMngr[dimIndex].getSpawnPoint()
     for dx = -196; dx <= 196; dx += 16:      # 25 steps: -196, -180, ..., +188
       for dz = -196; dz <= 196; dz += 16:    # 25 steps: -196, -180, ..., +188
         worldMngr[dimIndex].chunkProviderServer.loadChunk((spawn.posX + dx) >> 4, (spawn.posZ + dz) >> 4)
         while worldMngr[dimIndex].func_6156_d(): pass
   ```

   Because `188 + 16 = 204 > 196`, the `25 x 25` preload square spans `[(spawn.posX - 196) >> 4 ..
   (spawn.posX + 188) >> 4] x [(spawn.posZ - 196) >> 4 .. (spawn.posZ + 188) >> 4]`. Note the
   asymmetry when `spawn` is `(0, 64, 0)` (e.g. `real-start-gen-1`): `(-196) >> 4 = -13` and
   `(+188) >> 4 = +11` (`[-13..11] x [-13..11]`, not `[-12..12]`).
3. **Recording both dimensions.** Each JVM process emits both `real-start-<name>` (`dim 0`) and
   `nether-real-start-<name>` (`dim -1`), recording **every chunk loaded by `ChunkProviderServer`**
   (the `25 x 25 = 625` preload chunks plus any `generateSpawnPoint()` walk chunks outside the
   preload square, e.g. `real-start-gen-3` with 116 walk chunks and 707 total loaded chunks) in
   `(cx, cz)` ascending order. Every chunk in the `25 x 25` square must be present and every
   interior/west/north chunk in the `24 x 24` square `[minCx..maxCx-1] x [minCz..maxCz-1]` must have
   `populated=1`.

## Trace format (`terrain-trace 1`)

UTF-8 text with LF (`\n`) line endings and a final trailing newline. Both twins emit identical
headers (using the verified official server JAR SHA-256) so raw trace files are byte-identical
across all 4 processes.

Declared region header (unchanged for all existing frozen digests):

```text
terrain-trace 1
seed <signed-64-bit-decimal>
dimension <0|-1>
region <minCx> <maxCx> <minCz> <maxCz> load <loadMinCx> <loadMaxCx> <loadMinCz> <loadMaxCz>
aux_seeds rand=1 dist=2 math=3 entity=4 container=5
jdk 21
jar_sha256 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d
<cx> <cz> blocks=<sha256> meta=<sha256> skylight=<sha256> blocklight=<sha256> height=<sha256> biomes=<sha256> populated=<0|1>
...
end <chunk_count>
```

Real-start header adds `mode real-start`, `spawn <sx> <sy> <sz>`, and `preload 196 region ... walk
<walkCount>`:

```text
terrain-trace 1
mode real-start
seed <signed-64-bit-decimal>
dimension <0|-1>
spawn <sx> <sy> <sz>
preload 196 region <minCx> <maxCx> <minCz> <maxCz> walk <walkCount>
aux_seeds rand=1 dist=2 math=3 entity=4 container=5
jdk 21
jar_sha256 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d
<cx> <cz> blocks=<sha256> meta=<sha256> skylight=<sha256> blocklight=<sha256> height=<sha256> biomes=<sha256> populated=<0|1>
...
end <chunk_count>
```

Chunk lines appear in `(cx, cz)` lexicographic order (`cx` outer ascending, `cz` inner ascending).
All digests are lowercase 64-character hex SHA-256:

| Field | Exact byte layout hashed |
| --- | --- |
| `blocks` | `Chunk.blocks`: 32,768 raw bytes, index `(lx << 11) \| (lz << 7) \| y` (`lx, lz in 0..15`, `y in 0..127`) |
| `meta` | `Chunk.data.data`: 16,384 raw bytes (`NibbleArray`, index `i = (lx << 11) \| (lz << 7) \| y`, byte `i >> 1`, low nibble if `(i & 1) == 0`, high nibble otherwise) |
| `skylight` | `Chunk.skylightMap.data`: 16,384 raw bytes (same `NibbleArray` layout) |
| `blocklight` | `Chunk.blocklightMap.data`: 16,384 raw bytes (same `NibbleArray` layout) |
| `height` | `Chunk.heightMap`: 256 raw bytes, index `(lz << 4) \| lx` |
| `biomes` | Evaluated after generation via `WorldChunkManager.loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16)`. For `idx = 0..255` (`lx * 16 + lz`, `lx` outer `0..15`, `lz` inner `0..15`), feeds `biome.biomeName + "\n"` in UTF-8 |
| `populated` | `1` if `Chunk.isTerrainPopulated` is true, `0` otherwise (`1` for all declared-region chunks; `0` possible on `maxCx`/`maxCz` border or isolated walk chunks in `real-start`) |

### Nether (`dimension -1`) specific observations

- **Biomes:** `WorldProviderHell` installs `WorldChunkManagerHell(BiomeGenBase.hell, 1.0, 0.0)`, so
  every Nether chunk returns `"Hell"` for all 256 columns and hashes to
  `71cbd1fea243664778d8c8d8a774dd911b044e7f14c00e5e01c483ee51f9f27e`.
- **Un-reseeded `ChunkProviderHell.hellRNG`:** Unlike `ChunkProviderGenerate.populate`, which
  reseeds `this.rand` from `(worldSeed, cx, cz)`, `ChunkProviderHell.populate` **never reseeds
  `this.hellRNG`**. It continues drawing from whatever state prior `provideChunk` and `populate`
  calls left in `hellRNG`. Fixing the exact load sequence (either the declared `[-6..6] x [-6..6]`
  halo or the exact `initWorld` spawn walk + 196-block preload) is therefore mandatory for Nether
  reproducibility.
- **Nether `heightMap` and `skylightMap` quirk:** `ChunkProviderHell.provideChunk` does not call
  `Chunk.func_353_b()`, so `heightMap` and `skylightMap` start all-zero (`height =
  5341e6b2646979a70e57653007a1f310169421ec9bdd9f1a5648f75ade005af1`, `skylight =
  4fe7b59af6de3b665b67788cc2f99892ab827efae3a467342b3bb4e3bc8e5bfe`). However, `Chunk.setBlockID`
  omits the `!worldProvider.field_4306_c` guard that `Chunk.setBlockIDWithMetadata` has, so opaque
  blocks placed via `setBlockWithNotify` (`WorldGenGlowStone1`, `WorldGenGlowStone2`,
  `WorldGenHellLava`) update `heightMap` for those columns while `skylightMap` remains all-zero.

## Determinism hazards discovered and solved

| Hazard | Where it occurs in Beta 1.7.3 | Resolution |
| --- | --- | --- |
| `World.rand = new Random()` used during population and `generateSpawnPoint` | `WorldGenLiquids` / `WorldGenHellLava` set `scheduledUpdatesAreImmediate = true`; `World.scheduleUpdateTick` invokes `Block.updateTick(..., this.rand)` directly. In `real-start`, `World.generateSpawnPoint` also walks `(x, z)` using `World.rand`. | `TerrainRewriter` rewrites `World` no-arg `Random` site 1 to `new Random(1L)`. |
| `World.distHashCounter = new Random().nextInt()` | `World.<init>` no-arg `Random` site 0. | Rewritten to `new Random(2L)`. |
| `Math.random()` during population | `BlockFluid.func_300_h` (lava fizz when lava meets water) and `EntityItem.<init>` (when liquid washes away flowers/grass/mushrooms). | JVM-wide `Math$RandomNumberGeneratorHolder.randomNumberGenerator` reseeded to `3L` via `--add-opens java.base/java.lang=ALL-UNNAMED`. |
| `Entity.rand = new Random()` | Reached if immediate liquid flow drops an `EntityItem`. | Rewritten to `new Random(4L + entity.entityId)`. |
| Block/item/tile/explosion no-arg `Random`s | `BlockChest`, `BlockFurnace`, `BlockDispenser`, `Item.itemRand`, `TileEntityDispenser`, `Explosion`. | Rewritten to `5L + blockID`, `4L`, `3L`, `2L`; remaining no-arg `Random`s (`MapGenBase`, `WorldGenBigTree`, noise defaults) rewritten to `0L`. |
| `WorldServerMulti` runs Nether `generateSpawnPoint()` during `initWorld` | Because `MinecraftServer.initWorld` does not save `level.dat` between `worldMngr[0]` and `worldMngr[1]`, `WorldServerMulti` also sees `worldInfo == null` and runs a Nether spawn walk before preloading. | `real-start` mode constructs both `worldMngr[0]` and `worldMngr[1]` before running the preload loop, matching `MinecraftServer.initWorld` bytecode exactly. |
| Shared JVM static state across Overworld and Nether during `initWorld` | `Math.random()` and `Entity.nextEntityID` consumed during Overworld preload persist into Nether preload inside one real server startup. | `real-start` runs both dimensions in one fresh JVM per `(seed, twin, run)` in exact `initWorld` order. |
| `196`-block preload asymmetry (`-196..+188`, not `-192..+192`) | `for (dx = -196; dx <= 196; dx += 16)` stops at `dx = +188`, shifting the `25 x 25` chunk window by `-1` whenever `(spawn & 15) < 4`. | `TerrainDriver` uses the exact `dx = -196; dx <= 196; dx += 16` loop verified by `javap -c`. |
| Un-reseeded `ChunkProviderHell.hellRNG` | `ChunkProviderHell.populate` never reseeds `hellRNG`, coupling Nether output to exact chunk load order. | Fixed declared halo (`origin-halo`) or exact `initWorld` walk + preload (`real-start`). |
| Static mutable game state across runs | `Entity.nextEntityID`, `NextTickListEntry.nextTickEntryID`, `RegionFileCache`, `BlockSand.fallInstantly`, `AxisAlignedBB` / `Vec3D` pools. | Every `(case, twin, run)` executes in a fresh `-Xmx1g` JVM process and fresh world directory. |
| `HashMap` / `HashSet` iteration order | Collection iteration inside chunk/world maps depends on JDK version. | Runner fails closed unless `Runtime.version().feature() == 21`. |
| Wall clock timestamps | `World.lockTimestamp`, `session.lock`, `WorldInfo.LastPlayed`. | Reach disk metadata only; never affect chunk data, lighting, or biomes. |

## 20-seed biome coverage and Rainforest audit

The 20 generated `origin-halo` seeds consist of the 5 untouched base generated seeds (`gen-1..gen-5`
in `seeds.txt`, draws `#1..#5` from `new Random(0x574F524C444C494EL)`) plus 15 additive generated
seeds in `origin-halo-seeds.txt`: sequential draws `#6..#19` (`origin-halo-gen-6..19`) and draw
`#37` (`origin-halo-rainforest`, seed `-4246229291745501430`) from the same deterministic stream.
Together with `m111`, the `origin-halo` suite covers 21 seeds across both Overworld and Nether.

### Complete Beta 1.7.3 biome coverage table (`[-4..4] x [-4..4]`, 81 chunks / seed)

Pure single-biome chunk counts below were verified both directly from `WorldChunkManager` and by
counting exact `biomes=<sha256>` matches across the 40 generated `origin-halo` traces (20 Overworld
+ 20 Nether):

| Biome | `biomeLookupTable` cells | Pure chunks (20 gen) | Gen seeds w/ pure | Columns (20 gen) | Pure chunks (21 incl. `m111`) | Pure-chunk `biomes` SHA-256 | Example pure chunk |
| --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| `Rainforest` | 13 / 4096 (0.317%) | 36 | 1 | 14,013 | 36 | `25f331341b4163bb9e8d0b8000881c736ad56921564f8e5b41f0f02d85a68055` | `origin-halo-rainforest (-4,-3)` |
| `Swampland` | 138 / 4096 (3.369%) | 29 | 5 | 28,947 | 29 | `25188e580e58cd4538950633cb5783f53f3ead0b2d98f338007eefb5f6d856b0` | `gen-3 (-4,-2)` |
| `Seasonal Forest` | 57 / 4096 (1.392%) | 84 | 6 | 41,549 | 84 | `31dc803cc63e443e538f13a5ec3c87925876bcad968fec8f4794574a59192e4b` | `gen-1 (-4,-3)` |
| `Forest` | 839 / 4096 (20.483%) | 306 | 13 | 142,482 | 306 | `493442689b46f6cd7518677dda706ab30af70404b063789caf7fedba264736ef` | `gen-1 (-3,-4)` |
| `Savanna` | 518 / 4096 (12.646%) | 102 | 3 | 39,156 | 137 | `ceab3906b3fe701a4e1ebad14e2e4483a8fd80e86327ea95f3c162baeefc1ca4` | `m111 (-4,-3)` |
| `Shrubland` | 397 / 4096 (9.692%) | 24 | 5 | 39,453 | 24 | `dae3f1c00de4d8083bc49897a27d3151da8b66485aee5f3070fe43f3ecaa88f` | `gen-2 (-4,-4)` |
| `Taiga` | 473 / 4096 (11.548%) | 29 | 3 | 23,207 | 29 | `3bd8c284a38f803eef7af29f0c0067a6b259d0f3894bb3252850d530a588034a` | `gen-2 (1,3)` |
| `Desert` | 54 / 4096 (1.318%) | 58 | 4 | 24,759 | 68 | `d37e66a0807a8166061bc022fe213be9513c9538184c41a10ad3d264c4fc2c5b` | `m111 (3,-2)` |
| `Plains` | 32 / 4096 (0.781%) | 20 | 5 | 22,166 | 20 | `77c17681786111383c3abe218b59ed54f7d7672410a89ae29fbcf3456a898fe5` | `gen-1 (-4,2)` |
| `Tundra` | 1575 / 4096 (38.452%) | 129 | 3 | 38,988 | 129 | `12ecc80939de15184739c92ab44642e00d4d767d7b13c3877e0b405fcc16b8d5` | `gen-2 (0,-3)` |
| `Hell` (dim `-1`) | n/a (`WorldChunkManagerHell`) | 1,620 | 20 | 414,720 | 1,701 | `71cbd1fea243664778d8c8d8a774dd911b044e7f14c00e5e01c483ee51f9f27e` | `gen-1 dim=-1 (-4,-4)` |
| `Ice Desert` | **0 / 4096 (0.000%)** | 0 | 0 | 0 | 0 | `cf298b14af18634586056d07c84f2bff0ad0ad634cd25c4f6c97ad1df8a27583` | **Mathematically unreachable** |
| `Sky` | **0 / 4096 (0.000%)** | 0 | 0 | 0 | 0 | `b82d1b01f18194c1192834be8c250aca1ba1cabcd66709c3ab26f804eac5d0db` | **Unreachable in vanilla b1.7.3** |

### Rainforest audit & reachability proof

- **Why Rainforest had zero pure chunks previously:** `BiomeGenBase.getBiome(float t, float h)`
  returns `rainforest` only when `t >= 0.97F` and `h * t >= 0.9F`. On the `64 x 64` lookup table
  (`t = ti / 63.0F`, `h = hi / 63.0F`), that selects only **13 of 4,096 cells (0.317%)**: `ti = 62`
  with `hi in 58..63` and `ti = 63` with `hi in 57..63`. While `WorldChunkManager` skews temperature
  toward `1.0` via `1 - (1 - t_raw)^2`, humidity is linear (`humNoise * 0.15 + 0.5`), so reaching
  `h >= 57/63 = 0.9048` requires `humNoise >= +2.70`. Across the original 6 seeds, Rainforest
  appeared only in 118 boundary columns of `gen-1` (0 pure chunks), and even naive sequential draws
  `gen-1..gen-20` had 1,161 Rainforest columns across 5 seeds with **0 pure 16x16 chunks**.
- **Pure Rainforest coverage now proven:** Scanning the deterministic `MASTER_SEED` stream beyond
  draw 20 found pure Rainforest chunks in 46 of 480 seeds (`9.6%`). The first such draw is **draw
  `#37` (`-4246229291745501430`, `origin-halo-rainforest`)**, which contains **36 pure 16x16
  Rainforest chunks** in `[-4..4] x [-4..4]` (14,013 columns across the 20 generated seeds), each
  matching `biomes=25f331341b4163bb9e8d0b8000881c736ad56921564f8e5b41f0f02d85a68055` verbatim in
  `origin-halo-rainforest-dim0.trace`.
- **Unreachable biomes audit:**
  - `Ice Desert` is **mathematically unreachable**: `BiomeGenBase.iceDesert` is instantiated and has
    `topBlock = fillerBlock = sand` set in `generateBiomeLookup()`, but `BiomeGenBase.getBiome(float,
    float)` never returns `iceDesert` for any `(t, h)` pair (`0 / 4096` lookup table cells).
  - `Sky` (`BiomeGenBase.field_28054_m`) is **unreachable in vanilla Beta 1.7.3**: only
    `WorldProviderSky` (dimension `1`) installs `WorldChunkManagerHell(field_28054_m, 0.5D, 0.0D)`,
    and `MinecraftServer.initWorld` only creates dimensions `0` and `-1`.
  - Every one of the **11 reachable vanilla Beta 1.7.3 biomes** (10 Overworld + `Hell`) appears in
    at least **20 pure single-biome chunks** across the 20 generated `origin-halo` seeds.

## Frozen evidence suites and digests (<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> traces)

### Base `origin-halo` evidence (`evidence/seeds.txt`, `evidence/digests.sha256` — unchanged)

| Name | Seed | Dim | Frozen `terrain-trace 1` SHA-256 |
| --- | ---: | ---: | --- |
| `m111` | `17320110707` | `0` | `1da102e16f15d5ddf112ffcd5be1b2e96c1c7efcacb9ab72474091c4373ba3d3` |
| `m111` | `17320110707` | `-1` | `11621ed3b195618554a5fa7e33ca26bb9ac049f2bb7773a03b484d0ca46b5619` |
| `gen-1` | `8787651006512074765` | `0` | `49eb0485492d364b5ceabed7cb9720e2f0aaeffa542c84eb21aefd536f80921c` |
| `gen-1` | `8787651006512074765` | `-1` | `59e4840360a118f26ffd595c5643ea0bd32eef6e9adc063df7abaaf8acc313f0` |
| `gen-2` | `3995075902523684978` | `0` | `ed8c68fec9c06f7ac24558892f9fa86a7d34f0facbb242563523854657131fa9` |
| `gen-2` | `3995075902523684978` | `-1` | `da2917554d27196e5e257a7a796f321440c635e85c6a9ed0424833d5a6a13115` |
| `gen-3` | `-3924399599557599251` | `0` | `4934eb45b109c7a4ab622a21225d969c7f66801ec791abf7b5ab03aa96c6f68d` |
| `gen-3` | `-3924399599557599251` | `-1` | `53becc46ad9d649a3021f93cc04c8d3ef9e7292c1fc304da5ef76b9523235834` |
| `gen-4` | `-5013979970455139033` | `0` | `f0f62bb089b6e21e788cb8d155a91f6b453c605066c671dc3b608d9e23b3d426` |
| `gen-4` | `-5013979970455139033` | `-1` | `f5a4f201b2f60a15368984dde3987777736e19f8dc3b5c14486ae880624d330b` |
| `gen-5` | `-4747530612147631737` | `0` | `9e30b43f314cc30267bc9d034bd6cbf2d90b2c284edde9b4f7483aa109c4106b` |
| `gen-5` | `-4747530612147631737` | `-1` | `39ef35d09bd42025897dfba20c96a36b52b7ba0961bd3c0435543d44b694a5f2` |

### Additive `origin-halo` evidence (`evidence/origin-halo-seeds.txt`, `evidence/origin-halo-digests.sha256`)

| Name | Seed | Dim | Frozen `terrain-trace 1` SHA-256 |
| --- | ---: | ---: | --- |
| `origin-halo-gen-6` | `-7785411039766337384` | `0` | `f5b0ef4fa9f9feaae7b6cef39564b28308727e2d5e067ee0e13d96af5e19503f` |
| `origin-halo-gen-6` | `-7785411039766337384` | `-1` | `25be2291014e2c9ba6f4785f8b032b5cce17e3e46d3c0cb85455e069fdd0167e` |
| `origin-halo-gen-7` | `-6178871000239370707` | `0` | `ea936b69231f8ecffcf699322b2113808125a7fcb81f8592ceff22405259cfb9` |
| `origin-halo-gen-7` | `-6178871000239370707` | `-1` | `0bb316778cbb83b01c2f405c1c8609851f010fcbe48da272f54383468d3847ab` |
| `origin-halo-gen-8` | `-2495845776208735736` | `0` | `0260463338e2a721f4ecba3f7465f735e3553ae97bfbc6a669726892df0ea3b5` |
| `origin-halo-gen-8` | `-2495845776208735736` | `-1` | `49dc3b808bf6aef78d9d9b477bde7d191d538fd11d5fa270654b2aba7d05015c` |
| `origin-halo-gen-9` | `-2270817268211732211` | `0` | `424a4a5d37164977b3a917252401bfc5462885f0b334c94703736e77640ebe43` |
| `origin-halo-gen-9` | `-2270817268211732211` | `-1` | `3a0544d5349dfabefcfeba6e9c6903e886d01b5f008fdd3f133dd0b958e8e69d` |
| `origin-halo-gen-10` | `8566926487453650769` | `0` | `15b0066d183d923fee1b6047072db123690feb21e27a6a56cfaf8d8e9cf7eaf0` |
| `origin-halo-gen-10` | `8566926487453650769` | `-1` | `b7b94f50f5a7f89d88a2b7cccbcf7f4576c801848c3e6c1bb0a2cb7d2405ec4a` |
| `origin-halo-gen-11` | `5766716420697977726` | `0` | `95bdc4d60cf177bc85fedced99115157f29a8aa4023163a00242ead492ee8318` |
| `origin-halo-gen-11` | `5766716420697977726` | `-1` | `503cebab105e870813fe12b9a112155a2569b6298527b2cb2ceec1849d982941` |
| `origin-halo-gen-12` | `275076590430382943` | `0` | `53e4a8550cd4cf4113aa15bc6e4bdf7a562783f1b86ab11b3d63a9a4580d4458` |
| `origin-halo-gen-12` | `275076590430382943` | `-1` | `d431d7d5c008b4e73df4256e5605c025ff8a95e444694e0b8c3237fc48bfaf8e` |
| `origin-halo-gen-13` | `8913126086531269276` | `0` | `dd27926d628d4a4dafc3173d604ce96bcaae0df65183043ef4eab6b6c2737887` |
| `origin-halo-gen-13` | `8913126086531269276` | `-1` | `e75f57b8a57bfeb18bf2c7956c056060fd7c346305dcd632a2b563b583b039c3` |
| `origin-halo-gen-14` | `-6712885583999897630` | `0` | `7fce6a46e2b310ebe4bfdb05e8ec5ff4d655555a7c6c8c6ea42a8ba631ff8c82` |
| `origin-halo-gen-14` | `-6712885583999897630` | `-1` | `7293bac6ac22764809a332b212da495fee47119a2e594eb94f6d6d7fa7d8685a` |
| `origin-halo-gen-15` | `-4734526104465757674` | `0` | `e23ca8f8f9b22d8dfd421b00af3ca1e3c186c683e7d03de5affc1643a10aab92` |
| `origin-halo-gen-15` | `-4734526104465757674` | `-1` | `7714469b7d1761573b419c9854f58a03dcfd32bebf88b47d20699935213ec8da` |
| `origin-halo-gen-16` | `-2638536691077511617` | `0` | `6512ed6e557597f3ff4639c993839793fe406017a20da722a662c09144a782fc` |
| `origin-halo-gen-16` | `-2638536691077511617` | `-1` | `96215bd1a698401ed2acafc871027c12b79201e97f1e9463424f1878b01fc579` |
| `origin-halo-gen-17` | `4043825183504113733` | `0` | `f8c022f924a121652b4ae429ee78ff3c534b936ef065fa1817f3163dceb432e1` |
| `origin-halo-gen-17` | `4043825183504113733` | `-1` | `1e0bf67963f44f869e96ab9965e1140900d96dcef0969dbca4d94e66529b15ba` |
| `origin-halo-gen-18` | `643624197790184391` | `0` | `8f7859302d9e082cf645f7e635436a4b7cd84be6b2b041552762c2413313c673` |
| `origin-halo-gen-18` | `643624197790184391` | `-1` | `0a0bf94331757267565c794f04ba4b064735c367e194113cec518d63023b816a` |
| `origin-halo-gen-19` | `-6799070725232197759` | `0` | `d82c0f911e3d854fb7a53e7a5ba70126e3f9c18487301b042dc75f401e51c9dc` |
| `origin-halo-gen-19` | `-6799070725232197759` | `-1` | `eac443dc67d3d42059f555ecc0d427f31c3562d153ad72a3485709689c847e52` |
| `origin-halo-rainforest` | `-4246229291745501430` | `0` | `534f1ae93e8c9a4d9c455b62d25c83c38ce766fbe7509108f68a02ec78409c77` |
| `origin-halo-rainforest` | `-4246229291745501430` | `-1` | `860fc17c9d0eb02661e7549a954e951f95103b98b637b8161370b74d5249e393` |

### Real-start evidence (`evidence/real-start-seeds.txt`, `evidence/real-start-digests.sha256`)

| Name | Seed | Dim | Spawn | Walk | Preload chunk square | Total chunks | Frozen `terrain-trace 1` SHA-256 |
| --- | ---: | ---: | --- | ---: | --- | ---: | --- |
| `real-start-m111` | `17320110707` | `0` | `(6, 64, -58)` | 4 | `[-12..12] x [-16..8]` | 625 | `1cb06f248bf31f6f8ad274d73d341df0d5cec80e1ae3e785fdc0371ff171bf22` |
| `nether-real-start-m111` | `17320110707` | `-1` | `(-9, 64, -85)` | 7 | `[-13..11] x [-18..6]` | 625 | `445b81401fd8acbbbe85c48016607d3fbaff8b117a5fb321d7d6ee0083f009d9` |
| `real-start-gen-1` | `8787651006512074765` | `0` | `(0, 64, 0)` | 1 | `[-13..11] x [-13..11]` | 625 | `883da5f76a467471c0a8e6bf00e428f39541b91eda6b7e68bd892089333a9bf5` |
| `nether-real-start-gen-1` | `8787651006512074765` | `-1` | `(6, 64, -58)` | 4 | `[-12..12] x [-16..8]` | 625 | `ba68cfde0fd8441ecad5d3b0eedebb9fddcb9091b4bd00dbbc079c722e67cb32` |
| `real-start-gen-2` | `3995075902523684978` | `0` | `(-41, 64, -18)` | 10 | `[-15..9] x [-14..10]` | 625 | `90761665a18a790a0a540c2a48a73cc089b84faca79490e55d36635b5a534822` |
| `nether-real-start-gen-2` | `3995075902523684978` | `-1` | `(-39, 64, -6)` | 3 | `[-15..9] x [-13..11]` | 625 | `6c652c3792f8d6ac95ae35f47d8c026651043e27a1ef6ea16d1306a85e7e9ee9` |
| `real-start-gen-3` | `-3924399599557599251` | `0` | `(-288, 64, 96)` | 116 | `[-31..-7] x [-7..17]` | 707 | `4bec518b90cd4ee2ba6d4718604021dc05352bf0d5f9fe50452d85210132b206` |
| `nether-real-start-gen-3` | `-3924399599557599251` | `-1` | `(-18, 64, -37)` | 8 | `[-14..10] x [-15..9]` | 625 | `f30f32838cb09b608b28d0e9dbb79b25951ca706219b45fab207a7d6ce9089a5` |
| `real-start-gen-4` | `-5013979970455139033` | `0` | `(-9, 64, -85)` | 7 | `[-13..11] x [-18..6]` | 625 | `bcfa29114b4c87e2154f20cc94a76c05a4c950433dca726b8eca9b1eff97da75` |
| `nether-real-start-gen-4` | `-5013979970455139033` | `-1` | `(-20, 64, 13)` | 2 | `[-14..10] x [-12..12]` | 625 | `5501cd148f12208f98a5d99db70ce1c76fc00ce2c39246c016f338bca136e4d7` |
| `real-start-gen-5` | `-4747530612147631737` | `0` | `(76, 64, -64)` | 15 | `[-8..16] x [-17..7]` | 625 | `6754a34acaf0172b138298c36ecf9227fe4141b4462135b21aea913efcb0684c` |
| `nether-real-start-gen-5` | `-4747530612147631737` | `-1` | `(-39, 64, -6)` | 3 | `[-15..9] x [-13..11]` | 625 | `3dafd6da84e58bd3d6a12c46e0cbeacd3d46182acec2371d84b392bd1e23f6c9` |

### Targeted coverage cases (`evidence/targeted-cases.txt`, `evidence/targeted-digests.sha256`)

| Name | Seed | Dim | Target / Load region | Target branches closed | Frozen `terrain-trace 1` SHA-256 |
| --- | ---: | ---: | --- | --- | --- |
| `high-alpine-trees` | `653418597723452417` | `0` | `[7..15] x [-14..-6]` / `[5..17] x [-16..-4]` | `WorldGenForest`, `WorldGenTaiga1`, `WorldGenTaiga2` `y + h + 1 >= 128` | `8a7696a7005525afb7682b95afbf93f25e5012b5640e2fcd13448521601b42e0` |
| `high-forest-ceiling` | `-1623774494` | `0` | `[-2..6] x [-7..1]` / `[-4..8] x [-9..3]` | `WorldGenForest` `y + h + 1 > 128` early return | `be7459c04d4c470afa94e9c3816cdb967a8746a249ecf2de77c482d00096cc55` |
| `desert-overhang-deadbush` | `643624197790184391` | `0` | `[-26..-18] x [-26..-18]` / `[-28..-16] x [-28..-16]` | `WorldGenDeadBush` L17 leaves in downward scan | `a938bcf50b908cbab502168c453f44f2e49ad5f7fa2f6254f3385962f11cbba9` |
| `bigtree-zero-branch` | `-6170804135334894657` | `0` | `[-6..2] x [20..28]` / `[-8..4] x [18..30]` | `WorldGenBigTree` L266-267 zero-delta branch early return | `9ca5e1a68f12018aba4ebe082e786f683908a566443ab84c1918da725268182a` |
| `taiga1-ceiling-dirt` | `2468596843302926430` | `0` | `[0..8] x [4..12]` / `[-2..10] x [2..14]` | `WorldGenTaiga1` L28/L34 `y + h + 1 == 128` & L44 dirt surface | `01e4dd41b9983267f49897aed795615698e738a45e43cfc40c0ebc69cc8bbdcd` |
| `taiga2-dirt-surface` | `-1049647633899374232` | `0` | `[16..24] x [-20..-12]` / `[14..26] x [-22..-10]` | `WorldGenTaiga2` L43 dirt surface under spruce | `7c4d02a8d8dfb587d5f7399605da932ba1969d694aceaab7f6bca1a54e3d84bd` |
| `taiga2-ceiling` | `-5461046918496221342` | `0` | `[-22..-14] x [-14..-6]` / `[-24..-12] x [-16..-4]` | `WorldGenTaiga2` L27/L33 `y + h + 1 == 128` ceiling reject | `a727771419598dd51a4f0e565704df6c46109aeb45ff5fe5dc0de4418eda4466` |

#### Deterministic seed search for rare worldgen branches

All 5 additive targeted cases were selected deterministically from the `MASTER_SEED`
(`0x574F524C444C494EL`) `java.util.Random` stream by pre-screening `WorldChunkManager` biome
layouts and running headless `9 x 9` (load `13 x 13`) regions through the mapped server generator
with per-branch bytecode probes:

- `desert-overhang-deadbush` (`MASTER_SEED` draw `#18`, centered `(-22, -22)`): Desert chunks
  bordering tree-bearing chunks where overhanging leaves from an adjacent biome enter
  `WorldGenDeadBush.generate` (`var11 == Block.leaves.blockID`, 5 hits including `(-342, 84, -338)`).
- `bigtree-zero-branch` (`MASTER_SEED` draw `#30`, centered `(-2, 24)`): Rainforest/Forest region
  where a `WorldGenBigTree` branch rounds onto its trunk attachment point (`func_427_a`
  `var3[var5] == 0`, hit at `(29, 70, 319)`).
- `taiga1-ceiling-dirt` (`MASTER_SEED` draw `#336`, centered `(4, 8)`): High-elevation Taiga where
  `WorldGenTaiga1.generate` hits both the exact `y + height + 1 == 128` ceiling boundary (`L28/L34`,
  hit at `(64, 116, 177)`) and exposed dirt under a spruce (`L44`, 3 hits including `(126, 75, 93)`).
- `taiga2-dirt-surface` (`MASTER_SEED` draw `#84`, centered `(20, -16)`): Taiga slope with exposed
  dirt under a `WorldGenTaiga2` spruce (`L43`, hit at `(267, 87, -278)`).
- `taiga2-ceiling` (`MASTER_SEED` draw `#128`, centered `(-18, -10)`): High-elevation Taiga peak
  where `WorldGenTaiga2.generate` hits the exact `y + height + 1 == 128` ceiling boundary
  (`L27/L33`, 2 hits including `(-291, 121, -146)`).
- `WorldGenBigTree` L308 (`var4 >= 6` truncation in `func_422_e`): also probed across 464 scanned
  Rainforest/Forest overhang regions; `WorldGenLakes` carving can leave floating `tallGrass`
  (`lightOpacity == 0`) above grass (`var4 == 2` observed on draw `#112` at `(-141, 65, 297)`), but
  no natural `var4 >= 6` column occurred in the scan, so L308 remains honestly counted in the
  reachable denominator.

## Cross-check with `m111` and `m121`

During `verify` (and `check-m111`), `TerrainCrossCheck` verifies the zero-tick oracle output on
seed `17320110707` (Overworld) directly against `evidence/b1.7.3/vanilla/protocol/smokes/m111-fixed-seed-terrain/smoke.properties`
and `evidence/b1.7.3/vanilla/protocol/smokes/m121-fixed-seed-region/smoke.properties`:

- **`m111` chunk `(0, 0)` — EXACT MATCH:**
  - `nonair=16342`, `solid=13992`
  - `terrain=ffa29af83b49293c2b2a5a1791c55270bb11848d5b4f7532b77b5d45e506f946`
  - `surface=bb5fa0b1c2f242c7952ec1e58d269d66705fa308fcdcc3b25a30c8b309ea74db`
- **`m121` `3x3` region `[-1..1] x [-1..1]` — EXACT MATCH:**
  - `solid=128529`
  - `surface=efb4d6bcff8e9a7fa1911a3cbd8fae3303984e2cea888bfdd3c7290d9a6dd63e`
  - `solidSeams=f3d4d525d4ca4b9e3a3f7e291f3a667c8e3c9d47eaaa10f9b10d63406d17792c`

## JaCoCo 0.8.12 worldgen coverage (mapped twin)

Reproducible command (requires `org.jacoco.agent-0.8.12-runtime.jar` and
`org.jacoco.cli-0.8.12-nodeps.jar` under gitignored `local/jacoco/`):

```text
java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage
```

This runs the mapped twin across all 55 evidence executions (42 `origin-halo` + 6 `real-start` + 7
targeted, max 2 concurrent `-Xmx1g` JVMs, or 1 when `WORLDLINE_EXTERNAL_JOBS=1`), merges all `.exec`
files via `jacococli merge`, stages all 42 rewritten/unloaded worldgen `.class` files, and generates
XML, HTML, `worldgen-coverage.tsv`, and `worldgen-missed-lines.txt` under
`.worldline/terrain/coverage/`.

### Measured per-class line and branch coverage — Standalone vs Union (all 42 Beta 1.7.3 worldgen classes)

Provably dead branches (`Dead B`) are mechanically verified directly from official
`minecraft-b1.7.3-server.jar` bytecode in `tools/harness/subsystems/unreachable.tsv` (0 conflicts
against standalone terrain, server-simulation lockstep, and union JaCoCo coverage). Reachable
denominators equal `Raw B total - Dead B`.

- **Standalone Terrain (<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> traces / `55` runs):** <!-- worldline:value cov.b173.worldgen.reach_branches -->1,400 / 1,427<!-- /worldline:value --> (**<!-- worldline:value cov.b173.worldgen.reach_branches.pct -->98.1%<!-- /worldline:value -->** reachable; raw
  <!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.branches.comma -->1,400 / 1,470<!-- /worldline:value --> = <!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.branches.pct -->95.2%<!-- /worldline:value --> vanilla-41, <!-- worldline:value cov.b173.worldgen.all42_raw_branches -->1,400 / 1,614<!-- /worldline:value --> = <!-- worldline:value cov.b173.worldgen.all42_raw_branches.pct -->86.7%<!-- /worldline:value --> all-<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value -->; <!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.lines.comma -->1,995 / 2,046<!-- /worldline:value --> = <!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.lines.pct -->97.5%<!-- /worldline:value -->
  vanilla-41 lines).
- **Union (`Frozen Terrain ∪ Frozen Server-Simulation Lockstep`, <!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> terrain + <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->66<!-- /worldline:value --> lockstep
  traces, including frozen `bigtree-ceiling`):** <!-- worldline:value cov.b173.worldgen.union_reach_branches -->1,407 / 1,427<!-- /worldline:value --> (**<!-- worldline:value cov.b173.worldgen.union_reach_branches.pct -->98.6%<!-- /worldline:value -->** reachable; raw
  <!-- worldline:value cov.b173.worldgen.union_vanilla41_branches -->1,407 / 1,470<!-- /worldline:value --> = <!-- worldline:value cov.b173.worldgen.union_vanilla41_branches.pct -->95.7%<!-- /worldline:value --> vanilla-41, <!-- worldline:value cov.b173.worldgen.union_all42_branches -->1,407 / 1,614<!-- /worldline:value --> = <!-- worldline:value cov.b173.worldgen.union_all42_branches.pct -->87.2%<!-- /worldline:value --> all-<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value -->; <!-- worldline:value cov.b173.worldgen.union_vanilla41_lines -->2,005 / 2,046<!-- /worldline:value --> = <!-- worldline:value cov.b173.worldgen.union_vanilla41_lines.pct -->98.0%<!-- /worldline:value -->
  vanilla-41 lines). Official-JAR <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->66<!-- /worldline:value -->-script `evidence/b1.7.3/vanilla/server-simulation/coverage.tsv` matches
  mapped lockstep across all <!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> worldgen classes (<!-- worldline:value cov.b173.worldgen.lockstep_branches -->1,395 / 1,614<!-- /worldline:value --> branches in lockstep alone), and
  probe arrays merge 1:1 across all 41 loaded classes (`0` length mismatches).

| Class | Lines (T -> U) | Raw B (Terrain) | Raw B (Union) | Dead B | Reach B (Terrain) | Reach B (Union) | Rem (U) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `ChunkProviderGenerate` | 383 -> 384 / 389 | 200 / 202 (99.0%) | 200 / 202 (99.0%) | 1 | 200 / 201 (99.5%) | 200 / 201 (99.5%) | 1 |
| `ChunkProviderHell` | 215 -> 216 / 226 | 99 / 106 (93.4%) | 99 / 106 (93.4%) | 7 | 99 / 99 (100.0%) | 99 / 99 (100.0%) | 0 |
| `ChunkProviderSky` | 0 / 329 | 0 / 144 (0.0%) | 0 / 144 (0.0%) | 144 | n/a | n/a | 0 |
| `WorldGenerator` | 2 / 2 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `WorldGenBigTree` | 203 -> 205 / 217 | 83 / 92 (90.2%) | 84 / 92 (91.3%) | 8 | 83 / 84 (98.8%) | 84 / 84 (100.0%) | 0 |
| `WorldGenCactus` | 11 / 11 | 8 / 8 (100.0%) | 8 / 8 (100.0%) | 0 | 8 / 8 (100.0%) | 8 / 8 (100.0%) | 0 |
| `WorldGenClay` | 37 / 37 | 14 / 14 (100.0%) | 14 / 14 (100.0%) | 0 | 14 / 14 (100.0%) | 14 / 14 (100.0%) | 0 |
| `WorldGenDeadBush` | 15 / 15 | 11 / 12 (91.7%) | 11 / 12 (91.7%) | 0 | 11 / 12 (91.7%) | 11 / 12 (91.7%) | 1 |
| `WorldGenDungeons` | 61 / 61 | 113 / 116 (97.4%) | 113 / 116 (97.4%) | 3 | 113 / 113 (100.0%) | 113 / 113 (100.0%) | 0 |
| `WorldGenFire` | 8 / 8 | 6 / 6 (100.0%) | 6 / 6 (100.0%) | 0 | 6 / 6 (100.0%) | 6 / 6 (100.0%) | 0 |
| `WorldGenFlowers` | 10 / 10 | 6 / 6 (100.0%) | 6 / 6 (100.0%) | 0 | 6 / 6 (100.0%) | 6 / 6 (100.0%) | 0 |
| `WorldGenForest` | 38 / 38 | 52 / 56 (92.9%) | 52 / 56 (92.9%) | 2 | 52 / 54 (96.3%) | 52 / 54 (96.3%) | 2 |
| `WorldGenGlowStone1` | 31 / 31 | 26 / 26 (100.0%) | 26 / 26 (100.0%) | 0 | 26 / 26 (100.0%) | 26 / 26 (100.0%) | 0 |
| `WorldGenGlowStone2` | 31 / 31 | 26 / 26 (100.0%) | 26 / 26 (100.0%) | 0 | 26 / 26 (100.0%) | 26 / 26 (100.0%) | 0 |
| `WorldGenHellLava` | 35 / 35 | 30 / 30 (100.0%) | 30 / 30 (100.0%) | 0 | 30 / 30 (100.0%) | 30 / 30 (100.0%) | 0 |
| `WorldGenLakes` | 52 / 52 | 122 / 122 (100.0%) | 122 / 122 (100.0%) | 0 | 122 / 122 (100.0%) | 122 / 122 (100.0%) | 0 |
| `WorldGenLiquids` | 33 / 33 | 28 / 28 (100.0%) | 28 / 28 (100.0%) | 0 | 28 / 28 (100.0%) | 28 / 28 (100.0%) | 0 |
| `WorldGenMinable` | 35 / 35 | 16 / 16 (100.0%) | 16 / 16 (100.0%) | 0 | 16 / 16 (100.0%) | 16 / 16 (100.0%) | 0 |
| `WorldGenPumpkin` | 8 / 8 | 7 / 8 (87.5%) | 7 / 8 (87.5%) | 1 | 7 / 7 (100.0%) | 7 / 7 (100.0%) | 0 |
| `WorldGenReed` | 11 / 11 | 16 / 16 (100.0%) | 16 / 16 (100.0%) | 0 | 16 / 16 (100.0%) | 16 / 16 (100.0%) | 0 |
| `WorldGenTaiga1` | 43 / 43 | 56 / 60 (93.3%) | 56 / 60 (93.3%) | 2 | 56 / 58 (96.6%) | 56 / 58 (96.6%) | 2 |
| `WorldGenTaiga2` | 50 / 50 | 54 / 58 (93.1%) | 54 / 58 (93.1%) | 2 | 54 / 56 (96.4%) | 54 / 56 (96.4%) | 2 |
| `WorldGenTallGrass` | 16 / 16 | 11 / 12 (91.7%) | 11 / 12 (91.7%) | 0 | 11 / 12 (91.7%) | 11 / 12 (91.7%) | 1 |
| `WorldGenTrees` | 38 / 38 | 52 / 56 (92.9%) | 52 / 56 (92.9%) | 2 | 52 / 54 (96.3%) | 52 / 54 (96.3%) | 2 |
| `MapGenBase` | 12 / 13 | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 |
| `MapGenCaves` | 114 / 114 | 107 / 110 (97.3%) | 107 / 110 (97.3%) | 3 | 107 / 107 (100.0%) | 107 / 107 (100.0%) | 0 |
| `MapGenCavesHell` | 106 / 106 | 95 / 100 (95.0%) | 95 / 100 (95.0%) | 5 | 95 / 95 (100.0%) | 95 / 95 (100.0%) | 0 |
| `NoiseGenerator` | 1 / 1 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `NoiseGenerator2` | 63 / 65 | 18 / 18 (100.0%) | 18 / 18 (100.0%) | 0 | 18 / 18 (100.0%) | 18 / 18 (100.0%) | 0 |
| `NoiseGeneratorOctaves` | 22 / 22 | 10 / 10 (100.0%) | 10 / 10 (100.0%) | 0 | 10 / 10 (100.0%) | 10 / 10 (100.0%) | 0 |
| `NoiseGeneratorOctaves2` | 20 / 20 | 9 / 10 (90.0%) | 9 / 10 (90.0%) | 0 | 9 / 10 (90.0%) | 9 / 10 (90.0%) | 1 |
| `NoiseGeneratorPerlin` | 140 / 143 | 57 / 58 (98.3%) | 57 / 58 (98.3%) | 1 | 57 / 57 (100.0%) | 57 / 57 (100.0%) | 0 |
| `WorldChunkManager` | 55 -> 56 / 58 | 24 / 28 (85.7%) | 24 / 28 (85.7%) | 4 | 24 / 24 (100.0%) | 24 / 24 (100.0%) | 0 |
| `WorldChunkManagerHell` | 14 -> 16 / 22 | 4 / 12 (33.3%) | 4 / 12 (33.3%) | 2 | 4 / 10 (40.0%) | 4 / 10 (40.0%) | 6 |
| `BiomeGenBase` | 57 -> 60 / 60 | 28 / 36 (77.8%) | 34 / 36 (94.4%) | 0 | 28 / 36 (77.8%) | 34 / 36 (94.4%) | 2 |
| `BiomeGenDesert` | 1 / 1 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `BiomeGenForest` | 4 / 4 | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 | 4 / 4 (100.0%) | 4 / 4 (100.0%) | 0 |
| `BiomeGenHell` | 7 / 7 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `BiomeGenRainforest` | 2 / 2 | 2 / 2 (100.0%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) | 2 / 2 (100.0%) | 0 |
| `BiomeGenSky` | 6 / 6 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `BiomeGenSwamp` | 1 / 1 | 0 / 0 (n/a) | 0 / 0 (n/a) | 0 | n/a | n/a | 0 |
| `BiomeGenTaiga` | 4 / 4 | 2 / 2 (100.0%) | 2 / 2 (100.0%) | 0 | 2 / 2 (100.0%) | 2 / 2 (100.0%) | 0 |
| **TOTAL (vanilla 41)** | **1,995 -> <!-- worldline:value cov.b173.worldgen.union_vanilla41_lines_pct -->2,005 / 2,046 (98.0%)<!-- /worldline:value -->** | **<!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.branches.ratio_pct -->1,400 / 1,470 (95.2%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_vanilla41_branches_pct -->1,407 / 1,470 (95.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.dead_b_vanilla41 -->43<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,427 (98.1%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_reach_branches_pct -->1,407 / 1,427 (98.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_rem_reach_branches -->20<!-- /worldline:value -->** |
| **TOTAL (all <!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value -->)** | **1,995 -> 2,005 / 2,375 (84.4%)** | **<!-- worldline:value cov.b173.worldgen.all42_raw_branches_pct -->1,400 / 1,614 (86.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_all42_branches_pct -->1,407 / 1,614 (87.2%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.dead_b -->187<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,427 (98.1%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_reach_branches_pct -->1,407 / 1,427 (98.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.worldgen.union_rem_reach_branches -->20<!-- /worldline:value -->** |

### Exhaustive reachability audit of all 214 raw missed branches (standalone & union)

Every single one of the `214` raw missed branches across all 42 Beta 1.7.3 worldgen classes in the
standalone terrain suite (`1,400 / 1,614`) is classified below:

1. **`187` mechanically proved dead in `tools/harness/subsystems/unreachable.tsv` (bytecode-verified across all 4 official JARs):**
   - `166` prior proofs (`ChunkProviderSky` 144, `ChunkProviderHell` 7, `MapGenCaves` 2,
     `MapGenCavesHell` 2, `WorldChunkManager` 2, `WorldGenBigTree` 2, `WorldGenDungeons` 2,
     `ChunkProviderGenerate` 1, `WorldGenTrees`/`WorldGenForest`/`WorldGenTaiga1`/`WorldGenTaiga2`
     1 each).
   - `+16` prior pure-bytecode and call-graph proofs: `NoiseGeneratorPerlin#generateNoise` L50
     (`ab#a@70`), `WorldGenBigTree` (6 branches: L24, L29, L138, L150 x 2, L334),
     `WorldGenPumpkin#generate` L11 (`op#a@108`), `MapGenCaves` L104 (`lt#a@819`),
     `MapGenCavesHell` L104/L128 (`jo#a@819,@1072,@1083`), and `WorldChunkManager` /
     `WorldChunkManagerHell` `const-size-buffer` (4 branches).
   - `+5` newly proved height/floor bounds (`UnreachableWorldLoopProofs` / `UnreachableWorldBounds`):
     `WorldGenDungeons` L40 (`var11 < 0`, `sl#a@376`, implied by the preceding floor check at
     L19–L21) and the 4 tree height ceiling re-checks (`var4 < 128 - var6 - 1` at `WorldGenTrees`
     L42, `WorldGenForest` L42, `WorldGenTaiga1` L44, and `WorldGenTaiga2` L43).
     - **`NoiseGeneratorOctaves2` L26 (`mq#a@27`) is honestly excluded from `unreachable.tsv`:**
       `WorldChunkManager` shares its `temperature`, `humidity`, and `field_4257_c` arrays between
       `1 x 1` lookups (`getBiomeGenAt`) and `16 x 16` chunk generation (`provideChunk`), so a
       reloaded save that queries `getBiomeGenAt` before generating a new chunk genuinely passes an
       undersized non-null array (`length == 1 < 256`).
   - This brings standalone `MapGenCaves`, `MapGenCavesHell`, `NoiseGeneratorPerlin`,
     `WorldChunkManager`, `WorldGenPumpkin`, `WorldGenDungeons`, and `ChunkProviderHell` to
     **100.0% reachable** and standalone worldgen to **`1,400 / 1,427` (`98.1%`)**.

2. **`14` tick-only / gameplay-only / Nether-unused branches (of the original 16, after 2 `WorldChunkManagerHell` buffer checks proved dead) — `6` closed in the union, `8` remaining:**
   - **Closed in `Terrain ∪ Server-Simulation Lockstep` (`+6` branches, `+8` lines -> `1,406 / 1,427` = `98.5%` reachable under current `unreachable.tsv`, before `bigtree-ceiling`):**
     - `BiomeGenBase` L98 (`getSpawnableList`, `0/6 -> 5/6`, **+5 branches**): `SpawnerAnimals`
       exercises all 3 `EnumCreatureType` values (`monster`, `creature`, `waterCreature`).
     - `BiomeGenBase` L106 (`canSpawnLightningBolt`, `0/2 -> 1/2`, **+1 branch**):
       `mp-thunder-lightning.script` exercises `!enableSnow -> return enableRain`.
     - Newly covered lines (`+8`): `BiomeGenBase` L98/L102/L106 (`60/60`), `WorldChunkManager` L24
       (`func_4066_a`), `WorldChunkManagerHell` L17/L21 (`func_4066_a`, `getBiomeGenAt`),
       `ChunkProviderGenerate` L610 (`canSave`), and `ChunkProviderHell` L366 (`canSave`).
   - **Remaining `8` unhit in the frozen union:**
     - `BiomeGenBase` (`2`): L98 `var1 == null` fallback (never passed by sole caller
       `SpawnerAnimals.java:69`, which iterates `EnumCreatureType.values()`) and L106
       `enableSnow == true` (sole caller `World.java:2093` guards
       `var4.getEnableSnow() ? false : var4.canSpawnLightningBolt()`, so `canSpawnLightningBolt`
       is never invoked on snowy biomes `Taiga`/`Tundra` in vanilla server code).
     - `WorldChunkManagerHell` (`6`): L30 `getTemperatures` (`3` live branches, never called in
       Nether), L39 `loadBlockGeneratorData` `var1 != null` (`2` live branches, only
       `TerrainDriver` calls it with `var1 == null`), and L43 `temperature.length < w * h` (`1`
       branch, only `16 x 16` calls occur; `ChunkProviderHell` never calls `getWorldChunkManager()`).

3. **`1` player/sapling ceiling-truncation branch — `WorldGenBigTree#func_422_e` L308 (`var4 >= 6`) — CLOSED & FROZEN in `server-simulation` (`bigtree-ceiling`):**
   - In 0-tick natural worldgen, hitting `var4 >= 6` requires a `lightOpacity == 0` non-air
     non-leaves block floating `6..15` blocks above grass below `heightMap`. Additional targeted
     searches on the Far Lands `+X` wall and corner (`423` seeds, `180,753` `WorldGenLakes`
     `var17 > 4.55` rim-screened chunks, `2,534` regions, `40,544` populated chunks, `33,155`
     `BigTree` calls), Far Lands unfiltered Rainforest/Forest (`94` seeds, `18,720` populated
     chunks, `18,377` calls), Far Lands `y = 127` roof-gap and top-lake scans (`24,980`
     `provideChunk`s, `372,712` RNG chunks, `20,544` populated chunks, `16,357` calls), and
     normal-terrain `[-60..60]` Rainforest lake-rim overhangs (`800+` seeds, `2,207,508` RNG
     chunks, `18,432` populated chunks, `8,320` calls) found two real `var4 = 2` near-hits (Far
     Lands `y = 127` grass overhang above `Chunk.func_339_g`'s `y = 126` scan start at seed
     `-8954729159051614594`, `(12550860, 125, -2319)` and floating `tallGrass` `id = 31` in normal
     terrain at seed `-3570031623615798167`, `(-884, 70, -74)`), and `0` natural hits of
     `var4 >= 6` (on top of the prior `80,218,335` RNG-screened chunks + `131,792` Far Lands
     `provideChunk`s + `66,095` populated chunks).
   - In server simulation, planting an oak sapling on dirt under a ceiling at 6-block clearance
     deterministically hits L308 (`var4 = 6 >= 6`, `this.field_756_e = var4; return true`).
   - Frozen as `evidence/b1.7.3/vanilla/server-simulation/bigtree-ceiling.{script,sha256}` (49 oak saplings
     at `y = 101` on dirt at `y = 100` under stone ceilings at `y = 107`, bonemeal `351:15` on tick
     2, 10 ticks; bound in `evidence/manifest.properties` and `evidence/b1.7.3/vanilla/server-simulation/PIN`):
     - **4 / 4 sequential twin match** (2 mapped + 2 official, `WORLDLINE_LOCKSTEP_PROCESSES=1`):
       `08c033059b6834a4ac660f937e2e250a3d12119a06d4b5f4049be784cf587682`.
     - **Official-JAR JaCoCo 0.8.12 proof:** `fn#e()Z` (`WorldGenBigTree#func_422_e`) = **`99 / 99`
       instructions, `8 / 8` branches (100.0%)**, closing `WorldGenBigTree` to **`84 / 84` (100.0%
       reachable, `205 / 217` lines)** and lifting the frozen union to **<!-- worldline:value cov.b173.worldgen.union_reach_branches_pct -->1,407 / 1,427 (98.6%)<!-- /worldline:value -->**
       (<!-- worldline:value cov.b173.worldgen.union_vanilla41_lines_pct -->2,005 / 2,046 (98.0%)<!-- /worldline:value --> vanilla-41 lines).

4. **`6` branches behind the `±32M` vanilla lighting deadlock — Native Fidelity Fact (NOT in `unreachable.tsv`):**
   - `WorldGenTrees` L9 (`var4 < 1`), `WorldGenForest` L9 (`var4 < 1`), `WorldGenTaiga1` L12
     (`var4 < 1`), `WorldGenTaiga2` L12 (`var4 < 1`), `WorldGenTallGrass` L19 (`var4 <= 0`), and
     `WorldGenDeadBush` L17 (`var4 <= 0`).
   - Inside `[-32,000,000 .. +32,000,000)`, `y = 0` is unconditionally solid bedrock (`id = 7`), so
     `getHeightValue >= 1` and downward scans short-circuit before `y <= 0`. Past `±32,000,000`,
     `World.getBlockId` returns `0` (`heightMap == 0`), which would enter these branches, **but
     vanilla Beta 1.7.3 deadlocks infinitely in `World.func_6156_d()` /
     `MetadataChunkBlock.func_4107_a()`** as a period-1 fixed-point loop:
     - Measured at `cx = 2,000,000`: lighting queue size stays constant at **`q = 871`** across
       `26,469` consecutive `func_6156_d()` calls.
     - Measured at `cx = 2,000,008`: lighting queue size stays constant at **`q = 309`** across
       `30,000` consecutive `func_6156_d()` calls (`15,000,000` queue pops).
   - Recorded as a native Beta 1.7.3 fidelity fact rather than dead code (left out of
     `unreachable.tsv`, since crafted saves or non-worldgen callers can still enter `y <= 0`;
     `World.canExistingBlockSeeTheSky`'s four `±32M` guards are tracked separately under
     `nonterm-branch` in [unreachable code](unreachable-code.md)).

5. **`5` multi-loop / world-state invariants — Honest Gaps (NOT in `unreachable.tsv`):**
   - **4 tree-generator trunk-cell invariants:** `trunk != 0 && trunk != leaves` on trunk cells
     already verified by Loop 1 (`WorldGenTrees` L64, `WorldGenForest` L64, `WorldGenTaiga1` L69,
     `WorldGenTaiga2` L81).
   - **`ChunkProviderGenerate` L596 (`1`):** `var22 > 0` in snow placement (`getTopSolidOrLiquidBlock`
     returns `>= 1` above `y = 0` bedrock inside `[-32M..32M)`).
   - **Search budget tried (`0` hits):** `80,218,335` RNG-screened chunks + `131,792` `provideChunk`
     evaluations (including Far Lands bands) + `66,095` full-populated chunks across `>2,000` seeds
     (`1,611s` total single-JVM search).

6. **`1` shared-buffer resize branch (`NoiseGeneratorOctaves2` L26):** honestly left reachable (see
   item 1 above). Together with items 2, 4, and 5 (`8 + 6 + 5 + 1 = 20`), all <!-- worldline:value cov.b173.worldgen.union_rem_reach_branches -->20<!-- /worldline:value --> remaining
   reachable branches in the frozen union (<!-- worldline:value cov.b173.worldgen.union_reach_branches -->1,407 / 1,427<!-- /worldline:value -->) and all `27` in standalone terrain
   (<!-- worldline:value cov.b173.worldgen.reach_branches -->1,400 / 1,427<!-- /worldline:value -->) are accounted for.

## Fidelity to a real server

This oracle now covers **both** worldgen perspectives explicitly:

- **Declared load-sequence cases (`origin-halo`, `targeted`):** Pre-write `level.dat` with spawn
  `(0, 64, 0)` and load a fixed halo (`13 x 13` around the origin for `origin-halo`), isolating pure
  terrain/population/lighting across 20 generated seeds + `m111` (all 11 reachable biomes in pure
  single-biome chunks) plus 7 targeted rare-feature regions. Reimplementations compare against
  these by replaying the declared load sequence.
- **Real server start cases (`real-start-*`, `nether-real-start-*`):** Run a fresh world with no
  pre-written `level.dat` through the exact `MinecraftServer.initWorld` construction sequence
  (`WorldServer` Overworld + `WorldServerMulti` Nether, both executing `World.generateSpawnPoint`
  with deterministic `World.rand`) and the exact 196-block (`dx, dz = -196..+188` step `16`,
  `25 x 25` chunk) preload loop for Overworld and then Nether, recording every loaded chunk in both
  dimensions.

---

## Minecraft 1.2.5 Worldgen Oracle (`--game 1.2.5`)

Passing `--game 1.2.5` switches `TerrainOracle` onto the **Minecraft 1.2.5** dedicated server
(`artifacts/minecraft-1.2.5-server.properties`, SHA-256
`19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1`) and RetroMCP-recompiled
1.2.5 mapped server classes (`local/workspaces/1.2.5/minecraft_server/bin`), while keeping every
Beta 1.7.3 trace and digest unchanged (default `--game b1.7.3`).

### Commands (`--game 1.2.5`)

```text
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify --game 1.2.5            # all 67 traces x 4 procs
java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze --game 1.2.5            # refreeze all 1.2.5 suites
java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze targeted --game 1.2.5   # refreeze one suite
java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage --game 1.2.5          # JaCoCo 0.8.12 (153 classes)
java -Xmx1g tools/harness/terrain/TerrainOracle.java run SEED DIM --game 1.2.5      # single origin-halo trace
java -Xmx1g tools/harness/terrain/TerrainOracle.java real-start SEED --game 1.2.5   # single real-start trace
```

### Trace format (`terrain-trace 2` — Anvil 256-block height + `GenLayer` biomes)

```text
terrain-trace 2
game 1.2.5
world_type <DEFAULT|FLAT|default_1_1>
seed <signed-64-bit-decimal>
dimension <0|-1|1>
region <minCx> <maxCx> <minCz> <maxCz> load <loadMinCx> <loadMaxCx> <loadMinCz> <loadMaxCz>
aux_seeds rand=1 dist=2 math=3 entity=4 container=5
jdk 21
jar_sha256 19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1
<cx> <cz> sections=<16-bit-hex-mask> blocks=<sha256> [add=<sha256>] meta=<sha256> skylight=<sha256> blocklight=<sha256> height=<sha256> biomes=<sha256> populated=<0|1>
...
end <chunk_count>
```

The real-start header puts `mode real-start` after `game` and replaces `region` with `spawn` and
`preload`, as in version 1:

```text
terrain-trace 2
game 1.2.5
mode real-start
world_type <DEFAULT|FLAT|default_1_1>
seed <signed-64-bit-decimal>
dimension <0|-1|1>
spawn <sx> <sy> <sz>
preload 196 region <minCx> <maxCx> <minCz> <maxCz> walk <walkCount>
aux_seeds rand=1 dist=2 math=3 entity=4 container=5
jdk 21
jar_sha256 19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1
<cx> <cz> sections=... populated=<0|1>
...
end <chunk_count>
```

| Field | Exact 1.2.5 Anvil byte layout hashed |
| --- | --- |
| `sections` | 4-digit hex bitmask of non-null `ExtendedBlockStorage` sections (`Y = 0..15`) |
| `blocks` | 65,536 bytes: 16 sections x 4,096 bytes (`getBlockLSBArray()`, zero-filled for null sections) |
| `add` | Optional 32,768 bytes (`getBlockMSBArray()` across 16 sections); the field is left out when every section's MSB array is null (no `add=none` is written) |
| `meta` | 32,768 bytes: 16 sections x 2,048 bytes (`getMetadataArray().data`, zero-filled for null sections) |
| `skylight` | 32,768 bytes: 16 sections x 2,048 bytes (`getSkylightArray().data`, zero-filled for null sections) |
| `blocklight` | 32,768 bytes: 16 sections x 2,048 bytes (`getBlocklightArray().data`, zero-filled for null sections) |
| `height` | 1,024 bytes: 256 big-endian 32-bit ints from `Chunk.heightMap` (`int[256]`) |
| `biomes` | 256 bytes from `Chunk.getBiomeArray()` (index `(lz << 4) \| lx`), cross-checked per chunk against `WorldChunkManager.loadBlockGeneratorData` |
| `populated` | `1` if `Chunk.isTerrainPopulated` is true, `0` otherwise |

### Additional 1.2.5 determinism patches and observations

- **`ChunkCoordIntPair` `Comparable` (`TerrainRewriter`):** `ChunkCoordIntPair` (`abl`) has
  `hashCode() == x ^ z`, which triggers Java 8+ `HashMap` bucket treeification and
  `System.identityHashCode` fallback. `TerrainRewriter` attaches synthetic `Comparable<Self>`
  comparing `(chunkXPos, chunkZPos)` identically to `ServerLockstep`.
- **`PlayerUsageSnooper` no-op (`TerrainRewriter`):** `PlayerUsageSnooper.func_52012_a()`
  (`abn#a()V`) is no-opped so no outbound HTTP thread starts.
- **`ThreadedFileIOBase` drain:** `AnvilChunkLoader` queues writes onto `"File IO Thread"`; both
  1.2.5 twins call `waitForFinish()` before closing.
- **1.2.5 `MinecraftServer.initWorld` preload:** Unlike Beta 1.7.3 (which preloads both Overworld
  and Nether), Minecraft 1.2.5 constructs all 3 worlds (`0`, `-1`, `1`) but runs the 196-block
  `25 x 25` spawn preload loop **only** for Overworld (`dim 0`). `WorldServerMulti` Nether and The
  End set `(0, averageGroundLevel, 0)` without loading chunks.
- **RetroMCP 1.2.5 FP NaN-flip audit:** `Mc125Smoke audit` records 91 FP NaN-bias comparison
  inversions across 40 server classes (including `WorldGenBigTree#leafNodeNeedsBase`,
  `StructureComponent#randomlyFillWithBlocks`, and `MapGenRavine#generateRavine`). Across all 67
  1.2.5 traces (268 JVM checks: 2 mapped + 2 official per trace), **0 divergences** occur because
  no worldgen operand produces `NaN`.

### Frozen 1.2.5 evidence (`evidence/1.2.5/vanilla/worldgen/`, <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> traces, 23/23 biomes)

Schema-2 PIN: `evidence/1.2.5/vanilla/worldgen/PIN`
(`evidence.sha256=`<!-- worldline:value pin.125.vanilla.worldgen.evidence_sha256 -->814f413e5194ff57f0742786c8badcc711d9ad2f8aefabe84fdfa6fc632afb53<!-- /worldline:value -->, bound in
`evidence/manifest.properties`).

#### Origin-halo suite (`seeds.txt` / `digests.sha256` — 10 seeds x 3 dims = <!-- worldline:value worldgen.125.seeds -->30<!-- /worldline:value --> traces)

| Name | Seed | Dim 0 (`Overworld`) SHA-256 | Dim -1 (`Nether`) SHA-256 | Dim 1 (`The End`) SHA-256 |
| --- | ---: | --- | --- | --- |
| `m111` | `17320110707` | `9f095379d2b9e1cc22cd32a9ebf03f5e7201c262a49ac35b599febd27a9ddc75` | `77a9f9f82003160b9987ebbd3154192e2d17867ee59e06a3160cbafed35ea285` | `741e7aa0d9ea4b432ed874d165537693b1878312c09450f8fe567cec63e0e849` |
| `gen-3` | `-3924399599557599251` | `2e44bd1dcdcfa30c96960e84a2316c64f7c9c54dbf1b61b564029e305cb47a2f` | `d8f8f9460609b1d49c52ab25e82a3c2d5e96c11f7099239974173326561a4b40` | `0fecbe076c98e45a340c213bbdd7a4238eda1eb7b88e3ce13e6ad8a05c109316` |
| `gen-5` | `-4747530612147631737` | `6cb542b5573ef9edf5bbb1d95870bc6462d89d7a4fa15e80cb454a2fcfe609b7` | `2b2cfdaf6d1b8974842cd3f75ad0db587b1346d5307119f3e517cfda103b8f1b` | `3608bbd4db5b77f2553a535c62dcadfa8694727ae8aafba87cd7ad29dc4fc470` |
| `gen-8` | `-2495845776208735736` | `65863711627ba3624d7d65ae6dc16e699090bc7d0dc4a586f18da4465e08e836` | `ad8a682e920454a933805024af31d66044ffe26aefbbbdec08ecc773c651145c` | `7872e4454ff1eb73c695f64916b4129d14aa2a9520e569b7c48a071873c9e1b2` |
| `gen-10` | `8566926487453650769` | `4d4e5fce2d317968b1a004740a05e9bb75343ecbef6ba35e8512fa4581f37279` | `5514c68e87ac38f0c976eed1b5667749bba17733f8ee74532dd5348838bb7c30` | `0cb5107bd5df015c9e182bd1feeea4ecbc2bd08d0ea09cf3277da44334dfdd62` |
| `gen-14` | `-6712885583999897630` | `d0bfa39df95594c8230297ebd39e2d3bc86b87df70c3a5c324cd34feee4c0986` | `62586fed66cd98a4283f4658540b892c71a68f26ea28a27e3b861af2f3851f34` | `2cd3711005de9e8bfd74b82cc3ac9bb049f65ddfe5de753bab5b3286cb3fcda2` |
| `gen-15` | `-4734526104465757674` | `41d82755305bdb8c1873cd0ebe2cfd36b28217f9d7dc4e9d47be2c1f75705053` | `708aab900856996e3ec623d51af82d6ae418628ad075297394fab7a0b4773f36` | `96f60b7eddb92eacfb3f790b52cb5d8fa25106dfaa8ce9b1b06617d7a5efe07f` |
| `gen-16` | `-2638536691077511617` | `d08332652a147edde8ad9ee115a8cc4b60bddf1e83edb5e8091ecf4b55ca965e` | `42125c708712300e401c85188e62bf02ce40ffa33569124b0bbedb60492bd7ab` | `36a2c711e08c5ffa5fc63c5315a396c09abda6b7607c2885c795e3ee6a40ee51` |
| `gen-20` | `911904334172579114` | `4b64a4a23e046ca9c5997ae9b85e055c1551d9d1f58fada22face99ba8873629` | `b7250f145e6a5dd761408ed13f160116280df79f03658d4c5a3f7c028c13df04` | `d4e6cf933761b3793e4ebcebc286552f1f8f1ee86ac8a5bfa3d103d0b4445fbb` |
| `gen-30` | `-6170804135334894657` | `db0f6beb28b0cf7a3b4f5f342a39436b507e0454ae3065481256b96a597e6eec` | `75fb2bef69fc8f9f0a98f1474152e461d3ba79799ee976842365ce1a9b6d587f` | `962c4d997eb2691c9418c8fc5647eb08436b011a6d5a622fb46db725e1fee339` |

#### Real-start suite (`real-start-seeds.txt` / `real-start-digests.sha256` — <!-- worldline:value worldgen.125.real_start -->3<!-- /worldline:value --> traces)

| Name | Seed | Dim | Frozen `terrain-trace 2` SHA-256 |
| --- | ---: | ---: | --- |
| `real-start-m111` | `17320110707` | `0` | `d0d97404c9ccabb1d05ddd78e8913e7a17cf2c9b9450ef8a38a3d9285f969294` |
| `real-start-gen-1` | `8787651006512074765` | `0` | `884592fe9df5ea980d1d065afb3f0c95a6f5f9e1919471d1c392e7bcb2a60b61` |
| `real-start-gen-5` | `-4747530612147631737` | `0` | `b517154108a3e8705f68616873840ef5e0f52b316f1fe06ba38d0028325be4a8` |

#### Targeted `WorldType` & structure suite (`targeted-cases.txt` / `targeted-digests.sha256` — <!-- worldline:value worldgen.125.targeted -->34<!-- /worldline:value --> traces)

| Name | Seed | `WorldType` | Dim | Target / Load region | Frozen `terrain-trace 2` SHA-256 |
| --- | ---: | --- | ---: | --- | --- |
| `flat-village` | `8787651006512074765` | `FLAT` | `0` | `[-4..4] x [-4..4]` / `[-6..6] x [-6..6]` | `e0d06c8020851af7158c54420ca3d1b7eeaf4cf6fc431fdd832f4694ec3837ae` |
| `mushroom-island` | `17320110707` | `DEFAULT` | `0` | `[220..228] x [108..116]` / `[218..230] x [106..118]` | `6a97607b59150922da06fdc1b52cd9f061cabdbb3754099eaecb9ecfd3824cf7` |
| `stronghold-0` | `17320110707` | `DEFAULT` | `0` | `[-42..-34] x [-14..-6]` / `[-44..-32] x [-16..-4]` | `5f6c633f473dadc82b4d8d6cdec8130a86ce68432f21f9216490ff2a060c37ef` |
| `stronghold-1` | `17320110707` | `DEFAULT` | `0` | `[41..49] x [-26..-18]` / `[39..51] x [-28..-16]` | `0e098b8e57c86ba55b12c76e0e108ed61c6bc50125e930f7a07a2709d8144fe9` |
| `village-plains` | `-3924399599557599251` | `DEFAULT` | `0` | `[-18..-10] x [-26..-18]` / `[-20..-8] x [-28..-16]` | `a700e3c1aae9fab2898701a870c597c4ddc57c4efb3295fe85d8d74b566c3dfe` |
| `village-desert` | `-5013979970455139033` | `DEFAULT` | `0` | `[0..8] x [-30..-22]` / `[-2..10] x [-32..-20]` | `c8934ff5ea71d111412143a05f01167397fc0bf50374144e21c390ee87937ec8` |
| `nether-fortress-0` | `17320110707` | `DEFAULT` | `-1` | `[-15..-7] x [-15..-7]` / `[-17..-5] x [-17..-5]` | `70c769354df2ad9b15428f1e0c236d47bd808d7ddd3c9d1c6ff47ab30cb82384` |
| `nether-fortress-1` | `17320110707` | `DEFAULT` | `-1` | `[0..8] x [6..14]` / `[-2..10] x [4..16]` | `8d3d70d7141cc91758cac4f19e356a25841b2738ea6bf4381df3e5ac92551501` |
| `flat-blacksmith` | `17320110707` | `FLAT` | `0` | `[-114..-106] x [-64..-56]` / `[-116..-104] x [-66..-54]` | `e431bd98bf4a11f72a415f020b8808705ae71358bfed653e6d492839a1d36168` |
| `desert-well` | `17320110707` | `DEFAULT` | `0` | `[-99..-91] x [-87..-79]` / `[-101..-89] x [-89..-77]` | `2f24a9725207fd739e2eed93c53324315ceb1594bc401cf37e1c700efe7e2af8` |
| `sh3-chest-corridor-1` | `-2638536691077511617` | `DEFAULT` | `0` | `[-36..-30] x [-23..-17]` / `[-38..-28] x [-25..-15]` | `6654bed1cefd26d19d87b9618d310ce3435c671ed6aeee5efca1efbb8e0537c2` |
| `sh-1-taiga` | `-3924399599557599251` | `DEFAULT` | `0` | `[10..18] x [65..73]` / `[8..20] x [63..75]` | `54cde0ffabdd42bcb518aeef3134580c342e452a6c1293256a79051c62075838` |
| `vg4-pathgen-0` | `-7046029237344430490` | `DEFAULT` | `0` | `[-13..-7] x [33..39]` / `[-15..-5] x [31..41]` | `54520685e7a191e0c5be9eb1497f01cbe8fc55008bab47b6c6aa50c1f01b5fb7` |
| `sh-2-jungle` | `-4747530612147631737` | `DEFAULT` | `0` | `[21..29] x [70..78]` / `[19..31] x [68..80]` | `74117820543299b1c270f72139f3590477d2e5e325d169bfafa565a688581542` |
| `vg4-church-3` | `4858118202512715293` | `DEFAULT` | `0` | `[-17..-11] x [-26..-20]` / `[-19..-9] x [-28..-18]` | `06d35148a801d3971468b0bc9e151969ca9854208bb5d18949f24ff5ecbd6929` |
| `vg4-church-2` | `4996024029878417962` | `DEFAULT` | `0` | `[29..35] x [9..15]` / `[27..37] x [7..17]` | `f47dbaa8869917974d2acccc9010764b50d4c346e1c0fcc1c64cf479681d78a9` |
| `default-1-1-origin` | `17320110707` | `default_1_1` | `0` | `[-4..4] x [-4..4]` / `[-6..6] x [-6..6]` | `c94e4b60202d8e969eaa1012d8b20ac94d5396d7620211dbf1d7bbf98676337a` |
| `end-hi-1` | `911904334172579114` | `DEFAULT` | `1` | `[12..16] x [0..4]` / `[10..18] x [-2..6]` | `ada2d18d46d652435a8b5adceadb8ced1184fc7fe15c309c76836903cb3ef925` |
| `sh4-17-stairs-0` | `-1049647633899374232` | `DEFAULT` | `0` | `[34..40] x [45..51]` / `[32..42] x [43..53]` | `45234d256f54b5287dff8fc4f17face7d134d5c658f893782f0874004f135a6f` |
| `sh4-37-stairs-1` | `-727533470758475833` | `DEFAULT` | `0` | `[29..35] x [-58..-52]` / `[27..37] x [-60..-50]` | `af52538e1214804b3ae80aa53a804911d95c73d932a823ec3be9cfd76647adbd` |
| `far-genlayer-ne` | `-3924399599557599251` | `DEFAULT` | `0` | `[496..504] x [-504..-496]` / `[494..506] x [-506..-494]` | `4fed2b3b6a7015c040f1cffb56d7fcfbec50073b990d6e720142dd47552c030e` |
| `jungle-hills-1` | `17320110707` | `DEFAULT` | `0` | `[-60..-52] x [-52..-44]` / `[-62..-50] x [-54..-42]` | `58bd43bd1ffcdf08a9f620029113585331a045fefbc57c6ac2a634883676656d` |
| `vg-edge-3` | `17320110707` | `DEFAULT` | `0` | `[-2..6] x [-66..-58]` / `[-4..8] x [-68..-56]` | `4aacf3ecd0c3f5f6da40e67aa0937034461e28a00256ef77aeffbad854136698` |
| `ravine-high-2-1` | `-4747530612147631737` | `DEFAULT` | `0` | `[44..52] x [-17..-9]` / `[42..54] x [-19..-7]` | `e914c65830ec5d19838c6de97a3dc7f35f96f2ab1cac080c49824e1a9c09d778` |
| `gl-far-nw` | `17320110707` | `DEFAULT` | `0` | `[-2004..-1996] x [-2004..-1996]` / `[-2006..-1994] x [-2006..-1994]` | `635a62166e82e7703e339b86d09184522f8b0dddff3077419fb919d1db991048` |
| `gl-far-se` | `17320110707` | `DEFAULT` | `0` | `[1996..2004] x [1996..2004]` / `[1994..2006] x [1994..2006]` | `c3ae990ae33aa1e2db50ebb7e6de1daf459618524b28664d31f703ab7332b313` |
| `gl-far-zn` | `17320110707` | `DEFAULT` | `0` | `[-4..4] x [-2004..-1996]` / `[-6..6] x [-2006..-1994]` | `426bba23d371a9ea9bff1372207c44add60645c32aabd6ab56807bf43abd354c` |
| `end-lo-1` | `-6170804135334894657` | `DEFAULT` | `1` | `[4..8] x [8..12]` / `[2..10] x [6..14]` | `799010cbbe096b255e12f59ef49cc0b701f29815631c853fbce71d290549964d` |
| `gl-far-zp` | `17320110707` | `DEFAULT` | `0` | `[-4..4] x [1996..2004]` / `[-6..6] x [1994..2006]` | `f98123c3c7d934cf3b501e49dd860bf1d21d707712450665addc305674f6a576` |
| `sh3-8-stairs-0` | `911904334172579114` | `DEFAULT` | `0` | `[-66..-60] x [-27..-21]` / `[-68..-58] x [-29..-19]` | `9c36ce8c7a29ec7d7213efd5f6a7a4b92272ca5142c6bac346dbd547e8ba2b9e` |
| `swamp-hill-2` | `-1049647633899374232` | `DEFAULT` | `0` | `[-58..-50] x [46..52]` / `[-60..-48] x [44..54]` | `f7dd479d6ab21159de23c67f555ee11c36b0a427a0de7f6dd6b3b72b19b30bee` |
| `sh4-stairs-straight-0` | `-1669516076611456188` | `DEFAULT` | `0` | `[26..32] x [-23..-17]` / `[24..34] x [-25..-15]` | `b9e8aa2771ef68c61e3ebf8b17c278db863078dc675c278c1258ae47a37ad06f` |
| `desert-tree-3` | `-8349611267538200419` | `DEFAULT` | `0` | `[-30..-23] x [9..15]` / `[-32..-21] x [7..17]` | `99c3c2ebf80535bc0564c892e8961f7b89da562943a6cf4dd3bfa08f3ca9e257` |
| `sh5-lad-37-1` | `4927516822436584786` | `DEFAULT` | `0` | `[-42..-36] x [-30..-24]` / `[-44..-34] x [-32..-22]` | `6d88f2458c0e58a7b5156331859e106a15c2a02777ea6aafdcc2d80e9c54da4c` |

### JaCoCo 0.8.12 worldgen coverage (Minecraft 1.2.5 mapped twin, <!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes)

Measured by `java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage --game 1.2.5` across
all <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> mapped-twin runs (152 of <!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes executed; <!-- worldline:value cov.125.worldgen.dead_b -->88<!-- /worldline:value --> provably dead branches in
`tools/harness/subsystems/unreachable.tsv`, `0` conflicts):

| Subsystem | Classes | Lines | Raw Branches | Dead B | Reach Branches | Instructions |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Chunk providers & `WorldType` | 5 | 678 / 733 (92.5%) | 294 / 336 (87.5%) | 20 | 294 / 316 (93.0%) | 4,417 / 4,633 (95.3%) |
| `GenLayer` biome pipeline & `IntCache` | 17 | 534 / 541 (98.7%) | 372 / 380 (97.9%) | 6 | 372 / 374 (99.5%) | 3,666 / 3,681 (99.6%) |
| Biome definitions & decorators | 21 | 503 / 540 (93.1%) | 132 / 178 (74.2%) | 5 | 132 / 173 (76.3%) | 3,242 / 3,484 (93.1%) |
| Noise, caves & ravines (`MapGen*`) | 12 | 576 / 647 (89.0%) | 408 / 454 (89.9%) | 15 | 408 / 439 (92.9%) | 3,995 / 4,274 (93.5%) |
| Structures (Mineshaft / Stronghold / Village / Nether Fortress) | 68 | 2,833 / 2,915 (97.2%) | 1,365 / 1,521 (89.7%) | 16 | 1,365 / 1,505 (90.7%) | 25,145 / 25,537 (98.5%) |
| `WorldGenerator` features | 30 | 1,150 / 1,187 (96.9%) | 1,231 / 1,304 (94.4%) | 26 | 1,231 / 1,278 (96.3%) | 8,519 / 8,664 (98.3%) |
| **TOTAL (all <!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes)** | **<!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value -->** | **<!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.lines.ratio_pct -->6,274 / 6,563 (95.6%)<!-- /worldline:value -->** | **<!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches.ratio_pct -->3,802 / 4,173 (91.1%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.worldgen.dead_b -->88<!-- /worldline:value -->** | **<!-- worldline:value cov.125.worldgen.reach_branches_pct -->3,802 / 4,085 (93.1%)<!-- /worldline:value -->** | **<!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.instructions.ratio_pct -->48,984 / 50,273 (97.4%)<!-- /worldline:value -->** |

- **Dead-class audit:** The sole class at `0%` is `ComponentStrongholdRightTurn` (`dead-class:rta-unreachable`
  in `unreachable.tsv`). In vanilla 1.2.5, `ComponentStrongholdRightTurn extends ComponentStrongholdLeftTurn`
  without overriding static `findValidPlacement(...)`, so `StructureStrongholdPieces` always
  constructs `ComponentStrongholdLeftTurn` instead.
- **Remaining <!-- worldline:value cov.125.worldgen.rem_reach_branches -->283<!-- /worldline:value --> uncovered reachable branches (`4,085 - 3,802`):**
  - Tick-only / locator / harness-fixed paths: `MapGenStructure` (`24`, Eye of Ender / nearest
    structure lookup), `WorldChunkManagerHell` (`15`), `BiomeCache` (`10`), `WorldChunkManager`
    (`10`, non-null reuse arrays & ambient height temperature/rainfall), `BiomeGenBase` (`9`),
    `ChunkProviderFlat` (`4`, `useStructures=false` & mob spawns), `WorldType` (`3`),
    `ComponentStrongholdStairs2#getCenter` (`2`), plus save/spawn hooks in chunk providers; `>= 22`
    of these branches (`BiomeCache` +7, `MapGenStructure` +7, `BiomeGenBase` +6,
    `StructureBoundingBox` +1, `WorldType` +1) are already exercised by
    `evidence/1.2.5/vanilla/server-simulation/coverage.tsv`.
  - Structure orientation/depth guards: `StructureComponent` (`40`, unused `getMetadataWithOffset`
    rotations & biome/clip edges), `ComponentVillage*` `canVillageGoDeeper` / `averageGroundLevel < 0`
    (`~25`), `ComponentNetherBridge*` `isAboveGround` (`~19`), `ComponentStronghold*`
    `canStrongholdGoDeeper` / `isLiquidInStructureBoundingBox` (`~20`), and weight loops (`8`).
  - Feature / terrain invariants: multi-loop tree & giant-mushroom placement checks (`~35`),
    bedrock-floored `y <= 0` short-circuits (`WorldGenTallGrass`, `WorldGenDeadBush`, `WorldGenShrub`),
    and post-placement guards (`WorldGenSpikes`,
    `WorldGenDungeons` / tile-entity null checks, `GenLayerAddIsland` `nextInt(1)`,
    `GenLayerShore` river overwrite).
