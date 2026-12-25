---
title: Environments and batches
description: Start tests at night, in rain or on hard difficulty with named environments, and run a group of tests on one shared world with a batch.
status: draft
since: 2.0
order: 7
---

# Environments and batches

An environment is a named set of world conditions, such as "night with rain", that a test starts in. A batch is a
group of tests that share one world, for the rare case where the fresh world per test is in the way.

## Declare an environment

Declare it once in `define()`, then name it in any test:

```java
@Override protected void define() {
    environment("night_rain", time(13000).rain());

    test("the street lamp lights at night", game().environment("night_rain").run(ctx -> {
        BlockAt lamp = ctx.place(block("examplemod:street_lamp")).at(8, 65, 8);

        ctx.tick(20);

        expect(lamp).toBe(block("examplemod:street_lamp").meta(1));
    }));
}
```

The environment applies before the first tick, as if the world had been saved that way.

| Method | Sets |
| --- | --- |
| `time(t)` | World time in ticks; 0 is sunrise, 6000 noon, 13000 nightfall, 18000 midnight |
| `rain()` | Rain, for as long as the test runs |
| `thunder()` | Rain and thunder |
| `difficulty(n)` | 0 peaceful, 1 easy, 2 normal, 3 hard |
| `spawn(pos)` | The world spawn point |

`time`, `rain`, `thunder`, `difficulty` and `spawn` are static methods of `Playtest`, and each one chains the others.

## Keep environments in files

An environment used by many specs belongs in a file. Each file in `src/playtest/environments/` is one environment,
named after the file:

```toml title="src/playtest/environments/night_rain.toml"
time = 13000
rain = true
difficulty = 2
```

```java
test("the street lamp lights at night", game().environment("night_rain").run(ctx -> {
    // ...
}));
```

The keys are the methods above: `time`, `rain`, `thunder`, `difficulty` and `spawn = [x, y, z]`. A name declared in
Java and in a file fails with `environment night_rain is declared twice`, and a wrong line fails with its file and number.

## Share a world with a batch

Each test gets a fresh world by default, and it stays the right choice: a test that passes alone passes in any
order. A batch trades that for speed when the setup is long, such as a large fixture that takes 600 ticks to settle.

Tests in a batch run on one world, one after another, in the order you declared them:

```java
batch("rail line", game().fixture("rail_line").setupTicks(600), () -> {
    test("the cart leaves the station", ctx -> {
        ctx.pushButton(ctx.rel(0, 1, 0));

        expect(ctx.entity(Entities.MINECART)).isAt(ctx.rel(4, 1, 0)).within(40);
    });

    test("the cart reaches the end", ctx -> {
        expect(ctx.entity(Entities.MINECART)).isAt(ctx.rel(60, 1, 0)).within(400);
    });
});
```

The batch sets the game, so its tests take `ctx -> { … }` without `game().run`. Each test starts where the previous
one stopped, and `ctx.ticks()` counts from the start of the batch. `beforeEach` still runs before each of them, and
`onEachTick` and `expectAtEnd` end with the test that called them.

`--name`, `--tag` and `--line` that pick one test of a batch run all of it, and `--shuffle` moves the batch as one.

## When a test in a batch fails

The world is now in an unknown state, so the rest of the batch is skipped and says why:

```playtest-output
 × RailSpec > rail line > the cart leaves the station 2.1s
 ↓ RailSpec > rail line > the cart reaches the end
   skipped: an earlier test in batch "rail line" failed

 FAIL RailSpec > rail line > the cart leaves the station
 did not pass within 40 ticks

 - Expected  minecart at rel(4, 1, 0)
 + Received  minecart at rel(0, 1, 0) at tick 640

 ❯ RailSpec.java:7
```

Fix the first failure and the others run again. `only`, `skip` and `retry` apply to the whole batch, not to one of
its tests: write `batch(...).retry(1)`. A retry starts the batch again in a new world.

## Choose between them

| You need | Use |
| --- | --- |
| Tests that never affect each other | The default: a fresh world per test |
| The same weather or time in many tests | An environment |
| One expensive world for several checks in a row | A batch |
| The same check under several conditions | [`each`](../writing-tests/writing-tests.md#repeat-a-test-with-different-inputs) over environment names |

## Next

- [World actions](world-actions.md)
- [Setup and teardown](setup-and-teardown.md)
