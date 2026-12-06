---
title: Write your first test
description: Write a Playtest spec in your mod project, run it, and read a failure.
status: draft
since: 2.0
order: 1
---

# Write your first test

Write a test in your mod project, run it, and read a failure.

## Quick start

1. Write a spec in `src/playtest/java`.
2. Run `./gradlew playtest`.
3. Break it on purpose and read the failure.

## Write a spec

Playtest looks for specs in `src/playtest/java`, next to your mod's own sources:

```java title="src/playtest/java/example/GlassSpec.java"
package example;

import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class GlassSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("glass", () -> {
            test("is block 20", () -> {
                expect(Blocks.GLASS.legacyId()).toEqual(20);
            });

            test("has hardness 0.3", () -> {
                expect(Blocks.GLASS.hardness()).toEqual(0.3f);
            });

            test("drops nothing", () -> {
                expect(Blocks.GLASS.drops()).toBeEmpty();
            });
        });
    }
}
```

`describe` groups tests and `test` declares one. `Blocks` lists every vanilla block, so your IDE completes the names.

## Run it

```bash
./gradlew playtest
```

```playtest-output
 PLAYTEST  v2.0.0 · b1.7.3 · modloader

 ✓ GlassSpec (3 tests) 12ms
   ✓ glass
     ✓ is block 20 4ms
     ✓ has hardness 0.3 3ms
     ✓ drops nothing 3ms

 Tests  3 passed
```

These tests only read game data, so Playtest doesn't start the game. Tests that touch the world start it for you.

## Read a failure

Change `toEqual(20)` to `toEqual(21)` and run again:

```playtest-output
 FAIL GlassSpec > glass > is block 20
 values are not equal

 - Expected  21
 + Received  20

 ❯ GlassSpec.java:13
   12|             test("is block 20", () -> {
   13|                 expect(Blocks.GLASS.legacyId()).toEqual(21);
   14|             });

 Tests  1 failed | 2 passed
```

The build fails, and the full report is in `build/playtest/`. Change the value back before you go on.

<details>
<summary>Why do specs compile for Java 8?</summary>

Beta 1.7.3 and its mods run on Java 8, and your specs run inside the same game. Playtest compiles them with
`--release 8`, so a spec can't use an API the game's Java doesn't have.

</details>

## Next

- [Test in the game](first-game-run.md)
- [Writing tests](../writing-tests/writing-tests.md)
