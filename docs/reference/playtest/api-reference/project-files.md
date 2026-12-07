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

`toMatchSnapshot(name)` stores the snapshots of a spec in one file, `__snapshots__/<SpecName>.snap` next to the
spec, with one entry per test and name. A test `snapshot` in `GreetingSpec` with `toMatchSnapshot("greeting")`
writes the entry `snapshot > greeting` in `GreetingSpec.snap`. The entry holds the rendered value, for example
`"hello"` with its quotes. Without
`--update-snapshots`, a missing file fails with `snapshot is missing; rerun with
--update-snapshots` and a different value with `snapshot does not match`. Renaming a test or a
`describe` block orphans its entry.

## Artifacts

Each test gets `<artifacts>/<id>/`, where `id` is `t` followed by 16 hex digits of
SHA-256(spec, path, index). Files written there:

| File | When |
| --- | --- |
| any `attach(...)` name | the test attached it |
| `failure.txt` | the test failed: exception class and message |
| `failure.trace`, `failure.wltrace` | the test failed with a runtime: canonical per-tick trace |
| `failure.state` | the test failed and the runtime supports snapshots |
| `failure.scenario` | the test failed and used named steps |
| `failure.gui.txt`, `failure.gui.ppm` | the test failed and the runtime has a UI tree, or a screenshot |
| `failure.gui-capture.txt` | the UI capture itself failed |
| `failure.modrun` | the test failed with `--mod` |
| `minimized.scenario`, `minimized.wlscenario`, `minimization.txt` | `--minimize` result or its error |
| `timeout.trace`, `timeout.wltrace`, `timeout.state`, `timeout-inventory.txt` | the attempt timed out |

The canonical trace records `tick`, `time`, `health`, `slot`, `x_bits`, `y_bits`, `z_bits` and
`entities` at start and after every tick. Screenshots remain `.ppm` today.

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

## HTML report

Every run writes `build/playtest/report.html` (or `--html` / `report.html`), one offline page
with every test, its details and links to its artifact files. See
[sharing a report](../../../guides/playtest/reports/sharing-a-report.md).
