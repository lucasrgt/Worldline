---
title: Configure Playtest
description: Ready-made playtest.toml files for the common setups, from the minimal file to the loader, mixed mod types, several loaders, your own game copy, reporters, CI and modpacks.
status: draft
since: 2.0
order: 1
---

# Configure Playtest

Set up a project with one file, `playtest.toml`, at the project root. Every key is optional, so copy only the recipe
you need. Without the file, Playtest runs on its defaults and detects the loader from your mod. Each key is described
in the [config file reference](../../../reference/playtest/config-reference.md).

## Start with a minimal file

```bash
./gradlew playtestInit   # with Gradle
playtest init            # without Gradle
```

Both write a short, commented file and never overwrite an existing one:

```toml title="playtest.toml"
# Playtest settings for this project. Every key is optional and has a default.

# The loader that runs the game and your mods: auto (detected from the mods), vanilla,
# modloader, forge, stationapi or lazuli.
loader = "auto"

[runtime]
# The world seed of tests that don't set their own.
seed = 173
```

## playtest.toml or build.gradle.kts?

`playtest.toml` is the main place: the Gradle plugin and the `playtest` command line both read it. The Gradle block
only overrides the file from the build, for example from a Gradle property in CI. The same setting both ways:

### playtest.toml

```toml title="playtest.toml"
loader = "stationapi"
```

### build.gradle.kts

```kotlin title="build.gradle.kts"
playtest {
    loader = stationApi()
}
```

Settings win in this order, high to low: a command-line option or the Gradle block, then `playtest.toml`, then the
[user config](user-config.md), then the default. Today the Gradle block is named `worldline {}`.

## Pick the loader

Name the loader when detection isn't what you want:

```toml title="playtest.toml"
loader = "stationapi"
```

A loader that can't load your mod fails before the run and names the loader to use. What each loader can do today
is in [mods in Java specs](../testing-your-mod/java-specs.md#know-what-each-loader-can-do-today).

## Mix mod types

List the other mods your tests need. A ModLoader mod next to a StationAPI mod needs the `lazuli` loader, which runs
them in one game:

```toml title="playtest.toml"
loader = "lazuli"
mods = ["libs/modloader-mod.jar", "libs/stationapi-mod.jar"]
```

Without `loader = "lazuli"`, mixed types fail with `mixing types needs loader = "lazuli"`. The `lazuli` loader is
planned for 2.0; today a run fails with `loader lazuli is not available yet`.

## Test on several loaders

Run the same tests once per loader and compare the results side by side:

```toml title="playtest.toml"
[matrix]
loader = ["modloader", "lazuli"]
```

Planned for 2.0; today the table validates, and a run fails with `[matrix] loader is not available yet`.

## Use your own game copy

Playtest downloads the official game files on the first run. To use a folder that already holds `minecraft.jar` and
`minecraft_server.jar`:

```toml title="playtest.toml"
game_files = "~/minecraft/b1.7.3"
```

A path on your machine doesn't belong in a shared project: put it in the [user config](user-config.md) instead.

## Choose reporters

Pick what a run prints and which report files it writes:

```toml title="playtest.toml"
[report]
reporters = ["dot", "json", "junit"]
```

The files land in `build/playtest/`. The reporters are described in
[reading results](../reports/reading-results.md).

## Set up CI

CI needs no file of its own. Playtest turns on CI mode when `CI=true`, and CI-only flags stay on the command line,
where a flag wins over the file:

```bash
./gradlew playtest --bail=1 --reporter=default,junit
```

See [running in CI](../ci/running-in-ci.md).

## Describe a modpack

A modpack's mods, their order and their config files live in `[modpack]`:

```toml title="playtest.toml"
[modpack]
name = "Skyblock Classic"
loader = "lazuli"
mods = ["pack/mods/*.jar"]
```

The whole table is in [test a modpack](../testing-a-modpack/modpacks.md#describe-the-modpack).

## Next

- [User config](user-config.md): settings for every project on your machine.
- [Move to playtest.toml](migrate.md): from `worldline-test.properties` and `worldline.toml`.
