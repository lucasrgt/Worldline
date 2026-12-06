---
title: Gradle plugin
description: The org.lazuria.playtest plugin's tasks, playtest block and source set in 2.0, and the tasks, extension properties, Gradle properties and discovery rules of today's release.
status: draft
since: 2.0
order: 7
---

# Gradle plugin

Look up a task, a property of the `playtest {}` block or how the plugin finds your mod. The plugin runs Java specs
and scenarios from a Gradle build, with the same options as the `playtest` command line.

## In 2.0

```kotlin title="build.gradle.kts"
plugins {
    id("org.lazuria.playtest") version "2.0.0"
}
```

| Task | Does |
| --- | --- |
| `playtest` | Runs specs, scenarios and checks; takes every [CLI option](cli.md#options) |
| `playtestInit` | Writes a short, commented `playtest.toml`; never overwrites |
| `playtestMinimize` | Shrinks a failing test to its fewest named steps |
| `playtestDoctor` | Checks a modpack's mods |
| `playtestLock` | Rewrites `playtest.lock` from the modpack's mod files |
| `playtestHeal` | Writes a copy of your world with moved ids fixed |

| Setting | Value |
| --- | --- |
| Specs | `src/playtest/java`, compiled with `--release 8` |
| Scenarios, fixtures, environments | `src/playtest/scenarios`, `src/playtest/fixtures`, `src/playtest/environments` |
| Override block | `playtest {}`; it wins over `playtest.toml` |
| Reports | `build/playtest/` |
| `check` | Depends on `playtest` |

Planned for 2.0. Today the plugin is release
<!-- worldline:value playtest.release.version -->0.3.1<!-- /worldline:value -->, published under its pre-2.0
plugin id from the [releases page](https://github.com/lazuria-org/worldline/releases), with the tasks and
properties below.

## Today

The plugin reads `playtest.toml` next to the build file, and the user config, through the same
code as the CLI; see the [config file reference](../config-reference.md). A `worldline {}` block
only overrides them:

```kotlin title="build.gradle.kts"
worldline {
    seed.set(42L)   // wins over seed under [runtime] in playtest.toml
}
```

Without `playtest.toml` the plugin runs on the defaults and detects the loader from your mod.
An unknown key in `playtest.toml` fails the build at configuration time. Without `playtest.toml`,
an old `worldline.toml` is read for one release, with a warning.

Applying the plugin applies `java`, adds the source set `worldlineTest` (sources
`src/test/java`, resources `src/test/resources`), compiles it with `--release` from `javaRelease`
and `-Xlint:all,-options -Werror`, and makes `check` depend on `worldlineTest`.

### Tasks

```text
./gradlew worldlineTest                 # worldline test run, reporters default,agent,junit
./gradlew worldlineTestList             # worldline test list
./gradlew worldlineTestInspect          # worldline test inspect
./gradlew worldlineTestWatch            # worldline test watch
./gradlew worldlineTestMinimize         # worldline test minimize
./gradlew worldlineTestUpdateSnapshots  # worldline test run --update-snapshots
./gradlew worldlineScenarioValidate     # worldline playtest validate <scenarioFile>
./gradlew worldlineScenario             # worldline playtest run <scenarioFile>
./gradlew worldlineDoctor               # check JDK, sources and the official JARs
./gradlew worldlineVerifyOracle         # verify the official JAR hashes
./gradlew worldlineAcquireRuntime       # download and verify the official client JAR
./gradlew worldlineConfigure            # write game_files to the user config
./gradlew worldlineMappings             # worldline semantics show
./gradlew playtestInit                  # write a short playtest.toml; never overwrites
```

Before a run, the test tasks check the [loader](../config-reference.md#loader) against `modFiles`
plus `mods` from `playtest.toml`, and fail with the same messages as the CLI.

The test tasks pass `--seed`, `--world`, `--runtime-lock`, `--artifacts`, `--snapshots`, either
`--provider` or `--no-runtime`, and `--overlay` and the spec class when `playtest.toml` sets them.
`worldlineTest` also passes `--reporter`, `--junit` and `--json`. Each value comes from the key of
the same meaning in `playtest.toml`, so by default JUnit XML lands in
`build/test-results/worldlineTest/TEST-worldline.xml`. With `game_jdk` set, the test and scenario
tasks run on that JDK.

`worldlineScenario` passes `--work=build/worldline/scenarios`,
`--out=build/worldline/scenarios/last.trace` and `--diff-out=build/worldline/scenarios/last.diff`,
plus `--baseline` and `--candidate` when they are set, and runs with `-Xmx1g`.

`worldlineAcquireRuntime` downloads the client JAR only when it is missing, and the server JAR too
with `-Pworldline.acquireServer=true`. A download whose size or SHA-256 differs is deleted.

`worldlineConfigure` takes `-PworldlineGameFiles=DIR` (required), the folder with
`minecraft.jar` and `minecraft_server.jar`, and writes `game_files` to the
[user config](../../../guides/playtest/configuration/user-config.md). It refuses to replace an
existing `game_files`. The old `-PworldlineClientJar` fails with a message naming the new
property.

### Extension

A default written as a key, such as `runtime.seed`, comes from `playtest.toml`, then the built-in
default of that key.

| Property | Type | Default | Use |
| --- | --- | --- | --- |
| `runtime` | `String` | `game` | Descriptive |
| `oracleProfile` | `String` | `b173-local`, or `profile` of an old `worldline.toml` | Profile in the old `~/.worldline/config.toml` |
| `provider` | `String` | `runtime.provider` | `--provider` |
| `seed` | `Long` | `runtime.seed` | `--seed` |
| `javaRelease` | `Integer` | `8` | `--release` of the spec compile |
| `noRuntime` | `Boolean` | `runtime.enabled`, inverted | `--no-runtime` |
| `productClasspath` | file collection | `classpath`, else discovered | Added to the spec compile and run classpath, and `--classpath`; `setFrom` replaces the file's entries |
| `modFiles` | file collection | discovered | `--mod`, together with `mods` from `playtest.toml`; more than one archive fails as not available yet |
| `scenarioFile` | file | none | The scenario of `worldlineScenario` |
| `baselineTrace` | file | none | `--baseline` |
| `candidateCommand` | `String` | none | `--candidate` |
| `loader` | `String` | `loader` | Host, set with `vanilla()`, `modLoader()`, `stationApi()` or `lazuliLoader()` |
| `matrix.loaders` | list | `matrix.loader` | Set with `matrix { loader(modLoader(), lazuliLoader()) }` |

### Official JARs

The doctor, verify and acquire tasks find each official JAR in this order: the Gradle property
(`worldline.clientJar`, `worldline.serverJar`), the environment variable (`WORLDLINE_CLIENT_JAR`,
`WORLDLINE_SERVER_JAR`), `game_files` from `playtest.toml` or the user config, the
`oracleProfile` of the old `~/.worldline/config.toml` when the new user config is absent,
`WORLDLINE_ARTIFACT_ROOT/b1.7.3/`, then `.local/oracles/b1.7.3/` in the project. A relative path
starts at the project folder.

### Discovery

When `productClasspath` is empty, the plugin adds `build/classes/java/main` and
`build/resources/main` of the repository that holds the test project. When `modFiles` is empty,
it takes the single JAR in that repository's `build/libs`; more than one fails with `multiple mod
JARs detected; set worldline.modFiles explicitly`. The repository is two levels above a project in
`tests/worldline`, else the project itself.

### Distribution

The plugin adds `worldline-test-api-<version>.jar` to the spec compile and
`worldline-test-runner-<version>.jar` to the run. It looks for them, with their pinned SHA-256, in
the Gradle property `worldline.distributionDir`, else in `<cache>/<version>/` where `cache` comes
from `playtest.toml` or the user config, else in `~/.gradle/caches/worldline-testkit/<version>/`,
and downloads them from the
`testkit-v<version>` GitHub release when absent. A hash mismatch fails with `Worldline artifact
hash mismatch`.

The runner JAR does not hold the runtime adapters. A spec that runs on the game needs the
provider classes on `productClasspath`; see [runtimes](../../../guides/playtest/overview/runtimes.md).
