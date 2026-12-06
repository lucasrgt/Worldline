---
title: Server matrix
description: Every Beta 1.7.3 dedicated server command and server.properties key, with its Playtest API and status.
status: draft
since: 2.0
order: 5
---

# Server matrix

Look up any Beta 1.7.3 dedicated server command or `server.properties` key: the Playtest call that reaches it, its
status and the guide section that shows it. The lists hold only what the official server has.

Every row is planned for Playtest 2.0; no server API runs in a spec today.

## Console commands

| Command | Playtest API | Status | Guide |
| --- | --- | --- | --- |
| `kick <player>` | `ctx.server().kick(player)` | planned | [Kick a player](../../guides/playtest/servers/admin-commands.md#kick-a-player) |
| `ban <player>` | `ctx.server().ban(player)` | planned | [Ban and pardon](../../guides/playtest/servers/admin-commands.md#ban-and-pardon) |
| `pardon <player>` | `ctx.server().pardon(name)` | planned | [Ban and pardon](../../guides/playtest/servers/admin-commands.md#ban-and-pardon) |
| `ban-ip <ip>` | `ctx.server().banIp(player)` | planned | [Ban and pardon](../../guides/playtest/servers/admin-commands.md#ban-and-pardon) |
| `pardon-ip <ip>` | `ctx.server().pardonIp(ip)` | planned | [Ban and pardon](../../guides/playtest/servers/admin-commands.md#ban-and-pardon) |
| `op <player>` | `ctx.server().op(player)` | planned | [Make a player an operator](../../guides/playtest/servers/admin-commands.md#make-a-player-an-operator) |
| `deop <player>` | `ctx.server().deop(player)` | planned | [Make a player an operator](../../guides/playtest/servers/admin-commands.md#make-a-player-an-operator) |
| `whitelist on` | `ctx.server().whitelist().on()` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `whitelist off` | `ctx.server().whitelist().off()` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `whitelist add <name>` | `ctx.server().whitelist().add(name)` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `whitelist remove <name>` | `ctx.server().whitelist().remove(name)` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `whitelist list` | `ctx.server().whitelist().list()` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `whitelist reload` | `ctx.server().whitelist().reload()` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `say <message>` | `ctx.server().say(text)` | planned | [Broadcast from the server](../../guides/playtest/servers/chat-and-console.md#broadcast-from-the-server) |
| `tell <player> <message>` | `ctx.server().tell(player, text)` | planned | [Broadcast from the server](../../guides/playtest/servers/chat-and-console.md#broadcast-from-the-server) |
| `give <player> <id> [num]` | `ctx.server().runCommand("give ...")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `tp <player1> <player2>` | `ctx.server().runCommand("tp ...")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `time set <amount>` | `ctx.server().runCommand("time set ...")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `time add <amount>` | `ctx.server().runCommand("time add ...")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `save-all` | `ctx.save()` | planned | [Save without stopping](../../guides/playtest/servers/saves-and-restarts.md#save-without-stopping) |
| `save-off` | `ctx.save().off()` | planned | [Save without stopping](../../guides/playtest/servers/saves-and-restarts.md#save-without-stopping) |
| `save-on` | `ctx.save().on()` | planned | [Save without stopping](../../guides/playtest/servers/saves-and-restarts.md#save-without-stopping) |
| `list` | `ctx.server().runCommand("list")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `help`, `?` | `ctx.server().runCommand("help")` | planned | [Run any other command](../../guides/playtest/servers/admin-commands.md#run-any-other-command) |
| `stop` | `ctx.server().stop()` | planned | [Stop and start the server](../../guides/playtest/servers/saves-and-restarts.md#stop-and-start-the-server) |

There is no `gamemode`, `difficulty` or `motd` on Beta 1.7.3.

## Player commands

A player sends these from chat with `player.sendChat("/...")`.

| Command | Playtest API | Status | Guide |
| --- | --- | --- | --- |
| Any console command, as an operator | `player.sendChat("/...")` | planned | [Make a player an operator](../../guides/playtest/servers/admin-commands.md#make-a-player-an-operator) |
| `/me <action>` | `player.sendChat("/me ...")` | planned | [Send chat as a player](../../guides/playtest/servers/chat-and-console.md#send-chat-as-a-player) |
| `/tell <player> <message>` | `player.sendChat("/tell ...")` | planned | [Send chat as a player](../../guides/playtest/servers/chat-and-console.md#send-chat-as-a-player) |
| `/kill` | `player.sendChat("/kill")` | planned | [Send chat as a player](../../guides/playtest/servers/chat-and-console.md#send-chat-as-a-player) |

## server.properties keys

| Key | Default | Playtest API | Status | Guide |
| --- | --- | --- | --- | --- |
| `pvp` | `true` | `property("pvp", b)`, `[server]` | planned | [Keys you can set](../../guides/playtest/servers/server-properties.md#keys-you-can-set) |
| `spawn-monsters` | `true` | `property("spawn-monsters", b)`, `[server]` | planned | [No difficulty or game mode](../../guides/playtest/servers/server-properties.md#no-difficulty-or-game-mode) |
| `spawn-animals` | `true` | `property("spawn-animals", b)`, `[server]` | planned | [Keys you can set](../../guides/playtest/servers/server-properties.md#keys-you-can-set) |
| `allow-nether` | `true` | `property("allow-nether", b)`, `[server]` | planned | [Keys you can set](../../guides/playtest/servers/server-properties.md#keys-you-can-set) |
| `allow-flight` | `false` | `property("allow-flight", b)`, `[server]` | planned | [Keys you can set](../../guides/playtest/servers/server-properties.md#keys-you-can-set) |
| `view-distance` | `10` | `property("view-distance", n)`, `[server]` | planned | [Keys you can set](../../guides/playtest/servers/server-properties.md#keys-you-can-set) |
| `max-players` | `20` | `maxPlayers(n)`, `property("max-players", n)`, `[server]` | planned | [Fill the server](../../guides/playtest/servers/players-and-slots.md#fill-the-server) |
| `white-list` | `false` | `property("white-list", b)`, `[server]` | planned | [Use the whitelist](../../guides/playtest/servers/admin-commands.md#use-the-whitelist) |
| `level-seed` | empty | `game().seed(n)` | planned | [Keys Playtest sets for you](../../guides/playtest/servers/server-properties.md#keys-playtest-sets-for-you) |
| `level-name` | `world` | Set by Playtest | planned | [Keys Playtest sets for you](../../guides/playtest/servers/server-properties.md#keys-playtest-sets-for-you) |
| `online-mode` | `true` | Always `false` | planned | [Test players skip the account check](../../guides/playtest/servers/players-and-slots.md#test-players-skip-the-account-check) |
| `server-ip` | empty | Set by Playtest | planned | [Keys Playtest sets for you](../../guides/playtest/servers/server-properties.md#keys-playtest-sets-for-you) |
| `server-port` | `25565` | Set by Playtest | planned | [Keys Playtest sets for you](../../guides/playtest/servers/server-properties.md#keys-playtest-sets-for-you) |

## Unverified

These details are not yet checked against the official server, so the guides do not state them:

| Detail | Unverified |
| --- | --- |
| `/me`, `/tell`, `/kill` | Whether a player who is not an operator may use them |
| `view-distance` | The range of values the server accepts |
| `level-seed` | How a text seed becomes a number |
| `save-off` | Which writes it stops besides terrain |
