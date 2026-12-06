---
title: Mod tiers
description: How a third-party mod earns the verified, surface-covered or unverified tier, which machine behaviours a verified mod must cover, and name-free counts of the current local tier table.
status: draft
since: 2.0
---

# Mod tiers

Every third-party mod the census or a variant has seen gets one tier. The per-mod table names mods,
so it stays in the ignored `local/reports/mod-tiers.tsv`, beside `local/reports/mod-machine-coverage.tsv`
and the local evidence it cites. This page holds only counts.

## Tiers

| Tier | A mod earns it when |
| --- | --- |
| `verified` | a native-era variant PIN binds the mod's archive digest, every case is frozen on the official twin (two processes agree at freeze, two more agree on a cold verify) and the scenarios cover every machine behaviour below that the mod has |
| `surface-covered` | the mod-surface census saw it and every vanilla surface it touches has evidence, but no variant covers its machine behaviour |
| `unverified` | anything else |

The [Doctor](pack-doctor.md) reports the same three tiers for a pack.

## Machine behaviour a verified mod must cover

A column the mod has must be covered; a column the mod does not have is not applicable. The local
coverage table marks each mod and column `covered`, `n/a` or `missing` with the reason.

| Column | Scenarios |
| --- | --- |
| multiblock | build in the right order and a wrong one, form, break one part while running (unform, keep contents, drop), rebuild |
| activation | redstone on and off, pulses, engines or power starting and stopping, out of fuel or energy, full output, recovery |
| extraction-insertion | pipes, tubes and wooden-pipe extraction on every face, sided inventories, liquids in and out of tanks, energy in and out with overvoltage, explosions and cable loss |
| processing | a whole recipe cycle with timing, byproducts and seeded chances, and a stack-limit stall |
| persistence | save and reload mid-process, chunk unload and reload with the machine running (including a chunk border), a world restart with a formed multiblock |
| interaction | open the GUI, take and insert by hand, shift-click, the container closing when the block breaks |
| mp | two players at one machine (both GUIs, concurrent extraction), and the server and client halves where a pair exists |

The scenarios of the current wave are surface sweeps: every registered block placed on a support,
activated and dug, every item given and used, every entity spawned and hit, the generated worldgen
and fuzz inputs, and the saves. They freeze a mod's registration and idle-world behaviour, but
script none of the machine columns, so a mod that has machines stays below `verified` until those
scenarios exist.

## Current counts

Counts of the local table on the day of the wave; they are not checked by the gate.

| Era | Archives in a frozen variant | `verified` | `surface-covered` | `unverified` |
| --- | ---: | ---: | ---: | ---: |
| Beta 1.7.3 | 34 | 0 | 376 | 116 |
| 1.2.5 | 30 | 1 | 68 | 44 |

Combinations frozen together (two processes at freeze, two more on a cold verify): one Beta 1.7.3 ModLoaderMP pair, one Beta 1.7.3 StationAPI group of nineteen archives, and two 1.2.5 client sets of four and eight mods. Four conflicts became local repro cases that fail the same way in two runs; a fifth, seen only in a larger group, is kept as run logs.

## Where the scenarios live

- Beta 1.7.3 server variants: `oracles/server-simulation/mod-scripts/b1.7.3/<variant>/`, frozen with
  `Gate.java --server-lockstep freeze-<variant>`.
- 1.2.5 client variants (client-only archives run where they ran in their era, in singleplayer):
  `oracles/client-simulation/mod-scripts/1.2.5/<variant>/`, frozen with
  `ClientLockstep.java freeze-<variant> --game 1.2.5`.
- Descriptors: `artifacts/mods/`. PINs, traces, hazards, conflict repros and reports: `local/`.
