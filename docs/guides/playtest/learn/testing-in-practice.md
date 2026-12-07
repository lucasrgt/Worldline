---
title: Testing in practice
description: What to test in a mod, how to shape each test, how to fix a bug by writing the failing test first, and a complete spec for a small mod.
status: draft
since: 2.0
order: 30
---

# Testing in practice

Turn the API into specs worth keeping for a real mod: what deserves a test, what doesn't, how to shape each one, and
how a finished spec looks.

## What to test

Test what a player can see. A player places your block, breaks it, smelts your ore, opens your machine. Each of
those is a promise your mod makes, and each one is a test:

- the block can be placed, and stays;
- breaking it drops what it should, with the right tool;
- the recipe gives the right item and count;
- the machine works, and stops when it runs out of fuel;
- what it holds survives the world being saved and loaded.

Don't test the game itself. Playtest runs the real Beta 1.7.3, so gravel falls and water flows the way they always
did. Test where your mod touches them, such as your block next to water, and check that vanilla is untouched with
[`toMatchVanilla`](snapshots-and-vanilla.md#check-that-vanilla-is-untouched).

> [!TIP]
> Don't test your mod's private code through the game. A helper that adds two numbers is tested faster with a plain
> JUnit test. Use Playtest for what needs the game.

## One behaviour per test

A test that checks one behaviour fails for one reason, and its name tells you which:

```java
test("drops a ruby when broken", game().run(ctx -> {
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

    ruby.breakWith(Items.IRON_PICKAXE);

    expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
}));
```

Several `expect` lines are fine when they describe the same result, such as the block being gone and the ruby on the
ground. When a test needs "and then" in its name, it is two tests.

## Name tests after the behaviour

Read the names of a spec aloud. They should sound like what the mod does:

| Instead of | Write |
| --- | --- |
| `test1` | `drops a ruby when broken` |
| `ruby block works` | `drops a ruby only with an iron pickaxe or better` |
| `testBreakBlockReturnsRuby` | `drops a ruby when broken` |

When the test fails, its name is the first thing you read, so it should say what broke.

## Test the edges

Most bugs live at the edges of a rule. For each behaviour, ask what's just inside and just outside it:

- **Tools:** the right tool, a weaker one, your bare hand.
- **Amounts:** an empty stack, one item, a full stack of 64.
- **Places:** the top of the world (y 127), the bottom (y 0), the edge of a chunk.
- **Time:** the tick something should happen, and the tick before it.

Write each edge as its own test, or as rows of `each`:

```java
each(Arrays.asList(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE))
    .test("drops nothing when mined with %s", (ctx, tool) -> {
        BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
        ruby.breakWith(tool);
        expect(ctx.droppedItems()).toBeEmpty();
    });
```

## Wait for results, don't count ticks

If the exact tick is the behaviour, such as a stick burning for 100 ticks, use `ctx.tickTo(100)`. Otherwise, wait
for the result with `within`, so a harmless change in timing doesn't break the test:

```java
expect(sapling).toBe(Blocks.LOG).within(2400);
```

See [waiting for the game](ticking-the-game.md).

## Fix a bug by writing the test first

When a player reports a bug, write a test that shows it before you touch the mod:

1. **Write the failing test.** A player says the ruby block drops itself instead of a ruby:

   ```java
   test("drops a ruby, not itself", game().run(ctx -> {
       BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
       ruby.breakWith(Items.IRON_PICKAXE);
       expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
   }));
   ```

2. **Run it and watch it fail.** A test that passes now doesn't reproduce the bug, so it can't prove the fix.

   ```playtest-output
    FAIL RubyBlockSpec > drops a ruby, not itself
    dropped items do not contain examplemod:ruby

    - Expected  at least 1 examplemod:ruby
    + Received  1 examplemod:ruby_block
   ```

3. **Fix the mod and run it again.** It passes, and it stays in the spec, so the bug can't come back unnoticed.

## Organize your specs

One spec per feature of your mod, named after it, ending in `Spec`:

```text
src/playtest/java/example/
  RubyBlockSpec.java      # placing, breaking, drops
  RubyRecipesSpec.java    # crafting and smelting
  RubyFurnaceSpec.java    # the machine
```

Inside a spec, group with `describe` when tests share a subject, and keep it to one level. Move shared setup into a
[named fixture](worlds-and-fixtures.md#name-a-fixture-once) or `beforeEach` only when every test in the group needs
it; a test that hides its setup is harder to read when it fails.

## A worked example

A complete spec for the ruby block, with everything on this page:

```java title="src/playtest/java/example/RubyBlockSpec.java"
package example;

import java.util.Arrays;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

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
            test("drops a ruby with an iron pickaxe", game().run(ctx -> {
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                ruby.breakWith(Items.IRON_PICKAXE);
                expect(ruby).toBe(Blocks.AIR);
                expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
            }));

            each(Arrays.asList(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE))
                .test("drops nothing with %s", (ctx, tool) -> {
                    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
                    ruby.breakWith(tool);
                    expect(ctx.droppedItems()).toBeEmpty();
                });
        });

        describe("vanilla", () -> {
            test("water still flows like vanilla", game().run(ctx ->
                expect(ctx.replay(Behaviors.FLUID_FLOW)).toMatchVanilla()));
        });
    }
}
```

Notice what it doesn't do: it never checks the mod's private fields, never counts ticks where waiting would do, and
never tests what Beta 1.7.3 already guarantees.

## Next

- [Debugging failing tests](debugging-tests.md)
- [Mods in Java specs](../testing-your-mod/java-specs.md)
