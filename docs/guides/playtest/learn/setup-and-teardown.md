---
title: Setup and teardown
description: Run code before and after tests with the six hooks, know which scope each covers and in which order they run, and save evidence when a test fails.
status: draft
since: 2.0
order: 5
---

# Setup and teardown

Hooks run your code before and after tests, so each test keeps only what is special about it. Playtest has six, and
each runs for the tests of the `describe` it is declared in, nested groups included.

## Pick a hook

| Hook | Runs | Gets the game | Use it to |
| --- | --- | --- | --- |
| `beforeAll` | Once, before the first test of its group | no | Load data files, build lookup tables |
| `afterAll` | Once, after the last test of its group | no | Delete files `beforeAll` wrote |
| `beforeEach` | Before every attempt of every test | yes | Place the blocks every test needs |
| `afterEach` | After every attempt | yes | Close a screen, check a rule for every test |
| `onTestFailed` | After a failed attempt | yes | Save a screenshot, dump state |
| `onTestFinished` | After every attempt that was not skipped | yes | Record a measurement |

An attempt is one run of a test; a test with `retry(2)` can have three.

## Every test starts in a fresh world

Each attempt gets its own new world, built from the seed. Nothing a test changes reaches the next one, so you never
clean the world up after a test. This is why `beforeAll` and `afterAll` get no game: there is no world that outlives
one test.

To share one world between tests on purpose, use a [batch](environments-and-batches.md#share-a-world-with-a-batch).

## Set up the world with beforeEach

`beforeEach` gets the same `ctx` as the test, the [test context](../authoring/test-context.md) that is your handle to
the running game:

```java
describe("pump", () -> {
    beforeEach(ctx -> {
        ctx.place(Blocks.WATER).at(8, 64, 8);
        ctx.place(block("examplemod:pump")).at(8, 65, 8);
    });

    test("fills a bucket", game().run(ctx -> {
        // Act
        ctx.useBlock(ctx.block(8, 65, 8), Items.BUCKET);

        // Assert
        expect(ctx.player()).holds(Items.WATER_BUCKET);
    }));

    test("does nothing with a full bucket", game().run(ctx -> {
        // Act
        ctx.useBlock(ctx.block(8, 65, 8), Items.WATER_BUCKET);

        // Assert
        expect(ctx.block(8, 64, 8)).toBe(Blocks.WATER);
    }));
});
```

When the setup is the same for many specs, a [fixture](worlds-and-fixtures.md) is often clearer than a hook: it
builds the world from a file you can review.

A failure inside `beforeEach` is reported as a setup failure, like [`given`](game-assertions.md#check-the-setup-with-given):

```playtest-output
 FAIL PumpSpec > pump > fills a bucket
 Setup failed in beforeEach: examplemod:pump is not a known block

 ❯ PumpSpec.java:4
```

## Save evidence when a test fails

`onTestFailed` runs only when the attempt failed, while the world is still as the failure left it. Save what you need
to understand it:

```java
onTestFailed(ctx -> {
    ctx.screenshot("failure");
    ctx.attach("pump.txt", ctx.ext(Energy.class).at(ctx.block(8, 65, 8)).toString());
});
```

The files land next to the test's report, in `build/playtest/artifacts/<test id>/`. Declare it at the top of
`define()` to cover every test of the spec.

## Know the order

For one attempt, the hooks run in this order:

```text
beforeEach (outer group first) ──▶ test ──▶ onTestFailed ──▶ afterEach ──▶ onTestFinished
                                            (only if failed)  (inner group first)
```

- `beforeEach` hooks of an outer `describe` run before those of an inner one, in the order you declared them.
- `onTestFailed`, `afterEach` and `onTestFinished` run inner group first, in reverse order of declaration, so
  teardown undoes setup.
- If a hook after the test fails, the test fails too, and the report lists both errors.

## Next

- [Worlds and fixtures](worlds-and-fixtures.md)
- [Environments and batches](environments-and-batches.md)
