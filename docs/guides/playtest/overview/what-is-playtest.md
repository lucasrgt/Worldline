---
title: What Playtest is
description: Playtest runs your tests against the official Minecraft Beta 1.7.3 game and tells you the first tick where your expectation and the game disagree.
status: stable
since: 2.0
order: 1
---

# What Playtest is

Playtest is the test kit of Worldline. You write a test once, Playtest runs it on a real,
controlled Minecraft Beta 1.7.3, and it reports the first tick, block, packet or frame where the
result differs from what you expected.

It is for three kinds of work:

- **Mod authors** who want to check that a mod does what it should and leaves vanilla behavior
  alone, on ModLoader, ModLoaderMP, Forge or StationAPI.
- **Pack maintainers** who want to know whether a set of mods still behaves once combined.
- **Reimplementers** (Lazuli and other servers or clients) who want to replay a recorded case on
  their own code and see the first divergence from the official game.

## Two ways to write a test

| | Java specs | Scenarios |
| --- | --- | --- |
| File | A class that extends `PlaytestSpec` | A `worldline-scenario 2` text file |
| Runs with | `worldline test run` | `worldline playtest run` |
| The game | One fresh runtime per test, driven tick by tick from Java | One recorder run of an evidence domain |
| You assert | Any Java value: blocks, player, UI tree, snapshots | Observations on the recorded trace, or a diff against a candidate |
| Best for | Unit-style checks of your mod's logic and UI | Comparing a whole run with the official game or another implementation |

Both run headless. Neither opens a window.

## The mental model

```text
case ──▶ fixture ──▶ inputs ──▶ game ticks ──▶ trace ──▶ assertion ──▶ report
         seed, world   steps, @ lines   official or       per tick     expect / observe   console, JSON,
         mod, variant                   controlled game                                  JUnit, artifacts
```

- A **case** is one test or one scenario. It names everything the run needs.
- The **fixture** is the start state: seed, world directory, mod and loader variant.
- **Inputs** are what happens to the game: block writes, player packets, key presses, UI clicks,
  each on a known tick.
- The **game** is real: the official JAR, or a controlled client that Worldline proves equal to
  it. Time only moves when the case ticks it.
- The **trace** records the state after each tick. Same case, same trace: a run is deterministic.
- The **assertion** compares the trace, or values read from the game, with what you expect.
- The **report** names the first divergent tick and field, the seed, and the files to attach to a
  bug report.

## What makes a result trustworthy

Worldline treats the official JARs as the oracle. A trace becomes evidence only when the
untouched official JAR and a RetroMCP recompile of it agree on every run (see
[twins](../../../concepts/twins.md)). Playtest uses the same machinery, so when a case passes,
it passed on the game players actually run, and when two runs of a case differ, Playtest fails
the case instead of picking one.

## Next

- [Runtimes](runtimes.md): which game each runtime starts and what a test can do there.
- [Getting started](../getting-started/first-spec.md): your first passing test.
