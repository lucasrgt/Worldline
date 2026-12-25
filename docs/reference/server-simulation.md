---
title: Server simulation
description: The server lockstep recorder: how the official Beta 1.7.3 and 1.2.5 dedicated servers are run tick by tick, the lockstep-script and lockstep-trace formats, the cases and the loader variants.
status: stable
since: 2.0
---

# Server simulation

This page was `docs/SERVER_LOCKSTEP.md`; frozen evidence and PIN comments still cite that path.

The lockstep oracle runs the official Beta 1.7.3 dedicated-server simulation tick by tick with no
socket, no wall clock in simulation state and no worker threads, and writes the observable world
and player state after every tick. A reimplementation replays the same script and diffs its own
state against the trace, so the first divergent tick and field are found directly.

```text
java gate/Gate.java --server-lockstep verify [--game b1.7.3|1.2.5]  # frozen evidence, 4 processes each
java gate/Gate.java --server-lockstep freeze [--game b1.7.3|1.2.5]  # rewrite the frozen evidence
java gate/Gate.java --server-lockstep NAME [--game b1.7.3|1.2.5]    # one evidence script, unchecked
java gate/Gate.java --server-lockstep generate-SEED[-TICKS]         # version-1 inputs (200 ticks)
java gate/Gate.java --server-lockstep world-SEED[-TICKS] [--game G] # generator (v2 b1.7.3 / v4 1.2.5)
java gate/Gate.java --server-lockstep suite-SEED-N-TICKS [--game G] # write generated-SEED.. evidence
WORLDLINE_LOCKSTEP_SCRIPT=path java gate/Gate.java --server-lockstep run [--game b1.7.3|1.2.5]
```

| Variable | Default | Effect |
| --- | --- | --- |
| `WORLDLINE_LOCKSTEP_GAME` | `b1.7.3` | target game version (`b1.7.3` or `1.2.5`); overridden by `--game` |
| `WORLDLINE_LOCKSTEP_PROCESSES` | 2 | twin JVMs running at once (1..4); each runs with `-Xmx1g` |
| `WORLDLINE_LOCKSTEP_PARALLEL` | half the slots, at most 4 | evidence scripts run at once (1..4), also with coverage |
| `WORLDLINE_LOCKSTEP_COVERAGE` | unset | `1` runs the first process of `WORLDLINE_LOCKSTEP_COVERAGE_TWIN` under JaCoCo |
| `WORLDLINE_LOCKSTEP_COVERAGE_TWIN` | `official` | `official` (b1.7.3 JAR) or `mapped` (debug line + branch coverage) |

Every run executes the script in two mapped processes (`MappedLockstepMain`, compiled against the
RetroMCP-recompiled server in `local/workspaces/b1.7.3/minecraft_server/bin`) and two official
processes (`OfficialLockstepMain`, compiled against the untouched server JAR named by
`games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is checked). All four traces must be
byte-identical. Two runs per twin prove run-to-run determinism; mapped against official proves the
driver does not depend on decompiler artifacts. After agreement one copy is kept at
`.worldline/lockstep/<name>.trace`; the other runs and their world directories are deleted.
`verify` of the <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> vanilla evidence scripts runs four processes per case under the shared 8-slot
host pool (`WORLDLINE_LOCKSTEP_PROCESSES=2`, four cases at once). A `freeze` runs four processes only for a
case without a valid 4/4 proof; it confirms every other case with one official process, which also gives its
coverage. See [freezing only what is new](../guides/verifying-changes-quickly.md#freezing-only-what-is-new).

## Pages

- [Server simulation formats](server-simulation/formats.md): The simulation boundary and versions 1 to 3 of lockstep-script and lockstep-trace.
- [Server simulation loader variants](server-simulation/variants.md): The loaders and probe mods that run on the server lockstep, and how each is checked.
- [Server simulation determinism](server-simulation/determinism.md): How the stepped server matches a real one, and which sources of chance are fixed.
- [Server simulation coverage](server-simulation/coverage.md): Which branches of the Beta 1.7.3 server the cases run, and why the others do not run.

## Layout

| Path | Role |
| --- | --- |
| `oracles/server-simulation/ServerLockstep.java`, `ServerLockstepGame.java` | Builds both twins for `--game` (`b1.7.3` or `1.2.5`), runs four processes, compares, checks evidence |
| `oracles/server-simulation/ServerLockstepScripts.java` | Seeded version-1 script generator and `world-`/`generate-` selector router |
| `oracles/server-simulation/generator/` | Seeded generator: `LockstepGenerator` picks activities (v2 b1.7.3, v4 with `Generated125` for 1.2.5), `GeneratorPlan` holds the seeded stream and agenda, one `Generated*` class per input category |
| `oracles/server-simulation/ServerLockstepCoverage.java`, `ServerLockstepModCoverage.java`, `ServerLockstepSubsystems.java` | Optional JaCoCo coverage (official, mapped or per-mod archive on variants) and shared subsystem classification |
| `oracles/server-simulation/common/` | Name-independent driver (`LockstepDriver`, `LockstepWorldInputs`, `LockstepPlayerInputs`, `LockstepDigging`, `LockstepPlayerLine`, `LockstepAnvil`), scripted client (`LockstepClient`, `LockstepWire` Protocol 14 and 29), script parser, observer, trace writer, seeding |
| `oracles/server-simulation/ServerLockstepAgent.java` | Packages the agent JAR and writes each process's class-source policy |
| `oracles/server-simulation/launcher/` | Class loader of the twin (parent: the platform loader) |
| `oracles/server-simulation/agent/` | `-javaagent` that seeds every game `new Random()`, applies policy `noop`/`comparable` bridges and the `tickset` tree-bin probe (1.2.5), scans loader and mod classes for hazards and refuses unpinned classes (JDK-internal ASM) |
| `oracles/server-simulation/mapped/`, `official/` | Beta 1.7.3 name-dependent bindings: `LockstepGame` routes to `*LockstepWorlds`, `*LockstepPlayers`, `*LockstepInputs`, `*LockstepSinks`, `*LockstepRegistry` and the socketless `NetworkManager` |
| `oracles/server-simulation/mapped125/`, `official125/` | Minecraft 1.2.5 name-dependent bindings: Anvil 256-height chunks, three dimensions, Protocol 29 framing, foodStats, XP, active potions, enchantments and stack NBT |
| `evidence/b1.7.3/vanilla/server-simulation/` | Frozen Beta 1.7.3 scripts, SHA-256 files, coverage TSV and published `m1-world` trace |
| `evidence/1.2.5/vanilla/server-simulation/` | Frozen Minecraft 1.2.5 scripts, SHA-256 files, official-JAR JaCoCo `coverage.tsv` and schema-2 `PIN` |
| `oracles/server-simulation/ServerLockstepVariant.java`, `ServerLockstepVariants.java` | Mod variants: the PIN's loader and mod set, run directories, `verify-`/`freeze-VARIANT` |
| `oracles/server-simulation/common/LockstepLoaderHooks.java` | Loader entry points the driver calls, and which archive owns a class |
| `oracles/server-simulation/common/LockstepFlattened.java` | The vanilla arrays of a StationAPI chunk, read through its getters again only for a section whose raw storage changed |
| `oracles/server-simulation/common/LockstepLoginService.java`, `LockstepOwnStart.java` | The stand-in for the login check of `online-mode 1`; the log lines of the game's own start (`start server`) |
| `oracles/server-simulation/common/LockstepRegistry.java`, `LockstepTiles.java`, `LockstepNbt.java`, `LockstepModPackets.java` | Registry snapshot and namespaced ids (modded scripts), `te` lines (versions 3 and 4), canonical NBT hashes, `k` lines |
| `oracles/server-simulation/common/LockstepFaults.java`, `LockstepNbtTree.java` | Beta 1.7.3 fault inputs on the save and list files (`nbt`, `fault-file`, `fault-chunk`) and the first-party NBT codec they edit with |
| `oracles/server-simulation/{mapped,official}/*LockstepRegistry.java` | Name-dependent registry, tile-entity and NBT access |
| `oracles/server-simulation/remap/LockstepRemap.java` | Generates the intermediary twin from the compiled official twin and the pinned intermediary mappings (Babric or Ornithe Calamus gen2) |
| `oracles/server-simulation/ServerLockstepKnot.java` | The `knot` launch of a variant: generates the intermediary twin, builds the StationAPI headless agent when needed, starts `KnotServer` |

Only `LockstepGame` implementations, the network sink and the Random-role table differ between
twins; every decision about order, seeding and output lives in the shared code.

## Frozen evidence

| Script | Content | SHA-256 |
| --- | --- | --- |
| `m1-world` | Version 1. World only, mobs off, 196-block preload (625 chunks), idle anchor, 100 ticks; trace published | `5849ca85b468b81894396c57cc6d514a83c63fd7cac7b7cb50f18b81e2eef0d1` |
| `m2-inputs` | Version 1. The `m1-world` world, mobs on, 36-block preload, 45 generated inputs (seed 17320110708), 100 ticks | `6234f8195a903652af9c9cce05b8a94d1eff86eb6f100b0bced7c712e72b2c0f` |
| `players-actions` | Three clients for 274 ticks: break time, placing, 2x2 and workbench crafting, sleeping, minecart riding, a sign, combat, bow, snowball, egg, food, `/kill` and respawn, a rejected click, a kick for moving too quickly, a logout | `9d809587ef921d2fcb98524c491e921b012c0f3e9db751aa3241ee339c700c8e` |
| `nether` | Both worlds ticked, 236 ticks: nether world inputs, a lit obsidian frame, portal travel through the `Teleporter`, digging there, `/kill` and respawn in the overworld | `eb091ea32a79250d088dfbe3cbc64d9fe6f3db9db5123bae3b6426a72792f7d2` |
| `arrow-explosion` | Version 2, 90 ticks: bare `EntityArrow` resting on a block face hit by `PrimedTnt` explosion (`AxisAlignedBB.intersectsWith` NaN-AABB knockback regression) | `2151344762d9ac0d50b2aea7f2d751c3bfe696b338325a70994f9bce31ef63c0` |
| `generated-17320110800` | Generated, 718 ticks | `cb8abe8357a93e2e9681bac7ebb3eada92e069ae16ae60595fcc03bb16684192` |
| `generated-17320110801` | Generated, 694 ticks | `7e504fc223e5ace3df48d3d6f1d125673ae7732c67046ba0faa61f52bf91acd6` |
| `generated-17320110802` | Generated, 640 ticks | `a2fb79fa369a81daed05d49cfa42193f62f5aec28192c88842421aa0a424adbb` |
| `generated-17320110803` | Generated, 632 ticks | `eb2616ebdaa001a28d252fd9c2bf29c52c39a5910199b584dd3affc8d832587b` |
| `generated-17320110804` | Generated, 607 ticks | `2470d61c6c368b7b3da289723e3a5d7c96f44188eb26d246c162b99bd12af4c4` |
| `block-physics` | Version 1. Mobs off, 36-block preload, idle anchor, 1600 ticks; 329 inputs build fixtures on a stone floor at y=89: hoe and seeds, farmland hydration beside a crop-held dry plot, fire over planks, wool and leaves, netherrack fire, falling sand and gravel, lava meeting water, sapling, sugar cane, cactus and grass random ticks. Replaces nine protocol scenarios (see `docs/history/1.x/REMOVED.md`) | `8ad7a807c36051ba1b75b88f58adafa10f7bb39b8b9eee64344ce78e86d271a1` |
| `mushroom-spread` | Version 1. Mobs off, 36-block preload, idle anchor, 6000 ticks; a roofed and walled stone room at y=100..102 with 113 brown and red mushrooms in a checkerboard and three glass floor cells. Five spreads in the trace, none onto glass. Replaces `m574-mushroom-spread-set` | `3bede5f7b01c72017a2849962193c1775915014990856ee35333cc9acbcd6549` |
| `generated-17320110900` | Generated (seed 17320110900, 453 ticks) with expanded redstone/piston, rail/minecart, boat/fishing, wolf pack and PvP handoff generator themes | `7f7afbb70574d3c89fa090ce943570b6d825da210a92c34afbf41aedd258ed97` |
| `mp-minecarts-rails` | Three concurrent clients, 402 ticks: curved/sloped/powered/brake/detector/T-junction rails, chest cart cargo split/shift-click, furnace cart coal push and collisions, multi-player riding, occupied refusal, Pig derailment, `/save-all` NBT save | `dd2c65bfbe200aa9ff7fe8b75c3126299373336d7734dea90fde3e70add1c44c` |
| `mp-minecart-collisions` | Two concurrent clients, 449 ticks: isolated sections for empty/Pig/player touching carts, 4-cart chain, E-W/N-S slope and curved-rail contact, powered/brake rail entry, head-on and fast-into-stopped collisions, 200+-tick straight runs with side-by-side non-boosting lanes, and 4-way derailments | `9319dea3ebea009427772c2238f35624cacc116590f41884a24e319abd90a75b` |
| `mp-redstone-pistons` | Three concurrent clients, 453 ticks: shared 4-face buttons and 6-orientation levers (indirect power, expiry, raytrace, detach), normal/sticky pistons in all 6 orientations (BUD, 1-tick spit, immovable/13-block checks), wire staircases, torch burnout clock, 4-way repeaters, wood/iron/double doors, trapdoors, plates, 4-way loaded dispensers and note blocks | `b62b86ae3bcf8b9ce0139b50634f478dce2c3f0b892cd64391326b093c0e0817` |
| `mp-pvp-wolves-handoff` | Four concurrent clients (`alice`, `bob`, `carol`, `Notch`), 407 ticks: item handoff (`drop` and window `-999`) with armor equip, shared `ItemMap`/`MapData`/`MapInfo`, jukebox records, full `EntityWolf` lifecycle (head tilt, taming, sit/stand, hurt+porkchop heal, wet shake, >12-block sealed-wall teleport, PvP defense, wild pack aggro, owner logout), PvP bow/water-arrow/crit/kill/respawn, cake, soup, sheep/cow/pig | `fbb739f58c3dddaa3f6cf3dd59417641c0217ae3cfe07bc2b9c207c93e5f1f2a` |
| `mp-boats-fishing-sleep` | Three concurrent clients, 611 ticks, night + rain + thunder: multi-player boat launch, high-speed steering, collisions, snow breaking, occupied refusal and breaking; fishing in rain/roofed water, Pig hook/yank and ground hook; 4-orientation beds, `TOO_FAR_AWAY`, `NOT_SAFE`, occupied, minecart dismount, unlit outdoor `SpawnerAnimals.performSleepSpawning`, lit enclosed all-players-sleeping night skip (`wakeUpAllPlayers` + `clearWeather`), daytime refusal, logout/re-login `SpawnX/Y/Z` NBT, bed respawn and bed break under sleeper | `5fb9b0c7a867758ccb8ab28b22e9ff2ffd7199c210d309a814280818c1d7f832` |
| `mp-blocks-containers-world` | Three concurrent clients, 445 ticks (`pvp=0`): E-W/N-S double chests (`InventoryLargeChest`, all blocked-above and 3rd-chest refusals, bad-click), 4-face ladders, torches (floor/fence/4-wall/meta-0/raytrace), paintings (4 faces, overlap, >100t check, TNT blast, attack, `/save-all`), furnaces (stick 100t burnout, coal 200t smelt, `SlotFurnace`), farmland/crops/saplings/bonemeal, signs, stairs, slabs, ledge sneaking, cobweb, creeper fuse-abort, eggs, PvP-off arrow bounce, water/lava buckets, 5 pickaxe tiers | `f483a3146d37d282938f2a90c3bfc048551a47752f393e0d6cdb81f57426b2d8` |
| `mp-nether-edges` | Two concurrent clients, 276 ticks (`nether=1`): X-axis and Z-axis Nether portals, frame break collapse, both clients travelling through `Teleporter`, Nether water bucket fizz, Nether bed 5.0F flaming explosion, netherrack fire, soul sand, glowstone, Ghast fireball deflection, PigZombie pack aggro, `/save-all` | `abaa325cdca474543df6e0ccf5416bc54e0dd6099148194f3c077538f489e987` |
| `mp-difficulty-peaceful` | Two concurrent clients, 270 ticks (`mobs=0`, so `spawn-monsters` and `spawn-animals` are off and `initWorld` sets difficulty 0; `nether=1`, `time=18000`): hostile `EntityMob` and Nether `EntityGhast` despawn, a `Zombie` aggroed on spawn hitting `EntityPlayer.attackEntityFrom` `difficulty==0 -> 0` before it despawns, non-mob TNT and cactus damage followed by 20-tick peaceful regeneration, passive mobs removed by `WorldServer.updateEntityWithOptionalForce` (`spawn-animals` off), outdoor night sleep without `performSleepSpawning` | `030a796620c3ab859eb618242417d9385409980fdfc35aaa0c314984898e687b` |
| `mp-difficulty-easy` | Three concurrent clients, 298 ticks (`mobs=1`, so difficulty 1, the only difficulty of a Beta 1.7.3 server with monsters; `time=18000`): Easy (`d/3 + 1`) damage scaling across Zombie (2), Spider (1), Skeleton arrow (2), and Creeper blast (11) vs unscaled TNT, plus night vs daylight Spider neutrality and undead burning | `785c64abfed3aef9eb8386be7fef1128b79a1f19493b97aef2cf2fbcabb487db` |
| `mp-chunk-reload` | Two concurrent clients, 589 ticks (`mobs=1`): after the worldgen fluid ticks drain (about tick 366) both players build in chunk `(12, 4)`, outside spawn protection, then fly 240 blocks east and back (ticks 311-376); once no player watches the chunk, `PlayerManager` hands it to `ChunkProviderServer.func_374_c`, the next `World.tick` saves and unloads it, and the return trip loads it from the region file. Covers `TileEntity.readFromNBT` and `Entity.readEntityFromNBT` for the saved tile entities and entities (all 3 minecart types, painting, tamed and untamed wolf, arrow, snowball, falling sand, boat, item, TNT and mobs). Beta 1.7.3 chunks do not save pending block ticks: ticks that fall due while the chunk is unloaded are dropped | `146b091fc99b11da626f7a8f532e5e536e886b0a5e75f38f906a64d34ef2e883` |
| `mp-world-edges-void` | Three concurrent clients, 352 ticks (`mobs=0`, difficulty 0): out-of-world `y=-1` and `y=128` guards in `World`, player fall past `y < -64` void damage/death (`EntityLiving.kill`) and respawn, void entity drops (`Entity.kill`), water/lava/sand/gravel/glowstone/torch/piston behavior at `y=0` and `y=127`, player digging at `y=0`/`y=127`, placement attempts at `y=-1`/`y=128`, and upward projectiles above `y=128` | `4e904a1d3ec52181e599ba2f8c190458a0de2a81ffbd021fd70de08b7db03448` |
| `mp-thunder-lightning` | One client, 326 ticks (`mobs=1`, level.dat `rain 10000 1`, `thunder 10000 1`, so both strengths start at 1): the lightning bolt `World.doRandomUpdateTicks` makes at tick 86 on `(16, 64, -47)` turns an `EntityPig` into an `EntityPigZombie` and charges two `EntityCreeper`s in a pen built around that column; at difficulty 1 the bolt lights no fire; a charged creeper then explodes next to alice | `cde1e6906a9c68b518f9f0e3ccd98400eb511ea6c058fefc558fe1e4b3de8089` |
| `mp-piston-moving-window` | Two clients, 323 ticks (`mobs=0`, difficulty 0): all 6 piston orientations (`0..5`) during the 2-tick extending and retracting `BlockPistonMoving` (36) windows and extended `BlockPistonExtension` (34) state — entity pushing (`TileEntityPiston.func_31009_a`), `getCollisionBoundingBoxFromPool`, projectile raytrace (`setBlockBoundsBasedOnState`), `blockActivated`, null-TE fallback, orphan extension removal, 1-tick mid-motion retraction, mobility checks, and TNT exploding live block 36 (`dropBlockAsItemWithChance`) | `15b3d7f6f00dcb0abc2b40f325ff36818969978b61fbf8245f508ea922986a44` |
| `bigtree-ceiling` | Version 1. Mobs off, 36-block preload, idle anchor, 10 ticks: 49 oak saplings on dirt at y=101 spaced 7 blocks apart beneath 1x1 stone ceilings at y=107 (6-block clearance), bonemealed (`351:15`) on tick 2; deterministically exercises `WorldGenBigTree.func_422_e` (`fn#e()Z` `8/8` branches, `99/99` instructions) ceiling truncation (`var4 >= 6`), closing `WorldGenBigTree` to `84/84` (100.0%) reachable branches in the worldgen ∪ server-simulation union | `08c033059b6834a4ac660f937e2e250a3d12119a06d4b5f4049be784cf587682` |
| `mp-blocks-fire-redstone-tail4` | Three concurrent clients, 350 ticks (`nether=1`, `rain 350 1`): rain-era netherrack vs plank fire and roofed TNT ignition after preload drain, 4-face/corner/floor-fallthrough ladders, iron/wood doors (top-half redstone, iron drop, invalid-floor refusal), covered/4-step redstone wire, 10-block sloped powered-rail chain, in-flight moving piston interactions, waterfall cascade, open workbench portal entry, roofed dry farmland | `87d1c06b990f642ab92821f65244044f400071587234f16a47d48cc67d521d70` |
| `mp-blocks-fire-tail` | Two concurrent clients, 260 ticks: fire spread, burnout, humidity/rain extinguishing, wool/TNT burning, lava ignition, obsidian/cobble hardening, cactus/reed/crop/sapling/farmland neighbor and decay rules, sponge water clearing | `51b2a8241b15d33efbf887f2fce4c12af0ac8cbd910e97a132c0235552cf6f3c` |
| `mp-blocks-redstone-tail2` | Three concurrent clients, 290 ticks: all-face lever/button orientation & indirect-power probes, trapdoor/fence/slab/stair/sign/jukebox/note-block/dispenser/furnace/chest edges, ore harvest tiers, redstone wire directional connectivity | `bb11f2c57da4c42dbaa7f74ab195303c26999ffa72945bd9a51627ebf7b4e984` |
| `mp-blocks-tail3` | Two concurrent clients, 250 ticks: block bounds, placement refusals, leaves decay/shears, cake bites, redstone ore glow/step, ice melting, snow layers, gravel/sand falling drops, pressure-plate weighting | `81791aa9f9966e2810a037835ea3cc5fe9ac161933716c11e5d2f3871168c458` |
| `mp-entities-vehicles-tail4` | Four concurrent clients, 260 ticks (`time 15000`, `nether=0`): occupied minecart interact refusal, furnace cart empty/non-coal/1-coal/2-coal fuel and push collisions, isolated storage cart splitStack/empty/range close, underwater mining, boat and saddled-pig mounted stats, 1-durability gold sword break, angry/tamed wolf non-meat/full-HP/injured/non-owner interactions, skeleton-killed creeper disc drop, creeper swell abort, yaw-wrap arrows, ridden cart in portal, logout while riding and sleeping | `de600e853a75e4ae1cf88a28f3e25f263b13cf5da46ef24d2782079eae307fd4` |
| `mp-fishing-boats-proj-tail` | Three concurrent clients, 300 ticks (`rain 300 1`): multi-player rain fishing bobber water/ground/entity hooking, boat riding/collisions/water-current pushing, snowballs/eggs/arrows/fireballs impact & water drag | `eb629388d146bb2df357ce49bfd0dc83cdf5e98f5b301d367b12c21e28906534` |
| `mp-mobs-wolves-tail` | Two concurrent clients, 235 ticks: wolf taming, 5x5 obstructed teleport scan, wet shake, bone head-tilt, `alertWolves`, pig saddle/ride/fall, sheep shear/dye, cow milk, ghast/slime/squid/spider/skeleton/zombie combat and fluids | `24b3b0cc81ec94b548a20b8c18759bc7c3664dec5ef4c93f1a1277b431e556e5` |
| `mp-nbt-reload-tail` | Two concurrent clients, 420 ticks: build & spawn entities (2 wolves with odd/even bone taming, paintings, arrows, carts, tile entities), fly 240 blocks away to trigger full chunk unload/save and return for NBT reload | `21455ca60651bcb465f07140456fbe68acd290bac7846eb22840d39ee591192b` |
| `mp-nether-weather-cave-tail` | Two concurrent clients, 280 ticks (`nether=1`, `rain 280 1`): Nether portal travel (`dim=-1` for 96 ticks), X/Z portals, dark cave ambient sound, non-op spawn protection, `/save-off`/`/save-all`/`/save-on`, Nether mobs and fire | `690e04194f41230581345f810feea300f458943fa843556d10c8ea7927b2577d` |
| `mp-pistons-buttons-tail3` | Two concurrent clients, 240 ticks: 6-direction sticky/normal piston push/pull/drop/unpushable/12-block limit, piston moving-window collisions, button 4-face raytrace and indirect powering | `32af33d4af9592a11dc8a853578add79095bc36bf233b6a09d7e3702b3c5fb96` |
| `mp-pistons-rails-tail` | Two concurrent clients, 240 ticks: piston orientation placement/retraction edges, curved/sloped/powered/detector rail switching, minecart boost/brake and slope reversal | `bde9b2be74564810c5ec68dcdf2c1ad2b5c0406e3d674fb95726f5303ceb4d78` |
| `mp-player-sleep-world-tail` | Three concurrent clients, 300 ticks (`time 15000`): all 4 bed orientations, obstructed wake-up search, occupied/too-far/monster/daytime sleep checks, player drowning/suffocation/ladder/sneaking/combat/damage scaling | `88d70f8e521434858690cdd2b49d110e35084c56dc39e8c779f6d77265e8b832` |
| `mp-redstone-tail` | Two concurrent clients, 260 ticks: dense redstone wire junction matrix, 4-direction repeaters at all 4 delays, torch burnout and recovery cycles, lever/button/plate/door/trapdoor/dispenser/note-block powering | `8189750d4334070847c2b4dc3a6c37218a850535160c7ee800e20861fa8495f6` |
| `mp-sleep-boats-fish-tail3` | Four concurrent clients, 360 ticks (`time 18000`, `rain 350 1`): 4-player 4-deep rain fishing with deterministic bites & raw fish catches (`EntityFish.catchFish` 6/6), Pig bobber hook, cow milking, TNT-blasted opposite boats, solo midnight sleep inside dark roofed room (`wakeUpAllPlayers` + `clearWeather`) | `9de528d89c9ba933abdbb41b486a8c8cdb7a6e19f94974f9f06a624d65e2d29c` |
| `mp-vehicles-mobs-tail2` | Three concurrent clients, 270 ticks: multi-player minecart/boat handoff, furnace/storage cart edges, wolf pack defense, slime split, creeper/skeleton/spider/ghast/pigzombie/squid/chicken/cow/pig/sheep behaviors | `4a87d1c312d825a869d3e7b14bb3675bdd3fb910c7ee34bde5983977d041b059` |
| `mp-world-chunk-teleporter-tail3` | Three concurrent clients, 180 ticks (`nether=1`): dark 4-walled slab/stairs light probe, exact `y=0`/`y=127` cross-chunk `ChunkCache` bridges, sloped/powered-rail minecart painting collision, ridden-cart TNT, portal travel | `22ffd2a7e2fb1f1e18ebaa613edc1018b92fcbaae615596b0d98fb64df2d0b0f` |
| `mp-world-sleep-fish-tail2` | Three concurrent clients, 310 ticks (`time 16000`, `rain 310 1`): world light/rain/snow/ice ticks, bed respawn & obstructed bed break, multi-player fishing/boat edge paths, entity portal/void/fire transitions | `aaa429802c7e3c57af5e9b3abdda0da964a14f7944f5d4556fbcc789123d6287` |
| `world-clock` | Two clients, 32,000 ticks (`digest-every 2000`, `observe-every 100`, level.dat `spawn -31 64 -53`, `rain 2000 0`, `thunder 2500 0`): full natural 24,000-tick day/night cycle, natural clear -> rain+thunder -> clear weather cycle (`t=2000`, `2500`, `11100`, `24300`), two all-players-sleeping night skips (standard time and `>6.44e9` long time), `/time set`/`add` jumps across `Integer.MAX_VALUE` (`2147483647`), `>2^32` long times, negative rollover (`-50`), and `ConsoleCommandHandler` `Integer.parseInt` overflow rejection | pending reseal |
| `save-cycles` | Two clients, 3,200 ticks (`digest-every 200`, `observe-every 20`, fresh world): `alice` builds an outpost 256 blocks east of spawn (outside `+-128` spawn protection and `bob`'s 10-chunk radius) with chest, smelting furnace (`61->62`), sign, dispenser, tuned note block, mob spawner, three minecart types, saddled pig, sheep, tamed wolf, creeper, boat, dropped item, and active repeater clocks; six `/save-all` + `logout` + 341-chunk unload + `/save-off`/`/save-on` + `login` + McRegion reload cycles plus movement-driven unload/reload | pending reseal |
| `rare-events` | Two clients, 12,000 ticks (`digest-every 1000`, `observe-every 40`, biome-border seed `17320110808`, level.dat `spawn -132 64 -165`, `time 13500`, `rain 12000 1`, `thunder 12000 1`): real `World.doRandomUpdateTicks` lightning strike at `(-134, 64, -35)` charging two creepers and converting two pigs to `PigZombie`, two natural `1%` `SpawnerAnimals` Spider Jockeys, six `1/8` and one `1/256` (4-chicken) `EntityEgg` hatches, `TileEntityMobSpawner` pig cycles, oak/spruce/birch sapling growth to full trees, wheat maturity (stage 7), and natural snow and ice formation | pending reseal |
| `float-drift` | Three clients, 6,000 ticks (`mobs=0`, `digest-every 500`, `observe-every 25`, fresh world): sustained 3D minecart roller-coaster loop (powered, curved, sloped, and detector rails) with ridden and unridden carts, fueled furnace minecart on a parallel oval loop, player-steered and current-driven boats in a water basin, and 30 waves of falling sand (torch/slab), cobweb-slowed falling gravel (`fallTime > 100`), and ballistic bow arrows | pending reseal |
| `mp-crowd-spawns-64` | 64 clients, 260 ticks (`max-players 64`): 32 log in together and stay where the server spawns them, 32 log in in the same tick and are sent to pads on an 8 x 4 grid 64 blocks apart, pace there, then return in two groups of 16 to one platform beside spawn | `ca6d88cdadc091e0f02c3c476a8d7e4f54d576e61b13d28eb129c6f9af67cfd0` |
| `mp-crowd-march-32` | 32 clients, 380 ticks: two squads of 16 march 210 blocks east and north on sky roads at 1.4 blocks a tick and back, across chunk borders, out of each other's view and into it again | `0de132f5112a61469d821fcf5797148a7b1602c8f72d43f133c0749edd0cf6c5` |
| `mp-crowd-mobfarm-32` | 32 clients, 400 ticks from dusk: a ring of sword-holding players around three waves of 48 mobs and the night spawner, each attacking the nearest mob of a rotating type | `aa2a7fb485f239c0545928e1f62e470f552bf5fd4a5ec3c0915d988080be8d36` |
| `mp-crowd-pvp-32` | 32 clients, 320 ticks: a glass-walled arena with swords, window-equipped iron armor and eight archers; deaths drop whole inventories, rounds every 60 ticks respawn and return everyone | `ca3847834a968188f83e12e5ee50fc395e2857d6241bf78dc7270a088807d6eb` |
| `mp-crowd-containers-16` | 16 clients, 420 ticks: each places a double chest and a furnace, fills the chest by window clicks and smelts iron; then all 16 keep one double chest open, one loses its connection with a stack on its cursor and one breaks the chest | `8527362f0cd136deccb1885f5ac2c71aae50e3a0ae6475555c0974bcfc8242c8` |
| `mp-crowd-churn-64` | 80 connections, 330 ticks (`max-players 64`): staggered logins and logouts, mid-action disconnects, reconnections, full-server refusals, a command-line whitelist, ban, pardon, kick and a second login under an online name | `5fde427af6c8524c9fdad5f66cb7a7e2e0c75e58158f393c7d4d1fad50c3568a` |
| `mp-crowd-join-64` | 66 connections, 220 ticks (`max-players 64`): 63 players log in in one tick, then a 64th joins and walks through them; a 65th is refused while 64 are online and accepted once one has left | `6c557b8dd5d44eccb4d77af28919df57207f851e4117c8caa15c1e5e7e2ab978` |

`m1-world.trace` (about 1.5 MB) is published next to its script; the others are frozen by hash.
`m1-world` exercises worldgen scheduled ticks (about 235,000 pending at setup), lava and water
flow, obsidian formation, gravel falling into caves, leaf decay checks, grass spread and cactus
growth.

The `generated-17320110800..04` scripts come from `suite-17320110800-5-400` and
`generated-17320110900` comes from `suite-17320110900-1-260` (`LockstepGenerator`, see its
javadoc for the activity list), all retimed by `LockstepRetime` for the writer schedule. They are
committed as text, so changing the generator never changes frozen evidence; regenerate and
refreeze deliberately. Today's generator writes `generated-17320110900` again for its seed (apart
from the spawn line); the five older suites came from an earlier generator.

### Crowd cases (`mp-crowd-*`)

The seven crowd cases run 16, 32 and 64 socketless clients on the official server and its
mapped twin with the same driver as every other version-2 case. They use the crowd inputs:
`max-players 64` (above the server's default 20), tick and client ranges, `fill` for sky
platforms at y 100 (above any terrain of seed `17320110707`, so players stand and walk on known
ground), and `eof`. A teleported client echoes the server's `Packet13` with `onGround` false and
keeps it, so each `tp` is followed two ticks later by `flying P 1`, as the vanilla client's next
physics tick would claim the ground; without it the server's player stays airborne and digs at a
fifth of its speed.

What the traces show:

- Each new player is sent one `MapChunk` per tick while fewer than 4 wait, so a player that keeps
  moving never holds its full 21 x 21 view; the squads of `mp-crowd-march-32` leave chunks past
  the 128-block spawn keep unloaded and saved behind them.
- The joining player of `mp-crowd-join-64` reaches the socket with 997 packets in one tick: its
  chunks, 63 `NamedEntitySpawn` and their equipment.
- A login with 64 players online is refused with `The server is full!`. The full-server check
  runs before the check for a player of the same name, so a second login under an online name is
  refused while the server is full and kicks the first one only below the limit.
- `whitelist on` from the console writes `white-list` to `server.properties` but does not enforce
  it: `ServerConfigurationManager.whiteListEnforced` is read once, in its constructor, so a player
  not on the list still joins until the server restarts.
- `eof` during a login closes the `NetLoginHandler` without a player; `eof` while digging, with a
  chest open and a stack on the cursor, or in the air removes the player through
  `handleErrorMessage`, and the same names log in again later.

Coverage (JaCoCo 0.8.12 over the official server JAR, 59-run aggregate before, 66-run after; the
crowd classes have no other entries in the unreachable ledger than the two shown):

| Class | Branches before | Branches after | Reachable |
| --- | --- | --- | --- |
| `EntityTracker` | 57 / 60 | 57 / 60 | 60 |
| `EntityTrackerEntry` | 122 / 136 | 122 / 136 | 136 |
| `PlayerManager` | 47 / 50 | 47 / 50 | 50 |
| `PlayerInstance` | 47 / 52 | 47 / 52 | 52 |
| `ServerConfigurationManager` | 57 / 90 | 62 / 90 | 90 |
| `NetServerHandler` | 190 / 226 | 190 / 226 | 226 |
| `NetLoginHandler` | 7 / 16 | 9 / 16 | 16 |
| `NetworkListenThread` | 8 / 10 | 8 / 10 | 9 |
| `EntityPlayerMP` | 81 / 94 | 81 / 94 | 91 |
| `ConsoleCommandHandler` | 71 / 112 | 75 / 112 | 112 |
| `Container` | 89 / 148 | 100 / 148 | 148 |
| `ContainerFurnace` | 16 / 32 | 20 / 32 | 32 |
| all classes | 10,289 / 12,653 | 10,326 / 12,653 | |

The crowd cases add 37 branches, 5 methods and 304 instructions. The tracker and player-manager
classes were already covered by the 2-4 client cases: their remaining branches are the
`equals` type checks of `EntityTrackerEntry`, the view-distance checks of the `PlayerManager`
constructor (the driver always writes `view-distance=10`), and in `NetServerHandler` mostly
`handleFlying` (13 of its 36 missed branches), whose guards answer packets a vanilla client does
not send. What the crowd cases add is evidence of the same
paths under load: 64 tracked players per tracker update, overlapping and diverging chunk views,
and many containers with many viewers, byte for byte in each client's `pk` hash.

### Offline lightning seed search (`mp-thunder-lightning`)

Beta 1.7.3's `World.doRandomUpdateTicks` checks each chunk in the player's `19 x 19` active chunk
square (`activeChunkSet`) once per tick during a thunderstorm (`getIsThundering()`): if
`rand.nextInt(100000) == 0`, it advances `updateLCG = updateLCG * 3 + 1013904223`, picks column
`(chunkX * 16 + ((updateLCG >> 2) & 15), chunkZ * 16 + ((updateLCG >> 10) & 15))`, takes
`y = getTopSolidOrLiquidBlock(x, z)`, and calls `addWeatherEffect(new EntityLightningBolt(world, x,
y, z))` when `canLightningStrikeAt(x, y, z)` passes (rain-capable biome and clear sky).

A strike needs no change to server code, only a world.rand stream that draws `0` there. The search
ran the case header (`seed 17320110707`, `mobs 1`, `preload 196`, level.dat `spawn 70 64 64`,
`time 6000`, `rain 10000 1`, `thunder 10000 1`, so both strengths start at 1) with one idle player
(`alice`, logged in at tick 1) for 300 ticks, for `rand-seed 17320111630 + 10k` and
`dist-seed = rand-seed + 2`, and listed every `EntityLightningBolt` that entered
`World.lightningEntities` (a throwaway print in the official twin, not committed). The search was
run again when the lockstep moved to the real network writer schedule: the player's chunks now
become active a tick later, which moves every strike.

| `rand-seed` | Strikes (tick: world `(x, y, z)`) |
| --- | --- |
| `17320111630` | none |
| `17320111640` | 54: `(-8, 67, -54)` |
| `17320111650` | none |
| `17320111660` | 114: `(182, 65, 146)`; 132: `(168, 64, 191)` |
| `17320111670` | none |
| `17320111680` | none |
| `17320111690` | **86: `(16, 64, -47)`, rel `(-54, 64, -111)`** |
| `17320111700` | none |
| `17320111710` | none |
| `17320111720` | none |

`mp-thunder-lightning.script` freezes `rand-seed 17320111690`: a plank-floored, cobblestone-walled
pen is built around `(16, 64, -47)` at ticks 78-80 and two `Creeper`s, a `Pig` and a `Zombie` are
spawned in it at tick 83. The bolt still falls on `(16, 64, -47)` at tick 86: the pig becomes an
`EntityPigZombie` and both creepers are charged. No fire is lit: `EntityLightningBolt` places fire
only at difficulty 2 or more, and a Beta 1.7.3 server with monsters is at difficulty 1. alice then
flies over and drops into the pen, where a charged creeper explodes next to her.

An earlier version of this case set `difficulty 2`, which no Beta 1.7.3 server can have, and
wrote the weather after the World constructor, so the storm started at strength 0.

### Deterministic seed searches (`rare-events`)

`rare-events.script` rolls every rare Beta 1.7.3 event through unmodified vanilla RNG paths on
biome-border world seed `17320110808` (`spawn -132 64 -165`, `rand-seed 17320115001`,
`dist-seed 17320115002`, `entity-seed 17320115004`, level.dat `time 13500`, `rain 12000 1`,
`thunder 12000 1`):

- **Snow/ice and rain biome border**: around spawn `(-132, 64, -165)`, 257 preloaded chunks lie in
  Taiga/Tundra (snow-capable, forming 179 snow layers `78` and 36 ice blocks `79` around `alice`),
  while 160 blocks south (`bob`'s station) lies in a rain-capable biome where `canLightningStrikeAt`
  passes.
- **Natural lightning strike**: `World.doRandomUpdateTicks` strikes `(-134, 64, -35)` (`rel=(-2, 64,
  130)`) during ticks `9440..9480`, turning two penned pigs (`eid 10703, 10704`) into `PigZombie`
  (`eid 10706, 10707`), charging two creepers (`eid 10701, 10702`), and lighting fire (`51`) on the
  plank floor inside `EntityLightningBolt.onUpdate` (which places fire on re-flash without a
  `difficultySetting >= 2` check).
- **1% Spider Jockeys**: `SpawnerAnimals` naturally rolls two Spider Jockeys at ticks `18`
  (`Spider 331` + `Skeleton 332`) and `2880` (`Spider 8631` + `Skeleton 8632`).
- **1/8 and 1/256 egg hatches**: each `EntityEgg` seeds its `Entity.rand` with
  `new Random(17320115004 + entityId)`. After three `nextGaussian()` calls in
  `setThrowableHeading`, `eid 11115` (thrown at tick `10356`) rolls `nextInt(8) == 0 &&
  nextInt(32) == 0`, hatching four chickens (`eid 11116..11119`) at tick `10358`, alongside six
  `1/8` single-chicken hatches.
- **Growth and spawners**: 10 saplings grow to full oak, spruce, and birch trees, two wheat plots
  reach stage 7 maturity (`meta 7`), and a lit grass-pad `TileEntityMobSpawner` spawns 16 pigs.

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
`local/evidence/1.2.5/<variant>/server-simulation/PIN`. See [Minecraft 1.2.5 mod variants](mods-1.2.5.md)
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

## Limits

- Version-1 scripts keep their idle anchor logged in without the network path.
- Clients have no physics beyond gravity and do not predict block changes; a move into a wall is
  corrected by the server's teleport, which the client echoes.
- `interact`/`attack` pick their target from server state (the nearest entity of a type), as an
  aiming client would see it; the client does not track entity spawn packets.
- Block changes are per-tick differences: a cell changed and restored inside one tick is invisible
  except through its consequences. Light is covered only by the periodic digests.
- Online mode, the `NetworkMasterThread` timeout, the send-queue overflow and the 1200-tick read
  timeout (every playing client sends a packet each tick) are not exercised.
- The writer schedule is one schedule the real server can have, not the only one: a 1.2.5
  writer's loops of a tick all run after the tick, so the tick's packets leave in `sendPacket`'s
  data and chunk alternation rather than interleaved with the tick, and the timer wakes of a Beta
  1.7.3 writer fall at the end of a tick.

## Open problems

- Beta 1.7.3: the earlier mapped-vs-official divergence on a bare `EntityArrow` hit by an
  explosion (`AxisAlignedBB.intersectsWith` / `cz.a` floating-point NaN-bias inversion) is resolved
  by Worldline's hash-pinned patched Fernflower build (`toolchains/artifacts/fernflower.properties`;
  see [recompile defects](../concepts/recompile-defects.md)). Bare `Arrow` spawns are re-enabled in
  `GeneratedWorldInputs`, and `arrow-explosion` freezes the regression in the lockstep suite.
- Minecraft 1.2.5: the bare-arrow explosion divergence (`fp.a`, the same NaN-bias inversion) is
  gone since the 1.2.5 workspace is recompiled with the patched Fernflower. A version-4 script
  with `@ 1 spawn 2 ~0 0 Arrow 0` and `@ 2 spawn 1 ~0 0 PrimedTnt 0` (the `world-only` header with
  `anchor none`) now matches in all 4 processes, the arrow taking `motionX=3fe8bc5631d6cd01` in
  both twins (trace `2669eced58903774441fe7aac7d8093fd04b743b3f0e654f1d8fd36bb29d0b7b`). Bare arrows,
  End boss fights (`EntityDragon` crystal destruction, death animation, egg, and exit portal), and
  1.2.5 weather/village/enchanting/brewing mechanics are exercised in the 24 tail scripts. See the
  [Minecraft 1.2.5 reference](mc-1.2.5.md).

### Intermediate light values

On a vanilla Beta version 1 or 2 script, `observe-light-updates 1` samples the first world-tick
light queue with at least two pending regions. The recorder copies the bounds of those two entries
before either is removed. Immediately after the first update returns, it reads sky and block light
in their union from already loaded cells, in coordinate order. The `midlight` lines appear under
the corresponding tick. Setup lighting, queue positions and Java object identities are outside
this observation. Scripts that omit the key keep their original trace bytes.

The `vanilla/lighting` entry runs through `--server-lockstep verify-lighting`. Its full freeze
uses `--server-lockstep freeze-lighting`. The sensitivity view for a single frozen case is
`python3 -B oracles/harness/sensitivity/run.py light-order --case light-pair`. To measure the
existing vanilla corpus, run `python3 -B oracles/harness/sensitivity/light_campaign.py`. This
runs each opt-in script on the official server, on its unmodified recompile, and on the recompile
with the light-order intervention. It authenticates the official trace's legacy projection against
the original frozen case. An optional `--before ATLAS.json` validates the earlier controls, and
`--extra-script PATH` includes a separately frozen case with an adjacent SHA-256 file.

The queue-order mutation ran in every one of the 45 legacy cases. Their original observations
matched the official server in all 45. With intermediate light enabled, ten cases exposed the
inversion. The first difference occurred at tick 1 in `bigtree-ceiling`, `block-physics`,
`m2-inputs`, `mushroom-spread` and `repeater-piston-race`. It occurred at tick 3 in
`generated-17320110803`, `generated-17320110804`, `mp-minecart-collisions`,
`mp-piston-moving-window` and `mp-pvp-wolves-handoff`. The other 35 cases matched even with the
mutation active. Across the 45 cases, 20 of the 214 intermediate readings differed in block light.
Every unmodified recompile reproduced the complete official observation. Removing the intermediate
readings and restoring the legacy headers reproduced the original frozen hash for every case.

The separate two-tick `light-pair` case places one glowstone block. Of its 342 intermediate
readings, 36 differ in sky light and one differs in block light. The first difference is sky light
at (6, 64, -58), which changes from 0 to 14.

Five additional `vanilla/lighting` cases (`light-chunk-edges`, `light-population-nether`,
`light-reload-cascade`, `light-sky-decay`, `light-world-edges`) freeze 4/4 official and mapped
coverage over chunk borders (`x=0/15`, `z=0/15`), chunk population and Nether skylight suppression
(`hasNoSky`), chunk unload/reload cascades and `MetadataChunkBlock` overlap coalescing, sky decay,
and `Y=0`/`Y=127` plus safe near-world-edge light updates without modifying `light-pair`. A seventh,
`light-night-mobs`, runs from late night to full day around one player: light decides where monsters
spawn, torches keep them away, and sunrise sets them on fire. Across all
<!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> `vanilla/lighting` cases (`census/subsystems/lighting-coverage.tsv`), official-JAR JaCoCo coverage across the <!-- worldline:value cov.b173.lighting.methods -->43<!-- /worldline:value --> pure lighting methods (`World`, `Chunk`, `MetadataChunkBlock`, `NibbleArray`, `WorldProvider`, `WorldProviderHell`) is <!-- worldline:value cov.b173.lighting.raw_methods_pct -->41 / 43 (95.3%)<!-- /worldline:value --> methods, <!-- worldline:value cov.b173.lighting.raw_instr_pct -->2,170 / 2,247 (96.6%)<!-- /worldline:value --> instructions, and <!-- worldline:value cov.b173.lighting.raw_branches.compact -->275/330<!-- /worldline:value --> raw (<!-- worldline:value cov.b173.lighting.reach_branches.compact -->275/308<!-- /worldline:value --> = <!-- worldline:value cov.b173.lighting.reach_branches.pct -->89.3%<!-- /worldline:value --> ledger-reachable) branches. The `var8` flag of `MetadataChunkBlock.func_4107_a`, written `false` once and never again, is in
the ledger (`local-const-only`, 5 branches). The branches still unhit, by method:

- `±32,000,000` guards of `getBlockLightValue_do` (4), `getHeightValue` (1), `getSavedLightValue`
  (4) and `setLightValue` (4): they need loaded chunks past the border. On the server a chunk past
  the border loads only around a player; an Overworld player there never finishes the light drain
  (sky light past the border reads 15, the period-1 loop of `canExistingBlockSeeTheSky`, whose 4
  guards are `nonterm-branch` rows), and the lighting scripts have no player in the Nether.
- `y < 0`, `y >= 128` and missing-chunk guards of `setLightValue` (3), `getSavedLightValue` (1)
  and `canExistingBlockSeeTheSky` (3): their only callers in the drain, `func_4107_a` and
  `neighborLightPropagationChanged`, clamp the box to `0..127` and skip cells near a missing
  chunk first.
- `EnumSkyBlock` has two values: the third outcome of `Chunk.getSavedLightValue`,
  `Chunk.setLightValue`, `neighborLightPropagationChanged` and `func_4107_a` (4).
- Sky updates in a world without sky (`hasNoSky` with `EnumSkyBlock.Sky`) in
  `neighborLightPropagationChanged` and `func_484_a` (6): the Nether cases queue no sky update.
- Caps: a box over 32,768 cells in `func_4107_a` (the largest box queued is 3 x 128 x 3), more than
  1,000,000 queued boxes in `func_484_a`, recursion 50 deep in `func_6156_d` and `func_484_a`, and
  a box reaching below y 0 (5).
- The boolean parameter of `func_484_a` (1): its only caller, `scheduleLightingUpdate`, passes
  `true`.
- Empty chunks (`func_21101_g`) in `func_4107_a` and `func_484_a` (2): the server never lights an
  `EmptyChunk`.
- `Chunk.func_353_b` (3): a generated column transparent down to y 1, or Nether skylight
  generation; generation always places bedrock at y 0 and stone above it.
- `Chunk.func_339_g` (1), a block change that leaves the column height unchanged in that branch,
  and `WorldProvider.calculateCelestialAngle` `> 1.0F` (1), which the angle formula cannot exceed.
