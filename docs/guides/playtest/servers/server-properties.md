---
title: Server properties
description: Set the server.properties keys that Beta 1.7.3 reads, for one test or for every server test.
status: draft
since: 2.0
order: 6
---

# Server properties

Run a server test with PvP off, monsters off or a smaller view distance: set the `server.properties` keys the Beta
1.7.3 server reads, for one test or for all of them.

## Set a property for one test

`property(key, value)` writes the key to `server.properties` before the server starts:

```java
test("peaceful removes the zombie", game().server().property("spawn-monsters", false).run(ctx -> {
    ctx.spawn(Entities.ZOMBIE, ctx.block(8, 65, 8));
    ctx.tick(2);

    expect(ctx.entities(Entities.ZOMBIE)).toBeEmpty();
}));
```

`maxPlayers(n)` is the same as `property("max-players", n)`.

## Set properties for every server test

A `[server]` table in `playtest.toml` applies to every test that runs on the server. A test's own `property` wins:

```toml title="playtest.toml"
[server]
pvp = false
spawn-monsters = false
view-distance = 5
```

`[server]` and `property` are planned for 2.0, like the rest of the server API.

## Keys you can set

These are the keys Beta 1.7.3 reads that a test may change. Defaults are the server's own:

| Key | Type | Default | Controls |
| --- | --- | --- | --- |
| `pvp` | boolean | `true` | Whether players can hurt each other |
| `spawn-monsters` | boolean | `true` | Whether monsters spawn; also sets the difficulty |
| `spawn-animals` | boolean | `true` | Whether animals spawn |
| `allow-nether` | boolean | `true` | Whether portals lead to the Nether |
| `allow-flight` | boolean | `false` | Whether a player in the air is left alone instead of kicked with `Flying is not enabled on this server` |
| `view-distance` | integer | `10` | How many chunks around each player the server sends |
| `max-players` | integer | `20` | How many players can be online at once |
| `white-list` | boolean | `false` | Whether only listed players get in; see [use the whitelist](admin-commands.md#use-the-whitelist) |

## Keys Playtest sets for you

| Key | Default | In a test |
| --- | --- | --- |
| `level-seed` | empty, a random seed | The test's seed; set it with `game().seed(n)` |
| `level-name` | `world` | The test's own world folder |
| `online-mode` | `true` | Always `false`; see [players and slots](players-and-slots.md#test-players-skip-the-account-check) |
| `server-ip` | empty, every address | Chosen by Playtest |
| `server-port` | `25565` | Chosen by Playtest |

Setting one of these with `property` or `[server]` fails before the test starts.

## No difficulty or game mode

Beta 1.7.3 reads no `difficulty`, `gamemode` or `motd` key. Difficulty follows `spawn-monsters`:

| `spawn-monsters` | Difficulty |
| --- | --- |
| `true` | 1, Easy |
| `false` | 0, Peaceful: monsters despawn and players regenerate |

With `spawn-animals` set to `false`, animals already in the world are removed too.

## Next

- [Server matrix](../../../reference/playtest/server-matrix.md)
