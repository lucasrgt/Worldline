---
title: Your first scenario
description: Write a scenario file that places your mod's blocks on set ticks and checks the world afterwards, run it with your specs, and read a failure.
status: draft
since: 2.0
order: 3
---

# Your first scenario

Test your mod without writing Java: list what happens on which tick in a text file, and what the world must look
like at the end. You need Playtest [installed](install.md) in your mod project.

## Quick start

1. Write a `.scenario` file in `src/playtest/scenarios`.
2. Run `./gradlew playtest`.
3. Break it on purpose and read the failure.

Scenario files are planned for 2.0; today, the same test is a [Java spec](first-spec.md).

## 1. Write the scenario

```text title="src/playtest/scenarios/pump-fill.scenario"
playtest-scenario 1
# A pump next to water fills the tank beside it.
name pump-fill
seed 173
ticks 200
@ 1 set 8 64 8 examplemod:pump 0
@ 1 set 9 64 8 examplemod:tank 0
@ 2 fluid 7 64 8 water
observe block 9 64 8 examplemod:tank 15
```

| Line | Says |
| --- | --- |
| `playtest-scenario 1` | This is a scenario file; always the first line |
| `name`, `seed`, `ticks` | The test's name, the world seed and how long it runs |
| `@ 1 set 8 64 8 examplemod:pump 0` | On tick 1, place a pump with metadata 0 at (8, 64, 8) |
| `@ 2 fluid 7 64 8 water` | On tick 2, pour a water source at (7, 64, 8) |
| `observe block ...` | After the last tick, the tank must be full (metadata 15) |

Every `@` line is one [input](../scripts-and-inputs/scenario-inputs.md) on one tick.

## 2. Run it

Scenarios run with your specs:

```bash
./gradlew playtest
```

```playtest-output
 PLAYTEST  v2.0.0 · b1.7.3 · modloader

 ✓ scenarios/pump-fill.scenario (1 test) 1.4s
   ✓ pump-fill 1.4s

 Tests  1 passed
```

To run only this file, add `--file=pump-fill`.

## 3. Watch it fail

Change the expected metadata to `14` and run again. The failure points at the `observe` line:

```playtest-output
 FAIL scenarios/pump-fill.scenario > pump-fill
 values are not equal

 - Expected  examplemod:tank [meta 14]
 + Received  examplemod:tank [meta 15]

 ❯ pump-fill.scenario:9

 Last read  block (9, 64, 8) at tick 200
 Seed  173    Tick  200
```

Change it back before you go on. [Reading results](../reports/reading-results.md) explains every part.

## 4. Keep the whole run

One `observe` line checks one block. To catch any change in what the run does, snapshot it:

```text
observe snapshot
```

```bash
./gradlew playtest --update-snapshots --file=pump-fill
```

The first run writes `__snapshots__/pump-fill.snap` next to the scenario; review and commit it. Later runs fail on
the first tick where the world differs from it. See [freezing and verifying](../cases-and-fixtures/freezing-and-verifying.md).

## When to use Java instead

A scenario has inputs on fixed ticks and checks at the end. Move to a [Java spec](../writing-tests/writing-tests.md)
when the test waits for something with `within`, checks on every tick, opens a screen, or needs a value only Java
can compute.

## Next

- [Inputs](../scripts-and-inputs/scenario-inputs.md): every input a scenario can schedule.
- [Case anatomy](../cases-and-fixtures/case-anatomy.md): seeds, fixtures and environments.
