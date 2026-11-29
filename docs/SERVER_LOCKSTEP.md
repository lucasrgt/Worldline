# Server lockstep oracle

The lockstep oracle runs the official Beta 1.7.3 dedicated-server simulation tick by tick with no
network, no wall clock and no worker threads, and writes the whole observable world state after
every tick. A reimplementation replays the same script and diffs its own state against the trace,
so the first divergent tick and field are found directly instead of through hand-written scenario
smokes.

```text
java tools/harness/Gate.java --server-lockstep verify                # frozen evidence, 4 processes each
java tools/harness/Gate.java --server-lockstep freeze                # rewrite the frozen evidence
java tools/harness/Gate.java --server-lockstep m1-world              # one evidence script, unchecked
java tools/harness/Gate.java --server-lockstep generate-SEED[-TICKS] # seeded random inputs (200 ticks)
WORLDLINE_LOCKSTEP_SCRIPT=path java tools/harness/Gate.java --server-lockstep run
```

Every run executes the script in two mapped processes (`MappedLockstepMain`, compiled against the
RetroMCP-recompiled server in `local/workspaces/b1.7.3/minecraft_server/bin`) and two official
processes (`OfficialLockstepMain`, compiled against the untouched server JAR named by
`artifacts/minecraft-b1.7.3-server.properties`, whose SHA-256 is checked). All four traces must be
byte-identical. Two runs per twin prove run-to-run determinism; mapped against official proves the
driver does not depend on decompiler artifacts. Outputs go to `.worldline/lockstep/`; the agreed
trace of each evidence script is left at `.worldline/lockstep/<name>.trace`.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/ServerLockstep.java` | Builds both twins, runs four processes, compares, checks evidence |
| `tools/harness/ServerLockstepScripts.java` | Seeded script generator |
| `tools/harness/ServerLockstepCoverage.java` | Optional JaCoCo coverage of the official JAR |
| `tools/harness/lockstep/common/` | Name-independent driver, script parser, observer, trace writer, seeding |
| `tools/harness/lockstep/launcher/` | Class loader that seeds every game `new Random()` (JDK-internal ASM) |
| `tools/harness/lockstep/mapped/`, `official/` | The only name-dependent code: one `LockstepGame` each |
| `tools/harness/lockstep/evidence/` | Frozen scripts, SHA-256 files, and published traces |

Only `LockstepGame` implementations, the network sink and the Random-role table differ between
twins; every decision about order, seeding and output lives in the shared code.

## Simulation boundary

`LockstepGame.create` reproduces `MinecraftServer.startServer`/`initWorld` for the overworld without
starting the server: a `PropertyManager` with default `server.properties` in the run directory,
`ServerConfigurationManager`, both `EntityTracker`s, a `SaveOldDir` save handler in the run
directory, one `WorldServer` (dimension 0), its `WorldManager`, `difficultySetting` and
`setAllowedSpawnTypes(mobs, mobs)` as `spawn-monsters`/`spawn-animals` would set them, and
`spawnPeacefulMobs = mobs`. The spawn area is preloaded with the server's own loop
(`loadChunk((spawn + d) >> 4)` for `d` in `-preload..preload` step 16, lighting drained after each
chunk); the dedicated server uses 196.

The anchor is an idle player logged in through `ServerConfigurationManager.playerLoggedIn`: a real
`EntityPlayerMP` whose `NetServerHandler` is a packet sink allocated without its constructor (which
needs a socket). It never sends packets, so it never moves, but it anchors random ticks
(`doRandomUpdateTicks` only covers chunks within 9 of a player), mob spawning, despawning, the
player-manager chunk view (21 x 21 chunks) and entity tracking exactly like a connected client that
stands still. Scripted block use and digging go through its `ItemInWorldManager`.

Each tick mirrors `MinecraftServer.doTick` for the overworld:

1. `AxisAlignedBB.clearBoundingBoxPool`, `Vec3D.initialize`;
2. `World.tick` (weather, spawning, chunk unloading, time, autosave, scheduled ticks, random ticks);
3. `while (func_6156_d())` lighting drain; `World.updateEntities`;
4. the script inputs for this tick, where the server would process network packets;
5. `ServerConfigurationManager.onTick` and both `EntityTracker.updateTrackedEntities`.

The entity tracker is part of the simulation: `EntityTrackerEntry` snaps an entity's position to
the 1/32 grid when it sends a teleport (every 400 tracker updates or after a large move), and the
spawn packet of an `EntityItem` snaps the item's position when a player starts tracking it.

## Script format (`lockstep-script 1`)

Header lines are `key value`; `#` starts a comment. Required keys: `seed` (world seed), `rand-seed`,
`dist-seed`, `math-seed`, `entity-seed`, `container-seed`, `mobs` (`0`/`1`), `preload` (0..196
blocks), `anchor` (`dx y dz` relative to the spawn point, or `none`), `ticks`, `digest-every`.
Inputs are `@ TICK OP ...`; `x`/`z` are relative to the spawn point and `y` is absolute or `~K`
(`World.getHeightValue(x, z) + K` when applied):

| Op | Effect |
| --- | --- |
| `set x y z id meta` | `setBlockAndMetadataWithNotify` |
| `fluid x y z water\|lava` | `setBlockAndMetadataWithNotify(8 or 10, 0)`, the bucket's write |
| `use x y z side item count damage` | `ItemInWorldManager.activeBlockOrUseItem` with that stack in hand |
| `ignite x y z side` | `use` with flint and steel (259) |
| `break x y z` | `ItemInWorldManager.func_325_c` (finished digging, empty hand) |
| `spawn x y z Name yaw` | `EntityList.createEntityInWorld`, position `(x + 0.5, y, z + 0.5)`, `entityJoinedWorld` |
| `item x y z id count damage` | `EntityItem` at the cell centre, pickup delay 10, `entityJoinedWorld` |

## Trace format (`lockstep-trace 1`)

Lines are separated by `\n`. Doubles and floats are raw IEEE-754 bits in lowercase hex
(`Double.doubleToRawLongBits`, `Float.floatToRawIntBits`); Random states are the 48-bit internal
seed of `java.util.Random` in hex.

```text
lockstep-trace 1
script <sha256 of the script bytes>
seeds world=.. rand=.. dist=.. math=.. entity=.. container=..
config mobs=.. preload=.. ticks=.. digest-every=..
spawn <x> <y> <z>
anchor <entityId> <x bits> <y bits> <z bits>        (absent when anchor is none)
setup <summary>                                     (state before tick 1)
...observation lines for the setup state, then its h lines...
d 0 blocks=<sha256> meta=<sha256> light=<sha256>
t <tick> <summary>
i <op> <x> <y> <z> <args...> <1|0>                  (inputs applied this tick, resolved coordinates)
...observation lines...
d <tick> ...                                        (every digest-every ticks and after the last)
end <line count>
```

`<summary>` is `time=<world time> rng=<World.rand> math=<Math.random() generator> dist=<distHashCounter>
cave=<ambientTickCountdown> rain=<rainTime>:<raining> thunder=<thunderTime>:<thundering>
pending=<count>/<first 16 hex of SHA-256 of "x,y,z,id,time;" per scheduled tick in TreeSet order>
chunks=<loaded> entities=<loadedEntityList size> next-id=<Entity.nextEntityID>`.

Observation lines, in this order:

- `c+ <cx> <cz>` / `c- <cx> <cz>`: chunk loaded or unloaded since the previous observation (all
  chunks appear as `c+` at setup);
- `b <x> <y> <z> <id> <meta>`: every cell whose block id or metadata differs from the previous
  observation, sorted by x, then z, then y (intermediate states inside one tick are not shown);
- `h <cx> <cz> <hash>` (setup state only): first 16 hex digits of SHA-256 over the chunk's
  32768-byte block array followed by its 16384-byte metadata array, one line per loaded chunk in
  (cx, cz) order, so terrain can be compared chunk by chunk even when the loaded sets differ;
- `e <id> <name> <posX> <posY> <posZ> <motionX> <motionY> <motionZ> <yaw> <pitch> <onGround>
  <isDead> <fallDistance> <fire> <extra> rng=<Entity.rand>`, one per entity in
  `World.loadedEntityList` order. `name` is the `EntityList` id (`Player` for the anchor). `extra`
  is `item=<id>:<count>:<damage>,age=<n>,pickup=<n>` for items, `block=<id>,fall=<n>` for falling
  blocks, `fuse=<n>` for primed TNT, `hp=<n>` for living entities, otherwise `-`.

Digests hash every loaded chunk in (cx, cz) order. Each chunk contributes an 8-byte big-endian
`cx, cz` header and then its raw array: `blocks` is the 32768-byte id array (index
`x << 11 | z << 7 | y`), `meta` the 16384-byte metadata nibble array (low nibble = even index),
`light` the sky-light then block-light nibble arrays.

The trace hash is the SHA-256 of the complete file, printed as `LOCKSTEP_TRACE_SHA256=`.

`WORLDLINE_LOCKSTEP_DUMP=<dir>` additionally writes each setup chunk as `<dir>/<cx>.<cz>.bin`
(the 32768-byte id array followed by the 16384-byte metadata array). It is a debugging aid for
reimplementations comparing terrain cell by cell; the trace does not change.

## Determinism

Every point below was checked in the decompiled server and is enforced or recorded by the driver.

| Source | Treatment |
| --- | --- |
| `World.rand = new Random()` (unseeded) | Rewritten to `new Random(rand-seed)` |
| `World.distHashCounter = new Random().nextInt()` | Rewritten to `new Random(dist-seed).nextInt()` |
| `World.ambientTickCountdown = rand.nextInt(12000)` | Natural first draw of the seeded `World.rand` |
| `World.generateSpawnPoint` draws from `World.rand` | Runs naturally on the seeded generator |
| `Entity.rand = new Random()`; constructors such as `EntitySquid` and `EntitySlime` draw from it | Rewritten to `new Random(entity-seed + entityId)` (`entityId` is assigned first) |
| `BlockChest`, `BlockFurnace`, `BlockDispenser` private generators | `new Random(container-seed + blockID)` |
| `Item.itemRand` (static) | `new Random(container-seed - 1)` |
| `TileEntityDispenser.dispenserRandom` | `new Random(container-seed - 2)` for every dispenser |
| `Explosion.ExplosionRNG` (fire placement of flaming explosions) | `new Random(container-seed - 3)` per explosion |
| Other no-arg generators (`WorldGenBigTree`, `MapGenBase`, noise defaults, `Teleporter`, `NetLoginHandler`) | `new Random(0)`; all are reseeded before use or unused here |
| `Math.random()` (`EntityItem`, `EntityLiving`, `EntityTNTPrimed` constructors, lava fizz particles, bucket particles) | Its JVM-wide generator is reseeded with `math-seed` before the world exists; its state is traced |
| `Entity.nextEntityID`, `NextTickListEntry.nextTickEntryID` (static counters) | One fresh JVM per run; `next-id` is traced |
| `World.lockTimestamp`, `PlayerNBTManager` session time, region-file timestamps, `WorldInfo.LastPlayed`, `Packet.creationTimeMillis` | Wall clock reaches only files and packets, never simulation state |
| `MinecraftServer` constructor starts `ThreadSleepForever` | A daemon thread that only sleeps; no other thread is started |
| `HashSet`/`HashMap` iteration (`activeChunkSet`, `eligibleChunksForSpawning`, redstone wire updates, explosion blocks, chunk tile-entity maps, tracker player sets) | All keys hash by value; iteration order depends only on the JDK, which is pinned to 21 (the runner refuses another feature release) |

The rewrite is done by `LockstepLauncher`, a class loader whose parent is the platform loader. It
replaces each `NEW java/util/Random; DUP; INVOKESPECIAL <init>()V` in a game class with
`LockstepRandom.create(owner, declaringClass, ordinal)`; no other instruction changes. The twin maps
declaring classes to roles (`World`/`dj`, `Entity`/`lq`, ...). This needs
`--add-exports java.base/jdk.internal.org.objectweb.asm[.tree]=ALL-UNNAMED`; reading `Random` state
and seeding `Math.random()` need `--add-opens java.base/java.util` and `java.base/java.lang`.

A reimplementation must therefore seed the same generators the same way: `World.rand` from
`rand-seed`, each entity's generator from `entity-seed + entityId` at construction, and a single
JVM-wide `Math.random()` sequence from `math-seed`.

## Frozen evidence

| Script | Content | SHA-256 |
| --- | --- | --- |
| `m1-world` | World only, mobs off, 196-block preload (625 chunks), idle anchor, 100 ticks; trace published | `5849ca85b468b81894396c57cc6d514a83c63fd7cac7b7cb50f18b81e2eef0d1` |
| `m2-inputs` | M1 world, mobs on, 36-block preload, 45 generated inputs (seed 17320110708), 100 ticks; hash only | `6234f8195a903652af9c9cce05b8a94d1eff86eb6f100b0bced7c712e72b2c0f` |

`m1-world.trace` (about 1.5 MB) is published next to its script. M1 exercises worldgen scheduled
ticks (about 235,000 pending at setup), lava and water flow, obsidian formation, gravel falling
into caves, leaf decay checks, grass spread and cactus growth. `m2-inputs` is frozen by hash only
because its trace is about 3 MB; `verify` leaves it at `.worldline/lockstep/m2-inputs.trace`.

## Coverage

`WORLDLINE_LOCKSTEP_COVERAGE=1` with any `--server-lockstep` selector runs the first official
process under the JaCoCo 0.8.12 agent, which must be placed in `local/jacoco/` (Maven Central
`org.jacoco.agent-0.8.12-runtime.jar` and `org.jacoco.cli-0.8.12-nodeps.jar`; never committed).
The lockstep class loader dumps every game class exactly as it defined it (`-Dlockstep.dump`),
so execution data matches the rewritten bytes; classes the run never loaded are added from the
JAR so the totals cover all of it. The agent does not change the trace: covered runs still produce
the frozen hashes. Output goes to `.worldline/lockstep/coverage/`: `<name>.exec`, an HTML report,
an XML report, and `<name>-methods.tsv` listing every official method that ran under its mapped
name with covered instructions and branches.

| Script | Methods run | Instructions | Branches |
| --- | --- | --- | --- |
| `m1-world` | 980 / 3288 | 38811 / 125677 | 2635 / 12653 |
| `m2-inputs` | 1293 / 3288 | 49124 / 125677 | 3654 / 12653 |

The totals include the network, login, console and client-only paths the oracle never enters.

## Limits

- One overworld. The nether `WorldServerMulti` is not created; `allow-nether` paths are not traced.
- The anchor never moves, never sends packets and is never kicked; real players drive
  `EntityPlayerMP.onUpdateEntity` through packets, which this oracle does not model.
- Block changes are per-tick differences: a cell changed and restored inside one tick is invisible
  except through its consequences.
- Light is covered only by the periodic digests.
