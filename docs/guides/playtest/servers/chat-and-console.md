---
title: Chat and console
description: Send chat as a player, broadcast from the server, and read what each player and the server console saw.
status: draft
since: 2.0
order: 4
---

# Chat and console

Check the messages your mod sends: what reaches each player's chat, and what the server writes to its console.

## Send chat as a player

`player.sendChat(text)` sends a chat line from that player's client. A line that starts with `/` is a command:

```java
ctx.player(0).sendChat("hello");
ctx.player(0).sendChat("/me waves");
```

Besides the console commands an [operator](admin-commands.md#make-a-player-an-operator) may type, the Beta 1.7.3
server handles three player commands: `/me`, `/tell` and `/kill`.

To type into the chat screen key by key instead, use [client input](../learn/client-input.md#type-into-a-screen).

## Read a player's chat

`ctx.player(i).chat()` is what client `i` shows in its chat, and `lastLine()` is the newest line. `ctx.chat()` is
player 0's:

```java
test("the other player reads the greeting", game().server().players(2).run(ctx -> {
    ctx.player(0).sendChat("hello");
    ctx.tick(3);

    expect(ctx.player(1).chat().lastLine()).toContain("hello");
}));
```

Lines are the game's own text, with the sender's name and any formatting the server adds, so compare with
`toContain` or `toEndWith` rather than the whole line.

## Broadcast from the server

| Call | Console command | Each player sees |
| --- | --- | --- |
| `ctx.server().say(text)` | `say <message>` | The message, marked `[Server]` |
| `ctx.server().tell(player, text)` | `tell <player> <message>` | Only that player sees it, as a whisper |

```java
test("everyone hears the restart warning", game().server().players(2).run(ctx -> {
    ctx.server().say("restart in 5");
    ctx.tick(3);

    expect(ctx.player(0).chat().lastLine()).toContain("restart in 5");
    expect(ctx.player(1).chat().lastLine()).toContain("restart in 5");
}));
```

## Read the console

`ctx.server().console()` holds what the server printed since it started: command replies, logins, saves and your
mod's log lines.

| Call | Gives |
| --- | --- |
| `console().lastLine()` | The newest line |
| `console().lines()` | Every line, oldest first |
| `expect(console()).toHaveLogged(text)` | Passes when a line is `text` |
| `expect(console()).toHaveLogged(containing(text))` | Passes when a line contains `text` |

```java
test("the machine logs its first run", game().server().run(ctx -> {
    ctx.place(block("examplemod:quarry")).at(8, 65, 8);
    ctx.tick(20);

    expect(ctx.server().console()).toHaveLogged(containing("Quarry started"));
}));
```

The server's own lines are its own text; match a part you know, such as `Save complete.` after a save. See
[admin commands](admin-commands.md#make-a-player-an-operator) for the lines a refused and an accepted command leave.

## Next

- [Saves and restarts](saves-and-restarts.md)
