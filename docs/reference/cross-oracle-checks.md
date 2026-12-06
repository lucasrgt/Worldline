---
title: Cross-oracle consistency checks
description: Gate checks that compare overlapping observations across independent frozen evidence domains.
status: stable
since: 2.0
---

# Cross-oracle consistency checks

Twin comparison (`official` versus `mapped`) confirms that two builds of the same recorder agree,
but cannot detect a harness intervention shared by both twins. `gate/crosscheck/CrossCheck.java`
compares overlapping observations across independent oracles using only committed frozen artifacts.

The gate runs `CrossCheckTest` (fail-closed self-tests over synthetic injected disagreements) and
`CrossCheck` on every `java -Xmx1g gate/Gate.java` invocation with zero game processes and
no `local/` dependency.

## CLI and ratchet semantics

```text
java -Xmx1g -cp .worldline/gate/classes CrossCheck [--strict] [--verbose] [--traces-dir DIR]
```

- **Default (gate) mode:** every check runs against committed frozen evidence. Any `AGREE` check
  that fails or any **new** `FINDING` not listed in `gate/quality/cross-oracle-findings.properties`
  fails closed. Any entry in `gate/quality/cross-oracle-findings.properties` that stops triggering
  (because its underlying defect was fixed and refrozen) also fails closed so the list only shrinks.
- **`--strict`:** fails on every `FINDING`, including audited findings currently recorded in
  `gate/quality/cross-oracle-findings.properties`.
- **`--verbose`:** prints every check ID, axis, oracle pair, status (`AGREE`, `FINDING`, or
  `HASH_ONLY_GAP`), and detail string.
- **`--traces-dir DIR`:** adds optional trace-body checks over locally generated `.trace` files
  under `DIR` (for example `.worldline/`) without starting any game process.

## Checks across the six axes

Every check compares only observations of the same behavior or contract. Where committed files
contain only whole-trace `.sha256` digests, the gap is reported explicitly as `HASH_ONLY_GAP`
rather than approximated.

### 1. Spawn-area chunks (`CrossCheckSpawn`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `spawn.b173.lockstep-vs-saves-fresh` | `server-simulation` vs `saves` (b1.7.3) | `m1-world.trace`, `m1-world.sha256`, `fresh-world.digest`, `fresh-world-stop.digest` | Both boot seed `17320110707` with aux seeds `17320110701..5`: spawn-walk chunks `(0,0)`, `(2,0)`, `(4,1)`, `(3,4)` and all 28 saves chunks around spawn `(60,64,66)` must match the lockstep `c+`/`h` set, and `save-all` must equal `stop`. | `AGREE` |
| `spawn.b173.protocol-m111-m121-vs-worldgen` | `protocol` vs `worldgen` vs `server-simulation` (b1.7.3) | `suite.tsv`, `m111`/`m121` `smoke.properties`, `real-start-seeds.txt`, `real-start-digests.sha256`, `m1-world.trace` | `m111` chunk `(0,0)` and `m121` `[-1..1]x[-1..1]` signals must match `suite.tsv`; b1.7.3 `initWorld` preloads dims `0` and `-1` for seed `17320110707`; all 9 `m121` chunks appear in `m1-world.trace`. | `AGREE` |
| `spawn.125.worldgen-vs-saves-preload-dims` | `worldgen` vs `saves` (1.2.5) | `1.2.5/worldgen/real-start-digests.sha256`, `1.2.5/saves/fresh-world*.digest` | Vanilla 1.2.5 `initWorld` preloads Overworld (`dim 0`) only; worldgen real-start records `dim 0` only, and saves `fresh-world` writes 25 Overworld chunks with 0 Nether and 0 End chunks. | `AGREE` |
| `spawn.wire.mapchunk-inflated-consistency` | `wire` single vs `wire` multi (b1.7.3 & 1.2.5) | `wire/evidence/{session,b1.7.3-multi/session,1.2.5/session,1.2.5-multi/session}.trace` | Multi-client peers observe identical inflated `0x33 MapChunk` payloads (49/49 in b1.7.3; 48/48 non-origin in 1.2.5); all 40 chunks outside the `[-1..1]` arena match single-client per version. | `AGREE` |
| `spawn.b173.ornithe-vs-vanilla` | `server-simulation` vanilla vs `ornithe` | `lockstep/evidence/*.sha256`, `ornithe/server-simulation/traces.sha256` | Loader-neutral Ornithe (Calamus gen2) must match all <!-- worldline:value variant.b173.ornithe.server-simulation.cases -->19<!-- /worldline:value --> vanilla traces byte-for-byte. | `AGREE` |
| `spawn.b173.modloadermp-nonplayer-vs-vanilla` | `server-simulation` vanilla vs `modloadermp` | `lockstep/evidence/*.sha256`, `modloadermp/server-simulation/traces.sha256` | The 5 non-player, non-`/time set` cases have no ModLoaderMP 0xE6 packet and must equal vanilla. | `AGREE` |
| `stationapi-block-physics-divergence` | `server-simulation` vanilla vs `stationapi` | `lockstep/evidence/block-physics.sha256`, `stationapi/server-simulation/traces.sha256` | Loader-neutral StationAPI must match the 4 pure cases (`arrow-explosion`, `generated-inputs`, `mushroom-spread`, `world-only`) and `block-physics`, whose fire on netherrack reads `BlockTags.INFINIBURN` through `FireBlockMixin#stationapi_allowInfiniburnBlocks` (bound since the twins run StatList init first). | `AGREE` |
| `spawn.terrain-vs-lockstep-trace-gap` | `worldgen` vs `server-simulation` | `real-start-digests.sha256`, `m1-world.trace` | `terrain` commits only whole-trace SHA-256 digests, uses `aux_seeds 1..5` (versus lockstep `17320110701..5`), hashes `blocks`/`meta` separately (versus lockstep `SHA-256(blocks||meta)[0..16]`), and 1.2.5 `world-only` seed `12520120404` is not in `1.2.5/worldgen/real-start-seeds.txt`. | `HASH_ONLY_GAP` |

### 2. Block states after edits (`CrossCheckBlocks`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `blocks.b173.wire-vs-protocol-and-census-edits` | `wire` vs `protocol` vs `census` vs `clientstep` (b1.7.3) | `wire/evidence/{session.trace,client-state.txt,b1.7.3-multi/session.trace}`, `protocol/suite.tsv`, `census/items/{crafting,tool_mining}.tsv`, `clientstep/evidence/basics.trace` | Dirt break `(10,70,8)->0:0` + pickup `3:1:0`, cobble place `(12,70,8)->4:0`, 6-cell portal ignition `90:0`, and `17:*->5:0:4` / `5:*/5:*->280:0:4` crafts must agree across all four domains. | `AGREE` |
| `blocks.b173.protocol-vs-census-mob-drops` | `protocol` smokes vs `census` drops (b1.7.3) | `protocol/suite.tsv`, `census/entities/drops.tsv` | Every mob drop item observed via Packet 21 in `m388`, `m408`, `m409`, `m411`, `m421`, `m422`, `m423`, and `m444` (10 pairs) must appear with positive drop trials in `drops.tsv`. | `AGREE` |
| `pr03-difficulty-labels` | `protocol` (`m451`, `m467`, `m585`) vs `census` combat (b1.7.3) | `protocol/suite.tsv`, `evidence/b1.7.3/vanilla/protocol/smokes/m585*/smoke.properties`, `census/entities/combat.tsv` | Unarmored Zombie melee damage must match census (`easy=2`, `normal=5`, `hard=7`). Easy agrees (`2`), but `m467` labels Hard as `20->18` (`2`), and `m451`/`m585` label Easy (`2`) as Normal (`5`). | `FINDING` |
| `blocks.b173.protocol-vs-lockstep-trace-gap` | `protocol` smokes vs `server-simulation` (b1.7.3) | `protocol/suite.tsv`, `lockstep/evidence/{block-physics,mp-redstone-pistons}.sha256` | Lockstep block-edit traces commit only `.sha256` digests; pass `--traces-dir` to validate local `b` lines against `protocol/suite.tsv` block-state domains. | `HASH_ONLY_GAP` |

### 3. Packets (`CrossCheckPackets`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `packets.wire.protocol-ids-and-inflated-sizes` | `wire` vs `protocol` smokes (b1.7.3 & 1.2.5) | All 4 `wire/evidence/*/{session.trace,client-state.txt,*.sha256}`, `protocol/suite.tsv` | All 8 wire sidecar hashes verify; all 493 `0x33 MapChunk` `decomp_len` values match exact Protocol 14 (`sx*sy*sz*5/2`) and Protocol 29 (`10240*popcount(pmask)+2048*popcount(amask)+256*init`) formulas; packet IDs and Pig `type=90` match `suite.tsv`. | `AGREE` |
| `wr14-wire-125-place-stack` | `wire` b1.7.3 vs `wire` 1.2.5 | All 4 `wire/evidence/*/session.trace` | The same cobblestone and flint-and-steel placements carry the same stack on both versions (post-use `4:7:0` and `259:1:1`, the live stack `Packet15Place` keeps), and 1.2.5 has no corrective `S2C 0x67 SetSlot win=0 slot=37 item=4:7:0`. | `AGREE` |
| `wr15-wire-swing-before-place` | `wire` C2S stream vs vanilla `clickMouse` | All 4 `wire/evidence/*/session.trace` | No trace sends `C2S 0x12 Animation anim=1` right before a block `C2S 0x0F Place`: `clickMouse` sends Place first and swings only when the place succeeds. | `AGREE` |
| `wr22-wr24-wire-normalization` | `wire` traces vs the tick-paced Protocol 14/29 streams | All 4 `wire/evidence/*/session.trace` | Every stream is in wire order (its `t=` ticks never go back, WR-24; the peer movement N6 coalesces in `--multi` keeps its ticks but not its position), 1.2.5 S2C `0x00 KeepAlive` is kept and 21 ticks apart (WR-22), and `0x04 UpdateTime` values advance with the ticks, within the one tick a buffer overflow can deliver early (WR-23). | `AGREE` |
| `packets.wire-replay-b173` | `wire` single-client trace vs 4/4 lockstep replay world state (b1.7.3) | `wire/evidence/{session.trace,session.sha256,client-state.txt,replay-world-state.txt,replay-world-state.sha256}`, `evidence/b1.7.3/vanilla/wire/receipts/` | Feeding the frozen Protocol 14 C2S packets back into the lockstep server reproduces `session.trace` (S2C) and saved world state (`level.dat`, `players/WirePlayer.dat`, 625 Overworld + 616 Nether chunks) 4/4 across 2 official + 2 mapped JVMs, matching `session.trace` (seed, spawn, dim, final time) and `client-state.txt` (`dim=-1`, `health=20`, `pos=(0.5,64.0,1.0)`). | `AGREE` |
| `packets.wire-vs-lockstep-pk-gap` | `wire` vs `server-simulation` | `wire/evidence/*/session.trace`, `lockstep/evidence/{m1-world.trace,players-actions.sha256}` | Both oracles send on `NetworkWriterSchedule` and `packets.wire-replay-b173` verifies 4/4 lockstep replay of the Beta 1.7.3 single-client Protocol 14 session, but `server-simulation` v2/v4 traces are hash-only, `pk=` lines hold a packet count and a hash of raw bytes (`SL-31`) rather than packet ids, and `m1-world.trace` is v1 (no network handler). | `HASH_ONLY_GAP` |

### 4. NBT (`CrossCheckNbt`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `nbt.saves.index-digests-and-continuity` | `saves` b1.7.3 vs `saves` 1.2.5 | `saves/evidence/{index.txt,schemas/*}`, `1.2.5/saves/{index.txt,schemas/*}` | All 22 b1.7.3 and 10 1.2.5 `index.txt` hashes match their files; all 24 shared schemas keep identical NBT tag types across versions except the expected McRegion-to-Anvil `chunk.schema` `Level.HeightMap` change (`TAG_Byte_Array -> TAG_Int_Array`). A round-trip diff committed as a summary is checked by the whole diff's SHA-256 the summary carries. | `AGREE` |
| `nbt.b173.saves-entities-vs-census-and-protocol` | `saves` vs `census` vs `protocol` persistence (b1.7.3) | `saves/evidence/schemas/entity-*.schema`, `census/entities/attributes.tsv`, `b173-entity-persistence-envelope-cycle/smoke.properties` | Every saved entity exists as an instantiable entity in census, carries base `Entity` NBT keys/types, and living mobs carry `Health`/`HurtTime`/`AttackTime`/`DeathTime` while object entities omit living-only combat timers. | `AGREE` |
| `nbt.b173.saves-tiles-vs-protocol` | `saves` tile schemas vs `protocol` smokes (b1.7.3) | `saves/evidence/schemas/tile-*.schema`, `roundtrip-diff.txt`, `protocol/suite.tsv` | All 8 b1.7.3 tile-entity schemas (`Chest`, `Furnace`, `MobSpawner`, `Music`, `Piston`, `RecordPlayer`, `Sign`, `Trap`) match base `TileEntity` tags and protocol persistence contracts (including Sign `Text1` 15-char truncation). | `AGREE` |
| `nbt.saves-vs-lockstep-nbt-gap` | `saves` vs `server-simulation` | `saves/schemas/*`, `LockstepNbt.java`, `NbtModel.java` | Lockstep v3/v4 `te`/`nbt=` traces are hash-only, and `LockstepNbt` writes `(key, type, value)` without a root name (16 hex) whereas `saves/NbtModel` writes standard `(type, key, value)` with a root name (64 hex). | `HASH_ONLY_GAP` |

### 5. Light after edits (`CrossCheckLight`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `cl01-clientstep-zero-blocklight` | `client-simulation` `basics.trace` vs vanilla lighting | `clientstep/evidence/{basics.trace,basics.sha256}` | Replaying `basics.trace`'s flat-world `c+`/`c-`/`b` events reproduces all 6 `blocks` and `meta` SHA-256 digests (`d 0..220`) exactly, and matches all 6 `light` SHA-256 digests with **identically zero** `blocklightMap` even after torch `50:1` is placed at `(0,63,4)` on tick 96 (`d 100` actual `033aee42babe` == zero-blocklight != BFS torch light). | `FINDING` |
| `light.b173.protocol-emission-constants` | `protocol` smokes (b1.7.3) | `protocol/suite.tsv` | Verified 8 block light emission constants (`furnace=13`, `fire=15`, `redstoneOre=9`, `redstoneTorch=7`, `portal=11`, `lockedChest=15`, `bed=0`, `farmland=0`). | `AGREE` |
| `light.b173.clientstep-vs-lockstep-shared-edit-gap` | `client-simulation` vs `server-simulation` | `clientstep/evidence/*.sha256`, `lockstep/evidence/*.sha256` | Remaining 34 clientstep and 19 lockstep traces are hash-only, and server lockstep has no `world flat` script matching `basics.script`. | `HASH_ONLY_GAP` |

### 6. TileTicks order and PIN alignment (`CrossCheckTileTicks`)

| Check ID | Oracles compared | Frozen inputs | Why they must agree | Status |
| --- | --- | --- | --- | --- |
| `tileticks.chunk-schema-era-contract` | `saves` b1.7.3 vs `saves` 1.2.5 | `saves/schemas/chunk.schema`, `1.2.5/saves/schemas/chunk.schema` | b1.7.3 McRegion omits `Level.TileTicks`; 1.2.5 Anvil defines `Level.TileTicks[].{i,t,x,y,z}` as `TAG_Int`. | `AGREE` |
| `sv05-saves-125-negative-tiletick-delay` | `saves` 1.2.5 `roundtrip-diff` vs vanilla non-negative `TileTicks.t` | `1.2.5/vanilla/saves/{roundtrip-diff.txt,roundtrip-diff-stop.txt}` | Scheduled ticks saved during normal play have `t >= 0`. The committed 1.2.5 diffs are summaries, so the check scans the whole diffs under `local/evidence/1.2.5/vanilla/saves/` (`HASH_ONLY_GAP` when they are absent); they hold no negative `Level.TileTicks[].t`. | `AGREE` |
| `tileticks.pins.official-jar-sha256-parity` | All <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> evidence PINs (b1.7.3 & 1.2.5) | `evidence/manifest.properties`, `evidence/*/*/*/PIN` | Every domain for a game must pin the same official server and client JAR SHA-256 digests. | `AGREE` |
| `c5-wire-125-missing-hashcode2` | 1.2.5 `wire` PIN vs `server-simulation` & `saves` PINs | `evidence/1.2.5/*/PIN` | Every 1.2.5 `server-simulation`, `forge-1.2.5/server-simulation`, `saves` and `wire` PIN pins `-XX:hashCode=2` for `World.scheduledTickSet` tree-bin ties. | `AGREE` |
| `sv15-tr06-125-undeclared-hazards` | 1.2.5 `wire` PIN vs `saves` & `worldgen` PINs | `evidence/1.2.5/vanilla/{wire,saves,worldgen}/PIN` | The 1.2.5 `wire`, `saves` and `worldgen` PINs each declare their JVM rewrite hazards (`ChunkCoordIntPair` comparable, snooper no-op, IO drain, seeded `Random`). | `AGREE` |
| `x01-b173-jdk-patch-split` | b1.7.3 evidence PINs across domains | `evidence/b1.7.3/*/*/PIN` | Four b1.7.3 vanilla PINs (`protocol`, `saves`, `server-simulation`, `worldgen`) pin `temurin-21.0.12+8`, while the other eight b1.7.3 PINs pin `temurin-21.0.13+9`. | `FINDING` |
| `tileticks.125.wire-vs-lockstep-vs-saves-gap` | `wire` vs `server-simulation` vs `saves` (1.2.5) | `wire/evidence/1.2.5/session.trace`, `1.2.5/server-simulation/*.sha256`, `1.2.5/saves/*.digest` | Wire does not transmit server `TileTicks`, lockstep commits only `.sha256`, saves digests hash chunks without dumping `TileTicks`, and each domain runs a different scenario. | `HASH_ONLY_GAP` |

## Current audited findings

The active findings are tracked in `gate/quality/cross-oracle-findings.properties` without altering any
oracle's frozen evidence:

1. **`pr03-difficulty-labels` (PR-03):** Beta 1.7.3 dedicated server ignores `difficulty=N` in
   `server.properties`, so `m467` Hard (`2` vs census `7`) and `m451`/`m585` Normal (`2` vs census
   `5`) ran at Easy (`difficulty=1`).
2. **`x01-b173-jdk-patch-split` (X-01):** b1.7.3 PINs mix `temurin-21.0.12+8` and `temurin-21.0.13+9`.

The StationAPI block-physics finding C16 and the wire findings WR-14, WR-15, WR-22/23/24, C5 and
SV-15/TR-06 were fixed and refrozen; their checks now report `AGREE`, and the free-running check C8
is in `docs/reference/wire.md`.
