---
title: Scripts and inputs
description: Schedule world edits, player packets, key presses and several clients on exact ticks, in scenarios, lockstep scripts and Java specs.
status: stable
since: 2.0
order: 1
---

# Scripts and inputs

An input is one thing that happens to the game on one tick. Scenarios and scripts list inputs as
`@ TICK OP ARGS` lines; Java specs call methods between `context.tick()` calls. This page covers
both, then several players at once.

## The @ line

```text
@ 20 set 4 ~0 4 20 0
│ │  │   │    └──── op arguments
│ │  │   └───────── y: absolute, or ~K for the surface height plus K
│ │  └───────────── op
│ └──────────────── tick
└────────────────── tick-scheduled input
```

- Ticks are whole numbers. Server scripts accept 1 to `ticks`; client scripts 0 to `ticks`.
- Lines may come in any order; the compiler sorts them by tick, keeping the file order within a
  tick.
- `x` and `z` are relative to the world spawn; `y` is absolute unless it starts with `~`.
- Block ids, item ids and entity names are the game's numbers and `EntityList` names. Version 3
  and 4 scripts also accept a namespaced id from the registry snapshot, such as
  `my-mod:my_block`.

## Server inputs

### World edits

| Op | Arguments | Effect |
| --- | --- | --- |
| `set` | `x y z id meta` | Writes a block with neighbor notification |
| `fluid` | `x y z water\|lava` | Places a source block, as a bucket does |
| `use` | `x y z side item count damage` | Uses a held stack on a block face |
| `ignite` | `x y z side` | `use` with flint and steel |
| `break` | `x y z` | Finishes digging with an empty hand |
| `spawn` | `x y z Name yaw` | Spawns an entity at the cell center |
| `item` | `x y z id count damage` | Drops an item entity |

These seven are lockstep version 1. A scenario that uses only them compiles to
`lockstep-script 1`.

### Players

Players are scripted clients without a socket. Each has an index `P`, starting at 0.

| Op | Arguments | Packet or effect |
| --- | --- | --- |
| `login` | `P name op` | Connects; `op 1` makes the player an operator |
| `logout` | `P` | Disconnects |
| `move`, `look`, `movelook`, `flying` | `P ...` | Position and look packets |
| `slot` | `P n` | Selects hotbar slot `n` |
| `dig-start`, `dig-finish`, `dig-status` | `P dx dy dz face` | Digging, relative to the player's feet |
| `place`, `use-air` | `P dx dy dz face`, `P` | Uses the held stack |
| `attack`, `interact` | `P type` | Hits or uses the nearest entity of that type |
| `click`, `close` | `P slot button shift`, `P` | Window clicks |
| `chat` | `P text...` | Chat, including slash commands |
| `sign` | `P dx dy dz l1 l2 l3 l4` | Sign text, `-` for an empty line |
| `pset`, `pitem`, `pspawn` | `P dx dy dz ...` | `set`, `item`, `spawn` at the player's feet |
| `respawn`, `swing`, `sneak`, `wake` | `P ...` | The matching packets |

Any player op makes the scenario `lockstep-script 2`. The full argument rules are in
[server simulation](../../../reference/server-simulation.md#script-format-lockstep-script-2).

## Several players

Give each player its own index. They act in the same tick in file order:

```text title="cases/two-players.wlscenario"
worldline-scenario 2
name two-players
domain server-simulation
seed 17320110707
script-version 2
preload 196
anchor none
ticks 60
@ 1 login 0 alice 1
@ 1 login 1 bob 0
@ 5 chat 0 /give alice 4 8
@ 10 pset 0 1 0 0 4 0
@ 12 dig-start 1 -1 0 0 1
@ 30 logout 1
observe min-ticks 60
```

Running it on the official twins passes (`WORLDLINE_TESTKIT_RUN=PASS`). Every client receives
the server's packets, and the trace's `p` lines summarize them per player and tick:

```text
p 0 alice handshake cdim=0 cwin=0 chp=20 - pk=0:e3b0c44298fc1c14
p 1 bob handshake cdim=0 cwin=0 chp=20 - pk=0:e3b0c44298fc1c14
p 0 alice login cdim=0 cwin=0 chp=20 - pk=1:c96e3a714b555fab
```

## Client inputs

Client scenarios (`domain client-simulation`) drive one player on the controlled client:

| Op | Example | Effect |
| --- | --- | --- |
| `key` | `@ 2 key forward down` | Presses or releases a key: `forward back left right jump sneak inventory drop escape`, `h1` to `h9`, or an LWJGL key code |
| `mouse` | `@ 44 mouse 0 down` | Presses or releases a mouse button: 0 attack, 1 use, 2 pick |
| `wheel` | `@ 50 wheel 1` | Scrolls the mouse wheel |
| `turn`, `look` | `@ 0 look 0 60` | Turns the camera by window pixels, or sets yaw and pitch |
| `slot`, `outside`, `button` | `@ 30 slot 9 0` | Clicks a container slot, outside the window, or a screen button |
| `respawn` | `@ 90 respawn` | The death screen's Respawn button |
| `set`, `fill` | `@ 0 set 2 64 0 20 0` | Writes a block or a box |
| `give`, `clear`, `tp`, `time`, `health` | `@ 0 give 0 278 1 0` | Test setup |
| `spawn`, `item`, `kill` | `@ 0 item 1 65 1 4 8 0` | Entities |

The argument rules are in [client simulation](../../../reference/client-simulation.md).

## Inputs in a Java spec

A spec has no `@` lines. It changes the game between ticks:

```java
context.setBlock(pos(8, 65, 8), block("b1.7.3:glass"));   // promoted selector
context.runtime().world().setBlock(pos(9, 65, 8), new worldline.api.BlockState(1, 0));
context.player().selectHotbarSlot(3);
context.player().give(4, 16);
context.tick(20);
```

Wrap groups of inputs in named steps so a failing test can be minimized:

```java
context.step("build the platform", step -> step.setBlock(pos(8, 64, 8), block("b1.7.3:glass")));
context.step("let it settle", step -> step.tick(20));
```

A mod under test schedules its own work with `B173ModContext.at(tick, action)`.

## Declarative steps

Domains without ticks take `step OP ARGS` lines. Rendering scenes accept the scene directives
`armor`, `hotbar`, `inv`, `chest-item`, `furnace-item`, `craft-item`, `furnace-state`, `fill`,
`block`, `sign`, `spawner`, `mob`, `drop`, `minecart`, `boat`, `arrow` and `painting`; see
[rendering](../../../reference/rendering.md#scene-script-formats-render-scene-1-and-render-scene-2).
