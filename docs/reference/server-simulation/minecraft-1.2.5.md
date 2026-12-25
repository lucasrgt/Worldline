---
title: Server simulation for Minecraft 1.2.5
description: Version 4 of the server lockstep: formats, evidence, coverage and Forge variants.
status: stable
since: 2.0
---

# Server simulation for Minecraft 1.2.5

Part of [Server simulation](../server-simulation.md).

## Version 4: Minecraft 1.2.5 (`--game 1.2.5`)

Minecraft 1.2.5 shares the entire lockstep driver, observer, scripted client, launcher, agent and
generator architecture with Beta 1.7.3; only `ServerLockstepGame`, `LockstepAnvil`, `Generated125`
and the `mapped125`/`official125` bindings vary. Beta 1.7.3 runs (`--game b1.7.3`, the default)
execute unchanged and produce byte-identical traces and hashes.

### Simulation fidelity (`initWorld` and `doTick`)

`MappedLockstepWorlds.create` / `OfficialLockstepWorlds.create` mirror the official 1.2.5
`MinecraftServer.startServer` (`s()`) and `initWorld` bytecode:

- Writes and reads `server.properties` through `PropertyManager` (`level-name`, `level-seed`,
  `level-type`, `generate-structures`, `gamemode`, `difficulty`, `allow-nether`, `pvp`,
  `spawn-monsters`, `spawn-animals`, `spawn-npcs`, `max-build-height=256`, `allow-flight`,
  `view-distance=10`, `max-players=20`, `online-mode=false`, `enable-query=false`,
  `enable-rcon=false`). `buildLimit` is clamped to `64..256` on 16-block boundaries and
  `spawn-npcs` (`server.p`) is applied so villagers do not despawn on tick 1.
- Allocates `ConsoleCommandHandler`, socketless `NetworkListenThread`, `ServerConfigurationManager`
  and all three `EntityTracker` instances (`0`, `-1`, `1`).
- Constructs all three `WorldServer` dimensions in `initWorld` order with `AnvilSaveHandler`,
  `WorldSettings(seed, gameType, structures, false, worldType)`: Overworld (`0`, `WorldServer`),
  Nether (`-1`, `WorldServerMulti`) and The End (`1`, `WorldServerMulti`), each with its
  `WorldManager`, `difficultySetting`, allowed spawn types and `gameType`, followed by
  `ServerConfigurationManager.setPlayerManager`.
- Preloads the real 196-block radius around the overworld spawn only (625 chunks), draining
  `updatingLighting()` after each chunk: the 1.2.5 `initWorld` preload loop is
  `for (i = 0; i < 1; i++)`, unlike Beta 1.7.3, which also preloads the nether with allow-nether.
  The Nether and the End load chunks only when the game asks for them.
- Each tick mirrors `MinecraftServer.doTick` (`w()`): `AxisAlignedBB.clearBoundingBoxPool`,
  `Vec3D.initialize`, then for the overworld, and for the Nether and the End with allow-nether
  (`nether 1`), `Packet4UpdateTime` every 20 ticks,
  `WorldServer.tick()`, lighting drain and `updateEntities()`, followed by synchronous
  `ThreadedFileIOBase.threadedIOInstance.waitForFinish()` (`dk.a.a()`), script world/client
  inputs, `NetworkListenThread.handleNetworkListenThread()`, `ServerConfigurationManager.onTick()`,
  all three `EntityTracker.updateTrackedEntities()` and `MinecraftServer.commandLineParser()`.

### Script format (`lockstep-script 4`) and trace format (`lockstep-trace 4`)

Version 4 extends version 2 with:

- `seeds2` gains `end-rand=.. end-dist=..`, and `config2` is
  `config2 nether=.. end=.. pvp=.. level-type=.. structures=.. gamemode=.. difficulty=.. time=..
  rain=.. thunder=..`.
- A version-4 script that names a loader (`loader`, `mod`, `mod-config`, `mod-seed` lines, as in
  version 3) is modded: its trace has the version-3 loader lines, `r` registry snapshot, namespaced
  ids in inputs, `nbt=` entity extras and `k` lines. `te`/`te-` lines appear in every version-4
  trace, modded or not.

- Required header keys `end-rand-seed`, `end-dist-seed`, and optional keys `end 0|1` (default 0),
  `structures 0|1` (default 1), `level-type default|flat|default_1_1` (default `default`),
  `gamemode 0|1` (default 0), `difficulty 0..3` (default 1). `end 1` adds the End's `w 1` lines;
  the End ticks with `nether 1`, since allow-nether gates both worlds in `doTick`.
- World inputs accept `dim=1` (End) in addition to `dim=-1` (Nether) and `dim=0` or no suffix
  (Overworld); the echo carries ` dim=1` or ` dim=-1` as in version 2.
- Additional client ops over Protocol 29: `enchant P slot` (`Packet108EnchantItem`),
  `stop-use P` (`Packet14BlockDig` status 5 for charged bow release), `sprint P 0|1`
  (`Packet19EntityAction` 4/5), `creative-slot P slot id count damage` (`Packet107CreativeSetSlot`),
  `abilities P disableDamage flying allowFlying creative` (`Packet202PlayerAbilities`).
- `LockstepWire` and `LockstepClient` implement Protocol 29 framing including the 49-ID damageable
  item table for conditional GZIP-compressed stack NBT (`0x0F`, `0x66`, `0x67`, `0x68`, `0x6B`),
  `Packet1Login` (`levelType`, `int dim`, `worldHeight`), `Packet8UpdateHealth` (`health`, `food`,
  `saturation`), `Packet9Respawn`, `Packet51MapChunk` (Anvil sections + biomes),
  `Packet52MultiBlockChange` and `Packet201PlayerInfo`.
- `lockstep-trace 4` records `spawn1 x y z`, `w 1` End summaries when `end 1`, full 256-height
  Anvil chunks (`ExtendedBlockStorage[16]` sections `sy = 0..15` plus 256-byte `biomeArray` in
  setup `h` hashes, per-tick `b` diffs over `y = 0..255` and periodic digests
  `d <tick> blocks=.. meta=.. light=.. biomes=..`), `te`/`te-` tile-entity NBT lines (as in v3),
  `xp=<val>,age=<n>` / `potion=<dmg>` / `,fx=<id:amp:dur,...>` on `e` lines, and on `p` lines:
  `cfood=<client food>`, `food=<level>:<satBits>:<exhBits>:<timer>`,
  `xp=<level>:<total>:<barBits>`, `fx=<active potions|->`, `gm=<0|1>`, `sprint=<0|1>`, and
  `#<nbtHash>` on any stack carrying `stackTagCompound` (such as enchanted gear).

### Minecraft 1.2.5 determinism audit

Auditing all 744 classes of `minecraft-1.2.5-server.jar` found 22 no-arg `new Random()` sites,
26 `Math.random()` sites, and four 1.2.5-specific non-`Random` hazards:

| Source (1.2.5 official / mapped) | Treatment |
| --- | --- |
| `World` (`ge.<init>`, 3 instances: Overworld, Nether, End) | `updateLCG` and `World.rand` seeded from `dist-seed`/`rand-seed`, `nether-dist-seed`/`nether-rand-seed`, and `end-dist-seed`/`end-rand-seed` |
| `Entity` (`tv.<init>`) | `new Random(entity-seed + entityId)` |
| `BlockChest` (`f`), `BlockFurnace` (`uf`), `BlockDispenser` (`zz`), `BlockBrewingStand` (`gd`) | `new Random(container-seed + blockID)` |
| `Item.itemRand` (`id.<clinit>`) | `new Random(container-seed - 1)` |
| `TileEntityDispenser` (`bm.<init>`) | `new Random(container-seed - 2)` |
| `Explosion` (`sb.<init>`) | `new Random(container-seed - 3)` |
| `ContainerEnchantment` (`ke.<init>`) | `enchant-table` role: `new Random(container-seed - 4)` |
| `EnchantmentHelper` (`vo.<clinit>`) | `enchant-helper` role: `new Random(container-seed - 5)` |
| `NetServerHandler` keepalive (`mm.<clinit>`) | `keepalive` role: `new Random(container-seed - 6)` |
| 9 remaining `new Random()` sites (`TileEntityEnchantmentTable`/`db`, `MapGenStronghold`/`ha`, `MapGenBase`/`he`, `WorldGenBigTree`/`jy`, `NoiseGeneratorPerlin`/`av`, `Teleporter`/`vw`, `NetLoginHandler`/`hu`, `MinecraftServer.s`, `RConThreadQueryAuth`/`g`) | `other` role: `new Random(0)` (reseeded before use or unused offline) |
| 26 `Math.random()` sites (including `EntityXPOrb` x4, `EntityPlayer.dropPlayerItem`, `EntityLiving` x6) | JVM `Math$RandomNumberGeneratorHolder.randomNumberGenerator` seeded with `math-seed` |
| `PlayerUsageSnooper` (`abn.a()V` / `func_52012_a()V`) | Spawns a daemon thread POSTing telemetry to `http://snoop.minecraft.net/server` on every login; neutralized via `LockstepAgent` `noop` policy line (`noop abn#a()V` / `noop net/minecraft/src/PlayerUsageSnooper#func_52012_a()V`) |
| `ThreadedFileIOBase` (`dk`) non-daemon `"File IO Thread"` and `AnvilChunkLoader` queue race | `AnvilChunkLoader.writeNextIO()` removes chunks from its pending set before writing off-lock, and the non-daemon thread keeps the JVM alive on exit; neutralized by `ThreadedFileIOBase.threadedIOInstance.waitForFinish()` after every `tickWorld()` and in `finish()`, plus explicit `System.exit` in `Main` |
| `ChunkCoordIntPair` (`abl`) hash collisions under Java 8+ `HashMap` treeification | 1.2.5 changed `ChunkCoordIntPair.hashCode()` from bijective 32-bit packing to `chunkXPos ^ chunkZPos`, placing 9+ active chunks near the origin into one `HashMap` bucket (`World.activeChunkSet`, `SpawnerAnimals.eligibleChunksForSpawning`, `EntityPlayerMP.listeningChunks`, `AnvilChunkLoader`). On Java 8..21 `HashMap.treeifyBin()` falls back to `System.identityHashCode` tie-breaking because `ChunkCoordIntPair` is not `Comparable`, causing non-determinism across twins and JVMs. Neutralized via `LockstepAgent` `comparable` policy (`comparable abl a b` / `comparable net/minecraft/src/ChunkCoordIntPair chunkXPos chunkZPos`), adding a synthetic `Comparable<Self>` bridge over `(x, z)` while leaving `hashCode()` and `equals()` untouched |
| `World.scheduledTickSet` (`ge.I`) under Java 8+ `HashMap` treeification on Anvil `TileTicks` save/reload | `World.getPendingBlockUpdates` iterates `scheduledTickSet` (`HashSet<NextTickListEntry>`) to write chunk `TileTicks`, and on reload that order decides each entry's new `tickEntryID`. `NextTickListEntry.hashCode` is computed from position and block id, so bucket order is fixed, but the hash keeps only `x` mod 16 and `z` mod 16384, so bins grow and turn into trees: `LockstepTickProbe` (policy line `tickset ge I` / `tickset net/minecraft/src/World scheduledTickSet`) routes every add through the same `HashSet.add` and prints `LOCKSTEP_TICKSET adds=.. treeified=.. maxbin=..` to each twin log. In `world-only`, 102689 of 284674 adds land in a tree bin (longest bin 34). `NextTickListEntry` (`sc`) implements raw `Comparable`, so equal hashes in a tree bin are ordered by `System.identityHashCode`. The set stays the game's `HashSet`; every 1.2.5 twin JVM runs with `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2` (`ServerLockstepGame.jvmOptions`, declared as `jvm.options` in the PINs), which makes every identity hash 1, so the tie-break is the same in every process |
| `NetServerHandler` keepalive `System.nanoTime()`, `BiomeCache` 30 s eviction (`System.currentTimeMillis()`), `Profiler` (`System.nanoTime()`) | `LockstepClient` ignores `Packet0KeepAlive` so `player.ping` stays 0 and wall clock never enters `Packet201PlayerInfo`; `BiomeCache` is a pure deterministic cache over `GenLayer`; `Profiler.profilingEnabled` stays `false` |

### Frozen 1.2.5 vanilla evidence

Bound under `evidence/1.2.5/vanilla/server-simulation/PIN` (`schema=2`,
`evidence.sha256=`<!-- worldline:value pin.125.vanilla.server-simulation.evidence_sha256 -->4d89e3670878ae3a234259b49a2a4b84f07e047212a540a2ed34e8891addc1b6<!-- /worldline:value -->) and registered
as `1.2.5/vanilla/server-simulation` in `evidence/manifest.properties`. Every case matches across
all 4 processes (2 official JAR + 2 RetroMCP-recompiled mapped):

| Script | Content | SHA-256 |
| --- | --- | --- |
| `world-only` | Version 4. Mobs off, default Anvil 256-height worldgen with structures, 196-block preload (625 chunks), client anchor, 100 ticks | `49fffdcc922bdb009c26b4e6d089ebba7304efea6136872b7c7fd663b4538b27` |
| `players-actions` | Version 4. Three Protocol 29 clients for 240 ticks: Anvil y=160/161 stone brick and lit redstone lamp, digging, crafting, `/xp` and enchanting table (`Packet108EnchantItem` + wire GZIP NBT enchanted sword), Swiftness and Splash Harming potions, brewing stand, cauldron, fence gate, bed, minecart, sign, `/gamemode 1` + `creative-slot`, sprinting/hunger exhaustion, 1.2.5 mobs, charged bow (`stop-use`), ender pearl, XP bottle, golden apple regeneration, `/kill` and respawn, rejected click, speed kick, logout | `8b006f0a7da88e1b3e9be5c9d93073983f4bda80d4cd59c031d1d2490e0013e9` |
| `nether` | Version 4. All three Anvil dimensions (Overworld 0, Nether -1, End 1) ticked for 220 ticks, only the Overworld preloaded: obsidian portal travel via `Teleporter`, Nether world inputs, Nether digging/combat, `/kill` and Overworld respawn, End portal travel and End world inputs | `8c44cc8b1c9ba5ff34b3ca58c15981683a1db2ea648960c87b7c29f3c88728f4` |
| `generated-12500001` | Version 4 generated (`suite-12500001-4-300`), 300 ticks | `e9e88a0f32b39660e1c4cd66d471c41a00a4c633f85cba029440827e1fb52340` |
| `generated-12500002` | Version 4 generated (`suite-12500001-4-300`), 300 ticks | `f5a1a55b840b2394f9cc67c4fe2f77a3c0bd79fc828fc55fd743b303a755d729` |
| `generated-12500003` | Version 4 generated (`suite-12500001-4-300`), 300 ticks | `dd48e12b75def177db67cf9be2c1f2cc5a104b540893b849531108bdac774eac` |
| `generated-12500004` | Version 4 generated (`suite-12500001-4-300`), 300 ticks | `9a34dfe5ebe8faf4e7da87e17924978f020c4e3bd9fef2a2d9c0ba9c50173689` |
| `desert-well-125` | `WorldGenDesertWells` and desert biome generation at seed `17320110707` `(-1520, 70, -1328)` | `f0f4a190968e0a18523b49395192a5746d24112fc38859905c30a048f66952a8` |
| `mp-biomes-reload-tail` | Taiga + `DEFAULT_1_1` worldgen and 320-block outside-spawn chunk unload / Anvil NBT / `TileTicks` reload | `0cc24c7164d52488d522b91ae217504bc61e4b80775c07b12e810584fda7fe0e` |
| `mp-blocks-chest-sign-tail` | Chest topologies and blocked lids, wall/post signs, button/lever orientations, repeaters, panes, ladders, beds | `dec0750c41777fd977337bc3318bcd58ba978011606bda916b6ffd85a5dcf646` |
| `mp-boats-fishing-animals-edges-tail` | Flat 4-player `FishHook` line snap and catch, high-speed boat collisions, animal breeding/`FollowParent`, chest and step-wire matrices | `c5fa0ccb671ab83a5b95840d47c059674101417d064bd7f514fadcb9d36d3345` |
| `mp-boats-fishing-sleep-tail` | Multi-player boat breaks/collisions, fishing bites, bed orientation/sleep checks, paintings, signs | `ae1cf7e04de2f3f1cd0082d6270b6f2a960d00cc971f35315c2e30a189ebc064` |
| `mp-combat-entities-jungle-tail` | Jungle worldgen, hostile mob AI, creeper swell/record drop, squid, food exhaustion/starve, damage types, PvP | `e6816835777cdfd97636c7229521f5acba3c6b94069575ac65829155b28a229d` |
| `mp-containers-items-enchant-brew-tail` | Double chests, furnaces, workbench, brewing stands, cauldrons, enchanting table, potions, maps, jukebox, cake, slabs | `4b06b07f57c7f4b94c4c806c3601dcc1f85aa8038392aa25f527dc9a8d858c72` |
| `mp-dragon-portal-bed-chest-tail` | `Teleporter.createPortal` over Nether lava, `EntityDragon` death sequence, dragon egg, exit portal, bed and 2-player sleep checks | `631ce43358856d5ce9d9c8a2da1ebe04cde10d7b4334df1fa2087daabfca3190` |
| `mp-end-dragon-stronghold-tail` | Stronghold generation, `EntityEnderEye`, 12-frame End portal, End travel, `EntityDragon` crystals/kill/egg, bed End explosion | `28108fefe531970faefaeba0459d6ba5f4576b40c5fdf4b23052367cdb79495b` |
| `mp-farming-mushrooms-trees-tail` | Big mushrooms, mycelium, redstone ore, oak/spruce/birch/2x2 jungle saplings, wheat/stems, vines, upside-down stairs, ice/snow/panes | `085c90dc2d0279d729bf3ae4b2ed3f308c70e95c050e5a866ea7043a5655c8f8` |
| `mp-mechanics-tail` | Redstone step matrix, X/Z portals, sprint/crit/enchant attacks, projectile trajectories, wolf combat, golems, dragon egg | `31907112d17477d197032680ed1c0df2371b5097ea8959eb5eed25d7e7a97b9d` |
| `mp-minecarts-rails-tail` | Empty/chest/furnace minecarts, rail slopes/curves/junctions, powered/detector rails, collisions, derail | `c44ef258d39d2fc9293051be88493d962741b151b56da8ed8da75adfa7e15fd3` |
| `mp-mobs-taming-breeding-tail` | Ocelot tempt/tame/sit-on-block/breed, wolf tame/beg/heal/wet/breed/teleport, followParent, mooshrooms, silverfish, endermen | `2955280698480a850f8416fc3085ffe47d9fe3962c3ceeb97111c31955c92f81` |
| `mp-ores-doors-golems-beds-tail` | Ores, silverfish blocks, ice, mushroom caps, slabs, stems, cake, pressure plates, pistons, beds, sleep, `EntityAIBreakDoor`, paintings | `09974963cdd526e1d01e23eb6d8bedf8ce9ca7521f2e6512118519900a298283` |
| `mp-peaceful-creative-edges-tail` | Difficulty 0 peaceful, `pvp 0`, creative mode/abilities, spawn protection, `y=255`/`y=0`/`y<-64` void edges, server commands | `fe65417f304ea2ee1b03c8bd2018955ecf0854f2897a87ec472b07d0bf81842a` |
| `mp-rails-carts-redstone-tail` | Minecart variants, sloped/curved/powered rails, 6-direction pistons and 12/13 push limits, 6-side redstone/repeaters, dispensers | `3996a5fe775bf15b01af04f51b0db388a82936dc42571f24f1ffe05384d40e77` |
| `mp-rails-teleporter-fire-edges-tail` | Long `BlockRail` recursion and T-switches, `BlockFire` rain/wool burn, projectile cobweb/water checks, sticky piston retract/fail | `012cb19b64d336c7a4b94ed8860616845d81050f01d9b2d4e67ff126e43ad306` |
| `mp-redstone-pistons-tail` | Redstone circuits, 6-dir pistons, moving blocks, repeaters, torch burnout, lamps, doors, dispensers, note blocks, TNT | `083b551be9900a3da9b6d5084106b6eaccf75a74df556d9df035b5e8c255b725` |
| `mp-redstone-stems-carts-combat-tail` | `14x14` `BlockStem` farm, chest directional/ocelot checks, 6-face lever/button lamps, furnace/storage minecarts, Nether/End combat | `2acca9e67779550d899c5865b543e23c670a240807a1b0aec42958d8bd0fbe8f` |
| `mp-thunder-nether-edges-tail` | Thunderstorm lightning, Nether `Teleporter`, Blaze, Ghast fireball deflection, MagmaCube, PigZombie, NetherWart, fire spread/rain | `991c32eb234cf1b07bd7c4bd68aacb2a348c8f895b2b930608a8a08840200299` |
| `mp-villages-ai-combat-edges-tail` | 74-door village, 21 villagers (`EntityAIVillagerMate`, `EntityAIPlay`, `EntityAIFollowGolem`), `VillageSiege`, wolf/ocelot teleport, combat | `2e80cc6465e9564adc0c8374dc3c1a976c6ba3ed12d9b818abd5296c70342f0c` |
| `mp-villages-golems-siege-tail` | Flat village, 24 sunlit doors, villager breeding, daytime baby `AIPlay`/`FollowGolem`, midnight `VillageSiege`, zombie door breaking | `5be518d64afba5ce5b3c1488fec8021c53640c6d4b19f334d467d9fc3b63ea74` |
| `mp-world-border-tail` | World bounds at `y=-1`, `y=256`, and `x=30000000`/`z=30000000` across block/metadata/light/snow queries | `5695b765b7295e704f6ffb5b008243d497cc77ce98e4aa4961c336d9ee623d18` |
| `mp-world-weather-panes-signs-tail` | Outside-spawn snow/ice weather, `EyeOfEnder` stronghold, watered stems/vines/mycelium, 2-high panes/signs/ladders, high-Y Anvil reload | `584f6e1f91dc76b1c2e29ca98c40493f56171e48deb033605580912e574d03ff` |

### Minecraft 1.2.5 coverage (JaCoCo 0.8.12, official server JAR)

Measured with `WORLDLINE_LOCKSTEP_COVERAGE=1 WORLDLINE_LOCKSTEP_PARALLEL=1 java -Xmx1g gate/Gate.java --server-lockstep verify --game 1.2.5`
using `ServerLockstepSubsystems` (`excluded` adds `Anvil*`, `RCon*`, `PlayerUsageSnooper*`,
`Profiler*`, `IThreadedFileIO`, `IServer`, `PostHttp`, `IProgressUpdate`). Per-class results are
frozen in `evidence/1.2.5/vanilla/server-simulation/coverage.tsv`.

- **Baseline (7 frozen scripts, official JAR):** `3,963 / 5,587` methods (`70.9%`), `148,632 / 212,417` instructions (`70.0%`), `12,378 / 21,067` branches (`58.8%`); simulation `2,663 / 3,463` methods (`76.9%`), `9,641 / 15,339` raw branches (`62.9%`), `9,641 / 14,649` reachable branches (`65.8%`).
- **<!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value -->-script aggregate (official JAR):** <!-- worldline:value cov.125.server.all.raw_methods_pct -->4,491 / 5,587 (80.4%)<!-- /worldline:value --> methods, <!-- worldline:value cov.125.server.all.raw_instr_pct -->181,591 / 212,417 (85.5%)<!-- /worldline:value --> instructions, <!-- worldline:value cov.125.server.all.raw_branches_pct -->15,993 / 21,067 (75.9%)<!-- /worldline:value --> raw branches (<!-- worldline:value cov.125.server.all.reach_branches_pct -->15,993 / 19,973 (80.1%)<!-- /worldline:value --> reachable); simulation <!-- worldline:value cov.125.server.sim.raw_methods_pct -->3,032 / 3,463 (87.6%)<!-- /worldline:value --> methods, `20,854 / 23,098` lines (`90.3%`), <!-- worldline:value cov.125.server.sim.raw_instr_pct -->135,704 / 149,149 (91.0%)<!-- /worldline:value --> instructions, **<!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,540 / 15,339 (81.8%)<!-- /worldline:value --> raw branches, and <!-- worldline:value cov.125.server.sim.reach_branches -->12,540 / 14,522<!-- /worldline:value --> reachable branches (<!-- worldline:value cov.125.server.sim.reach_branches.pct2 -->86.35%<!-- /worldline:value -->)** after subtracting <!-- worldline:value cov.125.server.sim.dead_b -->817<!-- /worldline:value --> dead simulation branches in `census/unreachable/unreachable.tsv`.

| Subsystem (1.2.5 official, <!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> runs) | Lines | Branches | Dead B | Reachable branches | Methods |
| --- | --- | --- | ---: | --- | --- |
| `block` | 4149 / 4815 (86.2%) | <!-- worldline:value cov.125.server.bucket.block.raw_branches_pct -->3,071 / 4,004 (76.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.dead_b -->358<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.reach_branches_pct -->3,071 / 3,646 (84.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.raw_methods -->821 / 970<!-- /worldline:value --> |
| `chunk` | 6861 / 7169 (95.7%) | <!-- worldline:value cov.125.server.bucket.chunk.raw_branches_pct -->4,220 / 4,691 (90.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.dead_b -->128<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.reach_branches_pct -->4,220 / 4,563 (92.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.raw_methods -->664 / 740<!-- /worldline:value --> |
| `entity` | 7569 / 8607 (87.9%) | <!-- worldline:value cov.125.server.bucket.entity.raw_branches_pct -->3,771 / 4,834 (78.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.dead_b -->282<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.reach_branches_pct -->3,771 / 4,552 (82.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.raw_methods -->1,225 / 1,407<!-- /worldline:value --> |
| `spawner` | 130 / 138 (94.2%) | <!-- worldline:value cov.125.server.bucket.spawner.raw_branches_pct -->105 / 110 (95.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.dead_b -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.reach_branches_pct -->105 / 109 (96.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.raw_methods -->7 / 8<!-- /worldline:value --> |
| `world` | 2145 / 2369 (90.5%) | <!-- worldline:value cov.125.server.bucket.world.raw_branches_pct -->1,373 / 1,700 (80.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.dead_b -->48<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.reach_branches_pct -->1,373 / 1,652 (83.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.raw_methods -->315 / 338<!-- /worldline:value --> |
| **simulation** | **20854 / 23098 (90.3%)** | **<!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,540 / 15,339 (81.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.dead_b -->817<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.reach_branches -->12,540 / 14,522<!-- /worldline:value --> (<!-- worldline:value cov.125.server.sim.reach_branches.pct2 -->86.35%<!-- /worldline:value -->)** | **<!-- worldline:value cov.125.server.sim.raw_methods -->3,032 / 3,463<!-- /worldline:value -->** |
| `items` | 3026 / 3602 (84.0%) | <!-- worldline:value cov.125.server.bucket.items.raw_branches_pct -->1,530 / 2,396 (63.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.dead_b -->111<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.reach_branches_pct -->1,530 / 2,285 (67.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.raw_methods -->527 / 620<!-- /worldline:value --> |
| `other` | 1444 / 1749 (82.6%) | <!-- worldline:value cov.125.server.bucket.other.raw_branches_pct -->752 / 1,116 (67.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.dead_b -->36<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.reach_branches_pct -->752 / 1,080 (69.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.raw_methods -->307 / 366<!-- /worldline:value --> |
| `server` | 1081 / 1230 (87.9%) | <!-- worldline:value cov.125.server.bucket.server.raw_branches_pct -->630 / 778 (81.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.dead_b -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.reach_branches_pct -->630 / 777 (81.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.raw_methods -->109 / 124<!-- /worldline:value --> |
| `excluded` | 2397 / 5058 (47.4%) | <!-- worldline:value cov.125.server.bucket.excluded.raw_branches_pct -->541 / 1,438 (37.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.dead_b -->129<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.reach_branches_pct -->541 / 1,309 (41.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.raw_methods -->516 / 1,014<!-- /worldline:value --> |

Largest remaining uncovered 1.2.5 simulation classes (missed raw / missed reachable branches):
`World` (`ge`) 192 / 173, `EntityPlayer` (`ih`) 111 / 87, `EntityMinecart` (`aaw`) 74 / 62,
`BlockPistonBase` (`le`) 69 / 45, `EntityLiving` (`ne`) 67 / 46, `EntityAnimal` (`br`) 65 / 5,
`Entity` (`tv`) 63 / 40, `EntityDragon` (`vl`) 63 / 49, `Teleporter` (`vw`) 54 / 54,
`StructureComponent` (`ln`) 52 / 52, `BlockMushroomCap` (`xi`) 43 / 1, `Chunk` (`my`) 42 / 36,
`BlockBed` (`wt`) 41 / 23, `BlockPumpkin` (`gc`) 33 / 7, `EntityBoat` (`hi`) 33 / 21.

### Minecraft 1.2.5 Forge mod variants

`lockstep-script 4` accepts optional `loader`, `mod`, `mod-config`, and `mod-seed` headers
(matching version 3 while keeping vanilla version-4 scripts and traces unchanged). When present,
the trace includes the version-3 `r` registry snapshot, `te`/`te-` tile-entity lines, non-vanilla
entity `nbt=` hashes, and Protocol 29 `k` lines decoding `0xFA` `Packet250CustomPayload` as
`custom:<channel>`. `ServerLockstepVariant` resolves schema-3 PINs under
`evidence/1.2.5/<variant>/server-simulation/PIN` or, for local-only third-party mods,
`local/evidence/1.2.5/<variant>/server-simulation/PIN`. See [Minecraft 1.2.5 mod variants](../mods-1.2.5.md)
for the Forge 3.3.8.152 lifecycle bridge, `LockstepForgeClient` handshake/GUI support, local-only
privacy boundary, and per-mod JaCoCo 0.8.12 coverage (`ServerLockstepModCoverage`).

Loader-neutral `forge-1.2.5` (`evidence/1.2.5/forge-1.2.5/server-simulation/`, 2 fresh official
processes per case; differs deterministically at tick 0 due to Forge's weighted `WorldGenDungeons`
draws and login handshake):

| Case | Agreed trace SHA-256 (`forge-1.2.5`) |
| --- | --- |
| `world-only` | `41f53310fffac9fc5856389162f88d1d5fb3f20e07dd16860cb0846ba43137bf` |
| `players-actions` | `c71137d66fcbe122ae0390791ba3d343a21c0363bc71b328caa0c939117b9bc5` |
| `nether` | `133d18bb170eb9c75091e405a7dcc80ff6cb174087ecf1004e65573db56b4793` |
| `generated-12500001` | `84550e948085853a902c8f67defdde32c0788140ec63226fa35571dc21377ff9` |
| `generated-12500002` | `1b7b2582d81acc8d681c790e1c1fc13ce56893ff437eb5cdeb2dcc614627047e` |
| `generated-12500003` | `30e3512a8a385d1d5329941485deaa8a57ce1f49b0e8e9c1d9d7612454471ebb` |
| `generated-12500004` | `4f1e59da77f7ab5a323e08b7912159800aea2585bae20d1ca2ebb876c2f28090` |
