---
title: Architecture
description: How the repository is laid out and how evidence flows from the official JAR to a consumer.
status: stable
since: 2.0
---

# Architecture

## Flow

```text
official JAR + input ──► recorder (official twin) ──┐
                                                    ├──► compare ──► frozen evidence ──► PIN
mapped build + input ──► recorder (mapped twin)  ───┘                         │
                                                                              ▼
                                                         consumers (Lazuli, TestKit users)
```

A recorder runs the game headless with seeded randomness, no wall clock and no worker threads,
and writes the observable state. Evidence is frozen only when every twin run matches. The PIN binds
the evidence hash to the official JAR hashes, and the default gate checks it on every commit.

## Layout

| Path | Owns |
| --- | --- |
| `evidence/` | The manifest, one PIN per (game, variant, domain) and every frozen evidence file, under `evidence/<game>/<variant>/<domain>/` |
| `evidence/b1.7.3/vanilla/protocol/smokes/` | Frozen scenario descriptors and recorded data (`smoke.properties`, `MAP.md`, traces), read by Lazuli and the census |
| `oracles/` | The recorders, one folder per domain slug, and `oracles/harness/` (shared twin, slot and receipt support) |
| `oracles/protocol/runners/` | Scenario runners for the frozen smokes |
| `oracles/protocol/scenarios/<id>/` | Java sources and build inputs of each smoke scenario (`src/`, `oracle-src/`, `mod-src/` ...) |
| `games/<game>/` | Official JAR and RetroMCP descriptors (`artifacts/`), mappings and game drivers (`adapters/`) |
| `loaders/` | Loader descriptors, the ModLoader/Forge and StationAPI drivers, probe mods and loader tools |
| `census/` | Functional, subsystem, run-loop, unreachable, mod-surface and era-delta census tables and tools |
| `platform/` | Worldline's own Java libraries, built in the order of `gate/architecture/layers.properties` |
| `playtest/` | The TestKit product: release descriptors, packaging, Gradle plugin, examples |
| `gate/` | The gate (`gate/Gate.java`), PIN checker, checks, `gate/architecture/` policies and `gate/quality/` ratchets |
| `toolchains/` | RetroMCP and patched Fernflower bootstrap, toolchain descriptors, JAR and mapping acquisition |
| `contracts/` | Cross-project formats, the hook surface and their tools |
| `docs/` | Reference, concepts, guides, status and the 1.x archive |
| `tools/harness/Gate.java`, `tools/smoke/ClientCycle.java` | One-line stubs: frozen evidence names these paths |

## Rules the gate enforces

- Every path, smoke and key a consumer reads still exists
  ([oracle interface](../reference/oracle-interface.md)).
- Every PIN matches its evidence and the official JAR descriptors.
- Per-file size limits: 250 code lines for products, 300 for harness and verification, 150 for
  adapters.
- Modules depend only on modules declared before them in `layers.properties`.
- Each package has one owner in `gate/architecture/responsibilities.properties`.
- Ratchets in `gate/quality/` never grow.
- No tracked binaries.

## TestKit

TestKit is the test SDK over the oracle. One scenario API runs against the official JAR (with or
without a mod) or against Lazuli through its bridge, and compares the two. Its release artifacts
are locked entry by entry in `playtest/release/playtest-artifacts.lock`.
