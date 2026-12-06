---
title: Environments and batches
description: Start tests at night, in rain or on hard difficulty with named environments, and run a group of tests on one shared world with a batch.
status: draft
since: 2.0
order: 5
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
        // Arrange
        ctx.setBlock(pos(8, 65, 8), block("examplemod:street_lamp"));

        // Act
        ctx.tick(20);

        // Assert
        expect(ctx.at(pos(8, 65, 8))).toBe(block("examplemod:street_lamp").meta(1));
    }));
}
```

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. The environment applies
before the first tick, as if the world had been saved that way.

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
Java and in a file fails with `environment night_rain is declared twice`.

## Share a world with a batch

Each test gets a fresh world by default, and it stays the right choice: a test that passes alone passes in any
order. A batch trades that for speed when the setup is long, such as a large fixture that takes 600 ticks to settle.

Tests in a batch run on one world, one after another, in the order you declared them:

```java
batch("rail line", game().fixture("rail_line").setupTicks(600), () -> {
    test("the cart leaves the station", ctx -> {
        // Act
        ctx.pushButton(ctx.rel(0, 1, 0));

        // Assert
        expect(() -> ctx.entity(Entities.MINECART)).within(40).isAt(ctx.rel(4, 1, 0));
    });

    test("the cart reaches the end", ctx -> {
        expect(() -> ctx.entity(Entities.MINECART)).within(400).isAt(ctx.rel(60, 1, 0));
    });
});
```

The batch sets the game, so its tests take `ctx -> { … }` without `game().run`. Each test starts where the previous
one stopped, and `ctx.ticks()` counts from the start of the batch.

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
its tests.

## Choose between them

| You need | Use |
| --- | --- |
| Tests that never affect each other | The default: a fresh world per test |
| The same weather or time in many tests | An environment |
| One expensive world for several checks in a row | A batch |
| The same check under several conditions | [`each`](../writing-tests/writing-tests.md#parameterized-tests) over environment names |

## Next

- [World actions](world-actions.md)
- [Setup and teardown](setup-and-teardown.md)
