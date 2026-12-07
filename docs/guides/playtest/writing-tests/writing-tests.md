---
title: Writing tests
description: Structure a Playtest spec, group its tests, place the files, read the output, focus or skip tests and repeat them with different inputs.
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

The two static imports bring in everything a spec uses: `Playtest.*` gives `test`, `describe`, `game`, `block` and
`item`, and `Expect.expect` gives `expect`. If you prefer the BDD style, `it` is the same as `test`:

```java
it("can be placed", game().run(ctx -> { /* ... */ }));
```

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. A test that doesn't
use the game takes no `ctx`: `test("…", () -> { … })`.

## Arrange, act, assert

Most game tests have three parts: set up the world, make one thing happen, then check the result. Keep them in
that order, separated by a blank line:

```java
test("drops a ruby when broken", game().run(ctx -> {
    // Arrange
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

    // Act
    ruby.breakWith(Items.IRON_PICKAXE);

    // Assert
    expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
}));
```

When a test fails, this shape tells you at a glance whether the setup, the action or the expectation is wrong. To
check that the setup is what you think before the Act step, use
[`given`](../learn/game-assertions.md#check-the-setup-with-given).

## Group tests with describe

As a spec grows, group related tests with `describe`:

```java
describe("ruby block", () -> {
    test("can be placed", game().run(ctx -> {
        BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
        expect(ruby).toBe(block("examplemod:ruby_block"));
    }));

    test("drops a ruby when broken", game().run(ctx -> {
        BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
        ruby.breakWith(Items.IRON_PICKAXE);
        expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
    }));
});
```

A whole spec usually has one `describe` per feature of the block or item, side by side, with a few tests in
each. A `describe` can hold another one, for cases of the same feature:

```java title="src/playtest/java/example/RubyBlockSpec.java"
public final class RubyBlockSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("placing", () -> {
            test("stays where it is placed", game().run(ctx -> {
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                ctx.tick(20);
                expect(ruby).toBe(block("examplemod:ruby_block"));
            }));

            test("can be placed at the top of the world", game().run(ctx -> {
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 127, 8);
                expect(ruby).toBe(block("examplemod:ruby_block"));
            }));
        });

        describe("breaking", () -> {
            describe("with an iron pickaxe", () -> {
                test("drops one ruby", game().run(ctx -> {
                    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                    ruby.breakWith(Items.IRON_PICKAXE);
                    expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
                }));

                test("leaves air behind", game().run(ctx -> {
                    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                    ruby.breakWith(Items.IRON_PICKAXE);
                    expect(ruby).toBe(Blocks.AIR);
                }));
            });

            describe("with a stone pickaxe", () -> {
                test("drops nothing", game().run(ctx -> {
                    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                    ruby.breakWith(Items.STONE_PICKAXE);
                    expect(ctx.droppedItems()).toBeEmpty();
                }));
            });
        });
    }
}
```

The groups show up in the output as a tree, and in the name of a failing test:

```text
 ✓ RubyBlockSpec (5 tests) 1.9s
   ✓ placing
     ✓ stays where it is placed 410ms
     ✓ can be placed at the top of the world 300ms
   ✓ breaking
     ✓ with an iron pickaxe
       ✓ drops one ruby 320ms
       ✓ leaves air behind 290ms
     ✓ with a stone pickaxe
       ✓ drops nothing 310ms

 Tests  5 passed
```

> [!TIP]
> Keep it to two levels at most. A third level usually means the spec is testing two features and wants to be two
> specs.

## Spec files

Playtest runs every class in `src/playtest/java` that extends `PlaytestSpec`. Name them after what they test,
ending in `Spec`:

```text
src/
  main/java/...                  # your mod
  playtest/java/
    example/RubyBlockSpec.java
    example/FurnaceSpec.java
```

> [!NOTE]
> `example` is the spec's Java package, the `package example;` line at the top of the file. Playtest doesn't
> require any package: use your mod's own, such as `com/yourname/rubymod/`.

To keep your specs somewhere else, set `specs` in `playtest.toml` to that folder:

```toml title="playtest.toml"
specs = "src/gametest/java"
```

Playtest then compiles and runs the specs in `src/gametest/java` instead. See
[`specs`](../../../reference/playtest/config-reference.md#specs) in the configuration reference.

## Read the output

When one spec runs, the output is the tree of groups and tests shown above. When several specs run, each one
collapses to a single line:

```text
 ✓ RubyBlockSpec (2 tests) 1.2s
 ✓ FurnaceSpec (3 tests) 2.1s

 Tests  5 passed
```

When a test fails, Playtest shows the expected value, the received value and the line that failed:

```text
 FAIL RubyBlockSpec > ruby block > drops a ruby when broken
 dropped items do not contain examplemod:ruby

 - Expected  at least 1 examplemod:ruby
 + Received  1 examplemod:ruby_block

 ❯ RubyBlockSpec.java:21
   20|         ruby.breakWith(Items.IRON_PICKAXE);
   21|         expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
   22|     }));

 Seed  173    Tick  1
```

The seed and tick tell you how to replay the failure: the same seed gives the same game. See
[debugging failing tests](../learn/debugging-tests.md).

## Skip and focus tests

While you work, mark tests to run only some of them:

```java
test("work on this one", game().run(ctx -> { /* ... */ })).only();
test("not ready yet", game().run(ctx -> { /* ... */ })).skip();
test("bed sets spawn").todo();
```

- `only()` runs only the tests marked `only`.
- `skip()` keeps the test but doesn't run it.
- `todo()` lists a test you haven't written yet.

> [!WARNING]
> CI runs reject `only()`, so a focused test can't be committed by accident. Remove it before you push.

## Repeat a test with different inputs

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

## How tests run

- **A fresh world for every test.** Tests never share state, so their order doesn't matter.
- **The game moves only when the test ticks it.** Nothing happens between two lines of a test unless it calls
  `ctx.tick()` or waits; see [waiting for the game](../learn/ticking-the-game.md).
- **The same result on every run.** With the same seed and the same calls, every run gives the same result, on any
  machine. A test that passes once always passes.
- **One game at a time.** Tests in a spec run one after another. Tests that don't use the game can run in parallel
  with `concurrent()`.

## Next

- [Using matchers](../learn/using-matchers.md)
- [Waiting for the game](../learn/ticking-the-game.md)
