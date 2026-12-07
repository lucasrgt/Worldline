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

## Plugin surface

```kotlin title="build.gradle.kts"
plugins {
    id("org.lazuria.playtest") version "<!-- worldline:value playtest.release.version -->0.3.1<!-- /worldline:value -->"
}
```

| Task | Does |
| --- | --- |
| `playtest` | Runs specs and checks; takes every [CLI option](cli.md#options) |
| `playtestInit` | Writes `playtest.toml` and creates `src/playtest/java`; never overwrites |
| `playtestMinimize` | Shrinks a failing test to its fewest named steps |
| `playtestDoctor` | Checks a modpack's mods (`--run`, `--against`, `--only`, `--without`) |
| `playtestLock` | Rewrites `playtest.lock` from the modpack's current mod files |
| `playtestHeal` | Writes a healed world copy across moved IDs (`--against`, `--world`) |

| Setting | Value |
| --- | --- |
| Specs | `src/playtest/java` (or `specs` in `playtest.toml`), compiled with `--release 8` |
| Override block | `playtest {}`; it wins over `playtest.toml` |
| Reports | `build/playtest/` (`report.html`, `report.json`, `junit.xml`, `artifacts/`) |
| `check` | Depends on `playtest` |

The pre-2.0 preview plugin version is
<!-- worldline:value playtest.release.version -->0.3.1<!-- /worldline:value --> (resolvable locally via
`mavenLocal()` or `-Pworldline.distributionDir`).

## Configuration and tasks

The plugin reads `playtest.toml` next to the build file, and the user config, through the same
code as the CLI; see the [config file reference](../config-reference.md). A `playtest {}` block
only overrides them:

```kotlin title="build.gradle.kts"
playtest {
    seed.set(42L)   // wins over seed under [runtime] in playtest.toml
}
```

Without `playtest.toml` the plugin runs on the defaults and detects the loader from your mod.
An unknown key in `playtest.toml` fails the build at configuration time. Without `playtest.toml`,
an old `worldline.toml` is read for one release, with a warning.

Applying the plugin applies `java`, adds the source set `playtest` (sources from `specs`, defaulting
to `src/playtest/java`, resources `src/playtest/resources`), compiles it with `--release` from
`javaRelease` and `-Xlint:all,-options -Werror`, and makes `check` depend on `playtest`.

### Tasks

```text
./gradlew playtest                      # run specs, defaults: default,agent,junit reporters + report.html
./gradlew playtestInit                  # write a short playtest.toml and create src/playtest/java
./gradlew playtestMinimize              # shrink a failing test to its fewest named steps
./gradlew playtestDoctor                # check a modpack (with --run, --against, --only, --without)
./gradlew playtestLock                  # update playtest.lock from resolved mods and downloads
./gradlew playtestHeal                  # rewrite a copy of modpack.world across moved IDs
./gradlew worldlineTest                 # compatibility task for playtest
./gradlew worldlineTestList             # list discovered specs and tests
./gradlew worldlineTestInspect          # inspect test metadata
./gradlew worldlineTestWatch            # rerun tests on source change
./gradlew worldlineTestMinimize         # compatibility alias for playtestMinimize
./gradlew worldlineTestUpdateSnapshots  # playtest --update-snapshots
./gradlew worldlineScenarioValidate     # worldline playtest validate <scenarioFile>
./gradlew worldlineScenario             # worldline playtest run <scenarioFile>
./gradlew worldlineDoctor               # check JDK, sources and official JARs
./gradlew worldlineVerifyOracle         # verify official JAR hashes
./gradlew worldlineAcquireRuntime       # download and verify official client JAR
./gradlew worldlineConfigure            # write game_files to user config
./gradlew worldlineMappings             # worldline semantics show
```

Before a run, the test tasks check the [loader](../config-reference.md#loader) against `modFiles`
plus `mods`/`[modpack.mods]` from `playtest.toml`, and fail with the same messages as the CLI.

By default, test reports land in `build/playtest/` (`report.html`, `report.json`, `junit.xml`, and
`artifacts/`). With `game_jdk` set, the runner and scenario tasks launch with that JDK; otherwise
Mojang's Beta 1.7.3 client JAR and Temurin 8 are fetched and SHA-256 verified into the user cache
when runtime acquisition is active.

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
| `modFiles` | file collection | discovered | `--mod`, together with `mods` from `playtest.toml` |
| `gameDir` | directory | unset | Sets `WORLDLINE_CLIENT_JAR` and `WORLDLINE_SERVER_JAR` from that folder |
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

The plugin adds `worldline-test-api-<version>.jar` to the `playtest` compile classpath and
`worldline-test-runner-<version>.jar` to the run classpath. It checks, with pinned SHA-256 hashes
from the bundled artifact lock, `-Pworldline.distributionDir` (`PLAYTEST_DISTRIBUTION_DIR`), `<cache>/dist/<version>/`,
then `~/.m2/repository/`, falling back to a release download when absent. A hash mismatch fails
with `Playtest artifact hash mismatch`.

The runner JAR bundles the portable runtime adapters (`b173-server`, `modloader-b1.7.3`,
`forge-b1.7.3`, `stationapi-b1.7.3`) via `META-INF/services/org.lazuria.playtest.TestRuntimeProvider`.
The official Beta 1.7.3 client adapter lives in the Worldline checkout when needed; see
[runtimes](../../../guides/playtest/overview/runtimes.md).
