---
title: Reading results
description: Pick a reporter, find the artifacts of a failed test, read a first divergence, and turn a run into a report you can attach to a bug.
status: stable
since: 2.0
order: 1
---

# Reading results

Every run ends with a verdict, a first divergence when there is one, and files you can keep. This
page shows each output and how to read it.

## Spec reporters

Pick one or more with `--reporter`, comma-separated.

### default

```text
 × expects the mod to leave the block alone 343ms
   worldline.test.WorldlineAssertionError: values are not equal
   Expected  b1.7.3:air [0:0]
   Received  b1.7.3:glass [20:0]
   First divergence
     tick  2
     role  BLOCK_STATE
     at    block[8,65,8]
   Seed  173
```

One line per test, then the failure: exception, expected and received values, and the seed.

### verbose

The default output plus, for every test, its source location, attempts and seed, and the path of
each artifact:

```text
   at BrokenSpec.java:9 | attempts 1 | seed 173
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.txt
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.gui.txt
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.wltrace
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.wlsnapshot
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.wlscenario
   artifact /path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.wlmtest
```

### agent

Only failed and flaky tests, as `key=value` lines, then the verdict. Use it in CI logs and when a
program reads the output:

```text
FAILED expects the mod to leave the block alone @ BrokenSpec.java:9
error=worldline.test.WorldlineAssertionError:values are not equal
expected=b1.7.3:air [0:0]
received=b1.7.3:glass [20:0]
seed=173
divergence.tick=2
divergence.role=BLOCK_STATE
divergence.field=block[8,65,8]
artifact=/path/to/tests/.worldline/test-results/t26aba204f0c90b96/failure.txt
WORLDLINE_TEST=FAIL
tests=1
duration.ms=640
```

### dot

One symbol per test, then `PASS` or `FAIL`. For large tables.

### json and junit

Files, not console output: `--json=FILE` (default `.worldline/reports/worldline-test.json`) and
`--junit=FILE` (default `.worldline/reports/worldline-test.xml`). Their fields are in
[file formats](../../../reference/playtest/api-reference/file-formats.md#json-report).

```bash
worldline test run build/spec-classes --no-runtime --reporter=agent,json,junit \
  --json=build/report.json --junit=build/report.xml
```

```xml title="build/report.xml"
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="Worldline Test" tests="5" failures="1" skipped="0" time="0.059">
  <testcase classname="example.FirstSpec" name="selectors &gt; glass is block 20" time="0.006"><properties><property name="seed" value="173"/></properties><failure type="worldline.test.WorldlineAssertionError">values are not equal</failure></testcase>
  <testcase classname="example.FirstSpec" name="selectors &gt; the diamond sword is read only" time="0.0"><properties><property name="seed" value="173"/></properties></testcase>
  ...
</testsuite>
```

## Statuses

| Status | Symbol | Meaning | Fails the run |
| --- | --- | --- | --- |
| `PASSED` | `✓` | Passed on the first attempt | no |
| `FAILED` | `×` | Failed on every attempt | yes |
| `FLAKY` | `!` | Passed only after a retry | yes |
| `SKIPPED` | `↓` | `.skip()` or `context.skip(reason)` | no |
| `TODO` | `□` | `.todo()` | no |
| `INTERRUPTED` | `■` | Stopped by `--bail` or an interrupt | yes |

`--no-unicode` prints `PASS`, `FAIL`, `FLAKY`, `SKIP`, `TODO` and `STOP` instead of symbols.

## The first divergence

When an assertion fails after the test read the game, the report names the last read before the
failure:

| Field | Meaning |
| --- | --- |
| `tick` | Ticks the test had run when it read the value |
| `role` | What it read: `BLOCK_STATE`, `PLAYER`, `PLAYER_HEALTH`, `HOTBAR_SLOT`, `PLAYER_POSITION`, `GUI_TREE` |
| `at` | The field: `block[x,y,z]`, `player.health`, `player.position`, `ui.tree` |

In the example above, the mod placed glass at tick 1, and the test read the block at tick 2. The
fix is either in the mod or in the expectation; the report tells you where to look.

## Artifacts

A failed test leaves files in `<artifacts>/<test-id>/`:

```text
.worldline/test-results/t26aba204f0c90b96/
  failure.txt          # exception class and message
  failure.wltrace      # tick, time, health, slot, position bits and entity count per tick
  failure.wlsnapshot   # runtime snapshot at the failure
  failure.wlscenario   # the named steps the test ran
  failure.gui.txt      # the UI tree at the failure
  failure.wlmtest      # mod id, version, archive hash and trace, when --mod was set
```

Read them with the `worldline` commands:

```bash
worldline trace show .worldline/test-results/t26aba204f0c90b96/failure.wltrace
worldline scenario inspect .worldline/test-results/t26aba204f0c90b96/failure.wlscenario
```

```text
WORLDLINE_TRACE_SHOW=PASS
format=v2
seed=173
records=3
signature=a19080b1d764d2b5cdc81d68b4ef47e1746e27cb90ad2cf147d9775103bcfb29
index	label	tick	time	health	slot	x_bits	y_bits	z_bits	entities
0	start	0	0	20	0	4620974692658839552	4634458751418499072	4620974692658839552	1
1	tick1	1	1	20	0	4620974692658839552	4634458751418499072	4620974692658839552	1
2	tick2	2	2	20	0	4620974692658839552	4634458751418499072	4620974692658839552	1
WORLDLINE_SCENARIO_INSPECT=PASS
steps=1
scenario.sha256=b4d68f26ce369d4f7a1f20876c7721d91ba1a16a5d9d4312b5ba0d2dc3b58142
0=0001:wait two ticks
```

`worldline test minimize` reruns a failing test with fewer named steps until the failure stops
reproducing, and writes the smallest set that still fails to `minimized.wlscenario`.

## Scenario results

`worldline testkit run` prints the verdict, the hashes of both sides, and a `worldline-diff 2`
report:

```text
WORLDLINE_TESTKIT_RUN=FAIL
scenario=world-idle
game=b1.7.3
variant=vanilla
domain=server-simulation
mode=external
compiled.format=lockstep-script 1
compiled.sha256=1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
baseline.sha256=5849ca85b468b81894396c57cc6d514a83c63fd7cac7b7cb50f18b81e2eef0d1
actual.sha256=bf5a592939d0d5292c072216241495a906f937a60d0e0b539146e6c8f3aac06c
duration.ms=209
summary=external candidate diverged from baseline:expected.trace
worldline-diff 2
domain=server-simulation
status=DIVERGED
expected.label=baseline:expected.trace
actual.label=external-candidate
first.unit.kind=tick
first.unit=tick 1
first.field=block(-95,3,53)
first.line=1261
first.expected=11:0
first.actual=10:0
total.diffs=1
detail=line 1261 [tick 1] block(-95,3,53): expected=11:0 actual=10:0
```

Read it top down: the candidate's trace first differs at tick 1, in the block at
`(-95, 3, 53)`, on line 1261 of the trace. The official server has block 11 (still lava) there;
the candidate has 10 (flowing lava). `total.diffs` counts every differing line in the whole
trace, and each `detail=` line names one of the first few. The comparison is line by line, so a
missing or extra line makes every later line differ: trust the first divergence, not the count.

Two traces you already have compare without running anything:

```bash
worldline testkit diff server-simulation expected.trace actual.trace
```

## Next

- [Sharing a report](sharing-a-report.md): an offline HTML report for a bug or a mod author.
