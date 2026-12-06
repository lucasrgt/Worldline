---
title: Servers and players
description: Run a test on the dedicated server with players connected, and find the server guides.
status: draft
since: 2.0
order: 10
---

# Servers and players

A server test runs your mod on the official Beta 1.7.3 dedicated server, with as many players as you connect. Use
one when your mod has server logic, keeps clients in sync or reacts to logins and commands.

## Write a server test

`game().server()` starts the dedicated server instead of the singleplayer client, and `players(n)` connects `n`
clients. Read the server's world with `ctx.server().at(pos)` and one client's copy with
`ctx.player(i).client().at(pos)`:

```java
test("both players see the door open", game().server().players(2).run(ctx -> {
    BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);

    ctx.player(0).useBlock(door);
    ctx.tick(2);

    expect(ctx.server().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
    expect(ctx.player(1).client().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
}));
```

## Go further

| To | Read |
| --- | --- |
| Pick singleplayer or the server, and see what each side holds | [Test on a server](../servers/overview.md) |
| Join players, fill the server, reconnect | [Players and slots](../servers/players-and-slots.md) |
| Kick, ban, op and whitelist | [Admin commands](../servers/admin-commands.md) |
| Send and read chat, read the console | [Chat and console](../servers/chat-and-console.md) |
| Save, reopen, stop and start | [Saves and restarts](../servers/saves-and-restarts.md) |
| Change `server.properties` | [Server properties](../servers/server-properties.md) |

## Next

- [Client input](client-input.md)
