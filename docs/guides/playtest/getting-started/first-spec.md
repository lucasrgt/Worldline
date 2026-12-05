---
title: Your first spec
description: Build the Playtest runner, write a Java spec, and watch it pass and fail without starting the game.
status: stable
since: 2.0
order: 1
---

# Your first spec

Build the Playtest runner, write one Java spec, and watch it pass and fail in about a second,
without starting Minecraft.

You need JDK 21 and a Worldline clone that passes
[getting started](../../getting-started.md).

## 1. Build the runner

From the Worldline checkout, run the gate once, then package Playtest:

```bash
java -Xmx1g tools/harness/Gate.java
java -Xmx1g testkit/packaging/TestKitPackage.java
```

```text
WORLDLINE_TESTKIT_PACKAGE=PASS
api=/path/to/Worldline/.worldline/dist/testkit/worldline-test-api-0.3.1.jar
runner=/path/to/Worldline/.worldline/dist/testkit/worldline-test-runner-0.3.1.jar
provider=/path/to/Worldline/.worldline/dist/testkit/worldline-test-provider-b173-server-lifecycle-0.3.1.jar
```

`worldline-test-api` is what your specs compile against. `worldline-test-runner` runs them.

## 2. Add a worldline command

The runner JAR is the `worldline` command. Put a small launcher on your `PATH`:

```sh title="~/bin/worldline"
#!/bin/sh
exec java -Xmx1g -jar /path/to/Worldline/.worldline/dist/testkit/worldline-test-runner-0.3.1.jar "$@"
```

```bash
chmod +x ~/bin/worldline
```

## 3. Lay out the test project

Keep tests next to your mod, in their own folder:

```text
my-mod/
  src/com/example/mymod/       # your mod's sources
  META-INF/                    # your mod's descriptor
  tests/
    src/test/java/example/
      FirstSpec.java           # specs
    build/spec-classes/        # compiled specs (generated)
```

## 4. Write a spec

```java title="tests/src/test/java/example/FirstSpec.java"
package example;

import java.util.Arrays;
import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class FirstSpec extends WorldlineSpec {
    @Override protected void define() {
        describe("selectors", () -> {
            test("glass is block 20", context ->
                    expect(block("b1.7.3:glass").legacyId()).toEqual(20));
            test("the diamond sword is read only", context ->
                    expect(item("b1.7.3:diamond_sword").writable()).toBeFalse());
        });
        each(Arrays.asList(1, 2, 3)).test("doubles %s", (context, value) ->
                expect(value * 2).toBeGreaterThan(value));
    }
}
```

`define()` declares the tests. `describe` groups them, `test` declares one, and `each` declares
one per value. Nothing runs yet.

## 5. Compile it

Specs compile for Java 8, the Java of Beta 1.7.3 mods:

```bash
cd tests
javac -Xlint:-options --release 8 \
  -classpath /path/to/Worldline/.worldline/dist/testkit/worldline-test-api-0.3.1.jar \
  -d build/spec-classes src/test/java/example/FirstSpec.java
```

## 6. Run it without the game

```bash
worldline test run build/spec-classes --no-runtime
```

```text
 WORLDLINE TEST  v0.3.1  1 files | 5 selected

 ✓ selectors > glass is block 20 10ms
 ✓ selectors > the diamond sword is read only
 ✓ doubles 1
 ✓ doubles 2
 ✓ doubles 3

 Tests  0 failed | 5 passed | 0 flaky | 0 skipped | 0 todo
 Duration  121ms
```

`--no-runtime` runs the specs without Minecraft. The command exits `0`.

## 7. Read a failure

Change `toEqual(20)` to `toEqual(21)`, compile again and rerun:

```text
 × selectors > glass is block 20 10ms
   worldline.test.WorldlineAssertionError: values are not equal
   Expected  21
   Received  20
   Seed  173

 Tests  1 failed | 4 passed | 0 flaky | 0 skipped | 0 todo
```

The command exits `1` and writes `failure.txt` under `.worldline/test-results/<test-id>/`. Add
`--reporter=verbose` to also print `at FirstSpec.java:11 | attempts 1 | seed 173` and every
artifact path. Change the value back
before you go on.

## Next

- [Run a spec on the game](first-game-run.md): test a small mod on the controlled Beta 1.7.3 client.
- [Your first scenario](first-scenario.md): run a case on the official server.
- [Reading results](../reports/reading-results.md): every reporter and artifact.
