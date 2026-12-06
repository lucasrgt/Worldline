---
title: Project files
description: Fields of the files a Playtest run writes, from snapshots and artifacts to the JSON, JUnit and offline reports.
status: stable
since: 2.0
order: 5
---

# Project files

Look up a field of a snapshot, artifact or report file. Settings live in `playtest.toml`, described
in the [config file reference](../config-reference.md). Scenario and trace formats are in
[scenario and trace formats](file-formats.md).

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

Output paths under `playtest/release/`, `evidence/b1.7.3/vanilla/protocol/smokes/` or `artifacts/` are refused with `cannot target
protected evidence path`.

## JSON report

`--reporter=json` writes one object:

```json title="build/report.json (first test, wrapped)"
{"version":1,"passed":false,"durationMillis":59,"fatalError":null,"tests":[
 {"id":"tccd6ac38ddf93bc3","path":"selectors > glass is block 20","status":"failed",
  "durationMillis":6,"seed":173,"attempts":1,"errorType":"org.lazuria.playtest.WorldlineAssertionError",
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

`oracles/harness/replay/playtest_report.py` writes `report.json`, `junit.xml` and `index.html`. The JSON has
`schema`, `summary` (passed, failed and skipped counts per game, variant and domain), `checks`,
`coverage` and `contracts`. See [sharing a report](../../../guides/playtest/reports/sharing-a-report.md).
