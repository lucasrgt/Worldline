---
title: Freezing and verifying
description: Turn a passing run into a stored expectation, check every later run against it, and accept a change on purpose.
status: stable
since: 2.0
order: 2
---

# Freezing and verifying

Freezing stores what a run produced. Verifying runs the case again and compares. Each case form
has its own store, but the loop is the same:

```text
run ──▶ review ──▶ freeze ──▶ commit or keep in local/ ──▶ verify on every change ──▶ accept a change on purpose
```

## Snapshots in specs

`toMatchSnapshot(name)` stores the value the first time and compares afterwards.

### 1. Write the snapshot

```bash
worldline test run classes --no-runtime --snapshots=snapshots -u
```

```text
 Tests  0 failed | 1 passed | 0 flaky | 0 skipped | 0 todo
```

`-u` writes `snapshots/<test path>--<name>.wlsnap`. Review it and commit it with the spec.

### 2. Verify

Without `-u`, a changed value fails:

```text
 × snapshot 15ms
   worldline.test.WorldlineAssertionError: snapshot does not match
   Expected  "hello"
   Received  "hello world"
   Seed  173
```

A missing file fails with `snapshot is missing; rerun with --update-snapshots`; a run never
writes a snapshot unless you ask.

### 3. Accept a change

Rerun with `-u`, then review the snapshot diff in Git before you commit it. In `worldline test
watch`, press `u`.

## Traces of scenarios

A scenario's evidence is its trace. Keep the trace, or only its hash.

### Keep the trace

```bash
worldline testkit run cases/world-idle.wlscenario --root=/path/to/Worldline --out=build/world-idle.trace
worldline testkit run cases/world-idle.wlscenario --root=/path/to/Worldline \
  --baseline=build/world-idle.trace --candidate="$PWD/candidate.sh {input} {output}"
```

The second command never starts the official server: the saved trace is the expected side.

### Keep the hash

```text title="cases/world-idle.wlscenario"
observe sha256 0a47d6d9e1a5997ec4e03d26c9249f85e402637196b2bcf0b0011b3a4ac20cb4
```

The run fails with `sha256 mismatch: expected=... actual=...` when the trace changes. Use it for
cases where only "same or not" matters.

## Lockstep variants

Mod variants freeze into the PIN directory: `traces.sha256` holds one `case sha256` line per
script, and `evidence.sha256` seals them.

### 1. Freeze

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep freeze-stationapi+my-mod
```

Freezing runs every case on the twins; a case whose runs disagree is not frozen.

### 2. Verify

```bash
java -Xmx1g tools/harness/Gate.java --server-lockstep verify-stationapi+my-mod
WORLDLINE_VERIFY=fast java -Xmx1g tools/harness/Gate.java --server-lockstep verify-stationapi+my-mod
```

`verify` replays every case on the twins. `--fast` (or `WORLDLINE_VERIFY=fast`) runs the official
JAR once per case and only compares with the frozen hash; it never freezes or reseals.

### 3. Accept a change

Freeze again. For committed evidence (first-party probes, vanilla cases), the commit that changes
anything under `evidence/` or `evidence/b1.7.3/vanilla/protocol/smokes/` needs an `Evidence-Change: <why>` trailer, and the gate
checks every PIN hash.

## Which store to use

| You want | Use |
| --- | --- |
| A value from your own logic stays the same | snapshot |
| Your mod keeps a vanilla behavior | `expect(evidence).toMatchVanilla(behavior, signal, signature)` |
| An implementation reproduces the official server | saved trace and `--baseline` |
| A case never changes, cheaply | `observe sha256` |
| Your real mod archive keeps its behavior | variant `freeze` and `verify --fast` |
