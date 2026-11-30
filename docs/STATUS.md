---
title: Status
description: What each (variant, domain) entry covers today, its twin status, and what is missing.
status: stable
since: 2.0
---

# Status

Game `b1.7.3`. Only the `vanilla` variant has evidence so far.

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
| ModLoader, Forge | TestKit providers exist; no variant evidence yet |

## Known gaps outside the domains

- 491 of the 587 protocol rows run through `--qualify`; the other 96 use runners it cannot drive.
- Smokes `m26-native-multiplayer`, `m32-remote-terrain-render` and `m33-chunk-traversal` are
  cited by the network semantics catalog and wait for a replacement before removal.
