---
title: Runtimes
description: Which game each Playtest runtime starts, what a test can read and change there, and what it needs on disk.
status: stable
since: 2.0
order: 2
---

# Runtimes

A runtime is the game a Java spec runs against. You pick one with `--provider`. Scenarios do not
use runtimes; they run the recorder of their evidence domain.

## At a glance

| Runtime id | Game | Your mod | Reads | Writes | UI |
| --- | --- | --- | --- | --- | --- |
| none (`--no-runtime`) | no game | no | no | no | no |
| `b1.7.3` | Controlled b1.7.3 client, in the test JVM | a Worldline mod JAR | world, player, entities | blocks, hotbar slot | inventory tree, mod screens |
| `modloader-b1.7.3` | ModLoader client, own Java 8 process | the first-party probe only | time, player, pose | no | no |
| `forge-b1.7.3` | Forge 1.0.6 client, own Java 8 process | the first-party probe only | time, player, pose | no | no |
| `stationapi-b1.7.3` | Official server and a StationAPI client, two processes | the first-party probe only | time, player, pose | no | no |
| `b1.7.3-server-*` | Official server, one fixture each | no | the fixture's observations | the fixture's actions | no |

Every attempt opens a fresh runtime and closes it after the test. Attempts never share a game,
and a file lock (`--runtime-lock`) keeps one runtime open at a time on the machine.

## No runtime

```bash
worldline test run build/spec-classes --no-runtime
```

The spec runs without a game. Use it for logic that does not need Minecraft, for snapshot
checks, and to try the runner. Tests that call `context.tick()`, `context.block(...)` or
`context.player()` fail with `test did not configure a runtime provider`.

## b1.7.3

The default provider, `worldline.b173.B173TestRuntimeProvider`. It boots the Beta 1.7.3 client
headless inside the test JVM, generates a fresh in-memory world from the seed (the spawn chunks
from -2 to 2 in each direction, the player at 8.5, 66, 8.5), and steps it one tick per
`context.tick()`. Nothing is read from or written to disk; `--world` only names the world. The client is the RetroMCP-mapped build that the `controlled-client-tick` smoke
proves equal to the hash-pinned official JAR, tick by tick.

- Reads: `context.block`, `context.player()`, `context.runtime().world().entities()`, world time.
- Writes: `context.setBlock` for promoted selectors, and `runtime().world().setBlock` for any
  `BlockState`; `player().selectHotbarSlot(n)`.
- UI: `context.ui()` exposes the vanilla inventory tree, and the screens of a mod UI library
  that implements the [foreign UI contract](../scripts-and-inputs/driving-a-ui.md).
- Mods: `--mod` loads a JAR with a `META-INF/worldline-mod.properties` descriptor whose
  entrypoint implements `worldline.b173.B173Mod`. It does not load ModLoader or Forge mods.

It needs the classes the `controlled-client-tick` smoke builds under
`.worldline/smokes/controlled-client-tick/` and the RetroMCP workspace in
`local/workspaces/b1.7.3/`; [run a spec on the game](../getting-started/first-game-run.md) lists the
classpath.

## modloader-b1.7.3 and forge-b1.7.3

`worldline.modloader.testkit.ModLoaderTestRuntimeProvider` and `ForgeTestRuntimeProvider`. Each
attempt starts one prepared Java 8 single-player client with the loader and the first-party
probe, and drives it over a loopback socket, one world tick per command.

- Reads: lifecycle state, world time, player name, health, selected slot and position.
- Writes, UI and multiplayer: not available.
- `--overlay` draws a progress HUD in the client's frame.

Prepare the clients once, with Java 8 and the loader archives:

```bash
java loaders/tools/LegacyProfilerQualificationLauncher.java --prepare-playtest-all \
  local/workspaces/b1.7.3 /path/to/loader-zips /path/to/java8
```

The runner then needs the system properties `worldline.legacy.modloader.workspace` or
`worldline.legacy.forge.workspace` (the prepared client) and `worldline.legacy.java8Home`;
`worldline.legacy.timeoutSeconds` (default 180) bounds each command. See
`loaders/modloader-forge/adapter/README.md`.

## stationapi-b1.7.3

`worldline.stationapi.StationApiTestRuntimeProvider`. Each attempt starts a fresh official
dedicated server and a fresh headless Fabric and StationAPI client with the first-party probe
mod, waits for login, pose and chunks, then gates the client one tick per command.

- Reads: lifecycle state, world time, player name, health, selected slot and position.
- Writes and UI: not available.

Its settings are system properties under `worldline.stationapi.*` (project, Gradle, server and
client JARs, the Mesa library and the agent JARs) that
`oracles/protocol/runners/M620StationapiPlaytestDriverCycle.java` builds and passes. Use that cycle as the
recipe.

## b1.7.3-server providers

`b1.7.3-server-lifecycle`, `-collision`, `-light`, `-state-domain`, `-fluid-dynamics` and
`-mushroom-random-tick` run the official dedicated server on one fixed fixture each. Worldline
uses them for its block conformance specs. They require the fixture's seed and refuse `--mod`.

## Choosing

- To test your mod's own logic with world writes and UI, write a Worldline mod entrypoint and use
  `b1.7.3`.
- To test a real ModLoader, ModLoaderMP, StationAPI, Ornithe or Forge mod archive, use a loader
  variant of the server recorder; see [testing your mod](../testing-your-mod/loader-variants.md).
- To compare a whole run with another implementation, use a [scenario](../getting-started/first-scenario.md).
