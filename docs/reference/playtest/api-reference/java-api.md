---
title: Java spec API
description: The classes and methods a Java spec touches, from WorldlineSpec and the collection DSL to TestContext, assertions, semantic selectors, the UI tree and the runtime provider interface.
status: stable
since: 2.0
order: 1
---

# Java spec API

A Java spec is a class that extends `WorldlineSpec`. Specs compile with `--release 8` against the
`worldline-test-api` JAR, which holds the packages `worldline.api`, `worldline.test`,
`worldline.testmodel`, `worldline.testapi`, `worldline.extension` and the result types of
`worldline.testkit` (`TestResult`, `TestRunResult`, `TestStatus`, `TestReporter`).

```java title="src/test/java/example/GlassSpec.java"
package example;

import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class GlassSpec extends WorldlineSpec {
    @Override protected void define() {
        test("places glass", context -> {
            context.setBlock(pos(8, 65, 8), block("b1.7.3:glass"));
            expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:glass"));
        }).tag("block");
    }
}
```

## WorldlineSpec

`worldline.test.WorldlineSpec`

| Member | Description |
| --- | --- |
| `protected abstract void define()` | Declares the spec's tests with the static `Worldline` methods |
| `public final TestPlan collect()` | Runs `define()` and freezes the result; the runner calls it |

A spec needs a public no-argument constructor. The runner discovers every concrete subclass in
the spec source; inner classes (`$` in the name) are skipped.

## Worldline

`worldline.test.Worldline`, used through `import static worldline.test.Worldline.*`. Every method
works only inside `define()`; outside it they throw `Worldline DSL used outside
WorldlineSpec.define`.

| Method | Returns | Description |
| --- | --- | --- |
| `test(String name, TestBody body)` | `TestDefinition` | Declares a test |
| `it(String name, TestBody body)` | `TestDefinition` | Same as `test` |
| `describe(String name, SuiteBody body)` | `SuiteDefinition` | Declares a nested suite; test paths join suite names with ` > ` |
| `suite(String name, SuiteBody body)` | `SuiteDefinition` | Same as `describe` |
| `beforeAll(Runnable hook)` | `void` | Runs once before the first test of the current suite |
| `afterAll(Runnable hook)` | `void` | Runs once after the last test of the current suite |
| `beforeEach(TestHook hook)` | `void` | Runs before every attempt of every test in the suite |
| `afterEach(TestHook hook)` | `void` | Runs after every attempt |
| `onTestFailed(TestHook hook)` | `void` | Runs after a failed attempt |
| `onTestFinished(TestHook hook)` | `void` | Runs after an attempt that was not skipped |
| `each(Iterable<T> values)` | `Each<T>` | Table of cases; see [Each](#each) |
| `worldline()` | `TestCaseBuilder` | Per-test runtime settings; see [TestCaseBuilder](#testcasebuilder) |
| `pos(int x, int y, int z)` | `BlockPosition` | Block coordinates |
| `block(String key)` | `BlockState` | A promoted block selector, writable through `setBlock` |
| `item(String key)` | `SemanticSelector` | A promoted item selector |
| `entity(String key)` | `SemanticSelector` | A promoted entity selector |
| `packet(String key)` | `SemanticSelector` | A promoted packet selector |
| `awaitPolls(int maximumPolls)` | `WorldlineAwait` | Bounded polling helper |

Names are trimmed, must not be blank, must be 200 characters or fewer and must not hold control
characters.

## TestDefinition and SuiteDefinition

Modifiers chain on the value `test` or `describe` returns. They must be called inside `define()`;
after collection the plan is frozen (`test plan is frozen`).

| Method | On | Effect |
| --- | --- | --- |
| `skip()` | test, suite | Report as `SKIPPED` without running |
| `todo()` | test, suite | Report as `TODO` without running |
| `only()` | test, suite | Run only the tests marked `only` in the whole run; `--ci` rejects it |
| `concurrent()` | test, suite | Marks the test concurrent; a test with a runtime provider then fails |
| `retry(int count)` | test | Extra attempts, 0 to 10; a pass after a retry is `FLAKY` |
| `timeout(long millis)` | test | Per-attempt limit, 1 to 7,200,000; the default is 5,000 |
| `tag(String value)` | test | Adds a tag matching `[A-Za-z0-9._-]{1,64}` |

## TestContext

`worldline.test.TestContext` is passed to every test body and hook. It belongs to one attempt.

### Run information

| Method | Returns | Description |
| --- | --- | --- |
| `seed()` | `long` | The attempt's seed |
| `attempt()` | `int` | 1 for the first attempt, then 2, 3 with `retry` |
| `artifactDirectory()` | `Path` | This test's artifact directory |
| `attach(String name, byte[] bytes)` | `void` | Writes an artifact; name `[A-Za-z0-9][A-Za-z0-9._-]*`, 96 characters, 8 MiB |
| `attach(String name, String text)` | `void` | Writes a UTF-8 text artifact |
| `skip(String reason)` | `void` | Ends the attempt as `SKIPPED` |
| `step(String name, TestAction action)` | `void` | Runs a named step; `--minimize` removes steps by name |
| `step(String name, CheckedStep action)` | `void` | Same, with a no-argument action |
| `onFinished(TestHook hook)` | `void` | Registers a hook for the end of this attempt |
| `onFailed(TestHook hook)` | `void` | Registers a hook that runs if this attempt fails |

### Game access

These need a runtime provider. Without one they throw `test did not configure a runtime
provider`.

| Method | Returns | Description |
| --- | --- | --- |
| `runtime()` | `AutomatedMinecraftRuntime` | The controlled game |
| `capability(Class<T> type)` | `T` | The runtime as an optional capability interface, or an error |
| `tick()` | `void` | Advances one game tick |
| `tick(int count)` | `void` | Advances `count` ticks |
| `player()` | `GamePlayer` | The controlled local player |
| `health()` | `int` | `player().health()` |
| `selectedHotbarSlot()` | `int` | `player().selectedHotbarSlot()` |
| `position()` | `GamePosition` | `player().position()` |
| `block(int x, int y, int z)` | `BlockState` | Block at a position |
| `block(BlockPosition position)` | `BlockState` | Block at a position |
| `setBlock(BlockPosition position, BlockState state)` | `void` | Writes a block made by `block(String)`; other states fail with `WLTEST E2103` |
| `ui()` | `GameUi` | Semantic UI tree; `E2301` when the runtime has none |
| `screenshot(String name)` | `GameUiImage` | Captures the UI and attaches `<name>.ppm`; needs the `SCREENSHOT` capability |
| `awaitUi(GameUiQuery query, int maximumTicks)` | `GameUiQuery` | Ticks until the query matches a node |
| `awaitUi(GameUiQuery query, int maximumTicks, UiAssertion assertion)` | `GameUiQuery` | Ticks until the assertion passes |

The reads above also record the tick, field and role that a failing assertion reports as its
first divergence.

## Expect

`worldline.test.Expect`, used through `import static worldline.test.Expect.expect`.

| Method | Returns |
| --- | --- |
| `expect(T actual)` | `Expectation<T>` |
| `expect(CheckedValue<T> sample)` | `ChangeExpectation<T>` |
| `expect(WorldlineEvidence actual)` | `BehaviorExpectation` |
| `expectThrown(Class<? extends RuntimeException> type, Runnable action)` | `void` |

### Expectation

| Matcher | Passes when |
| --- | --- |
| `toEqual(T expected)` | `Objects.deepEquals(actual, expected)` |
| `notToEqual(T expected)` | not deep-equal |
| `toBeTrue()`, `toBeFalse()` | `Boolean.TRUE` or `Boolean.FALSE` |
| `toBeNull()`, `notToBeNull()` | null or not null |
| `toContain(String part)`, `notToContain(String part)` | the actual string holds or lacks `part` |
| `toStartWith(String prefix)`, `toEndWith(String suffix)` | string prefix or suffix |
| `toBeGreaterThan(long)`, `toBeGreaterThanOrEqual(long)` | a `Number` compared as `long` |
| `toBeLessThan(long)`, `toBeLessThanOrEqual(long)` | a `Number` compared as `long` |
| `toHaveSize(int)`, `toBeEmpty()` | size of a `Collection`, `Map`, array or `String` |
| `toBeInstanceOf(Class<?>)` | non-null and an instance |
| `toMatchSnapshot(String name)` | equals the stored snapshot `name`; see [snapshots](project-files.md#snapshots) |

A failure throws `WorldlineAssertionError` with `expected()`, `received()` and `divergence()`.

### ChangeExpectation

| Method | Passes when |
| --- | --- |
| `toChange(CheckedStep action)` | the sampled value differs after `action` |
| `toChangeFromTo(T before, T after, CheckedStep action)` | the value is `before`, then `after` |

In Playtest 1.0, `toChangeFromTo(before, after, action)` becomes a deprecated alias of
`toChange().from(before).to(after).when(action)`.

### BehaviorExpectation

| Method | Passes when |
| --- | --- |
| `toMatchVanilla(WorldlineBehavior behavior, String signal, String signature)` | the evidence equals the frozen vanilla pin |
| `toMatchVanilla(String behaviorOrAtlas, String signal, String signature)` | same, by behavior or Atlas id |
| `toMatchEvidence(WorldlineEvidence expected)` | the evidence equals `expected` |

## Each

```java
each(Arrays.asList(1, 2, 3)).test("ticks %s times (row %#)", (context, ticks) -> {
    context.tick(ticks);
    expect(context.runtime().world().time()).toBeGreaterThan(0);
});
```

`each(values).test(name, body)` declares one test per value. In the name, `%#` becomes the row
index from 0 and `%s` the value. `it` is the same as `test`.

## TestCaseBuilder

`worldline()` returns a builder; `run(body)` ends it and returns a `TestBody` for `test`.

| Method | Description |
| --- | --- |
| `runtime(String id)` | Require a provider with this runtime id (`[A-Za-z0-9._-]{1,64}`); a different provider fails the test with `WLTEST E2202` |
| `seed(long value)` | Seed for this test |
| `mod(String path)`, `mod(Path path)` | Mod archive for this test |
| `world(String path)`, `world(Path path)` | World path handed to the provider; b1.7.3 uses only its last name |
| `runtimeOption(String key, String value)` | Provider option; key `[a-z0-9][a-z0-9._-]{0,63}`, visible ASCII value up to 256 characters, at most 32 options |
| `run(TestBody body)` | Builds the test |

Each setting can be given once. A test with `runtime`, `mod` or `world` needs a provider
(`WLTEST E2201` without one).

## Semantic selectors

`block`, `item`, `entity` and `packet` accept only keys backed by promoted evidence. Today the
catalog has <!-- worldline:value playtest.selectors.promoted -->5<!-- /worldline:value --> keys:

| Key | Kind | Id | Access |
| --- | --- | --- | --- |
| `b1.7.3:air` | block | 0:0 | read and write |
| `b1.7.3:glass` | block | 20:0 | read and write |
| `b1.7.3:diamond_sword` | item | 276 | read only |
| `b1.7.3:pig` | entity | 90 | read only |
| `b1.7.3:health` | packet | 8 | read only |

An unknown key fails with `WLTEST E2101`, a key of another kind with `WLTEST E2102`.
`SemanticSelector` exposes `key()`, `kind()`, `legacyId()`, `metadata()`, `evidence()`,
`access()`, `stability()`, `writable()` and `requireWrite()`.

For any other block, read and write through the runtime directly:

```java
context.runtime().world().setBlock(pos(8, 65, 8), new worldline.api.BlockState(1, 0));
```

## Next

- [UI, providers and the runner](ui-and-runtime-api.md): `WorldlineAwait`, the UI tree, runtime
  providers and running specs from Java.
