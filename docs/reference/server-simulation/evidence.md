---
title: Server simulation evidence
description: The frozen Beta 1.7.3 server cases and the searches that chose their seeds.
status: stable
since: 2.0
---

# Server simulation evidence

Part of [Server simulation](../server-simulation.md).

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
