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
| `toMatchSnapshot(String name)` | equals the stored snapshot `name`; see [snapshots](file-formats.md#snapshots) |

A failure throws `WorldlineAssertionError` with `expected()`, `received()` and `divergence()`.

### ChangeExpectation

| Method | Passes when |
| --- | --- |
| `toChange(CheckedStep action)` | the sampled value differs after `action` |
| `toChangeFromTo(T before, T after, CheckedStep action)` | the value is `before`, then `after` |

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

## WorldlineAwait

`awaitPolls(n)` returns a `WorldlineAwait` that calls a probe up to `n` times (1 to 100,000).

| Method | Description |
| --- | --- |
| `awaitSlot(Supplier<RemoteInventoryView>, int slot, RemoteItemStack expected)` | Polls until the slot holds the stack |
| `awaitBlock(Supplier<RemoteWorldView>, BlockPosition, BlockState)` | Polls until the chunk is loaded and the block matches |
| `awaitEntity(Supplier<T>, Predicate<T>, String description)` | Polls until the predicate accepts the value |
| `observeWindow(Supplier<T>, int ticks)` | Records an observation window and returns the probe value |
| `telemetry()` | `AwaitTelemetry` counters: waits, polls, failures, observed ticks |

A wait that runs out throws `IllegalStateException("<description> after <n> polls")`.

## Game UI

`context.ui()` returns a `worldline.api.GameUi`.

| Method | Description |
| --- | --- |
| `screen()` | Current screen id, for example `inventory` |
| `nodes()` | Every node of the semantic tree |
| `capabilities()`, `supports(c)`, `require(c)` | Optional operations; `require` fails with `E2302` |
| `openInventory()`, `close()` | Open the player inventory, close the screen |
| `getByRole(role)`, `getByRole(role, name)`, `getByName`, `getById`, `getByLabel`, `getByText`, `getSlot(index)` | Lazy `GameUiQuery` locators |
| `press(GameUiKey key)` | Keyboard input (`KEYBOARD`) |
| `viewport()` | Screen bounds (`GEOMETRY`) |
| `screenshot()` | ARGB capture (`SCREENSHOT`) |

`GameUiQuery` reads with `all()`, `count()`, `exists()`, `first()`, `at(i)`, `single()` and
`bounds()`; acts with `click()`, `rightClick()`, `focus()`, `type(text)`, `fill(text)`,
`setValue(n)`, `press(key)`, `hover()` and `dragTo(query)`; and asserts with `shouldExist()`,
`shouldNotExist()`, `shouldHaveCount(n)`, `shouldBeVisible()`, `shouldBeEnabled()`,
`shouldBeDisabled()`, `shouldBeFocused()`, `shouldHaveTabIndex(n)`, `shouldHaveLabel(s)`,
`shouldHaveText(s)`, `shouldHaveValue(s)`, `shouldBeChecked()`, `shouldBeSelected()`,
`shouldBeExpanded()`, `shouldBeReadOnly()`, `shouldBeEmpty()`, `shouldHaveItem(id, count)`,
`shouldContainItem(id)`, `shouldBeWithinViewport()` and `shouldNotOverlap(query)`.

Node roles are constants on `GameUiNode`: `screen`, `slot`, `inventory`, `workbench`,
`progress`, `energy`, `tank`, `search`, `scroll`, `button`, `textbox`, `label`, `panel`, `text`,
`slider`, `tab`, `tablist`, `scrollbar`, `separator`, `checkbox`, `radio`, `toggle`.

Capabilities (`GameUiCapability`): `SEMANTIC_TREE`, `INVENTORY_LIFECYCLE`, `NODE_CLICK`,
`SECONDARY_CLICK`, `KEYBOARD`, `TEXT_INPUT`, `TEXT_REPLACE`, `VALUE_INPUT`, `POINTER`, `FOCUS`,
`DRAG_DROP`, `GEOMETRY`, `SCREENSHOT`. Keys (`GameUiKey`): `TAB`, `REVERSE_TAB`, `ENTER`,
`SPACE`, `ESCAPE`, `BACKSPACE`, `DELETE`, `HOME`, `END`, `LEFT`, `RIGHT`, `UP`, `DOWN`.

`GameUiImage` has `width()`, `height()`, `argb(x, y)`, `sha256()`, `ppm()` and
`difference(expected)`, which returns a `GameUiImageDiff` with `changedPixels()`,
`maximumChannelDelta()`, `totalChannelDelta()`, `exact()` and `within(pixels, channelDelta)`.

## Runtime providers

A provider opens one fresh game for each test attempt. It implements
`worldline.test.TestRuntimeProvider`:

```java
public interface TestRuntimeProvider {
    String runtimeId();
    TestRuntimeSession open(TestRuntimeRequest request) throws Exception;
}
```

`TestRuntimeRequest` carries `seed()`, `worldPath()`, `modPath()`, `testPath()`,
`runtimeOptions()` and `runtimeOption(key)`. `TestRuntimeSession` is `AutoCloseable` and returns
the game from `runtime()`.

The runner finds a provider by `--provider`. It first asks `ServiceLoader` for a provider whose
`runtimeId()` equals the value, then loads the value as a class name. Two providers with the same
id fail with `multiple providers advertise runtime`.

| Runtime id | Class | Module |
| --- | --- | --- |
| `b1.7.3` | `worldline.b173.B173TestRuntimeProvider` | `adapters/b173-client` |
| `modloader-b1.7.3` | `worldline.modloader.testkit.ModLoaderTestRuntimeProvider` | `adapters/modloader-forge` |
| `forge-b1.7.3` | `worldline.modloader.testkit.ForgeTestRuntimeProvider` | `adapters/modloader-forge` |
| `stationapi-b1.7.3` | `worldline.stationapi.StationApiTestRuntimeProvider` | `adapters/stationapi` |
| `b1.7.3-server-lifecycle` | `worldline.b173server.B173ServerLifecycleTestRuntimeProvider` | `adapters/b173-server` |
| `b1.7.3-server-collision` | `worldline.b173server.B173ServerCollisionTestRuntimeProvider` | `adapters/b173-server` |
| `b1.7.3-server-light` | `worldline.b173server.B173ServerLightTestRuntimeProvider` | `adapters/b173-server` |
| `b1.7.3-server-state-domain` | `worldline.b173server.B173ServerStateDomainTestRuntimeProvider` | `adapters/b173-server` |
| `b1.7.3-server-fluid-dynamics` | `worldline.b173server.B173ServerFluidDynamicsTestRuntimeProvider` | `adapters/b173-server` |
| `b1.7.3-server-mushroom-random-tick` | `worldline.b173server.B173ServerMushroomRandomTickTestRuntimeProvider` | `adapters/b173-server` |

What each runtime can do is on [runtimes](../../../guides/playtest/overview/runtimes.md).

## Running specs from Java

`worldline.testkit.TestRunner` runs specs without the CLI.

```java title="src/main/java/example/RunSpecs.java"
package example;

import java.nio.file.Paths;
import java.util.Arrays;
import worldline.testkit.DefaultReporter;
import worldline.testkit.RunnerOptions;
import worldline.testkit.TestRunResult;
import worldline.testkit.TestRunner;

public final class RunSpecs {
    public static void main(String[] arguments) {
        TestRunResult result = new TestRunner().run(
                Arrays.asList(new FirstSpec()),
                new RunnerOptions().provider(null).seed(173L)
                        .artifacts(Paths.get("build/results")),
                new DefaultReporter(System.out, true));
        System.exit(result.passed() ? 0 : 1);
    }
}
```

The runner classes need Java 21; specs stay Java 8.

`RunnerOptions` has one setter per CLI option: `provider`, `mod`, `world`, `artifacts`,
`snapshots`, `runtimeLock`, `seed`, `timeout`, `retry`, `bail`, `line`, `minimizeBudget` (1 to
10,000, default 64), `ci`, `allowOnly`, `updateSnapshots`, `minimize`, `shuffle`,
`passWithNoTests`, `unicode`, `overlay`, `name`, `file` and `tag`.

Reporters implement `worldline.testkit.TestReporter`, whose callbacks are `runStarted`,
`fileCollected`, `testQueued`, `testStarted`, `artifactRecorded`, `testFinished`, `runFinished`
and `close`. The built-in ones are `DefaultReporter`, `VerboseReporter`, `DotReporter`,
`AgentReporter`, `JsonReporter`, `JUnitReporter` and `CompositeReporter`.
