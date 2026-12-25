---
title: Required and optional tests
description: Mark a test optional so its failure is reported without failing the run, require k passes out of n seeds for behaviour that is random by design, and read the exit code of a run.
status: draft
since: 2.0
order: 4
---

# Required and optional tests

Every test is required unless you say otherwise: one failure fails the run. Mark the tests that may fail without
blocking a release as optional, and give tests of chance-based behaviour a number of passes to reach.

## Mark a test optional

`optional()` reports the test's result but never fails the run. Use it for a known bug you are tracking, or for a
feature that depends on another mod being present:

```java
test("the pump pushes into pipes", game().run(ctx -> {
    ctx.place(block("examplemod:pump")).at(8, 65, 8);
    BlockAt pipe = ctx.place(block("examplemod:pipe")).at(9, 65, 8);

    ctx.tick(100);

    expect(pipe).toBe(block("examplemod:pipe").meta(1));
})).optional();
```

An optional failure keeps its whole output, with its own symbol and count:

```playtest-output
 ✓ PumpSpec > the pump fills a bucket 640ms
 ○ PumpSpec > the pump pushes into pipes 1.2s

 FAIL (optional) PumpSpec > the pump pushes into pipes
 values are not equal

 - Expected  examplemod:pipe [meta 1]
 + Received  examplemod:pipe [meta 0]

 ❯ PumpSpec.java:21

 Tests  1 passed | 1 optional failed
```

`optional()` works on a `describe` too, and covers every test in it. An optional test that passes only after a
[`retry`](../writing-tests/writing-tests.md) counts as passed, not as flaky.

## Require k passes out of n

Some behaviour is random by design: a ruby ore drops a gem with a 60% chance. One seed tells you nothing; several
do. `requiredSuccesses(k).attempts(n)` runs the test on `n` seeds and passes when at least `k` of them pass:

```java
test("ruby ore usually drops a gem", game().seed(173).run(ctx -> {
    BlockAt ore = ctx.place(block("examplemod:ruby_ore")).at(8, 65, 8);

    ore.breakWith(Items.IRON_PICKAXE);

    expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
})).requiredSuccesses(3).attempts(5);
```

Attempt 1 uses the test's seed, attempt 2 the seed plus 1, and so on, so the result is the same on every run. The
run stops as soon as the outcome is decided:

```playtest-output
 FAIL RubySpec > ruby ore usually drops a gem
 2 of 5 attempts passed; 3 required

   seed 173  ✓
   seed 174  ×  dropped items do not contain examplemod:ruby
   seed 175  ✓
   seed 176  ×  dropped items do not contain examplemod:ruby
   seed 177  ×  dropped items do not contain examplemod:ruby

 ❯ RubySpec.java:8
```

Rerun one failing case with `game().seed(174)`. `requiredSuccesses` can't be combined with `retry`: `retry` reruns
the same seed and reports a pass after a retry as flaky, which answers a different question. It can't be used inside a
[batch](../learn/environments-and-batches.md) either: each attempt needs a new world.

## Choose between them

| The test | Use |
| --- | --- |
| Must pass on every release | Nothing: tests are required by default |
| Shows a known bug or an optional feature | `optional()` |
| Checks behaviour that depends on chance | `requiredSuccesses(k).attempts(n)` |
| Fails only sometimes on one seed | Neither: find the [determinism](../workflow/determinism.md) break |

## Read the exit code

`playtest test` exits with the number of required tests that failed, up to 100. Optional failures and skipped tests
don't count:

| Exit code | Means |
| --- | --- |
| 0 | Every required test passed |
| 1 to 100 | That many required tests failed; 100 means 100 or more |
| 101 | The run stopped before any test, for example on a bad `playtest.toml` |

```bash
playtest test; echo "failed required tests: $?"
```

`./gradlew playtest` fails the build whenever the count is not 0; Gradle itself always exits with 1 on a failed
build. A flaky test, one that passed only after a retry, counts as failed.

## Next

- [GitHub Actions](../workflow/github-actions.md)
- [Writing tests](../writing-tests/writing-tests.md)
