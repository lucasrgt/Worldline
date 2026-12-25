---
title: Test context
description: Everything the ctx of a game test gives you, grouped by what you reach with it.
status: draft
since: 2.0
order: 0
---

# Test context

`ctx`, the test context, directs the test from outside the game: it holds the world, the clock, the players and the
server, and it is not a player itself. A player is a body you can move and fill, and `ctx.input()` is the pair of
hands on its keyboard and mouse.

<!-- parts -->

| Part | On ctx | Think of it as | Example call |
| --- | --- | --- | --- |
| World | `place`, `rel`, `spawn` | The stage | `ctx.rel(3, 1, 0)` |
| Time | `tick`, `tickTo` | A clock that moves only when the test says | `ctx.tick(20)` |
| Players | `player()`, `player(i)` | Bodies: position, health, inventory, held item | `ctx.player().moveTo(x, y, z)` |
| Input | `input()` | Hands on the keyboard and mouse | `ctx.input().pressKey(Key.E)` |
| Screen and camera | `ui()`, `camera()` | What the player sees: the open screen and the view | `ctx.camera().look(yaw, pitch)` |
| Server | `server()` | The administration | `ctx.server().runCommand(cmd)` |
| Saves | `save()` | The world on disk | `ctx.save().reopen()` |
| Extensions | `ext(type)` | A mod's own tools | `ctx.ext(Energy.class)` |

One `ctx` per test. With several players there are several bodies, all reached through it.

> [!TIP]
> Change state directly with the player, or act like a person with input. Direct is faster; input tests the real
> path: `ctx.input().pressKey(Key.E)` opens the inventory screen the way a player does.

## Where ctx comes from

Every game test and every hook that touches the game receives a `ctx`, and it belongs to that one attempt of that one
test. `game().run(ctx -> { … })` starts the game and hands the body a `ctx`. A test that doesn't use the game takes no
`ctx` and never starts the game:

```java
test("glass is block 20", () -> {
    expect(Blocks.GLASS.legacyId()).toEqual(20);
});

test("glass can be placed", game().run(ctx -> {
    BlockAt glass = ctx.place(Blocks.GLASS).at(8, 65, 8);
    expect(glass).toBe(Blocks.GLASS);
}));
```

> [!NOTE]
> `beforeEach`, `afterEach`, `onTestFailed` and `onTestFinished` receive the same `ctx` as the test; see
> [setup and teardown](../learn/setup-and-teardown.md). To give tests named positions in a shared structure, use a
> [fixture](../learn/worlds-and-fixtures.md) and `ctx.rel`; the
> [fixture coordinates diagram](../learn/worlds-and-fixtures.md#use-a-fixture) shows how `rel` counts.

## Blocks: handles and positions

A block handle, `BlockAt`, is one position in the test's world. You get one in three ways, in this order of use:

| Verb | Does | Use it for |
| --- | --- | --- |
| `ctx.place(block).at(x, y, z)` | Places the block and returns its handle | Every block the test puts in the world |
| `ctx.block(x, y, z)` | Returns the handle and changes nothing | A block you will check, or one your mod fills |
| `handle.set(block)` | Changes the block you already hold | A change in the middle of the test |

Name a handle after its role in the test, `furnace` or `door`, so assertions read like the rule they check:

```java
BlockAt furnace = ctx.place(Blocks.FURNACE).facing(Facing.SOUTH).at(8, 65, 8);
BlockAt below = ctx.block(8, 64, 8);
given(below).is(Blocks.STONE);

below.set(Blocks.AIR);

expect(furnace).toBe(Blocks.FURNACE);
```

Settings for `place` go before `at`: `facing(direction)` and `meta(n)`. `expect(handle)` and `given(handle)` read
the block that is there when they check, so the same handle follows the block across ticks.

| Handle method | Returns or does |
| --- | --- |
| `set(block)` | Writes a block, vanilla or `block("modid:name")` |
| `container()` | Its furnace, chest or dispenser slots: `put(slot, item)`, `get(slot)` |
| `tileEntity()` | Its TileEntity: `id()`, and the data it saves with `nbt(path)`, such as `nbt("Items.0.Count")` |
| `pos()` | Its plain position, a `Pos` |
| `offset(dx, dy, dz)` | The handle that many blocks away |
| `above()`, `below()`, `north()`, `south()`, `east()`, `west()` | The neighbouring handle |

`Pos` is the plain coordinate value, made with `pos(x, y, z)`, and `ctx.at(pos)` reads the block at one. Use these
lower-level forms only where they help:

- **A computed position**, such as one in a loop: `ctx.at(pos(x, 64, z))`.
- **Picking the world**, when a test has a server and clients: `ctx.server().at(door.pos())` against
  `ctx.player(1).client().at(door.pos())`; see [test on a server](../servers/overview.md#read-the-server-or-one-client).

## The world

| Method | Returns or does |
| --- | --- |
| `place(block).at(x, y, z)`, `block(x, y, z)` | A block handle; see above |
| `at(pos)` | The block at a plain position |
| `region(from, to)` | The box between two corners, for [region assertions](../learn/game-assertions.md#check-a-region) |
| `entity(type)`, `entities(type)` | The only entity of a type, or all of them |
| `spawn(type, at)` | A new entity, at a handle or a position |
| `spawnItem(item).count(n).at(block)` | A new item stack on the ground |
| `rel(x, y, z)` | A handle relative to the [fixture](../learn/worlds-and-fixtures.md#use-a-fixture) |

```java
BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
expect(ctx.region(ruby.offset(-1, -1, -1), ruby.offset(1, -1, 1))).isAll(Blocks.STONE);
```

The [world actions](../learn/world-actions.md) (`useBlock`, `pushButton`, `toggleLever` and the others) are also
methods of `ctx`, and take a handle or a position.

## Time

| Method | Does |
| --- | --- |
| `tick()`, `tick(n)` | Runs one or `n` ticks |
| `tickTo(t)` | Runs ticks until `ticks()` is `t`; fails if `t` has passed |
| `ticks()` | How many ticks the test has run |
| `sequence()` | Starts a [sequence](../learn/ticking-the-game.md#chain-waits-with-a-sequence) of waits and actions |
| `onEachTick(check)` | Runs a check after every tick from now on |

```java
BlockAt door = ctx.place(Blocks.IRON_DOOR).at(8, 65, 8);
BlockAt lever = ctx.place(Blocks.LEVER).at(7, 65, 8);
ctx.sequence()
    .run(() -> ctx.toggleLever(lever))
    .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(4)), 5);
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

## Input, screen and camera

| Method | Returns |
| --- | --- |
| `input()` | Keyboard and mouse of the client; see [client input](../learn/client-input.md) |
| `input().awaitScreen(screen, maxTicks)` | Ticks until the screen opens |
| `ui()` | The open screen as a tree of nodes; see [driving a UI](../scripts-and-inputs/driving-a-ui.md) |
| `screenshot(name)` | Captures the window and attaches it to the report |
| `camera()` | The player's view: position, look direction, field of view and F5 perspective |

```java
ctx.input().pressKey(Key.E);
ctx.input().awaitScreen(Screens.INVENTORY, 5);
expect(ctx.ui().getSlot(36)).toHaveItem(Items.COAL, 3);
```

```java
ctx.camera().at(8, 70, 8).look(90, 30);
ctx.camera().perspective(Perspective.THIRD_PERSON);
```

Camera journeys move the view the same way on every run, for frame-time and rendering checks. They and
`toMatchScreenshot` are in [screenshots](../screenshots-and-renders/renders.md#point-the-camera).

## The server and saves

| Method | Returns or does |
| --- | --- |
| `server()` | The dedicated server of `game().server()`; fails in singleplayer |
| `save()` | Writes the world to disk |
| `save().reopen()` | Saves, leaves the world and loads it again from the save |

```java
ctx.server().runCommand("time set 13000");
ctx.save().reopen();
```

See [admin commands](../servers/admin-commands.md) and [saves and restarts](../servers/saves-and-restarts.md).

## Extensions

`ext(type)` returns a context extension: methods a mod or library adds for its own content, such as an energy reader:

```java
BlockAt cell = ctx.place(block("examplemod:energy_cell")).at(8, 65, 8);
expect(ctx.ext(Energy.class).at(cell).stored()).toBe(500);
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
| `onFailed(hook)`, `onFinished(hook)` | Runs a hook when this attempt fails, or when it ends; for this test only |
| `step(name, action)` | Runs part of the test as a named step; a failure names the step |

```java
if (ctx.player().position().y() < 63) ctx.skip("this seed spawns the player under sea level");
ctx.attach("energy.txt", "stored=" + ctx.ext(Energy.class).at(cell).stored());
```

The files land in `build/playtest/artifacts/<test id>/`.

## Next

- [Custom matchers](custom-matchers.md)
- [Extensions](extensions.md)
