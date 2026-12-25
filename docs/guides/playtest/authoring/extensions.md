---
title: Extensions
description: Add your own methods to ctx with a context extension, package matchers, fixtures and rotation tables as an artifact, list extensions in playtest.toml, and publish your mod's extension for addon and pack authors.
status: draft
since: 2.0
order: 2
---

# Extensions

An extension is a JAR that teaches Playtest about a mod: how to read its machines, how to check them, and the
fixtures to test them in. Write one for your own tests, then publish it so addon and modpack authors can test against
your mod with the same tools.

## What an extension holds

| Part | Written as | Used in a test as |
| --- | --- | --- |
| Context extension | A class with a `GameContext` constructor | `ctx.ext(Energy.class).at(cell)` |
| Matchers | `@Matcher` methods; see [custom matchers](custom-matchers.md) | `expect(cell).to(EnergyMatchers::storesEnergy, 500)` |
| Fixtures | Files in `playtest/fixtures/` | `game().fixture("examplemod:reactor_room")` |
| Environments | Files in `playtest/environments/` | `game().environment("examplemod:blackout")` |
| Machine maps | Files in `playtest/machines/`; see [machines](../learn/machines.md#name-a-mods-slots) | `container().put(slot("input"), item)` |
| Port adapters | `energy(...)`, `fluids(...)` and `gases(...)` in `register`; see [machines](../learn/machines.md#write-an-adapter) | `handle.energy().charge(500)` |
| Rotation tables | `rotation(...)` in `register` | Turning your blocks with `rotations(ALL)` |

Logic lives in Java; data lives in files. Every part is optional.

## Add methods to ctx

A context extension is a class that gets the test's [`ctx`](test-context.md) and offers methods for your content:

```java title="src/playtest/java/example/Energy.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameContext;

public final class Energy {
    private final GameContext ctx;

    public Energy(GameContext ctx) {
        this.ctx = ctx;
    }

    public EnergyCell at(BlockAt cell) {
        return new EnergyCell(cell);
    }
}
```

What `at` returns should keep the block and read it when asked. A copy of the values would still show the old ones when
`within` checks again a tick later:

```java title="src/playtest/java/example/EnergyCell.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.Pos;

public final class EnergyCell {
    private final BlockAt block;

    EnergyCell(BlockAt block) {
        this.block = block;
    }

    public Pos pos() { return block.pos(); }
    public int stored() { return (Integer) block.tileEntity().nbt("energy"); }
    public int capacity() { return (Integer) block.tileEntity().nbt("capacity"); }
}
```

Register it in the extension class:

```java title="src/playtest/java/example/ExampleModPlaytest.java"
package example;

import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.Registry;

public final class ExampleModPlaytest implements PlaytestExtension {
    @Override public void register(Registry registry) {
        registry.context(Energy.class, Energy::new);
    }
}
```

Each attempt gets its own `Energy`, so it can keep state for one test without leaking into the next:

```java
BlockAt cell = ctx.place(block("examplemod:energy_cell")).at(8, 65, 8);
expect(ctx.ext(Energy.class).at(cell).stored()).toBe(500);
```

## Ship rotation tables

`rotations(ALL)` turns vanilla blocks with their metadata. For your blocks, give the metadata each block takes facing
north, east, south and west:

```java
registry.rotation("examplemod:pump", 2, 5, 3, 4);
```

Without a table, a block in the fixture with metadata other than 0 fails the rotated test with
`examplemod:pump has no rotation table; rotation 90 would keep its metadata 2`. When a block's metadata is not a
direction, say so with a table of no values: `registry.rotation("examplemod:lamp")`.

## Package an extension

Build the extension as its own JAR, next to your mod. It depends on the Playtest API only at compile time:

```kotlin title="examplemod-playtest/build.gradle.kts"
plugins {
    `java-library`
    `maven-publish`
}

group = "com.example"
version = "1.2.0"

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(8)) }
}

dependencies {
    compileOnly("org.lazuria:playtest-api:2.0.0")
}
```

Playtest finds the extension class with Java's ServiceLoader, so the JAR lists it in a services file. Fixtures and
environments go under `playtest/` in the resources:

```text
examplemod-playtest/src/main/
  java/example/ExampleModPlaytest.java
  java/example/Energy.java
  java/example/EnergyMatchers.java
  resources/META-INF/services/org.lazuria.playtest.PlaytestExtension   # one line: example.ExampleModPlaytest
  resources/playtest/fixtures/reactor_room.fixture
  resources/playtest/environments/blackout.toml
```

Fixtures and environments from an extension are named with your mod id, `examplemod:reactor_room`, so they never
clash with the project's own. The extension class gives that id:

```java
@Override public String mod() {
    return "examplemod";
}
```

## List extensions in playtest.toml

A project uses an extension by its Maven coordinates:

```toml title="playtest.toml"
extensions = [
  "com.example:examplemod-playtest:1.2.0",
]
```

The Gradle plugin resolves them from the project's repositories, and the command line from Maven Central. Extensions
in the project's own `src/playtest/java` need no entry. An extension that can't be found fails before any test:

```playtest-output
 ERROR  extension com.example:examplemod-playtest:1.2.0 not found
        searched: mavenCentral, https://maven.example.com/releases
```

## Publish your mod's extension

Addon authors and modpack authors test against your mod. Give them the same matchers and fixtures you use:

- Release the extension with each release of your mod, with the same version number, so the two always match.
- Keep matcher names and fixture names stable across versions; a renamed matcher breaks their tests, not yours.
- Put a fixture for each machine in the extension, so an addon can start from a working setup.
- Publish to a Maven repository and give the line for `extensions` in your mod's README.

## Next

- [Declarative checks](declarative-checks.md)
- [Custom matchers](custom-matchers.md)
