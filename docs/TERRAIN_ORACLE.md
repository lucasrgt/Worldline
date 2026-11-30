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
