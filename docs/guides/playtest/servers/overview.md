---
title: Test on a server
description: Run a test on the official Beta 1.7.3 dedicated server and check what the server and each client see.
status: draft
since: 2.0
order: 1
---

# Test on a server

Run a test on the official Beta 1.7.3 dedicated server, with or without players, and check that the server and
every client agree on what happened.

## Pick singleplayer or the dedicated server

| Builder | Starts | `ctx.player()` |
| --- | --- | --- |
| `game()` | The singleplayer client, with its own world | The local player |
| `game().client()` | The same as `game()`; use it to make the choice visible | The local player |
| `game().server()` | The official dedicated server, with no client | None; fails with `game().server() has no players` |
| `game().server().players(n)` | The dedicated server and `n` connected clients | Player 0 |

The server is the official `minecraft_server.jar`, with your mod loaded by its loader. Playtest downloads it with the
client; see [install](../getting-started/install.md#game-files).

Server-only logic, such as a machine that runs while nobody is near, needs no client:

```java
test("the quarry runs with no player online", game().server().run(ctx -> {
    BlockAt quarry = ctx.place(block("examplemod:quarry")).at(8, 65, 8);

    ctx.tick(200);

    expect(quarry.below()).toBe(Blocks.AIR);
}));
```

## Read the server or one client

The server's world decides what is true. Each client holds its own copy, built from the packets the server sent it,
and that copy is where sync bugs show.

| Read | Gives |
| --- | --- |
| `ctx.at(pos)`, `ctx.place(...)`, block handles | The server's world |
| `ctx.server().at(pos)` | The server's world, said explicitly |
| `ctx.player(i).client().at(pos)` | The world as client `i` sees it |

One `ctx.tick()` runs one tick of the server and of every client, in a fixed order: the server first, then the
clients by number. The result is the same on every run; see [determinism](../workflow/determinism.md).

## A complete server test

Two players connect; player 0 opens a door, and both the server and player 1's client must show it open:

```java title="src/playtest/java/example/DoorSpec.java"
package example;

import org.lazuria.playtest.*;
import org.lazuria.playtest.vanilla.Blocks;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class DoorSpec extends PlaytestSpec {
    @Override protected void define() {
        test("both players see the door open", game().server().players(2).run(ctx -> {
            BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);

            ctx.player(0).useBlock(door);
            ctx.tick(2);

            expect(ctx.server().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
            expect(ctx.player(1).client().at(door.pos())).toBe(Blocks.WOODEN_DOOR.meta(4));
        }));
    }
}
```

When a client disagrees with the server, the failure names the side that holds each value:

```playtest-output
 FAIL DoorSpec > both players see the door open
 values are not equal

 - Expected  b1.7.3:wooden_door [64:4]
 + Received  b1.7.3:wooden_door [64:0] on client 1

 ❯ DoorSpec.java:15

 Seed  173    Tick  2
```

## Plugin servers

Plugin servers, which load Bukkit and Poseidon plugins on top of Beta 1.7.3, are planned through
`lazuli-plugin-loader`, on [Iron, Lapis and Gold](https://lazuria.org/docs/lazuli/getting-started/choose-a-server):
Lazuli's vanilla server and its two modded hosts.

> [!NOTE]
> Iron and the official server JAR don't load mods, by design: most Beta 1.7.3 mods are client-only, written for
> singleplayer, so modded play, on LAN or a dedicated server, runs on Lapis or Gold, which host the client world; see
> [why](https://lazuria.org/docs/lazuli/getting-started/choose-a-server#why-the-modded-servers-run-the-client-world).
> Iron still loads Bukkit and Poseidon plugins, which are server plugins, not mods.

## Next

- [Players and slots](players-and-slots.md): join, fill the server, leave and reconnect
- [Admin commands](admin-commands.md): kick, ban, op and the whitelist
- [Chat and console](chat-and-console.md): send and read chat, read the server console
- [Saves and restarts](saves-and-restarts.md): save the world, stop and start the server
- [Server properties](server-properties.md): `server.properties` from a test or `playtest.toml`
- [Server matrix](../../../reference/playtest/server-matrix.md): every command and property with its Playtest API
