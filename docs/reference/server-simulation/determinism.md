---
title: Server simulation determinism
description: How the stepped server matches a real one, and which sources of chance are fixed.
status: stable
since: 2.0
---

# Server simulation determinism

Part of [Server simulation](../server-simulation.md).

## Fidelity to a real server

| Real server | Version-2 oracle |
| --- | --- |
| `startServer` reads `server.properties` | same keys and reads; online mode is off, so no session server is contacted and `NetLoginHandler.rand` is never used. A script with `online-mode 1` turns it on against a stand-in inside the JVM, and one with `start server` runs the real `startServer` |
| TCP sockets, reader and writer threads | `LockstepConnection`; packets are decoded with `Packet.readPacket` and encoded with `Packet.writePacket`, so every handler runs on real packet objects |
| Writer thread drains the send queue over time | `LockstepConnection` keeps NetworkManager's data and chunk-data queues, its `sendPacket` (one data and one chunk packet per call, the 50-call warm-up), its send-queue byte count and the 5120-byte buffer, and runs the writer's loop on `NetworkWriterSchedule`, the class the wire oracle's `WireWriterModel` runs. A Beta 1.7.3 writer is woken by `processReadPackets` and `NetworkListenThread`, flushes what it drained at the previous wake and drains again after the tick; one that nothing wakes (a kicked player) loops when its 100 ms sleep ends, two ticks later. A 1.2.5 writer loops 25 times after each tick. So `getNumChunkDataPackets` counts the queued chunk packets (the `< 4` MapChunk and `<= 2` map-data limits act), the first MapChunks wait for the warm-up, and on Beta 1.7.3 a packet reaches the client one tick after it was queued unless a buffer overflow flushes it sooner |
| Packets queued after `networkShutdown` | never sent: the writer thread stops once `isRunning` is false. Closing the stream flushes what the writer already drained, so a Beta 1.7.3 client still receives the previous tick's packets. `serverShutdown` refuses new packets, and its 2 s `ThreadMonitorConnection` shuts the connection down 40 ticks later |
| Network timing | the client reads what reached its socket at the end of the tick; its reply arrives in the next tick's network phase |
| `NetworkAcceptThread` creates `NetLoginHandler` and `NetworkManager` | both allocated without constructors, with the constructors' field values; every later call is the game's |
| `initWorld` | same order, both worlds always constructed, preload 196 around each ticked world's spawn |
| `doTick` | same order; the GUI `IUpdatePlayerListBox` list and the login throttle map are empty |
| Players | real `EntityPlayerMP` from `ServerConfigurationManager.login`, spawn offset from the player's own seeded `Random` |
| Clients | scripted protocol-14 clients with the reactions listed above; no client physics beyond gravity, no client-side prediction of block changes |
| Console | only commands ops send by chat (`commandLineParser`); no stdin reader |
| Version 1 | the idle anchor is logged in with `playerLoggedIn` directly and never sends packets; kept for `m1-world` and `m2-inputs` |

### Main prefix

`MinecraftServer.main` calls `StatList.func_27092_a()` at bytecode offset 0, before
`new MinecraftServer()` at offset 3: `gg.a()` in Beta 1.7.3, `ky.a()` in 1.2.5 and
`class_217.method_748()` in the Babric intermediary (`C_95106612.m_06653079()` in Ornithe's Calamus
gen2). The method is empty, but the call
class-initializes `StatList`, whose `<clinit>` reads `Block.blocksList`, so `Block` and `Item`
finish their static initialization before the server exists. Each oracle that builds the server
itself (the lockstep twins, the saves, terrain and census twins, and the wire fixture builders)
calls it first and then follows `startServer` in its order. The wire oracle's server runs the real
`startServer` after the same call (`WireTickServer`).

| Offset b1.7.3 / 1.2.5 | Real server | Oracle |
| --- | --- | --- |
| `main` 0 / 0 | `StatList.func_27092_a()` | called first |
| `main` 3 / 3 | `new MinecraftServer()` | called |
| `main` 11-37 / 11-37 | `isHeadless`, `ServerGUI.initGui` | skipped: headless |
| `main` 40-50 / 40-50 | `ThreadServerApplication` runs `startServer` and the loop | the twin's own thread |
| `startServer` 1 / 1 | `ConsoleCommandHandler` | called |
| 12-27 / 12-27 | `ThreadCommandReader` | skipped: no stdin reader |
| 30 / 30 | `ConsoleLogManager.init` | skipped: log handlers only |
| 87 / 79 | `new PropertyManager("server.properties")` | called |
| 110-168 / 103-195 | `server-ip`, `online-mode`, `spawn-animals`, (`spawn-npcs`), `pvp`, `allow-flight`, (`motd`) | read in this order |
| 192 / 236 | `server-port` | read; nothing binds it |
| 250 / 303 | `NetworkListenThread` | allocated without its constructor |
| 359 / 412 | `ServerConfigurationManager` | called |
| 375-399 / 428-464 | `EntityTracker` for 2 / 3 dimensions | called |
| 409-426 / 476-641 | `level-name`, `level-seed` (and `level-type`, `max-build-height`) | read |
| 431 / 511 | `new Random().nextLong()` for an empty seed | skipped: `level-seed` is always set |
| 523 / 698 | `initWorld` | reimplemented (above) |

Loaders keep this order. The ModLoaderMP overlay's `main` also starts with `gg.a()` and its
`startServer` calls `ModLoader.Init` at offset 34, after `ConsoleLogManager.init`
(`LockstepLoaderHooks.init`). Forge 3.3.8's `main` starts with `ky.a()`. Under Knot the game runs
the official `main` remapped, and no StationAPI or Ornithe mixin targets it, so the intermediary
twin, which LockstepRemap generates from the official twin, makes the same call first.
`census/run-loop/server-main-census.tsv` and `census/run-loop/server-main-census-1.2.5.tsv` list every call and
field write of the official `main` and `startServer` with what each mapped twin does with it;
`gate/ServerMainCensusCheck.java` (gate step `server-main-census`) checks them against
the server JARs and fails when a harness source constructs `MinecraftServer` before StatList init.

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
| Second `World` instance (the nether `WorldServerMulti`, version 2) | Its `distHashCounter` and `World.rand` generators use `nether-dist-seed` and `nether-rand-seed`; instances are counted at their `distHashCounter` site |
| `Teleporter` field `new Random()`, drawn once (`nextInt(4)`) when a portal is created | `new Random(0)` for every teleport, so a created exit portal's orientation offset is fixed; a reimplementation must draw the same |
| `EntityPlayerMP` spawn offset (`rand.nextInt(20) - 10` twice) | Comes from the player's own seeded `Entity.rand` (`entity-seed + entityId`) |
| `NetLoginHandler.rand` (static, online mode only) | Seeded 0 and never drawn: online mode is off |
| Logger and `System.out` lines (moved wrongly, logins, commands) carry wall-clock timestamps | They reach only the process log, never the trace |
| Socket timing: when a client's packets and replies arrive | Fixed by the oracle: script packets and replies queued before a tick's network phase are all handled in it |
| `EntityPlayer.timeUntilPortal` starts at 20 and every portal touch while it is positive resets it to 10 | Not a hazard but a trap for scripts: a portal lit under a player during its first 20 ticks never sends it; `nether` lights it at tick 30 |
| All socketless clients share the loopback address | `/ban-ip 127.0.0.1` would lock out every later login; the generator bans another address |
| Invalid inputs that throw inside the game | A bare `FallingSand` (block id 0) makes `EntityTrackerEntry.getSpawnPacket` throw once a player tracks it, and a piston facing 6 or 7 indexes past `Facing` arrays; the generator never writes them, and any such exception fails the run |

The rewrite is done by `LockstepAgent`, a `-javaagent` whose `ClassFileTransformer` sees every
class defined by any class loader below the application loader: `LockstepLauncher` (whose parent is
the platform loader), and any loader the game or a mod loader creates. The JVM calls it at
`defineClass`, so it runs after any loader-side transformation such as Mixin. It replaces each
`NEW java/util/Random; DUP; INVOKESPECIAL <init>()V` in a game class with
`LockstepRandom.create(owner, declaringClass, ordinal)`; no other instruction changes. The twin maps
declaring classes to roles (`World`/`dj`, `Entity`/`lq`, ...). This needs
`--add-exports java.base/jdk.internal.org.objectweb.asm[.tree]=ALL-UNNAMED`; reading `Random` state
and seeding `Math.random()` need `--add-opens java.base/java.util` and `java.base/java.lang`.

The harness writes a policy file for every process (`lockstep-policy 1`): the twin's own classes,
the game classes (official JAR or mapped classes), and for a mod variant each loader and mod archive
with its SHA-256 (hashed again by the agent) and the hazards its PIN lists. The agent decides by
each class's code source:

| Code source | Treatment |
| --- | --- |
| twin classes, JDK proxies | defined unchanged |
| official JAR or mapped classes | seeded-Random rewrite |
| pinned loader or mod archive | hazard scan, then the rewrite: `create` (vanilla roles) for a class that replaces an official class of the same name, `createMod` for every other class |
| no code source on a Knot launch, Mixin-generated (`org/spongepowered/asm/synthetic/...` argument holders, `...$Anonymous$...` copies of a mixin's anonymous classes) | treated as a mod class (`mixin-synthetic`): hazard scan, then `createMod` |
| anything else | the process halts with `LOCKSTEP_AGENT_REFUSED` and status 70 |

`createMod` gives the `mod` role: `new Random(mod-seed + fnv64(declaringClass) + ordinal)` (FNV-1a
64 over the internal class name's UTF-8 bytes; `ordinal` counts the sites in the method, as for
every role). A mod generator therefore depends on where it is created, not on load order. A script
without `mod-seed` refuses to create one. A loader can run mod initializers before the twin reads the
script (StationAPI's `preLaunch` event bus); a generator created then takes the PIN's
`loader.mod-seed` as its base, and a run whose PIN names none still refuses.

The hazard scan (`LockstepHazards`) covers the categories of [the mod scanner](../mod-scan.md) that the
oracle does not neutralize itself: `clock` (`System.currentTimeMillis`, `nanoTime`, `new Date()`,
`Calendar`, `java.time` `now`), `thread` (`Thread` construction, start or subclassing, `Timer`,
executors, async futures, parallel streams), `identity-hash` (`System.identityHashCode`,
`Object.hashCode`), `hash-iteration` (iterating a `HashMap`, `HashSet`, `IdentityHashMap`,
`WeakHashMap`, `Hashtable`, `ConcurrentHashMap` or an erased `Map`/`Set`) and `random`
(`ThreadLocalRandom`, `SecureRandom`, unseeded `SplittableRandom`). `new Random()` and
`Math.random()` are neutralized and are not hazards. Each finding is
`CLASS#METHODDESC KIND:OWNER.NAME`; a class with a finding its variant PIN does not list stops the
run. Vanilla runs have no loader or mod sources, so the scan never runs and the vanilla hashes do
not change with the agent.

In loader and mod classes the agent also routes `Class.getPackage`, `Class.getDeclaredField`,
`Field.getInt`, `Field.setInt` and `Field.set` through `LockstepReflection`, which restores the
Java 8 behavior Risugami's ModLoader needs (the unnamed package, the `Field.modifiers` hack that
JDK 12+ hides). This is a harness
deviation inside loader code only; the mod variants section below gives the JDK decision.

A reimplementation must therefore seed the same generators the same way: `World.rand` from
`rand-seed`, each entity's generator from `entity-seed + entityId` at construction, and a single
JVM-wide `Math.random()` sequence from `math-seed`.
