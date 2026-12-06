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

**Sensitivity sweep.** <!-- worldline:value atlas.sweep.defects -->294<!-- /worldline:value --> first-party defects across <!-- worldline:value atlas.sweep.domains -->17<!-- /worldline:value --> domains ran over every frozen case:
<!-- worldline:value atlas.sweep.detected -->191<!-- /worldline:value --> detected, <!-- worldline:value atlas.sweep.closed -->2<!-- /worldline:value --> closed by an opt-in key, <!-- worldline:value atlas.sweep.survived -->80<!-- /worldline:value --> survived with a written reason,
<!-- worldline:value atlas.sweep.not_activated -->21<!-- /worldline:value --> never activated ([Sensitivity sweep](reference/sensitivity-sweep.md)).

## Beta 1.7.3

The `vanilla` variant has evidence in every domain below; two ModLoaderMP variants, two StationAPI
variants, and two Ornithe variants have both `server-simulation` and `client-simulation` evidence,
and Forge 1.0.6 has `client-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->66<!-- /worldline:value --> lockstep cases (`evidence/manifest.properties`, `receipts/seal.properties`): idle world, generated inputs, scripted players, Nether, explosions, block physics, mushroom spread, six generated suites, seven multi-player cases, six server-gap cases, big-tree ceiling, 12 long-duration and rare-event cases, and 3 fault cases. Cases with an initial time or weather start from a level.dat | Official server JAR (`evidence/b1.7.3/vanilla/server-simulation/PIN`, <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->66<!-- /worldline:value -->-case aggregate): <!-- worldline:value cov.b173.server.all.raw_methods.compact -->2683/3288<!-- /worldline:value --> methods, <!-- worldline:value cov.b173.server.all.raw_instr -->108824/125680<!-- /worldline:value --> instructions, <!-- worldline:value cov.b173.server.all.raw_branches.compact -->10326/12653<!-- /worldline:value --> branches | official and mapped match, 2 runs each | Light beyond periodic digests; <!-- worldline:value cov.b173.server.top_missed_raw -->World 125, Entity 42, BlockPistonBase 41, EntityMinecart 35<!-- /worldline:value --> missed simulation branches lead | Lazuli `lockstep.rs` |
| `lighting` | <!-- worldline:value manifest.b173.vanilla.lighting.cases -->6<!-- /worldline:value --> lighting lockstep cases (`light-pair`, `light-chunk-edges`, `light-population-nether`, `light-reload-cascade`, `light-sky-decay`, `light-world-edges`; `evidence/b1.7.3/vanilla/lighting/PIN`): mid-update queue order, sky shadow roof, block light emit/decay, chunk borders, population/Nether, chunk reload cascades, `Y=0`/`Y=127`/world edges | Official server JAR across <!-- worldline:value cov.b173.lighting.methods -->43<!-- /worldline:value --> lighting methods (<!-- worldline:value cov.b173.lighting.classes -->6<!-- /worldline:value --> classes): <!-- worldline:value cov.b173.lighting.raw_methods.compact -->41/43<!-- /worldline:value --> raw (<!-- worldline:value cov.b173.lighting.reach_branches_pct -->275 / 322 (85.4%)<!-- /worldline:value --> reachable branches, <!-- worldline:value cov.b173.lighting.raw_instr_pct -->2,170 / 2,247 (96.6%)<!-- /worldline:value --> instructions) | official and mapped match, 2 runs each | `±32M` deadlock bounds, dead `MetadataChunkBlock` `var8=true`, recursion/queue-cap guards | Sensitivity Atlas |
| `client-simulation` | <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->55<!-- /worldline:value --> client lockstep scripts (incl. 4 fault/rare-tail cases), <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->20<!-- /worldline:value --> connect-mode scripts (incl. drops, kicks, MP rare tail), <!-- worldline:value manifest.b173.vanilla.client-simulation.window -->14<!-- /worldline:value --> window entries (13 scripts + sound manifest), controlled-client-tick (`evidence/b1.7.3/vanilla/client-simulation/PIN`), and `client-seams` (`evidence/b1.7.3/vanilla/client-seams/PIN`) | Subsystem census: <!-- worldline:value subsystems.covered -->376<!-- /worldline:value --> of <!-- worldline:value subsystems.total -->391<!-- /worldline:value --> client and periodic items covered, <!-- worldline:value subsystems.partial -->12<!-- /worldline:value --> partial, <!-- worldline:value subsystems.uncovered -->3<!-- /worldline:value --> uncovered (<!-- worldline:value unreachable.b173.client.dead_branches -->622<!-- /worldline:value --> client dead branches in `unreachable.tsv`); official JAR <!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.logic.reachable-branches.comma_compact -->11,810/13,724<!-- /worldline:value --> ledger-reachable logic branches (<!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.logic.reachable-branches.pct -->86.1%<!-- /worldline:value -->), <!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.network.reachable-branches.comma_compact -->473/592<!-- /worldline:value --> reachable network branches (<!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.network.reachable-branches.pct -->79.9%<!-- /worldline:value -->), <!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.render.reachable-branches.comma_compact -->2,375/2,815<!-- /worldline:value --> reachable render branches (<!-- worldline:value pin.b173.vanilla.client-simulation.cov.official.render.reachable-branches.pct -->84.4%<!-- /worldline:value -->); 38 fault catch blocks newly entered | official and mapped match, 2 runs each | The <!-- worldline:value subsystems.uncovered -->3<!-- /worldline:value --> uncovered and <!-- worldline:value subsystems.partial -->12<!-- /worldline:value --> partial census items; non-vanilla sky/isom, OS/fullscreen/OOM, OpenAL codecs, and long-horizon entity/block corner branches | Lazuli movement oracle |
| `protocol` | <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> frozen server scenarios; <!-- worldline:value protocol.b173.replayable -->577<!-- /worldline:value --> replayable by `--qualify protocol` (`evidence/b1.7.3/vanilla/protocol/PIN`) | <!-- worldline:value pin.b173.vanilla.protocol.cov.replayable -->577/577<!-- /worldline:value --> rows replayable | official only | Last receipt (`evidence/b1.7.3/vanilla/protocol/receipt.properties`): <!-- worldline:value protocol.b173.receipt.passed_of_replayed -->461/481<!-- /worldline:value --> match. m643's frozen persisted-morning check is wrong for vanilla; m555 and m457 fail in every replay with the merged Packet51 sub-volumes; m599 needs a second replay to refreeze; m131 and m634 hash live chunk content; the other 14 are mob, random-drop or timing flakes. See [protocol open items](#protocol-open-items) | Lazuli server tests, external conformance, functional census |
| `wire` | Protocol 14 single-client (14-stage base, 8-stage rare) and two-client (5-stage base, 5-stage rare) sessions (`evidence/b1.7.3/vanilla/wire/PIN`), plus 4/4 lockstep replay of the single-client session (`session.trace` + `replay-world-state.txt`) | <!-- worldline:value pin.b173.vanilla.wire.cov.packet-dirs -->64/71<!-- /worldline:value --> packet-dirs (<!-- worldline:value pin.b173.vanilla.wire.cov.reachable-packet-dirs -->64/64<!-- /worldline:value --> reachable = 100%) | official only (live sessions); official and mapped match 4/4 (single-client replay) | Multi-client and 1.2.5 wire-to-lockstep replays | Cross-oracle checks |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting (<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> traces, `evidence/b1.7.3/vanilla/worldgen/PIN`) | Mapped twin: <!-- worldline:value pin.b173.vanilla.worldgen.cov.mapped.vanilla41.branches -->1400/1470<!-- /worldline:value --> vanilla41 raw (<!-- worldline:value cov.b173.worldgen.reach_branches.compact -->1400/1427<!-- /worldline:value --> reachable, <!-- worldline:value cov.b173.worldgen.reach_branches.pct -->98.1%<!-- /worldline:value -->; union 1407/1427, 98.6%) | official and mapped match | Other dimensions' edge cases, tick-only biome spawns | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> save cases (`evidence/b1.7.3/vanilla/saves/`, `evidence/b1.7.3/vanilla/saves/PIN`): fresh, scripted, round-trip, autosave/unload, recovery, regions, Nether, players, lock, Alpha convert, maps, 8 TileEntities, 23 entities + cold reload, `>=256` region cache eviction, NBT/region guards, map bounds/sync, atomic swap, sector limits; <!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> NBT schemas | Mapped twin <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.lines -->1090/1209<!-- /worldline:value --> lines (<!-- worldline:value pin.b173.vanilla.saves.cov.mapped.lines.pct -->90.2%<!-- /worldline:value -->), <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches -->354/408<!-- /worldline:value --> raw (<!-- worldline:value cov.b173.saves.reach_branches.compact -->354/363<!-- /worldline:value --> reachable, <!-- worldline:value cov.b173.saves.reach_branches.pct -->97.5%<!-- /worldline:value -->) branches; official server <!-- worldline:value pin.b173.vanilla.saves.cov.official.lines -->1041/1157<!-- /worldline:value --> lines (<!-- worldline:value pin.b173.vanilla.saves.cov.official.lines.pct -->90.0%<!-- /worldline:value -->), <!-- worldline:value pin.b173.vanilla.saves.cov.official.branches -->354/408<!-- /worldline:value --> raw (<!-- worldline:value pin.b173.vanilla.saves.cov.official.reachable.branches -->354/363<!-- /worldline:value --> reachable, <!-- worldline:value pin.b173.vanilla.saves.cov.official.reachable.branches.pct -->97.5%<!-- /worldline:value -->) branches | official and mapped match, 2 runs each | <!-- worldline:value cov.b173.saves.rem_reach_branches -->9<!-- /worldline:value --> remaining reachable branches (`RegionFileCache` `SoftReference` GC reclamation 2, `MapStorage` null `ISaveHandler` guards 3, `ChunkLoader` non-null `getTagList` guards 2, `MapInfo` icon-diff length/byte edges 2) | Lazuli persistence |
| `realtime` | 18 wall-clock properties of the official server and client (`evidence/b1.7.3/vanilla/realtime/PIN`, `bands.txt`): tick pacing and jitter, UpdateTime cadence, KeepAlive, catch-up debt after 500 ms and 3000 ms stalls, login and read timeouts, close timers, chunk delivery under a move flood, walker movement and teleport cadence, drain and corrections after a stall | Tolerance bands from 10 official runs; every property has an ablation at 2 or more tolerances | official only | Client entity interpolation in wall-clock time; 1.2.5; bands for other machines | Lazuli crossplay candidate check |
| `rendering` | <!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> render-oracle scenes, <!-- worldline:value render.b173.total_frames.plain -->1430<!-- /worldline:value --> frames (world, entities, HUD, screens, settings, overlays, renderers, pixel noise, <!-- worldline:value render.b173.criteria -->43<!-- /worldline:value --> visual criteria), and the `options.txt` round trip (`docs/reference/rendering.md`) | Census renderer items <!-- worldline:value subsystems.kind.renderer.covered_ratio -->64/65<!-- /worldline:value --> covered (`RenderEntity` unreachable); official client JAR 3457/4152 raw (3457/4054 ledger-reachable, 85.3%) render/GUI branches; <!-- worldline:value modsurface.b173.local.status.uncovered_render_hook -->0<!-- /worldline:value --> `uncovered-render-hook` rows in `mod-surface-b1.7.3.tsv` | official and mapped match, 2 runs each | `RenderEntity` fallback (unreachable), pixel-level consumers | None |

## Minecraft 1.2.5

Each line reflects the entry's PIN under `evidence/1.2.5/`.

| Entry | Covered | Twins |
| --- | --- | --- |
| `vanilla/server-simulation` | <!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> lockstep cases: 7 baseline cases (`world-only`, `players-actions`, `nether`, `generated-12500001..04`) plus `desert-well-125`, 23 multi-player tail cases, and `repeater-piston-race` (`PIN`); official server JAR aggregate <!-- worldline:value cov.125.server.all.raw_methods.compact -->4491/5587<!-- /worldline:value --> methods, <!-- worldline:value cov.125.server.all.raw_instr -->181591/212417<!-- /worldline:value --> instructions, <!-- worldline:value cov.125.server.all.raw_branches.compact -->15993/21067<!-- /worldline:value --> branches (simulation <!-- worldline:value cov.125.server.sim.raw_branches.compact -->12540/15339<!-- /worldline:value --> raw, <!-- worldline:value cov.125.server.sim.reach_branches.compact -->12540/14646<!-- /worldline:value --> reachable = <!-- worldline:value cov.125.server.sim.reach_branches.pct -->85.6%<!-- /worldline:value -->) | official and mapped |
| `vanilla/client-simulation` | <!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> headless (including `sound-wheel-125`) and <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value --> connect-mode 1.2.5 client lockstep cases scoped to the mod surface (`PIN`), plus `client-seams` (`evidence/1.2.5/vanilla/client-seams/PIN`); official JAR <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches -->17477/23886<!-- /worldline:value --> logic branches (<!-- worldline:value cov.125.client.cat.logic.reach_branches.compact -->17477/23483<!-- /worldline:value --> = <!-- worldline:value cov.125.client.cat.logic.reach_branches.pct -->74.4%<!-- /worldline:value --> ledger-reachable), <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.instructions -->8912/12985<!-- /worldline:value --> network instructions | official and mapped |
| `vanilla/protocol` | <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> mod-scoped Protocol 29 scenarios (`evidence/1.2.5/vanilla/protocol/suite.tsv`, `PIN`) across <!-- worldline:value protocol.125.pillars -->11<!-- /worldline:value --> pillars (<!-- worldline:value protocol.125.receipt.passed_of_scenarios -->33/33<!-- /worldline:value --> passing on canonical `temurin-1.8.0_514-b01`, cross-verified on JDK 21) | official twice |
| `forge-1.2.5/protocol` | Loader-variant Protocol 29 scenarios (`evidence/1.2.5/forge-1.2.5/protocol/PIN`) on Forge 3.3.8.152 | official twice |
| `vanilla/wire` | Protocol 29 single-client (19-stage base, 8-stage rare) and two-client (5-stage base, 5-stage rare) sessions (`PIN`); <!-- worldline:value wire.125.all_covered -->78<!-- /worldline:value -->/<!-- worldline:value wire.125.pairs -->85<!-- /worldline:value --> packet directions (<!-- worldline:value wire.125.reachable -->78<!-- /worldline:value -->/<!-- worldline:value wire.125.reachable -->78<!-- /worldline:value --> reachable) | official only |
| `vanilla/worldgen` | <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> terrain traces (`PIN`); mapped twin <!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches -->3802/4173<!-- /worldline:value --> raw (<!-- worldline:value cov.125.worldgen.reach_branches.compact -->3802/4085<!-- /worldline:value --> reachable, <!-- worldline:value cov.125.worldgen.reach_branches.pct -->93.1%<!-- /worldline:value -->) branches | official and mapped |
| `vanilla/saves` | <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> Anvil save cases (including full 0..255 McRegion upgrade, edge recovery, regions, `>=256` cache eviction, maps & sync, players, 11 TileEntities, 41 entities + cold reload, NBT/region guards, lock, atomic swap; `PIN`); <!-- worldline:value saves.125.schemas -->57<!-- /worldline:value --> NBT schemas + 7 Anvil NBT contracts | mapped twin <!-- worldline:value pin.125.vanilla.saves.cov.mapped.lines -->1401/1494<!-- /worldline:value --> lines (<!-- worldline:value pin.125.vanilla.saves.cov.mapped.lines.pct -->93.8%<!-- /worldline:value -->), <!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches -->518/562<!-- /worldline:value --> raw (<!-- worldline:value cov.125.saves.reach_branches.compact -->518/533<!-- /worldline:value --> reachable, <!-- worldline:value cov.125.saves.reach_branches.pct -->97.2%<!-- /worldline:value -->) branches; official server <!-- worldline:value pin.125.vanilla.saves.cov.official.lines -->1366/1458<!-- /worldline:value --> lines (<!-- worldline:value pin.125.vanilla.saves.cov.official.lines.pct -->93.7%<!-- /worldline:value -->), <!-- worldline:value pin.125.vanilla.saves.cov.official.branches -->518/562<!-- /worldline:value --> raw (<!-- worldline:value pin.125.vanilla.saves.cov.official.reachable.branches -->518/533<!-- /worldline:value --> reachable, <!-- worldline:value pin.125.vanilla.saves.cov.official.reachable.branches.pct -->97.2%<!-- /worldline:value -->) branches | official and mapped |
| `forge-1.2.5/server-simulation` | The <!-- worldline:value variant.125.forge-1.2.5.server-simulation.cases -->7<!-- /worldline:value --> baseline vanilla cases on Forge 3.3.8.152 (`PIN`), unchanged | official twice |
| `ornithe/server-simulation` | The <!-- worldline:value variant.125.ornithe.server-simulation.cases -->31<!-- /worldline:value --> vanilla 1.2.5 server cases under Knot with Calamus intermediary gen2 (`PIN`: loader-neutral, 0 divergences) | intermediary twice |
| `ornithe+probe/server-simulation` | First-party Ornithe 1.2.5 probe (`worldline-probe-ornithe-125`) in `probe-surfaces` (block 210, item 12010, entity 110, tile entity, crafting, `0xE7` packet; `PIN`) | intermediary twice |
| `ornithe/client-simulation` | The <!-- worldline:value variant.125.ornithe.client-simulation.cases -->26<!-- /worldline:value --> headless vanilla 1.2.5 client cases under Knot with Calamus intermediary gen2 (`PIN`: loader-neutral, 0 divergences) | intermediary twice |

Every 1.2.5 lockstep, client, saves and wire JVM runs with `-XX:hashCode=2`, so tree-bin ties in
`World.scheduledTickSet` fall the same way in every process; worldgen pins a `ChunkCoordIntPair`
ordering instead.

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| `modloadermp` | Beta 1.7.3: `server-simulation` (<!-- worldline:value variant.b173.modloadermp.server-simulation.cases -->19<!-- /worldline:value --> cases, loader-neutral; 5 match vanilla, 10 differ by `0xE6` at login, 4 diverge at `/time set`) and `client-simulation` (<!-- worldline:value variant.b173.modloadermp.client-simulation.cases -->35<!-- /worldline:value --> cases; `evidence/b1.7.3/modloadermp/{server,client}-simulation/PIN`) |
| `modloadermp+probe` | Beta 1.7.3 native-era first-party probes: `server-simulation` (<!-- worldline:value variant.b173.modloadermp+probe.server-simulation.cases -->2<!-- /worldline:value --> cases: `probe-surfaces`, `probe-c2s`) and `client-simulation` (`probe-surfaces`) |
| `forge-1.0.6` | Beta 1.7.3 `client-simulation` (<!-- worldline:value variant.b173.forge-1.0.6.client-simulation.cases -->35<!-- /worldline:value --> cases on ModLoader + ModLoaderMP + Forge 1.0.6 client; `evidence/b1.7.3/forge-1.0.6/client-simulation/PIN`); ModLoader/Forge TestKit providers in `loaders/modloader-forge/adapter/` |
| `forge-1.2.5` | Minecraft 1.2.5 `server-simulation` (<!-- worldline:value variant.125.forge-1.2.5.server-simulation.cases -->7<!-- /worldline:value --> baseline cases on Forge 3.3.8.152 server; `evidence/1.2.5/forge-1.2.5/server-simulation/PIN`) and `protocol` (`evidence/1.2.5/forge-1.2.5/protocol/PIN`) |
| `stationapi` | Beta 1.7.3: `server-simulation` (<!-- worldline:value variant.b173.stationapi.server-simulation.cases -->19<!-- /worldline:value --> cases; 5 match vanilla, others diverge per PIN) and `client-simulation` (<!-- worldline:value variant.b173.stationapi.client-simulation.cases -->35<!-- /worldline:value --> cases; `evidence/b1.7.3/stationapi/{server,client}-simulation/PIN`); headless Mesa EGL driver (`m620-stationapi-testkit-driver`, `b173-stationapi-world-controls-cycle` on `loaders/probes/stationapi`) + TestKit provider in `loaders/stationapi/adapter/` |
| `stationapi+probe` | Beta 1.7.3 native-era first-party StationAPI probe (`loaders/probes/stationapi`): `server-simulation` (<!-- worldline:value variant.b173.stationapi+probe.server-simulation.cases -->2<!-- /worldline:value --> cases: `probe-surfaces`, `probe-c2s`) and `client-simulation` (`probe-surfaces`) |
| `ornithe` | Loader-neutral under Knot with Fabric Loader 0.19.3 and Calamus intermediary gen2, intermediary twin twice: Beta 1.7.3 `server-simulation` (<!-- worldline:value variant.b173.ornithe.server-simulation.cases -->19<!-- /worldline:value -->/<!-- worldline:value variant.b173.ornithe.server-simulation.cases -->19<!-- /worldline:value -->) and `client-simulation` (<!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value -->); 1.2.5 `server-simulation` (<!-- worldline:value variant.125.ornithe.server-simulation.cases -->31<!-- /worldline:value -->/<!-- worldline:value variant.125.ornithe.server-simulation.cases -->31<!-- /worldline:value -->) and headless `client-simulation` (<!-- worldline:value variant.125.ornithe.client-simulation.cases -->26<!-- /worldline:value -->/<!-- worldline:value variant.125.ornithe.client-simulation.cases -->26<!-- /worldline:value -->), each matching frozen vanilla byte-for-byte with 0 divergences |
| `ornithe+probe` | Native era with reproducible first-party Ornithe probes (`loaders/probes/ornithe`): Beta 1.7.3 `server-simulation` (`worldline-probe-ornithe`) and `client-simulation` (`worldline-probe-ornithe-client`), plus 1.2.5 `server-simulation` (`worldline-probe-ornithe-125`), exercising Fabric entrypoints, Mixin hooks, block/item/entity/tile-entity surfaces, workbench crafting, `0xE7` packets, and Beta client HUD chat |

## Known gaps outside the domains

- <!-- worldline:value protocol.b173.replayable -->577<!-- /worldline:value --> of the <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> protocol rows run through `--qualify` (<!-- worldline:value protocol.b173.non_replayable -->0<!-- /worldline:value --> remaining non-replayable).
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.

## Protocol open items

- Receipt: `evidence/b1.7.3/vanilla/protocol/receipt.properties`, <!-- worldline:value protocol.b173.receipt.passed_of_replayed -->461/481<!-- /worldline:value --> at commit <!-- worldline:value protocol.b173.receipt.commit -->d8631fa65<!-- /worldline:value -->, one job. `--qualify` through the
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
  a file under `evidence/b1.7.3/vanilla/protocol/smokes/m31-incremental-world/` or
  `oracles/protocol/scenarios/m31-incremental-world/` selects only that row. The protocol PIN's
  `qualified.commit` stays at `f5d92df4b` until a receipt passes.

## Other open items

- `packets.wire-vs-lockstep-pk-gap` stays a gap for `server-simulation` `pk` lines (counts and
  hashes, not packet ids); Beta 1.7.3 single-client Protocol 14 wire-to-lockstep replay (S2C +
  saved world state, 4/4 official and mapped) is now covered by `packets.wire-replay-b173`.
- The local `stationapi+stonewall` and `stationapi+netherstorage` PINs name scripts and
  descriptors under `local/mods-wave-1/`, which this tree does not have, so they are not rerun.

## Deferred to the next reseal

Finding of the contracts drift check waiting for the Java 8 reseal:

- The b1.7.3 `protocol` PIN still says `jdk=temurin-21.0.12+8` while the other PINs say
  `temurin-21.0.13+9`.
