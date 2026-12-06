---
title: Vanilla behaviours
description: What a vanilla behaviour is, how families group them, how Playtest replays one with your mods loaded, and what has to match.
status: draft
since: 2.0
order: 0
---

# Vanilla behaviours

Playtest carries recordings of how the official Beta 1.7.3 behaves: a creeper lighting its fuse, water turning lava
into obsidian, a piston pushing twelve blocks. Replay any of them with your mods loaded, and Playtest tells you
whether the game still does exactly what the official one did.

## What a behaviour is

A behaviour is one thing the game does, captured as a short scene. Each scene has three parts:

- **The setup:** a small world built for the scene, such as a dirt pad at night with a mob spawner set to creepers.
- **The actions:** what happens in it, such as the player walking within 3 blocks of the creeper.
- **The result:** what the official game did, recorded once and shipped with Playtest. The creeper lit its fuse, then
  exploded.

Every behaviour has a constant you use in code, `Behaviors.CREEPER_FUSE`, and an id that reports show,
`creeper-fuse`. The id never changes, so a report from last year still names the same behaviour.

## What a family is

A family groups behaviours about the same part of the game, so you can find them and check them together:

| Family | What it covers |
| --- | --- |
| [Mobs](mobs.md) | Spawning, movement, attacks and deaths of hostile and passive mobs |
| [Player](player.md) | Damage, death, respawn, sleep, food, armor and picking things up |
| [Items and tools](items.md) | Tools, weapons, buckets, vehicles, projectiles, crafting and smelting |
| [Blocks](blocks.md) | Placing, breaking and saving blocks, and walking into them |
| [Redstone](redstone.md) | Wire, torches, repeaters, doors, pistons, dispensers and TNT |
| [Nature](nature.md) | Fire, fluids, plants and crops, farmland, leaves, grass and light |
| [World](world.md) | Dimensions, portals and the terrain a seed generates |

A behaviour belongs to exactly one family. Families are for finding and grouping; they don't change what a
behaviour checks.

## Check one behaviour

```java title="src/playtest/java/example/VanillaSpec.java"
test("creepers still behave like vanilla", game().run(ctx ->
    expect(ctx.replay(Behaviors.CREEPER_FUSE)).toMatchVanilla()));
```

`ctx.replay(behaviour)` plays the scene in a fresh world of its own, with your mods loaded, and returns what
happened. The world of your test is left alone. `toMatchVanilla()` then compares that result with the official
recording.

## Check a whole family

To protect every behaviour of a family, declare them all at once inside `define()`:

```java
vanilla(Behaviors.family(Family.REDSTONE));
```

This adds one test per behaviour, named after it, so a failure names the exact behaviour that changed:

```playtest-output
 ✓ VanillaSpec (22 tests) 41.0s
   ✓ vanilla redstone
     ✓ Redstone wire power 1.8s
     ✓ Piston motion 2.2s
     …

 Tests  22 passed
```

`vanilla(Behaviors.all())` checks every behaviour in the catalog. It takes minutes, so it suits a nightly CI run
better than every push.

## What has to match

Each behaviour lists exactly what must match the official game, under **What must match**. Only those things are
compared. Anything listed under **Not checked** may differ without failing the test.

The comparison is exact. Beta 1.7.3 is deterministic in these scenes, so there is no tolerance: the same block,
the same item count, the same order of events. A difference of one tick or one item is a failure.

## When a behaviour fails

The failure names the behaviour and the first thing that differs from the official game:

```playtest-output
 FAIL VanillaSpec > creepers still behave like vanilla
 creeper-fuse does not match vanilla

 - Expected  the explosion comes after the fuse
 + Received  no explosion within the scene

 ❯ VanillaSpec.java:4
```

Then decide which side is right. If your mod changed creepers on purpose, the behaviour doesn't protect anything
you want to keep: remove that check. If it didn't, the failure found a side effect of your mod.

## Choose what to protect

Check the families your mod touches, and the ones it should never touch:

| Your mod | Check |
| --- | --- |
| Adds a mob, or changes mob AI | [Mobs](mobs.md), [Player](player.md) |
| Adds tools, weapons or recipes | [Items and tools](items.md) |
| Adds blocks | [Blocks](blocks.md), [Redstone](redstone.md) if they take power |
| Adds machines or wiring | [Redstone](redstone.md), [Items and tools](items.md) for smelting |
| Changes world generation | [World](world.md), [Nature](nature.md) |
| Rewrites a core game class | Every family: `vanilla(Behaviors.all())` |

## Read an entry

Each entry in a family page has the same parts:

| Part | What it tells you |
| --- | --- |
| The summary | The behaviour in one sentence |
| `Behaviors.NAME` and the id | The constant for your code and the name reports show |
| The scene | The world and the actions Playtest replays |
| What must match | Every result compared with the official game |
| Not checked | What the scene doesn't cover, so you don't rely on it |
| Mods that can break it | The kind of change that makes it fail |
