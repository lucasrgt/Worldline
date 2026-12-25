---
title: Server simulation coverage
description: Which branches of the Beta 1.7.3 server the cases run, and why the others do not run.
status: stable
since: 2.0
---

# Server simulation coverage

Part of [Server simulation](../server-simulation.md).

## Coverage

`WORLDLINE_LOCKSTEP_COVERAGE=1` with any `--server-lockstep` selector runs the first official
process under the JaCoCo 0.8.12 agent, which must be placed in `local/jacoco/` (Maven Central
`org.jacoco.agent-0.8.12-runtime.jar` and `org.jacoco.cli-0.8.12-nodeps.jar`; never committed).
The lockstep class loader dumps every game class exactly as it defined it (`-Dlockstep.dump`),
so execution data matches the rewritten bytes; classes a run never loaded are added from the JAR
so totals cover all of it. The agent does not change the trace. Output goes to
`.worldline/lockstep/coverage/`: per run `<name>.exec`, XML and HTML reports and
`<name>-methods.tsv` (every official method that ran, under its mapped name). With `verify` or
`freeze` the runs are also merged after deleting any prior `aggregate.exec` (JaCoCo's `merge`
CLI otherwise appends to an existing destination file): `aggregate.exec`, an aggregate report, and
`evidence/b1.7.3/vanilla/server-simulation/coverage.tsv` (per class: mapped name, official name, subsystem,
methods, branches and instructions as covered/total).

Subsystems (`ServerLockstepCoverage.subsystem`): `world` (World*, NextTickListEntry, Explosion,
MetadataChunkBlock, ChunkCache, Teleporter), `block` (Block*, Material, StepSound), `entity`
(Entity* except the trackers, Path*, Pathfinder, MCHash), `chunk` (ChunkProvider*, Chunk,
NibbleArray, MapGen*, WorldGen*, Noise*, BiomeGen*, WorldChunkManager*), `spawner`
(SpawnerAnimals), `items` (items, containers, slots, inventories, recipes, tile entities, maps),
`server` (trackers, PlayerManager, PlayerInstance, ServerConfigurationManager, NetServerHandler,
ItemInWorldManager, WorldManager), `other`, and `excluded`. The ratchet targets the branches of
`world`, `block`, `entity`, `chunk` and `spawner` together ("simulation").

Excluded: network I/O and protocol (Packet*, Network*, NetHandler, NetLoginHandler), threads
(Thread*), console and GUI (Console*, Gui*, ServerGUI*, ServerCommand, ICommandListener,
PlayerListBox, ServerWindowAdapter, IUpdatePlayerListBox), startup (MinecraftServer,
PropertyManager, ConvertProgressUpdater), save formats (NBT*, Region*, Save*,
CompressedStreamTools, ChunkLoader, McRegionChunkLoader, PlayerNBTManager, the chunk-file
patterns, MapStorage, WorldSavedData, the save and loader interfaces), statistics and translation
(Stat*, Achievement*, StatCollector, StringTranslate, ChatAllowedCharacters), and classes a
dedicated server never instantiates: `ChunkProvider` (`WorldServer` overrides
`getChunkProvider`), `ChunkProviderSky` and `WorldProviderSky` (dimension 1). The server JAR has
no client-only classes.

| Run | Methods run | Branches | Simulation branches |
| --- | --- | --- | --- |
| `arrow-explosion` | 1000 / 3288 | 2786 / 12653 | 2380 / 8879 (26.8%) |
| `bigtree-ceiling` | 895 / 3288 | 2545 / 12653 | 2102 / 8879 (23.7%) |
| `block-physics` | 1061 / 3288 | 2964 / 12653 | 2401 / 8879 (27.0%) |
| `generated-17320110800` | 2035 / 3288 | 5941 / 12653 | 4554 / 8879 (51.3%) |
| `generated-17320110801` | 2037 / 3288 | 5732 / 12653 | 4374 / 8879 (49.3%) |
| `generated-17320110802` | 1860 / 3288 | 5432 / 12653 | 4291 / 8879 (48.3%) |
| `generated-17320110803` | 1979 / 3288 | 5927 / 12653 | 4684 / 8879 (52.8%) |
| `generated-17320110804` | 1998 / 3288 | 6081 / 12653 | 4793 / 8879 (54.0%) |
| `generated-17320110900` | 1817 / 3288 | 5307 / 12653 | 4120 / 8879 (46.4%) |
| `m1-world` | 980 / 3288 | 2635 / 12653 | 2149 / 8879 (24.2%) |
| `m2-inputs` | 1298 / 3288 | 3677 / 12653 | 3011 / 8879 (33.9%) |
| `mp-blocks-containers-world` | 1846 / 3288 | 5451 / 12653 | 4087 / 8879 (46.0%) |
| `mp-blocks-fire-redstone-tail4` | 1746 / 3288 | 5350 / 12653 | 4231 / 8879 (47.7%) |
| `mp-blocks-fire-tail` | 1624 / 3288 | 4565 / 12653 | 3464 / 8879 (39.0%) |
| `mp-blocks-redstone-tail2` | 1653 / 3288 | 4765 / 12653 | 3596 / 8879 (40.5%) |
| `mp-blocks-tail3` | 1489 / 3288 | 4059 / 12653 | 3057 / 8879 (34.4%) |
| `mp-boats-fishing-sleep` | 1732 / 3288 | 4933 / 12653 | 3794 / 8879 (42.7%) |
| `mp-chunk-reload` | 1584 / 3288 | 4236 / 12653 | 3186 / 8879 (35.9%) |
| `mp-difficulty-easy` | 1581 / 3288 | 4466 / 12653 | 3497 / 8879 (39.4%) |
| `mp-difficulty-peaceful` | 1503 / 3288 | 4091 / 12653 | 3276 / 8879 (36.9%) |
| `mp-entities-vehicles-tail4` | 1697 / 3288 | 4926 / 12653 | 3740 / 8879 (42.1%) |
| `mp-fishing-boats-proj-tail` | 1621 / 3288 | 4556 / 12653 | 3399 / 8879 (38.3%) |
| `mp-minecart-collisions` | 1513 / 3288 | 4468 / 12653 | 3418 / 8879 (38.5%) |
| `mp-minecarts-rails` | 1676 / 3288 | 5010 / 12653 | 3774 / 8879 (42.5%) |
| `mp-mobs-wolves-tail` | 1603 / 3288 | 4408 / 12653 | 3469 / 8879 (39.1%) |
| `mp-nbt-reload-tail` | 1815 / 3288 | 4920 / 12653 | 3723 / 8879 (41.9%) |
| `mp-nether-edges` | 1682 / 3288 | 5096 / 12653 | 4071 / 8879 (45.8%) |
| `mp-nether-weather-cave-tail` | 1693 / 3288 | 5125 / 12653 | 4128 / 8879 (46.5%) |
| `mp-piston-moving-window` | 1445 / 3288 | 3989 / 12653 | 3066 / 8879 (34.5%) |
| `mp-pistons-buttons-tail3` | 1484 / 3288 | 4242 / 12653 | 3304 / 8879 (37.2%) |
| `mp-pistons-rails-tail` | 1427 / 3288 | 4194 / 12653 | 3177 / 8879 (35.8%) |
| `mp-player-sleep-world-tail` | 1723 / 3288 | 5022 / 12653 | 3930 / 8879 (44.3%) |
| `mp-pvp-wolves-handoff` | 1781 / 3288 | 5083 / 12653 | 3774 / 8879 (42.5%) |
| `mp-redstone-pistons` | 1635 / 3288 | 4829 / 12653 | 3655 / 8879 (41.2%) |
| `mp-redstone-tail` | 1545 / 3288 | 4504 / 12653 | 3529 / 8879 (39.7%) |
| `mp-sleep-boats-fish-tail3` | 1631 / 3288 | 4614 / 12653 | 3588 / 8879 (40.4%) |
| `mp-thunder-lightning` | 1585 / 3288 | 4351 / 12653 | 3477 / 8879 (39.2%) |
| `mp-vehicles-mobs-tail2` | 1786 / 3288 | 5242 / 12653 | 3987 / 8879 (44.9%) |
| `mp-world-chunk-teleporter-tail3` | 1601 / 3288 | 4735 / 12653 | 3779 / 8879 (42.6%) |
| `mp-world-edges-void` | 1510 / 3288 | 4068 / 12653 | 3100 / 8879 (34.9%) |
| `mp-world-sleep-fish-tail2` | 1824 / 3288 | 5141 / 12653 | 3954 / 8879 (44.5%) |
| `mushroom-spread` | 1026 / 3288 | 2816 / 12653 | 2272 / 8879 (25.6%) |
| `nether` | 1629 / 3288 | 4701 / 12653 | 3720 / 8879 (41.9%) |
| `players-actions` | 1760 / 3288 | 4942 / 12653 | 3657 / 8879 (41.2%) |
| **aggregate (44 runs, clean merge)** | **2,665 / 3,288 (81.1%)** | **10,059 / 12,653 (79.5%)** | **7,673 / 8,879 (86.4%)** |

### Beta 1.7.3 server-simulation tail (27-run BEFORE vs 44-run AFTER)

Adding 17 targeted multi-player vanilla lockstep cases (every case contributing unique branches in
greedy set-cover, with 0 diffs across all 27 prior `.sha256` files) alongside expanded mechanical
bytecode proofs in `census/unreachable/unreachable.tsv` (295 -> 499 dead simulation
branches plus 4 separate `nonterm-branch` guards in `b1.7.3/server`, 0 runtime JaCoCo conflicts)
raises official-JAR coverage as follows:

- Simulation branches (raw): `7,258 / 8,879 (81.7%)` -> **7,673 / 8,879 (86.4%)** (`+415`, `+4.7pp`)
- Simulation branches (reachable): `7,258 / 8,584 (84.6%)` -> **7,673 / 8,380 (91.6%)** (`+7.0pp`, 499 dead in `unreachable.tsv`, 707 remaining; `7,673 / 8,376` = `91.6%` excluding 4 `nonterm-branch` guards)
- Simulation methods (raw / reachable): `1,592 / 1,833 (86.9%)` -> **1,639 / 1,833 (89.4%)** raw, **1,639 / 1,755 (93.4%)** reachable (78 dead)
- Simulation lines / instructions: **`11,809 / 12,730 (92.8%)`** lines, **74,464 / 79,947 (93.1%)** instructions
- All server branches (raw / reachable): `9,586 / 12,653 (75.8%)` -> **10,059 / 12,653 (79.5%)** raw (`+473`), **10,059 / 11,838 (85.0%)** reachable (815 dead + 4 nonterm; `10,059 / 11,834` = `85.0%` excl. nonterm)
- All server methods / instructions: `2,603` -> 2,665 / 3,288 (81.1%) raw (`84.4%` reachable, 137 dead), `103,920` -> 107,197 / 125,680 (85.3%) instructions

| Subsystem (b1.7.3 official) | 27-run raw | 44-run raw | Delta | Dead B | Nonterm B | 44-run reachable | Methods (raw / reach) |
| --- | --- | --- | ---: | ---: | ---: | --- | --- |
| `block` | 2,240 / 2,929 (76.5%) | **2,503 / 2,929 (85.5%)** | +263 | 224 | 0 | **2,503 / 2,705 (92.5%)** | 643 / 702 (91.6%) |
| `chunk` | 1,670 / 1,798 (92.9%) | **1,673 / 1,798 (93.0%)** | +3 | 54 | 0 | **1,673 / 1,744 (95.9%)** | 199 / 228 (87.3%) |
| `entity` | 2,145 / 2,714 (79.0%) | **2,280 / 2,714 (84.0%)** | +135 | 202 | 0 | **2,280 / 2,512 (90.8%)** | 572 / 596 (96.0%) |
| `spawner` | 91 / 114 (79.8%) | **91 / 114 (79.8%)** | +0 | 0 | 0 | **91 / 114 (79.8%)** | 7 / 7 (100.0%) |
| `world` | 1,112 / 1,324 (84.0%) | **1,126 / 1,324 (85.0%)** | +14 | 19 | 4 | **1,126 / 1,305 (86.3%)** | 218 / 222 (98.2%) |
| **simulation** | **7,258 / 8,879 (81.7%)** | **7,673 / 8,879 (86.4%)** | **+415** | **499** | **4** | **7,673 / 8,380 (91.6%)** | **1,639 / 1,755 (93.4%)** |
| `items` | 979 / 1,466 (66.8%) | 1,013 / 1,466 (69.1%) | +34 | 24 | 0 | 1,013 / 1,442 (70.2%) | 387 / 420 (92.1%) |
| `server` | 514 / 614 (83.7%) | 517 / 614 (84.2%) | +3 | 0 | 0 | 517 / 614 (84.2%) | 99 / 114 (86.8%) |
| `other` | 475 / 586 (81.1%) | 485 / 586 (82.8%) | +10 | 14 | 0 | 485 / 572 (84.8%) | 117 / 125 (93.6%) |
| `excluded` | 360 / 1,108 (32.5%) | 371 / 1,108 (33.5%) | +11 | 278 | 0 | 371 / 830 (44.7%) | 423 / 737 (57.4%) |
| **ALL** | **9,586 / 12,653 (75.8%)** | **10,059 / 12,653 (79.5%)** | **+473** | **815** | **4** | **10,059 / 11,838 (85.0%)** | **2,665 / 3,151 (84.6%)** |

Largest per-class simulation gains (27-run -> 44-run official JAR): `BlockLever` `99 -> 131 / 140`
(`+32`, 100% vanilla-reachable), `BlockButton` `80 -> 111 / 138` (`+31`), `EntityWolf`
`166 -> 194 / 220` (`+28`, `91.5%` reachable), `BlockRedstoneWire` `172 -> 195 / 206` (`+23`,
`96.1%` reachable), `BlockRedstoneTorch` `53 -> 73 / 80` (`+20`, `93.6%` reachable),
`BlockPistonBase` `146 -> 163 / 205` (`+17`, `90.1%` reachable), `BlockTrapDoor` `37 -> 53 / 56`
(`+16`, `53 / 53 = 100.0%` reachable), `EntityMinecart` `241 -> 254 / 292` (`+13`, `91.0%`
reachable), `EntityPlayer` `209 -> 222 / 264` (`+13`, `89.5%` reachable), `EntityFish`
`63 -> 76 / 98` (`+13`, `catchFish` 6/6), `BlockRedstoneRepeater` `57 -> 70 / 79` (`+13`,
`97.2%` reachable), `World` `780 -> 792 / 940` (`+12`), `BlockFire` `92 -> 104 / 116` (`+12`),
`EntitySheep` `14 -> 25 / 26` (`+11`, `100.0%` reachable), `EntityPig` `6 -> 16 / 20` (`+10`),
`Entity` `288 -> 297 / 344` (`+9`), `BlockOre` `1 -> 10 / 10` (`+9`, `100.0%`), `BlockRail`
`117 -> 125 / 143` (`+8`), `EntityPainting` `60 -> 68 / 78` (`+8`), `BlockFurnace` `33 -> 41 / 46`
(`+8`, `100.0%` reachable), `BlockPressurePlate` `32 -> 39 / 44` (`+7`), `EntityFlying`
`8 -> 14 / 16` (`+6`), `BlockSponge` `8 -> 14 / 14` (`+6`, `100.0%`), `BlockDoor` `54 -> 59 / 84`
(`+5`), `BlockLadder` `48 -> 53 / 58` (`+5`), `BlockTNT` `11 -> 16 / 20` (`+5`).

### Remaining 707 uncovered reachable simulation branches at 44 runs (honest breakdown)

Out of `8,879` official b1.7.3 simulation branches, 7,673 / 8,879 are covered and 499 are mechanically
proved dead in `census/unreachable/unreachable.tsv` (including `getBlockTextureFromSide*`,
`singleplayerWorld` interpolation, `EntityArrow` `attackEntityFrom` disjointness,
`Entity.field_9077_F` guards, exhaustive bitmask switches, unregistered `EntityList` NBT hooks and
`inGround` guards on `EntityEgg`/`EntityFireball`/`EntityFish`, `EntitySnowball.onCollideWithPlayer`,
`EntityWolf.getOwner() == null`, `NibbleArray.data`, and `ChunkProviderServer` null checks),
leaving **707 uncovered reachable branches** (`703` excluding the 4 `nonterm-branch` guards in
`World.canExistingBlockSeeTheSky`):

- **Non-vanilla / engine-boundary / Notch-bug / crafted-save paths (~223 branches, excluded from `unreachable.tsv` dead code by strict honesty policy):**
  - `World` (`dj`, ~72 of 138): `±32,000,000` XZ lighting-drain deadlock guards (~40 branches across `getBlockId`/`setBlock*`/`getBlockLightValue_do`/`setLightValue`/`getSavedLightValue`/`canExistingBlockSeeTheSky`/`getHeightValue`; the `4` `canExistingBlockSeeTheSky` guards are tracked separately under `nonterm-branch` in `unreachable.tsv`), `Double.isNaN` guards in `rayTraceBlocks_do` (6), `getChunkData` sub-chunk offsets (5; dedicated server only sends `16x128x16`), custom-provider/null-`WorldInfo` `<init>` (5), save-progress / reentrancy / null-chunk defensive guards (~16).
  - Crafted-save `EntitySnowball.inGroundSnowball` paths (`15` branches in `EntitySnowball.onUpdate`, reachable from a crafted NBT save because `EntitySnowball` is registered in `EntityList`; `EntitySnowball.onCollideWithPlayer`'s `5` branches and the unregistered `EntityEgg`/`EntityFireball`/`EntityFish` NBT/`inGround` paths are now mechanically proved dead in `unreachable.tsv`).
  - Placement-shadowed / corrupt-metadata / synchronous-redundant block guards (`~75` branches): `BlockButton` (21 of 26: `getOrientation` after `canPlaceBlockOnSide`, lever-copied floor orientation 5), `BlockLever` (8: `onBlockPlaced` shadowed fallthroughs and corrupt meta), `BlockPistonBase` (14 of 18: `canExtend`->`tryExtend` synchronous duplication, `playBlock` `var5 != 0,1`, invalid orientation `6..7`), `BlockDoor` (6 of 10: orphan/half mismatch), `BlockBed` (4 of 8: corrupt head/foot state), `BlockTorch` (5 of 6: shadowed `onBlockPlaced`), `BlockPistonMoving` (4 of 8: null-TE / self-ID `36` guards), `BlockPistonExtension` (2 of 3), `BlockFluid` (1: `tickRate` non-water/non-lava `: 0`), `Block` (4: base defaults / invalid harvest), `BlockChest` / `BlockFurnace` / `BlockCake` / `BlockPumpkin` / `BlockStep` / `BlockLog` / `BlockJukeBox` / `BlockTNT` / `BlockDetectorRail` / `BlockCactus` / `BlockNote` (~6).
  - `WorldChunkManagerHell` (`et`, 10): `loadBlockGeneratorData` / `getTemperatures` never invoked by `ChunkProviderHell` in Nether, retained for client/generic callers.
  - `EmptyChunk` (`hg`, 4), `ChunkProviderServer` (`he`, 6: I/O exceptions, `unload100OldestChunks` >100 queue; `chunkLoader`/`chunkProvider` null checks are now proved dead), `EntityMinecart` (2 of 24: Notch double-drain bug in `attackEntityFrom`, which calls `setEntityDead()` draining `cargoItems` before checking `stackSize > 0`), `EntityPlayerMP` (1 of 13: `riddenByEntity != null`, nothing rides a player in vanilla b1.7.3), `Entity` (3 of 23: `Double.isNaN` NBT reload guards), `EntityList` (3: unknown NBT entity id / reflection exception), `WorldProvider` / `WorldProviderHell` / `WorldInfo` / `WorldServer` / `NoiseGeneratorOctaves2` (8: error/corrupt-save/fallback edges), `NextTickListEntry` / `PathPoint` / `ChunkPosition` / `MCHash` / `Path` / `PathEntity` (19: `equals` non-matching types & hash-table resize edges).
- **Remaining genuinely reachable but rare / long-horizon / combinatorial simulation tail (~485 branches across 107 classes):**
  - `World` (`dj`, ~66 of 144): `updateEntityWithOptionalForce` unforced/chunk-edge transitions (13), `updateEntities` dead/rider removal sub-branches (9), `doRandomUpdateTicks` ice/snow/cave-sound/lightning rare combinations (9), `getBlockLightValue_do` / `updateLightByType` / `computeLightValue` dark-step edges (~15), `rayTraceBlocks_do` grazing/step ties (2), `tickUpdates` >1000-entry clamp & remaining fluid/block-entity edge checks (~18).
  - `EntityPlayer` (`em`, 26) & `EntityPlayerMP` (`dl`, 12 of 13): `goToSleep` rare status/direction/blocked combinations (8), `EntityPlayer.onUpdate` / `readEntityFromNBT` sleeping-NBT & portal-countdown edges (7), `attackEntityFrom` / `alertWolves` / `addMountedMovementStat` / `wakeUpPlayer` edges (11), `EntityPlayerMP.onUpdateEntity` send-queue backpressure (`getNumChunkDataPackets >= 4`) and portal-while-riding race (12).
  - `EntityMinecart` (`pr`, 22 of 25) & `EntityBoat` (`eb`, 18): high-speed rail slope/curve/corner velocity clamps and derailment collisions (`m_()` 11, `h()` 4, `a(Lem;)Z` 4, `a(II)`/`a(ILfy;)` 3); `EntityBoat` exact `0.15D` wall-shatter speed window without TNT over-kill (`damage <= 40`) & high-speed water/land collision edges (18).
  - `SpawnerAnimals` (`bp`, 23): `performSleepSpawning` unobstructed-path nightmare spawn & blocked-bed fallback (`17`), `performSpawning` chunk-cap / water-mob / spider-jockey 1% roll (`6`).
  - `Entity` (`lq`, 20 of 23) & `EntityLiving` (`hl`, 11): `Entity.moveEntity` sneak-corner / step-height / axis-clamp edges (`10`), `updateRidden` / `onEntityUpdate` / `pushOutOfBlocks` / `onStruckByLightning` rare sub-branches (`10`); `EntityLiving.moveEntityWithHeading` ladder/water-jump & `onLivingUpdate` / `attackEntityFrom` / `onDeath` rare edges (`11`).
  - `EntityWolf` (`eh`, 18): `setPathToEntity` / `updatePlayerActionState` 5x5 teleport edge slots, shake-dry animation timing, `attackEntity` leap/bite, and `attackEntityFrom` / `interact` combinations.
  - `Chunk` (`hi`, 19) & `MetadataChunkBlock` (`lv`, 9) & `ChunkCache` (`dd`, 8) & `Teleporter` (`mx`, 11): chunk light relight/heightmap edge cases, `save` dirty-flag / entity-slice bounds, `MetadataChunkBlock` >65536-volume / chunk-boundary clip, `ChunkCache` cross-chunk skylight/metadata edges, and `Teleporter.createPortal` narrow-pass (`d0 < 0`) and clamped-Y (`i2 = 70`) solid-netherrack fallbacks.
  - Remaining entities (`EntityFish` 8 of 16, `EntityCreeper` 7, `EntityArrow` 7, `EntityPainting` 6, `EntityFallingSand` 4, `EntitySlime` 3, `EntityCreature` 3, `EntitySquid` 2, `EntityPig` 2, `EntityMob` 2, `EntityItem` 2, `EntityPigZombie` 2, `EntityFlying` 2, `EntityFireball` 2 of 16, `EntityLightningBolt` 1, `EntityGhast` 1, `EntityChicken` 1 [6,000-tick egg timer], `EntityTNTPrimed` 1, `EntityCow` 1): ~55 branches total.
  - Remaining blocks (`BlockFire` 12, `BlockRedstoneWire` 8, `BlockFluid` 7 of 8, `BlockRail` 7, `BlockPortal` 6, `BlockFarmland` 6, `BlockButton` 5 of 26, `BlockRedstoneTorch` 5, `BlockLadder` 5, `BlockStationary` 5, `BlockPistonBase` 4 of 18, `BlockPistonMoving` 4 of 8, `BlockDoor` 4 of 10, `BlockBed` 4 of 8, `BlockLeaves` 4, `BlockRedstoneOre` 4, `BlockSapling` 3, `BlockCrops` 3, `BlockSand` 3, `BlockRedstoneRepeater` 2, `BlockDispenser` 2, `BlockPressurePlate` 2, `BlockSign` 2, `BlockMushroom` 2, `BlockTorch` 1 of 6, `BlockFlowing` 1, `BlockReed` 1, `BlockFlower` 1, `BlockStairs` 1, `BlockSnow` 1, `BlockIce` 1, `BlockSnowBlock` 1, `BlockGravel` 1, `Explosion` 1): ~118 branches total.
  - Worldgen feature terrain-clipping edges (`WorldGenTaiga1` 6, `WorldGenTaiga2` 6, `WorldGenForest` 6, `WorldGenTrees` 5, `ChunkProviderGenerate` 3, `BiomeGenBase` 2, `WorldGenDeadBush` 2, `WorldGenBigTree` 1, `WorldGenDungeons` 1, `WorldGenTallGrass` 1): 33 branches (also covered to `98.3%` reachable in the `worldgen ∪ server-simulation` union; see [unreachable code](../unreachable-code.md)).

### Rare-tail cases (44-run BEFORE vs 51-run AFTER, unfrozen)

Seven Beta 1.7.3 vanilla cases aimed at the rare tail above. They are committed without
`.sha256` files: the integration reseal freezes them. Each was run on a cloud VM as one unfrozen
`--server-lockstep CASE` (4 processes, twins MATCH) under `WORLDLINE_LOCKSTEP_COVERAGE=1`; runtime
is the wall time of that coverage run on 8 vCPUs, shared by up to three cases. "Alone" counts the
simulation branches the case adds to the 44 frozen runs by itself.

| Case | Ticks | Targets | Alone | Trace sha256 | Runtime |
| --- | ---: | --- | ---: | --- | ---: |
| `mp-rare-long-garden` | 13000 | random ticks and long timers: stairs light, farmland and crop shapes, sapling crowns at the build limit, lava fire spread, fire in rain, chicken egg, arrow 1200-tick and block loss, item age 6000, far-animal despawn | +39 | `1be6856b560e01bfaa9c37425d247e4460fac6a8603f5cb87d9fb3968cff586e` | 77 s |
| `mp-rare-sleep-nightmare` | 1100 | `performSleepSpawning` reaching the bed, spot fallback, y clamps | +16 | `3f97b839a535c0a107c668b85802d48dad9316751d93b7d5cdb685c2753b6462` | 61 s |
| `mp-rare-player-odds` | 1320 | player one-offs: occupied-bed scan, flint, shears, ice over water, note on sand, furnace cart coal, pig rider and fall | +18 | `b50f0d48ff3add7437534db26d0b10cfe44accefe40c91c286049eae45e661c6` | 71 s |
| `mp-rare-wolf-creeper` | 420 | tamed-wolf care, owner blow, sourceless damage, creeper fuse with lost target | +7 | `1169358795398f6dcb3537cde18e812655ba099d59c2e140e683d458433ab8f0` | 49 s |
| `mp-rare-boat-steer` | 140 | steered boat past the 0.4 clamps, wall wreck at speed, ridden boat punched apart | +11 | `01250ac3e4440441787600b182649462835727a36f19bc3e1b16907ad181de18` | 38 s |
| `mp-rare-beds-portal` | 3000 | bed status edges, relog asleep, spawn bed gone, morning wake | +7 | `92e5764a84728e597ebea3dc85396b3aa1e16a6af99b9a438fb5766fdb8da52c` | 53 s |
| `mp-rare-fishing-line` | 420 | hook on its own angler, line snap past 32 blocks | +3 | `9e7744e59e40004927340ac8621d269f3600488601a719f5bae50be8ce794c4b` | 47 s |

`mp-rare-long-garden` and `mp-rare-beds-portal` use `observe-every` (200 and 20). The sky-platform
cases build relative to a player's feet (`pset`): a client climbs on ground with `move`, the
platform is laid under it, the others `/tp` to it, so the random ±10 login offset does not matter.

Aggregate simulation branches, 44 frozen runs plus the seven: `7,673 -> 7,771 / 8,879`
(`86.4% -> 87.5%` raw, `91.6% -> 92.7%` of the `8,381` reachable; `708 -> 610` uncovered reachable;
`92.8%` excluding the `4` `nonterm-branch` guards).
Branches added (union): `SpawnerAnimals.performSleepSpawning` 13, `EntityBoat.onUpdate` 9,
`World.getBlockLightValue_do` 4, `BlockStationary.updateTick` 4, the sapling tree generators 7
(`WorldGenForest` 3, `WorldGenTaiga2` 3, `WorldGenTrees` 1), `BlockFarmland` 6, `EntityPlayer` 7
(`goToSleep` 2, `func_25051_a`, `func_27015_h`, `isPlayerFullyAsleep`, `onUpdate`,
`readEntityFromNBT`), `EntityWolf` 4, `BlockBed` 4, `BlockSapling.updateTick` 3,
`EntityArrow.onUpdate` 3, `BlockCrops` 3, two each in `BlockFire.updateTick`,
`BlockLeaves.harvestBlock`, `BlockRedstoneOre.func_320_h`, `EntityCreeper.onUpdate`,
`EntityFish.onUpdate` and `EntityPig`, and one each in `EntityChicken.onLivingUpdate` (egg),
`EntityItem.onUpdate` (age 6000), `EntityLiving.func_27013_Q`, `EntityMinecart.interact`,
`EntityCow.interact`, `EntityBoat.attackEntityFrom`, `EntityPlayerMP.wakeUpPlayer`,
`Entity.updateRidden`, `World.setBlock`, `World.tick`, `World.updateEntityWithOptionalForce`,
`BlockFluid.func_298_c`, `BlockGravel`, `BlockIce`, `BlockNote`, `BlockTNT`, `BlockSnow`,
`BlockReed` and `BlockDispenser`: 98 in all. Seed-dependent ones moved between iterations
(slimes, one fire spread direction, one tree height); the counts are those of the committed
scripts. Branch-level counts come from the run's execution data analysed
with JaCoCo's own analyzer, one synthetic line per instruction (an off-repo scratch tool), checked
against the aggregate total.

Targets found unreachable on a Beta 1.7.3 dedicated server while building these cases (not yet in
`unreachable.tsv`):

- `BlockStairs.updateTick`: stairs are never scheduled (every `scheduleUpdateTick` caller passes
  its own id, stairs have no `tickOnLoad`), so the census row stays PARTIAL.
- `EntityLightningBolt.<init>` fire placement (12): needs `difficultySetting >= 2`; the server's
  difficulty is `spawn-monsters ? 1 : 0`.
- `BlockMushroom.updateTick` second `isAirBlock`/`canBlockStay` test (2): repeats the first on an
  unchanged cell. Spreading itself is covered.
- `WorldGenTrees`/`WorldGenForest`/`WorldGenTaiga2` `y < 128 - h - 1` false (3): the height loop
  already rejected `y + h + 1 > 127`.
- `EntityWolf.interact` stack left after feeding (1): food stacks to 1 in Beta.
- `Block.canPlaceBlockAt` false through `BlockCactus`/`BlockFlower`/`BlockCake` (3) and
  `BlockPumpkin` (1): `World.canBlockBePlacedAt` only lets liquids, fire and snow through, and all
  of them are ground cover.
- `BlockTorch.updateTick` metadata 0 (1): `onBlockAdded` sets the facing before any tick.
- `BlockRedstoneOre.updateTick` on unlit ore (1): only lit ore ticks.
- `EntityCreeper.func_28013_b` negative fuse (1): decremented only from a positive value.
- `BlockBed.blockActivated` second-half test after the nether explosion (1): needs a bed clicked
  in the nether, outside these cases.

Still uncovered and reachable, with what the cases above tried: `EntityPlayer.goToSleep` while
already asleep (the click relative to a sleeper's feet missed the bed), `EntityPlayerMP` portal
with the nether off and riding into a portal (`@314`, `@336`; the lit portal stood, the branch was
not reached), map sync under chunk backpressure, `EntityFish` dead angler and dead hooked entity,
the boat's snow-layer and dead-rider checks, wolf whining below 10 health, creeper killed by a
skeleton, slimes (natural spawning, seen once and lost when the seeds moved), and the `World`,
`Chunk`, `ChunkProviderServer`, `MetadataChunkBlock`, `ChunkCache` and `Teleporter` edges listed
above.

### Fault and rare-tail cases (56-run BEFORE vs 59-run AFTER, unfrozen)

Three Beta 1.7.3 cases use the fault inputs and the `tp` input. Like the rare-tail cases they are
committed without `.sha256` files for the integration reseal. Each ran on a cloud VM as one
unfrozen `--server-lockstep CASE` (4 processes, twins MATCH, the same hash on every rerun) under
`WORLDLINE_LOCKSTEP_COVERAGE=1`. "Alone" counts the simulation branches the case adds to the 56
frozen runs by itself.

| Case | Ticks | Targets | Alone | Trace sha256 |
| --- | ---: | --- | ---: | --- |
| `mp-fault-saves` | 1820 | list-file, level.dat, player-file and region faults; edited entity, tile and chunk compounds | +35 | `bfc102146bf64bbdbc371d3b809ac2874a315a4131e0df60544f48f72623c1ba` |
| `mp-fault-border` | 80 | block-place packets past the world border; chest placement beside a double chest; a non-op bucket at spawn | +12 | `89f3448ceb14db2afa2b673a2efa6b3d282d8a967f91de19993f5a9542c2ecdf` |
| `mp-rare-riders` | 80 | `/kick` of a player riding a pig and of a sleeping player | +2 | `cbe69ede71cea7c4f66012d17aff1b41da06c327b6e829dc391b4df7965865f4` |

Aggregate simulation branches over the 56 frozen runs, measured with the same per-instruction
analyser: `7,776 -> 7,825 / 8,879` (`92.8% -> 93.4%` of the `8,381` reachable; `93.4%` excluding
the `4` `nonterm-branch` guards). Branches added
(union, 49): `World.getBlockId` and `World.getBlockMetadata` past each of the four border edges
(8, from `Packet53BlockChange` in `handlePlace`), `EntitySnowball` 11 (a resting snowball read
from NBT: `readEntityFromNBT`, `writeEntityToNBT`, shake, in-ground, own and other tile, the
1200-tick limit, `onCollideWithPlayer`), `BlockChest` 4 (`canPlaceBlockAt` beside a double chest,
`isThereANeighborChest`, the 64-stack drop split in `onBlockRemoval`), `Entity.readFromNBT` 3
(motion past 10 on each axis), `EntityPlayer.readEntityFromNBT` 2 (`SpawnX` without `SpawnY`, then
without `SpawnZ`), `EntityList` 3 (unknown entity id from NBT and from a spawner, the skip after the
handler), `Chunk.isAtLocation` 2 (wrong xPos, wrong zPos), `Chunk.addEntity` 2 (an entity outside
its chunk in x, in z), `EntityPlayerMP.func_30002_A` 2, and one each in `WorldInfo.<init>` (a
level.dat `Player` tag), `WorldServer.canMineBlock`, `EntityCreeper.readEntityFromNBT` (powered),
`EntityWolf.readEntityFromNBT` (no owner), `EntityLiving.readEntityFromNBT` (no `Health`),
`EntityMinecart.readEntityFromNBT` (slot past the chest cart), `EntityPainting.readEntityFromNBT`
(unknown motive), `Entity.addEntityID`, `World.getCollidingBoundingBoxes`,
`World.getTopSolidOrLiquidBlock`, `World.updateEntities`, `World.updateEntityWithOptionalForce`
and `BlockFluid.checkForHarden`.

Exception handlers the cases enter (none was entered by the 56 frozen runs): the `catch
(Exception)` of `ServerConfigurationManager.saveOps`, `writeBannedPlayers`, `saveBannedList` and
`saveWhiteList` (list files that are directories), `EntityList.createEntityFromNBT` and
`TileEntity.createAndLoadEntity` (an `int` id: `ClassCastException` inside the try), and
`ChunkProviderServer.func_4063_e` (the same chunk loads, then the skip message's second
`getString` throws again; and a chunk whose compressed bytes are garbage). In excluded code:
`PlayerNBTManager.writePlayerData` (blocked `_tmp_.dat`), `saveWorldInfoAndPlayer` (blocked
`level.dat_new`), `getPlayerData` (a player file that is not gzip) and
`RegionFile.getChunkDataInputStream` (a region file cut short).

Not reachable through these inputs, with the reason:

- The `±32,000,000` guards of `World.setBlock`, `setBlockAndMetadata`, `setBlockMetadata`,
  `getBlockLightValue_do`, `getSavedLightValue`, `setLightValue`, `canExistingBlockSeeTheSky`,
  `getHeightValue` (and `setBlockMetadataWithNotify`'s failed set): only world code near a loaded
  chunk past the border calls them there, and such a chunk never lets the lighting drain end. For
  a sky-light update of a cell past the border, `getSavedLightValue` answers 15,
  `canExistingBlockSeeTheSky` false, the computed value is 14, `setLightValue` ignores the cell and
  `neighborLightPropagationChanged` (whose `blockExists` has no border test) queues the cell
  again. A probe that teleported players to both corners spent minutes in one `World.tick` drain
  without finishing the tick. `canExistingBlockSeeTheSky`'s four `±32M` guards are tracked under
  the separate `nonterm-branch` kind in `unreachable.tsv`.
- `ChunkProviderServer.func_373_b`'s `catch (IOException)` (`McRegionChunkLoader.saveChunk` catches
  every exception after `checkSessionLock`, which throws only the unchecked `MinecraftException`),
  `func_375_a`'s handler (`saveExtraChunkData` is empty), `BlockSign.getBlockEntity`
  (`TileEntitySign.newInstance` cannot fail), and `ChunkBlockMap.<clinit>` are mechanically proved
  in `unreachable.tsv` as `dead-handler:unthrowable-catch`. The `SpawnerAnimals` handlers
  (where `Constructor.newInstance` can wrap a `RuntimeException` in `InvocationTargetException`)
  and the `World` light-drain `finally` handlers remain outside the ledger.
- `EntityItem` with infinite yaw or pitch: `Entity.readFromNBT` stores the rotation modulo 360, so
  an infinite value arrives as NaN and `updateEntityWithOptionalForce` only meets its `isNaN` test.
- A full region file: `RegionFile` grows the file for every write and the format's 255-sector
  chunk limit is out of reach of a Beta chunk; both are excluded save-format code.

### Current <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value -->-case aggregate (official server JAR)

Clean aggregate merge (`evidence/b1.7.3/vanilla/server-simulation/coverage.tsv`,
`evidence/b1.7.3/vanilla/server-simulation/PIN`) across all <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> frozen Beta 1.7.3 lockstep
scripts against `census/unreachable/unreachable.tsv`:

- Simulation branches (raw / reachable): **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value -->** raw, **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,227 / 8,232 (99.9%)<!-- /worldline:value -->** reachable (<!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value --> dead in `unreachable.tsv`, <!-- worldline:value cov.b173.server.sim.rem_reach_branches -->5<!-- /worldline:value --> remaining; <!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->8,227 / 8,228 (100.0%)<!-- /worldline:value --> excluding <!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `World.canExistingBlockSeeTheSky`)
- Simulation methods / instructions: **<!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,672 / 1,833 (91.2%)<!-- /worldline:value -->** raw methods (**<!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,666 / 1,739 (95.8%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.sim.dead_m -->94<!-- /worldline:value --> dead), **<!-- worldline:value cov.b173.server.sim.raw_instr_pct -->76,850 / 79,947 (96.1%)<!-- /worldline:value -->** instructions
- All server branches / methods / instructions: **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** raw branches (**<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,546 / 11,663 (99.0%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value --> dead + <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> nonterm; <!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->11,546 / 11,659 (99.0%)<!-- /worldline:value --> excl. nonterm), **<!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,846 / 3,288 (86.6%)<!-- /worldline:value -->** methods (**<!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,839 / 3,125 (90.8%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.all.dead_m -->163<!-- /worldline:value --> dead), **<!-- worldline:value cov.b173.server.all.raw_instr_pct -->116,342 / 125,680 (92.6%)<!-- /worldline:value -->** instructions (`1,639 / 1,866` unstripped debug-line entries in the official JAR)
- Largest uncovered simulation classes (missed raw branches): <!-- worldline:value cov.b173.server.top_missed_raw -->World 29, BlockPistonBase 28, BlockPumpkin 26, EntityPlayer 21<!-- /worldline:value -->

| Subsystem (b1.7.3 official, <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> runs) | Raw branches | Dead B | Nonterm B | Reachable branches | Methods (raw / reach) |
| --- | --- | ---: | ---: | --- | --- |
| `block` | <!-- worldline:value cov.b173.server.bucket.block.raw_branches_pct -->2,672 / 2,929 (91.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_b -->263<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_branches_pct -->2,666 / 2,666 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.raw_methods -->650 / 726<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.block.reach_methods_pct -->650 / 699 (93.0%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.b173.server.bucket.chunk.raw_branches_pct -->1,725 / 1,798 (95.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_b -->84<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_branches_pct -->1,713 / 1,714 (99.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.raw_methods -->212 / 242<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.chunk.reach_methods_pct -->210 / 222 (94.6%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.b173.server.bucket.entity.raw_branches_pct -->2,537 / 2,714 (93.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_b -->235<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_branches_pct -->2,479 / 2,479 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.raw_methods -->582 / 627<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.entity.reach_methods_pct -->578 / 590 (98.0%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.b173.server.bucket.spawner.raw_branches_pct -->111 / 114 (97.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_b -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_branches_pct -->111 / 111 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.raw_methods -->7 / 8<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.b173.server.bucket.world.raw_branches_pct -->1,278 / 1,324 (96.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_b -->62<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_branches_pct -->1,258 / 1,262 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.raw_methods -->221 / 230<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.world.reach_methods_pct -->221 / 221 (100.0%)<!-- /worldline:value --> |
| **simulation** | **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,227 / 8,232 (99.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.raw_methods -->1,672 / 1,833<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,666 / 1,739 (95.8%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.b173.server.bucket.items.raw_branches_pct -->1,409 / 1,466 (96.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_b -->38<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_branches_pct -->1,405 / 1,428 (98.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.raw_methods -->402 / 423<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.items.reach_methods_pct -->401 / 412 (97.3%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.b173.server.bucket.server.raw_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.raw_methods -->111 / 114<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.server.reach_methods_pct -->111 / 114 (97.4%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.b173.server.bucket.other.raw_branches_pct -->569 / 586 (97.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_b -->18<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_branches_pct -->568 / 568 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.raw_methods -->121 / 134<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.other.reach_methods_pct -->121 / 125 (96.8%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.b173.server.bucket.excluded.raw_branches_pct -->734 / 1,108 (66.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_b -->287<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_branches_pct -->734 / 821 (89.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.raw_methods -->540 / 784<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.excluded.reach_methods_pct -->540 / 735 (73.5%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,546 / 11,663 (99.0%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.raw_methods -->2,846 / 3,288<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,839 / 3,125 (90.8%)<!-- /worldline:value -->** |

### Beta 1.7.3 server-simulation branch tail (82 to 88 runs)

Six more frozen cases target the branches that the 82 cases left. Each matched 4/4 between the
official JAR and its mapped twin, and no earlier hash changed.

- All server branches: `10,701 / 12,653 (84.6%)` -> **10,929 / 12,653 (86.4%)** raw,
  `10,701 / 11,674 (91.7%)` -> **10,929 / 11,674 (93.6%)** reachable (lockstep cases alone).
- The gain is in item use, windows, rails, connections and maps. The simulation branches were already at
  `8,068 / 8,232 (98.0%)` and are now at **8,068 / 8,232 (98.0%)** reachable.
- With the frozen save cases and the external-server protocol cases: **11,182 / 12,653**, or
  **95.8%** of the reachable branches.
- The branches that remain are listed one by one, with a reason, in the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

| Case | Ticks | `observe-every` | Targets | Trace sha256 |
| --- | ---: | ---: | --- | --- |
| `mp-item-use-matrix-tail` | 251 | 5 | Item use on every face and refused uses: blocks, reeds, redstone, signs, beds, doors with door and wall neighbours, seeds, hoes, bone meal, records, paintings, shears and tools, and buckets poured on all six faces | `b44b8431d0213cba45d7b2e31728f26513b4e51c6111141cc8cb5f9e87a42c24` |
| `mp-inventory-clicks-tail` | 570 | 5 | Inventory clicks laid out through saved player files: every shift-click range, partial and refused moves, stacks with subtypes, armor slot limits, results picked onto a cursor, unknown and out-of-range saved slots, windows closed by a removed block and by distance | `ab206ce3d0d1aa87cfdc571391e050ef450103aae0f57a02dde9f5e8b6ca30b4` |
| `mp-rail-junctions-tail` | 116 | 5 | Every set of rail neighbours round a centre rail at three heights: placed unpowered, placed over a powered block and with powered rails, and neighbours that already turn elsewhere, so each connection, slope and junction choice is made; then the centres lose or gain power | `79640ab820694373e97b3632e97789662191c4315df2baf53facc5d7aacb4561` |
| `mp-tools-maps-tail` | 242 | 5 | Tools on the blocks they cannot harvest, dyes and saddles on the wrong animals, empty stacks, partial pickups, crafting with a full inventory, and maps: at every edge, over void, glass and deep water, beside maps of another size or number, worn as armor, and in the nether | `4007c4f0c4e78460c95359484e99cb4d287b9ca6a1ced425a1e52547c4721413` |
| `mp-saved-tiles-tail` | 190 | 5 | Block entities and entities written to disk far from spawn, edited there and read back: slots out of range, full and mismatched furnace results, notes past both ends, a long sign line, a spawner delay, a record, and tiles and entities of no known kind | `e5e57f3284b423f56501b5fff507da829968025851f94e0aa18034dd3e78e452` |
| `mp-connection-guards-tail` | 116 | 5 | Packets a stock client never sends and the server answers: slots, poses, animations and entities that do not exist, clicks and acknowledgements out of turn, illegal stances, positions, chat and sign text; a sleeper who moves and is first seen asleep; the white-list | `9d2fb77020b26d3514f49b3bf56267a1da4e72823f8ef6d29812db9f96c1a079` |

### Beta 1.7.3 server-simulation rare states (88 to 98 runs)

Ten more frozen cases bring about rare states that the 88 cases left. Each matched 4/4 between the
official JAR and its mapped twin, and no earlier hash changed.

- All server branches: `10,929 / 12,653 (86.4%)` -> **11,017 / 12,653 (87.1%)** raw,
  `10,929 / 11,674 (93.6%)` -> **11,017 / 11,674 (94.4%)** reachable (lockstep cases alone).
- Simulation branches: `8,068 / 8,232 (98.0%)` -> **8,102 / 8,232 (98.4%)** reachable.
- With the frozen save cases and the external-server protocol cases: `11,182` -> **11,269 / 12,653**, or
  **96.6%** of the reachable branches.
- The branches that remain are listed one by one, with a reason, in the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

| Case | Ticks | `observe-every` | Targets | Trace sha256 |
| --- | ---: | ---: | --- | --- |
| `mp-item-use-rest-tail` | 150 | 5 | Item and block uses the earlier cases leave: a door between solid blocks, bone meal under stones, a sign hung on a cactus, a covered note block, a boat used on the sky, shears on dirt, a pumpkin offered to the chest slot, a dye on a shorn sheep, a sneaking step and the server console | `4835c3953014c79cf91ebb361a211792970358b98737602a7212f972de3dd284` |
| `mp-gone-before-hit-tail` | 250 | 5 | Things that go before they are hit: a line that holds a boat and a cart as they break and floats in a player who leaves, a block placed where a boat broke in the same tick, a ridden boat that crashes, an arrow that falls on a player who just left, a respawn after the place of death unloads | `5b2df3d67dd6743362c7a091c23e3bea41addf0dceee0fb0c49613adac89421c` |
| `mp-origin-edge-columns-tail` | 120 | 5 | Places where numbers meet: a player at the origin at y 0, two scheduled ticks 128 and 131,072 blocks apart that share a hash, a chest that the three-block update takes for its own | `648a15f7f990b2716872ab561500ad45b06888a35014a115adec0e0d01d1c78e` |
| `mp-login-refusals-tail` | 1300 | 100 | A white-list and ban lists that hold names from the last run; a listed player, an operator, a stranger, two clients of other protocol versions, one that stays silent, one that hangs while it plays, and packets a client never writes | `06c5b6db5f7acf429c1e0f3b09a062825367aa0f0ffe4f22a6448ebc355585c2` |
| `mp-fire-snow-light-tail` | 350 | 10 | Fire whose block a piston takes in the tick it burns, snow set where light still stands, and a stone that cuts a wire as it lands so that a sticky piston pulls a sign's wall away | `775e447f22830de16ddbe6074d1a19a3333bcedd363c16d006fc9fef4992bb3e` |
| `mp-arrow-faces-tail` | 520 | 20 | Arrows shot through chickens from every side, so that a ray meets two opposite faces of one body, and ghasts that fire at a crowd | `7643ae8a5ffe66c6cdde623781a3711e0496c7e5b2e6410a77064377ef86f69b` |
| `mp-saved-wolves-riders-tail` | 480 | 20 | Tamed wolves and arrows whose saved chunk the script edits while nobody is near, a wild pack beside a creeper, a creeper shot by a skeleton, a stone thrown up at five blocks a tick, squid under stone, a ridden pig and a double chest half in reach | `2f23040f6058691125fe5588e2dea98022f3a0ffebd8ab4b36ed68aa16c2805b` |
| `mp-shaped-before-planting-tail` | 60 | 20 | Chunks at the edge of the loaded area whose ground the script changes before the generator plants them: columns emptied to the void, a floor at the top of the world, leaves over a desert | `b41ccfd6e89ca76cfc25dbca3b6045fac7f0b6d7c8981b7a0a164d2fabf55b2b` |
| `mp-dark-cell-sounds-tail` | 700 | 100 | Nine players in dark cells, each in a chunk of its own, so that the cave sound is drawn within two blocks of a player, and sand at the edge of the loaded chunks over an empty column | `533ae7b39de2d000fd4d90df8e86756c95891d64065e5fd40a24a886ebe8892c` |
| `mp-portal-returns-tail` | 330 | 20 | Travellers who come back: to a portal that runs north to south, to a place where only a cross of stone stands, in a cart boarded inside the portal's tick, and by a console `tp` between worlds | `62a5fb35869a3154b923952f0fd16b267a8181782f50520e1c05d77fcf3de81f` |

### Beta 1.7.3 server-simulation forced states (112 to 118 runs)

Six more frozen cases run the branches that no play of the world reaches. Each matched 4/4 on Java 8 between the
official JAR and its mapped twin, and no earlier hash changed. [Forced states](../forced-states.md) says how
they work and what they do not show.

- All server branches: `11,035 / 12,653 (87.2%)` -> **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** raw (lockstep cases alone).
- <!-- worldline:value account.b173.server.called -->257<!-- /worldline:value --> tested branches run only when a case calls the method directly over a made-up state. They
  show what the code does there, not that a player gets there.

| Case | Ticks | What it brings about | Trace sha256 |
| --- | ---: | --- | --- |
| `calls-made-states-tail` | 8 | Single methods called over states built by hand | `da383fb25da84f5afb8d76b5e6bc7b60caa18310cc71fdb0ecaab9a52125018c` |
| `calls-searched-values-tail` | 8 | Single methods called with values drawn from a kept seed | `b5acf497b035bd7f4d2b5728cc0bb9dcd396400c1ab88d8e60f70bc12a358f23` |
| `host-low-memory-tail` | 2 | A start with less memory than the server asks for | `fe64800e7788419dd38c1f9363193685dee969d04c8ee77033469789403af4dd` |
| `host-parts-tail` | 14 | Network threads in each order, a freed region file, the console and the log, cells past the edge of the world, the walked distance to its last bit, the angles in a mob's spawn packet | `9fa41b238c714f5346373bd0968769e6fdee65a9c82f4737318b3bc1af025599` |
| `host-runs-tail` | 6 | A port that is taken, an address that is none, a stop during start-up, a tick of more than two seconds | `6b4f40b2f29b9c76f8257f7522a9671d48bea7c27645a0fc4bf6ac663bb35e9b` |
| `host-window-tail` | 12 | The server's own window: log, graph, players, command line | `616e277fd778557cfe862882e987765210c741c0b5616514e493e4de8124e508` |

### Beta 1.7.3 server-simulation known gaps closed (105 to 112 runs)

Seven more frozen cases reach the 12 known gaps that the 105 cases left. They needed setups that no
earlier script could write: another view distance, the login check, the game's own start and a second
start on the same world.

- All server branches: `11,035 / 12,653 (87.2%)` -> **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** raw,
  `11,035 / 11,674 (94.5%)` -> **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,546 / 11,663 (99.0%)<!-- /worldline:value -->** reachable (lockstep cases alone).
- Simulation branches: `8,114 / 8,232 (98.6%)` -> **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,227 / 8,232 (99.9%)<!-- /worldline:value -->** reachable.
- With the frozen save cases and the external-server protocol cases: `11,286` -> **<!-- worldline:value account.b173.server.tested -->11,658<!-- /worldline:value --> / <!-- worldline:value account.b173.server.total -->12,653<!-- /worldline:value -->**, or
  **<!-- worldline:value account.b173.server.tested_pct -->100.0%<!-- /worldline:value -->** of the reachable branches.
- Known gaps (`rare-state`): `12` -> **<!-- worldline:value account.b173.server.rare_state -->0<!-- /worldline:value -->**.

| Case | Ticks | `observe-every` | Targets | Trace sha256 |
| --- | ---: | ---: | --- | --- |
| `mp-own-start-tail` | 40 | 10 | The game's own start with the properties it writes itself: no address, no seed, login check on | `872e515aa6b626ac99cd24cca03c499618c34ace4b3eaa1817a3fe43ad4e0194` |
| `mp-second-start-tail` | 60 | 5 | A server that starts again on its saved world, where animals are drawn before any new land is made; then a player travels past the old border | `aa40c36a0a7b962b633bfb3f099ec022887875d363eb3ebe23b5053775e2b9b4` |
| `mp-login-check-tail` | 80 | 5 | A server that checks every login: two players it lets in, one the service does not know, one who comes while the service fails | `9eb4f8f7d94f9ec1c9ef08441e80aad86fc5e118648a659cccfb39e7125a7bfc` |
| `mp-view-distance-low-tail` | 1 | 1 | View distance 2: the server refuses to start | `e42d1424edbb75b26847fdae07aee98eb89d7e01bc4126b6d9d11bded70ddd88` |
| `mp-view-distance-high-tail` | 1 | 1 | View distance 16: the server refuses to start | `4bf2f4cbde7d9fc7f18b5e21a20c9f0dc71674693aec2de53eb7f74325768653` |
| `mp-nether-start-on-lava-tail` | 20 | 5 | A new Nether whose search for a start point crosses ground it already planted and finds lava there | `42fecaf7c44776bf83ad3a5a793e439e79ff572cfe47dc1272f34bbe6c86f087` |
| `mp-squid-no-sway-tail` | 60 | 5 | A squid whose first two draws are both exactly zero, so it drifts straight along z. The seed was worked back from the two draws | `d76597ad690bbce248695094f0800ecf6b90d1220440cd26c0abe723fa25c080` |

### Beta 1.7.3 server-simulation last gaps (98 to 105 runs)

Seven more frozen cases aim at the 73 known gaps that the 98 cases left. Each matched 4/4 between the
official JAR and its mapped twin, and no earlier hash changed.

- All server branches: `11,017 / 12,653 (87.1%)` -> **11,035 / 12,653 (87.2%)** raw,
  `11,017 / 11,674 (94.4%)` -> **11,035 / 11,674 (94.5%)** reachable (lockstep cases alone).
- Simulation branches: `8,102 / 8,232 (98.4%)` -> **8,114 / 8,232 (98.6%)** reachable.
- With the frozen save cases and the external-server protocol cases: `11,269` -> **11,286 / 12,653**, or
  **96.7%** of the reachable branches.
- Known gaps (`rare-state`): `73` -> **12**. The cases close part of them. The rest moved
  to another category after their code was read again.
- The branches that remain are listed one by one, with a reason, in the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

| Case | Ticks | `observe-every` | Targets | Trace sha256 |
| --- | ---: | ---: | --- | --- |
| `mp-rare-terrain-tail` | 40 | 20 | Ground the generator seldom meets, laid before its chunk is planted: a taiga platform whose trees would touch the top of the world, columns with no ground in the coldest land, wet warm land that reaches the steepest terrain | `b9503d31c6844085b8e311ff46c045967d687834b9b9eb78a642018ce803f60e` |
| `mp-snow-on-the-roof-tail` | 40 | 20 | Cold land planted under a dirt roof near the top of the world, so that snow looks at columns whose highest block is the last one, or that have no block at all | `5590da213548fdd255f5c14fe482a9e3e0bbc24957dee406895ce2e4962f8962` |
| `mp-saved-oddities-tail` | 120 | 10 | Things only an edited save holds: a stack of a hundred moved into a chest cart, a dispenser with an empty stack, a chest and a moving piston that each stand where the other should, a player in the Nether who clicks a bed | `8b64527614d61d9e5397fd4fbb6be88defed3004d29c044a08c0f03626992300` |
| `mp-near-misses-tail` | 500 | 10 | Small coincidences: a crafted tool clicked with one like it held, a dye with more of it, arrows that enter a boat at its side and leave below, ghasts that fire at players who stand in one another, a wet wolf whose prey leaves | `59baeeb389777d55aeaf95d14297326c1a1c0d36e148af3832acc5af5e2c8533` |
| `mp-bolt-left-alone-tail` | 168 | 20 | A bolt whose only near player leaves, so that the ground under it unloads before it strikes again | `a0c623fbc0b2adda19102061ca373141e953893644d85697ea1af984814fc977` |
| `mp-monster-by-the-bed-tail` | 356 | 20 | Forty sleepers in glass cells with one free cell beside each bed: a monster that starts where its path already ends has nowhere to walk | `201d595eab5b51a2967c53182e1ed935fe53037b005e5353e1a54b5d8cf14eff` |
| `mp-squid-straight-turn-tail` | 363 | 20 | Squid out of the water draw a new direction every tick, and the one that draws straight along z gets water at once and keeps it | `1855178c5a50a77e1d8284e8d8e0d0bff5fe881987241b297e4c4b23092f8370` |

### Beta 1.7.3 server-simulation tail (66-run BEFORE vs 82-run AFTER)

Sixteen additional frozen Beta 1.7.3 vanilla lockstep cases (`4/4` official/mapped match, `0` diffs
across all `66` pre-existing `.sha256` files, using `animals`, `fill`, and `pfill` where compact)
plus expanded mechanical bytecode dead-code proofs in `census/unreachable/` (`2,252` rows in
`census/unreachable/unreachable.tsv` across all 4 official JARs, 647 dead simulation branches +
4 separate `nonterm-branch` guards in `b1.7.3/server`, `0` runtime JaCoCo conflicts) move
official-JAR coverage as follows:

- Simulation branches (raw): `7,828 / 8,879 (88.2%)` -> **8,068 / 8,879 (90.9%)** (`+240`, `+2.7pp`)
- Simulation branches (reachable, incl. 4 nonterm): `7,828 / 8,375 (93.5%)` -> **8,068 / 8,232 (98.0%)** (`+4.5pp`, `504` -> 647 deadB in `unreachable.tsv`, `547` -> 164 remaining)
- Simulation branches (reachable, excl. 4 nonterm): `7,828 / 8,371 (93.5%)` -> **8,068 / 8,228 (98.1%)** (`98.06%`, `543` -> `160` remaining)
- All official server (`coverage.tsv`, 82 cases): 2,709 / 3,288 (82.4%) methods (2,709 / 3,125 (86.7%) reachable), 110,277 / 125,680 (87.7%) instructions, 10,701 / 12,653 (84.6%) raw / 10,701 / 11,674 (91.7%) reachable branches
- `evidence/b1.7.3/vanilla/server-simulation/PIN` resealed (`evidence.sha256=50c2b51376fe6181626e6909b5c3bf696c8731e879ccbdb28747c1280503fe57`) with raised coverage floors (`methods 81 -> 82`, `instructions 86 -> 87`, `branches 81 -> 84`), legacy-prefix dropped, and fresh `receipts/seal.properties`.

| Case | Ticks | `observe-every` | Targets | Trace sha256 |
| --- | ---: | ---: | --- | --- |
| `mp-bud-blocks-tail` | 320 | 1 | synchronous piston BUD button/lever orientation, redstone indirect-power matrices, door/repeater/rail/sign/ore/cake/dispenser/snow/stairs/slab/jukebox edges | `5acd5bde89003f4f66479327a38b002b15ab92ad5c4fa6ae1ac448abecec0332` |
| `mp-console-admin-tail` | 195 | 1 | `ConsoleCommandHandler` command matrix (`help`, `stop`, `save-*`, `list`, `say`, `tell`, `give`, `tp`, `op`/`deop`, `kick`, `ban`/`pardon`, `ban-ip`/`pardon-ip`, `whitelist`, `time`, unknown/bad args), `ServerConfigurationManager`, `NetServerHandler` | `cba29bae687f43645bf107e94368915c60e3364f49b0019fdc411ee40e6b3caa` |
| `mp-containers-items-tail` | 280 | 5 | `Container` drop/shift-click/merge/overflow/swap, `TileEntityFurnace` fuels and smelting, `ContainerWorkbench`, `SlotArmor`, `InventoryLargeChest`, `TileEntityDispenser`, tools/buckets/items | `735b44134fb552d33a3b5b46b5ba1a9f2bec8760866b8c7be7a5155821770de3` |
| `mp-deep-tail` | 340 | 20 | button/lever wall orientations, caged pressure-plate ticks, snow/torch/mushroom/sapling random ticks, deep block/worldgen tail | `71b3598b299bc6d30076b84b63901f61f129d103c063757b23345c107c117e76` |
| `mp-mobs-player-sleep-tail` | 420 | 20 | wolf pack aggro/taming/water/obstructed-teleport, skeleton vs creeper, beds, On-A-Rail, underwater dig, ladder climb/sneak, full-inventory arrow pickup | `a81e4592f83b5813d3d8fea201d55385659d53dbfcfc3707aa642509c7425836` |
| `mp-nether-teleporter-tail` | 280 | 20 | `Teleporter` narrow-pass and clamped-Y portal placement, Nether travel alignment, `EntityFireball` multi-entity hit and reflection | `f65dcb538d8d3f1af2567f3816f26c1eb38b29575f9049cf42c5f1f7b488ad93` |
| `mp-pistons-fire-fluid-tail` | 280 | 1 | `BlockPistonBase`/`BlockPistonMoving` chest/arrow interactions, open-sky rain wool fire spread, piston-pushed stone under scheduled fire, `BlockFluid` | `a6daea8d59bb81df35a883df786226d7df3547ee62769311be30512dbb61a6e6` |
| `mp-sim-batch24-tail` | 200 | 40 | fire-target placement (`BlockCactus`/`Cake`/`Flower`/`Pumpkin`), `ChunkCache` `y=0`/`y=127` pathfinding, snowball raytraces on button/lever, projectile/fish pitch/yaw edges | `4eacff8f2e758cab35c4176a6a21d29a4dcf52658a75c38d002751d685726e0a` |
| `mp-sim-edge-tail` | 310 | 40 | snowball vs `BlockPistonMoving` (`id=0`/`36`/null TE), NBT `EntityGhast` `EntityFlying` ground/motion edges, unloaded-chunk border `BlockLog`/`BlockLeaves` checks | `006709e173ba8e78b837b50fa09131ec6d3b935a25f08fe27be82ba32dd6a391` |
| `mp-sim-final-tail` | 380 | 40 | stacked-cow snowball/egg multi-hit, hooked-sheep death before fishing reel, falling water and vertical piston, `World.checkIfAABBIsClear` same-tick smash/place | `285dcc6b14a08933cefc4f29b5c9a17404304440ae3c3024f83d7f4b1fcd2ac4` |
| `mp-sim-peaceful-tail` | 210 | 30 | peaceful sleep, partial item pickup, full-inventory arrow pickup, post-invulnerability ladder knockback (`EntityPlayer`/`EntityLiving`), `y=0`/`y=127` lighting | `7c5139622bb6d20eaca3d2cface63e86f499aae7e9be14c8dc03859585ee386c` |
| `mp-sim-tierb-tail` | 260 | 40 | burning cow lightning strike (`Entity.onStruckByLightning`), piston-under-fire and rain-over-tall-grass `BlockFire` edge ticks | `e51dc94adad3f67522879a42d7fbfc2f0cb24b59d4150f02ebc752b9e31d082f` |
| `mp-spawner-sleep-tail` | 380 | 40 | `SpawnerAnimals` (`mobs 1`, `animals 0`), `performSleepSpawning` path/dy edges, double `/save-all` `Chunk.needsSaving`, PigZombie/Giant/Slime mob spawners | `73ad13bfacbd4642f3652768f65a9d6d1381e7596ebf8116b90fc055e38b2c59` |
| `mp-vehicles-proj-fish-tail` | 1340 | 40 | double-TNT boat/cart/painting damage, far chest-cart, passenger death in boat and minecart, furnace-cart reverse and collisions, powered rail air | `f07d48b6fe14179d9e96d46bb06e4a2ae06676d994ead7073ca4b92930a0c775` |
| `mp-world-border-tail` | 240 | 40 | `FallingSand` `blockID==0`, underground ambient cave sound, `BlockSand` unloaded-radius fall, `-X`/`-Z` `ChunkProviderServer` chunk loads, `MetadataChunkBlock` `y=0` | `0ff78addf02e46eff9e52da5cb1bcc06c0cbde606cd35ac09ab23f8ddb7e2df8` |
| `mp-world-nbt-chunk-tail` | 240 | 20 | NBT mob spawners (Slime, PigZombie, Ghast, Pig at `y=0`, Giant), sticky piston facing Block 36 + Chest TE, arrows into `BlockPistonMoving`, NBT motion-Y into water | `941b1cd4c91e109024812f82fa9fd9e4cc4f56cb04b87e8fcf0823d434ee877e` |

#### Remaining 164 uncovered reachable simulation branches (branch-by-branch)

This list is that of the 82-case round. The [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) is current.

Across all `82` frozen cases on the official Beta 1.7.3 server JAR, `164` ledger-reachable
simulation branches remain uncovered across `44` classes (`163` rows below, because
`Entity.isEntityAlive @4` accounts for `2/2` branches; `160` excluding the `4` `nonterm-branch`
guards in `World.canExistingBlockSeeTheSky`):

| Class (obf) | Subsystem | Method | PC | Missed | Reason |
| --- | --- | --- | ---: | ---: | --- |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@4` | 1/2 | ±32M XZ border guard (x < -32M); chunk past border hangs lighting drain |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@11` | 1/2 | ±32M XZ border guard (z < -32M); chunk past border hangs lighting drain |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@18` | 1/2 | ±32M XZ border guard (x >= 32M); chunk past border hangs lighting drain |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@25` | 1/2 | ±32M XZ border guard (z >= 32M); chunk past border hangs lighting drain |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@31` | 1/2 | y < 0 guard; only reached if a caller passes y < 0 directly to setBlockMetadata |
| `World` (`dj`) | `world` | `setBlockMetadata` (`d(IIII)Z`) | `@40` | 1/2 | y >= 128 guard; only reached if a caller passes y >= 128 directly to setBlockMetadata |
| `World` (`dj`) | `world` | `getBlockLightValue_do` (`a(IIIZ)I`) | `@4` | 1/2 | ±32M XZ border guard (x < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getBlockLightValue_do` (`a(IIIZ)I`) | `@11` | 1/2 | ±32M XZ border guard (z < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getBlockLightValue_do` (`a(IIIZ)I`) | `@18` | 1/2 | ±32M XZ border guard (x >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getBlockLightValue_do` (`a(IIIZ)I`) | `@25` | 1/2 | ±32M XZ border guard (z >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getSavedLightValue` (`a(Lco;III)I`) | `@31` | 1/2 | ±32M XZ border guard (x < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getSavedLightValue` (`a(Lco;III)I`) | `@39` | 1/2 | ±32M XZ border guard (z < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getSavedLightValue` (`a(Lco;III)I`) | `@46` | 1/2 | ±32M XZ border guard (x >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `getSavedLightValue` (`a(Lco;III)I`) | `@54` | 1/2 | ±32M XZ border guard (z >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `setLightValue` (`b(Lco;IIII)V`) | `@4` | 1/2 | ±32M XZ border guard (x < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `setLightValue` (`b(Lco;IIII)V`) | `@12` | 1/2 | ±32M XZ border guard (z < -32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `setLightValue` (`b(Lco;IIII)V`) | `@19` | 1/2 | ±32M XZ border guard (x >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `setLightValue` (`b(Lco;IIII)V`) | `@27` | 1/2 | ±32M XZ border guard (z >= 32M); lighting past border never terminates |
| `World` (`dj`) | `world` | `updateEntities` (`e()V`) | `@118` | 1/2 | unloadedEntityList contains entity whose chunk is unloaded during chunk-remove check |
| `World` (`dj`) | `world` | `updateEntities` (`e()V`) | `@238` | 1/2 | entity.ridingEntity != null when ridingEntity is dead or detached mid-loop |
| `World` (`dj`) | `world` | `updateEntities` (`e()V`) | `@299` | 1/2 | loadedEntityList dead entity whose chunk is already unloaded during cleanup |
| `World` (`dj`) | `world` | `updateEntities` (`e()V`) | `@502` | 1/2 | loadedTileEntityList skips TE while blockExists(x,y,z) is false during tick |
| `World` (`dj`) | `world` | `canExistingBlockSeeTheSky` (`m(III)Z`) | `@4` | 1/2 | nonterm-branch: ±32M border guard (x < -32M; tracked separately in unreachable.tsv) |
| `World` (`dj`) | `world` | `canExistingBlockSeeTheSky` (`m(III)Z`) | `@11` | 1/2 | nonterm-branch: ±32M border guard (z < -32M; tracked separately in unreachable.tsv) |
| `World` (`dj`) | `world` | `canExistingBlockSeeTheSky` (`m(III)Z`) | `@18` | 1/2 | nonterm-branch: ±32M border guard (x >= 32M; tracked separately in unreachable.tsv) |
| `World` (`dj`) | `world` | `canExistingBlockSeeTheSky` (`m(III)Z`) | `@25` | 1/2 | nonterm-branch: ±32M border guard (z >= 32M; tracked separately in unreachable.tsv) |
| `World` (`dj`) | `world` | `updateEntityWithOptionalForce` (`a(Llq;Z)V`) | `@227` | 1/2 | Double.isInfinite(rotationPitch): Entity.readFromNBT mods rotation by 360 producing NaN first |
| `World` (`dj`) | `world` | `updateEntityWithOptionalForce` (`a(Llq;Z)V`) | `@257` | 1/2 | Double.isInfinite(rotationYaw): Entity.readFromNBT mods rotation by 360 producing NaN first |
| `World` (`dj`) | `world` | `updateEntityWithOptionalForce` (`a(Llq;Z)V`) | `@455` | 1/2 | ridingEntity.riddenByEntity != entity desync guard during forced update |
| `World` (`dj`) | `world` | `func_28099_a` (`a(Lba;Lba;ZZ)Lnh;`) | `@238` | 1/2 | rayTraceBlocks_do: Double.isNaN(vec2.xCoord) guard (only reachable from NaN ray end) |
| `World` (`dj`) | `world` | `func_28099_a` (`a(Lba;Lba;ZZ)Lnh;`) | `@258` | 1/2 | rayTraceBlocks_do: Double.isNaN(vec2.zCoord) guard (only reachable from NaN ray end) |
| `World` (`dj`) | `world` | `func_484_a` (`a(Lco;IIIIIIZ)V`) | `@31` | 1/2 | scheduleLightingUpdate_do recursion depth guard (lightingUpdatesCounter >= 50) |
| `World` (`dj`) | `world` | `func_484_a` (`a(Lco;IIIIIIZ)V`) | `@93` | 1/2 | scheduleLightingUpdate_do queue cap (> 1,000,000 updates abort) |
| `World` (`dj`) | `world` | `removePlayer` (`f(Llq;)V`) | `@43` | 1/2 | entity.addedToChunk == false on player removal (players are always added on join) |
| `World` (`dj`) | `world` | `removePlayer` (`f(Llq;)V`) | `@52` | 1/2 | chunkExists(chunkX, chunkZ) == false on player removal (player chunk stays loaded) |
| `World` (`dj`) | `world` | `neighborLightPropagationChanged` (`a(Lco;IIII)V`) | `@14` | 1/2 | worldProvider.hasNoSky && type == EnumSkyBlock.Sky early return in Nether |
| `World` (`dj`) | `world` | `func_31047_a` (`a(Ljava/util/Collection;)V`) | `@4` | 1/2 | addTileEntity called while scanningTileEntities == true (WorldServer chunkLoadOverride is false) |
| `World` (`dj`) | `world` | `checkIfAABBIsClear` (`a(Lcz;)Z`) | `@36` | 1/2 | entity inside AABB has !isDead && preventEntitySpawning == false race on same tick |
| `World` (`dj`) | `world` | `TickUpdates` (`a(Z)Z`) | `@18` | 1/2 | scheduledTickTreeSet.size() != scheduledTickSet.size() corruption assertion guard |
| `World` (`dj`) | `world` | `getEntitiesWithinAABB` (`a(Ljava/lang/Class;Lcz;)Ljava/util/List;`) | `@105` | 1/2 | chunkExists(cx, cz) == false while iterating AABB chunk bounds |
| `World` (`dj`) | `world` | `updateTileEntityChunkAndDoNothing` (`b(IIILjh;)V`) | `@7` | 1/2 | blockExists(x, y, z) == false when TileEntity marks chunk dirty |
| `World` (`dj`) | `world` | `setBlockMetadataWithNotify` (`c(IIII)V`) | `@9` | 1/2 | setBlockMetadata returns false (unchanged meta) on a caller that passed current meta |
| `World` (`dj`) | `world` | `getIsAnyLiquid` (`c(Lcz;)Z`) | `@76` | 1/2 | aabb.minY < 0.0D branch when testing liquid overlap below y=0 |
| `World` (`dj`) | `world` | `getChunkData` (`c(IIIIII)[B`) | `@60` | 1/2 | sub-chunk ySize < 128 offset calculation (server Packet51 uses full height or nibble slice) |
| `World` (`dj`) | `world` | `playNoteAt` (`d(IIIII)V`) | `@11` | 1/2 | world.getBlockId(x, y, z) <= 0 when dispatching queued note/piston block event |
| `World` (`dj`) | `world` | `func_6156_d` (`f()Z`) | `@6` | 1/2 | updatingLighting recursion cap (>= 50 nested lighting drains) |
| `World` (`dj`) | `world` | `tick` (`h()V`) | `@25` | 1/2 | getWorldTime() < 0L wrap/corrupt-save guard during tick |
| `World` (`dj`) | `world` | `doRandomUpdateTicks` (`j()V`) | `@401` | 1/2 | lighting/snow random-tick chunk ambient sound cave-check rare roll |
| `Entity` (`lq`) | `entity` | `updateRidden` (`E()V`) | `@39` | 1/2 | ridingEntity.isDead == true during passenger updateRidden (requires non-player rider dead-mount race) |
| `Entity` (`lq`) | `entity` | `updateRidden` (`E()V`) | `@160` | 1/2 | entityRiderYawDelta >= 180.0D wrap while riding entity with >180 deg single-tick pitch/yaw delta |
| `Entity` (`lq`) | `entity` | `updateRidden` (`E()V`) | `@186` | 1/2 | entityRiderYawDelta < -180.0D wrap while riding entity with <-180 deg single-tick pitch/yaw delta |
| `Entity` (`lq`) | `entity` | `updateRidden` (`E()V`) | `@258` | 1/2 | entityRiderPitchDelta clamp > 10.0F during updateRidden |
| `Entity` (`lq`) | `entity` | `isEntityAlive` (`T()Z`) | `@4` | 2/2 | 2/2: Entity.isEntityAlive() is overridden by EntityLiving; base Entity implementation is never called on non-living entities |
| `Entity` (`lq`) | `entity` | `onEntityUpdate` (`R()V`) | `@14` | 1/2 | ridingEntity != null && ridingEntity.isDead check at start of onEntityUpdate |
| `Entity` (`lq`) | `entity` | `moveEntity` (`a(DDD)V`) | `@669` | 1/2 | moveEntity step-up axis collision tie when sneaking/stepping over exact boundary |
| `Entity` (`lq`) | `entity` | `mountEntity` (`b(Llq;)V`) | `@18` | 1/2 | mountEntity(null) while ridingEntity == null (already unmounted) |
| `Entity` (`lq`) | `entity` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@4` | 1/2 | Entity.equals(Object) called with non-Entity object (collections only compare Entity instances) |
| `Entity` (`lq`) | `entity` | `func_28005_g` (`g(DDD)Z`) | `@225` | 1/2 | pushOutOfBlocks: minimum escape distance tie on -X face (direction == 0) |
| `ChunkCache` (`dd`) | `world` | `a` (`a(III)I`) | `@37` | 1/2 | getBlockId: cx < 0 out-of-cache-bounds guard (pathfinder stays inside cached bounds) |
| `ChunkCache` (`dd`) | `world` | `a` (`a(III)I`) | `@47` | 1/2 | getBlockId: cx >= chunkArray.length out-of-cache-bounds guard |
| `ChunkCache` (`dd`) | `world` | `a` (`a(III)I`) | `@52` | 1/2 | getBlockId: cz < 0 out-of-cache-bounds guard |
| `ChunkCache` (`dd`) | `world` | `a` (`a(III)I`) | `@65` | 1/2 | getBlockId: cz >= chunkArray[cx].length out-of-cache-bounds guard |
| `ChunkCache` (`dd`) | `world` | `a` (`a(III)I`) | `@84` | 1/2 | getBlockId: chunkArray[cx][cz] == null (unloaded chunk inside pathfinder cache) |
| `ChunkCache` (`dd`) | `world` | `c` (`c(III)I`) | `@1` | 1/2 | getBlockMetadata: y < 0 guard during pathfinder door/material query at y=0 |
| `ChunkCache` (`dd`) | `world` | `c` (`c(III)I`) | `@10` | 1/2 | getBlockMetadata: y >= 128 guard during pathfinder door/material query at y=127 |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@298` | 1/2 | bobber.isDead / angler dead check when hooked entity dies on exact bobber tick |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@408` | 1/2 | raytrace hit entity == angler while ticksInAir >= 5 (angler is skipped for first 5 ticks) |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@999` | 1/2 | rotationPitch - prevRotationPitch < -180.0F wrap (pitch stays in [-90, 90]) |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@1028` | 1/2 | rotationPitch - prevRotationPitch >= 180.0F wrap (pitch stays in [-90, 90]) |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@1057` | 1/2 | rotationYaw - prevRotationYaw < -180.0F wrap during bobber flight |
| `EntityFish` (`hq`) | `entity` | `m_` (`m_()V`) | `@1086` | 1/2 | rotationYaw - prevRotationYaw >= 180.0F wrap during bobber flight |
| `EntityWolf` (`eh`) | `entity` | `a` (`a(Llq;I)Z`) | `@219` | 1/2 | attackEntityFrom: untamed wolf pack aggro when shooter is non-player EntityArrow/mob |
| `EntityWolf` (`eh`) | `entity` | `a` (`a(Llq;I)Z`) | `@236` | 1/2 | attackEntityFrom: skip self/already-targeted/tamed wolf in pack-aggro loop |
| `EntityWolf` (`eh`) | `entity` | `setPathEntity` (`c(Llq;F)V`) | `@20` | 1/2 | f <= 12.0F early return when owner is within follow radius |
| `EntityWolf` (`eh`) | `entity` | `setPathEntity` (`c(Llq;F)V`) | `@169` | 1/2 | 5x5 owner-teleport scan exhausts all 25 slots without finding a safe 2-high standable cell |
| `EntityWolf` (`eh`) | `entity` | `a` (`a(Lem;)Z`) | `@221` | 1/2 | interact: food stackSize > 0 after decrement (porkchop maxStackSize == 1 in Beta 1.7.3) |
| `EntityWolf` (`eh`) | `entity` | `c_` (`c_()V`) | `@29` | 1/2 | updatePlayerActionState: tamed wolf ridingEntity != null guard |
| `EntityMinecart` (`pr`) | `entity` | `a` (`a(II)Lfy;`) | `@6` | 1/2 | decrStackSize(slot, count) on empty storage-minecart slot (Container checks non-null first) |
| `EntityMinecart` (`pr`) | `entity` | `a` (`a(ILfy;)V`) | `@19` | 1/2 | setInventorySlotContents: stackSize > getInventoryStackLimit() clamp (64 == max stack size) |
| `EntityMinecart` (`pr`) | `entity` | `a` (`a(Lem;)Z`) | `@83` | 1/2 | interact: minecartType == 0 when riddenByEntity != null && riddenByEntity != player |
| `EntityMinecart` (`pr`) | `entity` | `l_` (`l_()Z`) | `@4` | 1/2 | canBeCollidedWith() called while isDead == true (collision query on same tick as smash) |
| `EntityMinecart` (`pr`) | `entity` | `m_` (`m_()V`) | `@1581` | 1/2 | onUpdate: pushX/pushZ furnace-minecart derailment null rail-pos branch |
| `Chunk` (`hi`) | `chunk` | `func_353_b` (`b()V`) | `@36` | 1/2 | generateSkylightMap: y <= 0 bottom-of-world column loop exit (bedrock at y=0 blocks skylight) |
| `Chunk` (`hi`) | `chunk` | `func_353_b` (`b()V`) | `@157` | 1/2 | generateSkylightMap: skylight loop breaks at y <= 0 (bedrock at y=0 stops loop first) |
| `Chunk` (`hi`) | `chunk` | `addTileEntity` (`a(Ljh;)V`) | `@45` | 1/2 | addTileEntity when block at (x,y,z) is not an instanceof BlockContainer |
| `Chunk` (`hi`) | `chunk` | `removeChunkBlockTileEntity` (`e(III)V`) | `@16` | 1/2 | removeChunkBlockTileEntity while isChunkLoaded == false |
| `ChunkPosition` (`oa`) | `chunk` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@4` | 1/2 | equals(Object) with non-ChunkPosition argument (Explosion HashSet only stores ChunkPosition) |
| `ChunkPosition` (`oa`) | `chunk` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@20` | 1/2 | equals hash collision with differing x coordinate |
| `ChunkPosition` (`oa`) | `chunk` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@31` | 1/2 | equals hash collision with same x, differing y coordinate |
| `ChunkPosition` (`oa`) | `chunk` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@42` | 1/2 | equals hash collision with same x and y, differing z coordinate |
| `EntityEgg` (`nu`) | `entity` | `m_` (`m_()V`) | `@822` | 1/2 | rotationPitch - prevRotationPitch < -180.0F wrap (pitch stays in [-90, 90]; unregistered in EntityList) |
| `EntityEgg` (`nu`) | `entity` | `m_` (`m_()V`) | `@851` | 1/2 | rotationPitch - prevRotationPitch >= 180.0F wrap (pitch stays in [-90, 90]; unregistered in EntityList) |
| `EntityEgg` (`nu`) | `entity` | `m_` (`m_()V`) | `@880` | 1/2 | rotationYaw - prevRotationYaw < -180.0F wrap (motionX/Z decay positively; unregistered in EntityList) |
| `EntityEgg` (`nu`) | `entity` | `m_` (`m_()V`) | `@909` | 1/2 | rotationYaw - prevRotationYaw >= 180.0F wrap (motionX/Z decay positively; unregistered in EntityList) |
| `EntityPlayerMP` (`dl`) | `entity` | `onUpdateEntity` (`a(Z)V`) | `@128` | 1/2 | send-queue chunk packet null/empty guard under active ChunkCoordIntPair streaming |
| `EntityPlayerMP` (`dl`) | `entity` | `onUpdateEntity` (`a(Z)V`) | `@336` | 1/2 | inPortal == true && ridingEntity != null auto-dismount race before portal transfer |
| `EntityPlayerMP` (`dl`) | `entity` | `<init>` (`<init>(Lnet/minecraft/server/MinecraftServer;Ldj;Ljava/lang/String;Lpu;)V`) | `@118` | 1/2 | spawn-search loop terminates when spawn cell is non-solid without stepping Y |
| `EntityPlayerMP` (`dl`) | `entity` | `b` (`b(Llq;I)V`) | `@4` | 1/2 | onItemPickup(entity, count) with entity.isDead == true (EntityPlayer.onLivingUpdate filters !isDead before calling collide) |
| `MCHash` (`go`) | `entity` | `addKey` (`a(ILjava/lang/Object;)V`) | `@36` | 1/2 | bucket chain scan hits existing key on non-head entry in same hash bucket |
| `MCHash` (`go`) | `entity` | `containsItem` (`b(I)Z`) | `@5` | 1/2 | containsItem(id) returns false/true dual (only called on one polarity in entity tracker) |
| `MCHash` (`go`) | `entity` | `lookupEntry` (`c(I)Log;`) | `@29` | 1/2 | bucket chain traversal skips non-matching entry before finding target id |
| `MCHash` (`go`) | `entity` | `grow` (`h(I)V`) | `@11` | 1/2 | table length == MAXIMUM_CAPACITY (1 << 30) cap guard during resize |
| `NextTickListEntry` (`ki`) | `world` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@4` | 1/2 | equals(Object) with non-NextTickListEntry argument (World sets only hold NextTickListEntry) |
| `NextTickListEntry` (`ki`) | `world` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@31` | 1/2 | hash-bucket collision with same xCoord, differing yCoord |
| `NextTickListEntry` (`ki`) | `world` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@42` | 1/2 | hash-bucket collision with same x/yCoord, differing zCoord |
| `NextTickListEntry` (`ki`) | `world` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@53` | 1/2 | hash-bucket collision with same x/y/zCoord, differing blockID |
| `PathPoint` (`d`) | `entity` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@4` | 1/2 | equals(Object) with non-PathPoint argument (PathFinder only compares PathPoint) |
| `PathPoint` (`d`) | `entity` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@31` | 1/2 | equals comparison with differing xCoord |
| `PathPoint` (`d`) | `entity` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@42` | 1/2 | equals comparison with same xCoord, differing yCoord |
| `PathPoint` (`d`) | `entity` | `equals` (`equals(Ljava/lang/Object;)Z`) | `@53` | 1/2 | equals comparison with same x/yCoord, differing zCoord |
| `WorldGenTaiga1` (`jt`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@47` | 1/2 | y < 1 guard (BlockSapling only constructs WorldGenTaiga2; Taiga1 is worldgen-only where terrain y in [56, 110]) |
| `WorldGenTaiga1` (`jt`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@60` | 1/2 | y + height + 1 > 128 guard (worldgen-only Taiga surface never exceeds y=110) |
| `WorldGenTaiga1` (`jt`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@161` | 1/2 | canopy clearance loop y >= 128 guard (worldgen-only Taiga surface never nears y=128) |
| `WorldGenTaiga1` (`jt`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@258` | 1/2 | soil block != grass && != dirt rejection (worldgen-only Taiga places trees on surface grass) |
| `BlockPistonBase` (`gi`) | `block` | `a` (`a(Ldj;IIIII)V`) | `@284` | 1/2 | playBlock: retracting piston finds Block 36 with non-TileEntityPiston or mismatched TE at dist 2 |
| `BlockPistonBase` (`gi`) | `block` | `a` (`a(Ldj;IIIII)V`) | `@391` | 1/2 | playBlock: mobilityFlag != 0 && id != 33 && id != 29 (canPushBlock(..., false) already rejects mobilityFlag 1 and 2 except 29/33) |
| `BlockPistonBase` (`gi`) | `block` | `c` (`c(Ldj;III)V`) | `@15` | 1/2 | tryExtend / onBlockAdded: TileEntity check on target cell already non-null |
| `BlockSand` (`ei`) | `block` | `tryToFall` (`g(Ldj;III)V`) | `@27` | 1/2 | y < 0 guard before falling (sand cannot exist below y=0) |
| `BlockSand` (`ei`) | `block` | `tryToFall` (`g(Ldj;III)V`) | `@97` | 1/2 | instant-fall loop (unloaded +-32 block radius): y > 0 guard while stepping downward |
| `BlockSand` (`ei`) | `block` | `tryToFall` (`g(Ldj;III)V`) | `@107` | 1/2 | instant-fall loop: y > 0 check after landing at y == 0 in unloaded +-32 neighborhood |
| `EntityFireball` (`bj`) | `entity` | `m_` (`m_()V`) | `@470` | 1/2 | shootingEntity != null && hitEntity.isEntityEqual(shootingEntity) && ticksInAir < 25 |
| `EntityFireball` (`bj`) | `entity` | `m_` (`m_()V`) | `@687` | 1/2 | rotationPitch - prevRotationPitch < -180.0F wrap (pitch stays in [-90, 90]; unregistered in EntityList) |
| `EntityFireball` (`bj`) | `entity` | `m_` (`m_()V`) | `@716` | 1/2 | rotationPitch - prevRotationPitch >= 180.0F wrap (pitch stays in [-90, 90]; unregistered in EntityList) |
| `MetadataChunkBlock` (`lv`) | `world` | `func_4107_a` (`a(Ldj;)V`) | `@49` | 1/2 | volume > 32768 early abort (lighting updates cap single box volume below 32768) |
| `MetadataChunkBlock` (`lv`) | `world` | `func_4107_a` (`a(Ldj;)V`) | `@180` | 1/2 | minY < 0 clamp inside updateLight (y bounds clamped to [0, 127] by callers) |
| `MetadataChunkBlock` (`lv`) | `world` | `func_4107_a` (`a(Ldj;)V`) | `@207` | 1/2 | maxY > 127 clamp inside updateLight (y bounds clamped to [0, 127] by callers) |
| `SpawnerAnimals` (`bp`) | `spawner` | `performSpawning` (`a(Ldj;ZZ)I`) | `@400` | 1/2 | 1% Spider Jockey (EntitySkeleton mounted on EntitySpider) spawn roll |
| `SpawnerAnimals` (`bp`) | `spawner` | `func_21167_a` (`a(Lhh;Ldj;III)Z`) | `@34` | 1/2 | canCreatureTypeSpawnAtLocation: EnumCreatureType.waterCreature check when water cell has solid/non-water block above |
| `SpawnerAnimals` (`bp`) | `spawner` | `performSleepSpawning` (`a(Ldj;Ljava/util/List;)Z`) | `@426` | 1/2 | nightmare spawn path-distance check <= 2.0D with unobstructed path to bed |
| `Teleporter` (`mx`) | `world` | `createExitLocation` (`c(Ldj;Llq;)Z`) | `@142` | 1/2 | first-pass 3x4 portal search rejects candidate when d0 < 0 (open terrain succeeds on first pass) |
| `Teleporter` (`mx`) | `world` | `createExitLocation` (`c(Ldj;Llq;)Z`) | `@554` | 1/2 | fallback portal placement y-loop exits without finding solid floor (all-void Nether) |
| `Teleporter` (`mx`) | `world` | `findExitLocation` (`b(Ldj;Llq;)Z`) | `@295` | 1/2 | existing portal orientation check finds Z-aligned portal with x-1 != portal && x+1 != portal fallback |
| `BlockFire` (`pt`) | `block` | `a` (`a(Ldj;IIILjava/util/Random;)V`) | `@35` | 1/2 | updateTick: !canPlaceBlockAt(world, x, y, z) (every block removal notifies neighbors and extinguishes fire synchronously first) |
| `BlockFire` (`pt`) | `block` | `a` (`a(Ldj;IIILjava/util/Random;)V`) | `@214` | 1/2 | updateTick: !canNeighborBurn && !isBlockNormalCube(y-1) (neighbor notification removes unsupported fire before random tick) |
| `ChunkProviderGenerate` (`pk`) | `chunk` | `func_4058_a` (`a([DIIIIII)[D`) | `@365` | 1/2 | initializeNoiseField: depth noise clamp <= -1.0D under rare extreme biome/seed combination |
| `ChunkProviderGenerate` (`pk`) | `chunk` | `a` (`a(Lbl;II)V`) | `@2801` | 1/2 | populate: snow-layer placement on water/solid check at biome temperature boundary |
| `ChunkProviderServer` (`he`) | `chunk` | `a` (`a(Lbl;II)V`) | `@13` | 1/2 | populate: target chunk already populated (isTerrainPopulated == true) skip |
| `ChunkProviderServer` (`he`) | `chunk` | `a` (`a(ZLpj;)Z`) | `@44` | 1/2 | saveChunks: chunk.needsSaving(flag) == false skip during forced save-all |
| `EntityLiving` (`hl`) | `entity` | `faceEntity` (`a(Llq;FF)V`) | `@26` | 1/2 | faceEntity(Entity, float, float) called with non-EntityLiving target (only called with EntityPlayer/EntityLiving) |
| `EntityLiving` (`hl`) | `entity` | `l_` (`l_()Z`) | `@4` | 1/2 | canBeCollidedWith() called while isDead == true (same-tick collision race on dead mob) |
| `EntitySquid` (`pf`) | `entity` | `c_` (`c_()V`) | `@34` | 1/2 | updatePlayerActionState: randomMovementVecX/Y/Z reset when random.nextInt(50) == 0 && !inWater |
| `EntitySquid` (`pf`) | `entity` | `c_` (`c_()V`) | `@43` | 1/2 | updatePlayerActionState: randomMovementVec reset when randomVec == 0.0F out of water |
| `Path` (`hd`) | `entity` | `addPoint` (`a(Ld;)Ld;`) | `@4` | 1/2 | addPoint throws IllegalStateException when point.index >= 0 (already in heap) |
| `Path` (`hd`) | `entity` | `addPoint` (`a(Ld;)Ld;`) | `@26` | 1/2 | heap array doubles when count == pathPoints.length (1024 simultaneous open path nodes) |
| `WorldGenDeadBush` (`gw`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@26` | 1/2 | descend loop skips Leaves (id == 18) in Desert biome (Deserts contain no trees) |
| `WorldGenDeadBush` (`gw`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@31` | 1/2 | descend loop reaches y <= 0 (Desert terrain has bedrock/stone down to y=0) |
| `BlockBed` (`nj`) | `block` | `a` (`a(Ldj;IIILem;)Z`) | `@173` | 1/2 | blockActivated: head-part neighbor verification after Nether explosion destroys bed |
| `BlockRail` (`jj`) | `block` | `func_27032_a` (`a(Ldj;IIIIZI)Z`) | `@21` | 1/7 | Powered Rail tableswitch default case (metadata & 7 == 6 or 7; powered rail only uses 0..5) |
| `BlockSnowBlock` (`p`) | `block` | `a` (`a(Ldj;IIILjava/util/Random;)V`) | `@13` | 1/2 | updateTick: saved block light > 11 melt check (SnowBlock is not setTickOnLoad(true) in b1.7.3!) |
| `BlockTorch` (`np`) | `block` | `a` (`a(Ldj;IIILjava/util/Random;)V`) | `@19` | 1/2 | updateTick: metadata == 0 fallback (BlockTorch.onBlockAdded sets facing meta 1..5 immediately on placement) |
| `EntityBoat` (`eb`) | `entity` | `l_` (`l_()Z`) | `@4` | 1/2 | canBeCollidedWith() called while isDead == true (same-tick collision race on smashed boat) |
| `EntityCreature` (`fp`) | `entity` | `c_` (`c_()V`) | `@523` | 1/2 | updatePlayerActionState: pathToEntity == null when creature finishes wandering step |
| `EntityCreeper` (`ec`) | `entity` | `a` (`a(Llq;)V`) | `@9` | 1/2 | onDeath: damage source instanceof EntitySkeleton (drops music disc; skeleton arrow killed creeper on tick window) |
| `EntityFallingSand` (`gl`) | `entity` | `l_` (`l_()Z`) | `@4` | 1/2 | canBeCollidedWith() called while isDead == true (same-tick collision race on landed block) |
| `EntityLightningBolt` (`c`) | `entity` | `m_` (`m_()V`) | `@187` | 1/2 | onUpdate: lightningState < 0 && !world.isRemote fire-spawn check (requires difficulty >= 2; b1.7.3 server max difficulty is 1) |
| `EntityMob` (`ep`) | `entity` | `a` (`a(Llq;I)Z`) | `@22` | 1/2 | attackEntityFrom: attacker == this self-damage guard (mob never attacks itself) |
| `EntityPainting` (`kf`) | `entity` | `a` (`a(DDD)V`) | `@25` | 1/2 | moveEntity: dx*dx + dy*dy + dz*dz > 0.0D piston/explosion push on painting |
| `EntityPlayer` (`em`) | `entity` | `goToSleep` (`a(III)Lbw;`) | `@138` | 1/2 | goToSleep: nearby hostile mob check finds a hostile mob within 8x5x8 box (NOT_SAFE) |
| `EntityTNTPrimed` (`kg`) | `entity` | `l_` (`l_()Z`) | `@4` | 1/2 | canBeCollidedWith() called while isDead == true (same-tick collision race on exploded TNT) |
| `NoiseGeneratorOctaves2` (`mq`) | `chunk` | `func_4100_a` (`a([DDDIIDDDD)[D`) | `@27` | 1/2 | noise array reallocation when input buffer is too small (callers always pass exact size) |
| `WorldGenBigTree` (`fn`) | `chunk` | `func_427_a` (`a([I[I)I`) | `@76` | 1/2 | checkBlockLine: non-air/non-leaf obstruction on exact vertical axis tie |
| `WorldGenTallGrass` (`ad`) | `chunk` | `a` (`a(Ldj;Ljava/util/Random;III)Z`) | `@31` | 1/2 | descend loop reaches y <= 0 (surface terrain has solid ground above y=0) |
| `WorldProviderHell` (`nz`) | `world` | `a` (`a(II)Z`) | `@33` | 1/2 | canCoordinateBeSpawn(x, z): returns false on bedrock/non-solid Nether spawn check |

### Historical server-gaps snapshot (19-run BEFORE vs 26-run AFTER)

The tables below record the earlier server-gaps run before the setup fixes
(level.dat start, Beta 1.7.3 difficulty, the walk-away `mp-chunk-reload`, the new
`mp-thunder-lightning` strike) and before the 17-case server-simulation tail above.

Aggregate line, branch, instruction, and method totals (19-run clean BEFORE -> 26-run clean AFTER):
- Simulation branches: `7161 / 8879 (80.7%)` -> **`7288 / 8879 (82.1%)`** (`+127`, `+1.4pp`)
- Simulation lines: `11275 / 12730 (88.6%)` -> **`11503 / 12730 (90.4%)`** (`+228`, `+1.8pp`)
- Simulation instructions: `70825 / 79947 (88.6%)` -> **`72046 / 79947 (90.1%)`** (`+1221`, `+1.5pp`)
- All server branches: `9501 / 12653 (75.1%)` -> **`9657 / 12653 (76.3%)`** (`+156`, `+1.2pp`)
- All server lines: `16776 / 20951 (80.1%)` -> **`17055 / 20951 (81.4%)`** (`+279`, `+1.3pp`)
- All server instructions: `103065 / 125680 (82.0%)` -> **`104551 / 125680 (83.2%)`** (`+1486`, `+1.2pp`)
- Official methods: `2553 / 3288 (77.6%)` -> **`2597 / 3288 (79.0%)`** (`+44`, `+1.4pp`)

| Subsystem (aggregate) | Before (12-run clean) | Before (19-run clean) | After (26-run clean) | Delta vs 19-run | Methods |
| --- | --- | --- | --- | --- | --- |
| **simulation** | **6205 / 8879 (69.9%)** | **7161 / 8879 (80.7%)** | **7288 / 8879 (82.1%)** | **+127 (+1.4pp)** | **1608 / 1833** |
| world | 1049 / 1324 (79.2%) | 1082 / 1324 (81.7%) | 1101 / 1324 (83.2%) | +19 | 215 / 230 |
| block | 1662 / 2929 (56.7%) | 2181 / 2929 (74.5%) | 2226 / 2929 (76.0%) | +45 | 612 / 726 |
| entity | 1770 / 2714 (65.2%) | 2148 / 2714 (79.1%) | 2202 / 2714 (81.1%) | +54 | 575 / 627 |
| chunk | 1659 / 1798 (92.3%) | 1660 / 1798 (92.3%) | 1668 / 1798 (92.8%) | +8 | 199 / 242 |
| spawner | 65 / 114 (57.0%) | 90 / 114 (78.9%) | 91 / 114 (79.8%) | +1 | 7 / 8 |
| items | 707 / 1466 (48.2%) | 1010 / 1466 (68.9%) | 1030 / 1466 (70.3%) | +20 | 388 / 423 |
| server | 484 / 614 (78.8%) | 506 / 614 (82.4%) | 512 / 614 (83.4%) | +6 | 99 / 114 |
| other | 305 / 586 (52.0%) | 468 / 586 (79.9%) | 469 / 586 (80.0%) | +1 | 117 / 134 |
| excluded | 338 / 1108 (30.5%) | 356 / 1108 (32.1%) | 358 / 1108 (32.3%) | +2 | 385 / 784 |
| **ALL** | **8039 / 12653 (63.5%)** | **9501 / 12653 (75.1%)** | **9657 / 12653 (76.3%)** | **+156 (+1.2pp)** | **2597 / 3288** |

### Targeted server-gap classes (19-run BEFORE vs 26-run AFTER)

| Class | Subsystem | Methods | Branches (19 -> 26) | Instructions (19 -> 26) | Gap closed |
| --- | --- | --- | --- | --- | --- |
| `BlockPistonBase` | block | 17 -> 17/19 | 132 -> 149 / 205 (+17) | 1053 -> 1138 / 1240 (+85) | 6-dir moving piston & Y bounds |
| `World` | world | 130 -> 130/135 | 751 -> 768 / 940 (+17) | 5974 -> 5996 / 6341 (+22) | Y=0/127 guards, lightning, difficulty |
| `BlockPistonExtension` | block | 7 -> 9/12 | 8 -> 20 / 32 (+12) | 221 -> 443 / 480 (+222) | 6-dir bounds, collision, break/orphan |
| `EntityLightningBolt` | entity | 3 -> 3/5 | 15 -> 27 / 32 (+12) | 203 -> 311 / 322 (+108) | Real thunder bolt, fire, mob strike |
| `BlockPistonMoving` | block | 11 -> 13/17 | 16 -> 27 / 38 (+11) | 209 -> 354 / 367 (+145) | 2-tick window, raytrace, TNT drop |
| `EntityMinecart` | entity | 25 -> 26/26 | 233 -> 241 / 292 (+8) | 2789 -> 2862 / 3158 (+73) | `readEntityFromNBT` (all 3 types) |
| `TileEntityFurnace` | items | 12 -> 13/15 | 46 -> 53 / 92 (+7) | 309 -> 378 / 559 (+69) | `readFromNBT` chunk reload |
| `Entity` | entity | 67 -> 69/71 | 289 -> 296 / 344 (+7) | 3120 -> 3152 / 3381 (+32) | Void `kill`, `onStruckByLightning`, NBT |
| `Chunk` | chunk | 35 -> 35/36 | 175 -> 182 / 204 (+7) | 1795 -> 1809 / 1854 (+14) | Unload/reload, y=0/127 entity slices |
| `EntityArrow` | entity | 8 -> 9/9 | 56 -> 61 / 70 (+5) | 1215 -> 1301 / 1325 (+86) | `readEntityFromNBT` chunk reload |
| `EntityPainting` | entity | 9 -> 10/13 | 60 -> 65 / 78 (+5) | 570 -> 626 / 713 (+56) | `readEntityFromNBT` chunk reload |
| `NetServerHandler` | server | 25 -> 25/28 | 181 -> 186 / 226 (+5) | 1917 -> 1938 / 2099 (+21) | y=128 placement cap & edge actions |
| `TileEntityDispenser` | items | 10 -> 11/11 | 18 -> 22 / 32 (+4) | 179 -> 226 / 257 (+47) | `readFromNBT` chunk reload |
| `EntityWolf` | entity | 31 -> 32/32 | 167 -> 171 / 220 (+4) | 1099 -> 1135 / 1297 (+36) | `readEntityFromNBT` (tamed + untamed) |
| `EntityCreeper` | entity | 12 -> 14/15 | 24 -> 27 / 48 (+3) | 175 -> 215 / 294 (+40) | `onStruckByLightning`, `getPowered`, 6F |
| `TileEntitySign` | items | 5 -> 6/6 | 2 -> 5 / 6 (+3) | 96 -> 133 / 144 (+37) | `readFromNBT` chunk reload |
| `EntityPlayer` | entity | 44 -> 44/59 | 213 -> 216 / 264 (+3) | 1734 -> 1742 / 2051 (+8) | Difficulty 0/1/3 scaling + peaceful regen |
| `EntityPig` | entity | 11 -> 13/13 | 13 -> 15 / 20 (+2) | 92 -> 137 / 147 (+45) | `onStruckByLightning` -> PigZombie + NBT |
| `TileEntityNote` | items | 4 -> 5/5 | 9 -> 11 / 14 (+2) | 78 -> 94 / 101 (+16) | `readFromNBT` chunk reload |
| `TileEntityPiston` | items | 10 -> 13/13 | 18 -> 19 / 22 (+1) | 288 -> 326 / 328 (+38) | `readFromNBT` + 6-dir `updatePushedObjects` |
| `TileEntityRecordPlayer` | items | 2 -> 3/3 | 1 -> 2 / 2 (+1) | 10 -> 24 / 24 (+14) | `readFromNBT` chunk reload |
| `EntityMob` / `EntityGhast` | entity | 10/10, 12/12 | 29/34 (+1), 49/54 (+1) | 201/201 (+2), 568/580 (+2) | Peaceful (`difficulty==0`) despawn |
| `EntityLiving` | entity | 47 -> 48/49 | 230 -> 230 / 260 (0) | 2267 -> 2273 / 2554 (+6) | Void `kill()` (`y < -64`) |
| `EntityItem` / `Snowball` / `TNT` / `Boat` / mobs | entity | +14 methods | +3 branches | +139 instructions | `readEntityFromNBT` chunk reload |

### Remaining uncovered gaps and concrete reasons

Of the 1,591 remaining missed simulation branches across the official server JAR (down from 1,718
before the 7 gap-closing scripts), the dominant share consists of client-only rendering methods
retained in the server JAR, `singleplayerWorld` client interpolation blocks, or defensive/rare
guards:

- **Client-only `getBlockTextureFromSide*` methods in the server JAR** (~140+ branches never
  called by dedicated servers): `BlockPumpkin` (29/29 remaining — 100% of server logic is
  covered), `BlockPistonBase` (20), `BlockBed` (16), `BlockDoor` (14), `BlockStep` (12),
  `BlockRail` (8), `BlockPistonExtension` (8), `BlockLog` (8), `BlockCake` (8),
  `BlockRedstoneRepeater` (6), `BlockFarmland` (6), `BlockDispenser` (3), `BlockChest` (3).
- **`World` (172 missed, down from 189)**: primarily out-of-world XZ bounds guards
  (`x/z < -32000000 || >= 32000000`) and remaining unchecked Y/light paths across `setBlock*`,
  `getBlockLightValue_do`, `setLightValue`, `getSavedLightValue`, and `canExistingBlockSeeTheSky`,
  loading an existing saved world in `<init>` (8), `singleplayerWorld` checks (~15), and
  `updateEntityWithOptionalForce` unforced/chunk-edge paths.
- **`BlockPistonBase` (56, down from 73), `BlockPistonExtension` (12, down from 24),
  `BlockPistonMoving` (11, down from 22)**: 28 branches are client-only texture lookups (`a(II)I`);
  the remaining ~51 branches are rare retraction/BUD combinations in `playBlock`, invalid facing
  defaults (`6..7`), and client-only bounding-box queries.
- **`EntityMinecart` (51, down from 59)**: `singleplayerWorld` client position interpolation (~15
  branches in `onUpdate`), rare rail-slope/corner velocity edge cases, and empty/invalid NBT slot
  guards.
- **`Entity` (48, down from 55) & `EntityLiving` (30)**: `Entity.moveEntity` step-height /
  sneak-corner / collided-axis sub-branches (~25), `EntityLiving.onLivingUpdate` client
  `newPosRotationIncrements` interpolation (~11), and rare liquid/rider NBT reload edges.
- **`EntityWolf` (49, down from 53)**: `setPathEntity` teleport loop edge slots and obstructed
  destination checks (~21), client-only `worldObj.singleplayerWorld` checks, and rare
  sit/angry/non-owner/porkchop combinations in `interact`.
- **`EntityPlayer` (48, down from 51) & `EntityPlayerMP` (20)**: unreachable `var1 instanceof
  EntityArrow` check in `attackEntityFrom` (Beta 1.7.3 `EntityArrow.onUpdate` passes `this.owner`,
  never `this`), `singleplayerWorld` guards, `goToSleep` rare status branches (`NOT_POSSIBLE_HERE`
  / `OTHER_PROBLEM` while dead or already sleeping), `readEntityFromNBT` `Sleeping` flag reload,
  and rare `onUpdateEntity` network-sync/map branches.
- **`BlockButton` (52) & `BlockLever` (49)**: `BlockButton.getOrientation` (8 branches, dead
  fallback after `canPlaceBlockOnSide` restricts buttons to faces 2..5) and floor orientation 5
  copied from `BlockLever` into `BlockButton.isIndirectlyPoweringTo` (3 dead branches); remaining
  branches are per-orientation `setBlockBoundsBasedOnState` raytrace hits and mismatched-face
  `isIndirectlyPoweringTo` queries.
- **`BlockRedstoneWire` (41), `BlockRedstoneRepeater` (23), `BlockRedstoneTorch` (24)**:
  combinatorial neighbor connectivity flags in `BlockRedstoneWire.isPoweringTo` (up/down-step
  powering across all 4 horizontal sides), repeater 4-direction input/output wire pairings, and
  torch burnout recovery timing (`checkForBurnout` history eviction after 60 ticks).
- **`EntityFish` (34) & `EntityBoat` (29)**: `singleplayerWorld` client interpolation in both
  `onUpdate` methods (~18 combined), `readEntityFromNBT`/`writeEntityToNBT` on active hooks, and
  probabilistic `ticksCatchable > 0` fish bite timing (`1/300` per tick in rain, `1/500` dry).
- **`EntityEgg` (27) & `EntitySnowball` (22)**: copy-pasted `EntityArrow` `inGround` and
  `onCollideWithPlayer` code (~20 dead branches per class since neither sets `inGround = true`
  on impact without a crafted NBT save).
- **`BlockFire` (25), `SpawnerAnimals` (23), `EntityCreeper` (21, down from 24), `Chunk` (22, down
  from 29)**: rare fire burnout/age/humidity permutations, `performSleepSpawning` blocked-bed
  fallback & spider-jockey 1% roll, `EntityCreeper` client-only `singleplayerWorld` fuse animation
  (10), and `Chunk` save-flag / empty-chunk edge branches.
- **Unused utility/client methods**: `PlayerHashEntry.equals` (14), `MCHashEntry.equals` (14),
  `ChunkCoordinates.equals` (8), `DataWatcher.readWatchableObjects` (12, client packet decode),
  and `WorldChunkManagerHell.func_4065_a` (8, client biome query).

Before version 2 the frozen evidence covered 1293 of 3288 methods and 3654 of 12653 branches
(`m2-inputs`; `m1-world` 980 and 2635): 3010 of 8879 simulation branches (33.9%). The 30-script
suite (those 26 plus the four long-duration cases) covered **7316 of 8879 simulation branches
(82.4%)**, **11552 of 12730 simulation lines (90.7%)**, **105125 of 125680 server instructions
(83.6%)** and **9731 of 12653 server branches (76.9%)** in a clean aggregate merge. Largest remaining uncovered simulation classes (missed
branches): World 157, Entity 57, BlockPistonBase 57, EntityWolf 55, EntityPlayer 49, BlockLever 49,
BlockButton 48, EntityMinecart 39, BlockRedstoneWire 39, EntityFish 35, BlockPumpkin 29,
BlockDoor 29, BlockBed 29, EntityLiving 28, BlockRail 26.
