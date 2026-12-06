---
title: World actions
description: Use blocks, press buttons, flip levers, pulse redstone, break blocks with a tool, force random and scheduled ticks, and spawn mobs and items from a test.
status: draft
since: 2.0
order: 6
---

# World actions

Make things happen in the world the way a player or the game would: right-click a block, flip a lever, mine with a
pickaxe, spawn a pig. Each action runs the same game code as the real event, so your mod reacts as it would in play.

## Find an action

| Action | Does |
| --- | --- |
| `ctx.useBlock(block)` | Right-clicks the block with an empty hand |
| `ctx.useBlock(block, item)` | Right-clicks the block holding `item` |
| `ctx.pushButton(button)` | Presses the button |
| `ctx.toggleLever(lever)` | Flips the lever |
| `ctx.pulseRedstone(block, ticks)` | Powers the block for `ticks` ticks |
| `ctx.breakBlock(block)` | Breaks the block by hand |
| `ctx.breakBlock(block, tool)` | Breaks the block as if mined with `tool` |
| `ctx.forceRandomTick(block)` | Runs the block's random tick once |
| `ctx.forceScheduledTick(block)` | Runs the block's pending scheduled tick now |
| `ctx.spawn(type, at)` | Spawns a mob or other entity and returns it |
| `ctx.spawnItem(item, count, at)` | Drops an item stack |

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. Each action takes a
block handle, such as `ctx.place(…).at(x, y, z)` returns, or a plain `Pos`. Actions run as
`ctx.player()`, without moving it, and no action ticks the game: what the action schedules happens on your next
`ctx.tick`.

## Use a block

```java
test("a bucket takes water from the pump", game().run(ctx -> {
    // Arrange
    BlockAt pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);

    // Act
    ctx.useBlock(pump, Items.BUCKET);

    // Assert
    expect(ctx.player()).holds(Items.WATER_BUCKET);
}));
```

`useBlock(block, item)` puts `item` in the selected hotbar slot for the click, and the result of the click stays there.
The other hotbar slots are left alone.

## Drive redstone

`pushButton` and `toggleLever` act on a block that must be a button or a lever. A button stays pressed
for 20 ticks, as in the game. `pulseRedstone` powers any block, like a redstone torch placed and removed:

```java
test("a pulse opens the gate", game().run(ctx -> {
    // Arrange
    BlockAt gate = ctx.place(block("examplemod:gate")).at(8, 65, 8);

    // Act
    ctx.pulseRedstone(gate.west(), 4);
    ctx.tick(2);

    // Assert
    expect(gate).toBe(block("examplemod:gate").meta(1));
}));
```

An action on the wrong block fails at the action, not at a later assertion:

```playtest-output
 FAIL GateSpec > the button opens the gate
 pushButton at (7, 65, 8): expected a button, found b1.7.3:stone [1:0]

 ❯ GateSpec.java:6
```

## Break a block with a tool

`breakBlock(block, tool)` follows the game's harvest rules: stone mined by hand drops nothing, stone mined with a
pickaxe drops cobblestone. `ctx.droppedItems()` lists what the break dropped:

```java
test("ruby ore needs an iron pickaxe", game().run(ctx -> {
    // Arrange
    BlockAt first = ctx.place(block("examplemod:ruby_ore")).at(8, 65, 8);
    BlockAt second = ctx.place(block("examplemod:ruby_ore")).at(9, 65, 8);

    // Act
    ctx.breakBlock(first, Items.STONE_PICKAXE);
    ctx.breakBlock(second, Items.IRON_PICKAXE);

    // Assert
    expect(ctx.droppedItems()).toContainExactly(item("examplemod:ruby"));
}));
```

## Force a tick on one block

Some blocks act only on a random tick, which can take thousands of ticks to come. `forceRandomTick` runs it now, on
that block only:

```java
test("crops grow one stage per random tick", game().run(ctx -> {
    // Arrange
    ctx.place(Blocks.FARMLAND).meta(7).at(8, 64, 8);
    BlockAt wheat = ctx.place(Blocks.CROPS).at(8, 65, 8);

    // Act
    ctx.forceRandomTick(wheat);

    // Assert
    expect(wheat).toBe(Blocks.CROPS.meta(1));
}));
```

`forceScheduledTick` runs a tick the block already asked for, such as a repeater's delay or flowing water, and
removes it from the queue. A block with no pending tick fails with
`forceScheduledTick at (8, 65, 8): no scheduled tick pending`. A random tick still draws from the world's seeded
random, so the result stays the same on every run.

## Spawn mobs and items

```java
test("a creeper near the shield block does nothing", game().run(ctx -> {
    // Arrange
    BlockAt shield = ctx.place(block("examplemod:shield_block")).at(8, 65, 8);
    Entity creeper = ctx.spawn(Entities.CREEPER, shield.offset(2, 0, 0));

    // Act
    ctx.tick(100);

    // Assert
    expect(creeper).isAlive();
    expect(shield).toBe(block("examplemod:shield_block"));
}));
```

`spawnItem(Items.COAL, 3, hopper.above())` drops a stack of three coal above the `hopper` handle, as an item entity, which mobs and hoppers can pick up.
Spawned entities count as entities of the world: `ctx.entities(type)` finds them.

## Next

- [Client input](client-input.md)
- [Game assertions](game-assertions.md)
