---
title: Install Playtest
description: Add Playtest to your mod project and run its tests on the official Beta 1.7.3 game.
status: draft
since: 2.0
order: 0
---

# Install Playtest

Add Playtest to your mod and run your first test on the real game.

## Quick start

1. Add the Playtest plugin to your build.
2. Run the tests.
3. Read the report.

### Gradle (Kotlin)

```kotlin title="build.gradle.kts"
plugins {
    id("org.lazuria.playtest") version "0.3.1"
}
```

```bash
./gradlew playtest
```

### Gradle (Groovy)

```groovy title="build.gradle"
plugins {
    id 'org.lazuria.playtest' version '0.3.1'
}
```

```bash
./gradlew playtest
```

### Command line

```bash
playtest test build/libs/my-mod.jar
```

No Gradle build, as with most ModLoader mods and jar-mods? Download the command line from the
[releases page](https://github.com/lazuria-org/worldline/releases).

## System requirements

- JDK 21 to run Playtest.
- Gradle 8 or newer, if you use the plugin.
- Linux, macOS or Windows.

The game itself runs on Java 8. Playtest downloads that JDK for you.

## Game files

On the first run with runtime enabled, Playtest fetches the official Beta 1.7.3 client JAR from Mojang
and Temurin Java 8 into your user cache (`~/.cache/playtest`), verifying each by SHA-256 hash. Nothing
from Mojang is shipped with Playtest.

To use your own copy instead, point Playtest at it:

```kotlin title="build.gradle.kts"
playtest {
    gameDir = file("/path/to/.minecraft")
}
```

## playtest.toml

You don't need one to start: Playtest works with its defaults and reads the rest from your mod. Create one when you
want to change a setting:

```bash
./gradlew playtestInit
```

This writes a short, commented `playtest.toml` at the root of your project. Without Gradle, run `playtest init`.

## Loader

The loader is the game your mods run in. Playtest picks it from your mod:

| Your mod | Loader |
| --- | --- |
| ModLoader or ModLoaderMP mod | `modloader` |
| StationAPI mod | `stationapi` |
| Jar-mod | `vanilla` |
| A mod from another version, such as a Forge mod for 1.2.5 | `lazuli` |
| Mods of different kinds together | `lazuli` |

To choose it yourself:

```toml title="playtest.toml"
loader = "stationapi"
```

`lazuli` loads ModLoader, ModLoaderMP, Forge, StationAPI and jar-mods in one game. Mods made for another version of
the game load through a cross-era bridge; today that bridge covers Forge mods for 1.2.5. List the mods to load with it:

```toml title="playtest.toml"
loader = "lazuli"
mods = [
  "build/libs/my-mod.jar",
  "libs/other-mod.zip",
]
```

## Next

- [Write your first test](first-spec.md)
- [Test a modpack](../testing-a-modpack/modpacks.md)
