---
title: Status
description: What each (variant, domain) entry covers today, its twin status, and what is missing.
status: stable
since: 2.0
---

# Status

Game `b1.7.3`. The `vanilla` variant has evidence in every domain below; two ModLoaderMP
variants, two StationAPI variants, and two Ornithe variants have `server-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | `world-only` (100 ticks, idle player, spawn preload) and `generated-inputs` | Official server JAR: 1293/3288 methods, 49124/125677 instructions, 3654/12653 branches (best case) | official and mapped match, 2 runs each | Nether, real player packets, light beyond periodic digests; `generated-inputs` trace is not published | Lazuli `lockstep.rs` |
| `client-simulation` | One controlled client tick with movement trace | Not measured | official and mapped match | Multi-tick traces, GUI, input variety | Lazuli movement oracle |
| `protocol` | 577 frozen server scenarios; 481 replayable by `--qualify protocol` | 481/577 rows replayable | official only | Last receipt (full replayable set, two jobs): 438/481 match. A sequential rerun of the 43 failures passed 14 (flaky under load). The other 29 fail twice: m23, m28 to m31 and m66 print spawn- or entity-dependent signals that no single frozen value can match; m112's lighting hashes differ; m65 has a contract-text signal that Lazuli parses; m258 to m266 (eating) lose the connection while waiting for health; m153, m333 and m397 never see the dispenser placed; m317, m361 and m365 differ in signature; m386, m451, m570, m606, m643 and m67 fail their own checks | Lazuli server tests, external conformance, functional census |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting | JaCoCo optional, not pinned | official and mapped match | Other dimensions' edge cases, structure variety beyond the seeds | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | Fresh, scripted, round-trip and autosave/unload/reload worlds; 17 NBT schemas | Not pinned | official and mapped match | Player inventory variety, more tile entities | Lazuli persistence |
| `rendering` | Nothing | None | None | Everything | None |

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| StationAPI | `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle` refrozen on the first-party probe mod (`mods/probes/stationapi`), running headless on Mesa EGL surfaceless with inline resource/tag reloads |
| `modloadermp` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the ModLoaderMP server overlay, official twin twice (JDK 21, ModLoader's Java 8 reflection emulated in the agent). Five cases equal vanilla; ten differ only by ModLoaderMP's 0xE6 mod-check packet at login; four diverge in the tick of `/time set` (the overlay's `ConsoleCommandHandler` does not shift scheduled ticks). All listed in the PIN |
| `modloadermp+probe` | `server-simulation`, native era: the first-party ModLoaderMP probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, tile entity, entity, item, recipe and 0xE6 packets; official twin twice. Mod-class coverage is not measured |
| `stationapi` | `server-simulation`, loader-neutral: the nineteen vanilla cases on the official server under Knot with StationAPI, intermediary twin twice. Four cases equal vanilla, the others differ as its PIN lists (one more login packet, the sky world StationAPI adds, two crafting divergences, a furnace that never lights, a block-physics divergence in tick 202) |
| `stationapi+probe` | `server-simulation`, native era: the first-party StationAPI probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, block entity, entity, item and 0xFE messages |
| `ornithe` | `server-simulation`, loader-neutral: all nineteen vanilla cases on the official server under Knot with Fabric Loader 0.19.3 and Calamus intermediary gen2, intermediary twin twice. Every case equals frozen vanilla byte-for-byte with no neutral differences or divergences |
| `ornithe+probe` | `server-simulation`, native era: the first-party Ornithe probe (`mods/probes/ornithe`) in one version-3 case (`probe-surfaces`): registry, Mixin worldgen hook, block, block entity, entity tracking, item, workbench recipe crafting and 0xE7 packets |
| ModLoader client, Forge | TestKit providers exist; no variant evidence yet |

## Known gaps outside the domains

- 481 of the 577 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.

## Protocol repair: resume notes

- Receipt: `evidence/b1.7.3/vanilla/protocol/receipt.properties`, 438/481 at `e461fb029`. The per-row
  report is not committed; rerun with `WORLDLINE_EXTERNAL_JOBS=2 java -Xmx1g tools/harness/Gate.java
  --qualify protocol` (about 2 h 15 min) or select rows with `WORLDLINE_QUALIFY_ONLY`.
- Signals that are contract text and that the official JAR reproduces in a stable form were
  refrozen (m21, m27, m58, m60 to m64 and m67). m31 and m66 print spawn- or entity-id-dependent
  values (three replays, three values), so no single value can be frozen; the scenario must observe
  something stable first. m65's signal is contract text that Lazuli
  (`crates/lazuli-vanilla/tests/inventory_clicks.rs`) parses for `armor` and `window`; refreezing it
  needs a paired Lazuli change.
- m571, m343 and m594: a live client never receives the outcome block change that the saved region
  holds (see the determinism guide). Find why before converting their fixed windows.
- m606 times out at the default 300 s child timeout with an 8,000-poll bound. With a 900 s child
  timeout it instead ran all 8,000 polls without seeing the fire spread, the same symptom as m343
  and m594. The likely cause is in the client's block cache (multi-block or partial-chunk updates
  for fire); check `B173PlayInbound`/the world cache against Packet52 and partial Packet51 first.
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
- `gemini/cross-jdk` is not merged: it compiles the oracle drivers with `--release 8`, and the
  merged render code (records, pattern `instanceof`, switch arrows) does not compile for Java 8.
  It needs a rebase onto this branch with a Java 8 port of the render twins.
- `verify-modloadermp` and `verify-stationapi` run the nineteen cases their manifest
  `server-simulation.cases` list names. ModLoaderMP adds no new kind of difference on the seven
  server-coverage cases (six `pk`-only, `mp-boats-fishing-sleep` at its `/time set`, tick 314).
  Under StationAPI, `generated-17320110900` diverges at a workbench grid click (tick 227, like
  `players-actions`), `mp-blocks-containers-world` at a furnace that never lights (tick 44) and
  `mp-nether-edges` at setup (the sky world); `block-physics` diverges in tick 202. These causes
  are open.
