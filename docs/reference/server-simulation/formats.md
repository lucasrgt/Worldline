---
title: Server simulation formats
description: The simulation boundary and versions 1 to 3 of lockstep-script and lockstep-trace.
status: stable
since: 2.0
---

# Server simulation formats

Part of [Server simulation](../server-simulation.md).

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
(see [Fidelity to a real server](determinism.md#fidelity-to-a-real-server)) serializes it with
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
