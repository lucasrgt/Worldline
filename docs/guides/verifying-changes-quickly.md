---
title: Verifying changes quickly
description: Day-to-day verify-fast, the incremental gate, and when a full verify is required.
status: stable
since: 2.0
---

# Verifying changes quickly

Fast confirms, full freezes.

A full verify runs every case on the official JAR and the RetroMCP recompile, twice each. A frozen
hash already carries that agreement from its freeze, so a day-to-day check only has to show that
the official JAR still produces the frozen hash. That is verify-fast: the official JAR, once per
case.

## Commands

| Command | What it runs |
| --- | --- |
| `java gate/Gate.java --changed [BASE]` | The default gate, then verify-fast for every oracle whose inputs changed since `BASE` |
| `ORACLE verify --fast` | One oracle in fast mode, for example `java -Xmx1g oracles/worldgen/TerrainOracle.java verify --fast` |
| `java gate/Gate.java --server-lockstep verify --fast` | Server lockstep in fast mode; `verify-VARIANT --fast` for a variant |
| `WORLDLINE_VERIFY=fast` | The same as `--fast`, for every oracle started below it; `full` or unset is the default |

`BASE` defaults to the merge base with the integration branch (`ChangedOracles.DEFAULT_BASE`).
The changed files are the tracked edits, deletions, both sides of a rename and untracked files; receipts do not count.
`WORLDLINE_CHANGED_PLAN=1` prints the selection and runs nothing.

Fast mode accepts only verify commands: `verify` of terrain, saves, wire (with `--multi` or
`--game`), render and census, `options-verify` of render, `verify`, `verify:NAME`,
`connect-verify[:NAME]` and `window-verify[:NAME]` of the client lockstep, and `verify` or
`verify-VARIANT` of the server lockstep. A fast variant verify with `WORLDLINE_LOCKSTEP_CASE`
checks that one case against its frozen hash. Every fast result line says `mode=fast`.

## What fast mode refuses

Every freeze, `EvidencePin seal`, `--qualify`, `--qualify-changed`, coverage run, recording and
ad-hoc case refuses fast mode with "refuses WORLDLINE_VERIFY=fast", at the entry point before any
work and again in the runner. An unknown `WORLDLINE_VERIFY` value fails. Fast mode never writes
evidence or receipts.

Run the full verify (no flag) before every freeze or reseal, after a decompiler, mapping or
toolchain change, and for the release seal.

## How `--changed` picks oracles

Each entry of `evidence/manifest.properties` is a target through its `qualify` command.
`ChangedOracles.EXTRA` adds the targets the manifest has no entry for: connect and window client
lockstep, the two-client wire, render, render options and the census. A target's inputs are
derived, never listed by hand (`oracles/harness/OracleInputs.java`):

- the oracle's own directory, when its entry point has one (`oracles/worldgen/`);
- every repository path its Java sources name in a string literal, such as
  `oracles/harness/HexDigest.java`, `artifacts/minecraft-` or `census/functional`; a literal
  naming another oracle's directory counts only through the subdirectories the same file names,
  as in `wire.resolve("sync")`;
- for code compiled into the gate (`ServerLockstep.java`), every top-level harness class it
  references, transitively;
- for a manifest entry, its `producers`, `evidence`, `scoped` prefix, case paths and PIN
  directory.

A render-only file selects the render targets, a lockstep file selects the vanilla and every
variant server-simulation target, and a document selects none. `VerifyFastTest` checks these
selections in the default gate. `protocol` is selected like the others but runs only in full
mode, through `--qualify-changed`.

A selected client or server lockstep target then runs only the cases whose input key changed
since `BASE` ([case ledgers](../reference/evidence.md#case-ledgers)), passed to the oracle as
`WORLDLINE_CASE_ONLY`. A change to a shared input, such as a runner source or a producer, changes
every key, and the whole target runs. Ledger and dependency files select nothing.

Each selected oracle runs on the game JDK its evidence belongs to: the PIN's `jdk` (or
`unpinned.jdk` of `toolchains/artifacts/game-jdk.properties` for render and census). Evidence on
the canonical Temurin 8 runs with `WORLDLINE_TWIN_JAVA=local/toolchains/jdk8`, evidence on JDK 21
without it; see [game JDK](../reference/game-jdk.md#verify-fast).

Before the first selected oracle, a canary copies the `m1-world` lockstep case to
`.worldline/verify-fast-canary/`, changes one digit of its frozen hash in the copy, and requires a
fast verify of the copy to fail.

## Cost

Measured on the 16-thread workstation, fast against full for the same suite:

| Suite | Full: wall, CPU | Fast: wall, CPU | CPU saved |
| --- | --- | --- | --- |
| Server lockstep b1.7.3, 26 cases | 1038 s, 2940 s | 522 s, 734 s (283 s, 795 s two at a time) | 75% |
| Server lockstep 1.2.5, 7 cases | 227 s, 729 s | 111 s, 192 s | 74% |
| Terrain b1.7.3, 56 traces | 348 s, 1108 s | 194 s, 330 s | 70% |
| Terrain 1.2.5 | 104 s, 423 s | 60 s, 125 s | 70% |
| Saves 1.2.5 | 18 s, 74 s | 9 s, 27 s | 64% |
| Wire b1.7.3, single and two-client | 100 s, 126 s | 51 s, 70 s | 44% |
| Wire 1.2.5, single and two-client | 54 s, 87 s | 28 s, 51 s | 41% |
| Client lockstep, `basics` and connect `mp-login` | 43 s, 96 s | 14 s, 30 s | 68% |
| Render, three animation scenes | 105 s, 163 s | 22 s, 36 s | 78% |
| Entity and item census | 9 s, 56 s | 6 s, 22 s | 61% |

Full times of terrain, wire and b1.7.3 server lockstep are the harness-throughput benchmark with
the same JVM flags; the host had a load of 9 to 15 from other work throughout. Small suites save
less: JVM start-up, the build check and the wire fixture are paid once either way.

A one-file change to the saves inspector selected the two saves targets of 25. `--changed` took
86 s and 216 CPU-seconds: the default gate (44 s, 125 CPU-s), the canary (about 10 s) and the two
fast saves verifies (29 s). The full verify of the benchmarked suites alone (terrain, saves, wire,
render, headless client lockstep, server lockstep and one variant) takes about 1.7 hours and
4 CPU-hours on this host.

## Receipts

A full verify, a freeze and `EvidencePin seal` write `receipts/COMMAND.properties` beside the
entry's PIN: the commit, whether the tree had other changes, the command, the result, the harness JDK, the game
JDK of the twins (`game.jdk`), the game-JVM flags, the evidence hash and every case hash. The default gate requires each receipt's
game, variant, domain and evidence hash to equal its PIN's; a seal drops the receipts of the
evidence it replaces. After a merge that left an entry's inputs alone, that entry's receipt still
describes its evidence, so verify-fast is enough for it.

## Freezing only what is new

A freeze of the server lockstep (b1.7.3 and 1.2.5 vanilla) and of the client lockstep (headless,
connect and real-window cases) runs the full 4/4 only for the cases that need it. A case whose
proof still holds runs the official JAR once, and that run must reproduce its frozen hash. With
coverage on, that one run also gives the case's coverage of the official JAR. The
proof holds when a full receipt of the entry lists the case with its current hash, was made on the
running harness JDK and the running [game JDK](../reference/game-jdk.md) (its `game.jdk`) at a
commit in HEAD's history, and nothing has changed since that commit in:

- the case's script;
- `artifacts/` (the pinned game JARs, RetroMCP, patched Fernflower and mappings);
- the mapped twin's sources (`oracles/server-simulation/<mapped sources>`), or the client JAR and
  mappings pins for the client;
- for real-window cases, the sound resource manifest.

Uncommitted edits count as changes. The receipt records each confirmed case as
`confirmed.NAME=COMMIT`, the commit of the 4/4 run that proves it, so proofs chain across freezes.
`WORLDLINE_FREEZE_FULL=1` runs every case 4/4. A harness or game JDK change, a toolchain change, and the final release
seal, therefore run everything in full. The render oracle freezes single scenes with
`RenderOracle.java freeze SCENE`. The other oracles still freeze every case.

## Waiting for a batch

Start each verification batch as one background command that reports once when it ends, for
example `java gate/Gate.java --changed > .worldline/changed.log 2>&1`. Do not poll its
output or watch it case by case. Game JVMs queue for the host-wide slots (see the
[Gate CLI](../reference/gate.md#game-jvm-slots)) and log one line when they wait.

## Test which changes a frozen case can detect

From the checkout root, run the mapped Beta 1.7.3 diagnostics with JDK 21 on PATH:

```text
python3 oracles/harness/sensitivity/run.py all
python3 oracles/harness/sensitivity/run.py scheduled-order --case block-physics --case mp-redstone-pistons
python3 oracles/harness/sensitivity/run.py late-sound --suite
python3 oracles/harness/sensitivity/run.py extended --suite
```

Without `--suite`, each selected mutation runs one representative case. Each control must reproduce its frozen observation
before a fresh JVM runs the candidate. Only its mapped classes receive a load-time change through
LockstepAgent. The persistence case clears colored wool metadata during the seed world's save,
then reloads it in an unmodified JVM. The other cases add one RNG draw, exchange two due ticks
with equal timestamps, or deliver entity sounds on the next client tick.

The extended catalog covers eight changes. Server cases shift the entity counter, exchange pending
light updates during a tick, delay a scheduled update, or advance Math.random after a living spawn.
Save cases omit one chunk write or round an NBT float to binary16. Wire cases exchange two queued
packets or flip a metadata nibble before chunk compression. Both wire modes run official clients
and use the frozen transcript and final client state as their control.

Some save checks catch the intervention before producing a candidate digest. After verifying the
control and a single activation, the runner can authenticate a rejected first-party case assertion
or an invalid sector allocation reported by the region inspector. For the latter it reads the
same slot from the control and candidate region headers. The Atlas names the source log and line.
The JSON carries a `rejection` record in place of a final candidate digest. Other process failures
remain inconclusive.

Each run writes `atlas-sensitivity.json`, `sensitivity.tsv`, raw observations and logs in a new
directory under `.worldline/sensitivity/`. Open that directory with
`worldline atlas sensitivity <run-directory>`. Use the JSON for both sides of the first difference.
Use `worldline atlas sensitivity <run-directory> --gaps` or read `sensitivity-gaps.tsv` for
counts and candidate observations. A row with no activations calls for a scenario that reaches
the mutation. A surviving activation can also mean the two operations commute.
A digest identifies the first region or chunk observed to change. A trace includes its line and
tick. Activation is a separate witness emitted by the diagnostic. It never counts as detection.

| Result | Meaning |
| --- | --- |
| detected | The intervention executed and changed a frozen observation. |
| survived | The intervention executed and the observation stayed equal. Check whether the actions commute or the observation misses an effect. |
| not-exercised | The scenario never triggered an effective intervention. |
| inconclusive | A control, process, trace or activation check failed. Inspect the run log. |

A sensitivity run writes local diagnostics and returns a nonzero exit for inconclusive results.
Qualification and release receipts still come from the regular verify commands.

Run `python3 oracles/harness/sensitivity/run.py cross-domain` for one selected frozen case
per defect in Beta client simulation, wire, saves and world generation. Add `--suite`
to try every frozen root case in each of these domains. A single terrain case appends
`-o` for overworld or `-n` for Nether to its published digest name. For example,
`terrain-cave-seed --case gen-1-o` measures the overworld generation of gen-1.

For the full 15-domain Beta 1.7.3 and Minecraft 1.2.5 fault-injection catalog (134 defects) and
opt-in observation probes, run:

```text
python3 oracles/harness/sensitivity/run.py atlas --out local/reports/sensitivity-atlas/run
python3 oracles/harness/sensitivity/atlas_probes.py --out local/reports/sensitivity-atlas/optin-probes
```

See [Sensitivity Atlas](../reference/sensitivity-atlas.md) for the per-domain detection table,
blind-spot closures, and written reasons for surviving activations.
To run each defect over every frozen case of its domain, use `oracles/harness/sensitivity/sweep.py`
(`--out DIR`, optional `--domain`, `--game`, `--mutant`, `--shard K/N`, `--limit N`; a rerun of the
same `--out` resumes). See [Sensitivity sweep](../reference/sensitivity-sweep.md).

The run directory holds both raw observations. `sensitivity-survivors.tsv` lists each
exercised-equal case, its activation witness, what stayed equal and the next observation
to try. An unactivated site and a failed control have separate statuses.
