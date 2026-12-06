---
title: Test context
description: What the ctx parameter of a game test gives you, grouped by the world, time, the player, input and UI, the server and saves, extensions and run information.
status: draft
since: 2.0
order: 0
---

# Test context

`ctx` is the test context, your handle to the running game. Every game test and every hook that touches the game
receives one, and it belongs to that one attempt of that one test.

## Where ctx comes from

`game().run(ctx -> { … })` starts the game and hands the body a `ctx`. A test that doesn't use the game takes no
`ctx` and never starts the game:

```java
test("glass is block 20", () -> {
    expect(Blocks.GLASS.legacyId()).toEqual(20);
});

test("glass can be placed", game().run(ctx -> {
    ctx.setBlock(pos(8, 65, 8), Blocks.GLASS);
    expect(ctx.at(pos(8, 65, 8))).toBe(Blocks.GLASS);
}));
```

`beforeEach`, `afterEach`, `onTestFailed` and `onTestFinished` receive the same `ctx` as the test; see
[setup and teardown](../learn/setup-and-teardown.md).

## The world

| Method | Returns or does |
| --- | --- |
| `at(pos)` | The block at `pos` |
| `setBlock(pos, block)` | Writes a block, vanilla or `block("modid:name")` |
| `region(from, to)` | The box between two corners, for [region assertions](../learn/game-assertions.md#check-a-region) |
| `container(pos)` | The furnace, chest or dispenser at `pos`, with its slots |
| `tileEntity(pos)` | The TileEntity at `pos`, for mod data: `nbt(key)` |
| `entity(type)`, `entities(type)` | The only entity of a type, or all of them |
| `spawn(type, pos)`, `spawnItem(item, count, pos)` | A new entity or item stack |
| `rel(x, y, z)` | A position relative to the [fixture](../learn/worlds-and-fixtures.md#use-a-fixture) |

```java
ctx.setBlock(pos(8, 65, 8), block("examplemod:ruby_block"));
expect(ctx.region(pos(7, 64, 7), pos(9, 64, 9))).isAll(Blocks.STONE);
```

The [world actions](../learn/world-actions.md) (`useBlock`, `pushButton`, `breakBlock` and the others) are also
methods of `ctx`.

## Time

| Method | Does |
| --- | --- |
| `tick()`, `tick(n)` | Runs one or `n` ticks |
| `ticks()` | How many ticks the test has run |
| `sequence()` | Starts a [sequence](../learn/ticking-the-game.md#chain-waits-with-a-sequence) of waits and actions |
| `onEachTick(check)` | Runs a check after every tick from now on |

```java
ctx.sequence()
    .run(() -> ctx.toggleLever(pos(7, 65, 8)))
    .waitUntil(() -> expect(ctx.at(pos(8, 65, 8))).toBe(Blocks.IRON_DOOR.meta(4)), 5);
```

## The player

| Method | Returns |
| --- | --- |
| `player()` | The local player, or player 0 on a server |
| `player(i)` | Player `i` of `game().server().players(n)` |
| `inventory()` | `player().inventory()` |

```java
ctx.player().give(Items.COAL, 3);
expect(ctx.player().inventory()).contains(Items.COAL, 3);
expect(ctx.player()).hasHealth(20).isOnGround();
```

## Input and UI

| Method | Returns |
| --- | --- |
| `input()` | Keyboard and mouse of the client; see [client input](../learn/client-input.md) |
| `input().awaitScreen(screen, maxTicks)` | Ticks until the screen opens |
| `ui()` | The open screen as a tree of nodes; see [driving a UI](../scripts-and-inputs/driving-a-ui.md) |
| `screenshot(name)` | Captures the window and attaches it to the report |

```java
ctx.input().pressKey(Key.E);
ctx.input().awaitScreen(Screens.INVENTORY, 5);
ctx.ui().getSlot(36).shouldHaveItem(Items.COAL, 3);
```

## The server and saves

| Method | Returns or does |
| --- | --- |
| `server()` | The dedicated server of `game().server()`; fails in singleplayer |
| `save()` | Writes the world to disk |
| `save().reopen()` | Saves, stops the game and starts it again from the save |

```java
ctx.server().runCommand("time set 13000");
ctx.save().reopen();
```

See [servers and players](../learn/servers-and-players.md).

## Extensions

`ext(type)` returns a context extension: methods a mod or library adds for its own content, such as an energy reader:

```java
expect(ctx.ext(Energy.class).at(pos(8, 65, 8)).stored()).toBe(500);
```

An unknown type fails with `no extension provides Energy; add it to extensions in playtest.toml`. See
[extensions](extensions.md).

## Run information

| Method | Returns or does |
| --- | --- |
| `attempt()` | 1 for the first attempt, then 2 and 3 with `retry` |
| `seed()` | The world seed of this attempt |
| `skip(reason)` | Ends the attempt as skipped, with the reason in the report |
| `attach(name, bytes)`, `attach(name, text)` | Saves a file with the test's report |

```java
if (ctx.player().position().y() < 63) ctx.skip("this seed spawns the player under sea level");
ctx.attach("energy.txt", "stored=" + ctx.ext(Energy.class).at(pos(8, 65, 8)).stored());
```

The files land in `build/playtest/artifacts/<test id>/`.

## Next

- [Custom matchers](custom-matchers.md)
- [Extensions](extensions.md)
