---
title: Declarative checks
description: Check a block, its metadata or an inventory slot after some ticks without writing Java, in a TOML check file or a scenario, and know when to move to a Java spec.
status: draft
since: 2.0
order: 3
---

# Declarative checks

Check simple world state without writing Java: "after 200 ticks, this block is a full tank". A declarative check is a
few lines of TOML, which suits modpack authors and anyone who builds in the game more than they code.

## Write a check file

Each file in `src/playtest/checks/` holds one or more checks. Each `[[check]]` builds a world, ticks it and checks one
thing:

```toml title="src/playtest/checks/pump.toml"
[[check]]
name = "the pump line fills the tank"
fixture = "pump_line"
ticks = 200
at = [8, 1, 2]
block = "examplemod:tank"
meta = 15

[[check]]
name = "the smelter keeps its coal"
fixture = "smelter"
ticks = 100
container = [2, 1, 0]
slot = 1
item = "b1.7.3:coal"
count = 3
```

With a fixture, positions count from the fixture's lowest corner, as `ctx.rel` does in Java; see
[worlds and fixtures](../learn/worlds-and-fixtures.md).

## Run it

Checks run with the specs:

```bash
./gradlew playtest
```

```playtest-output
 ✓ checks/pump.toml (2 tests) 2.3s
   ✓ the pump line fills the tank 1.2s
   ✓ the smelter keeps its coal 1.1s

 Tests  2 passed
```

A failure points at the line of the check, like a Java failure points at its source line:

```playtest-output
 FAIL checks/pump.toml > the pump line fills the tank
 values are not equal

 - Expected  examplemod:tank [meta 15]
 + Received  examplemod:tank [meta 9]

 ❯ pump.toml:6

 Seed  173    Tick  200
```

## Keys of a check

| Key | Type | Meaning |
| --- | --- | --- |
| `name` | string | The test name in the report; required |
| `fixture` | string | The fixture to build; without it, the generated world |
| `environment` | string | An [environment](../learn/environments-and-batches.md) to start in |
| `seed` | integer | The world seed; defaults to `runtime.seed` in `playtest.toml` |
| `ticks` | integer | Ticks to run, then check once |
| `within` | integer | Instead of `ticks`: check after every tick, pass at the first match, up to this many |
| `at` | array of 3 integers | The block to check |
| `block` | string | The block expected at `at`, vanilla or `modid:name` |
| `meta` | integer | The metadata expected at `at`; without it, any metadata |
| `container` | array of 3 integers | The chest, furnace or dispenser to check |
| `slot` | integer | The slot to check, in `container` or, without it, the player's inventory |
| `item` | string | The item expected in `slot`; `"none"` for an empty slot |
| `count` | integer | The stack size expected in `slot`; without it, any count |

A check has one subject: `at` with `block`, or `slot` with `item`. A key outside this table fails with the file, the
line and the nearest valid key.

## Check state at the end of a scenario

A [scenario](../getting-started/first-scenario.md) already has inputs on its `@` lines. Add `observe` lines to check
state after its last tick:

```text title="src/playtest/scenarios/pump-fill.scenario"
playtest-scenario 1
name pump-fill
seed 173
ticks 200
@ 1 set 8 64 8 examplemod:pump 0
@ 1 set 9 64 8 examplemod:tank 0
@ 2 fluid 7 64 8 water
observe block 9 64 8 examplemod:tank 15
```

`observe block X Y Z ID META` checks a block, and `observe slot PLAYER SLOT ITEM COUNT` a player's inventory slot.
Both check once, after the last tick.

## Where declarative stops

A check file checks one state after a fixed setup, with no actions. Move to a [Java spec](../writing-tests/writing-tests.md)
when the test needs any of these:

| You need | Why Java |
| --- | --- |
| An action: a click, a key, a break | Check files have no actions; scenarios have only their `@` inputs |
| Several checks in order | A [sequence](../learn/ticking-the-game.md#chain-waits-with-a-sequence) |
| A rule on every tick | `throughout` |
| Your mod's own assertions | [Custom matchers](custom-matchers.md) |
| The same check over many inputs | `each` |
| Several players | Check files have one player; a [scenario](../scripts-and-inputs/scenario-inputs.md) takes `players N`, a spec `game().server().players(n)` |

A check file and a spec can test the same fixture: start declarative, and move a check to Java when it grows.

## Next

- [Required and optional tests](required-and-optional.md)
- [Worlds and fixtures](../learn/worlds-and-fixtures.md)
