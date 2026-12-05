---
title: Sharing a report
description: Bundle traces, verify receipts and frames into an offline Playtest report, send each mod author only their part, and attach the right files to a bug.
status: stable
since: 2.0
order: 2
---

# Sharing a report

A console log is enough for you. Someone else needs the run in a form they can open without
Worldline: an offline HTML page, a JSON file and a JUnit file. This page builds one, then shows
what to attach to a bug report.

## 1. Collect the inputs

The report reads files you already have:

| Input | Option | From |
| --- | --- | --- |
| Two traces of one case | `--trace GAME VARIANT DOMAIN CASE BASELINE_LABEL CANDIDATE_LABEL BASELINE CANDIDATE` | `worldline testkit run --out`, or `--baseline` and the candidate's output |
| The frozen hash of the baseline | `--baseline-pin GAME VARIANT DOMAIN CASE SHA256_FILE` | the evidence `.sha256` file of the case |
| A gate run | `--verify FILE` | `reports/verify.json` |
| A qualify receipt | `--receipt FILE` | `evidence/<game>/<variant>/<domain>/receipts/*.properties` |
| Two rendered frames | `--frame GAME VARIANT METHOD EXPECTED OBSERVED` | render evidence or PNG dumps |
| Mod coverage | `--coverage MOD XML` | the per-mod JaCoCo XML of a coverage run |
| A project contract | `--contract FILE` | a `playtest-contract` v1 file |

Each option can repeat.

## 2. Build the report

```bash
python3 -B tools/replay/playtest_report.py --out build/playtest \
  --trace b1.7.3 vanilla server-simulation world-idle 'Official twins' 'My server' \
    expected.trace actual.trace \
  --baseline-pin b1.7.3 vanilla server-simulation world-idle \
    tools/harness/lockstep/evidence/m1-world.sha256
```

It needs Python 3.11 or newer, and a JDK on `PATH` when you pass `--frame`. It exits `0` when
every check passed, `3` when it wrote a report with at least one failure, and `2` on bad input.
`--baseline-pin` fails with `baseline trace does not match its case pin` when the baseline is not
the frozen trace.

```text
build/playtest/
  index.html     # offline page: summary, every check, the first divergence with context
  report.json    # schema worldline.playtest.report.v1
  junit.xml      # one testsuite per game, variant and domain
```

## 3. Read the JSON

```json title="build/playtest/report.json (excerpt)"
{
  "schema": "worldline.playtest.report.v1",
  "summary": [{"game": "b1.7.3", "variant": "vanilla", "domain": "server-simulation",
               "passed": 0, "failed": 1, "skipped": 0}],
  "checks": [{
    "case": "world-idle", "status": "failed", "source": "trace comparison",
    "detail": "Trace divergence", "expectedLabel": "Official twins", "observedLabel": "My server",
    "hashes": {"expected": "5849ca85b468b81894396c57cc6d514a83c63fd7cac7b7cb50f18b81e2eef0d1",
               "observed": "bf5a592939d0d5292c072216241495a906f937a60d0e0b539146e6c8f3aac06c"},
    "baselineCasePin": "5849ca85b468b81894396c57cc6d514a83c63fd7cac7b7cb50f18b81e2eef0d1",
    "diff": {"first": {"line": 1261, "tick": 1,
                       "expected": {"line": 1261, "tick": 1, "text": "b -95 3 53 11 0"},
                       "observed": {"line": 1261, "tick": 1, "text": "b -95 3 53 10 0"},
                       "fields": {"id": {"expected": "11", "observed": "10"}}}}
  }]
}
```

`diff.first` also carries `expectedContext` and `observedContext`, the lines around the
divergence. The JUnit file puts the tick, line and fields in the failure body:

```xml title="build/playtest/junit.xml"
<testsuites name="Worldline Playtest" tests="1" failures="1" skipped="0">
  <testsuite name="b1.7.3/vanilla/server-simulation" tests="1" failures="1" skipped="0">
    <testcase name="world-idle" classname="b1.7.3.vanilla.server-simulation.trace comparison">
      <failure message="Trace divergence">tick 1, line 1261
{"id": {"expected": "11", "observed": "10"}}</failure>
    </testcase>
  </testsuite>
</testsuites>
```

## 4. Send each mod author their part

A pack report covers many mods. The Doctor writes a copy that holds only one author's mods and
their findings; everything else is left out of the file, not hidden:

```bash
worldline doctor report local/pack-doctor/reports/my-pack/report.json --author "First Author"
```

This writes `authors/report-First-Author.html` and `.json` next to the report, and exits `2`
when no mod names that author. Send it privately, with the pack maintainer's agreement. The
[Doctor guide](../../pack-doctor.md) covers the rest.

## 5. Attach the right files to a bug

| Bug in | Attach |
| --- | --- |
| Your mod, found by a spec | the spec source, `failure.txt`, `failure.wltrace`, `failure.wlscenario`, `failure.wlmtest`, the seed and the command line |
| A reimplementation, found by a scenario | the `.wlscenario`, the compiled input (`worldline testkit compile --out`), both traces and the `worldline-diff 2` report from `--diff-out` |
| A pack | the Doctor's per-author report, the variant PIN and the first divergent case from `verify` |
| Anything | the Playtest report folder |

Never attach official game JARs, mod archives you do not own, or decompiled sources. Traces,
hashes and reports hold none of them.
