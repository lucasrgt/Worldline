# Terrain generation oracle (Milestone M4)

The terrain generation oracle runs the official Minecraft Beta 1.7.3 dedicated-server chunk
generators and populators headlessly with no network, no wall clock, no worker threads, and every
no-arg `java.util.Random` seeded deterministically, across both the **Overworld** (`dimension 0`)
and the **Nether** (`dimension -1`). It freezes per-chunk digests of every generated plane as
evidence for Lazuli.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release):

```text
java tools/harness/terrain/TerrainOracle.java verify       # 6 seeds x 2 dims x 4 procs + m111/m121 check
java tools/harness/terrain/TerrainOracle.java freeze       # regenerate and rewrite evidence/digests.sha256
java tools/harness/terrain/TerrainOracle.java generate-5   # run 5 seeds derived from master seed (both dims)
java tools/harness/terrain/TerrainOracle.java run SEED DIM # run one (seed, dim) across 4 processes
java tools/harness/terrain/TerrainOracle.java check-m111   # run seed 17320110707 dim 0 and verify m111/m121
WORLDLINE_TERRAIN_COVERAGE=1 java tools/harness/terrain/TerrainOracle.java verify  # optional JaCoCo report
```

Every `(seed, dimension)` case runs in **4 separate fresh JVM processes**:

- 2 **mapped** processes (`MappedTerrainMain`, compiled against the RetroMCP-recompiled server in
  `local/workspaces/b1.7.3/minecraft_server/bin`, plus non-class resources extracted from the
  official server JAR);
- 2 **official** processes (`OfficialTerrainMain`, compiled directly against the untouched official
  server JAR named by `artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is verified on
  every run).

All 4 processes must exit `0` and emit **byte-identical** `terrain-trace 1` files (`Files.mismatch
== -1`). Two runs per twin prove run-to-run determinism; mapped against official proves the driver
does not depend on decompiler artifacts or field/method mapping errors. Agreed traces are left in
`.worldline/terrain/<name>-dim<dim>.trace` (never committed).

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/terrain/TerrainOracle.java` | JDK 21 single-file entry point; compiles `runner/` + `HexDigest` and launches `TerrainRunner` |
| `tools/harness/terrain/runner/` | CLI orchestrator (`TerrainRunner`), seed generator (`TerrainSeeds`), m111/m121 cross-checker (`TerrainCrossCheck`), optional JaCoCo coverage (`TerrainCoverage`), process helpers (`TerrainProcess`) |
| `tools/harness/terrain/launcher/` | `URLClassLoader` (`TerrainLauncher`, parent = platform) and JDK-internal ASM rewriter (`TerrainRewriter`) |
| `tools/harness/terrain/common/` | Name-independent driver (`TerrainDriver`), config (`TerrainConfig`), interface (`TerrainGame`), `TerrainRandom`, reflection seeder (`TerrainReflect`), m111/m121 metric calculator (`TerrainM111Metrics`) |
| `tools/harness/terrain/mapped/` | RetroMCP mapped-name `TerrainGame` and main class |
| `tools/harness/terrain/official/` | Untouched official-JAR obfuscated `TerrainGame` and main class |
| `tools/harness/terrain/evidence/` | Committed frozen seed plan (`seeds.txt`) and trace SHA-256 digests (`digests.sha256`) |

## Generation, population, and lighting rules

For each `(seed, dimension)`:

1. **World creation without random spawn walks.** Before constructing `WorldServer`, the driver
   writes a minimal vanilla `level.dat` via `SaveOldDir.func_22094_a(WorldInfo)` with `RandomSeed =
   seed` and `Spawn = (0, 64, 0)`. Because `level.dat` is present, `World.<init>` skips
   `generateSpawnPoint()`, which otherwise walks random `(x, z)` coordinates with `World.rand` and
   pre-loads chunks in a walk-dependent order before the target grid begins. `WorldServer` is then
   constructed directly for `dimension` (`0` -> `WorldProviderSurface` / `ChunkProviderGenerate` /
   `WorldChunkManager`; `-1` -> `WorldProviderHell` / `ChunkProviderHell` /
   `WorldChunkManagerHell`) with `difficultySetting = 0`, `setAllowedSpawnTypes(false, false)`, and
   `spawnPeacefulMobs = false`.
2. **Fixed load halo and loop order.** The default target region is `9 x 9` chunks (`[-4..4] x
   [-4..4]`, 81 chunks around the origin) loaded through a `13 x 13` chunk halo (`[-6..6] x
   [-6..6]`, 169 chunks, 2-chunk margin on all four sides). The loop has the same orientation as
   `MinecraftServer.initWorld` (x outer, z inner) but not its extent; see "Fidelity to a real
   server" below:

   ```text
   for cx = -6 .. 6:
     for cz = -6 .. 6:
       world.chunkProviderServer.loadChunk(cx, cz)
       while world.func_6156_d(): pass   # drain lighting queue completely
   ```

3. **Population order (`ChunkProviderServer.loadChunk`).** With `cx` outer ascending and `cz` inner
   ascending over `[-6..6] x [-6..6]`, loading `(cx, cz)` for `cx >= -5, cz >= -5` completes the
   2x2 square `{(cx-1, cz-1), (cx, cz-1), (cx-1, cz), (cx, cz)}` and triggers
   `populate(cx - 1, cz - 1)`. Thus every chunk in `[-6..5] x [-6..5]` (144 chunks) is populated in
   strict `(px outer -6..5, pz inner -6..5)` order. Every recorded chunk in `[-4..4] x [-4..4]` has
   all four contributing populators (`(cx-1, cz-1)`, `(cx-1, cz)`, `(cx, cz-1)`, `(cx, cz)`) and
   all eight surrounding neighbors populated and lit, and the driver asserts `isTerrainPopulated ==
   true` for every recorded chunk.
4. **Zero simulation ticks.** No `World.tick()` runs; this oracle isolates pure world generation,
   decoration/population (including immediate fluid updates run inside `WorldGenLiquids` /
   `WorldGenHellLava`), and initial sky/block lighting.

## Trace format (`terrain-trace 1`)

UTF-8 text with LF (`\n`) line endings and a final trailing newline. Both twins emit identical
headers (using the verified official server JAR SHA-256) so raw trace files are byte-identical
across all 4 processes.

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

Chunk lines appear in `(cx, cz)` lexicographic order (`cx` outer ascending `minCx..maxCx`, `cz`
inner ascending `minCz..maxCz`). All digests are lowercase 64-character hex SHA-256:

| Field | Exact byte layout hashed |
| --- | --- |
| `blocks` | `Chunk.blocks`: 32,768 raw bytes, index `(lx << 11) \| (lz << 7) \| y` (`lx, lz in 0..15`, `y in 0..127`) |
| `meta` | `Chunk.data.data`: 16,384 raw bytes (`NibbleArray`, index `i = (lx << 11) \| (lz << 7) \| y`, byte `i >> 1`, low nibble if `(i & 1) == 0`, high nibble otherwise) |
| `skylight` | `Chunk.skylightMap.data`: 16,384 raw bytes (same `NibbleArray` layout) |
| `blocklight` | `Chunk.blocklightMap.data`: 16,384 raw bytes (same `NibbleArray` layout) |
| `height` | `Chunk.heightMap`: 256 raw bytes, index `(lz << 4) \| lx` |
| `biomes` | Evaluated after generation via `WorldChunkManager.loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16)`. For `idx = 0..255` (`lx * 16 + lz`, `lx` outer `0..15`, `lz` inner `0..15`), feeds `biome.biomeName + "\n"` in UTF-8. Beta 1.7.3 has no numeric biome IDs; `biomeName` is the vanilla English string (`Rainforest`, `Swampland`, `Seasonal Forest`, `Forest`, `Savanna`, `Shrubland`, `Taiga`, `Desert`, `Plains`, `Tundra`, or `Hell`) |
| `populated` | `1` if `Chunk.isTerrainPopulated` is true, `0` otherwise (always `1` in the target region) |

### Nether (`dimension -1`) specific observations

- **Biomes:** `WorldProviderHell` installs `WorldChunkManagerHell(BiomeGenBase.hell, 1.0, 0.0)`, so
  every Nether chunk returns `"Hell"` for all 256 columns and hashes to the constant digest
  `71cbd1fea243664778d8c8d8a774dd911b044e7f14c00e5e01c483ee51f9f27e`.
- **Un-reseeded `ChunkProviderHell.hellRNG`:** Unlike `ChunkProviderGenerate.populate`, which
  reseeds `this.rand` from `(worldSeed, cx, cz)`, `ChunkProviderHell.populate` **never reseeds
  `this.hellRNG`**. It continues drawing from whatever state the previous `provideChunk` and
  `populate` calls left in `hellRNG`. Fixing the exact load grid `[-6..6] x [-6..6]` and exact loop
  order `(cx outer, cz inner)` without prior `generateSpawnPoint()` loads is therefore mandatory for
  Nether reproducibility.
- **Nether `heightMap` and `skylightMap` quirk:** `ChunkProviderHell.provideChunk` does not call
  `Chunk.func_353_b()`, so `heightMap` and `skylightMap` start all-zero (`height =
  5341e6b2646979a70e57653007a1f310169421ec9bdd9f1a5648f75ade005af1`, `skylight =
  4fe7b59af6de3b665b67788cc2f99892ab827efae3a467342b3bb4e3bc8e5bfe`). However, while
  `Chunk.setBlockIDWithMetadata` guards `func_339_g` with `!worldProvider.field_4306_c`,
  `Chunk.setBlockID` omits that guard. Whenever `WorldGenGlowStone1`, `WorldGenGlowStone2`, or
  `WorldGenHellLava` places an opaque light-blocking block via `setBlockWithNotify`, `func_339_g`
  updates `heightMap` for that column (while `skylightMap` remains all-zero because raising
  `heightMap` from `0` writes `0` nibbles and `World.scheduleLightingUpdate` drops `EnumSkyBlock.Sky`
  when `field_4306_c` is true). `blocklightMap` is populated normally by draining
  `World.func_6156_d()` for glowstone, fire, and hell lava springs.

## Determinism hazards discovered and solved

| Hazard | Where it occurs in Beta 1.7.3 | Resolution |
| --- | --- | --- |
| `World.rand = new Random()` used during population | `WorldGenLiquids` and `WorldGenHellLava` set `world.scheduledUpdatesAreImmediate = true`; `World.scheduleUpdateTick` then calls `Block.updateTick(..., this.rand)` directly. Flowing lava (`BlockFlowing` line 59), fire (`BlockFire`), and washed-away plant drops draw from `World.rand` even at 0 ticks. | `TerrainRewriter` rewrites `World` no-arg `Random` site 1 to `new Random(1L)`. |
| `World.distHashCounter = new Random().nextInt()` | `World.<init>` no-arg `Random` site 0. | Rewritten to `new Random(2L)`. |
| `Math.random()` during population | `BlockFluid.func_300_h` (lava fizz particles when lava meets water during `WorldGenLiquids`) and `EntityItem.<init>` (when liquid washes away flowers/grass/mushrooms). | JVM-wide `Math$RandomNumberGeneratorHolder.randomNumberGenerator` reseeded to `3L` via `--add-opens java.base/java.lang=ALL-UNNAMED` before world creation. |
| `Entity.rand = new Random()` | Reached if immediate liquid flow drops an `EntityItem`. | Rewritten to `new Random(4L + entity.entityId)`. |
| Block/item/tile/explosion no-arg `Random`s | `BlockChest`, `BlockFurnace`, `BlockDispenser`, `Item.itemRand`, `TileEntityDispenser`, `Explosion` (`<clinit>` runs during worldgen/dungeons). | Rewritten to `5L + blockID`, `4L`, `3L`, `2L`; all other no-arg `Random`s (`MapGenBase`, `WorldGenBigTree`, noise defaults) rewritten to `0L` (reseeded before use). |
| `World.generateSpawnPoint()` random chunk pre-loading | Fresh `WorldServer` with missing `level.dat` walks random `(x, z)` via `World.rand`, loading chunks out of order (which shifts population order in Overworld and permanently shifts `hellRNG` in Nether). | Pre-write minimal vanilla `level.dat` via `SaveOldDir` + `WorldInfo(seed, "world")` with spawn `(0, 64, 0)` before creating `WorldServer`. |
| Un-reseeded `ChunkProviderHell.hellRNG` | `ChunkProviderHell.populate` does not reseed `hellRNG`, coupling Nether decoration to exact chunk load order. | Fixed `[-6..6] x [-6..6]` load halo in strict `(cx outer, cz inner)` order with zero prior loads. |
| Static mutable game state across runs | `Entity.nextEntityID`, `NextTickListEntry.nextTickEntryID`, `RegionFileCache`, `BlockSand.fallInstantly`, `AxisAlignedBB` / `Vec3D` pools. | Every `(seed, dimension, twin, run)` executes in its own fresh JVM process and fresh world directory. |
| `HashMap` / `HashSet` iteration order | Collection iteration inside chunk/world maps depends on JDK version. | Runner fails closed unless `Runtime.version().feature() == 21`. |
| Wall clock timestamps | `World.lockTimestamp`, `PlayerNBTManager` `session.lock`, `WorldInfo.LastPlayed`. | Reach disk metadata only; never affect chunk data, lighting, or biomes. |

## Frozen seeds and digests

`tools/harness/terrain/evidence/seeds.txt` freezes `m111` (`17320110707`) plus 5 seeds generated
deterministically by `generate-5` (`new Random(6291337691976714574L).nextLong()`, master seed
`0x574F524C444C494EL`, ASCII `"WORLDLIN"`), over target region `[-4..4] x [-4..4]` (load halo
`[-6..6] x [-6..6]`). Across the 6 Overworld seeds, pure single-biome chunks alone cover Desert,
Forest, Plains, Savanna, Seasonal Forest, Shrubland, Swampland, Taiga, and Tundra (with mixed
boundary chunks across 38 to 63 distinct biome grids per seed).

| Name | Seed | Dim | Frozen `terrain-trace 1` SHA-256 |
| --- | --- | --- | --- |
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

## Optional JaCoCo coverage

Setting `WORLDLINE_TERRAIN_COVERAGE=1` attaches the JaCoCo 0.8.12 agent to the first official
process of each run and generates XML, HTML, and `<tag>-methods.tsv` reports under
`.worldline/terrain/coverage/`. It requires `local/jacoco/org.jacoco.agent-0.8.12-runtime.jar` and
`local/jacoco/org.jacoco.cli-0.8.12-nodeps.jar` (never committed).

## Fidelity to a real server

The load sequence is an input of this oracle, not a copy of a real server start. A real
dedicated server creating a new world first runs `World.generateSpawnPoint` (a random walk that
loads chunks until it finds sand) and then preloads a 25 x 25 chunk square around that spawn
(`-196..196` blocks in steps of 16), Overworld first and then the Nether when `allow-nether` is
true. This oracle instead pre-writes `level.dat` with spawn `(0, 64, 0)` and loads a 13 x 13
halo around the origin. What it records is therefore exactly what the official generator
produces for this declared load sequence, which is the same situation as a server opening an
existing `level.dat` whose spawn is at the origin and loading those chunks in that order.

- In the Overworld each chunk's population seeds its own generator from the world seed and the
  chunk position, so only features that overlap neighbouring chunks depend on the order.
- In the Nether, `ChunkProviderHell` never reseeds its generator, so every Nether chunk depends
  on the full sequence of population calls before it. Nether evidence is valid only for the
  declared sequence.
- The start of a real new world (spawn search plus the 196-block preload) is covered by the
  `server-simulation` lockstep case `world-only`, which runs the official constructors and
  preload loop unchanged.

A reimplementation is compared by replaying the same declared load sequence.
