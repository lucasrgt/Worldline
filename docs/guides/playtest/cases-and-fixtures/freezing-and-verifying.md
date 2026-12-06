---
title: Freezing and verifying
description: Store what a run produced as a snapshot, check every later run against it, accept a change on purpose, and pick between a snapshot, an assertion and the vanilla record.
status: draft
since: 2.0
order: 2
---

# Freezing and verifying

Freezing stores what a run produced. Verifying runs the case again and fails at the first difference. In Playtest
both are snapshots, for Java tests and scenarios alike:

```text
run ──▶ review ──▶ freeze with -u ──▶ commit ──▶ every run verifies ──▶ accept a change with -u
```

## Snapshots in specs

`toMatchSnapshot(name)` stores the value the first time and compares afterwards.

### 1. Freeze

```java
expect(ctx.droppedItems()).toMatchSnapshot("ruby-ore-drops");
```

```bash
./gradlew playtest -u
```

`-u` (short for `--update-snapshots`) writes `__snapshots__/<SpecName>.snap` next to the spec. Open it, check that it
holds what you expect, and commit it with the spec.

### 2. Verify

Every run without `-u` compares. A changed value fails:

```playtest-output
 FAIL RubyOreSpec > ruby ore drops stay the same
 snapshot ruby-ore-drops does not match

 - Expected  2 examplemod:ruby
 + Received  1 examplemod:ruby

 ❯ RubyOreSpec.java:7

 Seed  173    Tick  1
```

A missing file fails with `snapshot is missing; rerun with --update-snapshots`. A run never writes a snapshot unless
you ask.

### 3. Accept a change

If the change is on purpose, rerun with `-u` on that spec only, then read the snapshot's diff in Git before you
commit:

```bash
./gradlew playtest -u --file=RubyOreSpec
```

## Snapshots of scenarios

A scenario freezes its whole run: the world after every tick, the players and their inventories.

### 1. Freeze

Add one line to the scenario:

```text title="src/playtest/scenarios/pump-fill.scenario"
observe snapshot
```

```bash
./gradlew playtest -u --file=pump-fill
```

This writes `__snapshots__/pump-fill.snap` next to the scenario. Commit it.

### 2. Verify

A later run that does anything differently fails at the first tick that differs:

```playtest-output
 FAIL scenarios/pump-fill.scenario > pump-fill
 run differs from snapshot at tick 57

 - Expected  block (9, 64, 8) examplemod:tank [meta 3]
 + Received  block (9, 64, 8) examplemod:tank [meta 2]

 ❯ pump-fill.scenario:10

 Seed  173    Tick  57
```

### 3. Accept a change

The same as for a spec: `-u` on that scenario, then review the diff in Git.

## Which store to use

| You want | Use |
| --- | --- |
| One value the test name promises | An assertion: `expect(...)` or `observe block` |
| A value from your mod's logic stays the same | `toMatchSnapshot(name)` |
| A whole run stays the same | `observe snapshot` in a scenario |
| Your mod leaves a vanilla behaviour alone | `expect(ctx.replay(Behaviors.X)).toMatchVanilla()`, nothing to freeze |

[Snapshots and vanilla](../learn/snapshots-and-vanilla.md) covers when a snapshot beats an assertion.

## Next

- [Determinism](../workflow/determinism.md): why a snapshot never drifts, and what breaks that.
