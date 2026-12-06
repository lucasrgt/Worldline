---
title: Checks before the game starts
description: What the lazuli loader checks in a mixed modpack before the game starts, the message each conflict prints and its fix, and how to turn the checks into warnings in the loader's config when you play.
status: draft
since: 2.0
order: 2
---

# Checks before the game starts

The `lazuli` loader runs ModLoader, ModLoaderMP, StationAPI and jar-mods in one game. Before that game starts, it runs
the [Doctor](../testing-a-modpack/modpacks.md)'s checks from the mod files on every mod, and stops with a plain message instead of crashing
halfway through loading.

## What a stop looks like

Each message names both mods, the loader each one uses, what they fight over and how to fix it:

```playtest-output
 STOP  Mod A and Mod B both use block id 180

   Mod A  mod-a.zip  ModLoader   block 180, ruby_ore
   Mod B  mod-b.jar  StationAPI  block 180, copper_ore

   Fix: give one of them a free id. Mod A reads it from config/mod_ModA.cfg, key ruby_ore.
   Check: registry.block-collision
```

The game doesn't start, so no world is touched. Fix the cause and start again. The `Check:` line names the Doctor check;
`./gradlew playtestDoctor` on the same pack prints the same finding.

## Shared block or item ids

ModLoader mods pick numeric ids; StationAPI mods get theirs from a registry that also hands out numbers. When two
loaders give one number to two blocks or items, the later one silently replaces the earlier one in play:

```playtest-output
 STOP  Mod A and Mod B both use item id 2050

   Mod A  mod-a.zip  ModLoaderMP  item 2050, ruby
   Mod B  mod-b.jar  StationAPI   item 2050, copper_ingot

   Fix: give one of them a free id. Mod A reads it from config/mod_ModA.cfg, key ruby.
   Check: registry.item-collision
```

## A jar-mod replacing a class a mixin changes

A jar-mod ships whole copies of game classes. A StationAPI mod changes game classes with mixins, small patches
applied while the class loads. When the jar-mod replaces a class that a mixin expects, the patch lands on code it
wasn't written for:

```playtest-output
 STOP  Mod A replaces a class that Mod B patches

   Mod A  mod-a.zip  jar-mod     replaces BlockFurnace
   Mod B  mod-b.jar  StationAPI  mixin into BlockFurnace.onBlockActivated

   Fix: drop one of them, or use a version of Mod A that doesn't replace BlockFurnace.
   Check: class-overlap.jarmod-mixin
```

## Two mods on the same hook

Some loader hooks hold one handler only, such as the handler for a GUI id or a packet id. When two mods claim it, only
one of them ever runs:

```playtest-output
 STOP  Mod A and Mod B both handle GUI id 12

   Mod A  mod-a.zip  ModLoaderMP  GUI 12, ruby_chest screen
   Mod B  mod-b.zip  ModLoaderMP  GUI 12, copper_press screen

   Fix: change the GUI id of one of them in its config.
   Check: hooks.shared-handler
```

## Bridge mods with ids above 255

The 1.2.5 bridge runs mods written for Minecraft 1.2.5, which allows block ids up to 4095. Beta 1.7.3 stops at 255,
so a bridge mod's block above it has no place in the world:

```playtest-output
 STOP  examplemod uses block id 3001, above the Beta 1.7.3 limit of 255

   examplemod  examplemod-1.2.5.zip  1.2.5 bridge  block 3001, steel_block

   Fix: give it a block id from 1 to 255 in config/examplemod.cfg, key steel_block.
   Check: registry.block-range
```

## Turn the checks into warnings

When you play and accept the risk, make the loader print the findings and start anyway. Set it in the loader's own
config, `lazuli-loader.toml` in the game directory, next to `mods/` and `saves/`:

```toml title="lazuli-loader.toml"
[preflight]
mode = "warn"
```

| `mode` | When you play |
| --- | --- |
| `"strict"` | A finding stops the game; the default, also when the file is missing |
| `"warn"` | Findings print as warnings and the game starts |

Playtest runs ignore this file and are always strict: a test on a pack that can't load cleanly would test the
wrong game. A Playtest run with a finding stops before any test, with the same message.

## Next

- [Testing a modpack](../testing-a-modpack/modpacks.md)
- [What the Doctor checks](maintain-a-modpack.md#what-the-doctor-checks)
