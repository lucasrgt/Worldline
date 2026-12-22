---
title: Running the oracle
description: Set up the official JARs and run the gate and the domain recorders locally.
status: stable
since: 2.0
---

# Running the oracle

## Requirements

- JDK 21 (CI uses Temurin 21.0.12+8).
- `tokei` on `PATH` for the size budgets (version in `gate/quality/tokei-pins.properties`).
- For anything that runs Minecraft: the official JARs at `local/artifacts/minecraft-b1.7.3-client.jar`
  and `local/artifacts/minecraft-b1.7.3-server.jar`, the RetroMCP toolchain pinned in
  `toolchains/artifacts/retromcp.properties`, and the mapped workspace in `local/workspaces/b1.7.3`.
  `local/` is ignored by git.

## Static gate

```text
java gate/Gate.java
```

It needs no JARs and never starts the game. Run it before every commit; the `pre-push` hook runs
it for you after `java gate/Gate.java install-hooks`, unless the same tree just passed
([what the gate does not repeat](../reference/gate.md#what-the-gate-does-not-repeat)).

## Runtime checks

```text
java gate/Gate.java --runtime
```

verifies the local JARs, mappings and toolchain against their descriptors.

## Recorders

Each recorder runs its twins and compares them against the frozen evidence:

```text
java gate/Gate.java --server-lockstep verify
java oracles/worldgen/TerrainOracle.java verify
java oracles/saves/SavesOracle.java verify
java gate/Gate.java --qualify protocol
```

Give each game JVM a bounded heap and keep at most two game processes running at once on a
workstation: set `WORLDLINE_EXTERNAL_JOBS=2` or lower for `--qualify`.
