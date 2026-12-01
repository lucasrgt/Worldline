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

Game `b1.7.3`. The `vanilla` variant has evidence in every domain below; two ModLoaderMP
variants, two StationAPI variants, and two Ornithe variants have `server-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | 26 lockstep cases: idle world, generated inputs, scripted players, Nether, explosions, block physics, mushroom spread, six generated suites, seven multi-player cases (rails, minecart collisions, redstone and pistons, PvP and wolves, boats, fishing and sleep, blocks and containers, Nether edges) and six server-gap cases (difficulty 0 and 1, chunk unload and reload, world edges, a real lightning strike, the BlockPistonMoving window). Cases with an initial time or weather start from a level.dat | Official server JAR, aggregate over the 26 scripts: 2602/3288 methods, 103910/125680 instructions, 9583/12653 branches (simulation branches 7255/8879) | official and mapped match, 2 runs each | Light beyond periodic digests; World 160, BlockPistonBase 59, BlockButton 58 missed simulation branches lead | Lazuli `lockstep.rs` |
| `client-simulation` | 35 client lockstep scripts (client-trace 5: movement, animation, sound, particle and note events, statistics, achievements and settings keys) | Subsystem census: 345 of 391 client and periodic items covered, 42 partial, 4 uncovered | official and mapped match, 2 runs each | The 4 uncovered and 42 partial census items | Lazuli movement oracle |
| `protocol` | 577 frozen server scenarios; 481 replayable by `--qualify protocol` | 481/577 rows replayable | official only | Last receipt (full replayable set, one job): 461/481 match. m643's frozen persisted-morning check is wrong for vanilla; m555 and m457 fail in every replay with the merged Packet51 sub-volumes; m599 needs a second replay to refreeze; m131 and m634 hash live chunk content; the other 14 are mob, random-drop or timing flakes. See the resume notes | Lazuli server tests, external conformance, functional census |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting | JaCoCo optional, not pinned | official and mapped match | Other dimensions' edge cases, structure variety beyond the seeds | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | Fresh, scripted, round-trip and autosave/unload/reload worlds; 21 NBT schemas | Not pinned | official and mapped match | Player inventory variety, more tile entities | Lazuli persistence |
| `rendering` | 172 render-oracle scenes, 831 frames (world, entities, HUD, screens, settings, overlays, renderers, pixel noise), and the `options.txt` round trip | Census renderer items 53/65 covered | official and mapped match, 2 runs each | Pixel-level consumers | None |

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| StationAPI | `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle` refrozen on the first-party probe mod (`mods/probes/stationapi`), running headless on Mesa EGL surfaceless with inline resource/tag reloads |
| `modloadermp` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the ModLoaderMP server overlay, official twin twice (JDK 21, ModLoader's Java 8 reflection emulated in the agent). Five cases equal vanilla; ten differ only by ModLoaderMP's 0xE6 mod-check packet at login; four diverge in the tick of `/time set` (the overlay's `ConsoleCommandHandler` does not shift scheduled ticks). All listed in the PIN |
| `modloadermp+probe` | `server-simulation`, native era: the first-party ModLoaderMP probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, tile entity, entity, item, recipe and 0xE6 packets; official twin twice. Mod-class coverage is not measured |
| `stationapi` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the official server under Knot with StationAPI, intermediary twin twice. Five cases equal vanilla, the others diverge as its PIN lists: the sky world StationAPI adds (at setup), its extra login packet, which overflows the 5120-byte writer buffer and lets every other client play a tick early (tick 3), and its bone meal on grass (`BonemealAPI`, tick 290 of `mp-blocks-containers-world`) |
| `stationapi+probe` | `server-simulation`, native era: the first-party StationAPI probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, block entity, entity, item and 0xFE messages |
| `ornithe` | `server-simulation`, loader-neutral: all nineteen vanilla cases on the official server under Knot with Fabric Loader 0.19.3 and Calamus intermediary gen2, intermediary twin twice. Every case equals frozen vanilla byte-for-byte with no neutral differences or divergences |
| `ornithe+probe` | `server-simulation`, native era: the first-party Ornithe probe (`mods/probes/ornithe`) in one version-3 case (`probe-surfaces`): registry, Mixin worldgen hook, block, block entity, entity tracking, item, workbench recipe crafting and 0xE7 packets |
| ModLoader client, Forge | TestKit providers exist; no variant evidence yet |

## Known gaps outside the domains

- 481 of the 577 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.

## Protocol repair: resume notes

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

## Branch integration: resume notes

- Merged into `claude/worldline-2`: `gemini/game-1.2.5`, `gemini/client-feel`,
  `gemini/render-animation`, `gemini/render-coverage`, `gemini/subsystem-census`,
  `gemini/census-entities`, `gemini/testkit-2`, `gemini/era-delta`, `gemini/lockstep-1.2.5`,
  `gemini/mods-1.2.5`, `gemini/client-coverage` and `gemini/server-coverage` (19 vanilla cases,
  cold-verified 4/4 processes each).
- `gemini/wire-1.2.5` is merged: a per-tick lockstep barrier and a single-JVM dual-client host.
  `WireOracle.java verify` passes twice from a clean `.worldline/wire` in all four modes (b1.7.3
  single and `--multi`, 1.2.5 single and `--multi`). Its 1.2.5 `World.scheduledTickSet`
  `LinkedHashSet` swap was dropped (it changes the TileTicks order a chunk save writes); the
  hashes did not change. The other 1.2.5 JVM hooks are declared in `evidence/1.2.5/vanilla/wire/PIN`.
- `gemini/mods-wave-1` is merged onto main's mod-variant code: local descriptors and PINs under
  `local/`, `baseline-VARIANT`, `modgen-VARIANT-SEED` and knot JaCoCo; main's
  `ServerLockstepModCoverage` and `mod.config.pins` were kept. Verified: `modloadermp+probe`
  `187e57f6`, `stationapi+probe` `564b92e6`, `forge-1.2.5` 7/7.
- `claude/client-perception-stats` (with `claude/client-perception-sound`) is merged: client-trace
  4 and 5, 34 scripts, `ClientLockstep verify` 34/34 at 4/4, `RenderOracle verify` 84 scenes and
  708 frames at 4/4, `SubsystemCensus --verify` passes (70 uncovered).
- `gemini/ornithe-twin` is merged: `ornithe` equals vanilla on all nineteen cases, `ornithe+probe`
  `cf95b36c`, `VerifyArtifacts` 34. The Knot runner change kept `stationapi` 19/19,
  `stationapi+probe` `564b92e6`, `modloadermp` 19/19 and `modloadermp+probe` `187e57f6`.
- `claude/protocol-round-2` is merged: receipt 461/481. The recompile-defect check reports 0 sites
  on this branch. Replayed after the merge with one job: m606, m386, m308, m67, m258, m153, m415,
  m31 and m65, 9/9 pass; the adapter tests pass in the gate.
- `gemini/minecart-boosters` is merged: `mp-minecart-collisions` (`cc7e326d`, 4 processes) in the
  vanilla list only; the loader variants keep nineteen cases. The local-only
  `modloadermp+betatweaks` variant gives `18b31d8c`.
- `claude/client-perception-screens` is merged: `RenderOracle verify` 163 scenes and 822 frames at
  4/4, `options-verify` passes, `ClientLockstep verify` 35/35 at 4/4, census 4 uncovered.
- `gemini/1.2.5-world` is merged without its `World.scheduledTickSet` swap. No 1.2.5 process
  replaces that set any more: it is the game's `HashSet`, its bins do turn into trees
  (`LockstepTickProbe` prints `LOCKSTEP_TICKSET` per twin log; about a third of all adds land in
  a tree bin), and every 1.2.5 lockstep and saves twin runs with `-XX:hashCode=2` so tree-bin ties
  fall the same way in every process. The 1.2.5 lockstep preloads only the overworld, as
  `initWorld` does; the Forge runner follows `DimensionManager.getIDs()` and keeps FML's own
  collections. Refrozen and cold-verified 4/4: 1.2.5 server-simulation 7/7, `forge-1.2.5` 7/7,
  the three local Forge mod variants, saves 8/8 with 28 schemas; terrain 56/56 and 43/43 and Beta
  1.7.3 saves 7/7, server-simulation 20/20 and the StationAPI `nether` and `mp-nether-edges`
  cases (the extra-dimension preload) are unchanged. `CollectionSwapCheck` now rejects
  any harness write that hands a game field another collection type
  (`quality/collection-swaps.properties`, empty).
- The 1.2.5 wire oracle runs without `-XX:hashCode=2`; its frozen hashes match, but a session
  that saves chunks with tree-bin ties would depend on identity hashes.
- `gemini/cross-jdk` is not merged: it compiles the oracle drivers with `--release 8`, and the
  merged render code (records, pattern `instanceof`, switch arrows) does not compile for Java 8.
  It needs a rebase onto this branch with a Java 8 port of the render twins.
- `claude/fix-fp-assoc`: the patched Fernflower also keeps the parentheses of float and double
  `a + (b + c)` and `a * (b * c)` (`tools/toolchains/fernflower-fp-assoc.patch`). All four
  workspaces were rebuilt with it on 2026-12-01; the old ones are
  `local/workspaces/b1.7.3.fernflower-fp-nan-20261201` and
  `local/workspaces/1.2.5.fernflower-1.0.0-20261201`. FP arithmetic sites 13 to 0, 1.2.5 NaN
  flips 197 to 0, b1.7.3 NaN flips still 0. Frozen hashes unchanged at 4/4: server-simulation
  26/26 and 1.2.5 7/7, client-simulation 35/35, worldgen 56/56 and 1.2.5 43/43, saves 7/7 and
  1.2.5 8/8, rendering 172 scenes and 831 frames.
- `verify-modloadermp` and `verify-stationapi` run the nineteen cases their manifest
  `server-simulation.cases` list names. ModLoaderMP adds no new kind of difference on the seven
  server-coverage cases (six `pk`-only, `mp-boats-fishing-sleep` at its `/time set`, tick 314).
  Under StationAPI, `generated-17320110900` diverges at a workbench grid click (tick 227, like
  `players-actions`), `mp-blocks-containers-world` at a furnace that never lights (tick 44) and
  `mp-nether-edges` at setup (the sky world; since the level.dat start, in tick 7);
  `block-physics` diverged in tick 202. All four non-sky divergences traced to the oracle twins
  skipping `StatList.init()` (`MinecraftServer.main` offset 0) before `stationapi_loadData`,
  leaving `BlockTags`/`ItemTags` empty. The twins now make the call: those
  four are gone, `block-physics` equals vanilla, and the genuine StationAPI `BonemealAPI`
  grass-bonemeal difference remains (see `docs/reference/stationapi-divergences.md`).

## Server setup fixes: resume notes

- `gemini/server-gaps` is merged: seven vanilla server-gap cases, cold-verified 27/27 at 4
  processes with the 20 earlier hashes unchanged and no collection-type swap. Three of its
  inputs reached states a Beta 1.7.3 server never has and are reworked: the `difficulty` key
  (b1.7.3 `initWorld` sets `difficultySetting` to `spawn-monsters ? 1 : 0`, so
  `mp-difficulty-hard` is gone and `mp-difficulty-peaceful` runs with mobs off), the
  `chunk-unload` and `chunk-load` ops (they unloaded a chunk players stood in;
  `mp-chunk-reload` now flies both players away and back), and the lightning case (new seed
  search under a level.dat storm; at difficulty 1 the bolt lights no fire).
- Initial time, rain and thunder come from a level.dat written before the worlds are built, as
  on a server that loads an existing world: rain and thunder strengths start at 1, skylight
  uses the real time and no spawn search runs. Such scripts name the level.dat spawn.
- Packets queued after `networkShutdown` no longer reach the client, and the `use` world input
  leaves its stack consumed.
- Refrozen: Beta 1.7.3 server-simulation 20 of 26 cases (4 processes each), 1.2.5 5 of 7,
  `modloadermp`, `ornithe` and `stationapi` 13 of 19 each, `forge-1.2.5` 5 of 7, and the local
  variants `modloadermp+betatweaks` (`406efdc7`, was `18b31d8c`) and the three Forge mod
  generated cases (the `*-surfaces` cases are unchanged). The probe variants verify unchanged.
  ModLoaderMP, Ornithe and Forge findings do not move; under StationAPI
  `generated-17320110804` now diverges in tick 4 and `mp-nether-edges` in tick 7 instead of
  at setup.
- The Beta 1.7.3 writer thread was still modelled as always awake here; see the writer schedule
  notes below.
- Saves: `server.properties` spawn settings are read as `initWorld` reads them, the scripted
  `time set` shifts pending ticks in every world as the console command does, and `save-all` and
  `stop` run inside a `doTick`.

## Network writer schedule and saves tick: resume notes

- `claude/fix-lockstep-writer`: the server lockstep's socketless `NetworkManager` keeps the data
  and chunk-data queues, `sendPacket` with its 50-call warm-up, the send-queue byte count and the
  5120-byte buffer, and runs the writer loop on `NetworkWriterSchedule`, the class the wire
  oracle's `WireWriterModel` now runs too (audit SL-04). A Beta 1.7.3 packet reaches the client
  one tick after it was queued unless the buffer overflows, `getNumChunkDataPackets` counts the
  queued chunk packets, and a 1.2.5 writer loops 25 times after each tick. Wire verify is
  unchanged in all four modes.
- Beta 1.7.3 scripts with clients were retimed by `LockstepRetime` (the generators apply it),
  since scripts written for the immediate send ran inputs before their client was playing or
  knew its window: coverage over the 26 scripts went from 2559 methods and 9142 branches without
  the retime to 2602/3288 methods, 103910/125680 instructions and 9583/12653 branches with it
  (2592, 104443 and 9633 before the schedule). `mp-thunder-lightning` needed a new seed search
  (`rand-seed 17320111690`, bolt at tick 86). 1.2.5 coverage is unchanged.
- Loader findings after the refreeze: ModLoaderMP keeps its five equal, ten `pk`-only and four
  `/time set` cases, the four ticks moving with the retime (216 -> 382, 133 -> 197, 103 -> 149,
  314 -> 438). Ornithe equals vanilla on all nineteen. Under StationAPI the extra login packet
  pushes the login drain past the 5120-byte buffer, which delivers `Packet1Login` a tick early:
  the six `pk`-only cases and the crafting, furnace and late sky-world divergences now all first
  diverge in tick 3, so the first-divergence check no longer sees those three causes. The sky
  world at setup and block-physics in tick 202 do not move. Forge 1.2.5 still diverges at setup
  in all seven cases.
- Saves (audit SV-04): `save-all` and `stop` are queued with `addCommand` and run by the next
  `doTick`, as on a dedicated server. The 1.2.5 round-trip diffs then hold 19,190 lines (18,684 of
  them `TileTicks[].t`), so the commit holds a `saves-roundtrip-diff-summary 1` with the whole
  diff's SHA-256 and the whole diff stays in `local/evidence/1.2.5/vanilla/saves/`.
- Local variants refrozen under `local/evidence/`: `modloadermp+betatweaks` `54802d07` (its script
  rebuilt from the retimed vanilla `mp-minecart-collisions` with its loader and mod lines), and
  the six Forge mod cases, `*-surfaces` included (1.2.5 order inside a tick). The
  `stationapi+stonewall` and `stationapi+netherstorage` PINs name scripts and descriptors under
  `local/mods-wave-1/`, which this tree does not have, so they were not run.
- `packets.wire-vs-lockstep-pk-gap` stays a gap: no lockstep script replays a wire session, and
  `pk` carries counts and hashes, not packet ids.
