---
title: Inputs
description: Schedule block edits, items, mobs and player actions on exact ticks in a scenario file, with several players, and find the matching call in a Java spec.
status: draft
since: 2.0
order: 1
---

# Inputs

An input is one thing that happens to the game on one tick: a block placed, an item dropped, a player digging. A
[scenario](../getting-started/first-scenario.md) lists its inputs as `@` lines; a Java spec makes the same calls on
`ctx` between ticks.

## The @ line

```text
@ 20 set 4 ~0 4 b1.7.3:glass 0
│ │  │   │      └──────────── op arguments
│ │  │   └─────────────────── x y z; y may be ~K, the surface height plus K
│ │  └─────────────────────── op
│ └────────────────────────── tick
└──────────────────────────── input
```

- Ticks are whole numbers from 1 to the scenario's `ticks`.
- Lines may come in any order. Playtest sorts them by tick and keeps the file order within a tick.
- Positions are world coordinates, as in `ctx.block(x, y, z)`. With a `fixture`, they count from the fixture's
  lowest corner, as `ctx.rel` does.
- Blocks and items are names: vanilla as `b1.7.3:glass`, yours as `examplemod:pump`. Numeric ids work too.

## World inputs

| Op | Arguments | Effect |
| --- | --- | --- |
| `set` | `x y z block meta` | Places a block and updates its neighbours |
| `fluid` | `x y z water\|lava` | Pours a source block, as a bucket does |
| `use` | `x y z side item count damage` | Uses a held stack on a block face; `none` for an empty hand |
| `ignite` | `x y z side` | Uses flint and steel on a block face |
| `break` | `x y z` | Breaks a block with an empty hand |
| `spawn` | `x y z Mob yaw` | Spawns a mob at the block's center, such as `Creeper` or `Pig` |
| `item` | `x y z item count damage` | Drops an item stack |

`side` is the block face: 0 bottom, 1 top, 2 north, 3 south, 4 west, 5 east.

## Player inputs

A scenario starts with one player, `player0`, standing at the world spawn. Player inputs name the player by its
number `P`:

| Op | Arguments | Effect |
| --- | --- | --- |
| `move`, `look`, `movelook` | `P x y z`, `P yaw pitch`, both | Moves the player or turns the head |
| `slot` | `P n` | Selects hotbar slot `n`, 0 to 8 |
| `dig-start`, `dig-finish` | `P dx dy dz face` | Starts or finishes digging, relative to the player's feet |
| `place` | `P dx dy dz face` | Uses the held stack on a block, relative to the player's feet |
| `use-air` | `P` | Uses the held stack in the air |
| `attack`, `interact` | `P Mob` | Hits or uses the nearest mob of that kind |
| `click`, `close` | `P slot button shift`, `P` | Clicks a slot of the open window, or closes it |
| `chat` | `P text...` | Sends chat, including commands such as `/give` |
| `sign` | `P dx dy dz l1 l2 l3 l4` | Writes a sign's four lines; `-` for an empty line |
| `respawn`, `swing`, `sneak` | `P ...` | Respawns, swings the arm, sneaks or stands |
| `logout`, `login` | `P`, `P name` | Leaves the game, or joins again |

## Several players

`players N` in the header starts `N` players, `player0` to `player(N-1)`. They act in the same tick in file order:

```text title="src/playtest/scenarios/two-players.scenario"
playtest-scenario 1
name two-players
seed 173
ticks 60
players 2
@ 5 chat 0 /give player0 4 8
@ 10 place 0 1 -1 0 1
@ 12 dig-start 1 -1 -1 0 1
@ 30 logout 1
observe slot player0 36 b1.7.3:cobblestone 7
```

Both players connect to the same server, as two clients would. To drive two clients from Java, see
[players and slots](../servers/players-and-slots.md#log-players-in-before-the-test).

## The same inputs in a Java spec

A Java spec has no `@` lines. It makes the call, then ticks:

| Scenario | Java |
| --- | --- |
| `@ 1 set 8 64 8 examplemod:pump 0` | `ctx.place(block("examplemod:pump")).at(8, 64, 8)` |
| `@ 1 break 8 64 8` | `ctx.block(8, 64, 8).breakByHand()` |
| `@ 1 item 8 65 8 b1.7.3:coal 3 0` | `ctx.spawnItem(Items.COAL).count(3).at(ctx.block(8, 65, 8))` |
| `@ 1 use 8 64 8 1 none 0 0` | `ctx.useBlock(ctx.block(8, 64, 8))` |
| `@ 1 move 0 8 65 8` | `ctx.player().moveTo(8, 65, 8)` |
| the tick number | `ctx.tick(n)` or `ctx.tickTo(t)` between calls |

Keys, the mouse and screens are Java only; see [client input](../learn/client-input.md) and
[driving a UI](driving-a-ui.md).

Wrap a group of calls in a named step, so a failure lists it and `playtestMinimize` can leave it out:

```java
ctx.step("build the line", () -> ctx.place(block("examplemod:pump")).at(8, 64, 8));
ctx.step("let it fill", () -> ctx.tick(200));
```

## Next

- [Driving a UI](driving-a-ui.md)
- [Case anatomy](../cases-and-fixtures/case-anatomy.md)
