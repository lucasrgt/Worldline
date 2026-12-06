---
title: Players and slots
description: Log players in, fill the server to its limit, test refused logins and reconnect a player.
status: draft
since: 2.0
order: 2
---

# Players and slots

Put players on the server, before the test or while it runs, and check who gets in, who is refused and what a
player finds when they come back.

## Log players in before the test

`game().server().players(n)` logs in `n` clients before the test starts. They are named `player0`, `player1` and so
on, and `ctx.player(i)` is player `i`:

```java
test("the second player gets the reward too", game().server().players(2).run(ctx -> {
    BlockAt chest = ctx.place(block("examplemod:reward_chest")).at(8, 65, 8);

    ctx.player(0).useBlock(chest);
    ctx.player(1).useBlock(chest);

    expect(ctx.player(1).inventory()).toContainItem(Items.DIAMOND);
}));
```

`ctx.player()`, `ctx.player().inventory()` and `ctx.input()` without a number are player 0.

## Join during the test

`ctx.join()` connects one more client and returns its `Player`. It ticks until the server accepts or refuses the
login, so the next line sees the result:

| Call | Does |
| --- | --- |
| `ctx.join()` | Connects the next numbered player |
| `ctx.join(n)` | Connects `n` players in the same tick and returns them as a list |
| `ctx.join("alice")` | Connects a player with that name |

## Fill the server

The server takes 20 players unless you set `maxPlayers(n)`, which writes `max-players` to `server.properties`. Once
the server is full, the next login is refused with `The server is full!`:

```java
test("player 65 waits for a free slot", game().server().maxPlayers(64).run(ctx -> {
    ctx.join(63);

    Player p64 = ctx.join();
    Player p65 = ctx.join();

    expect(p64).isOnline();
    expect(p65).wasRefused().withMessage("The server is full!");
}));
```

The server checks for a free slot before it checks for a player with the same name. A second login under an online
name is refused while the server is full.

## Test players skip the account check

Test players have no Mojang account, so Playtest runs the server with `online-mode` off and no login contacts an
account server. A test that sets `online-mode` to `true` fails before it starts.

## Leave and reconnect

`p.leave()` disconnects a player the way closing the game does. The server writes the player's file as they leave,
so joining again under the same name brings them back where they were, with their inventory:

```java
test("the backpack survives a reconnect", game().server().run(ctx -> {
    Player alice = ctx.join("alice");
    alice.give(item("examplemod:backpack"));

    alice.leave();
    Player back = ctx.join("alice");

    expect(back.inventory()).toContainItem(item("examplemod:backpack"));
}));
```

Logging in under the name of a player who is still online, with a free slot, disconnects the first one with
`You logged in from another location`.

## Act as one player

Each player has its own actions and its own input. `ctx.player(i).input()` drives that client's keyboard and mouse,
as in [client input](../learn/client-input.md):

```java
ctx.player(0).moveTo(8, 65, 8);

ctx.player(1).input().holdKey(Key.W, 20);

expect(ctx.player(0)).isAt(ctx.block(8, 65, 8));
```

## Check a player

| Matcher | Passes when the player |
| --- | --- |
| `isOnline()` | Is logged in now |
| `wasRefused()` | Never got in: the server turned the login down |
| `wasKicked()` | Was logged in and the server disconnected them |
| `isOp()` | Is an operator; see [admin commands](admin-commands.md#make-a-player-an-operator) |
| `isBanned()` | Is on the server's ban list |

`wasRefused()` and `wasKicked()` take `.withMessage(text)` for the whole message, or
`.withMessage(containing(text))` for part of it. Messages are the server's own text.

## Next

- [Admin commands](admin-commands.md)
- [Server properties](server-properties.md#keys-you-can-set)
