# Wire-Transcript Oracle (`wire-trace 1`)

The Wire-Transcript Oracle is Worldline's network-level crossplay oracle for Minecraft Beta 1.7.3
(Protocol 14). It runs the untouched official Beta 1.7.3 client JAR completely headless against
the untouched official Beta 1.7.3 dedicated server JAR through a transparent TCP proxy
(`WireRecorder`), frames and decodes every Protocol 14 packet in both directions, normalizes
documented asynchronous network jitter into canonical `wire-trace 1` text, and freezes the
normalized transcript plus client-observed state checkpoints as verification evidence.

An external server (`--server <exe>`) or external client (`--client <cmd>`) can be dropped into
either side of the proxy and diffed against the frozen official baseline.

```text
java tools/harness/wire/WireOracle.java verify                           # cold-start 2-run official check
java tools/harness/wire/WireOracle.java freeze                           # regenerate frozen evidence (2 runs)
java tools/harness/wire/WireOracle.java record [--out DIR]               # single capture (raw + normalized)
java tools/harness/wire/WireOracle.java verify --server <exe>            # official client vs external server
java tools/harness/wire/WireOracle.java record --server <exe> [--out D]  # capture official client vs server
java tools/harness/wire/WireOracle.java verify --client "<cmd>"          # external client vs official server
java tools/harness/wire/WireOracle.java record --client "<cmd>" [--out D]# capture external client vs server
java tools/harness/wire/WireOracle.java selftest                         # Protocol 14 codec self-test only
```

All commands require JDK 21 (matching Worldline's pinned toolchain), verify the SHA-256 digests
of both untouched Mojang JARs declared in `artifacts/minecraft-b1.7.3-client.properties` and
`artifacts/minecraft-b1.7.3-server.properties`, unset `DISPLAY` and `WAYLAND_DISPLAY` on all
child processes, pass `-Djava.awt.headless=true` and `-Xmx1g` to every child JVM, and never
create an OS window.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/wire/WireOracle.java` | Single-file JEP 330 entry point; compiles components and spawns `WireRunner` |
| `tools/harness/wire/proxy/WireRecorder.java` | Transparent full-duplex TCP proxy (`127.0.0.1` ephemeral port) framing C2S & S2C |
| `tools/harness/wire/proxy/WireDecoder.java` | Protocol 14 dispatcher (all 57 vanilla IDs, `0xE6`, `0xFE`, unknown/direction checks) |
| `tools/harness/wire/proxy/WireDecoderEntities.java` | Entity, mob, DataWatcher, and inventory packet decoders |
| `tools/harness/wire/proxy/WireDecoderWorld.java` | Chunk (`0x33` zlib inflate + SHA-256), block, window, sound, and sign decoders |
| `tools/harness/wire/proxy/WirePacket.java` | Immutable decoded packet record with raw byte length and raw SHA-256 |
| `tools/harness/wire/proxy/WireCodecSelfTest.java` | Round-trip framing/decoding test covering all 57 vanilla IDs + `0xE6` + `0xFE` + faults |
| `tools/harness/wire/proxy/WireNormalizer.java` | Canonical `wire-trace 1` normalizer implementing rules `N1`–`N6` |
| `tools/harness/wire/proxy/WireDiff.java` | Structured `wire-diff 1` report separating semantic diffs, raw-hash diffs, and state diffs |
| `tools/harness/wire/proxy/WireEvidence.java` | Evidence reader/writer and official JAR SHA-256 checker |
| `tools/harness/wire/proxy/WireServerHandle.java` | Launches official seeded server or `--server <exe>` with fixture world & `server.properties` |
| `tools/harness/wire/proxy/WireRunner.java` | End-to-end orchestrator for `selftest`, `record`, `freeze`, `verify`, and crossplay |
| `tools/harness/wire/launcher/` | Isolated class loader + JDK-internal ASM bytecode rewriter (`WireLauncher`, `WireRewriter`) |
| `tools/harness/wire/server/` | Deterministic fixture generator (`OfficialWireFixture`), official server main, server `WireRandom` |
| `tools/harness/wire/client/` | Headless official client driver (`OfficialClientStubs`, `OfficialClientOps`, `OfficialClientSession`, `OfficialWireClientMain`, client `WireRandom`) |
| `tools/harness/wire/headless/` | Minimal pure-Java LWJGL/SoundSystem stubs compiled alongside `adapters/b1.7.3-client/headless-src/` |
| `tools/harness/wire/evidence/` | Frozen `session.trace`, `session.sha256`, `client-state.txt`, `client-state.sha256` |

Scratch outputs (compiled classes, generated fixture world, run directories, diff reports) are
written strictly under gitignored `.worldline/wire/`. No Mojang JARs, `.class` files, assets,
decompiled source, or raw chunk binaries are committed.

## Protocol 14 Framing & Decoder

`WireRecorder` sits between client and server as two forwarding threads (`C2S` and `S2C`). Each
thread wraps its upstream stream in a recording buffer, forwards bytes unchanged to the peer,
decodes one complete Protocol 14 packet frame at a time, and records:

- global capture sequence number (`globalSeq`) and directional sequence number (`dirSeq`),
- packet ID (`0x00`..`0xFF`) and canonical Beta 1.7.3 packet name,
- decoded semantic fields,
- exact raw byte length and raw-wire SHA-256 digest (over the packet ID byte plus payload bytes).

### Packet coverage

`WireDecoder` implements all **57 vanilla Beta 1.7.3 packet IDs** plus two framed extensions:

- **Vanilla Beta 1.7.3 (57 IDs)**:
  `0x00` KeepAlive, `0x01` Login, `0x02` Handshake, `0x03` Chat, `0x04` UpdateTime,
  `0x05` PlayerInventory, `0x06` SpawnPosition, `0x07` UseEntity, `0x08` UpdateHealth,
  `0x09` Respawn, `0x0A` Flying, `0x0B` PlayerPosition, `0x0C` PlayerLook,
  `0x0D` PlayerLookMove, `0x0E` BlockDig, `0x0F` Place, `0x10` BlockItemSwitch,
  `0x11` Sleep, `0x12` Animation, `0x13` EntityAction, `0x14` NamedEntitySpawn,
  `0x15` PickupSpawn, `0x16` Collect, `0x17` VehicleSpawn, `0x18` MobSpawn,
  `0x19` EntityPainting, `0x1B` StanceUpdate, `0x1C` EntityVelocity, `0x1D` DestroyEntity,
  `0x1E` Entity, `0x1F` RelEntityMove, `0x20` EntityLook, `0x21` RelEntityMoveLook,
  `0x22` EntityTeleport, `0x26` EntityStatus, `0x27` AttachEntity, `0x28` EntityMetadata,
  `0x32` PreChunk, `0x33` MapChunk, `0x34` MultiBlockChange, `0x35` BlockChange,
  `0x36` PlayNoteBlock, `0x3C` Explosion, `0x3D` DoorChange, `0x46` Bed, `0x47` Weather,
  `0x64` OpenWindow, `0x65` CloseWindow, `0x66` WindowClick, `0x67` SetSlot,
  `0x68` WindowItems, `0x69` UpdateProgressbar, `0x6A` Transaction, `0x82` UpdateSign,
  `0x83` MapData, `0xC8` Statistic, `0xFF` KickDisconnect.
- **Opaque framed extensions (2 IDs)**:
  - `0xE6` (`ModLoaderMP`): framed via `modId (int)`, `packetType (int)`, followed by three
    length-prefixed arrays (`int[]`, `float[]`, `String[]` using UTF-16BE), recorded as array
    lengths plus payload SHA-256 so ModLoaderMP traffic stays synchronized on the TCP stream.
  - `0xFE` (`ServerListPing`): framed as zero-byte C2S probe (`id=0xFE` only) and recorded
    without desynchronizing the stream.
- **Unknown & invalid packets**:
  - Any other packet ID is explicitly flagged (`unknown=true`, `name=UNKNOWN`, `unknown` header
    counter incremented, stream halted cleanly with a proxy error).
  - Packets received in a direction forbidden by Beta 1.7.3 (e.g., `C2S 0x33 MapChunk` or
    `S2C 0x07 UseEntity`) are also explicitly flagged (`BAD_DIR`) and counted as proxy errors.

### Beta 1.7.3 wire quirks enforced by the decoder

- **`0x64 OpenWindow` title encoding**: uses Modified UTF-8 (`DataInput.readUTF`), unlike all
  other Beta 1.7.3 string fields which use 2-byte character count + UTF-16BE (`Packet.readString`).
- **`0x0D PlayerLookMove` field order**: `C2S` encodes `(x, y, stance, z, yaw, pitch, onGround)`
  while `S2C` encodes `(x, stance, y, z, yaw, pitch, onGround)`.
- **`DataWatcher` type 5 (`ItemStack`)**: always reads 5 bytes (`short id, byte count, short dmg`)
  unconditionally, even if `id < 0`.
- **`0x33 MapChunk` decompression**: zlib payload is inflated in-memory and verified against the
  expected Beta 1.7.3 nibble layout `(sx * sy * sz * 5) / 2`; only `decomp_len` and
  `decomp_sha256` are written to `wire-trace 1` (never raw chunk bytes).
- **Vanilla server `0x00 KeepAlive`**: in vanilla Beta 1.7.3, `NetServerHandler.field_15_f` is
  never incremented, so the official dedicated server never emits `S2C 0x00 KeepAlive` (only
  periodic `S2C 0x04 UpdateTime`).

`WireCodecSelfTest` runs automatically on every `WireOracle` invocation and verifies framing and
decoding for all 57 vanilla packets, `0xE6`, `0xFE`, unknown-ID detection, and wrong-direction
detection.

## Deterministic Fixture & Scripted Session

### Dual-JVM randomness seeding

Both the official client JVM and the official server JVM boot through `WireLauncher`, which
rewrites every non-JDK `new java.util.Random()` call site via JDK-internal ASM (`WireRewriter`)
into `WireRandom.nextRandom(ownerClass)` and replaces `Math.random()` with
`WireRandom.nextDouble()`, mirroring Worldline's `SERVER_LOCKSTEP` architecture. Both JVMs use
the fixed world seed `17320110707` and never touch wall-clock entropy for world generation or
gameplay RNG.

### Fixture world (`OfficialWireFixture`)

Regenerated on demand under `.worldline/wire/fixture/` using the untouched official server JAR:

- **Single-chunk Overworld arena inside chunk `(0, 0)`**: flat stone deck at `y = 67..69` across
  `x = -2..18, z = -2..18` with player spawn at `(8.5, 70.0, 8.5)`. Keeping all gameplay, bed
  respawn, and portal entry inside chunk `(0, 0)` guarantees zero Overworld chunk-boundary
  crossings (`view-distance=3` -> exactly 49 full chunks on login, 49 on respawn, 49 in Nether).
- **Arena landmarks**:
  - Dirt block at `(10, 70, 8)` (dug and picked up);
  - Crafting table at `(8, 70, 6)`;
  - Bed at `(7, 70, 5)` (foot) and `(7, 70, 4)` (head), registered as respawn anchor;
  - 2-block-deep stone pit at `(8, 68..69, 11)` holding one `Pig` (`health=10`);
  - Unlit 4x5 Obsidian Nether portal frame at `x = 4, z = 7..10, y = 69..73`;
  - Walled 1-block-deep SE death alcove at `x = 11..12, z = 13..14` with 3-block stone walls
    along `x = 10`, `x = 13`, and `z = 15` so `/kill` item drops cannot scatter onto the respawn
    path (1-block drop triggers zero fall damage and zero `distanceFallen` statistic).
- **Stabilized view-distance chunks (`[-4..4] x [-4..4]` in Overworld & Nether)**: fluids
  (`8..11`), falling sand/gravel (`12, 13`), grass spread (`2 -> 3`), leaves/fire/flora/snow/ice
  (`6, 18, 31, 32, 37..40, 51, 78, 79, 81, 83`) are neutralized so background cave/surface random
  block ticks do not inject asynchronous block updates.
- **Mob-cap vaults in chunk `(4, 4)`**: sealed stone vaults holding 30 Pigs and 12 Squids outside
  `view-distance=3` and entity tracking range yet within the 128 m despawn radius, saturating
  vanilla passive animal (cap 15) and water mob (cap 5) limits with `spawn-animals=true` and
  `spawn-monsters=false` (vanilla `WorldServer.updateEntityWithOptionalForce` deletes all
  `EntityAnimal`s if `spawn-animals=false`).
- **Pre-built Nether landing**: lit matching Nether portal at `(0, 64..66, 0..1)` on a Netherrack
  platform at `y = 62..63`.
- **Player inventory (`WirePlayer`, opped in `ops.txt`)**:
  - Slot 0: Gold Shovel (`284:1:0`) — efficiency `12.0F` gives `blockStrength = 0.80F` on Dirt
    (`0.5F`), which is `< 1.0F` on the client (takes 2 ticks, sending both `BlockDig(0)` and
    `BlockDig(2)`) and `>= 0.70F` on the server even when `status=0` and `status=2` land in the
    same server tick (eliminating vanilla `ItemInWorldManager` deferred-break block reverts).
  - Slot 1: Cobblestone x8 (`4:8:0`), Slot 2: Oak Log x4 (`17:4:0`), Slot 3: Stone Sword
    (`272:1:0`), Slot 4: Flint & Steel (`259:1:0`).

### 14-stage scripted session (`OfficialClientSession`)

Driven through the untouched official client's real `Minecraft.runTick()`, `NetClientHandler`,
`PlayerControllerMP`, `EntityClientPlayerMP`, and injected LWJGL `Keyboard`/`Mouse` queues:

| Stage | Checkpoint key | Actions exercised | Key packets |
| --- | --- | --- | --- |
| 1 | `stage.01_login_spawn` | Handshake, Login, initial pose, 49 Overworld chunks, inventory sync, tracked Pig | `0x02`, `0x01`, `0x06`, `0x04`, `0x32`, `0x33`, `0x68`, `0x08`, `0x0D`, `0x18` |
| 2 | `stage.02_walk` | Walk east (`yaw=-90`, 5 hold + 12 settle ticks) to `(9.579, 70.0, 8.5)` | `0x0D`, `0x0B` |
| 3 | `stage.03_dig` | Aim `(pitch=62)` and hold real `Mouse` button 0 to mine Dirt at `(10, 70, 8)` | `0x0D`, `0x12`, `0x0E (0, 2)`, `0x35`, `0x15`, `0x1C`, `0x67`, `0xC8` |
| 4 | `stage.04_pickup` | Walk east 3 ticks over dropped Dirt and collect it into slot 5 | `0x0D`, `0x0B`, `0x16`, `0x67`, `0x1D` |
| 5 | `stage.05_place` | Switch hotbar slot 1, swing, place Cobblestone on `(12, 69, 8)` face 1 -> `(12, 70, 8)` | `0x10`, `0x12`, `0x0F`, `0x35`, `0x67`, `0xC8` |
| 6 | `stage.06_inv_craft_2x2` | 2x2 inventory clicks: 1 Oak Log -> 4 Oak Planks in slot 6 | `0x66`, `0x6A`, `0x67` |
| 7 | `stage.07_workbench_craft` | Walk west, open workbench `(8, 70, 6)`, 3x3 craft 2 Planks -> 4 Sticks in slot 7, close | `0x0F`, `0x64`, `0x68`, `0x66`, `0x6A`, `0x67`, `0x65` |
| 8 | `stage.08_chat` | Send `"hello worldline wire"` and await `<WirePlayer> hello worldline wire` echo | `0x03` |
| 9 | `stage.09_mob_hit` | Walk south to Pig pit, equip Stone Sword (slot 3), attack tracked Pig | `0x10`, `0x12`, `0x07`, `0x1C`, `0x67`, `0xC8` |
| 10 | `stage.10_portal_lit` | Walk to portal, equip Flint & Steel (slot 4), ignite `(4, 69, 8)` -> portal `(4, 70, 8)` | `0x10`, `0x12`, `0x0F`, `0x35`, `0x34`, partial `0x33`, `0x67`, `0xC8` |
| 11 | `stage.11_death` | Walk into SE death alcove, send `/kill`, await `health=-980` and 8 death drops | `0x03`, `0xC8`, `0x26`, `0x15` x8, `0x1C`, `0x08` |
| 12 | `stage.12_respawn` | Send `0x09 Respawn`, respawn at bed `(6.5, 70.0, 3.5)`, await 49 Overworld chunks | `0x09`, `0x0D`, `0x08`, `0x32`, `0x33`, `0x18`, `0x15` x8 |
| 13 | `stage.13_nether` | Walk south to `z=8.2` then west into portal `x=4.8`, transition to dim `-1`, await 49 Nether chunks | `0x09 (dim=-1)`, `0x0D`, `0x08`, `0x32`, `0x33`, `0x1D` |
| 14 | `stage.14_logout` | Verify headless (`!Display.isCreated()`), disconnect cleanly via `0xFF KickDisconnect` | `0xFF` |

## `wire-trace 1` Format

`wire-trace 1` is a plain UTF-8 LF-delimited text format designed to be diff-friendly and small
enough to check into version control without any raw chunk payloads.

### Grammar

```text
wire-trace 1
protocol 14
version b1.7.3
seed 17320110707
packets <total> c2s=<c2s_count> s2c=<s2c_count>
entities <unique_entity_count>
chunks <chunk_packet_count>
unknown <unknown_packet_count>
heartbeats keepalive_c2s=<observed|none> keepalive_s2c=<observed|none> time_updates=<monotonic|none>
<DIR> <seq> 0x<HH> <PacketName> <decoded_fields...> raw_sha256=<64-hex | normalized(<reason>)>
...
end <total_lines>
```

- `<DIR>` is `C2S` (all C2S packets first, `seq = 1..c2s_count`) followed by `S2C`
  (`seq = 1..s2c_count`).
- `0x<HH>` is the uppercase 2-digit hex packet ID.
- `raw_sha256` is the exact SHA-256 digest of the raw on-wire packet bytes whenever the packet
  contains no normalized fields; otherwise it is `normalized(entity-id)`, `normalized(time)`,
  `normalized(pickup-scatter)`, `normalized(entity-vel)`, or `normalized(mob-yaw)`.
- For `0x33 MapChunk`, `<decoded_fields>` carries `pos=(x,y,z) size=(sx,sy,sz) decomp_len=<N>
  decomp_sha256=<64-hex>` plus `raw_sha256=<64-hex>` (compressed wire bytes). No raw chunk bytes
  are written to the trace.
- `end <total_lines>` equals `9 header lines + total packets + 1 footer line`.

## Normalization Rules (`N1`–`N6`)

Every normalization rule in `WireNormalizer` corresponds directly to a real asynchronous TCP or
vanilla Beta 1.7.3 concurrency boundary that cannot be eliminated without modifying the official
JARs:

| Rule | Transformation | Why it is required |
| --- | --- | --- |
| **N1** | **Directional stream separation**: emit all `C2S` packets in exact FIFO order followed by all `S2C` packets in exact FIFO order. | TCP is full-duplex; `WireRecorder`'s `C2S` and `S2C` forwarding threads race across independent sockets, so global cross-direction interleaving varies with OS thread scheduling even when both endpoints emit identical streams. |
| **N2** | **Entity ID remapping**: replace integer entity IDs with `@E(n)` -> `E1, E2, ...` assigned by first appearance in `S2C`, applied consistently across both `S2C` and `C2S`; set `raw_sha256=normalized(entity-id)`. | Server entity IDs come from a process-global static counter (`Entity.nextEntityID`) incremented by mob-cap vault entities, prior fixture entities, and internal tick order, so numeric IDs shift across server boots or external implementations. |
| **N3** | **Heartbeats & time**: strip `0x00 KeepAlive` (recording `observed`/`none` in the header), verify `S2C 0x04 UpdateTime` is non-negative and monotonically non-decreasing within each dimension phase, and collapse periodic ticks into one `phase=<p> time=NORM` marker per phase. | `UpdateTime` is emitted every 20 server ticks based on wall-clock session duration; wall-clock tick count during chunk download or portal wait varies slightly with CPU load. |
| **N4** | **`NetworkManager` dual-queue decoupling**: within each dimension phase (bounded by `S2C 0x09 Respawn`), buffer `isChunkDataPacket == true` packets (`0x33 MapChunk` sorted by `(x,y,z)`, plus `0x34 MultiBlockChange`, `0x35 BlockChange`, `0x82 UpdateSign`, `0x83 MapData` in exact FIFO order) and flush them at the phase boundary after normal `dataPackets`. | Vanilla `NetworkManager` maintains two separate send queues (`dataPackets` vs `chunkDataPackets`) drained by `NetworkWriterThread` via `chunkDataSendCounter`, so `0x35 BlockChange` and `0x33 MapChunk` interleave non-deterministically against `0x64 OpenWindow`, `0x68 WindowItems`, `0x6A Transaction`, and `0xC8 Statistic`. Sorting `0x33` within each phase also decouples spiral chunk pacing from flying-packet arrival timing. |
| **N5** | **Idle `0x0A Flying` coalescing**: collapse consecutive identical `C2S 0x0A Flying(onGround=...)` packets into a single entry. | While waiting on initial login/chunks or respawn chunks, the number of idle 50 ms `0x0A` heartbeats sent before the 49th chunk arrives varies with loopback scheduling. Active movement (`0x0B`, `0x0C`, `0x0D`) is never coalesced. |
| **N6** | **Autonomous entity motion & drop scatter**: filter server-tick autonomous entity motion/look updates (`0x1E`–`0x22`), normalize `0x15 PickupSpawn` sub-block `pos`/`vel`, normalize `0x18 MobSpawn` initial `rot`, and normalize/deduplicate `0x1C EntityVelocity` per entity per phase. | `EntityTracker` emits `0x1E`–`0x22` on server ticks whose phase relative to client actions depends on wall-clock alignment; Pig idle AI wander and `EntityItem` drop scatter (`Math.random()` / `World.rand` consumed between server ticks) vary in angle and sub-block velocity even with seeded RNG. |

## Determinism Hazards Encountered & Resolved

These hazards were observed empirically during repeated official runs and resolved cleanly
without weakening wire assertions:

1. **Beta 1.7.3 asymptotic horizontal velocity drift (`C2S 0x0B`)**: Beta 1.7.3 has no `0.005`
   minimum velocity cutoff; once the player walks, `motionX/Z *= 0.546` decays forever and
   `EntityClientPlayerMP` emits `0x0B PlayerPosition` on every `mc.runTick()` (`var2 != 0.0D`).
   Any `await(...)` that ticked `mc.runTick()` while waiting for a TCP reply injected 0 vs 1
   extra `0x0B` packets and shifted `posX` by `~2e-6` for the rest of the session. **Fix**:
   `OfficialClientOps.awaitNet()` pumps only `NetClientHandler.processReadPackets()` for pure
   server-reply waits without advancing client physics ticks.
2. **Server dig-revert boundary (`ItemInWorldManager`)**: Diamond Shovel on Dirt has
   `blockStrength = 0.533F < 0.70F`, so if `BlockDig(0)` and `BlockDig(2)` landed in the same
   server tick, the server deferred breaking and sent a spurious `0x35 BlockChange(3:0)` revert
   that collided with the next walk. **Fix**: equip Gold Shovel (`284`, `blockStrength = 0.80F >=
   0.70F` at 0-tick delta) and wait for `0x15 PickupSpawn` via `awaitNet` before walking.
3. **`NetworkManager` dual-queue interleaving**: `Packet53BlockChange.isChunkDataPacket = true`
   caused `0x35` to swap order against `0x64`/`0x68`/`0x6A`/`0xC8` across runs. **Fix**: rule N4
   decouples the two real `NetworkManager` queues while preserving FIFO order inside each.
4. **Death-drop scatter onto respawn path**: `/kill` flings dropped items up to ~5 blocks with
   random radial velocity, occasionally landing near `(6.5, 70, 8.2)` and triggering a spurious
   post-respawn `0x16 Collect` + `0x67 SetSlot` + `0x1D DestroyEntity`. **Fix**: walled 1-block
   SE death alcove in `OfficialWireFixture`.
5. **Post-`0x65 CloseWindow` server flush race**: closing the workbench locally satisfied the
   client inventory predicate immediately before the server processed `0x65` and sent `0x67`
   updates, racing Stage 8 `0x03 Chat`. **Fix**: fixed `ops.tick(2)` settle after `closeScreen()`.
6. **Client gravity before chunk `(0, 0)` arrives**: ticking `mc.runTick()` before chunk `(0, 0)`
   decoded caused 0–2 ticks of client fall. **Fix**: `OfficialClientOps.tick()` pumps `net.a()`
   only while the bedrock block under the player's feet is still `0`.
7. **Background random block ticks & passive mob spawns**: lava/gravel/leaves/flora ticks inside
   `[-4..4]` and wild mob spawns flooded `0x35` and `0x18`. **Fix**: `stabilizeChunks(-4, 4)`
   plus sealed chunk `(4, 4)` mob-cap vaults.

## Two-Way Crossplay Modes

### Mode A: `--server <exe>` (Official Client vs External Server)

Implemented and tested end-to-end. `WireServerHandle.startExternal` prepares a clean per-run
working directory containing:

- a fresh copy of `.worldline/wire/fixture/world/`,
- `server.properties` pinned to `server-ip=127.0.0.1`, `server-port=<ephemeral>`,
  `level-name=world`, `level-seed=17320110707`, `online-mode=false`, `view-distance=3`,
  `allow-nether=true`, `spawn-monsters=false`, `spawn-animals=true`, `pvp=true`,
- `ops.txt` containing `WirePlayer`.

`WireServerHandle` spawns `<exe>` with that directory as its working directory (resolving
relative executable paths against the repo root), waits up to 60 s for the vanilla readiness
marker `Done (` on stdout/stderr, runs `OfficialWireClientMain` through `WireRecorder`, sends
`stop\n` to stdin for clean shutdown, writes the capture under `.worldline/wire/crossplay-record/`,
and emits a structured `wire-diff 1` report to stdout and `.worldline/wire/diff-report.txt`.

`wire-diff 1` classifies mismatches into:

- `SEMANTIC_DIFF`: packet ID, stream length, or decoded semantic fields (including `0x33`
  `decomp_sha256`) differ.
- `RAW_HASH_ONLY`: decoded semantic fields match, but raw compressed wire bytes differ (for
  example, different zlib encoder implementations producing identical decompressed chunk data).
- `STATE_DIFF`: client-observed checkpoint divergence in `client-state.txt`.
- `proxy_errors`: unknown packet IDs, forbidden directions, stream framing failures, or non-zero
  client exit status.

#### Observed `--server` test results

1. **Official server via `--server` wrapper** (`.worldline/wire/official-server-wrapper.sh`):
   - **Result**: `status PASS`, `trace_exact_match true`, `state_exact_match true`,
     `expected_trace_lines 905`, `actual_trace_lines 905`, `semantic_diffs 0`,
     `raw_hash_only_diffs 0`, `state_diffs 0`, `proxy_errors 0` (exit code `0`).
2. **External Lazuli server** (`/home/lucastinoco/Projects/lazuli/target/release/lazuli-server`):
   - **Result**: `status FAIL` (exit code `1`), cleanly started (`Done (`), accepted the
     untouched official client through `WireRecorder` (`unknown=0`, `145` normalized packets
     captured: `16` C2S, `129` S2C), loaded all 49 Overworld chunks (with identical `decomp_sha256`
     on chunks such as `(0,0,0)` and `(-16,0,0)` while `raw_sha256` differed due to Rust zlib
     output), synced hotbar inventory, and then diverged cleanly with actionable findings:
     - **Float-vs-double stance bug in `S2C 0x0D PlayerLookMove`**: Lazuli sent `stance=71.62`
       (`70.0 + 1.62_f64`) instead of vanilla's `71.62000000476837` (`70.0 + (double) 1.62F`) and
       `onGround=true` instead of `false`. Because `71.62 - (double) 1.62F = 69.99999999523163 <
       70.0`, the official client placed feet 4.77 nm inside block `y=69` and fell to `y=69.0`
       (`stage.01_login_spawn pos=(8.500,69.232,8.500)`, `stage.02_walk pos=(8.700,69.000,8.500)`),
       causing Stage 3 dig to aim at `(9, 69, 8)` and time out waiting for `dirt-broken`.
     - **Extra `S2C 0x00 KeepAlive`**: `heartbeats keepalive_s2c=observed` vs vanilla `none`.
     - **Wild mob spawning / fixture entities**: `entities=25` (24 wild passive mobs at `y=64`,
       not honoring the saved chunk `(4, 4)` mob-cap vault).
     - **`0x32 PreChunk` ordering**: lexicographical `(-3,-3)..(3,3)` vs vanilla spiral order.

### Mode B: `--client <cmd>` (External Client vs Official Server)

Implemented in `WireOracle` / `WireRunner` and verified end-to-end against an official-client
wrapper (`status PASS`, `0` semantic/raw/state diffs). To drop in an external client (such as a
future Lazuli headless client):

- **Command expansion**: tokens in `<cmd>` substitute `{host}`, `{port}`, and `{state}`; a
  relative executable in token 0 is resolved against the repo root.
- **Environment variables** injected into the external client process (`DISPLAY` and
  `WAYLAND_DISPLAY` are stripped):
  - `WORLDLINE_WIRE_HOST=127.0.0.1`
  - `WORLDLINE_WIRE_PORT=<proxy_listen_port>`
  - `WORLDLINE_WIRE_USERNAME=WirePlayer`
  - `WORLDLINE_WIRE_STATE_OUT=<path_to_client_state_txt>`
- **Session contract**: connect to `host:port` as `WirePlayer` using Protocol 14, execute the
  14-stage scripted session above, write the 14 `stage.XX_*` lines to `WORLDLINE_WIRE_STATE_OUT`,
  disconnect cleanly via `0xFF KickDisconnect`, and exit `0` within 120 s.
- **Verification**: `verify --client "<cmd>"` runs the external client against the official
  seeded server through `WireRecorder` and emits the same `wire-diff 1` report comparing both the
  normalized transcript and `client-state.txt` against `tools/harness/wire/evidence/`.

## Frozen Evidence & Observed Packet Inventory

Frozen under `tools/harness/wire/evidence/` (no raw chunk payloads; total text size ~141 KB):

- `tools/harness/wire/evidence/session.trace` (905 lines, 895 normalized packets: 364 C2S + 531
  S2C, 11 entities, 150 chunks = 49 login + 3 portal-lighting partial chunks + 49 respawn + 49
  Nether, 0 unknown)
- `tools/harness/wire/evidence/session.sha256`:
  `43e4640d3ed8b4fa5d446a775655f98c7abad3245c17285b6ea2b6252ddfb58a`
- `tools/harness/wire/evidence/client-state.txt` (14 stage checkpoints)
- `tools/harness/wire/evidence/client-state.sha256`:
  `3196b5914227f5ca8d318e1166cc26e76188bcf64a41dde226cfd1f8dce01589`

### Packet IDs observed in the frozen official session

36 distinct packet IDs are captured on the wire (`1,339` raw packets -> `895` normalized packets,
`0` unknown; all 57 vanilla IDs + `0xE6` + `0xFE` are additionally exercised by
`WireCodecSelfTest`):

- **C2S (15 IDs)**: `0x01` Login (1), `0x02` Handshake (1), `0x03` Chat (2), `0x07` UseEntity (1),
  `0x09` Respawn (1), `0x0A` Flying (186 raw -> 5 normalized), `0x0B` PlayerPosition (312),
  `0x0D` PlayerLookMove (14), `0x0E` BlockDig (2), `0x0F` Place (3), `0x10` BlockItemSwitch (5),
  `0x12` Animation (4), `0x65` CloseWindow (1), `0x66` WindowClick (11), `0xFF` KickDisconnect (1).
- **S2C (26 raw IDs, 23 retained after N6)**: `0x01` Login (1), `0x02` Handshake (1), `0x03` Chat
  (1), `0x04` UpdateTime (32 raw -> 3 normalized), `0x06` SpawnPosition (1), `0x08` UpdateHealth
  (4), `0x09` Respawn (2), `0x0D` PlayerLookMove (3), `0x15` PickupSpawn (17), `0x16` Collect (1),
  `0x18` MobSpawn (2), `0x1C` EntityVelocity (18), `0x1D` DestroyEntity (10), `0x1F` RelEntityMove
  (197 raw -> filtered by N6), `0x21` RelEntityMoveLook (36 raw -> filtered by N6), `0x22`
  EntityTeleport (1 raw -> filtered by N6), `0x26` EntityStatus (1), `0x32` PreChunk (245),
  `0x33` MapChunk (150), `0x34` MultiBlockChange (2), `0x35` BlockChange (9), `0x64` OpenWindow
  (1), `0x67` SetSlot (28), `0x68` WindowItems (4), `0x6A` Transaction (11), `0xC8` Statistic (16).

## Honest Open Problems & Scope Limits

1. **21 vanilla packet IDs are codec-tested but not yet exercised in the live session**:
   `0x00` (server keepalive never sent by vanilla b1.7.3), `0x05`, `0x0C` (pure look without
   position change), `0x11` Sleep, `0x13` EntityAction (sneak/leave-bed), `0x14` NamedEntitySpawn
   (needs a second player), `0x17` VehicleSpawn (boats/minecarts/arrows/TNT), `0x19` Painting,
   `0x1B` StanceUpdate, `0x1E`, `0x20`, `0x27` AttachEntity, `0x28` EntityMetadata, `0x36`
   PlayNoteBlock, `0x3C` Explosion, `0x3D` DoorChange (sound/particle effect), `0x46` Bed/Rain,
   `0x47` Weather/Lightning, `0x69` UpdateProgressbar (furnace), `0x82` UpdateSign, `0x83`
   MapData. Extending the fixture with a furnace, sign, bed-sleep, and second client is future
   work.
2. **External reimplementation strictness**: `wire-diff 1` currently compares normalized traces
   line-by-line, so benign implementation differences such as `0x32 PreChunk` load order
   (lexicographical vs spiral), extra `S2C 0x00 KeepAlive`, or different zlib `raw_sha256` bytes
   for identical `0x33 decomp_sha256` chunks are reported immediately. This is intentional for
   strict vanilla parity, while `WireDiff` already separates `RAW_HASH_ONLY` from `SEMANTIC_DIFF`
   so zlib-only differences can be inspected distinctly.
3. **Host scheduling sensitivity on overloaded machines**: `OfficialClientSession` still uses
   wall-clock 50 ms sleeps (`TICK_MS = 50`) between client ticks while talking over real TCP to a
   real 20 TPS dedicated server; although `awaitNet`, Gold Shovel (`0.80F`), and `N1`–`N6`
   eliminated all observed flakes across repeated runs, severe multi-second GC/CPU stalls could
   still shift a server tick boundary relative to `C2S` actions (e.g., `ops.tick(2)` after
   workbench close).
4. **ModLoaderMP (`0xE6`) runtime traffic**: `WireDecoder` frames and self-tests `0xE6`, but no
   modded Beta 1.7.3 session is frozen yet; this oracle establishes the vanilla Beta 1.7.3
   Protocol 14 baseline first.
