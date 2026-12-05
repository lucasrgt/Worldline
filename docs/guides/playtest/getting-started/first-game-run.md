---
title: Run a spec on the game
description: Build a small mod, test it with a Java spec, and run the spec on the controlled Beta 1.7.3 client, headless.
status: stable
since: 2.0
order: 2
---

# Run a spec on the game

Test a mod on Beta 1.7.3: build a small mod, write a spec that ticks the game, and run it on the
controlled client inside the test JVM. No window opens.

You need the runner and the `worldline` launcher from [your first spec](first-spec.md), and a
Worldline clone where `java tools/harness/Gate.java --runtime` passes, so the official JARs and the
RetroMCP workspace sit in `local/`. The controlled client is a RetroMCP recompile of the official
client that Worldline checks against the official JAR on every tick.

## 1. Write a mod to test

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

## 2. Test the mod on the game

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

## 3. Build the controlled client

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

## 4. Run on the game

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

- [Your first scenario](first-scenario.md): run a case on the official server.
- [Mods in Java specs](../testing-your-mod/java-specs.md): what to assert, and the other runtimes.
- [Reading results](../reports/reading-results.md): every reporter and artifact.
