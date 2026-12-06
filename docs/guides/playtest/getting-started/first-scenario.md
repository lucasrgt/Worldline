---
title: Your first scenario
description: Write a worldline-scenario 2 file, run it on the official server twins, save the trace, and compare another implementation against it.
status: stable
since: 2.0
order: 3
---

# Your first scenario

Describe one server run in a text file, run it on the official Beta 1.7.3 server and its mapped
[twin](../../../concepts/twins.md) (a RetroMCP recompile with readable names), keep the trace, and
use it to check a second implementation.

You need the `worldline` launcher from [your first spec](first-spec.md) and a Worldline checkout
that passes `Gate.java --runtime`.

## 1. Write the scenario

```text title="cases/world-idle.wlscenario"
worldline-scenario 2
# One idle player near spawn for 100 ticks: random ticks only.
name world-idle
domain server-simulation
seed 17320110707
mobs 0
preload 196
anchor 0.5 64 0.5
ticks 100
digest-every 20
observe min-ticks 100
observe line-prefix spawn 60 64 66
```

The header names the case and its fixture: a new world from seed `17320110707`, 196 blocks of
spawn chunks loaded, one idle player at the anchor. The `observe` lines are assertions on the
trace.

## 2. Validate it

```bash
worldline playtest validate cases/world-idle.wlscenario
```

```text
WORLDLINE_PLAYTEST_VALIDATE=PASS
scenario=world-idle
game=b1.7.3
variant=vanilla
domain=server-simulation
steps=0
observations=2
compiled.format=lockstep-script 1
compiled.sha256=1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
```

## 3. See what it compiles to

```bash
worldline playtest compile cases/world-idle.wlscenario
```

```text
lockstep-script 1
# compiled from worldline-scenario 2: world-idle
seed 17320110707
rand-seed 17320110701
dist-seed 17320110702
math-seed 17320110703
entity-seed 17320110704
container-seed 17320110705
mobs 0
preload 196
anchor 0.5 64 0.5
ticks 100
digest-every 20
```

The compiler filled in every random-role seed. This script is the exact input the server
recorder and any other implementation receive.

## 4. Run it on the official twins

`--root` points at the Worldline checkout whose recorders run the case; it defaults to the
current directory:

```bash
worldline playtest run cases/world-idle.wlscenario --root=/path/to/Worldline \
  --out=build/world-idle.trace
```

```text
WORLDLINE_PLAYTEST_RUN=PASS
scenario=world-idle
game=b1.7.3
variant=vanilla
domain=server-simulation
mode=twins
compiled.format=lockstep-script 1
compiled.sha256=1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
baseline.sha256=0a47d6d9e1a5997ec4e03d26c9249f85e402637196b2bcf0b0011b3a4ac20cb4
actual.sha256=0a47d6d9e1a5997ec4e03d26c9249f85e402637196b2bcf0b0011b3a4ac20cb4
duration.ms=387671
summary=official-twins agreed
worldline-diff 2
domain=server-simulation
status=MATCH
expected.label=official-twins
actual.label=official-twins
```

The recorder ran the script four times, twice on the untouched official server JAR and twice on
the mapped twin, each in a fresh JVM with `-Xmx1g`, and all four traces were byte-identical.
Then the two observations passed. `--out` kept the trace.

## 5. Read the trace

```bash
head -7 build/world-idle.trace
```

```text
lockstep-trace 1
script 1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
seeds world=17320110707 rand=17320110701 dist=17320110702 math=17320110703 entity=17320110704 container=17320110705
config mobs=0 preload=196 ticks=100 digest-every=20
spawn 60 64 66
anchor 0 404e400000000000 4050000000000000 4050a00000000000
setup time=0 rng=d8b84af8a191 math=e616dc0d2b8a dist=-1863742082 cave=11484 rain=0:0 thunder=0:0 pending=235064/a532437a17bcbb85 chunks=625 entities=1 next-id=1
```

Each tick adds a `t` line and one `b` line per changed block. The format is in
[server simulation](../../../reference/server-simulation.md#trace-format-lockstep-trace-1).

## 6. Compare with a frozen trace

The same run is frozen in Worldline as `m1-world`. Compare:

```bash
worldline playtest diff server-simulation \
  /path/to/Worldline/tools/harness/lockstep/evidence/m1-world.trace build/world-idle.trace
```

```text
WORLDLINE_PLAYTEST_DIFF=DIVERGED
worldline-diff 2
domain=server-simulation
status=DIVERGED
expected.label=/path/to/Worldline/tools/harness/lockstep/evidence/m1-world.trace
actual.label=build/world-idle.trace
first.unit.kind=header
first.unit=header
first.field=script
first.line=2
first.expected=0f7ea1d14105c0146d7ba670e21bd58c1b8f937848a6dd70d5b8ad96c39615f9
first.actual=1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
total.diffs=1
detail=line 2 [header] script: expected=0f7ea1d14105c0146d7ba670e21bd58c1b8f937848a6dd70d5b8ad96c39615f9 actual=1054832441e593a620e879515dedd0e9bdca9794d0cc9036bf76f1548ea8da28
```

One line differs: the hash of the script, because the compiled script carries a comment the
frozen one does not. All 23,725 lines of game state match.

## 7. Check another implementation

A candidate is any program that reads the compiled script and writes a trace. Save the official
trace once and pass it as `--baseline`, so the official server does not run again:

```sh title="candidate.sh"
#!/bin/sh
# Reads the compiled script ($1) and writes its trace to $2.
exec my-server --replay "$1" --trace "$2"
```

```bash
worldline playtest run cases/world-idle.wlscenario --root=/path/to/Worldline \
  --baseline=build/world-idle.trace --candidate="$PWD/candidate.sh {input} {output}" --diff-out=build/world-idle.diff
```

The candidate runs with the repository root as its working directory, so give it an absolute
path. When its trace matches, the run prints `summary=external candidate matched
baseline:world-idle.trace` and exits `0`. When it differs, it exits `3` and prints the first
divergence; [reading results](../reports/reading-results.md#scenario-results) walks through one.

## Next

- [Case anatomy](../cases-and-fixtures/case-anatomy.md): every fixture option.
- [Scripts and inputs](../scripts-and-inputs/scenario-inputs.md): add players and world edits.
