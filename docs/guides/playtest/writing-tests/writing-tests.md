---
title: Writing tests
description: How to write, group, name, focus and parameterize Playtest specs, and how to read their output.
status: draft
since: 2.0
order: 0
---

# Writing tests

In [Install Playtest](../getting-started/install.md) you added Playtest and ran your first test. This page goes
deeper into how to write and organize tests.

## Your first test

A test checks that something in the game, or in your mod, ends up the way you expect. You declare it with
`test`, and you check values with `expect`. Each test has a name and a body with one or more assertions. If any
assertion fails, the test fails.

```java title="src/playtest/java/example/GlassSpec.java"
package example;

import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class GlassSpec extends WorldlineSpec {
    @Override protected void define() {
        test("glass can be placed", worldline().run(context -> {
            context.setBlock(pos(8, 65, 8), block("b1.7.3:glass"));
            expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:glass"));
        }));
    }
}
```

Every spec is a class that extends `WorldlineSpec`. Tests are declared inside `define()`, which runs once to
collect them; nothing runs while it is being read.

## Grouping tests with describe

As a spec grows, group related tests with `describe`:

```java
describe("ruby block", () -> {
    test("can be placed", worldline().run(context -> {
        context.setBlock(pos(8, 65, 8), block("examplemod:ruby_block"));
        expect(context.block(pos(8, 65, 8))).toEqual(block("examplemod:ruby_block"));
    }));

    test("drops itself when broken", worldline().run(context -> {
        context.setBlock(pos(8, 65, 8), block("examplemod:ruby_block"));
        context.breakBlock(pos(8, 65, 8));
        expect(context.droppedItems()).toContainItem(item("examplemod:ruby_block"));
    }));
});
```

You can nest `describe`, but keep it shallow. One level per feature of your mod is usually enough.

## Test files

Playtest runs every class in `src/playtest/java` that extends `WorldlineSpec`. Name them after what they test,
ending in `Spec`:

```text
src/
  main/java/...                  # your mod
  playtest/java/
    example/RubyBlockSpec.java
    example/FurnaceSpec.java
```

To change where Playtest looks, set `specs` in `playtest.toml`.

## Ticking the game

The game never moves on its own. Each tick happens only when your test calls `context.tick()`:

```java
test("sapling grows", worldline().seed(173).run(context -> {
    context.setBlock(pos(8, 65, 8), block("b1.7.3:sapling"));
    context.tick(2400);
    expect(context.block(pos(8, 65, 8))).notToEqual(block("b1.7.3:sapling"));
}));
```

With the same seed and the same calls, every run gives the same result, on any machine. A test that passes once
always passes.

## Checking that a value changes

`expect(...).toChangeFromTo(before, after, step)` checks a value before and after one step:

```java
test("lighting the furnace starts it", worldline().run(context -> {
    expect(() -> context.block(pos(8, 65, 8)))
        .toChangeFromTo(block("b1.7.3:furnace"), block("b1.7.3:lit_furnace"),
                        () -> context.tick(1));
}));
```

## Matching vanilla

`toMatchVanilla` checks that a behaviour is still exactly what Beta 1.7.3 does, against Worldline's frozen
evidence. Use it to prove your mod didn't change vanilla by accident:

```java
test("mob spawning is untouched", worldline().run(context ->
    expect(context).toMatchVanilla("mob-spawning", "spawn-trace", "sha256")));
```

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
   20|         context.breakBlock(pos(8, 65, 8));
   21|         expect(context.droppedItems()).toContainItem(item("examplemod:ruby_block"));
   22|     }));

 Seed  173    Tick  1
```

The seed and tick tell you exactly how to replay the failure.

## Skipping and focusing tests

While you work, mark tests to run only some of them:

```java
test("work on this one", worldline().run(context -> { /* ... */ })).only();
test("not ready yet", worldline().run(context -> { /* ... */ })).skip();
test("bed sets spawn").todo();
```

- `only()` runs only the tests marked `only`. CI runs reject it, so it can't be committed by accident.
- `skip()` keeps the test but doesn't run it.
- `todo()` lists a test you haven't written yet.

## Parameterized tests

When tests differ only in their inputs, declare them as data with `each`:

```java
each(Arrays.asList(1, 20, 200)).test("survives %s ticks", (context, ticks) -> {
    context.tick(ticks);
    expect(context.block(pos(8, 65, 8))).toEqual(block("examplemod:ruby_block"));
});
```

`%s` becomes the value and `%#` the row number, so the tests are named `survives 1 ticks`, `survives 20 ticks`
and `survives 200 ticks`.

## Running tests

Each test gets a fresh world, so tests never share state. Tests in a spec run one after another. Tests that don't
use the game can run in parallel with `concurrent()`; tests that start the game always run alone.

## Next

- [Test your mod in the game](../getting-started/first-game-run.md)
- [Java spec API](../../../reference/playtest/api-reference/java-api.md)
