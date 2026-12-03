---
title: Status
description: What each (variant, domain) entry covers today, its twin status, and what is missing.
status: stable
since: 2.0
---

# Status

**Fast confirms, full freezes.** Day-to-day checks run verify-fast (the official JAR once per case
against the frozen hash, `Gate.java --changed` or `--fast`); every freeze, reseal and release seal
needs the full 4/4 verify, which stays the default. Fast mode cannot write evidence. See
[Verifying changes quickly](guides/verifying-changes-quickly.md).

## Beta 1.7.3

The `vanilla` variant has evidence in every domain below; two ModLoaderMP variants, two StationAPI
variants, and two Ornithe variants have both `server-simulation` and `client-simulation` evidence,
and Forge 1.0.6 has `client-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | 59 lockstep cases (`evidence/manifest.properties`, `receipts/freeze.properties`): idle world, generated inputs, scripted players, Nether, explosions, block physics, mushroom spread, six generated suites, seven multi-player cases, six server-gap cases, big-tree ceiling, 12 long-duration and rare-event cases, and 3 fault cases. Cases with an initial time or weather start from a level.dat | Official server JAR (`evidence/b1.7.3/vanilla/server-simulation/PIN`, 44-case aggregate): `2665/3288` methods, `107197/125680` instructions, `10059/12653` branches | official and mapped match, 2 runs each | Light beyond periodic digests (`lighting` covers one mid-update pair) | Lazuli `lockstep.rs` |
| `lighting` | 1 mid-update lighting case (`evidence/b1.7.3/vanilla/lighting/PIN`) | No separate floor | official and mapped match, 2 runs each | Multi-tick and cross-chunk corner sweeps | None |
| `client-simulation` | 45 client lockstep scripts, 17 connect-mode scripts, 12 real-window cases with sound manifest, and controlled-client-tick (`75` cases in `evidence/manifest.properties`; `evidence/b1.7.3/vanilla/client-simulation/PIN`) | Subsystem census: 375 of 391 client and periodic items covered, 13 partial, 3 uncovered (`Gate.java`); official JAR `11423/13893` ledger-reachable logic branches (`82.2%`, `docs/reference/client-simulation.md`) | official and mapped match, 2 runs each | The 3 uncovered and 13 partial census items | Lazuli movement oracle |
| `protocol` | 577 frozen server scenarios; 481 replayable by `--qualify protocol` (`evidence/b1.7.3/vanilla/protocol/PIN`) | 481/577 rows replayable | official only | Last receipt (`evidence/b1.7.3/vanilla/protocol/receipt.properties`): 461/481 match (`20` fail: `m643`, `m555`, `m457`, `m599`, `m131`, `m634`, and `14` mob, drop or timing flakes). See [protocol open items](#protocol-open-items) | Lazuli server tests, external conformance, functional census |
| `wire` | Protocol 14 single-client (14-stage base, 8-stage rare) and two-client (5-stage base, 5-stage rare) sessions (`evidence/b1.7.3/vanilla/wire/PIN`) | `64/71` packet directions (`64/64` reachable) in `PIN` | official only | Lockstep replay of a wire session (see other open items) | Cross-oracle checks |
| `worldgen` | 61 terrain traces (`evidence/b1.7.3/vanilla/worldgen/PIN`): Overworld and Nether generation, population and lighting | Mapped twin (`PIN`): `1400/1470` raw (`1400/1427` reachable, `98.1%`); union `1407/1427` (`98.6%`, `docs/reference/unreachable-code.md`) | official and mapped match | Other dimensions' edge cases, tick-only biome spawns | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | 22 save cases (`tools/harness/saves/evidence/`, `evidence/b1.7.3/vanilla/saves/PIN`); 26 NBT schemas | Mapped twin (`PIN`): `1062/1209` lines (`87.8%`), `308/408` raw (`308/365` reachable, `84.4%`, `docs/reference/unreachable-code.md`) branches | official and mapped match, 2 runs each | Dead `ChunkLoader[tmp_chunk.dat]` path, open-region `>= 256` cache eviction, client live map packet pixels | Lazuli persistence |
| `rendering` | 202 render-oracle scenes, 1338 frames (world, entities, HUD, screens, settings, overlays, renderers, pixel noise, visual criteria), and `options.txt` round-trip (`docs/reference/rendering.md`) | Census renderer items 53/65 covered | official and mapped match, 2 runs each | Pixel-level consumers | None |

## Minecraft 1.2.5

Each line reflects the entry's PIN under `evidence/1.2.5/`.

| Entry | Covered | Twins |
| --- | --- | --- |
| `vanilla/server-simulation` | 31 lockstep cases: 7 baseline cases (`world-only`, `players-actions`, `nether`, `generated-12500001..04`) plus `desert-well-125` and 23 multi-player tail cases (`PIN`); official server JAR aggregate `4490/5587` methods, `181556/212417` instructions, `15990/21067` branches (simulation `12537/15339` raw, `12537/14728` reachable in `PIN`) | official and mapped |
| `vanilla/client-simulation` | 26 headless and 6 connect-mode 1.2.5 client lockstep cases scoped to the mod surface (`PIN`); official JAR `17459/23886` raw (`17459/23515` reachable = `74.2%`, `docs/reference/unreachable-code.md`) logic branches, `8912/12985` network instructions | official and mapped |
| `vanilla/protocol` | 33 mod-scoped Protocol 29 scenarios (`evidence/1.2.5/vanilla/protocol/suite.tsv`, `PIN`); `33/33` pass in `receipt.properties` on canonical `temurin-1.8.0_514-b01` | official twice |
| `vanilla/wire` | Protocol 29 single-client (19-stage base, 8-stage rare) and two-client (5-stage base, 5-stage rare) sessions (`PIN`); `78/85` packet directions (`78/78` reachable) | official only |
| `vanilla/worldgen` | 67 terrain traces (`PIN`); mapped twin `3802/4173` raw (`3802/4095` reachable in `PIN`) branches | official and mapped |
| `vanilla/saves` | 23 Anvil save cases (`evidence/1.2.5/vanilla/saves/`, `PIN`); 33 NBT schemas; mapped twin `1337/1494` lines (`89.5%`), `424/562` raw (`424/550` reachable = `77.1%`, `docs/reference/unreachable-code.md`) branches | official and mapped |
| `forge-1.2.5/server-simulation` | The 7 baseline vanilla cases on Forge 3.3.8.152 (`PIN`) | official twice |
| `ornithe/server-simulation` | The 31 vanilla 1.2.5 server cases under Knot with Calamus intermediary gen2 (`PIN`: loader-neutral, 0 divergences) | intermediary twice |
| `ornithe+probe/server-simulation` | First-party Ornithe 1.2.5 probe (`worldline-probe-ornithe-125`) in `probe-surfaces` (block 210, item 12010, entity 110, tile entity, crafting, `0xE7` packet; `PIN`) | intermediary twice |
| `ornithe/client-simulation` | The 26 headless vanilla 1.2.5 client cases under Knot with Calamus intermediary gen2 (`PIN`: loader-neutral, 0 divergences) | intermediary twice |

Every 1.2.5 lockstep, client, saves and wire JVM runs with `-XX:hashCode=2`, so tree-bin ties in
`World.scheduledTickSet` fall the same way in every process; worldgen pins a `ChunkCoordIntPair`
ordering instead.

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| `modloadermp` | Beta 1.7.3: `server-simulation` (19 cases, loader-neutral; 5 match vanilla, 10 differ by `0xE6` at login, 4 diverge at `/time set`) and `client-simulation` (35 cases; `evidence/b1.7.3/modloadermp/{server,client}-simulation/PIN`) |
| `modloadermp+probe` | Beta 1.7.3 native-era first-party probes: `server-simulation` (`probe-surfaces`, `probe-c2s`) and `client-simulation` (`probe-surfaces`) |
| `forge-1.0.6` | Beta 1.7.3 `client-simulation` (35 cases on ModLoader + ModLoaderMP + Forge 1.0.6 client; `evidence/b1.7.3/forge-1.0.6/client-simulation/PIN`); ModLoader/Forge TestKit providers in `adapters/modloader-forge/` |
| `forge-1.2.5` | Minecraft 1.2.5 `server-simulation` (7 baseline cases on Forge 3.3.8.152 server; `evidence/1.2.5/forge-1.2.5/server-simulation/PIN`) |
| `stationapi` | Beta 1.7.3: `server-simulation` (19 cases; 5 match vanilla, others diverge per PIN) and `client-simulation` (35 cases; `evidence/b1.7.3/stationapi/{server,client}-simulation/PIN`); headless Mesa EGL driver + TestKit provider in `adapters/stationapi/` |
| `stationapi+probe` | Beta 1.7.3 native-era first-party StationAPI probe (`mods/probes/stationapi`): `server-simulation` (`probe-surfaces`, `probe-c2s`) and `client-simulation` (`probe-surfaces`) |
| `ornithe` | Loader-neutral under Knot with Fabric Loader 0.19.3 and Calamus intermediary gen2, intermediary twin twice: Beta 1.7.3 `server-simulation` (19/19) and `client-simulation` (35/35); 1.2.5 `server-simulation` (31/31) and headless `client-simulation` (26/26), each matching frozen vanilla with 0 divergences |
| `ornithe+probe` | Native era with reproducible first-party Ornithe probes (`mods/probes/ornithe`): Beta 1.7.3 `server-simulation` (`worldline-probe-ornithe`) and `client-simulation` (`worldline-probe-ornithe-client`), plus 1.2.5 `server-simulation` (`worldline-probe-ornithe-125`), exercising Fabric entrypoints, Mixin hooks, block/item/entity/tile-entity surfaces, workbench crafting, `0xE7` packets, and Beta client HUD chat |

## Known gaps outside the domains

- 481 of the 577 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.

## Protocol open items

- Receipt: `evidence/b1.7.3/vanilla/protocol/receipt.properties`, 461/481 at `d8631fa65`, one job. `--qualify` through the
  Gate stops after 14,400 s; on a loaded workstation one sequential job does not finish in that
  time, so the receipt run called `java -Xmx1g -cp .worldline/gate/classes ExternalConformance
  --qualify=vanilla/protocol` with `WORLDLINE_EXTERNAL_JOBS=1` (4 h 45 min). The per-row report is
  not committed.
- Adapter: the block cache dropped every Packet51 sub-volume. The server sends one instead of
  Packet52 when ten or more blocks of a chunk change in one tick, so fire spread, ore fade, melt and
  fluid states that arrived that way never reached the client. The cache now merges them
  (`B173ChunkRegionMerge`). `awaitHealth` now sends the Packet10 pulse, because the server sends
  Packet8 only from the player update each Packet10 drives; that fixed m258 to m266.
- Fixed and passing twice: m258 to m266, m153, m333, m397 (dispenser wait for `23:4`), m606, m386,
  m308, m67, m23, m28 to m31, m65 and m66 (varying values moved off the signal line; m31 also logs
  in on sand). m65's frozen signal is unchanged; the smoke now prints it, so Lazuli needs no change.
- Refrozen to two identical official outputs: m112, m317, m361 and m365 (stale frozen values), and
  m415 (frozen with the lossy cache). m415's trace literal `packet53-flowing-lava10-as-11:2` is now
  inaccurate: the 10:2 state arrives in a Packet51 sub-volume.
- FROZEN-WRONG, not refrozen:
  - m643: with `allow-nether=false` the Nether world keeps its own WorldInfo copy, frozen at the
    `time set` value, and `save-all` writes `level.dat` from it last. The persisted time is 18000,
    never morning. With the Nether ticking it is 18647, the Nether's own clock. The persisted-morning
    check needs another observation, for example the time a fresh login receives.
- Fail in every replay with the fix: m555 (three times; it passes with the old cache) samples the
  torch once six ticks after the wool and lands on a 76:4 that a Packet51 sub-volume carries after
  Packet53 75:4, so its wait needs polling. m457 failed three times with the fix and passed once
  with the old cache.
- m599: frozen with the lossy cache like m415. Its flow cell now first shows `8:1` from a
  sub-volume instead of `9:1`; one replay so far, a second is needed before refreezing.
- m131 and m634 hash live chunk content, which now includes merged sub-volumes (lava and water
  flow). m131 passed once and failed once with the fix; they should hash content that no tick
  changes.
- Flaky (mob AI, random drops or timing; both outcomes seen across the replays of this round):
  m570 (failed three times with the repeater unpowered, passed in the receipt run), m451, m452,
  m408, m461, m388, m448, m358, m409, m412, m423, m449, m450, m454, m458, m464, m506, m665,
  `b173-gold-shovel-harvest-lifecycle-cycle` (gravel drops flint) and
  `b173-mushroom-random-tick-conformance-cycle`.
- Next: convert m571, m343 and m594 from fixed windows to polling now that their outcome reaches
  the client.
- Lazuli passes `m156`, so it sends a farmland-hydration BlockChange the official server never
  sends (`requiresSelfNotify[60]` is false); a scenario that pins the absent Packet53 is unwritten.
- `--qualify-changed` replays only what changed: with the PIN at HEAD the plan reads `unchanged`, and
  a file under `smokes/m31-incremental-world/` selects only that row. The protocol PIN's
  `qualified.commit` stays at `f5d92df4b` until a receipt passes.

## Other open items

- `packets.wire-vs-lockstep-pk-gap` stays a gap: no lockstep script replays a wire session, and
  `pk` carries counts and hashes, not packet ids.
- The local `stationapi+stonewall` and `stationapi+netherstorage` PINs name scripts and
  descriptors under `local/mods-wave-1/`, which this tree does not have, so they are not rerun.

## Deferred to the next reseal

Findings of the contracts drift check whose fix changes hashed evidence. They wait for the
restructure sync point, where the affected entries are resealed together.

- Bad clicks are sent as normal clicks: `GeneratedItems.clicks` and two hand-written scripts
  (`players-actions`, `mp-blocks-containers-world`) write `click P slot button shift 0 bad`, but
  `LockstepPlayerInputs` reads the flag from the sixth token (`op[5]`), which is the stray `0`.
  15 lines in 10 scripts (b1.7.3, 1.2.5 and two Forge mod variants). The fix drops the `0` in the
  generator, the scripts and the contract's `stray` field, and reseals those entries.
- The b1.7.3 `protocol` PIN still says `jdk=temurin-21.0.12+8` while the other PINs say
  `temurin-21.0.13+9`.
