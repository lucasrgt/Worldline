---
title: Configure Playtest
description: Ready-made playtest.toml files for the common setups, from the minimal file to the loader, mixed mod types, several loaders, your own game copy, reporters, CI and Doctor pack settings.
status: stable
since: 2.0
order: 1
---

# Configure Playtest

Set up a project with one file, `playtest.toml`, at the project root. Every key is optional, so
copy only the recipe you need; without the file, Playtest runs on the defaults and detects the
loader from your mod. Each key is described in the
[config file reference](../../../reference/playtest/config-reference.md).

## Start with a minimal file

Write it with either command; both refuse to overwrite an existing file:

```bash
./gradlew playtestInit   # Gradle plugin, at the project root
worldline init           # CLI, inside a new tests/worldline project
```

```toml title="playtest.toml"
# Playtest settings for this project. Every key is optional and has a default.
# Keys: docs/reference/playtest/config-reference.md in the Worldline repository.

# Host that runs the game and loads the mods: auto (detected from the mods), vanilla,
# modloader, stationapi or lazuli.
loader = "auto"

[runtime]
# false runs specs without the game.
enabled = true
```

Run the specs with either front end:

```bash
./gradlew worldlineTest   # Gradle plugin
worldline test            # CLI, from the folder that holds playtest.toml
```

## playtest.toml or build.gradle?

`playtest.toml` is the main place: the CLI and the Gradle plugin both read it. The Gradle block
exists only to override the file from the build, for example from a Gradle property in CI. Here
is the same setting both ways:

### playtest.toml

```toml title="playtest.toml"
loader = "stationapi"
```

### build.gradle.kts

```kotlin title="build.gradle.kts"
worldline {
    loader = stationApi()
}
```

The block is `worldline {}` until the rename to `playtest {}`. Settings win in this order:
defaults, then the [user config](user-config.md), then `playtest.toml`, then the Gradle block or a
CLI flag.

## Pick the loader

Name the host when detection is not what you want, and the runtime that runs on it.

```toml title="playtest.toml"
loader = "stationapi"

[runtime]
provider = "stationapi-b1.7.3"
```

A host that cannot load your mod fails before the run and names the host to use. The runtimes
are listed in [runtimes](../overview/runtimes.md).

## Mix mod types

List the other archives your tests need; a ModLoader mod next to a StationAPI mod needs the
lazuli host.

```toml title="playtest.toml"
loader = "lazuli"
mods = ["libs/modloader-mod.jar", "libs/stationapi-mod.jar"]
```

The lazuli host is not available yet: the file validates, and a run fails with `loader lazuli is
not available yet`. Without `loader = "lazuli"`, mixed types fail with `mixing types needs loader
= "lazuli"`.

## Test on several loaders

Run the same tests once per host and compare the results side by side.

```toml title="playtest.toml"
[matrix]
loader = ["modloader", "lazuli"]
```

The matrix is not available yet: the table validates, and a run fails with `[matrix] loader is not
available yet`.

## Use your own game copy

Point Playtest at the folder that holds `minecraft.jar` and `minecraft_server.jar`.

```toml title="playtest.toml"
game_files = "~/minecraft/b1.7.3"
```

A path to your own files belongs to your machine, not the project: put it in the
[user config](user-config.md) instead when the project is shared.

## Choose reporters

Pick how a run prints and which report files it writes.

```toml title="playtest.toml"
[report]
reporters = ["dot", "json", "junit"]
json = "build/playtest/report.json"
junit = "build/playtest/junit.xml"
```

The reporters are described in [reading results](../reports/reading-results.md).

## Run in CI

Keep CI output plain and its files where your CI collects them.

```toml title="playtest.toml"
[runtime]
enabled = false

[report]
reporters = ["default", "junit"]
junit = "build/test-results/playtest.xml"
artifacts = "build/playtest-artifacts"
```

Flags that only make sense in CI stay on the command line, and a flag wins over the file:

```bash
worldline test --ci --no-unicode   # fail on a left-over .only(), plain status words
```

The full setup is in [running in CI](../ci/running-in-ci.md).

## Set pack settings for the Doctor

Give `worldline doctor` the variant your pack runs on and the findings you already accepted.

```toml title="playtest.toml"
[doctor]
base = "stationapi"
suppressions = ["doctor-suppressions.json"]
```

Run the Doctor from the folder that holds `playtest.toml`. A `--base` on the command line wins
over `base`; see [testing a modpack](../testing-a-modpack/modpacks.md).

## Next

- [User config](user-config.md): settings for every project on your machine.
- [Move from the old files](migrate.md): `worldline-test.properties` and `worldline.toml`.
