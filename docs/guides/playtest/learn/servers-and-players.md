---
title: Servers and players
description: Run a test in singleplayer, on the official dedicated server, or on a server with several connected clients, and save and reopen the world in the middle of a test.
status: draft
since: 2.0
order: 10
---

# Servers and players

Choose which game a test runs: the singleplayer client, the official dedicated server, or a server with several
players connected. Then check that your mod keeps the server and its clients in agreement, and that its state survives
a save.

## Pick the game

| Builder | Starts | `ctx.player()` |
| --- | --- | --- |
| `game()` | The singleplayer client, with its own world | The local player |
| `game().client()` | The same as `game()`; use it to make the choice visible | The local player |
| `game().server()` | The official dedicated server, with no client | None; fails with `game().server() has no players` |
| `game().server().players(n)` | The dedicated server and `n` connected clients | Player 0 |

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. With a server, `ctx.at`,
`ctx.place`, block handles and the [world actions](world-actions.md) work on the server's world, which decides what is true.

## Test on the dedicated server

Server-only logic, such as a machine that runs while nobody is near, needs no client:

```java
test("the quarry runs with no player online", game().server().run(ctx -> {
    // Arrange
    BlockAt quarry = ctx.place(block("examplemod:quarry")).at(8, 65, 8);

    // Act
    ctx.tick(200);

    // Assert
    expect(quarry.below()).toBe(Blocks.AIR);
}));
```

The server is the official `minecraft_server.jar`, with your mod loaded by its loader. Playtest downloads it with the
client; see [install](../getting-started/install.md#game-files).

## Connect several players

`players(n)` logs in `n` clients before the test starts. `ctx.player(i)` is player `i`, and its `client()` shows
the world as that client sees it:

```java
test("both players see the door open", game().server().players(2).run(ctx -> {
    // Arrange
    BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);

    // Act
    ctx.player(0).useBlock(door);
    ctx.tick(2);

    // Assert
    expect(ctx.server().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
    expect(ctx.player(1).client().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
}));
```

A handle such as `door` reads the server's world. To say which world you read, use the lower-level
`at(pos)` on that side: `ctx.server().at(door.pos())` or `ctx.player(1).client().at(door.pos())`.

One `ctx.tick()` runs one tick of the server and of every client, in a fixed order: the server first, then the
clients by number. Each client handles the packets it received at the same point of its tick, so the result is the
same on every run; see [determinism](../workflow/determinism.md).

When a client disagrees with the server, the failure says which side holds which value:

```playtest-output
 FAIL DoorSpec > both players see the door open
 values are not equal

 - Expected  b1.7.3:wooden_door [64:4]
 + Received  b1.7.3:wooden_door [64:0] on client 1

 ❯ DoorSpec.java:12

 Seed  173    Tick  2
```

## Act as one player

Each player has its own actions and its own input. `ctx.player(i).input()` drives that client's keyboard and mouse, as
in [client input](client-input.md):

```java
ctx.player(1).input().holdKey(Key.W, 20);
expect(ctx.player(1)).isOnGround();
```

`ctx.player()`, `ctx.player().inventory()` and `ctx.input()` without a number are player 0.

## Save and reopen the world

`ctx.save().reopen()` saves the world the way the game does when you quit, stops the game, and starts it again from
that save. Use it to check that your mod writes and reads its data:

```java
test("the tank keeps its water after a restart", game().run(ctx -> {
    // Arrange
    BlockAt tank = ctx.place(block("examplemod:tank")).at(8, 65, 8);
    ctx.useBlock(tank, Items.WATER_BUCKET);

    // Act
    ctx.save().reopen();

    // Assert
    expect(tank.tileEntity().nbt("fluid")).toBe(1000);
}));
```

After `reopen`, the same `ctx` works on the new game: players log in again at their saved positions, and
`ctx.ticks()` keeps counting. `ctx.save()` alone writes the save without restarting, and
`ctx.attach("world.zip", ctx.save().zip())` keeps a copy with the report.

## Next

- [Test context](../authoring/test-context.md)
- [Determinism](../workflow/determinism.md)
