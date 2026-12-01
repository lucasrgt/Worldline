---
title: Worldgen Oracle (Evidence Domain Worldgen)
description: Deterministic Minecraft Beta 1.7.3 Overworld and Nether worldgen oracle covering declared origin-halo grids, full MinecraftServer.initWorld real starts, 20-seed biome completeness, and JaCoCo 0.8.12 coverage.
status: active
since: 2.0
---

# Worldgen Oracle (Evidence Domain Worldgen)

The worldgen oracle runs the official Minecraft Beta 1.7.3 dedicated-server chunk generators and
populators headlessly with no network, no wall clock, no worker threads, and every no-arg
`java.util.Random` seeded deterministically, across both the **Overworld** (`dimension 0`) and the
**Nether** (`dimension -1`). It freezes per-chunk digests of every generated plane as evidence for
Lazuli.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release). Every JVM runs with
`-Xmx1g`, with `DISPLAY` and `WAYLAND_DISPLAY` unset, and at most **2 game JVM processes** active
concurrently (mapped pair first, then official pair):

```text
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify            # all 56 traces x 4 procs + m111/m121 check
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
| `tools/harness/terrain/evidence/` | Committed frozen seed plans and trace SHA-256 digests: untouched base `seeds.txt` / `digests.sha256`, additive `origin-halo-seeds.txt` / `origin-halo-digests.sha256`, `real-start-seeds.txt` / `real-start-digests.sha256`, and `targeted-cases.txt` / `targeted-digests.sha256` |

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

## Frozen evidence suites and digests (56 traces)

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

| Name | Seed | Dim | Target / Load region | Frozen `terrain-trace 1` SHA-256 |
| --- | ---: | ---: | --- | --- |
| `high-alpine-trees` | `653418597723452417` | `0` | `[7..15] x [-14..-6]` / `[5..17] x [-16..-4]` | `8a7696a7005525afb7682b95afbf93f25e5012b5640e2fcd13448521601b42e0` |
| `high-forest-ceiling` | `-1623774494` | `0` | `[-2..6] x [-7..1]` / `[-4..8] x [-9..3]` | `be7459c04d4c470afa94e9c3816cdb967a8746a249ecf2de77c482d00096cc55` |

## Cross-check with `m111` and `m121`

During `verify` (and `check-m111`), `TerrainCrossCheck` verifies the zero-tick oracle output on
seed `17320110707` (Overworld) directly against `smokes/m111-fixed-seed-terrain/smoke.properties`
and `smokes/m121-fixed-seed-region/smoke.properties`:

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

This runs the mapped twin across all 50 evidence executions (42 `origin-halo` + 6 `real-start` + 2
targeted, max 2 concurrent `-Xmx1g` JVMs), merges all `.exec` files via `jacococli merge`, stages
all 42 rewritten/unloaded worldgen `.class` files, and generates XML, HTML, `worldgen-coverage.tsv`,
and `worldgen-missed-lines.txt` under `.worldline/terrain/coverage/`.

### Measured per-class line and branch coverage (all 42 Beta 1.7.3 worldgen classes)

| Class | Lines | Line % | Branches | Branch % |
| --- | ---: | ---: | ---: | ---: |
| `ChunkProviderGenerate` | 383 / 389 | 98.5% | 200 / 202 | 99.0% |
| `ChunkProviderHell` | 215 / 226 | 95.1% | 99 / 106 | 93.4% |
| `ChunkProviderSky` | 0 / 329 | 0.0% | 0 / 144 | 0.0% |
| `WorldGenerator` | 2 / 2 | 100.0% | 0 / 0 | n/a |
| `WorldGenBigTree` | 202 / 217 | 93.1% | 82 / 92 | 89.1% |
| `WorldGenCactus` | 11 / 11 | 100.0% | 8 / 8 | 100.0% |
| `WorldGenClay` | 37 / 37 | 100.0% | 14 / 14 | 100.0% |
| `WorldGenDeadBush` | 15 / 15 | 100.0% | 10 / 12 | 83.3% |
| `WorldGenDungeons` | 61 / 61 | 100.0% | 113 / 116 | 97.4% |
| `WorldGenFire` | 8 / 8 | 100.0% | 6 / 6 | 100.0% |
| `WorldGenFlowers` | 10 / 10 | 100.0% | 6 / 6 | 100.0% |
| `WorldGenForest` | 38 / 38 | 100.0% | 52 / 56 | 92.9% |
| `WorldGenGlowStone1` | 31 / 31 | 100.0% | 26 / 26 | 100.0% |
| `WorldGenGlowStone2` | 31 / 31 | 100.0% | 26 / 26 | 100.0% |
| `WorldGenHellLava` | 35 / 35 | 100.0% | 30 / 30 | 100.0% |
| `WorldGenLakes` | 52 / 52 | 100.0% | 122 / 122 | 100.0% |
| `WorldGenLiquids` | 33 / 33 | 100.0% | 28 / 28 | 100.0% |
| `WorldGenMinable` | 35 / 35 | 100.0% | 16 / 16 | 100.0% |
| `WorldGenPumpkin` | 8 / 8 | 100.0% | 7 / 8 | 87.5% |
| `WorldGenReed` | 11 / 11 | 100.0% | 16 / 16 | 100.0% |
| `WorldGenTaiga1` | 42 / 43 | 97.7% | 54 / 60 | 90.0% |
| `WorldGenTaiga2` | 49 / 50 | 98.0% | 52 / 58 | 89.7% |
| `WorldGenTallGrass` | 16 / 16 | 100.0% | 11 / 12 | 91.7% |
| `WorldGenTrees` | 38 / 38 | 100.0% | 52 / 56 | 92.9% |
| `MapGenBase` | 12 / 13 | 92.3% | 4 / 4 | 100.0% |
| `MapGenCaves` | 114 / 114 | 100.0% | 107 / 110 | 97.3% |
| `MapGenCavesHell` | 106 / 106 | 100.0% | 95 / 100 | 95.0% |
| `NoiseGenerator` | 1 / 1 | 100.0% | 0 / 0 | n/a |
| `NoiseGenerator2` | 63 / 65 | 96.9% | 18 / 18 | 100.0% |
| `NoiseGeneratorOctaves` | 22 / 22 | 100.0% | 10 / 10 | 100.0% |
| `NoiseGeneratorOctaves2` | 20 / 20 | 100.0% | 9 / 10 | 90.0% |
| `NoiseGeneratorPerlin` | 140 / 143 | 97.9% | 57 / 58 | 98.3% |
| `WorldChunkManager` | 55 / 58 | 94.8% | 24 / 28 | 85.7% |
| `WorldChunkManagerHell` | 14 / 22 | 63.6% | 4 / 12 | 33.3% |
| `BiomeGenBase` | 57 / 60 | 95.0% | 28 / 36 | 77.8% |
| `BiomeGenDesert` | 1 / 1 | 100.0% | 0 / 0 | n/a |
| `BiomeGenForest` | 4 / 4 | 100.0% | 4 / 4 | 100.0% |
| `BiomeGenHell` | 7 / 7 | 100.0% | 0 / 0 | n/a |
| `BiomeGenRainforest` | 2 / 2 | 100.0% | 2 / 2 | 100.0% |
| `BiomeGenSky` | 6 / 6 | 100.0% | 0 / 0 | n/a |
| `BiomeGenSwamp` | 1 / 1 | 100.0% | 0 / 0 | n/a |
| `BiomeGenTaiga` | 4 / 4 | 100.0% | 2 / 2 | 100.0% |
| **TOTAL (vanilla 41, excl. `ChunkProviderSky`)** | **1,992 / 2,046** | **97.4%** | **1,394 / 1,470** | **94.8%** |
| **TOTAL (all 42, incl. `ChunkProviderSky`)** | **1,992 / 2,375** | **83.9%** | **1,394 / 1,614** | **86.4%** |

### Concrete explanation of every remaining uncovered line and branch

- **`ChunkProviderSky` (329 missed lines, 144 missed branches):** Unused Sky dimension (`dim = 1`).
  `MinecraftServer.initWorld` only creates Overworld (`0`) and Nether (`-1`), and no vanilla Beta
  1.7.3 gameplay path enters dimension `1`. (`BiomeGenSky` is 6/6 lines covered only because
  `BiomeGenBase.<clinit>` constructs `field_28054_m`.)
- **`ChunkProviderGenerate` (6 missed lines, 2 missed branches):**
  - Lines `190`, `307`, `606`, `610`, `614`: `IChunkProvider` interface stubs (`loadChunk`,
    `chunkExists`, `saveChunks`, `func_361_a`, `func_364_b`) never invoked by `ChunkProviderServer`
    at 0 ticks.
  - Line `249-250` (`if (var29 < -1.0D) var29 = -1.0D`): **mathematically dead** — line `243` forces
    `var29 >= 0`, so `var29 * 3 - 2 >= -2` and `var29 / 2 >= -1.0` always.
  - Line `596` (`11/12` branches): `var22 > 0` in snow placement is always true because bedrock at
    `y = 0` keeps `getTopSolidOrLiquidBlock >= 1`.
- **`ChunkProviderHell` (11 missed lines, 7 missed branches):**
  - Lines `177`, `299`, `362`, `366`, `370`: unused `IChunkProvider` stubs at 0 ticks.
  - Lines `276-286` (`if ((double)var23 < var19)` with `var19 = 0.0D` and `var23 in 0..16`):
    **mathematically dead**.
  - Lines `344`, `351` (`if (hellRNG.nextInt(1) == 0)`): **mathematically dead** (`nextInt(1)` is
    always `0`).
- **`WorldGenBigTree` (15 missed lines, 10 missed branches):**
  - Lines `24-25` (`height >= field_756_e` when `height = (int)(e * 0.618)`), `29-30` (`var1 < 1`
    when `var1 = (int)(1.382 + pow(..., 2)) >= 1`), `138-139` (`Math.abs(e/2 - var1) >= e/2` when
    `0.3 * e <= var1 <= e - 5`), `150` (out-of-range `-1.0F` in `func_429_b`), `334` (`field_756_e
    != 0` on fresh instance): **mathematically dead** in vanilla worldgen.
  - Lines `224-234` (`field_749_l == 2`, unused 2x2 trunk prototype): **dead** (`field_749_l` is
    hardcoded to `1`).
  - Line `319` (`var1 <= 0.5D` in `func_420_a`): unused in worldgen (`ChunkProviderGenerate` always
    calls `func_420_a(1.0, 1.0, 1.0)`).
  - Lines `308`, `311-312` (`var4 >= 6` truncation in `func_422_e`): **sapling-only in vanilla** —
    during worldgen `World.getHeightValue` places trees at the top light-blocking surface, so only
    `lightOpacity == 0` blocks (flowers/grass/snow from an adjacent chunk at `var4 == 0 < 6`) can
    obstruct the ray; a roof `>= 6` blocks above grass only occurs when a player grows a sapling
    under a ceiling.
  - Line `266-267` (`var3[var5] == 0` in `func_427_a`): reachable only on an ~1-in-1,300 BigTree
    roll (`field_756_e == 8`, `var6 == 3`, `nextFloat() < 0.036`, diagonal angle) where a branch
    endpoint rounds onto its own trunk attachment point.
- **`WorldGenTrees` / `WorldGenForest` / `WorldGenTaiga1` / `WorldGenTaiga2`:**
  - `WorldGenTrees` and `WorldGenForest` both reach **100% line coverage (38/38)**; their 4 missed
    branches are all unreachable/dead in worldgen (`var4 < 1` above bedrock, `var8 < 0` when
    `var4 >= 1`, `var4 >= 128 - var6 - 1` after the loop already rejected `var8 == 128`, and
    `var10 != 0 && var10 != leaves` on trunk cells already verified clear).
  - `WorldGenTaiga1` (`42/43` lines, `54/60` branches) and `WorldGenTaiga2` (`49/50` lines, `52/58`
    branches) cover both `< 128` and `> 128` ceiling checks via `high-alpine-trees`, leaving only
    the single exact-integer elevation boundary `y == 127 - height` (lines `34` / `33`, where the
    check loop touches `y = 128`), the `dirt`-under-spruce check on line `44`/`43` (rare in Taiga),
    and the same 4 dead branches as `WorldGenTrees`.
- **`WorldGenDungeons` (0 missed lines, 3 missed branches):** All 3 remaining branches are
  **mathematically dead**: line `38` (`var11 != var4 + var6 + 1`, outside loop range `var4 + var6`
  down to `var4 - 1`), line `40` (`var11 < 0`, impossible because line `19` rejects non-solid floor
  at `var4 - 1 = -1`), and line `114` (default `""` after exhaustive `nextInt(4)` cases `0..3`).
- **`WorldGenPumpkin` (0 missed lines, 1 missed branch):** Line `11` (`canPlaceBlockAt` false) is
  **mathematically dead** because `isAirBlock` and `below == grass` already satisfy every condition
  in `BlockPumpkin.canPlaceBlockAt`.
- **`WorldGenTallGrass` / `WorldGenDeadBush` (0 missed lines, 1 / 2 missed branches):** The
  `var4 <= 0` short-circuit in the downward scan is **mathematically dead** because `y = 0` is
  bedrock (`!= 0 && != leaves`). In `WorldGenDeadBush`, the second missed branch (`var11 == leaves`)
  requires overhanging tree leaves from an adjacent non-Desert chunk intersecting a random Desert
  dead-bush column at the exact leaf elevation.
- **`MapGenBase` / `MapGenCaves` / `MapGenCavesHell`:**
  - `MapGenBase` line `25` is an empty base method always overridden by `MapGenCaves` /
    `MapGenCavesHell`.
  - `MapGenCaves` (3 missed branches) and `MapGenCavesHell` (5 missed branches) are all
    **mathematically dead**: line `103` (`var42 >= 0 && var42 < 128` after clamping to `[1..120]`),
    line `104` (`waterMoving` / `lavaMoving`, since terrain generation only places `waterStill` /
    `lavaStill`), and `MapGenCavesHell` line `128` (`dirt` / `grass` checks inside Nether terrain).
- **`NoiseGenerator2` / `NoiseGeneratorPerlin` / `NoiseGeneratorOctaves2`:**
  - `NoiseGenerator2` lines `15-16` and `NoiseGeneratorPerlin` lines `12-13`: unused no-arg
    constructors.
  - `NoiseGeneratorPerlin` line `50-51` (`var11 < (double)var15`): **mathematically dead** because
    `generateNoise` is only called by `func_642_a` with `var5 = 0.0D` and `zCoord >= 0.0D`.
  - `NoiseGeneratorOctaves2` line `26` (`3/4` branches): callers always allocate `16 x 16` (`256`)
    before any `1 x 1` call, never passing an undersized non-null array.
- **`WorldChunkManager` / `WorldChunkManagerHell` / `BiomeGenBase`:**
  - `WorldChunkManager` lines `56-57` and `96-97` (`if (var15 > 1.0D)`): **mathematically dead**
    because `1.0 - (1.0 - t_raw)^2 <= 1.0` for all real `t_raw`. Line `24` (`func_4066_a`) is only
    called by `SpawnerAnimals` during world ticks; lines `37`/`69` (`3/4` branches) never receive an
    undersized non-null buffer.
  - `WorldChunkManagerHell` lines `17, 21, 25-26, 30-31, 34-35` and `BiomeGenBase` lines `98, 102,
    106`: tick-only methods (`SpawnerAnimals`, weather/lightning) or unused in Nether worldgen
    (`ChunkProviderHell` never queries `WorldChunkManagerHell`; only trace biome hashing calls
    `loadBlockGeneratorData(null, ...)`).

## Fidelity to a real server

This oracle now covers **both** worldgen perspectives explicitly:

- **Declared load-sequence cases (`origin-halo`, `targeted`):** Pre-write `level.dat` with spawn
  `(0, 64, 0)` and load a fixed halo (`13 x 13` around the origin for `origin-halo`), isolating pure
  terrain/population/lighting across 20 generated seeds + `m111` (all 11 reachable biomes in pure
  single-biome chunks) plus targeted high-altitude tree regions. Reimplementations compare against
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
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify --game 1.2.5            # all 43 traces x 4 procs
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
world_type <DEFAULT|FLAT>
seed <signed-64-bit-decimal>
dimension <0|-1|1>
region <minCx> <maxCx> <minCz> <maxCz> load <loadMinCx> <loadMaxCx> <loadMinCz> <loadMaxCz>
aux_seeds rand=1 dist=2 math=3 entity=4 container=5
jdk 21
jar_sha256 19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1
<cx> <cz> sections=<16-bit-hex-mask> blocks=<sha256> add=<sha256|none> meta=<sha256> skylight=<sha256> blocklight=<sha256> height=<sha256> biomes=<sha256> populated=<0|1>
...
end <chunk_count>
```

| Field | Exact 1.2.5 Anvil byte layout hashed |
| --- | --- |
| `sections` | 4-digit hex bitmask of non-null `ExtendedBlockStorage` sections (`Y = 0..15`) |
| `blocks` | 65,536 bytes: 16 sections x 4,096 bytes (`getBlockLSBArray()`, zero-filled for null sections) |
| `add` | Optional 32,768 bytes (`getBlockMSBArray()` across 16 sections), or `none` when all sections have null MSB |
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
  `StructureComponent#randomlyFillWithBlocks`, and `MapGenRavine#generateRavine`). Across all 43
  1.2.5 traces (172 JVM checks: 2 mapped + 2 official per trace), **0 divergences** occur because
  no worldgen operand produces `NaN`.

### Frozen 1.2.5 evidence (`evidence/1.2.5/vanilla/worldgen/`, 43 traces, 23/23 biomes)

Schema-2 PIN: `evidence/1.2.5/vanilla/worldgen/PIN`
(`evidence.sha256=33ff01532966283c7ae21362c43de1d9192b07ea4b3d26727cad53c261f98e72`, bound in
`evidence/manifest.properties`).

#### Origin-halo suite (`seeds.txt` / `digests.sha256` — 10 seeds x 3 dims = 30 traces)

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

#### Real-start suite (`real-start-seeds.txt` / `real-start-digests.sha256` — 3 traces)

| Name | Seed | Dim | Frozen `terrain-trace 2` SHA-256 |
| --- | ---: | ---: | --- |
| `real-start-m111` | `17320110707` | `0` | `d0d97404c9ccabb1d05ddd78e8913e7a17cf2c9b9450ef8a38a3d9285f969294` |
| `real-start-gen-1` | `8787651006512074765` | `0` | `884592fe9df5ea980d1d065afb3f0c95a6f5f9e1919471d1c392e7bcb2a60b61` |
| `real-start-gen-5` | `-4747530612147631737` | `0` | `b517154108a3e8705f68616873840ef5e0f52b316f1fe06ba38d0028325be4a8` |

#### Targeted `WorldType` & structure suite (`targeted-cases.txt` / `targeted-digests.sha256` — 10 traces)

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

### JaCoCo 0.8.12 worldgen coverage (Minecraft 1.2.5 mapped twin, 153 classes)

Measured by `java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage --game 1.2.5` across
all 43 mapped-twin runs (152 of 153 classes executed):

| Subsystem | Classes | Lines | Branches | Instructions |
| --- | ---: | ---: | ---: | ---: |
| Chunk providers & `WorldType` | 5 | 675 / 733 (92.1%) | 290 / 336 (86.3%) | 4,411 / 4,633 (95.2%) |
| `GenLayer` biome pipeline & `IntCache` | 17 | 533 / 541 (98.5%) | 367 / 380 (96.6%) | 3,638 / 3,681 (98.8%) |
| Biome definitions & decorators | 21 | 503 / 540 (93.1%) | 132 / 178 (74.2%) | 3,242 / 3,484 (93.1%) |
| Noise, caves & ravines | 12 | 576 / 647 (89.0%) | 407 / 454 (89.6%) | 3,984 / 4,274 (93.2%) |
| Structures (Mineshaft / Stronghold / Village / Nether Fortress) | 68 | 2,813 / 2,915 (96.5%) | 1,333 / 1,521 (87.6%) | 25,069 / 25,537 (98.2%) |
| `WorldGenerator` features | 30 | 1,147 / 1,187 (96.6%) | 1,224 / 1,304 (93.9%) | 8,498 / 8,664 (98.1%) |
| **TOTAL (all 153 classes)** | **153** | **6,247 / 6,563 (95.2%)** | **3,753 / 4,173 (89.9%)** | **48,842 / 50,273 (97.2%)** |

- **Dead-class audit:** The sole class at `0%` is `ComponentStrongholdRightTurn`. In vanilla
  Minecraft 1.2.5, `ComponentStrongholdRightTurn extends ComponentStrongholdLeftTurn` without
  overriding static `findValidPlacement(...)`, so `StructureStrongholdPieces` always constructs
  `ComponentStrongholdLeftTurn` instead; `ComponentStrongholdRightTurn` is mathematically
  unreachable in vanilla 1.2.5.
