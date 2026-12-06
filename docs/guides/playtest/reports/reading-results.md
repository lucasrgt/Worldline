---
title: Reading results
description: Pick a reporter, read each test's status, follow a failure to its last read, and find the files a failed test leaves behind.
status: draft
since: 2.0
order: 1
---

# Reading results

Read what a run printed, tell a failure from a flaky or optional test, and open the files a failed test leaves in
`build/playtest/`.

## Pick a reporter

A reporter decides what the run prints and which report files it writes. Pick one or more, comma-separated:

```bash
./gradlew playtest --reporter=default,junit
```

| Reporter | Prints or writes | Use it for |
| --- | --- | --- |
| `default` | The test tree, every failure, a summary | Working on your machine |
| `verbose` | `default`, plus durations, steps and file paths | Finding out what a failing test did |
| `agent` | Only failures, as `key=value` lines | CI logs, scripts and AI assistants |
| `dot` | One symbol per test | Runs with hundreds of tests |
| `json` | `build/playtest/report.json` | Your own tools |
| `junit` | `build/playtest/junit.xml` | CI servers that read JUnit |

Every run also writes `build/playtest/report.html`, an offline page with every test and its output. To set the
reporters once for the project, use [`[report]` in playtest.toml](../configuration/configure-playtest.md#choose-reporters).
The `build/playtest/` paths are the 2.0 defaults; today the json and junit files default to the paths in the
[config reference](../../../reference/playtest/config-reference.md).

### default

```playtest-output
 PLAYTEST  v2.0.0 · b1.7.3 · modloader

 ✓ RubyBlockSpec (3 tests) 412ms
   ✓ breaking
     ✓ places a ruby block 302ms
     × drops a ruby with an iron pickaxe 14ms
     ✓ the player picks up a ruby 96ms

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

 Tests  1 failed | 2 passed
```

The tree comes first, then one `FAIL` block per failure, then the totals.

### verbose

The default output, plus the steps a failing test ran and the files it left:

```playtest-output
 × drops a ruby with an iron pickaxe 14ms
   step  place the ruby block   tick 0
   step  break it               tick 1
   files build/playtest/artifacts/RubyBlockSpec-drops-a-ruby/
```

Steps are the ones you name with `ctx.step(name, action)`.

### agent

Only failed and flaky tests, one `key=value` per line, then one result line:

```text
FAIL RubyBlockSpec > breaking > drops a ruby with an iron pickaxe
at=RubyBlockSpec.java:33
message=dropped items do not contain examplemod:ruby
expected=at least 1 examplemod:ruby
received=1 examplemod:ruby_block
last.read=block (8, 65, 8)
last.read.tick=1
seed=173
tick=1
files=build/playtest/artifacts/RubyBlockSpec-drops-a-ruby/
result=FAIL tests=3 failed=1 duration.ms=640
```

A program reads the last line for the verdict and the blocks above it for the details.

### dot

```playtest-output
 ··×·····!···↓·

 Tests  1 failed | 1 flaky | 11 passed | 1 skipped
```

Each `FAIL` block follows the dots, as in `default`.

## Statuses

| Status | Symbol | Meaning | Fails the run |
| --- | --- | --- | --- |
| passed | `✓` | Passed on the first attempt | no |
| failed | `×` | Failed on every attempt | yes |
| flaky | `!` | Passed only after a retry | yes |
| optional failed | `○` | An [`optional()`](../authoring/required-and-optional.md) test failed | no |
| skipped | `↓` | `skip()` | no |
| todo | `□` | `todo()` | no |
| interrupted | `■` | Stopped by `--bail` or Ctrl+C | yes |

`--no-unicode` prints `PASS`, `FAIL`, `FLAKY`, `OPTIONAL`, `SKIP`, `TODO` and `STOP` instead of the symbols.

## Follow a failure to its last read

`Last read` is the last value the test read from the game before the assertion failed, and the tick it read it at.
It tells you where to look:

| Last read | Look at |
| --- | --- |
| `block (x, y, z)` | What placed, changed or broke that block |
| `player health`, `player position` | What hurt or moved the player |
| `slot n` | What put the item there, or took it |
| `screen` | The screen that was open; `failure.gui.txt` holds it |

In the example, the test read the block at tick 1, right after breaking it, and got the block back as a drop. The
test is right, so the bug is in the mod's drop. [Debugging failing tests](../learn/debugging-tests.md) walks
through the usual causes.

## Artifacts

A failed test leaves its files in `build/playtest/artifacts/<test id>/`:

| File | Holds | Open it with |
| --- | --- | --- |
| `failure.txt` | The failure as printed | Any editor |
| `failure.scenario` | The named steps the test ran, as a [scenario](../scripts-and-inputs/scenario-inputs.md) | Any editor |
| `failure.gui.txt` | The screen that was open, as a tree | Any editor |
| `failure.trace` | What the game did, tick by tick | `report.html` |
| `failure.state` | The game at the failure: world, player, inventories | `report.html` |
| `failure.modrun` | Your mod's id, version and the archive it ran | Attach it to a bug |
| `timeout.trace`, `timeout.state` | The same, for a test that ran out of time | `report.html` |
| `timeout-inventory.txt` | The player's inventory when time ran out | Any editor |

`./gradlew playtestMinimize --name="..."` shrinks a failing test to the fewest named steps that still fail, and
writes them to `minimized.scenario` in the same folder.

## Next

- [Sharing a report](sharing-a-report.md): send a failure to someone, and attach the right files to a bug.
