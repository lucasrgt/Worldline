---
title: Your first spec
description: Build the Playtest runner, write a Java spec, run it without the game, then run it on the controlled Beta 1.7.3 client with your own mod.
status: stable
since: 2.0
order: 1
---

# Your first spec

You will build the runner from a Worldline checkout, write one spec, watch it pass and fail
without the game, and then run it on Beta 1.7.3 with a small mod. Everything runs headless.

You need JDK 21, a Worldline clone that passes
[getting started](../../getting-started.md) (`Gate.java --runtime` is green and the official JARs
sit in `local/`), and a shell.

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

## 8. Write a mod to test

The default runtime loads mods written against the `worldline.b173.B173Mod` entrypoint. This one
places a glass block on the first tick:

```java title="my-mod/src/com/example/mymod/GlassMarkerMod.java"
package com.example.mymod;

import worldline.b173.B173Mod;
import worldline.b173.B173ModContext;

/** Places one glass block at (8, 65, 8) on the first controlled tick. */
public final class GlassMarkerMod implements B173Mod {
    @Override public void onTick(B173ModContext context) {
        if (context.clientTick() == 1) context.setBlock(8, 65, 8, 20);
    }
}
```

```properties title="my-mod/META-INF/worldline-mod.properties"
format=2
id=my-mod
version=1.0.0
entrypoint=com.example.mymod.GlassMarkerMod
worldline.api=1
runtime=b1.7.3
requires=
```

Build the JAR. `B173Mod` lives in the b1.7.3 adapter, so compile against its classes:

```bash
cd my-mod
javac -Xlint:-options --release 8 \
  -cp /path/to/Worldline/.worldline/smokes/testkit-cycle/adapter-classes \
  -d classes src/com/example/mymod/GlassMarkerMod.java
cp -r META-INF classes/
(cd classes && jar --create --file ../my-mod-1.0.0.jar META-INF com)
```

The descriptor file must end with a newline and use LF line endings.

## 9. Test the mod on the game

```java title="tests/src/test/java/example/MyModSpec.java"
package example;

import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class MyModSpec extends WorldlineSpec {
    @Override protected void define() {
        test("places glass on the first tick", worldline()
                .runtime("b1.7.3")
                .mod("../my-mod-1.0.0.jar")
                .run(context -> {
                    expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:air"));
                    context.tick();
                    expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:glass"));
                }));
    }
}
```

`worldline()` sets this test's runtime and mod. `context.tick()` advances the game one tick; the
game never moves on its own.

## 10. Build the controlled client

The b1.7.3 runtime runs the client inside the test JVM. Build it once from the Worldline
checkout; each command runs its game processes one after another:

```bash
cd /path/to/Worldline
java -cp .worldline/gate/classes tools/smoke/ClientCycle.java controlled-client-tick
java -cp .worldline/gate/classes tools/smoke/TestKitCycle.java testkit-cycle
```

```text
controlled client cycle passed
  processes: 4 (2 mapped client, 2 official client)
  official client oracle: MATCH
TestKit cycle passed
  external Java 8 specs: 11 files, 31 tests
```

The first proves the controlled client equal to the official JAR. The second compiles the
b1.7.3 adapter and runs the bundled example specs on it.

## 11. Run on the game

The runtime needs the adapter, the controlled client and the game libraries next to the runner.
Make a second launcher:

```sh title="~/bin/worldline-b173"
#!/bin/sh
W=/path/to/Worldline
CP="$W/.worldline/dist/testkit/worldline-test-runner-0.3.1.jar"
CP="$CP:$W/.worldline/smokes/testkit-cycle/adapter-classes"
CP="$CP:$W/.worldline/smokes/controlled-client-tick/instrumented-client"
CP="$CP:$W/.worldline/smokes/controlled-client-tick/headless-classes"
CP="$CP:$W/local/workspaces/b1.7.3/minecraft/bin:$W/local/workspaces/b1.7.3/jars/minecraft.jar"
for jar in $(find "$W/local/workspaces/b1.7.3/libraries" -name '*.jar' | sort); do CP="$CP:$jar"; done
exec java -Xmx1g -Djava.awt.headless=true -cp "$CP" worldline.cli.WorldlineCli "$@"
```

Compile both specs and run:

```bash
cd tests
javac -Xlint:-options --release 8 \
  -classpath /path/to/Worldline/.worldline/dist/testkit/worldline-test-api-0.3.1.jar \
  -d build/spec-classes src/test/java/example/*.java
worldline-b173 test run build/spec-classes --provider=worldline.b173.B173TestRuntimeProvider
```

```text
 WORLDLINE TEST  v0.3.1  2 files | 6 selected

16 achievements
151 recipes
 ✓ selectors > glass is block 20 532ms
 ✓ selectors > the diamond sword is read only 32ms
 ✓ doubles 1 8ms
 ✓ doubles 2 5ms
 ✓ doubles 3 6ms
 ✓ places glass on the first tick 43ms

 Tests  0 failed | 6 passed | 0 flaky | 0 skipped | 0 todo
 Duration  707ms
```

Each test got a fresh game. The `achievements` and `recipes` lines are the client's own start-up
output. Pass the provider by class name: the b1.7.3 adapter does not register the `b1.7.3` id.

## Next

- [Your first scenario](first-scenario.md): run a case on the official server twins.
- [Testing your mod](../testing-your-mod/java-specs.md): what to assert, and the other runtimes.
- [Reading results](../reports/reading-results.md): every reporter and artifact.
