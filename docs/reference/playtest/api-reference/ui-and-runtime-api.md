---
title: UI, providers and the runner
description: The game UI tree, bounded waits, the runtime provider interface and the classes that run specs from Java.
status: stable
since: 2.0
order: 2
---

# UI, providers and the runner

Look up the UI tree a spec drives, the polling helper, the interface a runtime provider
implements, and the runner classes. The spec DSL and assertions are in the
[Java spec API](java-api.md). Class and package names are today's; [names in 2.0](java-api.md#names-in-20) maps
them.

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
`setValue(n)`, `press(key)`, `hover()` and `dragTo(query)`.

Check a locator with `expect(query)`, like any other value:

| Matcher | Passes when the node |
| --- | --- |
| `toExist()` | is on the screen |
| `toHaveCount(n)` | matches `n` nodes |
| `toBeVisible()` | is drawn |
| `toBeEnabled()`, `toBeDisabled()` | accepts input, or does not |
| `toBeFocused()` | has the focus |
| `toHaveTabIndex(n)` | is `n`th in tab order |
| `toHaveLabel(s)`, `toHaveText(s)`, `toHaveValue(s)` | shows that label, text or value |
| `toBeChecked()`, `toBeSelected()`, `toBeExpanded()`, `toBeReadOnly()` | is in that state |
| `toBeEmpty()` | is a slot with no item |
| `toHaveItem(id, count)` | is a slot holding that stack |
| `toContainItem(id)` | holds that item somewhere |
| `toBeWithinViewport()` | fits inside the screen |
| `toOverlap(query)` | overlaps another node |

Negative checks start with `notTo`, as everywhere: `expect(ui.getByText("Done")).notToExist()`, `notToOverlap(query)`. These `expect` forms are planned for
2.0; today the same checks are `GameUiQuery` methods named `should…`, such as `shouldHaveItem(id, count)` and
`shouldNotOverlap(query)`.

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
`org.lazuria.playtest.TestRuntimeProvider`:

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
| `b1.7.3` | `worldline.b173.B173TestRuntimeProvider` | `games/b1.7.3/adapters/client` |
| `modloader-b1.7.3` | `worldline.modloader.testkit.ModLoaderTestRuntimeProvider` | `loaders/modloader-forge/adapter` |
| `forge-b1.7.3` | `worldline.modloader.testkit.ForgeTestRuntimeProvider` | `loaders/modloader-forge/adapter` |
| `stationapi-b1.7.3` | `worldline.stationapi.StationApiTestRuntimeProvider` | `loaders/stationapi/adapter` |
| `b1.7.3-server-lifecycle` | `worldline.b173server.B173ServerLifecycleTestRuntimeProvider` | `games/b1.7.3/adapters/server` |
| `b1.7.3-server-collision` | `worldline.b173server.B173ServerCollisionTestRuntimeProvider` | `games/b1.7.3/adapters/server` |
| `b1.7.3-server-light` | `worldline.b173server.B173ServerLightTestRuntimeProvider` | `games/b1.7.3/adapters/server` |
| `b1.7.3-server-state-domain` | `worldline.b173server.B173ServerStateDomainTestRuntimeProvider` | `games/b1.7.3/adapters/server` |
| `b1.7.3-server-fluid-dynamics` | `worldline.b173server.B173ServerFluidDynamicsTestRuntimeProvider` | `games/b1.7.3/adapters/server` |
| `b1.7.3-server-mushroom-random-tick` | `worldline.b173server.B173ServerMushroomRandomTickTestRuntimeProvider` | `games/b1.7.3/adapters/server` |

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
