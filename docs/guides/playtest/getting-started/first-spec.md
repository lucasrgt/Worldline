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

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class FirstSpec extends PlaytestSpec {
    @Override protected void define() {
        describe("blocks", () -> {
            test("glass is block 20", context ->
                    expect(block("b1.7.3:glass").legacyId()).toEqual(20));
        });
    }
}
```

`describe` groups tests and `test` declares one.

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
 FAIL FirstSpec > blocks > glass is block 20
 values are not equal

 - Expected  21
 + Received  20

 ❯ FirstSpec.java:11
   10|             test("glass is block 20", context ->
   11|                     expect(block("b1.7.3:glass").legacyId()).toEqual(21));
   12|         });

 Tests  1 failed
```

The build fails, and the full report is in `build/playtest/`. Change the value back before you go on.

<details>
<summary>Why do specs compile for Java 8?</summary>

Beta 1.7.3 and its mods run on Java 8, and your specs run inside the same game. Playtest compiles them with
`--release 8`, so a spec can't use an API the game's Java doesn't have.

</details>

## Next

- [Test in the game](first-game-run.md)
- [Reading results](../reports/reading-results.md)
