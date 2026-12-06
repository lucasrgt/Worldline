---
title: Wire
description: The wire-transcript recorder: full packet transcripts of official Beta 1.7.3 (Protocol 14) and 1.2.5 (Protocol 29) client and server sessions, the wire-trace format and the crossplay modes.
status: stable
since: 2.0
---

# Wire

The Wire-Transcript Oracle is Worldline's network-level crossplay oracle for **Minecraft Beta 1.7.3**
(Protocol 14) and **Minecraft 1.2.5** (Protocol 29), supporting single-client and 2-client
multi-client sessions, and on Beta 1.7.3 a 16-client crowd session. It runs the untouched official client and dedicated server JARs completely
headless through a transparent TCP proxy (`WireRecorder`), frames and decodes every packet in both
directions, drives official runs in per-tick lockstep on the game's own network writer schedule
(`WireWriterModel`, `WireTickServer`, `WireTickClient`), writes each stream in wire order with a
server-tick axis as `wire-trace 2` text, and binds frozen transcripts and client-state checkpoints under dedicated
evidence PINs (`evidence/b1.7.3/vanilla/wire/PIN` and `evidence/1.2.5/vanilla/wire/PIN`).

An external server (`--server <exe>`) or external client (`--client <cmd>`) can be dropped into
either side of the proxy and diffed against the frozen official baseline.

```text
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--multi|--session NAME|--all]
java -Xmx1g tools/harness/wire/WireOracle.java freeze [--game b1.7.3|1.2.5] [--multi|--session NAME|--all]
java -Xmx1g tools/harness/wire/WireOracle.java replay-verify [--fast]
java -Xmx1g tools/harness/wire/WireOracle.java replay-freeze
java -Xmx1g tools/harness/wire/WireOracle.java replay-report <report-dir> [--out DIR] [--promote <case-dir>]
java -Xmx1g tools/harness/wire/WireOracle.java replay-case <case-dir> [--stepped-server <exe>] [--out DIR]
java -Xmx1g tools/harness/wire/WireOracle.java record [--game b1.7.3|1.2.5] [--multi|--session NAME] [--free] [--out DIR]
java -Xmx1g tools/harness/wire/WireOracle.java compare A/session.trace B/session.trace
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--multi|--session NAME] --server <exe>
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--session NAME] --client "<cmd>"
java -Xmx1g tools/harness/wire/WireOracle.java selftest
```

All commands require JDK 21 (matching Worldline's pinned toolchain), verify the SHA-256 digests of
both untouched Mojang JARs declared in `artifacts/minecraft-{b1.7.3,1.2.5}-{client,server}.properties`,
unset `DISPLAY`, `WAYLAND_DISPLAY`, and `XAUTHORITY` on all child processes, pass
`-Djava.awt.headless=true` and `-Xmx1g` to every child JVM, cap concurrent game JVMs to at most 2
(even in 2-client `--multi` mode via `WireMultiHost`), and never create an OS window.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/wire/WireOracle.java` | Single-file JEP 330 entry point; compiles components and spawns `WireRunner` |
| `tools/harness/wire/sync/` | Per-tick lockstep barrier and writer schedule (`WireNetCounter`, `WireWriterModel`, `NetworkWriterSchedule`, `WireNetNames`, `WireTickServer`, `WireTickClient`) |
| `tools/harness/wire/launcher/` | Isolated class loader + ASM rewriter (`WireLauncher`, `WireRewriter`) and single-JVM dual-client hosts (`WireMultiHost`, `WireMultiRareHost`, `WireMultiPeer`) |
| `tools/harness/wire/proxy/WireRecorder.java` | Transparent full-duplex TCP proxy (`127.0.0.1` ephemeral port) framing single, sequential (`--session rare`), or 2-client `C1`/`C2` streams |
| `tools/harness/wire/proxy/WireDecoder*.java` | Protocol 14 (57 vanilla + `0xE6`, `0xFE`) and Protocol 29 (68 vanilla + `0xFA`, `0xFE`, GZIP stack NBT, Anvil `0x33`) decoders |
| `tools/harness/wire/proxy/WireCodec*SelfTest.java` | Round-trip codec tests covering all Protocol 14 and Protocol 29 packets, NBT, unknown IDs, and bad directions |
| `tools/harness/wire/proxy/WireNormalizer.java` | Single-client `wire-trace 2` normalizer (`N1`, `N2`, `N5`–`N9`) |
| `tools/harness/wire/proxy/WireStepRelay.java` | Control-channel relay that gives every packet its server tick (preserving tick offsets across `DROP`) |
| `tools/harness/wire/proxy/WireFreeCompare.java` | Free-running check C8 (`compare`) |
| `tools/harness/wire/proxy/WireMultiNormalizer.java` | 2-client multi-client normalizer with shared entity ID mapping and exact cumulative peer movement coalescing |
| `tools/harness/wire/proxy/WireDiff.java` | Structured `wire-diff 1` report separating semantic diffs, raw-hash diffs, and state diffs |
| `tools/harness/wire/proxy/WireEvidence.java` | Evidence reader/writer and official JAR SHA-256 checker |
| `tools/harness/wire/proxy/WireServerHandle.java` | Launches official lockstep/free-running server or `--server <exe>` with fixture world and `server.properties` |
| `tools/harness/wire/proxy/WireRunner.java` | Orchestrator for `selftest`, `record`, `freeze`, `verify` (`base`, `multi`, `rare`, `rare-multi`, `--all`, named in `WireSessions`), `replay-verify`, `replay-freeze`, and single-client crossplay (`WireSessionSupport`) |
| `tools/harness/wire/proxy/WireReplay*.java` | 4/4 official+mapped Protocol 14 wire-to-lockstep replay (`WireReplayCodec`, `WireReplayClient`, `WireReplayWorldState`, `WireReplayRunner`) |
| `tools/harness/wire/proxy/WireReport*.java` | Playtest report lockstep replay, official judgement, and frozen regression case verification (`WireReportFrames`, `WireReportBundle`, `WireReportCase`, `WireReportClient`, `WireReportRunner`) |
| `tools/harness/wire/proxy/WireMultiRunner.java` | Orchestrator for 2-client multi-client sessions (`WireServerHandle` + `WireMultiHost` / `WireMultiRareHost`) |
| `tools/harness/wire/server/` | Beta 1.7.3 fixture generators (`OfficialWireFixture`, `OfficialWireRareFixture`), official server main, server `WireRandom` |
| `tools/harness/wire/client/` | Headless Beta 1.7.3 single-client (`base` 14 stages, `rare` 8 stages) and multi-client 5-stage peer drivers |
| `tools/harness/wire/server125/` | Minecraft 1.2.5 Anvil fixture generators (`OfficialWire125Fixture`, `OfficialWire125RareFixture`), server main + 1.2.5 hooks, server `WireRandom` |
| `tools/harness/wire/client125/` | Headless Minecraft 1.2.5 single-client (`base` 19 stages, `rare` 8 stages via `OfficialClient125RareSession`/`Stages`) and multi-client 5-stage peer drivers |
| `tools/harness/wire/headless/` | Minimal pure-Java LWJGL/SoundSystem stubs compiled alongside `adapters/b173-client/headless-src/` |
| `tools/harness/WireCensusCheck.java` | Gate check (`wire-census`) comparing official `<clinit>` packet bytecode against frozen traces, PINs, and `ratchets.properties` |
| `tools/harness/wire/evidence/` | Frozen baselines: root, `b1.7.3-multi/`, `b1.7.3-rare/`, `b1.7.3-rare-multi/`, `1.2.5/`, `1.2.5-multi/`, `1.2.5-rare/`, `1.2.5-rare-multi/` |
| `evidence/b1.7.3/vanilla/wire/PIN` | Dedicated schema-2 PIN sealing all four Beta 1.7.3 wire baselines (independent of `vanilla/protocol/PIN`) |
| `evidence/1.2.5/vanilla/wire/PIN` | Dedicated schema-2 PIN sealing all four Minecraft 1.2.5 wire baselines |

Scratch outputs (compiled classes, generated fixture worlds, run directories, diff reports) are
written strictly under gitignored `.worldline/wire/`. No Mojang JARs, `.class` files, assets,
decompiled source, or raw chunk binaries are committed.

## Protocol 14 & Protocol 29 Framing & Decoders

`WireRecorder` sits between client(s) and server as full-duplex forwarding threads (`C2S` and `S2C`
per connection; tagged `C1:` and `C2:` in `--multi` mode). Each thread forwards raw bytes unchanged,
decodes one complete packet frame at a time, and records global/directional sequence numbers,
packet ID, canonical packet name, decoded semantic fields, raw byte length, and raw-wire SHA-256.

### Protocol 14 (Beta 1.7.3)

`WireDecoder` implements all **57 vanilla Beta 1.7.3 packet IDs** plus `0xE6` (`ModLoaderMP`) and
`0xFE` (`ServerListPing`). Key wire rules enforced:

- `0x64 OpenWindow` title uses Modified UTF-8 (`readUTF`), while all other Beta 1.7.3 strings use
  UTF-16BE (`Packet.readString`).
- `0x0D PlayerLookMove` swaps `(y, stance)` in C2S vs `(stance, y)` in S2C.
- `DataWatcher` type 5 (`ItemStack`) always reads 5 bytes unconditionally.
- `0x33 MapChunk` inflates the zlib payload and verifies `(sx * sy * sz * 5) / 2` bytes, recording
  only `decomp_len` and `decomp_sha256` (never raw chunk bytes).
- Vanilla Beta 1.7.3 server never increments `NetServerHandler.field_15_f` and thus never emits
  `S2C 0x00 KeepAlive`.

### Protocol 29 (Minecraft 1.2.5)

`WireDecoder29` implements all **68 vanilla Minecraft 1.2.5 packet IDs** plus `0xFA`
(`CustomPayload`) and `0xFE` (`ServerListPing`). Key Protocol 29 wire additions enforced:

- **ItemStack conditional GZIP NBT (`0x0F`, `0x66`, `0x67`, `0x68`, `0x6B`)**: for the 49
  damageable item IDs (`WireDecoder29Items.hasNbtTag`), a signed `short` length follows; when
  `len >= 0`, the GZIP-compressed NBT payload is read, decompressed, and recorded by SHA-256
  (verifying enchanted-sword NBT on the wire in Stage 12).
- **Anvil `0x33 MapChunk`**: decodes `(cx, cz, groundUp, primaryBitMask, addBitMask, unusedInt)`
  and inflates the zlib section data (`16` 4096-byte block/meta/light sections + optional add
  nibbles + optional 256-byte biome array), recording `decomp_len` and `decomp_sha256`.
- **`0x34 MultiBlockChange`**: 4-byte packed records (`(x<<12)|(z<<8)|y`, `(id<<4)|meta`).
- **New gameplay packets**: `0x1A` EntityExpOrb, `0x23` EntityHeadRotation, `0x29` EntityEffect,
  `0x2A` RemoveEntityEffect, `0x2B` Experience, `0x6B` CreativeSetSlot, `0x6C` EnchantItem,
  `0x84` UpdateTileEntity, `0xC9` PlayerInfo, `0xCA` PlayerAbilities.
- **`0x01 Login` & `0x09 Respawn`**: 4-byte `int` dimension, `levelType` string, `gameMode`,
  `difficulty`, `worldHeight`, and `maxPlayers`.

Both `WireCodecSelfTest` (57 vanilla + `0xE6` + `0xFE`) and `WireCodec29SelfTest` (68 vanilla +
`0xFA` + `0xFE` + GZIP NBT + fault checks) run automatically on every `WireOracle` invocation.

## Per-Tick Lockstep on the Game's Own Network Schedule

Official runs execute in lockstep without modifying either Mojang JAR. Each round, every client runs
one tick, the server runs one tick, and every client waits for what the server has put on the socket.
The packets each side sends, and when they reach the socket, follow the schedule of the game's own
`NetworkWriterThread` rather than the barrier's.

### The writer schedule (`WireWriterModel`)

The vanilla writer loop is `while (sendPacket()); sleep(100); flush` on b1.7.3 and
`while (sendPacket()); flush; sleep(2)` on 1.2.5. `wakeThreads()` interrupts the sleep. Both sides call
it once per tick: the client from `NetClientHandler.processReadPackets`, the server from
`NetworkManager.processReadPackets` and `NetworkListenThread`. `sendPacket` sends at most one data packet
and one chunk-queue packet per call, and it holds the chunk queue for its first 50 calls
(`field_20100_w`). `EntityPlayerMP` queues a MapChunk only while fewer than 4 chunk packets wait
(`getNumChunkDataPackets() < 4`).

`WireWriterModel` attaches to each `NetworkManager` before its first packet. It runs that loop with
the game's own `sendPacket` and `Packet.writePacket`, on the thread that drives the ticks, at the points
where the real thread runs it. `NetworkWriterSchedule` decides those points; the server lockstep's
connection stand-in runs the same class over its own send queues:

| Side | Real loop | Model |
| --- | --- | --- |
| b1.7.3 server | woken once per tick, flushes the previous drain, drains | flush and drain after the tick, so one drain holds the whole tick |
| b1.7.3 client | woken in `WorldClient.tick` (`processReadPackets`) | flush and drain at the wake |
| 1.2.5 server | loops every 2 ms | 25 loops (50 ms / 2 ms) after the tick |
| 1.2.5 client | loops every 2 ms | one loop at the wake, 25 after the tick |

So a b1.7.3 packet reaches the socket one wake after it was drained: a reply goes on the wire at the
end of the server tick after the one that handled the request, and the warm-up and the `< 4` throttle
act on the real queues. The
bytes go through a JDK `BufferedOutputStream` of the game's size (5120), so overflow flushes are the
real ones. The real writer thread is parked at its first flush and never sends; the model sets the
warm-up counter to 49 for the one loop the thread ran at start. Interrupts from the game's 2 s close
timers (`ThreadCloseConnection`, `ThreadMonitorConnection`) are not followed; the session runs that
timer itself. A writer whose `NetworkManager` is no longer running does nothing, as the real thread
has left its loop; a b1.7.3 server writer that nothing wakes loops when its 100 ms sleep ends, at the
end of the second tick.

Two choices are free-running observations, not code facts. A woken b1.7.3 server writer drains only
after the server thread has also run `onTick` and the entity trackers: the harvest BlockChange and the
`PlayerInstance` BlockChange of one dig alternate with the same tick's Statistic packets. A woken b1.7.3
client writer drains before the tick's movement packet: the `Packet13` echo of `processReadPackets`
and the movement packet of the same tick arrive 50 ms apart. Both match the timings below.

### Barrier, inputs and the tick axis

- `WireNetCounter` wraps the `readPackets`, `dataPackets` and `chunkDataPackets` lists to count
  packets. `delivered()` counts the packets whose last byte has reached the socket.
- `WireTickServer` (`--step-port`) serves `ACCEPT`, `STEP`, `DROP` and `QUIT`. On `STEP c1 c2` it
  waits until each server `NetworkManager` has read the `ci` packets the client's writer delivered,
  runs `doTick` once, lets the writer model run, and replies with the delivered S2C counts.
- The client ticks the way the vanilla client does: `Minecraft.runTick` every tick once the world
  exists, and before that `GuiConnecting.updateScreen` (`processReadPackets`). It never skips a tick
  and never processes packets between ticks.
- Scripted inputs run at the vanilla input point of `runTick`, right after
  `PlayerControllerMP.updateController` (`xk.c` on b1.7.3, `rk.c` on 1.2.5), whose last call is
  `SoundManager.playRandomMusicIfReady` (`yo.c`, `sd.c`). On both versions `runTick` then handles
  the screen, mouse and keyboard input, `updateEntities` queues the movement packet, and
  `WorldClient.tick` (`mm.l`, `je.c`) processes the read packets and wakes the writer, so a click
  is drained at the wake of its own tick. The session's `SoundManager` hook runs the input when
  `playRandomMusicIfReady` returns. Clicks go through the
  private `Minecraft.clickMouse` with `objectMouseOver` set to the target, so Place, Animation and
  `sendUseItem` follow vanilla order and conditions, and `Packet15Place` keeps the live stack as the
  game does.
- A quit runs as `GuiIngameMenu` runs it: `Packet255` through `func_28142_c` / `quitWithPacket`, then no
  more client ticks. The server ticks 40 times (the 2 s close timer), then the timer's wake and
  `networkShutdown` run.
- `WireStepRelay` relays the control channel in the runner. Each packet gets `t=`: the first server
  tick whose `STEP` count (C2S) or reply count (S2C) covers it.
- `WireMultiHost` runs both clients in one JVM under two class loaders (2 game JVMs in total): C1 ticks,
  C2 ticks, the server ticks, both clients wait for their packets.

### JVM determinism hooks (`WireLauncher` / `WireRewriter`)

- Every non-JDK `new java.util.Random()` site is rewritten to `WireRandom.create(owner, type,
  ordinal)`, and `Math.random()` is seeded (`seed 17320110707`).
- Under `-Dwire.compat=1.2.5-server` / `1.2.5-client` (never on Beta 1.7.3):
  - a synthetic `Comparable` over `(a, b)` on `ChunkCoordIntPair` (`abl` server, `sj` client), so the
    `x ^ z` hash collisions of 1.2.5 do not fall back to identity-hash tie-breaks in tree bins;
  - `PlayerUsageSnooper.a()V` (`abn` server, `vt` client) is a no-op, so login starts no telemetry
    thread;
  - `ThreadedFileIOBase.threadedIOInstance.waitForFinish()` (`dk.a.a()`) runs after init and after every
    server tick. `World.scheduledTickSet` (`ge.I`) stays the game's `HashSet`.
- Every 1.2.5 wire JVM runs with `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`, like the 1.2.5
  server lockstep and saves oracles: the `scheduledTickSet` bins turn into trees, and equal hashes in a
  tree bin are ordered by identity hash, which `hashCode=2` makes 1 in every process.
- Each hook is a `hazard.N` line of the wire PIN, with the same wording as the 1.2.5 saves and
  worldgen PINs and the `LockstepAgent` policy lines.

## Scripted Sessions & Fixtures

### Beta 1.7.3 single-client (14 stages, `OfficialClientSession`)

The initial Beta 1.7.3 single-client contract (`state 3196b591...`): login + 49 chunks, walk east, mine Dirt with
Gold Shovel (`blockStrength = 0.80F`), pickup Dirt, place Cobblestone (looking at the block, pitch 36), 2x2 inventory craft,
3x3 workbench craft, chat echo, Pig combat hit, ignite Obsidian portal, `/kill` inside walled SE
death alcove, bed respawn + 49 chunks, Nether portal transit + 49 chunks, quit through
`GuiIngameMenu`'s packet and close timer.

### Minecraft 1.2.5 single-client (19 stages, `OfficialClient125Session`)

Extends the single-chunk arena on an Anvil world with 1.2.5 mechanics:

| Stage | Checkpoint key | Actions exercised | Key Protocol 29 packets |
| --- | --- | --- | --- |
| 1–9 | `stage.01_login_spawn`..`09_mob_hit` | Login + 49 Anvil chunks, walk, Gold Shovel dig, pickup, place, 2x2/3x3 craft, chat, Pig hit | `0x01`, `0x33` (Anvil), `0xC9`, `0x0E`, `0x15`, `0x16`, `0x0F`, `0x64`–`0x6A`, `0x03`, `0x07` |
| 10 | `stage.10_villager_check` | Verify tracked Villager entity (`profession=0`, right-click opens no window in 1.2.5) | `0x18`, `0x23`, `0x07` |
| 11 | `stage.11_xp_pickup` | Walk to stationary XP orb (`value=60`) and collect to `level=4` | `0x1A`, `0x16`, `0x2B` |
| 12 | `stage.12_enchant` | Open Enchantment Table `(7, 70, 6)`, place Stone Sword, send `0x6C`, verify GZIP NBT enchantment | `0x64`, `0x66`, `0x69`, `0x6C`, `0x67` (with NBT), `0x2B`, `0x65` |
| 13 | `stage.13_eat_hunger` | Eat Bread from `food=14` to `food=19, sat=6.0` | `0x0F`, `0x26 (status=9)`, `0x08`, `0x67` |
| 14 | `stage.14_potion` | Drink Potion of Swiftness (`0x29` effect=1), then drink Milk Bucket (`0x2A` clear) | `0x0F`, `0x29`, `0x2A`, `0x67` |
| 15–19 | `stage.15_portal_lit`..`19_logout` | Light Nether portal, walk inside SE alcove (`z >= 7.8` margin clearing `x=10` wall), `/kill`, bed respawn, Nether transit, `0xFF` logout | `0x0F`, `0x35`, `0x03`, `0x08`, `0x09`, `0x33`, `0xFF` |

### 2-client multi-client (5 stages, `WireMultiHost` — Beta 1.7.3 & 1.2.5)

Two players (`WirePlayer1` as `C1` at `(7.5, 70, 8.5)`, `WirePlayer2` as `C2` at `(11.5, 70, 8.5)`)
logged into the same server simultaneously:

1. `stage.01_join_see_peer`: both log in sequentially (`C1` then `C2`), receive 49 chunks, and
   observe the peer via `0x14 NamedEntitySpawn` (plus `0xC9 PlayerInfo` on 1.2.5).
2. `stage.02_peer_move`: `C1` walks east 1 block while `C2` walks west 1 block, exercising
   bidirectional peer `0x1F`/`0x21` movement updates (and `0x23` head rotation on 1.2.5).
3. `stage.03_pvp_hit`: `C1` equips Stone Sword (`0x10`, peer `0x05 PlayerInventory`), swings
   (`0x12`), and strikes `C2` (`0x07 UseEntity`), verifying knockback (`0x1C`), hurt status
   (`0x26`), damage (`0x08 UpdateHealth`: `health=14` on b1.7.3, `health=15` on 1.2.5), and
   `C1`'s sword durability (`0x67`).
4. `stage.04_block_coop`: `C1` mines shared Dirt at `(8, 70, 6)` (`0x3D DoorChange` break effect,
   `0x35 BlockChange`, `0x15 PickupSpawn`); `C2` walks over to pick it up (`0x16 Collect`,
   `0x1D DestroyEntity`) and places Cobblestone into `(8, 70, 6)` (`0x0F`, `0x35` visible to `C1`).
5. `stage.05_logout`: `C2` disconnects via `0xFF` and `C1` observes `0x1D DestroyEntity` (plus
   `0xC9 online=false` on 1.2.5) before disconnecting cleanly.

### Rare single-client sessions (`--session rare`)

- **Beta 1.7.3 (`OfficialClientRareSession`, 8 stages `stage.r01_login`..`stage.r08_logout`)**:
  uses thunderstorm-enabled `OfficialWireRareFixture` (`RAND_SEED=17320110725`), exercising
  rain onset (`0x46 reason=1`), lightning bolt (`0x47`), sneak press/release (`0x13 actions 1,2`),
  sleep & Leave Bed (`0x11`, `0x13 action=3`), full night sleep clearing weather (`0x46 reason=2`),
  held Map (`0x83`), Note Block (`0x36`), Sign edit (`C2S/S2C 0x82`), Furnace smelting (`0x69`),
  Falling Sand (`0x17 type=70`), Painting placement (`0x19`), Sheep shearing (`0x28`), Boat &
  Minecart spawn/mount/dismount (`0x17 types 1,10`, `0x27`), Bow/Snowball/Egg/Fishing Float (`0x17
  types 60,61,62,90`), TNT ignition & explosion (`0x17 type=50`, `0x3C count=449`), and broken-bed
  respawn (`0x46 reason=0`).
- **Minecraft 1.2.5 (`OfficialClient125RareSession` + `OfficialClient125RareStages`, 8 stages
  `stage.r00_server_ping`..`stage.r07_logout`)**: runs sequential connection 1 (`0xFE` Server List
  Ping -> `0xFF` MOTD reply, then `DROP 0`) before `WirePlayer` login (`RAND_SEED=17320110739`),
  adding double-tap sprint (`0x13 actions 4,5`), MobSpawner (`0x84 TileEntityData`), `/gamemode`
  creative flight & creative slots (`0x46 reason=3`, `C2S/S2C 0xCA`, `C2S 0x6B slots 36,-1`),
  Sharpness I Pig crit (`0x12 anims 6,7`), Ender Pearl (`0x17 type=65`), Splash Potion (`0x17
  type=73 thrower=16386`), and End Portal round-trip (`dim=1` -> return portal -> `0x46 reason=4`
  `GuiWinGame`).

### Rare 2-client sessions (`--session rare-multi`, `WireMultiRareHost`)

Exercises peer-only and concurrency packets across both eras (`5` stages `stage.r01_join`..`stage.r05_kick`):
concurrent Chest clicks by `C1` and `C2` forcing mismatch `S2C 0x6A accepted=false` and `C2S 0x6A`
confirmation, `C1` digging the Chest while `C2` holds it open to trigger server-forced `S2C 0x65
CloseWindow`, `C2` equipping armor slots `1..4` (`S2C 0x05`) and sneaking (`S2C 0x28`), `/tp
WirePlayer2 WirePlayer1` (`S2C 0x22 EntityTeleport`), and `/kick WirePlayer2` (`S2C 0xFF` disconnect).

### 16-client crowd session (`--session crowd`, `WireMultiCrowdHost`, Beta 1.7.3)

Sixteen official clients (`WireCrowd01`..`WireCrowd16`, tags `C1`..`C16`) run in one host JVM,
each in its own `WireLauncher` class loader, against one stepped official server. The fixture
seeds them on a 4 x 4 grid, 4 blocks apart, inside chunk `(0, 0)` of the multi arena, each with a
Gold Shovel, 8 Cobblestone and a Stone Sword. Each round every connected client ticks in index
order, the server ticks once and every client waits for its packets; the tick server takes up to
16 slots.

1. `stage.01_join_see_crowd`: one login at a time; each client waits for its 49 chunks before the
   next connects, then every client must see the other fifteen (`0x14` per peer, `0x05` equipment).
2. `stage.02_crowd_move`: even rows walk south and odd rows north for 5 ticks, then back.
3. `stage.03_crowd_pvp`: the eight even clients hit their east neighbours in one tick.
4. `stage.04_half_quit`: `C9`..`C16` quit in one tick through `GuiIngameMenu`'s packet; the first
   half keeps playing through the close timer and sees all eight despawn.
5. `stage.05_logout`: `C1`..`C8` quit together.

The normalizer writes each client's `C2S` and `S2C` streams in tag order (`mode multi-client
clients=16`), with the multi-client entity mapping and peer movement coalescing of the
2-client sessions.

## Normalization (`wire-trace 2`)

Each stream is in the order its writer put the packets on the wire, and each line carries `t=`, the
server tick that first sees it. The writer leaves `t=` out at tick 0 (a packet sent before the first
tick), so such a line goes straight from its fields to `raw_sha256=`. The lockstep schedule is deterministic, so no rule reorders packets
or drops a packet type for timing. `KeepAlive` (1.2.5, 21-tick cadence, seeded id) and `UpdateTime`
(exact world time) are kept.

| Rule | Scope | Transformation |
| --- | --- | --- |
| **N1** | All | Each direction as its own stream (`C2S`, then `S2C`; per client `C1`, `C2` in `--multi`), in wire order, every line with `t=` except at tick 0. |
| **N2** | All | Process-local entity ids remapped (`@E(n)` -> `E1, E2, ...` by first appearance in `S2C`; one table for `C1` and `C2`). |
| **N5** | All | Consecutive identical `C2S 0x0A Flying(onGround=...)` collapsed. |
| **N6** | Single (`0x1E`–`0x23`); Multi (non-player only) | Non-player tracker motion dropped; `0x15 PickupSpawn` sub-block `pos`/`vel`, `0x18 MobSpawn` `rot` and `0x1C EntityVelocity` (deduplicated per entity and dimension) normalized. In `--multi`, consecutive peer-player movement is coalesced into the cumulative `d=(dx,dy,dz)` and last `rot`, at the tick of its last packet, with the held `0x23` head rotation after it; these lines keep their ticks but not their wire position. |
| **N7** | Protocol 29 | `0xC9 PlayerInfo` `ping=NORM` (wall-clock round trip) and unchanged rows deduplicated. |
| **N8** | Protocol 29 | `C2S 0x02 Handshake` loopback port normalized (`;127.0.0.1:PORT`). |
| **N9** | Protocol 29 | Consecutive identical `0x69 UpdateProgressbar` frames deduplicated per window and property. |

N3 (KeepAlive stripped, UpdateTime collapsed to `time=NORM`) and N4 (chunk-queue packets moved to the
end of each dimension and MapChunks sorted by coordinates) are gone. N3 rested on a wall-clock
KeepAlive that 1.2.5 does not have (`NetServerHandler` counts ticks). N4 produced an order no writer
sends; the data and chunk queues interleave as `sendPacket` alternates them, and the model fixes which
packets each drain holds.

## Free-Running Check (C8)

`record --free` runs the official server on its own run loop and the official clients on a 20 TPS clock
with their real writer threads; `t=` is then the 50 ms slot of arrival at the proxy.
`compare A B` reports, per stream, which packet types differ, the tick shift of matched packets, and
where packets of different types change order. It masks the wall-clock fields: the `UpdateTime` world
age and the C2S movement coordinates.

Measured on 2026-12-01, two free-running sessions per mode against each other and against lockstep:

| Mode | S2C types equal (free/free) | S2C types equal (free/lockstep) | S2C order differences (free/free, free/lockstep) |
| --- | --- | --- | --- |
| b1.7.3 single | 23/23 | 22/23 (UpdateTime count) | 25, 26 |
| b1.7.3 --multi | C1 21/23, C2 23/24 | C1 20/23, C2 22/24 | C1 19, 17; C2 9, 15 |
| 1.2.5 single | 30/33 | 30/33 | 55, 65 |
| 1.2.5 --multi | C1 24/28, C2 25/29 | C1 24/28, C2 25/28 | C1 29, 40; C2 21, 29 |

What differs, and why:

- **Real-time phase.** UpdateTime values and counts, KeepAlive counts, peer movement bursts, the S2C
  `PlayerLookMove` corrections and the C2S movement coordinates follow how long the server ran before
  the login, the length of the session and the client's real tick lengths. Two free-running sessions
  differ in the same fields.
- **Server uptime before login.** The 1.2.5 XP orb is tracked one 1/32 block higher in lockstep
  (`pos=(48,2245,144)` against `2244`): the lockstep server has ticked only for the session, while the
  orb settles during the free server's idle ticks. The 1.2.5 multi KeepAlive ids diverge from the
  fourth on, since `NetServerHandler.rndmObj` is static and C2 joins at a different tick.
- **Batch boundaries.** Real tick jitter now and then puts two client ticks in one 50 ms slot (both
  `BlockDig` packets of the dig in one batch). The cross-type order differences of lockstep against a
  free run are of the same kind and number as those of two free runs.
- **Delivery delay.** A b1.7.3 request reaches its reply 76-77 ms later at the proxy (chat echo, dig
  BlockChange): the next server tick plus the one-tick flush delay of the writer.
- **Flint and steel on 1.2.5.** The free 1.2.5 client sends `Place item=259:1:0` and the server answers
  with `SetSlot slot=40 item=259:1:1`. Its 2 ms writer serializes `Packet15Place` while
  `ItemFlintAndSteel.onItemUse` is still building the portal, before `damageItem`. Cobblestone is quick
  enough to go out after the decrement (`4:7:0` in every run). Lockstep drains after the click and sends
  `259:1:1`. This is the one race the model resolves the other way; see the open problems.

## Frozen Evidence & Dedicated Wire PINs

Wire baselines are bound under their own `wire` domain PINs in `evidence/manifest.properties`,
leaving `evidence/b1.7.3/vanilla/protocol/PIN` completely untouched:

- **`evidence/b1.7.3/vanilla/wire/PIN`** (`schema=2`, `game=b1.7.3`, `variant=vanilla`, `domain=wire`,
  `evidence.sha256=`<!-- worldline:value pin.b173.vanilla.wire.evidence_sha256 -->87e66b56fdb99c217552859b8baad277ee308526db5920921f19b065fe698b52<!-- /worldline:value -->,
  `coverage.packet-dirs=`<!-- worldline:value pin.b173.vanilla.wire.cov.packet-dirs -->64/71<!-- /worldline:value -->, `coverage.reachable-packet-dirs=`<!-- worldline:value pin.b173.vanilla.wire.cov.reachable-packet-dirs -->64/64<!-- /worldline:value -->)
- **`evidence/1.2.5/vanilla/wire/PIN`** (`schema=2`, `game=1.2.5`, `variant=vanilla`, `domain=wire`,
  `evidence.sha256=`<!-- worldline:value pin.125.vanilla.wire.evidence_sha256 -->8d7ae272ede5f22cc42b558b306ef83b8bc2e4a0eeaf83e505269b358aff86c6<!-- /worldline:value -->,
  `coverage.packet-dirs=`<!-- worldline:value pin.125.vanilla.wire.cov.packet-dirs -->78/85<!-- /worldline:value -->, `coverage.reachable-packet-dirs=`<!-- worldline:value pin.125.vanilla.wire.cov.reachable-packet-dirs -->78/78<!-- /worldline:value -->)

| Mode | Evidence path | Packets | Entities | Chunks | `session.sha256` | `client-state.sha256` |
| --- | --- | ---: | ---: | ---: | --- | --- |
| `b1.7.3` single | `tools/harness/wire/evidence/` | <!-- worldline:value wire.b173_single.packets -->953<!-- /worldline:value --> | <!-- worldline:value wire.b173_single.entities -->11<!-- /worldline:value --> | <!-- worldline:value wire.b173_single.chunks -->150<!-- /worldline:value --> | `682328e33a53442d3d742e46c2fce60eb493dcf124714c29d35266cd242dc219` | `3196b5914227f5ca8d318e1166cc26e76188bcf64a41dde226cfd1f8dce01589` |
| `b1.7.3 --multi` | `tools/harness/wire/evidence/b1.7.3-multi/` | <!-- worldline:value wire.b173_multi.packets -->626<!-- /worldline:value --> | <!-- worldline:value wire.b173_multi.entities -->3<!-- /worldline:value --> | <!-- worldline:value wire.b173_multi.chunks -->98<!-- /worldline:value --> | `5eb87d30c7c9ff5906db285a6cc62c1ef767aff18bbcac9853b1f088cee9337b` | `cad302501c79055d4efd275254133208586697a8a80589ff963099d8164ac9ec` |
| `b1.7.3 --session rare` | `tools/harness/wire/evidence/b1.7.3-rare/` | <!-- worldline:value wire.b173_rare.packets -->1737<!-- /worldline:value --> | <!-- worldline:value wire.b173_rare.entities -->36<!-- /worldline:value --> | <!-- worldline:value wire.b173_rare.chunks -->114<!-- /worldline:value --> | `6cdd7068ca7786fbea20a108392994518ece7d79cbecfcece44a29c736db05b3` | `e233f4dcb353329768176f15b411caba56254e26a87e303a3615c2bda3ac440b` |
| `b1.7.3 --session rare-multi` | `tools/harness/wire/evidence/b1.7.3-rare-multi/` | <!-- worldline:value wire.b173_rare_multi.packets -->515<!-- /worldline:value --> | <!-- worldline:value wire.b173_rare_multi.entities -->4<!-- /worldline:value --> | <!-- worldline:value wire.b173_rare_multi.chunks -->98<!-- /worldline:value --> | `5d68e53b50487220b0297b1d75f5d4c298da97ae65c8d16828db46abc5581ad8` | `9af9bab13ad6fa9f8a8546e63d6248c277023ddf34051f17f46ea81ba182b04f` |
| `b1.7.3 --session crowd` | `tools/harness/wire/evidence/b1.7.3-crowd/` | 9552 | 16 | 784 | `d022bcc44d7f5ddf6a389623ed7f854c87877bee2b7028669d52bcd9a1dd1e64` | `04f1e0917fa4dce8b72a8bdf0747fecfc3c146e1500b1bb621fb6a3ba3e3fc6e` |
| `1.2.5` single | `tools/harness/wire/evidence/1.2.5/` | <!-- worldline:value wire.125_single.packets -->1275<!-- /worldline:value --> | <!-- worldline:value wire.125_single.entities -->15<!-- /worldline:value --> | <!-- worldline:value wire.125_single.chunks -->147<!-- /worldline:value --> | `65a89dbbcb8b3c32287b39cfb3561f6c952b1f6fb6cf4ce6c954a5f0ae0b44ab` | `f0210199449b1703a307c57034a3c46d0a8b5a9c988436079e2bf0e5484d5688` |
| `1.2.5 --multi` | `tools/harness/wire/evidence/1.2.5-multi/` | <!-- worldline:value wire.125_multi.packets -->691<!-- /worldline:value --> | <!-- worldline:value wire.125_multi.entities -->3<!-- /worldline:value --> | <!-- worldline:value wire.125_multi.chunks -->98<!-- /worldline:value --> | `64fe416bfd236ad485b4c30de171ca2c800cde07fed95483e2f6a8ee1ac283a1` | `1d046421e69d660edd0648945c7f58ffc9162809d81e43a0f04a0e2f8bda479c` |
| `1.2.5 --session rare` | `tools/harness/wire/evidence/1.2.5-rare/` | <!-- worldline:value wire.125_rare.packets -->2559<!-- /worldline:value --> | <!-- worldline:value wire.125_rare.entities -->41<!-- /worldline:value --> | <!-- worldline:value wire.125_rare.chunks -->166<!-- /worldline:value --> | `e7b85551cb944a3a16b9e0c3b7ae5b292a676b7c2a40c2585d6c91b05e05692e` | `f312773e145541c8d59c82f13d3365cc0e1c3fa31c1f6fac997e16916dd8a963` |
| `1.2.5 --session rare-multi` | `tools/harness/wire/evidence/1.2.5-rare-multi/` | <!-- worldline:value wire.125_rare_multi.packets -->711<!-- /worldline:value --> | <!-- worldline:value wire.125_rare_multi.entities -->4<!-- /worldline:value --> | <!-- worldline:value wire.125_rare_multi.chunks -->98<!-- /worldline:value --> | `80a0050649c82fbdb054fea597369f5d086419f0e17e3e1148daecd31bc5138f` | `91e7c889ce376aacdd1df7455402edec40e56d18cf34542c17849ccd7c70baf9` |

The crowd session was frozen from 2 identical sessions on a cloud VM and verified by 2 more there
and by a recording on a workstation, all with the same trace and state hashes. Its trace (9,562
lines) was committed in nine parts, as one commit may add at most 1,200 lines.

Every other mode was frozen from 2 identical sessions and then verified across 3 consecutive cold runs
(`rm -rf .worldline/wire`, 2 fresh sessions per `verify`): 8 sessions per mode with identical trace
and state hashes. The 1.2.5 single-client trace was committed in two parts (C2S, then S2C), since
it is longer than one commit may add. The b1.7.3 traces were refrozen when the scripted clicks moved to the
vanilla input point (single `3f2da068` -> `682328e3`, 957 -> 953 packets; multi `b350019f` ->
`5eb87d30`, 627 -> 626); the 1.2.5 traces kept their hashes under the same freeze and 3 cold
verifies, since their clicks already ran there.

## Packet Coverage Census (Protocol 14 & Protocol 29)

Packet coverage is measured over `(ID, direction)` pairs registered in `Packet.<clinit>` (`gt`/`ki` on
Beta 1.7.3, `lx`/`abs` on Minecraft 1.2.5) and enforced by `WireCensusCheck`:

- **Beta 1.7.3 (Protocol 14)**: 57 packet IDs, <!-- worldline:value wire.b173.pairs -->71<!-- /worldline:value --> registered `(ID, direction)` pairs (`21 C2S`,
  `50 S2C`). Base (`base + multi`) covered <!-- worldline:value wire.b173.base_covered -->52<!-- /worldline:value -->/<!-- worldline:value wire.b173.pairs -->71<!-- /worldline:value --> (<!-- worldline:value wire.b173.base_c2s -->18<!-- /worldline:value --> C2S, <!-- worldline:value wire.b173.base_s2c -->34<!-- /worldline:value --> S2C). With `rare + rare-multi`,
  frozen sessions cover <!-- worldline:value pin.b173.vanilla.wire.cov.packet-dirs -->64/71<!-- /worldline:value --> (<!-- worldline:value wire.b173.all_c2s -->19<!-- /worldline:value --> C2S, <!-- worldline:value wire.b173.all_s2c -->45<!-- /worldline:value --> S2C) and <!-- worldline:value pin.b173.vanilla.wire.cov.reachable-packet-dirs -->64/64<!-- /worldline:value --> reachable pairs (<!-- worldline:value pin.b173.vanilla.wire.floor.packet-dirs.pct -->90%<!-- /worldline:value --> total floor,
  <!-- worldline:value pin.b173.vanilla.wire.floor.reachable-packet-dirs.pct -->100%<!-- /worldline:value --> reachable floor).
- **Minecraft 1.2.5 (Protocol 29)**: 68 packet IDs, <!-- worldline:value wire.125.pairs -->85<!-- /worldline:value --> registered `(ID, direction)` pairs (`25 C2S`,
  `60 S2C`). Base (`base + multi`) covered <!-- worldline:value wire.125.base_covered -->64<!-- /worldline:value -->/<!-- worldline:value wire.125.pairs -->85<!-- /worldline:value --> (<!-- worldline:value wire.125.base_c2s -->20<!-- /worldline:value --> C2S, <!-- worldline:value wire.125.base_s2c -->44<!-- /worldline:value --> S2C). With `rare + rare-multi`,
  frozen sessions cover <!-- worldline:value pin.125.vanilla.wire.cov.packet-dirs -->78/85<!-- /worldline:value --> (<!-- worldline:value wire.125.all_c2s -->24<!-- /worldline:value --> C2S, <!-- worldline:value wire.125.all_s2c -->54<!-- /worldline:value --> S2C) and <!-- worldline:value pin.125.vanilla.wire.cov.reachable-packet-dirs -->78/78<!-- /worldline:value --> reachable pairs (<!-- worldline:value pin.125.vanilla.wire.floor.packet-dirs.pct -->91%<!-- /worldline:value --> total floor,
  <!-- worldline:value pin.125.vanilla.wire.floor.reachable-packet-dirs.pct -->100%<!-- /worldline:value --> reachable floor).

Rare field variants exercised across `rare` / `rare-multi` (and `base` where noted):

- **`0x17` VehicleSpawn**: P14 `type=1,10,50,60,61,62,70,90`; P29 adds `65` (ender pearl) and `73`
  (thrown splash potion, `thrower=16386`).
- **`0x3C` Explosion**: `radius=4.0`, `count=429` (P14) / `436` (P29) affected block offsets.
- **`0x46` Bed**: P14 `reason=0,1,2`; P29 `reason=0,1,2,3 (gameMode=0/1),4`.
- **`0x64` OpenWindow & `0x69` UpdateProgressbar**: `0x64` covers Chest (`type=0`), Crafting (`type=1`),
  Furnace (`type=2`, P14), and Enchanting (`type=4`, P29); `0x69` covers `bar=0,1,2`.
- **`0x82`..`0x84` & `0xCA`..`0xFF`**: `0x82` C2S/S2C (`["Worldline","Proto14","Sign","Test"]` /
  `Proto29`), `0x83` (`item=358 map=0`), `0x84` (`action=1 c1=90`), `0xCA` C2S/S2C (`flying=false`
  and `true`), `0xFE` raw ping + `0xFF` ping reply (`"Worldline 1.2.5 Wire Oracle\u00a70\u00a720"`),
  `0xFF` `"Kicked by admin"` S2C, and `0xFF` `"Quitting"` C2S.

| ID | Packet | P14 C2S | P14 S2C | P29 C2S | P29 S2C | Client emitters | Server emitters |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `0x00` | `KeepAlive` | **UNREACHABLE** | **UNREACHABLE** | all 4 | all 4 | `GuiDownloadTerrain`, `NetClientHandler` (1.2.5) | `NetServerHandler` |
| `0x01` | `Login` | all 4 | all 4 | all 4 | all 4 | `NetClientHandler` | `NetLoginHandler` |
| `0x02` | `Handshake` | all 4 | all 4 | all 4 | all 4 | `ThreadConnectToServer` | `NetLoginHandler` |
| `0x03` | `Chat` | base, rare, rare-multi | base, multi, rare-multi | base, rare, rare-multi | all 4 | `EntityClientPlayerMP` | `ConsoleCommandHandler`, `EntityPlayerMP`, `NetLoginHandler`, `NetServerHandler`, `ServerConfigurationManager` |
| `0x04` | `UpdateTime` | — | all 4 | — | all 4 | — | `MinecraftServer`, `NetLoginHandler`, `ServerConfigurationManager` |
| `0x05` | `PlayerInventory` | — | multi, rare-multi | — | multi, rare-multi | — | `EntityPlayerMP`, `EntityTrackerEntry` |
| `0x06` | `SpawnPosition` | — | all 4 | — | all 4 | — | `NetLoginHandler` |
| `0x07` | `UseEntity` | base, multi, rare | — | base, multi, rare | — | `PlayerControllerMP` | — |
| `0x08` | `UpdateHealth` | — | all 4 | — | all 4 | — | `EntityPlayerMP` |
| `0x09` | `Respawn` | base, rare | base, rare | base, rare | base, rare | `EntityClientPlayerMP`, `GuiWinGame` (1.2.5) | `ServerConfigurationManager` |
| `0x0A` | `Flying` | all 4 | **UNREACHABLE** | all 4 | **UNREACHABLE** | `EntityClientPlayerMP` | — |
| `0x0B` | `PlayerPosition` | all 4 | **UNREACHABLE** | all 4 | **UNREACHABLE** | `EntityClientPlayerMP` | — |
| `0x0C` | `PlayerLook` | multi | **UNREACHABLE** | multi, rare | **UNREACHABLE** | `EntityClientPlayerMP` | — |
| `0x0D` | `PlayerLookMove` | all 4 | all 4 | all 4 | all 4 | `EntityClientPlayerMP` | `NetServerHandler` |
| `0x0E` | `BlockDig` | all 4 | — | all 4 | — | `EntityClientPlayerMP`, `PlayerControllerMP` | — |
| `0x0F` | `Place` | all 4 | — | all 4 | — | `PlayerControllerMP` | — |
| `0x10` | `BlockItemSwitch` | base, multi, rare | — | base, multi, rare | — | `PlayerControllerMP` | — |
| `0x11` | `Sleep` | — | rare | — | rare | — | `EntityPlayerMP`, `EntityTrackerEntry` |
| `0x12` | `Animation` | all 4 | multi, rare, rare-multi | all 4 | all 4 | `EntityClientPlayerMP` | `EntityPlayerMP` |
| `0x13` | `EntityAction` | rare, rare-multi | — | rare, rare-multi | — | `EntityClientPlayerMP`, `GuiSleepMP` | — |
| `0x14` | `NamedEntitySpawn` | — | multi, rare-multi | — | multi, rare-multi | — | `EntityTrackerEntry` |
| `0x15` | `PickupSpawn` | — | all 4 | — | all 4 | — | `EntityTrackerEntry` |
| `0x16` | `Collect` | — | base, multi, rare | — | all 4 | — | `EntityPlayerMP` |
| `0x17` | `VehicleSpawn` | — | rare | — | rare | — | `EntityTrackerEntry` |
| `0x18` | `MobSpawn` | — | base, rare | — | base, rare | — | `EntityTrackerEntry` |
| `0x19` | `EntityPainting` | — | rare | — | rare | — | `EntityTrackerEntry` |
| `0x1A` | `EntityExpOrb` | — | — | — | base, rare | — | `EntityTrackerEntry` |
| `0x1B` | `Position` | **UNREACHABLE** | — | — | — | — | — |
| `0x1C` | `EntityVelocity` | — | all 4 | — | all 4 | — | `EntityTrackerEntry` |
| `0x1D` | `DestroyEntity` | — | all 4 | — | all 4 | — | `EntityTrackerEntry` |
| `0x1E` | `Entity` | — | **UNREACHABLE** | — | **UNREACHABLE** | — | — |
| `0x1F` | `RelEntityMove` | — | multi, rare-multi | — | multi, rare-multi | — | `EntityTrackerEntry` |
| `0x20` | `EntityLook` | — | multi | — | multi, rare-multi | — | `EntityTrackerEntry` |
| `0x21` | `RelEntityMoveLook` | — | multi, rare-multi | — | multi, rare-multi | — | `EntityTrackerEntry` |
| `0x22` | `EntityTeleport` | — | rare-multi | — | rare-multi | — | `EntityTrackerEntry` |
| `0x23` | `EntityHeadRotation` | — | — | — | multi, rare-multi | — | `EntityTrackerEntry` |
| `0x26` | `EntityStatus` | — | base, multi, rare | — | base, multi, rare | — | `EntityPlayerMP` (1.2.5), `WorldServer` |
| `0x27` | `AttachEntity` | — | rare | — | rare | — | `EntityPlayerMP` |
| `0x28` | `EntityMetadata` | — | rare, rare-multi | — | base, rare, rare-multi | — | `EntityTrackerEntry` |
| `0x29` | `EntityEffect` | — | — | — | base, rare | — | `EntityPlayerMP`, `EntityTrackerEntry`, `NetLoginHandler` |
| `0x2A` | `RemoveEntityEffect` | — | — | — | base | — | `EntityPlayerMP` |
| `0x2B` | `Experience` | — | — | — | all 4 | — | `EntityPlayerMP` |
| `0x32` | `PreChunk` | — | all 4 | — | all 4 | — | `PlayerInstance` |
| `0x33` | `MapChunk` | — | all 4 | — | all 4 | — | `EntityPlayerMP`, `PlayerInstance` |
| `0x34` | `MultiBlockChange` | — | base, rare | — | base, rare | — | `PlayerInstance` |
| `0x35` | `BlockChange` | — | all 4 | — | all 4 | — | `ItemInWorldManager`, `NetServerHandler`, `PlayerInstance` |
| `0x36` | `PlayNoteBlock` | — | rare | — | rare, rare-multi | — | `WorldServer` |
| `0x3C` | `Explosion` | — | rare | — | rare | — | `WorldServer` |
| `0x3D` | `DoorChange` | — | multi, rare-multi | — | multi, rare, rare-multi | — | `WorldManager` |
| `0x46` | `Bed` | — | rare | — | rare | — | `ConsoleCommandHandler` (1.2.5), `EntityPlayerMP` (1.2.5), `ServerConfigurationManager`, `WorldServer` |
| `0x47` | `Weather` | — | rare | — | rare | — | `WorldServer` |
| `0x64` | `OpenWindow` | — | base, rare, rare-multi | — | base, rare-multi | — | `EntityPlayerMP` |
| `0x65` | `CloseWindow` | base, rare, rare-multi | rare-multi | base, rare-multi | rare-multi | `EntityClientPlayerMP` | `EntityPlayerMP` |
| `0x66` | `WindowClick` | base, rare, rare-multi | — | base, rare, rare-multi | — | `PlayerControllerMP` | — |
| `0x67` | `SetSlot` | — | all 4 | — | all 4 | — | `EntityPlayerMP`, `NetServerHandler` |
| `0x68` | `WindowItems` | — | all 4 | — | all 4 | — | `EntityPlayerMP` |
| `0x69` | `UpdateProgressbar` | — | rare | — | base | — | `EntityPlayerMP` |
| `0x6A` | `Transaction` | rare-multi | base, rare, rare-multi | rare-multi | base, rare, rare-multi | `NetClientHandler` | `NetServerHandler` |
| `0x6B` | `CreativeSetSlot` | — | — | rare | **UNREACHABLE** | `PlayerControllerMP` | — |
| `0x6C` | `EnchantItem` | — | — | base | — | `PlayerControllerMP` | — |
| `0x82` | `UpdateSign` | rare | rare | rare | rare | `GuiEditSign` | `TileEntitySign` |
| `0x83` | `MapData` | — | rare | — | rare | — | `ItemMap` |
| `0x84` | `TileEntityData` | — | — | — | rare | — | `TileEntityMobSpawner` |
| `0xC8` | `Statistic` | — | all 4 | — | all 4 | — | `EntityPlayerMP` |
| `0xC9` | `PlayerInfo` | — | — | — | all 4 | — | `ServerConfigurationManager` |
| `0xCA` | `PlayerAbilities` | — | — | rare | all 4 | `EntityClientPlayerMP` | `EntityPlayerMP`, `NetLoginHandler` |
| `0xFA` | `CustomPayload` | — | — | **UNREACHABLE** | **UNREACHABLE** | — | — |
| `0xFE` | `ServerPing` | — | — | rare | — | `GuiMultiplayer` (raw `0xFE`) | — |
| `0xFF` | `KickDisconnect` | all 4 | rare-multi | all 4 | rare, rare-multi | `WorldClient` | `NetLoginHandler`, `NetServerHandler` |

Bytecode reasons for the 14 unreachable `(ID, direction)` registrations (`7` in Beta 1.7.3, `7` in 1.2.5):

- **P14 `0x00` S2C (`NetServerHandler` / `ha`)**: `ha.a()V@27` guards `new ha` with `this.f - this.g > 20`;
  `ha` has zero `putfield f:I` writes, so `f - g == 0 <= 20` is dead code in the official server JAR.
- **P14 `0x00` C2S (`GuiDownloadTerrain` / `gg`)**: `gg.a()V` emits `0x00` when its tick counter exceeds
  20, while login flushes `0x01`, `0x09`, and `0x0D` in one tick so `handlePlayerLookMove` closes the
  screen at tick 1.
- **P14 & P29 `0x0A`/`0x0B`/`0x0C` S2C & `0x1E` S2C**: zero `OP_NEW` allocations in either official
  server JAR; servers only send `0x0D` for player correction and concrete `0x1F`–`0x22` subclasses.
- **P14 `0x1B` C2S (`Position`)**: zero `OP_NEW` allocations in official Beta 1.7.3 client and server JARs.
- **P29 `0x6B` S2C (`CreativeSetSlot`)**: zero `OP_NEW` allocations in `minecraft-1.2.5-server.jar`
  (`PlayerControllerMP` emits it `C2S` only).
- **P29 `0xFA` C2S & S2C (`CustomPayload`)**: zero `OP_NEW` allocations in either official 1.2.5 JAR.

## Two-Way Crossplay Modes

The free-running crossplay modes run the candidate on its own clock, so the diff drops the `t=` ticks of both
traces; `compare` reports the timing.

- **`--server <exe>`**: launches an external server binary in a clean working directory populated
  with a fresh copy of the fixture world, pinned `server.properties`, and `ops.txt`, runs the
  official headless client(s) through `WireRecorder` (using `WireTickClient.realtime()` 50 ms
  pacing since external servers do not implement `--step-port`), and emits `wire-diff 1`
  separating `SEMANTIC_DIFF`, `RAW_HASH_ONLY` (e.g. different zlib encoders with identical
  `decomp_sha256`), `STATE_DIFF`, and `proxy_errors`. Verified against an official Beta 1.7.3
  server wrapper (`status PASS`, 0 diffs across 905 lines).
- **`--client "<cmd>"`**: launches an external single-client binary against the official server
  through `WireRecorder`, injecting `WORLDLINE_WIRE_HOST`, `WORLDLINE_WIRE_PORT`,
  `WORLDLINE_WIRE_USERNAME=WirePlayer`, `WORLDLINE_WIRE_GAME`, and `WORLDLINE_WIRE_STATE_OUT`
  (with `{host}`, `{port}`, `{state}` token expansion). Verified against an official Beta 1.7.3
  client wrapper (`status PASS`, 0 diffs across 905 lines).
- **Client wall-clock limit (`120` s default)**: both the single-client runner and the two-client
  host (`WireMultiRunner`) default to `120` s and return exit code `124` on expiry. Override it in
  `1..3600` s with `--client-timeout SECONDS`, `-Dworldline.wire.client.timeout.seconds=SECONDS`, or
  `WORLDLINE_WIRE_CLIENT_TIMEOUT_SECONDS=SECONDS` (CLI > system property > env); `WireOracle`'s
  600 s outer budget grows automatically when the client limit exceeds 120 s.

### Lockstep Replay of a Recorded Protocol 14 Session

```text
java -Xmx1g tools/harness/wire/WireOracle.java replay-verify [--fast]
java -Xmx1g tools/harness/wire/WireOracle.java replay-freeze
java -Xmx1g tools/harness/wire/WireOracle.java replay-report <report-dir> [--out DIR] [--promote <case-dir>]
java -Xmx1g tools/harness/wire/WireOracle.java replay-case <case-dir> [--stepped-server <exe>] [--out DIR]
```

`WireReplayRunner` replays the frozen Beta 1.7.3 single-client Protocol 14 transcript
(`tools/harness/wire/evidence/session.trace`) directly against the lockstep server without running a
Minecraft client:

1. `WireReplayCodec` parses the frozen `C2S` stream, restores N5-collapsed consecutive `0x0A Flying`
   runs across intervening ticks (`611` expanded C2S packets), verifies `raw_sha256` on all `605`
   non-entity-normalized C2S packets, and substitutes live `S2C` entity IDs (`E1`, `E2`) at replay
   time.
2. `WireReplayClient` drives the lockstep server over TCP through `WireRecorder` and `WireStepRelay`
   on the exact recorded server-tick schedule (`t=1..587` plus the post-disconnect `STEP`, `DROP 0`,
   and `QUIT` matching `WireTickClient.logoutSingle`).
3. `WireReplayWorldState` snapshots the stopped server save (`level.dat` minus wall-clock
   `LastPlayed`/`SizeOnDisk`, `players/WirePlayer.dat`, all `625` Overworld McRegion chunks, and all
   `616` Nether McRegion chunks via `NbtModel` and `RegionInspector`).
4. `replay-verify` runs **4/4** across 2 official JAR processes and 2 RetroMCP mapped twin processes
   (both running `StatList.init()` first and using `WireWriterModel`), asserting byte-identical
   normalized `session.trace` (`682328e33a53442d3d742e46c2fce60eb493dcf124714c29d35266cd242dc219`)
   and byte-identical `replay-world-state.txt`
   (`deaa4808e4d7e31f66b8b7c967f3ce7b6db4e26d20f06667eafebee9395c1873`) across all 4 processes and
   writing a full `VerifyReceipt` under `evidence/b1.7.3/vanilla/wire/receipts/`. `replay-freeze`
   additionally checks the saved world against a fresh live official client+server session and
   refuses `--fast`. Day-to-day `replay-verify --fast` checks one official process against the frozen
   hashes without writing a receipt.

### Playtest Report Replay & Frozen Regression Cases

```text
java -Xmx1g tools/harness/wire/WireOracle.java replay-report <report-dir> [--out DIR] [--promote <case-dir>]
java -Xmx1g tools/harness/wire/WireOracle.java replay-case <case-dir> [--stepped-server <exe>] [--out DIR]
```

`WireReportRunner` connects external playtest report bundles (`lazuli report`) to the lockstep
official Beta 1.7.3 server:

1. Boots the server from the report's `start/` directory (`server.properties`, `level-name`, world
   copy, `ops.txt`) instead of the fixed wire fixture, rewriting only `server-ip` and `server-port`.
2. Passes the report's six `wire-seeds` values as `-Dwire.seeds=...` (official) or
   `WORLDLINE_WIRE_SEEDS` (external `--stepped-server`).
3. Preserves pre-connection idle ticks (`STEP -1`), sequential or 2-client concurrent connections
   (`C1`/`C2`), console lines (`COMMAND`), stream EOF (`ENDED`), and connection drops (`DROP`) from
   `events.bin` or `events.tsv` (falling back to `firstC2sTick - 1` idle ticks when absent).
4. Replays lossless Protocol 14 C2S bytes from `wire/frames.tsv` (with live S2C entity-ID patching
   on `0x07`, `0x12`, `0x13` when live entity IDs differ), compares the official JAR's normalized
   `wire-trace 2` stream against the recorded report via `WireDiff`, and reports `MATCH` or
   `DIVERGED`.
5. With `--promote <case-dir>`, verifies two consecutive official replays agree on both trace and
   saved world state (`WireReplayWorldState`) and writes a self-contained regression case
   (`case.properties`, `start/`, `frames.tsv`, `events.tsv`, `official-session.trace`,
   `official-world-state.txt`, SHA-256 files, and `judgement.txt`). `replay-case` replays that
   frozen case against the official JAR or `--stepped-server <exe>` and fails on any trace, world,
   or proxy diff.

### Stepped Protocol 14 server

```text
java -Xmx1g tools/harness/wire/WireOracle.java verify --stepped-server /path/to/server
java -Xmx1g tools/harness/wire/WireOracle.java verify --multi --stepped-server /path/to/server
java -Xmx1g tools/harness/wire/WireOracle.java verify --session rare --stepped-server /path/to/server
java -Xmx1g tools/harness/wire/WireOracle.java verify --session rare-multi --stepped-server /path/to/server
```

The oracle starts the executable with `--step-port PORT`, the fixture world and the usual
`server.properties`. `WORLDLINE_WIRE_SEEDS` holds the session's six server seeds (world, rand,
dist, math, entity and container), the `wire.seeds` the official server of that session runs
with; the rare sessions use a different rand seed. `WORLDLINE_CANDIDATE_STARTUP_SECONDS` (60 to
3600, default 60) gives a slower candidate more time to print `Done (`, and the oracle's 600 s
limit for the whole run grows by the same amount; startup time is not part of the trace. The official client drives the same loopback control protocol as the
official stepped server. Every normalized byte, packet tick and client-state byte must match
the frozen evidence, and the proxy must finish without errors. The runner keeps the captured
trace, state and first differences under `.worldline/wire/stepped-single-record/` or
`.worldline/wire/stepped-multi-record/` in the game's wire output directory.

## Honest Open Problems & Scope Limits

1. **Free-running `--server` crossplay vs lockstep RTT in 1.2.5 Stage 12**: when testing an
   external free-running 1.2.5 server (`--server`), `OfficialClient125Session` uses 50 ms
   wall-clock pacing (`WireTickClient.realtime()`). If server RTT during the Stage 12 `0x6C
   EnchantItem` wait exceeds 1 client tick while horizontal motion is decaying toward zero, the
   client can emit 1–2 extra `C2S 0x0B PlayerPosition` packets compared to the lockstep baseline
   while all 623 S2C packets and all 19 `client-state.txt` checkpoints match. Waiting for full
   zero horizontal velocity before Stage 12 or draining read packets without physics ticks during
   pure reply waits would tighten external-server 1.2.5 C2S matching further.
2. **External `--client` in `--multi` mode**: `--client <cmd>` currently targets single-client
   sessions (`WireRunner`); external 2-client `--multi` orchestration is future work.
3. **Modded wire traffic (`0xE6` / `0xFA`)**: codec framing is self-tested (`0xFA` has zero emitters
   in either official vanilla 1.2.5 JAR), while frozen live wire baselines cover vanilla Beta 1.7.3
   and vanilla Minecraft 1.2.5 only.
4. **One writer race resolved the other way**: on 1.2.5 the real 2 ms client writer serializes the
   flint-and-steel `Packet15Place` before `damageItem` (the portal is built in between), so free-running
   sessions send `259:1:0` and get a corrective `SetSlot`. The model runs the writer after the click and
   sends `259:1:1`. How long a use action takes decides this race; no code fact does, so it is recorded,
   not normalized.
5. **Phase choices**: the lockstep server ticks only for the session (no idle ticks before the login),
   each round runs the client tick just before the server tick, and the clients start their quit's 2 s
   close timer at once. These are one schedule the real game can have; C8 shows the fields they move.

### Furnace save handoff (Beta 1.7.3)

Run `java -Xmx1g tools/harness/wire/WireOracle.java furnace-handoff` for the three-process
official control. Add `--server /absolute/path/to/lazuli-server` to run both arms from the
same partially cooked save. One official client places an iron ore and coal, the middle server
finishes smelting, and an official server reopens the result for the official client to collect.
Each server stops before the next one receives its own copy of the world. Every leg checks the
saved furnace slots, item counts, damage and cook state. While the furnace burns, the sum of the saved world tick and remaining fuel must match the
initial save on both arms. The client and the saved player inventory both verify the collected ingot. Local transcripts, client state and saved NBT summaries live in the reported
`.worldline/wire/furnace-handoff-*` directory.

Run `java -Xmx1g tools/harness/wire/WireOracle.java furnace-stepped --server /absolute/path/to/lazuli-server`
to compare persisted state at the same world ticks. The candidate has to accept
`--step-port PORT` and the existing loopback `WireTickClient` protocol. Both arms use the
same official client script. The server receives one STEP for each active client tick.
After disconnect the client requests the remaining server ticks up to a fixed end for
that phase. The budgets come from the Java control with the same script and fixture.
They are 112 ticks for loading, 170 for continued cooking and 75 for collection. A client that needs more ticks fails. The local `ticks` file reports both
the tick when the script finished and the requested stop tick.

Each leg checks saved `Time` against its input save and the number of requested ticks.
At the copied initial handoff and both subsequent saves the two arms compare `Time`,
`BurnTime`, `CookTime`, every furnace slot and the player's inventory by slot, item, count
and damage. The lifecycle check reassigns a slot and sends a handshake on its new connection.
The first STEP arrives across a fragmented control line and reports zero packets.
The second reports one packet and the client reads the offline handshake. QUIT saves both ticks.
The official server runs the same check first. Omit `--server` for the official control alone. A second startup closes
standard input, keeps the control connection usable, then closes the control channel
without issuing a tick. Both check the persisted time and that
the game socket closes. The protocol transcripts, checkpoints and reports stay local.
