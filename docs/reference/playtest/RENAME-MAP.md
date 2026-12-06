---
title: Playtest rename map
description: The TestKit names renamed to Playtest in 2.0, the aliases kept for one release, and the names frozen evidence still binds.
status: stable
since: 2.0
---

# Playtest rename map

Playtest 2.0 renamed the code that said TestKit. Each row says what happened to a name:

- **done**: renamed; the old name is gone.
- **alias**: renamed; the old name still works for one release and prints a warning.
- **kept**: not renamed. Frozen evidence under `evidence/` names it, or it is a published fact.

Evidence is frozen byte for byte, and its smoke sources and descriptors compile against and name
some of these identifiers. Those names stay until the evidence is re-recorded.

## Commands and output

| Before | Now | Status |
| --- | --- | --- |
| `worldline testkit validate\|compile\|run\|diff` | `worldline playtest validate\|compile\|run\|diff` | alias |
| `WORLDLINE_TESTKIT_VALIDATE`, `_COMPILE`, `_RUN`, `_DIFF`, `_PACKAGE`, `_RELEASE`, `_ARTIFACT_LOCK` | `WORLDLINE_PLAYTEST_...` | done |
| usage text `worldline testkit <validate\|compile\|run\|diff>` | `worldline playtest ...` | done |

## Java packages and classes

| Before | Now | Status |
| --- | --- | --- |
| `worldline.cli.TestKitCommand` | `worldline.cli.PlaytestCommand` | done |
| `TestKitPackage`, `TestKitReleaseCheck` | `PlaytestPackage`, `PlaytestReleaseCheck` | done |
| gate `TestKitRelease` | `PlaytestRelease` | done |
| `TestKit2CliTest`, `TestKitContractTest`, `TestKitGuiContractTest`, `TestKit2RunnerTest` | `PlaytestCliTest`, `PlaytestContractTest`, `PlaytestGuiContractTest`, `PlaytestRunnerTest` | done |
| package `worldline.testkit` (runner and model) | | kept: 94 frozen smoke sources import it and 78 descriptors bind its classes |
| package `worldline.modloader.testkit` | | kept: the m767 descriptor and the m785 fixture name `LegacyTestRuntimeProvider` |
| `TestKitMaturityFixture`, `TestKitMaturityEvidence` | | kept: frozen smoke sources import them |
| module name `testkit` (`.worldline/build/classes/testkit`) | | kept: descriptors list it in `cycle.compile.products` |

## Paths

| Before | Now | Status |
| --- | --- | --- |
| `playtest/release/testkit.properties` | `playtest/release/playtest.properties` | done |
| `playtest/release/testkit-artifacts.lock` | `playtest/release/playtest-artifacts.lock` | done |
| `playtest/packaging/TestKitPackage.java` | `playtest/packaging/PlaytestPackage.java` | done |
| `.worldline/dist/testkit/` | `.worldline/dist/playtest/` | done |
| `.worldline/testkit2/` (default `--work`) | `.worldline/playtest/` | done |
| `~/.gradle/caches/worldline-testkit/<version>/` | `~/.gradle/caches/worldline-playtest/<version>/` | done |
| `oracles/protocol/runners/TestKitCycle.java` | `oracles/protocol/runners/PlaytestCycle.java` | done; frozen `runner.source` resolves through `SmokeDiscovery` |
| `oracles/protocol/runners/M620StationapiTestkitDriverCycle.java` | `M620StationapiPlaytestDriverCycle.java` | done; same |
| `oracles/protocol/runners/M767ModloaderForgeTestkitProviderCycle.java` | `M767ModloaderForgePlaytestProviderCycle.java` | done; same |
| evidence ids `testkit-cycle`, `m620-stationapi-testkit-driver`, `m767-modloader-forge-testkit-provider` and `.worldline/smokes/testkit-cycle/` | | kept: evidence ids are opaque and frozen |
| `games/b1.7.3/adapters/server/src/testkit/` | | kept: descriptors list it in `cycle.inputs` |
| `loaders/modloader-forge/adapter/testkit-src/` | | kept: the m767 descriptor names it |
| `docs/reference/testkit.md` | | kept as the index page |

## Flags, properties and formats

| Before | Now | Status |
| --- | --- | --- |
| `LegacyProfilerQualificationLauncher --prepare-testkit-all` | `--prepare-playtest-all` | done |
| prepared-client file `worldline-testkit.properties` | `worldline-playtest.properties` | done; re-prepare the clients |
| schema `worldline.legacy-testkit-client.v1` | `worldline.legacy-playtest-client.v1` | done |
| system property `worldline.legacy.testkit.hud.capture` | `worldline.legacy.playtest.hud.capture` | done |
| smoke descriptor keys `testkit.contract`, `.fixture`, `.actions`, `.observations`, `.binding`, `.evidence` | `playtest.*` | done; readers take the frozen `testkit.*` spelling, and a descriptor may not set both |
| `qualification.testkit`, `qualification.testkit.reason` | `qualification.playtest`, `qualification.playtest.reason` | done; same |
| GitHub release tag `testkit-v<version>` | | kept: the published plugin resolves this URL |
| Gradle plugin display name, JAR `Implementation-Title`, POM `<name>` | `Worldline Playtest` | done |
| Maven group `io.github.lucasrgt.worldline` | `org.lazuria` | done |

## Project configuration

| Before | Now | Status |
| --- | --- | --- |
| `worldline-test.properties`, `worldline.toml` (project) | `playtest.toml` | alias: read for one release, with a warning pointing at `worldline playtest migrate` |
| `~/.worldline/config.toml` (user) | `~/.config/playtest/config.toml`; on Windows `%APPDATA%\playtest\config.toml` | alias: read for one release, with a warning |
| `worldline migrate` | `worldline playtest migrate` | alias |
| Gradle extension `worldline {}` | `playtest {}` | done; the plugin id changed too, so build files change anyway |
| `-PworldlineGameFiles` of `worldlineConfigure` | `-PplaytestGameFiles` | alias |
| package `worldline.projectconfig` | | kept: holds no TestKit name |

## Public Java API

| Before | Now | Status |
| --- | --- | --- |
| package `worldline.test` (spec API) | `org.lazuria.playtest` | done |
| `WorldlineSpec` | `PlaytestSpec` | done |
| `worldline.test.Worldline.*` (`test`, `describe`, `each`, `block`, `item`, `pos`, ...) | `org.lazuria.playtest.Playtest.*` | done |
| `worldline()` test-case builder | `game()`; `new TestCaseBuilder()` for a raw `TestContext` body | done |
| `worldline.test.Expect` | `org.lazuria.playtest.Expect` | done |
| plugin id `io.github.lucasrgt.worldline-playtest` | `org.lazuria.playtest` | done |

`worldline.test` keeps `WorldlineSmokeAwait` and five small adapters (`WorldlineSpec`, `Worldline`,
`Expect`, `TestContext`, `WorldlineAwait`) that cover only what frozen smoke sources call. New specs
use `org.lazuria.playtest`.

The engine keeps the Worldline name where users meet the evidence (`toMatchVanilla`, evidence ids).
