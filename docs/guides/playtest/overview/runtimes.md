---
title: Runtimes
description: Pick where a test runs, with no game, in the singleplayer client or on the dedicated server, and know what a test can read and change on each loader today.
status: draft
since: 2.0
order: 2
---

# Runtimes

A runtime is the game a test runs in. You pick it in the test with `game()`, and you pick how your mod is loaded
into it with `loader` in `playtest.toml`.

## Pick where a test runs

| Test | Runs in | Use it for |
| --- | --- | --- |
| `test(name, () -> { ... })` | No game | Game data and your own logic; it takes milliseconds |
| `game().run(ctx -> { ... })` | The singleplayer client, with its own world | Blocks, items, the player, screens |
| `game().client().run(...)` | The same as `game()`, said explicitly | Making the choice visible in a spec that also uses a server |
| `game().server().run(...)` | The official dedicated server, with no client | Logic that runs while nobody is online |
| `game().server().players(n).run(...)` | The dedicated server and `n` connected clients | Sync between the server and each client |

```java
test("glass is block 20", () -> {
    expect(Blocks.GLASS.legacyId()).toEqual(20);
});

test("glass can be placed", game().run(ctx -> {
    BlockAt glass = ctx.place(Blocks.GLASS).at(8, 65, 8);

    expect(glass).toBe(Blocks.GLASS);
}));
```

A test with no `game()` never starts the game, so a spec that only reads data runs in milliseconds. A test that calls
`ctx` needs `game()`: `ctx` only exists inside a running game.

Every attempt gets a fresh game and closes it at the end, so nothing one test does reaches the next. One game runs
at a time on a machine; see [mods in Java specs](../testing-your-mod/java-specs.md#keep-mod-tests-stable).

## Pick the loader

`loader` decides which mod loader runs inside the game. Playtest picks it from your mod, and `playtest.toml`
overrides it:

```toml title="playtest.toml"
loader = "modloader"
```

| `loader` | The game starts with |
| --- | --- |
| `vanilla` | Beta 1.7.3 with no loader; jar-mods are patched in |
| `modloader` | ModLoader, and ModLoaderMP on a server |
| `forge` | Forge 1.0.6 |
| `stationapi` | StationAPI |
| `lazuli` | Lazuli, which loads every kind of mod in one game |

[Install](../getting-started/install.md#loader) shows how Playtest picks the loader from your mod.

## Know what a test can do today

Not every runtime is finished on every loader. This is what runs today:

| Loader | Singleplayer `game()` | Dedicated server `game().server()` | Your mod loaded | Writes | Screens |
| --- | --- | --- | --- | --- | --- |
| `vanilla` | yes | planned | yes | blocks, items, input, screens | vanilla screens and [mod screens](../../foreign-ui.md) |
| `modloader` | yes, read-only | planned | the first-party probe only | not yet | not yet |
| `forge` | yes, read-only | planned | the first-party probe only | not yet | not yet |
| `stationapi` | yes, read-only | planned | the first-party probe only | not yet | not yet |
| `lazuli` | planned | planned | planned | planned | planned |

On `modloader`, `forge` and `stationapi`, a test runs with the first-party probe mod in place of yours, and can read
the tick count, the player, its health and its position. Loading your archive and writing to the world come with
the first-party loader extensions; they are planned, not available. A write on a read-only loader fails at that call:

```playtest-output
 FAIL BootSpec > places a ruby block
 place is not available on loader stationapi yet: specs are read-only there

 ❯ BootSpec.java:6
```

The dedicated server API is planned for Playtest 2.0; the [server matrix](../../../reference/playtest/server-matrix.md)
lists each call and its status.

## Choose a runtime

- **Data and logic only:** a test with no `game()`.
- **Your mod's blocks, items and screens:** `game()`. Today that needs `loader = "vanilla"` to write to the world.
- **Your mod on its own loader:** set `loader`, and check that the game starts and ticks with it; see
  [mods in Java specs](../testing-your-mod/java-specs.md#check-that-your-loader-boots-and-ticks).
- **A server and its clients:** `game().server().players(n)`; see [test on a server](../servers/overview.md).

## Next

- [Driving a UI](../scripts-and-inputs/driving-a-ui.md)
- [Mods in Java specs](../testing-your-mod/java-specs.md)
