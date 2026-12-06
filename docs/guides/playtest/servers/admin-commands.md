---
title: Admin commands
description: Kick, ban, op and whitelist players from a test, and run any other Beta 1.7.3 console command.
status: draft
since: 2.0
order: 3
---

# Admin commands

Run the Beta 1.7.3 server's admin commands from a test and check what they did to each player. Each typed call
sends the same console command an admin would type.

## Find a command

| Playtest | Console command | Does |
| --- | --- | --- |
| `ctx.server().kick(player)` | `kick <player>` | Disconnects the player |
| `ctx.server().ban(player)` | `ban <player>` | Adds the name to the ban list and disconnects them |
| `ctx.server().pardon(name)` | `pardon <player>` | Removes the name from the ban list |
| `ctx.server().banIp(player)` | `ban-ip <ip>` | Bans the player's address |
| `ctx.server().pardonIp(ip)` | `pardon-ip <ip>` | Removes the address from the ban list |
| `ctx.server().op(player)` | `op <player>` | Makes the player an operator |
| `ctx.server().deop(player)` | `deop <player>` | Removes operator status |
| `ctx.server().whitelist()` | `whitelist ...` | See [use the whitelist](#use-the-whitelist) |
| `ctx.server().runCommand("...")` | Any other command | See [run any other command](#run-any-other-command) |

The server runs console commands at the end of its next tick, as it does for an admin at the keyboard. Tick before
you check the result.

## Kick a player

```java
test("a kicked player can come straight back", game().server().run(ctx -> {
    Player bob = ctx.join("bob");

    ctx.server().kick(bob);
    ctx.tick(5);

    expect(bob).wasKicked().withMessage("Kicked by admin");
    expect(ctx.join("bob")).isOnline();
}));
```

The Beta 1.7.3 `kick` command takes no reason, so the message is always `Kicked by admin`.

## Ban and pardon

A banned name is disconnected and refused at every later login until it is pardoned:

```java
test("a pardoned player can log in again", game().server().run(ctx -> {
    Player carol = ctx.join("carol");

    ctx.server().ban(carol);
    ctx.tick(5);

    expect(carol).wasKicked();
    expect(carol).isBanned();
    expect(ctx.join("carol")).wasRefused().withMessage("You are banned from this server!");

    ctx.server().pardon("carol");
    ctx.tick();

    expect(ctx.join("carol")).isOnline();
}));
```

`banIp(player)` bans the address the player connected from; `player.ip()` returns it. A login from a banned address
is refused with `Your IP address is banned from this server!`, and `pardonIp(ip)` lifts the ban.

## Make a player an operator

An operator can type console commands in chat. A player who is not an operator is refused, and the server logs the
attempt:

```java
test("only an op can set the time", game().server().run(ctx -> {
    Player alice = ctx.join("alice");

    alice.sendChat("/time set 13000");
    ctx.tick(2);
    expect(ctx.server().console()).toHaveLogged(containing("tried command"));

    ctx.server().op(alice);
    ctx.tick();
    expect(alice).isOp();

    alice.sendChat("/time set 13000");
    ctx.tick(2);
    expect(ctx.server().console()).toHaveLogged(containing("issued server command"));
}));
```

`deop(player)` takes the commands away again. Reading the console is covered in
[chat and console](chat-and-console.md#read-the-console).

## Use the whitelist

| Call | Console command |
| --- | --- |
| `whitelist().on()` | `whitelist on` |
| `whitelist().off()` | `whitelist off` |
| `whitelist().add(name)` | `whitelist add <name>` |
| `whitelist().remove(name)` | `whitelist remove <name>` |
| `whitelist().list()` | `whitelist list`; returns the names |
| `whitelist().reload()` | `whitelist reload`; reads `white-list.txt` again |

On Beta 1.7.3, `whitelist on` writes `white-list=true` to `server.properties`, but the server reads that setting
only when it starts. Players not on the list still get in until the server restarts. To test refusals, start the
server with the whitelist on:

```java
test("an unlisted player is turned away", game().server().property("white-list", true).run(ctx -> {
    ctx.server().whitelist().add("alice");
    ctx.tick();

    expect(ctx.join("alice")).isOnline();
    expect(ctx.join("mallory")).wasRefused().withMessage("You are not white-listed on this server!");
}));
```

See [server properties](server-properties.md) for `property`.

## Run any other command

`ctx.server().runCommand(command)` sends any console command, written without the leading `/`:

```java
ctx.server().runCommand("time set 13000");
ctx.server().runCommand("give player0 4 8");
ctx.server().runCommand("tp player1 player0");
```

| Command | Does |
| --- | --- |
| `say <message>` | Sends a message to every player; see [chat and console](chat-and-console.md) |
| `tell <player> <message>` | Sends a private message |
| `give <player> <id> [num]` | Gives an item by its number id |
| `tp <player1> <player2>` | Moves one player to another; there is no coordinate form |
| `time set <amount>`, `time add <amount>` | Sets or adds to the world time |
| `save-all`, `save-off`, `save-on` | See [saves and restarts](saves-and-restarts.md) |
| `list` | Lists the connected players |
| `stop` | Stops the server; see [saves and restarts](saves-and-restarts.md#stop-and-start-the-server) |

Beta 1.7.3 has no `gamemode` or `difficulty` command and no creative mode. Difficulty follows the
`spawn-monsters` property; see [server properties](server-properties.md#no-difficulty-or-game-mode).

## Next

- [Chat and console](chat-and-console.md)
- [Server matrix](../../../reference/playtest/server-matrix.md)
