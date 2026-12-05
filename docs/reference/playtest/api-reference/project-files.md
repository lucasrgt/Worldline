---
title: Project files
description: Fields of the files around a Playtest run, from worldline-test.properties and worldline.toml to snapshots, artifacts and the JSON, JUnit and offline reports.
status: stable
since: 2.0
order: 5
---

# Project files

Look up a field of a configuration, snapshot, artifact or report file. Scenario and trace
formats are in [scenario and trace formats](file-formats.md).

## worldline-test.properties

Read by `worldline test` with no subcommand from the current directory.

```properties title="worldline-test.properties"
format=1
source=build/spec-classes
spec=*
classpath=libs/my-mod.jar
provider=b1.7.3
reporter=default,junit
artifacts=build/worldline/results
snapshots=snapshots
runtime.lock=.worldline/official-runtime.lock
overlay=false
```

| Key | Required | CLI option |
| --- | --- | --- |
| `format` | yes, `1` | none |
| `source` | yes | the spec JAR or class directory |
| `spec` | no, `*` | the spec class |
| `classpath`, `mod`, `world`, `provider`, `reporter`, `artifacts`, `snapshots` | no | the option of the same name |
| `runtime.lock` | no | `--runtime-lock` |
| `overlay` | no, `false` | `--overlay` when `true` |

Any other key fails with `unknown test project property`. A present key with a blank value fails.

## worldline.toml

Written by `worldline init` next to `build.gradle.kts`. A strict subset of TOML: `key = "value"`
lines, `[section]` headers and `#` comments; every value is a double-quoted string.

| Key | Default | Use |
| --- | --- | --- |
| `runtime` | `b1.7.3` | Gradle extension `runtime` |
| `profile` | `b173-local` | Oracle profile in `~/.worldline/config.toml` |
| `noRuntime` | `false` | Gradle extension `noRuntime` |
| `loader` | `modloader` | Descriptive |

## ~/.worldline/config.toml

The same TOML subset. A profile names the official JARs once for every project:

```toml title="~/.worldline/config.toml"
[profiles.b173-local]
clientJar = "/path/to/minecraft-b1.7.3-client.jar"
serverJar = "/path/to/minecraft-b1.7.3-server.jar"
retroMcp = "/path/to/retromcp"
```

The Gradle plugin resolves each JAR in this order: Gradle property (`worldline.clientJar`,
`worldline.serverJar`, `worldline.retroMcpRoot`), environment variable (`WORLDLINE_CLIENT_JAR`,
`WORLDLINE_SERVER_JAR`, `WORLDLINE_RETROMCP_ROOT`), the profile, then
`.local/oracles/b1.7.3/minecraft.jar` and `minecraft_server.jar`. `WORLDLINE_ARTIFACT_ROOT`
replaces the last step with `<root>/b1.7.3/`.

## Snapshots

`toMatchSnapshot(name)` stores one file per test and name: `<snapshots>/<test path>--<name>.wlsnap`,
with characters outside `[A-Za-z0-9._-]` replaced by `-` and the file name cut to 96 characters.
A test `snapshot` with `toMatchSnapshot("greeting")` writes `snapshot--greeting.wlsnap`. The
file holds the rendered value, for example `"hello"` with its quotes. Without
`--update-snapshots`, a missing file fails with `snapshot is missing; rerun with
--update-snapshots` and a different value with `snapshot does not match`. Renaming a test or a
`describe` block orphans its snapshot.

## Artifacts

Each test gets `<artifacts>/<id>/`, where `id` is `t` followed by 16 hex digits of
SHA-256(spec, path, index). Files written there:

| File | When |
| --- | --- |
| any `attach(...)` name | the test attached it |
| `failure.txt` | the test failed: exception class and message |
| `failure.wltrace` | the test failed with a runtime: canonical per-tick trace |
| `failure.wlsnapshot` | the test failed and the runtime supports snapshots |
| `failure.wlscenario` | the test failed and used named steps |
| `failure.gui.txt`, `failure.gui.ppm` | the test failed and the runtime has a UI tree, or a screenshot |
| `failure.gui-capture.txt` | the UI capture itself failed |
| `failure.wlmtest` | the test failed with `--mod` |
| `minimized.wlscenario`, `minimization.txt` | `--minimize` result or its error |
| `timeout.wltrace`, `timeout.wlsnapshot`, `timeout-inventory.txt` | the attempt timed out |

The canonical trace records `tick`, `time`, `health`, `slot`, `x_bits`, `y_bits`, `z_bits` and
`entities` at start and after every tick.

Output paths under `testkit/release/`, `smokes/` or `artifacts/` are refused with `cannot target
protected evidence path`.

## JSON report

`--reporter=json` writes one object:

```json title="build/report.json (first test, wrapped)"
{"version":1,"passed":false,"durationMillis":59,"fatalError":null,"tests":[
 {"id":"tccd6ac38ddf93bc3","path":"selectors > glass is block 20","status":"failed",
  "durationMillis":6,"seed":173,"attempts":1,"errorType":"worldline.test.WorldlineAssertionError",
  "errorMessage":"values are not equal","expected":"21","received":"20",
  "divergenceTick":-1,"divergenceField":null,"divergenceRole":null}, ...]}
```

`status` is `passed`, `failed`, `skipped`, `todo`, `interrupted` or `flaky`. `divergenceTick` is
`-1` when no game read happened before the assertion.

## JUnit XML

`--reporter=junit` writes one `<testsuite name="Worldline Test">` with one `<testcase>` per test,
`classname` the spec class and `name` the test path, and a `seed` property. Failed, interrupted
and flaky tests get `<failure>`; skipped and todo tests get `<skipped>`.

## worldline.playtest.report.v1

`tools/replay/playtest_report.py` writes `report.json`, `junit.xml` and `index.html`. The JSON has
`schema`, `summary` (passed, failed and skipped counts per game, variant and domain), `checks`,
`coverage` and `contracts`. See [sharing a report](../../../guides/playtest/reports/sharing-a-report.md).
