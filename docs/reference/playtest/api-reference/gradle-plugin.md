---
title: Gradle plugin
description: Tasks, extension properties, Gradle properties and discovery rules of the io.github.lucasrgt.worldline.test plugin.
status: stable
since: 2.0
order: 5
---

# Gradle plugin

The plugin `io.github.lucasrgt.worldline.test` runs Java specs and scenarios from a Gradle build.
It starts the same `worldline.cli.WorldlineCli` the command line uses, in a separate JVM. Its
source is `testkit/gradle-plugin/`; this tree builds version
<!-- worldline:value playtest.release.version -->0.3.1<!-- /worldline:value -->.

```kotlin title="tests/worldline/build.gradle.kts"
plugins { id("io.github.lucasrgt.worldline.test") version "0.3.1" }

worldline {
    runtime.set("b1.7.3")
    oracleProfile.set("b173-local")
    noRuntime.set(false)
}
```

Applying the plugin applies `java`, adds the source set `worldlineTest` (sources
`src/test/java`, resources `src/test/resources`), compiles it with `--release` from `javaRelease`
and `-Xlint:all,-options -Werror`, and makes `check` depend on `worldlineTest`.

## Tasks

```text
./gradlew worldlineTest                 # worldline test run, reporters default,agent,junit
./gradlew worldlineTestList             # worldline test list
./gradlew worldlineTestInspect          # worldline test inspect
./gradlew worldlineTestWatch            # worldline test watch
./gradlew worldlineTestMinimize         # worldline test minimize
./gradlew worldlineTestUpdateSnapshots  # worldline test run --update-snapshots
./gradlew worldlineScenarioValidate     # worldline testkit validate <scenarioFile>
./gradlew worldlineScenario             # worldline testkit run <scenarioFile>
./gradlew worldlineDoctor               # check JDK, sources and the official JARs
./gradlew worldlineVerifyOracle         # verify the official JAR hashes
./gradlew worldlineAcquireRuntime       # download and verify the official client JAR
./gradlew worldlineConfigure            # write a profile to ~/.worldline/config.toml
./gradlew worldlineMappings             # worldline semantics show
```

The test tasks pass `--seed`, `--runtime-lock=.local/official-runtime.lock`,
`--artifacts=build/worldline/results`, `--snapshots=snapshots`, and either `--provider` or
`--no-runtime`. `worldlineTest` also writes JUnit XML to
`build/test-results/worldlineTest/TEST-worldline.xml`.

`worldlineScenario` passes `--work=build/worldline/scenarios`,
`--out=build/worldline/scenarios/last.trace` and `--diff-out=build/worldline/scenarios/last.diff`,
plus `--baseline` and `--candidate` when they are set, and runs with `-Xmx1g`.

`worldlineAcquireRuntime` downloads the client JAR only when it is missing, and the server JAR too
with `-Pworldline.acquireServer=true`. A download whose size or SHA-256 differs is deleted.

`worldlineConfigure` takes `-PworldlineClientJar=PATH` (required), `-PworldlineServerJar`,
`-PworldlineRetroMcpRoot` and `-PworldlineProfile` (default `b173-local`). It refuses to overwrite
an existing profile.

## Extension

| Property | Type | Default | Use |
| --- | --- | --- | --- |
| `runtime` | `String` | `b1.7.3`, or `worldline.toml` | Descriptive |
| `oracleProfile` | `String` | `b173-local`, or `worldline.toml` | Profile in `~/.worldline/config.toml` |
| `provider` | `String` | `worldline.b173.B173TestRuntimeProvider` | `--provider` |
| `seed` | `Long` | `173` | `--seed` |
| `javaRelease` | `Integer` | `8` | `--release` of the spec compile |
| `noRuntime` | `Boolean` | `false`, or `worldline.toml` | `--no-runtime` |
| `productClasspath` | file collection | discovered | Added to the spec compile and run classpath, and `--classpath` |
| `modFiles` | file collection | discovered | `--mod`; more than one file fails |
| `scenarioFile` | file | none | The scenario of `worldlineScenario` |
| `baselineTrace` | file | none | `--baseline` |
| `candidateCommand` | `String` | none | `--candidate` |

## Discovery

When `productClasspath` is empty, the plugin adds `build/classes/java/main` and
`build/resources/main` of the repository that holds the test project. When `modFiles` is empty,
it takes the single JAR in that repository's `build/libs`; more than one fails with `multiple mod
JARs detected; set worldline.modFiles explicitly`. The repository is two levels above a project in
`tests/worldline`, else the project itself.

## Distribution

The plugin adds `worldline-test-api-<version>.jar` to the spec compile and
`worldline-test-runner-<version>.jar` to the run. It looks for them, with their pinned SHA-256, in
the Gradle property `worldline.distributionDir`, else in
`~/.gradle/caches/worldline-testkit/<version>/`, and downloads them from the
`testkit-v<version>` GitHub release when absent. A hash mismatch fails with `Worldline artifact
hash mismatch`.

The runner JAR does not hold the runtime adapters. A spec that runs on the game needs the
provider classes on `productClasspath`; see [runtimes](../../../guides/playtest/overview/runtimes.md).
