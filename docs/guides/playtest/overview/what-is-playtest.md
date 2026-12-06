---
title: How Playtest works
description: What happens between ./gradlew playtest and a pass or a failure, the two ways to write a test, and why the same test gives the same result on every machine.
status: draft
since: 2.0
order: 1
---

# How Playtest works

Playtest runs your tests on the official Minecraft Beta 1.7.3 game, without a window, and moves the game one tick at
a time. When a test fails, it reports the tick, the block or the value where the game disagreed with you.

## Who it's for

- **Mod authors** who want to check that a mod does what it should and leaves vanilla behaviour alone, on ModLoader,
  ModLoaderMP, Forge or StationAPI.
- **Modpack maintainers** who want to know whether a set of mods still works once combined.
- **Server and client authors** who want their own game to behave like the official one, checked with
  [vanilla behaviours](../../../reference/playtest/vanilla-behaviours/index.md).

## Two ways to write a test

| | Java spec | Scenario |
| --- | --- | --- |
| File | A class in `src/playtest/java/` that extends `PlaytestSpec` | A `.scenario` text file in `src/playtest/scenarios/` |
| Inputs | Calls on `ctx`, between ticks | `@` lines, each on a fixed tick |
| Checks | `expect(...)`, with waits such as `.within(n)` | `observe` lines after the last tick, or a snapshot |
| Best for | Logic, waits, screens and values only Java can compute | Short, fixed sequences anyone can read |

Both run with `./gradlew playtest`, in the same run and the same report. Start with
[your first test](../getting-started/first-spec.md) or [your first scenario](../getting-started/first-scenario.md).

## From a test to a result

```text
test ──▶ fresh world ──▶ inputs ──▶ ticks ──▶ checks ──▶ report
         seed, fixture,   ctx calls     the game     expect,       terminal,
         environment      or @ lines    moves        observe       JUnit, HTML
```

- **Fresh world.** Each test starts a new game from its [seed](../cases-and-fixtures/case-anatomy.md#seeds), with
  its fixture placed and its environment applied. Nothing from the test before is left.
- **Inputs.** What happens to the game: blocks placed, items dropped, players moving, keys pressed. Each one lands on a
  known tick.
- **Ticks.** The game moves only when the test ticks it. There is no clock running on its own.
- **Checks.** Your expectations, read from the game between ticks.
- **Report.** The first check that failed, with the tick, the seed and the files the test left in `build/playtest/`.
  See [reading results](../reports/reading-results.md).

## Why a result can be trusted

The game is the official Beta 1.7.3, the one players run, with your mod loaded by its real loader. Playtest
downloads it from Mojang and checks it by hash, so every machine runs the same files.

The same test gives the same result on every run and every machine. Playtest seeds every random number, runs the game
on the test's thread and gives each test a fresh game. When your mod breaks that, for example by reading the wall
clock, Playtest stops the run and names the call instead of letting a test pass by luck. See
[determinism](../workflow/determinism.md).

## Next

- [Runtimes](runtimes.md): which game each runtime starts and what a test can do there.
- [Write your first test](../getting-started/first-spec.md)
