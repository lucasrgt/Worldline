---
title: Setup and teardown
description: Run code before and after tests, and save evidence when a test fails.
status: draft
since: 2.0
order: 5
---

# Setup and teardown

Hooks run your code before and after tests, so each test keeps only what is special about it. Every test already
starts in a fresh world, so hooks are not for cleaning up: they share setup, check rules for every test and save
evidence when a test fails.

Playtest has six hooks, and each runs for the tests of the `describe` it is declared in, nested groups included.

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

> [!TIP]
> To check a rule inside one test instead, use `expectAtEnd` or `ctx.onEachTick` from
> [Waiting for the game](ticking-the-game.md#check-across-the-whole-test).

## Every test starts in a fresh world

Each attempt gets its own new world, built from the seed, and nothing a test changes reaches the next one. This is
why `beforeAll` and `afterAll` get no game: there is no world that outlives one test.

> [!NOTE]
> To share one world between tests on purpose, use a [batch](environments-and-batches.md#share-a-world-with-a-batch).

## Set up the world with beforeEach

`beforeEach` gets the same [`ctx`](../authoring/test-context.md) as the test:

```java
describe("pump", () -> {
    beforeEach(ctx -> {
        ctx.place(Blocks.WATER).at(8, 64, 8);
        ctx.place(block("examplemod:pump")).at(8, 65, 8);
    });

    test("fills a bucket", game().run(ctx -> {
        ctx.useBlock(ctx.block(8, 65, 8), Items.BUCKET);

        expect(ctx.player()).holds(Items.WATER_BUCKET);
    }));

    test("does nothing with a full bucket", game().run(ctx -> {
        ctx.useBlock(ctx.block(8, 65, 8), Items.WATER_BUCKET);

        expect(ctx.player()).holds(Items.WATER_BUCKET);
    }));
});
```

A failure inside `beforeEach` is reported as a setup failure, like [`given`](game-assertions.md#check-the-setup-with-given):

```playtest-output
 FAIL PumpSpec > pump > fills a bucket
 Setup failed in beforeEach: WLTEST E2101: no promoted mapping or loaded mod key for examplemod:pump

 ❯ PumpSpec.java:4
```

## Name positions with a fixture

The tests above repeat the pump's coordinates, because a hook cannot hand a value to a test. When tests need to
reach what the setup built, build it as a [fixture](worlds-and-fixtures.md) instead, and read each position with
`ctx.rel`:

```java
var pumpOnWater = empty(1, 2, 1).set(0, 0, 0, Blocks.WATER).set(0, 1, 0, block("examplemod:pump"));

test("fills a bucket", game().fixture(pumpOnWater).run(ctx -> {
    ctx.useBlock(ctx.rel(0, 1, 0), Items.BUCKET);

    expect(ctx.player()).holds(Items.WATER_BUCKET);
}));
```

## Load data once with beforeAll

`beforeAll` gets no game, so it suits work outside the world, such as a lookup table every test reads. Keep the
result in a field of the spec:

```java
public final class FuelSpec extends PlaytestSpec {
    private Map<Item, Integer> burnTicks;

    @Override protected void define() {
        beforeAll(() -> burnTicks = Map.of(Items.STICK, 100, Items.COAL, 1600));

        test("a stick burns as long as the table says", game().run(ctx -> {
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Blocks.IRON_ORE);

            ctx.tickTo(burnTicks.get(Items.STICK));
            expect(furnace).toBe(Blocks.LIT_FURNACE);
        }));
    }
}
```

In nested groups, `beforeAll` runs outer group first and `afterAll` inner group first. If `beforeAll` fails, every
test of its group fails with that error, and its `afterAll` still runs.

## Save evidence when a test fails

`onTestFailed` runs only when the attempt failed, while the world is still as the failure left it. Save what you need
to understand it:

```java
@Override protected void define() {
    onTestFailed(ctx -> {
        ctx.screenshot("failure");
        ctx.attach("pump.txt", ctx.block(8, 65, 8).toString());
    });

    test("fills a bucket", game().run(ctx -> {
        // ...
    }));
}
```

Declared at the top of `define()`, it covers every test of the spec. The files land next to the test's report, in
`build/playtest/artifacts/<test id>/`.

## Know the order

```text
beforeAll ──▶ beforeEach ──▶ test ──▶ afterEach ──▶ onTestFinished ──▶ afterAll
                              │           ▲
                              └──▶ onTestFailed (only if failed)
```

`beforeAll` and `beforeEach` run outer group first, in the order you declare them; the hooks after the test and
`afterAll` run inner group first, in reverse, so teardown undoes setup. A failing hook after the test fails the test too, and the report lists
both errors.

## Next

- [Worlds and fixtures](worlds-and-fixtures.md)
- [Environments and batches](environments-and-batches.md)
