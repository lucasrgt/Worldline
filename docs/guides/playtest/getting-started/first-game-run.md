---
title: Test in the game
description: Load your own mod into Beta 1.7.3, change the world, tick the game and check the result.
status: draft
since: 2.0
order: 2
---

# Test in the game

Load your mod into the real Beta 1.7.3, change the world, tick the game and check the result.

## Quick start

1. Write a spec that uses the world.
2. Run `./gradlew playtest`.
3. Playtest builds your mod, starts the game with it and runs the spec.

## Write the spec

```java title="src/playtest/java/example/RubyBlockSpec.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class RubyBlockSpec extends PlaytestSpec {
    @Override protected void define() {
        test("the ruby block stays after a tick", game().run(ctx -> {
            BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
            ctx.tick();
            expect(ruby).toBe(block("examplemod:ruby_block"));
        }));
    }
}
```

`game()` starts the game with your mod loaded, and `ctx` is the [test context](../authoring/test-context.md): your handle to that running game. Through it you read and change the world, move the player and tick the game. `ctx.place(…).at(8, 65, 8)` places a block
and returns a handle to it, and `expect` reads what is there now. `ctx.tick()` advances it one tick; the game never moves
on its own, so every run is the same.

## Run it

```bash
./gradlew playtest
```

```text
 PLAYTEST  2 files | 2 tests

 ✓ blocks > glass is block 20 10ms
 ✓ the ruby block stays after a tick 640ms

 Tests  2 passed
```

Each test gets a fresh world. No window opens; the game runs inside the test.

## How it runs

Playtest runs the official Beta 1.7.3 client, mapped so your mod's names resolve, and checks on every tick that it
behaves exactly like the official JAR. Your mod is loaded the way its loader would load it, so a test that passes
here passes in the real game.

## Next

- [What to test in your mod](../testing-your-mod/java-specs.md)
- [Reading results](../reports/reading-results.md)
