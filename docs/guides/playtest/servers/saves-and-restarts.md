---
title: Saves and restarts
description: Save the server world, turn saving off and on, stop and start the server, and check that a world survives a restart.
status: draft
since: 2.0
order: 5
---

# Saves and restarts

Check that your mod writes its data to the save and reads it back: save the world, restart the server, and look
again.

## Reopen the world in one call

`ctx.save().reopen()` saves the world, stops the game and starts it again from that save. On a server, the players
who were online log in again at their saved positions:

```java
test("the tank keeps its water after a restart", game().server().players(1).run(ctx -> {
    BlockAt tank = ctx.place(block("examplemod:tank")).at(8, 65, 8);
    ctx.player(0).useBlock(tank, Items.WATER_BUCKET);

    ctx.save().reopen();

    expect(tank.tileEntity().nbt("fluid")).toBe(1000);
}));
```

After `reopen`, the same `ctx` works on the new game, block handles included, and `ctx.ticks()` keeps counting.

This works today in singleplayer with `game()`: the client leaves the world, which saves it, and loads it again, as
"Save and quit to title" does. With `worldline test run --official` the world is on disk and the mod loader reads
it back, so the test also covers what your mod saves. Entity handles from before `reopen` belong to the world that
was left; read `ctx.runtime().world().entities()` again.

## Save without stopping

| Call | Console command | Does |
| --- | --- | --- |
| `ctx.save()` | `save-all` | Writes every player and both worlds, the Overworld and the Nether |
| `ctx.save().off()` | `save-off` | Turns terrain saving off |
| `ctx.save().on()` | `save-on` | Turns terrain saving back on |

`save-all` runs at the end of the next tick and logs `Save complete.` when it is done; see
[read the console](chat-and-console.md#read-the-console).

`save-off` and `save-on` are what backup scripts wrap around a copy. To keep a copy of the save with the report:

```java
ctx.save().off();
ctx.attach("world.zip", ctx.save().zip());
ctx.save().on();
```

## Know what the game saves on its own

Between saves, the Beta 1.7.3 server keeps writing a little at a time:

| Written | When |
| --- | --- |
| `level.dat` and up to 24 changed chunks | Every 40 ticks |
| Chunks the server unloads | As they unload |
| A player's file | When they leave, at `save-all` and at `stop` |

So a player's inventory is not on disk until one of those three. A test that reads the save directly, rather than
through `reopen`, needs `ctx.save()` first.

## Stop and start the server

`ctx.server().stop()` runs `stop`: the server saves the players and both worlds, disconnects everyone and exits.
`ctx.server().start()` starts it again from the save. Players do not come back by themselves; join them again:

```java
test("the chest keeps its diamond after a stop", game().server().run(ctx -> {
    BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 8);
    chest.container().put(0, Items.DIAMOND);

    ctx.server().stop();
    ctx.server().start();
    Player alice = ctx.join("alice");

    expect(chest.container()).toContainItem(Items.DIAMOND);
    expect(alice).isOnline();
}));
```

Use `stop` and `start` when the test needs the server down for a while, for example to check what a player sees on
the way back in. Otherwise `reopen` is shorter.

## Next

- [Server properties](server-properties.md)
