# Wire-Transcript Oracle (`wire-trace 1`)

The Wire-Transcript Oracle is Worldline's network-level crossplay oracle for **Minecraft Beta 1.7.3**
(Protocol 14) and **Minecraft 1.2.5** (Protocol 29), supporting both single-client and 2-client
multi-client sessions. It runs the untouched official client and dedicated server JARs completely
headless through a transparent TCP proxy (`WireRecorder`), frames and decodes every packet in both
directions, drives official runs in deterministic per-tick lockstep (`WireTickServer` /
`WireTickClient`), normalizes documented network concurrency boundaries into canonical
`wire-trace 1` text, and binds frozen transcripts and client-state checkpoints under dedicated
evidence PINs (`evidence/b1.7.3/vanilla/wire/PIN` and `evidence/1.2.5/vanilla/wire/PIN`).

An external server (`--server <exe>`) or external client (`--client <cmd>`) can be dropped into
either side of the proxy and diffed against the frozen official baseline.

```text
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--multi]
java -Xmx1g tools/harness/wire/WireOracle.java freeze [--game b1.7.3|1.2.5] [--multi]
java -Xmx1g tools/harness/wire/WireOracle.java record [--game b1.7.3|1.2.5] [--multi] [--out DIR]
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] [--multi] --server <exe>
java -Xmx1g tools/harness/wire/WireOracle.java verify [--game b1.7.3|1.2.5] --client "<cmd>"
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
| `tools/harness/wire/sync/` | Per-tick lockstep barrier (`WireNetCounter`, `WireTickServer`, `WireTickClient`) |
| `tools/harness/wire/launcher/` | Isolated class loader + ASM rewriter (`WireLauncher`, `WireRewriter`) and single-JVM dual-client host (`WireMultiHost`) |
| `tools/harness/wire/proxy/WireRecorder.java` | Transparent full-duplex TCP proxy (`127.0.0.1` ephemeral port) framing single or 2-client `C1`/`C2` streams |
| `tools/harness/wire/proxy/WireDecoder*.java` | Protocol 14 (57 vanilla + `0xE6`, `0xFE`) and Protocol 29 (68 vanilla + `0xFA`, `0xFE`, GZIP stack NBT, Anvil `0x33`) decoders |
| `tools/harness/wire/proxy/WireCodec*SelfTest.java` | Round-trip codec tests covering all Protocol 14 and Protocol 29 packets, NBT, unknown IDs, and bad directions |
| `tools/harness/wire/proxy/WireNormalizer.java` | Single-client canonical `wire-trace 1` normalizer (`N1`–`N9`) |
| `tools/harness/wire/proxy/WireMultiNormalizer.java` | 2-client multi-client normalizer with shared entity ID mapping and exact cumulative peer movement coalescing |
| `tools/harness/wire/proxy/WireDiff.java` | Structured `wire-diff 1` report separating semantic diffs, raw-hash diffs, and state diffs |
| `tools/harness/wire/proxy/WireEvidence.java` | Evidence reader/writer and official JAR SHA-256 checker |
| `tools/harness/wire/proxy/WireServerHandle.java` | Launches official lockstep/free-running server or `--server <exe>` with fixture world and `server.properties` |
| `tools/harness/wire/proxy/WireRunner.java` | Orchestrator for `selftest`, `record`, `freeze`, `verify`, and single-client crossplay |
| `tools/harness/wire/proxy/WireMultiRunner.java` | Orchestrator for 2-client multi-client sessions (`WireServerHandle` + `WireMultiHost`) |
| `tools/harness/wire/server/` | Beta 1.7.3 fixture generator (`OfficialWireFixture`), official server main, server `WireRandom` |
| `tools/harness/wire/client/` | Headless Beta 1.7.3 single-client 14-stage and multi-client 5-stage peer drivers |
| `tools/harness/wire/server125/` | Minecraft 1.2.5 Anvil fixture generator (`OfficialWire125Fixture`), server main + 1.2.5 hooks, server `WireRandom` |
| `tools/harness/wire/client125/` | Headless Minecraft 1.2.5 single-client 19-stage and multi-client 5-stage peer drivers |
| `tools/harness/wire/headless/` | Minimal pure-Java LWJGL/SoundSystem stubs compiled alongside `adapters/b173-client/headless-src/` |
| `tools/harness/wire/evidence/` | Frozen baselines: root (`b1.7.3` single), `b1.7.3-multi/`, `1.2.5/`, and `1.2.5-multi/` |
| `evidence/b1.7.3/vanilla/wire/PIN` | Dedicated schema-2 PIN sealing both Beta 1.7.3 wire baselines (independent of `vanilla/protocol/PIN`) |
| `evidence/1.2.5/vanilla/wire/PIN` | Dedicated schema-2 PIN sealing both Minecraft 1.2.5 wire baselines |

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

## Deterministic Per-Tick Lockstep Scheduling

Early wall-clock 20 Hz wire runs suffered from host-load timing drift: under cold integration load,
multi-client runs crossed the 400-tick `EntityTrackerEntry` forced-resync threshold (injecting
`0x22 EntityTeleport` at nondeterministic points relative to `0x08 UpdateHealth` and `0xC8
Statistic`), peaceful/food health regen fired inconsistently, and 1.2.5 `ChunkCoordIntPair`
`HashMap` collisions shifted server RNG and entity IDs across JVMs.

Official wire oracle runs now execute strictly lock-step without modifying either Mojang JAR:

1. **`WireNetCounter` (reflection queue counters)**: attaches counting `List` wrappers onto Mojang
   `NetworkManager` (`jl`/`qq`/`pf`/`lg`) fields `m` (`readPackets`), `n` (`dataPackets`), and
   `o` (`chunkDataPackets`) before the first wire byte is sent. On Beta 1.7.3 clients,
   `counter.withSendLock(...)` also acquires `NetworkManager`'s own reentrant `sendQueueLock`
   around `PlayerControllerMP.sendPlaceBlock` (`mc.c.a`) so `Packet15Place` cannot race
   `NetworkWriterThread` on a live mutated `ItemStack`.
2. **`WireTickServer` / `WireTickClient` (explicit per-tick TCP barrier)**: when launched with
   `--step-port <port>`, the untouched official server runs official initialization (`gg.a()` +
   `server.c()` for b1.7.3; `ky.a()` + `server.s()` for 1.2.5) and serves loopback RPCs
   (`ACCEPT`, `STEP`, `DROP`, `QUIT`). On each `STEP`, the server waits until every connected
   client's `readPackets` queue has received the exact count of C2S packets sent that tick, calls
   `server.doTick()` (`h()` / `w()`) exactly once, drains every client's `dataPackets` and
   `chunkDataPackets` send queues to TCP, and replies with exact S2C packet totals. Clients then
   wait until their local `readPackets` counter reaches that exact total before processing packets
   and entering the next tick. External `--server` crossplay falls back cleanly to
   `WireTickClient.realtime()` (50 ms pacing).
3. **`WireMultiHost` (single-JVM dual-client lockstep)**: in `--multi` mode, both `WirePlayer1`
   (`C1`) and `WirePlayer2` (`C2`) run inside one JVM under two isolated `WireLauncher` class
   loaders (keeping total concurrent game JVMs at 2: 1 server + 1 dual-client host). Every tick
   executes in fixed deterministic order: `C1` acts -> `C2` acts -> `server.step(c1Sent, c2Sent)`
   -> `C1` drains exact S2C -> `C2` drains exact S2C. File barriers and arbitrary sleeps are gone,
   and total tick count is fixed well below the 400-tick forced-teleport threshold.
4. **Dual-JVM RNG & Minecraft 1.2.5 JVM-determinism hooks (`WireLauncher` / `WireRewriter`)**:
   - Every non-JDK `new java.util.Random()` site is rewritten to `WireRandom.create(owner, type,
     ordinal)` and `Math.random()` is seeded with fixed constants (`seed 17320110707`).
   - Under `-Dwire.compat=1.2.5-server` / `1.2.5-client` (never active on Beta 1.7.3):
     - Adds synthetic `Comparable` over `(a, b)` to `ChunkCoordIntPair` (`abl` server / `sj`
       client), eliminating Java 8+ `HashMap` `System.identityHashCode` treeification on 1.2.5's
       `x ^ z` hash collisions (`World.activeChunkSet`, `EntityPlayerMP.listeningChunks`,
       `AnvilChunkLoader`).
     - No-ops `PlayerUsageSnooper.a()V` (`abn` server / `vt` client) so login does not spawn an
       outbound HTTP telemetry thread to `snoop.minecraft.net`.
     - Drains `ThreadedFileIOBase.threadedIOInstance.waitForFinish()` (`dk.a.a()`) after init and
       after every server tick. `World.scheduledTickSet` (`ge.I`) keeps its `HashSet`: its
       iteration order decides the `TileTicks` order of a chunk save, so a `LinkedHashSet` would
       change game behaviour, and the frozen hashes do not depend on it.
     - Each hook is declared, with its reason, as a `hazard.N` line of
       `evidence/1.2.5/vanilla/wire/PIN`, matching the `LockstepAgent` policy lines of the 1.2.5
       server lockstep (`noop abn#a()V`, `comparable abl a b`).
     - Seeds all 12 vanilla 1.2.5 server `Random` roles (`ge`, `tv`, `f`, `uf`, `zz`, `gd`, `id`,
       `bm`, `sb`, `ke`, `vo`, `mm`).

## Scripted Sessions & Fixtures

### Beta 1.7.3 single-client (14 stages, `OfficialClientSession`)

Unchanged from the initial Beta 1.7.3 single-client contract, preserving byte-identical frozen
hashes (`trace 43e4640d...`, `state 3196b591...`): login + 49 chunks, walk east, mine Dirt with
Gold Shovel (`blockStrength = 0.80F`), pickup Dirt, place Cobblestone, 2x2 inventory craft,
3x3 workbench craft, chat echo, Pig combat hit, ignite Obsidian portal, `/kill` inside walled SE
death alcove, bed respawn + 49 chunks, Nether portal transit + 49 chunks, clean `0xFF` logout.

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

## Normalization & Exact Intra-Tick Canonicalization

Under deterministic per-tick lockstep (`WireTickServer` + `WireMultiHost` + 1.2.5 determinism
hooks), raw-stream comparison across repeated cold runs shows **0 non-chunk packet-order or field
differences** in every stream (`C2S` and `S2C` for 1.2.5 single, and all four `C1`/`C2` streams
for both b1.7.3 `--multi` and 1.2.5 `--multi`).

### Intra-tick server-nondeterministic packet types (canonicalized)

ONLY two server-side concurrency sources remain genuinely nondeterministic inside a single tick
without modifying the Mojang server JAR:

| Packet IDs | Rule | Exact root cause in untouched Mojang server |
| --- | --- | --- |
| `0x33` MapChunk, `0x34` MultiBlockChange, `0x35` BlockChange, `0x82` UpdateSign, `0x83` MapData, and P29 `0x84` UpdateTileEntity | **N4** | Vanilla `NetworkManager` (`jl`/`qq`) routes packets with `isChunkDataPacket == true` into a separate queue (`o`, `chunkDataPackets`) from normal packets (`n`, `dataPackets`). `NetworkWriterThread` drains both queues concurrently with `MinecraftServer.doTick()`, popping `dataPackets` first whenever non-empty and gating `chunkDataPackets` via `chunkDataSendCounter`. Depending on OS thread wakeups inside the tick, `0x33`/`0x35` interleave nondeterministically against `0x1F`, `0x23`, `0x64`, `0x67`, `0x68`, and `0xC8`. Rule N4 decouples the two real queues per dimension phase (`0x09` boundary), sorts `0x33` by chunk coordinates, and preserves exact FIFO order within `0x34`/`0x35`/`0x82`/`0x83`/`0x84`. |
| `0x00` KeepAlive (1.2.5 S2C; both C2S) | **N3** | In 1.2.5 `NetServerHandler` (`mm.a()`), `0x00 KeepAlive` is emitted when `System.nanoTime()` crosses a 2-second wall-clock interval, so its exact intra-tick position relative to `0x33`/data packets varies with host execution speed. Rule N3 strips `0x00` while recording `observed`/`none` in the header. |

No other intra-tick packet reordering is performed (in particular, the earlier Protocol 29 N10
`0x28`/`0x67` swap rule and Protocol 29 `MoveBurst` `sign4` deadband coarsening were removed).

### Remaining field/count normalization rules (for crossplay & stream stability)

| Rule | Scope | Transformation |
| --- | --- | --- |
| **N1** | All | Full-duplex stream separation: `C2S` FIFO followed by `S2C` FIFO (per client `C1` then `C2` in `--multi`). |
| **N2** | All | Process-local entity ID remapping (`@E(n)` -> `E1, E2, ...` by first appearance in `S2C`; shared table across `C1` and `C2` in `--multi`). |
| **N3** | All | `0x00 KeepAlive` stripped (presence recorded); `0x04 UpdateTime` verified monotonic and collapsed to one `phase=<p> time=NORM` marker per dimension phase. |
| **N5** | All | Consecutive identical `C2S 0x0A Flying(onGround=...)` heartbeats collapsed (active `0x0B`/`0x0C`/`0x0D` preserved verbatim). |
| **N6** | Single (`0x1E`–`0x23`); Multi (non-player only) | Non-player autonomous tracker motion updates filtered; `0x15 PickupSpawn` sub-block `pos`/`vel`, `0x18 MobSpawn` `rot`, and `0x1C EntityVelocity` (deduped per entity/phase) normalized for crossplay. In `--multi`, consecutive peer-player movement packets (`0x1E`–`0x22`) are coalesced into exact cumulative displacement `d=(dx,dy,dz)` and final `rot=(yaw,pitch)` (both Protocol 14 and Protocol 29). |
| **N7** | Protocol 29 | `0xC9 PlayerInfo` `ping` normalized (`ping=NORM`, derived from wall-clock RTT) and consecutive unchanged rows deduplicated. |
| **N8** | Protocol 29 | `C2S 0x02 Handshake` ephemeral loopback port normalized (`;127.0.0.1:PORT`). |
| **N9** | Protocol 29 | Consecutive identical `0x69 UpdateProgressbar` frames deduplicated per window/property. |

## Frozen Evidence & Dedicated Wire PINs

Wire baselines are bound under their own `wire` domain PINs in `evidence/manifest.properties`,
leaving `evidence/b1.7.3/vanilla/protocol/PIN` completely untouched:

- **`evidence/b1.7.3/vanilla/wire/PIN`** (`schema=2`, `game=b1.7.3`, `variant=vanilla`, `domain=wire`,
  `evidence.sha256=6f6698e995ea38b283ed5bbfba58c662ebcbc07f8e1709452bc44d46a2c2274f`)
- **`evidence/1.2.5/vanilla/wire/PIN`** (`schema=2`, `game=1.2.5`, `variant=vanilla`, `domain=wire`,
  `evidence.sha256=0e1357e1fc785db84315bd0330af37657d5232cb85f4fa3c973338be4583c828`)

| Mode | Evidence path | Packets | Entities | Chunks | `session.sha256` | `client-state.sha256` |
| --- | --- | ---: | ---: | ---: | --- | --- |
| `b1.7.3` single | `tools/harness/wire/evidence/` | 895 | 11 | 150 | `43e4640d3ed8b4fa5d446a775655f98c7abad3245c17285b6ea2b6252ddfb58a` | `3196b5914227f5ca8d318e1166cc26e76188bcf64a41dde226cfd1f8dce01589` |
| `b1.7.3 --multi` | `tools/harness/wire/evidence/b1.7.3-multi/` | 563 | 3 | 98 | `7636acec5a361c285dbc1cf01e586ed952f4c79f4dc5038c64b645924114caa4` | `cad302501c79055d4efd275254133208586697a8a80589ff963099d8164ac9ec` |
| `1.2.5` single | `tools/harness/wire/evidence/1.2.5/` | 1130 | 15 | 147 | `4add34098eef83df0e29bffd35555456801b187711fa39c2eb5a7347fef27aec` | `f0210199449b1703a307c57034a3c46d0a8b5a9c988436079e2bf0e5484d5688` |
| `1.2.5 --multi` | `tools/harness/wire/evidence/1.2.5-multi/` | 573 | 3 | 98 | `6ff4ffa1880d50db8981f4227770ab9aad6fe2b4433b9b20f00b3c6102d9eb5f` | `d5a8ff8694d5bf8d7887a62d0b99036696718e3e72d5cd001b115b2e7738b5e4` |

Every mode is verified across 3 consecutive cold runs (`rm -rf .worldline/wire`, 2 fresh sessions
per `verify` invocation = 6 cold sessions per mode) with identical trace and state hashes.

## Two-Way Crossplay Modes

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

## Honest Open Problems & Scope Limits

1. **Free-running `--server` crossplay vs lockstep RTT in 1.2.5 Stage 12**: when testing an
   external free-running 1.2.5 server (`--server`), `OfficialClient125Session` uses 50 ms
   wall-clock pacing (`WireTickClient.realtime()`). If server RTT during the Stage 12 `0x6C
   EnchantItem` wait exceeds 1 client tick while horizontal motion is decaying toward zero, the
   client can emit 1–2 extra `C2S 0x0B PlayerPosition` packets compared to the lockstep baseline
   while all 623 S2C packets and all 19 `client-state.txt` checkpoints match. Waiting for full
   zero horizontal velocity before Stage 12 or draining read packets without physics ticks during
   pure reply waits would tighten external-server 1.2.5 C2S matching further.
2. **Packets codec-tested but not yet exercised in live sessions**: `0x0C`, `0x11` Sleep, `0x13`
   EntityAction, `0x17` VehicleSpawn, `0x19` Painting, `0x1B`, `0x27` AttachEntity, `0x36`
   PlayNoteBlock, `0x3C` Explosion, `0x46` Bed/Rain, `0x47` Weather, `0x6B` CreativeSetSlot,
   `0x82` UpdateSign, `0x83` MapData, `0x84` UpdateTileEntity, `0xCA` PlayerAbilities, `0xE6`
   ModLoaderMP, and `0xFA` CustomPayload are all framed and verified in `WireCodecSelfTest` /
   `WireCodec29SelfTest` but do not yet appear in the live vanilla sessions.
3. **External `--client` in `--multi` mode**: `--client <cmd>` currently targets single-client
   sessions (`WireRunner`); external 2-client `--multi` orchestration is future work.
4. **Modded wire traffic (`0xE6` / `0xFA`)**: codec framing is self-tested, while frozen live wire
   baselines currently cover vanilla Beta 1.7.3 and vanilla Minecraft 1.2.5 only.
