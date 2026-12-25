---
title: Game assertions
description: Check the player, inventories, regions, containers and entities in the words of the game.
status: draft
since: 2.0
order: 1
---

# Game assertions

Assert on game objects in the words of the game: a player's health, the coal in an inventory, the air in a room. Each
assertion knows its object, so the failure names the field that was wrong.

## Find an assertion

| Subject | Read it with | Assertions |
| --- | --- | --- |
| The player | `ctx.player()` | `hasHealth(n)`, `isOnGround()`, `holds(item)`, `isAt(block)`, `isAlive()`, `isBurning()` |
| The player's inventory | `ctx.player().inventory()` | `contains(item, count)`, `contains(item)`, `doesNotContain(item)`, `isEmpty()` |
| A box of blocks | `ctx.region(from, to)` | `isAll(block)`, `contains(block)`, `doesNotContain(block)` |
| A furnace, chest or dispenser | `furnace.container()` | `get(slot)`, then any matcher |
| An entity | `ctx.entity(type)`, `ctx.entities(type)` | `isAt(block)`, `isAlive()`, `isOnGround()`, `isBurning()`, `hasHealth(n)` |
| Items on the ground | `ctx.droppedItems()` | `toContainItem(item, count)`, `toContainExactly(items)`, `toAllMatch(test)`, `toBeEmpty()` |
| A block | `ctx.block(x, y, z)` | `toBe(block)` and the other [matchers](using-matchers.md) |

Every assertion returns the same subject, so you can chain them; the chain stops at the first one that fails.

## Check the player

```java
test("mining stone keeps the pickaxe in hand", game().run(ctx -> {
    ctx.player().give(Items.DIAMOND_PICKAXE);
    BlockAt stone = ctx.place(Blocks.STONE).at(8, 65, 9);

    stone.breakWith(Items.DIAMOND_PICKAXE);

    expect(ctx.player()).hasHealth(20).isOnGround().holds(Items.DIAMOND_PICKAXE);
}));
```

The failure names the property, so you don't have to work out which call in the chain broke:

```playtest-output
 × mining stone keeps the pickaxe in hand
   org.lazuria.playtest.WorldlineAssertionError: player is not on the ground
   Expected  on ground
   Received  in the air, 1.4 blocks above b1.7.3:stone at (8, 64, 8)
   Source  MiningSpec.java:14
```

`holds` checks the item in the selected hotbar slot. `isOnGround` is what the last tick found, so tick once after you
move the player.

> [!NOTE]
> Health is in half hearts, from 0 to 20.

## Check an inventory

`contains(item, count)` passes when the inventory holds at least `count` of the item, added up over every slot:

```java
test("coal stacks in one slot", game().run(ctx -> {
    ctx.player().give(Items.COAL, 3);

    ctx.player().give(Items.COAL, 2);

    expect(ctx.player().inventory()).contains(Items.COAL, 5);
}));
```

```playtest-output
 × coal stacks in one slot
   org.lazuria.playtest.WorldlineAssertionError: inventory has too few b1.7.3:coal
   Expected  at least 5
   Received  3 (slot 0: 3)
   Source  InventorySpec.java:10
```

> [!WARNING]
> An item without a damage value counts every variant and every wear: `contains(Items.DYE)` counts every dye, and
> `Items.DYE.damage(4)` only lapis lazuli. Give the damage value when the variant matters.

## Check a region

`ctx.region(from, to)` is the box between two corners, both included. Give the corners as handles, often with
`offset(dx, dy, dz)`, or as positions. `isAll` checks every block in it:

```java
test("the explosion clears the room", game().run(ctx -> {
    BlockAt tnt = ctx.block(8, 65, 8);
    ctx.spawn(Entities.PRIMED_TNT, tnt);

    ctx.tick(81);

    expect(ctx.region(tnt.offset(-1, 0, -1), tnt.offset(1, 1, 1))).isAll(Blocks.AIR);
}));
```

The failure lists the blocks that differ, up to ten, and how many there are in total:

```playtest-output
 × the explosion clears the room
   org.lazuria.playtest.WorldlineAssertionError: region (7, 65, 7) to (9, 66, 9) is not all b1.7.3:air
   Expected  b1.7.3:air
   Received  2 of 18 blocks differ: (7, 65, 7) b1.7.3:stone [1:0], (9, 66, 9) b1.7.3:dirt [3:0]
   Source  TntSpec.java:10
```

## Check a furnace and an entity

`container()` on a block handle is the container in that block: a furnace, a chest or a dispenser. `put(slot, item)`
fills a slot and returns the container, so puts chain; `get(slot)` reads a slot. Furnace slots have names:
`Furnace.INPUT`, `Furnace.FUEL` and `Furnace.OUTPUT`.

```java
test("coal smelts one iron ore", game().run(ctx -> {
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE);

    expect(() -> furnace.container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT).within(220);
}));
```

`get` reads the slot once, so the wait needs the lambda; see
[waiting on a handle or a lambda](ticking-the-game.md#wait-on-a-handle-or-a-lambda).

If there is no container in that block, the test fails with `no container at (8, 65, 8): found b1.7.3:stone`.
Mod machines with their own slots, tanks and energy are on [machines](machines.md).

`ctx.entity(type)` returns the only entity of that type, and fails if there are none or more than one.
`ctx.entities(type)` returns them all as a list. `isAt(block)` passes when the entity stands in that block:

```java
test("the pig stays in its pen", game().fixture(empty(3, 3, 3).floor(Blocks.GRASS).walls(Blocks.FENCE)).run(ctx -> {
    BlockAt pen = ctx.rel(1, 1, 1);
    ctx.spawn(Entities.PIG, pen);

    ctx.tick(200);

    expect(ctx.entity(Entities.PIG)).isAlive().isAt(pen);
}));
```

## Check the setup with given

`given` takes every assertion on this page, with `is` in place of `toBe`. A failed `given` means the world was not
what the test needed, so Playtest reports a setup failure instead of a test failure:

```java
test("the pump drains the pool", game().run(ctx -> {
    Region pool = ctx.region(pos(6, 64, 6), pos(10, 64, 10));
    given(pool).isAll(Blocks.WATER);
    ctx.place(block("examplemod:pump")).at(8, 65, 8);

    ctx.tick(400);

    expect(pool).isAll(Blocks.AIR);
}));
```

```playtest-output
 × the pump drains the pool
   java.lang.IllegalStateException: Setup failed: region (6, 64, 6) to (10, 64, 10) is not all b1.7.3:water:
   expected b1.7.3:water, was 25 of 25 blocks differ: (6, 64, 6) b1.7.3:sand [12:0], ...
   Source  PumpSpec.java:4
```

A setup failure still fails the run. It tells you to fix the scenario, often the seed or the
[fixture](worlds-and-fixtures.md), before you look at your mod.

## Next

- [Machines: slots, tanks and energy](machines.md)
- [Custom matchers](../authoring/custom-matchers.md)
