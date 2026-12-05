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

```java title="src/playtest/java/example/FirstSpec.java"
package example;

import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class FirstSpec extends WorldlineSpec {
    @Override protected void define() {
        describe("blocks", () -> {
            test("glass is block 20", context ->
                    expect(block("b1.7.3:glass").legacyId()).toEqual(20));
        });
    }
}
```

`describe` groups tests and `test` declares one. Specs compile for Java 8, like your mod.

## Run it

```bash
./gradlew playtest
```

```text
 PLAYTEST  1 file | 1 test

 ✓ blocks > glass is block 20 10ms

 Tests  1 passed
```

This test only reads game data, so Playtest doesn't start the game. Tests that touch the world start it for you.

## Read a failure

Change `toEqual(20)` to `toEqual(21)` and run again:

```text
 × blocks > glass is block 20 10ms
   values are not equal
   Expected  21
   Received  20
   at FirstSpec.java:11

 Tests  1 failed
```

The build fails, and the full report is in `build/playtest/`. Change the value back before you go on.

## Next

- [Test in the game](first-game-run.md)
- [Reading results](../reports/reading-results.md)
