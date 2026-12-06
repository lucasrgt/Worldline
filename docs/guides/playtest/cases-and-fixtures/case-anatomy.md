---
title: Case anatomy
description: What a Playtest case is made of, how a Java test and a scenario file set their start state, and how the seed, the fixture and the environment pick one world.
status: draft
since: 2.0
order: 1
---

# Case anatomy

Write a case so that every run starts from the same world and gets the same inputs. A case is one Java test or one
scenario file, and both are made of the same four parts.

```text
start ──▶ inputs ──▶ ticks ──▶ checks
seed,      blocks,     the game     expect, observe,
fixture,   items,      runs them    snapshots
environment players
```

## One case, two forms

### Java test

```java title="src/playtest/java/example/PumpSpec.java"
test("the pump line fills the tank", game()
        .seed(173)
        .fixture("pump_line")
        .environment("night_rain")
        .run(ctx -> {
            ctx.toggleLever(ctx.rel(0, 2, 1));

            expect(ctx.rel(8, 1, 2)).toBe(block("examplemod:tank").meta(15)).within(200);
        }));
```

### Scenario

```text title="src/playtest/scenarios/pump-line.scenario"
playtest-scenario 1
name pump-line
seed 173
fixture pump_line
environment night_rain
ticks 200
@ 1 use 0 2 1 1 none 0 0
observe block 8 1 2 examplemod:tank 15
```

Both build the same world and flip the same lever. The Java test passes as soon as the tank is full; the scenario
checks once, after tick 200. [Your first scenario](../getting-started/first-scenario.md) shows when each form fits.

## The parts

| Part | Java | Scenario | Default |
| --- | --- | --- | --- |
| Seed | `game().seed(n)` | `seed n` | `[runtime] seed` in playtest.toml, else 173 |
| Fixture | `game().fixture(name)` | `fixture name` | The generated world |
| Environment | `game().environment(name)` | `environment name` | Daytime, clear weather |
| Players | `game().server().players(n)` | `players n` | One player |
| Inputs | calls on `ctx` | `@` lines | none |
| Length | `ctx.tick(n)`, `within(n)` | `ticks n` | none; a scenario needs `ticks` |
| Checks | `expect(...)` | `observe` lines | none |

A scenario also accepts the environment keys on their own lines: `time 13000`, `rain`, `thunder`, `difficulty 2`
and `spawn 0 64 0`.

## Seeds

The seed picks the world: its terrain, its spawn point, and every random number the game, the loader and your mod
draw. Same seed, same world, same random drops, on any machine.

| Where | Sets the seed for |
| --- | --- |
| `game().seed(n)` or the scenario's `seed` | That case |
| `./gradlew playtest --seed=n` | Every case that doesn't set its own |
| `[runtime] seed` in playtest.toml | The project default |

Set the seed in the case when its result depends on terrain or chance. A case that places everything it needs passes
on any seed; [`--verify`](../learn/rotations-and-sealed-areas.md) proves it.

## Worlds

Every case gets a fresh world: built from the seed, with the fixture placed and the environment applied before the
first tick. Nothing a case changes reaches the next one, so cases pass in any order.

| Start from | Use |
| --- | --- |
| The generated world | Nothing: the seed alone |
| A structure you built in the game | A [fixture](../learn/worlds-and-fixtures.md#capture-a-structure-with-playtest-export) |
| Night, rain or another difficulty | An [environment](../learn/environments-and-batches.md) |
| A world shared by several tests | A [batch](../learn/environments-and-batches.md#share-a-world-with-a-batch) |

## Next

- [Freezing and verifying](freezing-and-verifying.md): keep what a run produced, and check every later run against it.
- [Determinism](../workflow/determinism.md): what makes two runs differ, and how Playtest stops it.
