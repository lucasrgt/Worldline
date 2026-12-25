---
title: World actions
description: Make things happen in a test the way a player or the game would.
status: draft
since: 2.0
order: 8
---

# World actions

Make things happen in the world the way a player or the game would: right-click a block, flip a lever, mine with a
pickaxe, spawn a pig. Each action runs the same game code as the real event, so your mod reacts as it would in play.

## Find an action

| Action | Does |
| --- | --- |
| `ctx.useBlock(block)` | Right-clicks the block with an empty hand |
| `ctx.useBlock(block, item)` | Right-clicks the block holding `item` |
| `ctx.useBlock(block, item, BlockFace.WEST)` | The same on one face, such as the wall to put a torch on |
| `ctx.pushButton(button)` | Presses the button |
| `ctx.toggleLever(lever)` | Flips the lever |
| `ctx.pulseRedstone(block, ticks)` | Powers the block for `ticks` ticks |
| `block.breakByHand()` | Breaks the block by hand |
| `block.breakWith(tool)` | Breaks the block as if mined with `tool` |
| `ctx.forceRandomTick(block)` | Runs the block's random tick once |
| `ctx.forceScheduledTick(block)` | Runs the block's pending scheduled tick now |
| `ctx.spawn(type, at)` | Spawns a mob or other entity and returns it |
| `ctx.spawnItem(item).count(n).at(block)` | Drops an item stack |
| `ctx.player().moveTo(x, y, z)` | Puts the player's feet in that block |

Each action takes a block handle, such as the one `ctx.place(block).at(x, y, z)` returns, or a plain `Pos`. Actions
run as `ctx.player()`, without moving it, wherever it stands.

> [!WARNING]
> No action ticks the game: what the action schedules happens on your next `ctx.tick`. Check right after the action
> and you read the world before it.

## Use a block

```java
test("a bucket takes water from the pump", game().run(ctx -> {
    BlockAt pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);

    ctx.useBlock(pump, Items.BUCKET);

    expect(ctx.player()).holds(Items.WATER_BUCKET);
}));
```

`useBlock(block, item)` puts `item` in the selected hotbar slot for the click, and the result of the click stays there.
The other hotbar slots are left alone. The click with an empty hand gives back what the hand held before.

The face is the one the player sees, or the top one. A bucket reaches as far as in the game, 5 blocks from the eyes,
so put the player near the water first with `ctx.player().moveTo`.

## Drive redstone

`pushButton` and `toggleLever` act on a block that must be a button or a lever. A button stays pressed
for 20 ticks, as in the game. `pulseRedstone` powers one place: an empty one holds a redstone torch for that many
ticks, and a solid block holds a lever on a free side. Then the torch or the lever is gone:

```java
test("a pulse opens the gate", game().run(ctx -> {
    BlockAt gate = ctx.place(block("examplemod:gate")).at(8, 65, 8);

    ctx.pulseRedstone(gate.west(), 4);
    ctx.tick(2);

    expect(gate).toBe(block("examplemod:gate").meta(1));
}));
```

An action on the wrong block fails at the action, not at a later assertion. Here `pushButton` hit stone:

```playtest-output
 × the button opens the gate
   java.lang.IllegalStateException: pushButton at (7, 65, 8): expected a button, found b1.7.3:stone [1:0]
   Source  GateSpec.java:6
```

## Break a block with a tool

`breakWith(tool)` follows the game's harvest rules: stone mined by hand drops nothing, stone mined with a
pickaxe drops cobblestone. `ctx.droppedItems()` lists what the break dropped:

```java
test("ruby ore needs an iron pickaxe", game().run(ctx -> {
    BlockAt first = ctx.place(block("examplemod:ruby_ore")).at(8, 65, 8);
    BlockAt second = ctx.place(block("examplemod:ruby_ore")).at(9, 65, 8);

    first.breakWith(Items.STONE_PICKAXE);
    second.breakWith(Items.IRON_PICKAXE);

    expect(ctx.droppedItems()).toContainExactly(item("examplemod:ruby"));
}));
```

## Force a tick on one block

Some blocks act only on a random tick, which can take thousands of ticks to come. `forceRandomTick` runs it now, on
that block only:

```java
test("a cactus ages one step per random tick", game().run(ctx -> {
    ctx.place(Blocks.SAND).at(8, 64, 8);
    BlockAt cactus = ctx.place(Blocks.CACTUS).at(8, 65, 8);

    ctx.forceRandomTick(cactus);

    expect(cactus).toBe(Blocks.CACTUS.meta(1));
}));
```

Many blocks leave a random tick to chance: wheat grows on some of them and a sapling on 1 in 30. Force ticks in a loop
until the block changes, with a limit. A block that never gets random ticks, such as stone, fails with
`forceRandomTick at (8, 64, 8): expected a block with random ticks, found b1.7.3:stone [1:0]`.

`forceScheduledTick` runs a tick the block already asked for, such as a repeater's delay or flowing water, and
removes it from the queue. A block with no pending tick fails with
`forceScheduledTick at (8, 65, 8): no scheduled tick pending`.

> [!NOTE]
> A forced random tick still draws from the world's seeded random, so the result stays the same on every run.

## Spawn mobs and items

```java
test("the shield block hurts no animal", game().run(ctx -> {
    BlockAt shield = ctx.place(block("examplemod:shield_block")).at(8, 65, 8);
    Entity pig = ctx.spawn(Entities.PIG, shield.offset(2, 0, 0));

    ctx.tick(100);

    expect(pig).isAlive().hasHealth(10);
}));
```

`ctx.spawnItem(Items.COAL).count(3).at(chest.above())` drops a stack of three coal on top of the `chest` handle, as
an item entity the player can pick up. Spawned entities count as entities of the world: `ctx.entities(type)` finds
them. A mod's own mob goes by the name the mod registered it with: `Entities.saved("RubyGolem")`.

> [!NOTE]
> A test world is peaceful, and there the game removes zombies, creepers and other monsters on their first tick.

## Next

- [Client input](client-input.md)
- [Game assertions](game-assertions.md)
