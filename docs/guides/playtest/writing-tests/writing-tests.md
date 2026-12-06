---
title: Writing tests
description: How to write, group, name, focus and parameterize Playtest specs, and how to read their output.
status: draft
since: 2.0
order: 0
---

# Writing tests

In [Write your first test](../getting-started/first-spec.md) you wrote and ran a spec. This page goes deeper into how to
write and organize tests.

## Anatomy of a test

A test checks that something in the game, or in your mod, ends up the way you expect. You declare it with
`test`, and you check values with `expect`. Each test has a name and a body with one or more assertions. If any
assertion fails, the test fails.

```java title="src/playtest/java/example/GlassSpec.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class GlassSpec extends PlaytestSpec {
    @Override protected void define() {
        test("glass can be placed", game().run(ctx -> {
            BlockAt glass = ctx.place(Blocks.GLASS).at(8, 65, 8);
            expect(glass).toBe(Blocks.GLASS);
        }));
    }
}
```

Every spec is a class that extends `PlaytestSpec`. Tests are declared inside `define()`, which runs once to
collect them; nothing runs while it is being read.

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. A test that doesn't
use the game takes no `ctx`: `test("…", () -> { … })`.

## Arrange, act, assert

Most game tests have three parts: set up the world, make one thing happen, then check the result. Keep them in
that order, separated by a blank line:

```java
test("sapling grows into a tree", game().seed(173).run(ctx -> {
    // Arrange
    BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);

    // Act
    ctx.tick(2400);

    // Assert
    expect(sapling).toBe(Blocks.LOG);
}));
```

When a test fails, this shape tells you at a glance whether the setup, the action or the expectation is wrong.

## Check your setup with given

Use `given` for what must already be true before the action. If it isn't, Playtest reports a setup failure
instead of a test failure, so you know the scenario is wrong, not your mod:

```java
test("places glass on its first tick", game().run(ctx -> {
    // Arrange
    BlockAt glass = ctx.block(8, 65, 8);
    given(glass).is(Blocks.AIR);

    // Act
    ctx.tick();

    // Assert
    expect(glass).toBe(Blocks.GLASS);
}));
```

```playtest-output
 FAIL GlassProbeSpec > places glass on its first tick
 Setup failed: block (8, 65, 8) is b1.7.3:stone [1:0], expected b1.7.3:air [0:0]

 ❯ GlassProbeSpec.java:4
```

## Grouping tests with describe

As a spec grows, group related tests with `describe`:

```java
describe("ruby block", () -> {
    test("can be placed", game().run(ctx -> {
        BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
        expect(ruby).toBe(block("examplemod:ruby_block"));
    }));

    test("drops itself when broken", game().run(ctx -> {
        BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
        ctx.breakBlock(ruby);
        expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby_block"));
    }));
});
```

You can nest `describe`, but keep it shallow. One level per feature of your mod is usually enough.

## Test files

Playtest runs every class in `src/playtest/java` that extends `PlaytestSpec`. Name them after what they test,
ending in `Spec`:

```text
src/
  main/java/...                  # your mod
  playtest/java/
    example/RubyBlockSpec.java
    example/FurnaceSpec.java
```

`example` is the spec's Java package, the `package example;` line at the top of the file. Playtest doesn't
require any package: use your mod's own, such as `com/yourname/rubymod/`.

To keep your specs somewhere else, set `specs` in `playtest.toml` to that folder:

```toml title="playtest.toml"
specs = "src/gametest/java"
```

Playtest then compiles and runs the specs in `src/gametest/java` instead. See
[`specs`](../../../reference/playtest/config-reference.md#specs) in the configuration reference.

## Ticking the game

The game never moves on its own. Each tick happens only when your test calls `ctx.tick()`:

```java
test("sapling grows", game().seed(173).run(ctx -> {
    BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);
    ctx.tick(2400);
    expect(sapling).notToEqual(Blocks.SAPLING);
}));
```

With the same seed and the same calls, every run gives the same result, on any machine. A test that passes once
always passes. To wait for a value instead of counting ticks, see [waiting for the game](../learn/ticking-the-game.md).

## Check that something changes

`toChange()` is the one assertion that runs an action, and the action is right there in the call, in `when`:

```java
test("using a wooden door opens it", game().run(ctx -> {
    // Arrange
    BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);

    // Assert
    expect(door).toChange()
        .from(Blocks.WOODEN_DOOR)
        .to(Blocks.WOODEN_DOOR.meta(4))
        .when(() -> ctx.useBlock(door));
}));
```

`from` and `to` are optional: `toChange().when(…)` alone passes when the value becomes anything else. A door's open
state is bit 4 of its metadata, so `meta(4)` is the closed-to-open change. For a value that isn't a handle, pass a
lambda: `expect(() -> ctx.player().position().y()).toChange().when(…)`.

## Matching vanilla

`toMatchVanilla` checks that a behaviour is still exactly what Beta 1.7.3 does. Use it to prove your mod didn't
change vanilla by accident:

```java
test("mob spawning is untouched", game().run(ctx ->
    expect(ctx).toMatchVanilla("mob-spawning")));
```

See [snapshots and vanilla](../learn/snapshots-and-vanilla.md#check-that-vanilla-is-untouched).

## Reading test output

When one spec runs, the output is a tree of groups and tests with their duration:

```text
 ✓ RubyBlockSpec (2 tests) 1.2s
   ✓ ruby block
     ✓ can be placed 640ms
     ✓ drops itself when broken 580ms

 Tests  2 passed
```

When several specs run, each one collapses to a single line:

```text
 ✓ RubyBlockSpec (2 tests) 1.2s
 ✓ FurnaceSpec (3 tests) 2.1s

 Tests  5 passed
```

When a test fails, Playtest shows the expected value, the received value and the line that failed:

```text
 FAIL RubyBlockSpec > ruby block > drops itself when broken
 values are not equal

 - Expected  examplemod:ruby_block
 + Received  b1.7.3:cobblestone

 ❯ RubyBlockSpec.java:21
   20|         ctx.breakBlock(ruby);
   21|         expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby_block"));
   22|     }));

 Seed  173    Tick  1
```

The seed and tick tell you exactly how to replay the failure.

## Skipping and focusing tests

While you work, mark tests to run only some of them:

```java
test("work on this one", game().run(ctx -> { /* ... */ })).only();
test("not ready yet", game().run(ctx -> { /* ... */ })).skip();
test("bed sets spawn").todo();
```

- `only()` runs only the tests marked `only`. CI runs reject it, so it can't be committed by accident.
- `skip()` keeps the test but doesn't run it.
- `todo()` lists a test you haven't written yet.

## Parameterized tests

When tests differ only in their inputs, declare them as data with `each`:

```java
each(Arrays.asList(1, 20, 200)).test("survives %s ticks", (ctx, ticks) -> {
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
    ctx.tick(ticks);
    expect(ruby).toBe(block("examplemod:ruby_block"));
});
```

`%s` becomes the value and `%#` the row number, so the tests are named `survives 1 ticks`, `survives 20 ticks`
and `survives 200 ticks`.

## Running tests

Each test gets a fresh world, so tests never share state. Tests in a spec run one after another. Tests that don't
use the game can run in parallel with `concurrent()`; tests that start the game always run alone.

## Next

- [Test in the game](../getting-started/first-game-run.md)
- [Java spec API](../../../reference/playtest/api-reference/java-api.md)
