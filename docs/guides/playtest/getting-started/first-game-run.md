---
title: Test in the game
description: Place a furnace in the real Beta 1.7.3, fuel it, and check the exact tick it goes out.
status: draft
since: 2.0
order: 2
---

# Test in the game

Place a furnace in the real Beta 1.7.3, give it fuel, and check the exact tick it goes out. Playtest starts the game
for you and moves it one tick at a time.

## Quick start

1. Write a spec that places a block and checks it over time.
2. Run `./gradlew playtest`.
3. Read which tick passed or failed.

## Write the spec

```java title="src/playtest/java/example/FurnaceSpec.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class FurnaceSpec extends PlaytestSpec {
    @Override protected void define() {
        test("a stick burns for 100 ticks", game().run(ctx -> {
            // Arrange
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            furnace.container()
                .put(Furnace.FUEL, Items.STICK)
                .put(Furnace.INPUT, Items.IRON_ORE);

            // Act
            ctx.tickTo(100);

            // Assert
            expect(furnace).toBe(Blocks.LIT_FURNACE);

            // Act
            ctx.tick();

            // Assert
            expect(furnace).toBe(Blocks.FURNACE);
        }));
    }
}
```

`game()` starts the game, and `ctx` is the [test context](../authoring/test-context.md): your handle to that running
game. `ctx.place(...).at(...)` puts a block in the world and gives you a handle to it. `ctx.tickTo(100)` moves the game
to tick 100 and `ctx.tick()` moves it one more; `expect` only checks. The game never moves on its own, so every run
is the same.

## What happens, tick by tick

<!-- walkthrough: furnace -->
| Tick | In the game | |
| --- | --- | --- |
| 0 | The furnace is placed, with a stick as fuel and iron ore to smelt. | ![Idle furnace at tick 0](/media/playtest/furnace-step-placed.webp) ![Furnace screen with a stick and iron ore](/media/playtest/furnace-step-filled.webp) |
| 1 | The stick catches, and the furnace becomes a lit furnace. | ![Lit furnace at tick 1](/media/playtest/furnace-step-lit.webp) |
| 100 | Still burning. | ![Lit furnace at tick 100](/media/playtest/furnace-step-burning.webp) |
| 101 | The stick is spent and the furnace goes out. The ore isn't done: smelting takes 200 ticks. | ![Idle furnace at tick 101](/media/playtest/furnace-step-out.webp) |

In Beta 1.7.3 a lit furnace is a different block from an idle one, so the test checks which block is there.

## Run it

```bash
./gradlew playtest
```

```text
 PLAYTEST  v2.0.0 · b1.7.3 · modloader

 ✓ FurnaceSpec (1 test) 372ms
   ✓ a stick burns for 100 ticks 372ms

 Tests  1 passed
```

Each test gets a fresh world. No window opens; the game runs inside the test.

## When it fails

If something makes the furnace burn one tick too long, the test names the tick, the block and the line:

```text
 FAIL FurnaceSpec > a stick burns for 100 ticks
 block at (8, 65, 8) is not b1.7.3:furnace at tick 101

 - Expected  b1.7.3:furnace
 + Received  b1.7.3:lit_furnace

 ❯ FurnaceSpec.java:29
```

## How it runs

Playtest runs the official Beta 1.7.3 client, mapped so your mod's names resolve, and checks on every tick that it
behaves exactly like the official JAR. Your mod is loaded the way its loader would load it, so a test that passes
here passes in the real game.

## Next

- [Test a modpack](../testing-a-modpack/modpacks.md)
- [Writing tests](../writing-tests/writing-tests.md)
