---
title: Status
description: What each (variant, domain) entry covers today, its twin status, and what is missing.
status: stable
since: 2.0
---

# Status

Game `b1.7.3`. The `vanilla` variant has evidence in every domain below; two ModLoaderMP
variants and two StationAPI variants have `server-simulation` evidence.

| Domain | Covered | Coverage | Twins | Missing | Consumers |
| --- | --- | --- | --- | --- | --- |
| `server-simulation` | `world-only` (100 ticks, idle player, spawn preload) and `generated-inputs` | Official server JAR: 1293/3288 methods, 49124/125677 instructions, 3654/12653 branches (best case) | official and mapped match, 2 runs each | Nether, real player packets, light beyond periodic digests; `generated-inputs` trace is not published | Lazuli `lockstep.rs` |
| `client-simulation` | One controlled client tick with movement trace | Not measured | official and mapped match | Multi-tick traces, GUI, input variety | Lazuli movement oracle |
| `protocol` | 587 frozen server scenarios; 491 replayable by `--qualify protocol` | 491/587 rows replayable | official only | Last receipt: a 31-row subset, 5 match. The failures are 1.x scenarios whose sources no longer compile or whose runtime products moved after they were frozen; they need repair before the suite can pass | Lazuli server tests, external conformance, functional census |
| `worldgen` | 9x9 chunks for six seeds, Overworld and Nether, generation, population and lighting | JaCoCo optional, not pinned | official and mapped match | Other dimensions' edge cases, structure variety beyond the seeds | Lazuli worldgen tests (`m111`, `m121` cross-check) |
| `saves` | Fresh, scripted, round-trip and autosave/unload/reload worlds; 17 NBT schemas | Not pinned | official and mapped match | Player inventory variety, more tile entities | Lazuli persistence |
| `rendering` | Nothing | None | None | Everything | None |

## Variants

| Variant | State |
| --- | --- |
| `vanilla` | Evidence above |
| StationAPI | `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle` refrozen on the first-party probe mod (`mods/probes/stationapi`), running headless on Mesa EGL surfaceless with inline resource/tag reloads |
| `modloadermp` | `server-simulation`, loader-neutral: the nine vanilla cases on the ModLoaderMP server overlay, official twin twice (JDK 21, ModLoader's Java 8 reflection emulated in the agent). Two cases equal vanilla; four differ only by ModLoaderMP's 0xE6 mod-check packet at login; three diverge in the tick of `/time set` (the overlay's `ConsoleCommandHandler` does not shift scheduled ticks). All listed in the PIN |
| `modloadermp+probe` | `server-simulation`, native era: the first-party ModLoaderMP probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, tile entity, entity, item, recipe and 0xE6 packets; official twin twice. Mod-class coverage is not measured |
| `stationapi` | `server-simulation`, loader-neutral: the nine vanilla cases on the official server under Knot with StationAPI, intermediary twin twice. Two cases equal vanilla, the others differ as its PIN lists (one more login packet, the sky world StationAPI adds, a crafting divergence) |
| `stationapi+probe` | `server-simulation`, native era: the first-party StationAPI probe in one version-3 case (`probe-surfaces`): registry, worldgen hook, block, block entity, entity, item and 0xFE messages |
| ModLoader client, Forge | TestKit providers exist; no variant evidence yet |

## Known gaps outside the domains

- 491 of the 587 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.
