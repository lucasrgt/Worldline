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

## Names in 2.0

This page lists the API that ships today. The guides use the 2.0 names, which are planned; each one maps to a name
below:

| Today | 2.0 |
| --- | --- |
| `worldline.test.WorldlineSpec` | `org.lazuria.playtest.PlaytestSpec` |
| `import static worldline.test.Worldline.*` | `import static org.lazuria.playtest.Playtest.*` |
| `import static worldline.test.Expect.expect` | `import static org.lazuria.playtest.Expect.expect` |
| `worldline()` | `game()` |
| `context.setBlock(pos(x, y, z), state)` | `ctx.place(block).at(x, y, z)` |
| `src/test/java` | `src/playtest/java` |
| `./gradlew worldlineTest` | `./gradlew playtest` |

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
| `describe(String name, GameCaseBuilder game, SuiteBody body)` | `SuiteDefinition` | A suite whose tests take the settings of `game` |
| `batch(String name, GameCaseBuilder game, SuiteBody body)` | `SuiteDefinition` | A suite whose tests share one world; see [batches](../../../guides/playtest/learn/environments-and-batches.md#share-a-world-with-a-batch) |
| `beforeEach(GameBody hook)` | `void` | Runs before every attempt of every test in the suite |
| `afterEach(GameBody hook)` | `void` | Runs after every attempt |
| `onTestFailed(GameBody hook)` | `void` | Runs after a failed attempt |
| `onTestFinished(GameBody hook)` | `void` | Runs after an attempt that was not skipped |
| `environment(String name, Environment value)` | `void` | Names an environment for `game().environment(name)` |
| `time(t)`, `rain()`, `thunder()`, `difficulty(n)`, `spawn(pos)` | `Environment` | World conditions, which chain |
| `fixture(String name, Fixture value)` | `void` | Names a fixture for `game().fixture(name)` |
| `empty(int x, int y, int z)` | `Fixture` | A box of air to build in: `floor`, `walls`, `set`, `fill` and `contents` |
| `each(Iterable<T> values)` | `Each<T>` | Table of cases; see [Each](#each) |
| `worldline()` | `TestCaseBuilder` | Per-test runtime settings; see [TestCaseBuilder](#testcasebuilder) |
| `game()` | `GameCaseBuilder` | The same settings, with a `GameContext` body; see [game()](#game-and-gamecontext) |
| `pos(int x, int y, int z)` | `Pos` | Block coordinates; a `BlockPosition` that prints as `(x, y, z)` |
| `block(String key)` | `BlockType` | A vanilla block, or a mod's, which is looked up when the test uses it |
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
| `retry(int count)` | test, batch | Extra attempts, 0 to 10; a pass after a retry is `FLAKY` |
| `optional()` | test, suite | A failure is reported as `OPTIONAL_FAILED` and does not fail the run |
| `requiredSuccesses(int k)` | test | With `attempts(n)`: passes when `k` of the attempts pass; no `retry`, no batch |
| `attempts(int n)` | test | Runs the test on `n` seeds in a row, from its own, until the outcome is decided |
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

Planned for 2.0: `screenshot(name)` attaches `<name>.png`, and `toMatchScreenshot` compares it; today it attaches
`<name>.ppm`. See [screenshots](../../../guides/playtest/screenshots-and-renders/renders.md).

The reads above also record the tick, field and role that a failing assertion reports as its
first divergence.

## Expect

`worldline.test.Expect`, used through `import static worldline.test.Expect.expect`.

| Method | Returns |
| --- | --- |
| `expect(T actual)` | `Expectation<T>` |
| `expect(Collection<E> actual)` | `ListExpectation<E>`, which adds `toAllMatch(test)` and `extracting(function)` |
| `expect(() -> value)` | `LiveExpectation<T>`, which reads the value again for each check |
| `expect(value).to(Type::matcher, ...)` | The same assertions, after a [matcher](../../../guides/playtest/authoring/custom-matchers.md) of your own; `notTo` passes when it fails |
| `expect` of a block, region, player, inventory, entity, dropped items, sounds or chunk | The assertions of [game assertions](../../../guides/playtest/learn/game-assertions.md) |
| `given(handle)`, `given(T actual)` | The same assertions as a precondition: a miss fails with `Setup failed: ...` |
| `expectAtEnd(handle)`, `expectAtEnd(T actual)`, `expectAtEnd(() -> value)` | The same assertions, run once when the test body returns |
| `softly(s -> { s.expect(...)...; })` | `void`; runs every assertion, then fails once with all that failed |
| `expect(WorldlineEvidence actual)` | `BehaviorExpectation` |
| `expectThrown(Class<? extends RuntimeException> type, Runnable action)` | `void` |

### Expectation

| Matcher | Passes when |
| --- | --- |
| `toEqual(T expected)` | `Objects.deepEquals(actual, expected)` |
| `notToEqual(T expected)` | not deep-equal |
| `toBeTrue()`, `toBeFalse()` | `Boolean.TRUE` or `Boolean.FALSE` |
| `toBeNull()`, `notToBeNull()` | null or not null |
| `toBe(ItemType item)` | a `Stack` of that item |
| `toBeCloseTo(double expected, double delta)` | a `Number` at most `delta` away |
| `toContain(Object part)`, `notToContain(Object part)` | a string holds or lacks a text, or a collection an element |
| `toContainExactly(Object... elements)` | a collection or array of those elements in that order |
| `toStartWith(String prefix)`, `toEndWith(String suffix)` | string prefix or suffix |
| `toBeGreaterThan(long)`, `toBeGreaterThanOrEqual(long)` | a `Number` compared as `long` |
| `toBeLessThan(long)`, `toBeLessThanOrEqual(long)` | a `Number` compared as `long` |
| `toHaveSize(int)`, `toBeEmpty()` | size of a `Collection`, `Map`, array or `String` |
| `toBeInstanceOf(Class<?>)` | non-null and an instance |
| `toMatchSnapshot(String name)` | equals the stored snapshot `name`; see [snapshots](project-files.md#snapshots) |

A failure throws `WorldlineAssertionError` with `expected()`, `received()` and `divergence()`.

Every matcher returns its subject, so matchers chain, and `because(reason)` before one adds the reason to its failure.

### LiveExpectation

`expect(() -> value)` has the matchers above, and so do the handles of a game test have their own. These follow a
matcher:

| Method | Description |
| --- | --- |
| `within(int ticks)` | Ticks until the checks pass, at most `ticks` times |
| `throughout(int ticks)` | Checks now and after each of `ticks` ticks |
| `now()` | Checks at once, also under auto-tick |
| `toChange()` | On a block or a lambda: `from(a)` and `to(b)`, both optional, then `when(action)` |
| `toChange(CheckedStep action)` | the value differs after `action` |
| `toChangeFromTo(T before, T after, CheckedStep action)` | the same as `toChange().from(before).to(after).when(action)` |

`notTo` matchers check once and take `throughout`, not `within`. `expect(block).toPassThrough(a, b, c).within(n)` checks
the states a block goes through.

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

## game() and GameContext

`game()` takes the same settings as `worldline()`. Its `run(ctx -> ...)` body gets a
`worldline.test.GameContext`, which binds blocks to the test's world and counts ticks.
`testContext()` returns the `TestContext` for the methods `GameContext` does not repeat.

```java
test("a stick burns for 100 ticks", game().run(ctx -> {
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container()
        .put(Furnace.FUEL, Items.STICK)
        .put(Furnace.INPUT, Blocks.IRON_ORE);

    ctx.tickTo(100);
    expect(furnace).toBe(Blocks.LIT_FURNACE);

    ctx.tick();
    expect(furnace).toBe(Blocks.FURNACE);
}));
```

| Method | Returns | Description |
| --- | --- | --- |
| `place(BlockType type)` | `Placement` | A block to place; `facing(Facing)` or `meta(int)`, then `at(x, y, z)` or `at(Pos)` places it |
| `block(int x, int y, int z)`, `block(BlockPosition)` | `BlockAt` | A handle on the block at a position; places nothing |
| `at(BlockPosition)` | `BlockAt` | Same as `block`, for computed positions |
| `rel(int x, int y, int z)` | `BlockAt` | A block of the test's [fixture](../../../guides/playtest/learn/worlds-and-fixtures.md#use-a-fixture), counted from its lowest corner and turned with it |
| `container(BlockPosition)` | `Container` | Same as `block(position).container()` |
| `player()` | `Player` | The local player: `moveTo(x, y, z)` puts its feet in that block; `look(yaw, pitch)`, `lookAt(block)`, `give(item, count)`, `selectSlot(n)`, `heldItem()`, `inventory()`, `health()`, `position()` |
| `input()` | `Input` | The keyboard and mouse; see [client input](../../../guides/playtest/learn/client-input.md) |
| `region(from, to)` | `Region` | The box between two corners, both included: `count(block)`, `fill(block)`, `size()` |
| `useBlock(block)`, `useBlock(block, item)`, `useBlock(block, item, BlockFace)` | `void` | A right click; see [world actions](../../../guides/playtest/learn/world-actions.md) |
| `pushButton(button)`, `toggleLever(lever)`, `pulseRedstone(block, ticks)` | `void` | Redstone |
| `forceRandomTick(block)`, `forceScheduledTick(block)` | `void` | One tick of one block |
| `spawn(EntityType, at)` | `Entity` | A mob or another entity with its feet on the floor of that block |
| `entity(EntityType)`, `entities(EntityType)` | `Entity`, `List<Entity>` | The only one, or every one, that is in the world now |
| `onEachTick(check)` | `void` | Runs the check after every tick until the test ends |
| `settle()`, `settle(max)` | `int` | Ticks until no block is due to change; returns the ticks it took |
| `sequence()` | `Sequence` | `run`, `idle`, `waitUntil` and `thenExpect`; a failure names its step |
| `autoTick(part)`, `autoTick(max, part)` | `void` | Every check in the part waits to pass |
| `spawnItem(ItemType item)` | `ItemSpawn` | An item entity to spawn; `count(n)`, then `at(x, y, z)` or `at(Pos)` spawns it at the block's centre |
| `droppedItems()` | `DroppedItems` | The item entities lying in the world now |
| `breakBlock(BlockPosition)`, `breakBlock(BlockPosition, ItemType tool)` | `void` | Same as `block(position).breakByHand()` or `breakWith(tool)` |
| `save()` | `WorldSave` | Saves the world and the player; `save().reopen()` also leaves the world and loads it again |
| `sounds()`, `particles()` | `WorldEffects` | What the world sent out since the test began; `named(name)`, `atTick(t)` and `near(block, distance)` narrow it down |
| `chunk(int x, int z)` | `ChunkAt` | A chunk by chunk coordinates; see [worlds](../../../guides/playtest/learn/worlds-and-fixtures.md#choose-the-world) |
| `tick()`, `tick(int)` | `void` | Advances the game |
| `tickTo(int t)` | `void` | Ticks until `ticks()` is `t`; a tick already passed fails with `tick 5 is in the past; the test is at tick 10` |
| `ticks()` | `int` | Ticks this test has run; 0 when the body starts |
| `ext(Class<T> type)` | `T` | What an [extension](../../../guides/playtest/authoring/extensions.md) registered for its mod; one object per test |

`game()` also has `seed(String)`, which reads text as the Create World screen does, `timeout(ms)`, the limit of one
attempt, `worldgen()`, which starts in generated terrain in place of flat stone, and `autoTick()`, `autoTick(max)` and
`manualTick()`; see [waiting for the game](../../../guides/playtest/learn/ticking-the-game.md#choose-where-auto-tick-applies).
Four more settings prepare the world: `environment(name)` or `environment(value)`, `fixture(name)` or `fixture(value)`,
`setupTicks(n)`, and for a fixture `rotations(ALL)` and `sealed()`; see
[worlds and fixtures](../../../guides/playtest/learn/worlds-and-fixtures.md) and
[rotations and sealed areas](../../../guides/playtest/learn/rotations-and-sealed-areas.md).

`game()` runs the game with the local player ticked (runtime option `player=ticked`): it falls,
walks and picks up items as in a playing client. A test that sets `runtimeOption("player", ...)`
itself keeps its own value.

`BlockAt` reads the current block on every call: `state()`, `set(BlockType)`, `container()`,
`breakByHand()` and `breakWith(ItemType tool)` (the block's own removal and harvest code runs, so
drops spawn as in the game),
`tileEntity()`, `pos()`, `offset(dx, dy, dz)`,
`above()`, `below()`, `north()`, `south()`, `east()` and `west()`.

`tileEntity()` reads the block entity: `id()` is its saved id, such as `Furnace`, or null, and `nbt(path)` is one
value of what it saves, such as `nbt("Text1")` of a sign or `nbt("Items.0.id")` of a chest. A path steps through
compounds by name and through lists by index; a path that is not there gives null. Byte, short and int values are
`Integer`, and `nbt()` is the whole compound as a `Map`.

`Container` writes and reads slots: `put(slot, item)`, `put(slot, item, count)` and `get(slot)`.
A slot is a typed constant such as `Furnace.FUEL` or a plain index. Errors name the problem:

| Call | Error |
| --- | --- |
| `container()` on a block without one | `no container at (8, 65, 8): found b1.7.3:stone` |
| `put(Furnace.FUEL, ...)` on a chest | `Furnace.FUEL belongs to b1.7.3:furnace, not b1.7.3:chest at (8, 65, 8)` |
| `put(3, ...)` on a furnace | `slot 3 is outside b1.7.3:furnace at (8, 65, 8), which has 3 slots` |

`expect(BlockAt).toBe(BlockType)` checks the block at the current tick. Only `within` and `throughout` move time.
`atTick(t)` after `toBe` still ticks to `t` first, but is deprecated in favour of `tickTo`. A block type without `.meta(n)`
matches every metadata value. A failure reads
`block at (8, 65, 8) is not b1.7.3:furnace at tick 101`, and the reporter prints the spec line.
`given(BlockAt).is(BlockType)` fails with `Setup failed: ...` instead.

`Entity` reads the entity as it is now: `type()`, `id()`, `position()`, `pos()`, `alive()`, `burning()`, `onGround()`,
`health()`, `nbt()`, `nbt(path)` and `remove()`. `Entities` holds the vanilla kinds, and `Entities.saved(name)` is an
entity of a mod, by the name it was registered with.

`expect(ctx.droppedItems()).toContainItem(item)` and `expect(ctx.player().inventory()).contains(item)`
pass when at least one of the item is there; both take an optional count.

`expect(ctx.sounds())` and `expect(ctx.particles())` have `toContain(name)`, `toContain(name, count)` with an exact
count, `notToContain(name)` and `toBeEmpty()`. The names are those of the game, such as `random.click`,
`random.explode` or `smoke`. They are what the world sends to every listener: the click of a button on a screen and
the blows on a block that does not break yet are not among them. A door says `random.door_open` or
`random.door_close` at random, in the game too.

`expect(ctx.chunk(x, z))` has `toContain(block)`, `toContain(block, count)` with a minimum, and
`notToContain(block)`.

Inside a `game().run` body, `block(key)` and `item(key)` also accept a key that a loaded mod named,
such as `examplemod:ruby_block` and `examplemod:ruby`. `place`, `set` and `toBe` take the
`BlockState` that `block(key)` returns.

`org.lazuria.playtest.vanilla` holds `Blocks`, `Items`, `Furnace` (`INPUT`, `FUEL`, `OUTPUT`) and
`Facing`. `Blocks` lists every block of the [block census](../../census-entities-items.md) and is also the item with
that id; `Items` lists the items that are not blocks. `.meta(n)` picks a block variant and `.damage(n)` an item
variant, such as `Blocks.WOOL.meta(14)` and `Items.DYE.damage(4)`.

### Machine ports

`container()` takes a slot number, a constant such as `Furnace.INPUT`, or `slot("role")` and `slot("role", index)` from
a [machine map](../machine-map.md). Tanks and energy are read through the adapter that an extension registers; see
[machines](../../../guides/playtest/learn/machines.md).

| Method | Returns | Description |
| --- | --- | --- |
| `block.tank(name)`, `block.gas(name)` | `Tank` | `fill(fluid, amount)`, `amount()` and `fluid()`, null when empty |
| `block.energy()` | `EnergyPort` | `charge(amount)` and `stored()` |
| `fluid(key)`, `gas(key)`, `Fluids.WATER`, `Fluids.LAVA` | `Fluid` | What a tank holds |
| `expect(tank)` | `TankExpectation` | `contains(fluid)`, `contains(fluid, amount)` for that amount or more, and `isEmpty()` |
| `expect(energy)` | `EnergyExpectation` | `hasStored(amount)`, exactly |
| `block.tileEntity().put(key, value)` | `TileEntityAt` | Replaces one saved value of the block entity and loads it again |

## Semantic selectors

`block` and `item` accept the key of every vanilla block and item, such as `b1.7.3:cobblestone`. `entity` and
`packet` accept only keys backed by promoted evidence. The keys with promoted evidence are
<!-- worldline:value playtest.selectors.promoted -->5<!-- /worldline:value -->:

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

For a block without a key, read and write through the runtime directly:

```java
context.runtime().world().setBlock(pos(8, 65, 8), new worldline.api.BlockState(1, 0));
```

## Next

- [UI, providers and the runner](ui-and-runtime-api.md): `WorldlineAwait`, the UI tree, runtime
  providers and running specs from Java.
