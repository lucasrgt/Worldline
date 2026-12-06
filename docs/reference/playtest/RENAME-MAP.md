---
title: Playtest rename map
description: Every identifier, path, command, flag and format name the Playtest docs use that still says TestKit, with the proposed Playtest name.
status: draft
since: 2.0
---

# Playtest rename map

The product is Playtest. The code still says TestKit in the names below, and the docs quote them
as they are so every example runs. Each row gives the proposed name for the rename. Rows marked
"keep" are released or published names that need a compatibility alias rather than a rename.

## Commands and output

| Current | Proposed | Notes |
| --- | --- | --- |
| `worldline testkit validate\|compile\|run\|diff` | `worldline playtest validate\|compile\|run\|diff` | keep `testkit` as an alias for one release |
| `WORLDLINE_TESTKIT_VALIDATE=PASS` | `WORLDLINE_PLAYTEST_VALIDATE=PASS` | parsed by scripts |
| `WORLDLINE_TESTKIT_COMPILE=PASS` | `WORLDLINE_PLAYTEST_COMPILE=PASS` | |
| `WORLDLINE_TESTKIT_RUN=PASS\|FAIL` | `WORLDLINE_PLAYTEST_RUN=PASS\|FAIL` | |
| `WORLDLINE_TESTKIT_DIFF=MATCH\|DIVERGED` | `WORLDLINE_PLAYTEST_DIFF=MATCH\|DIVERGED` | |
| `WORLDLINE_TESTKIT_PACKAGE=PASS` | `WORLDLINE_PLAYTEST_PACKAGE=PASS` | |
| usage text `worldline testkit <validate\|compile\|run\|diff>` | `worldline playtest ...` | `WorldlineCli.usage` |

## Java packages and classes

| Current | Proposed |
| --- | --- |
| package `worldline.testkit` (`TestRunner`, `RunnerOptions`, `DefaultReporter`, `VerboseReporter`, `DotReporter`, `AgentReporter`, `JsonReporter`, `JUnitReporter`, `CompositeReporter`, `DomainScenarioRunner`, `ScenarioRunnerOptions`, `ObservationEvaluator`, `DomainTraceDiff`) | `worldline.playtest` |
| package `worldline.testkit` in `playtest/model` (`TestReporter`, `TestResult`, `TestRunResult`, `TestStatus`) | `worldline.playtest` |
| package `worldline.modloader.testkit` (`ModLoaderTestRuntimeProvider`, `ForgeTestRuntimeProvider`) | `worldline.modloader.playtest` |
| `worldline.cli.TestKitCommand` | `worldline.cli.PlaytestCommand` |
| `TestKitPackage`, `TestKitReleaseCheck` | `PlaytestPackage`, `PlaytestReleaseCheck` |
| `TestKit2CliTest`, `TestKitContractTest`, `TestKitGuiContractTest`, `TestKit2RunnerTest` | `Playtest...Test` |
| `TestKitMaturityFixture`, `TestKitMaturityEvidence` | `PlaytestMaturity...` |

## Paths

| Current | Proposed |
| --- | --- |
| `playtest/runner/` | `modules/playtest/` |
| `playtest/` (`examples/`, `gradle-plugin/`, `packaging/`, `release/`, `templates/`) | `playtest/` |
| `playtest/examples/*/scenario.wlscenario` | `playtest/examples/*/scenario.wlscenario` |
| `playtest/release/testkit.properties` | `playtest/release/playtest.properties` |
| `playtest/release/testkit-artifacts.lock` | `playtest/release/playtest-artifacts.lock` |
| `playtest/packaging/TestKitPackage.java` | `playtest/packaging/PlaytestPackage.java` |
| `games/b1.7.3/adapters/server/src/testkit/` | `games/b1.7.3/adapters/server/src/playtest/` |
| `loaders/modloader-forge/adapter/testkit-src/` | `loaders/modloader-forge/adapter/playtest-src/` |
| `.worldline/dist/testkit/` | `.worldline/dist/playtest/` |
| `.worldline/testkit2/` (default `--work`) | `.worldline/playtest/` |
| `.worldline/smokes/testkit-cycle/` | `.worldline/smokes/playtest-cycle/` |
| `evidence/b1.7.3/vanilla/protocol/smokes/testkit-cycle/`, `oracles/protocol/runners/TestKitCycle.java` | `evidence/b1.7.3/vanilla/protocol/smokes/playtest-cycle/`, `oracles/protocol/runners/PlaytestCycle.java` |
| `evidence/b1.7.3/vanilla/protocol/smokes/m620-stationapi-testkit-driver/`, `oracles/protocol/runners/M620StationapiTestkitDriverCycle.java` | `...-playtest-driver`, `...PlaytestDriverCycle.java` |
| `oracles/protocol/runners/M767ModloaderForgeTestkitProviderCycle.java` | `...PlaytestProviderCycle.java` |
| `~/.gradle/caches/worldline-testkit/<version>/` | `~/.gradle/caches/worldline-playtest/<version>/` |
| `docs/reference/testkit.md` | keep as the index page; links point here |

## Flags, properties and formats

| Current | Proposed | Notes |
| --- | --- | --- |
| `LegacyProfilerQualificationLauncher --prepare-testkit-all` | `--prepare-playtest-all` | |
| prepared-client file `worldline-testkit.properties` | `worldline-playtest.properties` | re-prepare the clients |
| schema `worldline.legacy-testkit-client.v1` | `worldline.legacy-playtest-client.v1` | |
| system property `worldline.legacy.testkit.hud.capture` | `worldline.legacy.playtest.hud.capture` | |
| smoke descriptor keys `testkit.contract`, `testkit.fixture`, `testkit.actions`, `testkit.observations`, `testkit.binding`, `testkit.evidence` | `playtest.*` | read by the gate's surface check |
| `qualification.testkit`, `qualification.testkit.reason` | `qualification.playtest...` | |
| GitHub release tag `testkit-v<version>` | keep | the published plugin resolves this URL |
| Gradle plugin display name `Worldline TestKit` | `Worldline Playtest` | plugin id `io.github.lucasrgt.worldline-playtest` stays |
| JAR manifest `Implementation-Title: Worldline TestKit` | `Worldline Playtest` | changes the release lock |
| POM `<name>Worldline TestKit</name>` | `Worldline Playtest` | changes the release lock |

## Already named Playtest

`oracles/harness/replay/playtest_report.py`, the `worldline.playtest.report.v1` schema, the
`playtest-project` and `playtest-contract` formats, and the doc-value keys `playtest.*` need no
change.

## Project configuration (owner decision, 2026-12-05)

Playtest gets one project file, `playtest.toml`, at the project root. The CLI and the Gradle plugin both read it,
and the plugin's `playtest {}` block only overrides it.

| Today | Becomes |
| --- | --- |
| `worldline-test.properties` (project) | `playtest.toml` |
| `worldline.toml` (project) | merged into `playtest.toml` |
| `~/.worldline/config.toml` (user) | `~/.config/playtest/config.toml` (game files, cache, JDK); on Windows, `%APPDATA%\playtest\config.toml` |
| Doctor pack settings | a `[doctor]` section in `playtest.toml` |

Old files keep working for one release, with a warning pointing at `playtest migrate`.

Implemented under the current names: the CLI command is `worldline migrate`, the Gradle block is
`worldline {}`, and the reader is the `worldline.projectconfig` package. The
[config file reference](config-reference.md) lists the keys.

| Current | Proposed | Notes |
| --- | --- | --- |
| `worldline migrate` (writes `playtest.toml`) | `playtest migrate` | |
| Gradle extension `worldline {}` | `playtest {}` | overrides `playtest.toml` |
| `-PworldlineGameFiles` of `worldlineConfigure` | `-PplaytestGameFiles` | |
| package `worldline.projectconfig` | keep | holds no TestKit name |

## Public Java API (owner decision, 2026-12-05)

| Today | Becomes |
| --- | --- |
| package `worldline.test` (spec API) | `org.lazuria.playtest` |
| `WorldlineSpec` | `PlaytestSpec` |
| static entry `worldline.test.Worldline.*` (`block`, `item`, `pos`, `describe`, `test`, `each`) | `org.lazuria.playtest.Playtest.*` |
| `worldline()` test-case builder | `game()` |
| `worldline.test.Expect` | `org.lazuria.playtest.Expect` |
| plugin id `io.github.lucasrgt.worldline-playtest` | `org.lazuria.playtest` (Maven group `org.lazuria`) |

The engine keeps the Worldline name where users meet the evidence (`toMatchVanilla`, evidence ids).
