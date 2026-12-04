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
[Verifying changes quickly](guides/verifying-changes-quickly.md) and the 15-domain
[Sensitivity Atlas](reference/sensitivity-atlas.md).

## Beta 1.7.3

The `vanilla` variant has evidence in every domain below; two ModLoaderMP variants, two StationAPI
variants, and two Ornithe variants have both `server-simulation` and `client-simulation` evidence,
and Forge 1.0.6 has `client-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | 27 lockstep cases: idle world, generated inputs, scripted players, Nether, explosions, block physics, mushroom spread, six generated suites, seven multi-player cases (rails, minecart collisions, redstone and pistons, PvP and wolves, boats, fishing and sleep, blocks and containers, Nether edges) six server-gap cases (difficulty 0 and 1, chunk unload and reload, world edges, a real lightning strike, the BlockPistonMoving window) and the big-tree ceiling case. Cases with an initial time or weather start from a level.dat | Official server JAR, aggregate over the 27 scripts: 2603/3288 methods, 103920/125680 instructions, 9586/12653 branches | official and mapped match, 2 runs each | Light beyond periodic digests; World 160, BlockPistonBase 59, BlockButton 58 missed simulation branches lead | Lazuli `lockstep.rs` |
| `lighting` | 6 lighting lockstep cases (`light-pair`, `light-chunk-edges`, `light-population-nether`, `light-reload-cascade`, `light-sky-decay`, `light-world-edges`): mid-update queue order, sky shadow roof, block light emit/decay, chunk borders, population/Nether, chunk reload cascades, `Y=0`/`Y=127`/world edges | Official server JAR lighting methods: 317/380 raw (317/370 reachable, 85.7%; 2600/2690 instructions = 96.7%) | official and mapped match, 2 runs each | `±32M` deadlock bounds, dead `MetadataChunkBlock` `var8=true`, recursion/queue-cap guards | Sensitivity Atlas |
| `client-simulation` | 45 client lockstep scripts, 17 connect-mode scripts and 12 real-window cases (client-trace 5: movement, animation, sound, particle and note events, statistics, achievements and settings keys) | Subsystem census: 376 of 391 client and periodic items covered, 12 partial, 3 uncovered; official JAR 11423/13893 ledger-reachable logic branches (82.2%) | official and mapped match, 2 runs each | The 3 uncovered and 12 partial census items | Lazuli movement oracle |
| `protocol` | 577 frozen server scenarios; 481 replayable by `--qualify protocol` | 481/577 rows replayable | official only | Last receipt (full replayable set, one job): 461/481 match. m643's frozen persisted-morning check is wrong for vanilla; m555 and m457 fail in every replay with the merged Packet51 sub-volumes; m599 needs a second replay to refreeze; m131 and m634 hash live chunk content; the other 14 are mob, random-drop or timing flakes. See [protocol open items](#protocol-open-items) | Lazuli server tests, external conformance, functional census |
| `wire` | Protocol 14 single-client 14-stage, 2-client 5-stage, rare single/multi sessions, plus 4/4 lockstep replay of the single-client session (`session.trace` + `replay-world-state.txt`) | 64/71 packet-dirs (64/64 reachable = 100%) | official only (live sessions); official and mapped match 4/4 (single-client replay) | Multi-client and 1.2.5 wire-to-lockstep replays | Cross-oracle checks |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting | Mapped twin: 1400/1470 vanilla41 raw (1400/1427 reachable, 98.1%; union 1407/1427, 98.6%) | official and mapped match | Other dimensions' edge cases, tick-only biome spawns | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | 27 save cases (fresh, scripted, round-trip, autosave/unload, recovery, regions, Nether, players, lock, Alpha convert, maps, 8 TileEntities, 23 entities + cold reload, `>=256` region cache eviction, NBT/region guards, map bounds/sync, atomic swap, sector limits); 36 NBT schemas | Mapped twin 1090/1209 lines (90.2%), 354/408 raw (354/363 reachable, 97.5%) branches; official server 1041/1157 lines (90.0%), 354/408 raw (354/363 reachable, 97.5%) branches | official and mapped match, 2 runs each | 9 remaining reachable branches (`RegionFileCache` `SoftReference` GC reclamation 2, `MapStorage` null `ISaveHandler` guards 3, `ChunkLoader` non-null `getTagList` guards 2, `MapInfo` icon-diff length/byte edges 2) | Lazuli persistence |
| `rendering` | 241 render-oracle scenes, 1421 frames (world, entities, HUD, screens, settings, overlays, renderers, pixel noise, 44 visual criteria), and the `options.txt` round trip | Census renderer items 64/65 covered (`RenderEntity` unreachable); official client JAR 3457/4152 raw (3457/4054 ledger-reachable, 85.3%) render/GUI branches; 0 `uncovered-render-hook` rows in `mod-surface-b1.7.3.tsv` | official and mapped match, 2 runs each | `RenderEntity` fallback (unreachable), pixel-level consumers | None |

## Minecraft 1.2.5

Each line is the `inputs` of the entry's PIN under `evidence/1.2.5/`.

| Entry | Covered | Twins |
| --- | --- | --- |
| `vanilla/server-simulation` | 32 lockstep cases: 7 baseline cases (`world-only`, `players-actions`, `nether`, `generated-12500001..04`) plus `desert-well-125`, 23 multi-player tail cases, and `repeater-piston-race`; official server JAR aggregate 4490/5587 methods, 181556/212417 instructions, 15990/21067 branches (simulation 12537/15339 raw, 12537/14649 reachable = 85.6%) | official and mapped |
| `vanilla/client-simulation` | 27 headless (including `sound-wheel-125`) and 6 connect-mode 1.2.5 client lockstep cases scoped to the mod surface; official JAR 17459/23886 logic branches (74.2% ledger-reachable), 8912/12985 network instructions | official and mapped |
| `vanilla/wire` | Protocol 29 single-client 19-stage and two-client 5-stage sessions | official only |
| `vanilla/worldgen` | The 1.2.5 terrain suites (67 traces); mapped twin 3802/4173 raw (3802/4085 reachable, 93.1%) branches | official and mapped |
| `vanilla/saves` | 29 Anvil save cases (including full 0..255 McRegion upgrade, edge recovery, regions, `>=256` cache eviction, maps & sync, players, 11 TileEntities, 41 entities + cold reload, NBT/region guards, lock, atomic swap); 57 NBT schemas + 7 Anvil NBT contracts | mapped twin 1401/1494 lines (93.8%), 518/562 raw (518/533 reachable, 97.2%) branches; official server 1366/1458 lines (93.7%), 518/562 raw (518/533 reachable, 97.2%) branches | official and mapped |
| `forge-1.2.5/server-simulation` | The seven vanilla cases on Forge, unchanged | official twice |
| `ornithe/server-simulation` | The 31 vanilla 1.2.5 server cases under Knot with Calamus intermediary gen2 (loader-neutral, 0 divergences) | intermediary twice |
| `ornithe+probe/server-simulation` | First-party Ornithe 1.2.5 probe (`worldline-probe-ornithe-125`) in `probe-surfaces` (block 210, item 12010, entity 110, tile entity, crafting, `0xE7` packet) | intermediary twice |
| `ornithe/client-simulation` | The 26 headless vanilla 1.2.5 client cases under Knot with Calamus intermediary gen2 (loader-neutral, 0 divergences) | intermediary twice |

Every 1.2.5 lockstep, client, saves and wire JVM runs with `-XX:hashCode=2`, so tree-bin ties in
`World.scheduledTickSet` fall the same way in every process; worldgen pins a `ChunkCoordIntPair`
ordering instead.

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| StationAPI | `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle` refrozen on the first-party probe mod (`mods/probes/stationapi`), running headless on Mesa EGL surfaceless with inline resource/tag reloads |
| `modloadermp` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the ModLoaderMP server overlay, official twin twice (JDK 21, ModLoader's Java 8 reflection emulated in the agent). Five cases equal vanilla; ten differ only by ModLoaderMP's 0xE6 mod-check packet at login; four diverge in the tick of `/time set` (the overlay's `ConsoleCommandHandler` does not shift scheduled ticks). All listed in the PIN |
| `modloadermp+probe` | `server-simulation`, native era: the first-party ModLoaderMP probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, tile entity, entity, item, recipe and 0xE6 packets; official twin twice. Mod-class coverage is not measured |
| `stationapi` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the official server under Knot with StationAPI, intermediary twin twice. Five cases equal vanilla, the others diverge as its PIN lists: the sky world StationAPI adds (at setup), its extra login packet, which overflows the 5120-byte writer buffer and lets every other client play a tick early (tick 3), and its bone meal on grass (`BonemealAPI`, tick 290 of `mp-blocks-containers-world`) |
| `stationapi+probe` | `server-simulation`, native era: the first-party StationAPI probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, block entity, entity, item and 0xFE messages |
| `ornithe` | Loader-neutral under Knot with Fabric Loader 0.19.3 and Calamus intermediary gen2, intermediary twin twice: Beta 1.7.3 `server-simulation` (19/19) and `client-simulation` (35/35); 1.2.5 `server-simulation` (31/31) and headless `client-simulation` (26/26), each matching frozen vanilla byte-for-byte with 0 divergences |
| `ornithe+probe` | Native era with reproducible first-party Ornithe probes (`mods/probes/ornithe`): Beta 1.7.3 `server-simulation` (`worldline-probe-ornithe`) and `client-simulation` (`worldline-probe-ornithe-client`), plus 1.2.5 `server-simulation` (`worldline-probe-ornithe-125`), exercising Fabric entrypoints, Mixin hooks, block/item/entity/tile-entity surfaces, workbench crafting, `0xE7` packets, and Beta client HUD chat |
| ModLoader client, Forge | TestKit providers exist; no variant evidence yet |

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

- `packets.wire-vs-lockstep-pk-gap` stays a gap for `server-simulation` `pk` lines (counts and
  hashes, not packet ids); Beta 1.7.3 single-client Protocol 14 wire-to-lockstep replay (S2C +
  saved world state, 4/4 official and mapped) is now covered by `packets.wire-replay-b173`.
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
