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

## Simulation boundary (version 1)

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

Header lines are `key value`; `#` starts a comment. Each version accepts only the keys this page
lists for it and the versions before it; any other key fails the parse
(`unknown version-N header key`). One comment is also a directive: an evidence script with the
exact line `# lockstep: publish-trace` publishes its full trace as `NAME.trace` beside it when
frozen, and verify then requires that file to equal the run's trace (`m1-world` is the one such
script today). It stays a comment, so the frozen script's bytes and hash do not change. Required keys: `seed` (world seed), `rand-seed`,
`dist-seed`, `math-seed`, `entity-seed`, `container-seed`, `mobs` (`0`/`1`), `preload` (0..196
blocks), `anchor` (`dx y dz` relative to the spawn point, or `none`), `ticks`, `digest-every`.
Optional `observe-every N` (default 1, must be positive, every version) keeps ticking every tick,
running every client reaction and streaming every server-to-client wire byte into each client's
`pk` summary, but writes the `t` line, its observation lines and the player lines only on ticks
that are a multiple of `N`, carry inputs, or are digest ticks; the `config` line then ends with
` observe-every=N`. Scripts without the key keep their traces byte for byte.
Inputs are `@ TICK OP ...`; `x`/`z` are relative to the spawn point and `y` is absolute or `~K`
(`World.getHeightValue(x, z) + K` when applied):

| Op | Effect |
| --- | --- |
| `set x y z id meta` | `setBlockAndMetadataWithNotify` |
| `fill x1 y1 z1 x2 y2 z2 id meta` | `set` on every cell of the box (at most 65,536), x outermost, then z, then y, each ascending; `y1` and `y2` are absolute. The echo is `i fill <box> id meta <cells changed> <1 when any changed>` |
| `fluid x y z water\|lava` | `setBlockAndMetadataWithNotify(8 or 10, 0)`, the bucket's write |
| `use x y z side item count damage` | puts that stack in the hand, `ItemInWorldManager.activeBlockOrUseItem`, then empties the hand if the use used the stack up, as `NetServerHandler.handlePlace` does; the stack stays in the hand and the per-tick container sync sends it to the client |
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
config mobs=.. preload=.. ticks=.. digest-every=.. [observe-every=..]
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
  `World.loadedEntityList` order. `name` is the `EntityList` id (`Player` for a player, `?` for
  an entity `EntityList` has no name for). `extra`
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

## Version 2: socketless clients and both worlds

A script whose first line is `lockstep-script 2` runs a different setup; version-1 scripts run as
described above and their traces are unchanged.

Setup mirrors `MinecraftServer.startServer` and `initWorld`. The driver writes `server.properties`
(`level-name`, `level-seed`, `online-mode=false`, `allow-nether`, `pvp`, `spawn-monsters`,
`spawn-animals`, `allow-flight`, `view-distance`, `max-players`, `white-list`, `server-ip`,
`server-port`) and the twin reads every value through `PropertyManager` the way `startServer`
does, including the world name and seed. `ConsoleCommandHandler`, `ServerConfigurationManager`,
both `EntityTracker`s and a `NetworkListenThread` allocated without its `ServerSocket` and accept
thread are created; then both worlds are built in `initWorld` order (`WorldServer` 0, then the
`WorldServerMulti` -1 sharing one `SaveOldDir`), each with its `WorldManager`, difficulty and spawn
types. The nether is always constructed. With `nether 1` (allow-nether on) it is also preloaded
around its own spawn and ticked; with `nether 0` it exists but is neither, as on a real server
with allow-nether off. Preload is the dedicated server's 196 blocks for every ticked world.

Each tick mirrors `doTick`: per ticked world, `Packet4UpdateTime` to its players every 20 ticks,
`World.tick`, the lighting drain and `updateEntities`; then the script's world inputs; then each
client's queued packets and its idle movement packet; then the real
`NetworkListenThread.handleNetworkListenThread` (pending logins, then every player's
`NetServerHandler.handlePackets`); then `ServerConfigurationManager.onTick`, both trackers and
`commandLineParser` (console commands that ops issued by chat).

### Connections

`LockstepConnection` replaces a socket. The twin's `NetworkManager` subclass is allocated without
its constructor; its `processReadPackets` decodes the client's wire bytes with the game's own
`Packet.readPacket` (the reader thread's work) and then runs `NetworkManager.processReadPackets`'
body. `addToSendQueue` queues each packet the way NetworkManager does, and the writer's loop
(see [Fidelity to a real server](#fidelity-to-a-real-server)) serializes it with
`Packet.writePacket` when the real writer thread would.
A connection is accepted as `NetworkAcceptThread` would: a `NetLoginHandler` (allocated, with its
constructor's fields set) joins the listener's pending list. Login is the real handshake:
`Packet2Handshake`, the server's `-` reply, `Packet1Login` (protocol 14), `doLogin`. Logout is
`Packet255KickDisconnect` and `networkShutdown`.

`LockstepClient` writes the bytes a vanilla client sends and reacts where the reaction feeds back
into the server: it answers the handshake with its login, echoes every server `Packet13` teleport
with its bounding-box y and eye stance (as `NetClientHandler.handleFlying` does), acknowledges
rejected window transactions, tracks the open window id, its dimension, health and kick reason.
Its physics is gravity only (`motionY = (motionY - 0.08) * 0.98`) onto the first solid or liquid
cell under its feet column; it sends one movement packet per tick (scripted, falling or
`Packet10Flying`). While digging it adds `Block.blockStrength(player)` per tick and sends the
finish packet when the sum reaches 1, as `PlayerControllerMP` does. A click's predicted stack is
the clicked slot's current stack, which is what a synchronized client predicts except for a
shift-click that moves nothing (the server then rejects it, as it would a desynchronized client).

With `anchor client` the anchor is an op client named `anchor`, connected before tick 1 and logged
in through the same path; the world inputs `use`, `ignite` and `break` act through its
`EntityPlayerMP` and `ItemInWorldManager` (they return 0 until it is logged in).

On the Beta 1.7.3 writer schedule a client sees the answer to what it did in tick T at the end of
tick T + 1, and a login (two round trips) ends at the end of tick 4. The Beta 1.7.3 scripts with
clients were retimed for that by `LockstepRetime`: after every tick with a client input (or `use`,
`ignite`, `break`) the next input comes at least one tick later, two after a login, and two more
at the start when the anchor logs in before tick 1. The `world-`, `suite-` and `modgen-`
generators apply it to every Beta 1.7.3 script they write. `mp-difficulty-peaceful` keeps its
ticks: none of its inputs waits on an answer from the server, and its first comes after the login
has ended. Ticks without such inputs keep their
spacing, so world-only sequences such as the piston window keep their timing. The 1.2.5 writer
sends within the tick, so 1.2.5 scripts need no slack.

### Script format (`lockstep-script 2`)

Additional header keys: `nether-rand-seed`, `nether-dist-seed` (required), `nether 0|1`, `pvp 0|1`
(default 1), optional `animals 0|1` (default equal to `mobs`, controlling `spawn-animals`
independently of `spawn-monsters`; echoed in `config` only when different from `mobs`),
`max-players N` (1..256, default 20, written to `server.properties`; the server
refuses a login once `N` players are online), `white-list 0|1` (default 0, the property of the same
name), the setup keys of the table below, `time T`, `rain T R`, `thunder T R` and
`spawn X Y Z`. There is no `difficulty` key:
Beta 1.7.3 `initWorld` sets `difficultySetting` to `spawn-monsters ? 1 : 0` and nothing else
writes it, so a script with one is rejected. `anchor` is `none` or `client`; `preload` must be 196.

Only the Beta 1.7.3 bindings have these setup keys. Each is echoed at the end of the `config2` line when
it is not the default, so older traces are unchanged:

| Key | Effect |
| --- | --- |
| `view-distance N` | the property of the same name (default 10). Outside 3 to 15 the game refuses to start, and the trace ends with the line `start refused` and the game's message |
| `online-mode 0\|1` | the login check (default 0). The game asks `www.minecraft.net` about each player, and a proxy inside the JVM answers, so no run reaches the network. `@ TICK login-service yes\|no\|error` sets the next answers: YES, NO or status 500 |
| `start twin\|server` | with `server`, the game's own `startServer` runs on a free port and its log lines enter the trace; the default is the twin's copy of it |
| `level-seed none` | leaves the seed property empty, as in the file the game writes itself |
| `prior-run 0\|1` | with `1`, a first server makes the start region, saves it and stops, and the case runs on a second server that reads that world. Tick-0 inputs are not allowed |

A new world starts at time 0 with zero weather timers (`new WorldInfo(seed, name)`), so `time 0`
alone keeps the new-world path. Any other `time`, `rain` or `thunder` comes from a `level.dat`,
which needs `spawn X Y Z`: before the worlds are built the twin fills a new world's `WorldInfo`
with the spawn, time and weather and writes it through the save handler (`SaveOldDir.func_22095_a`,
1.2.5 `AnvilSaveHandler.saveWorldInfoAndPlayer`). Every `World` constructor then loads it
(`ISaveHandler.func_22096_c` / `loadWorldInfo`), as on a server restarted on an existing world:
`isNewWorld` is false and no spawn search runs, `calculateInitialSkylight` sees the real time,
and `func_27070_x` / `calculateInitialWeather` start the rain and thunder strengths at 1 when it
is raining or thundering. Each world reads its own copy, so the nether (and the 1.2.5 End) spawn is
the level.dat spawn. The committed scripts carry the spawn a new world of their seeds picks; the
`world-`, `suite-` and `modgen-` generators add it the same way, from one official run of the
script without its level.dat keys, inputs or ticks. World inputs accept a trailing `dim=-1` (x/z relative to
the nether spawn) or `dim=0` (the overworld, the same as no suffix); `use`, `ignite`, `break` are
overworld only and accept just `dim=0`. The `i` echo of a world input in another dimension ends
with ` dim=<dim>` before its result flag; an overworld echo has no suffix.

Client inputs are `@ TICK OP P ...` with `P` the client index (the anchor is 0 when present).
Block offsets `dx dy dz` are relative to the client's feet cell.

Ranges keep crowd scripts short; the parser expands them, so the driver and the trace see one
input per value. A tick field `A..B` or `A..B/S` repeats the line on ticks `A`, `A+S`, ... up to
`B` (step 1 without `/S`). In a version-2 or later script a client field `A..B` repeats a client
input for clients `A` to `B` in ascending order; `login A..B name op` logs in `nameA` .. `nameB`.
Expanded inputs take the place of their line among the inputs of each tick.

| Op | Packet or effect |
| --- | --- |
| `login P name op [version]` | new connection; `op 1` runs `opPlayer` first. `anchor` is reserved. `version` is the protocol number the login names, for a client of another release |
| `logout P` | `Packet255KickDisconnect` |
| `eof P` | the client's socket closes without `Packet255`: packets it had queued are lost and the server's reader calls `networkShutdown("disconnect.endOfStream")`, which `processReadPackets` hands to the handler's `handleErrorMessage`. It acts in every connection state (also during login) and echoes 0 once the connection is closed |
| `mute P` | the client hangs with its socket open: what it would send from now on never reaches the server. It acts in every connection state |
| `move P dx dy dz ground` / `look P yaw pitch ground` / `movelook P dx dy dz yaw pitch ground` / `flying P ground` | `Packet11` / `12` / `13` / `10` |
| `steer P mx mz yaw pitch` | riding `Packet13` (y and stance -999) |
| `slot P n` | `Packet16BlockItemSwitch` |
| `dig-start P dx dy dz face` / `dig-finish ...` / `dig-status P s dx dy dz face` | `Packet14` status 0 (then client break time) / 2 / any |
| `drop P` | `Packet14` status 4 |
| `place P dx dy dz face` / `use-air P` | `Packet15` with the held stack / direction 255 |
| `attack P type` / `interact P type` | `Packet7` on the nearest entity of that `EntityList` name, `Player`, `?` (an entity `EntityList` has no name for) or `any` |
| `click P slot button shift [bad]` | `Packet102` on the open window (`bad` sends a wrong prediction) |
| `close P`, `respawn P`, `swing P`, `sneak P 0\|1`, `wake P` | `Packet101`, `Packet9`, `Packet18`, `Packet19` 1/2, `Packet19` 3 |
| `chat P text...` | `Packet3Chat` (slash commands included) |
| `sign P dx dy dz l1 l2 l3 l4` | `Packet130UpdateSign` (`-` is an empty line) |
| `mpkt P channel hex-payload` | C2S custom payload packet (see below; `-` for an empty payload) |
| `pset` / `pfill` / `pitem` / `pspawn P dx dy dz ...` | world `set` / `fill` / `item` / `spawn` relative to the client's feet cell |
| `tp P X Y Z` | `NetServerHandler.teleportTo` (the server's own teleport, as respawn uses it) to absolute X Y Z with the player's yaw and pitch; the client echoes the `Packet13` as for any teleport |

`@ TICK console TEXT` types a line at the server's own console (`MinecraftServer.addCommand`, which the
window and the terminal reader both call); `_` stands for a space, and the echo is `i console TEXT 1`.
Only the Beta 1.7.3 twins have it.

### Fault inputs (Beta 1.7.3, versions 2 and 3)

Fault inputs change the files the game itself opens in the run directory and never touch game
state. Both twins meet the same bytes at the same tick, so they still agree. `nbt` and
`fault-file` may also run at tick 0: the twin calls `LockstepFaults.beforeWorlds` after it has
written the script's level.dat (when the script has `spawn`) and before any `World` constructor
reads the save. Their echoes follow the `setup` line.

| Op | Effect |
| --- | --- |
| `nbt TARGET PATH TYPE [VALUE]` | reads the saved compound, sets the tag at PATH to TYPE (`byte`, `short`, `int`, `long`, `float`, `double`, `string`, an empty `compound`, an empty `list`) or removes it (`del`), and writes it back |
| `fault-file FILE block` | moves the file aside (when present) and puts an empty directory at its path: the game's next open throws `FileNotFoundException` |
| `fault-file FILE restore` | removes that directory and moves the file back |
| `fault-file FILE garbage` | overwrites every byte of the file with `0xEE`, so a gzip read fails |
| `fault-file LIST lines [NAME ...]` | writes a list file with these entries, one per line; at tick 0 it is written before the server reads its lists |
| `fault-chunk DX DZ MODE` | damages the region-file entry of the chunk holding the block offset DX DZ from spawn: `garbage` (compressed bytes), `version` (compression version 3), `length` (a length past its sectors), `truncate` (the file ends where the chunk starts) |

TARGET is `level` (`world/level.dat`), `player:NAME` (`world/players/NAME.dat`), or
`chunk:DX:DZ` (the region entry of the chunk holding block offset DX DZ from spawn; zlib or gzip
as saved). FILE is `level`, `level-new` (`level.dat_new`, which every save writes first),
`player:NAME`, `player-tmp` (`players/_tmp_.dat`, which every player write goes through), or one
of the list files `ops`, `banned-players`, `banned-ips`, `white-list` (`*.txt` in the run
directory). A PATH is
`/`-separated: a compound key, a list index `#N` (N equal to the list's size appends), or
`KEY=VALUE` for the first compound of a list whose tag KEY prints as VALUE
(`Level/Entities/id=Minecart/id`). `RegionFile` keeps the region file open and its sector table in
memory, so an edited chunk must still fit its sectors and only chunks the game has saved and
unloaded are edited; the echo ends in 0 when the file, the chunk, the path or the space is
missing. `LockstepNbtTree` is a first-party codec: it writes the entries back in the file's own
order and never uses the game's NBT classes.

`mpkt P channel hex-payload` sends a client-to-server custom payload through the real server
packet codec (`Packet.readPacket`), echoing `i mpkt P <channel> <wire-bytes> <sha256-16> 1`:

- `modloadermp:<modId>/<packetType>`: `Packet230ModLoader` (`0xE6`), writing `int modId`,
  `int packetType`, then the decoded `<hex-payload>` bytes (`dataInt`, `dataFloat`, `dataString`).
- `stationapi:<rawId|namespace:path>`: StationAPI `ManagedPacket` (`0xFE`), resolving a
  namespaced `Identifier` through `PacketTypeRegistry.INSTANCE` (or taking a numeric raw id),
  writing `int rawId`, then `<hex-payload>`.
- `stationapi:<type>/<messageId>`: StationAPI `MessagePacket` (`0xFE`), resolving `<type>`
  (`message` resolves `stationapi:message`), writing `int rawId`, Beta string `<messageId>`, then
  `<hex-payload>` starting at the 2-byte array presence bitmask.
- `custom:<name>`: Protocol 29 `Packet250CustomPayload` (`0xFA`), writing Beta string `<name>`,
  `short length`, then `<hex-payload>`.
- `raw:<hexId>`: packet byte `0x<hexId>` followed directly by `<hex-payload>`.

### Trace format (`lockstep-trace 2`)

As version 1, plus `seeds2 nether-rand=.. nether-dist=..`, `config2 nether=.. pvp=.. time=..
rain=.. thunder=..` (ending in ` max-players=N` when the script sets another value than 20, then ` white-list=1` when it
is on), `spawn-1 x y z` (nether spawn), and no `anchor` line for a client anchor. With
`nether 1` every tick (and the setup) adds a nether section after the overworld lines:
`w -1 <summary>`, its `c+`/`c-`/`b`/`e` lines, its `h` lines at setup and its `d` lines. Then one
line per client in index order:

```text
p <index> <name> <handshake|login|play|closed> cdim=<client dim> cwin=<client window> chp=<client health>
  eid=<id> dim=<dim> pos=<x>,<y>,<z> rot=<yaw>,<pitch> hp=<health> dead=<0|1> ground=<0|1>
  sleep=<0|1> air=<n> fire=<n> slot=<n> hot=<9 hotbar stacks> inv=<hash> win=<windowId>:<hash>
  cursor=<stack> moved=<NetServerHandler.hasMoved> closed=<connectionClosed>
  pk=<packets>:<hash> [kick=<reason with _ for spaces>]
```

(one line in the file; `eid=`..`closed=` is `-` before login). Stacks are `id:count:damage` or
`-`. `inv` is the first 16 hex of SHA-256 over `stack;` for `mainInventory` 0..35 then
`armorInventory` 0..3; `win` hashes every slot of the open container the same way; `pk` counts the
server-to-client packets whose last byte reached the client's socket in this tick (on the writer
schedule) and hashes their exact wire bytes. Player op echoes are
`i <op> <P> <resolved args> <1|0>` (0 when the client is not playing). `attack` and `interact`
echo the type and the chosen entity id (`-1` and result 0 when none is near); `click` and the
1.2.5 `enchant` echo the client's open window as `w<windowId>` before their slot
(`i click P w<windowId> slot button shift [bad] 1`). `tp` echoes the raw bits of X Y Z. A fault
input echoes its script line and then its result (`i fault-chunk DX DZ MODE 1`).

## Version 3: loaders and mods

A script whose first line is `lockstep-script 3` is a version-2 script that names the loader and
mod set it runs on. Versions 1 and 2 run, parse and trace exactly as before.

### Script format (`lockstep-script 3`)

Additional header lines, all required except `mod`:

| Line | Meaning |
| --- | --- |
| `loader ID SHA256` | a loader archive by descriptor id (`loaders/artifacts/ID.properties`); repeatable, in install order |
| `mod ID SHA256` | a mod archive by descriptor id (`loaders/mods/ID.properties`); repeatable, sorted by id |
| `mod-config SHA256` | SHA-256 of the sorted `name<TAB>sha256\n` lines of the variant's configuration files |
| `mod-seed N` | base seed of the `mod` Random role |

The run refuses a script whose `loader` and `mod` lines differ from the archives the harness pinned
for the process. Wherever an input takes a block id (`set`, `pset`), an item id (`use`, `item`,
`pitem`) or an entity name (`spawn`, `pspawn`), a version-3 script may give a namespaced id from the
registry snapshot instead (`worldline-probe-modloader-server:worldlineProbeBlock`). It must name
exactly one registration of that kind; an item argument may name a block. The `i` echo shows the
resolved number or EntityList name.

### Trace format (`lockstep-trace 3`)

As version 2, plus:

- after `config2`: the script's `loader ID SHA256` and `mod ID SHA256` lines, `mod-config SHA256`
  and `mod-seed N`;
- before `setup`, the registry snapshot, one line per registration taken once the loader has
  registered its mods: `r <kind> <raw> <namespace>:<key> <class>`. `kind` is `block` (every
  non-null `Block.blocksList` entry), `item` (`Item.itemsList` from id 256), `entity` (EntityList
  `classToIDMapping`, then each `classToStringMapping` class without a number, as StationAPI
  registers its entities) or `tile` (`TileEntity.classToNameMap`); `raw` is the numeric id (`-` for
  tile entities and unnumbered entities); `namespace` is `minecraft` for a class of the official JAR or a loader class that
  replaces one (a jar-mod override such as ModLoaderMP's `BlockDispenser`), else the descriptor id
  of the loader or mod archive that defined the class; `key` is the game's own name (block and item
  names without `tile.`/`item.`, the EntityList and TileEntity ids, `unnamed` when null); `class`
  is the runtime internal name. Lines are sorted by kind (block, item, entity, tile), raw id, then
  namespaced id;
- in every observation of a world, after its `e` lines: `te <x> <y> <z> <name> <hash>` for each
  tile entity of `World.loadedTileEntityList` that is new or whose name or NBT hash changed, and
  `te- <x> <y> <z>` for each that is gone, sorted by x, z, y (the setup observation lists all);
- in `e` lines of entities whose namespace (as above) is not `minecraft`, `extra` gains
  `nbt=<hash>` of the entity's `Entity.writeToNBT` compound (after a comma when `extra` is not `-`);
- after each `p` line, one `k <client> <id> <channel> <bytes> <hash>` line per server-to-client
  packet of that tick whose id is not in the Beta 1.7.3 packet table, in arrival order: `id` in
  hex, `bytes` the whole wire packet including the id byte, `hash` the first 16 hex digits of its
  SHA-256, `channel` `modloadermp:<modId>/<packetType>` for ModLoaderMP's `Packet230ModLoader`
  (0xE6), `stationapi:<type>` for StationAPI's managed packets (0xFE, whose payload starts with
  the int raw id of the packet type in StationAPI's `PacketTypeRegistry`), with
  `/<identifier>` for a `MessagePacket` (whose body starts with its identifier as a Beta string),
  `custom:<channel>` for a Protocol 29 `Packet250CustomPayload` (0xFA; spaces in the channel
  become `_`, and `custom:?` means its channel string could not be read), and `-` otherwise. The packet still counts in the `pk`
  summary;

- block ids above 255 (StationAPI's extended ids): `b` lines give the full id, and such a chunk
  contributes a 65536-byte id array to `blocks` digests and `h` lines (the 32768 low bytes, then
  the 32768 high bytes); every other chunk keeps the 32768-byte array.

NBT hashes are the first 16 hex digits of SHA-256 over a canonical encoding: the tag type byte;
for a compound, each entry in `String.compareTo` order of its key (`writeUTF(key)`, then the entry's
encoding) and a closing 0 byte; for a list, its element type byte, its int size and each element's
encoding; for every other tag, the payload `NBTBase.writeTagContents` writes.

## Mod variants

Mods are variants of the `server-simulation` domain, never domains of their own. Each variant has a
schema-3 PIN at `evidence/b1.7.3/<variant>/server-simulation/PIN` that is both the binding and the
input of the run: `loader.N`, `library.N` and `mod.N` (`id@sha256` of a descriptor; the file
must sit in `local/mods/<sha256>/`), `loader.launch` (`jar-mod` or `knot`), `loader.hooks`, `mod.config.dir` (a
first-party directory copied into the run's `config/`, or `-`) or `mod.config.pins` (a first-party
`key=value` file the `.cfg` files are generated from, see [1.2.5 mod variants](mods-1.2.5.md)) and
`mod.config.sha256`, `claim`, and every hazard the agent may meet (`hazard.N`, with
`hazard.N.reason`). The frozen hashes are `traces.sha256` next to the PIN, one `case sha256` line
each.

```text
java gate/Gate.java --server-lockstep verify-modloadermp        # loader-neutral
java gate/Gate.java --server-lockstep verify-modloadermp+probe  # the probe mod
java gate/Gate.java --server-lockstep verify-stationapi         # Knot, loader-neutral
java gate/Gate.java --server-lockstep verify-stationapi+probe   # the StationAPI probe
java gate/Gate.java --server-lockstep verify-ornithe            # Knot (Calamus gen2), loader-neutral
java gate/Gate.java --server-lockstep verify-ornithe+probe      # the Ornithe probe
java gate/Gate.java --server-lockstep verify-ornithe --game 1.2.5 # Knot (Calamus gen2 1.2.5), loader-neutral
java gate/Gate.java --server-lockstep freeze-VARIANT            # rewrite traces.sha256
java gate/Gate.java --server-lockstep baseline-VARIANT          # diff against loader-neutral
java gate/Gate.java --server-lockstep modgen-VARIANT-SEED-TICKS # generate v3 mod script
WORLDLINE_LOCKSTEP_CASE=NAME ... verify-VARIANT                           # one case, unchecked
```

### Local-only third-party mod variants

Third-party mod archives, descriptors, scripts, PINs, traces and coverage reports stay strictly
under gitignored `local/` and are never committed:

- Copy [loaders/mods/TEMPLATE.properties.example](../../loaders/mods/TEMPLATE.properties.example)
  to `local/artifacts/mods/<id>.properties` (or a directory named by `mod.descriptors.dir` in the
  local PIN or `WORLDLINE_LOCKSTEP_DESCRIPTORS`), and place the archive in
  `local/mods/<expected.sha256>/<filename>`.
- Place the schema-3 PIN at `local/evidence/<game>/<variant>/server-simulation/PIN` (or under
  `WORLDLINE_LOCKSTEP_EVIDENCE_ROOT`). Committed `evidence/` takes precedence when both exist.
- Optional PIN keys for local variants: `mod.descriptors.dir` (extra descriptor directory),
  `mod.scripts.dir` (where `*.script` files live if not next to the PIN) and `baseline.variant`
  (loader-neutral variant to diff against; defaults to the prefix before `+`).
- `freeze-VARIANT` on a local PIN rewrites its `traces.sha256` and seals its `evidence.sha256`.
- `baseline-VARIANT` runs the loader-neutral baseline's frozen vanilla cases on `VARIANT` and
  reports byte-for-byte matches, `pk`-only differences or the first divergent tick and line.
- `modgen-VARIANT-SEED[-TICKS]` reads registered namespaced block, item and entity ids owned by
  the variant's mods from `r` snapshot lines in `WORLDLINE_LOCKSTEP_MOD_REGISTRY` (or explicit
  lists in `WORLDLINE_LOCKSTEP_MOD_IDS`) and writes a deterministic `lockstep-script 3` file (to
  `WORLDLINE_LOCKSTEP_SCRIPT_OUT` or `.worldline/lockstep/`).
- With `WORLDLINE_LOCKSTEP_COVERAGE=1`, run 1 of a jar-mod or knot variant runs under JaCoCo
  0.8.12 after `LockstepAgent` (matching run 2 byte-for-byte), and `ServerLockstepModCoverage`
  reports each pinned `mod.N` archive's own classes, per run and merged over the variant's cases,
  as TSVs under gitignored `local/reports/mods-<game>/`.

Each run directory is laid out as the loader expects: the loader archives are copied into it (on
the classpath ahead of the official JAR, the jar-mod install order), mod archives into `mods/` and
the configuration into `config/`; the agent hashes every archive again. Jar-mod loader and mod
classes carry official obfuscated names, so such a variant runs the official twin only, twice, and
the two traces must be byte-identical; the mapped twin is not run. A `knot` variant runs the
intermediary twin twice the same way (see [StationAPI server](#stationapi-server-knot)).

| Claim | Cases | Check |
| --- | --- | --- |
| `loader-neutral` | the vanilla cases the manifest's `VARIANT/server-simulation.cases` lists (every vanilla case without it), unchanged | each trace equals the frozen vanilla trace, or the PIN explains the difference (below) |
| `native-era` | the version-3 scripts next to the PIN | each trace equals its frozen hash; a script with `# lockstep: publish-trace` also publishes its trace |

A loader-neutral PIN may list `neutral.difference.CASE` (the traces are equal once the fields in
`neutral.mask` are masked; `pk` masks the packet summary of `p` lines) or `neutral.divergence.CASE`
with `neutral.divergence.CASE.tick` (the masked traces first differ inside that tick). The check
compares against the vanilla trace in `.worldline/lockstep`, or runs vanilla again.

### JDK decision

Risugami's ModLoader reflects on `Field.modifiers` to clear `final`, which JDK 12+ hides. `HashMap`
and `HashSet` iteration order is part of the evidence, so a loader-neutral comparison is only
meaningful on the same JVM. The Beta 1.7.3 evidence of vanilla and of these loaders is recorded on
Temurin 8 ([game JDK](game-jdk.md)). The oracle can also run ModLoader on JDK 21: in loader and mod classes only, `LockstepAgent` routes `Class.getPackage`
(null for the unnamed package, as on Java 8; JDK 9+ returns a package named `""`, and ModLoader
would then load mods as `.mod_Name`), `Class.getDeclaredField`, `Field.getInt`, `Field.setInt` and `Field.set` to `LockstepReflection`,
which answers `getDeclaredField(Field.class, "modifiers")` with a sentinel, keeps the modifiers a
loader writes through it, and writes a static final field whose `final` the loader cleared through
`sun.misc.Unsafe`, as the Java 8 hack allowed. Every other call is the plain reflective call. Game
classes are not touched. On JDK 21, `ModLoader` also needs `--add-opens java.base/java.net=ALL-UNNAMED` for
`URLClassLoader.addURL`, which mod variants pass.

### ModLoaderMP server

Variant `modloadermp`: the ModLoaderMP server 1.7.3 unofficial v2 overlay
(`modloadermp-server-b1.7.3`) with no mods. It replaces `MinecraftServer`, `EntityTracker`,
`EntityTrackerEntry`, `ChunkProviderServer`, `NetLoginHandler`, `ConsoleCommandHandler`,
`BlockDispenser`, `TileEntityFurnace`, `SlotFurnace` and `SlotCrafting` with recompiled copies
that call into `ModLoader` and `ModLoaderMp`. The driver calls `ModLoader.Init(server)` where the
patched `startServer` does (after the console handler) and `ModLoader.OnTick(server)` once before
each tick (`LockstepLoaderHooks`). The real run loop calls `OnTick` once per loop pass, a
wall-clock rate; hooks registered with `useClock` true fire once per world-time change either way,
and the oracle fixes the others at one call per tick.

Differences the loader introduces, as listed in its PIN:

- At login `ModLoaderMp.HandleAllLogins` sends its mod-check `Packet230ModLoader` (0xE6) to the
  player. Ten cases differ only in the `pk` summaries of `p` lines (`nether`, four
  `generated-*` cases and the six `mp-*` cases other than `mp-boats-fishing-sleep`).
- The recompiled `ConsoleCommandHandler` runs `/time set` through `World.setWorldTime` (`dp.a(J)`)
  where the official class calls the variant that also shifts scheduled ticks (`dp.b(J)`). Cases
  whose scripts set the time (`generated-17320110801` in tick 382, `generated-17320110803` in 197,
  `players-actions` in 149, `mp-boats-fishing-sleep` in 438) diverge in that tick: the pending
  tick times stay where they were, so scheduled ticks fire at other times.

Hazards the overlay carries are listed with reasons in its PIN: hash iteration the official classes
already do over value-hashed keys, clock reads in `MinecraftServer` methods the driver replaces,
StatList registration, and two identity-keyed maps (`inGameHooks` keyed by `BaseMod`, tracker
registrations keyed by `Class`) that are deterministic only with at most one entry. A mod set with
two hooked mods would need those maps neutralized first. ModLoader also lists `mods/` with
`File.listFiles`, whose order is the file system's; every variant here has at most one mod.

### ModLoaderMP probe

Variant `modloadermp+probe` adds the first-party probe `worldline-probe-modloader-server`
(`loaders/probes/modloader`, see [probe mods](probe-mods.md)) and its fixed configuration
(`loaders/probes/modloader/config`). Its case `probe-surfaces` (version 3, 200 ticks) covers:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 210 worldline-probe-modloader-server:worldlineProbeBlock`, item 12010, entity 110 `WorldlineProbeWalker`, tile `WorldlineProbeTE` |
| worldgen hook | `GenerateSurface` puts one probe block into stone in each of the 625 preloaded chunks (`h` lines, `te` lines at setup) |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines) |
| tile entity | every probe tile entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by name and by namespaced id; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2, a scheduled tick, an 0xE6 packet each |
| recipe | the shaped recipe crafted in a workbench by window clicks; the result lands in the hotbar (`p` line) |
| packets | `k` lines: ModLoaderMP's mod check (`modloadermp:289477112/0`), the probe's login and item packets (`modloadermp:1700460544/1`) |

The trace is about 9 MB (the worldgen tile entities tick every tick), so it is frozen by hash only.
The probe creates no unseeded generator, so the `mod` Random role is not exercised by this case.
Case `probe-c2s` (version 3, 20 ticks) exercises C2S `0xE6` delivery to
`mod_WorldlineProbe.HandlePacket` via `mpkt` (both populated and empty payload arrays).

### StationAPI server (Knot)

Variant `stationapi`: the official server JAR under Fabric loader 0.19.3 (Babric's runtime) with
StationAPI 2.0.0-alpha.6.5 and no other mod (`loader.launch=knot`). The JVM runs
`net.fabricmc.loader.impl.launch.knot.KnotServer` with the loader, the Babric intermediary
mappings, the fifteen pinned runtime libraries (`library.N` in the PIN: ASM, sponge-mixin, log4j
with the slf4j bridge, guava, failureaccess, gson, commons-lang3, commons-io) and the official JAR on
the classpath, and StationAPI in `mods/`. Fabric remaps the game to the intermediary namespace in
`.fabric/remappedJars/`, extracts StationAPI's nested archives into `.fabric/processedMods/` and
applies the mixins; then `LockstepAgent` replaces the body of `MinecraftServer.main` with a call to
`IntermediaryLockstepMain.main`, so the twin runs where the server would.

The intermediary twin is not written by hand. `LockstepRemap` reads the compiled official twin and
renames every official class, field and method it references to its intermediary name from the
pinned `babric-intermediary-b1.7.3` mappings (namespace `serverOfficial` to `intermediary`),
looking members up through the official class hierarchy; `OfficialLockstepX` becomes
`IntermediaryLockstepX`. The twin names a few private fields by string for reflection; a string
right after a class constant is renamed as a field of that class, and the tool fails when there is
no single such field. The Random-role table uses class literals, so it is renamed too.

Policy and agent under Knot:

| Source | Treatment |
| --- | --- |
| the remapped game JAR | pinned by `loader.remapped.sha256`, a content hash (HexDigest SHA-256 of the sorted `name<TAB>sha256` lines of its entries; Fabric writes the file with fresh timestamps), checked when its first class is defined |
| `.fabric/processedMods/*.jar` | must hash like an archive nested (`META-INF/jars`, recursively) in a pinned archive; its id is `PARENT!NAME` |
| game classes | the seeded-Random rewrite; hazards are scanned after Mixin and only those the untouched class does not have count; a method Mixin merged in gets the `mod` Random role |
| loader, library and mod classes | hazard scan and the rewrite; the Java 8 reflection shims are not applied |

A vanilla script has no `mod-seed`, so a loader-neutral variant gives one in `loader.mod-seed`
(StationAPI's world decorator creates a generator it reseeds before every use). A PIN may list
`hazard.archive.N` (an archive id, or a nested archive's file name) with a reason: every hazard of
that archive's classes. The `stationapi` PIN does so for the logging libraries and for guava, gson,
fastutil, mixinextras and datafixerupper; it lists StationAPI's own hazards, Caffeine's and those
its mixins add to game classes one by one. `WORLDLINE_LOCKSTEP_COLLECT=1` with
`WORLDLINE_LOCKSTEP_CASE` prints every unlisted hazard instead of stopping; such a run is never
checked or frozen. The agent's scan sees `java.util` hash containers only; fastutil's own hash
maps, which StationAPI's registries use, are not scanned, so two processes per case and the
vanilla comparison are the check there.

The StationAPI headless agent (see [StationAPI headless](stationapi-headless.md)) runs first, so
`Util.createWorker` returns its inline executor and the data and tag reload runs on `main`; every
log line of a run comes from `main`.

Fabric's own hook runs the mod entrypoints inside the `MinecraftServer` constructor. StationAPI's
mixins into the bodies the driver replaces are private handler methods of `MinecraftServer`, which
`LockstepLoaderHooks` (`stationapi`) calls by name suffix where the patched body would:
`stationapi_registerServerEntityTrackers` after the two trackers; `stationapi_loadData`,
`stationapi_endInit` and `stationapi_freeze` after the seed is read; in initWorld
`stationapi_modifyDimensionsSize` (the world count), `stationapi_flatten` (the save handler),
`stationapi_captureDimensionIndex`, `stationapi_modifyOverworldId` and
`stationapi_instantiateOtherServerWorld`; `stationapi_endTick` at the end of doTick. Twin code
that differs only under a loader:

- StationAPI registers dimension 1 (the sky), so initWorld builds three worlds. With `nether 1` the
  driver preloads and ticks every world past the nether too (`LockstepGame.extraDimensions`), as
  initWorld and doTick do; it is not observed. World instance n from 2 seeds its generators with
  `nether-dist-seed + n - 1` and `nether-rand-seed + n - 1`.
- StationAPI's flattened chunks leave the vanilla block, metadata and light arrays null; the twin
  then builds the same arrays through the chunk's getters (`Chunk.getBlockID`,
  `getBlockMetadata`, `getSavedLightValue`) and fails on a block id above 255.

Differences the loader introduces, as listed in its PIN:

- `world-only`, `generated-inputs`, `arrow-explosion`, `mushroom-spread` and `block-physics` equal
  the vanilla traces.
- At login StationAPI sends each player one more server-to-client packet (a 0xFE managed packet;
  the `stationapi+probe` `k` lines show the login set). On the Beta 1.7.3 writer schedule it pushes
  the drain of the login tick past the 5120-byte socket buffer, which flushes `Packet1Login` and
  the packets before the overflow a tick early: the client plays from tick 3 instead of tick 4,
  and what it sends from then on differs. Every case with a client that does not already differ
  at setup first diverges in tick 3: `generated-17320110800`, `generated-17320110801`,
  `generated-17320110804`, `generated-17320110900`, `players-actions`,
  `mp-blocks-containers-world`, `mp-boats-fishing-sleep`, `mp-minecarts-rails`,
  `mp-nether-edges`, `mp-pvp-wolves-handoff` and `mp-redstone-pistons`. With the old immediate
  send six of them differed only in `pk`.
- StationAPI registers dimension 1 (the sky), so its initWorld builds a third world; with
  allow-nether on it is preloaded after the nether and ticked, and its generation and mobs draw
  from the shared `Math.random()` generator and entity ids. `nether`, `generated-17320110802` and
  `generated-17320110803` diverge in the setup state (the `Math.random()` state after the sky
  world's preload). In `generated-17320110804` and `mp-nether-edges` the sky world showed in
  ticks 4 and 7 before the writer schedule; the login divergence now comes first.
- StationAPI binds its block and item tags in `MinecraftServerMixin#stationapi_loadData`, inside
  `startServer`, and only registries that exist then get tags. The official `main` runs
  `StatList.func_27092_a` first (offset 0, see [Main prefix](#main-prefix)), so `Block` and `Item`
  have registered `stationapi:blocks` and `stationapi:items` by then. Before the twins made that
  call, every tag stayed empty, which caused four divergences: fire on netherrack in
  `block-physics` (tick 202, `BlockTags.INFINIBURN`), the stick that never lit the furnace in
  `mp-blocks-containers-world` (`ItemTags.WOODEN_STICKS`) and the plank recipes in
  `players-actions` and `generated-17320110900` (`ItemTags.PLANKS`). With the call,
  `block-physics` equals vanilla and the furnace and the recipes behave as in vanilla.
- One real StationAPI difference remains in `mp-blocks-containers-world`, after its tick-3 login
  shift: bone meal on grass in tick 290. `station-items-v0` `DyeItemMixin#stationapi_onBonemealUse`
  cancels `ItemDye.onItemUse` and runs `BonemealAPI#generate`, which uses 10:1:1 weights instead of
  vanilla's 27:2:1, draws from `World.rand` instead of `Item.itemRand`, samples a uniform 7x5x7 box
  and starts at the clicked face, so tall grass (`31:1`) grows where vanilla grows a dandelion
  (`37:0`).
  See [StationAPI divergence root causes](stationapi-divergences.md) for bytecode and
  runtime proof.

Neutralized rather than listed: StationAPI's reload executors (the headless agent), its world
decorator's generator (`loader.mod-seed`; it is reseeded before each use), and identity hash
codes. StationAPI's registry sync iterates fastutil `Reference2IntOpenHashMap`s, whose order
follows `System.identityHashCode`, so its login packet differed between two processes; knot
processes run with `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2` (every identity hash is 1,
so identity-keyed containers iterate in insertion order). Vanilla runs never pass the flag.

### StationAPI probe

Variant `stationapi+probe` adds the first-party probe `worldline-probe-stationapi`
(`loaders/probes/stationapi`, see [probe mods](probe-mods.md)), which has no configuration. Its case
`probe-surfaces` (version 3, 200 ticks, about 10 MB, frozen by hash only) covers:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 256 worldline-probe-stationapi:worldline.probe_block`, item 2258, the unnumbered entity `worldline:probe_walker`, tile `worldline:probe_block_entity` |
| worldgen hook | `WorldGenEvent.ChunkDecoration` puts one probe block (id 256, so those chunks carry 65536-byte id arrays) into stone in each preloaded chunk |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines with id 256) |
| block entity | every probe block entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by namespaced id; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2 (`hot=` of the `p` line), a scheduled tick, a message each |
| packets | `k` lines: the login set (`stationapi:0`, `:12`, `:15`), the probe's login and item messages (`stationapi:16/worldline:probe_event`), StationAPI's entity spawn messages and its chunk and block packets (`stationapi:6` to `:9`) |

The scripted vanilla client's workbench placement places no block under StationAPI, so no
workbench window opens and the recipe clicks act on the player inventory: the probe recipe is
not crafted (open item, separate from the empty-`ItemTags` crafting divergence above). Case
`probe-c2s` (version 3, 20 ticks) exercises C2S `0xFE` `MessagePacket` delivery to
`WorldlineProbeMod.handleProbeMessage` via `mpkt` (both populated and all-null array payloads).

### Ornithe server (Knot, Calamus gen2)

Variant `ornithe`: the official Beta 1.7.3 server JAR under Fabric loader 0.19.3 with OrnitheMC's
Calamus intermediary gen2 (`calamus-intermediary-gen2-b1.7.3`, Tiny v2) and no mods
(`loader.launch=knot`, `loader.hooks=none`). Its PIN declares only the six libraries from
Ornithe's meta server profile (`asm-9.10.1` x5 and `sponge-mixin-0.17.3`) and the two official
generation-2 JVM properties (`-Dfabric.fixPackageAccess=true` and `-Dfabric.gameVersion=b1.7.3`
via `loader.jvm.1..2`), with no StationAPI headless agent and no `-XX:hashCode=2`. `LockstepRemap`
generates the intermediary twin directly from `calamus-intermediary-gen2-b1.7.3-v2.jar`
(`serverOfficial` to `intermediary`).

All nineteen current vanilla `server-simulation` cases run two matching intermediary processes and
equal the frozen vanilla traces byte-for-byte with zero neutral differences or divergences. Only
six bootstrap hazards from `mixinextras-fabric-0.5.4.jar` (nested in `fabric-loader-0.19.3`) are
met and listed in the PIN. For the full comparison with `stationapi` (Babric/Knot), see
[Babric and Ornithe server lockstep comparison](babric-vs-ornithe.md).

### Ornithe probe

Variant `ornithe+probe` adds the first-party Ornithe probe `worldline-probe-ornithe`
(`loaders/probes/ornithe`, see [probe mods](probe-mods.md)) plus Sponge Mixin's runtime libraries
(`guava-33.2.1`, `failureaccess-1.0.2`, `gson-2.10.1`). Its case `probe-surfaces` (version 3, 200
ticks, about 8.8 MB, frozen by hash only) exercises Fabric `main` and `server` entrypoints and
eight Sponge Mixins directly targeting Calamus gen2:

| Surface | What the trace shows |
| --- | --- |
| registration | `r block 210 worldline-probe-ornithe:worldlineProbeBlock`, item 12010, entity 110 `WorldlineProbeWalker`, tile `WorldlineProbeTE` |
| worldgen hook | `ChunkGeneratorMixin` places one probe block into stone in each preloaded chunk (`h` lines, `te` lines at setup) |
| block | probe blocks placed by `set` and `pset` with namespaced ids; scheduled and random ticks advance metadata (`b` lines with id 210) |
| block entity | every probe block entity's NBT hash changes as it ticks (`te` lines) |
| entity | two walkers spawned by name and by namespaced id, tracked via `EntityMapMixin` and `EntityTrackEntryMixin`; their seeded walk (`e` lines with `nbt=`) |
| item | two right-clicks while standing on a probe block: damage 1 then 2 (`hot=` of the `p` line), a scheduled tick, an `0xE7` packet each |
| recipe | the shaped recipe crafted in a workbench by window clicks; the result (`12010:1:0`) lands in the hotbar (`p` line on tick 110) |
| packets | `k` lines: the probe's `0xE7` login packet (`PlayerManagerMixin`, 73 bytes) and item-use packets (79 bytes each) |

### lazuli-loader (Knot, Ornithe host)

The lazuli-loader is the Java loader that runs the mods Lazuli runs (ModLoader and ModLoaderMP mods,
jar-mods) on the official JAR. It is a Fabric mod for the Ornithe host: its archive goes into
`mods/` beside the game under Knot (Calamus gen2), and the loader runs everything else through its
adapters. Its variants use `loader.launch=knot` and `loader.hooks=lazuli-loader`:

- The loader patches its own hook sites into game classes, through one Mixin config whose plugin
  runs the loader's transform pipeline, and only the sites some adapter listens to. Two sites sit in
  bodies the driver replaces: `server.started` (in `startServer`, where ModLoaderMP's `Init` is) and
  `server.tick` (at the top of each run-loop pass, where `OnTick` is). `LockstepLoaderHooks` fires
  each through `lazuli.loader.core.Hooks` at the same points it calls ModLoaderMP's, when the loader
  injected it.
- The loader remaps a ModLoader mod from official names and puts the copy on Knot's class path from
  `.lazuli/classpath/`. The agent accepts classes from such an archive only when the PIN pins its
  content hash (`loader.derived.N=ID SHA256 PATH`); `ID` owns its classes, so `r` lines keep the
  mod's namespace.
- A mod whose descriptor says `overlay=true` is a jar-mod: under the lazuli-loader it goes into
  `jarmods/` and `jarmods.list` in PIN order, the order the loader's jar-mod adapter installs it in.

| Variant | Claim | Cases | Reference |
| --- | --- | --- | --- |
| `lazuli-loader` | `loader-neutral` | the nineteen vanilla cases | vanilla |
| `lazuli-loader+probe` | `native-era` | `probe-surfaces`: the Ornithe probe beside the loader | `ornithe+probe` |
| `lazuli-loader+modloadermp` | `loader-neutral` | the nineteen vanilla cases, the ModLoaderMP adapter on with no mod (`loaders/probes/lazuli-loader/modloadermp-config`) | `modloadermp`, byte for byte |
| `lazuli-loader+modloadermp+probe` | `native-era` | `probe-surfaces`, `probe-c2s` | `modloadermp+probe` |
| `lazuli-loader+modloadermp+packdoctor` | `native-era` | `outcomes`: the seven Pack Doctor ModLoaderMP probes together | `modloadermp+packdoctor` |
| `modloadermp+jarmod` | `native-era` | `jarmod-surfaces`: the first-party jar-mod pair (`loaders/probes/jarmod`) merged by hand, on the ModLoaderMP jar-mod | none: the reference |
| `lazuli-loader+modloadermp+jarmod` | `native-era` | `jarmod-surfaces`: the same pair, installed A then B by the jar-mod adapter | `modloadermp+jarmod` |

The ModLoaderMP adapter reproduces the ModLoaderMP jar-mod's behaviour, including what its
recompiled classes change: the login mod check, and `/time` through `World.setTime`
(`modloader.quirk.time-set`, on by default). So `lazuli-loader+modloadermp` lists the same
`neutral.difference` and `neutral.divergence` cases and ticks as `modloadermp`, and each of its
traces hashes like `modloadermp`'s.

Local-only PINs run the same way for third-party ModLoaderMP mods: each
`local/evidence/b1.7.3/lazuli-loader+modloadermp+<mod>` names `equivalent.variant=modloadermp+<mod>`
and runs copies of its scripts (`mod.scripts.dir`).

### Cross-loader equivalence

`equivalent.variant` names the variant that runs the same cases under another loader
(`ServerLockstepEquivalence`). A `loader-neutral` variant's trace must hash like that variant's
frozen trace of the case. A `native-era` variant runs copies of its scripts that may differ only in
`loader`, `mod`, `mod-config` and comment lines; the trace repeats those lines, its `script` hash and
`end` line count follow from them, and `r` lines name a game class by its runtime name (obfuscated
under a jar-mod, intermediary under Knot). The mask drops those lines and the class name of
`minecraft`-owned `r` lines; every other line must be the same. `equivalent.<case>.sha256` pins the
SHA-256 of the reference's masked trace: a freeze runs the reference case, checks it against the
reference's frozen hash and prints the key, and a verify checks the run's masked hash against it.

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

The hazard scan (`LockstepHazards`) covers the categories of [the mod scanner](mod-scan.md) that the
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
  - Worldgen feature terrain-clipping edges (`WorldGenTaiga1` 6, `WorldGenTaiga2` 6, `WorldGenForest` 6, `WorldGenTrees` 5, `ChunkProviderGenerate` 3, `BiomeGenBase` 2, `WorldGenDeadBush` 2, `WorldGenBigTree` 1, `WorldGenDungeons` 1, `WorldGenTallGrass` 1): 33 branches (also covered to `98.3%` reachable in the `worldgen ∪ server-simulation` union; see [unreachable code](unreachable-code.md)).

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

- Simulation branches (raw / reachable): **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value -->** raw, **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,323 / 8,232 (101.1%)<!-- /worldline:value -->** reachable (<!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value --> dead in `unreachable.tsv`, <!-- worldline:value cov.b173.server.sim.rem_reach_branches -->-91<!-- /worldline:value --> remaining; <!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->8,323 / 8,228 (101.2%)<!-- /worldline:value --> excluding <!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `World.canExistingBlockSeeTheSky`)
- Simulation methods / instructions: **<!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,672 / 1,833 (91.2%)<!-- /worldline:value -->** raw methods (**<!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,672 / 1,739 (96.1%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.sim.dead_m -->94<!-- /worldline:value --> dead), **<!-- worldline:value cov.b173.server.sim.raw_instr_pct -->76,850 / 79,947 (96.1%)<!-- /worldline:value -->** instructions
- All server branches / methods / instructions: **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** raw branches (**<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,647 / 11,663 (99.9%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value --> dead + <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> nonterm; <!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->11,647 / 11,659 (99.9%)<!-- /worldline:value --> excl. nonterm), **<!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,846 / 3,288 (86.6%)<!-- /worldline:value -->** methods (**<!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,846 / 3,125 (91.1%)<!-- /worldline:value -->** reachable, <!-- worldline:value cov.b173.server.all.dead_m -->163<!-- /worldline:value --> dead), **<!-- worldline:value cov.b173.server.all.raw_instr_pct -->116,342 / 125,680 (92.6%)<!-- /worldline:value -->** instructions (`1,639 / 1,866` unstripped debug-line entries in the official JAR)
- Largest uncovered simulation classes (missed raw branches): <!-- worldline:value cov.b173.server.top_missed_raw -->World 29, BlockPistonBase 28, BlockPumpkin 26, EntityPlayer 21<!-- /worldline:value -->

| Subsystem (b1.7.3 official, <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> runs) | Raw branches | Dead B | Nonterm B | Reachable branches | Methods (raw / reach) |
| --- | --- | ---: | ---: | --- | --- |
| `block` | <!-- worldline:value cov.b173.server.bucket.block.raw_branches_pct -->2,672 / 2,929 (91.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_b -->263<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_branches_pct -->2,672 / 2,666 (100.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.raw_methods -->650 / 726<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.block.reach_methods_pct -->650 / 699 (93.0%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.b173.server.bucket.chunk.raw_branches_pct -->1,725 / 1,798 (95.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_b -->84<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_branches_pct -->1,725 / 1,714 (100.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.raw_methods -->212 / 242<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.chunk.reach_methods_pct -->212 / 222 (95.5%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.b173.server.bucket.entity.raw_branches_pct -->2,537 / 2,714 (93.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_b -->235<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_branches_pct -->2,537 / 2,479 (102.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.raw_methods -->582 / 627<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.entity.reach_methods_pct -->582 / 590 (98.6%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.b173.server.bucket.spawner.raw_branches_pct -->111 / 114 (97.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_b -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_branches_pct -->111 / 111 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.raw_methods -->7 / 8<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.b173.server.bucket.world.raw_branches_pct -->1,278 / 1,324 (96.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_b -->62<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_branches_pct -->1,278 / 1,262 (101.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.raw_methods -->221 / 230<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.world.reach_methods_pct -->221 / 221 (100.0%)<!-- /worldline:value --> |
| **simulation** | **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,323 / 8,232 (101.1%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.raw_methods -->1,672 / 1,833<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,672 / 1,739 (96.1%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.b173.server.bucket.items.raw_branches_pct -->1,409 / 1,466 (96.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_b -->38<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_branches_pct -->1,409 / 1,428 (98.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.raw_methods -->402 / 423<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.items.reach_methods_pct -->402 / 412 (97.6%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.b173.server.bucket.server.raw_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.raw_methods -->111 / 114<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.server.reach_methods_pct -->111 / 114 (97.4%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.b173.server.bucket.other.raw_branches_pct -->569 / 586 (97.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_b -->18<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_branches_pct -->569 / 568 (100.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.raw_methods -->121 / 134<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.other.reach_methods_pct -->121 / 125 (96.8%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.b173.server.bucket.excluded.raw_branches_pct -->734 / 1,108 (66.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_b -->287<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_branches_pct -->734 / 821 (89.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.raw_methods -->540 / 784<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.bucket.excluded.reach_methods_pct -->540 / 735 (73.5%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,647 / 11,663 (99.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.raw_methods -->2,846 / 3,288<!-- /worldline:value --> / <!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,846 / 3,125 (91.1%)<!-- /worldline:value -->** |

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
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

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
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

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
official JAR and its mapped twin, and no earlier hash changed. [Forced states](forced-states.md) says how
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
  `11,035 / 11,674 (94.5%)` -> **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,647 / 11,663 (99.9%)<!-- /worldline:value -->** reachable (lockstep cases alone).
- Simulation branches: `8,114 / 8,232 (98.6%)` -> **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,323 / 8,232 (101.1%)<!-- /worldline:value -->** reachable.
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
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173).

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
plus expanded mechanical bytecode dead-code proofs in `census/subsystems/` (`2,252` rows in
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

This list is that of the 82-case round. The [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) is current.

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
