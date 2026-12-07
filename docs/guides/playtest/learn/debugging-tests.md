---
title: Debugging failing tests
description: Read a failure piece by piece, run only the failing test, recognize the usual causes, and use the tools that show what the game did.
status: draft
since: 2.0
order: 31
---

# Debugging failing tests

A failing Playtest test always fails the same way: the same seed and the same calls give the same game, on any
machine. That makes every failure something you can rerun, read and narrow down until the cause is plain.

## Read the failure

```playtest-output
 FAIL RubyBlockSpec > breaking > drops a ruby with an iron pickaxe
 dropped items do not contain examplemod:ruby

 - Expected  at least 1 examplemod:ruby
 + Received  1 examplemod:ruby_block

 ❯ RubyBlockSpec.java:33
   32|         ruby.breakWith(Items.IRON_PICKAXE);
   33|         expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
   34|     }));

 Last read  block (8, 65, 8) at tick 1
 Seed  173    Tick  1
```

Read it from the top:

| Part | What it tells you |
| --- | --- |
| `FAIL RubyBlockSpec > breaking > …` | Which test: the spec, its groups and its name |
| The message | Which assertion failed, in words |
| `- Expected` and `+ Received` | What the test wanted and what the game had |
| `❯ RubyBlockSpec.java:33` | The line of the failing assertion, with the lines around it |
| `Last read` | The last thing the test read from the game before failing, and at which tick |
| `Seed` and `Tick` | The world seed and the tick the game was at |

Here the block dropped itself. The test is right, so the bug is in the mod's drop.

## Run only the failing test

While you work on one failure, run only that test. Mark it with `only()`:

```java
test("drops a ruby with an iron pickaxe", game().run(ctx -> { /* … */ })).only();
```

Or select it from the command line, without editing the spec:

```bash
# Tests whose name matches
./gradlew playtest --name="drops a ruby"

# Tests in one spec file
./gradlew playtest --file=RubyBlockSpec
```

> [!TIP]
> Add the seed from the failure, `--seed=173`, to rerun the test on the same world.

> [!WARNING]
> A CI run fails when a test is marked `only()`, so remove it before you commit.

## Find which mod causes it

A test that passes with your mod alone and fails in a modpack has a second mod involved. Leave mods out until it
passes:

```bash
# Every mod except this one
./gradlew playtest --name="drops a ruby" --without better-drops

# Only your mod, plus what it needs
./gradlew playtest --name="drops a ruby" --only examplemod
```

See [run with some of the mods](../modpacks/maintain-a-modpack.md#run-with-some-of-the-mods).

## Common causes

### The world wasn't what you thought

The block you placed went onto something you didn't expect, or the spot wasn't empty. Check the setup with
`given`, so a wrong world fails as a setup failure instead of a test failure:

```java
BlockAt spot = ctx.block(8, 65, 8);
given(spot).is(Blocks.AIR);
```

### The check ran before any tick

An action takes effect on the next tick, so a check right after it reads the world before anything happened. Add a
tick or a `within`; see [tick before you check](ticking-the-game.md#tick-before-you-check).

### The result came later than the test looked

The test checked at tick 1, and the result arrives at tick 3. Wait for it with `within` instead of a fixed count:

```java
expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby")).within(20);
```

### The test depends on a seed

Terrain, mob spawns and random drops come from the seed. A test that passes on seed 173 can fail on another one.
Set the seed in the test with `game().seed(173)` when the result depends on it, or place what the test needs
instead of relying on terrain.

### Setup in a hook hides what changed

`beforeEach` runs before every test of its group. A change there can break tests that never mention it. When
several tests in one group start failing together, read the hooks first.

### A snapshot is out of date

The mod changed on purpose, and the snapshot still has the old value. Check the diff, then run with
`--update-snapshots`. See [when a snapshot changes](snapshots-and-vanilla.md#when-a-snapshot-changes).

## See what the game did

### Verbose output

The verbose reporter prints every test with its duration, and every step a failing test ran:

```bash
./gradlew playtest --reporter=verbose
```

### The failure files

A failed test leaves its files in the test results folder: the error, the state of the game at the failure, the
steps the test ran and the screen that was open. [Reading results](../reports/reading-results.md#artifacts) lists
each file and how to open it.

### Shrink a failing test

When a long test fails, `minimize` reruns it with one named step left out at a time, keeps every removal that still
fails, and reports the smallest set of steps that fails. Name the steps with `ctx.step(name, action)`:

```bash
./gradlew playtestMinimize --name="drops a ruby"
```

### Pause in your IDE

`--debug-jvm` starts the test JVM and waits for a debugger on port 5005. Attach your IDE, set a breakpoint in the
test or in your mod, and the game stops there:

```bash
./gradlew playtest --name="drops a ruby" --debug-jvm
```

> [!NOTE]
> The game doesn't tick while you're paused, so the test continues from the same tick when you resume.

### Print from the test

`System.out.println` works inside a test and prints to the Gradle output. Print the value you're unsure of, such as
`ctx.droppedItems()`, right before the assertion that fails.

## Still stuck

- [Common errors](../troubleshooting/common-errors.md): every error message, its cause and its fix.
- [Determinism](../workflow/determinism.md): when your mod makes two runs of the same test disagree.

## Next

- [Writing tests with AI](writing-tests-with-ai.md)
