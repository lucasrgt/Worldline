---
title: Game assertions
description: Assert on the player, an inventory, a region of blocks, a furnace and an entity with assertions that read like the game, and check the setup with given.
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
| The player | `ctx.player()` | `hasHealth(n)`, `isOnGround()`, `holds(item)`, `isAt(block)`, `isBurning()` |
| The player's inventory | `ctx.player().inventory()` | `contains(item, count)`, `contains(item)`, `doesNotContain(item)`, `isEmpty()` |
| A box of blocks | `ctx.region(from, to)` | `isAll(block)`, `contains(block)`, `doesNotContain(block)` |
| A furnace, chest or dispenser | `furnace.container()` | `get(slot)`, then any matcher |
| An entity | `ctx.entity(type)`, `ctx.entities(type)` | `isAt(block)`, `isBurning()`, `isAlive()` |
| A block | `ctx.block(x, y, z)` | `toBe(block)` and the other [matchers](using-matchers.md) |

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. Every assertion returns
the same subject, so you can chain them; the chain stops at the first one that fails.

## Check the player

```java
test("mining stone keeps the pickaxe in hand", game().run(ctx -> {
    // Arrange
    ctx.player().give(Items.DIAMOND_PICKAXE);
    BlockAt stone = ctx.place(Blocks.STONE).at(8, 65, 9);

    // Act
    ctx.breakBlock(stone, Items.DIAMOND_PICKAXE);

    // Assert
    expect(ctx.player()).hasHealth(20).isOnGround().holds(Items.DIAMOND_PICKAXE);
}));
```

The failure names the property, so you don't have to work out which call in the chain broke:

```playtest-output
 FAIL MiningSpec > mining stone keeps the pickaxe in hand
 player is not on the ground

 - Expected  on ground
 + Received  falling, 1.4 blocks above b1.7.3:stone at (8, 64, 8)

 ❯ MiningSpec.java:14
```

`holds` checks the item in the selected hotbar slot. Health is in half hearts, from 0 to 20.

## Check an inventory

`contains(item, count)` passes when the inventory holds at least `count` of the item, added up over every slot:

```java
test("coal stacks in one slot", game().run(ctx -> {
    // Arrange
    ctx.player().give(Items.COAL, 3);

    // Act
    ctx.player().give(Items.COAL, 2);

    // Assert
    expect(ctx.player().inventory()).contains(Items.COAL, 5);
}));
```

```playtest-output
 FAIL InventorySpec > coal stacks in one slot
 inventory has too few b1.7.3:coal

 - Expected  at least 5
 + Received  3 (slot 36: 3)

 ❯ InventorySpec.java:10
```

Items with variants compare with their metadata: `Items.DYE.meta(4)` is lapis lazuli, and `contains(Items.DYE)`
counts every dye.

## Check a region

`ctx.region(from, to)` is the box between two corners, both included. Give the corners as handles, often with
`offset(dx, dy, dz)`, or as positions. `isAll` checks every block in it:

```java
test("the explosion clears the room", game().run(ctx -> {
    // Arrange
    BlockAt tnt = ctx.block(8, 65, 8);
    ctx.spawn(Entities.PRIMED_TNT, tnt);

    // Act
    ctx.tick(80);

    // Assert
    expect(ctx.region(tnt.offset(-1, 0, -1), tnt.offset(1, 1, 1))).isAll(Blocks.AIR);
}));
```

The failure lists the blocks that differ, up to ten, and how many there are in total:

```playtest-output
 FAIL TntSpec > the explosion clears the room
 region (7, 65, 7) to (9, 66, 9) is not all b1.7.3:air

   3 of 18 blocks differ:
   (7, 65, 7)  b1.7.3:stone [1:0]
   (9, 65, 7)  b1.7.3:stone [1:0]
   (9, 66, 9)  b1.7.3:dirt [3:0]

 ❯ TntSpec.java:10
```

## Check a furnace and an entity

`container()` on a block handle is the container in that block: a furnace, a chest or a dispenser. `put(slot, item)`
fills a slot and returns the container, so puts chain; `get(slot)` reads a slot. Furnace slots have names:
`Furnace.INPUT`, `Furnace.FUEL` and `Furnace.OUTPUT`.

```java
test("a stick burns for 100 ticks", game().run(ctx -> {
    // Arrange
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Items.IRON_ORE);

    // Act
    ctx.tickTo(100);

    // Assert
    expect(furnace).toBe(Blocks.LIT_FURNACE);

    // Act
    ctx.tick();

    // Assert
    expect(furnace).toBe(Blocks.FURNACE);
}));
```

`ctx.tickTo(100)` runs the game to tick 100; see [waiting for the game](ticking-the-game.md). If there is no container
in that block, the test fails with `no container at (8, 65, 8): found b1.7.3:stone`.

`ctx.entity(type)` returns the only entity of that type, and fails if there are none or more than one.
`ctx.entities(type)` returns them all as a list. `isAt(block)` passes when the entity stands in that block:

```java
test("the pig stays in its pen", game().run(ctx -> {
    BlockAt pen = ctx.block(8, 65, 8);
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
    // Arrange
    Region pool = ctx.region(pos(6, 64, 6), pos(10, 64, 10));
    given(pool).isAll(Blocks.WATER);
    ctx.place(block("examplemod:pump")).at(8, 65, 8);

    // Act
    ctx.tick(400);

    // Assert
    expect(pool).isAll(Blocks.AIR);
}));
```

```playtest-output
 FAIL PumpSpec > the pump drains the pool
 Setup failed: region (6, 64, 6) to (10, 64, 10) is not all b1.7.3:water

   25 of 25 blocks differ:
   (6, 64, 6)  b1.7.3:sand [12:0]
   ...

 ❯ PumpSpec.java:4
```

A setup failure still fails the run. It tells you to fix the scenario, often the seed or the
[fixture](worlds-and-fixtures.md), before you look at your mod.

## Next

- [Machines: slots, tanks and energy](machines.md)
- [Custom matchers](../authoring/custom-matchers.md)
