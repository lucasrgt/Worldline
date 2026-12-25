---
title: Test in the game
description: Load your mod into the real Beta 1.7.3, place its block, break it and pick up what drops.
status: draft
since: 2.0
order: 2
---

# Test in the game

Load your mod into the real Beta 1.7.3, place its block, break it and pick up what it drops. Playtest starts the
game with your mod for you and moves it one tick at a time.

## Quick start

1. Write a spec that uses your mod's block and item.
2. Run `./gradlew playtest`.
3. Read which test passed or failed.

## Write the spec

This example mod adds a ruby block that drops a ruby when you break it:

```java title="src/playtest/java/example/RubyBlockSpec.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class RubyBlockSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("ruby block", () -> {
            test("places a ruby block", game().run(ctx -> {
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

                ctx.tick();

                expect(ruby).toBe(block("examplemod:ruby_block"));
            }));

            test("drops a ruby when broken", game().run(ctx -> {
                BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

                ruby.breakWith(Items.IRON_PICKAXE);

                expect(ruby).toBe(Blocks.AIR);
                expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
            }));

            test("the player picks up a ruby", game().run(ctx -> {
                ctx.player().moveTo(8, 65, 10);
                ctx.spawnItem(item("examplemod:ruby")).at(8, 65, 10);

                ctx.tick(20);

                expect(ctx.player().inventory()).contains(item("examplemod:ruby"));
            }));
        });
    }
}
```

`game()` starts the game with your mod loaded, and `ctx` is the [test context](../authoring/test-context.md): your
handle to that running game. `block("examplemod:ruby_block")` and `item("examplemod:ruby")` find your mod's block
and item by name, the way `Blocks` and `Items` find vanilla ones.

## What happens, step by step

<!-- walkthrough: ruby -->
| Step | In the game | |
| --- | --- | --- |
| Place | The ruby block is placed on an empty spot. | ![An empty spot](/media/playtest/ruby-step-empty.webp) ![The ruby block placed](/media/playtest/ruby-step-placed.webp) |
| Break | Broken with an iron pickaxe, it drops one ruby. | ![A ruby on the ground](/media/playtest/ruby-step-broken.webp) |
| Pick up | A ruby at the player's feet ends up in the hotbar. | ![The ruby in the hotbar](/media/playtest/ruby-step-picked-up.webp) |

## Run it

```bash
./gradlew playtest
```

```playtest-output
 PLAYTEST  v2.0.0 · b1.7.3 · vanilla

 ✓ RubyBlockSpec (3 tests) 406ms
   ✓ ruby block
     ✓ places a ruby block 302ms
     ✓ drops a ruby when broken 9ms
     ✓ the player picks up a ruby 95ms

 Tests  3 passed
```

Playtest builds your mod, loads it the way its loader would, and gives each test a fresh world. No window opens;
the game runs inside the test.

This example runs on the `vanilla` loader, with the ruby mod patched in as a jar-mod. On `modloader`, `forge` and
`stationapi`, `./gradlew playtest` can't place or break blocks yet; to test your mod there, use
[the official client](../testing-your-mod/java-specs.md#run-your-specs-in-the-official-client).

## When it fails

If the block drops itself instead of a ruby, the test names what it got and the line:

```playtest-output
 FAIL RubyBlockSpec > ruby block > drops a ruby when broken
 dropped items do not contain examplemod:ruby

 - Expected  at least 1 examplemod:ruby
 + Received  1 examplemod:ruby_block

 ❯ RubyBlockSpec.java:33
```

## How it runs

Playtest runs the official Beta 1.7.3 client with readable names, so your mod's names resolve. That build is
checked tick by tick against the official JAR, so the world your test reads is the world a player gets.

## Next

- [Test a modpack](../testing-a-modpack/modpacks.md)
- [Writing tests](../writing-tests/writing-tests.md)
