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
| `evidence/` | The manifest and one PIN per (variant, domain); new evidence files |
| `evidence/b1.7.3/vanilla/protocol/smokes/` | Frozen scenario descriptors and their sources, read by Lazuli and the census |
| `census/functional/` | Claims per block and entity, each tied to a smoke |
| `tools/harness/` | The gate (`Gate.java`), the PIN checker, the consumer contract check |
| `oracles/server-simulation/`, `terrain/`, `saves/` | The server-simulation, worldgen and saves recorders and their evidence |
| `oracles/protocol/runners/` | Scenario runners for the frozen smokes |
| `loaders/tools/` | Legacy loader workspace builders for the ModLoader and Forge TestKit providers |
| `adapters/` | Game drivers: `b173-client`, `b173-server`, `modloader-forge`, `stationapi` |
| `modules/` | Worldline's own Java libraries, built in the order of `gate/architecture/layers.properties` |
| `testkit/` | The TestKit product: release descriptors, packaging, Gradle plugin, examples |
| `artifacts/` | Hash descriptors of the official JARs and toolchains |
| `mappings/` | Mapping descriptors and semantic mapping sets |
| `gate/quality/` | Shrink-only ratchets and reviewed allowances |
| `docs/` | Reference, concepts, guides, status and the 1.x archive |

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
are locked entry by entry in `testkit/release/testkit-artifacts.lock`.
